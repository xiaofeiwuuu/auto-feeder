package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * A roller shutter door: three blocks wide and three high. The curtain hangs from the roll housing in the top
 * block; opening rolls it up, one block at a time, so there are four stages (STAGE 0 closed, 3 rolled up). Each
 * stage is its own set of models, which is all the animation there is. From stage 2 on there are two blocks of
 * room under it and a player can walk through.
 *
 * It opens by itself, like the other automatic doors (see {@link AutoDoorBlock}), and does not come down on
 * anything standing under it. The columns run to the right of where the placer faces; the block that was
 * clicked (bottom left) runs the checks and is the only one that drops the item.
 */
public class RollerShutterBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final IntegerProperty INDEX = IntegerProperty.create("index", 0, 2);
    public static final IntegerProperty TIER = IntegerProperty.create("tier", 0, 2);
    /** 0 closed ... 3 rolled up; 4 is never placed: it is the state the renderer draws a tile of curtain with. */
    public static final IntegerProperty STAGE = IntegerProperty.create("stage", 0, 4);

    private static final int WIDTH = 3, HEIGHT = 3;
    private static final int OPEN_STAGE = 3, WALKABLE_STAGE = 2;
    private static final int CHECK_TICKS = 4, MOVE_TICKS = 3;

    // Shapes for a door facing north, in the block's own 16 px. The housing is 10 px tall at the top of the third block.
    private static final VoxelShape HOUSING = Block.box(0, 6, 3, 16, 16, 13);
    private static final double HOUSING_BOTTOM = 38.0;
    private static final double[] STAGE_BOTTOM = {0.0, 16.0, 32.0, HOUSING_BOTTOM, HOUSING_BOTTOM};

    /** How high the curtain's bottom edge is in a stage, in px from the floor. */
    public static double bottomOf(int stage) {
        return STAGE_BOTTOM[stage];
    }

    public RollerShutterBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(INDEX, 0).setValue(TIER, 0).setValue(STAGE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, INDEX, TIER, STAGE);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isOrigin(state) ? new RollerShutterBlockEntity(pos, state) : null;
    }

    // ---- the nine cells ----------------------------------------------------------------------------

    public interface CellVisitor {
        void visit(BlockPos pos, int index, int tier);
    }

    public static BlockPos cell(BlockPos origin, Direction facing, int index, int tier) {
        return origin.relative(facing.getClockWise(), index).above(tier);
    }

    public static BlockPos originOf(BlockState s, BlockPos pos) {
        return pos.below(s.getValue(TIER)).relative(s.getValue(FACING).getCounterClockWise(), s.getValue(INDEX));
    }

    private static void forEachCell(BlockPos origin, Direction facing, CellVisitor v) {
        for (int i = 0; i < WIDTH; i++) {
            for (int t = 0; t < HEIGHT; t++) {
                v.visit(cell(origin, facing, i, t), i, t);
            }
        }
    }

    private static boolean isOrigin(BlockState s) {
        return s.getValue(INDEX) == 0 && s.getValue(TIER) == 0;
    }

    // ---- placing and breaking -------------------------------------------------------------------------

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction d = ctx.getHorizontalDirection();
        Level level = ctx.getLevel();
        BlockPos origin = ctx.getClickedPos();
        boolean[] ok = {true};
        forEachCell(origin, d, (p, i, t) -> {
            if (!p.equals(origin) && (level.isOutsideBuildHeight(p) || !level.getWorldBorder().isWithinBounds(p)
                    || !level.getBlockState(p).canBeReplaced(ctx))) {
                ok[0] = false;
            }
        });
        return ok[0] ? defaultBlockState().setValue(FACING, d) : null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (level.isClientSide) {
            return;
        }
        forEachCell(pos, state.getValue(FACING), (p, i, t) -> {
            if (!p.equals(pos)) {
                level.setBlock(p, state.setValue(INDEX, i).setValue(TIER, t), Block.UPDATE_ALL);
            }
        });
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
        super.onPlace(state, level, pos, oldState, moving);
        if (!level.isClientSide && !oldState.is(this) && isOrigin(state)) {
            level.scheduleTick(pos, this, CHECK_TICKS);
        }
    }

    /** If any of the other cells disappears, this one goes too. */
    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        BlockPos origin = originOf(state, pos);
        Direction d = state.getValue(FACING);
        BlockState[] result = {state};
        forEachCell(origin, d, (p, i, t) -> {
            if (p.equals(neighborPos)) {
                boolean ok = neighbor.is(this) && neighbor.getValue(INDEX) == i && neighbor.getValue(TIER) == t && neighbor.getValue(FACING) == d;
                result[0] = ok ? state : Blocks.AIR.defaultBlockState();
            }
        });
        return result[0];
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            BlockPos origin = originOf(state, pos);
            if (!isOrigin(state) && !player.isCreative()) {
                BlockState os = level.getBlockState(origin);
                if (os.is(this) && player.hasCorrectToolForDrops(os)) {
                    Block.dropResources(os, level, origin, null, player, player.getMainHandItem());
                }
            }
            forEachCell(origin, state.getValue(FACING), (p, i, t) -> {
                BlockState ps = level.getBlockState(p);
                if (!p.equals(pos) && ps.is(this)) {
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                    level.levelEvent(player, 2001, p, Block.getId(ps));
                }
            });
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    // ---- moving the curtain ------------------------------------------------------------------------

    private void setStage(Level level, BlockPos origin, Direction facing, int stage) {
        forEachCell(origin, facing, (p, i, t) -> {
            BlockState s = level.getBlockState(p);
            if (s.is(this) && s.getValue(STAGE) != stage) {
                level.setBlock(p, s.setValue(STAGE, stage), Block.UPDATE_CLIENTS);
            }
        });
    }

    /** Both blocks of room under the curtain, over the whole width: what must be clear before it comes down. */
    private static AABB doorway(BlockPos origin, Direction facing) {
        return new AABB(cell(origin, facing, 0, 0)).minmax(new AABB(cell(origin, facing, WIDTH - 1, 1)));
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide) {
            BlockPos origin = originOf(state, pos);
            Direction facing = state.getValue(FACING);
            boolean raise = state.getValue(STAGE) < WALKABLE_STAGE;
            if (raise || level.getEntitiesOfClass(LivingEntity.class, doorway(origin, facing).inflate(0.2)).isEmpty()) {
                setStage(level, origin, facing, raise ? OPEN_STAGE : 0);
                sound(level, origin, facing, raise);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static void sound(Level level, BlockPos origin, Direction facing, boolean opening) {
        level.playSound(null, cell(origin, facing, 1, 1), opening ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE,
                SoundSource.BLOCKS, 0.6F, 0.7F);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.is(this) || !isOrigin(state)) {
            return;
        }
        Direction facing = state.getValue(FACING);
        int stage = state.getValue(STAGE);
        // Looking for people is done at the middle column, two blocks high, over the whole width of the door.
        AABB base = new AABB(cell(pos, facing, 1, 0)).minmax(new AABB(cell(pos, facing, 1, 1)));
        int target = stage;
        if (AutoDoorBlock.wantsOpen(level, base, facing)) {
            target = OPEN_STAGE;
        } else if (AutoDoorBlock.mayClose(level, base, facing)) {
            target = 0;
        }
        boolean moved = false;
        if (stage < target) {
            setStage(level, pos, facing, stage + 1);
            moved = true;
        } else if (stage > target) {
            // Coming down below the walkable height must not catch anybody standing under it.
            boolean clear = stage - 1 >= WALKABLE_STAGE
                    || level.getEntitiesOfClass(LivingEntity.class, doorway(pos, facing).inflate(0.2)).isEmpty();
            if (clear) {
                setStage(level, pos, facing, stage - 1);
                moved = true;
            }
        }
        if (moved) {
            level.playSound(null, cell(pos, facing, 1, 1), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.5F, 0.8F);
        }
        level.scheduleTick(pos, this, moved ? MOVE_TICKS : CHECK_TICKS);
    }

    // ---- shape ---------------------------------------------------------------------------------------

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        int i = state.getValue(INDEX), t = state.getValue(TIER), stage = state.getValue(STAGE);
        double y0 = 16.0 * t, y1 = y0 + 16.0;
        VoxelShape shape = Shapes.empty();
        // The guide rails on the two outer columns, up to the housing.
        double railTop = Math.min(y1, HOUSING_BOTTOM) - y0;
        if (railTop > 0 && (i == 0 || i == WIDTH - 1)) {
            shape = Block.box(i == 0 ? 0 : 14.5, 0, 5.5, i == 0 ? 1.5 : 16, railTop, 10.5);
        }
        // The curtain, from the bottom edge of this stage up to the housing.
        double lo = Math.max(STAGE_BOTTOM[stage], y0), hi = Math.min(HOUSING_BOTTOM, y1);
        if (hi > lo) {
            double x0 = i == 0 ? 1.5 : 0, x1 = i == WIDTH - 1 ? 14.5 : 16;
            shape = Shapes.or(shape, Block.box(x0, lo - y0, 6.4, x1, hi - y0, 9.6));
        }
        if (t == HEIGHT - 1) {
            shape = Shapes.or(shape, HOUSING);
        }
        return DoorShapes.rotated(shape, state.getValue(FACING));
    }

    @Override
    public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos, PathComputationType type) {
        return false;
    }
}
