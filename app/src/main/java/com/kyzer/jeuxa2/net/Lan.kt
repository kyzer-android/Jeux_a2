package com.kyzer.jeuxa2.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.Socket

/** Une partie trouvée sur le réseau. */
data class FoundGame(val key: String, val player: String, val gameId: String, val host: String, val port: Int)

object Lan {
    /** Adresse IPv4 locale à communiquer à l'autre joueur (Wi-Fi ou partage de connexion). */
    fun localIp(): String? = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.name.startsWith("tun") && !it.name.startsWith("rmnet") }
            .sortedByDescending { it.name.startsWith("wlan") || it.name.startsWith("ap") || it.name.startsWith("swlan") }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    } catch (_: IOException) {
        null
    }

    /**
     * Un socket forcé sur le Wi-Fi. Sans ça, quand le Wi-Fi n'a pas internet
     * (partage de connexion sans data), Android enverrait tout vers la 4G.
     */
    fun wifiSocket(context: Context): Socket {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        val wifi = cm.allNetworks.firstOrNull {
            cm.getNetworkCapabilities(it)?.run {
                hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            } == true
        }
        return try {
            wifi?.socketFactory?.createSocket() ?: Socket()
        } catch (_: IOException) {
            Socket()
        }
    }
}

/** Annonce et recherche de parties sur le réseau local (mDNS, via NsdManager). */
class Discovery(context: Context) {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val lock = context.applicationContext.getSystemService(WifiManager::class.java)
        .createMulticastLock("jeuxa2").apply { setReferenceCounted(false) }

    private var advert: NsdManager.RegistrationListener? = null
    private var search: SearchListener? = null

    fun advertise(player: String, gameId: String, port: Int) {
        stopAdvertising()
        val info = NsdServiceInfo().apply {
            serviceName = "JeuxA2 $player"
            serviceType = TYPE
            setPort(port)
            setAttribute("game", gameId)
            setAttribute("player", player)
            // Secours : certains téléphones ne renvoient qu'une adresse IPv6 inutilisable.
            Lan.localIp()?.let { setAttribute("ip", it) }
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) = Unit
            override fun onServiceUnregistered(i: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) = Unit
            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) = Unit
        }
        // En cas d'échec, la connexion par adresse IP reste possible.
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onSuccess { advert = listener }
    }

    fun stopAdvertising() {
        advert?.let { runCatching { nsd.unregisterService(it) } }
        advert = null
    }

    fun search(onChange: (List<FoundGame>) -> Unit) {
        stopSearch()
        runCatching { lock.acquire() }
        val listener = SearchListener(onChange)
        runCatching { nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onSuccess { search = listener }
    }

    fun stopSearch() {
        search?.let {
            it.active = false
            runCatching { nsd.stopServiceDiscovery(it) }
        }
        search = null
        runCatching { if (lock.isHeld) lock.release() }
    }

    private inner class SearchListener(val onChange: (List<FoundGame>) -> Unit) : NsdManager.DiscoveryListener {
        @Volatile var active = true
        private val found = linkedMapOf<String, FoundGame>()

        // Android ne sait résoudre qu'un service à la fois : on fait la queue.
        private val queue = ArrayDeque<NsdServiceInfo>()
        private var resolving = false

        override fun onDiscoveryStarted(type: String) = Unit
        override fun onDiscoveryStopped(type: String) = Unit
        override fun onStartDiscoveryFailed(type: String, code: Int) = Unit
        override fun onStopDiscoveryFailed(type: String, code: Int) = Unit

        @Synchronized
        override fun onServiceFound(info: NsdServiceInfo) {
            queue += info
            next()
        }

        @Synchronized
        override fun onServiceLost(info: NsdServiceInfo) {
            found.remove(info.serviceName)
            notifyChange()
        }

        private fun next() {
            if (resolving || !active) return
            val info = queue.removeFirstOrNull() ?: return
            resolving = true
            @Suppress("DEPRECATION")
            val started = runCatching {
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(i: NsdServiceInfo, code: Int) = done(null)
                    override fun onServiceResolved(i: NsdServiceInfo) = done(i)
                })
            }
            if (started.isFailure) resolving = false
        }

        @Synchronized
        private fun done(info: NsdServiceInfo?) {
            resolving = false
            info?.let(::toGame)?.let { found[it.key] = it; notifyChange() }
            next()
        }

        private fun toGame(i: NsdServiceInfo): FoundGame? {
            fun attr(k: String) = i.attributes[k]?.toString(Charsets.UTF_8)
            @Suppress("DEPRECATION")
            val resolved = (i.host as? Inet4Address)?.hostAddress
            return FoundGame(
                key = i.serviceName,
                player = attr("player") ?: i.serviceName,
                gameId = attr("game") ?: return null,
                host = resolved ?: attr("ip") ?: return null,
                port = i.port,
            )
        }

        private fun notifyChange() {
            if (active) onChange(found.values.toList())
        }
    }

    private companion object {
        const val TYPE = "_jeuxa2._tcp."
    }
}
