package com.kyzer.jeuxa2.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kyzer.jeuxa2.AppViewModel
import com.kyzer.jeuxa2.BuildConfig
import com.kyzer.jeuxa2.Screen
import com.kyzer.jeuxa2.maj.UpdateState

@Composable
fun App(vm: AppViewModel) = JeuxTheme {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.safeDrawingPadding()) {
            val update by vm.updater.state.collectAsState()
            if (update !is UpdateState.Ok) {
                // Tant qu'une mise à jour est nécessaire, rien d'autre n'est accessible.
                UpdateScreen(update, vm::download, vm.updater::install)
                return@Box
            }
            val screen by vm.screen.collectAsState()
            BackHandler(enabled = screen !is Screen.Home && screen !is Screen.Session) {
                when (val s = screen) {
                    is Screen.Join -> vm.openLobby(s.game)
                    else -> vm.home()
                }
            }
            when (val s = screen) {
                Screen.Home -> HomeScreen(vm)
                is Screen.Lobby -> LobbyScreen(vm, s.game)
                is Screen.Join -> JoinScreen(vm, s.game)
                Screen.Session -> SessionScreen(vm)
            }
        }
    }
}

@Composable
private fun UpdateScreen(
    state: UpdateState,
    onDownload: (com.kyzer.jeuxa2.maj.NewVersion) -> Unit,
    onInstall: (java.io.File) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        when (state) {
            UpdateState.Checking -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            UpdateState.Ok -> Unit
            is UpdateState.Required -> {
                UpdateTitle("Nouvelle version disponible")
                Text(
                    "La version ${state.version.name} remplace la ${BuildConfig.VERSION_NAME} de ce téléphone. " +
                        "Installe-la pour continuer à jouer : vos deux téléphones doivent avoir la même."
                )
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                MainButton(
                    if (state.error == null) "Télécharger" else "Réessayer",
                    Modifier.fillMaxWidth(),
                ) { onDownload(state.version) }
            }
            is UpdateState.Downloading -> {
                UpdateTitle("Téléchargement…")
                LinearProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth())
                Text("${state.percent} %", color = Palette.Discret)
            }
            is UpdateState.Ready -> {
                UpdateTitle("Prête à installer")
                Text(
                    "La première fois, Android te demande d'autoriser Jeux à 2 à installer des applications. " +
                        "Active l'option, reviens ici, puis touche à nouveau Installer."
                )
                MainButton("Installer", Modifier.fillMaxWidth()) { onInstall(state.apk) }
            }
        }
    }
}

@Composable
private fun UpdateTitle(text: String) = Text(text, style = MaterialTheme.typography.headlineMedium)
