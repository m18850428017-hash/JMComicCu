package com.jmcomiccu.data.together

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Direct connections from this device to the other members of one room. */
interface PeerChannel {
    /** Tries to reach [member] at [candidates], the addresses it has published. */
    fun offer(member: String, candidates: List<String>)

    fun forget(member: String)

    /** Sends a sealed state to every member reached directly. */
    fun send(state: String)

    /** Looks for the addresses of this device again, after a change of network. */
    fun refresh()

    /** While [on], members that cannot be reached are probed again after a short pause. */
    fun keepTrying(on: Boolean)

    fun close()
}

/** Events of a [PeerChannel]; called on any thread. */
interface PeerListener {
    /** Addresses where other members can reach this device. */
    fun onCandidates(candidates: List<String>)

    /** A sealed state of [member] arrived directly. */
    fun onState(member: String, state: String)

    /** Members currently reached directly, with the round trip in milliseconds once it has been measured. */
    fun onLinks(members: Map<String, Long?>)
}

/** Opens [PeerChannel]s. */
fun interface PeerNetwork {
    fun open(selfId: String, cipher: RoomCipher, listener: PeerListener): PeerChannel
}

/**
 * [PeerNetwork] over UDP. Each side probes every published address of the other until a packet comes back;
 * every packet is sealed with the room key.
 *
 * @param stunServers servers that tell this device its public IPv4 address, as `host:port`.
 * @param localAddresses addresses of this device, without ports.
 * @param usable addresses that may be published and probed.
 */
class UdpPeerNetwork(
    private val stunServers: List<String> = DefaultStunServers,
    private val localAddresses: () -> List<InetAddress> = ::deviceAddresses,
    private val usable: (InetAddress) -> Boolean = ::reachable,
    private val clock: () -> Long = System::currentTimeMillis,
) : PeerNetwork {
    override fun open(selfId: String, cipher: RoomCipher, listener: PeerListener): PeerChannel =
        UdpPeerChannel(selfId, cipher, listener, stunServers, localAddresses, usable, clock).also { it.start() }

    companion object {
        val DefaultStunServers = listOf("stun.cloudflare.com:3478", "stun.chat.bilibili.com:3478", "stun.miwifi.com:3478")
    }
}

private class UdpPeerChannel(
    private val selfId: String,
    private val cipher: RoomCipher,
    private val listener: PeerListener,
    private val stunServers: List<String>,
    private val localAddresses: () -> List<InetAddress>,
    private val usable: (InetAddress) -> Boolean,
    private val clock: () -> Long,
) : PeerChannel {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val socket = DatagramSocket(null as InetSocketAddress?).apply { bind(InetSocketAddress(0)) }

    private val logic: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + logic)
    private val peers = HashMap<String, Peer>()
    private val lookups = HashSet<String>()
    private val answers = ArrayList<InetSocketAddress>()
    private var candidates = emptyList<String>()
    private var linked = emptyMap<String, Long?>()
    private var gathering = false
    private var eager = false

    fun start() {
        scope.launch(Dispatchers.IO) { receiveLoop() }
        scope.launch { tickLoop() }
        refresh()
    }

    override fun offer(member: String, candidates: List<String>) {
        if (member == selfId) return
        scope.launch {
            val addresses = candidates.take(MaxCandidates).mapNotNull { parseCandidate(it, usable) }
            val peer = peers.getOrPut(member) { Peer() }
            if (peer.candidates == addresses) return@launch
            peer.candidates = addresses
            if (!peer.linked(clock())) peer.probeUntil = clock() + ProbeMillis
        }
    }

    override fun forget(member: String) {
        scope.launch {
            peers.remove(member)
            publishLinks()
        }
    }

    override fun send(state: String) {
        scope.launch {
            val now = clock()
            peers.values.forEach { peer -> if (peer.linked(now)) send(peer.address!!, "st", state) }
        }
    }

    override fun refresh() {
        scope.launch {
            if (gathering) return@launch
            gathering = true
            try {
                gather()
            } finally {
                gathering = false
            }
            val now = clock()
            peers.values.forEach { if (!it.linked(now)) it.probeUntil = now + ProbeMillis }
        }
    }

    override fun keepTrying(on: Boolean) {
        scope.launch { eager = on }
    }

    override fun close() {
        scope.cancel()
        socket.close()
    }

    private suspend fun gather() {
        val port = socket.localPort
        val local = withContext(Dispatchers.IO) { runCatching(localAddresses).getOrDefault(emptyList()) }
            .filter(usable)
            .map { InetSocketAddress(it, port) }
        val (v6, v4) = local.partition { it.address is Inet6Address }
        publishCandidates(v6 + v4)
        val mapped = stun()
        publishCandidates(v6 + mapped + v4)
    }

    private fun publishCandidates(addresses: List<InetSocketAddress>) {
        val next = addresses.distinct().take(MaxCandidates).map(::formatCandidate)
        if (next == candidates || next.isEmpty()) return
        candidates = next
        listener.onCandidates(next)
    }

    /** Public IPv4 addresses of this socket as seen by the STUN servers. */
    private suspend fun stun(): List<InetSocketAddress> {
        lookups.clear()
        answers.clear()
        stunServers.forEach { server ->
            val port = server.substringAfterLast(':').toIntOrNull() ?: return@forEach
            val address = withContext(Dispatchers.IO) {
                runCatching { InetAddress.getAllByName(server.substringBeforeLast(':')).firstOrNull { it is Inet4Address } }.getOrNull()
            } ?: return@forEach
            val id = ByteArray(StunIdBytes).also(Random::nextBytes)
            lookups += id.toHexKey()
            sendRaw(InetSocketAddress(address, port), stunRequest(id))
        }
        if (lookups.isEmpty()) return emptyList()
        withTimeoutOrNull(StunWaitMillis) { while (answers.isEmpty()) delay(StunPollMillis) }
        if (answers.isNotEmpty()) delay(StunExtraMillis)
        lookups.clear()
        return answers.distinct()
    }

    private suspend fun receiveLoop() {
        val buffer = ByteArray(MaxPacketBytes)
        while (scope.isActive) {
            val packet = DatagramPacket(buffer, buffer.size)
            try {
                socket.receive(packet)
            } catch (_: IOException) {
                if (socket.isClosed) return
                continue
            }
            val data = packet.data.copyOfRange(packet.offset, packet.offset + packet.length)
            val from = packet.socketAddress as? InetSocketAddress ?: continue
            scope.launch { handle(data, from) }
        }
    }

    private fun handle(data: ByteArray, from: InetSocketAddress) {
        if (data.isNotEmpty() && data[0].toInt() and 0xC0 == 0) {
            val (id, mapped) = readStunAnswer(data) ?: return
            if (lookups.remove(id.toHexKey())) answers += mapped
            return
        }
        val packet = try {
            json.decodeFromString(PeerPacket.serializer(), data.decodeToString())
        } catch (_: SerializationException) {
            return
        } catch (_: IllegalArgumentException) {
            return
        }
        if (packet.m == selfId || packet.m.length != MemberIdLength) return
        val now = clock()
        when (packet.t) {
            "hi", "ok" -> {
                if (cipher.open(KindPeer, packet.m, packet.d) != selfId) return
                val peer = peers.getOrPut(packet.m) { Peer() }
                val current = peer.address
                if (current == null || current == from || now - peer.heardAt > SwitchMillis || !peer.linked(now)) {
                    if (current != from) {
                        peer.rtt = null
                        peer.askedAt = 0
                    }
                    peer.address = from
                    peer.heardAt = now
                }
                if (packet.t == "ok" && from == peer.address && peer.askedAt > 0) {
                    val sample = now - peer.askedAt
                    peer.rtt = peer.rtt?.let { (it * 3 + sample) / 4 } ?: sample
                    peer.askedAt = 0
                }
                if (packet.t == "hi") send(from, "ok", null, packet.m)
                publishLinks()
            }
            "st" -> {
                val peer = peers[packet.m] ?: return
                if (peer.address != from || !peer.linked(now)) return
                listener.onState(packet.m, packet.d)
            }
        }
    }

    private suspend fun tickLoop() {
        while (scope.isActive) {
            val now = clock()
            peers.forEach { (member, peer) ->
                val address = peer.address
                when {
                    address != null && peer.linked(now) -> if (now - peer.pingedAt >= PingMillis) {
                        peer.pingedAt = now
                        peer.askedAt = now
                        send(address, "hi", null, member)
                    }
                    else -> {
                        peer.address = null
                        peer.rtt = null
                        val pause = if (eager) EagerRetryMillis else RetryMillis
                        if (now >= peer.probeUntil + pause && peer.candidates.isNotEmpty()) peer.probeUntil = now + ProbeMillis
                        if (now < peer.probeUntil) peer.candidates.forEach { send(it, "hi", null, member) }
                    }
                }
            }
            publishLinks()
            delay(TickMillis)
        }
    }

    private fun publishLinks() {
        val now = clock()
        val next = peers.filterValues { it.linked(now) }.mapValues { it.value.rtt }
        if (next == linked) return
        linked = next
        listener.onLinks(next)
    }

    private fun send(to: InetSocketAddress, kind: String, state: String?, member: String = "") {
        val d = state ?: cipher.seal(KindPeer, selfId, member)
        sendRaw(to, json.encodeToString(PeerPacket.serializer(), PeerPacket(kind, selfId, d)).encodeToByteArray())
    }

    private fun sendRaw(to: InetSocketAddress, data: ByteArray) {
        try {
            socket.send(DatagramPacket(data, data.size, to))
        } catch (_: IOException) {
            // Probes to unreachable addresses fail quietly.
        } catch (_: IllegalArgumentException) {
            // Address families the socket cannot use are skipped.
        }
    }

    private class Peer {
        var candidates: List<InetSocketAddress> = emptyList()
        var address: InetSocketAddress? = null
        var heardAt = 0L
        var pingedAt = 0L
        var probeUntil = 0L
        var askedAt = 0L
        var rtt: Long? = null

        fun linked(now: Long) = address != null && now - heardAt < LinkTimeoutMillis
    }

    private companion object {
        const val KindPeer = "peer"
        const val MemberIdLength = 16
        const val MaxPacketBytes = 2048
        const val TickMillis = 200L
        const val PingMillis = 2_000L
        const val SwitchMillis = 3_000L
        const val LinkTimeoutMillis = 7_000L
        const val ProbeMillis = 15_000L
        const val RetryMillis = 45_000L
        const val EagerRetryMillis = 3_000L
        const val StunWaitMillis = 2_500L
        const val StunExtraMillis = 300L
        const val StunPollMillis = 50L
        const val StunIdBytes = 12
        val Random = SecureRandom()
    }
}

/** Packet between two members; `d` is ciphertext. */
@Serializable
private data class PeerPacket(val t: String, val m: String, val d: String)

/** Most addresses published by one member. */
internal const val MaxCandidates = 6

private val Ipv4Literal = Regex("\\d{1,3}(\\.\\d{1,3}){3}")
private val Ipv6Literal = Regex("[0-9A-Fa-f:.]{2,45}")
private const val StunCookie = 0x2112A442

/** `[v6]:port` or `v4:port` of [address]. */
internal fun formatCandidate(address: InetSocketAddress): String {
    val host = address.address.hostAddress!!.substringBefore('%')
    return if (address.address is Inet6Address) "[$host]:${address.port}" else "$host:${address.port}"
}

/** Address written by [formatCandidate]; null for anything else and for addresses rejected by [usable]. */
internal fun parseCandidate(text: String, usable: (InetAddress) -> Boolean = ::reachable): InetSocketAddress? {
    val port = text.substringAfterLast(':').toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
    val host = text.substringBeforeLast(':')
    val literal = when {
        host.startsWith('[') && host.endsWith(']') -> host.substring(1, host.length - 1).takeIf(Ipv6Literal::matches)
        Ipv4Literal.matches(host) -> host
        else -> null
    } ?: return null
    val address = try {
        InetAddress.getByName(literal)
    } catch (_: IOException) {
        return null
    }
    return InetSocketAddress(address, port).takeIf { usable(address) }
}

/** True for unicast addresses outside of this device. */
internal fun reachable(address: InetAddress): Boolean =
    !address.isLoopbackAddress && !address.isAnyLocalAddress && !address.isMulticastAddress && !address.isLinkLocalAddress

/** Global IPv6 and private IPv4 addresses of the network interfaces that are up. */
internal fun deviceAddresses(): List<InetAddress> =
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }
        .filter { address ->
            reachable(address) && when (address) {
                is Inet6Address -> address.address[0].toInt() and 0xE0 == 0x20
                is Inet4Address -> address.isSiteLocalAddress
                else -> false
            }
        }

/** STUN binding request with transaction [id]. */
internal fun stunRequest(id: ByteArray): ByteArray =
    byteArrayOf(0, 1, 0, 0) + StunCookie.toBytes() + id

/** Transaction id and mapped address of a STUN binding answer; null for anything else. */
internal fun readStunAnswer(data: ByteArray): Pair<ByteArray, InetSocketAddress>? {
    if (data.size < 20 || data.u16(0) != 0x0101 || data.u32(4) != StunCookie) return null
    val id = data.copyOfRange(8, 20)
    val end = minOf(data.size, 20 + data.u16(2))
    var offset = 20
    var plain: InetSocketAddress? = null
    while (offset + 4 <= end) {
        val type = data.u16(offset)
        val length = data.u16(offset + 2)
        val value = offset + 4
        if (value + length > end) break
        if (length >= 8) {
            val family = data[value + 1].toInt()
            val size = if (family == 1) 4 else if (family == 2) 16 else 0
            if (size > 0 && length >= 4 + size) {
                val raw = data.copyOfRange(value + 4, value + 4 + size)
                var port = data.u16(value + 2)
                if (type == 0x0020) {
                    port = port xor (StunCookie ushr 16)
                    val mask = StunCookie.toBytes() + id
                    for (i in raw.indices) raw[i] = (raw[i].toInt() xor mask[i].toInt()).toByte()
                }
                val address = InetSocketAddress(InetAddress.getByAddress(raw), port)
                if (type == 0x0020) return id to address
                if (type == 0x0001) plain = address
            }
        }
        offset = value + (length + 3) / 4 * 4
    }
    return plain?.let { id to it }
}

private fun Int.toBytes(): ByteArray = byteArrayOf((this ushr 24).toByte(), (this ushr 16).toByte(), (this ushr 8).toByte(), toByte())

private fun ByteArray.u16(at: Int): Int = (this[at].toInt() and 0xFF shl 8) or (this[at + 1].toInt() and 0xFF)

private fun ByteArray.u32(at: Int): Int = (u16(at) shl 16) or u16(at + 2)

private fun ByteArray.toHexKey(): String = joinToString("") { "%02x".format(it) }
