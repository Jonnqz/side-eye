package de.sideeye;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket.Action;

import java.net.InetAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Resource packs the server sends: how many, from where, and whether the game already had them. */
public final class Packs {
    private Packs() {}

    private static final int MANY = 4;
    private static final long BURST = 15_000;

    private static final class Pack { UUID id; String url, host, hash; boolean test, local; long time; boolean cached, got; Action answer;
        /** The pack was on this computer or could be downloaded. */
        boolean arrived() { return got; }
        boolean failed() { return answer == Action.FAILED_DOWNLOAD || answer == Action.INVALID_URL; } }

    private static final List<Pack> packs = new ArrayList<>();
    private static long changed;

    static synchronized void reset() { packs.clear(); }

    public static synchronized void pushed(ClientboundResourcePackPushPacket p) {
        Watch.Session s = Watch.session;
        if (s == null) return;
        Pack k = new Pack();
        k.id = p.id(); k.time = System.currentTimeMillis();
        k.url = p.url();
        k.host = host(p.url());
        k.hash = p.hash();
        k.cached = cached(p.id(), p.hash());
        k.test = nowhere(p.url());                                             // works only if the pack is already here
        if (packs.size() < 5000) packs.add(k);
        changed = k.time;
        if (k.host == null) { Watch.report("pack", Store.Level.NOTICE, "Sent a resource pack with a broken address", List.of(p.url())); return; }
        if (k.test) return;
        if (!k.host.equalsIgnoreCase(s.host) && local(k.host)) {
            k.local = true;                                                    // reported with the answer
            return;
        }
        Store.name(s.server.packHosts, k.host);
    }

    static synchronized void answered(UUID id, Action a) {
        boolean got = a == Action.DOWNLOADED || a == Action.SUCCESSFULLY_LOADED || a == Action.FAILED_RELOAD;
        for (Pack k : packs) if (k.id.equals(id) && (k.answer == null || !k.answer.isTerminal())) {
            k.answer = a;
            // if one pack of a run fails, the game answers "discarded" for all the others that worked, so the file tells
            k.got |= got || a == Action.DISCARDED && cached(k.id, k.hash);
        }   // the same id can come again later
        changed = System.currentTimeMillis();
    }

    /** Every tick: a run of packs is reported when nothing happened for two seconds. */
    static synchronized void tick(boolean end) {
        long now = System.currentTimeMillis();
        if (packs.isEmpty() || !end && now - changed < 2000) return;
        List<Pack> run = new ArrayList<>();
        for (Pack k : packs) if (run.isEmpty() || k.time - run.getLast().time < BURST) run.add(k); else { if (run.size() >= MANY) break; run.clear(); run.add(k); }
        boolean waiting = run.stream().anyMatch(k -> k.answer == null || !k.answer.isTerminal());
        if (!end && waiting && now - changed < 20_000) return;
        List<Pack> tests = run.stream().filter(k -> k.test).toList();
        if (tests.size() >= MANY) tag(run, tests);
        else if (run.size() >= MANY) {
            int cached = 0, failed = 0;
            for (Pack k : run) { if (k.cached) cached++; if (k.failed()) failed++; }
            List<String> d = new ArrayList<>();
            d.add("§f" + cached + "§r of " + run.size() + " were already on your computer from before");
            if (failed > 0) d.add("§f" + failed + "§r could not be downloaded, maybe on purpose");
            d.add(cached > 0 ? "The server can see which ones you did not download again, and recognise you" : "Packs that stay on your computer can be used to recognise you next time");
            Watch.report("packs", Store.Level.ALERT, "Sent " + run.size() + " resource packs in a row", d);
        }
        local(false);
        local(true);
        int real = 0;
        List<Pack> failed = new ArrayList<>(), fine = new ArrayList<>();
        for (Pack k : packs) { if (!k.test && !k.local) real++; (k.failed() ? failed : fine).add(k); }
        List<String> from = addresses(fine, "");
        from.addAll(addresses(failed, "§cfailed"));
        if (!failed.isEmpty() && Toasts.hidden())
            Watch.report("hidden", Store.Level.NOTICE, "Hidden message: " + failed.size() + (failed.size() == 1 ? " download" : " downloads") + " failed", addresses(failed, ""));
        Watch.report("pack", Store.Level.INFO, "Sent " + (real == 1 ? "a resource pack" : real + " resource packs"), from);
        packs.clear();
    }

    /**
     * Another known trick: some clients run a small web server on this computer. The server asks for one of its files as a "pack"
     * with the right checksum, so the download only works if that client is running.
     */
    private static void local(boolean home) {
        List<String> d = new ArrayList<>();
        int found = 0, stopped = 0;
        Watch.Session s = Watch.session;
        if (s == null) return;
        for (Pack k : packs) {
            if (!k.local || home == own(k.host)) continue;
            boolean there = k.arrived();
            if (there) found++;
            boolean stop = k.failed() && Preventer.stops(s, k.host);
            if (stop) { stopped++; synchronized (Store.class) { Store.name(s.shield("stopped").stopped, k.url); } }
            String line = k.url + (there ? " §cfound" : stop ? " §ablocked by ExploitPreventer" : k.failed() ? " §anot found" : " §7no clear answer");
            if (d.size() < 60 && !d.contains(line)) d.add(line);
        }
        if (d.isEmpty()) return;
        Watch.report(home ? "local" : "program", Store.Level.ALERT, (home ? "Looked for a device in your home network" : "Looked for a program on your computer") + (found > 0 ? " and found it" : stopped > 0 ? ", but it was blocked" : ", found nothing"), d);
    }

    /** This computer itself, not another device. */
    private static boolean own(String host) {
        if (host.equalsIgnoreCase("localhost") || host.toLowerCase(Locale.ROOT).endsWith(".localhost")) return true;
        try { InetAddress a = InetAddress.ofLiteral(host); return a.isLoopbackAddress() || a.isAnyLocalAddress(); } catch (IllegalArgumentException e) { return false; }
    }

    /** Every address once, with how often it came. */
    private static List<String> addresses(List<Pack> l, String note) {
        Map<String, Integer> urls = new LinkedHashMap<>();
        for (Pack k : l) urls.merge(k.url, 1, Integer::sum);
        List<String> out = new ArrayList<>();
        urls.forEach((u, n) -> { if (out.size() < 60) out.add(u + (n > 1 ? " (" + n + "x)" : "") + (note.isEmpty() ? "" : " " + note)); });
        return out;
    }

    /**
     * Known trick: first the server asks for packs at an address that never works. Only packs that are already on this computer
     * succeed, so the answers are a row of yes and no, like a number. A new player then gets some of the same packs for real.
     */
    private static void tag(List<Pack> run, List<Pack> tests) {
        long had = tests.stream().filter(Pack::arrived).count();
        long given = run.stream().filter(k -> !k.test && tests.stream().anyMatch(t -> t.id.equals(k.id) && t.hash.equalsIgnoreCase(k.hash))).count();
        Watch.Session s = Watch.session;
        if (s != null && perAccount()) synchronized (Store.class) { s.shield("folder").ownFolder = true; }
        List<String> d = new ArrayList<>();
        d.add("Tested §f" + tests.size() + "§r packs that cannot be downloaded, to see which ones you already have. You had §f" + had);
        if (given > 0) d.add("Then saved §f" + given + "§r of the same packs on your computer");
        if (given > 0 || had > 0) d.add("The pattern works like a number and stays in the folder \"downloads\", " + (perAccount() ? "but only for this account, thanks to ExploitPreventer" : "also for other accounts"));
        Watch.report("tag", Store.Level.ALERT, had > 0 ? "Can recognise you by a resource pack fingerprint" : given > 0 ? "Gave you a resource pack fingerprint" : "Looked for a resource pack fingerprint", d);
    }

    /** Port 0 of this computer: nothing can ever answer there. */
    private static boolean nowhere(String url) {
        try { URI u = URI.create(url); return u.getPort() == 0 && u.getHost() != null; } catch (IllegalArgumentException e) { return false; }
    }

    /** ExploitPreventer keeps the packs of every account in a folder of their own. */
    private static boolean perAccount() { return Preventer.ownFolder(); }

    private static boolean cached(UUID id, String hash) {
        if (!hash.matches("[0-9a-fA-F]{40}")) return false;
        Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("downloads");
        if (perAccount()) dir = dir.resolve(Minecraft.getInstance().getGameProfile().id().toString());
        return Files.exists(dir.resolve(id.toString()).resolve(hash.toLowerCase(Locale.ROOT)));
    }

    static String host(String url) {
        try { String h = URI.create(url).getHost(); return h == null ? null : h.startsWith("[") ? h.substring(1, h.length() - 1) : h; }
        catch (IllegalArgumentException e) { return null; }
    }

    /** Only looks at the text, never asks a DNS server. */
    static boolean local(String host) {
        String h = host.toLowerCase(Locale.ROOT);
        if (h.equals("localhost") || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".internal") || h.endsWith(".home.arpa") || h.equals("fritz.box")) return true;
        InetAddress a;
        try { a = InetAddress.ofLiteral(h); } catch (IllegalArgumentException e) { return false; }
        byte[] b = a.getAddress();
        return a.isLoopbackAddress() || a.isAnyLocalAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()
                || b.length == 4 && (b[0] & 255) == 100 && (b[1] & 0xC0) == 64          // provider network 100.64.0.0/10
                || b.length == 16 && (b[0] & 0xFE) == 0xFC;                             // fc00::/7
    }
}
