package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;

/**
 * The desk a conveyor line is run from: two blocks wide and two deep, a desk in front with a keyboard and the knife
 * switch that starts and stops the line, a cabinet two blocks high behind it with the screen. It finds the nearest
 * line motor and lists what is wrong with the line and every station of it; while something stops the line from
 * doing its work its lamp is lit, it gives a redstone signal, and it beeps (sneak + right-click to silence it).
 *
 * Six cells; cell 0, the left half of the desk as one stands before it, holds the block entity and is the one drawn.
 */
public class LineConsoleBlock extends BaseEntityBlock {

    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 5);
    public static final BooleanProperty ON = BooleanProperty.create("on");
    /** Of each cell: how far to the right, up, and back from cell 0. Cell 1 is the half of the desk with the switch. */
    private static final int[][] CELLS = {{0, 0, 0}, {1, 0, 0}, {0, 0, 1}, {1, 0, 1}, {0, 1, 1}, {1, 1, 1}};
    private static final VoxelShape DESK = Block.box(0, 0, 0, 16, 13, 16);

    public LineConsoleBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH)
                .setValue(BlockStateProperties.LIT, false).setValue(PART, 0).setValue(ON, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HorizontalDirectionalBlock.FACING, BlockStateProperties.LIT, PART, ON);
    }

    /** Where a cell is, from cell 0 and the way the console's front looks. */
    public static BlockPos cell(BlockPos main, Direction facing, int part) {
        Direction back = facing.getOpposite(), right = back.getClockWise();
        int[] c = CELLS[part];
        return main.relative(right, c[0]).above(c[1]).relative(back, c[2]);
    }

    /** Cell 0 of the console this cell belongs to. */
    public static BlockPos main(BlockState state, BlockPos pos) {
        Direction back = state.getValue(HorizontalDirectionalBlock.FACING).getOpposite(), right = back.getClockWise();
        int[] c = CELLS[state.getValue(PART)];
        return pos.relative(right, -c[0]).below(c[1]).relative(back, -c[2]);
    }

    /** Puts a whole console down, cell 0 at {@code main}. */
    public static void place(Level level, BlockPos main, Direction facing) {
        BlockState state = ModRegistry.LINE_CONSOLE.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing);
        for (int part = 0; part < CELLS.length; part++) {
            level.setBlock(cell(main, facing, part), state.setValue(PART, part), Block.UPDATE_ALL);
        }
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection().getOpposite();
        Level level = ctx.getLevel();
        for (int part = 0; part < CELLS.length; part++) {
            BlockPos at = cell(ctx.getClickedPos(), facing, part);
            if (level.isOutsideBuildHeight(at) || !level.getBlockState(at).canBeReplaced(ctx)) {
                return null; // it needs all of its room
            }
        }
        return defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
        for (int part = 1; part < CELLS.length; part++) {
            level.setBlock(cell(pos, facing, part), state.setValue(PART, part), Block.UPDATE_ALL);
        }
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && !player.isCreative()) {
            popResource(level, pos, new ItemStack(this)); // one console, whichever cell of it was broken
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock())) {
            Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
            BlockPos main = main(state, pos);
            super.onRemove(state, level, pos, next, moving);
            for (int part = 0; part < CELLS.length; part++) { // the rest of it goes with it
                BlockPos at = cell(main, facing, part);
                BlockState there = level.getBlockState(at);
                if (!at.equals(pos) && there.is(this) && there.getValue(PART) == part && there.getValue(HorizontalDirectionalBlock.FACING) == facing) {
                    level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                }
            }
            return;
        }
        super.onRemove(state, level, pos, next, moving);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(PART) < 2 ? DESK : Shapes.block();
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1;
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    public boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        BlockState main = state.getValue(PART) == 0 ? state : level.getBlockState(main(state, pos));
        return main.is(this) && main.getValue(BlockStateProperties.LIT) ? 15 : 0;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == 0 ? new LineConsoleBlockEntity(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, ModRegistry.LINE_CONSOLE_BE.get(), (l, p, s, be) -> be.serverTick());
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        BlockPos main = main(state, pos);
        if (!(level.getBlockEntity(main) instanceof LineConsoleBlockEntity console)) {
            return InteractionResult.PASS;
        }
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable(console.toggleMuted() ? "message.autofeeder.console.muted" : "message.autofeeder.console.unmuted"), true);
            }
        } else if (state.getValue(PART) == 1) { // the half of the desk with the knife switch
            if (!level.isClientSide) {
                console.toggleLine(player);
            }
        } else if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> LineConsoleScreen.open(main));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
