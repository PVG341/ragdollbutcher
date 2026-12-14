package com.ragdollbutcher.menu;

import com.ragdollbutcher.block.MeatHookBlock;
import com.ragdollbutcher.block.ModularButcherTableBlock;
import com.ragdollbutcher.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/**
 * Zero-slot container menu anchoring Cinematic Interactions add-on carving sessions
 * for {@link ModularButcherTableBlock} and {@link MeatHookBlock}.
 */
public class ButcherStationMenu extends AbstractContainerMenu {
    private final BlockPos stationPos;
    private final boolean hookStation;

    public static ButcherStationMenu fromNetwork(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        boolean hook = buf.readBoolean();
        return new ButcherStationMenu(containerId, playerInventory, pos, hook);
    }

    public ButcherStationMenu(int containerId, Inventory playerInventory, BlockPos stationPos, boolean hookStation) {
        super(ModMenus.BUTCHER_STATION.get(), containerId);
        this.stationPos = stationPos.immutable();
        this.hookStation = hookStation;
    }

    public BlockPos getStationPos() {
        return this.stationPos;
    }

    public boolean isHookStation() {
        return this.hookStation;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        Level level = player.level();
        Block block = level.getBlockState(this.stationPos).getBlock();
        boolean validBlock = this.hookStation
                ? block instanceof MeatHookBlock
                : block instanceof ModularButcherTableBlock;
        return validBlock && player.distanceToSqr(Vec3.atCenterOf(this.stationPos)) <= 49.0;
    }
}
