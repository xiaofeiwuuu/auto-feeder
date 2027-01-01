package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * The incubator, two blocks each way and one high, like the hen house: eggs go in, and every one of them hatches.
 * Its open front, where the chicks walk out, is the side the player stood on when putting it down. Its block
 * entity is in the cell that was clicked, the left one of the two at the front.
 */
public class IncubatorBlock extends WideMachineBlock {

    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 16, 16);

    public IncubatorBlock(Properties properties) {
        super(properties, null, null, false);
    }

    /** The side the chicks come out of. */
    static Direction front(BlockState state) {
        return state.getValue(FACING).getOpposite();
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(LAYER) == Layer.UPPER ? Shapes.empty() : SHAPE;
    }

    @Override
    public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos, PathComputationType type) {
        return false;
    }

    @Override
    protected BlockEntity createFootEntity(BlockPos pos, BlockState state) {
        return new IncubatorBlockEntity(pos, state);
    }

    @Nullable
    @Override
    protected <T extends BlockEntity> BlockEntityTicker<T> footTicker(BlockEntityType<T> given) {
        return given != ModRegistry.INCUBATOR_BE.get() ? null : (lvl, pos, st, be) -> ((IncubatorBlockEntity) be).serverTick();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide) {
            others(pos, state, (p, s) -> level.setBlock(p, s, Block.UPDATE_ALL));
        }
    }

    /**
     * All four cells or none: unlike the hen house, which was once narrower and is completed by its block entity,
     * this one has nothing that would put a lost half back.
     */
    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        BlockState kept = super.updateShape(state, dir, neighbor, level, pos, neighborPos);
        if (kept.isAir() || state.getValue(LAYER) == Layer.UPPER) {
            return kept;
        }
        BlockPos home = home(state, pos);
        BlockState homeState = state.setValue(PART, Part.FOOT).setValue(LAYER, Layer.LOWER).setValue(SIDE, false);
        BlockState[] wanted = {null};
        others(home, homeState, (p, s) -> {
            if (p.equals(neighborPos)) {
                wanted[0] = s;
            }
        });
        return wanted[0] != null && neighbor != wanted[0] ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : kept;
    }

    /** Eggs in the hand go in. Sneaking with an empty hand takes back every egg that has not hatched. */
    @Override
    protected InteractionResult useFoot(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand) {
        if (!(level.getBlockEntity(pos) instanceof IncubatorBlockEntity incubator)) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getItemInHand(hand);
        if (!held.isEmpty() && !held.is(Items.EGG)) {
            return InteractionResult.PASS;
        }
        if (!held.isEmpty()) {
            ItemStack left = incubator.waiting().insertItem(0, held.copy(), false);
            if (left.getCount() == held.getCount()) {
                player.displayClientMessage(Component.translatable("message.autofeeder.incubator.full", IncubatorBlockEntity.WAITING), true);
            } else if (!player.isCreative()) {
                player.setItemInHand(hand, left);
            }
        } else if (player.isShiftKeyDown()) {
            java.util.List<ItemStack> back = incubator.takeEggs();
            if (back.isEmpty()) {
                player.displayClientMessage(Component.translatable("message.autofeeder.incubator.none"), true);
            }
            for (ItemStack eggs : back) {
                ItemHandlerHelper.giveItemToPlayer(player, eggs);
            }
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof IncubatorBlockEntity incubator) {
            for (ItemStack eggs : incubator.takeEggs()) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), eggs);
            }
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
