package com.kyzer.jeuxa2.net

import com.kyzer.jeuxa2.core.Bot
import com.kyzer.jeuxa2.core.GameDef
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit

/** Partie contre le bot, sans réseau ni sauvegarde. Le bot est le joueur 1. */
class SoloSession(
    private val def: GameDef,
    private val bot: Bot,
    /** Temps de réflexion affiché, pour qu'on puisse suivre ce que fait le bot. */
    private val delayMs: Long = 900,
    private val onState: (SessionState) -> Unit,
) : Session {
    private val exec = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "jeux-solo").apply { isDaemon = true } }
    private val game = def.create()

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

    private fun publish() {
        onState(SessionState.Playing(def.id, "Bot", connected = true, view = game.viewFor(0), solo = true))
        val move = bot.play(game.viewFor(1)) ?: return
        try {
            exec.schedule({ if (game.act(1, move)) publish() }, delayMs, TimeUnit.MILLISECONDS)
        } catch (_: RejectedExecutionException) {
        }
    }
}
