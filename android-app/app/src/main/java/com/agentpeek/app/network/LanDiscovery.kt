package com.agentpeek.app.network

import com.agentpeek.app.data.DiscoveredHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException

object LanDiscovery {
    private const val DISCOVERY_PORT = 19876
    private const val MAGIC = "AGENTPEEK_DISCOVER"
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun discover(timeoutMs: Int = 1400): List<DiscoveredHost> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, DiscoveredHost>()
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                broadcast = true
                soTimeout = 350
            }
            val payload = MAGIC.toByteArray(Charsets.UTF_8)

            // Send to global broadcast + all active IPv4 interface broadcast addresses
            val targets = LinkedHashSet<InetAddress>()
            targets.add(InetAddress.getByName("255.255.255.255"))
            try {
                val ifaces = NetworkInterface.getNetworkInterfaces()
                while (ifaces.hasMoreElements()) {
                    val iface = ifaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    for (addr in iface.interfaceAddresses) {
                        addr.broadcast?.let { targets.add(it) }
                    }
                }
            } catch (_: Exception) {
            }

            for (addr in targets) {
                try {
                    val packet = DatagramPacket(payload, payload.size, addr, DISCOVERY_PORT)
                    socket.send(packet)
                } catch (_: Exception) {
                }
            }

            val deadline = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(2048)
            while (System.currentTimeMillis() < deadline) {
                try {
                    val recv = DatagramPacket(buf, buf.size)
                    socket.receive(recv)
                    val text = String(recv.data, 0, recv.length, Charsets.UTF_8)
                    if (text.contains("AGENTPEEK_HERE")) {
                        val host = json.decodeFromString<DiscoveredHost>(text)
                        val key = "${host.ip}:${host.port}"
                        found[key] = host
                    }
                } catch (_: SocketTimeoutException) {
                    // keep waiting until deadline
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
        found.values.toList()
    }
}
