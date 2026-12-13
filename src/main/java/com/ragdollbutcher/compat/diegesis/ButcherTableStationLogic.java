package com.ragdollbutcher.compat.diegesis;

import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.station.StationContext;
import com.pockyl.diegesis.api.station.StationLogic;
import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import com.ragdollbutcher.entity.CorpseEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Server-authoritative Diegesis logic bridging Modular Butcher Table station actions
 * with {@link CorpseEntity#carveFromStation(ServerPlayer, ItemStack, Vec3)}.
 */
final class ButcherTableStationLogic implements StationLogic {
    private static final int FINISH_CLOSE_DELAY_TICKS = 5;

    private int closeCountdownTicks = -1;

    ButcherTableStationLogic(StationContext ignoredContext) {}

    @Override
    public void onOpen(StationContext ctx, Player player) {
        if (ctx.level().isClientSide()) {
            return;
        }
        closeCountdownTicks = -1;
        publishState(ctx, resolveCorpse(ctx));
    }

    @Override
    public void tick(StationContext ctx) {
        if (ctx.level().isClientSide()) {
            return;
        }
        if (closeCountdownTicks > 0) {
            closeCountdownTicks--;
            publishState(ctx, resolveCorpse(ctx));
            return;
        }
        if (closeCountdownTicks == 0) {
            closeCountdownTicks = -1;
            closeAllUsers(ctx);
            return;
        }

        CorpseEntity corpse = resolveCorpse(ctx);
        if (corpse == null || corpse.isRemoved() || corpse.getRemainingSteps() <= 0) {
            publishState(ctx, corpse);
            closeAllUsers(ctx);
            return;
        }
        publishState(ctx, corpse);
    }

    @Override
    public void onCustomAction(StationContext ctx, Player player, String action, CompoundTag data) {
        if (ctx.level().isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (!ButcherTableStation.ACTION_CUT.equals(action) || closeCountdownTicks >= 0) {
            return;
        }

        CorpseEntity corpse = resolveCorpse(ctx);
        if (corpse == null || corpse.isRemoved() || corpse.getRemainingSteps() <= 0) {
            publishState(ctx, corpse);
            closeAllUsers(ctx);
            return;
        }

        ItemStack knife = serverPlayer.getMainHandItem();
        if (!corpse.canBeCarvedWith(knife)) {
            return;
        }

        int maxSteps = Math.max(1, corpse.getMaxSteps());
        int prevRemaining = corpse.getRemainingSteps();
        int cutIndex = Math.max(0, maxSteps - prevRemaining);
        int bloodColor = corpse.resolveBloodColor();

        Vec3 hitPos = resolveHitPos(corpse, data);
        boolean carved = corpse.carveFromStation(serverPlayer, knife, hitPos);
        if (!carved) {
            return;
        }

        boolean finished = corpse.isRemoved() || corpse.getRemainingSteps() <= 0;
        CompoundTag fx = new CompoundTag();
        fx.putDouble(ButcherTableStation.KEY_CUT_X, hitPos.x);
        fx.putDouble(ButcherTableStation.KEY_CUT_Y, hitPos.y);
        fx.putDouble(ButcherTableStation.KEY_CUT_Z, hitPos.z);
        fx.putInt(ButcherTableStation.KEY_CUT_INDEX, cutIndex);
        fx.putInt(ButcherTableStation.KEY_BLOOD_COLOR, bloodColor);
        fx.putBoolean(ButcherTableStation.KEY_FINISHED, finished);
        ctx.effect(ButcherTableStation.EFFECT_CUT, "marks", fx);

        if (finished) {
            closeCountdownTicks = FINISH_CLOSE_DELAY_TICKS;
            publishState(ctx, corpse.isRemoved() ? null : corpse);
        } else {
            publishState(ctx, corpse);
        }
    }

    private Vec3 resolveHitPos(CorpseEntity corpse, CompoundTag data) {
        Vec3 fallback = corpse.position().add(0.0, Math.min(0.75, corpse.getBbHeight() * 0.5), 0.0);
        if (!data.contains(ButcherTableStation.KEY_CUT_X)
                || !data.contains(ButcherTableStation.KEY_CUT_Y)
                || !data.contains(ButcherTableStation.KEY_CUT_Z)) {
            return fallback;
        }
        AABB bounds = corpse.getBoundingBox().inflate(1.25);
        double x = Mth.clamp(data.getDouble(ButcherTableStation.KEY_CUT_X), bounds.minX, bounds.maxX);
        double y = Mth.clamp(data.getDouble(ButcherTableStation.KEY_CUT_Y), bounds.minY, bounds.maxY);
        double z = Mth.clamp(data.getDouble(ButcherTableStation.KEY_CUT_Z), bounds.minZ, bounds.maxZ);
        return new Vec3(x, y, z);
    }

    @Nullable
    private CorpseEntity resolveCorpse(StationContext ctx) {
        if (!(ctx.level() instanceof ServerLevel serverLevel)) {
            return null;
        }
        if (ctx.blockEntity() instanceof ButcherTableBlockEntity tableBe) {
            return tableBe.resolveMountedCorpse(serverLevel);
        }
        return null;
    }

    private void publishState(StationContext ctx, @Nullable CorpseEntity corpse) {
        CompoundTag prev = ctx.state().data();
        CompoundTag next = prev.copy();
        if (corpse == null || corpse.isRemoved()) {
            next.putBoolean(ButcherTableStation.KEY_ACTIVE, false);
            next.putInt(ButcherTableStation.KEY_REMAINING_STEPS, 0);
            ctx.state().setData(next);
            return;
        }

        next.putBoolean(ButcherTableStation.KEY_ACTIVE, corpse.getRemainingSteps() > 0);
        next.putInt(ButcherTableStation.KEY_CORPSE_ID, corpse.getId());
        next.putInt(ButcherTableStation.KEY_REMAINING_STEPS, corpse.getRemainingSteps());
        next.putInt(ButcherTableStation.KEY_MAX_STEPS, Math.max(1, corpse.getMaxSteps()));
        next.putInt(ButcherTableStation.KEY_SIZE_TIER, corpse.getSizeTier().ordinal());
        next.putInt(ButcherTableStation.KEY_TABLE_SPAN, Math.max(1, corpse.getTableSpan()));
        next.putInt(ButcherTableStation.KEY_BLOOD_COLOR, corpse.resolveBloodColor());
        next.putDouble(ButcherTableStation.KEY_POS_X, corpse.getX());
        next.putDouble(ButcherTableStation.KEY_POS_Y, corpse.getY());
        next.putDouble(ButcherTableStation.KEY_POS_Z, corpse.getZ());
        next.putFloat(ButcherTableStation.KEY_YAW, corpse.getStationYaw());
        next.putFloat(ButcherTableStation.KEY_WIDTH, corpse.getMobWidth());
        next.putFloat(ButcherTableStation.KEY_HEIGHT, corpse.getMobHeight());
        ctx.state().setData(next);
    }

    private void closeAllUsers(StationContext ctx) {
        for (Player user : List.copyOf(ctx.users())) {
            if (user instanceof ServerPlayer serverPlayer) {
                Diegesis.close(serverPlayer);
            }
        }
    }
}
