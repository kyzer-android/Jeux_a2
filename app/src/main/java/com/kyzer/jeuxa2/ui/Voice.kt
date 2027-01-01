package com.kyzer.jeuxa2.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.kyzer.jeuxa2.AppViewModel
import com.kyzer.jeuxa2.R
import com.kyzer.jeuxa2.net.VoiceState
import com.kyzer.jeuxa2.net.VoiceStep

/** Place du micro sur la scène, à côté de l'adversaire ; son texte va dessous, ou à droite si [textAfter]. */
class VoiceSpot(val x: Int = 296, val y: Int = 9, val textAfter: Boolean = false)

/** L'appel audio, par-dessus n'importe quel jeu à deux : le micro près de l'adversaire, et ses messages. */
@Composable
fun VoiceLayer(vm: AppViewModel, opponent: String, spot: VoiceSpot = VoiceSpot()) {
    val reachable by vm.canTalk.collectAsState()
    val voice by vm.voice.collectAsState()
    if (reachable == null) return

    val context = LocalContext.current
    // Ce qu'on fera une fois le micro autorisé : demander, ou accepter.
    var next by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val action = next
        next = null
        if (context.allowed(Manifest.permission.RECORD_AUDIO)) action?.invoke()
        else vm.notice.value = "Sans l'accès au micro, pas d'appel. Tu peux l'autoriser dans les réglages Android de l'app."
    }
    val withMicrophone = { action: () -> Unit ->
        // Le Bluetooth sert seulement à trouver un casque : s'il est refusé, l'appel marche quand même.
        val wanted = listOfNotNull(Manifest.permission.RECORD_AUDIO, Manifest.permission.BLUETOOTH_CONNECT.takeIf { Build.VERSION.SDK_INT >= 31 })
        if (context.allowed(Manifest.permission.RECORD_AUDIO)) action() else {
            next = action
            permission.launch(wanted.toTypedArray())
        }
    }

    StageLayer {
        val asleep = reachable == false && voice.step == VoiceStep.OFF
        Microphone(voice, asleep, Modifier.offset(spot.x.dp, spot.y.dp)) {
            when (voice.step) {
                // Sans serveur, on explique pourquoi, sans demander l'accès au micro.
                VoiceStep.OFF -> if (asleep) vm.askToTalk() else withMicrophone(vm::askToTalk)
                VoiceStep.ASKING -> vm.cancelTalk()
                VoiceStep.ASKED -> withMicrophone(vm::acceptTalk)
                VoiceStep.JOINING, VoiceStep.ON -> vm.toggleSilence()
            }
        }
        status(voice, opponent)?.let { (text, warning) ->
            Box(
                Modifier.offset(if (spot.textAfter) (spot.x + 52).dp else (spot.x - 200).dp, if (spot.textAfter) (spot.y + 4).dp else (spot.y + 49).dp).width(244.dp),
                contentAlignment = if (spot.textAfter) Alignment.TopStart else Alignment.TopEnd,
            ) {
                Text(
                    text,
                    Modifier.clip(RoundedCornerShape(12.dp)).background(Palette.Panneau)
                        .border(1.dp, if (warning) Palette.Alerte else Palette.Bord, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
                    fontSize = 13.sp, lineHeight = 16.sp, textAlign = TextAlign.Center, color = if (warning) Palette.Alerte else Color.White,
                )
            }
        }
        if (voice.step == VoiceStep.ASKED) Request(opponent, onRefuse = vm::refuseTalk) { withMicrophone(vm::acceptTalk) }
    }
}

private fun Context.allowed(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/** Petit texte sous le micro, et s'il s'agit d'un avertissement. */
private fun status(v: VoiceState, opponent: String): Pair<String, Boolean>? = when {
    v.step == VoiceStep.ASKING -> "Demande envoyée à $opponent…" to false
    v.step == VoiceStep.JOINING -> "Connexion de l'appel…" to false
    v.step != VoiceStep.ON -> null
    v.peerSilent -> "$opponent a coupé le son : vous êtes en sourdine" to true
    v.silent -> "Micro et son coupés" to false
    else -> null
}

/** Bleu : appeler. Vert : on s'entend. Rouge barré : micro et son coupés. Gris : serveur injoignable. Il respire pendant l'attente. */
@Composable
private fun Microphone(v: VoiceState, asleep: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val waiting = v.step == VoiceStep.ASKING || v.step == VoiceStep.ASKED || v.step == VoiceStep.JOINING
    val breath by rememberInfiniteTransition(label = "micro").animateFloat(1f, 1.14f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "attente")
    val cut = v.silent && (v.step == VoiceStep.ON || v.step == VoiceStep.JOINING)
    val colors = when {
        cut -> listOf(Tone.ROUGE.top, Tone.ROUGE.bottom)
        v.step == VoiceStep.ON -> listOf(Color(0xFF7CFFB2), Color(0xFF068A68))
        waiting -> listOf(Tone.OR.top, Tone.OR.bottom)
        asleep -> listOf(Tone.INACTIF.top, Tone.INACTIF.bottom)
        else -> listOf(Tone.BLEU.top, Tone.BLEU.bottom)
    }
    val label = when {
        cut -> "Rétablir le micro et le son"
        v.step == VoiceStep.ON || v.step == VoiceStep.JOINING -> "Couper le micro et le son"
        v.step == VoiceStep.ASKING -> "Annuler la demande d'appel"
        v.step == VoiceStep.ASKED -> "Accepter l'appel"
        else -> "Parler avec l'autre joueur"
    }
    Box(
        modifier.size(46.dp).graphicsLayer { if (waiting) { scaleX = breath; scaleY = breath } }
            .clip(CircleShape).background(Brush.verticalGradient(colors)).border(1.5.dp, Color.White.copy(alpha = .6f), CircleShape)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(if (cut) R.drawable.ic_son_coupe else R.drawable.ic_micro), label, Modifier.size(26.dp), tint = Color.White)
    }
}

/** « Untel veut te parler ». */
@Composable
private fun BoxScope.Request(opponent: String, onRefuse: () -> Unit, onAccept: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.align(Alignment.TopCenter).offset(y = 74.dp).width(360.dp).clip(shape).background(Palette.Panneau).border(1.5.dp, Palette.Or, shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("$opponent veut te parler", Modifier.fillMaxWidth(), fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GameButton("Refuser", Modifier.weight(1f), Tone.BLEU, minHeight = 48.dp, padding = 8.dp, onClick = onRefuse)
            GameButton("Accepter", Modifier.weight(1f), minHeight = 48.dp, padding = 8.dp, onClick = onAccept)
        }
    }
}
