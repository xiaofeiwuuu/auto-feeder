package com.xiaofeiwu.autofeeder;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Shapes of the multi-block doors are written for a door facing north; this turns them for the other three. */
final class DoorShapes {

    private DoorShapes() {
    }

    static VoxelShape rotated(VoxelShape north, Direction facing) {
        if (facing == Direction.NORTH || north.isEmpty()) {
            return north;
        }
        VoxelShape[] out = {Shapes.empty()};
        int turns = switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            default -> 3;
        };
        north.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
            double ax0 = x0, az0 = z0, ax1 = x1, az1 = z1;
            for (int k = 0; k < turns; k++) { // a quarter turn clockwise seen from above: (x, z) -> (1 - z, x)
                double nx0 = 1 - az1, nx1 = 1 - az0, nz0 = ax0, nz1 = ax1;
                ax0 = nx0;
                ax1 = nx1;
                az0 = nz0;
                az1 = nz1;
            }
            out[0] = Shapes.or(out[0], Shapes.box(ax0, y0, az0, ax1, y1, az1));
        });
        return out[0];
    }
}
