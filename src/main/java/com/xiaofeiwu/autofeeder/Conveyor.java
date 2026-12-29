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
    int MOVING = 0, FULL = 1, NO_TARGET = 2, NOT_LOADED = 3, HEAD_ON = 4;
    /** Standing still for this long is worth a yellow lamp, and for this long a red one: a pause between two piles is neither. */
    int WAIT_TICKS = 40, ALARM_TICKS = 200;

    /** Where it sends things: the cells of its outlets. */
    List<BlockPos> outlets();

    /** 0 fine, 1 waiting, 2 blocked for a good while. */
    int worry();

    /** What is wrong, for a console; null when nothing is. */
    @Nullable
    Component trouble();

    /** What came of handing something on: what is left of it, and why when all of it is. */
    record Result(ItemStack left, int why) {
    }

    /**
     * Hands {@code stack} to what is in front of {@code from} in direction {@code way}: another conveyor, anything
     * that takes items on the side facing us, or, off the end of a belt, a container under the cell in front.
     * What the target did not take comes back; the caller keeps exactly that.
     */
    static Result push(Level level, BlockPos from, Direction way, ItemStack stack, boolean offTheEnd) {
        BlockPos to = from.relative(way);
        if (!level.isLoaded(to)) {
            return new Result(stack, NOT_LOADED);
        }
        BlockEntity target = level.getBlockEntity(to);
        Direction side = way.getOpposite();
        if (target instanceof LineBeltBlockEntity belt && belt.facing() == side) {
            return new Result(stack, HEAD_ON);
        }
        IItemHandler into = target == null ? null : target.getCapability(ForgeCapabilities.ITEM_HANDLER, side).orElse(null);
        if (into == null && target == null && offTheEnd && level.getBlockState(to).getCollisionShape(level, to).isEmpty()) {
            BlockEntity under = level.getBlockEntity(to.below());
            into = under == null ? null : under.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElse(null);
        }
        if (into == null) {
            return new Result(stack, NO_TARGET);
        }
        ItemStack left = ItemHandlerHelper.insertItemStacked(into, stack.copy(), false);
        return new Result(left, left.isEmpty() ? MOVING : FULL);
    }

    static Component why(int why) {
        return Component.translatable("info.autofeeder.conveyor.why." + why);
    }

    static Component where(BlockPos pos) {
        return Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ());
    }
}
