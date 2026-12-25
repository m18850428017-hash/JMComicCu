package com.jmcomiccu.data.together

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
 * [PeerNetwork] over UDP. iOS currently uses the relay WebSocket only: direct LAN probing is
 * disabled and reported as no candidates/links, while the room itself keeps working normally.
 */
class UdpPeerNetwork(
    private val stunServers: List<String> = DefaultStunServers,
    private val localAddresses: () -> List<String> = { emptyList() },
    private val usable: (String) -> Boolean = { false },
    private val clock: () -> Long = { com.jmcomiccu.platform.platformCurrentTimeMillis() },
) : PeerNetwork {
    override fun open(selfId: String, cipher: RoomCipher, listener: PeerListener): PeerChannel =
        object : PeerChannel {
            override fun offer(member: String, candidates: List<String>) = Unit
            override fun forget(member: String) = Unit
            override fun send(state: String) = Unit
            override fun refresh() = Unit
            override fun keepTrying(on: Boolean) = Unit
            override fun close() = Unit
        }

    companion object {
        val DefaultStunServers = listOf("stun.cloudflare.com:3478", "stun.chat.bilibili.com:3478", "stun.miwifi.com:3478")
    }
}
