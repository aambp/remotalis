package com.mremotedroid.app.remote.vnc

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Text for the VNC clipboard (ClientCutText / ServerCutText).
 *
 * The RFB standard says ISO 8859-1, but Windows servers (TightVNC, RealVNC) work in
 * Windows-1252 and some servers send UTF-8. So:
 * - sending: accents stay as they are (same byte in both); typographic characters that
 *   only Windows-1252 has (curly quotes, euro, œ, dashes, ellipsis) become their ASCII
 *   equivalent, so a server that reads ISO 8859-1 never gets a stray control byte;
 * - receiving: valid UTF-8 is read as UTF-8, anything else as Windows-1252.
 */
object ClipboardText {

    private val windows1252: Charset = Charset.forName("windows-1252")

    private val replacements: Map<Int, String> = mapOf(
        0x2018 to "'", 0x2019 to "'", 0x201A to "'", 0x2032 to "'",
        0x201C to "\"", 0x201D to "\"", 0x201E to "\"", 0x2033 to "\"",
        0x2013 to "-", 0x2014 to "-", 0x2212 to "-",
        0x2026 to "...",
        0x20AC to "EUR",
        0x0152 to "OE", 0x0153 to "oe",
    )

    /** Bytes for the server. Characters with no equivalent become '?'. */
    fun encode(text: String): ByteArray {
        val out = java.io.ByteArrayOutputStream(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            when {
                cp <= 0xFF -> out.write(cp)
                else -> {
                    val replacement = replacements[cp] ?: "?"
                    for (c in replacement) out.write(c.code)
                }
            }
        }
        return out.toByteArray()
    }

    /** Text from the server's bytes: UTF-8 when the bytes are valid UTF-8, else Windows-1252. */
    fun decode(bytes: ByteArray): String {
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: CharacterCodingException) {
            String(bytes, windows1252)
        }
    }
}
