package com.kyzer.jeuxa2.audio

import android.content.Context
import com.kyzer.jeuxa2.net.VoiceEngine
import com.twilio.audioswitch.AudioDevice
import io.livekit.android.AudioOptions
import io.livekit.android.LiveKit
import io.livekit.android.LiveKitOverrides
import io.livekit.android.audio.AudioSwitchHandler
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import io.livekit.android.room.track.RemoteAudioTrack
import io.livekit.android.room.track.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Le son de l'appel, par le même serveur LiveKit que one2one, sans vidéo.
 * Android choisit la sortie : casque Bluetooth ou filaire s'il y en a un, sinon le haut-parleur,
 * et il en change tout seul quand on branche ou débranche un casque.
 */
class LiveKitVoice(context: Context, private val onJoined: () -> Unit, private val onLost: () -> Unit) : VoiceEngine {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val microphone = Mutex()
    private var room: Room? = null
    private var silent = false

    override fun join(url: String, token: String) {
        leave()
        val audio = AudioSwitchHandler(app).apply {
            preferredDeviceList = listOf(
                AudioDevice.BluetoothHeadset::class.java,
                AudioDevice.WiredHeadset::class.java,
                AudioDevice.Speakerphone::class.java,
                AudioDevice.Earpiece::class.java,
            )
        }
        // Une salle neuve à chaque connexion : plus fiable que de réutiliser la même.
        val r = LiveKit.create(app, overrides = LiveKitOverrides(audioOptions = AudioOptions(audioHandler = audio)))
        room = r
        scope.launch {
            r.events.collect { event ->
                if (room !== r) return@collect
                when (event) {
                    is RoomEvent.TrackSubscribed -> applyVolume(r)
                    is RoomEvent.Disconnected -> onLost()
                    else -> Unit
                }
            }
        }
        scope.launch {
            try {
                r.connect(url, token)
                applyMicrophone(r)
                applyVolume(r)
                if (room === r) onJoined()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (room === r) onLost()
            }
        }
    }

    override fun silence(on: Boolean) {
        silent = on
        val r = room ?: return
        applyVolume(r)
        scope.launch { runCatching { applyMicrophone(r) } }
    }

    override fun leave() {
        val r = room ?: return
        room = null
        // Seuls les travaux de cette salle tournent ici : il n'y en a jamais deux à la fois.
        scope.coroutineContext[Job]?.cancelChildren()
        runCatching { r.disconnect() }
        runCatching { r.release() }
    }

    /** Un seul réglage à la fois, toujours le dernier demandé. */
    private suspend fun applyMicrophone(r: Room) = microphone.withLock { r.localParticipant.setMicrophoneEnabled(!silent) }

    private fun applyVolume(r: Room) {
        for (p in r.remoteParticipants.values) {
            (p.getTrackPublication(Track.Source.MICROPHONE)?.track as? RemoteAudioTrack)?.setVolume(if (silent) 0.0 else 1.0)
        }
    }
}
