package com.ragdollbutcher.block.entity;

import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Block entity for {@link com.ragdollbutcher.block.MeatHookBlock}, holding the UUID of any suspended corpse.
 */
public class MeatHookBlockEntity extends BlockEntity {
    @Nullable
    private UUID mountedCorpseUuid;

    public MeatHookBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.MEAT_HOOK.get(), pos, state);
    }

    public boolean isOccupied() {
        return this.mountedCorpseUuid != null;
    }

    @Nullable
    public UUID getMountedCorpseUuid() {
        return this.mountedCorpseUuid;
    }

    public void setMountedCorpseUuid(@Nullable UUID mountedCorpseUuid) {
        this.mountedCorpseUuid = mountedCorpseUuid;
        syncChanged();
    }

    public void clearOccupancy() {
        this.mountedCorpseUuid = null;
        syncChanged();
    }

    @Nullable
    public CorpseEntity resolveMountedCorpse(ServerLevel level) {
        if (this.mountedCorpseUuid == null) {
            return null;
        }
        Entity entity = level.getEntity(this.mountedCorpseUuid);
        if (entity instanceof CorpseEntity corpse && !corpse.isRemoved()) {
            return corpse;
        }
        return null;
    }

    private void syncChanged() {
        setChanged();
        if (this.level != null && !this.level.isClientSide) {
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (this.mountedCorpseUuid != null) {
            tag.putUUID("MountedCorpse", this.mountedCorpseUuid);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.mountedCorpseUuid = tag.hasUUID("MountedCorpse") ? tag.getUUID("MountedCorpse") : null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
