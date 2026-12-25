package com.jmcomiccu.data.together

import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val SecretBytes = 10
private const val CodeLength = 16
private const val CodeAlphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
private const val KeySalt = "jmccu-room-v1"
private const val NonceBytes = 12
private const val TagBits = 128

private val CodePattern = Regex("(?<![0-9A-Za-z])[0-9A-Za-z]{4}(?:[- ]?[0-9A-Za-z]{4}){3}(?![0-9A-Za-z])")
private val InvitePattern = Regex("(?<![0-9A-Za-z-])[0-9A-Z]{4}(?:-[0-9A-Z]{4}){3}(?![0-9A-Za-z-])")
private val Random = SecureRandom()

/** Secret of a room, shared as a 16-character invite code; the relay only learns [roomId]. */
class RoomSecret private constructor(private val bytes: ByteArray) {
    /** Invite code in groups of four. */
    val code: String = encode(bytes).chunked(4).joinToString("-")

    /** Address of the room on the relay. */
    val roomId: String = derive("room", 16).toHex()

    val cipher: RoomCipher = RoomCipher(derive("key", 32))

    private fun derive(info: String, size: Int): ByteArray {
        val extracted = hmac(KeySalt.toByteArray(), bytes)
        return hmac(extracted, info.toByteArray() + 1).copyOf(size)
    }

    companion object {
        fun random(): RoomSecret = RoomSecret(ByteArray(SecretBytes).also(Random::nextBytes))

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
class RoomCipher(key: ByteArray) {
    private val key = SecretKeySpec(key, "AES")

    fun seal(kind: String, member: String, text: String): String {
        val nonce = ByteArray(NonceBytes).also(Random::nextBytes)
        val cipher = cipher(Cipher.ENCRYPT_MODE, nonce, kind, member)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(nonce + cipher.doFinal(text.toByteArray()))
    }

    /** Text of [payload]; null when it was not written by [member] as [kind] with this key. */
    fun open(kind: String, member: String, payload: String): String? = try {
        val data = Base64.getUrlDecoder().decode(payload)
        if (data.size <= NonceBytes) {
            null
        } else {
            val cipher = cipher(Cipher.DECRYPT_MODE, data.copyOf(NonceBytes), kind, member)
            String(cipher.doFinal(data, NonceBytes, data.size - NonceBytes))
        }
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun cipher(mode: Int, nonce: ByteArray, kind: String, member: String): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(TagBits, nonce))
            updateAAD("v1|$kind|$member".toByteArray())
        }
}

/** Private token that identifies this device inside one room. */
internal fun newMemberToken(): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(Random::nextBytes))

/** Public id of the member holding [token]. */
internal fun memberId(token: String): String =
    MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).copyOf(8).toHex()

private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
    Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
