package com.xiaofeiwu.autofeeder;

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
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/** The filling machine. Its front, where the filled containers come out, faces the player who put it down. */
public class LineBottlerBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    public LineBottlerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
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
        return new LineBottlerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || type != ModRegistry.LINE_BOTTLER_BE.get() ? null : (lvl, pos, st, be) -> ((LineBottlerBlockEntity) be).serverTick();
    }

    /**
     * Empty bottles or buckets in the hand go in. An empty hand takes what is filled, or, when there is nothing,
     * changes what the machine makes; sneaking, it turns the machine.
     */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof LineBottlerBlockEntity bottler)) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getItemInHand(hand);
        if (!held.isEmpty() && !bottler.empties().isItemValid(0, held)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!held.isEmpty()) {
            if (!bottler.acceptsEmpty(held)) {
                player.displayClientMessage(Component.translatable("info.autofeeder.bottler.wrong_mode"), true);
                return InteractionResult.CONSUME;
            }
            ItemStack left = bottler.empties().insertItem(0, held.copy(), false);
            if (left.getCount() == held.getCount()) {
                player.displayClientMessage(Component.translatable("message.autofeeder.bottler.no_room"), true);
            } else if (!player.isCreative()) {
                player.setItemInHand(hand, left);
            }
        } else if (player.isShiftKeyDown()) {
            Direction front = state.getValue(FACING).getClockWise();
            level.setBlock(pos, state.setValue(FACING, front), Block.UPDATE_ALL);
            player.displayClientMessage(Component.translatable("message.autofeeder.conveyor.turned", Component.translatable("direction.autofeeder." + front.getName())), true);
        } else if (!bottler.output().getStackInSlot(0).isEmpty()) {
            ItemHandlerHelper.giveItemToPlayer(player, bottler.output().extractItem(0, 64, false));
        } else {
            bottler.nextMode();
            if (bottler.wrongContainer()) {
                ItemHandlerHelper.giveItemToPlayer(player, bottler.empties().extractItem(0, 64, false));
            }
            player.displayClientMessage(Component.translatable("info.autofeeder.bottler.mode." + bottler.mode().name().toLowerCase(java.util.Locale.ROOT)), true);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof LineBottlerBlockEntity bottler) {
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, bottler.empties().extractItem(0, 64, false));
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, bottler.output().extractItem(0, 64, false));
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
