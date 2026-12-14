package com.ragdollbutcher.entity;

import com.ragdollbutcher.block.MeatHookBlock;
import com.ragdollbutcher.block.ModularButcherTableBlock;
import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import com.ragdollbutcher.block.entity.MeatHookBlockEntity;
import com.ragdollbutcher.compat.CompatLoader;
import com.ragdollbutcher.compat.astikorcarts.AstikorCartCompat;
import com.ragdollbutcher.compat.diegesis.DiegesisCompatBridge;
import com.ragdollbutcher.compat.kubejs.KubeJSCompatBridge;
import com.ragdollbutcher.config.RagdollButcherConfig;
import com.ragdollbutcher.data.ButcherProfile;
import com.ragdollbutcher.data.ButcherProfileManager;
import com.ragdollbutcher.data.SizeTier;
import com.ragdollbutcher.integration.ragdollified.RagdollifiedBridge;
import com.ragdollbutcher.menu.CorpseLootMenu;
import com.ragdollbutcher.registry.ModItems;
import com.ragdollbutcher.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistent server-side corpse entity backed visually and physically by Ragdollified on the ground,
 * or statically posed on a Modular Butcher Table / Meat Hook with 0% physics CPU and Tier-2 bonus yields.
 */
public class CorpseEntity extends Entity implements MenuProvider {
    public static final int LOOT_SLOTS = 18;
    public static final int BUTCHER_COOLDOWN_TICKS = 10;
    private static final String SAVED_POSE_TAG_KEY = "Pose";

    private static final String[] VOLATILE_APPEARANCE_KEYS = {
            "Pos", "Motion", "Rotation", "FallDistance", "Fire", "Air", "OnGround",
            "PortalCooldown", "UUID", "Health", "HurtTime", "HurtByTimestamp", "DeathTime",
            "AbsorptionAmount", "ActiveEffects", "active_effects", "Brain", "Passengers",
            "Leash", "leash", "Attributes", "attributes", "SleepingX", "SleepingY", "SleepingZ",
            "AngerTime", "AngryAt", "Target", "HurtBy", "PersistenceRequired", "CanPickUpLoot",
            "LootTable", "LootTableSeed", "DeathLootTable"
    };

    private static final EntityDataAccessor<String> DATA_MOB_TYPE = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<CompoundTag> DATA_APPEARANCE = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> DATA_SAVED_POSE = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Byte> DATA_STATE = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_SIZE_TIER = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> DATA_SOURCE_RAGDOLL_ID = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_REMAINING_STEPS = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_MAX_STEPS = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_DESPAWN_TICKS = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_LOOT_COUNT = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_MOB_WIDTH = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_MOB_HEIGHT = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_IS_BABY = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Optional<BlockPos>> DATA_STATION_POS = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Float> DATA_STATION_YAW = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_TABLE_SPAN = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<UUID>> DATA_HOLDER_UUID = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> DATA_DRAG_PART = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_TOW_ROPE = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Optional<UUID>> DATA_CART_UUID = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> DATA_CART_ENTITY_ID = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_CART_SLOT = SynchedEntityData.defineId(
            CorpseEntity.class, EntityDataSerializers.INT);

    private final SimpleContainer lootInventory = new SimpleContainer(LOOT_SLOTS);
    private final List<ItemStack> butcherDrops = new ArrayList<>();
    private ItemStack primaryMeatSample = ItemStack.EMPTY;
    private ItemStack primaryHideSample = ItemStack.EMPTY;
    private int stationExtraMeatSpawned;
    private int stationExtraHideSpawned;
    private int missingCartTicks;
    private int originalSourceRagdollId = -1;
    private boolean hadInitialButcherDrops;
    private boolean poseSettled;
    private boolean suppressEmptyClamp;
    private long lastButcherGameTime = -1L;

    public CorpseEntity(EntityType<? extends CorpseEntity> entityType, Level level) {
        super(entityType, level);
        this.noPhysics = true;
        this.lootInventory.addListener(container -> {
            if (!this.level().isClientSide) {
                syncLootCount();
            }
        });
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_MOB_TYPE, "");
        builder.define(DATA_APPEARANCE, new CompoundTag());
        builder.define(DATA_SAVED_POSE, new CompoundTag());
        builder.define(DATA_STATE, (byte) CorpseState.GROUND.ordinal());
        builder.define(DATA_SIZE_TIER, (byte) SizeTier.MEDIUM.ordinal());
        builder.define(DATA_SOURCE_RAGDOLL_ID, -1);
        builder.define(DATA_REMAINING_STEPS, 0);
        builder.define(DATA_MAX_STEPS, 0);
        builder.define(DATA_DESPAWN_TICKS, 6000);
        builder.define(DATA_LOOT_COUNT, 0);
        builder.define(DATA_MOB_WIDTH, 0.9f);
        builder.define(DATA_MOB_HEIGHT, 1.4f);
        builder.define(DATA_IS_BABY, false);
        builder.define(DATA_STATION_POS, Optional.empty());
        builder.define(DATA_STATION_YAW, 0.0f);
        builder.define(DATA_TABLE_SPAN, 1);
        builder.define(DATA_HOLDER_UUID, Optional.empty());
        builder.define(DATA_DRAG_PART, 0);
        builder.define(DATA_TOW_ROPE, false);
        builder.define(DATA_CART_UUID, Optional.empty());
        builder.define(DATA_CART_ENTITY_ID, -1);
        builder.define(DATA_CART_SLOT, 0);
    }

    /**
     * Populates appearance, separated loot/butcher inventories, and initial death ragdoll id.
     */
    public void initializeFromVictim(LivingEntity victim,
                                     ButcherProfile profile,
                                     List<ItemStack> nonMeatLoot,
                                     List<ItemStack> meatDrops) {
        ResourceLocation mobKey = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType());
        this.entityData.set(DATA_MOB_TYPE, mobKey.toString());
        this.entityData.set(DATA_APPEARANCE, captureAppearance(victim));
        this.entityData.set(DATA_SAVED_POSE, new CompoundTag());
        if (victim.hasCustomName()) {
            this.setCustomName(victim.getCustomName());
        }

        this.entityData.set(DATA_MOB_WIDTH, victim.getBbWidth());
        this.entityData.set(DATA_MOB_HEIGHT, victim.getBbHeight());
        this.entityData.set(DATA_IS_BABY, victim.isBaby());
        this.entityData.set(DATA_SIZE_TIER, (byte) profile.sizeTier().ordinal());
        this.entityData.set(DATA_STATE, (byte) CorpseState.GROUND.ordinal());
        this.originalSourceRagdollId = victim.getId();
        this.entityData.set(DATA_SOURCE_RAGDOLL_ID, victim.getId());
        this.entityData.set(DATA_DESPAWN_TICKS, RagdollButcherConfig.CORPSE_LIFETIME_TICKS.get());
        this.entityData.set(DATA_STATION_POS, Optional.empty());
        this.entityData.set(DATA_STATION_YAW, 0.0f);
        this.entityData.set(DATA_TABLE_SPAN, 1);
        this.entityData.set(DATA_HOLDER_UUID, Optional.empty());
        this.entityData.set(DATA_DRAG_PART, 0);
        this.entityData.set(DATA_TOW_ROPE, false);
        this.entityData.set(DATA_CART_UUID, Optional.empty());
        this.entityData.set(DATA_CART_ENTITY_ID, -1);
        this.entityData.set(DATA_CART_SLOT, 0);

        this.suppressEmptyClamp = true;
        try {
            this.lootInventory.clearContent();
            for (ItemStack stack : nonMeatLoot) {
                if (stack.isEmpty()) {
                    continue;
                }
                ItemStack remainder = this.lootInventory.addItem(stack.copy());
                if (!remainder.isEmpty()) {
                    this.spawnAtLocation(remainder);
                }
            }

            this.butcherDrops.clear();
            this.primaryMeatSample = ItemStack.EMPTY;
            this.primaryHideSample = ItemStack.EMPTY;
            this.stationExtraMeatSpawned = 0;
            this.stationExtraHideSpawned = 0;
            for (ItemStack meat : meatDrops) {
                if (!meat.isEmpty()) {
                    this.butcherDrops.add(meat.copy());
                    if (meat.has(DataComponents.FOOD)) {
                        if (this.primaryMeatSample.isEmpty()) {
                            this.primaryMeatSample = meat.copyWithCount(1);
                        }
                    } else if (this.primaryHideSample.isEmpty()) {
                        this.primaryHideSample = meat.copyWithCount(1);
                    }
                }
            }
            if (this.primaryHideSample.isEmpty()) {
                this.primaryHideSample = resolveFallbackHideSample(mobKey.toString());
            }
            this.hadInitialButcherDrops = !this.butcherDrops.isEmpty();

            boolean butcherable = this.hadInitialButcherDrops
                    || profile.stationBonusLootTable().isPresent()
                    || victim.getType().is(ModTags.EntityTypes.FORCE_BUTCHERABLE)
                    || (RagdollButcherConfig.ENABLE_BOSS_VANILLA_BONUSES.get()
                            && (profile.sizeTier() == SizeTier.LARGE || profile.sizeTier() == SizeTier.COLOSSAL));
            int steps = butcherable ? profile.steps() : 0;
            this.entityData.set(DATA_MAX_STEPS, steps);
            this.entityData.set(DATA_REMAINING_STEPS, steps);
            this.entityData.set(DATA_DESPAWN_TICKS, RagdollButcherConfig.CORPSE_LIFETIME_TICKS.get());

            this.poseSettled = false;
            this.refreshDimensions();
        } finally {
            this.suppressEmptyClamp = false;
        }
        syncLootCount();
    }

    private static CompoundTag captureAppearance(LivingEntity victim) {
        CompoundTag tag = new CompoundTag();
        victim.saveWithoutId(tag);
        for (String volatileKey : VOLATILE_APPEARANCE_KEYS) {
            tag.remove(volatileKey);
        }
        tag.putFloat("Health", victim.getMaxHealth());
        return tag;
    }

    private void syncLootCount() {
        int count = 0;
        for (int i = 0; i < this.lootInventory.getContainerSize(); i++) {
            if (!this.lootInventory.getItem(i).isEmpty()) {
                count++;
            }
        }
        this.entityData.set(DATA_LOOT_COUNT, count);
        clampEmptyFastDespawn();
    }

    private void clampEmptyFastDespawn() {
        if (this.level().isClientSide
                || this.suppressEmptyClamp
                || getMobTypeId().isEmpty()
                || !isEmptyCorpse()) {
            return;
        }
        CorpseState state = getCorpseState();
        if (state.isPreserved() || state == CorpseState.CARRIED || state == CorpseState.DRAGGING) {
            return;
        }
        int fastLimit = RagdollButcherConfig.EMPTY_CORPSE_LIFETIME_TICKS.get();
        if (getDespawnTicks() > fastLimit) {
            this.entityData.set(DATA_DESPAWN_TICKS, fastLimit);
        }
    }

    private static ItemStack resolveFallbackHideSample(String mobTypeId) {
        return switch (mobTypeId) {
            case "minecraft:cow", "minecraft:mooshroom", "minecraft:hoglin",
                 "minecraft:horse", "minecraft:donkey", "minecraft:mule",
                 "minecraft:llama", "minecraft:trader_llama" -> new ItemStack(Items.LEATHER);
            case "minecraft:rabbit" -> new ItemStack(Items.RABBIT_HIDE);
            default -> ItemStack.EMPTY;
        };
    }

    public boolean isOnButcherStation() {
        CorpseState state = getCorpseState();
        return state == CorpseState.TABLE || state == CorpseState.HOOK;
    }

    private void stopServerSourceRagdoll() {
        if (this.level().isClientSide) {
            return;
        }
        int sourceId = this.originalSourceRagdollId > 0 ? this.originalSourceRagdollId : getSourceRagdollId();
        if (sourceId > 0) {
            RagdollifiedBridge.stopRagdoll(sourceId);
        }
        this.originalSourceRagdollId = -1;
        RagdollifiedBridge.stopRagdoll(this.getId());
    }

    public void mountOnTable(BlockPos anchorPos, Vec3 centerPos, float yaw, int span) {
        stopServerSourceRagdoll();
        CorpseMovementManager.untrackCorpse(this);
        this.entityData.set(DATA_STATE, (byte) CorpseState.TABLE.ordinal());
        this.entityData.set(DATA_STATION_POS, Optional.of(anchorPos.immutable()));
        this.entityData.set(DATA_STATION_YAW, yaw);
        this.entityData.set(DATA_TABLE_SPAN, Math.max(1, span));
        this.entityData.set(DATA_SOURCE_RAGDOLL_ID, -1);
        this.entityData.set(DATA_SAVED_POSE, new CompoundTag());
        this.entityData.set(DATA_HOLDER_UUID, Optional.empty());
        this.entityData.set(DATA_DRAG_PART, 0);
        this.entityData.set(DATA_TOW_ROPE, false);
        this.entityData.set(DATA_CART_UUID, Optional.empty());
        this.entityData.set(DATA_CART_ENTITY_ID, -1);
        this.entityData.set(DATA_CART_SLOT, 0);
        this.poseSettled = true;
        this.setPos(centerPos.x, centerPos.y, centerPos.z);
        this.setYRot(yaw);
        this.refreshDimensions();
    }

    public void mountOnHook(BlockPos hookPos, Vec3 hangPos, float yaw) {
        stopServerSourceRagdoll();
        CorpseMovementManager.untrackCorpse(this);
        this.entityData.set(DATA_STATE, (byte) CorpseState.HOOK.ordinal());
        this.entityData.set(DATA_STATION_POS, Optional.of(hookPos.immutable()));
        this.entityData.set(DATA_STATION_YAW, yaw);
        this.entityData.set(DATA_TABLE_SPAN, 1);
        this.entityData.set(DATA_SOURCE_RAGDOLL_ID, -1);
        this.entityData.set(DATA_SAVED_POSE, new CompoundTag());
        this.entityData.set(DATA_HOLDER_UUID, Optional.empty());
        this.entityData.set(DATA_DRAG_PART, 0);
        this.entityData.set(DATA_TOW_ROPE, false);
        this.entityData.set(DATA_CART_UUID, Optional.empty());
        this.entityData.set(DATA_CART_ENTITY_ID, -1);
        this.entityData.set(DATA_CART_SLOT, 0);
        this.poseSettled = true;
        this.setPos(hangPos.x, hangPos.y, hangPos.z);
        this.setYRot(yaw);
        this.refreshDimensions();
    }

    public void dismountToGround(Vec3 dropPos) {
        stopServerSourceRagdoll();
        CorpseMovementManager.untrackCorpse(this);
        notifyStationClear();
        this.entityData.set(DATA_STATE, (byte) CorpseState.GROUND.ordinal());
        this.entityData.set(DATA_STATION_POS, Optional.empty());
        this.entityData.set(DATA_TABLE_SPAN, 1);
        this.entityData.set(DATA_SOURCE_RAGDOLL_ID, -1);
        this.entityData.set(DATA_SAVED_POSE, new CompoundTag());
        this.entityData.set(DATA_HOLDER_UUID, Optional.empty());
        this.entityData.set(DATA_DRAG_PART, 0);
        this.entityData.set(DATA_TOW_ROPE, false);
        this.entityData.set(DATA_CART_UUID, Optional.empty());
        this.entityData.set(DATA_CART_ENTITY_ID, -1);
        this.entityData.set(DATA_CART_SLOT, 0);
        this.poseSettled = false;
        this.setPos(dropPos.x, dropPos.y, dropPos.z);
        this.refreshDimensions();
    }

    public void mountOnCart(Entity cart, int slot) {
        stopServerSourceRagdoll();
        CorpseMovementManager.untrackCorpse(this);
        notifyStationClear();
        this.entityData.set(DATA_STATE, (byte) CorpseState.CART.ordinal());
        this.entityData.set(DATA_STATION_POS, Optional.empty());
        this.entityData.set(DATA_TABLE_SPAN, 1);
        this.entityData.set(DATA_SOURCE_RAGDOLL_ID, -1);
        this.entityData.set(DATA_SAVED_POSE, new CompoundTag());
        this.entityData.set(DATA_HOLDER_UUID, Optional.empty());
        this.entityData.set(DATA_DRAG_PART, 0);
        this.entityData.set(DATA_TOW_ROPE, false);
        this.entityData.set(DATA_CART_UUID, Optional.of(cart.getUUID()));
        this.entityData.set(DATA_CART_ENTITY_ID, cart.getId());
        this.entityData.set(DATA_CART_SLOT, Math.max(0, slot));
        this.missingCartTicks = 0;
        this.poseSettled = true;
        Vec3 slotPos = AstikorCartCompat.computeCartSlotWorldPos(cart, slot, getSizeTier());
        this.setPos(slotPos.x, slotPos.y, slotPos.z);
        this.setYRot(cart.getYRot());
        this.refreshDimensions();
    }

    public void dismountFromCartToGround(Vec3 dropPos) {
        CorpseMovementManager.untrackCorpse(this);
        clearCartData();
        this.entityData.set(DATA_STATE, (byte) CorpseState.GROUND.ordinal());
        this.entityData.set(DATA_SOURCE_RAGDOLL_ID, -1);
        this.entityData.set(DATA_SAVED_POSE, new CompoundTag());
        this.entityData.set(DATA_HOLDER_UUID, Optional.empty());
        this.entityData.set(DATA_DRAG_PART, 0);
        this.entityData.set(DATA_TOW_ROPE, false);
        this.poseSettled = false;
        this.setPos(dropPos.x, dropPos.y, dropPos.z);
        this.refreshDimensions();
    }

    private void clearCartData() {
        this.entityData.set(DATA_CART_UUID, Optional.empty());
        this.entityData.set(DATA_CART_ENTITY_ID, -1);
        this.entityData.set(DATA_CART_SLOT, 0);
        this.missingCartTicks = 0;
    }

    public void startDragging(ServerPlayer player, int partIndex, boolean towRope) {
        clearCartData();
        this.entityData.set(DATA_STATE, (byte) CorpseState.DRAGGING.ordinal());
        this.entityData.set(DATA_HOLDER_UUID, Optional.of(player.getUUID()));
        this.entityData.set(DATA_DRAG_PART, Math.max(0, partIndex));
        this.entityData.set(DATA_TOW_ROPE, towRope);
        this.refreshDimensions();
    }

    public void startCarrying(ServerPlayer player) {
        stopServerSourceRagdoll();
        clearCartData();
        this.entityData.set(DATA_STATE, (byte) CorpseState.CARRIED.ordinal());
        this.entityData.set(DATA_HOLDER_UUID, Optional.of(player.getUUID()));
        this.entityData.set(DATA_DRAG_PART, 0);
        this.entityData.set(DATA_TOW_ROPE, false);
        this.entityData.set(DATA_SOURCE_RAGDOLL_ID, -1);
        this.entityData.set(DATA_SAVED_POSE, new CompoundTag());
        this.poseSettled = false;
        this.setPos(player.getX(), player.getY() + 0.9, player.getZ());
        this.setYRot(player.yBodyRot);
        this.refreshDimensions();
    }

    public void releaseToGround(Vec3 dropPos) {
        boolean wasCarried = getCorpseState() == CorpseState.CARRIED;
        clearCartData();
        this.entityData.set(DATA_STATE, (byte) CorpseState.GROUND.ordinal());
        this.entityData.set(DATA_HOLDER_UUID, Optional.empty());
        this.entityData.set(DATA_DRAG_PART, 0);
        this.entityData.set(DATA_TOW_ROPE, false);
        if (wasCarried) {
            this.entityData.set(DATA_SOURCE_RAGDOLL_ID, -1);
            this.entityData.set(DATA_SAVED_POSE, new CompoundTag());
            this.poseSettled = false;
        }
        this.setPos(dropPos.x, dropPos.y, dropPos.z);
        this.refreshDimensions();
    }

    private void notifyStationClear() {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        Optional<BlockPos> stationPosOpt = getStationPos();
        if (stationPosOpt.isEmpty()) {
            return;
        }
        BlockPos stationPos = stationPosOpt.get();
        this.entityData.set(DATA_STATION_POS, Optional.empty());
        if (!serverLevel.isLoaded(stationPos)) {
            return;
        }
        BlockEntity be = serverLevel.getBlockEntity(stationPos);
        if (be instanceof ButcherTableBlockEntity tableBe) {
            tableBe.clearOccupancy(serverLevel);
        } else if (be instanceof MeatHookBlockEntity hookBe) {
            hookBe.clearOccupancy();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level() instanceof ServerLevel serverLevel) {
            CorpseState state = getCorpseState();
            if (isOnButcherStation() && this.tickCount % 20 == 0) {
                Optional<BlockPos> stationPosOpt = getStationPos();
                if (stationPosOpt.isPresent() && serverLevel.isLoaded(stationPosOpt.get())) {
                    BlockState bs = serverLevel.getBlockState(stationPosOpt.get());
                    boolean validBlock = state == CorpseState.TABLE
                            ? bs.getBlock() instanceof ModularButcherTableBlock
                            : bs.getBlock() instanceof MeatHookBlock;
                    if (!validBlock) {
                        dismountToGround(this.position());
                    }
                }
            } else if (state == CorpseState.CART) {
                tickCartAttachment(serverLevel);
            }

            state = getCorpseState();
            if (!state.isPreserved() && state != CorpseState.CARRIED && state != CorpseState.DRAGGING) {
                clampEmptyFastDespawn();
                int remaining = getDespawnTicks() - 1;
                this.entityData.set(DATA_DESPAWN_TICKS, remaining);
                if (remaining <= 0) {
                    this.discard();
                }
            }
        }
    }

    private void tickCartAttachment(ServerLevel serverLevel) {
        Entity cart = resolveCartEntity(serverLevel);
        if (cart != null && !cart.isRemoved()) {
            this.missingCartTicks = 0;
            if (getCartEntityId() != cart.getId()) {
                this.entityData.set(DATA_CART_ENTITY_ID, cart.getId());
            }
            Vec3 slotPos = AstikorCartCompat.computeCartSlotWorldPos(cart, getCartSlot(), getSizeTier());
            this.setPos(slotPos.x, slotPos.y, slotPos.z);
            this.setYRot(cart.getYRot());
            return;
        }
        if (cart != null && cart.getRemovalReason() == RemovalReason.CHANGED_DIMENSION) {
            return;
        }
        this.missingCartTicks++;
        if ((cart != null && cart.isRemoved()) || this.missingCartTicks > 20) {
            dismountFromCartToGround(this.position().add(0.0, 0.25, 0.0));
        }
    }

    @Nullable
    private Entity resolveCartEntity(ServerLevel level) {
        Optional<UUID> uuidOpt = getCartUuid();
        if (uuidOpt.isPresent()) {
            Entity byUuid = level.getEntity(uuidOpt.get());
            if (byUuid != null) {
                return byUuid;
            }
        }
        int id = getCartEntityId();
        return id >= 0 ? level.getEntity(id) : null;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!this.level().isClientSide && reason.shouldDestroy()) {
            CorpseMovementManager.untrackCorpse(this);
            notifyStationClear();
            stopServerSourceRagdoll();
        }
        super.remove(reason);
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        CorpseState state = getCorpseState();
        if (state == CorpseState.HOOK) {
            return switch (getSizeTier()) {
                case SMALL -> EntityDimensions.scalable(0.55f, 0.85f);
                case MEDIUM -> EntityDimensions.scalable(0.75f, 1.35f);
                default -> EntityDimensions.scalable(0.85f, 1.4f);
            };
        }
        if (state == CorpseState.CARRIED || state == CorpseState.CART) {
            return EntityDimensions.scalable(0.1f, 0.1f);
        }
        return switch (getSizeTier()) {
            case SMALL -> EntityDimensions.scalable(0.6f, 0.35f);
            case MEDIUM -> EntityDimensions.scalable(1.1f, 0.45f);
            case LARGE -> EntityDimensions.scalable(2.2f, 0.9f);
            case COLOSSAL -> EntityDimensions.scalable(4.0f, 1.4f);
        };
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        AABB box = super.getBoundingBoxForCulling();
        if (isOnButcherStation()) {
            double inflate = switch (getSizeTier()) {
                case SMALL -> 0.5;
                case MEDIUM -> 1.0;
                case LARGE -> 2.5;
                case COLOSSAL -> 6.0;
            };
            return box.inflate(inflate);
        }
        if (getCorpseState() == CorpseState.CART) {
            double inflate = switch (getSizeTier()) {
                case LARGE -> 4.0;
                case COLOSSAL -> 6.5;
                default -> 2.5;
            };
            return box.inflate(inflate);
        }
        if (getCorpseState() == CorpseState.DRAGGING && isTowRoped()) {
            return box.inflate(12.0);
        }
        return box;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_SIZE_TIER.equals(key) || DATA_STATE.equals(key)) {
            this.refreshDimensions();
        }
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return !isOnButcherStation() && RagdollButcherConfig.ALLOW_PORTAL_TRANSPORT.get();
    }

    @Override
    public Entity changeDimension(DimensionTransition transition) {
        Entity moved = super.changeDimension(transition);
        if (moved instanceof CorpseEntity movedCorpse) {
            movedCorpse.setSourceRagdollId(-1);
            movedCorpse.setPoseSettled(false);
        }
        return moved;
    }

    @Override
    public boolean isPickable() {
        CorpseState state = getCorpseState();
        return state != CorpseState.CARRIED && state != CorpseState.CART;
    }

    public double getBaseInteractionRange() {
        double base = RagdollButcherConfig.CORPSE_INTERACTION_RANGE.get();
        double sizeOffset = switch (getSizeTier()) {
            case SMALL -> 0.0;
            case MEDIUM -> 0.2;
            case LARGE -> 1.2;
            case COLOSSAL -> 4.5;
        };
        if (getCorpseState() == CorpseState.TABLE) {
            sizeOffset = Math.max(sizeOffset, getTableSpan() * 0.55 + 0.6);
        } else if (getCorpseState() == CorpseState.HOOK) {
            sizeOffset = Math.max(sizeOffset, 1.0);
        }
        return base + sizeOffset;
    }

    public boolean isWithinReach(Player player) {
        return isWithinDistance(player, getBaseInteractionRange());
    }

    public boolean isWithinMenuReach(Player player) {
        return isWithinDistance(player, getBaseInteractionRange() + 0.6);
    }

    private boolean isWithinDistance(Player player, double maxReach) {
        if (player == null || player.isRemoved() || player.level() != this.level()) {
            return false;
        }
        double maxReachSq = maxReach * maxReach;
        if (player.position().distanceToSqr(this.position()) <= maxReachSq) {
            return true;
        }
        Vec3 eye = player.getEyePosition();
        AABB box = this.getBoundingBox();
        double cx = Mth.clamp(eye.x, box.minX, box.maxX);
        double cy = Mth.clamp(eye.y, box.minY, box.maxY);
        double cz = Mth.clamp(eye.z, box.minZ, box.maxZ);
        return eye.distanceToSqr(cx, cy, cz) <= maxReachSq;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer serverPlayer) {
            handlePlayerInteract(serverPlayer, hand, null);
        }
        return InteractionResult.sidedSuccess(this.level().isClientSide);
    }

    public void handlePlayerInteract(ServerPlayer player, InteractionHand hand) {
        handlePlayerInteract(player, hand, null);
    }

    /**
     * Unified server-side handler for direct bounding-box clicks, station clicks, and limb-raycast clicks.
     */
    public boolean canBeCarvedWith(ItemStack held) {
        if (this.isRemoved() || getRemainingSteps() <= 0 || held.isEmpty()) {
            return false;
        }
        ButcherProfile profile = resolveMobEntityType()
                .map(ButcherProfileManager.INSTANCE::resolve)
                .orElseGet(() -> ButcherProfile.defaultFor(EntityType.PIG));
        TagKey<Item> requiredToolTag = TagKey.create(Registries.ITEM, profile.toolTag());
        return held.is(requiredToolTag);
    }

    public int resolveBloodColor() {
        return resolveMobEntityType()
                .map(ButcherProfileManager.INSTANCE::resolve)
                .map(ButcherProfile::bloodColor)
                .orElse(0x9E1B1B);
    }

    /**
     * Executes a single carving step triggered from an external station view such as Diegesis.
     *
     * @return {@code true} if a step was consumed or the corpse completed.
     */
    public boolean carveFromStation(ServerPlayer player, ItemStack knife, @Nullable Vec3 hitPos) {
        return carveFromDiegesis(player, knife, hitPos, true);
    }

    /**
     * Executes a single carving step triggered from a Diegesis station view (table or ground corpse).
     *
     * @return {@code true} if a step was consumed or the corpse completed.
     */
    public boolean carveFromDiegesis(ServerPlayer player,
                                     ItemStack knife,
                                     @Nullable Vec3 hitPos,
                                     boolean requireTable) {
        boolean validState = requireTable ? isOnButcherStation() : getCorpseState() == CorpseState.GROUND;
        if (this.isRemoved() || !validState || !canBeCarvedWith(knife)) {
            return false;
        }
        ButcherProfile profile = resolveMobEntityType()
                .map(ButcherProfileManager.INSTANCE::resolve)
                .orElseGet(() -> ButcherProfile.defaultFor(EntityType.PIG));
        int beforeSteps = getRemainingSteps();
        Vec3 effectiveHit = hitPos != null ? hitPos : this.position().add(0.0, this.getBbHeight() * 0.5, 0.0);
        performButcherCut(player, knife, profile, effectiveHit);
        return this.isRemoved() || getRemainingSteps() < beforeSteps;
    }

    public void handlePlayerInteract(ServerPlayer player, InteractionHand hand, @Nullable Vec3 hitPos) {
        if (hand != InteractionHand.MAIN_HAND || this.isRemoved() || !isWithinReach(player)) {
            return;
        }

        if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty() && isOnButcherStation()) {
            dismountToGround(player.position().add(0.0, 0.25, 0.0));
            player.displayClientMessage(
                    Component.translatable("message.ragdollbutcher.corpse_dismounted", getMobDisplayName()),
                    true);
            return;
        }

        ButcherProfile profile = resolveMobEntityType()
                .map(ButcherProfileManager.INSTANCE::resolve)
                .orElseGet(() -> ButcherProfile.defaultFor(EntityType.PIG));
        TagKey<Item> requiredToolTag = TagKey.create(Registries.ITEM, profile.toolTag());
        ItemStack held = player.getMainHandItem();

        if (held.is(ModItems.TOW_ROPE.get())) {
            CorpseMovementManager.handleTowRopeInteract(player, this, held);
            return;
        }

        if (held.is(requiredToolTag) || held.is(ModTags.Items.BUTCHER_KNIVES)) {
            if (getRemainingSteps() <= 0) {
                player.displayClientMessage(
                        Component.translatable("message.ragdollbutcher.not_butcherable"),
                        true);
                return;
            }
            if (!held.is(requiredToolTag)) {
                player.displayClientMessage(
                        Component.translatable("message.ragdollbutcher.wrong_tool"),
                        true);
                return;
            }
            if (!player.isSecondaryUseActive() && getCorpseState() == CorpseState.TABLE) {
                BlockPos openPos = getStationPos().orElse(null);
                if (openPos != null) {
                    if (this.level().getBlockEntity(openPos) instanceof ButcherTableBlockEntity tableBe) {
                        openPos = tableBe.findNearestOccupiedTile(this.level(), player.position());
                    }
                    if (DiegesisCompatBridge.tryOpenButcherTable(player, openPos)) {
                        return;
                    }
                }
            }
            performButcherCut(player, held, profile, hitPos);
            return;
        }

        player.openMenu(this, buf -> buf.writeVarInt(this.getId()));
    }

    private void performButcherCut(ServerPlayer player,
                                   ItemStack knife,
                                   ButcherProfile profile,
                                   @Nullable Vec3 hitPos) {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }

        long now = serverLevel.getGameTime();
        if (this.lastButcherGameTime >= 0L && now - this.lastButcherGameTime < BUTCHER_COOLDOWN_TICKS) {
            return;
        }
        this.lastButcherGameTime = now;

        Vec3 effectPos = resolveEffectPosition(hitPos);

        int prevRemaining = getRemainingSteps();
        if (prevRemaining <= 0) {
            return;
        }
        boolean onStation = isOnButcherStation();
        List<ItemStack> stepBonusDrops = new ArrayList<>();
        if (!KubeJSCompatBridge.fireButcherStep(serverLevel, player, this, knife, onStation, stepBonusDrops)) {
            return;
        }
        for (ItemStack bonus : stepBonusDrops) {
            spawnPoppedItem(serverLevel, effectPos, bonus);
        }

        int nextRemaining = Math.max(0, prevRemaining - 1);
        this.entityData.set(DATA_REMAINING_STEPS, nextRemaining);

        player.swing(InteractionHand.MAIN_HAND, true);
        if (!player.getAbilities().instabuild) {
            knife.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
        }

        double yieldMultiplier = onStation
                ? Math.max(profile.stationBonusMultiplier(), RagdollButcherConfig.STATION_BONUS_MULTIPLIER.get())
                : 1.0;

        int totalItemsRemaining = countTotalButcherItems();
        int itemsToRelease = nextRemaining == 0 ? totalItemsRemaining : (totalItemsRemaining / prevRemaining);
        popButcherItems(itemsToRelease, serverLevel, effectPos, yieldMultiplier);

        if (nextRemaining == 0) {
            if (onStation) {
                ensureMinimumStationExtras(serverLevel, effectPos);
                grantStationBonusYields(serverLevel, player, profile, effectPos);
            } else if (!this.hadInitialButcherDrops
                    && RagdollButcherConfig.ENABLE_BOSS_VANILLA_BONUSES.get()
                    && getMaxSteps() > 0) {
                SizeTier tier = getSizeTier();
                if (tier == SizeTier.LARGE || tier == SizeTier.COLOSSAL) {
                    int boneCount = tier == SizeTier.LARGE
                            ? 2 + serverLevel.random.nextInt(3)
                            : 4 + serverLevel.random.nextInt(5);
                    spawnPoppedItem(serverLevel, effectPos, new ItemStack(Items.BONE, boneCount));
                }
            }
        }

        spawnCarvingEffects(serverLevel, effectPos, profile.bloodColor(), nextRemaining == 0);

        if (nextRemaining > 0) {
            int completed = Math.max(0, getMaxSteps() - nextRemaining);
            player.displayClientMessage(
                    Component.translatable("message.ragdollbutcher.carving_progress", completed, getMaxSteps()),
                    true);
        } else {
            List<ItemStack> completeBonusDrops = new ArrayList<>();
            KubeJSCompatBridge.fireButcherComplete(serverLevel, player, this, knife, onStation, completeBonusDrops);
            for (ItemStack bonus : completeBonusDrops) {
                spawnPoppedItem(serverLevel, effectPos, bonus);
            }
            notifyStationClear();
            spillUnlootedItems();
            player.displayClientMessage(
                    Component.translatable("message.ragdollbutcher.carving_complete", getMobDisplayName()),
                    true);
            this.discard();
        }
    }

    private void grantStationBonusYields(ServerLevel level,
                                         ServerPlayer player,
                                         ButcherProfile profile,
                                         Vec3 effectPos) {
        if (profile.stationBonusLootTable().isPresent()) {
            ResourceKey<LootTable> key = ResourceKey.create(
                    Registries.LOOT_TABLE, profile.stationBonusLootTable().get());
            LootTable bonusTable = level.getServer().reloadableRegistries().getLootTable(key);
            LootParams params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.ORIGIN, effectPos)
                    .withOptionalParameter(LootContextParams.THIS_ENTITY, player)
                    .create(LootContextParamSets.GIFT);
            for (ItemStack bonus : bonusTable.getRandomItems(params)) {
                if (!bonus.isEmpty()) {
                    spawnPoppedItem(level, effectPos, bonus);
                }
            }
        }

        boolean allowByproducts = this.hadInitialButcherDrops || RagdollButcherConfig.ENABLE_BOSS_VANILLA_BONUSES.get();
        if (!allowByproducts) {
            return;
        }

        if (CompatLoader.isFarmersDelightLoaded()) {
            String mobId = getMobTypeId();
            if ("minecraft:pig".equals(mobId) || "minecraft:hoglin".equals(mobId)) {
                BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("farmersdelight", "ham"))
                        .ifPresent(hamItem -> spawnPoppedItem(level, effectPos, new ItemStack(hamItem, 1)));
            }
        }

        SizeTier tier = getSizeTier();
        switch (tier) {
            case SMALL -> {
                if (level.random.nextFloat() < 0.5f) {
                    spawnPoppedItem(level, effectPos, new ItemStack(ModItems.TALLOW.get(), 1));
                }
                spawnPoppedItem(level, effectPos, new ItemStack(Items.BONE, 1));
            }
            case MEDIUM -> {
                spawnPoppedItem(level, effectPos,
                        new ItemStack(ModItems.TALLOW.get(), 1 + level.random.nextInt(2)));
                spawnPoppedItem(level, effectPos,
                        new ItemStack(Items.BONE, 1 + level.random.nextInt(2)));
            }
            case LARGE -> {
                spawnPoppedItem(level, effectPos,
                        new ItemStack(ModItems.TALLOW.get(), 2 + level.random.nextInt(3)));
                spawnPoppedItem(level, effectPos,
                        new ItemStack(Items.BONE, 4 + level.random.nextInt(4)));
                if (!this.hadInitialButcherDrops && RagdollButcherConfig.ENABLE_BOSS_VANILLA_BONUSES.get()) {
                    spawnPoppedItem(level, effectPos,
                            new ItemStack(Items.LEATHER, 2 + level.random.nextInt(2)));
                    if ("minecraft:warden".equals(getMobTypeId())) {
                        spawnPoppedItem(level, effectPos,
                                new ItemStack(Items.SCULK, 1 + level.random.nextInt(2)));
                    }
                }
            }
            case COLOSSAL -> {
                spawnPoppedItem(level, effectPos,
                        new ItemStack(ModItems.TALLOW.get(), 4 + level.random.nextInt(3)));
                spawnPoppedItem(level, effectPos,
                        new ItemStack(Items.BONE, 8 + level.random.nextInt(7)));
                if (!this.hadInitialButcherDrops && RagdollButcherConfig.ENABLE_BOSS_VANILLA_BONUSES.get()) {
                    spawnPoppedItem(level, effectPos,
                            new ItemStack(Items.BONE_BLOCK, 1 + level.random.nextInt(2)));
                    spawnPoppedItem(level, effectPos,
                            new ItemStack(Items.LEATHER, 2 + level.random.nextInt(3)));
                }
            }
        }
    }

    private Vec3 resolveEffectPosition(@Nullable Vec3 hitPos) {
        if (hitPos != null
                && Double.isFinite(hitPos.x) && Double.isFinite(hitPos.y) && Double.isFinite(hitPos.z)) {
            double maxEffectRadius = getBaseInteractionRange() + 2.5;
            if (hitPos.distanceToSqr(this.position()) <= maxEffectRadius * maxEffectRadius) {
                return hitPos;
            }
        }
        return this.position().add(0.0, 0.3, 0.0);
    }

    private int countTotalButcherItems() {
        int total = 0;
        for (ItemStack stack : this.butcherDrops) {
            total += stack.getCount();
        }
        return total;
    }

    private void popButcherItems(int countToRelease, ServerLevel level, Vec3 effectPos, double multiplier) {
        if (countToRelease <= 0 || this.butcherDrops.isEmpty()) {
            return;
        }
        int remainingToPop = countToRelease;
        Iterator<ItemStack> iterator = this.butcherDrops.iterator();
        while (iterator.hasNext() && remainingToPop > 0) {
            ItemStack stack = iterator.next();
            if (stack.isEmpty()) {
                iterator.remove();
                continue;
            }
            int take = Math.min(remainingToPop, stack.getCount());
            int totalSpawn = take;
            if (multiplier > 1.0) {
                totalSpawn = (int) Math.ceil(take * multiplier);
            }

            int extraCount = Math.max(0, totalSpawn - take);
            if (extraCount > 0) {
                if (stack.has(DataComponents.FOOD)) {
                    this.stationExtraMeatSpawned += extraCount;
                } else {
                    this.stationExtraHideSpawned += extraCount;
                }
            }

            ItemStack dropStack = stack.copyWithCount(totalSpawn);
            stack.shrink(take);
            if (stack.isEmpty()) {
                iterator.remove();
            }
            remainingToPop -= take;
            spawnPoppedItem(level, effectPos, dropStack);
        }
    }

    private void ensureMinimumStationExtras(ServerLevel level, Vec3 effectPos) {
        if (!this.primaryMeatSample.isEmpty() && this.stationExtraMeatSpawned < 2) {
            int deficit = 2 - this.stationExtraMeatSpawned;
            spawnPoppedItem(level, effectPos, this.primaryMeatSample.copyWithCount(deficit));
            this.stationExtraMeatSpawned += deficit;
        }
        if (!this.primaryHideSample.isEmpty() && this.stationExtraHideSpawned < 1) {
            int deficit = 1 - this.stationExtraHideSpawned;
            spawnPoppedItem(level, effectPos, this.primaryHideSample.copyWithCount(deficit));
            this.stationExtraHideSpawned += deficit;
        }
    }

    private void spawnPoppedItem(ServerLevel level, Vec3 pos, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        int maxStack = stack.getMaxStackSize();
        int remaining = stack.getCount();
        while (remaining > 0) {
            int slice = Math.min(remaining, maxStack);
            ItemEntity itemEntity = new ItemEntity(level, pos.x, pos.y + 0.15, pos.z, stack.copyWithCount(slice));
            double vx = (level.random.nextDouble() - 0.5) * 0.14;
            double vy = 0.18 + level.random.nextDouble() * 0.08;
            double vz = (level.random.nextDouble() - 0.5) * 0.14;
            itemEntity.setDeltaMovement(vx, vy, vz);
            level.addFreshEntity(itemEntity);
            remaining -= slice;
        }
    }

    private void spawnCarvingEffects(ServerLevel level, Vec3 pos, int bloodRgb, boolean finalCut) {
        float r = ((bloodRgb >> 16) & 0xFF) / 255.0f;
        float g = ((bloodRgb >> 8) & 0xFF) / 255.0f;
        float b = (bloodRgb & 0xFF) / 255.0f;
        DustParticleOptions bloodDust = new DustParticleOptions(new Vector3f(r, g, b), 1.15f);

        level.sendParticles(bloodDust, pos.x, pos.y + 0.1, pos.z, finalCut ? 28 : 12, 0.25, 0.18, 0.25, 0.05);
        if (finalCut) {
            level.sendParticles(ParticleTypes.POOF, pos.x, pos.y + 0.2, pos.z, 10, 0.3, 0.2, 0.3, 0.02);
            level.playSound(null, pos.x, pos.y, pos.z,
                    SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.85f, 0.62f);
            level.playSound(null, pos.x, pos.y, pos.z,
                    SoundEvents.SKELETON_STEP, SoundSource.PLAYERS, 0.65f, 0.9f);
        } else {
            float shearPitch = 0.78f + level.random.nextFloat() * 0.18f;
            float squishPitch = 1.1f + level.random.nextFloat() * 0.2f;
            level.playSound(null, pos.x, pos.y, pos.z,
                    SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.7f, shearPitch);
            level.playSound(null, pos.x, pos.y, pos.z,
                    SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.35f, squishPitch);
        }
    }

    private void spillUnlootedItems() {
        for (int i = 0; i < this.lootInventory.getContainerSize(); i++) {
            ItemStack stack = this.lootInventory.removeItemNoUpdate(i);
            if (!stack.isEmpty()) {
                this.spawnAtLocation(stack);
            }
        }
        syncLootCount();
    }

    public Optional<EntityType<?>> resolveMobEntityType() {
        ResourceLocation id = ResourceLocation.tryParse(getMobTypeId());
        if (id == null) {
            return Optional.empty();
        }
        return BuiltInRegistries.ENTITY_TYPE.getOptional(id);
    }

    @Override
    public Component getDisplayName() {
        return getMobDisplayName();
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new CorpseLootMenu(containerId, playerInventory, this);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compound) {
        if (compound.contains("MobType", Tag.TAG_STRING)) {
            this.entityData.set(DATA_MOB_TYPE, compound.getString("MobType"));
        }
        if (getMobTypeId().isEmpty()) {
            this.entityData.set(DATA_MOB_TYPE, "minecraft:pig");
        }
        if (compound.contains("Appearance", Tag.TAG_COMPOUND)) {
            this.entityData.set(DATA_APPEARANCE, compound.getCompound("Appearance").copy());
        }
        if (compound.contains("SavedPose", Tag.TAG_INT_ARRAY)) {
            setSavedPoseData(compound.getIntArray("SavedPose"));
        } else {
            this.entityData.set(DATA_SAVED_POSE, new CompoundTag());
        }

        if (compound.contains("StationX", Tag.TAG_INT)) {
            BlockPos stationPos = new BlockPos(
                    compound.getInt("StationX"),
                    compound.getInt("StationY"),
                    compound.getInt("StationZ"));
            this.entityData.set(DATA_STATION_POS, Optional.of(stationPos));
        } else {
            this.entityData.set(DATA_STATION_POS, Optional.empty());
        }
        this.entityData.set(DATA_STATION_YAW, compound.getFloat("StationYaw"));
        this.entityData.set(DATA_TABLE_SPAN,
                compound.contains("TableSpan", Tag.TAG_INT) ? Math.max(1, compound.getInt("TableSpan")) : 1);

        CorpseState loadedState = CorpseState.byOrdinal(compound.getByte("State"));
        if (loadedState == CorpseState.DRAGGING || loadedState == CorpseState.CARRIED) {
            loadedState = CorpseState.GROUND;
        }
        this.entityData.set(DATA_STATE, (byte) loadedState.ordinal());
        this.entityData.set(DATA_HOLDER_UUID, Optional.empty());
        this.entityData.set(DATA_DRAG_PART, 0);
        this.entityData.set(DATA_TOW_ROPE, false);
        if (loadedState == CorpseState.CART && compound.hasUUID("CartUuid")) {
            this.entityData.set(DATA_CART_UUID, Optional.of(compound.getUUID("CartUuid")));
            this.entityData.set(DATA_CART_SLOT, Math.max(0, compound.getInt("CartSlot")));
            this.entityData.set(DATA_CART_ENTITY_ID, -1);
        } else {
            clearCartData();
            if (loadedState == CorpseState.CART) {
                this.entityData.set(DATA_STATE, (byte) CorpseState.GROUND.ordinal());
            }
        }

        SizeTier[] tiers = SizeTier.values();
        int tierOrdinal = compound.getByte("SizeTier");
        SizeTier tier = tierOrdinal >= 0 && tierOrdinal < tiers.length ? tiers[tierOrdinal] : SizeTier.MEDIUM;
        this.entityData.set(DATA_SIZE_TIER, (byte) tier.ordinal());
        this.entityData.set(DATA_REMAINING_STEPS, Math.max(0, compound.getInt("RemainingSteps")));
        this.entityData.set(DATA_MAX_STEPS, Math.max(0, compound.getInt("MaxSteps")));
        this.entityData.set(DATA_DESPAWN_TICKS,
                compound.contains("DespawnTicks", Tag.TAG_INT)
                        ? compound.getInt("DespawnTicks")
                        : RagdollButcherConfig.CORPSE_LIFETIME_TICKS.get());
        this.entityData.set(DATA_MOB_WIDTH,
                compound.contains("MobWidth", Tag.TAG_FLOAT) ? compound.getFloat("MobWidth") : 0.9f);
        this.entityData.set(DATA_MOB_HEIGHT,
                compound.contains("MobHeight", Tag.TAG_FLOAT) ? compound.getFloat("MobHeight") : 1.4f);
        this.entityData.set(DATA_IS_BABY, compound.getBoolean("IsBaby"));
        this.poseSettled = compound.getBoolean("PoseSettled");
        // DATA_SOURCE_RAGDOLL_ID stays -1 across reload so clients spawn from saved appearance & pose.
        this.entityData.set(DATA_SOURCE_RAGDOLL_ID, -1);

        this.suppressEmptyClamp = true;
        try {
            this.lootInventory.clearContent();
            if (compound.contains("LootInventory", Tag.TAG_COMPOUND)) {
                NonNullList<ItemStack> loadedLoot = NonNullList.withSize(LOOT_SLOTS, ItemStack.EMPTY);
                ContainerHelper.loadAllItems(compound.getCompound("LootInventory"), loadedLoot, this.registryAccess());
                for (int i = 0; i < LOOT_SLOTS; i++) {
                    this.lootInventory.setItem(i, loadedLoot.get(i));
                }
            }

            this.butcherDrops.clear();
            if (compound.contains("ButcherDrops", Tag.TAG_LIST)) {
                ListTag list = compound.getList("ButcherDrops", Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    ItemStack stack = ItemStack.parseOptional(this.registryAccess(), list.getCompound(i));
                    if (!stack.isEmpty()) {
                        this.butcherDrops.add(stack);
                    }
                }
            }
            this.primaryMeatSample = compound.contains("PrimaryMeatSample", Tag.TAG_COMPOUND)
                    ? ItemStack.parseOptional(this.registryAccess(), compound.getCompound("PrimaryMeatSample"))
                    : ItemStack.EMPTY;
            this.primaryHideSample = compound.contains("PrimaryHideSample", Tag.TAG_COMPOUND)
                    ? ItemStack.parseOptional(this.registryAccess(), compound.getCompound("PrimaryHideSample"))
                    : ItemStack.EMPTY;
            this.stationExtraMeatSpawned = Math.max(0, compound.getInt("StationExtraMeat"));
            this.stationExtraHideSpawned = Math.max(0, compound.getInt("StationExtraHide"));
            this.hadInitialButcherDrops = compound.contains("HadInitialButcherDrops", Tag.TAG_BYTE)
                    ? compound.getBoolean("HadInitialButcherDrops")
                    : !this.butcherDrops.isEmpty();

            this.refreshDimensions();
        } finally {
            this.suppressEmptyClamp = false;
        }
        syncLootCount();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compound) {
        compound.putString("MobType", getMobTypeId());
        compound.put("Appearance", getAppearanceTag().copy());
        int[] savedPose = getSavedPoseData();
        if (savedPose.length > 0) {
            compound.putIntArray("SavedPose", savedPose);
        }
        getStationPos().ifPresent(pos -> {
            compound.putInt("StationX", pos.getX());
            compound.putInt("StationY", pos.getY());
            compound.putInt("StationZ", pos.getZ());
        });
        compound.putFloat("StationYaw", getStationYaw());
        compound.putInt("TableSpan", getTableSpan());
        getCartUuid().ifPresent(uuid -> {
            compound.putUUID("CartUuid", uuid);
            compound.putInt("CartSlot", getCartSlot());
        });
        compound.putByte("State", (byte) getCorpseState().ordinal());
        compound.putByte("SizeTier", (byte) getSizeTier().ordinal());
        compound.putInt("RemainingSteps", getRemainingSteps());
        compound.putInt("MaxSteps", getMaxSteps());
        compound.putInt("DespawnTicks", getDespawnTicks());
        compound.putFloat("MobWidth", getMobWidth());
        compound.putFloat("MobHeight", getMobHeight());
        compound.putBoolean("IsBaby", isBabyCorpse());
        compound.putBoolean("PoseSettled", this.poseSettled);
        compound.putBoolean("HadInitialButcherDrops", this.hadInitialButcherDrops);
        compound.putInt("StationExtraMeat", this.stationExtraMeatSpawned);
        compound.putInt("StationExtraHide", this.stationExtraHideSpawned);
        if (!this.primaryMeatSample.isEmpty()) {
            compound.put("PrimaryMeatSample", this.primaryMeatSample.save(this.registryAccess()));
        }
        if (!this.primaryHideSample.isEmpty()) {
            compound.put("PrimaryHideSample", this.primaryHideSample.save(this.registryAccess()));
        }

        NonNullList<ItemStack> savedLoot = NonNullList.withSize(LOOT_SLOTS, ItemStack.EMPTY);
        for (int i = 0; i < LOOT_SLOTS; i++) {
            savedLoot.set(i, this.lootInventory.getItem(i));
        }
        CompoundTag lootTag = new CompoundTag();
        ContainerHelper.saveAllItems(lootTag, savedLoot, this.registryAccess());
        compound.put("LootInventory", lootTag);

        ListTag meatList = new ListTag();
        for (ItemStack stack : this.butcherDrops) {
            if (!stack.isEmpty()) {
                meatList.add(stack.save(this.registryAccess()));
            }
        }
        compound.put("ButcherDrops", meatList);
    }

    public String getMobTypeId() {
        return this.entityData.get(DATA_MOB_TYPE);
    }

    public CompoundTag getAppearanceTag() {
        return this.entityData.get(DATA_APPEARANCE);
    }

    public int[] getSavedPoseData() {
        CompoundTag tag = this.entityData.get(DATA_SAVED_POSE);
        return tag.contains(SAVED_POSE_TAG_KEY, Tag.TAG_INT_ARRAY)
                ? tag.getIntArray(SAVED_POSE_TAG_KEY)
                : new int[0];
    }

    public void setSavedPoseData(int[] poseData) {
        CompoundTag tag = new CompoundTag();
        if (poseData != null && poseData.length > 0) {
            tag.putIntArray(SAVED_POSE_TAG_KEY, poseData.clone());
        }
        this.entityData.set(DATA_SAVED_POSE, tag);
    }

    public Optional<BlockPos> getStationPos() {
        return this.entityData.get(DATA_STATION_POS);
    }

    public float getStationYaw() {
        return this.entityData.get(DATA_STATION_YAW);
    }

    public int getTableSpan() {
        return this.entityData.get(DATA_TABLE_SPAN);
    }

    public Optional<UUID> getHolderUuid() {
        return this.entityData.get(DATA_HOLDER_UUID);
    }

    public boolean isHeldBy(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        CorpseState state = getCorpseState();
        if (state != CorpseState.DRAGGING && state != CorpseState.CARRIED) {
            return false;
        }
        return getHolderUuid().map(uuid -> uuid.equals(player.getUUID())).orElse(false);
    }

    public int getDragPartIndex() {
        return this.entityData.get(DATA_DRAG_PART);
    }

    public boolean isTowRoped() {
        return this.entityData.get(DATA_TOW_ROPE);
    }

    public Optional<UUID> getCartUuid() {
        return this.entityData.get(DATA_CART_UUID);
    }

    public int getCartEntityId() {
        return this.entityData.get(DATA_CART_ENTITY_ID);
    }

    public int getCartSlot() {
        return this.entityData.get(DATA_CART_SLOT);
    }

    public int getCarvingStage() {
        int max = getMaxSteps();
        int rem = getRemainingSteps();
        if (max <= 0) {
            return 0;
        }
        float progress = (float) (max - rem) / (float) max;
        if (progress < 0.34f) {
            return 0;
        }
        return progress < 0.67f ? 1 : 2;
    }

    public CorpseState getCorpseState() {
        return CorpseState.byOrdinal(this.entityData.get(DATA_STATE));
    }

    public void setCorpseState(CorpseState state) {
        this.entityData.set(DATA_STATE, (byte) state.ordinal());
    }

    public SizeTier getSizeTier() {
        SizeTier[] values = SizeTier.values();
        int ordinal = this.entityData.get(DATA_SIZE_TIER);
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : SizeTier.MEDIUM;
    }

    public int getSourceRagdollId() {
        return this.entityData.get(DATA_SOURCE_RAGDOLL_ID);
    }

    public void setSourceRagdollId(int sourceRagdollId) {
        this.entityData.set(DATA_SOURCE_RAGDOLL_ID, sourceRagdollId);
    }

    public int getRemainingSteps() {
        return this.entityData.get(DATA_REMAINING_STEPS);
    }

    public int getMaxSteps() {
        return this.entityData.get(DATA_MAX_STEPS);
    }

    public int getDespawnTicks() {
        return this.entityData.get(DATA_DESPAWN_TICKS);
    }

    public int getLootCount() {
        return this.entityData.get(DATA_LOOT_COUNT);
    }

    public float getMobWidth() {
        return this.entityData.get(DATA_MOB_WIDTH);
    }

    public float getMobHeight() {
        return this.entityData.get(DATA_MOB_HEIGHT);
    }

    public boolean isBabyCorpse() {
        return this.entityData.get(DATA_IS_BABY);
    }

    public SimpleContainer getLootInventory() {
        return this.lootInventory;
    }

    public List<ItemStack> getButcherDrops() {
        return Collections.unmodifiableList(this.butcherDrops);
    }

    public boolean isPoseSettled() {
        return this.poseSettled;
    }

    public void setPoseSettled(boolean poseSettled) {
        this.poseSettled = poseSettled;
    }

    public boolean isEmptyCorpse() {
        return getLootCount() == 0 && getRemainingSteps() <= 0 && this.butcherDrops.isEmpty();
    }

    public Component getMobDisplayName() {
        if (this.hasCustomName()) {
            return this.getCustomName();
        }
        return resolveMobEntityType()
                .map(EntityType::getDescription)
                .orElseGet(() -> Component.literal(getMobTypeId()));
    }
}
