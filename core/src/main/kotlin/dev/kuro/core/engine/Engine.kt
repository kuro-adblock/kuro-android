package dev.kuro.core.engine

import dev.kuro.core.snapshot.UiNode

/** What the platform adapter should do. */
sealed interface Action {
    /** Mute media sound. */
    data object Mute : Action

    /** Restore the sound Kuro muted. */
    data object Unmute : Action

    /** Tap the node with this [UiNode.id] from the snapshot that produced this decision. */
    data class Tap(val nodeId: Int) : Action
}

/**
 * The result of one [AdEngine.process] call.
 *
 * [actions] is empty when there is nothing to do. If [recheckAtMs] is set, the adapter should send
 * a fresh [Input.Screen] (or [Input.AppLeft]) at that time even if no UI event arrives. It is only
 * set while an ad is active, so an idle adapter never needs a timer.
 */
data class Decision(val actions: List<Action>, val recheckAtMs: Long?) {
    companion object {
        val NONE = Decision(emptyList(), null)
    }
}

/** Something the adapter observed. All times are in milliseconds from any monotonic clock. */
sealed interface Input {
    val timeMs: Long

    /**
     * The current UI of the foreground app.
     * [root] is null if the adapter could not read the tree this time.
     * [soundMuted] is whether media sound is muted right now, by anyone.
     */
    data class Screen(
        override val timeMs: Long,
        val packageName: String,
        val root: UiNode?,
        val soundMuted: Boolean,
    ) : Input

    /** The user switched away from the app that was being watched. */
    data class AppLeft(override val timeMs: Long) : Input

    /** The adapter is shutting down. */
    data class Stop(override val timeMs: Long) : Input
}

data class EngineConfig(
    val muteEnabled: Boolean = true,
    val skipEnabled: Boolean = true,
    /** How long an ad must stay gone before it counts as over. Bridges the gap between back-to-back ads. */
    val adEndGraceMs: Long = 1_000,
    /** How often to re-check while an ad is active, in case the app sends no UI events. */
    val recheckIntervalMs: Long = 1_000,
    /** Shortest wait between the skip button appearing and tapping it, so the tap looks human. */
    val skipDelayMinMs: Long = 300,
    /** Longest such wait. Each appearance gets a random delay in this range. */
    val skipDelayMaxMs: Long = 900,
    /**
     * If the screen cannot be read for this long during an ad, the session ends and sound is
     * restored. Kuro would rather let an ad play loudly than leave the phone muted.
     */
    val unreadableTimeoutMs: Long = 3_000,
) {
    init {
        require(skipDelayMinMs >= 0) { "skipDelayMinMs must not be negative" }
        require(skipDelayMaxMs >= skipDelayMinMs) { "skipDelayMaxMs must be at least skipDelayMinMs" }
    }
}
