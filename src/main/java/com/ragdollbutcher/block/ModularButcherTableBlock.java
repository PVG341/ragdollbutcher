package com.ragdollbutcher.block;

import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import com.ragdollbutcher.compat.CompatLoader;
import com.ragdollbutcher.compat.cinematic.CinematicInteractionsCompat;
import com.ragdollbutcher.compat.diegesis.DiegesisCompatBridge;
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
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * Modular butcher table block that seamlessly merges with adjacent tiles to accommodate
 * Small (1x1), Medium (2x1), Large (3x3), and Colossal (5x5+) corpses.
 */
public class ModularButcherTableBlock extends Block implements EntityBlock {
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;
    public static final BooleanProperty OCCUPIED = BlockStateProperties.OCCUPIED;

    private static final VoxelShape TABLE_SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 16.0, 16.0);

    public ModularButcherTableBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(NORTH, false)
                .setValue(SOUTH, false)
                .setValue(EAST, false)
                .setValue(WEST, false)
                .setValue(OCCUPIED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, SOUTH, EAST, WEST, OCCUPIED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return TABLE_SHAPE;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        return this.defaultBlockState()
                .setValue(NORTH, isTable(level, pos.north()))
                .setValue(SOUTH, isTable(level, pos.south()))
                .setValue(EAST, isTable(level, pos.east()))
                .setValue(WEST, isTable(level, pos.west()));
    }

    @Override
    protected BlockState updateShape(BlockState state,
                                     Direction direction,
                                     BlockState neighborState,
                                     LevelAccessor level,
                                     BlockPos pos,
                                     BlockPos neighborPos) {
        boolean connected = neighborState.getBlock() instanceof ModularButcherTableBlock;
        return switch (direction) {
            case NORTH -> state.setValue(NORTH, connected);
            case SOUTH -> state.setValue(SOUTH, connected);
            case EAST -> state.setValue(EAST, connected);
            case WEST -> state.setValue(WEST, connected);
            default -> super.updateShape(state, direction, neighborState, level, pos, neighborPos);
        };
    }

    private static boolean isTable(LevelAccessor level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof ModularButcherTableBlock;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ButcherTableBlockEntity(pos, state);
    }

    @Nullable
    @Override
    protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof ButcherTableBlockEntity tableBe && tableBe.isOccupied()) {
            return new SimpleMenuProvider(
                    (id, inv, player) -> new ButcherStationMenu(id, inv, pos, false),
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
        if (!(level.getBlockEntity(pos) instanceof ButcherTableBlockEntity tableBe)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return (tableBe.isOccupied() || player.isShiftKeyDown()
                    || CorpseStationHelper.hasHeldCorpseClientSide(level, player))
                    ? InteractionResult.SUCCESS
                    : InteractionResult.PASS;
        }
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }

        if (tableBe.isOccupied()) {
            CorpseEntity mounted = tableBe.resolveMountedCorpse(serverLevel);
            if (mounted != null) {
                mounted.handlePlayerInteract(serverPlayer, InteractionHand.MAIN_HAND, hitResult.getLocation());
                return InteractionResult.CONSUME;
            }
            tableBe.clearOccupancy(serverLevel);
        }

        CorpseEntity heldCorpse = CorpseMovementManager.getHeldCorpse(serverPlayer);
        if (heldCorpse != null) {
            CorpseStationHelper.tryMountOnTable(serverLevel, serverPlayer, pos, heldCorpse);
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
        if (!(level.getBlockEntity(pos) instanceof ButcherTableBlockEntity tableBe)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        if (tableBe.isOccupied()) {
            if (level.isClientSide) {
                if (!player.isSecondaryUseActive()) {
                    CorpseEntity mounted = tableBe.findMountedCorpse(level);
                    if (mounted != null && mounted.getRemainingSteps() > 0 && mounted.canBeCarvedWith(stack)) {
                        CinematicInteractionsCompat.tryOpenTableClient(player, mounted, hitResult.getLocation());
                    }
                }
                return ItemInteractionResult.SUCCESS;
            }
            if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
                CorpseEntity mounted = tableBe.resolveMountedCorpse(serverLevel);
                if (mounted != null) {
                    if (!serverPlayer.isSecondaryUseActive()
                            && CompatLoader.useCinematicCarving()
                            && !CinematicInteractionsCompat.hasAddonApi()
                            && mounted.getRemainingSteps() > 0
                            && mounted.canBeCarvedWith(stack)) {
                        return ItemInteractionResult.CONSUME;
                    }
                    if (!serverPlayer.isSecondaryUseActive()
                            && CompatLoader.useDiegesisCarving()
                            && mounted.canBeCarvedWith(stack)
                            && DiegesisCompatBridge.tryOpenButcherTable(serverPlayer, pos)) {
                        return ItemInteractionResult.CONSUME;
                    }
                    mounted.handlePlayerInteract(serverPlayer, hand, hitResult.getLocation());
                    return ItemInteractionResult.CONSUME;
                }
                tableBe.clearOccupancy(serverLevel);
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
                CorpseStationHelper.tryMountOnTable(serverLevel, serverPlayer, pos, heldCorpse);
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
            if (level.getBlockEntity(pos) instanceof ButcherTableBlockEntity tableBe) {
                ButcherTableBlockEntity master = tableBe.resolveMaster(level);
                if (master != null) {
                    CorpseEntity mounted = master.resolveMountedCorpse(serverLevel);
                    if (mounted != null) {
                        mounted.dismountToGround(Vec3.atCenterOf(pos).add(0.0, 0.25, 0.0));
                    }
                    master.clearOccupancy(level);
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
