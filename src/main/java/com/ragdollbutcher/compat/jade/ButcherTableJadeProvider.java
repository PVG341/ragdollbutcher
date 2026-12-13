package com.ragdollbutcher.compat.jade;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.block.ButcherTableCluster;
import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import com.ragdollbutcher.entity.CorpseEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/**
 * Displays Modular Butcher Table connected cluster size and mounted corpse carving progress in Jade.
 */
public enum ButcherTableJadeProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
    INSTANCE;

    public static final ResourceLocation UID = RagdollButcher.id("butcher_table_info");
    private static final String KEY_WIDTH = "ClusterW";
    private static final String KEY_LENGTH = "ClusterL";
    private static final String KEY_OCCUPIED = "Occupied";
    private static final String KEY_CORPSE_ID = "CorpseId";

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public void appendServerData(CompoundTag data, BlockAccessor accessor) {
        if (!(accessor.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        int[] bounds = ButcherTableCluster.measureClusterBounds(serverLevel, accessor.getPosition());
        data.putInt(KEY_WIDTH, bounds[0]);
        data.putInt(KEY_LENGTH, bounds[1]);

        if (accessor.getBlockEntity() instanceof ButcherTableBlockEntity tableBe) {
            CorpseEntity mounted = tableBe.resolveMountedCorpse(serverLevel);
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
        if (data.contains(KEY_WIDTH) && data.contains(KEY_LENGTH)) {
            tooltip.add(Component.translatable("jade.ragdollbutcher.table_surface",
                    data.getInt(KEY_WIDTH), data.getInt(KEY_LENGTH))
                    .withStyle(ChatFormatting.AQUA));
        }

        if (data.getBoolean(KEY_OCCUPIED)
                && accessor.getLevel().getEntity(data.getInt(KEY_CORPSE_ID)) instanceof CorpseEntity corpse) {
            CorpseJadeProvider.appendMountedCorpseLine(tooltip, corpse);
        } else {
            tooltip.add(Component.translatable("jade.ragdollbutcher.station_empty")
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}
