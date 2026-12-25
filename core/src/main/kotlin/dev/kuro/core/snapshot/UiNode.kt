package dev.kuro.core.snapshot

import kotlinx.serialization.Serializable

/**
 * One node of a platform-neutral UI tree snapshot.
 *
 * Platform adapters build this tree from whatever their OS exposes (on Android,
 * AccessibilityNodeInfo). [id] must be unique within one snapshot: it is how a
 * [dev.kuro.core.engine.Action.Tap] points back at the real platform node.
 */
@Serializable
data class UiNode(
    val id: Int,
    val viewId: String? = null,
    val text: String? = null,
    val contentDescription: String? = null,
    val className: String? = null,
    val clickable: Boolean = false,
    val children: List<UiNode> = emptyList(),
) {
    /** Deliberately leaves out [text] and [contentDescription] so screen text never ends up in logs. */
    override fun toString(): String =
        "UiNode(id=$id, viewId=$viewId, className=$className, clickable=$clickable, children=${children.size})"
}
