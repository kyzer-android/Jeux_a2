package com.kyzer.jeuxa2.net

import com.kyzer.jeuxa2.core.Bot
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.Opening
import com.kyzer.jeuxa2.core.TurnClock
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit

/** Partie contre le bot, sans réseau ni sauvegarde. Le bot est le joueur 1. */
class SoloSession(
    private val def: GameDef,
    private val bot: Bot,
    turnMs: Long = 0,
    target: Int = def.defaultTarget,
    /** Temps de réflexion affiché, pour qu'on puisse suivre ce que fait le bot. */
    private val delayMs: Long = 900,
    private val onState: (SessionState) -> Unit,
) : Session {
    private val exec = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "jeux-solo").apply { isDaemon = true } }
    private val game = def.create(target)
    private var paused = false
    private var menu = false
    private val opening = Opening()
    private val clock = TurnClock(exec, turnMs) {
        game.playForTimeout()
        publish()
    }

    init {
        exec.execute { publish() }
    }

    override fun act(action: JSONObject) {
        try {
            // Un coup refusé ne change rien : inutile de relancer le bot.
            exec.execute { if (game.act(0, action)) publish() }
        } catch (_: RejectedExecutionException) {
            // Partie quittée.
        }
    }

    override fun stop() {
        exec.shutdownNow()
    }

    override fun setPaused(paused: Boolean) {
        try {
            exec.execute {
                this.paused = paused
                show()
            }
        } catch (_: RejectedExecutionException) {
        }
    }

    override fun setMenu(open: Boolean) {
        try {
            exec.execute {
                menu = open
                show()
            }
        } catch (_: RejectedExecutionException) {
        }
    }

    private fun show() {
        // Le menu n'arrête que mon chrono : pendant son tour, le bot joue normalement.
        val reading = menu && 0 in game.awaited
        clock.update(game.turnKey, run = !paused && !reading, introMs = game.introMs + opening.extraMs(game.turnKey))
        onState(SessionState.Playing(def.id, "Bot", BOT_AVATAR, connected = true, view = game.viewFor(0), clock = clock.snapshot(), solo = true))
    }

    private fun publish() {
        val begins = opening.begins(game.viewFor(0).optString("match"), game.turnKey)
        show()
        val move = bot.play(game.viewFor(1)) ?: return
        // Le bot attend l'arrivée du plateau et la fin de la distribution (sauf dans les tests, où il joue sans délai).
        val wait = if (delayMs > 0) delayMs + game.introMs + (if (begins) Opening.MS else 0) else 0
        try {
            exec.schedule({ if (game.act(1, move)) publish() }, wait, TimeUnit.MILLISECONDS)
        } catch (_: RejectedExecutionException) {
        }
    }

    private companion object {
        const val BOT_AVATAR = "robot"
    }
}
