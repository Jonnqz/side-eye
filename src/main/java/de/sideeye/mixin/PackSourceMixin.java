package de.sideeye.mixin;

import de.sideeye.Toasts;
import net.minecraft.client.resources.server.DownloadedPackSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DownloadedPackSource.class)
public class PackSourceMixin {
    @Inject(method = "onReloadSuccess", at = @At("TAIL"))
    private void sideeye$loaded(CallbackInfo ci) { Toasts.check(); }
}
