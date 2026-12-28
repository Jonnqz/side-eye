package de.sideeye;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Shows what a server finds out about you. It never blocks, changes or sends anything.
 * No text keys, key bindings or network channels of its own: a server could ask for those.
 */
public final class SideEye implements ClientModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("SideEye");
    private static boolean open;

    @Override
    public void onInitializeClient() {
        Store.load();
        Mods.load();
        ClientCommandRegistrationCallback.EVENT.register((d, ctx) -> d.register(ClientCommands.literal("sideeye").executes(c -> { open = true; return 1; })));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (open) { open = false; mc.setScreenAndShow(new HistoryScreen(null)); }     // one tick later, the chat closes first
            Packs.tick(false);
            Probes.tick(false);
            Store.save(false);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> { Watch.finish(); Store.save(true); });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sideeye", "popup"), (g, delta) -> Popups.draw(g));
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof PauseScreen) && !(screen instanceof JoinMultiplayerScreen)) return;
            Screens.getWidgets(screen).add(Button.builder(Component.literal("Side Eye"), b -> mc.setScreenAndShow(new HistoryScreen(screen))).bounds(w - 66, 6, 60, 20).build());
        });
    }
}
