package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * How many pieces of a product a line has in stock: in the boxes its goods end up in, whatever they are, as long as
 * they hand out an item handler; and, where Refined Storage is there, in the network that takes them from those
 * boxes. Every box and every network is counted once.
 */
final class LineStock {

    /** One number for each sample; not known when a part of the way is not loaded, leads nowhere, or a network is cut off. */
    record Count(int[] pieces, boolean known) {
    }

    private LineStock() {
    }

    static Count count(Level level, List<BlockPos> path, List<ItemStack> samples) {
        int[] pieces = new int[samples.size()];
        LineSurvey survey = LineSurvey.stores(level, path);
        boolean known = !survey.unseen && !survey.stores.isEmpty();
        boolean rs = ModList.get().isLoaded("refinedstorage");
        Set<BlockPos> boxes = new HashSet<>();
        Set<Object> networks = new HashSet<>();
        for (BlockPos at : survey.stores) {
            BlockPos box = whole(level, at);
            if (!boxes.add(box)) {
                continue; // the other half of a chest that is counted already
            }
            if (rs) {
                int found = RsStock.add(level, at, box, samples, pieces, networks);
                if ((found & RsStock.CUT) != 0) {
                    known = false;
                }
                if ((found & RsStock.HOLDS_THE_BOX) != 0) {
                    continue; // the network shows what is in this box as its own
                }
            }
            IItemHandler items = handler(level.getBlockEntity(at));
            if (items == null) {
                known = false;
                continue;
            }
            for (int slot = 0; slot < items.getSlots(); slot++) {
                ItemStack stack = items.getStackInSlot(slot);
                if (stack.isEmpty()) {
                    continue;
                }
                for (int i = 0; i < pieces.length; i++) {
                    if (ItemStack.isSameItemSameTags(stack, samples.get(i))) {
                        pieces[i] = (int) Math.min((long) pieces[i] + stack.getCount(), LineDemand.MOST);
                    }
                }
            }
        }
        return new Count(pieces, known);
    }

    private static IItemHandler handler(BlockEntity be) {
        if (be == null) {
            return null;
        }
        IItemHandler items = be.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null);
        return items != null ? items : be.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElse(null);
    }

    /** One place for both halves of a large chest: either half hands out the whole of it. */
    static BlockPos whole(Level level, BlockPos at) {
        BlockState state = level.getBlockState(at);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos other = at.relative(ChestBlock.getConnectedDirection(state));
            if (level.getBlockState(other).getBlock() == state.getBlock()) {
                return other.asLong() < at.asLong() ? other : at;
            }
        }
        return at;
    }
}
