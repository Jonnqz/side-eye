package de.sideeye;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.locale.Language;

import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Which mod a text key or a channel belongs to. Read once from the jars of the installed mods. */
final class Mods {
    private Mods() {}

    /** Only for naming things in the list when the mod is not installed. */
    private static final String[][] KNOWN = {{"sodium", "Sodium"}, {"iris", "Iris"}, {"litematica", "Litematica"}, {"tweakeroo", "Tweakeroo"}, {"minihud", "MiniHUD"},
            {"itemscroller", "Item Scroller"}, {"malilib", "MaLiLib"}, {"xaero", "Xaero's Maps"}, {"journeymap", "JourneyMap"}, {"voxelmap", "VoxelMap"},
            {"meteor", "Meteor Client"}, {"wurst", "Wurst"}, {"liquidbounce", "LiquidBounce"}, {"baritone", "Baritone"}, {"freecam", "Freecam"}, {"replaymod", "Replay Mod"},
            {"flashback", "Flashback"}, {"voicechat", "Simple Voice Chat"}, {"inventoryprofiles", "Inventory Profiles Next"}, {"modmenu", "Mod Menu"}, {"lunar", "Lunar Client"},
            {"labymod", "LabyMod"}, {"norisk", "NoRisk Client"}, {"badlion", "Badlion Client"}, {"feather", "Feather Client"}, {"emotecraft", "Emotecraft"}, {"oink", "Oink"}};

    private static final Map<String, String> OWNER = new HashMap<>();          // text key -> mod id
    private static final Map<String, String> VANILLA = new HashMap<>();        // Minecraft's own English texts
    private static Thread loading;

    static void load() {
        loading = Thread.ofPlatform().daemon().name("Side Eye mod texts").start(() -> {
            for (ModContainer m : FabricLoader.getInstance().getAllMods()) {
                String id = m.getMetadata().getId();
                for (Path root : m.getRootPaths()) {
                    Path assets = root.resolve("assets");
                    if (!Files.isDirectory(assets)) continue;
                    try (DirectoryStream<Path> dirs = Files.newDirectoryStream(assets)) {
                        for (Path d : dirs) {
                            Path lang = d.resolve("lang").resolve("en_us.json");
                            if (!Files.isRegularFile(lang)) continue;
                            try (InputStream in = Files.newInputStream(lang)) {
                                Language.loadFromJson(in, (k, v) -> {
                                    if (id.equals("minecraft")) { VANILLA.put(k, v); OWNER.put(k, id); } else OWNER.putIfAbsent(k, id);
                                });
                            } catch (Exception e) { SideEye.LOG.debug("[Side Eye] {} of {} is not readable", lang, id); }
                        }
                    } catch (Exception ignored) {}
                }
            }
        });
    }

    private static void ready() { try { loading.join(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }

    /** Mod id that brings this text, "minecraft", or null. */
    static String owner(String key) { ready(); return OWNER.get(key); }
    static String vanillaText(String key) { ready(); return VANILLA.get(key); }

    static String name(String id) {
        if (id.startsWith("fabric-") || id.equals("fabric")) return "Fabric API";
        return FabricLoader.getInstance().getModContainer(id).map(m -> m.getMetadata().getName()).orElse(id);
    }

    /** Best name for a mod that is not installed, or null. */
    static String guess(String key) {
        String k = key.toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
        for (String[] m : KNOWN) if (k.contains(m[0])) return m[1];
        return null;
    }

    static String channel(String namespace) {
        if (namespace.equals("c") || namespace.equals("fabric") || namespace.startsWith("fabric-")) return "Fabric API";
        if (FabricLoader.getInstance().isModLoaded(namespace)) return name(namespace);
        String g = guess(namespace);
        return g != null ? g : namespace;
    }
}
