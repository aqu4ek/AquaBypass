package com.aqu4ek.aquabypass

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Local VPN that only intercepts DNS traffic.
 *
 * Android is told that the VPN's DNS servers are 10.111.222.2 / 10.111.222.3 and
 * only these two addresses are routed into the TUN interface. Every UDP/53
 * packet read from TUN is forwarded to the user-selected upstream DNS server
 * through a protected socket, and the answer is written back into TUN.
 * No other traffic passes through the VPN.
 */
class AquaVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.aqu4ek.aquabypass.action.START"
        const val ACTION_STOP = "com.aqu4ek.aquabypass.action.STOP"
        const val ACTION_STATE_CHANGED = "com.aqu4ek.aquabypass.action.STATE_CHANGED"

        const val EXTRA_ID = "id"
        const val EXTRA_NAME = "name"
        const val EXTRA_PRIMARY = "primary"
        const val EXTRA_SECONDARY = "secondary"

        const val CHANNEL_ID = "aqua_dns_status"
        const val NOTIF_ID = 1001

        private const val TUN_ADDRESS = "10.111.222.1"
        private const val VIRTUAL_DNS1 = "10.111.222.2"
        private const val VIRTUAL_DNS2 = "10.111.222.3"

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private var tunPfd: ParcelFileDescriptor? = null
    private var readThread: Thread? = null
    private var workers: ExecutorService? = null
    @Volatile
    private var stopping = true
    @Volatile
    private var upstreams: List<InetAddress> = emptyList()
    private val roundRobin = AtomicInteger(0)
    private val ipId = AtomicInteger(1)

    private val virtualDns1Bytes = intToIpBytes(ipToInt(VIRTUAL_DNS1))
    private val virtualDns2Bytes = intToIpBytes(ipToInt(VIRTUAL_DNS2))

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpn()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val id = intent.getStringExtra(EXTRA_ID).orEmpty()
                val name = intent.getStringExtra(EXTRA_NAME).orEmpty().ifBlank { "DNS" }
                val primary = intent.getStringExtra(EXTRA_PRIMARY).orEmpty().trim()
                val secondary = intent.getStringExtra(EXTRA_SECONDARY).orEmpty().trim().ifBlank { null }
                if (!DnsStore.isValidIp(primary)) {
                    stopVpn()
                    return START_NOT_STICKY
                }
                startVpn(id, name, primary, secondary)
                return START_NOT_STICKY
            }
            else -> {
                if (!isRunning) stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    @Synchronized
    private fun startVpn(id: String, name: String, primary: String, secondary: String?) {
        teardown()

        val resolved = mutableListOf<InetAddress>()
        try {
            resolved.add(InetAddress.getByName(primary))
            if (secondary != null && secondary != primary) {
                val sec = InetAddress.getByName(secondary)
                if (sec != resolved[0]) resolved.add(sec)
            }
        } catch (_: Exception) {
        }

        if (resolved.isEmpty()) {
            stopVpn()
            return
        }

        val builder = Builder()
            .setSession("AquaBypass")
            .addAddress(TUN_ADDRESS, 32)
            .addDnsServer(VIRTUAL_DNS1)
            .addRoute(VIRTUAL_DNS1, 32)
            .setMtu(4200)

        if (secondary != null) {
            builder.addDnsServer(VIRTUAL_DNS2)
            builder.addRoute(VIRTUAL_DNS2, 32)
        }

        val pfd = try {
            builder.establish()
        } catch (_: Exception) {
            null
        }

        if (pfd == null) {
            DnsStore.setActiveId(this, null)
            removeForeground()
            isRunning = false
            stopSelf()
            broadcastState()
            return
        }

        tunPfd = pfd
        upstreams = resolved
        roundRobin.set(0)
        stopping = false
        workers = Executors.newFixedThreadPool(4)
        isRunning = true
        DnsStore.setActiveId(this, id)
        startForeground(NOTIF_ID, buildNotification(name, primary, secondary))

        readThread = Thread({ readLoop(pfd) }, "adc-tun-reader").also { it.start() }
        broadcastState()
    }

    @Synchronized
    private fun teardown() {
        stopping = true
        isRunning = false
        val pfd = tunPfd
        tunPfd = null
        try {
            pfd?.close()
        } catch (_: Exception) {
        }
        readThread?.interrupt()
        readThread = null
        workers?.shutdownNow()
        workers = null
    }

    private fun stopVpn() {
        teardown()
        DnsStore.setActiveId(this, null)
        removeForeground()
        stopSelf()
        broadcastState()
    }

    private fun removeForeground() {
        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    override fun onRevoke() {
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        teardown()
        isRunning = false
        super.onDestroy()
    }

    private fun broadcastState() {
        try {
            sendBroadcast(Intent(ACTION_STATE_CHANGED).setPackage(packageName))
        } catch (_: Exception) {
        }
    }

    private fun readLoop(pfd: ParcelFileDescriptor) {
        try {
            val input = FileInputStream(pfd.fileDescriptor)
            val output = FileOutputStream(pfd.fileDescriptor)
            val buffer = ByteArray(4204)
            while (!stopping) {
                val n = try {
                    input.read(buffer)
                } catch (_: Exception) {
                    break
                }
                if (n <= 0) continue
                try {
                    handlePacket(buffer, n, output)
                } catch (_: Exception) {
                    // Ignore malformed packet and keep reading.
                }
            }
        } catch (_: Exception) {
            // Interface closed.
        }
    }

    private fun handlePacket(packet: ByteArray, length: Int, output: FileOutputStream) {
        if (length < 28) return
        if ((packet[0].toInt() and 0xF0) != 0x40) return

        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8) return

        val totalLength = u16(packet, 2)
        if (totalLength < ihl + 8) return
        val packetLength = minOf(length, totalLength)

        val fragField = u16(packet, 6)
        if ((fragField and 0x1FFF) != 0 || (fragField and 0x2000) != 0) return

        val protocol = packet[9].toInt() and 0xFF
        if (protocol != 17) return // UDP only

        if (!matchesIp(packet, 16, virtualDns1Bytes) && !matchesIp(packet, 16, virtualDns2Bytes)) return
        val dstDnsBytes = packet.copyOfRange(16, 20)

        val udpOffset = ihl
        val srcPort = u16(packet, udpOffset)
        val dstPort = u16(packet, udpOffset + 2)
        if (dstPort != 53) return

        val udpLength = u16(packet, udpOffset + 4)
        if (udpLength < 8) return
        val payloadOffset = udpOffset + 8
        val payloadLength = minOf(udpLength - 8, packetLength - payloadOffset)
        if (payloadLength < 12) return

        val query = packet.copyOfRange(payloadOffset, payloadOffset + payloadLength)
        val clientIp = packet.copyOfRange(12, 16)
        val clientPort = srcPort

        val pool = workers ?: return
        try {
            pool.execute {
                try {
                    val response = resolve(query) ?: return@execute
                    val out = buildResponse(clientIp, clientPort, dstDnsBytes, response)
                    synchronized(output) {
                        if (!stopping) {
                            try {
                                output.write(out)
                            } catch (_: Exception) {
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        } catch (_: RejectedExecutionException) {
        }
    }

    private fun resolve(query: ByteArray): ByteArray? {
        val ups = upstreams
        if (ups.isEmpty()) return null
        val start = roundRobin.getAndIncrement()
        val timeout = if (ups.size > 1) 3000 else 4500
        for (attempt in ups.indices) {
            val idx = ((start + attempt) % ups.size + ups.size) % ups.size
            val upstream = ups[idx]
            val answer = queryUpstream(upstream, query, timeout)
            if (answer != null) return answer
        }
        return null
    }

    private fun queryUpstream(upstream: InetAddress, query: ByteArray, timeoutMs: Int): ByteArray? {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket()
            protect(socket)
            socket.soTimeout = timeoutMs
            socket.send(DatagramPacket(query, query.size, upstream, 53))
            val recvBuf = ByteArray(4096)
            val reply = DatagramPacket(recvBuf, recvBuf.size)
            socket.receive(reply)
            if (reply.length < 12) return null
            if (reply.data[0] != query[0] || reply.data[1] != query[1]) return null
            if ((reply.data[2].toInt() and 0x80) == 0) return null
            return reply.data.copyOf(reply.length)
        } catch (_: SocketTimeoutException) {
            return null
        } catch (_: Exception) {
            return null
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun buildResponse(
        clientIp: ByteArray,
        clientPort: Int,
        dnsServerIp: ByteArray,
        dnsResponse: ByteArray
    ): ByteArray {
        val udpLength = 8 + dnsResponse.size
        val totalLength = 20 + udpLength
        val out = ByteArray(totalLength)

        out[0] = 0x45
        out[1] = 0
        writeU16(out, 2, totalLength)
        writeU16(out, 4, ipId.getAndIncrement() and 0xFFFF)
        writeU16(out, 6, 0x4000) // Don't fragment
        out[8] = 64
        out[9] = 17 // UDP
        writeU16(out, 10, 0) // checksum placeholder
        System.arraycopy(dnsServerIp, 0, out, 12, 4)
        System.arraycopy(clientIp, 0, out, 16, 4)
        writeU16(out, 10, checksum(out, 0, 20))

        writeU16(out, 20, 53) // source port
        writeU16(out, 22, clientPort)
        writeU16(out, 24, udpLength)
        writeU16(out, 26, 0) // UDP checksum optional for IPv4
        System.arraycopy(dnsResponse, 0, out, 28, dnsResponse.size)
        return out
    }

    @Suppress("DEPRECATION")
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "AquaBypass",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Статус активного DNS"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun immutableFlag(): Int =
        if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0

    @Suppress("DEPRECATION")
    private fun buildNotification(name: String, primary: String, secondary: String?): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AquaVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )
        val text = if (secondary != null) "$primary · $secondary" else primary
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        val action = if (Build.VERSION.SDK_INT >= 23) {
            Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_stat_dns),
                "Отключить",
                stopIntent
            ).build()
        } else {
            Notification.Action.Builder(
                R.drawable.ic_stat_dns,
                "Отключить",
                stopIntent
            ).build()
        }
        return builder
            .setSmallIcon(R.drawable.ic_stat_dns)
            .setContentTitle("AquaBypass: $name")
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(action)
            .build()
    }

    private fun u16(buf: ByteArray, off: Int): Int =
        ((buf[off].toInt() and 0xFF) shl 8) or (buf[off + 1].toInt() and 0xFF)

    private fun writeU16(buf: ByteArray, off: Int, value: Int) {
        buf[off] = ((value shr 8) and 0xFF).toByte()
        buf[off + 1] = (value and 0xFF).toByte()
    }

    private fun checksum(buf: ByteArray, offset: Int, len: Int): Int {
        var sum = 0
        var i = offset
        val end = offset + len
        while (i + 1 < end) {
            sum += ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) {
            sum += (buf[i].toInt() and 0xFF) shl 8
        }
        while ((sum shr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum shr 16)
        }
        return sum.inv() and 0xFFFF
    }

    private fun matchesIp(packet: ByteArray, offset: Int, ip: ByteArray): Boolean {
        for (i in 0 until 4) {
            if (packet[offset + i] != ip[i]) return false
        }
        return true
    }

    private fun ipToInt(ip: String): Int {
        val parts = ip.split('.')
        var value = 0
        for (p in parts) value = (value shl 8) or p.toInt()
        return value
    }

    private fun intToIpBytes(value: Int): ByteArray = byteArrayOf(
        ((value shr 24) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        (value and 0xFF).toByte()
    )
}
