package de.sideeye;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.InputStream;
import java.util.*;

/** Finds out whether a server's pack makes the messages at the top right invisible, and shows those anyway. */
public final class Toasts {
    private Toasts() {}

    private static final Map<String, String> SPRITES = Map.of("system", "downloads and warnings", "advancement", "advancements", "recipe", "recipes", "tutorial", "tips");
    private static final List<String> TEXTS = List.of("download.pack.title", "download.pack.failed", "resourcePack.load_fail", "multiplayer.texturePrompt.failure.line1");

    private static volatile Set<String> serverKeys = Set.of();                 // texts that come from the server's own pack
    private static volatile boolean systemHidden, textHidden;
    private static String last = "";                                           // the game sets the same message again many times
    private static long lastAt;
    private static List<String> told = List.of();                              // once per visit, packs load several times

    static void reset() { serverKeys = Set.of(); systemHidden = textHidden = false; last = ""; told = List.of(); }

    static boolean hidden() { return systemHidden || textHidden; }

    static boolean serverText(String key) { return serverKeys.contains(key); }

    private static boolean fromServer(Resource r) { return r.sourcePackId().startsWith("server/"); }

    /** After every reload that was caused by a server pack. */
    public static void check() { Minecraft.getInstance().execute(() -> {
        try { look(); } catch (RuntimeException e) { SideEye.LOG.warn("[Side Eye] could not check the resource pack", e); }
    }); }

    private static void look() {
        if (Watch.session == null) return;
        ResourceManager rm = Minecraft.getInstance().getResourceManager();
        Set<String> keys = new HashSet<>();
        String lang = Minecraft.getInstance().getLanguageManager().getSelected();
        for (String ns : rm.getNamespaces()) for (String l : new TreeSet<>(List.of("en_us", lang)))
            for (Resource r : rm.getResourceStack(Identifier.fromNamespaceAndPath(ns, "lang/" + l + ".json")))
                if (fromServer(r)) try (InputStream in = r.open()) { Language.loadFromJson(in, (k, v) -> keys.add(k)); } catch (Exception ignored) {}
        serverKeys = Set.copyOf(keys);

        List<String> hidden = new ArrayList<>();
        boolean system = false;
        for (var e : new TreeMap<>(SPRITES).entrySet()) {
            Optional<Resource> r = rm.getResource(Identifier.withDefaultNamespace("textures/gui/sprites/toast/" + e.getKey() + ".png"));
            if (r.isPresent() && (!fromServer(r.get()) || !invisible(r.get()))) continue;
            hidden.add("Background of " + e.getValue() + " is " + (r.isPresent() ? "see-through" : "removed"));
            if (e.getKey().equals("system")) system = true;
        }
        boolean text = false;
        for (String k : TEXTS) if (keys.contains(k) && Language.getInstance().getOrDefault(k).replaceAll("§.|%(\\d+\\$)?s|\\p{Cf}|\\p{Co}", "").isBlank()) text = true;
        if (text) hidden.add("Texts about resource packs are empty");
        systemHidden = system;
        textHidden = text;
        if (!hidden.isEmpty() && !hidden.equals(told)) Watch.report("toast", Store.Level.ALERT, "Hides messages at the top right", hidden);
        told = hidden;

        int shaders = 0;
        for (Resource r : rm.listResources("shaders", id -> id.getNamespace().equals("minecraft")).values()) if (fromServer(r)) shaders++;
        if (shaders > 0) Watch.report("shader", Store.Level.INFO, "The resource pack changes how the game draws things", List.of(shaders + " shader files, many servers use this for their menus"));
    }

    private static boolean invisible(Resource r) {
        try (InputStream in = r.open(); NativeImage img = NativeImage.read(in)) {
            for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++) if ((img.getPixel(x, y) >>> 24) > 12) return false;
            return true;
        } catch (Exception e) { return false; }
    }

    /** The game shows a message. If the pack hides it, it goes into the list with Minecraft's own text. */
    public static void shown(Component title, Component message) {
        if (Watch.session == null || !systemHidden && !textHidden) return;
        String key = title.getContents() instanceof TranslatableContents t ? t.getKey() : "";
        if (key.equals("download.pack.failed")) return;                        // Packs reports these with their addresses
        String t = text(title), m = message == null ? "" : text(message);
        if (key.equals("download.pack.title")) { t = "Downloading resource packs"; m = ""; }     // comes many times with other numbers
        long now = System.currentTimeMillis();
        boolean again = t.equals(last) && now - lastAt < 5000;
        last = t;
        lastAt = now;
        if (!again) Watch.report("hidden", key.equals("download.pack.title") ? Store.Level.INFO : Store.Level.NOTICE, "Hidden message: " + t, m.isBlank() ? List.of() : List.of(m));
    }

    private static String text(Component c) {
        if (c.getContents() instanceof TranslatableContents t) {
            String v = Mods.vanillaText(t.getKey());
            if (v != null) try {
                Object[] a = t.getArgs().clone();
                for (int i = 0; i < a.length; i++) if (a[i] instanceof Component x) a[i] = x.getString();
                return String.format(Locale.ROOT, v, a);
            } catch (IllegalFormatException ignored) {}
        }
        return c.getString();
    }
}
