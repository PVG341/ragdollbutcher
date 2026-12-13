package com.ragdollbutcher.compat.jade;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.block.entity.MeatHookBlockEntity;
import com.ragdollbutcher.entity.CorpseEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/**
 * Displays Meat Hook occupancy, carving progress, or insufficient clearance warning in Jade.
 */
public enum MeatHookJadeProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
    INSTANCE;

    public static final ResourceLocation UID = RagdollButcher.id("meat_hook_info");
    private static final String KEY_OCCUPIED = "Occupied";
    private static final String KEY_CORPSE_ID = "CorpseId";

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public void appendServerData(CompoundTag data, BlockAccessor accessor) {
        if (accessor.getLevel() instanceof ServerLevel serverLevel
                && accessor.getBlockEntity() instanceof MeatHookBlockEntity hookBe) {
            CorpseEntity mounted = hookBe.resolveMountedCorpse(serverLevel);
            if (mounted != null) {
                data.putBoolean(KEY_OCCUPIED, true);
                data.putInt(KEY_CORPSE_ID, mounted.getId());
                return;
            }
        }
        data.putBoolean(KEY_OCCUPIED, false);
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        CompoundTag data = accessor.getServerData();
        if (data.getBoolean(KEY_OCCUPIED)
                && accessor.getLevel().getEntity(data.getInt(KEY_CORPSE_ID)) instanceof CorpseEntity corpse) {
            CorpseJadeProvider.appendMountedCorpseLine(tooltip, corpse);
            return;
        }

        Level level = accessor.getLevel();
        BlockPos oneBelow = accessor.getPosition().below();
        if (level.getBlockState(oneBelow).isSolidRender(level, oneBelow)) {
            tooltip.add(Component.translatable("message.ragdollbutcher.hook_no_space")
                    .withStyle(ChatFormatting.RED));
        } else {
            tooltip.add(Component.translatable("jade.ragdollbutcher.hook_ready")
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}
