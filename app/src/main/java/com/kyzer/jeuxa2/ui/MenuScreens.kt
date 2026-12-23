package com.kyzer.jeuxa2.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kyzer.jeuxa2.AppViewModel
import com.kyzer.jeuxa2.BuildConfig
import com.kyzer.jeuxa2.Resumable
import com.kyzer.jeuxa2.core.Catalogue
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.ginrami.COEUR
import com.kyzer.jeuxa2.ginrami.PIQUE
import java.text.DateFormat
import java.util.Date

@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
    content = content,
)

@Composable
private fun Section(text: String) {
    Spacer(Modifier.height(10.dp))
    Text(text, style = MaterialTheme.typography.titleLarge)
}

@Composable
fun HomeScreen(vm: AppViewModel) = Page {
    val name by vm.playerName.collectAsState()
    val history by vm.history.collectAsState()

    Text("Jeux à 2", style = MaterialTheme.typography.displaySmall)
    OutlinedTextField(
        value = name,
        onValueChange = vm::rename,
        label = { Text("Ton prénom") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )

    Section("Choisis un jeu")
    Catalogue.games.forEach { game ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.Tapis)
                .clickable { vm.openLobby(game) }.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy((-18).dp)) {
                CardFace(PIQUE * 13 + 10, Modifier.size(44.dp, 62.dp))
                CardFace(COEUR * 13 + 11, Modifier.size(44.dp, 62.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(game.name, style = MaterialTheme.typography.titleLarge)
                Text(game.tagline, style = MaterialTheme.typography.bodyMedium, color = Palette.Discret)
            }
        }
    }

    if (history.isNotEmpty()) {
        Section("Dernières parties")
        history.groupBy { it.opponent }.forEach { (opponent, games) ->
            val wins = games.count { it.me > it.opp }
            Text("Contre $opponent : $wins gagnées, ${games.size - wins} perdues", color = Palette.Discret)
        }
        history.take(10).forEach { f ->
            HorizontalDivider(color = Palette.Relief)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("${if (f.me > f.opp) "Gagnée" else "Perdue"} contre ${f.opponent}")
                    Text(
                        "${Catalogue.find(f.gameId)?.name ?: f.gameId}, ${DateFormat.getDateInstance().format(Date(f.date))}",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.Discret,
                    )
                }
                Text("${f.me} – ${f.opp}", fontWeight = FontWeight.Bold)
            }
        }
    }
    Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = Palette.Discret)
}

@Composable
fun LobbyScreen(vm: AppViewModel, game: GameDef) = Page {
    val resumable by vm.resumable.collectAsState()
    val saved = resumable?.takeIf { it.gameId == game.id }
    var confirmNew by remember { mutableStateOf<Resumable?>(null) }

    Text(game.name, style = MaterialTheme.typography.displaySmall)
    Text("Les deux téléphones doivent être sur le même Wi-Fi, ou l'un sur le partage de connexion de l'autre.", color = Palette.Discret)

    if (saved != null) {
        MainButton("Reprendre avec ${saved.opponent}", Modifier.fillMaxWidth()) { vm.host(game, saved) }
        SecondButton("Créer une nouvelle partie", Modifier.fillMaxWidth()) { confirmNew = saved }
    } else {
        MainButton("Créer une partie", Modifier.fillMaxWidth()) { vm.host(game) }
    }
    SecondButton("Rejoindre une partie", Modifier.fillMaxWidth()) { vm.openJoin(game) }
    if (game.bot != null) {
        SecondButton("Jouer contre le bot", Modifier.fillMaxWidth()) { vm.solo(game) }
    }

    Section("Règles")
    game.rules.forEach { (title, text) ->
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = Palette.Safran)
            Text(text)
        }
    }

    confirmNew?.let { r ->
        AlertDialog(
            onDismissRequest = { confirmNew = null },
            title = { Text("Abandonner la partie en cours ?") },
            text = { Text("La partie avec ${r.opponent} sera perdue dès qu'un joueur aura rejoint la nouvelle.") },
            confirmButton = { TextButton({ confirmNew = null; vm.host(game) }) { Text("Nouvelle partie") } },
            dismissButton = { TextButton({ confirmNew = null }) { Text("Garder") } },
        )
    }
}

@Composable
fun JoinScreen(vm: AppViewModel, game: GameDef) = Page {
    val found by vm.found.collectAsState()
    val games = found.filter { it.gameId == game.id }
    var address by rememberSaveable { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }

    Text("Rejoindre", style = MaterialTheme.typography.displaySmall)
    if (games.isEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
            Text("Recherche… Sur l'autre téléphone, touche « Créer une partie ».")
        }
    }
    games.forEach { g ->
        MainButton("Jouer avec ${g.player}", Modifier.fillMaxWidth()) { vm.join(g.host, g.port) }
    }

    Section("Rien n'apparaît ?")
    Text("Saisis l'adresse affichée sur l'autre téléphone.", color = Palette.Discret)
    OutlinedTextField(
        value = address,
        onValueChange = { address = it; invalid = false },
        label = { Text("Adresse, par exemple 192.168.1.20") },
        singleLine = true,
        isError = invalid,
        supportingText = if (invalid) ({ Text("Cette adresse n'est pas valide.") }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    SecondButton("Se connecter", Modifier.fillMaxWidth(), enabled = address.isNotBlank()) {
        invalid = !vm.joinByAddress(address)
    }
}
