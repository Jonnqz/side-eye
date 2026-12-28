package de.sideeye;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;

/** What the mod ExploitPreventer does, from its settings. It has no list of its own, so Side Eye shows what it stopped. */
final class Preventer {
    private Preventer() {}

    private static boolean on(String setting) {
        if (!FabricLoader.getInstance().isModLoaded("exploitpreventer")) return false;
        Path f = FabricLoader.getInstance().getConfigDir().resolve("ExploitPreventer.json");
        try {
            if (!Files.exists(f)) return true;
            JsonElement e = JsonParser.parseString(Files.readString(f)).getAsJsonObject().get(setting);
            return e == null || e.getAsBoolean();                              // on unless switched off
        } catch (Exception e) { return true; }
    }

    /** Every account keeps its packs in a folder of its own. */
    static boolean ownFolder() { return on("fingerprinting"); }

    /** Stops downloads from this computer and the home network, unless the server is there too. */
    static boolean stops(Watch.Session s, String host) {
        if (s.connection.getRemoteAddress() instanceof InetSocketAddress a && a.getAddress() != null && near(a.getAddress())) return false;
        boolean near = host.equalsIgnoreCase("localhost");
        try { near |= near(InetAddress.ofLiteral(host)); } catch (IllegalArgumentException ignored) {}   // a name, never ask a DNS server
        return near && on("local_http_request");
    }

    private static boolean near(InetAddress a) { return a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress(); }
}
