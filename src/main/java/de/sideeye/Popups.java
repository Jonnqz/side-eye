package de.sideeye;

import de.sideeye.mixin.ToastSlots;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.*;

/** One small box below Minecraft's own messages with everything that just happened. Drawn without textures, so a server's pack cannot hide it. */
final class Popups {
    private Popups() {}

    private static final long SHOW_MS = 9000;
    private static final int W = 200;

    private record Line(Store.Level level, String text) {}
    private static final Map<String, Line> lines = new LinkedHashMap<>();      // one line for each kind of thing
    private static long changed;

    static synchronized void show(Store.Entry e) {
        if (!Store.popups()) return;
        lines.put(e.kind, new Line(e.level, e.title));
        changed = System.currentTimeMillis();
    }

    static synchronized void clear() { lines.clear(); }

    static synchronized void draw(GuiGraphicsExtractor g) {
        if (lines.isEmpty()) return;
        long age = System.currentTimeMillis() - changed;
        if (age > SHOW_MS) { lines.clear(); return; }
        Minecraft mc = Minecraft.getInstance();
        Font f = mc.font;
        List<Line> l = new ArrayList<>(lines.values());
        l.sort(Comparator.comparing(Line::level).reversed());
        List<List<FormattedCharSequence>> split = l.stream().map(x -> f.split(Component.literal(x.text()), W - 20)).toList();
        int h = 21;
        for (var s : split) h += s.size() * 10 + 3;
        int slots = ((ToastSlots) mc.gui.toastManager()).sideeye$slots().length();
        int x = g.guiWidth() - W - 4, y = slots > 0 ? slots * 32 + 4 : mc.player != null && !mc.player.getActiveEffects().isEmpty() ? 54 : 4;
        g.fill(x, y, x + W, y + h, 0xF0141218);
        g.outline(x, y, W, h, 0xFF3A3644);
        g.text(f, "Side Eye", x + 6, y + 5, 0xFFFFFFFF, false);
        g.text(f, "/sideeye", x + W - 6 - f.width("/sideeye"), y + 5, 0xFF8C8C98, false);
        int ty = y + 18;
        for (int i = 0; i < l.size(); i++) {
            g.fill(x + 6, ty, x + 8, ty + split.get(i).size() * 10 - 2, color(l.get(i).level()));
            for (var s : split.get(i)) { g.text(f, s, x + 13, ty, 0xFFFFFFFF, false); ty += 10; }
            ty += 3;
        }
        g.fill(x + 1, y + h - 2, x + 1 + (int) ((W - 2) * (1 - age / (float) SHOW_MS)), y + h - 1, 0xFF6E6A7C);
    }

    static int color(Store.Level l) { return switch (l) { case ALERT -> 0xFFFF6B5E; case NOTICE -> 0xFFFFC24B; case INFO -> 0xFF8AA0B8; }; }
}
