package com.kyzer.jeuxa2

import com.kyzer.jeuxa2.core.Opening
import com.kyzer.jeuxa2.ginrami.GinBot
import com.kyzer.jeuxa2.ginrami.GinRamiDef
import com.kyzer.jeuxa2.net.SessionState
import com.kyzer.jeuxa2.net.SoloSession
import com.kyzer.jeuxa2.scene.Arrival
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Arrivée du plateau au début d'une partie. */
class OpeningTest {
    @Test fun `chaque arrivee finit exactement en place`() {
        for (a in Arrival.entries) {
            assertEquals(Arrival.Pose(), a.pose(a.endAt.toFloat()))
            assertEquals(Arrival.Pose(), a.pose(1e6f))
            assertEquals("décor seul au début", 0f, a.pose(300f).alpha)
            // Le chrono attend au moins jusqu'à l'arrivée des cartes, rotation du téléphone comprise.
            assertTrue(a.readyAt + 500 <= Opening.MS)
        }
    }

    @Test fun `le mouvement est continu et reste dans l'ecran`() {
        for (a in Arrival.entries) {
            var before = a.pose(Arrival.ALONE_MS.toFloat())
            var t = Arrival.ALONE_MS + 16f
            while (t < a.endAt + 50) {
                val p = a.pose(t)
                val where = "$a à $t ms : $p"
                assertTrue(where, listOf(p.scale, p.squash, p.dy, p.turn, p.tilt, p.shake, p.spread).all { it.isFinite() })
                assertTrue(where, p.alpha in 0f..1f && p.shadow in 0f..1f && p.dust in 0f..1f && p.scale > 0f)
                assertTrue(where, p.tilt < 90f)
                assertTrue(where, abs(p.scale - before.scale) < .09f && abs(p.dy - before.dy) < 20f && abs(p.tilt - before.tilt) < 6f && abs(p.turn - before.turn) < 3f)
                before = p
                t += 16
            }
        }
    }

    @Test fun `le reflet ne passe qu'une fois le plateau pose`() {
        for (a in Arrival.entries) {
            assertEquals(null, a.shine(a.landedAt.toFloat()))
            assertTrue(a.shine(a.landedAt + 400f)!! in .3f..0.7f)
            assertEquals(null, a.shine(a.endAt.toFloat()))
        }
    }

    @Test fun `seul le premier tour d'une partie attend le plateau`() {
        val o = Opening()
        assertTrue(o.begins("partie 1", "tour 1"))
        assertFalse(o.begins("partie 1", "tour 1"))
        assertEquals(Opening.MS, o.extraMs("tour 1"))
        assertFalse(o.begins("partie 1", "tour 2"))
        assertEquals(0L, o.extraMs("tour 2"))
        assertEquals(0L, o.extraMs(null))
        assertTrue(o.begins("revanche", "tour 1"))
        assertEquals(Opening.MS, o.extraMs("tour 1"))
    }

    @Test fun `contre le bot, le chrono compte l'arrivee en plus de la distribution`() {
        var s: SessionState? = null
        val solo = SoloSession(GinRamiDef, GinBot, turnMs = 60_000) { s = it }
        val end = System.currentTimeMillis() + 3_000
        while (s !is SessionState.Playing && System.currentTimeMillis() < end) Thread.sleep(5)
        val clock = (s as SessionState.Playing).clock!!
        assertEquals(60_000L, clock.totalMs)
        assertTrue("${clock.leftMs}", clock.leftMs > 60_000 + Opening.MS)
        solo.stop()
    }
}
