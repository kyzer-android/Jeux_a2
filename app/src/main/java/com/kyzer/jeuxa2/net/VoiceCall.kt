package com.kyzer.jeuxa2.net

/** Où en est l'appel : personne ne parle, j'ai demandé, l'autre demande, connexion en cours, on s'entend. */
enum class VoiceStep { OFF, ASKING, ASKED, JOINING, ON }

/** [silent] : j'ai coupé mon micro et le son. [peerSilent] : l'autre a fait pareil, il ne m'entend plus. */
data class VoiceState(val step: VoiceStep = VoiceStep.OFF, val silent: Boolean = false, val peerSilent: Boolean = false)

/** Le moteur audio : rejoint la salle du serveur d'appel. Il prévient par [VoiceCall.joined] et [VoiceCall.lost]. */
interface VoiceEngine {
    fun join(url: String, token: String)

    /** Coupe ou rétablit d'un coup le micro et le son reçu. */
    fun silence(on: Boolean)
    fun leave()
}

/**
 * L'appel audio pendant une partie en ligne. Les deux téléphones se mettent d'accord par de petits messages
 * relayés comme ceux du jeu, puis chacun demande au serveur un accès à la salle.
 * Tout se passe sur le thread principal.
 */
class VoiceCall(
    private val engine: VoiceEngine,
    /** Envoie un mot à l'autre téléphone. */
    private val say: (String) -> Unit,
    /** Demande au serveur l'accès à la salle ; la réponse arrive par [access] ou [denied]. */
    private val requestAccess: () -> Unit,
    private val later: (Long, () -> Unit) -> Unit,
    private val peerName: () -> String,
    private val notice: (String) -> Unit,
    private val onChange: (VoiceState) -> Unit,
) {
    var state = VoiceState()
        private set(value) {
            field = value
            onChange(value)
        }

    /** Change à chaque étape : un délai lancé pour une étape passée est ignoré. */
    private var attempt = 0
    private var retries = 0

    fun ask() {
        if (state.step != VoiceStep.OFF) return
        move(VoiceStep.ASKING)
        say(ASK)
        after(ASK_MS) {
            say(END)
            close()
            notice("${peerName()} n'a pas répondu à ta demande d'appel.")
        }
    }

    /** Retire ma demande avant la réponse. */
    fun cancel() {
        if (state.step != VoiceStep.ASKING) return
        say(END)
        close()
    }

    fun accept() {
        if (state.step != VoiceStep.ASKED) return
        say(YES)
        enter()
    }

    fun refuse() {
        if (state.step != VoiceStep.ASKED) return
        say(NO)
        close()
    }

    fun toggleSilence() {
        if (state.step != VoiceStep.ON && state.step != VoiceStep.JOINING) return
        state = state.copy(silent = !state.silent)
        engine.silence(state.silent)
        sayVolume()
    }

    /** Un mot de l'autre téléphone. */
    fun receive(word: String) {
        when (word) {
            ASK -> when (state.step) {
                VoiceStep.OFF -> move(VoiceStep.ASKED)
                // Les deux ont demandé en même temps : tout le monde est d'accord.
                VoiceStep.ASKING -> {
                    say(YES)
                    enter()
                }
                // Son app a redémarré pendant l'appel : il est toujours le bienvenu.
                VoiceStep.JOINING, VoiceStep.ON -> {
                    say(YES)
                    state = state.copy(peerSilent = false)
                    sayVolume()
                }
                VoiceStep.ASKED -> Unit
            }
            YES -> if (state.step == VoiceStep.ASKING) enter()
            NO -> if (state.step == VoiceStep.ASKING) {
                close()
                notice("${peerName()} ne veut pas parler pour le moment.")
            }
            END -> if (state.step != VoiceStep.OFF) close()
            SILENT, SOUND -> if (state.step == VoiceStep.JOINING || state.step == VoiceStep.ON) state = state.copy(peerSilent = word == SILENT)
        }
    }

    // ---------------------------------------------------------------- Réponses du serveur et du moteur

    fun access(url: String, token: String) {
        if (state.step == VoiceStep.JOINING) engine.join(url, token)
    }

    fun denied(why: String) {
        if (state.step != VoiceStep.JOINING) return
        say(END)
        close()
        notice(why)
    }

    fun joined() {
        if (state.step != VoiceStep.JOINING) return
        retries = 0
        move(VoiceStep.ON)
        engine.silence(state.silent)
        // L'autre a pu manquer le réglage pendant une coupure.
        sayVolume()
    }

    /** Connexion impossible ou perdue pour de bon : on réessaie quelques fois. */
    fun lost() {
        if (state.step != VoiceStep.JOINING && state.step != VoiceStep.ON) return
        engine.leave()
        if (++retries > MAX_RETRIES) {
            say(END)
            close()
            notice("L'appel n'a pas pu s'établir. La partie continue, tu peux réessayer.")
            return
        }
        move(VoiceStep.JOINING)
        after(RETRY_MS) { connect() }
    }

    /** Fin de la partie. */
    fun stop() {
        if (state.step != VoiceStep.OFF) close()
    }

    private fun enter() {
        retries = 0
        move(VoiceStep.JOINING)
        connect()
    }

    private fun connect() {
        // Ni accès ni connexion au bout d'un moment : on compte un échec. Armé avant la demande, dont la réponse le désarme.
        after(JOIN_MS) { lost() }
        requestAccess()
    }

    private fun close() {
        engine.leave()
        attempt++
        state = VoiceState()
    }

    private fun move(step: VoiceStep) {
        attempt++
        state = state.copy(step = step)
    }

    private fun sayVolume() = say(if (state.silent) SILENT else SOUND)

    private fun after(ms: Long, block: () -> Unit) {
        val mine = ++attempt
        later(ms) { if (mine == attempt) block() }
    }

    private companion object {
        const val ASK = "ask"
        const val YES = "yes"
        const val NO = "no"
        const val END = "end"
        const val SILENT = "silent"
        const val SOUND = "sound"
        const val ASK_MS = 30_000L
        const val JOIN_MS = 15_000L
        const val RETRY_MS = 2_000L
        const val MAX_RETRIES = 5
    }
}
