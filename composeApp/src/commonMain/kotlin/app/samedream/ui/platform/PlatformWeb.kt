package app.samedream.ui.platform

import app.samedream.core.level.LevelCodec
import app.samedream.core.level.LevelPackV1

expect fun defaultServerBaseUrl(): String
expect fun buildInviteUrl(roomCode: String): String
expect fun buildAgentInviteUrl(roomCode: String): String
expect fun buildAgentGuideUrl(): String
expect fun buildImportUrl(encodedPayload: String): String
expect fun copyTextToClipboard(text: String)
expect fun openExternalUrl(url: String)
expect fun saveLocalStorage(key: String, value: String)
expect fun loadLocalStorage(key: String): String?

/**
 * Pure Kotlin UTF-8 Base64URL codec for sharing LevelPackV1 inside `#/import?d=...` URLs
 * without requiring any platform-specific binary/base64 APIs.
 */
object ShareLinkCodec {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun encodeLevel(pack: LevelPackV1): String {
        val compactJson = LevelCodec.json.encodeToString(LevelPackV1.serializer(), pack)
        return encodeBase64Url(compactJson.encodeToByteArray())
    }

    fun decodeLevel(encoded: String): Result<LevelPackV1> = runCatching {
        val bytes = decodeBase64Url(encoded.trim())
        val rawJson = bytes.decodeToString()
        LevelCodec.decodeAndValidate(rawJson).getOrThrow()
    }

    fun encodeBase64Url(bytes: ByteArray): String {
        val sb = StringBuilder((bytes.size * 4 + 2) / 3)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val has1 = i + 1 < bytes.size
            val has2 = i + 2 < bytes.size
            val b1 = if (has1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (has2) bytes[i + 2].toInt() and 0xFF else 0

            sb.append(ALPHABET[(b0 ushr 2) and 0x3F])
            sb.append(ALPHABET[((b0 and 0x03) shl 4) or ((b1 ushr 4) and 0x0F)])
            if (has1) sb.append(ALPHABET[((b1 and 0x0F) shl 2) or ((b2 ushr 6) and 0x03)])
            if (has2) sb.append(ALPHABET[b2 and 0x3F])
            i += 3
        }
        return sb.toString()
    }

    fun decodeBase64Url(input: String): ByteArray {
        val clean = input.replace("=", "").replace("+", "-").replace("/", "_")
        val rev = IntArray(128) { -1 }
        for (idx in ALPHABET.indices) rev[ALPHABET[idx].code] = idx
        val out = ByteArray((clean.length * 3) / 4)
        var outPos = 0
        var i = 0
        while (i < clean.length) {
            val c0 = rev[clean[i].code.coerceIn(0, 127)]
            val c1 = if (i + 1 < clean.length) rev[clean[i + 1].code.coerceIn(0, 127)] else -1
            val c2 = if (i + 2 < clean.length) rev[clean[i + 2].code.coerceIn(0, 127)] else -1
            val c3 = if (i + 3 < clean.length) rev[clean[i + 3].code.coerceIn(0, 127)] else -1
            require(c0 >= 0 && c1 >= 0) { "无效的分享链接编码" }
            if (outPos < out.size) out[outPos++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
            if (c2 >= 0 && outPos < out.size) out[outPos++] = (((c1 and 0x0F) shl 4) or (c2 ushr 2)).toByte()
            if (c3 >= 0 && outPos < out.size) out[outPos++] = (((c2 and 0x03) shl 6) or c3).toByte()
            i += 4
        }
        return out.copyOf(outPos)
    }
}
