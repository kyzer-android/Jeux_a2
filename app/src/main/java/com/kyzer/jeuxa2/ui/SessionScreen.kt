package com.kyzer.jeuxa2.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import com.kyzer.jeuxa2.AppViewModel
import com.kyzer.jeuxa2.ginrami.GinRamiDef
import com.kyzer.jeuxa2.ginrami.GinView
import com.kyzer.jeuxa2.net.Lan
import com.kyzer.jeuxa2.net.Protocol
import com.kyzer.jeuxa2.net.SessionState

@Composable
fun SessionScreen(vm: AppViewModel) {
    val state by vm.session.collectAsState()
    var confirmLeave by remember { mutableStateOf(false) }
    val leave = { if (state is SessionState.Playing) confirmLeave = true else vm.home() }

    // L'écran reste allumé : une mise en veille couperait la connexion.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    BackHandler(onBack = leave)

    when (val s = state) {
        null, SessionState.Connecting -> Message("Connexion…", vm::home) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        }
        is SessionState.Waiting -> Message("En attente de l'autre joueur", vm::home) {
            Text("Sur son téléphone : Rejoindre une partie. La tienne doit apparaître dans la liste.")
            val ip = remember { Lan.localIp() }
            if (ip == null) {
                Text(
                    "Ce téléphone n'est connecté à aucun Wi-Fi. Connecte-le, ou active le partage de connexion, puis recommence.",
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                Text("Si elle n'apparaît pas, l'adresse à saisir est :", color = Palette.Discret)
                Text(
                    if (s.port == Protocol.PORT) ip else "$ip:${s.port}",
                    style = MaterialTheme.typography.headlineMedium, color = Palette.Safran,
                )
            }
        }
        is SessionState.Ended -> Message("Partie fermée", vm::home, "Retour") { Text(s.reason) }
        is SessionState.Playing -> when (s.gameId) {
            GinRamiDef.id -> GinTable(remember(s.view) { GinView.from(s.view) }, s.opponent, s.connected, vm::act, leave)
            else -> Message("Jeu inconnu", vm::home, "Retour") { Text("Mets l'app à jour pour jouer à ce jeu.") }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Quitter la partie ?") },
            text = {
                Text(
                    if ((state as? SessionState.Playing)?.solo == true) "Une partie contre le bot n'est pas gardée."
                    else "Elle est gardée sur le téléphone de celui qui l'a créée. Il pourra la reprendre, et l'autre la rejoindre."
                )
            },
            confirmButton = { TextButton({ confirmLeave = false; vm.home() }) { Text("Quitter") } },
            dismissButton = { TextButton({ confirmLeave = false }) { Text("Rester") } },
        )
    }
}

@Composable
private fun Message(title: String, onBack: () -> Unit, back: String = "Annuler", content: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        content()
        SecondButton(back, Modifier.fillMaxWidth(), onClick = onBack)
    }
