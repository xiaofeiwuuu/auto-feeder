package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.Vec3;

/**
 * The parts of a line that have a front: the motor and the stations. The front is the side with the maker's badge,
 * and on a tool arm the side its arm is mounted on. It is kept off the sides the rails come in by, as far as that
 * can be done, and turns towards whoever puts the block up.
 */
public class LineUnitBlock extends LineBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    public LineUnitBlock(Properties properties, Kind kind) {
        super(properties, kind);
        // what every one of them looked like before it could be turned: saves from then load as they were
        registerDefaultState(defaultBlockState().setValue(FACING, kind == Kind.ARM ? Direction.EAST : Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
    }

    private static boolean railAt(BlockGetter level, BlockPos pos, Direction side) {
        return level.getBlockState(pos.relative(side)).getBlock() instanceof LineBlock;
    }

    /**
     * The side to face for somebody standing at {@code from} and looking along {@code look}: across the rails and
     * on their side of them when the rails run one way, or else straight at them when that side is free.
     */
    static Direction frontFor(BlockGetter level, BlockPos pos, Vec3 from, Direction look) {
        boolean alongX = railAt(level, pos, Direction.EAST) || railAt(level, pos, Direction.WEST);
        boolean alongZ = railAt(level, pos, Direction.NORTH) || railAt(level, pos, Direction.SOUTH);
        if (alongX != alongZ) {
            double off = alongX ? from.z - (pos.getZ() + 0.5) : from.x - (pos.getX() + 0.5);
            if (Math.abs(off) < 0.5) { // standing in line with the rails: neither side is theirs
                Direction right = look.getClockWise();
                return right.getAxis() == (alongX ? Direction.Axis.Z : Direction.Axis.X) ? right : look.getOpposite();
            }
            return alongX ? (off > 0 ? Direction.SOUTH : Direction.NORTH) : (off > 0 ? Direction.EAST : Direction.WEST);
        }
        return free(level, pos, look.getOpposite());
    }

    /** {@code wanted}, or the nearest side to it no rail comes in by; {@code wanted} again when there is none. */
    static Direction free(BlockGetter level, BlockPos pos, Direction wanted) {
        for (Direction d : new Direction[]{wanted, wanted.getClockWise(), wanted.getCounterClockWise(), wanted.getOpposite()}) {
            if (!railAt(level, pos, d)) {
                return d;
            }
        }
        return wanted;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState state = super.getStateForPlacement(ctx);
        Player player = ctx.getPlayer();
        Vec3 from = player == null ? Vec3.atCenterOf(ctx.getClickedPos()) : player.position();
        return state.setValue(FACING, frontFor(ctx.getLevel(), ctx.getClickedPos(), from, ctx.getHorizontalDirection()));
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        boolean joined = dir.getAxis().isHorizontal() && !state.getValue(side(dir)) && neighbor.getBlock() instanceof LineBlock;
        state = super.updateShape(state, dir, neighbor, level, pos, neighborPos);
        if (joined && dir == state.getValue(FACING)) { // a rail has just been run into its front: step aside, once
            state = state.setValue(FACING, free(level, pos, dir));
        }
        return state;
    }

    /** Turns it a quarter, as the wrench and a sneaking empty hand do. */
    static void turn(Level level, BlockPos pos, Player player) {
        BlockState state = level.getBlockState(pos);
        if (!state.hasProperty(FACING)) {
            return;
        }
        Direction front = state.getValue(FACING).getClockWise();
        level.setBlock(pos, state.setValue(FACING, front), Block.UPDATE_ALL);
        player.displayClientMessage(Component.translatable("message.autofeeder.conveyor.turned", Component.translatable("direction.autofeeder." + front.getName())), true);
    }
}
