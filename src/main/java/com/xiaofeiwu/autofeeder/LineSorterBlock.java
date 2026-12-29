package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * The sorter. Its front (the default way out) is the way the player looked when it was put down. Clicking its left
 * or right half with something in the hand puts that thing on that side's list, or takes it off again; the thing
 * stays in the hand.
 */
public class LineSorterBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape BODY = Shapes.or(Block.box(0, 0, 0, 16, 8, 16), Block.box(0, 13, 0, 16, 16, 16),
            Block.box(0, 8, 0, 2, 13, 2), Block.box(14, 8, 0, 16, 13, 2), Block.box(0, 8, 14, 2, 13, 16), Block.box(14, 8, 14, 16, 13, 16));

    public LineSorterBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return BODY;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos, PathComputationType type) {
        return false;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LineSorterBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || type != ModRegistry.LINE_SORTER_BE.get() ? null : (lvl, pos, st, be) -> ((LineSorterBlockEntity) be).serverTick();
    }

    /** Which side's list a click is for: the half of the sorter it landed on, seen along the way the goods travel. */
    static int sideOf(BlockState state, BlockPos pos, BlockHitResult hit) {
        Direction left = state.getValue(FACING).getCounterClockWise();
        double across = (hit.getLocation().x - pos.getX() - 0.5) * left.getStepX() + (hit.getLocation().z - pos.getZ() - 0.5) * left.getStepZ();
        return across >= 0 ? LineSorterBlockEntity.LEFT : LineSorterBlockEntity.RIGHT;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof LineSorterBlockEntity sorter)) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof net.minecraft.world.item.BlockItem block
                && (block.getBlock() instanceof LineBeltBlock || block.getBlock() instanceof LineSorterBlock || block.getBlock() instanceof LineHopperBlock)) {
            return InteractionResult.PASS; // the line is being built on: a belt in the hand is a belt to put down
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        int side = sideOf(state, pos, hit);
        Component sideName = Component.translatable("info.autofeeder.sorter.way." + side);
        if (!held.isEmpty()) {
            int did = sorter.toggle(side, held.getItem());
            player.displayClientMessage(did == 0 ? Component.translatable("message.autofeeder.sorter.full", sideName, LineSorterBlockEntity.SAMPLES).withStyle(ChatFormatting.RED)
                    : Component.translatable(did > 0 ? "message.autofeeder.sorter.added" : "message.autofeeder.sorter.removed", held.getHoverName(), sideName), true);
        } else if (player.isShiftKeyDown()) {
            Direction front = state.getValue(FACING).getClockWise();
            ItemStack inside = sorter.removeItem(); // its way in and out are no longer where they were
            level.setBlock(pos, state.setValue(FACING, front), Block.UPDATE_ALL);
            if (!inside.isEmpty()) {
                ItemHandlerHelper.giveItemToPlayer(player, inside);
            }
            player.displayClientMessage(Component.translatable("message.autofeeder.conveyor.turned", Component.translatable("direction.autofeeder." + front.getName())), true);
        } else if (!sorter.item().isEmpty()) {
            ItemHandlerHelper.giveItemToPlayer(player, sorter.removeItem());
        } else if (hit.getDirection() == Direction.UP && player.mayBuild()) {
            player.displayClientMessage(Component.translatable("info.autofeeder.sorter.category", sideName, sorter.cycle(side).label()), true);
        } else {
            player.displayClientMessage(Component.translatable("message.autofeeder.sorter.how"), true);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof LineSorterBlockEntity sorter) {
            ItemStack inside = sorter.removeItem();
            if (!inside.isEmpty()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, inside);
            }
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
