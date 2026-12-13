package com.ragdollbutcher.client.hud;

import com.ragdollbutcher.client.CorpseClientInputHandler;
import com.ragdollbutcher.client.CorpseClientTargeting;
import com.ragdollbutcher.client.RagdollifiedClientBridge;
import com.ragdollbutcher.compat.CompatLoader;
import com.ragdollbutcher.compat.diegesis.DiegesisCompatBridge;
import com.ragdollbutcher.config.RagdollButcherConfig;
import com.ragdollbutcher.data.ButcherProfile;
import com.ragdollbutcher.data.ButcherProfileManager;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.entity.CorpseState;
import com.ragdollbutcher.registry.ModTags;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/**
 * Minimalist crosshair HUD showing hold-to-carry progress, held-corpse placement hints,
 * corpse name, station bonus badge, non-meat loot count, and knife carving progress.
 */
public final class CorpseHudOverlay {
    private CorpseHudOverlay() {}

    public static void render(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null || mc.options.hideGui
                || DiegesisCompatBridge.isExternalStationViewActive()) {
            return;
        }

        int centerX = guiGraphics.guiWidth() / 2;
        int topY = guiGraphics.guiHeight() / 2 + 14;

        float holdProgress = CorpseClientInputHandler.getCarryHoldProgress();
        if (holdProgress > 0.0f) {
            Component lifting = Component.translatable("hud.ragdollbutcher.lifting_progress");
            int pillWidth = Math.max(126, mc.font.width(lifting) + 16);
            int pillLeft = centerX - (pillWidth / 2);
            guiGraphics.fill(pillLeft, topY, pillLeft + pillWidth, topY + 23, 0xA8101014);
            guiGraphics.drawCenteredString(mc.font, lifting, centerX, topY + 3, 0xFFF2F2F2);
            int barWidth = 106;
            int barLeft = centerX - (barWidth / 2);
            int fillWidth = Math.round(holdProgress * barWidth);
            guiGraphics.fill(barLeft, topY + 14, barLeft + barWidth, topY + 19, 0xFF2B2B30);
            if (fillWidth > 0) {
                guiGraphics.fill(barLeft, topY + 14, barLeft + fillWidth, topY + 19, 0xFF3FA868);
            }
            return;
        }

        Optional<CorpseEntity> heldOpt = RagdollifiedClientBridge.getLocalHeldCorpse();
        if (heldOpt.isPresent()) {
            CorpseEntity heldCorpse = heldOpt.get();
            String key = heldCorpse.getCorpseState() == CorpseState.CARRIED
                    ? "hud.ragdollbutcher.holding_carry"
                    : (heldCorpse.isTowRoped()
                            ? "hud.ragdollbutcher.holding_tow"
                            : "hud.ragdollbutcher.holding_drag");
            Component label = Component.translatable(key, heldCorpse.getMobDisplayName())
                    .withStyle(ChatFormatting.GOLD);
            Component hint = Component.translatable("hud.ragdollbutcher.holding_hint");
            int pillWidth = Math.max(150, Math.max(mc.font.width(label), mc.font.width(hint)) + 16);
            int pillLeft = centerX - (pillWidth / 2);
            guiGraphics.fill(pillLeft, topY, pillLeft + pillWidth, topY + 24, 0xA8101014);
            guiGraphics.drawCenteredString(mc.font, label, centerX, topY + 3, 0xFFFFD479);
            guiGraphics.drawCenteredString(mc.font, hint, centerX, topY + 13, 0xFFC0CCD8);
            return;
        }

        Optional<CorpseClientTargeting.TargetedCorpse> targetOpt = CorpseClientTargeting.findLookedAtCorpse(mc);
        if (targetOpt.isEmpty()) {
            return;
        }

        CorpseEntity corpse = targetOpt.get().corpse();
        int remaining = corpse.getRemainingSteps();
        int maxSteps = corpse.getMaxSteps();

        ButcherProfile profile = corpse.resolveMobEntityType()
                .map(ButcherProfileManager.INSTANCE::resolve)
                .orElseGet(() -> ButcherProfile.defaultFor(EntityType.PIG));
        TagKey<Item> requiredToolTag = TagKey.create(Registries.ITEM, profile.toolTag());
        ItemStack held = mc.player.getMainHandItem();
        boolean holdingKnife = held.is(requiredToolTag) || held.is(ModTags.Items.BUTCHER_KNIVES);

        Component title = corpse.isOnButcherStation()
                ? corpse.getMobDisplayName().copy()
                        .append(" ")
                        .append(Component.translatable("hud.ragdollbutcher.station_bonus")
                                .withStyle(ChatFormatting.GOLD))
                : corpse.getMobDisplayName();

        if (holdingKnife && remaining > 0 && maxSteps > 0) {
            int completed = Math.max(0, maxSteps - remaining);
            Component subtitle = Component.translatable("hud.ragdollbutcher.carve_prompt", completed, maxSteps);
            int pillWidth = Math.max(128, Math.max(mc.font.width(title), mc.font.width(subtitle)) + 16);
            int pillLeft = centerX - (pillWidth / 2);

            guiGraphics.fill(pillLeft, topY, pillLeft + pillWidth, topY + 32, 0xA8101014);
            guiGraphics.drawCenteredString(mc.font, title, centerX, topY + 3, 0xFFF2F2F2);

            int barWidth = 108;
            int barLeft = centerX - (barWidth / 2);
            int barTop = topY + 14;
            int fillWidth = Math.round((completed / (float) maxSteps) * barWidth);

            guiGraphics.fill(barLeft, barTop, barLeft + barWidth, barTop + 5, 0xFF2B2B30);
            if (fillWidth > 0) {
                guiGraphics.fill(barLeft, barTop, barLeft + fillWidth, barTop + 5, 0xFFC82828);
            }

            guiGraphics.drawCenteredString(mc.font, subtitle, centerX, topY + 21, 0xFFFFC090);
            return;
        }

        if (CompatLoader.isJadeLoaded() && RagdollButcherConfig.HIDE_STATIC_HUD_WHEN_JADE_PRESENT.get()) {
            return;
        }

        Component info = remaining > 0 && maxSteps > 0
                ? Component.translatable("hud.ragdollbutcher.loot_and_cuts_hint",
                        corpse.getLootCount(), remaining, maxSteps)
                : Component.translatable("hud.ragdollbutcher.loot_only_hint", corpse.getLootCount());

        boolean showMoveHint = corpse.getCorpseState() == CorpseState.GROUND;
        Component moveHint = Component.translatable("hud.ragdollbutcher.move_hint");
        int contentWidth = Math.max(mc.font.width(title), mc.font.width(info));
        if (showMoveHint) {
            contentWidth = Math.max(contentWidth, mc.font.width(moveHint));
        }
        int pillWidth = Math.max(124, contentWidth + 14);
        int pillHeight = showMoveHint ? 34 : 24;
        int pillLeft = centerX - (pillWidth / 2);

        guiGraphics.fill(pillLeft, topY, pillLeft + pillWidth, topY + pillHeight, 0xA0101014);
        guiGraphics.drawCenteredString(mc.font, title, centerX, topY + 3, 0xFFF2F2F2);
        guiGraphics.drawCenteredString(mc.font, info, centerX, topY + 13, 0xFFB8C4D0);
        if (showMoveHint) {
            guiGraphics.drawCenteredString(mc.font, moveHint, centerX, topY + 23, 0xFF90A0B0);
        }
    }
}
