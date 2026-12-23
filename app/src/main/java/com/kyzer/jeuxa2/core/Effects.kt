package com.kyzer.jeuxa2.core

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.VibrationEffect
import android.os.Vibrator
import com.kyzer.jeuxa2.R
import kotlinx.coroutines.flow.MutableStateFlow

enum class Sfx(val res: Int) {
    CARD(R.raw.carte),
    TICK(R.raw.tic),
    KNOCK(R.raw.frappe),
    MY_TURN(R.raw.tour),
    WIN(R.raw.gagne),
    LOSE(R.raw.perdu),
}

/** Sons et vibrations, chacun désactivable. */
class Effects(context: Context, private val storage: Storage) {
    val sound = MutableStateFlow(storage.sound)
    val vibration = MutableStateFlow(storage.vibration)

    private val vibrator = context.getSystemService(Vibrator::class.java)
    private val pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val ids = Sfx.entries.associateWith { pool.load(context, it.res, 1) }

    fun play(s: Sfx) {
        if (sound.value) pool.play(ids.getValue(s), 1f, 1f, 1, 0, 1f)
    }

    fun buzz() {
        if (vibration.value && vibrator?.hasVibrator() == true) {
            vibrator.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    fun toggleSound() {
        sound.value = !sound.value
        storage.sound = sound.value
    }

    fun toggleVibration() {
        vibration.value = !vibration.value
        storage.vibration = vibration.value
    }
}
