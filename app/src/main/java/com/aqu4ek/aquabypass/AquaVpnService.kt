package com.aqu4ek.aquabypass

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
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
 * The system is told that the VPN's DNS servers are 10.111.222.2 / 10.111.222.3
 * and only these two addresses are routed into the TUN interface. Every UDP/53
 * packet read from TUN is forwarded to the selected upstream DNS server over a
 * protected socket, and the answer is written back into TUN. No other traffic
 * goes through the VPN.
 */
class AquaVpnService : VpnService() {

    private var tunPfd: ParcelFileDescriptor? = null
    private var readThread: Thread? = null
    private var connectThread: Thread? = null
    private var workers: ExecutorService? = null

    @Volatile
    private var stopping = true
    private val generation = AtomicInteger(0)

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
        val action = intent?.action
        if (ACTION_STOP == action) {
            stopVpn()
            return START_NOT_STICKY
        }
        if (ACTION_START == action && intent != null) {
            val id = safeExtra(intent, EXTRA_ID)
            var name = safeExtra(intent, EXTRA_NAME)
            if (name.isEmpty()) name = "DNS"
            val primary = safeExtra(intent, EXTRA_PRIMARY).trim()
            val secondaryRaw = safeExtra(intent, EXTRA_SECONDARY).trim()
            val secondary: String? = if (secondaryRaw.isEmpty()) null else secondaryRaw
            // Must call startForeground immediately when started via startForegroundService(),
            // otherwise Android kills the service with "did not then call startForeground".
            startForegroundCompat(buildConnectingNotification(name, primary))
            if (!DnsStore.isValidHost(primary)) {
                failStart(generation.incrementAndGet(), "Некорректный адрес DNS")
                return START_NOT_STICKY
            }
            startVpnAsync(id, name, primary, secondary)
            return START_NOT_STICKY
        }
        if (!running) stopSelf()
        return START_NOT_STICKY
    }

    private fun safeExtra(intent: Intent, key: String): String =
        intent.getStringExtra(key) ?: ""

    @Synchronized
    private fun startVpnAsync(id: String, name: String, primary: String, secondary: String?) {
        teardown()
        val gen = generation.incrementAndGet()
        connectThread = Thread({ connect(gen, id, name, primary, secondary) }, "aquabypass-connect")
        connectThread?.start()
    }

    private fun connect(gen: Int, id: String, name: String, primary: String, secondary: String?) {
        // Hostname resolution needs the network, so it must run off the main thread.
        val resolved = ArrayList<InetAddress>(4)
        addUpstreams(resolved, primary)
        if (secondary != null && secondary != primary) {
            addUpstreams(resolved, secondary)
        }
        if (gen != generation.get()) return
        if (resolved.isEmpty()) {
            failStart(gen, "Не удалось определить адрес DNS: $primary")
            return
        }

        val builder = Builder()
            .setSession("AquaBypass")
            .addAddress(TUN_ADDRESS, 32)
            .addDnsServer(VIRTUAL_DNS1)
            .addRoute(VIRTUAL_DNS1, 32)
            .setMtu(1500)
            // establish() returns a non-blocking descriptor by default; without
            // blocking mode read() fails with EAGAIN and the tunnel loop dies.
            .setBlocking(true)

        if (secondary != null) {
            builder.addDnsServer(VIRTUAL_DNS2)
            builder.addRoute(VIRTUAL_DNS2, 32)
        }
        try {
            // Keep our own sockets and catalog downloads out of the tunnel.
            builder.addDisallowedApplication(packageName)
        } catch (_: Exception) {
        }

        var pfd: ParcelFileDescriptor? = null
        try {
            pfd = builder.establish()
        } catch (_: Exception) {
        }
        if (gen != generation.get()) {
            try {
                pfd?.close()
            } catch (_: Exception) {
            }
            return
        }
        if (pfd == null) {
            failStart(gen, "Android отклонил VPN-подключение")
            return
        }

        synchronized(this) {
            if (gen != generation.get()) {
                try {
                    pfd.close()
                } catch (_: Exception) {
                }
                return
            }
            tunPfd = pfd
            upstreams = resolved
            roundRobin.set(0)
            stopping = false
            workers = Executors.newFixedThreadPool(4)
            running = true
            DnsStore.setActiveId(this, id)
            try {
                startForegroundCompat(buildNotification(name, primary, secondary))
            } catch (_: Exception) {
            }
            val fd = pfd
            readThread = Thread({ readLoop(fd) }, "aquabypass-tun")
            readThread?.start()
        }
        broadcastState()
    }

    private fun failStart(gen: Int, error: String) {
        if (gen != generation.get()) return
        teardown()
        DnsStore.setActiveId(this, null)
        removeForeground()
        running = false
        try {
            sendBroadcast(
                Intent(ACTION_STATE_CHANGED)
                    .putExtra(EXTRA_ERROR, error)
                    .setPackage(packageName)
            )
        } catch (_: Exception) {
        }
        stopSelf()
    }

    private fun addUpstreams(target: MutableList<InetAddress>, host: String) {
        try {
            val all = InetAddress.getAllByName(host)
            for (addr in all) {
                if (target.size >= 4) break
                if (!target.contains(addr)) target.add(addr)
            }
        } catch (_: Exception) {
        }
    }

    @Synchronized
    private fun teardown() {
        generation.incrementAndGet()
        stopping = true
        running = false
        val pfd = tunPfd
        tunPfd = null
        try {
            pfd?.close()
        } catch (_: Exception) {
        }
        connectThread?.interrupt()
        connectThread = null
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

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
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
        running = false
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
            val buffer = ByteArray(32767)
            while (!stopping) {
                val n: Int
                try {
                    n = input.read(buffer)
                } catch (_: Exception) {
                    if (stopping) break
                    // Transient error on a non-blocking/closed descriptor: stop the loop.
                    break
                }
                if (n <= 0) {
                    try {
                        Thread.sleep(10)
                    } catch (_: InterruptedException) {
                        break
                    }
                    continue
                }
                var offset = 0
                while (offset + 20 <= n) {
                    if ((buffer[offset].toInt() and 0xF0) != 0x40) break
                    val total = u16(buffer, offset + 2)
                    if (total < 20 || offset + total > n) break
                    try {
                        handlePacket(buffer, offset, total, output)
                    } catch (_: Exception) {
                    }
                    offset += total
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun handlePacket(packet: ByteArray, base: Int, length: Int, output: FileOutputStream) {
        if (length < 28) return
        if ((packet[base].toInt() and 0xF0) != 0x40) return

        val ihl = (packet[base].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8) return

        val totalLength = u16(packet, base + 2)
        if (totalLength < ihl + 8) return
        val packetLength = minOf(length, totalLength)

        val fragField = u16(packet, base + 6)
        if ((fragField and 0x1FFF) != 0 || (fragField and 0x2000) != 0) return

        val protocol = packet[base + 9].toInt() and 0xFF
        if (protocol != 17) return

        if (!matchesIp(packet, base + 16, virtualDns1Bytes) &&
            !matchesIp(packet, base + 16, virtualDns2Bytes)
        ) return
        val dstDnsBytes = ByteArray(4)
        System.arraycopy(packet, base + 16, dstDnsBytes, 0, 4)

        val udpOffset = base + ihl
        val srcPort = u16(packet, udpOffset)
        val dstPort = u16(packet, udpOffset + 2)
        if (dstPort != 53) return

        val udpLength = u16(packet, udpOffset + 4)
        if (udpLength < 8) return
        val payloadOffset = udpOffset + 8
        val payloadLength = minOf(udpLength - 8, base + packetLength - payloadOffset)
        if (payloadLength < 12) return

        val query = ByteArray(payloadLength)
        System.arraycopy(packet, payloadOffset, query, 0, payloadLength)
        val clientIp = ByteArray(4)
        System.arraycopy(packet, base + 12, clientIp, 0, 4)
        val clientPort = srcPort

        val pool = workers ?: return
        try {
            pool.execute {
                try {
                    var response = resolve(query)
                    if (response == null) response = buildServfail(query)
                    if (response == null) return@execute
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

    private fun buildServfail(query: ByteArray?): ByteArray? {
        if (query == null || query.size < 12) return null
        val qdCount = u16(query, 4)
        var pos = 12
        for (q in 0 until qdCount) {
            while (pos < query.size) {
                val len = query[pos].toInt() and 0xFF
                pos++
                if (len == 0) break
                if ((len and 0xC0) != 0) return null
                pos += len
            }
            pos += 4
            if (pos > query.size) return null
        }
        val out = ByteArray(pos)
        System.arraycopy(query, 0, out, 0, pos)
        val origFlags = u16(query, 2)
        val newFlags = (origFlags and 0x0100) or 0x8000 or 0x0080 or 0x0002
        writeU16(out, 2, newFlags)
        writeU16(out, 6, 0)
        writeU16(out, 8, 0)
        writeU16(out, 10, 0)
        return out
    }

    private fun resolve(query: ByteArray): ByteArray? {
        val ups = upstreams
        if (ups.isEmpty()) return null
        val start = roundRobin.getAndIncrement()
        val timeout = 2000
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
        return try {
            socket = DatagramSocket()
            protect(socket)
            socket.soTimeout = timeoutMs
            socket.send(DatagramPacket(query, query.size, upstream, 53))
            val recvBuf = ByteArray(4096)
            val reply = DatagramPacket(recvBuf, recvBuf.size)
            socket.receive(reply)
            if (reply.length < 12) return null
            if (recvBuf[0] != query[0] || recvBuf[1] != query[1]) return null
            if ((recvBuf[2].toInt() and 0x80) == 0) return null
            recvBuf.copyOf(reply.length)
        } catch (_: SocketTimeoutException) {
            null
        } catch (_: Exception) {
            null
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
        writeU16(out, 6, 0x4000)
        out[8] = 64
        out[9] = 17
        writeU16(out, 10, 0)
        System.arraycopy(dnsServerIp, 0, out, 12, 4)
        System.arraycopy(clientIp, 0, out, 16, 4)
        writeU16(out, 10, checksum(out, 0, 20))

        writeU16(out, 20, 53)
        writeU16(out, 22, clientPort)
        writeU16(out, 24, udpLength)
        writeU16(out, 26, 0)
        System.arraycopy(dnsResponse, 0, out, 28, dnsResponse.size)
        return out
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "AquaBypass",
            NotificationManager.IMPORTANCE_LOW
        )
        channel.description = "Статус активного DNS"
        channel.setShowBadge(false)
        nm.createNotificationChannel(channel)
    }

    private fun immutableFlag(): Int =
        if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0

    private fun buildConnectingNotification(name: String, primary: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )
        val builder = if (Build.VERSION.SDK_INT >= 26)
            Notification.Builder(this, CHANNEL_ID)
        else
            Notification.Builder(this)
        return builder
            .setSmallIcon(R.drawable.ic_stat_dns)
            .setContentTitle("AquaBypass: подключение…")
            .setContentText("$name · $primary")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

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
        val builder = if (Build.VERSION.SDK_INT >= 26)
            Notification.Builder(this, CHANNEL_ID)
        else
            Notification.Builder(this)
        val action: Notification.Action = if (Build.VERSION.SDK_INT >= 23) {
            Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_stat_dns),
                "Отключить",
                stopIntent
            ).build()
        } else {
            @Suppress("DEPRECATION")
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

    companion object {
        const val ACTION_START = "com.aqu4ek.aquabypass.action.START"
        const val ACTION_STOP = "com.aqu4ek.aquabypass.action.STOP"
        const val ACTION_STATE_CHANGED = "com.aqu4ek.aquabypass.action.STATE_CHANGED"

        const val EXTRA_ID = "id"
        const val EXTRA_NAME = "name"
        const val EXTRA_PRIMARY = "primary"
        const val EXTRA_SECONDARY = "secondary"
        const val EXTRA_ERROR = "error"

        private const val CHANNEL_ID = "aqua_dns_status"
        private const val NOTIF_ID = 1001

        private const val TUN_ADDRESS = "10.111.222.1"
        private const val VIRTUAL_DNS1 = "10.111.222.2"
        private const val VIRTUAL_DNS2 = "10.111.222.3"

        @Volatile
        private var running = false

        fun isRunning(): Boolean = running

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
            if (i < end) sum += (buf[i].toInt() and 0xFF) shl 8
            while ((sum shr 16) != 0) sum = (sum and 0xFFFF) + (sum shr 16)
            return sum.inv() and 0xFFFF
        }

        private fun matchesIp(packet: ByteArray, offset: Int, ip: ByteArray): Boolean {
            for (i in 0 until 4) {
                if (packet[offset + i] != ip[i]) return false
            }
            return true
        }

        private fun ipToInt(ip: String): Int {
            var value = 0
            for (p in ip.split(".")) value = (value shl 8) or Integer.parseInt(p)
            return value
        }

        private fun intToIpBytes(value: Int): ByteArray = byteArrayOf(
            ((value shr 24) and 0xFF).toByte(),
            ((value shr 16) and 0xFF).toByte(),
            ((value shr 8) and 0xFF).toByte(),
            (value and 0xFF).toByte()
        )
    }
}
