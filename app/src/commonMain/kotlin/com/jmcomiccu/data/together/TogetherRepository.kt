package com.jmcomiccu.data.together

import com.jmcomiccu.data.TextStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Result of creating or joining a room. */
sealed interface EnterResult {
    /** The room is open; [spot] is the page of the host, null when this device is the host or the page is unknown. */
    data class Entered(val book: RoomBook, val spot: ReadingSpot?) : EnterResult

    data class Failed(val reason: RoomEnd) : EnterResult

    data object BadCode : EnterResult
}

/**
 * Room for reading an album together. Keeps the connection to the relay, encrypts everything sent through it
 * and publishes the decrypted [room]. With [peerNetwork], states also travel directly between members as [route] allows.
 *
 * @param scope runs every state change; its dispatcher must use one thread at a time.
 * @param routeStore keeps the chosen [RoomRoute]; null keeps it in memory.
 */
class TogetherRepository(
    private val transport: RoomTransport,
    private val savedStore: TextStore,
    private val nameStore: TextStore,
    private val scope: CoroutineScope,
    private val peerNetwork: PeerNetwork? = null,
    private val routeStore: TextStore? = null,
    private val clock: () -> Long = { com.jmcomiccu.platform.platformCurrentTimeMillis() },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    private val mutableRoom = MutableStateFlow<TogetherRoom?>(null)
    private val mutableSaved = MutableStateFlow(readSaved())
    private val mutableName = MutableStateFlow(nameStore.read().orEmpty())
    private val mutableEnds = MutableSharedFlow<RoomEnd>(extraBufferCapacity = 4)
    private val mutableJump = MutableStateFlow<ReadingSpot?>(null)
    private val mutableLead = MutableStateFlow<ReadingPlace?>(null)
    private val mutableRoute = MutableStateFlow(RoomRoute.entries.firstOrNull { it.name == routeStore?.read() } ?: RoomRoute.Auto)
    private var session: Session? = null
    private var backgroundJob: Job? = null

    /** The current room; null outside of one. */
    val room: StateFlow<TogetherRoom?> = mutableRoom.asStateFlow()

    /** Room that can be entered again with [resume]. */
    val saved: StateFlow<SavedRoom?> = mutableSaved.asStateFlow()

    /** Nickname shown to other members; empty until one is chosen. */
    val name: StateFlow<String> = mutableName.asStateFlow()

    /** Reasons why an entered room has ended without [leave]. */
    val ends: SharedFlow<RoomEnd> = mutableEnds.asSharedFlow()

    /** Place of the followed member; null while nobody is followed. */
    val lead: StateFlow<ReadingPlace?> = mutableLead.asStateFlow()

    /** How states travel between members. */
    val route: StateFlow<RoomRoute> = mutableRoute.asStateFlow()

    fun setRoute(value: RoomRoute) {
        if (mutableRoute.value == value) return
        mutableRoute.value = value
        routeStore?.write(value.name)
        scope.launch {
            val session = session ?: return@launch
            if (value == RoomRoute.Cloud) {
                closePeers(session)
                sendState(session)
            } else if (session.peers == null) {
                if (!session.paused) openPeers(session)
            } else {
                session.peers?.keepTrying(value == RoomRoute.Direct)
                chooseDirect(session)
            }
        }
    }

    /** Page the reader should go to next; cleared with [jumpDone]. */
    val jump: StateFlow<ReadingSpot?> = mutableJump.asStateFlow()

    /** Sends the reader to [spot] and stops following. */
    fun jumpTo(spot: ReadingSpot) {
        follow(null)
        mutableJump.value = spot
    }

    fun jumpDone(spot: ReadingSpot) {
        mutableJump.compareAndSet(spot, null)
    }

    fun setName(value: String) {
        val name = cleanLine(value, MaxNameLength)
        mutableName.value = name
        nameStore.write(name.ifEmpty { null })
        scope.launch { session?.let(::sendState) }
    }

    /** Opens a new room for [book] with this device as its host. */
    suspend fun create(book: RoomBook, spot: ReadingSpot): EnterResult =
        enter(Session(RoomSecret.random(), newMemberToken(), host = true, book = book.copy(title = book.title.take(MaxTitleLength)), spot = spot))

    /** Enters the room whose invite code is inside [text]. */
    suspend fun join(text: String): EnterResult {
        val secret = RoomSecret.find(text) ?: return EnterResult.BadCode
        val known = saved.value?.takeIf { RoomSecret.find(it.code)?.roomId == secret.roomId }
        return enter(Session(secret, known?.token ?: newMemberToken(), host = false))
    }

    /** Enters the [saved] room again. */
    suspend fun resume(): EnterResult = saved.value?.let { join(it.code) } ?: EnterResult.Failed(RoomEnd.Missing)

    /** Leaves the room; it ends for everyone when this device is the host. */
    fun leave() {
        scope.launch { session?.let { depart(it) } }
    }

    /**
     * Publishes the visible page of [albumId]; other albums than the one of the room are ignored.
     * With [share], the part of the page above the middle of the screen, updates are sent more often.
     */
    fun report(albumId: String, spot: ReadingSpot, share: Float? = null) {
        scope.launch {
            val session = session ?: return@launch
            val room = mutableRoom.value ?: return@launch
            if (room.book?.albumId != albumId) return@launch
            val furthest = maxOf(room.reached[spot.chapterId] ?: 0, spot.page)
            val moved = session.spot != spot || session.share != share
            session.spot = spot
            session.share = share
            updateRoom { it.copy(reached = it.reached + (spot.chapterId to furthest)).withMember(self(session, it)) }
            if (moved) scheduleState(session)
        }
    }

    /** Follows the pages of [memberId]; null stops following. */
    fun follow(memberId: String?) {
        scope.launch {
            val session = session ?: return@launch
            val room = mutableRoom.value ?: return@launch
            val target = memberId?.takeIf { id -> id != room.selfId && room.member(id) != null }
            if (target == room.following || (target != null && leadsTo(room.members, target, room.selfId))) return@launch
            updateRoom { it.copy(following = target) }
            updateSelf(session)
            sendState(session)
        }
    }

    /** Sends a comment on the page at [spot]. */
    fun comment(text: String, spot: ReadingSpot) {
        val content = cleanText(text)
        if (content.isEmpty()) return
        scope.launch {
            val session = session ?: return@launch
            val id = newMemberToken().take(MessageIdLength)
            val payload = CommentPayload(name.value, content, spot.chapterId, spot.page)
            val sealed = session.secret.cipher.seal(KindComment, session.selfId, json.encodeToString(CommentPayload.serializer(), payload))
            session.pending[id] = sealed
            updateRoom {
                val comment = RoomComment(id, session.selfId, name.value, content, spot, clock(), pending = true)
                it.copy(comments = it.comments + comment, read = it.read + id)
            }
            send(session, ClientFrame(t = "msg", id = id, d = sealed))
        }
    }

    /** Marks comments as read. */
    fun markRead(ids: Collection<String>) {
        scope.launch { updateRoom { if (it.read.containsAll(ids)) it else it.copy(read = it.read + ids) } }
    }

    /** Locks the room and removes a member from it; host only. */
    fun kick(memberId: String) {
        scope.launch {
            val session = session ?: return@launch
            send(session, ClientFrame(t = "lock", on = true))
            send(session, ClientFrame(t = "kick", m = memberId))
        }
    }

    /** Lets nobody new in while [locked]; host only. */
    fun setLocked(locked: Boolean) {
        scope.launch { session?.let { send(it, ClientFrame(t = "lock", on = locked)) } }
    }

    /** Reconnects at once when the app returns to the screen. */
    fun onForeground() {
        scope.launch {
            backgroundJob?.cancel()
            backgroundJob = null
            val session = session ?: return@launch
            session.paused = false
            if (session.socket == null) connect(session)
        }
    }

    /** Disconnects when the app stays off the screen for a while. */
    fun onBackground() {
        scope.launch {
            backgroundJob?.cancel()
            backgroundJob = scope.launch {
                delay(BackgroundGraceMillis)
                val session = session ?: return@launch
                session.paused = true
                disconnect(session)
                updateRoom { it.copy(link = RoomLink.Reconnecting) }
            }
        }
    }

    private suspend fun enter(next: Session): EnterResult {
        scope.launch {
            session?.let { depart(it) }
            session = next
            mutableRoom.value = TogetherRoom(
                code = next.secret.code,
                selfId = next.selfId,
                hostId = if (next.host) next.selfId else "",
                book = next.book,
                members = listOf(RoomMember(next.selfId, name.value, spot = next.spot)),
            )
            connect(next)
        }
        val failure = try {
            withTimeoutOrNull(EnterTimeoutMillis) { next.entered.await() ?: Success }
        } catch (error: CancellationException) {
            scope.launch { if (session === next) depart(next) }
            throw error
        }
        if (failure == null) {
            scope.launch { if (session === next) finish(next, RoomEnd.Unreachable) }
            return EnterResult.Failed(RoomEnd.Unreachable)
        }
        if (failure is RoomEnd) return EnterResult.Failed(failure)
        val room = mutableRoom.value
        val book = room?.book ?: return EnterResult.Failed(RoomEnd.Closed)
        return EnterResult.Entered(book, room.member(room.hostId)?.spot?.takeUnless { room.isHost })
    }

    private fun connect(session: Session) {
        openPeers(session)
        session.reconnectJob?.cancel()
        session.reconnectJob = null
        val generation = ++session.generation
        session.socket = transport.connect(
            roomId = session.secret.roomId,
            token = session.token,
            create = session.host && !session.welcomed,
            after = session.lastSeq,
            listener = object : RoomSocketListener {
                private fun post(action: () -> Unit) {
                    scope.launch { if (this@TogetherRepository.session === session && session.generation == generation) action() }
                }

                override fun onText(text: String) = post { receive(session, text) }

                override fun onEnd(closeCode: Int?, refusal: String?) = post { ended(session, closeCode, refusal) }
            },
        )
    }

    private fun disconnect(session: Session) {
        session.generation++
        session.reconnectJob?.cancel()
        session.stateJob?.cancel()
        session.stateJob = null
        session.relayJob?.cancel()
        session.relayJob = null
        session.socket?.close()
        session.socket = null
        closePeers(session)
    }

    private fun closePeers(session: Session) {
        session.peerGeneration++
        session.pingJob?.cancel()
        session.pingJob = null
        session.peers?.close()
        session.peers = null
        session.candidates = emptyList()
        session.links = emptyMap()
        session.relayRtt = null
        chooseDirect(session)
    }

    private fun openPeers(session: Session) {
        if (session.peers != null || mutableRoute.value == RoomRoute.Cloud) return
        val network = peerNetwork ?: return
        val generation = ++session.peerGeneration
        session.peers = network.open(
            session.selfId,
            session.secret.cipher,
            object : PeerListener {
                private fun post(action: () -> Unit) {
                    scope.launch { if (this@TogetherRepository.session === session && session.peerGeneration == generation) action() }
                }

                override fun onCandidates(candidates: List<String>) = post {
                    session.candidates = candidates
                    sendState(session)
                }

                override fun onState(member: String, state: String) = post {
                    if (mutableRoom.value?.member(member) != null) acceptState(session, member, state)
                }

                override fun onLinks(members: Map<String, Long?>) = post {
                    session.links = members
                    chooseDirect(session)
                }
            },
        )
        session.peers?.keepTrying(mutableRoute.value == RoomRoute.Direct)
        session.addresses.forEach { (member, addresses) -> session.peers?.offer(member, addresses) }
        session.pingJob = scope.launch {
            while (true) {
                delay(RelayPingMillis)
                if (mutableRoute.value == RoomRoute.Auto && session.links.isNotEmpty()) {
                    session.pingSentAt = clock()
                    session.socket?.send(RelayPing)
                }
            }
        }
    }

    /** Picks the members whose states arrive faster directly than through the relay. */
    private fun chooseDirect(session: Session) {
        val relay = session.relayRtt
        val chosen = when (mutableRoute.value) {
            RoomRoute.Cloud -> emptySet()
            RoomRoute.Direct -> session.links.keys
            RoomRoute.Auto -> session.links.filterValues { rtt -> rtt == null || relay == null || rtt <= relay + RouteMarginMillis }.keys
        }
        if (chosen == session.direct) return
        session.direct = chosen
        updateRoom { room -> room.copy(members = room.members.map { it.copy(direct = it.id in chosen) }) }
    }

    private fun receive(session: Session, text: String) {
        if (text == RelayPong) {
            val sample = clock() - session.pingSentAt
            if (session.pingSentAt > 0 && sample >= 0) session.relayRtt = session.relayRtt?.let { (it * 3 + sample) / 4 } ?: sample
            session.pingSentAt = 0
            chooseDirect(session)
            return
        }
        val frame = try {
            json.decodeFromString(ServerFrame.serializer(), text)
        } catch (_: SerializationException) {
            return
        }
        when (frame.t) {
            "welcome" -> welcome(session, frame)
            "info" -> readBook(session, frame.d)
            "join" -> updateRoom { room ->
                val known = room.member(frame.m)
                if (known != null) room.withMember(known.copy(online = true)) else room.copy(members = room.members + RoomMember(frame.m))
            }
            "drop" -> updateRoom { room -> room.member(frame.m)?.let { room.withMember(it.copy(online = false)) } ?: room }
            "leave" -> {
                session.peers?.forget(frame.m)
                session.heard.remove(frame.m)
                session.addresses.remove(frame.m)
                val followed = mutableRoom.value?.following == frame.m
                updateRoom { room ->
                    room.copy(
                        members = room.members.filterNot { it.id == frame.m },
                        following = room.following.takeUnless { followed },
                    )
                }
                if (followed) {
                    updateSelf(session)
                    sendState(session)
                }
            }
            "state" -> acceptState(session, frame.m, frame.d)
            "msg" -> addComments(session, listOf(MessageEntry(frame.s, frame.m, frame.id, frame.d, frame.at)))
            "lock" -> updateRoom { it.copy(locked = frame.on) }
            "error" -> if (frame.id.isNotEmpty()) scope.launch {
                delay(RetryCommentMillis)
                if (this@TogetherRepository.session === session) resend(session, frame.id)
            }
        }
    }

    private fun welcome(session: Session, frame: ServerFrame) {
        if (session.welcomed) session.peers?.refresh()
        session.welcomed = true
        session.attempts = 0
        val previous = mutableRoom.value?.members.orEmpty().associateBy { it.id }
        updateRoom { room ->
            val members = frame.members.map { entry ->
                val known = previous[entry.m] ?: RoomMember(entry.m)
                val member = if (entry.m == session.selfId) known else entry.d?.let { readState(session, entry.m, it) } ?: known
                member.copy(online = entry.on)
            }
            room.copy(
                hostId = frame.host,
                locked = frame.locked,
                seats = frame.max,
                link = RoomLink.Online,
                members = members,
                following = room.following?.takeIf { id -> members.any { it.id == id } },
            )
        }
        addComments(session, frame.msgs)
        if (frame.info != null) {
            readBook(session, frame.info)
        } else if (frame.host == session.selfId) {
            session.book?.let { book ->
                send(session, ClientFrame(t = "info", d = session.secret.cipher.seal(KindBook, session.selfId, json.encodeToString(RoomBook.serializer(), book))))
            }
        }
        updateSelf(session)
        sendState(session)
        session.pending.keys.toList().forEach { resend(session, it) }
        enteredIfReady(session)
    }

    private fun readBook(session: Session, payload: String) {
        val host = mutableRoom.value?.hostId ?: return
        val book = open(session, KindBook, host, payload, RoomBook.serializer()) ?: return
        if (!AlbumIdPattern.matches(book.albumId) || !AlbumIdPattern.matches(book.chapterId)) return
        session.book = book.copy(title = cleanLine(book.title, MaxTitleLength))
        updateRoom { it.copy(book = session.book) }
        enteredIfReady(session)
    }

    private fun enteredIfReady(session: Session) {
        val book = session.book ?: return
        val saved = SavedRoom(session.secret.code, session.token, mutableRoom.value?.isHost == true, book.title, clock())
        if (session.entered.complete(null)) save(saved)
    }

    private fun acceptState(session: Session, memberId: String, payload: String) {
        val member = readState(session, memberId, payload) ?: return
        updateRoom { if (it.member(memberId) != null) it.withMember(member) else it.copy(members = it.members + member) }
        breakFollowCycle(session)
    }

    /** Member described by [payload]; null when it cannot be read or is older than a state already seen. */
    private fun readState(session: Session, member: String, payload: String): RoomMember? {
        val state = open(session, KindState, member, payload, StatePayload.serializer()) ?: return null
        val order = state.q
        if (order != null) {
            val last = session.heard[member]
            if (last != null && order <= last && last - order < OrderResetMillis) return null
            session.heard[member] = order
        }
        state.u?.take(MaxCandidates)?.let { addresses ->
            if (addresses.isEmpty()) {
                session.addresses.remove(member)
                session.peers?.forget(member)
            } else {
                session.addresses[member] = addresses
                session.peers?.offer(member, addresses)
            }
        }
        session.shares[member] = state.o?.coerceIn(0f, 1f)
        return RoomMember(
            id = member,
            name = cleanLine(state.n, MaxNameLength),
            online = true,
            spot = state.c?.takeIf(AlbumIdPattern::matches)?.let { ReadingSpot(it, state.p.coerceAtLeast(0)) },
            following = state.f,
            direct = member in session.direct,
        )
    }

    private fun addComments(session: Session, entries: List<MessageEntry>) {
        val known = mutableRoom.value?.comments.orEmpty().filterNot { it.pending }.mapTo(HashSet()) { it.id }
        val added = entries.mapNotNull { entry ->
            session.lastSeq = maxOf(session.lastSeq, entry.s)
            if (entry.m == session.selfId) session.pending.remove(entry.id)
            if (entry.id in known) return@mapNotNull null
            val payload = open(session, KindComment, entry.m, entry.d, CommentPayload.serializer()) ?: return@mapNotNull null
            val content = cleanText(payload.x)
            if (content.isEmpty()) return@mapNotNull null
            RoomComment(entry.id, entry.m, cleanLine(payload.n, MaxNameLength), content, ReadingSpot(payload.c, payload.p.coerceAtLeast(0)), entry.at)
        }
        if (added.isEmpty()) return
        val ids = added.mapTo(HashSet()) { it.id }
        updateRoom { room ->
            val (pending, sent) = room.comments.filterNot { it.id in ids }.partition { it.pending }
            room.copy(
                comments = (sent + added).takeLast(MaxComments) + pending,
                read = room.read + added.filter { it.memberId == room.selfId }.map { it.id },
            )
        }
    }

    private fun resend(session: Session, id: String) {
        session.pending[id]?.let { send(session, ClientFrame(t = "msg", id = id, d = it, r = true)) }
    }

    private fun ended(session: Session, closeCode: Int?, refusal: String?) {
        session.socket = null
        session.stateJob?.cancel()
        session.stateJob = null
        val entering = !session.entered.isCompleted
        val end = when (refusal) {
            "missing" -> RoomEnd.Missing
            "full" -> RoomEnd.Full
            "locked" -> RoomEnd.Locked
            "banned" -> RoomEnd.Kicked
            "exists", "bad_request" -> RoomEnd.Unreachable
            "rate" -> RoomEnd.Busy.takeIf { entering }
            "paused" -> RoomEnd.Paused
            else -> when (closeCode) {
                RoomCloseCode.Kicked -> RoomEnd.Kicked
                RoomCloseCode.RoomClosed -> RoomEnd.Closed
                RoomCloseCode.Replaced -> RoomEnd.Replaced
                RoomCloseCode.Left -> RoomEnd.Closed
                else -> RoomEnd.Unreachable.takeIf { entering && session.attempts >= EnterAttempts }
            }
        }
        if (end != null) return finish(session, end)
        if (!entering) updateRoom { it.copy(link = RoomLink.Reconnecting) }
        if (session.paused) return
        val wait = ReconnectMillis[session.attempts.coerceAtMost(ReconnectMillis.lastIndex)]
        session.attempts++
        session.reconnectJob = scope.launch {
            delay(wait)
            connect(session)
        }
    }

    /** Ends [session] for a reason that came from outside. */
    private fun finish(session: Session, reason: RoomEnd) {
        disconnect(session)
        this.session = null
        mutableRoom.value = null
        mutableLead.value = null
        mutableJump.value = null
        if (reason in ForgetReasons) save(null)
        if (!session.entered.complete(reason)) mutableEnds.tryEmit(reason)
    }

    /** Ends [session] on request of the user. */
    private fun depart(session: Session) {
        send(session, ClientFrame(t = "leave"))
        disconnect(session)
        this.session = null
        mutableRoom.value = null
        mutableLead.value = null
        mutableJump.value = null
        if (!session.entered.complete(RoomEnd.Closed)) save(null)
    }

    private fun scheduleState(session: Session) {
        val interval = if (session.share == null) StateIntervalMillis else TrackIntervalMillis
        if (session.stateJob != null && session.stateInterval <= interval) return
        session.stateJob?.cancel()
        session.stateInterval = interval
        session.stateJob = scope.launch {
            delay((session.stateSentAt + interval - clock()).coerceIn(0L, interval))
            session.stateJob = null
            sendState(session, scheduled = true)
        }
    }

    /**
     * Sends the state of this device directly to linked members and through the relay. A [scheduled] update skips the relay
     * while every other online member is linked directly; the relay then gets the latest state a little later.
     */
    private fun sendState(session: Session, scheduled: Boolean = false) {
        val room = mutableRoom.value ?: return
        val now = clock()
        session.stateSentAt = now
        session.order = maxOf(session.order + 1, now)
        val payload = StatePayload(
            n = name.value,
            c = session.spot?.chapterId,
            p = session.spot?.page ?: 0,
            f = room.following,
            o = session.share,
            q = session.order,
            u = if (mutableRoute.value == RoomRoute.Cloud) emptyList() else session.candidates.ifEmpty { null },
        )
        val sealed = session.secret.cipher.seal(KindState, session.selfId, json.encodeToString(StatePayload.serializer(), payload))
        session.peers?.send(sealed)
        if (room.link != RoomLink.Online) return
        val relayed = !scheduled ||
            now - session.relayStateAt >= StateIntervalMillis ||
            room.others.any { it.online && it.id !in session.direct }
        if (relayed) {
            session.relayJob?.cancel()
            session.relayJob = null
            session.relayStateAt = now
            send(session, ClientFrame(t = "state", d = sealed))
        } else if (session.relayJob == null) {
            session.relayJob = scope.launch {
                delay(session.relayStateAt + StateIntervalMillis - clock())
                session.relayJob = null
                sendState(session)
            }
        }
    }

    /** Stops following when members follow each other in a circle; the one with the largest id gives way. */
    private fun breakFollowCycle(session: Session) {
        val room = mutableRoom.value ?: return
        val following = room.following ?: return
        val circle = followChain(room.members, following)
        if (room.selfId !in circle || circle.max() != room.selfId) return
        updateRoom { it.copy(following = null) }
        updateSelf(session)
        sendState(session)
    }

    private fun updateSelf(session: Session) = updateRoom { it.withMember(self(session, it)) }

    private fun self(session: Session, room: TogetherRoom) =
        RoomMember(session.selfId, name.value, online = true, spot = session.spot, following = room.following)

    private fun updateRoom(change: (TogetherRoom) -> TogetherRoom) {
        val room = mutableRoom.value?.let(change)
        mutableLead.value = room?.member(room.following)?.let { leader ->
            leader.spot?.let { ReadingPlace(it, session?.shares?.get(leader.id)) }
        }
        mutableRoom.value = room
    }

    private fun send(session: Session, frame: ClientFrame) {
        session.socket?.send(json.encodeToString(ClientFrame.serializer(), frame))
    }

    private fun <T> open(session: Session, kind: String, member: String, payload: String, serializer: KSerializer<T>): T? {
        val text = session.secret.cipher.open(kind, member, payload) ?: return null
        return try {
            json.decodeFromString(serializer, text)
        } catch (_: SerializationException) {
            null
        }
    }

    private fun readSaved(): SavedRoom? = try {
        savedStore.read()
            ?.let { json.decodeFromString(SavedRoom.serializer(), it) }
            ?.takeIf { clock() - it.savedAt < RoomLifeMillis }
    } catch (_: SerializationException) {
        null
    }

    private fun save(room: SavedRoom?) {
        mutableSaved.value = room
        savedStore.write(room?.let { json.encodeToString(SavedRoom.serializer(), it) })
    }

    /** Connection state of one stay in a room; only touched from [scope]. */
    private class Session(
        val secret: RoomSecret,
        val token: String,
        val host: Boolean,
        var book: RoomBook? = null,
        var spot: ReadingSpot? = null,
    ) {
        val selfId = memberId(token)
        val entered = CompletableDeferred<RoomEnd?>()
        val pending = LinkedHashMap<String, String>()
        val shares = HashMap<String, Float?>()
        val heard = HashMap<String, Long>()
        val addresses = HashMap<String, List<String>>()
        var share: Float? = null
        var socket: RoomSocket? = null
        var generation = 0
        var attempts = 0
        var welcomed = false
        var paused = false
        var lastSeq = 0L
        var stateSentAt = 0L
        var stateJob: Job? = null
        var stateInterval = 0L
        var reconnectJob: Job? = null
        var relayJob: Job? = null
        var relayStateAt = 0L
        var order = 0L
        var peers: PeerChannel? = null
        var peerGeneration = 0
        var candidates: List<String> = emptyList()
        var direct: Set<String> = emptySet()
        var links: Map<String, Long?> = emptyMap()
        var relayRtt: Long? = null
        var pingSentAt = 0L
        var pingJob: Job? = null
    }

    private companion object {
        const val KindBook = "info"
        const val KindState = "state"
        const val KindComment = "msg"
        const val MessageIdLength = 16
        const val MaxTitleLength = 120
        const val MaxCandidates = 8
        const val MaxComments = 500
        const val StateIntervalMillis = 400L
        const val TrackIntervalMillis = 66L
        const val OrderResetMillis = 10 * 60_000L
        const val RelayPingMillis = 3_000L
        const val RouteMarginMillis = 20L
        const val RelayPing = "ping"
        const val RelayPong = "pong"
        const val RetryCommentMillis = 3_000L
        const val EnterTimeoutMillis = 25_000L
        const val EnterAttempts = 2
        const val BackgroundGraceMillis = 2 * 60_000L
        const val RoomLifeMillis = 24 * 60 * 60_000L
        val ReconnectMillis = longArrayOf(500, 1_000, 2_000, 4_000, 8_000, 15_000, 30_000)
        val ForgetReasons = setOf(RoomEnd.Missing, RoomEnd.Kicked, RoomEnd.Closed)
        val AlbumIdPattern = Regex("[0-9A-Za-z_-]{1,32}")
        val Success = Any()
    }
}

private fun TogetherRoom.withMember(member: RoomMember): TogetherRoom =
    copy(members = members.map { if (it.id == member.id) member else it })

/** Members reached by going from [start] to whoever each one follows. */
internal fun followChain(members: List<RoomMember>, start: String): Set<String> {
    val visited = LinkedHashSet<String>()
    var current: String? = start
    while (current != null && visited.add(current)) current = members.firstOrNull { it.id == current }?.following
    return visited
}

private fun leadsTo(members: List<RoomMember>, start: String, target: String): Boolean = target in followChain(members, start)

private fun cleanLine(text: String, max: Int): String = text.filterNot { it.isISOControl() }.trim().take(max)

private fun cleanText(text: String): String = text.filterNot { it.isISOControl() && it != '\n' }.trim().take(MaxCommentLength)
