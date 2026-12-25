package dev.kuro.core.rules

import dev.kuro.core.snapshot.UiNode

/** How a text field (text or content description) is compared. */
sealed interface TextMatch {
    fun matches(value: String?): Boolean

    data class Equals(val value: String, val ignoreCase: Boolean) : TextMatch {
        override fun matches(value: String?) = value != null && value.equals(this.value, ignoreCase)
    }

    data class Contains(val value: String, val ignoreCase: Boolean) : TextMatch {
        override fun matches(value: String?) = value != null && value.contains(this.value, ignoreCase)
    }

    /** Matches if the pattern is found anywhere in the value. Anchor with ^ and $ for a full match. */
    class Pattern(val regex: Regex) : TextMatch {
        override fun matches(value: String?) = value != null && regex.containsMatchIn(value)
        override fun toString() = "Pattern(${regex.pattern})"
    }
}

/**
 * Describes a single node. A rule fires when at least one node in the tree matches its selector.
 * [AllOf] and [AnyOf] combine conditions on that same node.
 */
sealed interface Selector {
    fun matches(node: UiNode): Boolean

    data class AllOf(val parts: List<Selector>) : Selector {
        override fun matches(node: UiNode) = parts.all { it.matches(node) }
    }

    data class AnyOf(val parts: List<Selector>) : Selector {
        override fun matches(node: UiNode) = parts.any { it.matches(node) }
    }

    /** Every non-null field must match. */
    data class Leaf(
        val viewId: String? = null,
        val text: TextMatch? = null,
        val contentDescription: TextMatch? = null,
        val className: String? = null,
        val clickable: Boolean? = null,
    ) : Selector {
        override fun matches(node: UiNode): Boolean =
            (viewId == null || node.viewId == viewId) &&
                (text == null || text.matches(node.text)) &&
                (contentDescription == null || contentDescription.matches(node.contentDescription)) &&
                (className == null || node.className == className) &&
                (clickable == null || node.clickable == clickable)
    }
}

/** The rules for one app on the current platform. */
data class AppRules(
    val id: String,
    val name: String,
    val packages: List<String>,
    val adShowing: Selector,
    val skipAvailable: Selector,
)

/** All apps that have rules on the current platform. */
class RuleSet(val schemaVersion: Int, val apps: List<AppRules>) {
    private val byPackage: Map<String, AppRules> =
        apps.flatMap { app -> app.packages.map { it to app } }.toMap()

    /** Every package Kuro should watch. */
    val packages: Set<String> get() = byPackage.keys

    fun forPackage(packageName: String): AppRules? = byPackage[packageName]
}
