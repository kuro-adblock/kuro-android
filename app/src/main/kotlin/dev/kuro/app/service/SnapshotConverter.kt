package dev.kuro.app.service

import android.view.accessibility.AccessibilityNodeInfo
import dev.kuro.core.snapshot.UiNode

/**
 * Turns Android's live accessibility tree into a core [UiNode] snapshot.
 *
 * Nodes not visible to the user are dropped together with their children, so rules never match
 * a hidden view (apps often keep an invisible skip button in the layout). The inspector dumps the
 * same converted tree, so what you see in a dump is exactly what rules are matched against.
 */
object SnapshotConverter {
    /** Upper bound so a huge screen can't make one conversion expensive. */
    const val MAX_NODES = 5_000

    class Result(val root: UiNode, private val infos: List<AccessibilityNodeInfo>) {
        val size: Int get() = infos.size

        /** The live node behind a [UiNode.id], for performing actions on it. */
        fun info(id: Int): AccessibilityNodeInfo? = infos.getOrNull(id)
    }

    /** Returns null if the root itself is not visible. */
    fun convert(root: AccessibilityNodeInfo): Result? {
        if (!root.isVisibleToUser) return null
        val infos = ArrayList<AccessibilityNodeInfo>(256)

        fun visit(info: AccessibilityNodeInfo): UiNode {
            val id = infos.size // pre-order index doubles as the id
            infos.add(info)
            val children = ArrayList<UiNode>(info.childCount)
            for (i in 0 until info.childCount) {
                if (infos.size >= MAX_NODES) break
                val child = info.getChild(i) ?: continue
                if (child.isVisibleToUser) children.add(visit(child))
            }
            return UiNode(
                id = id,
                viewId = info.viewIdResourceName,
                text = info.text?.toString(),
                contentDescription = info.contentDescription?.toString(),
                className = info.className?.toString(),
                clickable = info.isClickable,
                children = children,
            )
        }

        return Result(visit(root), infos)
    }
}
