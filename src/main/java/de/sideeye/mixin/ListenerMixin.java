package de.sideeye.mixin;

import de.sideeye.Packs;
import de.sideeye.Watch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientCommonPacketListenerImpl.class)
public class ListenerMixin {
    @Inject(method = "<init>", at = @At("TAIL"))
    private void sideeye$start(Minecraft mc, Connection c, CommonListenerCookie cookie, CallbackInfo ci) { Watch.connected(c, cookie.serverData()); }

    @Inject(method = "handleResourcePackPush", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"))
    private void sideeye$pack(ClientboundResourcePackPushPacket p, CallbackInfo ci) { Packs.pushed(p); }
}
