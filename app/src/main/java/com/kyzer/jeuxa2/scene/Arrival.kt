package com.kyzer.jeuxa2.scene

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/** Façon dont le plateau arrive au début d'une partie, tirée au hasard. */
enum class Arrival(private val moveMs: Int) {
    /** Il tombe du ciel, se pose lourdement et rebondit. */
    FALL(900),

    /** Il surgit du décor, tout petit au loin, et dépasse un peu sa taille. */
    ZOOM(1_250),

    /** Couché en bas de l'écran, il se redresse face au joueur. */
    RISE(1_400);

    /** Instant où le plateau est en place, en ms depuis l'apparition du décor. */
    val landedAt get() = ALONE_MS + moveMs

    /** Les cartes et les boutons arrivent alors. */
    val readyAt get() = landedAt + 300

    /** Tout est immobile, reflet compris. */
    val endAt get() = landedAt + 900

    /**
     * Position du plateau à l'instant [t], en ms. À [endAt] et après, il est exactement à sa place.
     * [dy] en dp de la scène, [turn] et [tilt] en degrés, [shake] : secousse verticale du décor, en dp.
     */
    fun pose(t: Float): Pose {
        if (t >= endAt) return Pose()
        if (t < ALONE_MS) return Pose(alpha = 0f, shadow = 0f)
        val q = ((t - ALONE_MS) / moveMs).coerceIn(0f, 1f)
        val after = (t - landedAt) / 1_000f
        // Les mouvements d'après la pose s'éteignent tout à fait avant la fin.
        val fade = if (after <= 0) 0f else (1 - after / .9f).coerceIn(0f, 1f)
        return when (this) {
            FALL -> if (after < 0) {
                val x = q.pow(2.6f)
                Pose(2.15f - 1.15f * x, dy = -250 * (1 - x), alpha = (q * 6).coerceAtMost(1f), shadow = .3f + .7f * x, spread = 1.25f - .25f * x)
            } else {
                val b = exp(-after * 7) * cos(after * 21) * fade
                Pose(1 + .022f * b, squash = 1 - .045f * b, dy = -2 * b, shake = exp(-after * 10) * sin(after * 55) * 5 * fade, dust = (after / .8f).coerceAtMost(1f))
            }
            ZOOM -> {
                val x = overshoot(q.pow(1.4f))
                val rest = (1 - x).coerceIn(0f, 1f)
                Pose(x.coerceAtLeast(.02f), dy = -30 * rest, turn = -26 * rest, alpha = (q * 7).coerceAtMost(1f), shadow = x.coerceIn(0f, 1f), spread = x.coerceAtLeast(.05f))
            }
            RISE -> {
                val x = if (q < .5f) 4 * q * q * q else 1 - (2 - 2 * q).pow(3) / 2
                val sway = if (after <= 0) 0f else exp(-after * 5) * sin(after * 13) * 2.2f * fade
                Pose(dy = 215 * (1 - x), tilt = 86 * (1 - x) + sway, alpha = (q * 5).coerceAtMost(1f), shadow = x)
            }
        }
    }

    /** Avancée du reflet doré sur le plateau posé, de 0 à 1 ; null quand il n'y en a pas. */
    fun shine(t: Float): Float? = ((t - landedAt - 40) / 760).takeIf { it > 0 && it < 1 }

    private fun overshoot(x: Float): Float {
        val u = x - 1
        return 1 + 2.45f * u * u * u + 1.45f * u * u
    }

    data class Pose(
        val scale: Float = 1f, val squash: Float = 1f, val dy: Float = 0f, val turn: Float = 0f, val tilt: Float = 0f, val alpha: Float = 1f,
        /** Ombre portée : sa force, puis sa taille. */
        val shadow: Float = 1f, val spread: Float = 1f,
        val shake: Float = 0f,
        /** Nuage de poussière au moment du choc, de 0 (rien) à 1 (dissipé). */
        val dust: Float = 0f,
    )

    companion object {
        /** Le décor se montre d'abord seul. */
        const val ALONE_MS = 700
        const val FULL_CIRCLE = 2 * PI.toFloat()
    }
}
