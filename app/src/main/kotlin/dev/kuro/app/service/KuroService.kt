package dev.kuro.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import dev.kuro.app.data.Settings
import dev.kuro.app.data.SettingsStore
import dev.kuro.app.inspect.Inspector
import dev.kuro.app.rules.RulesLoader
import dev.kuro.core.engine.Action
import dev.kuro.core.engine.AdEngine
import dev.kuro.core.engine.Decision
import dev.kuro.core.engine.EngineConfig
import dev.kuro.core.engine.Input
import dev.kuro.core.rules.ParseResult
import dev.kuro.core.rules.RuleParser
import dev.kuro.core.rules.RuleSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The Android adapter. It turns the screen into core snapshots, asks [AdEngine] what to do, and
 * does it: mute, unmute, or tap a skip button.
 *
 * Battery: there is no polling. A UI event schedules one evaluation [EVALUATE_DELAY_MS] later and
 * events arriving meanwhile are folded into it. Beyond that the service only wakes up when the
 * engine asks for a recheck, which it does only while an ad is on screen.
 *
 * Everything runs on the main thread, so the engine is never used from two threads at once.
 */
class KuroService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var store: SettingsStore
    private lateinit var sound: Sound
    private var watched: Set<String> = emptySet()
    private var engine: AdEngine? = null
    private var persistedKuroMuted = false
    private var lastWatchedPackage: String? = null
    private var pendingEvaluation: Job? = null
    private var recheck: Job? = null
    private var inspector: Inspector? = null

    override fun onServiceConnected() {
        store = SettingsStore(this)
        sound = Sound(this)
        val rules = when (val result = RulesLoader.load(this)) {
            is ParseResult.Ok -> result.rules
            is ParseResult.Invalid -> {
                // Rule errors describe the rules file, never the screen, so they are safe to log.
                Log.e(TAG, "Rules rejected, Kuro will stay idle:\n${result.message}")
                RuleSet(RuleParser.SUPPORTED_SCHEMA_VERSION, emptyList())
            }
        }
        watch(rules.packages)
        inspector = Inspector(this) { extra -> watch(watched + extra) }

        scope.launch {
            val saved = store.current()
            persistedKuroMuted = saved.kuroMuted
            val newEngine = AdEngine(rules, configFrom(saved), restoredKuroMuted = saved.kuroMuted)
            engine = newEngine
            execute(newEngine.recover(sound.isMuted), snapshot = null) // undo a mute left by a crash
            Log.i(TAG, "Connected; watching ${watched.size} package(s)")

            store.settings.collect { settings ->
                val config = configFrom(settings)
                if (config != newEngine.config) {
                    newEngine.config = config
                    if (newEngine.adActive) evaluate() // apply a toggle mid-ad right away
                }
            }
        }
    }

    /** Limits event delivery to [packages]. */
    private fun watch(packages: Set<String>) {
        watched = packages
        // An empty list would mean "every app", so with nothing to watch, listen only to ourselves.
        val names = packages.ifEmpty { setOf(packageName) }
        serviceInfo = serviceInfo.apply { packageNames = names.toTypedArray() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in watched) return // second guard: the system filter is applied asynchronously
        if (pendingEvaluation?.isActive == true) return
        pendingEvaluation = scope.launch {
            delay(EVALUATE_DELAY_MS)
            evaluate()
        }
    }

    private fun evaluate() {
        val engine = engine ?: return
        val now = SystemClock.uptimeMillis()
        val window = rootInActiveWindow
        val pkg = window?.packageName?.toString() ?: foregroundPackage()

        var snapshot: SnapshotConverter.Result? = null
        val input = when {
            // Another app is in front: only its package name was looked at, never its content.
            pkg != null && pkg !in watched -> Input.AppLeft(now)
            window == null || pkg == null ->
                Input.Screen(now, lastWatchedPackage ?: return, null, sound.isMuted)
            else -> {
                lastWatchedPackage = pkg
                snapshot = SnapshotConverter.convert(window)
                snapshot?.let { inspector?.onSnapshot(pkg, it) }
                Input.Screen(now, pkg, snapshot?.root, sound.isMuted)
            }
        }
        execute(engine.process(input), snapshot)
    }

    /** The package of the focused app window, from the window list. Null if unknown. */
    private fun foregroundPackage(): String? = windows
        .firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isActive }
        ?.root?.packageName?.toString()

    private fun execute(decision: Decision, snapshot: SnapshotConverter.Result?) {
        val engine = engine ?: return
        for (action in decision.actions) {
            when (action) {
                Action.Mute -> if (sound.mute()) scope.launch { store.countMuted() }
                Action.Unmute -> sound.unmute()
                is Action.Tap -> {
                    // Only ever a node the skip rule matched (or its clickable ancestor), from this snapshot.
                    val node = snapshot?.info(action.nodeId)
                    if (node != null && node.refresh() && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        scope.launch { store.countSkipped() }
                    }
                }
            }
        }
        if (engine.kuroMuted != persistedKuroMuted) {
            persistedKuroMuted = engine.kuroMuted
            val value = persistedKuroMuted
            scope.launch { store.setKuroMuted(value) }
        }
        scheduleRecheck(decision.recheckAtMs)
    }

    private fun scheduleRecheck(atMs: Long?) {
        recheck?.cancel()
        if (atMs == null) return
        recheck = scope.launch {
            delay((atMs - SystemClock.uptimeMillis()).coerceAtLeast(0))
            evaluate()
        }
    }

    /** Restores sound if Kuro muted it. Safe to call more than once. */
    private fun shutDown() {
        val engine = engine ?: return
        this.engine = null
        val decision = engine.process(Input.Stop(SystemClock.uptimeMillis()))
        if (Action.Unmute in decision.actions) sound.unmute()
        if (persistedKuroMuted) {
            // The scope is about to be cancelled, so write synchronously, briefly.
            runBlocking { withTimeoutOrNull(500) { store.setKuroMuted(false) } }
            persistedKuroMuted = false
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        shutDown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutDown()
        inspector?.close()
        inspector = null
        scope.cancel()
        super.onDestroy()
    }

    private fun configFrom(settings: Settings) = EngineConfig(
        muteEnabled = settings.muteEnabled,
        skipEnabled = settings.skipEnabled,
    )

    companion object {
        private const val TAG = "Kuro"
        const val EVALUATE_DELAY_MS = 150L
    }
}
