package com.ragdollbutcher.block;

import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import com.ragdollbutcher.block.entity.MeatHookBlockEntity;
import com.ragdollbutcher.data.ButcherProfile;
import com.ragdollbutcher.data.ButcherProfileManager;
import com.ragdollbutcher.data.SizeTier;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.entity.CorpseMovementManager;
import com.ragdollbutcher.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Shared helpers for mounting player-held corpses onto Modular Butcher Tables and Meat Hooks.
 */
public final class CorpseStationHelper {
    private CorpseStationHelper() {}

    public static boolean hasHeldCorpseClientSide(Level level, Player player) {
        AABB search = player.getBoundingBox().inflate(16.0);
        return !level.getEntitiesOfClass(
                CorpseEntity.class,
                search,
                c -> !c.isRemoved() && c.isHeldBy(player)).isEmpty();
    }

    public static boolean tryMountOnTable(ServerLevel level,
                                          ServerPlayer player,
                                          BlockPos clickedPos,
                                          CorpseEntity corpse) {
        ButcherProfile profile = corpse.resolveMobEntityType()
                .map(ButcherProfileManager.INSTANCE::resolve)
                .orElseGet(() -> ButcherProfile.defaultFor(EntityType.PIG));

        Optional<ButcherTableCluster.TableRect> rectOpt = ButcherTableCluster.findValidRectangle(
                level, clickedPos, profile.minTableWidth(), profile.minTableLength());
        if (rectOpt.isEmpty()) {
            player.displayClientMessage(
                    Component.translatable(
                            "message.ragdollbutcher.table_too_small",
                            profile.minTableWidth(),
                            profile.minTableLength(),
                            corpse.getMobDisplayName()),
                    true);
            return false;
        }

        ButcherTableCluster.TableRect rect = rectOpt.get();
        if (!(level.getBlockEntity(rect.anchorPos()) instanceof ButcherTableBlockEntity masterBe)) {
            return false;
        }

        boolean wasTowRoped = corpse.isTowRoped();
        masterBe.assignAsMaster(corpse.getUUID(), rect.tiles());
        for (BlockPos tilePos : rect.tiles()) {
            if (!tilePos.equals(rect.anchorPos())
                    && level.getBlockEntity(tilePos) instanceof ButcherTableBlockEntity partBe) {
                partBe.assignAsPart(rect.anchorPos());
            }
        }

        corpse.mountOnTable(rect.anchorPos(), rect.centerPos(), rect.alignedYaw(), rect.span());
        CorpseMovementManager.clearWeightModifier(player);
        damageTowRopeIfUsed(player, wasTowRoped);

        level.playSound(null, rect.centerPos().x, rect.centerPos().y, rect.centerPos().z,
                SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.9f, 0.85f);
        player.displayClientMessage(
                Component.translatable("message.ragdollbutcher.mounted_on_table", corpse.getMobDisplayName()),
                true);
        return true;
    }

    public static boolean tryMountOnHook(ServerLevel level,
                                         ServerPlayer player,
                                         BlockPos hookPos,
                                         BlockState hookState,
                                         CorpseEntity corpse) {
        ButcherProfile profile = corpse.resolveMobEntityType()
                .map(ButcherProfileManager.INSTANCE::resolve)
                .orElseGet(() -> ButcherProfile.defaultFor(EntityType.PIG));

        if (!profile.canHang()) {
            player.displayClientMessage(
                    Component.translatable(
                            "message.ragdollbutcher.cannot_hang",
                            corpse.getMobDisplayName(),
                            profile.minTableWidth(),
                            profile.minTableLength()),
                    true);
            return false;
        }

        if (!(level.getBlockEntity(hookPos) instanceof MeatHookBlockEntity hookBe) || hookBe.isOccupied()) {
            return false;
        }

        BlockPos oneBelow = hookPos.below();
        if (level.getBlockState(oneBelow).isSolidRender(level, oneBelow)) {
            player.displayClientMessage(Component.translatable("message.ragdollbutcher.hook_no_space"), true);
            return false;
        }
        if (profile.sizeTier() == SizeTier.MEDIUM) {
            BlockPos twoBelow = hookPos.below(2);
            if (level.getBlockState(twoBelow).isSolidRender(level, twoBelow)) {
                player.displayClientMessage(Component.translatable("message.ragdollbutcher.hook_no_space"), true);
                return false;
            }
        }

        Direction facing = hookState.hasProperty(MeatHookBlock.FACING)
                ? hookState.getValue(MeatHookBlock.FACING)
                : Direction.NORTH;
        float yaw = facing.toYRot();
        double dropHeight = profile.sizeTier() == SizeTier.SMALL ? 0.85 : 1.35;
        Vec3 hangPos = new Vec3(hookPos.getX() + 0.5, hookPos.getY() + 0.44 - dropHeight, hookPos.getZ() + 0.5);

        boolean wasTowRoped = corpse.isTowRoped();
        hookBe.setMountedCorpseUuid(corpse.getUUID());
        corpse.mountOnHook(hookPos, hangPos, yaw);
        CorpseMovementManager.clearWeightModifier(player);
        damageTowRopeIfUsed(player, wasTowRoped);

        level.playSound(null, hangPos.x, hangPos.y, hangPos.z,
                SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.85f, 1.0f);
        player.displayClientMessage(
                Component.translatable("message.ragdollbutcher.mounted_on_hook", corpse.getMobDisplayName()),
                true);
        return true;
    }

    private static void damageTowRopeIfUsed(ServerPlayer player, boolean wasTowRoped) {
        if (wasTowRoped && !player.getAbilities().instabuild
                && player.getMainHandItem().is(ModItems.TOW_ROPE.get())) {
            player.getMainHandItem().hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
        }
    }
}
