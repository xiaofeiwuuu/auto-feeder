package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Sits in the bottom-left block of a roller shutter door and only carries the client's animation. */
public class RollerShutterBlockEntity extends BlockEntity {

    final DoorAnimation animation = new DoorAnimation();

    public RollerShutterBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.ROLLER_SHUTTER_BE.get(), pos, state);
    }

    @Override
    public AABB getRenderBoundingBox() {
        BlockState s = getBlockState();
        if (!s.is(ModRegistry.ROLLER_SHUTTER.get())) {
            return super.getRenderBoundingBox();
        }
        return new AABB(worldPosition).minmax(new AABB(RollerShutterBlock.cell(worldPosition, s.getValue(RollerShutterBlock.FACING), 2, 2))).inflate(1.0);
    }
}
