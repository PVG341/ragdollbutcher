package com.ragdollbutcher.compat.kubejs;

import com.ragdollbutcher.entity.CorpseEntity;
import dev.latvian.mods.kubejs.level.KubeLevelEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Event fired when the final butcher cut finishes carving a corpse.
 */
public class ButcherCompleteKubeEvent implements KubeLevelEvent {
    private final ServerLevel level;
    private final ServerPlayer player;
    private final CorpseEntity corpse;
    private final ItemStack tool;
    private final boolean onStation;
    private final List<ItemStack> bonusDrops;

    public ButcherCompleteKubeEvent(ServerLevel level,
                                    ServerPlayer player,
                                    CorpseEntity corpse,
                                    ItemStack tool,
                                    boolean onStation,
                                    List<ItemStack> bonusDrops) {
        this.level = level;
        this.player = player;
        this.corpse = corpse;
        this.tool = tool;
        this.onStation = onStation;
        this.bonusDrops = bonusDrops;
    }

    @Override
    public ServerLevel getLevel() {
        return this.level;
    }

    public ServerPlayer getPlayer() {
        return this.player;
    }

    public ServerPlayer getEntity() {
        return this.player;
    }

    public CorpseEntity getCorpse() {
        return this.corpse;
    }

    public String getMobTypeId() {
        return this.corpse.getMobTypeId();
    }

    public ItemStack getTool() {
        return this.tool;
    }

    public boolean isOnStation() {
        return this.onStation;
    }

    public void addBonusDrop(ItemStack stack) {
        if (stack != null && !stack.isEmpty()) {
            this.bonusDrops.add(stack.copy());
        }
    }
}
