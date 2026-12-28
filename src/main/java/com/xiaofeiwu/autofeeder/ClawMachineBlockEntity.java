package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The claw machine's brain, in its bottom-front-left block.
 *
 * The claw moves over the play area on rails in the ceiling, drops, closes, rises, carries what it caught to the corner
 * above the prize flap and lets go; the animal then appears outside, in front of the flap. In entertainment mode a
 * player steers it from the window and it can miss. In factory mode it does all of that by itself, never misses, and
 * keeps a few of each species inside to breed. Food put in is fed to the animals inside, so they can be raised in it.
 *
 * Everything that matters runs on the server and the claw's pose is sent to the clients that can see it, which smooth it
 * out when they draw it (see ClawMachineRenderer). Positions are in the machine's own frame, see {@link ClawGeometry}.
 */
public class ClawMachineBlockEntity extends BlockEntity implements MenuProvider {

    public enum Mode {FACTORY, ENTERTAINMENT}

    public enum Phase {IDLE, AUTO_MOVE, DROP, CLOSE, RISE, CARRY, RELEASE}

    // Buttons of the window, see ClawMenu.
    public static final int BTN_UP = 0, BTN_DOWN = 1, BTN_LEFT = 2, BTN_RIGHT = 3, BTN_GRAB = 4, BTN_MODE = 5, BTN_RELEASE = 6;

    private static final double H_SPEED = 0.10, V_SPEED = 0.09, GRIP_STEP = 0.1, STEER_STEP = 0.5;
    // How far down the head goes. A float on purpose: cy is a float, and (float) 2.6 is below the double 2.6, so comparing
    // a float cy to a double limit could never be true and the claw would stay at the bottom for ever.
    private static final float MAX_DROP = (float) (ClawGeometry.CEILING - 0.4);
    private static final double GRAB_RADIUS = 0.75;
    /** An animal wider or taller than this does not fit in the play area. */
    private static final double MAX_WIDTH = 1.6, MAX_HEIGHT = 2.8;
    private static final double FLOOR_TOP = 3.0 / 16.0;
    // Where a seated player's origin goes: the cushion's top is 11 px up, and the origin hangs below the hips (as at the fisher's stool).
    private static final double SEAT_Y = 11.0 / 16.0 - 0.45;
    private static final int HINT_TICKS = 50;

    // ---- the pose that is sent to the clients -------------------------------------------------------------
    private Mode mode = Mode.ENTERTAINMENT;
    private Phase phase = Phase.IDLE;
    private float cx = (float) ClawGeometry.CHUTE_X, cz = (float) ClawGeometry.CHUTE_Z, cy = 0.0F, grip = 0.0F;
    private String lastSent = "";

    // ---- the rest, on the server only ----------------------------------------------------------------------
    private double targetX = cx, targetZ = cz;
    private UUID captured;
    private Mob autoTarget;
    private UUID operator;
    private int cooldown = 40;

    private final ItemStackHandler food = new ItemStackHandler(9) {
        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return stack.is(ModRegistry.FEED_TAG);
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    private final LazyOptional<IItemHandler> foodCap = LazyOptional.of(() -> food);

    // ---- smoothing, on the client only ----------------------------------------------------------------------
    private final float[] shown = new float[4];
    private boolean shownReady;
    private long shownNanos;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case 0 -> mode.ordinal();
                case 1 -> phase.ordinal();
                case 2 -> level == null ? 0 : animalsInside().size();
                default -> foodCount();
            };
        }

        @Override
        public void set(int i, int value) {
        }

        @Override
        public int getCount() {
            return 4;
        }
    };

    public ClawMachineBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.CLAW_MACHINE_BE.get(), pos, state);
    }

    private Direction facing() {
        return getBlockState().getValue(ClawMachineBlock.FACING);
    }

    private int facingIndex() {
        return switch (facing()) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    public ItemStackHandler food() {
        return food;
    }

    private int foodCount() {
        int n = 0;
        for (int i = 0; i < food.getSlots(); i++) {
            n += food.getStackInSlot(i).getCount();
        }
        return n;
    }

    // ===================================================== geometry ==================================================

    /** The play area: the three lower layers of the 4 x 4 columns, inside the glass. */
    public AABB playArea() {
        AABB a = new AABB(worldPosition).minmax(new AABB(ClawMachineBlock.cell(worldPosition, facing(), ClawMachineBlock.WIDTH - 1, ClawMachineBlock.DEPTH - 1, ClawMachineBlock.HEIGHT - 2)));
        return a.deflate(1.0 / 16.0);
    }

    public List<Mob> animalsInside() {
        return level.getEntitiesOfClass(Mob.class, playArea(), m -> m instanceof Animal);
    }

    /** The point in the world for a point of the machine's frame; {@code drop} is how far below the ceiling. */
    private Vec3 world(double mx, double mz, double drop) {
        double[] o = ClawGeometry.toWorldOffset(mx, mz, facingIndex());
        return new Vec3(worldPosition.getX() + 0.5 + o[0], worldPosition.getY() + ClawGeometry.CEILING - drop, worldPosition.getZ() + 0.5 + o[1]);
    }

    private double[] modelOf(Vec3 p) {
        return ClawGeometry.fromWorldOffset(p.x - (worldPosition.getX() + 0.5), p.z - (worldPosition.getZ() + 0.5), facingIndex());
    }

    /** Where an animal let out of the machine is put: on the ground in front of the prize flap. */
    public Vec3 outputSpot() {
        BlockPos flap = ClawMachineBlock.cell(worldPosition, facing(), ClawMachineBlock.WIDTH - 1, 0, 0).relative(facing().getOpposite());
        return Vec3.atBottomCenterOf(flap);
    }

    /** The block in front of the middle column: where the operator's stool is, and where the seat goes. */
    private BlockPos seatBlock() {
        return ClawMachineBlock.cell(worldPosition, facing(), 1, 0, 0).relative(facing().getOpposite());
    }

    /** The player sitting at the machine, if any. */
    @Nullable
    private Player operatorPlayer() {
        Vec3 c = Vec3.atCenterOf(seatBlock());
        for (SeatEntity seat : level.getEntitiesOfClass(SeatEntity.class, new AABB(c, c).inflate(0.6, 1.0, 0.6), e -> worldPosition.equals(e.stool()))) {
            for (Entity passenger : seat.getPassengers()) {
                if (passenger instanceof Player p) {
                    return p;
                }
            }
        }
        return null;
    }

    /** Sits the player on the stool in front of the machine. @return a message key if that is not possible, else null */
    @Nullable
    public String seat(Player player) {
        if (operatorPlayer() != null) {
            return "message.autofeeder.claw_busy";
        }
        BlockPos spot = seatBlock();
        for (BlockPos p : new BlockPos[]{spot, spot.above()}) {
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) {
                return "message.autofeeder.claw_no_room";
            }
        }
        SeatEntity seat = new SeatEntity(ModRegistry.SEAT.get(), level);
        seat.setPos(spot.getX() + 0.5, spot.getY() + SEAT_Y, spot.getZ() + 0.5);
        seat.setStool(worldPosition);
        seat.setYRot(facing().toYRot());
        level.addFreshEntity(seat);
        player.setYRot(facing().toYRot()); // look into the machine
        player.startRiding(seat, true);
        return null;
    }

    private boolean outputBlocked() {
        Vec3 s = outputSpot();
        return !level.getEntitiesOfClass(Mob.class, new AABB(s.x - 0.8, s.y, s.z - 0.8, s.x + 0.8, s.y + 1.6, s.z + 0.8)).isEmpty();
    }

    // ===================================================== putting animals in and out ==============================

    /** @return -1 if the machine is full, -2 if the animal is too big, otherwise 0 */
    public int tryLoad(Mob mob, Player leader) {
        if (mob.getBbWidth() > MAX_WIDTH || mob.getBbHeight() > MAX_HEIGHT) {
            return -2;
        }
        if (animalsInside().size() >= FeederConfig.CLAW_CAPACITY.get()) {
            return -1;
        }
        AABB area = playArea();
        double margin = Math.max(0.3, mob.getBbWidth() / 2.0);
        double x = area.minX + margin + level.random.nextDouble() * Math.max(0.01, area.getXsize() - 2 * margin);
        double z = area.minZ + margin + level.random.nextDouble() * Math.max(0.01, area.getZsize() - 2 * margin);
        mob.dropLeash(true, !leader.getAbilities().instabuild);
        mob.getNavigation().stop();
        mob.moveTo(x, worldPosition.getY() + FLOOR_TOP, z, mob.getYRot(), 0.0F);
        return 0;
    }

    /** Lets every animal out in front of the machine, a little apart so they do not stack. */
    public int releaseAll() {
        int n = 0;
        for (Mob m : animalsInside()) {
            deliver(m);
            n++;
        }
        return n;
    }

    private void deliver(Mob m) {
        Vec3 spot = outputSpot();
        double dx = (level.random.nextDouble() - 0.5) * 0.6, dz = (level.random.nextDouble() - 0.5) * 0.6;
        m.getNavigation().stop();
        m.setDeltaMovement(Vec3.ZERO);
        m.fallDistance = 0.0F;
        m.moveTo(spot.x + dx, spot.y, spot.z + dz, m.getYRot(), 0.0F);
        if (level instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.POOF, spot.x, spot.y + 0.5, spot.z, 8, 0.25, 0.3, 0.25, 0.02);
        }
    }

    // ===================================================== the window's buttons ====================================

    /** Called on the server when a button of the window is pressed. */
    public void operate(int id, Player player) {
        if (level == null || level.isClientSide) {
            return;
        }
        switch (id) {
            case BTN_UP -> steer(0, -STEER_STEP);
            case BTN_DOWN -> steer(0, STEER_STEP);
            case BTN_LEFT -> steer(-STEER_STEP, 0);
            case BTN_RIGHT -> steer(STEER_STEP, 0);
            case BTN_GRAB -> {
                if (mode == Mode.ENTERTAINMENT && phase == Phase.IDLE) {
                    operator = player.getUUID();
                    setPhase(Phase.DROP);
                    level.playSound(null, worldPosition, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.7F, 0.7F);
                }
            }
            case BTN_MODE -> {
                if (phase == Phase.IDLE) {
                    mode = mode == Mode.FACTORY ? Mode.ENTERTAINMENT : Mode.FACTORY;
                    targetX = cx;
                    targetZ = cz;
                    cooldown = 20;
                    setChanged();
                }
            }
            case BTN_RELEASE -> {
                if (phase == Phase.IDLE) {
                    releaseAll();
                }
            }
            default -> {
            }
        }
    }

    /** Steering: the target is a little way ahead of where the claw is, so a held button keeps it going. */
    private void steer(double dx, double dz) {
        if (mode != Mode.ENTERTAINMENT || phase != Phase.IDLE) {
            return;
        }
        targetX = ClawGeometry.clamp(cx + dx, ClawGeometry.X_MIN, ClawGeometry.X_MAX);
        targetZ = ClawGeometry.clamp(cz + dz, ClawGeometry.Z_MIN, ClawGeometry.Z_MAX);
    }

    private void setPhase(Phase p) {
        phase = p;
        setChanged();
    }

    // ===================================================== the server tick =========================================

    public static void serverTick(Level level, BlockPos pos, BlockState state, ClawMachineBlockEntity be) {
        be.tick();
    }

    private void tick() {
        if (cooldown > 0) {
            cooldown--;
        }
        switch (phase) {
            case IDLE -> idle();
            case AUTO_MOVE -> autoMove();
            case DROP -> drop();
            case CLOSE -> close();
            case RISE -> rise();
            case CARRY -> carry();
            case RELEASE -> release();
        }
        long now = level.getGameTime();
        if (now % FeederConfig.INTERVAL_TICKS.get() == FeederRules.phase(worldPosition.asLong(), FeederConfig.INTERVAL_TICKS.get())) {
            feedInside();
        }
        syncIfChanged();
    }

    /**
     * W A S D of the seated player. Vanilla sends a rider's key presses to the server, and they arrive as xxa (strafing,
     * positive to the left) and zza (forward, positive forward). Forward is away from the player, towards the back wall.
     */
    private void steerFromSeat() {
        Player p = operatorPlayer();
        if (p == null) {
            return;
        }
        operator = p.getUUID();
        double dx = p.xxa > 0.1F ? -STEER_STEP : p.xxa < -0.1F ? STEER_STEP : 0.0;
        double dz = p.zza > 0.1F ? -STEER_STEP : p.zza < -0.1F ? STEER_STEP : 0.0;
        if (dx != 0.0 || dz != 0.0) {
            steer(dx, dz);
        }
        if (level.getGameTime() % HINT_TICKS == 0 && p instanceof ServerPlayer sp) {
            sp.displayClientMessage(Component.translatable(mode == Mode.ENTERTAINMENT ? "message.autofeeder.claw_driving" : "message.autofeeder.claw_factory_seated"), true);
        }
    }

    private void idle() {
        if (mode == Mode.ENTERTAINMENT) {
            steerFromSeat();
            cx = (float) ClawGeometry.stepToward(cx, targetX, H_SPEED);
            cz = (float) ClawGeometry.stepToward(cz, targetZ, H_SPEED);
        } else if (cooldown <= 0) {
            startAutoRound();
        }
    }

    // ---- factory mode --------------------------------------------------------------------------------------

    /** Picks an adult of a species that has more than the animals to keep, and sets off for it. */
    private void startAutoRound() {
        if (outputBlocked()) {
            cooldown = 20;
            return;
        }
        List<Mob> inside = animalsInside();
        Map<Object, Integer> perSpecies = new HashMap<>();
        for (Mob m : inside) {
            perSpecies.merge(m.getType(), 1, Integer::sum);
        }
        int keep = FeederConfig.CLAW_FACTORY_KEEP.get();
        List<Mob> candidates = new ArrayList<>();
        for (Mob m : inside) {
            if (!m.isBaby() && !m.isLeashed() && m.isAlive() && perSpecies.get(m.getType()) > keep) {
                candidates.add(m);
            }
        }
        if (candidates.isEmpty()) {
            cooldown = 40;
            return;
        }
        autoTarget = candidates.get(level.random.nextInt(candidates.size()));
        level.playSound(null, worldPosition, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.7F, 0.7F);
        setPhase(Phase.AUTO_MOVE);
    }

    /** Moves the claw's target to where the animal is now, so it follows a wandering animal. */
    private boolean followAutoTarget() {
        if (autoTarget == null || !autoTarget.isAlive() || autoTarget.isRemoved() || !playArea().contains(autoTarget.position())) {
            autoTarget = null;
            return false;
        }
        double[] m = modelOf(autoTarget.position());
        targetX = ClawGeometry.clamp(m[0], ClawGeometry.X_MIN, ClawGeometry.X_MAX);
        targetZ = ClawGeometry.clamp(m[1], ClawGeometry.Z_MIN, ClawGeometry.Z_MAX);
        return true;
    }

    private void autoMove() {
        if (!followAutoTarget()) {
            setPhase(Phase.IDLE);
            cooldown = 20;
            return;
        }
        moveTowardTarget();
        if (ClawGeometry.distance(cx, cz, targetX, targetZ) < 0.08) {
            setPhase(Phase.DROP);
        }
    }

    private void moveTowardTarget() {
        cx = (float) ClawGeometry.stepToward(cx, targetX, H_SPEED);
        cz = (float) ClawGeometry.stepToward(cz, targetZ, H_SPEED);
    }

    // ---- the claw's sequence -------------------------------------------------------------------------------

    private void drop() {
        if (mode == Mode.FACTORY && followAutoTarget()) {
            moveTowardTarget(); // keeps over the animal while it goes down
        }
        grip = (float) Math.max(0.0, grip - GRIP_STEP);
        cy = Math.min(MAX_DROP, cy + (float) V_SPEED);
        if (cy >= MAX_DROP) {
            attemptCatch();
            setPhase(Phase.CLOSE);
        }
    }

    /** At the bottom: take the animal nearest to the claw, if there is one close enough and the claw holds on. */
    private void attemptCatch() {
        Vec3 head = world(cx, cz, cy);
        Mob best = null;
        double bestDist = Double.MAX_VALUE;
        for (Mob m : animalsInside()) {
            double dxz = Math.hypot(m.getX() - head.x, m.getZ() - head.z);
            double dy = Math.abs((m.getY() + m.getBbHeight() * 0.5) - head.y);
            if (dxz <= GRAB_RADIUS && dy <= 1.3 && dxz < bestDist) {
                best = m;
                bestDist = dxz;
            }
        }
        boolean holds = best != null && (mode == Mode.FACTORY || level.random.nextDouble() < FeederConfig.CLAW_GRAB_CHANCE.get());
        if (holds) {
            captured = best.getUUID();
            level.playSound(null, worldPosition, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.8F, 1.2F);
        } else {
            captured = null;
            tellOperator(best == null ? "message.autofeeder.claw_missed" : "message.autofeeder.claw_slipped");
        }
    }

    private void close() {
        grip = (float) Math.min(1.0, grip + GRIP_STEP);
        carryCaptured();
        if (grip >= 1.0F) {
            setPhase(Phase.RISE);
        }
    }

    private void rise() {
        cy = (float) Math.max(0.0, cy - V_SPEED);
        carryCaptured();
        if (cy <= 0.0F) {
            if (captured == null) {
                finishRound();
            } else {
                targetX = ClawGeometry.CHUTE_X;
                targetZ = ClawGeometry.CHUTE_Z;
                setPhase(Phase.CARRY);
            }
        }
    }

    private void carry() {
        moveTowardTarget();
        carryCaptured();
        if (ClawGeometry.distance(cx, cz, targetX, targetZ) < 0.02) {
            setPhase(Phase.RELEASE);
            level.playSound(null, worldPosition, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.8F, 1.2F);
        }
    }

    private void release() {
        grip = (float) Math.max(0.0, grip - GRIP_STEP);
        Mob m = capturedMob();
        if (m != null && grip <= 0.5F) {
            deliver(m);
            captured = null;
            level.playSound(null, worldPosition, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.6F, 1.0F);
        }
        if (grip <= 0.0F) {
            captured = null;
            finishRound();
        }
    }

    private void finishRound() {
        autoTarget = null;
        cooldown = mode == Mode.FACTORY ? FeederConfig.CLAW_FACTORY_COOLDOWN.get() : 0;
        targetX = cx;
        targetZ = cz;
        setPhase(Phase.IDLE);
    }

    @Nullable
    private Mob capturedMob() {
        if (captured == null || !(level instanceof ServerLevel sl)) {
            return null;
        }
        Entity e = sl.getEntity(captured);
        return e instanceof Mob m && m.isAlive() ? m : null;
    }

    /** Hangs the animal from the claw: it is put where the claw is on every tick, so no flag has to be set on it. */
    private void carryCaptured() {
        if (captured == null) {
            return;
        }
        Mob m = capturedMob();
        if (m == null) {
            captured = null;
            return;
        }
        Vec3 head = world(cx, cz, cy);
        m.getNavigation().stop();
        m.setDeltaMovement(Vec3.ZERO);
        m.fallDistance = 0.0F;
        m.moveTo(head.x, head.y - m.getBbHeight() * 0.85, head.z, m.getYRot(), 0.0F);
    }

    private void tellOperator(String key) {
        if (operator != null && level instanceof ServerLevel sl && sl.getPlayerByUUID(operator) instanceof ServerPlayer p) {
            p.displayClientMessage(Component.translatable(key), true);
        }
    }

    // ===================================================== raising the animals inside ================================

    /** Feeds the animals in the machine the way a feed trough would: breeding while there is room, and growing babies. */
    private void feedInside() {
        if (foodCount() == 0) {
            return;
        }
        List<Animal> animals = new ArrayList<>();
        for (Mob m : animalsInside()) {
            if (m instanceof Animal a) {
                animals.add(a);
            }
        }
        int budget = FeederConfig.MAX_FED_PER_CYCLE.get();
        boolean room = animals.size() + 1 <= FeederConfig.CLAW_CAPACITY.get();
        Map<Object, List<Animal>> ready = new HashMap<>();
        List<Animal> growing = new ArrayList<>();
        int babyMin = FeederConfig.BABY_FEED_MIN_SECONDS.get();
        for (Animal a : animals) {
            if (a.isBaby()) {
                if (FeederRules.worthFeedingBaby(a.getAge(), babyMin)) {
                    growing.add(a);
                }
            } else if (a.getAge() == 0 && !a.isInLove() && a.canFallInLove()) {
                ready.computeIfAbsent(a.getType(), k -> new ArrayList<>()).add(a);
            }
        }
        if (room) {
            for (List<Animal> group : ready.values()) {
                if (!FeederRules.worthFeeding(group.size())) {
                    continue;
                }
                for (Animal a : group) {
                    if (budget > 0 && takeFood(a, false)) {
                        a.setInLove(null);
                        budget--;
                    }
                }
            }
        }
        for (Animal baby : growing) {
            if (budget > 0 && takeFood(baby, true)) {
                baby.ageUp(Animal.getSpeedUpSecondsWhenFeeding(-baby.getAge()), true);
                budget--;
            }
        }
    }

    private boolean takeFood(Animal a, boolean baby) {
        for (int i = 0; i < food.getSlots(); i++) {
            ItemStack s = food.getStackInSlot(i);
            if (!s.isEmpty() && (baby ? a.isFood(s) : FeedTroughBlockEntity.breedingFood(a, s))) {
                food.extractItem(i, 1, false);
                return true;
            }
        }
        return false;
    }

    // ===================================================== the window ================================================

    @Override
    public @NotNull Component getDisplayName() {
        return Component.translatable("container.autofeeder.claw_machine");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, @NotNull Inventory inventory, @NotNull Player player) {
        return new ClawMenu(id, inventory, data, ContainerLevelAccess.create(level, worldPosition), worldPosition);
    }

    // ===================================================== saving and syncing ========================================

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("Mode", mode.ordinal());
        tag.put("Food", food.serializeNBT());
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        // A saved block entity has the mode and the food; an update from the server has the mode and the claw's pose.
        if (tag.contains("Mode")) {
            mode = tag.getInt("Mode") == Mode.FACTORY.ordinal() ? Mode.FACTORY : Mode.ENTERTAINMENT;
        }
        if (tag.contains("Food")) {
            food.deserializeNBT(tag.getCompound("Food"));
        }
        if (tag.contains("Phase")) {
            handleUpdateTag(tag);
        }
    }

    /**
     * Forge hands an update packet to load(), not to handleUpdateTag(), so without this the clients would throw the claw's
     * pose away and the claw would never move on screen.
     */
    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket packet) {
        CompoundTag tag = packet.getTag();
        if (tag != null) {
            handleUpdateTag(tag);
        }
    }

    @Override
    public @NotNull CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Mode", mode.ordinal());
        tag.putInt("Phase", phase.ordinal());
        tag.putFloat("X", cx);
        tag.putFloat("Z", cz);
        tag.putFloat("Y", cy);
        tag.putFloat("Grip", grip);
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        mode = tag.getInt("Mode") == Mode.FACTORY.ordinal() ? Mode.FACTORY : Mode.ENTERTAINMENT;
        phase = Phase.values()[Math.max(0, Math.min(Phase.values().length - 1, tag.getInt("Phase")))];
        cx = tag.getFloat("X");
        cz = tag.getFloat("Z");
        cy = tag.getFloat("Y");
        grip = tag.getFloat("Grip");
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /**
     * Sends the pose to the players that can see this chunk, but only when it has changed. This goes straight to their
     * connections: a block update would make every client rebuild the chunk it is in on every tick of a movement.
     */
    private void syncIfChanged() {
        String key = mode.ordinal() + ":" + phase.ordinal() + ":" + Math.round(cx * 1000) + ":" + Math.round(cz * 1000)
                + ":" + Math.round(cy * 1000) + ":" + Math.round(grip * 1000);
        if (key.equals(lastSent) || !(level instanceof ServerLevel sl)) {
            return;
        }
        lastSent = key;
        Packet<ClientGamePacketListener> packet = ClientboundBlockEntityDataPacket.create(this);
        for (ServerPlayer p : sl.getChunkSource().chunkMap.getPlayers(new ChunkPos(worldPosition), false)) {
            p.connection.send(packet);
        }
    }

    // ===================================================== for the renderer (client) ================================

    /** The claw's pose as it is drawn: x, z, drop, grip. It follows what the server last sent, smoothly, frame by frame. */
    float[] shownPose() {
        long now = System.nanoTime();
        float[] target = {cx, cz, cy, grip};
        if (!shownReady || now - shownNanos > 500_000_000L) {
            System.arraycopy(target, 0, shown, 0, 4);
            shownReady = true;
        } else {
            float k = 1.0F - (float) Math.exp(-((now - shownNanos) / 1.0e9) * 18.0);
            for (int i = 0; i < 4; i++) {
                shown[i] += (target[i] - shown[i]) * k;
            }
        }
        shownNanos = now;
        return shown;
    }

    @Override
    public AABB getRenderBoundingBox() {
        BlockState s = getBlockState();
        if (!s.is(ModRegistry.CLAW_MACHINE.get())) {
            return super.getRenderBoundingBox();
        }
        return new AABB(worldPosition).minmax(new AABB(ClawMachineBlock.cell(worldPosition, s.getValue(ClawMachineBlock.FACING), ClawMachineBlock.WIDTH - 1, ClawMachineBlock.DEPTH - 1, ClawMachineBlock.HEIGHT - 1))).inflate(1.0);
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return foodCap.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        foodCap.invalidate();
    }
}
