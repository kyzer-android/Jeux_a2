package com.kyzer.jeuxa2.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyzer.jeuxa2.AppViewModel
import com.kyzer.jeuxa2.R
import com.kyzer.jeuxa2.Screen
import com.kyzer.jeuxa2.core.Catalogue
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.ginrami.COEUR
import com.kyzer.jeuxa2.ginrami.PIQUE
import com.kyzer.jeuxa2.net.OnlineState
import com.kyzer.jeuxa2.net.Opponent
import com.kyzer.jeuxa2.net.Peer
import com.kyzer.jeuxa2.net.Presence
import com.kyzer.jeuxa2.ramicube.BLEU
import com.kyzer.jeuxa2.ramicube.ROUGE
import com.kyzer.jeuxa2.ramicube.RamicubeDef
import com.kyzer.jeuxa2.scene.Tables

// ---------------------------------------------------------------- Mise en page

private val Nuit = Color(0xFF04245A)

/** Le décor de l'accueil, assombri par [veil]. [content] reçoit la place disponible, et si le téléphone est à l'horizontale. */
@Composable
private fun Scenery(veil: Brush, content: @Composable (wide: Boolean, height: Dp) -> Unit) = Box(Modifier.fillMaxSize()) {
    Image(painterResource(welcomeDecor()), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    Box(Modifier.fillMaxSize().background(veil))
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) { content(maxWidth > 620.dp, maxHeight) }
}

/** Une plaque en relief, avec son ombre dure en dessous. */
private fun Modifier.slab(top: Color, bottom: Color, edge: Color, line: Color, radius: Dp, depth: Dp = 5.dp) = drawBehind {
    val r = CornerRadius(radius.toPx())
    drawRoundRect(edge, Offset(0f, depth.toPx()), size, r)
    drawRoundRect(Brush.verticalGradient(listOf(top, bottom)), cornerRadius = r)
    val w = 1.5.dp.toPx()
    drawRoundRect(line, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), r, style = Stroke(w))
}

@Composable
private fun Round(text: String, size: TextUnit, modifier: Modifier = Modifier) = Text(
    text, modifier, fontFamily = Rond, fontWeight = FontWeight.Bold, fontSize = size, lineHeight = size * 1.2f, maxLines = 1, overflow = TextOverflow.Ellipsis,
)

// ---------------------------------------------------------------- Accueil : avec qui jouer

@Composable
fun HomeScreen(vm: AppViewModel) {
    val opponents by vm.opponents.collectAsState()
    val state by vm.online.state.collectAsState()
    val offline by vm.offline.collectAsState()
    if (state is OnlineState.Connected) AskNotifications()
    val list: @Composable ColumnScope.() -> Unit = {
        Round("Avec qui tu joues ?", 21.sp)
        opponents.forEach { o -> OpponentCard(o, offline) { vm.choose(o) } }
        Situation(vm, state, offline, alone = opponents.size == 1)
    }
    Scenery(Brush.verticalGradient(listOf(Nuit.copy(alpha = .8f), Nuit.copy(alpha = .3f), Nuit.copy(alpha = .35f), Nuit.copy(alpha = .75f)))) { wide, height ->
        if (wide) Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(.62f).fillMaxHeight().padding(vertical = 16.dp), Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Round("Jeux à 2", 40.sp)
                    Me(vm)
                }
                Shortcuts(vm)
            }
            Box(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                Column(Modifier.fillMaxWidth().heightIn(min = height).padding(vertical = 16.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), content = list)
            }
        } else Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().heightIn(min = height).padding(horizontal = 18.dp, vertical = 16.dp), Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Round("Jeux à 2", 34.sp)
                    Me(vm)
                }
                Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), Arrangement.spacedBy(16.dp), content = list)
                Shortcuts(vm)
            }
        }
    }
}

/** Mon personnage ; le toucher permet de le changer. */
@Composable
private fun Me(vm: AppViewModel) {
    val name by vm.playerName.collectAsState()
    val avatar by vm.avatar.collectAsState()
    Row(
        Modifier.clip(RoundedCornerShape(30.dp)).background(Nuit.copy(alpha = .7f)).clickable(onClickLabel = "Modifier mon joueur", onClick = vm::editProfile).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        AvatarImage(avatar, 46.dp)
        Text(name, Modifier.widthIn(max = 120.dp).padding(end = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun Shortcuts(vm: AppViewModel) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    for ((label, screen) in listOf("Dernières parties" to Screen.History, "Réglages" to Screen.Settings)) Box(
        Modifier.weight(1f).heightIn(min = 50.dp).clip(RoundedCornerShape(18.dp)).background(Nuit.copy(alpha = .9f)).border(1.dp, Palette.Bord, RoundedCornerShape(18.dp))
            .clickable(role = Role.Button) { vm.open(screen) }.padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center) }
}

/** L'état d'un joueur en quelques mots, et la couleur de sa pastille. */
private fun status(o: Opponent, offline: Boolean): Pair<String, Color> = when (o.presence) {
    Presence.BOT -> "Toujours prêt" to Palette.Vert
    Presence.ONLINE -> "En ligne" to Palette.Vert
    Presence.NEAR -> "Sur ton Wi-Fi" to Palette.Vert
    Presence.PLAYING -> "En partie" to Palette.Or
    Presence.ALERT -> "App fermée, recevra une alerte" to Palette.Or
    Presence.CLOSED -> "App fermée" to Palette.Discret
    Presence.UNKNOWN -> (if (offline) "Injoignable pour l'instant" else "Connexion…") to Palette.Discret
}

@Composable
private fun Status(o: Opponent, offline: Boolean) {
    val (text, color) = status(o, offline)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.Discret, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Tag(text: String, color: Color, modifier: Modifier = Modifier) = Text(
    text, modifier.clip(RoundedCornerShape(8.dp)).background(color).padding(horizontal = 8.dp, vertical = 2.dp),
    color = Palette.Encre, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1,
)

@Composable
private fun OpponentCard(o: Opponent, offline: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().slab(Color(0xF21D5FC4), Color(0xF20C3A8C), Color(0xFF06245C), Palette.Bord, 26.dp)
        .clip(RoundedCornerShape(26.dp)).clickable(onClickLabel = "Jouer avec ${o.peer.name}", role = Role.Button, onClick = onClick).padding(14.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
) {
    AvatarImage(o.peer.avatar, 66.dp)
    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Round(o.peer.name, 22.sp, Modifier.weight(1f, fill = false))
            if (o.presence == Presence.BOT) Tag("BOT", Palette.Or)
        }
        Status(o, offline)
        val games = o.ongoing.mapNotNull { Catalogue.find(it)?.name }
        if (games.isNotEmpty()) Tag(if (games.size == 1) "${games[0]} en cours" else "${games.size} parties en cours", Palette.OrClair, Modifier.padding(top = 3.dp))
    }
    PlayDisc(o.presence.open)
}

/** Le triangle « jouer », dans un bouton doré en relief ; gris si le joueur n'est pas joignable. */
@Composable
private fun PlayDisc(on: Boolean) = Canvas(Modifier.size(50.dp, 54.dp)) {
    val tone = if (on) Tone.OR else Tone.INACTIF
    val r = size.width / 2
    drawCircle(tone.edge, r, Offset(r, r + 4.dp.toPx()))
    drawCircle(Brush.verticalGradient(listOf(tone.top, tone.bottom), 0f, size.width), r, Offset(r, r))
    drawPath(
        Path().apply {
            moveTo(r * .76f, r * .58f)
            lineTo(r * .76f, r * 1.42f)
            lineTo(r * 1.46f, r)
            close()
        },
        Color.White.copy(alpha = if (on) 1f else .6f),
    )
}

/** Ce qui empêche de voir les autres joueurs, et quoi faire. Rien quand tout va bien. */
@Composable
private fun Situation(vm: AppViewModel, state: OnlineState, offline: Boolean, alone: Boolean) {
    val (text, button) = when {
        !vm.hasPassword -> "Pour jouer avec quelqu'un, entre le mot de passe du serveur. Sans lui, l'app ne trouve que les joueurs de ton Wi-Fi." to "Se connecter"
        state is OnlineState.Refused -> state.why to "Réglages"
        state is OnlineState.Connected -> if (alone) "Personne d'autre pour l'instant. Un joueur apparaît ici après sa première connexion." to null else return
        offline -> "Pas de connexion au serveur. L'app cherche les joueurs sur ton Wi-Fi…" to null
        else -> return
    }
    Panel {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (button == null && offline) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
            Text(text, Modifier.weight(1f))
        }
        button?.let { GameButton(it, Modifier.fillMaxWidth()) { vm.open(Screen.Settings) } }
    }
}

// ---------------------------------------------------------------- À quoi jouer

@Composable
fun GamesScreen(vm: AppViewModel, peer: Peer) {
    val opponents by vm.opponents.collectAsState()
    val offline by vm.offline.collectAsState()
    val game by vm.game.collectAsState()
    val avatar by vm.avatar.collectAsState()
    val o = opponents.firstOrNull { it.peer.id == peer.id } ?: Opponent(peer, Presence.CLOSED)

    val header = @Composable {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(Nuit.copy(alpha = .8f)).clickable(onClickLabel = "Retour", role = Role.Button, onClick = vm::home)
                    .semantics { contentDescription = "Retour" },
                contentAlignment = Alignment.Center,
            ) { Canvas(Modifier.size(18.dp)) { chevron() } }
            AvatarImage(avatar, 48.dp)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Round("contre ${o.peer.name}", 19.sp)
                Status(o, offline)
            }
            AvatarImage(o.peer.avatar, 48.dp)
        }
    }
    val tiles = @Composable { tile: Dp ->
        for (line in Catalogue.games.chunked(3)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            line.forEach { g -> GameTile(g, chosen = g == game, ongoing = g.id in o.ongoing, tile, Modifier.weight(1f)) { vm.game.value = g } }
            repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    var replacing by rememberSaveable { mutableStateOf(false) }
    val actions = @Composable {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val on = o.presence.open
            if (game.id in o.ongoing) {
                GameButton("Reprendre", Modifier.weight(1.25f), enabled = on, minHeight = 60.dp, fontSize = 20.sp) { vm.play(o, resume = true) }
                GameButton("Nouvelle", Modifier.weight(1f), Tone.BLEU, enabled = on, minHeight = 60.dp, fontSize = 20.sp) {
                    // Contre quelqu'un, la partie est commune : on prévient avant de la remplacer.
                    if (o.presence == Presence.BOT) vm.play(o, resume = false) else replacing = true
                }
            } else GameButton(if (o.presence == Presence.BOT) "Jouer" else "Inviter", Modifier.weight(1f), enabled = on, minHeight = 60.dp, fontSize = 20.sp) { vm.play(o, resume = false) }
        }
    }

    if (replacing) AlertDialog(
        onDismissRequest = { replacing = false },
        title = { Text("Nouvelle partie ?") },
        text = { Text("Si ${o.peer.name} accepte, elle remplacera votre partie en cours de ${game.name}, pour vous deux.", style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { GameButton("Inviter") { replacing = false; vm.play(o, resume = false) } },
        dismissButton = { TextButton({ replacing = false }) { Text("Annuler") } },
    )

    Scenery(SolidColor(Nuit.copy(alpha = .55f))) { wide, height ->
        // « Jouer » reste toujours visible, le reste défile au-dessus.
        if (wide) Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 12.dp), Arrangement.spacedBy(10.dp)) {
                header()
                // Les neuf jeux tiennent sous l'en-tête, sans défiler, dès que l'écran le permet.
                tiles(((height - 100.dp) / 3).coerceIn(82.dp, 112.dp))
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { Options(vm, game) }
                actions()
            }
        } else Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 14.dp), Arrangement.spacedBy(12.dp)) {
            header()
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 6.dp), Arrangement.spacedBy(12.dp)) {
                tiles(112.dp)
                Options(vm, game)
            }
            actions()
        }
    }
}

private fun DrawScope.chevron() = drawPath(
    Path().apply {
        moveTo(size.width * .66f, size.height * .1f)
        lineTo(size.width * .28f, size.height * .5f)
        lineTo(size.width * .66f, size.height * .9f)
    },
    Color.White, style = Stroke(size.width * .2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
)

/** Le décor du jeu en petit, le même que pendant la partie. */
private fun thumbnailOf(gameId: String) = when (gameId) {
    "gin-rami" -> R.drawable.vignette_grece
    "ramicube" -> R.drawable.vignette_iles
    "awale" -> R.drawable.vignette_savane
    "othello" -> R.drawable.vignette_cerisiers
    "backgammon" -> R.drawable.vignette_lavande
    "jaipur" -> R.drawable.vignette_desert
    "skip-bo" -> R.drawable.vignette_plage
    "phase-10" -> R.drawable.vignette_aurore
    else -> R.drawable.vignette_automne
}

@Composable
private fun GameTile(g: GameDef, chosen: Boolean, ongoing: Boolean, height: Dp, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier.height(height).slab(Color(0xFF1C6BE0), Color(0xFF0B3C94), if (chosen) Tone.OR.edge else Color(0xFF06245C), Color.Transparent, 20.dp, 4.dp)
            .clip(shape).clickable(role = Role.RadioButton, onClick = onClick),
    ) {
        Image(painterResource(thumbnailOf(g.id)), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        val scale = height.value / 112
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = 9.dp * scale).size(82.dp, 72.dp).graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(.5f, 0f)
            },
            contentAlignment = Alignment.Center,
        ) { Pieces(g) }
        Text(
            g.name,
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE604183C), Color(0xF204183C)))).padding(top = 14.dp * scale, bottom = 7.dp * scale),
            style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
        )
        if (ongoing) Tag("En cours", Palette.OrClair, Modifier.align(Alignment.TopEnd).padding(5.dp))
        Box(Modifier.fillMaxSize().border(if (chosen) 3.5.dp else 1.5.dp, if (chosen) Palette.Or else Color.White.copy(alpha = .3f), shape))
    }
}

/** Quelques pièces du jeu, dessinées comme sur la table. */
@Composable
private fun Pieces(g: GameDef) {
    val layout = Tables.find(g.id)
    if (layout != null) return GameIcon(layout, 72f)
    Box(Modifier.size(82.dp, 72.dp)) {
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

/** Points à atteindre, temps par tour et règles du jeu choisi. */
@Composable
private fun Options(vm: AppViewModel, game: GameDef) {
    val seconds by vm.turnSeconds.collectAsState()
    val target by vm.target.collectAsState()
    var rules by rememberSaveable { mutableStateOf(false) }
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Round(game.name, 21.sp)
            TextButton({ rules = !rules }) { Text(if (rules) "Masquer les règles" else "Règles") }
        }
        if (rules) Rules(game)
        val goal = target.takeIf { it in game.targets } ?: game.defaultTarget
        Choice("Partie en", game.targets.map { it to game.targetName(it).removeSuffix(" points") }, goal, game.targetName(goal), vm::setTarget)
        Choice(
            "Temps par tour", game.turnChoices.map { it to if (it == 0) "Sans limite" else "$it s" },
            seconds.takeIf { it in game.turnChoices } ?: 60, null, vm::setTurnSeconds,
        )
    }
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
fun Rules(game: GameDef) = game.rules.forEach { (title, text) ->
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontWeight = FontWeight.ExtraBold, color = Palette.OrClair)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
