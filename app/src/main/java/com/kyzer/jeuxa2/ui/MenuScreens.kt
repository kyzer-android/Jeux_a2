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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyzer.jeuxa2.AppViewModel
import com.kyzer.jeuxa2.BuildConfig
import com.kyzer.jeuxa2.R
import com.kyzer.jeuxa2.Screen
import com.kyzer.jeuxa2.core.Catalogue
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.ginrami.COEUR
import com.kyzer.jeuxa2.ginrami.PIQUE
import com.kyzer.jeuxa2.ramicube.BLEU
import com.kyzer.jeuxa2.ramicube.ROUGE
import com.kyzer.jeuxa2.ramicube.RamicubeDef
import com.kyzer.jeuxa2.net.Lan
import com.kyzer.jeuxa2.net.OnlineState
import com.kyzer.jeuxa2.net.Peer
import com.kyzer.jeuxa2.scene.Tables
import java.text.DateFormat
import java.util.Date

// ---------------------------------------------------------------- Mise en page commune, dans les deux sens

/** Numéro du décor d'accueil du moment, voir [AppViewModel.welcome]. */
val LocalWelcome = staticCompositionLocalOf { 0 }

/** Chaque décor existe en deux cadrages, un par sens du téléphone. */
@Composable
private fun welcomeOf(n: Int): Int {
    val wide = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    return when (n) {
        0 -> if (wide) R.drawable.accueil_pieces_large else R.drawable.accueil_pieces
        1 -> if (wide) R.drawable.accueil_salon_large else R.drawable.accueil_salon
        else -> if (wide) R.drawable.accueil_terrasse_large else R.drawable.accueil_terrasse
    }
}

/** Page de menu : une colonne en portrait, deux en paysage si [side] est fourni. */
@Composable
fun Page(side: (@Composable ColumnScope.() -> Unit)? = null, main: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize()) {
    Image(painterResource(welcomeOf(LocalWelcome.current)), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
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

// ---------------------------------------------------------------- Accueil

@Composable
fun HomeScreen(vm: AppViewModel) {
    val name by vm.playerName.collectAsState()
    val avatar by vm.avatar.collectAsState()
    val history by vm.history.collectAsState()
    Page(side = if (history.isEmpty()) null else ({
        Panel {
            Heading("Dernières parties")
            history.groupBy { it.opponent }.forEach { (opponent, games) ->
                val wins = games.count { it.me > it.opp }
                Text("Contre $opponent : $wins gagnées, ${games.size - wins} perdues", color = Palette.OrClair)
            }
            history.take(6).forEach { f ->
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
    })) {
        Panel {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Jeux à 2", style = MaterialTheme.typography.displaySmall)
                Row(
                    Modifier.clip(RoundedCornerShape(30.dp)).background(Color(0x40000000))
                        .clickable(onClickLabel = "Modifier mon joueur", onClick = vm::editProfile).padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    AvatarImage(avatar, 46.dp)
                    Text(name, Modifier.widthIn(max = 120.dp).padding(end = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.ExtraBold)
                }
            }
            val wide = Modifier.fillMaxWidth()
            GameButton("Jouer en local", wide, detail = "Avec un téléphone sur le même Wi-Fi", minHeight = 72.dp) { vm.open(Screen.Local) }
            GameButton("Jouer en ligne", wide, Tone.ROUGE, "Chacun chez soi, par internet", minHeight = 72.dp) { vm.open(Screen.Online) }
            GameButton("Contre le bot", wide, Tone.BLEU, "Pour s'entraîner seul", minHeight = 72.dp) { vm.open(Screen.Solo) }
            Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = Palette.Discret)
        }
    }
}

// ---------------------------------------------------------------- Choix du jeu

@Composable
private fun GamePicker(vm: AppViewModel) {
    val selected by vm.game.collectAsState()
    val seconds by vm.turnSeconds.collectAsState()
    val target by vm.target.collectAsState()
    for (line in Catalogue.games.chunked(3)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        line.forEach { g -> GameTile(g, chosen = g == selected, Modifier.weight(1f)) { vm.game.value = g } }
        repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
    }
    Text(selected.tagline, style = MaterialTheme.typography.bodyMedium, color = Palette.Discret)
    val goal = target.takeIf { it in selected.targets } ?: selected.defaultTarget
    Choice("Partie en", selected.targets.map { it to selected.targetName(it).removeSuffix(" points") }, goal, selected.targetName(goal), vm::setTarget)
    Choice(
        "Temps par tour", selected.turnChoices.map { it to if (it == 0) "Sans limite" else "$it s" },
        seconds.takeIf { it in selected.turnChoices } ?: 60, null, vm::setTurnSeconds,
    )
}

/** Des choix exclusifs, sur une ou deux rangées. [chosen] redit la valeur choisie à côté du titre. */
@Composable
private fun Choice(title: String, options: List<Pair<Int, String>>, value: Int, chosen: String?, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, fontWeight = FontWeight.ExtraBold)
        chosen?.let { Text(it, fontWeight = FontWeight.ExtraBold, color = Palette.OrClair) }
    }
    for (line in options.chunked(if (options.size > 4) 3 else 4)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        line.forEach { (option, label) ->
            val on = option == value
            Box(
                Modifier.weight(if (label.length > 6) 1.5f else 1f).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (on) Palette.Or else Color(0x33000000)).clickable(role = Role.RadioButton) { onPick(option) },
                contentAlignment = Alignment.Center,
            ) { Text(label, color = if (on) Palette.Encre else Color.White, fontWeight = FontWeight.ExtraBold, maxLines = 1) }
        }
    }
}

@Composable
private fun GameTile(g: GameDef, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.clip(RoundedCornerShape(18.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF1C6BE0), Color(0xFF0B3C94))))
        .border(3.dp, if (chosen) Palette.Or else Color.Transparent, RoundedCornerShape(18.dp))
        .clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 4.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    val layout = Tables.find(g.id)
    Box(Modifier.size(82.dp, 72.dp), contentAlignment = Alignment.Center) {
        if (layout != null) GameIcon(layout, 72f) else Box(Modifier.size(82.dp, 72.dp)) {
            if (g == RamicubeDef) {
                // Un 7 rouge, un 7 bleu et un joker.
                TileFace(ROUGE * 13 + 6, Modifier.offset(0.dp, 8.dp).size(32.dp, 42.dp).rotate(-10f))
                TileFace(BLEU * 13 + 6, Modifier.offset(25.dp, 14.dp).size(32.dp, 42.dp))
                TileFace(104, Modifier.offset(50.dp, 9.dp).size(32.dp, 42.dp).rotate(9f))
            } else {
                CardFace(PIQUE * 13 + 10, Modifier.offset(6.dp, 5.dp).size(44.dp, 62.dp).rotate(-10f))
                CardFace(COEUR * 13 + 11, Modifier.offset(32.dp, 5.dp).size(44.dp, 62.dp).rotate(8f))
            }
        }
    }
    Text(g.name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
}

@Composable
private fun RulesPanel(vm: AppViewModel) {
    val game by vm.game.collectAsState()
    var open by rememberSaveable { mutableStateOf(false) }
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Heading("Règles")
            TextButton({ open = !open }) { Text(if (open) "Masquer" else "Afficher") }
        }
        if (open) Rules(game)
    }
}

@Composable
fun Rules(game: GameDef) = game.rules.forEach { (title, text) ->
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontWeight = FontWeight.ExtraBold, color = Palette.OrClair)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun SoloScreen(vm: AppViewModel) = Page(side = { RulesPanel(vm) }) {
    Panel {
        Title("Contre le bot", vm::home)
        GamePicker(vm)
        GameButton("Jouer", Modifier.fillMaxWidth(), onClick = vm::solo)
    }
}

// ---------------------------------------------------------------- Joueurs à inviter

@Composable
private fun PlayerRow(vm: AppViewModel, p: Peer, status: String, enabled: Boolean, invite: (resume: Boolean) -> Unit) {
    val saved by vm.resumable.collectAsState()
    val game by vm.game.collectAsState()
    val resume = saved?.let { it.opponentId == p.id && it.gameId == game.id } == true
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0x33000000)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AvatarImage(p.avatar, 52.dp)
            Column(Modifier.weight(1f)) {
                Text(p.name, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(status, style = MaterialTheme.typography.bodyMedium, color = Palette.Discret)
            }
            if (!resume) GameButton("Inviter", enabled = enabled) { invite(false) }
        }
        if (resume) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GameButton("Reprendre", Modifier.weight(1f), enabled = enabled) { invite(true) }
                GameButton("Nouvelle", Modifier.weight(1f), Tone.BLEU, enabled = enabled) { invite(false) }
            }
        }
    }
}

@Composable
private fun Searching(text: String) = Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
    Text(text)
}

@Composable
fun LocalScreen(vm: AppViewModel) {
    val players by vm.lanPlayers.collectAsState()
    var manual by rememberSaveable { mutableStateOf(false) }
    var address by rememberSaveable { mutableStateOf("") }
    Page(side = {
        Panel { Heading("À quoi jouer ?"); GamePicker(vm) }
        RulesPanel(vm)
    }) {
        Panel {
            Title("Jouer en local", vm::home)
            if (players.isEmpty()) Searching("Recherche… Ouvre l'app sur l'autre téléphone, sur le même Wi-Fi ou en partage de connexion.")
            players.forEach { p -> PlayerRow(vm, p.peer, "À côté de toi", enabled = true) { vm.invite(p, it) } }
            TextButton({ manual = !manual }) { Text("Il n'apparaît pas ?") }
            if (manual) {
                val ip = remember { Lan.localIp() }
                Text(
                    if (ip == null) "Ce téléphone n'est connecté à aucun Wi-Fi." else "Adresse de ce téléphone : $ip",
                    color = if (ip == null) Palette.Alerte else Palette.OrClair,
                )
                Input(address, { address = it }, "Adresse de l'autre téléphone", KeyboardType.Uri)
                GameButton("Chercher", Modifier.fillMaxWidth(), Tone.BLEU, enabled = address.isNotBlank()) { vm.findByAddress(address) }
            }
        }
    }
}

@Composable
fun OnlineScreen(vm: AppViewModel) {
    val state by vm.online.state.collectAsState()
    val players by vm.online.players.collectAsState()
    AskNotifications()
    Page(side = {
        Panel { Heading("À quoi jouer ?"); GamePicker(vm) }
        RulesPanel(vm)
    }) {
        Panel {
            Title("Jouer en ligne", vm::home)
            when (val s = state) {
                OnlineState.Off, OnlineState.Connecting -> Searching("Connexion au serveur…")
                is OnlineState.Refused -> Text(s.why, color = Palette.Alerte)
                is OnlineState.Connected -> {
                    if (players.isEmpty()) Text("Personne pour l'instant. L'autre joueur apparaîtra ici après sa première connexion.")
                    players.forEach { p ->
                        val status = when {
                            p.playing -> "En partie"
                            p.online -> "Connecté"
                            p.reachable -> "App fermée : il recevra une alerte"
                            else -> "App fermée"
                        }
                        PlayerRow(vm, p.peer, status, enabled = !p.playing && (p.online || p.reachable)) { vm.invite(p, it) }
                    }
                }
            }
            TextButton({ vm.open(Screen.OnlineSetup) }) { Text("Réglages du serveur") }
        }
    }
}

@Composable
fun OnlineSetupScreen(vm: AppViewModel) {
    var address by rememberSaveable { mutableStateOf(vm.serverUrl) }
    var password by rememberSaveable { mutableStateOf("") }
    Page {
        Panel {
            Title("Jouer en ligne", vm::home)
            Text("Entre le mot de passe du serveur. C'est le même pour tous les joueurs, et il n'est demandé qu'une fois.")
            Input(password, { password = it }, "Mot de passe", KeyboardType.Password, secret = true)
            Input(address, { address = it }, "Adresse du serveur", KeyboardType.Uri)
            Spacer(Modifier.size(2.dp))
            GameButton("Se connecter", Modifier.fillMaxWidth(), enabled = password.isNotBlank() && address.isNotBlank()) {
                vm.saveServer(address, password)
            }
        }
    }
}
