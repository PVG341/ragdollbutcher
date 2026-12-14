package com.ragdollbutcher.compat.cinematic;

import com.ragdollbutcher.entity.CorpseEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Transparent non-pausing overlay screen that releases the cursor during Ground Corpse
 * first-person carving and translates clicks / movement keys cleanly into carving or exit actions.
 */
final class CinematicGroundCarvingScreen extends Screen {
    private static final Component HINT_TEXT = Component.translatable("hint.ragdollbutcher.cinematic_carve");

    CinematicGroundCarvingScreen() {
        super(Component.translatable("container.ragdollbutcher.butcher_station"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        // Keep the world completely unobstructed while kneeling over the corpse.
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        CorpseEntity corpse = CinematicGroundCarvingController.getActiveCorpse();
        int width = guiGraphics.guiWidth();
        int height = guiGraphics.guiHeight();

        if (corpse != null && corpse.getRemainingSteps() > 0) {
            String progress = corpse.getRemainingSteps() + "/" + Math.max(1, corpse.getMaxSteps());
            guiGraphics.drawCenteredString(this.font, progress, width / 2, height - 42, 0xFFFFE6A8);
        }
        guiGraphics.drawCenteredString(this.font, HINT_TEXT, width / 2, height - 28, 0xFFDADADA);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 || button == 1) {
            CinematicGroundCarvingController.handleMouseClick(button);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        Minecraft mc = Minecraft.getInstance();
        if (keyCode == GLFW.GLFW_KEY_ESCAPE
                || keyCode == GLFW.GLFW_KEY_W
                || keyCode == GLFW.GLFW_KEY_A
                || keyCode == GLFW.GLFW_KEY_S
                || keyCode == GLFW.GLFW_KEY_D
                || keyCode == GLFW.GLFW_KEY_SPACE
                || mc.options.keyInventory.matches(keyCode, scanCode)) {
            CinematicGroundCarvingController.beginOutro();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        CinematicGroundCarvingController.beginOutro();
    }
}
