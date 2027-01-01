package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A machine two blocks each way: the cells of a tall machine, and the same again one block to the right (SIDE). Two
 * high, or one (the hen house). The block entity is in the cell that is FOOT, LOWER and not SIDE, the one clicked when
 * it was placed. One placed before it was this wide has no right half: its block entity builds it.
 */
public class WideMachineBlock extends TallMachineBlock {

    public static final BooleanProperty SIDE = BooleanProperty.create("side");

    private final boolean tall;

    public WideMachineBlock(Properties properties, BlockEntityType.BlockEntitySupplier<? extends MachineBlockEntity> factory,
                            Supplier<? extends BlockEntityType<? extends MachineBlockEntity>> type, boolean tall) {
        super(properties, factory, type);
        this.tall = tall;
        registerDefaultState(defaultBlockState().setValue(SIDE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SIDE);
    }

    static BlockPos home(BlockState state, BlockPos pos) {
        BlockPos o = TallMachineBlock.origin(state, pos);
        return state.getValue(SIDE) ? o.relative(state.getValue(FACING).getCounterClockWise()) : o;
    }

    private static boolean isHome(BlockState state) {
        return state.getValue(PART) == Part.FOOT && state.getValue(LAYER) == Layer.LOWER && !state.getValue(SIDE);
    }

    /** Every cell but the home one, with the state it should have. */
    static void others(BlockPos home, BlockState homeState, java.util.function.BiConsumer<BlockPos, BlockState> each) {
        Direction d = homeState.getValue(FACING);
        boolean tall = homeState.getBlock() instanceof WideMachineBlock wide && wide.tall;
        for (Part part : Part.values()) {
            for (Layer layer : tall ? Layer.values() : new Layer[]{Layer.LOWER}) {
                for (boolean side : new boolean[]{false, true}) {
                    if (part == Part.FOOT && layer == Layer.LOWER && !side) {
                        continue;
                    }
                    BlockPos p = home;
                    if (part == Part.HEAD) {
                        p = p.relative(d);
                    }
                    if (layer == Layer.UPPER) {
                        p = p.above();
                    }
                    if (side) {
                        p = p.relative(d.getClockWise());
                    }
                    each.accept(p, homeState.setValue(PART, part).setValue(LAYER, layer).setValue(SIDE, side));
                }
            }
        }
    }

    @Override
    public BlockPos entityPos(BlockState state, BlockPos pos) {
        return home(state, pos);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState state = defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
        Level level = ctx.getLevel();
        boolean[] ok = {true};
        others(ctx.getClickedPos(), state, (p, s) -> ok[0] &= !level.isOutsideBuildHeight(p) && level.getWorldBorder().isWithinBounds(p) && level.getBlockState(p).canBeReplaced(ctx));
        return ok[0] ? state : null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide) {
            others(pos, state, (p, s) -> level.setBlock(p, s, Block.UPDATE_ALL));
            MachineBlockEntity.loadStarterTool(level, pos, stack);
        }
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (!tall && state.getValue(LAYER) == Layer.UPPER) {
            return state; // left over from when it was two high: the block entity below clears it
        }
        BlockPos home = home(state, pos);
        BlockState homeState = state.setValue(PART, Part.FOOT).setValue(LAYER, Layer.LOWER).setValue(SIDE, false);
        if (neighborPos.equals(home)) {
            return neighbor == homeState ? state : Blocks.AIR.defaultBlockState();
        }
        BlockState[] wanted = {null};
        others(home, homeState, (p, s) -> {
            if (p.equals(neighborPos)) {
                wanted[0] = s;
            }
        });
        if (wanted[0] == null || neighbor == wanted[0]) {
            return state;
        }
        // A hen house from before it was two wide has no right half yet: its block entity builds it, nothing breaks.
        return wanted[0].getValue(SIDE) && !state.getValue(SIDE) && !neighbor.is(this) ? state : Blocks.AIR.defaultBlockState();
    }

    @Override
    protected void destroyCompanions(Level level, BlockPos pos, BlockState state, Player player) {
        if (level.isClientSide) {
            return;
        }
        BlockPos home = home(state, pos);
        BlockState homeState = level.getBlockState(home);
        if (!isHome(state) && !player.isCreative() && homeState.is(this) && player.hasCorrectToolForDrops(homeState)) {
            Block.dropResources(homeState, level, home, level.getBlockEntity(home), player, player.getMainHandItem());
        }
        Consumer<BlockPos> clear = p -> {
            BlockState there = level.getBlockState(p);
            if (!p.equals(pos) && there.is(this)) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, 2001, p, Block.getId(there));
            }
        };
        // The home cell goes first. Taking a cell away makes its neighbours fall apart by themselves, and those
        // drop what their loot table gives: were the home cell still standing then, the machine would drop twice.
        clear.accept(home);
        others(home, state.setValue(PART, Part.FOOT).setValue(LAYER, Layer.LOWER).setValue(SIDE, false), (p, s) -> clear.accept(p));
        for (BlockPos p : BlockPos.betweenClosed(home.offset(-1, 1, -1), home.offset(1, 1, 1))) { // and what an older one left above
            if (!tall && level.getBlockState(p).is(this) && level.getBlockState(p).getValue(LAYER) == Layer.UPPER) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        BlockPos home = home(state, pos);
        BlockState homeState = level.getBlockState(home);
        return homeState.is(this) ? useFoot(homeState, level, home, player, hand) : InteractionResult.PASS;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isHome(state) ? createFootEntity(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> given) {
        return level.isClientSide || !isHome(state) ? null : footTicker(given);
    }

    /** Builds whatever cells are missing, when there is room for all of them. */
    static void complete(Level level, BlockPos home, BlockState state) {
        boolean[] missing = {false}, room = {true};
        others(home, state, (p, s) -> {
            if (level.getBlockState(p) != s) {
                missing[0] = true;
                room[0] &= level.getBlockState(p).canBeReplaced();
            }
        });
        if (missing[0] && room[0]) {
            others(home, state, (p, s) -> level.setBlock(p, s, Block.UPDATE_ALL));
        }
    }
}
