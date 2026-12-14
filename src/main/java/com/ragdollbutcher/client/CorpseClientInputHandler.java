package com.ragdollbutcher.client;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.block.MeatHookBlock;
import com.ragdollbutcher.block.ModularButcherTableBlock;
import com.ragdollbutcher.compat.astikorcarts.AstikorCartCompat;
import com.ragdollbutcher.compat.cinematic.CinematicInteractionsCompat;
import com.ragdollbutcher.compat.diegesis.DiegesisCompatBridge;
import com.ragdollbutcher.config.RagdollButcherConfig;
import com.ragdollbutcher.data.ButcherProfile;
import com.ragdollbutcher.data.ButcherProfileManager;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.entity.CorpseState;
import com.ragdollbutcher.network.CorpseActionPayload;
import com.ragdollbutcher.network.CorpseInteractPayload;
import com.ragdollbutcher.registry.ModItems;
import com.ragdollbutcher.registry.ModTags;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Optional;

/**
 * Routes right-clicks on CorpseEntity hitboxes & articulated limbs, implements mouse-first Shift+Right-Click
 * drag (tap) and shoulder-carry (hold), polls optional unbound keybindings, and lets station clicks mount held corpses.
 */
@EventBusSubscriber(modid = RagdollButcher.MOD_ID, value = Dist.CLIENT)
public final class CorpseClientInputHandler {
    private static int pendingCorpseId = -1;
    private static int pendingPartIndex = 0;
    private static int holdTicks = 0;
    private static boolean suppressUseUntilRelease = false;

    private CorpseClientInputHandler() {}

    public static float getCarryHoldProgress() {
        if (pendingCorpseId == -1 || holdTicks <= 0) {
            return 0.0f;
        }
        return Mth.clamp(holdTicks / (float) Math.max(1, RagdollButcherConfig.CARRY_HOLD_TICKS.get()), 0.0f, 1.0f);
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null || mc.player.isSpectator()
                || DiegesisCompatBridge.isExternalStationViewActive()) {
            return;
        }

        if (suppressUseUntilRelease) {
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }

        if (pendingCorpseId != -1) {
            // Ignore Minecraft's 4-tick hold repeat while the player is holding to lift onto shoulder.
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }

        Optional<CorpseEntity> heldOpt = RagdollifiedClientBridge.getLocalHeldCorpse();
        boolean aimingAtStation = isAimingAtStation(mc);
        boolean aimingAtCart = isAimingAtCart(mc);
        if (heldOpt.isPresent()) {
            if (aimingAtStation || aimingAtCart) {
                // Let the block/cart interaction load/mount the exact held corpse.
                return;
            }
            if (mc.player.isShiftKeyDown()) {
                event.setCanceled(true);
                event.setSwingHand(true);
                clearPendingHold();
                suppressUseUntilRelease = true;
                PacketDistributor.sendToServer(new CorpseActionPayload(
                        CorpseActionPayload.Action.RELEASE, -1, 0));
                return;
            }
        }

        // Enforce tight corpse reach even when vanilla EntityHitResult reaches a CorpseEntity from afar.
        if (mc.hitResult instanceof EntityHitResult entityHit
                && entityHit.getEntity() instanceof CorpseEntity directCorpse) {
            event.setCanceled(true);
            boolean holdingTowRope = mc.player.getMainHandItem().is(ModItems.TOW_ROPE.get());
            if (CorpseClientTargeting.isWithinTargetReach(mc.player, directCorpse, holdingTowRope)) {
                handleTargetedCorpseClick(mc, directCorpse, entityHit.getLocation(), 0, event);
            } else {
                event.setSwingHand(false);
            }
            return;
        }

        Optional<CorpseClientTargeting.TargetedCorpse> targetOpt = CorpseClientTargeting.findLookedAtCorpse(mc);
        if (targetOpt.isEmpty()) {
            return;
        }

        CorpseClientTargeting.TargetedCorpse target = targetOpt.get();
        event.setCanceled(true);
        handleTargetedCorpseClick(mc, target.corpse(), target.hitPos(), target.partIndex(), event);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null || mc.player.isSpectator()
                || DiegesisCompatBridge.isExternalStationViewActive()) {
            clearPendingHold();
            suppressUseUntilRelease = false;
            return;
        }

        if (suppressUseUntilRelease && !mc.options.keyUse.isDown()) {
            suppressUseUntilRelease = false;
        }

        if (pendingCorpseId != -1) {
            if (!(mc.level.getEntity(pendingCorpseId) instanceof CorpseEntity pendingCorpse)
                    || pendingCorpse.isRemoved()
                    || pendingCorpse.getCorpseState() != CorpseState.GROUND) {
                clearPendingHold();
            } else if (mc.options.keyUse.isDown() && mc.player.isShiftKeyDown()) {
                holdTicks++;
                int threshold = Math.max(2, RagdollButcherConfig.CARRY_HOLD_TICKS.get());
                if (holdTicks >= threshold) {
                    PacketDistributor.sendToServer(new CorpseActionPayload(
                            CorpseActionPayload.Action.START_CARRY, pendingCorpseId, pendingPartIndex));
                    suppressUseUntilRelease = true;
                    clearPendingHold();
                }
            } else {
                PacketDistributor.sendToServer(new CorpseActionPayload(
                        CorpseActionPayload.Action.START_DRAG, pendingCorpseId, pendingPartIndex));
                if (mc.options.keyUse.isDown()) {
                    suppressUseUntilRelease = true;
                }
                clearPendingHold();
            }
        }

        while (ModKeyBindings.DRAG_CORPSE.consumeClick()) {
            handleCustomMoveKey(mc, CorpseActionPayload.Action.START_DRAG);
        }
        while (ModKeyBindings.CARRY_CORPSE.consumeClick()) {
            handleCustomMoveKey(mc, CorpseActionPayload.Action.START_CARRY);
        }
    }

    private static void handleCustomMoveKey(Minecraft mc, CorpseActionPayload.Action action) {
        Optional<CorpseEntity> heldOpt = RagdollifiedClientBridge.getLocalHeldCorpse();
        if (heldOpt.isPresent()) {
            PacketDistributor.sendToServer(new CorpseActionPayload(CorpseActionPayload.Action.RELEASE, -1, 0));
            return;
        }
        CorpseClientTargeting.findLookedAtCorpse(mc).ifPresent(target -> {
            if (target.corpse().getCorpseState() == CorpseState.GROUND) {
                PacketDistributor.sendToServer(new CorpseActionPayload(
                        action, target.corpse().getId(), target.partIndex()));
            }
        });
    }

    private static void handleTargetedCorpseClick(Minecraft mc,
                                                  CorpseEntity corpse,
                                                  Vec3 hitPos,
                                                  int partIndex,
                                                  InputEvent.InteractionKeyMappingTriggered event) {
        ItemStack held = mc.player.getMainHandItem();
        if (held.is(ModItems.TOW_ROPE.get())) {
            event.setSwingHand(true);
            suppressUseUntilRelease = true;
            PacketDistributor.sendToServer(new CorpseActionPayload(
                    CorpseActionPayload.Action.TOW_TOGGLE, corpse.getId(), partIndex));
            return;
        }

        if (mc.player.isShiftKeyDown()
                && RagdollButcherConfig.ALLOW_SHIFT_RIGHT_CLICK_MOVE.get()
                && corpse.getCorpseState() == CorpseState.GROUND
                && !isCarvingKnife(held, corpse)) {
            event.setSwingHand(false);
            ButcherProfile profile = resolveProfile(corpse);
            if (!profile.canCarry()) {
                clearPendingHold();
                suppressUseUntilRelease = true;
                PacketDistributor.sendToServer(new CorpseActionPayload(
                        CorpseActionPayload.Action.START_DRAG, corpse.getId(), partIndex));
            } else {
                pendingCorpseId = corpse.getId();
                pendingPartIndex = partIndex;
                holdTicks = 0;
            }
            return;
        }

        if (!mc.player.isShiftKeyDown()
                && isCarvingKnife(held, corpse)
                && corpse.getRemainingSteps() > 0) {
            if (corpse.getCorpseState() == CorpseState.TABLE
                    && (CinematicInteractionsCompat.tryOpenTableClient(mc.player, corpse, hitPos)
                    || DiegesisCompatBridge.tryOpenButcherTableClient(mc.player, corpse, hitPos))) {
                event.setSwingHand(false);
                suppressUseUntilRelease = true;
                return;
            }
            if (corpse.getCorpseState() == CorpseState.HOOK
                    && CinematicInteractionsCompat.tryOpenHookClient(mc.player, corpse)) {
                event.setSwingHand(false);
                suppressUseUntilRelease = true;
                return;
            }
            if (corpse.getCorpseState() == CorpseState.GROUND
                    && (CinematicInteractionsCompat.tryOpenGroundCorpseClient(mc.player, corpse)
                    || DiegesisCompatBridge.tryOpenGroundCorpseClient(mc.player, corpse))) {
                event.setSwingHand(false);
                suppressUseUntilRelease = true;
                return;
            }
        }

        // Swing the player's arm for ground/hook fallback carving so cuts have first-person visual feedback.
        event.setSwingHand(true);
        PacketDistributor.sendToServer(new CorpseInteractPayload(
                corpse.getId(),
                true,
                true,
                hitPos.x,
                hitPos.y,
                hitPos.z
        ));
    }

    private static boolean isAimingAtStation(Minecraft mc) {
        if (!(mc.hitResult instanceof BlockHitResult blockHit) || blockHit.getType() != HitResult.Type.BLOCK) {
            return false;
        }
        Block block = mc.level.getBlockState(blockHit.getBlockPos()).getBlock();
        return block instanceof ModularButcherTableBlock || block instanceof MeatHookBlock;
    }

    private static boolean isAimingAtCart(Minecraft mc) {
        return mc.hitResult instanceof EntityHitResult entityHit
                && AstikorCartCompat.isSupportedCart(entityHit.getEntity());
    }

    private static boolean isCarvingKnife(ItemStack held, CorpseEntity corpse) {
        ButcherProfile profile = resolveProfile(corpse);
        TagKey<Item> requiredToolTag = TagKey.create(Registries.ITEM, profile.toolTag());
        return held.is(requiredToolTag) || held.is(ModTags.Items.BUTCHER_KNIVES);
    }

    private static ButcherProfile resolveProfile(CorpseEntity corpse) {
        return corpse.resolveMobEntityType()
                .map(ButcherProfileManager.INSTANCE::resolve)
                .orElseGet(() -> ButcherProfile.defaultFor(EntityType.PIG));
    }

    private static void clearPendingHold() {
        pendingCorpseId = -1;
        pendingPartIndex = 0;
        holdTicks = 0;
    }
}
