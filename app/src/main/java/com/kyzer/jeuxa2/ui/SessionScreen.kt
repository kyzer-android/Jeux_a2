package com.kyzer.jeuxa2.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
            val spot = if (s.gameId == GinRamiDef.id) null else VoiceSpot(62, 6, textAfter = true)
            GameBoard(s, vm, over = {
                if (spot == null) VoiceLayer(vm, s.opponent) else VoiceLayer(vm, s.opponent, spot)
                // Au gin rami, l'adversaire occupe déjà le haut de l'écran.
                if (s.opponentInMenu && s.connected) MenuNotice(s.opponent, if (s.gameId == GinRamiDef.id) 84 else 4)
            }) {
                when (s.gameId) {
                    GinRamiDef.id -> GinTable(remember(s.view) { GinView.from(s.view) }, s, vm, leave)
                    RamicubeDef.id -> RamiTable(remember(s.view) { RamiView.from(s.view) }, s, vm, leave)
                    // Tous les autres jeux partagent le même écran.
                    else -> Tables.find(s.gameId)?.let { SceneTable(it, s, vm, leave) }
                }
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Quitter la partie ?") },
            text = {
                val playing = state as? SessionState.Playing
                Text(
                    when {
                        playing?.solo != true -> "Elle est gardée sur le téléphone de celui qui a invité. Il pourra la reprendre en invitant à nouveau le même joueur."
                        playing.view.optString("phase") == "MATCH_OVER" -> "Elle est terminée."
                        else -> "Elle est gardée sur ce téléphone. Tu la retrouveras en touchant ${playing.opponent} à l'accueil."
                    }
                )
            },
            confirmButton = { TextButton({ confirmLeave = false; vm.home() }) { Text("Quitter") } },
            dismissButton = { TextButton({ confirmLeave = false }) { Text("Rester") } },
        )
    }
}

/** Explique à l'autre joueur pourquoi le chrono est arrêté. */
@Composable
private fun MenuNotice(opponent: String, y: Int) = StageLayer {
    Text(
        "$opponent est dans le menu : le chrono est en pause",
        Modifier.align(Alignment.TopCenter).offset(y = y.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Panneau)
            .border(1.dp, Palette.Bord, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 4.dp),
        fontSize = 13.sp, lineHeight = 16.sp,
    )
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
