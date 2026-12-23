package com.kyzer.jeuxa2.core

import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** État du chrono, à afficher : temps restant au moment de l'envoi. */
data class Clock(val leftMs: Long, val totalMs: Long, val running: Boolean)

/**
 * Chronomètre d'un tour. Il vit là où vit la partie, sur le même thread qu'elle :
 * un téléphone ne peut donc pas tricher sur le temps de l'autre.
 */
class TurnClock(
    private val exec: ScheduledExecutorService,
    /** 0 = pas de limite. */
    private val totalMs: Long,
    private val onExpire: () -> Unit,
) {
    private var turn: String? = null
    private var leftMs = 0L
    private var startedAt = 0L
    private var pending: ScheduledFuture<*>? = null

    /**
     * À appeler après chaque changement. [turnKey] change à chaque tour ; null = personne ne joue.
     * [introMs] s'ajoute au premier départ du tour : l'écran montre un cadran plein pendant ce temps.
     */
    fun update(turnKey: String?, run: Boolean, introMs: Long = 0) {
        if (totalMs <= 0) return
        if (turnKey != turn) {
            stop()
            turn = turnKey
            leftMs = totalMs + introMs
        }
        if (turnKey != null && run) start() else stop()
    }

    fun snapshot(): Clock? =
        if (totalMs <= 0 || turn == null) null else Clock(remaining(), totalMs, pending != null)

    private fun remaining() =
        if (pending == null) leftMs else (leftMs - (now() - startedAt)).coerceAtLeast(0)

    private fun start() {
        if (pending != null) return
        startedAt = now()
        val expected = turn
        try {
            // Petite marge : un coup joué à la dernière seconde a le temps d'arriver.
            pending = exec.schedule({ if (turn == expected && pending != null) expire() }, leftMs + GRACE_MS, TimeUnit.MILLISECONDS)
        } catch (_: RejectedExecutionException) {
            // Partie quittée.
        }
    }

    private fun stop() {
        leftMs = remaining()
        pending?.cancel(false)
        pending = null
    }

    private fun expire() {
        pending = null
        leftMs = 0
        onExpire()
    }

    private fun now() = System.nanoTime() / 1_000_000

    private companion object {
        const val GRACE_MS = 600L
    }
}
