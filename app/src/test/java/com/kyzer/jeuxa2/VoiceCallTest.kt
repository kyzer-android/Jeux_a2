package com.kyzer.jeuxa2

import com.kyzer.jeuxa2.net.VoiceCall
import com.kyzer.jeuxa2.net.VoiceEngine
import com.kyzer.jeuxa2.net.VoiceStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deux telephones qui se mettent d'accord pour parler, avec un faux moteur audio et une horloge a la main. */
class VoiceCallTest {
    private var now = 0L
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private fun pass(ms: Long) {
        val end = now + ms
        while (true) {
            val next = timers.filter { it.first <= end }.minByOrNull { it.first } ?: break
            timers.remove(next)
            now = next.first
            next.second()
        }
        now = end
    }

    private inner class Phone(name: String) : VoiceEngine {
        lateinit var other: Phone
        var joins = 0
        var inside = false
        var quiet = false
        var works = true
        var asked = 0
        var linked = true
        val notices = mutableListOf<String>()
        val call: VoiceCall = VoiceCall(
            this, say = { if (linked) other.call.receive(it) }, requestAccess = { asked++; server(this) },
            later = { ms, block -> timers += (now + ms) to block }, peerName = { name }, notice = { notices += it }, onChange = {},
        )

        override fun join(url: String, token: String) {
            joins++
            if (works) { inside = true; call.joined() } else call.lost()
        }
        override fun silence(on: Boolean) { quiet = on }
        override fun leave() { inside = false }
    }

    private var server: (Phone) -> Unit = { it.call.access("wss://x", "jeton") }
    private val a = Phone("Bob")
    private val b = Phone("Alice")
    init { a.other = b; b.other = a }

    @Test fun `demander, accepter, tout couper, retablir`() {
        a.call.ask()
        assertEquals(VoiceStep.ASKING, a.call.state.step)
        assertEquals(VoiceStep.ASKED, b.call.state.step)
        b.call.accept()
        assertTrue(a.inside && b.inside)
        assertEquals(listOf(VoiceStep.ON, VoiceStep.ON), listOf(a.call.state.step, b.call.state.step))
        a.call.toggleSilence()
        assertTrue(a.quiet && !b.quiet)
        assertTrue(b.call.state.peerSilent)
        a.call.toggleSilence()
        assertTrue(!a.quiet && !b.call.state.peerSilent)
        a.call.stop()
        assertTrue(!a.inside)
        // Aucun vieux delai ne coupe un appel en cours.
        pass(120_000)
        assertEquals(VoiceStep.ON, b.call.state.step)
    }

    @Test fun `refus, annulation, absence de reponse`() {
        a.call.ask(); b.call.refuse()
        assertEquals(listOf(VoiceStep.OFF, VoiceStep.OFF), listOf(a.call.state.step, b.call.state.step))
        assertEquals("Bob ne veut pas parler pour le moment.", a.notices.single())
        a.call.ask(); a.call.cancel()
        assertEquals(VoiceStep.OFF, b.call.state.step)
        a.call.ask(); pass(31_000)
        assertEquals(listOf(VoiceStep.OFF, VoiceStep.OFF), listOf(a.call.state.step, b.call.state.step))
        assertEquals(2, a.notices.size)
        assertEquals(0, a.joins + b.joins)
    }

    @Test fun `demandes croisees`() {
        b.linked = false; b.call.ask(); b.linked = true
        a.call.ask()
        assertTrue(a.inside && b.inside)
    }

    @Test fun `serveur d'appel en panne puis revenu`() {
        a.works = false
        a.call.ask(); b.call.accept()
        assertEquals(VoiceStep.JOINING, a.call.state.step)
        pass(2_500)
        a.works = true
        pass(2_500)
        assertEquals(VoiceStep.ON, a.call.state.step)
        // Coupure en cours d'appel : on revient tout seul, avec le meme reglage.
        a.call.toggleSilence(); a.call.lost(); pass(2_500)
        assertTrue(a.inside && a.quiet && b.call.state.peerSilent)
        // Panne definitive : on abandonne, des deux cotes.
        a.works = false; a.call.lost(); pass(60_000)
        assertEquals(listOf(VoiceStep.OFF, VoiceStep.OFF), listOf(a.call.state.step, b.call.state.step))
        assertEquals(1, a.notices.size)
    }

    @Test fun `serveur muet ou sans appel`() {
        server = {}
        a.call.ask(); b.call.accept(); pass(200_000)
        assertEquals(VoiceStep.OFF, a.call.state.step)
        server = { it.call.denied("non") }
        a.call.ask(); b.call.accept()
        assertEquals(listOf(VoiceStep.OFF, VoiceStep.OFF), listOf(a.call.state.step, b.call.state.step))
    }
}
