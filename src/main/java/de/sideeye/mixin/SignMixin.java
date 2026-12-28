package de.sideeye.mixin;

import de.sideeye.Probes;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The sign editor turns the server's text into plain text when it opens, and sends it back when it closes. */
@Mixin(AbstractSignEditScreen.class)
public class SignMixin {
    @Unique private Object sideeye$sign;

    @Inject(method = "<init>(Lnet/minecraft/world/level/block/entity/SignBlockEntity;Lnet/minecraft/world/level/block/entity/SignTextSlot;ZLnet/minecraft/network/chat/Component;)V", at = @At("TAIL"))
    private void sideeye$open(SignBlockEntity sign, SignTextSlot slot, boolean filtered, Component title, CallbackInfo ci) {
        sideeye$sign = Probes.sign(sign.getText(slot).getMessages(filtered));
    }

    /** A server can open the next sign before this one is closed, so every screen remembers its own text. */
    @Inject(method = "removed", at = @At("HEAD"))
    private void sideeye$closing(CallbackInfo ci) { Probes.closing(sideeye$sign); sideeye$sign = null; }

    @Inject(method = "removed", at = @At("TAIL"))
    private void sideeye$closed(CallbackInfo ci) { Probes.closing(null); }
}
