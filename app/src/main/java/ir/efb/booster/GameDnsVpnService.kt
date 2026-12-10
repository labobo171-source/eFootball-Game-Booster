package ir.efb.booster

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** DNS-only per-app VPN: forwards eFootball DNS/UDP queries; game data uses the normal route. */
class GameDnsVpnService : VpnService() {
    companion object {
        const val ACTION_START = "ir.efb.booster.action.START_GAME_DNS"
        const val EXTRA_DNS = "dns_server"
        private const val GAME_PACKAGE = "jp.konami.pesam"
        private const val TUN_DNS = "10.111.222.1"
        private const val TUN_ADDRESS = "10.111.222.2"
    }

    private val running = AtomicBoolean(false)
    @Volatile private var tunnel: ParcelFileDescriptor? = null
    @Volatile private var worker: Thread? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_START) return START_NOT_STICKY
        val dns = intent.getStringExtra(EXTRA_DNS) ?: "1.1.1.1"
        if (dns !in setOf("1.1.1.1", "8.8.8.8", "9.9.9.9")) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        stopTunnel()
        try {
            packageManager.getPackageInfo(GAME_PACKAGE, 0)
            val builder = Builder().setSession("eFootball Game DNS").setMtu(1500)
                .addAddress(TUN_ADDRESS, 32)
                .addDnsServer(TUN_DNS)
                .addRoute(TUN_DNS, 32)
                .allowFamily(android.system.OsConstants.AF_INET6)
                .addAllowedApplication(GAME_PACKAGE)
            val fd = builder.establish() ?: run {
                stopSelf(startId)
                return START_NOT_STICKY
            }
            tunnel = fd
            running.set(true)
            worker = thread(name = "GameDnsPacketLoop") { packetLoop(fd, dns) }
        } catch (_: Exception) {
            stopTunnel()
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun packetLoop(fd: ParcelFileDescriptor, dns: String) {
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        val packet = ByteArray(32767)
        while (running.get()) {
            try {
                val length = input.read(packet)
                if (length <= 0) break
                val response = handleDnsPacket(packet, length, dns)
                if (response != null && running.get()) output.write(response)
            } catch (_: Exception) {
                if (!running.get()) break
            }
        }
        stopSelf()
    }

    private fun handleDnsPacket(packet: ByteArray, length: Int, dns: String): ByteArray? {
        if (length < 28 || ((packet[0].toInt() ushr 4) and 0x0F) != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8 || (packet[9].toInt() and 0xFF) != 17) return null
        val dest = (packet[16].toInt() and 255).toString() + "." +
            (packet[17].toInt() and 255) + "." + (packet[18].toInt() and 255) + "." + (packet[19].toInt() and 255)
        if (dest != TUN_DNS) return null
        val port = u16(packet, ihl + 2)
        val udpLength = u16(packet, ihl + 4)
        if (port != 53 || udpLength < 20 || ihl + udpLength > length) return null
        val query = packet.copyOfRange(ihl + 8, ihl + udpLength)
        val answer = try {
            DatagramSocket().use { socket ->
                socket.soTimeout = 2500
                if (!protect(socket)) return null
                socket.send(DatagramPacket(query, query.size, InetAddress.getByName(dns), 53))
                val buffer = ByteArray(4096)
                val reply = DatagramPacket(buffer, buffer.size)
                socket.receive(reply)
                buffer.copyOf(reply.length)
            }
        } catch (_: Exception) { return null }
        if (answer.size < 12) return null
        val srcPort = u16(packet, ihl)
        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)
        val udpSize = 8 + answer.size
        val total = 20 + udpSize
        val result = ByteArray(total)
        result[0] = 0x45
        put16(result, 2, total)
        put16(result, 6, 0x4000)
        result[8] = 64
        result[9] = 17
        System.arraycopy(dstIp, 0, result, 12, 4)
        System.arraycopy(srcIp, 0, result, 16, 4)
        put16(result, 10, checksum(result, 0, 20))
        put16(result, 20, 53)
        put16(result, 22, srcPort)
        put16(result, 24, udpSize)
        put16(result, 26, 0)
        System.arraycopy(answer, 0, result, 28, answer.size)
        return result
    }

    private fun u16(b: ByteArray, o: Int) = ((b[o].toInt() and 255) shl 8) or (b[o + 1].toInt() and 255)
    private fun put16(b: ByteArray, o: Int, v: Int) { b[o] = (v ushr 8).toByte(); b[o + 1] = v.toByte() }
    private fun checksum(b: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        while (i < offset + length) {
            sum += (((b[i].toInt() and 255) shl 8) or (if (i + 1 < offset + length) b[i + 1].toInt() and 255 else 0)).toLong()
            i += 2
        }
        while ((sum ushr 16) != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
        return sum.inv().toInt() and 0xFFFF
    }

    private fun stopTunnel() {
        running.set(false)
        try { tunnel?.close() } catch (_: Exception) { }
        tunnel = null
        worker = null
    }
    override fun onDestroy() { stopTunnel(); super.onDestroy() }
    override fun onRevoke() { stopTunnel(); stopSelf(); super.onRevoke() }
}
