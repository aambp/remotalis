package com.mremotedroid.app.launch

import com.mremotedroid.app.data.model.Protocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

/** Finds computers on the local network that answer on the RDP, SSH or VNC port. */
object NetworkScanner {
    data class Found(val host: String, val name: String, val protocol: Protocol, val port: Int)

    private val PORTS = listOf(Protocol.SSH to 22, Protocol.RDP to 3389, Protocol.VNC to 5900)
    private const val PARALLEL = 64
    private const val TIMEOUT_MS = 600

    /** This device's address on the Wi-Fi or wired network; null without one. */
    fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
            .filter { i -> i.name.startsWith("wlan") || i.name.startsWith("eth") }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    /** The other addresses of the same /24, the size of nearly every home and office network. */
    fun neighbours(address: String): List<String> {
        val prefix = address.substringBeforeLast('.')
        return (1..254).map { "$prefix.$it" }.filter { it != address }
    }

    fun scan(address: String): Flow<Found> = channelFlow {
        val limit = Semaphore(PARALLEL)
        neighbours(address).forEach { host ->
            PORTS.forEach { (protocol, port) ->
                launch {
                    if (limit.withPermit { answers(host, port) }) send(Found(host, nameOf(host), protocol, port))
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun answers(host: String, port: Int) = runCatching {
        Socket().use { it.connect(InetSocketAddress(host, port), TIMEOUT_MS) }
    }.isSuccess

    /** The router's name for the host, without its domain; the address if it has none. */
    private fun nameOf(host: String): String = runCatching {
        InetAddress.getByName(host).canonicalHostName.takeIf { it != host }?.substringBefore('.')
    }.getOrNull()?.ifBlank { null } ?: host
}
