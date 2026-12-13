package com.ragdollbutcher.entity;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.config.RagdollButcherConfig;
import com.ragdollbutcher.data.ButcherProfile;
import com.ragdollbutcher.data.ButcherProfileManager;
import com.ragdollbutcher.data.SizeTier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Coordinates server-authoritative dragging, shoulder carrying, tow-rope pulling, weight slowness,
 * tether snapping, and cross-dimension carried-corpse travel.
 */
@EventBusSubscriber(modid = RagdollButcher.MOD_ID)
public final class CorpseMovementManager {
    private static final ResourceLocation WEIGHT_MODIFIER_ID = RagdollButcher.id("corpse_weight_slowness");

    private record HeldRecord(int entityId, UUID corpseUuid, ResourceKey<Level> dimension) {}

    private static final Map<UUID, HeldRecord> HELD_CORPSES = new ConcurrentHashMap<>();

    private CorpseMovementManager() {}

    @Nullable
    public static CorpseEntity getHeldCorpse(ServerPlayer player) {
        HeldRecord record = HELD_CORPSES.get(player.getUUID());
        if (record == null) {
            return null;
        }
        ServerLevel level = player.serverLevel();
        if (!level.dimension().equals(record.dimension())) {
            return null;
        }
        Entity entity = level.getEntity(record.entityId());
        if (!(entity instanceof CorpseEntity corpse)) {
            entity = level.getEntity(record.corpseUuid());
        }
        if (entity instanceof CorpseEntity corpse
                && !corpse.isRemoved()
                && corpse.isHeldBy(player)) {
            if (corpse.getId() != record.entityId()) {
                HELD_CORPSES.put(player.getUUID(), new HeldRecord(corpse.getId(), corpse.getUUID(), level.dimension()));
            }
            return corpse;
        }
        HELD_CORPSES.remove(player.getUUID(), record);
        return null;
    }

    public static void untrackCorpse(CorpseEntity corpse) {
        int id = corpse.getId();
        UUID uuid = corpse.getUUID();
        Iterator<Map.Entry<UUID, HeldRecord>> it = HELD_CORPSES.entrySet().iterator();
        while (it.hasNext()) {
            HeldRecord rec = it.next().getValue();
            if (rec.entityId() == id || rec.corpseUuid().equals(uuid)) {
                it.remove();
            }
        }
    }

    public static boolean startDrag(ServerPlayer player, CorpseEntity corpse, int partIndex, boolean towRope) {
        if (corpse.isRemoved()) {
            return false;
        }
        if (corpse.isHeldBy(player) && corpse.getCorpseState() == CorpseState.DRAGGING && corpse.isTowRoped() == towRope) {
            return releaseHeldCorpse(player);
        }
        if (corpse.getCorpseState() != CorpseState.GROUND && !corpse.isHeldBy(player)) {
            return false;
        }

        ButcherProfile profile = resolveProfile(corpse);
        if (!profile.canDrag()) {
            player.displayClientMessage(
                    Component.translatable("message.ragdollbutcher.cannot_drag", corpse.getMobDisplayName()),
                    true);
            return false;
        }

        SizeTier tier = corpse.getSizeTier();
        boolean isHeavy = tier == SizeTier.LARGE || tier == SizeTier.COLOSSAL;
        if (isHeavy) {
            if (!towRope) {
                player.displayClientMessage(
                        Component.translatable("message.ragdollbutcher.requires_tow_rope", corpse.getMobDisplayName()),
                        true);
                return false;
            }
            if (!RagdollButcherConfig.ALLOW_TOW_ROPE_LARGE_CORPSES.get()) {
                player.displayClientMessage(
                        Component.translatable("message.ragdollbutcher.tow_rope_disabled"),
                        true);
                return false;
            }
        }

        CorpseEntity previous = getHeldCorpse(player);
        if (previous != null && previous != corpse) {
            releaseCorpseInternal(player, previous, false);
        }

        corpse.startDragging(player, partIndex, towRope);
        HELD_CORPSES.put(player.getUUID(), new HeldRecord(
                corpse.getId(), corpse.getUUID(), player.serverLevel().dimension()));
        applyWeightModifier(player, profile.weight() * (towRope ? 0.85f : 0.70f));

        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                towRope ? SoundEvents.LEASH_KNOT_PLACE : SoundEvents.WOOL_STEP,
                SoundSource.PLAYERS, 0.75f, towRope ? 1.0f : 0.85f);
        player.displayClientMessage(
                Component.translatable(
                        towRope ? "message.ragdollbutcher.towing_corpse" : "message.ragdollbutcher.dragging_corpse",
                        corpse.getMobDisplayName()),
                true);
        return true;
    }

    public static boolean startCarry(ServerPlayer player, CorpseEntity corpse) {
        if (corpse.isRemoved()) {
            return false;
        }
        if (corpse.isHeldBy(player) && corpse.getCorpseState() == CorpseState.CARRIED) {
            return releaseHeldCorpse(player);
        }
        if (corpse.getCorpseState() != CorpseState.GROUND && !corpse.isHeldBy(player)) {
            return false;
        }

        ButcherProfile profile = resolveProfile(corpse);
        if (!profile.canCarry()) {
            player.displayClientMessage(
                    Component.translatable("message.ragdollbutcher.too_heavy_to_carry", corpse.getMobDisplayName()),
                    true);
            return false;
        }

        CorpseEntity previous = getHeldCorpse(player);
        if (previous != null && previous != corpse) {
            releaseCorpseInternal(player, previous, false);
        }

        corpse.startCarrying(player);
        HELD_CORPSES.put(player.getUUID(), new HeldRecord(
                corpse.getId(), corpse.getUUID(), player.serverLevel().dimension()));
        applyWeightModifier(player, profile.weight());

        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8f, 0.9f);
        player.displayClientMessage(
                Component.translatable("message.ragdollbutcher.carrying_corpse", corpse.getMobDisplayName()),
                true);
        return true;
    }

    public static boolean releaseHeldCorpse(ServerPlayer player) {
        CorpseEntity held = getHeldCorpse(player);
        if (held == null) {
            clearWeightModifier(player);
            return false;
        }
        return releaseCorpseInternal(player, held, true);
    }

    public static void handleTowRopeInteract(ServerPlayer player, CorpseEntity corpse, ItemStack ropeStack) {
        if (corpse.isRemoved()) {
            return;
        }
        if (corpse.isHeldBy(player) && corpse.isTowRoped()) {
            releaseHeldCorpse(player);
            return;
        }
        if (corpse.isOnButcherStation()) {
            corpse.dismountToGround(corpse.position().add(0.0, 0.25, 0.0));
        }
        if (startDrag(player, corpse, 0, true) && !player.getAbilities().instabuild) {
            ropeStack.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
        }
    }

    public static void clearWeightModifier(ServerPlayer player) {
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr != null && attr.hasModifier(WEIGHT_MODIFIER_ID)) {
            attr.removeModifier(WEIGHT_MODIFIER_ID);
        }
    }

    private static boolean releaseCorpseInternal(ServerPlayer player, CorpseEntity corpse, boolean notifyPlayer) {
        Vec3 dropPos = corpse.getCorpseState() == CorpseState.CARRIED
                ? computeCarriedDropPosition(player)
                : corpse.position();
        boolean wasTowRoped = corpse.isTowRoped();
        corpse.releaseToGround(dropPos);
        untrackCorpse(corpse);
        clearWeightModifier(player);

        if (notifyPlayer) {
            player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                    wasTowRoped ? SoundEvents.LEASH_KNOT_BREAK : SoundEvents.WOOL_PLACE,
                    SoundSource.PLAYERS, 0.7f, 0.9f);
            player.displayClientMessage(
                    Component.translatable("message.ragdollbutcher.released_corpse", corpse.getMobDisplayName()),
                    true);
        }
        return true;
    }

    private static Vec3 computeCarriedDropPosition(ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        Vec3 horiz = new Vec3(look.x, 0.0, look.z);
        if (horiz.lengthSqr() > 1.0E-4) {
            horiz = horiz.normalize().scale(0.85);
        } else {
            horiz = Vec3.ZERO;
        }
        return player.position().add(horiz.x, 0.35, horiz.z);
    }

    private static void applyWeightModifier(ServerPlayer player, float rawPenalty) {
        if (!RagdollButcherConfig.ENABLE_WEIGHT_PENALTY.get()) {
            clearWeightModifier(player);
            return;
        }
        double clamped = Mth.clamp(rawPenalty, 0.0, 0.75);
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr == null) {
            return;
        }
        if (clamped <= 0.001) {
            attr.removeModifier(WEIGHT_MODIFIER_ID);
            return;
        }
        attr.addOrUpdateTransientModifier(new AttributeModifier(
                WEIGHT_MODIFIER_ID, -clamped, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    private static ButcherProfile resolveProfile(CorpseEntity corpse) {
        return corpse.resolveMobEntityType()
                .map(ButcherProfileManager.INSTANCE::resolve)
                .orElseGet(() -> ButcherProfile.defaultFor(EntityType.PIG));
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        CorpseEntity held = getHeldCorpse(player);
        if (held == null) {
            clearWeightModifier(player);
            return;
        }

        ButcherProfile profile = resolveProfile(held);
        if (held.getCorpseState() == CorpseState.CARRIED) {
            held.setPos(player.getX(), player.getY() + 0.9, player.getZ());
            held.setYRot(player.yBodyRot);
            applyWeightModifier(player, profile.weight());
        } else if (held.getCorpseState() == CorpseState.DRAGGING) {
            applyWeightModifier(player, profile.weight() * (held.isTowRoped() ? 0.85f : 0.70f));
            double maxDist = (held.isTowRoped() ? 11.0 : 6.5) + switch (held.getSizeTier()) {
                case LARGE -> 2.5;
                case COLOSSAL -> 5.5;
                default -> 0.0;
            };
            if (held.position().distanceToSqr(player.position()) > maxDist * maxDist) {
                held.releaseToGround(held.position());
                untrackCorpse(held);
                clearWeightModifier(player);
                player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.LEASH_KNOT_BREAK, SoundSource.PLAYERS, 0.75f, 0.9f);
                player.displayClientMessage(
                        Component.translatable("message.ragdollbutcher.tether_snapped", held.getMobDisplayName()),
                        true);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            releaseHeldCorpse(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            releaseHeldCorpse(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        HeldRecord record = HELD_CORPSES.remove(player.getUUID());
        if (record == null) {
            return;
        }
        clearWeightModifier(player);
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        ServerLevel fromLevel = server.getLevel(record.dimension());
        if (fromLevel == null) {
            return;
        }
        Entity oldEntity = fromLevel.getEntity(record.corpseUuid());
        if (!(oldEntity instanceof CorpseEntity corpse) || corpse.isRemoved()) {
            return;
        }
        if (corpse.getCorpseState() == CorpseState.CARRIED && RagdollButcherConfig.ALLOW_PORTAL_TRANSPORT.get()) {
            DimensionTransition transition = new DimensionTransition(
                    player.serverLevel(),
                    player.position(),
                    Vec3.ZERO,
                    player.yBodyRot,
                    0.0f,
                    DimensionTransition.DO_NOTHING);
            Entity moved = corpse.changeDimension(transition);
            if (moved instanceof CorpseEntity movedCorpse) {
                movedCorpse.startCarrying(player);
                HELD_CORPSES.put(player.getUUID(), new HeldRecord(
                        movedCorpse.getId(), movedCorpse.getUUID(), player.serverLevel().dimension()));
                applyWeightModifier(player, resolveProfile(movedCorpse).weight());
                return;
            }
        }
        corpse.releaseToGround(corpse.position());
    }
}
