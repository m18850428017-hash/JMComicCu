package com.jmcomiccu.data.together

import com.jmcomiccu.platform.secureRandomBytesCompat
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.CryptographyProviderApi
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString

private const val SecretBytes = 10
private const val CodeLength = 16
private const val CodeAlphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
private const val KeySalt = "jmccu-room-v1"
private const val NonceBytes = 12
private const val TagBits = 128

private val CodePattern = Regex("(?<![0-9A-Za-z])[0-9A-Za-z]{4}(?:[- ]?[0-9A-Za-z]{4}){3}(?![0-9A-Za-z])")
private val InvitePattern = Regex("(?<![0-9A-Za-z-])[0-9A-Z]{4}(?:-[0-9A-Z]{4}){3}(?![0-9A-Za-z-])")

@OptIn(ExperimentalEncodingApi::class)
private val UrlSafe = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)

private fun randomBytes(size: Int): ByteArray = secureRandomBytesCompat(size)

/** Secret of a room, shared as a 16-character invite code; the relay only learns [roomId]. */
class RoomSecret private constructor(private val bytes: ByteArray) {
    /** Invite code in groups of four. */
    val code: String = encode(bytes).chunked(4).joinToString("-")

    /** Address of the room on the relay. */
    val roomId: String = derive("room", 16).toHex()

    val cipher: RoomCipher = RoomCipher(derive("key", 32))

    private fun derive(info: String, size: Int): ByteArray {
        val extracted = hmac(KeySalt.encodeToByteArray(), bytes)
        return hmac(extracted, info.encodeToByteArray() + 1).copyOf(size)
    }

    companion object {
        fun random(): RoomSecret = RoomSecret(randomBytes(SecretBytes))

        /** Reads the first invite code inside [text]; null when there is none. */
        fun find(text: String): RoomSecret? =
            CodePattern.findAll(text).firstNotNullOfOrNull { match -> decode(match.value)?.let(::RoomSecret) }

        /** Reads an invite code written exactly as [code] shows it; null for anything that only resembles one. */
        fun findInvite(text: String): RoomSecret? =
            InvitePattern.findAll(text)
                .filter { match -> match.value.any { it.isLetter() } }
                .firstNotNullOfOrNull { match -> decode(match.value)?.let(::RoomSecret) }

        private fun encode(bytes: ByteArray): String = buildString {
            var buffer = 0
            var bits = 0
            for (byte in bytes) {
                buffer = (buffer shl 8) or (byte.toInt() and 0xFF)
                bits += 8
                while (bits >= 5) {
                    bits -= 5
                    append(CodeAlphabet[(buffer shr bits) and 31])
                }
                buffer = buffer and ((1 shl bits) - 1)
            }
        }

        private fun decode(code: String): ByteArray? {
            val symbols = code.filter { it.isLetterOrDigit() }.uppercase().map {
                when (it) {
                    'O' -> '0'
                    'I', 'L' -> '1'
                    else -> it
                }
            }
            if (symbols.size != CodeLength) return null
            val result = ByteArray(SecretBytes)
            var buffer = 0
            var bits = 0
            var index = 0
            for (symbol in symbols) {
                val value = CodeAlphabet.indexOf(symbol)
                if (value < 0) return null
                buffer = (buffer shl 5) or value
                bits += 5
                if (bits >= 8) {
                    bits -= 8
                    result[index++] = (buffer shr bits).toByte()
                    buffer = buffer and ((1 shl bits) - 1)
                }
            }
            return result
        }
    }
}

/** AES-256-GCM encryption of room payloads, bound to their kind and their author. */
@OptIn(CryptographyProviderApi::class, DelicateCryptographyApi::class, ExperimentalEncodingApi::class)
class RoomCipher(key: ByteArray) {
    private val key = CryptographyProvider.Default.get(AES.GCM)
        .keyDecoder()
        .decodeFromByteArrayBlocking(AES.Key.Format.RAW, key)

    fun seal(kind: String, member: String, text: String): String {
        val nonce = randomBytes(NonceBytes)
        val sealed = key.cipher().encryptWithIvBlocking(
            iv = nonce,
            plaintext = text.encodeToByteArray(),
            associatedData = "v1|$kind|$member".encodeToByteArray(),
        )
        return UrlSafe.encode(nonce + sealed)
    }

    /** Text of [payload]; null when it was not written by [member] as [kind] with this key. */
    fun open(kind: String, member: String, payload: String): String? = try {
        val data = UrlSafe.decode(payload)
        if (data.size <= NonceBytes) {
            null
        } else {
            key.cipher().decryptWithIvBlocking(
                iv = data.copyOf(NonceBytes),
                ciphertext = data.copyOfRange(NonceBytes, data.size),
                associatedData = "v1|$kind|$member".encodeToByteArray(),
            ).decodeToString()
        }
    } catch (_: Throwable) {
        null
    }
}

/** Private token that identifies this device inside one room. */
internal fun newMemberToken(): String =
    UrlSafe.encode(randomBytes(32))

/** Public id of the member holding [token]. */
internal fun memberId(token: String): String =
    token.encodeToByteArray().toByteString().sha256().toByteArray().copyOf(8).toHex()

private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
    data.toByteString().hmacSha256(key.toByteString()).toByteArray()

private fun ByteArray.toHex(): String = toByteString().hex()
