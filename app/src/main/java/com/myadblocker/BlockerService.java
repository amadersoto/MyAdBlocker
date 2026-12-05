package com.myadblocker;

import android.app.*;
import android.content.Intent;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;

import java.io.*;
import java.net.*;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** A local VPN that receives only DNS traffic; all other traffic goes the normal way. */
public class BlockerService extends VpnService {
    static final String STOP = "com.myadblocker.STOP";
    private static final String ADDRESS = "10.111.222.1", DNS = "10.111.222.2";
    private static final String[] UPSTREAMS = {"1.1.1.1", "8.8.8.8"};

    static volatile boolean running;
    static final AtomicInteger blocked = new AtomicInteger();
    static final ConcurrentLinkedDeque<String> log = new ConcurrentLinkedDeque<>();

    private ParcelFileDescriptor tun;
    private Thread reader;
    private ExecutorService pool;
    private volatile boolean active;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Core.loadSettings(getFilesDir());
        if (intent != null && STOP.equals(intent.getAction())) {
            if (Core.settings().hasPassword() && !intent.getBooleanExtra("unlocked", false))
                return START_STICKY; // an old notification button cannot bypass the password
            shutdown();
            stopSelf();
            return START_NOT_STICKY;
        }
        startForeground(1, notification());
        if (!active) {
            try {
                begin();
            } catch (Exception e) {
                add("Error: " + e.getMessage());
                shutdown();
                stopSelf();
                return START_NOT_STICKY;
            }
        }
        return START_STICKY;
    }

    private void begin() throws Exception {
        Builder builder = new Builder()
                .setSession("MyAdBlocker")
                .addAddress(ADDRESS, 32)
                .addDnsServer(DNS)
                .addRoute(DNS, 32)
                .setMtu(32767)
                .allowFamily(OsConstants.AF_INET6)
                .addDisallowedApplication(getPackageName());
        if (Build.VERSION.SDK_INT >= 29) builder.setMetered(false);
        tun = builder.establish();
        if (tun == null) throw new IllegalStateException("VPN permission missing");
        pool = new ThreadPoolExecutor(16, 16, 0, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(256), new ThreadPoolExecutor.DiscardOldestPolicy());
        active = true;
        running = true;
        FileDescriptor fd = tun.getFileDescriptor();
        reader = new Thread(() -> readLoop(fd));
        reader.start();
    }

    private void readLoop(FileDescriptor fd) {
        File dir = getFilesDir();
        Core.load(dir);
        FileInputStream in = new FileInputStream(fd);
        FileOutputStream out = new FileOutputStream(fd);
        StructPollfd poll = new StructPollfd();
        poll.fd = fd;
        poll.events = (short) OsConstants.POLLIN;
        byte[] buffer = new byte[32767];
        try {
            while (active) {
                if (Os.poll(new StructPollfd[]{poll}, 500) <= 0) continue;
                int n = in.read(buffer);
                if (n <= 0) continue;
                byte[] packet = Arrays.copyOf(buffer, n);
                pool.execute(() -> handle(packet, out));
            }
        } catch (Exception e) {
            if (active) add("Error: " + e.getMessage());
        }
    }

    private void handle(byte[] packet, FileOutputStream out) {
        try {
            byte[] query = Core.dnsPayload(packet, packet.length);
            if (query == null) return;
            Core.Question q = Core.question(query);
            boolean block = Core.isBlocked(q.name);
            byte[] answer = block ? Core.blockedReply(query, q) : forward(query);
            if (block) blocked.incrementAndGet();
            add((block ? "BLOCK " : "ok    ") + q.name);
            if (answer == null) return;
            byte[] reply = Core.replyPacket(packet, answer);
            synchronized (this) {
                if (active) out.write(reply);
            }
        } catch (Exception ignored) {
            // malformed packet or network change: the app that asked will retry
        }
    }

    private byte[] forward(byte[] query) {
        for (String server : UPSTREAMS) {
            try (DatagramSocket socket = new DatagramSocket()) {
                protect(socket);
                socket.setSoTimeout(2500);
                socket.connect(InetAddress.getByName(server), 53);
                socket.send(new DatagramPacket(query, query.length));
                DatagramPacket reply = new DatagramPacket(new byte[16384], 16384);
                socket.receive(reply);
                return Arrays.copyOf(reply.getData(), reply.getLength());
            } catch (IOException ignored) {
            }
        }
        return null;
    }

    private static void add(String line) {
        log.addFirst(line);
        while (log.size() > 100) log.pollLast();
    }

    private void shutdown() {
        synchronized (this) {
            active = false;
        }
        running = false;
        try {
            if (reader != null) reader.join(1500);
            if (pool != null) pool.shutdownNow();
            if (tun != null) tun.close();
        } catch (Exception ignored) {
        }
        reader = null;
        tun = null;
        stopForeground(true);
    }

    private Notification notification() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel("status", "Protection", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, "status");
        } else {
            b = new Notification.Builder(this);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, BlockerService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        if (!Core.settings().hasPassword())
            b.addAction(new Notification.Action.Builder(null, "Turn OFF", stop).build());
        return b.setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentTitle("MyAdBlocker ON")
                .setContentIntent(open)
                .build();
    }

    @Override
    public void onRevoke() {
        shutdown();
        stopSelf();
    }

    @Override
    public void onDestroy() {
        shutdown();
        super.onDestroy();
    }
}
