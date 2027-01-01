package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * A rabbit or a chick is narrower than the gap beside a glass pane, iron bars, a fence or a wall, so it can stand
 * wholly inside the block such a barrier is in. Path finding then starts from that block and takes every block
 * next to it for reachable, the one behind the barrier too: the animal hops at the glass for good, is "fenced off"
 * for a trough and cannot be led by a monitor. Here it is put back on the ground on its own side of the barrier,
 * a fraction of a block away, and its way is forgotten; the next one starts where ways can be found. Looked at
 * every tick, for the few animals that are narrow enough: put back less often, they spend a quarter of their time
 * in there, hopping back in as soon as they are out.
 */
@Mod.EventBusSubscriber(modid = AutoFeederMod.MODID)
public final class SmallAnimalFix {

    /** Narrower than the gap beside a pane (7 sixteenths): wider animals do not fit in there. */
    private static final float NARROW = 0.44F;

    private SmallAnimalFix() {
    }

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Animal animal) || animal.level().isClientSide
                || animal.getBbWidth() >= NARROW || animal.isPassenger() || animal.isLeashed() || !FeederConfig.FREE_SMALL_ANIMALS.get()) {
            return;
        }
        free(animal);
    }

    static boolean isBarrier(BlockState state) {
        return state.getBlock() instanceof CrossCollisionBlock || state.getBlock() instanceof WallBlock;
    }

    /** Moves an animal that stands in the block of a barrier out of it, to the side it is on; true when it was moved. */
    static boolean free(Animal animal) {
        Level level = animal.level();
        BlockPos in = animal.blockPosition();
        if (!isBarrier(level.getBlockState(in))) {
            return false;
        }
        double half = animal.getBbWidth() / 2 + 0.03;
        Vec3 best = null;
        double least = Double.MAX_VALUE;
        // straight out first; in the corner of a pen both blocks beside it are barriers too, and the way out is slantwise
        for (int[] step : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
            if (best != null && step[0] != 0 && step[1] != 0) {
                break;
            }
            if (isBarrier(level.getBlockState(in.offset(step[0], 0, step[1])))) {
                continue;
            }
            // just over the edge of the block
            double x = step[0] > 0 ? in.getX() + 1 + half : step[0] < 0 ? in.getX() - half : animal.getX();
            double z = step[1] > 0 ? in.getZ() + 1 + half : step[1] < 0 ? in.getZ() - half : animal.getZ();
            Vec3 move = new Vec3(x - animal.getX(), 0, z - animal.getZ());
            // nothing in the way from here to there: that is what tells its own side of the barrier from the other.
            // Where it ends is looked at, and the ground it crosses: the box around both would take in the barrier.
            AABB box = animal.getBoundingBox();
            if (move.lengthSqr() < least && level.noCollision(animal, box.move(move)) && level.noCollision(animal, box.move(move.scale(0.5)))) {
                least = move.lengthSqr();
                best = new Vec3(x, animal.getY(), z);
            }
        }
        if (best == null) {
            return false;
        }
        animal.getNavigation().stop();
        animal.setPos(best.x, best.y, best.z);
        animal.setDeltaMovement(0, Math.min(0, animal.getDeltaMovement().y), 0);
        return true;
    }
}
