package dev.kuro.app.inspect

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.content.ContextCompat
import dev.kuro.app.service.SnapshotConverter
import dev.kuro.core.snapshot.SnapshotDump
import dev.kuro.core.snapshot.SnapshotJson

/**
 * DEBUG BUILDS ONLY. Dumps the converted UI tree to logcat so rules can be written from real data.
 * Dumps contain screen text; this class does not exist in release builds (see src/release).
 *
 * From a computer with adb:
 *   adb shell am broadcast -a dev.kuro.app.inspect.DUMP                    # dump the app on screen now
 *   adb shell am broadcast -a dev.kuro.app.inspect.AUTO --es package <pkg> # dump <pkg> whenever it changes
 *   adb shell am broadcast -a dev.kuro.app.inspect.AUTO                    # stop auto dumps
 *   adb logcat -d -v raw -s KuroInspector > dump.log                       # collect; then tools/dumps.py
 */
class Inspector(
    private val service: AccessibilityService,
    private val requestWatch: (String) -> Unit,
) {
    private var autoPackage: String? = null
    private var lastAutoDumpMs = 0L
    private var lastAutoHash = 0
    private var sequence = 0

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_DUMP -> dumpActiveWindow()
                ACTION_AUTO -> {
                    val pkg = intent.getStringExtra(EXTRA_PACKAGE)
                    autoPackage = pkg
                    lastAutoHash = 0
                    if (pkg != null) requestWatch(pkg)
                    Log.i(TAG, if (pkg == null) "auto dump off" else "auto dump on for $pkg")
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(ACTION_DUMP)
            addAction(ACTION_AUTO)
        }
        // Exported so `adb shell am broadcast` (the shell user) can reach it. Debug builds only.
        ContextCompat.registerReceiver(service, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        Log.i(TAG, "inspector ready")
    }

    fun onSnapshot(packageName: String, snapshot: SnapshotConverter.Result) {
        if (packageName != autoPackage) return
        val now = SystemClock.uptimeMillis()
        if (now - lastAutoDumpMs < AUTO_MIN_INTERVAL_MS) return
        val hash = snapshot.root.hashCode()
        if (hash == lastAutoHash) return
        lastAutoHash = hash
        lastAutoDumpMs = now
        dump("auto", packageName, snapshot)
    }

    fun close() {
        service.unregisterReceiver(receiver)
    }

    private fun dumpActiveWindow() {
        val window = service.rootInActiveWindow
        if (window == null) {
            Log.w(TAG, "no active window to dump; windows=${windowSummary()}")
            return
        }
        val pkg = window.packageName?.toString() ?: "unknown"
        val snapshot = SnapshotConverter.convert(window)
        if (snapshot == null) {
            Log.w(TAG, "active window of $pkg is not visible")
            return
        }
        dump("manual", pkg, snapshot)
    }

    private fun dump(reason: String, pkg: String, snapshot: SnapshotConverter.Result) {
        val id = ++sequence
        val json = SnapshotJson.encode(SnapshotDump(pkg, snapshot.root))
        // Logcat truncates long lines (~4 KB); 900 chars stay under it even for 4-byte UTF-8.
        val parts = json.chunked(900)
        Log.i(TAG, "BEGIN $id reason=$reason package=$pkg nodes=${snapshot.size} chars=${json.length} parts=${parts.size} windows=${windowSummary()}")
        parts.forEachIndexed { i, part -> Log.i(TAG, "PART $id $i $part") }
        Log.i(TAG, "END $id")
    }

    private fun windowSummary(): String = service.windows.joinToString(";") { w ->
        buildString {
            append(typeName(w.type))
            append(':').append(w.root?.packageName ?: "?")
            if (w.isActive) append(":active")
            if (w.isFocused) append(":focused")
        }
    }

    private fun typeName(type: Int) = when (type) {
        AccessibilityWindowInfo.TYPE_APPLICATION -> "app"
        AccessibilityWindowInfo.TYPE_INPUT_METHOD -> "ime"
        AccessibilityWindowInfo.TYPE_SYSTEM -> "system"
        AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY -> "overlay"
        AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER -> "divider"
        else -> "type$type"
    }

    private companion object {
        const val TAG = "KuroInspector"
        const val ACTION_DUMP = "dev.kuro.app.inspect.DUMP"
        const val ACTION_AUTO = "dev.kuro.app.inspect.AUTO"
        const val EXTRA_PACKAGE = "package"
        const val AUTO_MIN_INTERVAL_MS = 1_000L
    }
}
