package de.luca.dungeon_master_manager.data.compendium

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JDK 21 encrypted exchange envelope (`DND2[label]:<Base64Url>`).
 *
 * Wire format (before Base64Url without padding):
 * `[version = 0x02] + [12-byte random IV] + [AES-256-GCM ciphertext+128-bit tag of GZIP(utf8Json)]`
 *
 * Identical byte-for-byte contract to DnD-Charakter-Manager-Compose's `EncryptedExchangeCodec`.
 */
object EncryptedExchangeCodec {
    const val PREFIX = "DND2"
    const val LEGACY_PREFIX = "DND1:"
    const val VERSION_BYTE: Byte = 0x02
    const val MAX_DECOMPRESSED_BYTES = 2 * 1024 * 1024
    const val MAX_LABEL_LENGTH = 48

    private const val KEY_SEED = "DnD-Tabletop-Suite::EncryptedExchange-v2::AES256-GCM"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val TAG_BYTES = TAG_BITS / 8

    private val headerRegex = Regex("^DND2(?:\\[([^\\[\\]\\r\\n]{1,64})])?:")
    private val whitespaceRegex = Regex("\\s+")
    private val secureRandom = SecureRandom()

    private val secretKey: SecretKeySpec by lazy {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(KEY_SEED.toByteArray(Charsets.UTF_8))
        SecretKeySpec(digest, "AES")
    }

    fun isEncryptedCode(raw: String): Boolean {
        val trimmed = raw.trimStart()
        return headerRegex.containsMatchIn(trimmed)
    }

    fun isAnyShareCode(raw: String): Boolean {
        val trimmed = raw.trimStart()
        return isEncryptedCode(trimmed) || trimmed.startsWith(LEGACY_PREFIX)
    }

    fun extractLabel(raw: String): String? {
        val match = headerRegex.find(raw.trimStart()) ?: return null
        return match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    /**
     * Strips header-breaking delimiters (`[`, `]`, `:`), line breaks, and control characters,
     * collapses whitespace, and caps length at [MAX_LABEL_LENGTH].
     */
    fun sanitizeLabel(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = buildString(raw.length) {
            for (ch in raw) {
                when {
                    ch == '[' || ch == ']' || ch == ':' || ch == '\r' || ch == '\n' -> append(' ')
                    ch.isISOControl() -> Unit
                    else -> append(ch)
                }
            }
        }.replace(whitespaceRegex, " ").trim()
        if (cleaned.isEmpty()) return null
        return if (cleaned.length > MAX_LABEL_LENGTH) cleaned.take(MAX_LABEL_LENGTH).trimEnd() else cleaned
    }

    fun encryptJson(plainJson: String, label: String? = null): String {
        val utf8 = plainJson.toByteArray(Charsets.UTF_8)
        val compressed = ByteArrayOutputStream().use { out ->
            GZIPOutputStream(out).use { gz -> gz.write(utf8) }
            out.toByteArray()
        }

        val iv = ByteArray(IV_BYTES)
        secureRandom.nextBytes(iv)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(compressed)

        val wire = ByteArray(1 + IV_BYTES + ciphertext.size)
        wire[0] = VERSION_BYTE
        System.arraycopy(iv, 0, wire, 1, IV_BYTES)
        System.arraycopy(ciphertext, 0, wire, 1 + IV_BYTES, ciphertext.size)

        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(wire)
        val safeLabel = sanitizeLabel(label)
        return if (safeLabel != null) "$PREFIX[$safeLabel]:$encoded" else "$PREFIX:$encoded"
    }

    fun decryptToJson(raw: String): Result<String> = runCatching {
        val trimmed = raw.trim()
        val match = headerRegex.find(trimmed)
            ?: throw IllegalArgumentException("Not a valid DND2 encrypted code")
        val bodyB64 = trimmed.substring(match.range.last + 1).filterNot(Char::isWhitespace)
        if (bodyB64.isEmpty()) {
            throw IllegalArgumentException("Encrypted code payload is empty")
        }

        val wire = try {
            Base64.getUrlDecoder().decode(bodyB64)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Encrypted code is incomplete or corrupted", e)
        }

        if (wire.size < 1 + IV_BYTES + TAG_BYTES) {
            throw IllegalArgumentException("Encrypted code is incomplete or corrupted")
        }
        if (wire[0] != VERSION_BYTE) {
            throw IllegalArgumentException("Unsupported encrypted exchange version: ${wire[0].toInt() and 0xFF}")
        }

        val iv = wire.copyOfRange(1, 1 + IV_BYTES)
        val ciphertext = wire.copyOfRange(1 + IV_BYTES, wire.size)

        val compressed = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(ciphertext)
        } catch (e: AEADBadTagException) {
            throw IllegalArgumentException("Encrypted code is incomplete or corrupted", e)
        }

        gunzipBounded(compressed)
    }

    fun decodeLegacyDnd1ToJson(raw: String): Result<String> = runCatching {
        val trimmed = raw.trim()
        require(trimmed.startsWith(LEGACY_PREFIX)) { "Not a valid DND1 share code" }
        val payloadB64 = trimmed.removePrefix(LEGACY_PREFIX).filterNot(Char::isWhitespace)
        val compressed = Base64.getUrlDecoder().decode(payloadB64)
        gunzipBounded(compressed)
    }

    private fun gunzipBounded(compressed: ByteArray): String {
        val decompressed = ByteArrayOutputStream().use { out ->
            GZIPInputStream(ByteArrayInputStream(compressed)).use { gz ->
                val buf = ByteArray(4096)
                var total = 0
                while (true) {
                    val read = gz.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_DECOMPRESSED_BYTES) {
                        error("Encrypted code exceeds maximum decompressed size (2 MB)")
                    }
                    out.write(buf, 0, read)
                }
            }
            out.toByteArray()
        }
        return String(decompressed, Charsets.UTF_8)
    }
}
