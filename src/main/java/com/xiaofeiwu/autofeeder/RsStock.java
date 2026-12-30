package com.xiaofeiwu.autofeeder;

import com.refinedmods.refinedstorage.api.network.INetwork;
import com.refinedmods.refinedstorage.api.network.node.INetworkNode;
import com.refinedmods.refinedstorage.api.network.node.INetworkNodeProxy;
import com.refinedmods.refinedstorage.apiimpl.network.node.ExternalStorageNetworkNode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Set;

/** The Refined Storage side of {@link LineStock}. Only touched when that mod is there. */
final class RsStock {

    /** The network shows this box's goods as its own (an external storage looks into it): the box is not counted again. */
    static final int HOLDS_THE_BOX = 1;
    /** Something of the network stands at the box and has no network: what is in there cannot be said. */
    static final int CUT = 2;

    private RsStock() {
    }

    /** For the tests: puts goods into the network of the device at this place; -1 when it has no network. */
    static int insert(Level level, BlockPos device, ItemStack stack, int pieces) {
        if (!(level.getBlockEntity(device) instanceof INetworkNodeProxy<?> proxy) || proxy.getNode() == null || proxy.getNode().getNetwork() == null) {
            return -1;
        }
        return pieces - proxy.getNode().getNetwork().insertItem(stack, pieces, com.refinedmods.refinedstorage.api.util.Action.PERFORM).getCount();
    }

    static int add(Level level, BlockPos at, BlockPos whole, List<ItemStack> samples, int[] pieces, Set<Object> networks) {
        int found = 0;
        for (BlockPos box : at.equals(whole) ? List.of(at) : List.of(at, whole)) {
            for (Direction side : Direction.values()) {
                BlockPos beside = box.relative(side);
                if (!level.isLoaded(beside) || !(level.getBlockEntity(beside) instanceof INetworkNodeProxy<?> proxy)) {
                    continue;
                }
                INetworkNode node = proxy.getNode();
                INetwork network = node == null ? null : node.getNetwork();
                if (network == null) {
                    found |= CUT;
                    continue;
                }
                if (node instanceof ExternalStorageNetworkNode outside && box.equals(node.getPos().relative(outside.getDirection()))) {
                    found |= HOLDS_THE_BOX;
                }
                if (networks.add(network)) {
                    for (int i = 0; i < pieces.length; i++) {
                        ItemStack there = network.getItemStorageCache().getList().get(samples.get(i));
                        if (there != null) {
                            pieces[i] = (int) Math.min((long) pieces[i] + there.getCount(), LineDemand.MOST);
                        }
                    }
                }
            }
        }
        return found;
    }
}
