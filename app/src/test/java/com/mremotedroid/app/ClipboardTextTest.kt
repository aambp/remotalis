package com.mremotedroid.app

import com.mremotedroid.app.remote.vnc.ClipboardText
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ClipboardTextTest {

    private fun latin1(text: String) = text.toByteArray(Charsets.ISO_8859_1)

    @Test
    fun accentsAreSentAsLatin1() {
        assertArrayEquals(latin1("café où élève"), ClipboardText.encode("café où élève"))
    }

    @Test
    fun typographicCharactersBecomeAsciiEquivalents() {
        val sent = ClipboardText.encode("l’écran “ok” coûte 5 € – œuvre…")
        assertEquals("l'écran \"ok\" coûte 5 EUR - oeuvre...", String(sent, Charsets.ISO_8859_1))
    }

    @Test
    fun unsupportedCharactersBecomeQuestionMark() {
        assertEquals("a?b", String(ClipboardText.encode("a😀b"), Charsets.ISO_8859_1))
    }

    @Test
    fun validUtf8IsDecodedAsUtf8() {
        assertEquals("été", ClipboardText.decode("été".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun latin1IsDecoded() {
        assertEquals("café", ClipboardText.decode(latin1("café")))
    }

    @Test
    fun windows1252EuroIsDecoded() {
        assertEquals("5 €", ClipboardText.decode(byteArrayOf('5'.code.toByte(), ' '.code.toByte(), 0x80.toByte())))
    }

    @Test
    fun asciiRoundTrips() {
        val text = "ls -la /etc && echo ok"
        assertEquals(text, ClipboardText.decode(ClipboardText.encode(text)))
    }
}
