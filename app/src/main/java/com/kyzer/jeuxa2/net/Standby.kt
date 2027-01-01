package com.kyzer.jeuxa2.net

/**
 * Pendant une partie à deux, coupe les connexions quand l'app a quitté l'écran depuis un moment. Sans ça, elles
 * empêcheraient le téléphone verrouillé de dormir. Tout se passe sur le thread principal.
 */
class Standby(
    /** Le délai est gelé si le téléphone s'endort avant : la coupure arrive alors plus tard, sans le réveiller. */
    private val later: (Long, () -> Unit) -> Unit,
    private val onSleep: () -> Unit,
    private val onWake: () -> Unit,
) {
    private var hidden = false
    private var talking = false
    private var asleep = false

    /** Change à chaque étape : un délai lancé pour une étape passée est ignoré. */
    private var attempt = 0

    /** L'app quitte l'écran. */
    fun hide() {
        hidden = true
        arm()
    }

    /** L'app revient à l'écran. */
    fun show() {
        hidden = false
        attempt++
        if (!asleep) return
        asleep = false
        onWake()
    }

    /** Un appel audio commence ou se termine : rien n'est coupé avant sa fin. */
    fun talk(on: Boolean) {
        if (on == talking) return
        talking = on
        arm()
    }

    private fun arm() {
        val mine = ++attempt
        if (!hidden || talking || asleep) return
        later(WAIT_MS) {
            if (mine == attempt) {
                asleep = true
                onSleep()
            }
        }
    }

    companion object {
        /** Assez pour regarder un message sans perdre la connexion. */
        const val WAIT_MS = 120_000L
    }
}
