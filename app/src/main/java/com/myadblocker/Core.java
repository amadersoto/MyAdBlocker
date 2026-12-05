package com.myadblocker;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Filter rules and DNS/IP packet handling. No Android classes here. */
public final class Core {
    private static final String[] DEFAULTS = {"doubleclick.net", "googlesyndication.com",
            "googleadservices.com", "google-analytics.com", "adservice.google.com", "adnxs.com",
            "taboola.com", "outbrain.com", "popads.net", "popcash.net", "propellerads.com",
            "scorecardresearch.com", "criteo.com", "adsterra.com"};

    private static final class Rules {
        final Set<String> blocked = new HashSet<>(), allowed = new HashSet<>();
        final Set<String> myBlock = new HashSet<>(), myAllow = new HashSet<>();
    }

    private static volatile Rules rules = new Rules();

    public static final String[] SOCIAL_NAMES = {"YouTube", "Facebook", "Instagram", "TikTok", "X (Twitter)"};
    private static final String[][] SOCIAL = {
            {"youtube.com", "youtu.be", "youtube-nocookie.com", "googlevideo.com", "ytimg.com", "youtubei.googleapis.com"},
            {"facebook.com", "fb.com", "fbcdn.net", "facebook.net", "messenger.com"},
            {"instagram.com", "cdninstagram.com"},
            {"tiktok.com", "tiktokv.com", "tiktokcdn.com", "byteoversea.com", "ibyteimg.com"},
            {"x.com", "twitter.com", "twimg.com"}};

    public static final class Settings {
        public final boolean[] social = new boolean[SOCIAL.length];
        String password = "";
        final Set<String> domains = new HashSet<>();

        public boolean hasPassword() { return !password.isEmpty(); }

        public boolean check(String entered) {
            if (!hasPassword()) return true;
            return hash(entered, password.split(":")[0]).equals(password);
        }
    }

    private static volatile Settings settings = new Settings();

    public static Settings settings() { return settings; }

    public static synchronized void loadSettings(File dir) {
        Properties p = new Properties();
        try (InputStream in = new FileInputStream(new File(dir, "settings.properties"))) {
            p.load(in);
        } catch (IOException ignored) {
        }
        Settings s = new Settings();
        for (int i = 0; i < SOCIAL.length; i++) {
            s.social[i] = Boolean.parseBoolean(p.getProperty("social" + i));
            if (s.social[i]) Collections.addAll(s.domains, SOCIAL[i]);
        }
        s.password = p.getProperty("password", "");
        settings = s;
    }

    /** newPassword: null keeps the old one, empty removes it. */
    public static synchronized void saveSettings(File dir, boolean[] social, String newPassword)
            throws IOException {
        Properties p = new Properties();
        for (int i = 0; i < SOCIAL.length; i++) p.setProperty("social" + i, String.valueOf(social[i]));
        String password = settings.password;
        if (newPassword != null)
            password = newPassword.isEmpty() ? "" : hash(newPassword, UUID.randomUUID().toString());
        p.setProperty("password", password);
        try (OutputStream out = new FileOutputStream(new File(dir, "settings.properties"))) {
            p.store(out, null);
        }
        loadSettings(dir);
    }

    private static String hash(String password, String salt) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] value = (salt + password).getBytes(StandardCharsets.UTF_8);
            for (int i = 0; i < 20000; i++) value = md.digest(value);
            return salt + ":" + new java.math.BigInteger(1, value).toString(16);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static synchronized void load(File dir) {
        loadSettings(dir);
        Rules r = new Rules();
        Collections.addAll(r.blocked, DEFAULTS);
        read(new File(dir, "blocklist.txt"), r.blocked, r.allowed);
        read(new File(dir, "my_block.txt"), r.myBlock, null);
        read(new File(dir, "my_allow.txt"), r.myAllow, null);
        rules = r;
    }

    public static int size() { return rules.blocked.size(); }

    private static void read(File file, Set<String> blocked, Set<String> allowed) {
        if (!file.exists()) return;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) parseLine(line, blocked, allowed);
        } catch (IOException ignored) {
        }
    }

    static void parseLine(String line, Set<String> blocked, Set<String> allowed) {
        line = line.trim().toLowerCase(Locale.ROOT);
        if (line.isEmpty() || "!#[".indexOf(line.charAt(0)) >= 0) return;
        Set<String> target = blocked;
        if (line.startsWith("@@")) {
            line = line.substring(2);
            target = allowed;
        }
        String domain;
        if (line.startsWith("||")) {
            int end = line.indexOf('^');
            if (end < 0) return;
            String rest = line.substring(end + 1);
            if (!(rest.isEmpty() || rest.equals("|") || rest.equals("$important"))) return;
            domain = line.substring(2, end);
        } else {
            int hash = line.indexOf('#');
            String[] parts = (hash < 0 ? line : line.substring(0, hash)).trim().split("\\s+");
            if (parts.length >= 2 && (parts[0].equals("0.0.0.0") || parts[0].equals("127.0.0.1"))) domain = parts[1];
            else if (parts.length == 1) domain = parts[0];
            else return;
        }
        if (target != null && valid(domain)) target.add(domain);
    }

    static boolean valid(String d) {
        return d.length() <= 253 && d.matches("[a-z0-9._-]+") && d.contains(".")
                && !d.matches("[0-9.]+") && !d.endsWith(".");
    }

    public static boolean isBlocked(String name) {
        Rules r = rules;
        List<String> suffixes = new ArrayList<>();
        for (String s = name.toLowerCase(Locale.ROOT); s.indexOf('.') >= 0; s = s.substring(s.indexOf('.') + 1))
            suffixes.add(s);
        for (String s : suffixes) {
            if (r.myAllow.contains(s)) return false;
            if (r.myBlock.contains(s)) return true;
        }
        for (String s : suffixes) if (settings.domains.contains(s)) return true;
        for (String s : suffixes) if (r.allowed.contains(s)) return false;
        for (String s : suffixes) if (r.blocked.contains(s)) return true;
        return false;
    }

    public static synchronized boolean addRule(File dir, String domain, boolean allow) throws IOException {
        domain = domain.trim().toLowerCase(Locale.ROOT);
        if (!valid(domain)) return false;
        edit(new File(dir, allow ? "my_allow.txt" : "my_block.txt"), domain, true);
        edit(new File(dir, allow ? "my_block.txt" : "my_allow.txt"), domain, false);
        load(dir);
        return true;
    }

    private static void edit(File file, String domain, boolean add) throws IOException {
        Set<String> set = new TreeSet<>();
        read(file, set, null);
        if (add) set.add(domain); else set.remove(domain);
        try (Writer out = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            for (String s : set) out.write(s + "\n");
        }
    }

    // ------------------------------------------------------------ DNS

    public static final class Question {
        public final String name;
        final int type, end;
        Question(String name, int type, int end) { this.name = name; this.type = type; this.end = end; }
    }

    public static Question question(byte[] q) {
        if (q.length < 12 || u16(q, 4) != 1) throw new IllegalArgumentException("unsupported query");
        StringBuilder name = new StringBuilder();
        int pos = 12;
        while (q[pos] != 0) {
            int n = q[pos] & 255;
            if (n > 63) throw new IllegalArgumentException("bad label");
            if (name.length() > 0) name.append('.');
            name.append(new String(q, pos + 1, n, StandardCharsets.US_ASCII));
            pos += n + 1;
        }
        int type = u16(q, pos + 1);
        if (pos + 5 > q.length) throw new IllegalArgumentException("short query");
        return new Question(name.toString(), type, pos + 5);
    }

    /** Answer 0.0.0.0 or :: for address queries, an empty answer for anything else. */
    public static byte[] blockedReply(byte[] query, Question q) {
        int size = q.type == 1 ? 4 : q.type == 28 ? 16 : 0;
        byte[] r = Arrays.copyOf(query, q.end + (size > 0 ? 12 + size : 0));
        put16(r, 2, 0x8080 | (u16(query, 2) & 0x0100));
        put16(r, 6, size > 0 ? 1 : 0);
        put16(r, 8, 0);
        put16(r, 10, 0);
        if (size > 0) {
            Arrays.fill(r, q.end, r.length, (byte) 0);
            put16(r, q.end, 0xC00C);
            put16(r, q.end + 2, q.type);
            put16(r, q.end + 4, 1);
            put16(r, q.end + 8, 60);
            put16(r, q.end + 10, size);
        }
        return r;
    }

    // ------------------------------------------------------------ IPv4 + UDP

    /** DNS payload of an IPv4/UDP packet to port 53, or null for anything else. */
    public static byte[] dnsPayload(byte[] p, int length) {
        if (length < 28 || (p[0] >> 4 & 15) != 4 || p[9] != 17) return null;
        int ihl = (p[0] & 15) * 4;
        if (ihl < 20 || length < ihl + 8 || u16(p, ihl + 2) != 53 || (u16(p, 6) & 0x3FFF) != 0) return null;
        int udp = u16(p, ihl + 4);
        if (udp < 8 || ihl + udp > length) return null;
        return Arrays.copyOfRange(p, ihl + 8, ihl + udp);
    }

    /** Builds the reply packet, swapping addresses and ports of the request. */
    public static byte[] replyPacket(byte[] request, byte[] dns) {
        int ihl = (request[0] & 15) * 4;
        byte[] r = new byte[28 + dns.length];
        r[0] = 0x45;
        put16(r, 2, r.length);
        r[8] = 64;
        r[9] = 17;
        System.arraycopy(request, 16, r, 12, 4);
        System.arraycopy(request, 12, r, 16, 4);
        put16(r, 10, checksum(r, 20));
        System.arraycopy(request, ihl + 2, r, 20, 2);
        System.arraycopy(request, ihl, r, 22, 2);
        put16(r, 24, 8 + dns.length); // UDP checksum 0 = none, valid for IPv4
        System.arraycopy(dns, 0, r, 28, dns.length);
        return r;
    }

    static int checksum(byte[] b, int length) {
        int sum = 0;
        for (int i = 0; i < length; i += 2) sum += u16(b, i);
        while (sum >> 16 != 0) sum = (sum & 0xFFFF) + (sum >> 16);
        return ~sum & 0xFFFF;
    }

    static int u16(byte[] b, int i) { return (b[i] & 255) << 8 | (b[i + 1] & 255); }

    static void put16(byte[] b, int i, int v) { b[i] = (byte) (v >> 8); b[i + 1] = (byte) v; }
}
