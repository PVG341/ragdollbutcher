package com.ragdollbutcher.compat.jade;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.entity.CorpseEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/**
 * Renders SizeTier, carving cuts progress, non-meat loot count, and decay/preserved status on {@link CorpseEntity}.
 */
public enum CorpseJadeProvider implements IEntityComponentProvider {
    INSTANCE;

    public static final ResourceLocation UID = RagdollButcher.id("corpse_info");

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
        if (!(accessor.getEntity() instanceof CorpseEntity corpse)) {
            return;
        }

        String tierKey = "size_tier.ragdollbutcher." + corpse.getSizeTier().getSerializedName();
        tooltip.add(Component.translatable("jade.ragdollbutcher.size",
                Component.translatable(tierKey).withStyle(ChatFormatting.AQUA)));

        int maxSteps = corpse.getMaxSteps();
        int remaining = corpse.getRemainingSteps();
        if (maxSteps > 0) {
            int completed = Math.max(0, maxSteps - remaining);
            Component line = Component.translatable("jade.ragdollbutcher.carving", completed, maxSteps);
            if (corpse.isOnButcherStation()) {
                line = line.copy().append(" ")
                        .append(Component.translatable("hud.ragdollbutcher.station_bonus")
                                .withStyle(ChatFormatting.GOLD));
            }
            tooltip.add(line);
        }

        int lootCount = corpse.getLootCount();
        if (lootCount > 0) {
            tooltip.add(Component.translatable("jade.ragdollbutcher.loot_count", lootCount)
                    .withStyle(ChatFormatting.GRAY));
        }

        if (corpse.getCorpseState().isPreserved()) {
            tooltip.add(Component.translatable("jade.ragdollbutcher.preserved")
                    .withStyle(ChatFormatting.GREEN));
        } else {
            int seconds = Math.max(0, corpse.getDespawnTicks() / 20);
            tooltip.add(Component.translatable("jade.ragdollbutcher.despawn", seconds)
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    static void appendMountedCorpseLine(ITooltip tooltip, CorpseEntity corpse) {
        int max = corpse.getMaxSteps();
        int completed = Math.max(0, max - corpse.getRemainingSteps());
        if (max > 0) {
            tooltip.add(Component.translatable("jade.ragdollbutcher.station_carving",
                    corpse.getMobDisplayName(), completed, max)
                    .withStyle(ChatFormatting.GOLD));
        } else {
            tooltip.add(Component.translatable("jade.ragdollbutcher.station_mounted",
                    corpse.getMobDisplayName())
                    .withStyle(ChatFormatting.GOLD));
        }
    }
}
