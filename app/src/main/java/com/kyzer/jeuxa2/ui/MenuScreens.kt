package com.kyzer.jeuxa2.ui

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kyzer.jeuxa2.AppViewModel
import com.kyzer.jeuxa2.BuildConfig
import com.kyzer.jeuxa2.R
import com.kyzer.jeuxa2.core.Catalogue
import com.kyzer.jeuxa2.ramicube.BLEU
import com.kyzer.jeuxa2.net.Lan
import java.text.DateFormat
import java.util.Date

// ---------------------------------------------------------------- Mise en page commune, dans les deux sens

/** Le décor de l'accueil existe en deux cadrages, un par sens du téléphone. */
@Composable
fun welcomeDecor() =
    if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) R.drawable.accueil_large else R.drawable.accueil

/** Page de menu : une colonne en portrait, deux en paysage si [side] est fourni. */
@Composable
fun Page(side: (@Composable ColumnScope.() -> Unit)? = null, main: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize()) {
    Image(painterResource(welcomeDecor()), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        val wide = maxWidth > 620.dp
        val gap = Arrangement.spacedBy(14.dp)
        val fits = Modifier.fillMaxWidth().heightIn(min = maxHeight).padding(horizontal = 18.dp, vertical = 16.dp)
        // Chaque colonne est centrée dans la hauteur de l'écran, ou part du haut si elle est plus longue : rien ne tombe hors de vue.
        val column = Modifier.heightIn(min = maxHeight - 32.dp)
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (wide && side != null) {
                Row(fits, horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.Top) {
                    Box(column.weight(1f), contentAlignment = Alignment.Center) { Column(Modifier.fillMaxWidth(), gap, content = main) }
                    Box(column.weight(1f), contentAlignment = Alignment.Center) { Column(Modifier.fillMaxWidth(), gap, content = side) }
                }
            } else {
                Box(fits, contentAlignment = Alignment.Center) {
                    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth(), gap) {
                        main()
                        side?.invoke(this)
                    }
                }
            }
        }
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Palette.Panneau)
        .border(1.dp, Palette.Bord, RoundedCornerShape(24.dp)).padding(18.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
)

@Composable
private fun Title(text: String, onBack: (() -> Unit)? = null) = Row(
    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.headlineMedium)
    onBack?.let { TextButton(it) { Text("Retour") } }
}

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleLarge)

@Composable
private fun Input(
    value: String, onChange: (String) -> Unit, label: String, keyboard: KeyboardType = KeyboardType.Text, secret: Boolean = false,
) = OutlinedTextField(
    value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(14.dp),
    keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color(0x33000000), unfocusedContainerColor = Color(0x33000000)),
)

// ---------------------------------------------------------------- Personnage

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(vm: AppViewModel, first: Boolean) {
    var name by rememberSaveable { mutableStateOf(vm.playerName.value) }
    var avatar by rememberSaveable { mutableStateOf(vm.avatar.value.ifEmpty { Avatars.keys.first() }) }
    Page(side = {
        Panel {
            Heading("Ton avatar")
            FlowRow(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalArrangement = Arrangement.spacedBy(12.dp),
                maxItemsInEachRow = 4,
            ) {
                Avatars.keys.forEach { id ->
                    val chosen = id == avatar
                    Box(
                        Modifier.clip(CircleShape).background(if (chosen) Palette.Or else Color.Transparent)
                            .clickable(onClickLabel = "Choisir", role = Role.RadioButton) { avatar = id }.padding(4.dp),
                    ) { AvatarImage(id, 62.dp, label = id) }
                }
            }
            GameButton(if (first) "C'est parti" else "Enregistrer", Modifier.fillMaxWidth(), enabled = name.isNotBlank()) {
                vm.saveProfile(name, avatar)
            }
        }
    }) {
        Panel {
            Title(if (first) "Crée ton joueur" else "Ton joueur", if (first) null else vm::home)
            AvatarImage(avatar, 110.dp, Modifier.align(Alignment.CenterHorizontally), active = true)
            Input(name, { name = it.take(20) }, "Ton prénom")
        }
    }
}

// ---------------------------------------------------------------- Dernières parties

@Composable
fun HistoryScreen(vm: AppViewModel) {
    val history by vm.history.collectAsState()
    Page {
        Panel {
            Title("Dernières parties", vm::home)
            if (history.isEmpty()) Text("Tes parties terminées contre un autre joueur s'afficheront ici.")
            history.groupBy { it.opponent }.forEach { (opponent, games) ->
                val wins = games.count { it.me > it.opp }
                Text("Contre $opponent : $wins gagnées, ${games.size - wins} perdues", color = Palette.OrClair)
            }
            history.take(20).forEach { f ->
                HorizontalDivider(color = Palette.Bord)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${if (f.me > f.opp) "Gagnée" else "Perdue"} contre ${f.opponent}")
                        Text(
                            "${Catalogue.find(f.gameId)?.name ?: f.gameId}, ${DateFormat.getDateInstance().format(Date(f.date))}",
                            style = MaterialTheme.typography.bodyMedium, color = Palette.Discret,
                        )
                    }
                    Text("${f.me} – ${f.opp}", fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Réglages

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val known = vm.hasPassword
    var url by rememberSaveable { mutableStateOf(vm.serverUrl) }
    var password by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    Page(side = {
        Panel {
            Heading("Sans connexion au serveur")
            Text("L'app cherche toute seule les joueurs du même Wi-Fi ou partage de connexion. Si l'autre n'apparaît pas à l'accueil, entre l'adresse affichée ici sur son téléphone.")
            val ip = remember { Lan.localIp() }
            Text(
                if (ip == null) "Ce téléphone n'est connecté à aucun Wi-Fi." else "Adresse de ce téléphone : $ip",
                color = if (ip == null) Palette.Alerte else Palette.OrClair,
            )
            Input(address, { address = it }, "Adresse de l'autre téléphone", KeyboardType.Uri)
            GameButton("Chercher", Modifier.fillMaxWidth(), Tone.BLEU, enabled = address.isNotBlank()) { vm.findByAddress(address) }
        }
    }) {
        Panel {
            Title("Réglages", vm::home)
            GameButton("Modifier mon joueur", Modifier.fillMaxWidth(), Tone.BLEU, onClick = vm::editProfile)
            Heading("Serveur")
            Text(
                if (known) "Le mot de passe est enregistré. Entre-le à nouveau seulement s'il a changé."
                else "Entre le mot de passe du serveur. C'est le même pour tous les joueurs, et il n'est demandé qu'une fois.",
            )
            Input(password, { password = it }, "Mot de passe", KeyboardType.Password, secret = true)
            Input(url, { url = it }, "Adresse du serveur", KeyboardType.Uri)
            GameButton("Se connecter", Modifier.fillMaxWidth(), enabled = password.isNotBlank() && url.isNotBlank()) { vm.saveServer(url, password) }
            Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = Palette.Discret)
        }
    }
}
