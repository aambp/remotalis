package com.mremotedroid.app

import com.mremotedroid.app.remote.vnc.RfbClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import java.util.concurrent.CompletableFuture
import java.util.zip.Deflater
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

/** The VNC client against small scripted servers. */
class RfbClientTest {

    private class Wire(val socket: Socket) {
        val input = DataInputStream(socket.getInputStream())
        val output = DataOutputStream(socket.getOutputStream())

        /** Offers the security [types] and returns the one the client takes. */
        fun handshake(vararg types: Int): Int {
            output.write("RFB 003.008\n".toByteArray())
            input.readFully(ByteArray(12))
            output.writeByte(types.size)
            types.forEach(output::writeByte)
            return input.readUnsignedByte()
        }

        /** VeNCrypt up to the client's choice; null if it hangs up instead. */
        fun veNCrypt(vararg subtypes: Int): Int? {
            output.writeByte(0)
            output.writeByte(2)
            input.readFully(ByteArray(2))
            output.writeByte(0)
            output.writeByte(subtypes.size)
            subtypes.forEach(output::writeInt)
            return try {
                input.readInt()
            } catch (_: IOException) {
                null
            }
        }

        /** Accepts the login, then describes the desktop and reads the client's setup. */
        fun desktop(width: Int, height: Int) {
            output.writeInt(0) // SecurityResult: ok
            input.readUnsignedByte() // ClientInit
            output.writeShort(width)
            output.writeShort(height)
            output.write(ByteArray(16))
            output.writeInt(4)
            output.write("test".toByteArray())
        }

        fun rectangle(x: Int, y: Int, w: Int, h: Int, encoding: Int) {
            output.writeByte(0)
            output.writeByte(0)
            output.writeShort(1)
            output.writeShort(x)
            output.writeShort(y)
            output.writeShort(w)
            output.writeShort(h)
            output.writeInt(encoding)
        }
    }

    private class Recorder(val accept: Boolean = true) : RfbClient.Listener {
        var certificate: X509Certificate? = null
        var sizes = ArrayList<Pair<Int, Int>>()
        var updates = 0
        override fun onResize(width: Int, height: Int, pixels: IntArray, name: String) { sizes += width to height }
        override fun onUpdate(x: Int, y: Int, width: Int, height: Int) { updates++ }
        override fun onClipboard(text: String) = Unit
        override fun requestPassword(): String? = "secret"
        override fun acceptCertificate(chain: Array<X509Certificate>): Boolean {
            certificate = chain.first()
            return accept
        }
    }

    private class Outcome(val client: RfbClient, val error: Throwable?)

    /** Runs the client against one [scripts] entry per connection, until it stops. */
    private fun run(listener: RfbClient.Listener, vararg scripts: Wire.() -> Unit) = runAs("", listener, *scripts)

    private fun runAs(user: String, listener: RfbClient.Listener, vararg scripts: Wire.() -> Unit): Outcome {
        ServerSocket(0, 5, InetAddress.getLoopbackAddress()).use { server ->
            val served = CompletableFuture<Unit>()
            thread(isDaemon = true) {
                try {
                    scripts.forEach { script ->
                        server.accept().use { Wire(it).script() }
                    }
                    served.complete(Unit)
                } catch (e: Throwable) {
                    served.completeExceptionally(e)
                }
            }
            val client = RfbClient("127.0.0.1", server.localPort, user, "secret", listener)
            val result = CompletableFuture<Throwable?>()
            thread(isDaemon = true) {
                result.complete(try { client.run(); null } catch (e: Throwable) { e })
            }
            val error = result.get(20, TimeUnit.SECONDS)
            client.close() // as the session does once run() has ended
            served.get(20, TimeUnit.SECONDS)
            return Outcome(client, error)
        }
    }

    /** Waits until the client hangs up. */
    private fun Wire.drain() {
        try {
            while (input.read() >= 0) Unit
        } catch (_: IOException) {
        }
    }

    @Test
    fun tlsIsPreferredAndTheSessionRunsInsideIt() {
        val listener = Recorder()
        var type = 0
        var subtype: Int? = 0
        val outcome = run(listener, {
            type = handshake(1, 2, 19)
            subtype = veNCrypt(258, 260)
            output.writeByte(1)
            val store = KeyStore.getInstance("PKCS12")
            store.load(RfbClientTest::class.java.getResourceAsStream("/vnc-test.p12"), "testonly".toCharArray())
            val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            keys.init(store, "testonly".toCharArray())
            val context = SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, null) }
            val tls = context.socketFactory.createSocket(socket, "127.0.0.1", socket.port, true) as SSLSocket
            tls.useClientMode = false
            tls.startHandshake()
            Wire(tls).apply {
                desktop(2, 1)
                rectangle(0, 0, 2, 1, 0)
                output.write(byteArrayOf(3, 2, 1, 0, 6, 5, 4, 0)) // blue, green, red, unused
                output.flush()
                tls.shutdownOutput()
                drain()
            }
        })
        assertEquals(19, type)
        assertEquals(260, subtype)
        assertNotNull(listener.certificate)
        assertTrue("${outcome.error}", outcome.error is EOFException)
        assertEquals(1, listener.updates)
        assertEquals(listOf(0xFF010203.toInt(), 0xFF040506.toInt()), outcome.client.pixels.toList())
    }

    @Test
    fun rejectedCertificateEndsTheConnection() {
        val outcome = run(Recorder(accept = false), {
            handshake(2, 19)
            veNCrypt(261)
            output.writeByte(1)
            val store = KeyStore.getInstance("PKCS12")
            store.load(RfbClientTest::class.java.getResourceAsStream("/vnc-test.p12"), "testonly".toCharArray())
            val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            keys.init(store, "testonly".toCharArray())
            val context = SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, null) }
            val tls = context.socketFactory.createSocket(socket, "127.0.0.1", socket.port, true) as SSLSocket
            tls.useClientMode = false
            runCatching { tls.startHandshake() }
            Wire(tls).drain()
        })
        assertTrue("${outcome.error}", outcome.error is RfbClient.CertificateRejectedException)
    }

    @Test
    fun anonymousTlsOnlyFallsBackToTheOtherType() {
        var first = 0
        var chosen: Int? = 0
        var second = 0
        val listener = Recorder()
        run(listener, {
            first = handshake(19, 2)
            chosen = veNCrypt(257, 258)
        }, {
            second = handshake(19, 2)
            output.write(ByteArray(16)) // challenge
            input.readFully(ByteArray(16))
            desktop(4, 4)
            socket.shutdownOutput()
            drain()
        })
        assertEquals(19, first)
        assertEquals(null, chosen)
        assertEquals(2, second)
        assertEquals(listOf(4 to 4), listener.sizes)
    }

    @Test
    fun anonymousTlsAloneIsReported() {
        val outcome = run(Recorder(), {
            handshake(19)
            veNCrypt(257)
        })
        assertTrue("${outcome.error}", outcome.error is RfbClient.UnsupportedSecurityException)
    }

    @Test
    fun tightServerWithPasswordLogsIn() {
        val listener = Recorder()
        val outcome = run(listener, {
            assertEquals(16, handshake(16))
            output.writeInt(0) // no tunnels offered: none is chosen
            output.writeInt(1) // one authentication type
            output.writeInt(2) // VNC password
            output.write(ByteArray(12)) // vendor and signature
            assertEquals(2, input.readInt())
            output.write(ByteArray(16)) // challenge
            input.readFully(ByteArray(16))
            desktop(4, 4)
            output.write(ByteArray(8)) // Tight: no interaction capabilities
            socket.shutdownOutput()
            drain()
        })
        assertTrue("${outcome.error}", outcome.error is EOFException) // the server hangs up after the desktop
        assertEquals(listOf(4 to 4), listener.sizes)
    }

    @Test
    fun tightServerWithTunnelAndNoAuthLogsIn() {
        val listener = Recorder()
        val outcome = run(listener, {
            handshake(16)
            output.writeInt(1) // one tunnel offered
            output.writeInt(0) // NOTUNNEL capability
            output.write(ByteArray(12))
            assertEquals(0, input.readInt()) // the client declines the tunnel
            output.writeInt(1) // one authentication type
            output.writeInt(1) // None
            output.write(ByteArray(12))
            assertEquals(1, input.readInt())
            desktop(4, 4)
            output.write(ByteArray(8)) // Tight: no interaction capabilities
            socket.shutdownOutput()
            drain()
        })
        assertTrue("${outcome.error}", outcome.error is EOFException) // the server hangs up after the desktop
        assertEquals(listOf(4 to 4), listener.sizes)
    }

    @Test
    fun tightServerInitCapabilitiesAreSkipped() {
        val listener = Recorder()
        val outcome = run(listener, {
            handshake(16)
            output.writeInt(0) // no tunnels
            output.writeInt(1)
            output.writeInt(1) // None
            output.write(ByteArray(12))
            output.writeInt(0) // SecurityResult: ok
            input.readUnsignedByte() // ClientInit
            output.writeShort(4)
            output.writeShort(4)
            output.write(ByteArray(16))
            output.writeInt(4)
            output.write("test".toByteArray())
            // interaction capabilities: 1 server message, 0 client messages, 2 encodings
            output.writeShort(1)
            output.writeShort(0)
            output.writeShort(2)
            output.writeShort(0)
            output.write(ByteArray(16 * 3))
            socket.shutdownOutput()
            drain()
        })
        assertTrue("${outcome.error}", outcome.error is EOFException)
        assertEquals(listOf(4 to 4), listener.sizes)
    }

    @Test
    fun hugeDesktopIsRefused() {
        val listener = Recorder()
        val outcome = run(listener, {
            handshake(1)
            desktop(40_000, 40_000)
            drain()
        })
        assertTrue("${outcome.error}", outcome.error is IOException)
        assertTrue(outcome.error?.message.orEmpty().contains("too large"))
        assertTrue(listener.sizes.isEmpty())
    }

    private fun deflate(data: ByteArray): ByteArray {
        val deflater = Deflater(9).apply { setInput(data) }
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (true) {
            val n = deflater.deflate(chunk, 0, chunk.size, Deflater.SYNC_FLUSH)
            out.write(chunk, 0, n)
            if (n < chunk.size) break
        }
        return out.toByteArray()
    }

    @Test
    fun zrleTilesAreDrawn() {
        val listener = Recorder()
        // two tiles (100x10): a solid one, then a raw one
        val data = ByteArrayOutputStream().apply {
            write(byteArrayOf(1, 3, 2, 1))
            write(0)
            repeat(36 * 10) { write(byteArrayOf(6, 5, 4)) }
        }.toByteArray()
        val outcome = run(listener, {
            handshake(1)
            desktop(100, 10)
            rectangle(0, 0, 100, 10, 16)
            val packed = deflate(data)
            output.writeInt(packed.size)
            output.write(packed)
            socket.shutdownOutput()
            drain()
        })
        assertEquals(1, listener.updates)
        assertEquals(0xFF010203.toInt(), outcome.client.pixels[0])
        assertEquals(0xFF040506.toInt(), outcome.client.pixels[99])
    }

    @Test
    fun zrleBombIsRefused() {
        val listener = Recorder()
        val outcome = run(listener, {
            handshake(1)
            desktop(64, 64)
            rectangle(0, 0, 64, 64, 16)
            val packed = deflate(ByteArray(50_000_000))
            output.writeInt(packed.size)
            output.write(packed)
            drain()
        })
        assertEquals("ZRLE data too long", outcome.error?.message)
        assertFalse(listener.updates > 0)
    }

    /** The server side of Apple's sign-in; returns the user and password it received. */
    private fun Wire.macSignIn(): Pair<String, String> {
        val random = java.security.SecureRandom()
        val p = java.math.BigInteger.probablePrime(1024, random)
        val secret = java.math.BigInteger(1000, random)
        fun fixed(v: java.math.BigInteger) = v.toByteArray().let { b -> ByteArray(128).also { out -> val n = minOf(128, b.size); b.copyInto(out, 128 - n, b.size - n) } }
        output.writeShort(2)
        output.writeShort(128)
        output.write(fixed(p))
        output.write(fixed(java.math.BigInteger.TWO.modPow(secret, p)))
        val credentials = ByteArray(128).also(input::readFully)
        val client = java.math.BigInteger(1, ByteArray(128).also(input::readFully))
        val key = java.security.MessageDigest.getInstance("MD5").digest(fixed(client.modPow(secret, p)))
        val cipher = javax.crypto.Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"))
        val plain = cipher.doFinal(credentials)
        fun text(at: Int) = String(plain, at, 64).substringBefore('\u0000')
        return text(0) to text(64)
    }

    @Test
    fun aMacAccountIsPreferredOverTheVncPassword() {
        var type = 0
        var login: Pair<String, String>? = null
        val listener = Recorder()
        runAs("abdenour", listener, {
            type = handshake(30, 33, 36, 2, 35)
            login = macSignIn()
            desktop(3, 3)
            socket.shutdownOutput()
            drain()
        })
        assertEquals(30, type)
        assertEquals("abdenour" to "secret", login)
        assertEquals(listOf(3 to 3), listener.sizes)
    }

    @Test
    fun aMacWithoutUserNameIsExplained() {
        val outcome = run(Recorder(), {
            handshake(30, 33, 36, 35)
            drain()
        })
        assertTrue("${outcome.error}", outcome.error is RfbClient.UserNameNeededException)
    }
}
