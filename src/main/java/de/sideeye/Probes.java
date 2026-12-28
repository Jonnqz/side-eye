package de.sideeye;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.KeybindContents;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.*;

/** Text keys in signs and anvils: the game fills in the text and sends it back, which tells whether a mod is installed. */
public final class Probes {
    private Probes() {}

    /** blocked: another mod like ExploitPreventer already keeps the game from filling in the text. */
    private record Key(String key, boolean keybind, String shown, boolean blocked) {}
    /** One line of a sign or the name in an anvil: what the server put there and what the game made of it. */
    private record Line(List<Key> keys, String text) {}
    private record Sign(List<Line> lines, long opened) {}

    /** Everything asked in one go. Servers use dozens of signs in a row, that is one entry in the list. */
    private static final class Batch {
        final Set<String> yes = new TreeSet<>(), no = new TreeSet<>(), blocked = new TreeSet<>(), keys = new TreeSet<>(), texts = new TreeSet<>();
        int signs, hidden, anvils;
        long changed;
    }

    private static Sign closing;
    private static Line anvil;
    private static Batch batch;

    static synchronized void reset() { closing = null; anvil = null; batch = null; }

    /** Remembers what a sign asks for; null if it is a normal sign. */
    public static Object sign(List<Component> messages) {
        List<Line> lines = new ArrayList<>();
        for (Component c : messages) lines.add(line(c));
        return lines.stream().allMatch(l -> l.keys().isEmpty()) ? null : new Sign(lines, System.nanoTime());
    }

    /** This sign's answer is about to be sent, or null when that is over. */
    public static synchronized void closing(Object sign) { closing = (Sign) sign; }

    public static synchronized void anvil(Component name) {
        Line l = name == null ? null : line(name);
        anvil = l == null || l.keys().isEmpty() ? null : l;
    }

    static synchronized void signSent(List<String> sent) {
        Sign s = closing;
        if (s == null) return;
        closing = null;
        Batch b = answered(s.lines(), sent);
        if (b == null) return;
        b.signs++;
        if (System.nanoTime() - s.opened() < 1_000_000_000L) b.hidden++;
    }

    static synchronized void nameSent(String name) {
        Line l = anvil;
        if (l == null) return;
        anvil = null;
        Batch b = answered(List.of(l), List.of(name));
        if (b != null) b.anvils++;
    }

    private static Line line(Component c) {
        List<Key> keys = new ArrayList<>();
        collect(c, keys, 0);
        return new Line(keys, keys.isEmpty() ? "" : c.getString());
    }

    private static void collect(Component c, List<Key> out, int depth) {
        if (depth > 16 || out.size() >= 64) return;
        if (c.getContents() instanceof TranslatableContents t) {
            String shown = MutableComponent.create(t).getString(), real = Language.getInstance().getOrDefault(t.getKey());
            out.add(new Key(t.getKey(), false, shown, Language.getInstance().has(t.getKey()) && !shown.equals(real) && (shown.equals(t.getKey()) || shown.equals(t.getFallback()))));
            for (Object a : t.getArgs()) if (a instanceof Component x) collect(x, out, depth + 1);
        } else if (c.getContents() instanceof KeybindContents k) {             // a name that is no key is looked up as a text, servers use that too
            String shown = MutableComponent.create(k).getString();
            out.add(new Key(k.getName(), true, shown, (bound(k.getName()) || Language.getInstance().has(k.getName())) && shown.equals(k.getName())));
        }
        for (Component x : c.getSiblings()) collect(x, out, depth + 1);
    }

    private static Batch answered(List<Line> lines, List<String> sent) {
        if (Watch.session == null) return null;
        Batch b = batch != null ? batch : new Batch();
        boolean any = false;
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            String answer = i < sent.size() ? sent.get(i) : "";
            boolean honest = answer.equals(l.text());                          // another mod may have changed the answer
            for (Key k : l.keys()) {
                if (!k.keybind() && Toasts.serverText(k.key())) continue;      // text from the server's own pack, tells nothing
                any = true;
                String owner = Mods.owner(k.key());
                if ("minecraft".equals(owner)) {
                    if (k.keybind()) b.keys.add(Mods.vanillaText(k.key()) + (honest && !k.blocked() ? " = " + shorten(k.shown()) : " (blocked)"));
                    else b.texts.add(k.key());
                    continue;
                }
                boolean known = owner != null || k.keybind() && bound(k.key());
                String guess = Mods.guess(k.key()), mod = owner != null ? Mods.name(owner) : guess != null ? guess : k.key();
                (known ? honest && !k.blocked() ? b.yes : b.blocked : b.no).add(mod);
            }
        }
        if (!any) return null;
        b.no.removeAll(b.yes);
        b.blocked.removeAll(b.yes);
        b.no.removeAll(b.blocked);                                                 // asked with several texts, one of them is there
        b.changed = System.currentTimeMillis();
        return batch = b;
    }

    /** Reports once no more signs came for two seconds. */
    static synchronized void tick(boolean now) {
        Batch b = batch;
        if (b == null || !now && System.currentTimeMillis() - b.changed < 2000) return;
        batch = null;
        Watch.Session s = Watch.session;
        if (s == null) return;
        for (String m : b.yes) Store.name(s.server.askedYes, m);
        for (String m : b.no) Store.name(s.server.askedNo, m);
        synchronized (Store.class) {
            Store.Shield h = s.shield("mods");
            h.modsTime = h.time;
            h.seen.addAll(b.yes);
            h.hidden.addAll(b.blocked);
            h.hidden.removeAll(h.seen);
            h.keys = Math.max(h.keys, (int) b.keys.stream().filter(k -> !k.endsWith(" (blocked)")).count());
        }
        List<String> how = new ArrayList<>(), d = new ArrayList<>();
        if (b.signs > 0) how.add((b.hidden == b.signs ? "hidden " : "") + (b.signs == 1 ? "sign" : "signs"));
        if (b.anvils > 0) how.add(b.anvils == 1 ? "anvil" : "anvils");
        String with = (b.signs > 1 ? b.signs + " " : "") + String.join(" and ", how);
        if (!b.yes.isEmpty()) d.add("Installed: §c" + String.join(", ", b.yes));
        if (!b.blocked.isEmpty()) d.add("Answer hidden by another mod: §a" + String.join(", ", b.blocked));
        if (!b.keys.isEmpty()) d.add("Your keys: §f" + String.join(", ", b.keys));
        if (!b.no.isEmpty()) d.add("Not installed: §7" + String.join(", ", b.no));
        if (!b.texts.isEmpty()) d.add("Minecraft texts, show your language: §7" + String.join(", ", b.texts));
        d.add("Used: " + with);
        int n = b.yes.size() + b.no.size() + b.blocked.size();
        if (n > 0) Watch.report("probe", Store.Level.ALERT, "Checked for " + n + (n == 1 ? " mod" : " mods") + (b.yes.isEmpty() ? ", found none" : ", found " + b.yes.size()) + (b.blocked.isEmpty() ? "" : ", " + b.blocked.size() + " hidden"), d);
        else Watch.report("text", b.hidden > 0 ? Store.Level.NOTICE : Store.Level.INFO, "Read " + (b.keys.isEmpty() ? "texts" : "your keys") + " from your game", d);
    }

    private static boolean bound(String name) {
        for (KeyMapping k : Minecraft.getInstance().options.keyMappings) if (k.getName().equals(name)) return true;
        return false;
    }

    static String shorten(String s) { return s.length() > 60 ? s.substring(0, 57) + "..." : s; }
}
