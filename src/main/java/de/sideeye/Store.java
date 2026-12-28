package de.sideeye;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;

/** What happened on which server. Lives only in config/side-eye on this computer. All access holds the lock on Store.class. */
final class Store {
    private Store() {}

    enum Level { INFO, NOTICE, ALERT }

    static final class Entry {
        long time;
        int count = 1;
        String kind = "", title = "";
        Level level = Level.INFO;
        List<String> details = new ArrayList<>();
    }

    /** What other mods kept from the server, each part from the last visit where it tried that. */
    static final class Shield {
        long time, modsTime;                          // modsTime 0 = mods never checked
        int keys;
        boolean ownFolder;
        TreeSet<String> hidden = new TreeSet<>(), seen = new TreeSet<>(), stopped = new TreeSet<>();
        boolean empty() { return hidden.isEmpty() && stopped.isEmpty() && !ownFolder; }
    }

    static final class Server {
        Shield shield;
        String name = "", brand = "", language = "";
        long first, last;
        TreeSet<String> channelMods = new TreeSet<>(), askedYes = new TreeSet<>(), askedNo = new TreeSet<>(), packHosts = new TreeSet<>();
        List<Entry> entries = new ArrayList<>();      // newest first
    }

    private static final class Data { int version; boolean popups = true; LinkedHashMap<String, Server> servers = new LinkedHashMap<>(); }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int MAX_ENTRIES = 200, MAX_SERVERS = 100, MAX_NAMES = 300;
    private static final int VERSION = 2;
    private static Data data = new Data();
    private static boolean dirty;
    private static long savedAt;

    private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("side-eye").resolve("servers.json"); }

    static synchronized void load() {
        if (!Files.exists(file())) return;
        try {
            Data d = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), Data.class);
            if (d == null || d.servers == null) return;
            d.servers.values().removeIf(s -> s == null || s.entries == null || s.channelMods == null || s.askedYes == null || s.askedNo == null || s.packHosts == null);
            for (Server s : d.servers.values()) s.entries.removeIf(e -> e == null || e.title == null || e.details == null || e.level == null || e.kind == null);
            for (Server s : d.servers.values()) if (s.shield != null && (s.shield.hidden == null || s.shield.seen == null || s.shield.stopped == null)) s.shield = null;
            d.servers.forEach((k, s) -> { if (s.name == null || s.name.isBlank() || s.name.equals("Minecraft Server")) s.name = k; });
            if (d.version < 2) {                                               // 0.1.0 mixed up the answers when many signs came at once
                Files.copy(file(), file().resolveSibling("servers.v1.json"), StandardCopyOption.REPLACE_EXISTING);
                for (Server s : d.servers.values()) { s.entries.removeIf(e -> e.kind.equals("probe") || e.kind.equals("text") || e.kind.equals("pack") || e.details.contains("http://127.0.0.1:0")); s.askedYes.clear(); s.askedNo.clear(); }
                dirty = true;
            }
            for (Server s : d.servers.values()) for (Entry e : s.entries)      // called "name tag" before 0.1.7
                if (e.title.contains("an invisible name tag")) { e.title = e.title.replace("an invisible name tag", "a resource pack fingerprint"); dirty = true; }
            data = d;
        } catch (Exception e) {
            SideEye.LOG.warn("[Side Eye] could not read the history, starting a new one", e);
            try { Files.move(file(), file().resolveSibling("servers.broken.json"), StandardCopyOption.REPLACE_EXISTING); } catch (Exception ignored) {}
        }
    }

    static synchronized void save(boolean now) {
        if (!dirty || !now && System.currentTimeMillis() - savedAt < 10_000) return;
        dirty = false;
        savedAt = System.currentTimeMillis();
        try {
            data.version = VERSION;
            Files.createDirectories(file().getParent());
            Path tmp = file().resolveSibling("servers.json.tmp");
            Files.writeString(tmp, GSON.toJson(data), StandardCharsets.UTF_8);
            Files.move(tmp, file(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) { SideEye.LOG.warn("[Side Eye] could not save the history", e); }
    }

    static synchronized void touch() { dirty = true; }

    static synchronized boolean popups() { return data.popups; }
    static synchronized void popups(boolean on) { data.popups = on; dirty = true; }

    static synchronized Server open(String key, String name) {
        Server s = data.servers.remove(key);
        if (s == null) { s = new Server(); s.first = System.currentTimeMillis(); }
        s.name = name;
        s.last = System.currentTimeMillis();
        data.servers.put(key, s);                                              // last played goes to the end
        while (data.servers.size() > MAX_SERVERS) data.servers.remove(data.servers.keySet().iterator().next());
        dirty = true;
        return s;
    }

    /** Keys of all servers, last played first. */
    static synchronized List<String> keys() { return new ArrayList<>(data.servers.keySet()).reversed(); }
    static synchronized Server get(String key) { return data.servers.get(key); }
    static synchronized void forget(String key) { data.servers.remove(key); dirty = true; }

    static synchronized void name(TreeSet<String> set, String name) { if (set.size() < MAX_NAMES && set.add(name)) dirty = true; }

    /** Same thing again only counts up. */
    static synchronized Entry add(Server s, String kind, Level level, String title, List<String> details) {
        Entry e = null;
        for (Entry o : s.entries) if (o.kind.equals(kind) && o.title.equals(title) && o.details.equals(details)) { e = o; break; }
        if (e != null) { s.entries.remove(e); e.count++; }
        else {
            e = new Entry();
            e.kind = kind; e.title = title; e.level = level; e.details = new ArrayList<>(details);
        }
        e.time = System.currentTimeMillis();
        s.entries.addFirst(e);
        while (s.entries.size() > MAX_ENTRIES) s.entries.removeLast();
        dirty = true;
        return e;
    }
}
