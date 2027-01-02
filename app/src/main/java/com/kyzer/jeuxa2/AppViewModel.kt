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
import com.kyzer.jeuxa2.core.Saves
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
import com.kyzer.jeuxa2.net.OnlineState
import com.kyzer.jeuxa2.net.Opponent
import com.kyzer.jeuxa2.net.Peer
import com.kyzer.jeuxa2.net.Presence
import com.kyzer.jeuxa2.net.ROBI
import com.kyzer.jeuxa2.net.RelayGuestSession
import com.kyzer.jeuxa2.net.Session
import com.kyzer.jeuxa2.net.SessionState
import com.kyzer.jeuxa2.net.SoloSession
import com.kyzer.jeuxa2.net.Standby
import com.kyzer.jeuxa2.net.VoiceCall
import com.kyzer.jeuxa2.net.VoiceState
import com.kyzer.jeuxa2.net.VoiceStep
import com.kyzer.jeuxa2.net.leftMessage
import com.kyzer.jeuxa2.net.roster
import com.kyzer.jeuxa2.scene.Arrival
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

sealed interface Screen {
    /** Création du personnage au premier lancement, puis modification. */
    data class Profile(val first: Boolean) : Screen

    /** Les joueurs, bot compris. */
    data object Home : Screen

    /** À quoi jouer avec [peer]. */
    data class Games(val peer: Peer) : Screen
    data object History : Screen
    data object Settings : Screen
    data object Session : Screen
}

/** Invitation reçue, quel que soit le réseau. */
data class Incoming(val key: Any, val from: Peer, val game: GameDef, val target: Int, val resume: Boolean, val accept: () -> Unit, val decline: () -> Unit)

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

    /** Pendant une partie à deux : vrai si le serveur peut relier un appel, faux sinon. Null contre le bot. */
    val canTalk = MutableStateFlow<Boolean?>(null)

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

    fun askToTalk() {
        if (canTalk.value == true) call.ask()
        else notice.value = "Le micro passe par le serveur, et ce téléphone ne le joint pas pour l'instant. La partie continue normalement."
    }

    private fun updateTalk() {
        canTalk.value = if (current == null || current is SoloSession) null
        else online.table != null && (online.state.value as? OnlineState.Connected)?.voice == true
    }

    fun cancelTalk() = call.cancel()
    fun acceptTalk() = call.accept()
    fun refuseTalk() = call.refuse()
    fun toggleSilence() = call.toggleSilence()

    override fun onVoice(url: String, token: String, why: String) = if (why.isEmpty()) call.access(url, token) else call.denied(why)

    val screen = MutableStateFlow<Screen>(if (storage.avatar.isEmpty()) Screen.Profile(first = true) else Screen.Home)
    val session = MutableStateFlow<SessionState?>(null)
    private val lanPlayers = MutableStateFlow<List<LanPlayer>>(emptyList())
    val playerName = MutableStateFlow(storage.playerName)
    val avatar = MutableStateFlow(storage.avatar)
    val turnSeconds = MutableStateFlow(storage.turnSeconds)
    val target = MutableStateFlow(storage.target)
    val history = MutableStateFlow(storage.history())
    val game = MutableStateFlow(Catalogue.games.first())

    /** Jeux à reprendre avec chaque joueur, bot compris, le dernier joué d'abord. */
    private val ongoing = MutableStateFlow(readOngoing())
    private val known = MutableStateFlow(storage.knownPlayers)

    /** Tous les joueurs à montrer à l'accueil. */
    val opponents: StateFlow<List<Opponent>> = combine(online.players, known, lanPlayers, ongoing) { a, b, c, d -> roster(a, b, c, d) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, roster(emptyList(), known.value, emptyList(), ongoing.value))

    /** Le serveur ne répond pas : on cherche les joueurs sur le Wi-Fi. */
    val offline = MutableStateFlow(false)
    val incoming = MutableStateFlow<Incoming?>(null)
    val outgoing = MutableStateFlow<Outgoing?>(null)

    /** Petit message à montrer une fois (refus, joueur injoignable…). */
    val notice = MutableStateFlow<String?>(null)

    private var current: Session? = null

    /** Change à chaque partie : les messages d'une ancienne partie sont ignorés. */
    private var generation = 0
    private var wantsResume = false
    private val shown = MutableStateFlow(false)
    private val visible get() = shown.value

    // Partie en ligne : l'un ou l'autre selon qui a invité.
    private var onlineHost: HostSession? = null
    private var onlineGuest: RelayGuestSession? = null
    private var relay: OnlineClient.Relay? = null

    init {
        viewModelScope.launch {
            online.players.collect { list ->
                if (list.isNotEmpty()) {
                    known.value = list.map { it.peer }
                    storage.knownPlayers = known.value
                }
            }
        }
        viewModelScope.launch { online.state.collect { updateTalk() } }
        viewModelScope.launch {
            combine(shown, online.state) { here, state -> here to (state is OnlineState.Connected) }.distinctUntilChanged().collectLatest { (here, connected) ->
                if (!here || connected) {
                    offline.value = false
                    leaveSearch()
                } else {
                    if (hasPassword) delay(OFFLINE_MS)
                    offline.value = true
                    search()
                }
            }
        }
    }

    val serverUrl get() = storage.serverUrl
    val hasPassword get() = storage.password.isNotEmpty()

    private fun identity() =
        Identity(storage.playerId, playerName.value.ifBlank { "Joueur" }, avatar.value, BuildConfig.VERSION_CODE)

    private fun onMain(block: () -> Unit) {
        viewModelScope.launch(Dispatchers.Main) { block() }
    }

    // ------------------------------------------------------------ Vie de l'app

    fun onVisible() {
        shown.value = true
        Push.appVisible = true
        Push.hideAll(getApplication())
        current?.setPaused(false)
        standby.show()
        joinNetworks()
        checkUpdate()
    }

    fun onHidden() {
        shown.value = false
        Push.appVisible = false
        current?.setPaused(true)
        // Pendant une partie à deux, la connexion de la partie tient encore un moment ; tout le reste s'arrête.
        val playing = current
        if (playing == null || playing is SoloSession) leaveNetworks() else {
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

    /** Devient visible des autres joueurs dès que l'app est ouverte : par le serveur, ou sur le Wi-Fi s'il ne répond pas. */
    private fun joinNetworks() {
        if (!visible || avatar.value.isEmpty()) return
        if (hasPassword) online.connect(storage.serverUrl, storage.password, identity())
        if (offline.value) search()
    }

    /** Sans serveur, se montre aux joueurs du même Wi-Fi et les cherche. */
    private fun search() {
        if (lan != null || avatar.value.isEmpty()) return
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
            if (!offline.value || lan != null) node.close() else {
                lan = node
                discovery.start(identity(), node.port) { list -> onMain { if (lan === node) mergeLan(list) } }
            }
        }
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

    fun update(v: NewVersion) {
        InstallReceiver.onEnd = updater::installEnded
        viewModelScope.launch { updater.update(v) }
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
        home()
    }

    // ------------------------------------------------------------ Navigation

    fun open(target: Screen) {
        screen.value = target
    }

    /** Choisit un joueur : le dernier jeu laissé en cours avec lui est proposé tout de suite. */
    fun choose(o: Opponent) {
        o.ongoing.firstNotNullOfOrNull(Catalogue::find)?.let { game.value = it }
        screen.value = Screen.Games(o.peer)
    }

    fun home() {
        closeSession()
        history.value = storage.history()
        screen.value = Screen.Home
        checkUpdate()
    }

    /** Joue au jeu choisi avec ce joueur, par le chemin qui permet de le joindre. */
    fun play(with: Opponent, resume: Boolean) {
        when (with.presence) {
            Presence.BOT -> solo(resume)
            Presence.NEAR -> lanPlayers.value.firstOrNull { it.peer.id == with.peer.id }?.let { inviteNearby(it, resume) }
            else -> inviteOnline(with.peer, resume)
        }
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
            notice.value = if (valid) "Cette recherche ne sert que sans connexion au serveur : ici, les joueurs sont déjà à l'accueil." else "Cette adresse n'est pas valide."
            return
        }
        viewModelScope.launch {
            val player = withContext(Dispatchers.IO) { node.probe(host) }
            if (player == null) notice.value = "Personne à cette adresse. L'app est-elle ouverte sur l'autre téléphone ?"
            else {
                manual.removeAll { it.peer.id == player.peer.id }
                manual += player
                mergeLan(lanPlayers.value.filter { it.peer.id != player.peer.id })
                screen.value = Screen.Home
            }
        }
    }

    private fun inviteNearby(to: LanPlayer, resume: Boolean) {
        val node = lan ?: return
        val game = game.value
        closeSession()
        val gen = ++generation
        viewModelScope.launch {
            val known = storage.duo(game.id, to.peer.id)
            val saved = known?.takeIf { resume && Saves.ongoing(it) }
            val points = pointsOf(saved, game)
            val host = withContext(Dispatchers.IO) {
                runCatching {
                    HostSession(game, identity(), saved, turnFor(game) * 1000L, points, invited = to.peer, after = known?.optLong("at") ?: 0, onState = { onState(gen, it) }, onSave = ::keep)
                }.getOrNull()
            }
            if (host == null || gen != generation) {
                host?.stop()
                return@launch
            }
            current = host
            updateTalk()
            val cancel = node.invite(to, game.id, points, saved != null, host.port) { why ->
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
                Incoming(i, i.from, game, i.target, i.resume, accept = {
                    i.accept()
                    closeSession()
                    val gen = ++generation
                    screen.value = Screen.Session
                    current = GuestSession(i.host, i.port, identity(), { Lan.wifiSocket(getApplication()) }, ::keep) { onState(gen, it) }
                    updateTalk()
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

    private fun inviteOnline(to: Peer, resume: Boolean) {
        closeSession()
        wantsResume = resume
        val saved = if (resume) storage.duo(game.value.id, to.id) else null
        online.send(JSONObject().put("t", "invite").put("to", to.id).put("game", game.value.id).put("target", pointsOf(saved, game.value)).put("resume", resume))
        outgoing.value = Outgoing(to) {
            online.send(JSONObject().put("t", "cancel"))
            outgoing.value = null
        }
    }

    override fun onWelcome() = Push.token { online.send(JSONObject().put("t", "fcm").put("token", it)) }

    override fun onInvite(invite: String, from: Peer, game: String, target: Int, resume: Boolean) {
        val reply = { type: String -> online.send(JSONObject().put("t", type).put("invite", invite)) }
        val def = Catalogue.find(game)
        if (def == null || busy() || updater.state.value !is UpdateState.Ok) {
            if (incoming.value?.key != invite) reply("decline")
            return
        }
        receive(Incoming(invite, from, def, target, resume, accept = { reply("accept") }, decline = { reply("decline") }))
    }

    override fun onInviteEnd(invite: String) {
        if (incoming.value?.key == invite) incoming.value = null
    }

    override fun onInviteFailed(why: String) {
        outgoing.value = null
        notice.value = why
    }

    override fun onStart(table: String, host: Boolean, game: String, peer: Peer, saved: JSONObject?) {
        val def = Catalogue.find(game) ?: return
        outgoing.value = null
        incoming.value = null
        val gen = ++generation
        val link = online.Relay(table)
        relay = link
        screen.value = Screen.Session
        current = if (host) {
            // Le serveur a la dernière version, sauf s'il vient tout juste de revenir et que la mienne est encore en route.
            saved?.let(storage::keepDuo)
            val known = storage.duo(game, peer.id)
            // L'hôte propose aussi le réseau local : l'invité y passe tout seul s'il peut l'y joindre.
            HostSession(
                def, identity(), known?.takeIf { wantsResume && Saves.ongoing(it) }, turnFor(def) * 1000L, targetFor(def), address = Lan::localIp, invited = peer,
                after = known?.optLong("at") ?: 0, onState = { onState(gen, it) }, onSave = ::keep,
            ).also { onlineHost = it }
        } else {
            val socket = { if (Lan.localIp() == null) null else Lan.wifiSocket(getApplication()) }
            RelayGuestSession(identity(), link, socket, ::keep) { onState(gen, it) }.also { onlineGuest = it }
        }
        updateTalk()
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

    override fun onTableEnd(lost: Boolean) {
        // Le serveur a redémarré pendant une partie en direct : elle n'a pas besoin de lui, seul le micro en dépend.
        if (lost && (onlineHost?.isDirect == true || onlineGuest?.isDirect == true)) return updateTalk()
        onlineGuest?.hostLeft()
        if (onlineHost != null) {
            val why = leftMessage(session.value as? SessionState.Playing)
            closeSession()
            session.value = SessionState.Ended(why)
        }
    }

    // ------------------------------------------------------------ Parties à deux gardées

    /** Un coup vient d'être joué : ce téléphone en garde une copie, et le serveur la version commune. Hors du thread principal. */
    private fun keep(g: JSONObject) {
        if (storage.keepDuo(g)) online.send(JSONObject().put("t", "save").put("g", g))
    }

    /** À la connexion, chacun donne à l'autre ce qu'il a de plus avancé : ici, les parties jouées sans le serveur. */
    override fun onGames(list: List<JSONObject>) {
        val (send, load) = Saves.compare(storage.duos(), list, storage.playerId)
        send.forEach { online.send(JSONObject().put("t", "save").put("g", it)) }
        load.forEach { (game, other) -> online.send(JSONObject().put("t", "load").put("game", game).put("with", other)) }
    }

    override fun onSaved(g: JSONObject) {
        if (storage.keepDuo(g)) ongoing.value = readOngoing()
    }

    // ------------------------------------------------------------ Parties

    /** Partie contre le bot : celle qui est gardée pour ce jeu si [resume], sinon une nouvelle, qui la remplace. */
    private fun solo(resume: Boolean) {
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
        canTalk.value = null
        current?.stop()
        online.table?.let { online.send(JSONObject().put("t", "leave").put("table", it)) }
        online.table = null
        current = null
        onlineHost = null
        onlineGuest = null
        relay = null
        outgoing.value = null
        session.value = null
        ongoing.value = readOngoing()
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

    private fun readOngoing(): Map<String, List<String>> {
        fun real(ids: List<String>) = ids.filter { Catalogue.find(it) != null }
        return storage.duos().filter(Saves::ongoing).groupBy({ Saves.otherOf(it, storage.playerId).orEmpty() }, { it.optString("game") }).mapValues { real(it.value) } +
            (ROBI.id to real(storage.soloGames()))
    }

    override fun onCleared() {
        shown.value = false
        InstallReceiver.onEnd = null
        closeSession()
        leaveNetworks()
    }

    private companion object {
        /** Temps laissé au serveur pour répondre avant de chercher sur le Wi-Fi. */
        const val OFFLINE_MS = 4_000L
    }
}
