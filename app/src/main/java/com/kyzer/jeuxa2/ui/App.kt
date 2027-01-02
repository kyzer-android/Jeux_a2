package com.kyzer.jeuxa2.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kyzer.jeuxa2.AppViewModel
import com.kyzer.jeuxa2.BuildConfig
import com.kyzer.jeuxa2.Screen
import com.kyzer.jeuxa2.maj.NewVersion
import com.kyzer.jeuxa2.maj.UpdateState

@Composable
fun App(vm: AppViewModel) = JeuxTheme {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = Color.White) {
        val update by vm.updater.state.collectAsState()
        val screen by vm.screen.collectAsState()
        Screens(vm, update, screen)
    }
}

@Composable
private fun Screens(vm: AppViewModel, update: UpdateState, screen: Screen) {
    if (update !is UpdateState.Ok && screen != Screen.Session) {
        // Tant qu'une mise à jour est nécessaire, rien d'autre n'est accessible.
        UpdateScreen(update, vm::update, vm::installUpdate)
        return
    }
    BackHandler(enabled = screen !is Screen.Home && screen !is Screen.Session && (screen as? Screen.Profile)?.first != true) { vm.home() }
    when (screen) {
        is Screen.Profile -> ProfileScreen(vm, screen.first)
        Screen.Home -> HomeScreen(vm)
        is Screen.Games -> GamesScreen(vm, screen.peer)
        Screen.History -> HistoryScreen(vm)
        Screen.Settings -> SettingsScreen(vm)
        Screen.Session -> SessionScreen(vm)
    }
    Invitations(vm)
}

/** Fenêtres communes à tous les écrans : invitation reçue, invitation envoyée, petit message. */
@Composable
private fun Invitations(vm: AppViewModel) {
    val incoming by vm.incoming.collectAsState()
    val outgoing by vm.outgoing.collectAsState()
    val notice by vm.notice.collectAsState()
    val opponents by vm.opponents.collectAsState()

    incoming?.let { i ->
        val of = (if (i.game.name.first() in "AEIOUY") "d'" else "de ") + i.game.name.lowercase()
        val replaces = !i.resume && opponents.any { it.peer.id == i.from.id && i.game.id in it.ongoing }
        AlertDialog(
            onDismissRequest = {},
            title = {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    AvatarImage(i.from.avatar, 56.dp)
                    Text("${i.from.name} t'invite")
                }
            },
            text = {
                Text(
                    when {
                        i.resume -> "Reprendre votre partie $of ?"
                        i.target > 0 -> "Une nouvelle partie $of en ${i.game.targetName(i.target)} ?"
                        else -> "Une nouvelle partie $of ?"
                    } + if (replaces) "\n\nElle remplacera votre partie en cours." else "",
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            confirmButton = { GameButton("Jouer") { vm.answer(true) } },
            dismissButton = { GameButton("Refuser", tone = Tone.BLEU) { vm.answer(false) } },
        )
    }
    outgoing?.let { o ->
        AlertDialog(
            onDismissRequest = {},
            title = {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    AvatarImage(o.to.avatar, 56.dp)
                    Text("Invitation envoyée")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("On attend la réponse de ${o.to.name}.", style = MaterialTheme.typography.bodyLarge)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = { GameButton("Annuler", tone = Tone.BLEU) { o.cancel() } },
        )
    }
    notice?.let { text ->
        AlertDialog(
            onDismissRequest = { vm.notice.value = null },
            text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { TextButton({ vm.notice.value = null }) { Text("OK") } },
        )
    }
}

private var notificationsAsked = false

/** Demande l'autorisation de notifier, une fois par lancement : elle sert aux invitations quand l'app est fermée. */
@Composable
fun AskNotifications() {
    if (Build.VERSION.SDK_INT < 33 || BuildConfig.FB_APP_ID.isEmpty()) return
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (!notificationsAsked) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        notificationsAsked = true
    }
}

@Composable
private fun UpdateScreen(state: UpdateState, onUpdate: (NewVersion) -> Unit, onInstall: () -> Unit) = Page {
    if (state == UpdateState.Checking || state == UpdateState.Ok) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return@Page
    }
    Panel {
        when (state) {
            is UpdateState.Required -> {
                Text("Mise à jour obligatoire", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Version installée : ${BuildConfig.VERSION_NAME}\nNouvelle version : ${state.version.name}\n\n" +
                        "Vos deux téléphones doivent avoir la même version pour jouer ensemble.\n\n" +
                        "La première fois, Android te demande d'autoriser Jeux à 2 à installer des applications. " +
                        "Active l'option, reviens ici, puis touche à nouveau le bouton."
                )
                state.error?.let { Text(it, color = Palette.Alerte) }
                GameButton(if (state.error == null) "Mettre à jour" else "Réessayer", Modifier.fillMaxWidth()) { onUpdate(state.version) }
            }
            is UpdateState.Downloading -> {
                Text("Téléchargement…", style = MaterialTheme.typography.headlineMedium)
                LinearProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth())
                Text("${state.percent} %", color = Palette.Discret)
            }
            is UpdateState.Ready -> {
                Text("Prête à installer", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Touche « Installer » dans la fenêtre d'Android, puis « Ouvrir » à la fin.\n\n" +
                        "Si cette fenêtre n'apparaît pas, ou si tu l'as fermée, touche le bouton ci-dessous."
                )
                state.error?.let { Text(it, color = Palette.Alerte) }
                if (state.installing) LinearProgressIndicator(Modifier.fillMaxWidth())
                GameButton("Installer", Modifier.fillMaxWidth(), onClick = onInstall)
            }
            else -> Unit
        }
    }
}
