package com.ragdollbutcher.compat.astikorcarts;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.block.CorpseStationHelper;
import com.ragdollbutcher.config.RagdollButcherConfig;
import com.ragdollbutcher.data.ButcherProfile;
import com.ragdollbutcher.data.ButcherProfileManager;
import com.ragdollbutcher.data.SizeTier;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.entity.CorpseMovementManager;
import com.ragdollbutcher.entity.CorpseState;
import com.ragdollbutcher.registry.ModItems;
import com.ragdollbutcher.registry.ModTags;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zero-hard-dependency integration with AstikorCarts Redux carts:
 * allows loading static corpses (0% physics CPU, paused decay), capacity-based slotting
 * (Supply/Animal Cart = 4 pts, Hand Cart = 2 pts), shoulder/ground unloading, and cross-dimension cart travel.
 */
@EventBusSubscriber(modid = RagdollButcher.MOD_ID)
public final class AstikorCartCompat {
    private record PendingCartTransfer(ResourceKey<Level> fromDim, List<UUID> corpseUuids) {}

    private static final Map<UUID, PendingCartTransfer> PENDING_CART_TRANSFERS = new ConcurrentHashMap<>();

    private AstikorCartCompat() {}

    public static int getCartCapacity(Entity entity) {
        if (entity == null) {
            return 0;
        }
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        String path = id.getPath();
        if (path.contains("plow")) {
            return 0;
        }
        String ns = id.getNamespace();
        boolean isAstikorNs = "astikorcarts".equals(ns) || "astikorcartsredux".equals(ns);
        boolean inTag = entity.getType().is(ModTags.EntityTypes.CORPSE_CARTS);
        if (!isAstikorNs && !inTag) {
            return 0;
        }
        if (path.contains("hand_cart")) {
            return 2;
        }
        if (path.contains("supply_cart") || path.contains("animal_cart")) {
            return 4;
        }
        return inTag ? 4 : 0;
    }

    public static boolean isSupportedCart(Entity entity) {
        return getCartCapacity(entity) > 0;
    }

    public static int getCorpseCartCost(SizeTier tier) {
        return switch (tier) {
            case SMALL -> 1;
            case MEDIUM -> 2;
            case LARGE, COLOSSAL -> 4;
        };
    }

    public static List<CorpseEntity> getLoadedCorpses(Level level, Entity cart) {
        if (level == null || cart == null) {
            return List.of();
        }
        UUID cartUuid = cart.getUUID();
        List<CorpseEntity> result = new ArrayList<>(level.getEntitiesOfClass(
                CorpseEntity.class,
                cart.getBoundingBox().inflate(4.5),
                c -> !c.isRemoved()
                        && c.getCorpseState() == CorpseState.CART
                        && c.getCartUuid().map(uuid -> uuid.equals(cartUuid)).orElse(false)));
        result.sort(Comparator.comparingInt(CorpseEntity::getCartSlot));
        return result;
    }

    public static int getUsedPoints(List<CorpseEntity> loaded) {
        int sum = 0;
        for (CorpseEntity corpse : loaded) {
            sum += getCorpseCartCost(corpse.getSizeTier());
        }
        return sum;
    }

    public static Vec3 computeCartSlotOffset(int slot, SizeTier tier, float cartYaw) {
        double ox;
        double oy;
        double oz;
        switch (tier) {
            case SMALL -> {
                int clamped = Math.floorMod(slot, 4);
                ox = (clamped % 2 == 0) ? -0.30 : 0.30;
                oy = 0.52;
                oz = (clamped < 2) ? -0.32 : 0.32;
            }
            case MEDIUM -> {
                ox = (slot % 2 == 0) ? -0.32 : 0.32;
                oy = 0.54;
                oz = 0.0;
            }
            case LARGE -> {
                ox = 0.0;
                oy = 0.58;
                oz = 0.0;
            }
            case COLOSSAL -> {
                ox = 0.0;
                oy = 0.65;
                oz = 0.0;
            }
            default -> {
                ox = 0.0;
                oy = 0.54;
                oz = 0.0;
            }
        }
        double rad = Math.toRadians(cartYaw);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        double wx = ox * cos - oz * sin;
        double wz = ox * sin + oz * cos;
        return new Vec3(wx, oy, wz);
    }

    public static Vec3 computeCartSlotWorldPos(Entity cart, int slot, SizeTier tier) {
        return cart.position().add(computeCartSlotOffset(slot, tier, cart.getYRot()));
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Entity target = event.getTarget();
        int capacity = getCartCapacity(target);
        if (capacity <= 0) {
            return;
        }

        Player player = event.getEntity();
        Level level = event.getLevel();
        if (level.isClientSide) {
            boolean hasHeld = CorpseStationHelper.hasHeldCorpseClientSide(level, player);
            boolean wantsUnload = player.isShiftKeyDown()
                    && player.getMainHandItem().isEmpty()
                    && !getLoadedCorpses(level, target).isEmpty();
            if (hasHeld || wantsUnload) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
            }
            return;
        }

        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        CorpseEntity held = CorpseMovementManager.getHeldCorpse(serverPlayer);
        if (held != null) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
            tryLoadHeldCorpse(serverLevel, serverPlayer, target, capacity, held);
            return;
        }

        if (serverPlayer.isShiftKeyDown() && serverPlayer.getMainHandItem().isEmpty()) {
            List<CorpseEntity> loaded = getLoadedCorpses(serverLevel, target);
            if (!loaded.isEmpty()) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.CONSUME);
                unloadLastCorpse(serverLevel, serverPlayer, target, loaded.get(loaded.size() - 1));
            }
        }
    }

    private static void tryLoadHeldCorpse(ServerLevel level,
                                          ServerPlayer player,
                                          Entity cart,
                                          int capacity,
                                          CorpseEntity held) {
        ButcherProfile profile = resolveProfile(held);
        if (!profile.canCart()) {
            player.displayClientMessage(
                    Component.translatable("message.ragdollbutcher.cannot_cart", held.getMobDisplayName()),
                    true);
            return;
        }

        int cost = getCorpseCartCost(held.getSizeTier());
        if (cost > capacity) {
            player.displayClientMessage(
                    Component.translatable("message.ragdollbutcher.cart_too_small", held.getMobDisplayName()),
                    true);
            return;
        }

        List<CorpseEntity> loaded = getLoadedCorpses(level, cart);
        int used = getUsedPoints(loaded);
        if (used + cost > capacity) {
            player.displayClientMessage(
                    Component.translatable("message.ragdollbutcher.cart_full", used, capacity),
                    true);
            return;
        }

        Set<Integer> usedSlots = new HashSet<>();
        for (CorpseEntity existing : loaded) {
            usedSlots.add(existing.getCartSlot());
        }
        int freeSlot = 0;
        while (usedSlots.contains(freeSlot)) {
            freeSlot++;
        }

        boolean wasTowRoped = held.isTowRoped();
        held.mountOnCart(cart, freeSlot);
        CorpseMovementManager.clearWeightModifier(player);
        if (wasTowRoped && !player.getAbilities().instabuild
                && player.getMainHandItem().is(ModItems.TOW_ROPE.get())) {
            player.getMainHandItem().hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
        }

        level.playSound(null, cart.getX(), cart.getY(), cart.getZ(),
                SoundEvents.WOOD_PLACE, SoundSource.PLAYERS, 0.85f, 0.85f);
        player.displayClientMessage(
                Component.translatable("message.ragdollbutcher.loaded_on_cart",
                        held.getMobDisplayName(), used + cost, capacity),
                true);
    }

    private static void unloadLastCorpse(ServerLevel level,
                                         ServerPlayer player,
                                         Entity cart,
                                         CorpseEntity targetCorpse) {
        ButcherProfile profile = resolveProfile(targetCorpse);
        if (profile.canCarry()) {
            targetCorpse.dismountFromCartToGround(player.position());
            CorpseMovementManager.startCarry(player, targetCorpse);
            return;
        }

        Vec3 offset = player.position().subtract(cart.position());
        Vec3 horiz = new Vec3(offset.x, 0.0, offset.z);
        Vec3 dir = horiz.lengthSqr() > 1.0E-4 ? horiz.normalize().scale(1.4) : new Vec3(1.2, 0.0, 0.0);
        Vec3 dropPos = cart.position().add(dir.x, 0.25, dir.z);

        targetCorpse.dismountFromCartToGround(dropPos);
        level.playSound(null, dropPos.x, dropPos.y, dropPos.z,
                SoundEvents.WOOD_FALL, SoundSource.PLAYERS, 0.8f, 0.8f);
        player.displayClientMessage(
                Component.translatable("message.ragdollbutcher.unloaded_from_cart", targetCorpse.getMobDisplayName()),
                true);
    }

    @SubscribeEvent
    public static void onEntityTravelToDimension(EntityTravelToDimensionEvent event) {
        Entity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel fromLevel)
                || !RagdollButcherConfig.ALLOW_PORTAL_TRANSPORT.get()
                || !isSupportedCart(entity)) {
            return;
        }
        List<CorpseEntity> loaded = getLoadedCorpses(fromLevel, entity);
        if (loaded.isEmpty()) {
            return;
        }
        List<UUID> corpseUuids = new ArrayList<>(loaded.size());
        for (CorpseEntity corpse : loaded) {
            corpseUuids.add(corpse.getUUID());
        }
        PENDING_CART_TRANSFERS.put(entity.getUUID(), new PendingCartTransfer(fromLevel.dimension(), corpseUuids));
    }

    @SubscribeEvent
    public static void onCartJoinDestinationLevel(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel targetLevel) || !isSupportedCart(event.getEntity())) {
            return;
        }
        Entity cart = event.getEntity();
        PendingCartTransfer transfer = PENDING_CART_TRANSFERS.get(cart.getUUID());
        if (transfer == null || transfer.fromDim().equals(targetLevel.dimension())) {
            return;
        }
        PENDING_CART_TRANSFERS.remove(cart.getUUID(), transfer);

        MinecraftServer server = targetLevel.getServer();
        ServerLevel fromLevel = server.getLevel(transfer.fromDim());
        if (fromLevel == null) {
            return;
        }
        for (UUID corpseUuid : transfer.corpseUuids()) {
            Entity oldCorpse = fromLevel.getEntity(corpseUuid);
            if (!(oldCorpse instanceof CorpseEntity corpse) || corpse.isRemoved()) {
                continue;
            }
            int savedSlot = corpse.getCartSlot();
            DimensionTransition transition = new DimensionTransition(
                    targetLevel,
                    cart.position(),
                    Vec3.ZERO,
                    cart.getYRot(),
                    0.0f,
                    DimensionTransition.DO_NOTHING);
            Entity moved = corpse.changeDimension(transition);
            if (moved instanceof CorpseEntity movedCorpse) {
                movedCorpse.mountOnCart(cart, savedSlot);
            }
        }
    }

    private static ButcherProfile resolveProfile(CorpseEntity corpse) {
        return corpse.resolveMobEntityType()
                .map(ButcherProfileManager.INSTANCE::resolve)
                .orElseGet(() -> ButcherProfile.defaultFor(EntityType.PIG));
    }
}
