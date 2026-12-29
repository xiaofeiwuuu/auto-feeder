package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A thing on the floor that passes goods on: a receiving hopper, a belt, a sorter. Each owns what it holds until the
 * next one has taken it; nothing is ever in two of them, and nothing is thrown on the ground because the way is shut.
 */
public interface Conveyor {

    /** Why goods stand still. */
    int MOVING = 0, FULL = 1, NO_TARGET = 2, NOT_LOADED = 3, HEAD_ON = 4, REJECTED = 5, PROTECTED = 6, NOT_FOOD = 7, OBSTRUCTED = 8;
    /** Standing still for this long is worth a yellow lamp, and for this long a red one: a pause between two piles is neither. */
    int WAIT_TICKS = 40, ALARM_TICKS = 200;

    /** Where it sends things: the cells of its outlets. */
    List<BlockPos> outlets();

    LineTransfer transfer();

    /** 0 fine, 1 waiting, 2 blocked for a good while. */
    int worry();

    /** What is wrong, for a console; null when nothing is. */
    @Nullable
    Component trouble();

    /** What came of handing something on: what is left of it, and why when all of it is. */
    record Result(ItemStack left, int why) {
    }

    /** Shared, read-only lookup for the actual transfer and the console's downstream traversal. */
    static BlockPos target(Level level, BlockPos from, Direction way, boolean offTheEnd) {
        BlockPos to = from.relative(way);
        if (level.getBlockEntity(from) instanceof LineBeltBlockEntity belt && belt.rising()) return to.above();
        if (offTheEnd && level.isLoaded(to) && level.getBlockEntity(to) == null
                && level.getBlockState(to).getCollisionShape(level, to).isEmpty()
                && level.getBlockEntity(to.below()) != null) return to.below();
        return to;
    }

    /**
     * Hands {@code stack} to what is in front of {@code from} in direction {@code way}: another conveyor, anything
     * that takes items on the side facing us, or, off the end of a belt, a container under the cell in front.
     * What the target did not take comes back; the caller keeps exactly that.
     */
    static Result push(Level level, BlockPos from, Direction way, ItemStack stack, boolean offTheEnd) {
        return send(level, from, way, stack, offTheEnd, false);
    }

    static Result send(Level level, BlockPos from, Direction way, ItemStack stack, boolean offTheEnd, boolean simulate) {
        BlockPos to = target(level, from, way, offTheEnd);
        if (!level.isLoaded(to)) {
            return new Result(stack, NOT_LOADED);
        }
        if (to.getY() > from.getY() && !level.getBlockState(from.above()).getCollisionShape(level, from.above()).isEmpty()) {
            return new Result(stack, OBSTRUCTED);
        }
        BlockEntity target = level.getBlockEntity(to);
        Direction side = to.getY() < from.getY() ? Direction.UP : way.getOpposite();
        if (target instanceof TrashCanBlockEntity can && !can.permits(stack)) return new Result(stack, PROTECTED);
        if (target instanceof LineFridgeBlockEntity && !LineFridgeBlockEntity.keeps(stack)) return new Result(stack, NOT_FOOD);
        if (target instanceof LineBeltBlockEntity belt && belt.facing() == side) {
            return new Result(stack, HEAD_ON);
        }
        IItemHandler into = target == null ? null : target.getCapability(ForgeCapabilities.ITEM_HANDLER, side).orElse(null);
        if (into == null) {
            return new Result(stack, NO_TARGET);
        }
        ItemStack left = ItemHandlerHelper.insertItemStacked(into, stack.copy(), simulate);
        if (left.getCount() < stack.getCount()) {
            if (!simulate) LineTransfer.received(level, from, way, target, stack);
            return new Result(left, left.isEmpty() ? MOVING : FULL);
        }
        // Do not describe an incompatible item as a full container.
        for (int slot = 0; slot < into.getSlots(); slot++) {
            if (into.isItemValid(slot, stack)) return new Result(left, FULL);
        }
        return new Result(left, REJECTED);
    }

    static Component why(int why) {
        return Component.translatable("info.autofeeder.conveyor.why." + why);
    }

    static Component where(BlockPos pos) {
        return Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ());
    }
}
