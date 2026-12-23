package com.kyzer.jeuxa2.core

import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** État du chrono, à afficher : temps restant [leftMs] à l'instant [at] (horloge de ce téléphone). */
data class Clock(val leftMs: Long, val totalMs: Long, val running: Boolean, val at: Long = System.nanoTime()) {
    /** Temps restant maintenant, même si l'écran se dessine longtemps après la réception. */
    fun remaining() = if (running) (leftMs - (System.nanoTime() - at) / 1_000_000).coerceAtLeast(0) else leftMs

    /** Le même, arrêté là où il en est. */
    fun paused() = copy(leftMs = remaining(), running = false, at = System.nanoTime())
}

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

    /** Durée complète du tour en cours, distribution comprise. */
    private var fullMs = 0L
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
            fullMs = totalMs + introMs
            leftMs = fullMs
        }
        if (turnKey != null && run) start() else stop()
    }

    /** Rend du temps au joueur, sans dépasser un tour complet : celui d'une coupure repérée après coup. */
    fun refund(ms: Long) {
        if (turn != null && pending == null) leftMs = (leftMs + ms).coerceAtMost(fullMs)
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
