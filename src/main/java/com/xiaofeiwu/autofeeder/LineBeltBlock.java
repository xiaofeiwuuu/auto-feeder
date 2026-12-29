package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * A belt, half a block high. It runs the way the player looked when it was put down. Fed from behind it is straight;
 * fed only from one side it is a bend, drawn with its rail round the outside.
 */
public class LineBeltBlock extends BaseEntityBlock {

    public enum Turn implements StringRepresentable {
        STRAIGHT, LEFT, RIGHT, RISING;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<Turn> SHAPE = EnumProperty.create("shape", Turn.class);
    private static final VoxelShape BODY = Block.box(0, 0, 0, 16, 8, 16);

    private static final VoxelShape[] RAMPS = new VoxelShape[4];
    static {
        for (Direction front : Direction.Plane.HORIZONTAL) {
            VoxelShape shape = BODY;
            for (int i = 0; i < 4; i++) {
                int x = front.getStepX(), z = front.getStepZ();
                shape = net.minecraft.world.phys.shapes.Shapes.or(shape, Block.box(
                        x > 0 ? i * 4 : 0, 8, z > 0 ? i * 4 : 0,
                        x < 0 ? 16 - i * 4 : 16, 10 + 4 * i, z < 0 ? 16 - i * 4 : 16));
            }
            RAMPS[front.get2DDataValue()] = shape.optimize();
        }
    }

    public LineBeltBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SHAPE, Turn.STRAIGHT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SHAPE);
    }

    /** Whether what stands on that side of {@code pos} sends its goods here. */
    static boolean feeds(BlockGetter level, BlockPos pos, Direction side) {
        BlockState there = level.getBlockState(pos.relative(side));
        Direction to = side.getOpposite();
        if (there.getBlock() instanceof LineBeltBlock && there.getValue(SHAPE) == Turn.RISING) return false;
        if (there.getBlock() instanceof LineBeltBlock || there.getBlock() instanceof LineHopperBlock || there.getBlock() instanceof LineBottlerBlock) {
            return there.getValue(FACING) == to;
        }
        if (there.getBlock() instanceof LineSorterBlock) {
            Direction front = there.getValue(FACING);
            return front == to || front.getClockWise() == to || front.getCounterClockWise() == to;
        }
        return false;
    }

    private static BlockState shaped(BlockState state, BlockGetter level, BlockPos pos) {
        if (state.getValue(SHAPE) == Turn.RISING) return state;
        Direction front = state.getValue(FACING);
        boolean left = feeds(level, pos, front.getCounterClockWise()), right = feeds(level, pos, front.getClockWise());
        Turn turn = feeds(level, pos, front.getOpposite()) || left == right ? Turn.STRAIGHT : left ? Turn.LEFT : Turn.RIGHT;
        return state.setValue(SHAPE, turn);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return shaped(defaultBlockState().setValue(FACING, ctx.getHorizontalDirection()), ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return dir.getAxis().isHorizontal() ? shaped(state, level, pos) : state;
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        Turn turn = state.getValue(SHAPE);
        return state.rotate(mirror.getRotation(state.getValue(FACING)))
                .setValue(SHAPE, mirror == Mirror.NONE || turn == Turn.STRAIGHT || turn == Turn.RISING ? turn : turn == Turn.LEFT ? Turn.RIGHT : Turn.LEFT);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(SHAPE) == Turn.RISING ? RAMPS[state.getValue(FACING).get2DDataValue()] : BODY;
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
        return new LineBeltBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || type != ModRegistry.LINE_BELT_BE.get() ? null : (lvl, pos, st, be) -> ((LineBeltBlockEntity) be).serverTick();
    }

    /** With an empty hand: sneaking turns the belt a quarter, otherwise it takes off what lies on it. A stick toggles the ramp. A non-block test piece goes on the belt; blocks are still placed normally. */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof net.minecraft.world.item.BlockItem || !(level.getBlockEntity(pos) instanceof LineBeltBlockEntity belt)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (held.is(net.minecraft.world.item.Items.STICK)) {
            if (!player.mayBuild()) return InteractionResult.PASS;
            if (!belt.item().isEmpty() || !belt.rising() && !level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) {
                player.displayClientMessage(Component.translatable("message.autofeeder.belt.clear"), true);
            } else {
                Turn turn = belt.rising() ? Turn.STRAIGHT : Turn.RISING;
                level.setBlock(pos, shaped(state.setValue(SHAPE, turn), level, pos), Block.UPDATE_ALL);
                player.displayClientMessage(Component.translatable(turn == Turn.RISING ?
                        "message.autofeeder.belt.up" : "message.autofeeder.belt.flat"), true);
            }
        } else if (!held.isEmpty()) {
            if (belt.take(held.copyWithCount(1), Direction.UP)) {
                if (!player.isCreative()) held.shrink(1);
            } else {
                player.displayClientMessage(Component.translatable("message.autofeeder.belt.busy"), true);
            }
        } else if (player.isShiftKeyDown()) {
            Direction front = state.getValue(FACING).getClockWise();
            level.setBlock(pos, shaped(state.setValue(FACING, front), level, pos), Block.UPDATE_ALL);
            belt.turned(front);
            player.displayClientMessage(Component.translatable("message.autofeeder.conveyor.turned", Component.translatable("direction.autofeeder." + front.getName())), true);
        } else if (!belt.item().isEmpty()) {
            ItemHandlerHelper.giveItemToPlayer(player, belt.removeItem());
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof LineBeltBlockEntity belt) {
            ItemStack lying = belt.removeItem();
            if (!lying.isEmpty()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, lying);
            }
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
