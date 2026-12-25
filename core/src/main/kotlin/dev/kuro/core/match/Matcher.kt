package dev.kuro.core.match

import dev.kuro.core.rules.Selector
import dev.kuro.core.snapshot.UiNode

/** Finds nodes in a snapshot that match a [Selector]. Trees are searched depth-first, in document order. */
object Matcher {
    fun findFirst(selector: Selector, root: UiNode): UiNode? {
        if (selector.matches(root)) return root
        for (child in root.children) findFirst(selector, child)?.let { return it }
        return null
    }

    fun matchesAny(selector: Selector, root: UiNode): Boolean = findFirst(selector, root) != null

    /**
     * The node to tap for a skip rule: the first matching node if it is clickable, otherwise its
     * nearest clickable ancestor. Matches with neither are passed over. Returns null if nothing is tappable.
     * Nothing outside a matched node and its own ancestors is ever returned.
     */
    fun findTapTarget(selector: Selector, root: UiNode): UiNode? {
        val ancestors = mutableListOf<UiNode>()

        fun visit(node: UiNode): UiNode? {
            if (selector.matches(node)) {
                if (node.clickable) return node
                ancestors.lastOrNull { it.clickable }?.let { return it }
            }
            ancestors.add(node)
            for (child in node.children) visit(child)?.let { return it }
            ancestors.removeAt(ancestors.lastIndex)
            return null
        }

        return visit(root)
    }
}
