package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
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
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * The parts of an overhead conveyor line, all hung under a ceiling: plain rail, the motor that drives a closed loop
 * of them, and the stations a hook passes on its way round (grabber, blade, tool arm). Any two of them side by side
 * join; what the line does is decided by the motor ({@link LineMotorBlockEntity}).
 */
public class LineBlock extends BaseEntityBlock {

    public enum Kind { RAIL, MOTOR, GRABBER, BLADE, ARM }

    /** No loop is longer than this; it also bounds every search along the rails. */
    public static final int MAX_CELLS = 256;

    private static final VoxelShape RAIL_SHAPE = Block.box(3, 11, 3, 13, 16, 13);
    private static final VoxelShape BODY_SHAPE = Block.box(2, 6, 2, 14, 16, 14);

    private final Kind kind;

    public LineBlock(Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(PipeBlock.NORTH, false).setValue(PipeBlock.EAST, false)
                .setValue(PipeBlock.SOUTH, false).setValue(PipeBlock.WEST, false));
    }

    public Kind kind() {
        return kind;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PipeBlock.NORTH, PipeBlock.EAST, PipeBlock.SOUTH, PipeBlock.WEST);
    }

    static BooleanProperty side(Direction d) {
        return PipeBlock.PROPERTY_BY_DIRECTION.get(d);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState state = defaultBlockState();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            state = state.setValue(side(d), ctx.getLevel().getBlockState(ctx.getClickedPos().relative(d)).getBlock() instanceof LineBlock);
        }
        return state;
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return dir.getAxis().isHorizontal() ? state.setValue(side(dir), neighbor.getBlock() instanceof LineBlock) : state;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return kind == Kind.RAIL ? RAIL_SHAPE : BODY_SHAPE;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return switch (kind) {
            case RAIL -> null;
            case MOTOR -> new LineMotorBlockEntity(pos, state);
            default -> new LineStationBlockEntity(pos, state);
        };
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (kind == Kind.ARM && !level.isClientSide && type == ModRegistry.LINE_STATION_BE.get()) {
            return (lvl, pos, st, be) -> ((LineStationBlockEntity) be).serverTick();
        }
        if (kind != Kind.MOTOR || level.isClientSide || type != ModRegistry.LINE_MOTOR_BE.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> ((LineMotorBlockEntity) be).serverTick();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer != null && level.getBlockEntity(pos) instanceof LineMotorBlockEntity motor) {
            motor.setHeading(placer.getDirection()); // the hooks leave the motor the way the player was looking
        }
    }

    /** The motor of the line this cell belongs to, found by walking the rails; null when it has none. */
    @Nullable
    public static LineMotorBlockEntity motorOf(Level level, BlockPos from) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        todo.add(from);
        seen.add(from);
        while (!todo.isEmpty() && seen.size() <= MAX_CELLS + 8) {
            BlockPos at = todo.poll();
            if (level.getBlockEntity(at) instanceof LineMotorBlockEntity motor) {
                return motor;
            }
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos next = at.relative(d);
                if (level.isLoaded(next) && level.getBlockState(next).getBlock() instanceof LineBlock && seen.add(next)) {
                    todo.add(next);
                }
            }
        }
        return null;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof net.minecraft.world.item.BlockItem) {
            return InteractionResult.PASS; // the line is being built on: a rail in the hand is a rail to put up, standing or sneaking
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (kind != Kind.MOTOR && held.isEmpty() && player.isShiftKeyDown() && state.hasProperty(LineUnitBlock.FACING)) {
            if (player.mayBuild()) {
                LineUnitBlock.turn(level, pos, player);
            }
            return InteractionResult.CONSUME;
        }
        if (held.is(ModRegistry.LINE_HOOK.get())) {
            LineMotorBlockEntity motor = motorOf(level, pos);
            Component answer = motor == null ? Component.translatable("message.autofeeder.line.no_motor").withStyle(ChatFormatting.RED) : motor.addHook(pos);
            if (answer == null) {
                if (!player.isCreative()) {
                    held.shrink(1);
                }
                answer = Component.translatable("message.autofeeder.line.hook_added", motor.hookCount());
            }
            player.displayClientMessage(answer, true);
            return InteractionResult.CONSUME;
        }
        if (level.getBlockEntity(pos) instanceof LineMotorBlockEntity motor) {
            if (player.isShiftKeyDown() && held.isEmpty()) {
                boolean taken = motor.takeHook();
                if (taken) {
                    ItemHandlerHelper.giveItemToPlayer(player, new ItemStack(ModRegistry.LINE_HOOK.get()));
                }
                player.displayClientMessage(Component.translatable(taken ? "message.autofeeder.line.hook_taken" : "message.autofeeder.line.no_hooks", motor.hookCount()), true);
            } else {
                player.displayClientMessage(motor.summary(), true);
            }
            return InteractionResult.CONSUME;
        }
        if (kind == Kind.ARM && level.getBlockEntity(pos) instanceof LineStationBlockEntity arm) {
            ItemStack before = arm.tool();
            if (held.isEmpty() && before.isEmpty()) {
                player.displayClientMessage(Component.translatable("message.autofeeder.line.arm_empty"), true);
                return InteractionResult.CONSUME;
            }
            arm.setTool(held.copy());
            player.setItemInHand(hand, before);
            player.displayClientMessage(held.isEmpty() ? Component.translatable("message.autofeeder.line.tool_taken", before.getHoverName())
                    : Component.translatable("message.autofeeder.line.tool_set", held.getHoverName()), true);
            return InteractionResult.CONSUME;
        }
        LineMotorBlockEntity motor = motorOf(level, pos);
        player.displayClientMessage(motor == null ? Component.translatable("message.autofeeder.line.no_motor").withStyle(ChatFormatting.RED) : motor.summary(), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof LineMotorBlockEntity motor) {
                motor.dropEverything();
            } else if (level.getBlockEntity(pos) instanceof LineStationBlockEntity station) {
                if (!level.isClientSide) {
                    station.releaseOutput();
                }
                net.minecraft.world.Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, station.tool());
            }
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
