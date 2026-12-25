package com.jmcomiccu.data.together

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Longest comment and nickname. */
const val MaxCommentLength = 300
const val MaxNameLength = 16

/** Place in an album. */
@Immutable
data class ReadingSpot(val chapterId: String, val page: Int)

/** Album read in a room. */
@Immutable
@Serializable
data class RoomBook(
    @SerialName("a") val albumId: String,
    @SerialName("t") val title: String,
    @SerialName("c") val chapterId: String,
)

/** Place inside a page; [share] is the part of the page above the middle of the screen, null when only the page is known. */
@Immutable
data class ReadingPlace(val spot: ReadingSpot, val share: Float? = null)

/** Member of a room; [spot] is null until the member has opened a page, [direct] is true while it is reached without the relay. */
@Immutable
data class RoomMember(
    val id: String,
    val name: String = "",
    val online: Boolean = true,
    val spot: ReadingSpot? = null,
    val following: String? = null,
    val direct: Boolean = false,
)

/** Comment on one page. */
@Immutable
data class RoomComment(
    val id: String,
    val memberId: String,
    val name: String,
    val text: String,
    val spot: ReadingSpot,
    val sentAt: Long,
    val pending: Boolean = false,
)

/** Connection of a room. */
enum class RoomLink { Connecting, Online, Reconnecting }

/**
 * How member states travel: [Auto] goes directly when that is faster than the relay, [Direct] goes directly whenever
 * a member can be reached and keeps trying, [Cloud] only uses the relay and publishes no addresses.
 */
enum class RoomRoute { Auto, Direct, Cloud }

/** Why a room could not be entered or has ended. */
enum class RoomEnd { Missing, Full, Locked, Kicked, Closed, Replaced, Busy, Paused, Unreachable }

/** Members a room can hold unless the relay says otherwise. */
internal const val DefaultSeats = 4

/** The room this device is in; [reached] is the furthest page read in each chapter, [read] the ids of comments already read. */
@Immutable
data class TogetherRoom(
    val code: String,
    val selfId: String,
    val hostId: String,
    val link: RoomLink = RoomLink.Connecting,
    val locked: Boolean = false,
    val seats: Int = DefaultSeats,
    val book: RoomBook? = null,
    val members: List<RoomMember> = emptyList(),
    val comments: List<RoomComment> = emptyList(),
    val following: String? = null,
    val reached: Map<String, Int> = emptyMap(),
    val read: Set<String> = emptySet(),
) {
    val isHost: Boolean get() = selfId == hostId
    val others: List<RoomMember> get() = members.filter { it.id != selfId }

    fun member(id: String?): RoomMember? = members.firstOrNull { it.id == id }
}

/** Last room of this device, kept for a return after a restart. */
@Serializable
data class SavedRoom(val code: String, val token: String, val host: Boolean, val title: String, val savedAt: Long)

/** Decrypted payload of a member state; [q] orders the states of one member, [u] holds its direct addresses, empty when it takes no direct links. */
@Serializable
internal data class StatePayload(
    val n: String,
    val c: String? = null,
    val p: Int = 0,
    val f: String? = null,
    val o: Float? = null,
    val q: Long? = null,
    val u: List<String>? = null,
)

/** Decrypted payload of a comment. */
@Serializable
internal data class CommentPayload(val n: String, val x: String, val c: String, val p: Int)

/**
 * Comments of pages that have been reached. [reached] holds the furthest page of each opened chapter,
 * [chapterOrder] the chapter ids of the album; chapters before the current one count as read.
 */
internal fun visibleComments(
    comments: List<RoomComment>,
    selfId: String,
    reached: Map<String, Int>,
    chapterOrder: List<String>,
    currentChapter: String,
): List<RoomComment> {
    val current = chapterOrder.indexOf(currentChapter)
    return comments.filter { comment ->
        val chapter = chapterOrder.indexOf(comment.spot.chapterId)
        comment.memberId == selfId ||
            chapter in 0 until current ||
            comment.spot.page <= (reached[comment.spot.chapterId] ?: -1)
    }
}
