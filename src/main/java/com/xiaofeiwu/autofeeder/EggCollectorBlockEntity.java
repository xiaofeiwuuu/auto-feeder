package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * The hen house. A hen about to lay is called to the nest at its front: she walks over, sits on it for a moment, and
 * the egg goes straight into the box. One hen at a time; one that cannot get there in time lays where she stands, and
 * eggs on the ground in range are picked up as before (other mods' birds, hens that were too far).
 */
public class EggCollectorBlockEntity extends MachineBlockEntity {

    /** A hen is called when she has this long left, in ticks. */
    private static final int CALL = 400;
    /** How long she is given to reach the nest, and how long she sits. */
    private static final int WALK = 300, SIT = 60;
    /** She is taken the last step: the nest has a rim and posts a hen's own legs make hard work of. */
    private static final double REACH = 1.35;

    public static final int NESTS = 2;
    private final UUID[] hen = new UUID[NESTS];
    /** Per nest: 0 nobody, 1 a hen is on her way, 2 she is sitting. Synced, with the seconds to the next egg. */
    private final int[] nest = new int[NESTS];
    private int nextEgg = -1;
    private final long[] since = new long[NESTS];
    private final Vec3[] from = new Vec3[NESTS];

    public EggCollectorBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.EGG_COLLECTOR_BE.get(), pos, state, 0, BIG_OUT_SLOTS);
    }

    @Override
    public boolean isInputValid(ItemStack stack) {
        return false;
    }

    /** A chicken egg, or whatever another mod's birds lay and tagged as an egg. */
    static boolean isEgg(ItemStack stack) {
        return stack.is(Items.EGG) || stack.is(Tags.Items.EGGS);
    }

    /** The furthest along of the nests: 2 when a hen sits on either. */
    public int nest() {
        return Math.max(nest[0], nest[1]);
    }

    public int nest(int which) {
        return nest[which];
    }

    @Override
    protected int intervalTicks() {
        return 40;
    }

    private Direction facing() {
        BlockState state = getBlockState();
        return state.hasProperty(TwoPartBlock.FACING) ? state.getValue(TwoPartBlock.FACING) : Direction.NORTH;
    }

    /** Where a hen sits: the middle of a front cell, down in the straw. The second nest is the one to the right. */
    private Vec3 seat(int which) {
        BlockPos cell = worldPosition.relative(facing());
        if (which == 1) {
            cell = cell.relative(facing().getClockWise());
        }
        return new Vec3(cell.getX() + 0.5, cell.getY() - 0.09, cell.getZ() + 0.55); // her legs in the straw
    }

    private static boolean lays(Chicken chicken) {
        return chicken.isAlive() && !chicken.isBaby() && !chicken.isChickenJockey() && !chicken.isPassenger() && !chicken.isLeashed();
    }

    @Override
    public void serverTick(Level level, BlockPos pos) {
        super.serverTick(level, pos);
        for (int i = 0; i < NESTS; i++) {
            if (hen[i] != null) {
                tend((ServerLevel) level, i);
            }
        }
    }

    private void tend(ServerLevel level, int i) {
        if (!(level.getEntity(hen[i]) instanceof Chicken chicken) || !lays(chicken)) {
            release(i, null);
            return;
        }
        long t = level.getGameTime() - since[i];
        Vec3 seat = seat(i);
        chicken.eggTime = Math.max(chicken.eggTime, 100); // it is laid on the nest, or not until she is let go
        if (nest[i] == 1) {
            double dx = seat.x - chicken.getX(), dz = seat.z - chicken.getZ();
            if (dx * dx + dz * dz <= REACH * REACH && Math.abs(chicken.getY() - seat.y) < 1.5) {
                nest[i] = 2;
                since[i] = level.getGameTime();
                from[i] = chicken.position();
                syncToClients();
            } else if (t > WALK) {
                chicken.eggTime = 20; // could not get here: she lays where she is
                release(i, null);
            } else if (t % 20 == 0) {
                chicken.getNavigation().moveTo(seat.x, seat.y + 0.2, seat.z, 1.15);
            }
            return;
        }
        // on the nest: the first half second she hops in, then she sits still facing out
        float in = Math.min(1, t / 10F);
        Vec3 at = from[i].lerp(seat, in);
        double hop = Math.sin(in * Math.PI) * 0.3;
        chicken.getNavigation().stop();
        chicken.setDeltaMovement(Vec3.ZERO);
        chicken.fallDistance = 0;
        float yaw = facing().toYRot(); // looking out of the porch
        chicken.moveTo(at.x, at.y + hop, at.z, yaw, 0);
        chicken.setYHeadRot(yaw);
        chicken.yBodyRot = yaw;
        if (t >= SIT) {
            ItemStack egg = new ItemStack(Items.EGG);
            chicken.playSound(SoundEvents.CHICKEN_EGG, 1, (level.random.nextFloat() - level.random.nextFloat()) * 0.2F + 1);
            chicken.gameEvent(GameEvent.ENTITY_PLACE);
            outputOrDrop(level, egg);
            chicken.eggTime = level.random.nextInt(6000) + 6000;
            release(i, chicken);
        }
    }

    /** Lets the hen go; one that was sitting is stood on the straw first. */
    private void release(int i, Chicken chicken) {
        if (chicken != null && nest[i] == 2) {
            Vec3 seat = seat(i);
            chicken.moveTo(seat.x, worldPosition.getY() + 0.25, seat.z, chicken.getYRot(), 0);
        }
        hen[i] = null;
        nest[i] = 0;
        from[i] = null;
        syncToClients();
    }

    @Override
    protected void work(Level level) {
        AABB box = new AABB(worldPosition).inflate(FeederConfig.MACHINE_RANGE.get());
        List<Chicken> hens = level.getEntitiesOfClass(Chicken.class, box, EggCollectorBlockEntity::lays);
        setStatus(hens.size(), hens.size());
        complete(level);
        hens.removeIf(chicken -> chicken.getUUID().equals(hen[0]) || chicken.getUUID().equals(hen[1]));
        hens.sort(java.util.Comparator.comparingInt(chicken -> chicken.eggTime));
        int next = hens.isEmpty() ? -1 : Math.max(0, hens.get(0).eggTime / 20 / 5 * 5); // in steps of five seconds: not a packet a tick
        if (next != nextEgg) {
            nextEgg = next;
            syncToClients();
        }
        for (int i = 0; i < NESTS && !hens.isEmpty(); i++) {
            Chicken soonest = hens.get(0);
            if (hen[i] != null || soonest.eggTime > CALL || !canOutput(new ItemStack(Items.EGG))) {
                continue;
            }
            hens.remove(0);
            hen[i] = soonest.getUUID();
            nest[i] = 1;
            since[i] = level.getGameTime();
            Vec3 seat = seat(i);
            soonest.getNavigation().moveTo(seat.x, seat.y + 0.2, seat.z, 1.15);
            syncToClients();
        }
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, box, i -> i.isAlive() && isEgg(i.getItem()))) {
            ItemStack stack = e.getItem();
            if (!canOutput(stack.copyWithCount(1))) {
                return;
            }
            ItemStack left = stack.copy();
            for (int i = 0; i < output().getSlots() && !left.isEmpty(); i++) {
                left = output().insertItem(i, left, false);
            }
            playAt(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, SoundEvents.ITEM_PICKUP, 0.4F);
            if (left.isEmpty()) {
                e.discard();
            } else {
                e.setItem(left);
            }
        }
    }

    /** A hen house placed before it was two blocks wide gets its right half, as soon as there is room for it. */
    private void complete(Level level) {
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof EggCollectorBlock)) {
            return;
        }
        Direction d = facing();
        for (BlockPos p : new BlockPos[]{worldPosition, worldPosition.relative(d), worldPosition.relative(d.getClockWise()), worldPosition.relative(d).relative(d.getClockWise())}) {
            BlockState above = level.getBlockState(p.above()); // it was two high once: that half is gone
            if (above.is(state.getBlock()) && above.getValue(TallMachineBlock.LAYER) == TallMachineBlock.Layer.UPPER) {
                level.setBlock(p.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
            }
        }
        WideMachineBlock.complete(level, worldPosition, state);
    }

    @Override
    protected void describeInput(List<Component> out) {
        out.add(Component.translatable("info.autofeeder.hens", seen()).withStyle(ChatFormatting.GRAY));
        int sitting = (nest[0] == 2 ? 1 : 0) + (nest[1] == 2 ? 1 : 0), coming = (nest[0] == 1 ? 1 : 0) + (nest[1] == 1 ? 1 : 0);
        if (sitting > 0) {
            out.add(Component.translatable("info.autofeeder.nest.sitting", sitting).withStyle(ChatFormatting.GREEN));
        }
        if (coming > 0) {
            out.add(Component.translatable("info.autofeeder.nest.coming", coming).withStyle(ChatFormatting.YELLOW));
        }
        out.add(nextEgg < 0 ? Component.translatable(sitting + coming > 0 ? "info.autofeeder.nest.no_more" : "info.autofeeder.nest.no_hens").withStyle(ChatFormatting.GRAY)
                : Component.translatable("info.autofeeder.nest.next", nextEgg >= 60 ? Component.translatable("info.autofeeder.nest.minutes", nextEgg / 60, nextEgg % 60)
                        : Component.translatable("info.autofeeder.nest.seconds", nextEgg)).withStyle(ChatFormatting.GRAY));
    }

    /** The eggs are drawn in the nests, in the cells in front of this one. */
    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(2);
    }

    @Override
    public Component around() {
        return Component.translatable("gui.autofeeder.around_eggs", seen());
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putIntArray("Nests", nest);
        tag.putInt("NextEgg", nextEgg);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        // the hens themselves are not kept: after a restart nobody is on the way, and they lay as hens do
        int[] saved = tag.getIntArray("Nests");
        boolean client = level != null && level.isClientSide;
        for (int i = 0; i < NESTS; i++) {
            nest[i] = client && i < saved.length ? saved[i] : 0;
        }
        nextEgg = tag.contains("NextEgg") ? tag.getInt("NextEgg") : -1;
    }
}
