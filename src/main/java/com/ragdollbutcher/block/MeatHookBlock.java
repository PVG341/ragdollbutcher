package com.ragdollbutcher.block;

import com.ragdollbutcher.block.entity.MeatHookBlockEntity;
import com.ragdollbutcher.compat.CompatLoader;
import com.ragdollbutcher.compat.cinematic.CinematicInteractionsCompat;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.entity.CorpseMovementManager;
import com.ragdollbutcher.menu.ButcherStationMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * Ceiling meat hook for suspending Small and Medium corpses with paused decay and instant bonus yields.
 * Rejects Large and Colossal corpses.
 */
public class MeatHookBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty OCCUPIED =
            BlockStateProperties.OCCUPIED;

    private static final VoxelShape HOOK_SHAPE = Block.box(5.0, 6.0, 5.0, 11.0, 16.0, 11.0);

    public MeatHookBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(OCCUPIED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, OCCUPIED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return HOOK_SHAPE;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MeatHookBlockEntity(pos, state);
    }

    @Nullable
    @Override
    protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof MeatHookBlockEntity hookBe && hookBe.isOccupied()) {
            return new SimpleMenuProvider(
                    (id, inv, player) -> new ButcherStationMenu(id, inv, pos, true),
                    Component.translatable("container.ragdollbutcher.butcher_station")
            );
        }
        return null;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state,
                                               Level level,
                                               BlockPos pos,
                                               Player player,
                                               BlockHitResult hitResult) {
        if (!(level.getBlockEntity(pos) instanceof MeatHookBlockEntity hookBe)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return (hookBe.isOccupied() || player.isShiftKeyDown()
                    || CorpseStationHelper.hasHeldCorpseClientSide(level, player))
                    ? InteractionResult.SUCCESS
                    : InteractionResult.PASS;
        }
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }

        if (hookBe.isOccupied()) {
            CorpseEntity mounted = hookBe.resolveMountedCorpse(serverLevel);
            if (mounted != null) {
                mounted.handlePlayerInteract(serverPlayer, InteractionHand.MAIN_HAND, hitResult.getLocation());
                return InteractionResult.CONSUME;
            }
            hookBe.clearOccupancy();
        }

        CorpseEntity heldCorpse = CorpseMovementManager.getHeldCorpse(serverPlayer);
        if (heldCorpse != null) {
            CorpseStationHelper.tryMountOnHook(serverLevel, serverPlayer, pos, state, heldCorpse);
            return InteractionResult.CONSUME;
        }

        if (serverPlayer.isShiftKeyDown()) {
            serverPlayer.displayClientMessage(
                    Component.translatable("message.ragdollbutcher.hold_corpse_to_mount"), true);
            return InteractionResult.CONSUME;
        }

        return InteractionResult.PASS;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack,
                                              BlockState state,
                                              Level level,
                                              BlockPos pos,
                                              Player player,
                                              InteractionHand hand,
                                              BlockHitResult hitResult) {
        if (hand != InteractionHand.MAIN_HAND) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!(level.getBlockEntity(pos) instanceof MeatHookBlockEntity hookBe)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        if (hookBe.isOccupied()) {
            if (level.isClientSide) {
                if (!player.isSecondaryUseActive()) {
                    CorpseEntity mounted = hookBe.findMountedCorpse(level);
                    if (mounted != null && mounted.getRemainingSteps() > 0 && mounted.canBeCarvedWith(stack)) {
                        CinematicInteractionsCompat.tryOpenHookClient(player, mounted);
                    }
                }
                return ItemInteractionResult.SUCCESS;
            }
            if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
                CorpseEntity mounted = hookBe.resolveMountedCorpse(serverLevel);
                if (mounted != null) {
                    if (!serverPlayer.isSecondaryUseActive()
                            && CompatLoader.useCinematicCarving()
                            && !CinematicInteractionsCompat.hasAddonApi()
                            && mounted.getRemainingSteps() > 0
                            && mounted.canBeCarvedWith(stack)) {
                        return ItemInteractionResult.CONSUME;
                    }
                    mounted.handlePlayerInteract(serverPlayer, hand, hitResult.getLocation());
                    return ItemInteractionResult.CONSUME;
                }
                hookBe.clearOccupancy();
            }
        }

        if (level.isClientSide) {
            return CorpseStationHelper.hasHeldCorpseClientSide(level, player)
                    ? ItemInteractionResult.SUCCESS
                    : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
            CorpseEntity heldCorpse = CorpseMovementManager.getHeldCorpse(serverPlayer);
            if (heldCorpse != null) {
                CorpseStationHelper.tryMountOnHook(serverLevel, serverPlayer, pos, state, heldCorpse);
                return ItemInteractionResult.CONSUME;
            }
        }

        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected void onRemove(BlockState state,
                            Level level,
                            BlockPos pos,
                            BlockState newState,
                            boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel) {
            if (level.getBlockEntity(pos) instanceof MeatHookBlockEntity hookBe) {
                CorpseEntity mounted = hookBe.resolveMountedCorpse(serverLevel);
                if (mounted != null) {
                    mounted.dismountToGround(Vec3.atCenterOf(pos).add(0.0, -0.5, 0.0));
                }
                hookBe.clearOccupancy();
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
