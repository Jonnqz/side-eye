package de.sideeye.mixin;

import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.BitSet;

@Mixin(ToastManager.class)
public interface ToastSlots {
    @Accessor("occupiedSlots") BitSet sideeye$slots();
}
