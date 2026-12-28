package de.sideeye;

import net.fabricmc.fabric.impl.networking.CommonRegisterPayload;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.locale.Language;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.resources.Identifier;

import java.util.*;

/** The server we are on right now, and everything the game sends to it. Runs on the network and the game thread. */
public final class Watch {
    private Watch() {}

    static final class Session {
        final Connection connection;
        final String key, host;
        final Store.Server server;
        private final Set<String> shielded = new HashSet<>();
        final Set<Store.Entry> told = Collections.newSetFromMap(new IdentityHashMap<>());
        Session(Connection c, String key, Store.Server s) { connection = c; this.key = key; server = s; host = hostOf(key); }

        /** A part starts empty when the server tries it again on a new visit, until then the old one stays. Hold the lock on Store.class. */
        Store.Shield shield(String part) {
            if (server.shield == null) server.shield = new Store.Shield();
            if (shielded.add(part)) switch (part) {
                case "mods" -> { server.shield.hidden.clear(); server.shield.seen.clear(); server.shield.keys = 0; }
                case "stopped" -> server.shield.stopped.clear();
                default -> {}
            }
            server.shield.time = System.currentTimeMillis();
            Store.touch();
            return server.shield;
        }
    }

    static volatile Session session;

    static String hostOf(String address) {
        String a = address;
        if (a.startsWith("[")) { int end = a.indexOf(']'); return end > 0 ? a.substring(1, end) : a; }
        int colon = a.indexOf(':');
        return colon >= 0 && colon == a.lastIndexOf(':') ? a.substring(0, colon) : a;
    }

    /** Called for the configuration phase and again when the world loads, both on the same connection. */
    public static void connected(Connection c, ServerData data) {
        Session s = session;
        if (s != null && s.connection == c) return;
        finish();
        if (data == null || data.ip == null || c.isMemoryConnection()) { session = null; return; }
        String key = data.ip.strip().toLowerCase(Locale.ROOT);
        Packs.reset();
        Probes.reset();
        Toasts.reset();
        session = new Session(c, key, Store.open(key, named(data.name) ? data.name : data.ip.strip()));
    }

    /** Without a name of your own, Minecraft calls every server "Minecraft Server". The address says more. */
    private static boolean named(String name) {
        return name != null && !name.isBlank() && !name.equals("Minecraft Server") && !name.equals(Language.getInstance().getOrDefault("selectServer.defaultName"));
    }

    /** Writes down what was still being collected. */
    static void finish() { Probes.tick(true); Packs.tick(true); }

    static void report(String kind, Store.Level level, String title, List<String> details) {
        Session s = session;
        if (s == null) return;
        Store.Entry e = Store.add(s.server, kind, level, title, details);
        SideEye.LOG.info("[Side Eye] {}: {} {}", s.key, title, details);
        if (level != Store.Level.INFO && s.told.add(e)) Popups.show(e);
    }

    public static void sent(Connection c, Packet<?> packet) {
        Session s = session;
        if (s == null || s.connection != c) return;
        try {
            switch (packet) {
                case ServerboundCustomPayloadPacket p -> payload(s, p.payload());
                case ServerboundClientInformationPacket p -> { synchronized (Store.class) { s.server.language = p.information().language(); Store.touch(); } }
                case ServerboundSignUpdatePacket p -> Probes.signSent(p.lines());
                case ServerboundRenameItemPacket p -> Probes.nameSent(p.getName());
                case ServerboundResourcePackPacket p -> Packs.answered(p.id(), p.action());
                default -> {}
            }
        } catch (RuntimeException e) { SideEye.LOG.warn("[Side Eye] could not read a packet", e); }   // never disturb the connection
    }

    private static void payload(Session s, CustomPacketPayload p) {
        if (p instanceof BrandPayload b) { synchronized (Store.class) { s.server.brand = b.brand(); Store.touch(); } return; }
        Collection<Identifier> channels = List.of(p.type().id());
        try { channels = channels(p, channels); } catch (LinkageError ignored) {}       // other Fabric API version
        for (Identifier id : channels) if (!id.getNamespace().equals("minecraft")) Store.name(s.server.channelMods, Mods.channel(id.getNamespace()));
    }

    private static Collection<Identifier> channels(CustomPacketPayload p, Collection<Identifier> other) {
        if (p instanceof RegistrationPayload r) return r.channels();
        if (p instanceof CommonRegisterPayload r) return r.channels();
        return other;
    }
}
