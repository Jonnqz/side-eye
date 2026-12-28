package de.sideeye.mixin;

import de.sideeye.Toasts;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SystemToast.class)
public class SystemToastMixin {
    @Inject(method = {"add", "addOrUpdate"}, at = @At("HEAD"))
    private static void sideeye$toast(ToastManager m, SystemToast.SystemToastId id, Component title, Component message, CallbackInfo ci) { Toasts.shown(title, message); }
}
