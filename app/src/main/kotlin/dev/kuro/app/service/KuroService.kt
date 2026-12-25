package dev.kuro.app.service

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import dev.kuro.app.inspect.Inspector
import dev.kuro.app.rules.RulesLoader
import dev.kuro.core.rules.ParseResult
import dev.kuro.core.rules.RuleSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The Android adapter: listens to UI events from apps that have rules, turns the screen into a
 * core snapshot, and hands it on.
 *
 * Battery: there is no polling. A UI event schedules one evaluation [EVALUATE_DELAY_MS] later, and
 * events arriving meanwhile are folded into it, so a busy screen costs at most one tree read per
 * window rather than one per event.
 */
class KuroService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var rules: RuleSet? = null
    private var watched: Set<String> = emptySet()
    private var pendingEvaluation: Job? = null
    private var inspector: Inspector? = null

    override fun onServiceConnected() {
        when (val result = RulesLoader.load(this)) {
            is ParseResult.Ok -> rules = result.rules
            // Rule errors describe the rules file, never the screen, so they are safe to log.
            is ParseResult.Invalid -> Log.e(TAG, "Rules rejected, Kuro will stay idle:\n${result.message}")
        }
        watch(rules?.packages.orEmpty())
        inspector = Inspector(this) { extra -> watch(watched + extra) }
        Log.i(TAG, "Connected; watching ${watched.size} package(s)")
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
        if (pkg !in watched) return // second guard: the system filter is set asynchronously
        if (pendingEvaluation?.isActive == true) return
        pendingEvaluation = scope.launch {
            delay(EVALUATE_DELAY_MS)
            evaluate()
        }
    }

    private fun evaluate() {
        val window = rootInActiveWindow ?: return
        val pkg = window.packageName?.toString() ?: return
        if (pkg !in watched) return
        val snapshot = SnapshotConverter.convert(window) ?: return
        inspector?.onSnapshot(pkg, snapshot)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        inspector?.close()
        inspector = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "Kuro"
        const val EVALUATE_DELAY_MS = 150L
    }
}
