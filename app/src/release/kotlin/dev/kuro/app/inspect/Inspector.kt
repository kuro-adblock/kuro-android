package dev.kuro.app.inspect

import android.accessibilityservice.AccessibilityService
import dev.kuro.app.service.SnapshotConverter

/** Release builds have no inspector: this empty stand-in keeps the service code identical. */
@Suppress("UNUSED_PARAMETER")
class Inspector(service: AccessibilityService, requestWatch: (String) -> Unit) {
    fun onSnapshot(packageName: String, snapshot: SnapshotConverter.Result) = Unit
    fun close() = Unit
}
