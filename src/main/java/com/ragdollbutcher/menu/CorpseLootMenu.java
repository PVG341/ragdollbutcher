package com.ragdollbutcher.menu;

import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.registry.ModMenus;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * Compact 2-row (18-slot) take-only Loot UI for non-meat corpse drops.
 * Meat drops remain locked in {@code CorpseEntity#butcherDrops} and require carving in-world.
 */
public class CorpseLootMenu extends AbstractContainerMenu {
    public static final int BUTTON_LOOT_ALL = 0;
    public static final int CORPSE_ROWS = 2;
    public static final int CORPSE_COLS = 9;

    private final Container lootContainer;
    @Nullable
    private final CorpseEntity corpse;

    public static CorpseLootMenu fromNetwork(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        CorpseEntity corpse = playerInventory.player.level().getEntity(entityId) instanceof CorpseEntity found
                ? found
                : null;
        return new CorpseLootMenu(containerId, playerInventory, corpse);
    }

    public CorpseLootMenu(int containerId, Inventory playerInventory, @Nullable CorpseEntity corpse) {
        this(
                containerId,
                playerInventory,
                corpse != null ? corpse.getLootInventory() : new SimpleContainer(CorpseEntity.LOOT_SLOTS),
                corpse
        );
    }

    private CorpseLootMenu(int containerId,
                           Inventory playerInventory,
                           Container lootContainer,
                           @Nullable CorpseEntity corpse) {
        super(ModMenus.CORPSE_LOOT.get(), containerId);
        checkContainerSize(lootContainer, CorpseEntity.LOOT_SLOTS);
        this.lootContainer = lootContainer;
        this.corpse = corpse;
        this.lootContainer.startOpen(playerInventory.player);

        // Corpse non-meat loot slots (0..17): take-only
        for (int row = 0; row < CORPSE_ROWS; row++) {
            for (int col = 0; col < CORPSE_COLS; col++) {
                addSlot(new TakeOnlySlot(lootContainer, col + row * CORPSE_COLS, 8 + col * 18, 18 + row * 18));
            }
        }

        // Player main inventory (18..44)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 67 + row * 18));
            }
        }

        // Player hotbar (45..53)
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInventory, col, 8 + col * 18, 125));
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= CorpseEntity.LOOT_SLOTS) {
            // Disallow shift-clicking items from player inventory into corpse slots.
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack slotStack = slot.getItem();
        ItemStack original = slotStack.copy();

        if (!this.moveItemStackTo(slotStack, CorpseEntity.LOOT_SLOTS, this.slots.size(), true)) {
            return ItemStack.EMPTY;
        }

        if (slotStack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id != BUTTON_LOOT_ALL) {
            return false;
        }
        if (player.level().isClientSide) {
            return true;
        }

        for (int i = 0; i < CorpseEntity.LOOT_SLOTS; i++) {
            ItemStack stack = this.lootContainer.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            ItemStack copy = stack.copy();
            player.getInventory().add(copy);
            this.lootContainer.setItem(i, copy.isEmpty() ? ItemStack.EMPTY : copy);
        }

        this.broadcastChanges();
        if (!hasLoot() && player instanceof ServerPlayer serverPlayer) {
            serverPlayer.closeContainer();
        }
        return true;
    }

    @Override
    public boolean stillValid(Player player) {
        return this.corpse != null && !this.corpse.isRemoved() && this.corpse.isWithinMenuReach(player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        this.lootContainer.stopOpen(player);
    }

    @Nullable
    public CorpseEntity getCorpse() {
        return this.corpse;
    }

    public boolean hasLoot() {
        for (int i = 0; i < CorpseEntity.LOOT_SLOTS; i++) {
            if (!this.lootContainer.getItem(i).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static final class TakeOnlySlot extends Slot {
        TakeOnlySlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }
    }
}
