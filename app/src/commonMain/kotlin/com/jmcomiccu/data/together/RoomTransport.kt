package com.jmcomiccu.data.together

import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** Open connection to the relay. */
interface RoomSocket {
    fun send(text: String): Boolean

    fun close()
}

/** Events of a [RoomSocket]; called on any thread. */
interface RoomSocketListener {
    fun onText(text: String)

    /** The connection ended; [closeCode] comes from the relay, [refusal] is its reason for refusing the connection. */
    fun onEnd(closeCode: Int?, refusal: String?)
}

/** Opens connections to the relay. */
fun interface RoomTransport {
    fun connect(roomId: String, token: String, create: Boolean, after: Long, listener: RoomSocketListener): RoomSocket
}

/** [RoomTransport] over WebSocket. */
class WebSocketRoomTransport(private val baseUrl: String = RelayUrl) : RoomTransport {
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .pingInterval(25, TimeUnit.SECONDS)
            .socketFactory(PromptSocketFactory)
            .build()
    }

    override fun connect(roomId: String, token: String, create: Boolean, after: Long, listener: RoomSocketListener): RoomSocket {
        val request = Request.Builder()
            .url("$baseUrl/v1/rooms/$roomId?after=$after" + if (create) "&create=1" else "")
            .header("Authorization", "Bearer $token")
            .build()
        val socket = client.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) = listener.onText(text)

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(NormalClosure, null)
                    listener.onEnd(code, null)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
                    listener.onEnd(null, response?.header("X-Room-Error"))
            },
        )
        return object : RoomSocket {
            override fun send(text: String): Boolean = socket.send(text)

            override fun close() {
                socket.close(NormalClosure, null)
            }
        }
    }

    private companion object {
        const val RelayUrl = "https://api.wedeep.top"
        const val NormalClosure = 1000
    }
}

/** Creates sockets that send small frames at once. */
private object PromptSocketFactory : SocketFactory() {
    private val base = getDefault()

    private fun Socket.prompt() = apply { tcpNoDelay = true }

    override fun createSocket(): Socket = base.createSocket().prompt()

    override fun createSocket(host: String, port: Int): Socket = base.createSocket(host, port).prompt()

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
        base.createSocket(host, port, localHost, localPort).prompt()

    override fun createSocket(host: InetAddress, port: Int): Socket = base.createSocket(host, port).prompt()

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
        base.createSocket(address, port, localAddress, localPort).prompt()
}

/** Close codes of the relay. */
internal object RoomCloseCode {
    const val Kicked = 4001
    const val RoomClosed = 4002
    const val Replaced = 4003
    const val Left = 4005
}

/** Any frame of the relay; unused fields keep their defaults. Every `d` and `info` is ciphertext. */
@Serializable
internal data class ServerFrame(
    val t: String,
    val host: String = "",
    val locked: Boolean = false,
    val max: Int = DefaultSeats,
    val info: String? = null,
    val members: List<MemberEntry> = emptyList(),
    val msgs: List<MessageEntry> = emptyList(),
    val m: String = "",
    val d: String = "",
    val s: Long = 0,
    val id: String = "",
    val at: Long = 0,
    val on: Boolean = false,
    val c: String = "",
)

@Serializable
internal data class MemberEntry(val m: String, val on: Boolean, val d: String? = null)

@Serializable
internal data class MessageEntry(val s: Long, val m: String, val id: String, val d: String, val at: Long)

/** Any frame sent to the relay; null fields are left out. */
@Serializable
internal data class ClientFrame(
    val t: String,
    val d: String? = null,
    val id: String? = null,
    val m: String? = null,
    val on: Boolean? = null,
    val r: Boolean? = null,
)
