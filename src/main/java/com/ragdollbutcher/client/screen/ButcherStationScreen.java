package com.ragdollbutcher.client.screen;

import com.ragdollbutcher.menu.ButcherStationMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * Headless fallback screen for {@link ButcherStationMenu}. Closes immediately if ever
 * opened outside a Cinematic Interactions add-on scene so no blank GUI frame is shown.
 */
public class ButcherStationScreen extends AbstractContainerScreen<ButcherStationMenu> {
    public ButcherStationScreen(ButcherStationMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected void init() {
        super.init();
        onClose();
    }

    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {}
}
