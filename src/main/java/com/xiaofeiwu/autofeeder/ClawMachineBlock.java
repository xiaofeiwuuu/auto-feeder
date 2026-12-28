package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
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
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A claw machine: 4 blocks wide, 4 deep and 4 high (64 blocks). The three lower layers are the play area, with a glass
 * wall all round and the cabinet with the controls on the front; the top layer is the machine room.
 *
 * It is placed facing away from you: the block you click is the front-left corner at the bottom, the columns run to
 * your right and away from you. That block holds the block entity and drops the item.
 *
 * The play area is empty space with only thin walls, so animals can walk about in it; the shapes below are for the
 * machine facing north and are turned for the other directions.
 */
public class ClawMachineBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** I: column to the right (0..2), J: how far in, away from the player (0..2), K: the layer (0..2). */
    public static final IntegerProperty I = IntegerProperty.create("i", 0, 3);
    public static final IntegerProperty J = IntegerProperty.create("j", 0, 3);
    public static final IntegerProperty K = IntegerProperty.create("k", 0, 3);

    public static final int WIDTH = 4, DEPTH = 4, HEIGHT = 4;
    private static final VoxelShape[][][] SHAPES = new VoxelShape[WIDTH][DEPTH][HEIGHT];

    static {
        for (int i = 0; i < WIDTH; i++) {
            for (int j = 0; j < DEPTH; j++) {
                for (int k = 0; k < HEIGHT; k++) {
                    SHAPES[i][j][k] = buildShape(i, j, k);
                }
            }
        }
    }

    /** The solid parts of one block, in 16 px, for a machine facing north (the front is +Z). */
    private static VoxelShape buildShape(int i, int j, int k) {
        if (k == HEIGHT - 1) {
            return Block.box(0, 0, 0, 16, 16, 16);                                   // the machine room
        }
        VoxelShape shape = Shapes.empty();
        double wallBottom = 0;
        if (k == 0) {
            shape = Shapes.or(shape, Block.box(0, 0, 0, 16, 3, 16));                // the floor
            wallBottom = 3;
            if (j == 0) {
                shape = Shapes.or(shape, Block.box(0, 0, 8, 16, 16, 16));            // the cabinet under the front window
            }
        }
        if (i == 0) {
            shape = Shapes.or(shape, Block.box(0, wallBottom, 0, 1, 16, 16));        // glass: left
        }
        if (i == WIDTH - 1) {
            shape = Shapes.or(shape, Block.box(15, wallBottom, 0, 16, 16, 16));     // right
        }
        if (j == DEPTH - 1) {
            shape = Shapes.or(shape, Block.box(0, wallBottom, 0, 16, 16, 1));        // back
        }
        if (j == 0 && k >= 1) {
            shape = Shapes.or(shape, Block.box(0, 0, 15, 16, 16, 16));               // the front window, above the cabinet
        }
        return shape;
    }

    public ClawMachineBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(I, 0).setValue(J, 0).setValue(K, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, I, J, K);
    }

    // ---- the 27 cells --------------------------------------------------------------------------------

    public interface CellVisitor {
        void visit(BlockPos pos, int i, int j, int k);
    }

    public static BlockPos cell(BlockPos origin, Direction facing, int i, int j, int k) {
        return origin.relative(facing.getClockWise(), i).relative(facing, j).above(k);
    }

    public static BlockPos originOf(BlockState s, BlockPos pos) {
        Direction f = s.getValue(FACING);
        return pos.below(s.getValue(K)).relative(f.getOpposite(), s.getValue(J)).relative(f.getCounterClockWise(), s.getValue(I));
    }

    private static void forEachCell(BlockPos origin, Direction facing, CellVisitor v) {
        for (int i = 0; i < WIDTH; i++) {
            for (int j = 0; j < DEPTH; j++) {
                for (int k = 0; k < HEIGHT; k++) {
                    v.visit(cell(origin, facing, i, j, k), i, j, k);
                }
            }
        }
    }

    private static boolean isOrigin(BlockState s) {
        return s.getValue(I) == 0 && s.getValue(J) == 0 && s.getValue(K) == 0;
    }

    // ---- placing and breaking -------------------------------------------------------------------------

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction d = ctx.getHorizontalDirection();
        Level level = ctx.getLevel();
        BlockPos origin = ctx.getClickedPos();
        boolean[] ok = {true};
        forEachCell(origin, d, (p, i, j, k) -> {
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
        forEachCell(pos, state.getValue(FACING), (p, i, j, k) -> {
            if (!p.equals(pos)) {
                level.setBlock(p, state.setValue(I, i).setValue(J, j).setValue(K, k), Block.UPDATE_ALL);
            }
        });
    }

    /** If any of the other cells disappears, this one goes too. */
    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        BlockPos origin = originOf(state, pos);
        Direction d = state.getValue(FACING);
        BlockState[] result = {state};
        forEachCell(origin, d, (p, i, j, k) -> {
            if (p.equals(neighborPos)) {
                boolean ok = neighbor.is(this) && neighbor.getValue(I) == i && neighbor.getValue(J) == j
                        && neighbor.getValue(K) == k && neighbor.getValue(FACING) == d;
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
            forEachCell(origin, state.getValue(FACING), (p, i, j, k) -> {
                BlockState ps = level.getBlockState(p);
                if (!p.equals(pos) && ps.is(this)) {
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                    level.levelEvent(player, 2001, p, Block.getId(ps));
                }
            });
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    // ---- using it -----------------------------------------------------------------------------------

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(level.getBlockEntity(originOf(state, pos)) instanceof ClawMachineBlockEntity machine)) {
            return InteractionResult.PASS;
        }
        // Animals the player is leading go in.
        List<Mob> led = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(12.0), m -> m.getLeashHolder() == player);
        if (!led.isEmpty()) {
            int loaded = 0;
            for (Mob m : led) {
                int r = machine.tryLoad(m, player);
                if (r == -2) {
                    player.displayClientMessage(Component.translatable("message.autofeeder.claw_too_big", m.getDisplayName()), true);
                } else if (r == -1) {
                    player.displayClientMessage(Component.translatable("message.autofeeder.claw_full"), true);
                    break;
                } else {
                    loaded++;
                }
            }
            if (loaded > 0) {
                player.displayClientMessage(Component.translatable("message.autofeeder.claw_loaded", loaded), true);
            }
            return InteractionResult.CONSUME;
        }
        ItemStack held = player.getItemInHand(hand);
        // Food in hand goes into the machine, for the animals inside.
        if (!held.isEmpty() && held.is(ModRegistry.FEED_TAG)) {
            ItemStack rest = ItemHandlerHelper.insertItem(machine.food(), held.copy(), false);
            if (rest.getCount() != held.getCount() && !player.getAbilities().instabuild) {
                player.setItemInHand(hand, rest);
            }
            player.displayClientMessage(Component.translatable("message.autofeeder.claw_fed", held.getHoverName()), true);
            return InteractionResult.CONSUME;
        }
        // Already sitting at the machine: a right-click grabs.
        if (player.getVehicle() instanceof SeatEntity seat && seat.stool().equals(originOf(state, pos))) {
            machine.operate(ClawMachineBlockEntity.BTN_GRAB, player);
            return InteractionResult.CONSUME;
        }
        // Sneaking: the small panel, for the mode and for letting the animals out.
        if (player.isShiftKeyDown()) {
            if (player instanceof ServerPlayer serverPlayer) {
                BlockPos origin = originOf(state, pos);
                NetworkHooks.openScreen(serverPlayer, machine, buf -> buf.writeBlockPos(origin));
            }
            return InteractionResult.CONSUME;
        }
        // Otherwise: sit down at the machine and drive it.
        String problem = machine.seat(player);
        if (problem != null) {
            player.displayClientMessage(Component.translatable(problem), true);
        }
        return InteractionResult.CONSUME;
    }

    // ---- shape and entity ----------------------------------------------------------------------------

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return DoorShapes.rotated(SHAPES[state.getValue(I)][state.getValue(J)][state.getValue(K)], state.getValue(FACING));
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> given) {
        if (level.isClientSide || !isOrigin(state)) {
            return null;
        }
        return createTickerHelper(given, ModRegistry.CLAW_MACHINE_BE.get(), ClawMachineBlockEntity::serverTick);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isOrigin(state) ? new ClawMachineBlockEntity(pos, state) : null;
    }
}
