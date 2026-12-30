package dev.kuro.core.engine

import dev.kuro.core.match.Matcher
import dev.kuro.core.rules.RuleSet
import kotlin.random.Random

/**
 * Decides when to mute, unmute and tap skip. Pure state machine: no clocks, threads or I/O.
 * Not thread-safe; call it from one thread.
 *
 * States: idle, or an ad session. A session starts when the ad rule or the skip rule matches,
 * and ends when neither has matched for [EngineConfig.adEndGraceMs], when the user leaves the app,
 * or on stop. Back-to-back ads inside the grace period share one session, so sound stays muted
 * between them.
 *
 * Sound rules:
 * - Kuro mutes only if the sound is not already muted at that moment.
 * - Kuro only unmutes sound that it muted itself.
 * - If the sound becomes unmuted during a session (the user pressed volume up), Kuro leaves
 *   that session alone and does not mute again until the next one.
 *
 * Skip: when the skip button appears, Kuro waits a random human-like delay
 * ([EngineConfig.skipDelayMinMs]..[EngineConfig.skipDelayMaxMs]), then taps it once if it is
 * still there. If it disappears first, nothing is tapped.
 *
 * @param restoredKuroMuted the persisted [kuroMuted] value from the last run, for crash recovery.
 * @param random source of the skip delay; pass a seeded one in tests.
 */
class AdEngine(
    private val rules: RuleSet,
    var config: EngineConfig = EngineConfig(),
    restoredKuroMuted: Boolean = false,
    private val random: Random = Random.Default,
) {
    /** True while sound is muted because of Kuro. Persist this after every decision. */
    var kuroMuted: Boolean = restoredKuroMuted
        private set

    /** True while an ad session is in progress. */
    var adActive: Boolean = false
        private set

    private var adLastSeenMs = 0L
    private var lastReadableMs = 0L
    private var userOverride = false // the user overrode muting for this session
    private var skipTapped = false // already tapped the skip button that is visible now
    private var skipDueAtMs: Long? = null // when to tap the visible skip button; null if not visible

    /**
     * Call once when the adapter starts. If a previous run muted the sound and never restored it
     * (for example it crashed), this returns [Action.Unmute].
     */
    fun recover(soundMuted: Boolean): Decision {
        if (!kuroMuted) return Decision.NONE
        kuroMuted = false
        return if (soundMuted) Decision(listOf(Action.Unmute), null) else Decision.NONE
    }

    fun process(input: Input): Decision = when (input) {
        is Input.Screen -> onScreen(input)
        is Input.AppLeft, is Input.Stop -> endSession()
    }

    private fun onScreen(input: Input.Screen): Decision {
        val app = rules.forPackage(input.packageName) ?: return endSession()
        val now = input.timeMs
        val root = input.root
        if (root == null) {
            if (!adActive) return Decision.NONE
            // Can't see the screen: keep state briefly, but never leave the phone muted for long.
            if (now - lastReadableMs >= config.unreadableTimeoutMs) return endSession()
            return Decision(emptyList(), minOf(now + config.recheckIntervalMs, lastReadableMs + config.unreadableTimeoutMs))
        }
        lastReadableMs = now

        val skipTarget = Matcher.findTapTarget(app.skipAvailable, root)
        val skipVisible = skipTarget != null || Matcher.matchesAny(app.skipAvailable, root)
        val adVisible = skipVisible || Matcher.matchesAny(app.adShowing, root)

        if (adVisible) {
            if (!adActive) {
                adActive = true
                userOverride = input.soundMuted // already muted by the user: stay out of it
            }
            adLastSeenMs = now
        } else if (adActive && now - adLastSeenMs >= config.adEndGraceMs) {
            return endSession()
        }
        if (!adActive) return Decision.NONE

        val actions = mutableListOf<Action>()

        // Sound.
        if (kuroMuted && !input.soundMuted) {
            kuroMuted = false // someone unmuted during the ad: respect it
            userOverride = true
        }
        if (config.muteEnabled && !userOverride && !kuroMuted && !input.soundMuted) {
            actions += Action.Mute
            kuroMuted = true
        } else if (!config.muteEnabled && kuroMuted) {
            actions += Action.Unmute
            kuroMuted = false
        }

        // Skip: once per appearance of the button, after a human-like delay.
        var skipDue: Long? = null
        if (!skipVisible) {
            skipTapped = false
            skipDueAtMs = null
        } else if (!skipTapped && config.skipEnabled) {
            val due = skipDueAtMs ?: (now + skipDelay()).also { skipDueAtMs = it }
            if (now >= due && skipTarget != null) {
                actions += Action.Tap(skipTarget.id) // id from this snapshot, so it points at the live node
                skipTapped = true
            } else if (now < due) {
                skipDue = due
            }
        }

        val nextCheck = now + config.recheckIntervalMs
        var recheckAt = if (adVisible) nextCheck else minOf(nextCheck, adLastSeenMs + config.adEndGraceMs)
        if (skipDue != null) recheckAt = minOf(recheckAt, skipDue)
        return Decision(actions, recheckAt)
    }

    private fun endSession(): Decision {
        val actions = if (kuroMuted) listOf(Action.Unmute) else emptyList()
        kuroMuted = false
        adActive = false
        userOverride = false
        skipTapped = false
        skipDueAtMs = null
        return Decision(actions, null)
    }

    private fun skipDelay(): Long {
        val min = config.skipDelayMinMs
        val max = config.skipDelayMaxMs
        return if (max <= min) min else random.nextLong(min, max + 1)
    }
}
