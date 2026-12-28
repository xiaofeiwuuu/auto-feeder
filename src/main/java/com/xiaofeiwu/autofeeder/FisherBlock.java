package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/**
 * The auto fisher: two blocks wide, two long, three high, twelve cells in all. The MAIN column is the machine
 * (rod, engine, fish barrel), the SEAT column beside it (to the right of where you face) is a stool and a
 * parasol that reaches up to the third block, high enough to walk under. Right-click the stool
 * to sit on it; while somebody sits there the machine fishes faster.
 *
 * The block entity lives in the MAIN / FOOT / tier 0 cell, which is also the only one whose loot table drops.
 * HAS_ROD only drives the model: the rod and line are drawn while a fishing rod is loaded.
 */
public class FisherBlock extends MachineBlock {

    public static final BooleanProperty HAS_ROD = BooleanProperty.create("has_rod");
    public static final EnumProperty<Side> SIDE = EnumProperty.create("side", Side.class);
    /** How many blocks above the bottom of the machine this cell is: 0, 1 or 2. */
    public static final IntegerProperty TIER = IntegerProperty.create("tier", 0, 2);
    public static final int TIERS = 3;

    public enum Side implements StringRepresentable {
        MAIN("main"), SEAT("seat");

        private final String id;

        Side(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    // Where the rider's origin goes in the stool's cell: the cushion's top is 11 px up, and a sitting player's
    // origin (the feet) hangs well below the hips, so this is lower than the cushion.
    private static final double SEAT_Y_IN_BLOCK = 11.0 / 16.0 - 0.45;
    private static final VoxelShape LOWER = Block.box(0, 0, 0, 16, 12, 16);
    private static final VoxelShape CANOPY = Block.box(0, 8, 0, 16, 16, 16);          // the awning, 40..48 px up
    private static final VoxelShape POLE = Block.box(7, 0, 12, 9, 16, 14);            // the pole, at the very back (Z 28..30)

    public FisherBlock(Properties properties,
                       BlockEntityType.BlockEntitySupplier<? extends MachineBlockEntity> factory,
                       Supplier<? extends BlockEntityType<? extends MachineBlockEntity>> type) {
        super(properties, factory, type);
        registerDefaultState(defaultBlockState().setValue(HAS_ROD, false).setValue(SIDE, Side.MAIN).setValue(TIER, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HAS_ROD, SIDE, TIER);
    }

    // ---- the twelve cells ---------------------------------------------------------------------------

    /** What to do with one cell of the machine. */
    public interface CellVisitor {
        void visit(BlockPos pos, Part part, Side side, int tier);
    }

    /** Where a cell is, given the MAIN / FOOT / tier 0 cell. HEAD is in front, SEAT to the right, tiers go up. */
    public static BlockPos cell(BlockPos origin, Direction facing, Part part, Side side, int tier) {
        BlockPos q = origin;
        if (part == Part.HEAD) {
            q = q.relative(facing);
        }
        if (side == Side.SEAT) {
            q = q.relative(facing.getClockWise());
        }
        return q.above(tier);
    }

    public static BlockPos originOf(BlockState s, BlockPos pos) {
        Direction f = s.getValue(FACING);
        BlockPos o = pos.below(s.getValue(TIER));
        if (s.getValue(SIDE) == Side.SEAT) {
            o = o.relative(f.getCounterClockWise());
        }
        if (s.getValue(PART) == Part.HEAD) {
            o = o.relative(f.getOpposite());
        }
        return o;
    }

    public static void forEachCell(BlockPos origin, Direction facing, CellVisitor visitor) {
        for (Part part : Part.values()) {
            for (Side side : Side.values()) {
                for (int tier = 0; tier < TIERS; tier++) {
                    visitor.visit(cell(origin, facing, part, side, tier), part, side, tier);
                }
            }
        }
    }

    private static boolean isMain(BlockState s) {
        return s.getValue(PART) == Part.FOOT && s.getValue(TIER) == 0 && s.getValue(SIDE) == Side.MAIN;
    }

    // ---- placing and breaking -------------------------------------------------------------------------

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction d = ctx.getHorizontalDirection();
        Level level = ctx.getLevel();
        BlockPos origin = ctx.getClickedPos();
        boolean[] ok = {true};
        forEachCell(origin, d, (p, part, side, tier) -> {
            if (p.equals(origin)) {
                return;
            }
            if (level.isOutsideBuildHeight(p) || !level.getWorldBorder().isWithinBounds(p) || !level.getBlockState(p).canBeReplaced(ctx)) {
                ok[0] = false;
            }
        });
        return ok[0] ? defaultBlockState().setValue(FACING, d) : null;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable net.minecraft.world.level.BlockGetter level, java.util.List<net.minecraft.network.chat.Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        MachineBlockEntity.starterToolTooltip(stack, tooltip);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (level.isClientSide) {
            return;
        }
        forEachCell(pos, state.getValue(FACING), (p, part, side, tier) -> {
            if (!p.equals(pos)) {
                level.setBlock(p, state.setValue(PART, part).setValue(SIDE, side).setValue(TIER, tier), Block.UPDATE_ALL);
            }
        });
        MachineBlockEntity.loadStarterTool(level, pos, stack);
    }

    /** If any other cell disappears (blown up, ...), this one goes too. */
    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        BlockPos origin = originOf(state, pos);
        Direction d = state.getValue(FACING);
        BlockState[] result = {state};
        forEachCell(origin, d, (p, part, side, tier) -> {
            if (p.equals(neighborPos)) {
                boolean ok = neighbor.is(this) && neighbor.getValue(PART) == part && neighbor.getValue(SIDE) == side
                        && neighbor.getValue(TIER) == tier && neighbor.getValue(FACING) == d;
                result[0] = ok ? state : Blocks.AIR.defaultBlockState();
            }
        });
        return result[0];
    }

    @Override
    protected void destroyCompanions(Level level, BlockPos pos, BlockState state, Player player) {
        if (level.isClientSide) {
            return;
        }
        BlockPos origin = originOf(state, pos);
        // The loot table only drops for the origin cell, so breaking any other cell drops on its behalf.
        if (!isMain(state) && !player.isCreative()) {
            BlockState os = level.getBlockState(origin);
            if (os.is(this) && player.hasCorrectToolForDrops(os)) {
                Block.dropResources(os, level, origin, level.getBlockEntity(origin), player, player.getMainHandItem());
            }
        }
        forEachCell(origin, state.getValue(FACING), (p, part, side, tier) -> {
            BlockState ps = level.getBlockState(p);
            if (!p.equals(pos) && ps.is(this)) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, 2001, p, Block.getId(ps));
            }
        });
    }

    // ---- using it ---------------------------------------------------------------------------------

    @Override
    public BlockPos entityPos(BlockState state, BlockPos pos) {
        return originOf(state, pos);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        // The stool: sit on it.
        if (state.getValue(SIDE) == Side.SEAT && state.getValue(PART) == Part.HEAD && state.getValue(TIER) == 0) {
            return sit(state, level, pos, player);
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        BlockPos origin = originOf(state, pos);
        BlockState os = level.getBlockState(origin);
        if (!os.is(this)) {
            return InteractionResult.PASS;
        }
        return useFoot(os, level, origin, player, hand);
    }

    private InteractionResult sit(BlockState state, Level level, BlockPos pos, Player player) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player.isPassenger() || player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        List<SeatEntity> taken = level.getEntitiesOfClass(SeatEntity.class, new AABB(pos));
        if (!taken.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.autofeeder.seat_taken"), true);
            return InteractionResult.CONSUME;
        }
        Direction facing = state.getValue(FACING);
        SeatEntity seat = new SeatEntity(ModRegistry.SEAT.get(), level);
        seat.setPos(pos.getX() + 0.5, pos.getY() + SEAT_Y_IN_BLOCK, pos.getZ() + 0.5);
        seat.setStool(pos);
        seat.setYRot(facing.toYRot());
        level.addFreshEntity(seat);
        player.setYRot(facing.toYRot()); // look out over the water
        player.startRiding(seat, true);
        return InteractionResult.CONSUME;
    }

    // ---- shape: the machine and the stool are low, the awning is high, the rest of the upper cells is air ----

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        int tier = state.getValue(TIER);
        if (tier == 0) {
            return LOWER;
        }
        if (state.getValue(SIDE) == Side.MAIN) {
            return Shapes.empty();
        }
        if (tier == 2) {
            return CANOPY;
        }
        return state.getValue(PART) == Part.FOOT ? POLE : Shapes.empty();
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isMain(state) ? createFootEntity(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> given) {
        if (level.isClientSide || !isMain(state)) {
            return null;
        }
        return footTicker(given);
    }
}
