package de.sideeye;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Left the servers, right one card for each thing the chosen server did. A click opens the details. */
final class HistoryScreen extends Screen {
    private static final int TOP = 32, ROW = 24;
    private static final int GREEN = 0xFF6FD08C;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH).withZone(ZoneId.systemDefault());
    /** Kinds that belong on the same card. */
    private static final Map<String, String> SAME = Map.of("hidden", "toast", "shader", "pack");
    private static final Map<String, String> EXPLAIN = Map.of(
            "program", "Some clients run a small web server on your computer. If this file downloads, the server knows you use that client.",
            "probe", "Hidden texts in signs or items make your game answer whether a mod is installed.",
            "text", "Hidden texts made your game tell its language or your keys, but no mods.",
            "tag", "The packs on your computer work like a fingerprint, without cookies or a login. To get rid of it, delete the folder \"downloads\" in your Minecraft folder.",
            "packs", "Packs stay on your computer and can work like a fingerprint. Some servers just split their pack.",
            "local", "The address points to a device at your home, like a router. Normal servers never need that.",
            "toast", "You would not see failed downloads, for example. Some servers only do it for the looks.",
            "pack", "This is normal. The download tells that address your name, UUID and IP address.",
            "knows", "Your name, UUID, skin and IP address are always known.");

    private final Screen parent;
    private String key;
    private double scroll, listScroll;
    private int contentHeight, builtFor = -1;
    private boolean sure;
    private final Set<String> open = new HashSet<>();
    private String copied;
    private long copiedAt;

    private record Text(FormattedCharSequence text, int x, int y, int color, String copy) {}
    private record Card(String id, int y, int h, int color) {}
    private List<Text> texts = List.of();
    private List<Card> cards = List.of();

    HistoryScreen(Screen parent) {
        super(Component.literal("Side Eye"));
        this.parent = parent;
        Watch.Session s = Watch.session;
        List<String> keys = Store.keys();
        key = mc().getConnection() != null && s != null ? s.key : keys.isEmpty() ? null : keys.getFirst();
        Popups.clear();
    }

    private static Minecraft mc() { return Minecraft.getInstance(); }
    private int side() { return Math.min(130, width / 4); }
    private int left() { return side() + 14; }
    private int room() { return width - 14 - left(); }

    @Override
    protected void init() {
        builtFor = -1;
        addRenderableWidget(Button.builder(Component.literal("Popups: " + (Store.popups() ? "On" : "Off")), b -> { Store.popups(!Store.popups()); rebuildWidgets(); }).bounds(width - 236, 6, 80, 20).build());
        Button forget = addRenderableWidget(Button.builder(Component.literal(sure ? "§cReally delete?" : "Delete Server"), b -> {
            if (!sure) { sure = true; rebuildWidgets(); return; }
            sure = false;
            Store.forget(key);
            List<String> k = Store.keys();
            key = k.isEmpty() ? null : k.getFirst();
            rebuildWidgets();
        }).bounds(width - 152, 6, 90, 20).build());
        // the server we are on is still being written to
        forget.active = key != null && (mc().getConnection() == null || Watch.session == null || !Watch.session.key.equals(key));
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(width - 58, 6, 52, 20).build());
    }

    // ---------------- layout ----------------

    private int put(List<Text> out, String text, int x, int y, int color, int w, String copy) {
        for (FormattedCharSequence l : font.split(Component.literal(text), w)) { out.add(new Text(l, x, y, color, copy)); y += 10; }
        return y;
    }

    private void build() {
        List<Text> t = new ArrayList<>();
        List<Card> c = new ArrayList<>();
        int y = 4;
        synchronized (Store.class) {
            Store.Server s = key == null ? null : Store.get(key);
            if (s == null) y = put(t, "§7Join a server, then you can see here what it finds out about you.", 2, y, 0xFFFFFFFF, room() - 4, null);
            else {
                y = put(t, "§l" + s.name + (s.name.equalsIgnoreCase(key) ? "" : "§r §7" + key), 2, y, 0xFFFFFFFF, room() - 4, null);
                Map<String, List<Store.Entry>> groups = new LinkedHashMap<>();
                for (Store.Entry e : s.entries) groups.computeIfAbsent(SAME.getOrDefault(e.kind, e.kind), k -> new ArrayList<>()).add(e);
                List<Map.Entry<String, List<Store.Entry>>> order = new ArrayList<>(groups.entrySet());
                order.sort(Comparator.comparing((Map.Entry<String, List<Store.Entry>> g) -> worst(g.getValue())).reversed());
                long bad = order.stream().filter(g -> worst(g.getValue()) == Store.Level.ALERT).count();
                y = put(t, bad == 0 ? "§aNothing suspicious so far." : "§c" + bad + (bad == 1 ? " thing" : " things") + " you should know about", 2, y + 2, 0xFFFFFFFF, room() - 4, null) + 5;
                if (s.shield != null && !s.shield.empty()) y = shield(t, c, s, y);
                for (var g : order) y = card(t, c, g.getKey(), g.getValue(), y);
                y = knows(t, c, s, y);
            }
        }
        texts = t;
        cards = c;
        contentHeight = y + 4;
        scroll = Math.clamp(scroll, 0, maxScroll());
    }

    private static Store.Level worst(List<Store.Entry> l) { return l.stream().map(e -> e.level).max(Comparator.naturalOrder()).orElse(Store.Level.INFO); }

    private int card(List<Text> t, List<Card> c, String id, List<Store.Entry> l, int y) {
        Store.Level level = worst(l);
        Store.Entry main = l.stream().filter(e -> e.level == level && e.kind.equals(id)).findFirst().orElse(l.getFirst());
        int top = y, w = room() - 24;
        String time = TIME.format(Instant.ofEpochMilli(l.getFirst().time));
        t.add(new Text(Component.literal(time).getVisualOrderText(), room() - 6 - font.width(time), y + 6, 0xFFA0A0AC, null));
        y = put(t, main.title, 20, y + 6, 0xFFFFFFFF, w - font.width(time) - 4, null);
        String why = EXPLAIN.get(id);
        if (why != null) y = put(t, why, 20, y + 1, 0xFFA8A8B4, w, null);
        if (open.contains(id)) {
            y += 3;
            for (Store.Entry e : l) {
                if (l.size() > 1) y = put(t, e.title + (e.count > 1 ? " §7(" + e.count + "x)" : "") + "  §7" + TIME.format(Instant.ofEpochMilli(e.time)), 20, y + 4, 0xFFFFD27A, w, null);
                for (String d : e.details) y = detail(t, d, y + 2, w);
            }
        }
        c.add(new Card(id, top, y + 4 - top, Popups.color(level)));
        return y + 8;
    }

    /** "Name: values" gets the name on its own line when it is long. Addresses can be copied with a click. */
    private int detail(List<Text> t, String d, int y, int w) {
        if (d.startsWith("http")) {
            int end = d.indexOf(' ');
            String url = end < 0 ? d : d.substring(0, end);
            return put(t, "§b" + url + (end < 0 ? "" : "§7" + d.substring(end)), 26, y, 0xFFFFFFFF, w - 6, url);
        }
        int at = d.indexOf(": ");
        if (at < 0 || font.width(d) <= w - 6) return put(t, at < 0 ? d : "§7" + d.substring(0, at + 2) + "§f" + d.substring(at + 2), 26, y, 0xFFDCDCE4, w - 6, null);
        y = put(t, d.substring(0, at + 1), 26, y, 0xFFA8A8B4, w - 6, null);
        return put(t, d.substring(at + 2), 32, y, 0xFFFFFFFF, w - 12, null) + 1;
    }

    /** What other mods like ExploitPreventer kept from the server, and what it could see anyway. */
    private int shield(List<Text> t, List<Card> c, Store.Server s, int y) {
        Store.Shield h = s.shield;
        int top = y, w = room() - 24;
        String time = TIME.format(Instant.ofEpochMilli(h.time));
        t.add(new Text(Component.literal(time).getVisualOrderText(), room() - 6 - font.width(time), y + 6, 0xFFA0A0AC, null));
        y = put(t, "§aProtected", 20, y + 6, 0xFFFFFFFF, w - font.width(time) - 4, null);
        y = put(t, "Other mods, like ExploitPreventer, kept this from the server.", 20, y + 1, 0xFFA8A8B4, w, null) + 1;
        String when = h.modsTime == 0 || h.time - h.modsTime < 60_000 ? "" : " (checked " + TIME.format(Instant.ofEpochMilli(h.modsTime)) + ")";
        y = detail(t, "Hidden mods" + when + ": " + (!h.hidden.isEmpty() ? String.join(", ", h.hidden) : h.modsTime == 0 ? "none yet, the server did not check your mods" : "none"), y + 2, w);
        if (!h.stopped.isEmpty()) {
            y = put(t, "Blocked downloads from your computer or home:", 26, y + 2, 0xFFA8A8B4, w - 6, null);
            int max = open.contains("shield") ? 60 : 2, n = 0;
            for (String url : h.stopped) if (n++ < max) y = put(t, "§b" + url, 32, y, 0xFFFFFFFF, w - 12, url);
            if (h.stopped.size() > max) y = put(t, "§7and " + (h.stopped.size() - max) + " more", 32, y, 0xFFFFFFFF, w - 12, null);
        }
        if (h.ownFolder) y = detail(t, "Pack fingerprint: only works for this account", y + 2, w);
        Set<String> mods = new TreeSet<>(h.seen);
        mods.addAll(s.channelMods);
        List<String> sees = new ArrayList<>(mods);
        if (h.keys > 0) sees.add(h.keys == 1 ? "1 of your keys" : h.keys + " of your keys");
        if (!sees.isEmpty()) y = put(t, "§6Still visible: §f" + String.join(", ", sees), 26, y + 4, 0xFFFFFFFF, w - 6, null);
        if (open.contains("shield")) {
            Set<String> before = new TreeSet<>(h.hidden);
            before.retainAll(s.askedYes);
            if (!before.isEmpty()) y = put(t, "§7Already found on an earlier visit: §f" + String.join(", ", before), 26, y + 2, 0xFFFFFFFF, w - 6, null);
            y = put(t, "§7Your name, UUID, skin and IP address are always visible.", 26, y + 2, 0xFFFFFFFF, w - 6, null);
        }
        c.add(new Card("shield", top, y + 4 - top, GREEN));
        return y + 8;
    }

    private int knows(List<Text> t, List<Card> c, Store.Server s, int y) {
        int top = y, w = room() - 24;
        y = put(t, "What this server knows about you", 20, y + 6, 0xFFFFFFFF, w, null);
        y = put(t, EXPLAIN.get("knows"), 20, y + 1, 0xFFA8A8B4, w, null);
        Set<String> mods = new TreeSet<>(s.channelMods);
        mods.addAll(s.askedYes);
        if (!mods.isEmpty()) y = detail(t, "Mods: " + String.join(", ", mods), y + 3, w);
        if (open.contains("knows")) {
            if (!s.brand.isEmpty()) y = detail(t, "Client: " + s.brand, y + 2, w);
            if (!s.language.isEmpty()) y = detail(t, "Language: " + s.language, y + 2, w);
            if (!s.channelMods.isEmpty()) y = detail(t, "Your game told on its own: " + String.join(", ", s.channelMods), y + 2, w);
            if (!s.askedYes.isEmpty()) y = detail(t, "Found by checking: " + String.join(", ", s.askedYes), y + 2, w);
            if (!s.askedNo.isEmpty()) y = detail(t, "Knows that you do not have: " + String.join(", ", s.askedNo), y + 2, w);
        }
        c.add(new Card("knows", top, y + 4 - top, Popups.color(Store.Level.INFO)));
        return y + 8;
    }

    private int maxScroll() { return Math.max(0, contentHeight - (height - TOP - 12)); }

    // ---------------- drawing ----------------

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float dt) {
        int now = (int) (System.currentTimeMillis() / 500);
        if (now != builtFor) { builtFor = now; build(); }                      // the list may grow while it is open
        int side = side(), bottom = height - 6, left = left(), off = TOP + 3 - (int) scroll;
        g.fill(6, TOP, side, bottom, 0xB0141218);
        g.fill(side + 6, TOP, width - 6, bottom, 0xB0141218);
        super.extractRenderState(g, mx, my, dt);
        g.text(font, "Side Eye", 8, 12, 0xFFFFFFFF);

        g.enableScissor(6, TOP, side, bottom);
        int y = TOP + 4 - (int) listScroll;
        for (String k : Store.keys()) {
            Store.Server s = Store.get(k);
            if (s == null) continue;
            boolean over = mx >= 8 && mx < side - 2 && my >= y && my < y + ROW - 2 && my >= TOP && my < bottom;
            if (k.equals(key)) g.fill(8, y, side - 2, y + ROW - 2, 0x60FFFFFF); else if (over) g.fill(8, y, side - 2, y + ROW - 2, 0x30FFFFFF);
            Store.Level worst;
            synchronized (Store.class) { worst = worst(s.entries); }
            g.fill(8, y, 10, y + ROW - 2, Popups.color(worst));
            g.text(font, font.plainSubstrByWidth(s.name, side - 20), 14, y + 2, 0xFFFFFFFF, false);
            g.text(font, font.plainSubstrByWidth(TIME.format(Instant.ofEpochMilli(s.last)), side - 20), 14, y + 12, 0xFFB4B4BE, false);
            y += ROW;
        }
        g.disableScissor();

        g.enableScissor(side + 6, TOP + 2, width - 6, bottom - 2);
        Card over = cardAt(mx, my);
        for (Card c : cards) {
            g.fill(left, off + c.y(), left + room(), off + c.y() + c.h(), c == over ? 0x50FFFFFF : 0x28FFFFFF);
            g.fill(left, off + c.y(), left + 3, off + c.y() + c.h(), c.color());
            g.text(font, open.contains(c.id()) ? "-" : "+", left + 9, off + c.y() + 6, 0xFFFFFFFF, false);
        }
        Text link = linkAt(mx, my);
        for (Text t : texts) {
            int ty = off + t.y();
            if (ty < TOP - 12 || ty > height) continue;
            g.text(font, t.text(), left + t.x(), ty, t.color(), false);
            if (link != null && t.copy() != null && t.copy().equals(link.copy())) g.fill(left + t.x(), ty + 9, left + t.x() + font.width(t.text()), ty + 10, 0xFF55FFFF);
        }
        g.disableScissor();
        if (maxScroll() > 0) {
            int h = height - TOP - 10, bar = Math.max(16, h * h / (contentHeight + 1)), at = TOP + 2 + (int) ((h - bar) * scroll / maxScroll());
            g.fill(width - 11, at, width - 9, at + bar, 0x80FFFFFF);
        }
        if (link != null) g.setTooltipForNextFrame(Component.literal(link.copy().equals(copied) && System.currentTimeMillis() - copiedAt < 1500 ? "Copied" : "Click to copy the address"), mx, my);
    }

    private boolean inside(double mx, double my) { return mx >= left() && mx < left() + room() && my >= TOP + 2 && my < height - 8; }

    private Card cardAt(double mx, double my) {
        double y = my - TOP - 3 + (int) scroll;
        if (inside(mx, my)) for (Card c : cards) if (y >= c.y() && y < c.y() + c.h()) return c;
        return null;
    }

    private Text linkAt(double mx, double my) {
        double y = my - TOP - 3 + (int) scroll, x = mx - left();
        if (inside(mx, my)) for (Text t : texts) if (t.copy() != null && y >= t.y() && y < t.y() + 10 && x >= t.x() && x < t.x() + font.width(t.text())) return t;
        return null;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (mx < side()) listScroll = Math.clamp(listScroll - dy * 16, 0, Math.max(0, Store.keys().size() * ROW + 8 - (height - TOP - 6)));
        else scroll = Math.clamp(scroll - dy * 20, 0, maxScroll());
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (super.mouseClicked(e, twice)) return true;
        if (e.x() >= 8 && e.x() < side() - 2 && e.y() >= TOP && e.y() < height - 6) {
            int i = (int) Math.floor((e.y() - TOP - 4 + listScroll) / ROW);
            List<String> k = Store.keys();
            if (i >= 0 && i < k.size()) { key = k.get(i); scroll = 0; sure = false; open.clear(); rebuildWidgets(); return true; }
        }
        Text link = linkAt(e.x(), e.y());
        if (link != null) { mc().keyboardHandler.setClipboard(link.copy()); copied = link.copy(); copiedAt = System.currentTimeMillis(); return true; }
        Card c = cardAt(e.x(), e.y());
        if (c == null) return false;
        if (!open.remove(c.id())) open.add(c.id());
        builtFor = -1;
        return true;
    }

    @Override public void onClose() { mc().setScreenAndShow(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
