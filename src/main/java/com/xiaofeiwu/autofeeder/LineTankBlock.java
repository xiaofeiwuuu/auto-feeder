package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * A tank for what a line gives that is not a thing: the blood of the bleeding step, first of all. Tanks on top of one
 * another are one tall tank. A bucket in the hand fills from it or empties into it; pipes of other mods can too.
 */
public class LineTankBlock extends BaseEntityBlock {

    static final BooleanProperty TOP = BooleanProperty.create("top");
    static final BooleanProperty BOTTOM = BooleanProperty.create("bottom");

    public LineTankBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(TOP, true).setValue(BOTTOM, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TOP, BOTTOM);
    }

    static BlockState connected(BlockState state, LevelAccessor level, BlockPos pos) {
        return state.setValue(TOP, !level.getBlockState(pos.above()).is(state.getBlock()))
                .setValue(BOTTOM, !level.getBlockState(pos.below()).is(state.getBlock()));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return connected(defaultBlockState(), ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos neighbor) {
        return side.getAxis().isVertical() ? connected(state, level, pos) : state;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LineTankBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, ModRegistry.LINE_TANK_BE.get(), (l, p, s, be) -> be.serverTick());
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof LineTankBlockEntity tank ? tank.comparator() : 0;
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
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof LineTankBlockEntity tank)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        IFluidHandler all = tank.column();
        ItemStack held = player.getItemInHand(hand);
        FluidStack inside = all.getFluidInTank(0);
        if (held.is(Items.BUCKET)) { // a bucketful out
            FluidStack out = all.drain(FluidType.BUCKET_VOLUME, IFluidHandler.FluidAction.SIMULATE);
            ItemStack full = out.getAmount() < FluidType.BUCKET_VOLUME ? ItemStack.EMPTY : new ItemStack(out.getFluid().getBucket());
            if (full.isEmpty()) {
                player.displayClientMessage(Component.translatable("message.autofeeder.tank.not_a_bucketful"), true);
                return InteractionResult.CONSUME;
            }
            all.drain(FluidType.BUCKET_VOLUME, IFluidHandler.FluidAction.EXECUTE);
            if (!player.isCreative()) {
                held.shrink(1);
            }
            ItemHandlerHelper.giveItemToPlayer(player, full);
            level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1, 1);
        } else if (held.getItem() instanceof BucketItem bucket && bucket.getFluid() != Fluids.EMPTY) { // a bucketful in
            FluidStack in = new FluidStack(bucket.getFluid(), FluidType.BUCKET_VOLUME);
            if (all.fill(in, IFluidHandler.FluidAction.SIMULATE) < FluidType.BUCKET_VOLUME) {
                player.displayClientMessage(Component.translatable(inside.isEmpty() || inside.isFluidEqual(in) ? "message.autofeeder.tank.full" : "message.autofeeder.tank.other_fluid", inside.getDisplayName()), true);
                return InteractionResult.CONSUME;
            }
            all.fill(in, IFluidHandler.FluidAction.EXECUTE);
            if (!player.isCreative()) {
                player.setItemInHand(hand, new ItemStack(Items.BUCKET));
            }
            level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1, 1);
        } else if (held.isEmpty() && player.isShiftKeyDown()) { // down the drain with it
            int gone = all.drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE).getAmount();
            player.displayClientMessage(Component.translatable(gone > 0 ? "message.autofeeder.tank.emptied" : "message.autofeeder.tank.empty", gone / FluidType.BUCKET_VOLUME), true);
            if (gone > 0) {
                level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1, 0.7F);
            }
        } else {
            player.displayClientMessage(tank.summary(), true);
        }
        return InteractionResult.CONSUME;
    }
}
