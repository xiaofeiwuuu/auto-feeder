package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A machine animals come to: one at a time is called, walks onto the stand, is held there while the machine works on
 * it, and let go. An animal that has no way to the stand is left alone; nothing is done to animals where they stand.
 */
public abstract class StandBlockEntity extends MachineBlockEntity {

    /** How long an animal is given to get here, how long the machine works on it, and how long one that could not come is not asked again. */
    private static final int WALK = 300, AVOID = 600;
    public static final int WORK = 60;
    /** From here it is taken the last step onto the stand. */
    private static final double REACH = 1.3;

    private UUID guest;
    /** 0 nobody, 1 an animal is on its way, 2 it is on the stand. Synced. */
    private int stage;
    private long since;
    private Vec3 from;
    private final Map<UUID, Long> avoid = new HashMap<>();
    /** Client: when the stage last changed, to draw the machine moving. */
    private long stageAt;

    protected StandBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, int inSlots, int outSlots) {
        super(type, pos, state, inSlots, outSlots);
    }

    public int stage() {
        return stage;
    }

    /** Client: ticks since the animal stepped onto the stand (or since whatever stage this is began). */
    public float stageTime(float partialTick) {
        return level == null ? 0 : level.getGameTime() - stageAt + partialTick;
    }

    @Override
    protected int intervalTicks() {
        return 40;
    }

    public Direction facing() {
        BlockState state = getBlockState();
        return state.hasProperty(TwoPartBlock.FACING) ? state.getValue(TwoPartBlock.FACING) : Direction.NORTH;
    }

    /** The middle of the stand: between this cell and the one behind it, on the deck. */
    public Vec3 stand() {
        Direction d = facing();
        return new Vec3(worldPosition.getX() + 0.5 + d.getStepX() * 0.5, worldPosition.getY() + 0.125, worldPosition.getZ() + 0.5 + d.getStepZ() * 0.5);
    }

    /** Whether the machine would work on this animal now. */
    protected abstract boolean wants(Animal animal);

    /** Whether the machine could work at all: a tool, a container, room for what comes of it. */
    protected abstract boolean canServe();

    /** The animal has stood its time: do it. */
    protected abstract void serve(ServerLevel level, Animal animal);

    /** Every animal of the machine's kind, for the display. */
    protected abstract boolean isKind(Animal animal);

    /** While it is being worked on, a few times a second. */
    protected void working(ServerLevel level, Animal animal, long t) {
    }

    private static boolean free(Animal animal) {
        return animal.isAlive() && !animal.isPassenger() && !animal.isVehicle() && !animal.isLeashed() && !animal.isNoAi();
    }

    @Override
    public void serverTick(Level level, BlockPos pos) {
        super.serverTick(level, pos);
        if (guest != null) {
            tend((ServerLevel) level);
        }
    }

    private void tend(ServerLevel level) {
        if (!(level.getEntity(guest) instanceof Animal animal) || !free(animal)) {
            release(null);
            return;
        }
        long t = level.getGameTime() - since;
        Vec3 stand = stand();
        if (stage == 1) {
            double dx = stand.x - animal.getX(), dz = stand.z - animal.getZ(), d2 = dx * dx + dz * dz;
            boolean level0 = Math.abs(animal.getY() - stand.y) < 1.2;
            if (!wants(animal) || !canServe()) {
                animal.getNavigation().stop();
                release(null);
            } else if (level0 && (d2 <= REACH * REACH || d2 <= 1.75 * 1.75 && animal.getNavigation().isDone() && t > 20)) {
                stage = 2;
                since = level.getGameTime();
                from = animal.position();
                syncToClients();
            } else if (t > WALK) {
                avoid.put(guest, level.getGameTime() + AVOID / 3); // held up on the way: another one first
                release(null);
            } else if (t % 20 == 0) {
                animal.getNavigation().moveTo(stand.x, stand.y, stand.z, 1.2);
            }
            return;
        }
        float in = Math.min(1, t / 10F);
        Vec3 at = from.lerp(stand, in);
        float yaw = facing().getOpposite().toYRot(); // looking out of the front
        animal.getNavigation().stop();
        animal.setDeltaMovement(Vec3.ZERO);
        animal.fallDistance = 0;
        animal.moveTo(at.x, at.y, at.z, yaw, 0);
        animal.setYHeadRot(yaw);
        animal.yBodyRot = yaw;
        if (t >= 10 && t % 5 == 0) {
            working(level, animal, t - 10);
        }
        if (t >= WORK + 10) {
            if (wants(animal) && canServe()) {
                serve(level, animal);
            }
            release(animal);
        }
    }

    private void release(Animal animal) {
        if (animal != null && stage == 2) {
            // off the front of the stand, so that the next one finds it empty
            Direction d = facing().getOpposite();
            Vec3 stand = stand();
            animal.getNavigation().moveTo(stand.x + d.getStepX() * 3, stand.y, stand.z + d.getStepZ() * 3, 1.0);
        }
        guest = null;
        stage = 0;
        from = null;
        syncToClients();
    }

    @Override
    protected void work(Level level) {
        BlockState state = getBlockState();
        if (state.getBlock() instanceof WideMachineBlock) {
            WideMachineBlock.complete(level, worldPosition, state); // one from before it was two wide
        }
        AABB box = new AABB(worldPosition).inflate(FeederConfig.MACHINE_RANGE.get());
        List<Animal> kind = level.getEntitiesOfClass(Animal.class, box, a -> a.isAlive() && isKind(a));
        List<Animal> ready = kind.stream().filter(this::wants).toList();
        setStatus(kind.size(), ready.size());
        long now = level.getGameTime();
        avoid.values().removeIf(until -> until <= now);
        if (guest != null || ready.isEmpty() || !canServe()) {
            return;
        }
        Vec3 stand = stand();
        int tried = 0;
        for (Animal animal : ready.stream().sorted(java.util.Comparator.comparingDouble(a -> a.distanceToSqr(stand))).toList()) {
            if (!free(animal) || avoid.containsKey(animal.getUUID()) || animal.isInLove()) {
                continue;
            }
            if (!animal.onGround() && !animal.isInWater()) {
                continue; // in the air it finds no way at all, which is not being fenced off: ask it again when it has landed
            }
            if (tried++ >= 3) {
                break; // looking for a way is not cheap: the rest next time
            }
            Path path = animal.getNavigation().createPath(stand.x, stand.y, stand.z, 1);
            if (path == null || !path.canReach()) {
                avoid.put(animal.getUUID(), now + AVOID); // fenced off: not this one
                continue;
            }
            animal.getNavigation().moveTo(path, 1.2);
            guest = animal.getUUID();
            stage = 1;
            since = now;
            syncToClients();
            return;
        }
    }

    /** A line for the display about who is on the stand, if anybody. */
    protected final void describeStand(List<Component> out, String key) {
        if (stage == 2) {
            out.add(Component.translatable("info.autofeeder.stand." + key).withStyle(ChatFormatting.GREEN));
        } else if (stage == 1) {
            out.add(Component.translatable("info.autofeeder.stand.coming").withStyle(ChatFormatting.YELLOW));
        }
    }

    /** The machine is drawn working over the stand, in the cells beside this one. */
    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(2.5);
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("Stage", stage);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        // the animal itself is not kept: after a restart nobody is on the way
        int was = stage;
        stage = level != null && level.isClientSide ? tag.getInt("Stage") : 0;
        if (stage != was && level != null) {
            stageAt = level.getGameTime();
        }
    }
}
