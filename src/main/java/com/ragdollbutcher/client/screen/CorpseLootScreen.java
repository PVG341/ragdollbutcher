package com.ragdollbutcher.client.screen;

import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.menu.CorpseLootMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;

/**
 * Compact 2-row Loot UI for non-meat corpse items with a "Loot All" button and carving status footer.
 */
public class CorpseLootScreen extends AbstractContainerScreen<CorpseLootMenu> {
    private static final ResourceLocation CONTAINER_BACKGROUND =
            ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");

    private Button lootAllButton;

    public CorpseLootScreen(CorpseLootMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = 176;
        this.imageHeight = 149;
        this.inventoryLabelY = 56;
    }

    @Override
    protected void init() {
        super.init();
        this.lootAllButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.ragdollbutcher.loot_all"),
                        button -> {
                            if (this.minecraft != null && this.minecraft.gameMode != null) {
                                this.minecraft.gameMode.handleInventoryButtonClick(
                                        this.menu.containerId,
                                        CorpseLootMenu.BUTTON_LOOT_ALL);
                            }
                        })
                .bounds(this.leftPos + this.imageWidth - 64, this.topPos - 20, 64, 18)
                .build());
        this.lootAllButton.active = this.menu.hasLoot();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (this.lootAllButton != null) {
            this.lootAllButton.active = this.menu.hasLoot();
        }
    }

    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {
        int x = (this.width - this.imageWidth) / 2;
        int y = (this.height - this.imageHeight) / 2;
        guiGraphics.blit(CONTAINER_BACKGROUND, x, y, 0, 0, this.imageWidth, 53);
        guiGraphics.blit(CONTAINER_BACKGROUND, x, y + 53, 0, 126, this.imageWidth, 96);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        renderFooterStatus(guiGraphics);
        this.renderTooltip(guiGraphics, mouseX, mouseY);
    }

    private void renderFooterStatus(GuiGraphics guiGraphics) {
        CorpseEntity corpse = this.menu.getCorpse();
        if (corpse == null) {
            return;
        }

        List<Component> lines = new ArrayList<>(2);
        Component tierName = Component.translatable(
                "size_tier.ragdollbutcher." + corpse.getSizeTier().getSerializedName());
        if (corpse.getCorpseState().isPreserved()) {
            lines.add(Component.translatable("gui.ragdollbutcher.status_preserved", tierName));
        } else {
            int secondsRemaining = Math.max(0, corpse.getDespawnTicks() / 20);
            lines.add(Component.translatable("gui.ragdollbutcher.status_line", tierName, secondsRemaining));
        }

        if (corpse.getRemainingSteps() > 0) {
            lines.add(Component.translatable(
                    "gui.ragdollbutcher.meat_hint",
                    corpse.getRemainingSteps(),
                    corpse.getMaxSteps()));
        }

        int maxLineWidth = 0;
        for (Component line : lines) {
            maxLineWidth = Math.max(maxLineWidth, this.font.width(line));
        }

        int boxWidth = Math.max(this.imageWidth, maxLineWidth + 14);
        int centerX = this.leftPos + (this.imageWidth / 2);
        int boxLeft = centerX - (boxWidth / 2);
        int boxTop = this.topPos + this.imageHeight + 4;
        int boxHeight = 8 + lines.size() * 11;

        guiGraphics.fill(boxLeft, boxTop, boxLeft + boxWidth, boxTop + boxHeight, 0xB0101014);
        for (int i = 0; i < lines.size(); i++) {
            int color = i == 0 ? 0xFFE0E0E0 : 0xFFFFB070;
            guiGraphics.drawCenteredString(this.font, lines.get(i), centerX, boxTop + 5 + i * 11, color);
        }
    }
}
