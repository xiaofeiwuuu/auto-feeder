package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Sits in the bottom-left block of a sliding door and only carries the client's animation: see {@link DoorAnimation}. */
public class SlidingDoorBlockEntity extends BlockEntity {

    final DoorAnimation animation = new DoorAnimation();

    public SlidingDoorBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.SLIDING_DOOR_BE.get(), pos, state);
    }

    /** The whole door, not just this block, or it would vanish whenever this one block is out of view. */
    @Override
    public AABB getRenderBoundingBox() {
        BlockState s = getBlockState();
        if (!(s.getBlock() instanceof SlidingDoorBlock door)) {
            return super.getRenderBoundingBox();
        }
        return new AABB(worldPosition).minmax(new AABB(SlidingDoorBlock.cell(worldPosition, s.getValue(SlidingDoorBlock.FACING), 3, door.height() - 1))).inflate(1.0);
    }
}
