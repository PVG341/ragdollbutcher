package com.ragdollbutcher.block.entity;

import com.ragdollbutcher.block.ModularButcherTableBlock;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Block entity for {@link com.ragdollbutcher.block.ModularButcherTableBlock}.
 * Multi-tile tables store the mounted corpse UUID and occupied tile list on a single anchor tile,
 * while sibling tiles hold a back-pointer ({@link #masterPos}) so clicking or breaking any tile works cleanly.
 */
public class ButcherTableBlockEntity extends BlockEntity {
    @Nullable
    private UUID mountedCorpseUuid;
    @Nullable
    private BlockPos masterPos;
    private final List<BlockPos> occupiedTiles = new ArrayList<>();

    public ButcherTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BUTCHER_TABLE.get(), pos, state);
    }

    public boolean isOccupied() {
        return this.mountedCorpseUuid != null || this.masterPos != null;
    }

    @Nullable
    public BlockPos getMasterPos() {
        return this.masterPos;
    }

    @Nullable
    public UUID getMountedCorpseUuid() {
        return this.mountedCorpseUuid;
    }

    @Nullable
    public ButcherTableBlockEntity resolveMaster(Level level) {
        if (this.mountedCorpseUuid != null) {
            return this;
        }
        if (this.masterPos != null && level.getBlockEntity(this.masterPos) instanceof ButcherTableBlockEntity master) {
            return master;
        }
        return null;
    }

    @Nullable
    public CorpseEntity resolveMountedCorpse(ServerLevel level) {
        ButcherTableBlockEntity master = resolveMaster(level);
        if (master == null || master.mountedCorpseUuid == null) {
            return null;
        }
        Entity entity = level.getEntity(master.mountedCorpseUuid);
        if (entity instanceof CorpseEntity corpse && !corpse.isRemoved()) {
            return corpse;
        }
        return null;
    }

    /**
     * Resolves the corpse currently mounted on this table cluster on either the server or client.
     */
    @Nullable
    public CorpseEntity findMountedCorpse(Level level) {
        if (level instanceof ServerLevel serverLevel) {
            return resolveMountedCorpse(serverLevel);
        }
        ButcherTableBlockEntity master = resolveMaster(level);
        if (master == null) {
            return null;
        }
        BlockPos masterAnchor = master.getBlockPos();
        int searchRadius = Math.max(4, master.occupiedTiles.size() + 2);
        AABB searchBox = new AABB(masterAnchor).inflate(searchRadius, 4.0, searchRadius);
        List<CorpseEntity> candidates = level.getEntitiesOfClass(CorpseEntity.class, searchBox, c -> !c.isRemoved());
        for (CorpseEntity candidate : candidates) {
            if (master.mountedCorpseUuid != null && master.mountedCorpseUuid.equals(candidate.getUUID())) {
                return candidate;
            }
            if (candidate.getStationPos().map(masterAnchor::equals).orElse(false)) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * Returns the occupied tile of this table cluster closest to {@code referencePos}.
     */
    public BlockPos findNearestOccupiedTile(Level level, Vec3 referencePos) {
        ButcherTableBlockEntity master = resolveMaster(level);
        if (master == null) {
            return this.worldPosition;
        }
        if (master.occupiedTiles.isEmpty()) {
            return master.getBlockPos();
        }
        BlockPos best = master.getBlockPos();
        double bestDistSq = Double.MAX_VALUE;
        for (BlockPos tile : master.occupiedTiles) {
            double dx = (tile.getX() + 0.5) - referencePos.x;
            double dy = (tile.getY() + 1.0) - referencePos.y;
            double dz = (tile.getZ() + 0.5) - referencePos.z;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                best = tile;
            }
        }
        return best;
    }

    public void assignAsMaster(UUID corpseUuid, List<BlockPos> tiles) {
        this.mountedCorpseUuid = corpseUuid;
        this.masterPos = this.worldPosition;
        this.occupiedTiles.clear();
        for (BlockPos tile : tiles) {
            this.occupiedTiles.add(tile.immutable());
        }
        syncChanged();
        syncOccupiedState(true);
    }

    public void assignAsPart(BlockPos masterPos) {
        this.mountedCorpseUuid = null;
        this.masterPos = masterPos.immutable();
        this.occupiedTiles.clear();
        syncChanged();
        syncOccupiedState(true);
    }

    public void clearOccupancy(Level level) {
        ButcherTableBlockEntity master = resolveMaster(level);
        if (master != null && master != this) {
            master.clearOccupancy(level);
            return;
        }

        List<BlockPos> toClear = new ArrayList<>(this.occupiedTiles);
        this.mountedCorpseUuid = null;
        this.masterPos = null;
        this.occupiedTiles.clear();
        syncChanged();
        syncOccupiedState(false);

        for (BlockPos pos : toClear) {
            if (!pos.equals(this.worldPosition)
                    && level.isLoaded(pos)
                    && level.getBlockEntity(pos) instanceof ButcherTableBlockEntity part) {
                part.clearLocalState();
            }
        }
    }

    private void clearLocalState() {
        this.mountedCorpseUuid = null;
        this.masterPos = null;
        this.occupiedTiles.clear();
        syncChanged();
        syncOccupiedState(false);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        syncOccupiedState(isOccupied());
    }

    private void syncOccupiedState(boolean occupied) {
        if (this.level == null || this.level.isClientSide) {
            return;
        }
        BlockState state = getBlockState();
        if (state.hasProperty(ModularButcherTableBlock.OCCUPIED)
                && state.getValue(ModularButcherTableBlock.OCCUPIED) != occupied) {
            this.level.setBlock(this.worldPosition, state.setValue(ModularButcherTableBlock.OCCUPIED, occupied), Block.UPDATE_CLIENTS);
        }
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
        if (this.masterPos != null) {
            tag.putInt("MasterX", this.masterPos.getX());
            tag.putInt("MasterY", this.masterPos.getY());
            tag.putInt("MasterZ", this.masterPos.getZ());
        }
        if (!this.occupiedTiles.isEmpty()) {
            ListTag tilesList = new ListTag();
            for (BlockPos pos : this.occupiedTiles) {
                CompoundTag entry = new CompoundTag();
                entry.putInt("X", pos.getX());
                entry.putInt("Y", pos.getY());
                entry.putInt("Z", pos.getZ());
                tilesList.add(entry);
            }
            tag.put("OccupiedTiles", tilesList);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.mountedCorpseUuid = tag.hasUUID("MountedCorpse") ? tag.getUUID("MountedCorpse") : null;
        if (tag.contains("MasterX", Tag.TAG_INT)) {
            this.masterPos = new BlockPos(tag.getInt("MasterX"), tag.getInt("MasterY"), tag.getInt("MasterZ"));
        } else {
            this.masterPos = null;
        }
        this.occupiedTiles.clear();
        if (tag.contains("OccupiedTiles", Tag.TAG_LIST)) {
            ListTag tilesList = tag.getList("OccupiedTiles", Tag.TAG_COMPOUND);
            for (int i = 0; i < tilesList.size(); i++) {
                CompoundTag entry = tilesList.getCompound(i);
                this.occupiedTiles.add(new BlockPos(entry.getInt("X"), entry.getInt("Y"), entry.getInt("Z")));
            }
        }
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
