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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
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
 * A sliding glass door: four blocks wide, two high. The two middle columns hold the two leaves; opening slides the
 * left leaf into the left-most column and the right leaf into the right-most one. It opens by itself when a player
 * comes near and closes once they are gone, never while somebody is still in the doorway; right-click opens or
 * closes it by hand.
 *
 * The columns run to the right of where the placer faces, starting at the block that was clicked (index 0). The
 * block that was clicked, at the bottom, is also the one that runs the checks and the only one that drops the item.
 */
public class SlidingDoorBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final IntegerProperty INDEX = IntegerProperty.create("index", 0, 3);
    /** Up to three blocks high; a two-block door never has tier 2. */
    public static final IntegerProperty TIER = IntegerProperty.create("tier", 0, 2);
    public static final BooleanProperty OPEN = BooleanProperty.create("open");

    private static final int WIDTH = 4;
    private static final int CHECK_TICKS = 4;

    // Shapes, in the block's own 16 px (the door plane is the middle of the block's depth; facing north). The end columns
    // always hold a fixed pane in the middle plane (z 7..9, the same as a vanilla glass pane); the leaves run on a track right
    // behind it. There is no floor rail. The topmost block also holds the header.
    private static final VoxelShape HEADER = Block.box(0, 13.5, 3.5, 16, 16, 12.5);   // the top 2.5 px of the top block
    private static final VoxelShape FIXED_FULL = Block.box(0, 0, 7, 16, 16, 9);
    private static final VoxelShape FIXED_TOP = Block.box(0, 0, 7, 16, 13.5, 9);
    private static final VoxelShape LEAF_FULL = Block.box(0, 0, 9.2, 16, 16, 10.4);
    private static final VoxelShape LEAF_TOP = Block.box(0, 0, 9.2, 16, 13.5, 10.4);

    private final int height;

    /** @param height how many blocks high the door is: 2 or 3 */
    public SlidingDoorBlock(Properties properties, int height) {
        super(properties);
        this.height = height;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(INDEX, 0).setValue(TIER, 0).setValue(OPEN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, INDEX, TIER, OPEN);
    }

    public int height() {
        return height;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL; // BaseEntityBlock would make it invisible
    }

    /** Only the bottom-left block has one: it carries the client's animation of the leaves. */
    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isOrigin(state) ? new SlidingDoorBlockEntity(pos, state) : null;
    }

    // ---- the eight cells ---------------------------------------------------------------------------

    public interface CellVisitor {
        void visit(BlockPos pos, int index, int tier);
    }

    public static BlockPos cell(BlockPos origin, Direction facing, int index, int tier) {
        return origin.relative(facing.getClockWise(), index).above(tier);
    }

    public static BlockPos originOf(BlockState s, BlockPos pos) {
        return pos.below(s.getValue(TIER)).relative(s.getValue(FACING).getCounterClockWise(), s.getValue(INDEX));
    }

    private void forEachCell(BlockPos origin, Direction facing, CellVisitor v) {
        for (int i = 0; i < WIDTH; i++) {
            for (int t = 0; t < height; t++) {
                v.visit(cell(origin, facing, i, t), i, t);
            }
        }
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

    private static boolean isOrigin(BlockState s) {
        return s.getValue(INDEX) == 0 && s.getValue(TIER) == 0;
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
            // The loot table drops only for the origin cell, so breaking any other cell drops on its behalf.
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

    // ---- opening and closing --------------------------------------------------------------------------

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide) {
            setOpen(level, originOf(state, pos), state.getValue(FACING), !state.getValue(OPEN));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private void setOpen(Level level, BlockPos origin, Direction facing, boolean open) {
        forEachCell(origin, facing, (p, i, t) -> {
            BlockState s = level.getBlockState(p);
            if (s.is(this) && s.getValue(OPEN) != open) {
                level.setBlock(p, s.setValue(OPEN, open), Block.UPDATE_ALL);
            }
        });
        BlockPos centre = cell(origin, facing, 1, 0);
        level.playSound(null, centre, open ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.7F, 1.4F);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.is(this) || !isOrigin(state)) {
            return;
        }
        Direction facing = state.getValue(FACING);
        // The two middle columns, both blocks high: where people walk through, and where the leaves close.
        AABB doorway = new AABB(cell(pos, facing, 1, 0)).minmax(new AABB(cell(pos, facing, 2, height - 1)));
        boolean open = state.getValue(OPEN);
        if (!open && AutoDoorBlock.wantsOpen(level, doorway, facing)) {
            setOpen(level, pos, facing, true);
        } else if (open && AutoDoorBlock.mayClose(level, doorway, facing)
                && level.getEntitiesOfClass(LivingEntity.class, doorway.inflate(0.2)).isEmpty()) {
            setOpen(level, pos, facing, false);
        }
        level.scheduleTick(pos, this, CHECK_TICKS);
    }

    // ---- shape ---------------------------------------------------------------------------------------

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        int i = state.getValue(INDEX), t = state.getValue(TIER);
        boolean open = state.getValue(OPEN);
        boolean middle = i == 1 || i == 2;
        boolean top = t == height - 1;
        VoxelShape fixed = top ? FIXED_TOP : FIXED_FULL;
        VoxelShape leaf = top ? LEAF_TOP : LEAF_FULL;
        VoxelShape shape = top ? HEADER : Shapes.empty();
        if (middle) {
            if (!open) {
                shape = Shapes.or(shape, leaf);                 // a closed leaf; open, only the header is left
            }
        } else {
            shape = Shapes.or(shape, fixed);                    // the fixed pane
            if (open) {
                shape = Shapes.or(shape, leaf);                 // and the leaf that has slid behind it
            }
        }
        return DoorShapes.rotated(shape, state.getValue(FACING));
    }

    @Override
    public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos, PathComputationType type) {
        return false; // mobs treat it as a wall; the middle opens up for players who walk through
    }
}
