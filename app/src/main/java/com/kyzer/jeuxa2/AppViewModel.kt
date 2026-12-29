package com.kyzer.jeuxa2

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kyzer.jeuxa2.audio.LiveKitVoice
import com.kyzer.jeuxa2.core.Catalogue
import com.kyzer.jeuxa2.core.Effects
import com.kyzer.jeuxa2.core.Finished
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.Sfx
import com.kyzer.jeuxa2.core.Storage
import com.kyzer.jeuxa2.ginrami.ints
import com.kyzer.jeuxa2.maj.InstallReceiver
import com.kyzer.jeuxa2.maj.NewVersion
import com.kyzer.jeuxa2.maj.UpdateState
import com.kyzer.jeuxa2.maj.Updater
import com.kyzer.jeuxa2.net.Discovery
import com.kyzer.jeuxa2.net.GuestSession
import com.kyzer.jeuxa2.net.HostSession
import com.kyzer.jeuxa2.net.Identity
import com.kyzer.jeuxa2.net.Lan
import com.kyzer.jeuxa2.net.LanInvitation
import com.kyzer.jeuxa2.net.LanNode
import com.kyzer.jeuxa2.net.LanPlayer
import com.kyzer.jeuxa2.net.OnlineClient
import com.kyzer.jeuxa2.net.OnlinePlayer
import com.kyzer.jeuxa2.net.OnlineState
import com.kyzer.jeuxa2.net.Peer
import com.kyzer.jeuxa2.net.RelayGuestSession
import com.kyzer.jeuxa2.net.Session
import com.kyzer.jeuxa2.net.SessionState
import com.kyzer.jeuxa2.net.SoloSession
import com.kyzer.jeuxa2.net.Standby
import com.kyzer.jeuxa2.net.VoiceCall
import com.kyzer.jeuxa2.net.VoiceState
import com.kyzer.jeuxa2.net.VoiceStep
import com.kyzer.jeuxa2.scene.Arrival
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

sealed interface Screen {
    /** Création du personnage au premier lancement, puis modification. */
    data class Profile(val first: Boolean) : Screen
    data object Home : Screen
    data object Local : Screen
    data object Online : Screen
    data object OnlineSetup : Screen
    data object Solo : Screen
    data object Session : Screen
}

/** Partie sauvegardée sur ce téléphone, à reprendre avec le même joueur. */
data class Resumable(val gameId: String, val opponentId: String, val opponent: String, val data: JSONObject)

/** Invitation reçue, quel que soit le réseau. */
data class Incoming(val key: Any, val from: Peer, val game: GameDef, val target: Int, val accept: () -> Unit, val decline: () -> Unit)

/** Invitation envoyée, en attente de réponse. */
data class Outgoing(val to: Peer, val cancel: () -> Unit)

/** Toutes les fonctions sont appelées depuis le thread principal ; les réponses du réseau y sont ramenées. */
class AppViewModel(app: Application) : AndroidViewModel(app), OnlineClient.Events {
    private val storage = Storage(app)
    private val discovery = Discovery(app)
    private var lan: LanNode? = null
    val online = OnlineClient(this)
    val updater = Updater(app) { storage.serverUrl }
    val effects = Effects(app, storage)

    // ------------------------------------------------------------ Appel audio

    val voice = MutableStateFlow(VoiceState())

    /** Vrai pendant une partie en ligne, si le serveur sait relier un appel. */
    val canTalk = MutableStateFlow(false)

    private val call: VoiceCall = VoiceCall(
        engine = LiveKitVoice(app, onJoined = { voiceJoined() }, onLost = { voiceLost() }),
        say = { word -> relay?.send(JSONObject().put("t", "voice").put("a", word)) },
        requestAccess = { online.table?.let { online.send(JSONObject().put("t", "voice").put("table", it)) } },
        later = { ms, block -> viewModelScope.launch { delay(ms); block() } },
        peerName = { (session.value as? SessionState.Playing)?.opponent ?: "L'autre joueur" },
        notice = { notice.value = it },
        onChange = { onVoiceChange(it) },
    )

    private fun voiceJoined() {
        call.joined()
    }

    private fun voiceLost() {
        call.lost()
    }

    private fun onVoiceChange(state: VoiceState) {
        if (state.step == VoiceStep.ASKED && voice.value.step != VoiceStep.ASKED) {
            effects.play(Sfx.MY_TURN)
            effects.buzz()
        }
        voice.value = state
        standby.talk(state.step != VoiceStep.OFF && state.step != VoiceStep.ASKED)
    }

    fun askToTalk() = call.ask()
    fun cancelTalk() = call.cancel()
    fun acceptTalk() = call.accept()
    fun refuseTalk() = call.refuse()
    fun toggleSilence() = call.toggleSilence()

    override fun onVoice(url: String, token: String, why: String) = if (why.isEmpty()) call.access(url, token) else call.denied(why)

    val screen = MutableStateFlow<Screen>(if (storage.avatar.isEmpty()) Screen.Profile(first = true) else Screen.Home)
    val session = MutableStateFlow<SessionState?>(null)
    val lanPlayers = MutableStateFlow<List<LanPlayer>>(emptyList())
    val playerName = MutableStateFlow(storage.playerName)
    val avatar = MutableStateFlow(storage.avatar)
    val turnSeconds = MutableStateFlow(storage.turnSeconds)
    val target = MutableStateFlow(storage.target)
    val history = MutableStateFlow(storage.history())
    val resumable = MutableStateFlow(readResumable())
    val game = MutableStateFlow(Catalogue.games.first())

    /** Jeux qui ont une partie contre le bot à reprendre, la dernière jouée d'abord. */
    val soloGames = MutableStateFlow(storage.soloGames())
    private var soloOpened = false
    val incoming = MutableStateFlow<Incoming?>(null)
    val outgoing = MutableStateFlow<Outgoing?>(null)

    /** Petit message à montrer une fois (refus, joueur injoignable…). */
    val notice = MutableStateFlow<String?>(null)

    private var current: Session? = null

    /** Change à chaque partie : les messages d'une ancienne partie sont ignorés. */
    private var generation = 0
    private var wantsResume = false
    private var visible = false

    // Partie en ligne : l'un ou l'autre selon qui a invité.
    private var onlineHost: HostSession? = null
    private var onlineGuest: RelayGuestSession? = null
    private var relay: OnlineClient.Relay? = null

    val serverUrl get() = storage.serverUrl
    val hasPassword get() = storage.password.isNotEmpty()

    private fun identity() =
        Identity(storage.playerId, playerName.value.ifBlank { "Joueur" }, avatar.value, BuildConfig.VERSION_CODE)

    private fun onMain(block: () -> Unit) {
        viewModelScope.launch(Dispatchers.Main) { block() }
    }

    // ------------------------------------------------------------ Vie de l'app

    fun onVisible() {
        visible = true
        Push.appVisible = true
        Push.hideAll(getApplication())
        current?.setPaused(false)
        standby.show()
        joinNetworks()
        checkUpdate()
    }

    fun onHidden() {
        visible = false
        Push.appVisible = false
        current?.setPaused(true)
        // Pendant une partie à deux, la connexion de la partie tient encore un moment ; tout le reste s'arrête.
        val playing = current
        if (playing == null || playing is SoloSession) leaveNetworks() else {
            leaveSearch()
            if (online.table == null) online.disconnect()
            standby.hide()
        }
    }

    private val standby = Standby(
        later = { ms, block -> viewModelScope.launch { delay(ms); block() } },
        onSleep = ::sleep, onWake = { current?.setAsleep(false) },
    )

    /** L'app n'est plus à l'écran depuis un moment : la partie se met en veille, l'autre me voit déconnecté. */
    private fun sleep() {
        // Une invitation sans réponse est retirée.
        outgoing.value?.cancel?.invoke()
        outgoing.value = null
        call.stop()
        current?.setAsleep(true)
        val table = online.table
        // La table est gardée : on la retrouve en se reconnectant.
        online.disconnect()
        table?.let { onPeer(it, false) }
    }

    /** Devient visible des autres joueurs, sur le Wi-Fi et en ligne, dès que l'app est ouverte. */
    private fun joinNetworks() {
        if (!visible || avatar.value.isEmpty()) return
        if (lan == null) {
            viewModelScope.launch {
                val node = withContext(Dispatchers.IO) {
                    runCatching {
                        LanNode(
                            ::identity, newSocket = { Lan.wifiSocket(getApplication()) },
                            onInvitation = { onMain { lanInvitation(it) } },
                            onWithdrawn = { i -> onMain { if (incoming.value?.key === i) incoming.value = null } },
                        )
                    }.getOrNull()
                } ?: return@launch
                if (!visible || lan != null) node.close() else {
                    lan = node
                    discovery.start(identity(), node.port) { list -> onMain { mergeLan(list) } }
                }
            }
        }
        if (hasPassword) online.connect(storage.serverUrl, storage.password, identity())
    }

    /** Ne cherche plus les joueurs du Wi-Fi, et n'est plus trouvé par eux. */
    private fun leaveSearch() {
        discovery.stop()
        lan?.close()
        lan = null
        lanPlayers.value = emptyList()
    }

    private fun leaveNetworks() {
        leaveSearch()
        incoming.value = null
        outgoing.value?.cancel?.invoke()
        outgoing.value = null
        online.disconnect()
    }

    fun checkUpdate() {
        if (current == null) viewModelScope.launch { updater.check() }
    }

    fun download(v: NewVersion) {
        viewModelScope.launch { updater.download(v) }
    }

    fun installUpdate() {
        InstallReceiver.onEnd = updater::installEnded
        viewModelScope.launch { updater.install() }
    }

    // ------------------------------------------------------------ Réglages

    fun editProfile() {
        screen.value = Screen.Profile(first = false)
    }

    fun saveProfile(name: String, avatarId: String) {
        storage.playerName = name.trim().take(20)
        storage.avatar = avatarId
        playerName.value = storage.playerName
        avatar.value = avatarId
        // Se présente à nouveau, sous son nouveau visage.
        leaveNetworks()
        joinNetworks()
        home()
    }

    fun setTurnSeconds(seconds: Int) {
        storage.turnSeconds = seconds
        turnSeconds.value = seconds
    }

    /** Temps par tour dans ce jeu : le dernier réglage, s'il y est proposé. */
    fun turnFor(game: GameDef) = turnSeconds.value.takeIf { it in game.turnChoices } ?: 60

    /** Points à atteindre dans le jeu choisi : le dernier réglage, s'il existe pour ce jeu. */
    fun targetFor(game: GameDef) = target.value.takeIf { it in game.targets } ?: game.defaultTarget

    fun setTarget(points: Int) {
        storage.target = points
        target.value = points
    }

    fun saveServer(address: String, password: String) {
        storage.serverUrl = address.trim().trimEnd('/').let { if (it.startsWith("http")) it else "https://$it" }
        storage.password = password.trim()
        online.disconnect()
        joinNetworks()
        screen.value = Screen.Online
    }

    // ------------------------------------------------------------ Navigation

    fun open(target: Screen) {
        resumable.value = readResumable()
        soloGames.value = storage.soloGames()
        if (target == Screen.Solo && !soloOpened) {
            // Après un redémarrage de l'app, la partie laissée en plan est proposée tout de suite.
            soloOpened = true
            soloGames.value.firstNotNullOfOrNull(Catalogue::find)?.let { game.value = it }
        }
        screen.value = if (target == Screen.Online && !hasPassword) Screen.OnlineSetup else target
    }

    fun home() {
        closeSession()
        history.value = storage.history()
        resumable.value = readResumable()
        screen.value = Screen.Home
        checkUpdate()
    }

    // ------------------------------------------------------------ Arrivée du plateau

    private var arrived: String? = null
    private var lastArrival: Arrival? = null

    /** Comment le plateau arrive dans la partie [match], jamais deux fois de suite pareil ; null s'il est déjà en place. */
    fun arrivalFor(match: String): Arrival? {
        if (match == arrived) return null
        arrived = match
        return Arrival.entries.filter { it != lastArrival }.random().also { lastArrival = it }
    }

    // ------------------------------------------------------------ Invitations sur le Wi-Fi

    private val manual = mutableListOf<LanPlayer>()

    private fun mergeLan(found: List<LanPlayer>) {
        lanPlayers.value = (found + manual).distinctBy { it.peer.id }
    }

    /** Cherche un joueur à une adresse saisie, quand la détection automatique est bloquée par le réseau. */
    fun findByAddress(text: String) {
        val host = text.trim()
        val valid = Regex("""\d{1,3}(\.\d{1,3}){3}""").matches(host) && host.split(".").all { it.toInt() <= 255 }
        val node = lan
        if (!valid || node == null) {
            notice.value = "Cette adresse n'est pas valide."
            return
        }
        viewModelScope.launch {
            val player = withContext(Dispatchers.IO) { node.probe(host) }
            if (player == null) notice.value = "Personne à cette adresse. L'app est-elle ouverte sur l'autre téléphone ?"
            else {
                manual.removeAll { it.peer.id == player.peer.id }
                manual += player
                mergeLan(lanPlayers.value.filter { it.peer.id != player.peer.id })
            }
        }
    }

    fun invite(to: LanPlayer, resume: Boolean) {
        val node = lan ?: return
        val game = game.value
        closeSession()
        val gen = ++generation
        viewModelScope.launch {
            val saved = resumable.value?.takeIf { resume }?.data
            val points = pointsOf(saved, game)
            val host = withContext(Dispatchers.IO) {
                runCatching {
                    HostSession(game, identity(), saved, turnFor(game) * 1000L, points, invited = to.peer, onState = { onState(gen, it) }, onSave = storage::saveGame)
                }.getOrNull()
            }
            if (host == null || gen != generation) {
                host?.stop()
                return@launch
            }
            current = host
            val cancel = node.invite(to, game.id, points, host.port) { why ->
                onMain {
                    if (gen != generation) return@onMain
                    outgoing.value = null
                    if (why == null) screen.value = Screen.Session else {
                        closeSession()
                        notice.value = why
                    }
                }
            }
            outgoing.value = Outgoing(to.peer) {
                cancel()
                closeSession()
            }
        }
    }

    private fun lanInvitation(i: LanInvitation) {
        val game = Catalogue.find(i.game)
        when {
            game == null || updater.state.value !is UpdateState.Ok -> i.decline("Ce joueur doit d'abord mettre l'app à jour.")
            busy() -> i.decline("${playerName.value} est déjà occupé.")
            else -> receive(
                Incoming(i, i.from, game, i.target, accept = {
                    i.accept()
                    closeSession()
                    val gen = ++generation
                    screen.value = Screen.Session
                    current = GuestSession(i.host, i.port, identity(), { Lan.wifiSocket(getApplication()) }) { onState(gen, it) }
                }, decline = { i.decline() })
            )
        }
    }

    /** Une partie reprise garde son nombre de points d'origine. */
    private fun pointsOf(saved: JSONObject?, game: GameDef) =
        saved?.optJSONObject("state")?.optInt("target")?.takeIf { it > 0 } ?: targetFor(game)

    private fun busy() = current != null || outgoing.value != null || incoming.value != null

    private fun receive(i: Incoming) {
        incoming.value = i
        effects.play(Sfx.MY_TURN)
        effects.buzz()
    }

    fun answer(accept: Boolean) {
        val i = incoming.value ?: return
        incoming.value = null
        if (accept) i.accept() else i.decline()
    }

    // ------------------------------------------------------------ Invitations en ligne

    fun invite(to: OnlinePlayer, resume: Boolean) {
        closeSession()
        wantsResume = resume
        online.send(JSONObject().put("t", "invite").put("to", to.peer.id).put("game", game.value.id)
            .put("target", pointsOf(resumable.value?.takeIf { resume }?.data, game.value)))
        outgoing.value = Outgoing(to.peer) {
            online.send(JSONObject().put("t", "cancel"))
            outgoing.value = null
        }
    }

    override fun onWelcome() = Push.token { online.send(JSONObject().put("t", "fcm").put("token", it)) }

    override fun onInvite(invite: String, from: Peer, game: String, target: Int) {
        val reply = { type: String -> online.send(JSONObject().put("t", type).put("invite", invite)) }
        val def = Catalogue.find(game)
        if (def == null || busy() || updater.state.value !is UpdateState.Ok) {
            if (incoming.value?.key != invite) reply("decline")
            return
        }
        receive(Incoming(invite, from, def, target, accept = { reply("accept") }, decline = { reply("decline") }))
    }

    override fun onInviteEnd(invite: String) {
        if (incoming.value?.key == invite) incoming.value = null
    }

    override fun onInviteFailed(why: String) {
        outgoing.value = null
        notice.value = why
    }

    override fun onStart(table: String, host: Boolean, game: String, peer: Peer) {
        val def = Catalogue.find(game) ?: return
        outgoing.value = null
        incoming.value = null
        val gen = ++generation
        val link = online.Relay(table)
        relay = link
        canTalk.value = (online.state.value as? OnlineState.Connected)?.voice == true
        screen.value = Screen.Session
        current = if (host) {
            val saved = readResumable()?.takeIf { wantsResume && it.opponentId == peer.id && it.gameId == game }?.data
            HostSession(def, identity(), saved, turnFor(def) * 1000L, targetFor(def), port = null, invited = peer, onState = { onState(gen, it) }, onSave = storage::saveGame)
                .also { onlineHost = it }
        } else {
            RelayGuestSession(identity(), link) { onState(gen, it) }.also { onlineGuest = it }
        }
    }

    override fun onRelay(table: String, message: JSONObject) {
        val link = relay ?: return
        if (message.optString("t") == "voice") return call.receive(message.optString("a"))
        // L'invité a pu se présenter avant que l'hôte soit prêt : il recommence à chaque retour de l'autre.
        onlineHost?.receive(link, message)
        onlineGuest?.receive(message)
    }

    override fun onPeer(table: String, online: Boolean) {
        onlineGuest?.peerOnline(online)
        val host = onlineHost ?: return
        // Nouveau canal à chaque retour, pour que l'invité se présente à nouveau.
        if (!online) relay?.let(host::lost)
        relay = this.online.Relay(table)
    }

    override fun onTableEnd() {
        onlineGuest?.hostLeft()
        if (onlineHost != null) {
            val name = (session.value as? SessionState.Playing)?.opponent ?: "L'autre joueur"
            closeSession()
            session.value = SessionState.Ended("$name a quitté la table. Tu pourras reprendre la partie en l'invitant à nouveau.")
        }
    }

    // ------------------------------------------------------------ Parties

    /** Partie contre le bot : celle qui est gardée pour ce jeu si [resume], sinon une nouvelle, qui la remplace. */
    fun solo(resume: Boolean) {
        val def = game.value
        val bot = def.bot ?: return
        closeSession()
        val gen = ++generation
        screen.value = Screen.Session
        current = SoloSession(
            def, bot, turnFor(def) * 1000L, targetFor(def), saved = if (resume) storage.savedSolo(def.id) else null, onSave = { storage.saveSolo(def.id, it) },
        ) { onState(gen, it) }
    }

    fun act(type: String, card: Int = -1) {
        act(JSONObject().put("t", type).put("c", card))
    }

    fun act(action: JSONObject) {
        current?.act(action)
    }

    /** Le menu de la table s'ouvre ou se ferme. */
    fun menuOpen(open: Boolean) {
        current?.setMenu(open)
    }

    private fun closeSession() {
        generation++
        arrived = null
        call.stop()
        canTalk.value = false
        current?.stop()
        online.table?.let { online.send(JSONObject().put("t", "leave").put("table", it)) }
        online.table = null
        current = null
        onlineHost = null
        onlineGuest = null
        relay = null
        outgoing.value = null
        session.value = null
        if (!visible) leaveNetworks()
    }

    private fun onState(gen: Int, state: SessionState) = onMain {
        if (gen != generation) return@onMain
        session.value = state
        if (state is SessionState.Playing && !state.solo) recordIfFinished(state)
    }

    private fun recordIfFinished(s: SessionState.Playing) {
        if (s.view.optString("phase") != "MATCH_OVER") return
        // « final » : pour un jeu où les scores à égalité ne disent pas qui a gagné.
        val scores = (s.view.optJSONArray("final") ?: s.view.getJSONArray("scores")).ints()
        val me = s.view.getInt("me")
        storage.addFinished(
            Finished(s.view.getString("match"), s.gameId, s.opponent, scores[me], scores[1 - me], System.currentTimeMillis())
        )
    }

    private fun readResumable(): Resumable? {
        val j = storage.savedGame() ?: return null
        val id = j.optString("game")
        if (Catalogue.find(id) == null) return null
        return Resumable(id, j.optString("guestId"), j.optString("guestName"), j)
    }

    override fun onCleared() {
        visible = false
        InstallReceiver.onEnd = null
        closeSession()
        leaveNetworks()
    }
}
