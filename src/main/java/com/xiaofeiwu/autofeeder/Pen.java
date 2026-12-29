package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * The ground an animal can walk to from where it stands, inside a box: its pen. Fences, walls, shut gates and doors
 * end it, and so does a floor too far up to jump onto. A grabber counts the stock of a pen with this, so that the
 * animals next door, or upstairs, are not taken for the ones it is to leave alive.
 *
 * <p>It is a flood over standing places, not pathfinding: one step to a side at a time, up by what an animal jumps
 * (one block) and down by what it survives (three).
 */
public final class Pen {

    /** More standing places than this and the search stops: what it has found by then is what is counted. */
    static final int MAX_CELLS = 2048;
    private static final double JUMP = 1.1, DROP = 3.1;

    private final Set<BlockPos> ground = new HashSet<>();

    /** Anchor a grabber to the first floor in its own column, not to the nearest animal. */
    @Nullable
    static Pen under(Level level, BlockPos grabber, AABB reach, boolean tall) {
        for (int down = 1; down <= 6; down++) {
            BlockPos feet = grabber.below(down);
            if (!level.isLoaded(feet) || !passable(level, feet)) return null;
            if (stands(level, feet, tall)) return around(level, feet, reach, tall);
        }
        return null;
    }

    private Pen() {
    }

    /**
     * The pen around {@code from}, no further than {@code box}. Null when it cannot be known: the animal stands on
     * nothing, or the pen runs into ground that is not loaded.
     */
    @Nullable
    public static Pen around(Level level, BlockPos from, AABB box, boolean tall) {
        BlockPos start = null;
        for (int down = 0; down <= 3 && start == null; down++) {
            if (!level.isLoaded(from.below(down))) {
                return null;
            }
            if (stands(level, from.below(down), tall)) {
                start = from.below(down);
            }
        }
        if (start == null) {
            return null;
        }
        Pen pen = new Pen();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        pen.ground.add(start);
        todo.add(start);
        while (!todo.isEmpty() && pen.ground.size() < MAX_CELLS) {
            BlockPos at = todo.poll();
            double floor = floor(level, at);
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos side = at.relative(d);
                if (!box.contains(side.getX() + 0.5, side.getY() + 0.5, side.getZ() + 0.5)) {
                    continue;
                }
                if (!level.isLoaded(side)) {
                    return null;
                }
                for (int dy = 1; dy >= -3; dy--) {
                    BlockPos to = side.above(dy);
                    if (dy < 0 && !passable(level, to.above())) {
                        break; // something in the way of the fall
                    }
                    if (!stands(level, to, tall)) {
                        continue;
                    }
                    double rise = floor(level, to) - floor;
                    // up: head room over where it jumps from; down: the fall is through open air (checked above)
                    if (rise <= JUMP && rise >= -DROP && (dy <= 0 || passable(level, at.above(tall ? 2 : 1))) && pen.ground.add(to.immutable())) {
                        todo.add(to.immutable());
                    }
                    break; // the first place to stand from the top is the one it lands on
                }
            }
        }
        return pen;
    }

    /** Whether this animal stands in the pen: on its ground, or just over it (mid-jump, on a slab). */
    public boolean holds(Entity entity) {
        BlockPos at = entity.blockPosition();
        return ground.contains(at) || ground.contains(at.below()) || ground.contains(at.below(2));
    }

    public int size() {
        return ground.size();
    }

    private static double top(Level level, BlockPos pos) {
        VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
    }

    /** Nothing here to stop a body: air, grass, an open gate; or something low enough to stand on (a slab, a carpet). */
    private static boolean passable(Level level, BlockPos pos) {
        return top(level, pos) <= 0.5;
    }

    /** A place to stand: room for the body, and something under the feet (water counts: it swims). */
    private static boolean stands(Level level, BlockPos pos, boolean tall) {
        if (!passable(level, pos) || tall && !passable(level, pos.above())) {
            return false;
        }
        double under = top(level, pos.below());
        // Not the top of a fence or a wall (taller than its block): a chest beside one would be a way out over it.
        return top(level, pos) > 0 || under >= 0.5 && under <= 1 || !level.getFluidState(pos).isEmpty();
    }

    /** How high the feet are of what stands in this cell. */
    private static double floor(Level level, BlockPos pos) {
        double own = top(level, pos);
        if (own > 0) {
            return pos.getY() + own;
        }
        double below = top(level, pos.below());
        return below >= 0.5 ? pos.getY() - 1 + below : pos.getY();
    }
}
