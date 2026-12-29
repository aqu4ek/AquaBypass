package com.aqu4ek.aquabypass;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Local VPN that only intercepts DNS traffic.
 *
 * The system is told that the VPN's DNS servers are 10.111.222.2 / 10.111.222.3
 * and only these two addresses are routed into the TUN interface. Every UDP/53
 * packet read from TUN is forwarded to the selected upstream DNS server over a
 * protected socket, and the answer is written back into TUN. No other traffic
 * goes through the VPN.
 */
public class AquaVpnService extends VpnService {

    public static final String ACTION_START = "com.aqu4ek.aquabypass.action.START";
    public static final String ACTION_STOP = "com.aqu4ek.aquabypass.action.STOP";
    public static final String ACTION_STATE_CHANGED = "com.aqu4ek.aquabypass.action.STATE_CHANGED";

    public static final String EXTRA_ID = "id";
    public static final String EXTRA_NAME = "name";
    public static final String EXTRA_PRIMARY = "primary";
    public static final String EXTRA_SECONDARY = "secondary";
    public static final String EXTRA_ERROR = "error";

    private static final String CHANNEL_ID = "aqua_dns_status";
    private static final int NOTIF_ID = 1001;

    private static final String TUN_ADDRESS = "10.111.222.1";
    private static final String VIRTUAL_DNS1 = "10.111.222.2";
    private static final String VIRTUAL_DNS2 = "10.111.222.3";

    private static volatile boolean running = false;

    public static boolean isRunning() {
        return running;
    }

    private ParcelFileDescriptor tunPfd;
    private Thread readThread;
    private Thread connectThread;
    private ExecutorService workers;
    private volatile boolean stopping = true;
    private final AtomicInteger generation = new AtomicInteger(0);
    private volatile List<InetAddress> upstreams = Collections.emptyList();
    private final AtomicInteger roundRobin = new AtomicInteger(0);
    private final AtomicInteger ipId = new AtomicInteger(1);

    private final byte[] virtualDns1Bytes = intToIpBytes(ipToInt(VIRTUAL_DNS1));
    private final byte[] virtualDns2Bytes = intToIpBytes(ipToInt(VIRTUAL_DNS2));

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopVpn();
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(action)) {
            String id = safeExtra(intent, EXTRA_ID);
            String name = safeExtra(intent, EXTRA_NAME);
            if (name.isEmpty()) name = "DNS";
            String primary = safeExtra(intent, EXTRA_PRIMARY).trim();
            String secondary = safeExtra(intent, EXTRA_SECONDARY).trim();
            if (secondary.isEmpty()) secondary = null;
            // Must call startForeground immediately when started via startForegroundService(),
            // otherwise Android kills the service with "did not then call startForeground".
            startForegroundCompat(buildConnectingNotification(name, primary));
            if (!DnsStore.isValidHost(primary)) {
                failStart(generation.incrementAndGet(), "Некорректный адрес DNS");
                return START_NOT_STICKY;
            }
            startVpnAsync(id, name, primary, secondary);
            return START_NOT_STICKY;
        }
        if (!running) stopSelf();
        return START_NOT_STICKY;
    }

    private static String safeExtra(Intent intent, String key) {
        String v = intent.getStringExtra(key);
        return v == null ? "" : v;
    }

    private synchronized void startVpnAsync(final String id, final String name,
                                            final String primary, final String secondary) {
        teardown();
        final int gen = generation.incrementAndGet();
        connectThread = new Thread(() -> connect(gen, id, name, primary, secondary),
            "aquabypass-connect");
        connectThread.start();
    }

    private void connect(int gen, String id, String name, String primary, String secondary) {
        // Hostname resolution needs the network, so it must run off the main thread.
        List<InetAddress> resolved = new ArrayList<>(4);
        addUpstreams(resolved, primary);
        if (secondary != null && !secondary.equals(primary)) {
            addUpstreams(resolved, secondary);
        }
        if (gen != generation.get()) return;
        if (resolved.isEmpty()) {
            failStart(gen, "Не удалось определить адрес DNS: " + primary);
            return;
        }

        Builder builder = new Builder()
            .setSession("AquaBypass")
            .addAddress(TUN_ADDRESS, 32)
            .addDnsServer(VIRTUAL_DNS1)
            .addRoute(VIRTUAL_DNS1, 32)
            .setMtu(1500)
            // establish() returns a non-blocking descriptor by default; without
            // blocking mode read() fails with EAGAIN and the tunnel loop dies.
            .setBlocking(true);

        if (secondary != null) {
            builder.addDnsServer(VIRTUAL_DNS2);
            builder.addRoute(VIRTUAL_DNS2, 32);
        }
        try {
            // Keep our own sockets and catalog downloads out of the tunnel.
            builder.addDisallowedApplication(getPackageName());
        } catch (Exception ignored) {
        }

        ParcelFileDescriptor pfd;
        try {
            pfd = builder.establish();
        } catch (Exception e) {
            pfd = null;
        }
        if (gen != generation.get()) {
            if (pfd != null) {
                try {
                    pfd.close();
                } catch (Exception ignored) {
                }
            }
            return;
        }
        if (pfd == null) {
            failStart(gen, "Android отклонил VPN-подключение");
            return;
        }

        synchronized (this) {
            if (gen != generation.get()) {
                try {
                    pfd.close();
                } catch (Exception ignored) {
                }
                return;
            }
            tunPfd = pfd;
            upstreams = resolved;
            roundRobin.set(0);
            stopping = false;
            workers = Executors.newFixedThreadPool(4);
            running = true;
            DnsStore.setActiveId(this, id);
            try {
                startForegroundCompat(buildNotification(name, primary, secondary));
            } catch (Exception ignored) {
            }
            final ParcelFileDescriptor fd = pfd;
            readThread = new Thread(() -> readLoop(fd), "aquabypass-tun");
            readThread.start();
        }
        broadcastState();
    }

    private void failStart(int gen, String error) {
        if (gen != generation.get()) return;
        teardown();
        DnsStore.setActiveId(this, null);
        removeForeground();
        running = false;
        try {
            sendBroadcast(new Intent(ACTION_STATE_CHANGED)
                .putExtra(EXTRA_ERROR, error)
                .setPackage(getPackageName()));
        } catch (Exception ignored) {
        }
        stopSelf();
    }

    private static void addUpstreams(List<InetAddress> target, String host) {
        try {
            InetAddress[] all = InetAddress.getAllByName(host);
            for (InetAddress addr : all) {
                if (target.size() >= 4) break;
                if (!target.contains(addr)) target.add(addr);
            }
        } catch (Exception ignored) {
        }
    }

    private synchronized void teardown() {
        generation.incrementAndGet();
        stopping = true;
        running = false;
        ParcelFileDescriptor pfd = tunPfd;
        tunPfd = null;
        if (pfd != null) {
            try {
                pfd.close();
            } catch (Exception ignored) {
            }
        }
        if (connectThread != null) {
            connectThread.interrupt();
            connectThread = null;
        }
        if (readThread != null) {
            readThread.interrupt();
            readThread = null;
        }
        if (workers != null) {
            workers.shutdownNow();
            workers = null;
        }
    }

    private void stopVpn() {
        teardown();
        DnsStore.setActiveId(this, null);
        removeForeground();
        stopSelf();
        broadcastState();
    }

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, notification);
        }
    }

    private void removeForeground() {
        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
    }

    @Override
    public void onRevoke() {
        stopVpn();
        super.onRevoke();
    }

    @Override
    public void onDestroy() {
        teardown();
        running = false;
        super.onDestroy();
    }

    private void broadcastState() {
        try {
            sendBroadcast(new Intent(ACTION_STATE_CHANGED).setPackage(getPackageName()));
        } catch (Exception ignored) {
        }
    }

    private void readLoop(ParcelFileDescriptor pfd) {
        try {
            FileInputStream input = new FileInputStream(pfd.getFileDescriptor());
            FileOutputStream output = new FileOutputStream(pfd.getFileDescriptor());
            byte[] buffer = new byte[32767];
            while (!stopping) {
                int n;
                try {
                    n = input.read(buffer);
                } catch (Exception e) {
                    if (stopping) break;
                    // Transient error on a non-blocking/closed descriptor: stop the loop.
                    break;
                }
                if (n <= 0) {
                    try {
                        Thread.sleep(10);
                    } catch (InterruptedException e) {
                        break;
                    }
                    continue;
                }
                int offset = 0;
                while (offset + 20 <= n) {
                    if ((buffer[offset] & 0xF0) != 0x40) break;
                    int total = u16(buffer, offset + 2);
                    if (total < 20 || offset + total > n) break;
                    try {
                        handlePacket(buffer, offset, total, output);
                    } catch (Exception ignored) {
                    }
                    offset += total;
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void handlePacket(byte[] packet, int base, int length, FileOutputStream output) {
        if (length < 28) return;
        if ((packet[base] & 0xF0) != 0x40) return;

        int ihl = (packet[base] & 0x0F) * 4;
        if (ihl < 20 || length < ihl + 8) return;

        int totalLength = u16(packet, base + 2);
        if (totalLength < ihl + 8) return;
        int packetLength = Math.min(length, totalLength);

        int fragField = u16(packet, base + 6);
        if ((fragField & 0x1FFF) != 0 || (fragField & 0x2000) != 0) return;

        int protocol = packet[base + 9] & 0xFF;
        if (protocol != 17) return;

        if (!matchesIp(packet, base + 16, virtualDns1Bytes)
            && !matchesIp(packet, base + 16, virtualDns2Bytes)) return;
        byte[] dstDnsBytes = new byte[4];
        System.arraycopy(packet, base + 16, dstDnsBytes, 0, 4);

        int udpOffset = base + ihl;
        int srcPort = u16(packet, udpOffset);
        int dstPort = u16(packet, udpOffset + 2);
        if (dstPort != 53) return;

        int udpLength = u16(packet, udpOffset + 4);
        if (udpLength < 8) return;
        int payloadOffset = udpOffset + 8;
        int payloadLength = Math.min(udpLength - 8, base + packetLength - payloadOffset);
        if (payloadLength < 12) return;

        byte[] query = new byte[payloadLength];
        System.arraycopy(packet, payloadOffset, query, 0, payloadLength);
        byte[] clientIp = new byte[4];
        System.arraycopy(packet, base + 12, clientIp, 0, 4);
        int clientPort = srcPort;

        ExecutorService pool = workers;
        if (pool == null) return;
        try {
            pool.execute(() -> {
                try {
                    byte[] response = resolve(query);
                    if (response == null) response = buildServfail(query);
                    if (response == null) return;
                    byte[] out = buildResponse(clientIp, clientPort, dstDnsBytes, response);
                    synchronized (output) {
                        if (!stopping) {
                            try {
                                output.write(out);
                            } catch (Exception ignored) {
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            });
        } catch (RejectedExecutionException ignored) {
        }
    }

    private static byte[] buildServfail(byte[] query) {
        if (query == null || query.length < 12) return null;
        int qdCount = u16(query, 4);
        int pos = 12;
        for (int q = 0; q < qdCount; q++) {
            while (pos < query.length) {
                int len = query[pos] & 0xFF;
                pos++;
                if (len == 0) break;
                if ((len & 0xC0) != 0) return null;
                pos += len;
            }
            pos += 4;
            if (pos > query.length) return null;
        }
        byte[] out = new byte[pos];
        System.arraycopy(query, 0, out, 0, pos);
        int origFlags = u16(query, 2);
        int newFlags = (origFlags & 0x0100) | 0x8000 | 0x0080 | 0x0002;
        writeU16(out, 2, newFlags);
        writeU16(out, 6, 0);
        writeU16(out, 8, 0);
        writeU16(out, 10, 0);
        return out;
    }

    private byte[] resolve(byte[] query) {
        List<InetAddress> ups = upstreams;
        if (ups.isEmpty()) return null;
        int start = roundRobin.getAndIncrement();
        int timeout = 2000;
        for (int attempt = 0; attempt < ups.size(); attempt++) {
            int idx = ((start + attempt) % ups.size() + ups.size()) % ups.size();
            InetAddress upstream = ups.get(idx);
            byte[] answer = queryUpstream(upstream, query, timeout);
            if (answer != null) return answer;
        }
        return null;
    }

    private byte[] queryUpstream(InetAddress upstream, byte[] query, int timeoutMs) {
        DatagramSocket socket = null;
        try {
            socket = new DatagramSocket();
            protect(socket);
            socket.setSoTimeout(timeoutMs);
            socket.send(new DatagramPacket(query, query.length, upstream, 53));
            byte[] recvBuf = new byte[4096];
            DatagramPacket reply = new DatagramPacket(recvBuf, recvBuf.length);
            socket.receive(reply);
            if (reply.getLength() < 12) return null;
            if (recvBuf[0] != query[0] || recvBuf[1] != query[1]) return null;
            if ((recvBuf[2] & 0x80) == 0) return null;
            byte[] result = new byte[reply.getLength()];
            System.arraycopy(recvBuf, 0, result, 0, reply.getLength());
            return result;
        } catch (SocketTimeoutException e) {
            return null;
        } catch (Exception e) {
            return null;
        } finally {
            if (socket != null) {
                try {
                    socket.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private byte[] buildResponse(byte[] clientIp, int clientPort, byte[] dnsServerIp, byte[] dnsResponse) {
        int udpLength = 8 + dnsResponse.length;
        int totalLength = 20 + udpLength;
        byte[] out = new byte[totalLength];

        out[0] = 0x45;
        out[1] = 0;
        writeU16(out, 2, totalLength);
        writeU16(out, 4, ipId.getAndIncrement() & 0xFFFF);
        writeU16(out, 6, 0x4000);
        out[8] = 64;
        out[9] = 17;
        writeU16(out, 10, 0);
        System.arraycopy(dnsServerIp, 0, out, 12, 4);
        System.arraycopy(clientIp, 0, out, 16, 4);
        writeU16(out, 10, checksum(out, 0, 20));

        writeU16(out, 20, 53);
        writeU16(out, 22, clientPort);
        writeU16(out, 24, udpLength);
        writeU16(out, 26, 0);
        System.arraycopy(dnsResponse, 0, out, 28, dnsResponse.length);
        return out;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel channel = new NotificationChannel(
            CHANNEL_ID,
            "AquaBypass",
            NotificationManager.IMPORTANCE_LOW
        );
        channel.setDescription("Статус активного DNS");
        channel.setShowBadge(false);
        nm.createNotificationChannel(channel);
    }

    private int immutableFlag() {
        return Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
    }

    private Notification buildConnectingNotification(String name, String primary) {
        PendingIntent openIntent = PendingIntent.getActivity(
            this,
            0,
            new Intent(this, MainActivity.class),
            PendingIntent.FLAG_UPDATE_CURRENT | immutableFlag()
        );
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, CHANNEL_ID)
            : new Notification.Builder(this);
        return builder
            .setSmallIcon(R.drawable.ic_stat_dns)
            .setContentTitle("AquaBypass: подключение…")
            .setContentText(name + " · " + primary)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build();
    }

    private Notification buildNotification(String name, String primary, String secondary) {
        PendingIntent openIntent = PendingIntent.getActivity(
            this,
            0,
            new Intent(this, MainActivity.class),
            PendingIntent.FLAG_UPDATE_CURRENT | immutableFlag()
        );
        PendingIntent stopIntent = PendingIntent.getService(
            this,
            1,
            new Intent(this, AquaVpnService.class).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT | immutableFlag()
        );
        String text = secondary != null ? primary + " · " + secondary : primary;
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, CHANNEL_ID)
            : new Notification.Builder(this);
        Notification.Action action;
        if (Build.VERSION.SDK_INT >= 23) {
            action = new Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_stat_dns),
                "Отключить",
                stopIntent
            ).build();
        } else {
            action = new Notification.Action.Builder(
                R.drawable.ic_stat_dns,
                "Отключить",
                stopIntent
            ).build();
        }
        return builder
            .setSmallIcon(R.drawable.ic_stat_dns)
            .setContentTitle("AquaBypass: " + name)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(action)
            .build();
    }

    private static int u16(byte[] buf, int off) {
        return ((buf[off] & 0xFF) << 8) | (buf[off + 1] & 0xFF);
    }

    private static void writeU16(byte[] buf, int off, int value) {
        buf[off] = (byte) ((value >> 8) & 0xFF);
        buf[off + 1] = (byte) (value & 0xFF);
    }

    private static int checksum(byte[] buf, int offset, int len) {
        int sum = 0;
        int i = offset;
        int end = offset + len;
        while (i + 1 < end) {
            sum += ((buf[i] & 0xFF) << 8) | (buf[i + 1] & 0xFF);
            i += 2;
        }
        if (i < end) sum += (buf[i] & 0xFF) << 8;
        while ((sum >> 16) != 0) sum = (sum & 0xFFFF) + (sum >> 16);
        return ~sum & 0xFFFF;
    }

    private static boolean matchesIp(byte[] packet, int offset, byte[] ip) {
        for (int i = 0; i < 4; i++) {
            if (packet[offset + i] != ip[i]) return false;
        }
        return true;
    }

    private static int ipToInt(String ip) {
        String[] parts = ip.split("\\.");
        int value = 0;
        for (String p : parts) value = (value << 8) | Integer.parseInt(p);
        return value;
    }

    private static byte[] intToIpBytes(int value) {
        return new byte[]{
            (byte) ((value >> 24) & 0xFF),
            (byte) ((value >> 16) & 0xFF),
            (byte) ((value >> 8) & 0xFF),
            (byte) (value & 0xFF)
        };
    }
}
