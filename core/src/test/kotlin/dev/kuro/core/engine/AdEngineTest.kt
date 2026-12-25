package dev.kuro.core.engine

import dev.kuro.core.Screens
import dev.kuro.core.Screens.PKG
import dev.kuro.core.engine.Action.Mute
import dev.kuro.core.engine.Action.Tap
import dev.kuro.core.engine.Action.Unmute
import dev.kuro.core.exampleRules
import dev.kuro.core.snapshot.UiNode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AdEngineTest {

    /** Feeds the engine and tracks the sound state the way a real device would. */
    private class Driver(config: EngineConfig = EngineConfig(), restoredKuroMuted: Boolean = false) {
        val engine = AdEngine(exampleRules(), config, restoredKuroMuted)
        var soundMuted = false
        val log = mutableListOf<Action>()

        fun screen(timeMs: Long, root: UiNode?, pkg: String = PKG): Decision =
            apply(engine.process(Input.Screen(timeMs, pkg, root, soundMuted)))

        fun leave(timeMs: Long) = apply(engine.process(Input.AppLeft(timeMs)))
        fun stop(timeMs: Long) = apply(engine.process(Input.Stop(timeMs)))

        fun apply(decision: Decision): Decision {
            for (action in decision.actions) {
                log += action
                when (action) {
                    Mute -> soundMuted = true
                    Unmute -> soundMuted = false
                    is Tap -> Unit
                }
            }
            return decision
        }
    }

    @Test
    fun `no ad, no actions and no timer`() {
        val d = Driver()
        val decision = d.screen(0, Screens.video())
        assertEquals(Decision.NONE, decision)
        assertFalse(d.engine.adActive)
    }

    @Test
    fun `unskippable ad is muted, never tapped, and unmuted after it ends`() {
        val d = Driver()
        assertEquals(listOf(Mute), d.screen(0, Screens.ad()).actions)
        for (t in 1_000L..15_000L step 1_000) {
            assertEquals(emptyList<Action>(), d.screen(t, Screens.ad()).actions)
        }
        // Ad disappears: wait out the grace period before restoring sound.
        assertEquals(emptyList<Action>(), d.screen(15_500, Screens.video()).actions)
        assertEquals(listOf(Unmute), d.screen(16_000, Screens.video()).actions)

        assertEquals(listOf(Mute, Unmute), d.log)
        assertFalse(d.soundMuted)
        assertFalse(d.engine.kuroMuted)
    }

    @Test
    fun `ad that becomes skippable is tapped once on the clickable container`() {
        val d = Driver()
        assertEquals(listOf(Mute), d.screen(0, Screens.ad()).actions)
        assertEquals(emptyList<Action>(), d.screen(2_000, Screens.ad()).actions)

        val withSkip = Screens.adWithSkip()
        assertEquals(listOf(Tap(Screens.skipContainerId(withSkip))), d.screen(5_000, withSkip).actions)
        // Button still on screen: no second tap.
        assertEquals(emptyList<Action>(), d.screen(5_200, Screens.adWithSkip()).actions)
        assertEquals(emptyList<Action>(), d.screen(5_400, Screens.adWithSkip()).actions)

        d.screen(5_600, Screens.video())
        assertEquals(listOf(Unmute), d.screen(6_600, Screens.video()).actions)
        assertEquals(1, d.log.count { it is Tap })
    }

    @Test
    fun `back-to-back ads keep sound muted and tap each skip button once`() {
        val d = Driver()
        d.screen(0, Screens.ad())
        d.screen(5_000, Screens.adWithSkip()) // tap 1
        d.screen(5_300, Screens.video()) // gap between ads, shorter than the grace period
        d.screen(5_700, Screens.ad()) // second ad
        d.screen(9_000, Screens.adWithSkip()) // tap 2: a new appearance
        d.screen(9_100, Screens.adWithSkip())
        d.screen(9_500, Screens.video())
        d.screen(10_500, Screens.video())

        assertEquals(listOf(Mute::class, Tap::class, Tap::class, Unmute::class), d.log.map { it::class })
        assertFalse(d.soundMuted)
    }

    @Test
    fun `skip button flicker within one ad counts as a new appearance`() {
        val d = Driver()
        d.screen(0, Screens.adWithSkip())
        d.screen(200, Screens.ad())
        d.screen(400, Screens.adWithSkip())
        assertEquals(2, d.log.count { it is Tap })
    }

    @Test
    fun `leaving the app mid-ad restores sound at once`() {
        val d = Driver()
        d.screen(0, Screens.ad())
        assertEquals(listOf(Unmute), d.leave(300).actions)
        assertFalse(d.engine.adActive)
        assertFalse(d.soundMuted)
        // Coming back to a normal video does nothing.
        assertEquals(Decision.NONE, d.screen(1_000, Screens.video()))
    }

    @Test
    fun `a screen from an app without rules counts as leaving`() {
        val d = Driver()
        d.screen(0, Screens.ad())
        assertEquals(listOf(Unmute), d.screen(300, Screens.ad(), pkg = "com.other.app").actions)
    }

    @Test
    fun `stopping mid-ad restores sound`() {
        val d = Driver()
        d.screen(0, Screens.ad())
        assertEquals(listOf(Unmute), d.stop(100).actions)
        assertEquals(Decision.NONE, d.stop(200))
    }

    @Test
    fun `sound already muted by the user is never touched`() {
        val d = Driver()
        d.soundMuted = true
        d.screen(0, Screens.ad())
        d.screen(3_000, Screens.adWithSkip())
        d.screen(3_500, Screens.video())
        d.screen(4_500, Screens.video())
        d.leave(5_000)

        assertTrue(d.log.none { it == Mute || it == Unmute }, "log: ${d.log}")
        assertEquals(1, d.log.count { it is Tap }) // skipping still works
        assertTrue(d.soundMuted)
    }

    @Test
    fun `user who unmutes during an ad that started muted is not muted again`() {
        val d = Driver()
        d.soundMuted = true
        d.screen(0, Screens.ad())
        d.soundMuted = false // user turned sound on mid-ad
        d.screen(1_000, Screens.ad())
        d.screen(2_000, Screens.ad())
        assertTrue(d.log.isEmpty(), "log: ${d.log}")
    }

    @Test
    fun `user who unmutes during an ad Kuro muted keeps their sound`() {
        val d = Driver()
        d.screen(0, Screens.ad())
        d.soundMuted = false // volume key pressed
        d.screen(1_000, Screens.ad())
        d.screen(2_000, Screens.ad())
        assertFalse(d.engine.kuroMuted)
        d.screen(2_500, Screens.video())
        d.screen(3_500, Screens.video())
        assertEquals(listOf(Mute), d.log) // no second mute, and no unmute of the user's sound

        // The next ad session is muted normally.
        d.screen(10_000, Screens.ad())
        assertEquals(listOf(Mute, Mute), d.log)
    }

    @Test
    fun `turning mute off mid-ad restores sound and turning it on mutes`() {
        val d = Driver()
        d.screen(0, Screens.ad())
        d.engine.config = d.engine.config.copy(muteEnabled = false)
        assertEquals(listOf(Unmute), d.screen(500, Screens.ad()).actions)
        d.engine.config = d.engine.config.copy(muteEnabled = true)
        assertEquals(listOf(Mute), d.screen(1_000, Screens.ad()).actions)
    }

    @Test
    fun `mute disabled still skips, skip disabled still mutes`() {
        val noMute = Driver(EngineConfig(muteEnabled = false))
        noMute.screen(0, Screens.adWithSkip())
        assertEquals(listOf(Tap::class), noMute.log.map { it::class })

        val noSkip = Driver(EngineConfig(skipEnabled = false))
        noSkip.screen(0, Screens.adWithSkip())
        assertEquals(listOf(Mute), noSkip.log)
    }

    @Test
    fun `ad detected by content description alone`() {
        val root = UiNode(
            id = 0,
            children = listOf(UiNode(id = 1, className = "android.widget.TextView", contentDescription = "sponsored · 0:15")),
        )
        assertEquals(listOf(Mute), Driver().screen(0, root).actions)
    }

    @Test
    fun `recheck is requested only while an ad is active`() {
        val d = Driver()
        assertNull(d.screen(0, Screens.video()).recheckAtMs)
        assertEquals(1_000L, d.screen(0, Screens.ad()).recheckAtMs)
        assertEquals(5_000L, d.screen(4_000, Screens.ad()).recheckAtMs)
        // In the grace period the recheck lands on the moment the ad would count as over.
        val grace = Driver(EngineConfig(adEndGraceMs = 1_000, recheckIntervalMs = 5_000))
        grace.screen(0, Screens.ad())
        assertEquals(1_000L, grace.screen(200, Screens.video()).recheckAtMs)
        assertNull(grace.screen(1_000, Screens.video()).recheckAtMs)
    }

    @Test
    fun `unreadable tree keeps state and asks for a retry`() {
        val d = Driver()
        d.screen(0, Screens.ad())
        val decision = d.screen(500, null)
        assertEquals(emptyList<Action>(), decision.actions)
        assertEquals(1_500L, decision.recheckAtMs)
        assertTrue(d.engine.adActive)
        assertNull(Driver().screen(0, null).recheckAtMs)
    }

    @Test
    fun `recovery after a crash restores sound Kuro left muted`() {
        val d = Driver(restoredKuroMuted = true)
        d.soundMuted = true
        assertEquals(listOf(Unmute), d.apply(d.engine.recover(soundMuted = true)).actions)
        assertFalse(d.engine.kuroMuted)
        assertEquals(Decision.NONE, d.engine.recover(soundMuted = false))
    }

    @Test
    fun `recovery does nothing if the sound was already restored`() {
        val d = Driver(restoredKuroMuted = true)
        assertEquals(Decision.NONE, d.engine.recover(soundMuted = false))
        assertFalse(d.engine.kuroMuted)
    }

    @Test
    fun `kuroMuted tracks what to persist`() {
        val d = Driver()
        d.screen(0, Screens.ad())
        assertTrue(d.engine.kuroMuted)
        d.leave(100)
        assertFalse(d.engine.kuroMuted)
    }
}
