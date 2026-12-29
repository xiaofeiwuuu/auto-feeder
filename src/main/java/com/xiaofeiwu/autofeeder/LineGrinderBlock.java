package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Butchercraft's meat grinder with a motor on the crank: scraps into ground meat and ground meat into sausages,
 * taken from the box above and put into the box below. Which heads are fitted decides what it does.
 */
public class LineGrinderBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 15, 15);

    public LineGrinderBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LineGrinderBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, ModRegistry.LINE_GRINDER_BE.get(), (l, p, s, be) -> be.serverTick());
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(level.getBlockEntity(pos) instanceof LineGrinderBlockEntity grinder)) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getItemInHand(hand);
        if (held.isEmpty()) {
            ItemStack taken = grinder.takeHead();
            if (taken.isEmpty()) {
                player.displayClientMessage(Component.translatable("message.autofeeder.grinder.no_heads"), true);
            } else {
                player.setItemInHand(hand, taken);
                player.displayClientMessage(Component.translatable("message.autofeeder.line.tool_taken", taken.getHoverName()), true);
            }
        } else if (grinder.isHead(held)) {
            if (grinder.addHead(held)) {
                player.displayClientMessage(Component.translatable("message.autofeeder.line.tool_set", held.getHoverName()), true);
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
            } else {
                player.displayClientMessage(Component.translatable("message.autofeeder.grinder.full"), true);
            }
        } else {
            int room = Math.min(grinder.room(held), held.getCount()); // meat or casings, by hand
            if (room > 0) {
                grinder.take(net.minecraftforge.items.ItemHandlerHelper.copyStackWithSize(held, room));
                if (!player.getAbilities().instabuild) {
                    held.shrink(room);
                }
            } else {
                player.displayClientMessage(Component.translatable("message.autofeeder.grinder.not_for_it"), true);
            }
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof LineGrinderBlockEntity grinder) {
            grinder.dropEverything();
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
