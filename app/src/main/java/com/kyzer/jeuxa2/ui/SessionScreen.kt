package com.kyzer.jeuxa2.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.kyzer.jeuxa2.AppViewModel
import com.kyzer.jeuxa2.ginrami.GinRamiDef
import com.kyzer.jeuxa2.ginrami.GinView
import com.kyzer.jeuxa2.net.SessionState
import com.kyzer.jeuxa2.ramicube.RamiView
import com.kyzer.jeuxa2.ramicube.RamicubeDef
import com.kyzer.jeuxa2.scene.Tables

@Composable
fun SessionScreen(vm: AppViewModel) {
    val state by vm.session.collectAsState()
    var confirmLeave by remember { mutableStateOf(false) }
    val leave = { if (state is SessionState.Playing) confirmLeave = true else vm.home() }
    BackHandler(onBack = leave)

    when (val s = state) {
        null, SessionState.Connecting, SessionState.Waiting -> Page {
            Panel {
                Text("Installation de la table…", style = MaterialTheme.typography.headlineMedium)
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                GameButton("Annuler", Modifier.fillMaxWidth(), Tone.BLEU, onClick = vm::home)
            }
        }
        is SessionState.Ended -> Page {
            Panel {
                Text("Partie fermée", style = MaterialTheme.typography.headlineMedium)
                Text(s.reason)
                GameButton("Retour", Modifier.fillMaxWidth(), onClick = vm::home)
            }
        }
        is SessionState.Playing -> {
            GameWindow()
            when (s.gameId) {
                GinRamiDef.id -> {
                    GinTable(remember(s.view) { GinView.from(s.view) }, s, vm, leave)
                    VoiceLayer(vm, s.opponent)
                }
                RamicubeDef.id -> {
                    RamiTable(remember(s.view) { RamiView.from(s.view) }, s, vm, leave)
                    VoiceLayer(vm, s.opponent, VoiceSpot(62, 6, textAfter = true))
                }
                // Tous les autres jeux partagent le même écran.
                else -> Tables.find(s.gameId)?.let { layout ->
                    SceneTable(layout, s, vm, leave)
                    VoiceLayer(vm, s.opponent, VoiceSpot(62, 6, textAfter = true))
                }
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Quitter la partie ?") },
            text = {
                Text(
                    if ((state as? SessionState.Playing)?.solo == true) "Une partie contre le bot n'est pas gardée."
                    else "Elle est gardée sur le téléphone de celui qui a invité. Il pourra la reprendre en invitant à nouveau le même joueur."
                )
            },
            confirmButton = { TextButton({ confirmLeave = false; vm.home() }) { Text("Quitter") } },
            dismissButton = { TextButton({ confirmLeave = false }) { Text("Rester") } },
        )
    }
}

/** Pendant une partie : paysage, plein écran, écran allumé (une mise en veille couperait la connexion). */
@Composable
private fun GameWindow() {
    val view = LocalView.current
    DisposableEffect(view) {
        val activity = view.context as Activity
        val bars = WindowCompat.getInsetsController(activity.window, view)
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        view.keepScreenOn = true
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            view.keepScreenOn = false
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}
