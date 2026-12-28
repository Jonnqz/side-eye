package de.sideeye.mixin;

import de.sideeye.Probes;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The first anvil slot puts the item's name into the text field, which sends it to the server right away. */
@Mixin(AnvilScreen.class)
public class AnvilMixin {
    @Inject(method = "slotChanged", at = @At("HEAD"))
    private void sideeye$slot(AbstractContainerMenu menu, int slot, ItemStack stack, CallbackInfo ci) {
        if (slot == 0) Probes.anvil(stack.get(DataComponents.CUSTOM_NAME));
    }
}
