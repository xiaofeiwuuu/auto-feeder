package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Drives one closed loop of rail. The hooks are not entities: they are entries here, each in a cell of the loop, and
 * the whole chain moves on by one cell, stops for the stations to work, and moves on again, like an indexed conveyor
 * in a factory. Everything a client needs to draw them (the loop, where the chain is, what hangs on each hook) is
 * sent with the block entity, so a line saved in the middle of a step comes back exactly as it was.
 */
public class LineMotorBlockEntity extends BlockEntity implements InfoSource {

    public enum Status { OK, OPEN, BRANCH, TWO_MOTORS, TOO_SHORT, TOO_LONG }

    public static final int EMPTY = 0, LIVE = 1, CARCASS = 2;
    /** Ticks the grabber shocks an animal for, once it hangs from the hook: the last of the stop. */
    public static final int SHOCK_TICKS = 10;

    /** One hook. Its cell is {@code slot + step} along the loop. */
    public static final class Hook {
        int slot;
        public int kind;
        /** LIVE: the animal as it was saved. CARCASS without {@link #carcass}: the same, for its looks and its drops. */
        @Nullable
        public CompoundTag animal;
        /** CARCASS: Butchercraft's carcass item, when it has one for the animal. */
        public ItemStack carcass = ItemStack.EMPTY;
        public int stage;
        /** Stops since anything last happened to what hangs here: a full loop of them means it is stuck. */
        int idle;
        /** From the hook to where the animal stood when it was grabbed, and when: it is drawn rising from there. */
        public float liftX, liftY, liftZ;
        public long liftStart;
        /** Client only: the animal made from {@link #animal}, to be drawn. */
        @Nullable
        public Entity shown;

        void clear() {
            kind = EMPTY;
            animal = null;
            carcass = ItemStack.EMPTY;
            stage = 0;
            idle = 0;
            shown = null;
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("Slot", slot);
            tag.putInt("Kind", kind);
            if (animal != null) {
                tag.put("Animal", animal);
            }
            if (!carcass.isEmpty()) {
                tag.put("Carcass", carcass.save(new CompoundTag()));
            }
            tag.putInt("Stage", stage);
            tag.putInt("Idle", idle);
            tag.putFloat("LiftX", liftX);
            tag.putFloat("LiftY", liftY);
            tag.putFloat("LiftZ", liftZ);
            tag.putLong("LiftStart", liftStart);
            return tag;
        }

        static Hook load(CompoundTag tag) {
            Hook hook = new Hook();
            hook.slot = tag.getInt("Slot");
            hook.kind = tag.getInt("Kind");
            hook.animal = tag.contains("Animal") ? tag.getCompound("Animal") : null;
            hook.carcass = tag.contains("Carcass") ? ItemStack.of(tag.getCompound("Carcass")) : ItemStack.EMPTY;
            hook.stage = tag.getInt("Stage");
            hook.idle = tag.getInt("Idle");
            hook.liftX = tag.getFloat("LiftX");
            hook.liftY = tag.getFloat("LiftY");
            hook.liftZ = tag.getFloat("LiftZ");
            hook.liftStart = tag.getLong("LiftStart");
            return hook;
        }
    }

    private Direction heading = Direction.NORTH;
    private List<BlockPos> path = List.of();
    private Status status = Status.OPEN;
    private int step;
    private boolean moving;
    /** The stations have started on the hooks under them and still owe the result. */
    private boolean pending;
    private long phaseStart;
    private final List<Hook> hooks = new ArrayList<>();
    /** What hangs on a hook has changed since the clients were last told all of it. */
    private boolean dirty;
    /** Stopped at a console: it stays so until somebody starts it there again. */
    private boolean halted;
    private final ProductionLog daily = new ProductionLog();

    List<BlockPos> stations() {
        rescan();
        return status == Status.OK ? List.copyOf(path) : List.of();
    }

    // Only prevent new work: a full store should never leave an animal hanging mid-process.
    boolean stockReached() {
        return LineSurvey.fullStore(level, path);
    }

    /**
     * Why this line takes no new animal at the moment. It is the one answer the grabbers, the herd monitors and the
     * console go by, so that nothing is led to a line that would not take it. The first reason that holds is given:
     * what is wrong with the line itself, then the switches from the strongest down, then what the goods say.
     */
    public enum Hold { NONE, BROKEN, NO_HOOKS, HALTED, REDSTONE, CLEARING, FULL, BLOCKED, ORDERS }

    public Hold hold() {
        if (level == null || status != Status.OK) {
            return Hold.BROKEN;
        }
        if (hooks.isEmpty()) {
            return Hold.NO_HOOKS;
        }
        if (halted) {
            return Hold.HALTED;
        }
        if (level.hasNeighborSignal(worldPosition)) {
            return Hold.REDSTONE;
        }
        if (clearing) {
            return Hold.CLEARING;
        }
        if (stockReached()) {
            return Hold.FULL;
        }
        if (ordersMet()) {
            return Hold.ORDERS;
        }
        return blocked() ? Hold.BLOCKED : Hold.NONE;
    }

    /**
     * Running out: no new animal is taken, and what hangs on the hooks or waits for one is worked to the end. The
     * line and the floor under it move on as ever. It stays so until the console says otherwise.
     */
    private boolean clearing;

    public boolean clearing() {
        return clearing;
    }

    public void setClearing(boolean clearing) {
        if (this.clearing != clearing) {
            this.clearing = clearing;
            setChanged();
            sync();
        }
    }

    // ------------------------------------------------------------------------------------------------ made to order

    /** One product this line keeps in stock. */
    public static final class Order {
        public ItemStack sample = ItemStack.EMPTY;
        public int low = 16, high = 64;
        /** Whether the line works for it: kept as it is while the stock lies between the two numbers, and saved. */
        public boolean producing = true;
        public int count;
        /** Whether the stock could be read when it was last counted. */
        public boolean known;

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.put("Sample", sample.save(new CompoundTag()));
            tag.putInt("Low", low);
            tag.putInt("High", high);
            tag.putBoolean("Producing", producing);
            tag.putInt("Count", count);
            tag.putBoolean("Known", known);
            return tag;
        }

        static Order load(CompoundTag tag) {
            Order order = new Order();
            order.sample = ItemStack.of(tag.getCompound("Sample"));
            order.high = LineDemand.high(tag.getInt("Low"), tag.getInt("High"));
            order.low = LineDemand.low(tag.getInt("Low"), order.high);
            order.producing = tag.getBoolean("Producing");
            order.count = tag.getInt("Count");
            order.known = tag.getBoolean("Known");
            return order;
        }
    }

    private final List<Order> orders = new ArrayList<>();

    public List<Order> orders() {
        return orders;
    }

    /** Without orders a line works as it always did. With them it takes on new animals only while one of them is short. */
    public boolean ordersMet() {
        if (orders.isEmpty()) {
            return false;
        }
        for (Order order : orders) {
            if (order.producing) {
                return false;
            }
        }
        return true;
    }

    /** A new product to keep, by a piece of it; false when it is kept already or there is no room for another. */
    public boolean addOrder(ItemStack sample) {
        if (sample.isEmpty() || orders.size() >= LineDemand.MAX) {
            return false;
        }
        for (Order order : orders) {
            if (ItemStack.isSameItemSameTags(order.sample, sample)) {
                return false;
            }
        }
        Order order = new Order();
        order.sample = sample.copyWithCount(1);
        orders.add(order);
        countOrders();
        return true;
    }

    public void removeOrder(int index) {
        if (index >= 0 && index < orders.size()) {
            orders.remove(index);
            setChanged();
        }
    }

    public void changeOrder(int index, boolean upper, int by) {
        if (index < 0 || index >= orders.size()) {
            return;
        }
        Order order = orders.get(index);
        if (upper) {
            order.high = LineDemand.high(order.low, order.high + by);
        } else {
            order.low = LineDemand.low(order.low + by, order.high);
        }
        countOrders();
    }

    /** Counts the stock of every product afresh and decides, for each, whether the line works for it. */
    void countOrders() {
        if (level == null || level.isClientSide || orders.isEmpty()) {
            return;
        }
        rescan();
        List<ItemStack> samples = new ArrayList<>();
        for (Order order : orders) {
            samples.add(order.sample);
        }
        LineStock.Count stock = status == Status.OK ? LineStock.count(level, path, samples) : new LineStock.Count(new int[samples.size()], false);
        for (int i = 0; i < orders.size(); i++) {
            Order order = orders.get(i);
            order.known = stock.known();
            if (stock.known()) {
                order.count = stock.pieces()[i];
            }
            order.producing = LineDemand.producing(order.producing, order.known, order.count, order.low, order.high);
        }
        setChanged();
    }

    /** What is still in work: animals and carcasses on hooks, and hides that wait for one. */
    public int inWork() {
        int n = waiting.size();
        for (Hook hook : hooks) {
            if (hook.kind != EMPTY) {
                n++;
            }
        }
        return n;
    }
    @Nullable
    private AABB bounds;
    /** The motors that are loaded, by level: how a console finds the line it watches. */
    private static final java.util.Map<Level, java.util.Set<BlockPos>> MOTORS = new java.util.WeakHashMap<>();

    public LineMotorBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.LINE_MOTOR_BE.get(), pos, state);
    }

    public void setHeading(Direction direction) {
        heading = direction.getAxis().isHorizontal() ? direction : Direction.NORTH;
        setChanged();
    }

    public List<Hook> hooks() {
        return hooks;
    }

    public int hookCount() {
        return hooks.size();
    }

    public boolean halted() {
        return halted;
    }

    public void setHalted(boolean halted) {
        this.halted = halted;
        if (!halted) {
            setFloorHeld(false);
        }
        sync();
    }

    /** Switched off at a console: the floor line under the arms stands too. Stopped any other way, the floor runs on, which is how a jam clears. */
    private boolean floorHeld;
    private boolean fedFloor;

    public boolean floorHeld() {
        return floorHeld;
    }

    /** The console's switch: the line stands, and so does the floor under it, every pile where it is. */
    public void setSwitchedOff(boolean off) {
        if (!off) {
            clearing = false; // started at the switch: it runs
        }
        setHalted(off);
        setFloorHeld(off);
    }

    private void setFloorHeld(boolean held) {
        if (floorHeld != held) {
            floorHeld = held;
            setChanged();
        }
        feedFloor();
    }

    /** Tells the floor what this line's arms drop into, and whether it may run; said again now and then, as things are built and taken away. */
    private void feedFloor() {
        if (level == null || level.isClientSide) {
            return;
        }
        if (isRemoved()) {
            FloorPower.feed(level, worldPosition, null);
            return;
        }
        java.util.Set<BlockPos> first = new java.util.HashSet<>();
        for (BlockPos cell : path) {
            if (level.isLoaded(cell) && level.getBlockState(cell).getBlock() instanceof LineBlock line && line.kind() == LineBlock.Kind.ARM) {
                BlockEntity below = receiver(level, cell);
                if (below instanceof LineTankBlockEntity) { // a tank may stand on a filling machine
                    BlockPos at = below.getBlockPos();
                    while (level.getBlockEntity(at) instanceof LineTankBlockEntity) at = at.below();
                    below = level.getBlockEntity(at);
                }
                if (below instanceof Conveyor) {
                    first.add(below.getBlockPos());
                }
            }
        }
        FloorPower.feed(level, worldPosition, new FloorPower.Feed(first, !floorHeld));
    }

    /** Standing still because somebody wants it to: a console's switch, or a redstone signal. */
    public boolean stopped() {
        return halted || level != null && level.hasNeighborSignal(worldPosition);
    }

    public Status status() {
        return status;
    }

    public int length() {
        return path.size();
    }

    public static int moveTicks() {
        return FeederConfig.LINE_MOVE_TICKS.get();
    }

    public static int dwellTicks() {
        return FeederConfig.LINE_DWELL_TICKS.get();
    }

    // ---- the loop ---------------------------------------------------------------------------------------

    /** Walks the rails from here. A loop is good when every cell has exactly two neighbours and the walk comes back. */
    private void rescan() {
        List<BlockPos> found = new ArrayList<>();
        Status result = Status.OK;
        BlockPos prev = null, at = worldPosition;
        while (true) {
            found.add(at);
            List<BlockPos> next = new ArrayList<>();
            for (Direction d : orderFrom(prev == null ? heading : Direction.NORTH)) {
                BlockPos n = at.relative(d);
                if (level.isLoaded(n) && level.getBlockState(n).getBlock() instanceof LineBlock) {
                    next.add(n);
                }
            }
            if (next.size() != 2) {
                result = next.size() > 2 ? Status.BRANCH : Status.OPEN;
                break;
            }
            BlockPos to = prev == null ? next.get(0) : next.get(0).equals(prev) ? next.get(1) : next.get(0);
            if (to.equals(worldPosition)) {
                break;
            }
            if (level.getBlockEntity(to) instanceof LineMotorBlockEntity) {
                result = Status.TWO_MOTORS;
                break;
            }
            if (found.size() >= LineBlock.MAX_CELLS) {
                result = Status.TOO_LONG;
                break;
            }
            prev = at;
            at = to;
        }
        if (result == Status.OK && found.size() < 4) {
            result = Status.TOO_SHORT;
        }
        boolean changed = result != status || result == Status.OK && !found.equals(path);
        status = result;
        if (result == Status.OK) {
            bounds = null;
            path = found; // a broken loop keeps the last good one, so what hangs on the hooks stays where it was
        }
        if (changed) {
            sync();
        }
    }

    /** The four sides, the given one first: the hooks leave the motor that way when there is rail there. */
    private static List<Direction> orderFrom(Direction first) {
        List<Direction> out = new ArrayList<>(4);
        Direction d = first;
        for (int i = 0; i < 4; i++) {
            out.add(d);
            d = d.getClockWise();
        }
        return out;
    }

    private int cellOf(Hook hook) {
        return Math.floorMod(hook.slot + step, path.size());
    }

    @Nullable
    private Hook hookAt(int cell) {
        for (Hook hook : hooks) {
            if (cellOf(hook) == cell) {
                return hook;
            }
        }
        return null;
    }

    // ---- running ----------------------------------------------------------------------------------------

    public void serverTick() {
        long now = level.getGameTime();
        if (now % 20 == 0 || !fedFloor) {
            fedFloor = true;
            feedFloor();
        }
        if ((now + worldPosition.asLong()) % 20 == 0) {
            countOrders();
        }
        if (moving) {
            if (now - phaseStart >= moveTicks()) {
                moving = false;
                phaseStart = now;
                arrive();
                if (pending || !FeederConfig.LINE_SKIP_IDLE.get() || !advance(now)) {
                    tell(2);
                }
            }
            return;
        }
        if (now - phaseStart < dwellTicks()) {
            if (pending && now - phaseStart == Math.max(1, dwellTicks() - SHOCK_TICKS)) {
                shock();
            }
            return;
        }
        if (pending) {
            pending = false;
            eachStation(false);
            tell(0);
        } else if (now % 20 != 0) {
            return; // standing still: a look at the rails once a second is enough
        }
        advance(now);
    }

    private boolean blocked() {
        if (FeederConfig.LINE_OVERFLOW.get() == FeederConfig.LineOverflow.STRICT) {
            for (BlockPos cell : path) {
                if (level.getBlockEntity(cell) instanceof LineStationBlockEntity station && station.blocked()) return true;
            }
        }
        return false;
    }

    private boolean advance(long now) {
        rescan();
        if (status == Status.OK && !hooks.isEmpty() && !stopped() && !blocked()) {
            step = Math.floorMod(step + 1, path.size());
            moving = true;
            FactorySounds.play(level, worldPosition, SoundEvents.PISTON_CONTRACT, 0.19F, 0.55F, 31);
            FactorySounds.play(level, worldPosition, SoundEvents.CHAIN_STEP, 0.28F, 0.75F, 13);
            phaseStart = now;
            for (Hook hook : hooks) {
                hook.idle = hook.kind == EMPTY ? 0 : hook.idle + 1;
            }
            setChanged();
            tell(1);
            return true;
        }
        return false;
    }

    /**
     * Tells the clients what has just happened. Where the chain is goes out as a block event, two bytes; everything
     * that hangs on the hooks (whole animals) only when some of it has changed.
     */
    private void tell(int event) {
        if (dirty) {
            dirty = false;
            sync();
        } else if (event != 0) {
            setChanged();
            level.blockEvent(worldPosition, getBlockState().getBlock(), event, step);
        }
    }

    @Override
    public boolean triggerEvent(int id, int param) {
        if (id != 1 && id != 2) {
            return super.triggerEvent(id, param);
        }
        if (level != null && level.isClientSide) {
            step = param;
            moving = id == 1;
            phaseStart = level.getGameTime();
        }
        return true;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            MOTORS.computeIfAbsent(level, l -> new java.util.HashSet<>()).add(worldPosition);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && !level.isClientSide) {
            java.util.Set<BlockPos> known = MOTORS.get(level);
            if (known != null) {
                known.remove(worldPosition);
            }
            FloorPower.feed(level, worldPosition, null);
        }
    }

    /** The grabbers on this line, while it is a whole loop. Whether they take anything at the moment is what {@link #hold()} says. */
    public List<BlockPos> grabbers() {
        List<BlockPos> out = new ArrayList<>();
        if (status == Status.OK) {
            for (BlockPos cell : path) {
                if (level.isLoaded(cell) && level.getBlockState(cell).getBlock() instanceof LineBlock line && line.kind() == LineBlock.Kind.GRABBER) {
                    out.add(cell);
                }
            }
        }
        return out;
    }

    /** The motor nearest to this place, no further than {@code reach} blocks; null when there is none. */
    @Nullable
    public static LineMotorBlockEntity nearest(Level level, BlockPos from, int reach) {
        LineMotorBlockEntity best = null;
        double bestDistance = (double) reach * reach;
        for (BlockPos at : MOTORS.getOrDefault(level, java.util.Set.of())) {
            double d = at.distSqr(from);
            if (d <= bestDistance && level.isLoaded(at) && level.getBlockEntity(at) instanceof LineMotorBlockEntity motor) {
                best = motor;
                bestDistance = d;
            }
        }
        return best;
    }

    /** Every line motor within reach, the nearest first. */
    public static List<LineMotorBlockEntity> within(Level level, BlockPos from, int reach) {
        List<LineMotorBlockEntity> out = new ArrayList<>();
        java.util.Set<BlockPos> known = MOTORS.get(level);
        if (known != null) {
            for (BlockPos at : known) {
                if (at.distSqr(from) <= (double) reach * reach && level.isLoaded(at) && level.getBlockEntity(at) instanceof LineMotorBlockEntity motor) {
                    out.add(motor);
                }
            }
        }
        out.sort(java.util.Comparator.comparingDouble((LineMotorBlockEntity m) -> m.getBlockPos().distSqr(from)).thenComparingLong(m -> m.getBlockPos().asLong()));
        return out;
    }

    /** Hides (anything that came off a carcass and has steps of its own) waiting for a free hook to go round on. */
    private final List<ItemStack> waiting = new ArrayList<>();
    private static final int MAX_WAITING = 16;

    public int waiting() {
        return waiting.size();
    }

    /** Whether the line has an arm for every step this thing needs: only then is it worth hanging up. */
    private boolean canWork(ItemStack thing) {
        List<Butchering.Step> steps = Butchering.steps(level, thing);
        if (steps.isEmpty()) {
            return false;
        }
        for (Butchering.Step step : steps) {
            boolean found = false;
            for (BlockPos cell : path) {
                if (level.getBlockEntity(cell) instanceof LineStationBlockEntity station && station.kind() == LineBlock.Kind.ARM
                        && (step.tool().test(station.tool()) || station.wants(step.tool()))) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }

    /** The next waiting hide goes on this empty hook. */
    private void hang(Hook hook) {
        if (hook.kind != EMPTY || waiting.isEmpty()) {
            return;
        }
        hook.clear();
        hook.kind = CARCASS;
        hook.carcass = waiting.remove(0);
        hook.liftStart = 0;
        dirty = true;
    }

    private void arrive() {
        pending = false;
        if (stopped() || blocked()) return;
        int number = 0;
        for (BlockPos cell : path) { // an arm that has lost its tool takes the next one from the box above it
            if (level.getBlockEntity(cell) instanceof LineStationBlockEntity station) {
                station.setNumber(++number); // what its nameplate says: the same number the console calls it by
                station.restock();
            }
        }
        for (Hook hook : hooks) {
            hang(hook);
        }
        pending = eachStation(true) || !FeederConfig.LINE_SKIP_IDLE.get();
        if (pending && !hooks.isEmpty()) FactorySounds.play(level, worldPosition, SoundEvents.IRON_TRAPDOOR_CLOSE, 0.21F, 0.82F, 12);
    }

    private boolean eachStation(boolean begin) {
        boolean busy = false;
        if (path.isEmpty()) {
            return false;
        }
        for (Hook hook : hooks) {
            BlockPos cell = path.get(cellOf(hook));
            if (!(level.getBlockState(cell).getBlock() instanceof LineBlock line) || !(level.getBlockEntity(cell) instanceof LineStationBlockEntity station)) {
                continue;
            }
            switch (line.kind()) {
                case GRABBER -> {
                    if (begin && hook.kind == EMPTY) {
                        grab(hook, cell, station);
                        busy |= hook.kind == LIVE;
                    }
                }
                case BLADE -> {
                    if (hook.kind == LIVE) {
                        busy = true;
                        if (begin) {
                            station.work(dwellTicks(), 0);
                        } else {
                            kill(hook, cell);
                        }
                    }
                }
                case ARM -> {
                    if ((begin || station.startedAt(phaseStart)) && !station.blocked()
                            && hook.kind == CARCASS && fits(hook, station.tool())) {
                        busy = true;
                        if (begin) {
                            station.work(dwellTicks(), 0);
                            ItemStack tool = station.tool();
                            if (tool.is(net.minecraft.world.item.Items.BUCKET) || tool.is(net.minecraft.world.item.Items.GLASS_BOTTLE)) {
                                sound(cell, SoundEvents.BUCKET_FILL, 0.35F);
                            } else {
                                var id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(tool.getItem());
                                SoundEvent event = switch (id == null ? "" : id.getPath()) {
                                    case "bone_saw" -> SoundEvents.GRINDSTONE_USE;
                                    case "skinning_knife" -> SoundEvents.AXE_STRIP;
                                    case "gut_knife", "butcher_knife" -> SoundEvents.PLAYER_ATTACK_SWEEP;
                                    default -> SoundEvents.SHEEP_SHEAR;
                                };
                                sound(cell, event, 0.46F);
                            }
                        } else {
                            cut(hook, cell, station);
                        }
                    }
                }
                default -> {
                }
            }
        }
        return busy;
    }

    /** What was grabbed in this stop hangs from its hook by now: the shock that stuns it, sparks and the crack of it. */
    private void shock() {
        for (Hook hook : hooks) {
            if (hook.kind != LIVE || hook.liftStart != phaseStart || path.isEmpty()) {
                continue;
            }
            BlockPos cell = path.get(cellOf(hook));
            Vec3 at = under(cell).add(0, -LineRendererMath.HANG - 0.7, 0);
            ((ServerLevel) level).sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 30, 0.35, 0.45, 0.35, 0.6);
            FactorySounds.play(level, cell.below(), SoundEvents.LIGHTNING_BOLT_IMPACT, 0.2F, 1.9F, 7);
            FactorySounds.play(level, cell.below(), SoundEvents.REDSTONE_TORCH_BURNOUT, 0.7F, 1.4F, 7);
            FactorySounds.play(level, cell.below(), SoundEvents.GENERIC_HURT, 0.4F, 1.2F, 7);
        }
    }

    /** Where a thing hangs from in a cell: the underside of the rail. */
    private static Vec3 under(BlockPos cell) {
        return new Vec3(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
    }

    /** Somebody's animal, or one that is part of something else: never taken, and not counted as stock either. */
    static boolean spared(Animal a) {
        return a.hasCustomName() || a.isLeashed() || a.isVehicle() || a.isPassenger()
                || a instanceof net.minecraft.world.entity.OwnableEntity owned && owned.getOwnerUUID() != null
                || a instanceof net.minecraft.world.entity.animal.horse.AbstractHorse horse && horse.isTamed()
                || a instanceof net.minecraft.world.entity.Saddleable saddled && saddled.isSaddled();
    }

    private void grab(Hook hook, BlockPos cell, LineStationBlockEntity station) {
        AABB below = new AABB(cell).inflate(1.5, 0, 1.5).expandTowards(0, -6, 0);
        AABB reach = new AABB(cell).inflate(8, 6, 8);
        Vec3 from = under(cell);
        Animal best = null;
        // Small animals may pass under a low roof where a cow cannot.
        Pen[] pens = new Pen[2];
        boolean[] scanned = new boolean[2];
        // a herd monitor that has this grabber in its range decides for the whole range; without one, the pen is what counts
        LineMonitorBlockEntity monitor = LineMonitorBlockEntity.covering(level, cell);
        for (Animal animal : level.getEntitiesOfClass(Animal.class, below, a -> a.isAlive() && !a.isBaby() && !spared(a))) {
            if (best != null && animal.distanceToSqr(from) >= best.distanceToSqr(from)) {
                continue;
            }
            int kind = animal.getBbHeight() > 1 ? 1 : 0;
            if (!scanned[kind]) {
                scanned[kind] = true;
                pens[kind] = Pen.under(level, cell, reach, kind == 1);
            }
            Pen its = pens[kind];
            if (its == null || !its.holds(animal)) continue;
            if (monitor != null) {
                if (monitor.spares(animal, cell)) {
                    best = animal;
                }
                continue;
            }
            int ofItsKind = level.getEntitiesOfClass(Animal.class, reach, a -> a.isAlive() && !a.isBaby() && a.getType() == animal.getType() && !spared(a) && its.holds(a)).size();
            if (ofItsKind > FeederConfig.LINE_KEEP.get()) {
                best = animal;
            }
        }
        if (best == null || clearing || stockReached() || ordersMet()) {
            return;
        }
        CompoundTag saved = new CompoundTag();
        if (!best.saveAsPassenger(saved)) {
            return;
        }
        hook.kind = LIVE;
        hook.idle = 0;
        dirty = true;
        hook.animal = saved;
        hook.liftX = (float) (best.getX() - from.x);
        hook.liftY = (float) (best.getY() - (from.y - LineRendererMath.HANG));
        hook.liftZ = (float) (best.getZ() - from.z);
        hook.liftStart = level.getGameTime();
        station.grip(dwellTicks(), (float) (cell.getY() - best.getY() - best.getBbHeight()), hook.liftX, hook.liftZ);
        sound(cell, SoundEvents.PISTON_EXTEND, 0.6F);
        best.discard();
    }

    private void kill(Hook hook, BlockPos cell) {
        ServerLevel server = (ServerLevel) level;
        daily.today(level.getDayTime());
        daily.processed();
        EntityType<?> type = hook.animal == null ? null : Butchering.typeOf(hook.animal).orElse(null);
        ItemStack carcass = type == null ? ItemStack.EMPTY : Butchering.carcassOf(server, type, hook.animal);
        hook.kind = CARCASS;
        hook.idle = 0;
        dirty = true;
        hook.stage = 0;
        hook.carcass = carcass;
        if (!carcass.isEmpty()) {
            hook.animal = null; // Butchercraft's carcass has its own looks and its own yield
        }
        Vec3 at = under(cell).add(0, -1.2, 0);
        server.sendParticles(ParticleTypes.DAMAGE_INDICATOR, at.x, at.y, at.z, 6, 0.2, 0.3, 0.2, 0.05);
        sound(cell, SoundEvents.PLAYER_ATTACK_STRONG, 0.8F);
    }

    /** Whether this tool does the next thing the carcass needs. */
    private boolean fits(Hook hook, ItemStack tool) {
        if (tool.isEmpty()) {
            return false;
        }
        if (hook.carcass.isEmpty()) {
            return Butchering.isBlade(tool);
        }
        List<Butchering.Step> steps = Butchering.steps(level, hook.carcass);
        return hook.stage < steps.size() && steps.get(hook.stage).tool().test(tool);
    }

    /** One stop at an arm: the step its tool is for, and the next ones too when they want the same tool (six plucks of a chicken). */
    private void cut(Hook hook, BlockPos cell, LineStationBlockEntity station) {
        net.minecraft.world.item.Item what = hook.carcass.getItem();
        int done = 0;
        do {
            cutOnce(hook, cell, station);
        } while (++done < 12 && !station.blocked() && hook.kind == CARCASS && !hook.carcass.isEmpty() && hook.carcass.getItem() == what && fits(hook, station.tool()));
    }

    private void cutOnce(Hook hook, BlockPos cell, LineStationBlockEntity station) {
        ServerLevel server = (ServerLevel) level;
        ItemStack tool = station.tool().copy();
        hook.idle = 0;
        dirty = true;
        List<ItemStack> yield;
        boolean wears = true;
        if (hook.carcass.isEmpty()) {
            yield = hook.animal == null ? List.of() : Butchering.plainDrops(server, hook.animal, under(cell).add(0, -1, 0));
            hook.clear();
        } else {
            List<Butchering.Step> steps = Butchering.steps(level, hook.carcass);
            Butchering.Step step = steps.get(hook.stage);
            yield = Butchering.roll(server, step.loot());
            wears = step.wearsTool();
            if (++hook.stage >= steps.size()) {
                hook.clear();
            }
            // A hide that came off goes round the line itself, when the line has the arms for it: scraped, then cut to leather.
            List<ItemStack> down = new ArrayList<>();
            for (ItemStack stack : yield) {
                while (!stack.isEmpty() && waiting.size() < MAX_WAITING && canWork(stack)) {
                    waiting.add(stack.split(1));
                }
                if (!stack.isEmpty()) {
                    down.add(stack);
                }
            }
            yield = down;
            hang(hook);
        }
        if (wears) {
            if (!tool.isDamageableItem()) {
                tool.shrink(1); // a bucket: it comes back full, among what the step gives
            } else if (tool.hurt(1, level.random, null)) {
                tool.shrink(1);
                sound(cell, SoundEvents.ITEM_BREAK, 0.8F);
            }
            station.setTool(tool);
        }
        daily.today(level.getDayTime());
        yield.forEach(daily::produced);
        deliver(station, yield);
    }

    /** What is straight below a station to take what comes off: the first block entity within 8 that holds items or fluid. */
    @Nullable
    static BlockEntity receiver(Level level, BlockPos cell) {
        for (int down = 1; down <= 8; down++) {
            BlockEntity be = level.getBlockEntity(cell.below(down));
            if (be != null && !(be instanceof LineStationBlockEntity) && !(be instanceof LineMotorBlockEntity)
                    && (be.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).isPresent() || be.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP).isPresent())) {
                return be;
            }
        }
        return null;
    }

    /** Commit only the accepted portion. A retry uses the remainder, never another loot roll or tool use. */
    static void deliver(LineStationBlockEntity station, List<ItemStack> stacks) {
        Level level = station.getLevel();
        BlockPos cell = station.getBlockPos();
        BlockEntity below = receiver(level, cell);
        IItemHandler into = below == null ? null : below.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElse(null);
        var tank = below == null ? null : below.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP).orElse(null);
        BlockPos dropAt = below == null ? cell.below(3) : below.getBlockPos().above();
        var mode = FeederConfig.LINE_OVERFLOW.get();
        boolean hold = mode == FeederConfig.LineOverflow.STRICT
                || mode == FeederConfig.LineOverflow.SMART && (below != null || station.blocked());
        boolean progress = false;
        List<ItemStack> remaining = new ArrayList<>();
        for (ItemStack stack : stacks) {
            if (stack.isEmpty()) continue;
            if (below != null && (tank != null || below instanceof TrashCanBlockEntity)) {
                ItemStack back = pour(stack, tank, station, below);
                if (back != null) {
                    progress = true;
                    ItemStack left = station.giveBack(back);
                    if (!left.isEmpty()) {
                        Containers.dropItemStack(level, cell.getX() + 0.5, cell.getY() - 1, cell.getZ() + 0.5, left);
                    }
                    continue;
                }
            }
            int count = stack.getCount();
            ItemStack left = into == null ? stack : ItemHandlerHelper.insertItemStacked(into, stack, false);
            if (left.getCount() < count) {
                station.received(below, stack, FluidStack.EMPTY);
                progress = true;
            }
            if (!left.isEmpty()) {
                if (hold) remaining.add(left);
                else Containers.dropItemStack(level, dropAt.getX() + 0.5, dropAt.getY() + 0.2, dropAt.getZ() + 0.5, left);
            }
        }
        station.hold(remaining, progress);
    }

    /** The fluid a mod's bottle holds, by its name: {@code x_bottle} holds the fluid {@code x}. Null when it is no such bottle. */
    @Nullable
    private static net.minecraft.world.level.material.Fluid bottled(ItemStack stack) {
        net.minecraft.resources.ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null || id.getNamespace().equals("minecraft") || !id.getPath().endsWith("_bottle")) {
            return null;
        }
        net.minecraft.resources.ResourceLocation fluid = new net.minecraft.resources.ResourceLocation(id.getNamespace(), id.getPath().substring(0, id.getPath().length() - 7));
        return net.minecraftforge.registries.ForgeRegistries.FLUIDS.containsKey(fluid) ? net.minecraftforge.registries.ForgeRegistries.FLUIDS.getValue(fluid) : null;
    }

    /** Pours a full bucket into the tank, or away; returns the empty bucket, or null when it stays as it is. */
    @Nullable
    private static ItemStack pour(ItemStack stack, @Nullable net.minecraftforge.fluids.capability.IFluidHandler tank, LineStationBlockEntity station, BlockEntity below) {
        if (stack.getCount() != 1) {
            return null;
        }
        net.minecraftforge.fluids.FluidStack fluid = net.minecraftforge.fluids.FluidUtil.getFluidContained(stack).orElse(net.minecraftforge.fluids.FluidStack.EMPTY);
        ItemStack empty = ItemStack.EMPTY;
        if (!fluid.isEmpty()) {
            var handler = net.minecraftforge.fluids.FluidUtil.getFluidHandler(stack.copy()).orElse(null);
            if (handler != null) {
                handler.drain(fluid, net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
                empty = handler.getContainer();
            }
        } else if (bottled(stack) != null) { // a bottle of blood, from the small animals: a quarter of a bucket
            fluid = new net.minecraftforge.fluids.FluidStack(bottled(stack), 250);
            empty = new ItemStack(net.minecraft.world.item.Items.GLASS_BOTTLE);
        } else if (stack.getItem() instanceof net.minecraft.world.item.BucketItem bucket && bucket.getFluid() != net.minecraft.world.level.material.Fluids.EMPTY) {
            // A mod's own bucket class does not get Forge's fluid handler; what it holds is known all the same.
            fluid = new net.minecraftforge.fluids.FluidStack(bucket.getFluid(), net.minecraftforge.fluids.FluidType.BUCKET_VOLUME);
            empty = stack.hasCraftingRemainingItem() ? stack.getCraftingRemainingItem() : new ItemStack(net.minecraft.world.item.Items.BUCKET);
        }
        if (fluid.isEmpty() || empty.isEmpty()) {
            return null;
        }
        if (tank != null) {
            if (tank.fill(fluid, net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE) < fluid.getAmount()) {
                return null; // the tank is full: the bucket stays full, and goes the way of everything else
            }
            tank.fill(fluid, net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
        }
        station.received(below, ItemStack.EMPTY, fluid);
        return empty;
    }

    private void sound(BlockPos at, SoundEvent sound, float volume) {
        FactorySounds.play(level, at, sound, volume, 0.9F + level.random.nextFloat() * 0.2F, 5);
    }

    // ---- hooks on and off -------------------------------------------------------------------------------

    /** Hangs a hook in the cell that was clicked. Returns why not, or null when it is on. */
    @Nullable
    public Component addHook(BlockPos clicked) {
        rescan();
        if (status != Status.OK) {
            return statusLine();
        }
        int cell = path.indexOf(clicked);
        if (cell < 0) {
            return statusLine();
        }
        if (hookAt(cell) != null) {
            return Component.translatable("message.autofeeder.line.cell_taken").withStyle(ChatFormatting.RED);
        }
        Hook hook = new Hook();
        hook.slot = Math.floorMod(cell - step, path.size());
        hooks.add(hook);
        if (!moving && !pending) {
            phaseStart = level.getGameTime();
            arrive();
            if (!pending && FeederConfig.LINE_SKIP_IDLE.get()) {
                phaseStart -= dwellTicks(); // allow the first idle cell to leave on the next motor poll
            }
        }
        sync();
        return null;
    }

    /** Takes one hook off, an empty one if there is one; what hangs on it comes down. */
    public boolean takeHook() {
        if (hooks.isEmpty()) {
            return false;
        }
        Hook pick = hooks.get(hooks.size() - 1);
        for (Hook hook : hooks) {
            if (hook.kind == EMPTY) {
                pick = hook;
            }
        }
        release(pick);
        hooks.remove(pick);
        sync();
        return true;
    }

    /** The motor is being removed: hooks and whatever hangs on them come down. */
    public void dropEverything() {
        for (Hook hook : hooks) {
            release(hook);
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY(), worldPosition.getZ() + 0.5, new ItemStack(ModRegistry.LINE_HOOK.get()));
        }
        hooks.clear();
        for (ItemStack hide : waiting) {
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() - 1, worldPosition.getZ() + 0.5, hide);
        }
        waiting.clear();
    }

    private void release(Hook hook) {
        if (hook.kind == EMPTY || path.isEmpty() || !(level instanceof ServerLevel server)) {
            return;
        }
        BlockPos cell = path.get(cellOf(hook));
        BlockPos floor = cell.below();
        for (int i = 0; i < 8 && level.getBlockState(floor.below()).getCollisionShape(level, floor.below()).isEmpty(); i++) {
            floor = floor.below();
        }
        Vec3 at = Vec3.atBottomCenterOf(floor);
        if (hook.kind == LIVE && hook.animal != null) {
            Entity entity = EntityType.loadEntityRecursive(hook.animal, server, e -> e);
            if (entity != null) {
                entity.moveTo(at.x, at.y, at.z, entity.getYRot(), 0);
                server.addFreshEntity(entity);
            }
        } else if (!hook.carcass.isEmpty()) {
            Containers.dropItemStack(level, at.x, at.y, at.z, hook.carcass);
        } else if (hook.animal != null) {
            for (ItemStack stack : Butchering.plainDrops(server, hook.animal, at)) {
                Containers.dropItemStack(level, at.x, at.y, at.z, stack);
            }
        }
        hook.clear();
    }

    // ---- for drawing ------------------------------------------------------------------------------------

    /** How far the chain is through its move to the next cell: 1 while it stands. */
    public float moved(float partialTick) {
        if (!moving || level == null) {
            return 1;
        }
        return Mth.clamp((level.getGameTime() - phaseStart + partialTick) / moveTicks(), 0, 1);
    }

    /** The underside of the rail where this hook is right now, and in {@code heading[0]} which way it travels. */
    @Nullable
    public Vec3 place(Hook hook, float partialTick, Direction[] heading) {
        int n = path.size();
        if (n < 2) {
            return null;
        }
        int cell = cellOf(hook);
        BlockPos to = path.get(cell), from = path.get(Math.floorMod(cell - 1, n));
        Direction d = Direction.fromDelta(to.getX() - from.getX(), 0, to.getZ() - from.getZ());
        heading[0] = d == null ? Direction.NORTH : d;
        float f = moved(partialTick);
        f = f * f * (3 - 2 * f); // eases out of one stop and into the next
        return under(from).lerp(under(to), f);
    }

    // ---- telling the player -----------------------------------------------------------------------------

    /** One line of what a console shows: 0 fine, 1 worth a look, 2 the line cannot do its work. */
    public record Row(int level, ItemStack icon, Component text) {
    }

    /** Everything about this line that somebody running it wants to know: what is wrong first, then every station in turn. */
    public List<Row> report() {
        List<Row> out = new ArrayList<>();
        ItemStack self = new ItemStack(ModRegistry.LINE_MOTOR_ITEM.get());
        if (level != null && !level.isClientSide) {
            rescan(); // what the console says is how the loop is now, not how it was when the line last moved
        }
        if (status != Status.OK) {
            out.add(new Row(2, self, statusLine()));
            return out;
        }
        daily.today(level.getDayTime());
        out.add(new Row(0, self, daily.row()));
        if (stockReached()) {
            out.add(new Row(0, new ItemStack(ModRegistry.LINE_FRIDGE.get()), Component.translatable("report.autofeeder.stock_hold")));
        }
        if (hooks.isEmpty()) {
            out.add(new Row(2, new ItemStack(ModRegistry.LINE_HOOK.get()), Component.translatable("info.autofeeder.line.no_hooks")));
        }
        if (halted) {
            out.add(new Row(1, new ItemStack(net.minecraft.world.item.Items.LEVER), Component.translatable("info.autofeeder.line.halted")));
        } else if (level.hasNeighborSignal(worldPosition)) {
            out.add(new Row(1, new ItemStack(net.minecraft.world.item.Items.REDSTONE), Component.translatable("info.autofeeder.line.stopped")));
        }
        for (Order order : orders) {
            Component name = order.sample.getHoverName();
            out.add(new Row(order.known ? 0 : 1, order.sample.copy(), !order.known
                    ? Component.translatable(order.producing ? "report.autofeeder.order_unknown_on" : "report.autofeeder.order_unknown_off", name)
                    : Component.translatable(order.producing ? "report.autofeeder.order_on" : "report.autofeeder.order_off", name, order.count, order.low, order.high)));
        }
        if (ordersMet()) {
            out.add(new Row(0, new ItemStack(net.minecraft.world.item.Items.CHEST), Component.translatable("report.autofeeder.orders_met")));
        }
        if (clearing && !halted) {
            int left = inWork();
            out.add(new Row(1, new ItemStack(net.minecraft.world.item.Items.HOPPER), left == 0 ? Component.translatable("report.autofeeder.cleared") : Component.translatable("report.autofeeder.clearing", left)));
        }
        boolean grabber = false, blade = false;
        List<Row> stations = new ArrayList<>();
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        int number = 0;
        for (BlockPos cell : path) {
            if (!(level.getBlockState(cell).getBlock() instanceof LineBlock line) || !(level.getBlockEntity(cell) instanceof LineStationBlockEntity station)) {
                continue;
            }
            number++;
            Component name = line.getName();
            ItemStack icon = new ItemStack(line);
            int worry = 0;
            Component state = Component.translatable("report.autofeeder.ok");
            switch (line.kind()) {
                case GRABBER -> grabber = true;
                case BLADE -> blade = true;
                case ARM -> {
                    ItemStack tool = station.tool();
                    BlockEntity below = receiver(level, cell);
                    boolean wear = false;
                    if (station.blocked()) {
                        worry = 2;
                        state = Component.translatable("info.autofeeder.line.blocked");
                    } else if (tool.isEmpty()) {
                        worry = 2;
                        state = Component.translatable("report.autofeeder.arm_empty");
                    } else {
                        icon = tool.copy();
                        name = Component.translatable("report.autofeeder.arm_with", tool.getHoverName());
                        IItemHandler into = below == null ? null : below.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElse(null);
                        boolean room = into == null;
                        for (int i = 0; into != null && i < into.getSlots() && !room; i++) { // an empty slot, or a pile that is not full yet
                            ItemStack there = into.getStackInSlot(i);
                            room = there.isEmpty() || there.getCount() < Math.min(into.getSlotLimit(i), there.getMaxStackSize());
                        }
                        var fluids = below == null ? null : below.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP).orElse(null);
                        if (into == null && fluids != null) { // a tank: full when it takes no more of what it holds
                            net.minecraftforge.fluids.FluidStack inside = fluids.getTanks() == 0 ? net.minecraftforge.fluids.FluidStack.EMPTY : fluids.getFluidInTank(0);
                            room = inside.isEmpty() || fluids.fill(new net.minecraftforge.fluids.FluidStack(inside, 1000), net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE) >= 1000;
                        }
                        if (below == null) {
                            worry = 1;
                            state = Component.translatable("report.autofeeder.no_container");
                        } else if (!room && !(below instanceof TrashCanBlockEntity)) {
                            worry = 2;
                            state = Component.translatable("report.autofeeder.container_full");
                        } else if (tool.isDamageableItem() && tool.getMaxDamage() - tool.getDamageValue() <= Math.max(3, tool.getMaxDamage() / 10)) {
                            worry = 1;
                            wear = true;
                            state = Component.translatable("report.autofeeder.tool_worn", tool.getMaxDamage() - tool.getDamageValue());
                        } else if (!tool.isDamageableItem() && tool.getCount() <= 2) {
                            worry = 1;
                            wear = true;
                            state = Component.translatable("report.autofeeder.tool_few", tool.getCount());
                        }
                        if (station.spares() > 0) { // the box above the arm has the next one ready
                            worry = wear ? 0 : worry;
                            state = Component.translatable("report.autofeeder.with_spares", state, station.spares());
                        }
                    }
                }
                default -> {
                }
            }
            stations.add(new Row(worry, icon, Component.translatable("report.autofeeder.station", number, name, state)));
            if (line.kind() == LineBlock.Kind.ARM) {
                downstream(cell, number, seen, stations);
            }
        }
        if (!grabber) {
            out.add(new Row(2, new ItemStack(ModRegistry.LINE_GRABBER_ITEM.get()), Component.translatable("report.autofeeder.no_grabber")));
        }
        if (!blade) {
            out.add(new Row(2, new ItemStack(ModRegistry.LINE_BLADE_ITEM.get()), Component.translatable("report.autofeeder.no_blade")));
        }
        if (!waiting.isEmpty()) {
            out.add(new Row(0, waiting.get(0).copy(), Component.translatable("report.autofeeder.hides_waiting", waiting.size())));
        }
        // What has gone a whole loop with nothing done to it will go round for ever: say what it is waiting for.
        java.util.Set<String> said = new java.util.HashSet<>();
        for (Hook hook : hooks) {
            if (hook.kind == EMPTY || hook.idle <= path.size()) {
                continue;
            }
            Row row;
            if (hook.kind == LIVE) {
                row = blade ? null : new Row(2, new ItemStack(ModRegistry.LINE_BLADE_ITEM.get()), Component.translatable("report.autofeeder.stuck_live"));
            } else if (hook.carcass.isEmpty()) {
                row = new Row(2, new ItemStack(net.minecraft.world.item.Items.IRON_SWORD), Component.translatable("report.autofeeder.stuck_plain"));
            } else {
                List<Butchering.Step> steps = Butchering.steps(level, hook.carcass);
                ItemStack[] wanted = hook.stage < steps.size() ? steps.get(hook.stage).tool().getItems() : new ItemStack[0];
                ItemStack tool = wanted.length == 0 ? ItemStack.EMPTY : wanted[0];
                row = new Row(2, tool, Component.translatable("report.autofeeder.stuck_carcass", hook.carcass.getHoverName(), tool.getHoverName()));
            }
            if (row != null && said.add(row.text().getString())) {
                out.add(row);
            }
        }
        stations.sort(java.util.Comparator.comparingInt((Row row) -> -row.level())); // what needs somebody first; the sort keeps the order of the line otherwise
        out.addAll(stations);
        return out;
    }

    /** No more hoppers, belts and sorters than this are followed from the arms of one line. */
    private static final int MAX_DOWNSTREAM = 512;

    /**
     * Follows the goods from under an arm: its hopper, the belts, the sorters, as far as they are joined and loaded.
     * Each that has stood blocked for a while gets a row saying where it is and what it waits for. A conveyor two
     * arms feed is told of once.
     */
    private void downstream(BlockPos cell, int number, java.util.Set<BlockPos> seen, List<Row> rows) {
        BlockEntity first = receiver(level, cell);
        // A collection tank may feed a bottler through the bottom of the column.
        if (first instanceof LineTankBlockEntity) {
            BlockPos at = first.getBlockPos();
            while (level.getBlockEntity(at) instanceof LineTankBlockEntity) at = at.below();
            first = level.getBlockEntity(at);
        }
        if (!(first instanceof Conveyor)) {
            return;
        }
        java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
        todo.add(first.getBlockPos());
        while (!todo.isEmpty() && seen.size() < MAX_DOWNSTREAM) {
            BlockPos at = todo.poll();
            if (!level.isLoaded(at) || !(level.getBlockEntity(at) instanceof Conveyor conveyor) || !seen.add(at)) {
                continue;
            }
            Component trouble = conveyor.trouble();
            if (trouble != null) {
                rows.add(new Row(conveyor.worry(), new ItemStack(level.getBlockState(at).getBlock()), Component.translatable("report.autofeeder.downstream", number, trouble)));
            }
            todo.addAll(conveyor.outlets());
        }
    }

    public Component title() {
        return status != Status.OK ? statusLine() : Component.translatable("info.autofeeder.line.cells", path.size(), hooks.size());
    }

    Component statusLine() {
        return Component.translatable("info.autofeeder.line.status." + status.name().toLowerCase(java.util.Locale.ROOT))
                .withStyle(status == Status.OK ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    public Component summary() {
        return status != Status.OK ? statusLine() : Component.translatable("message.autofeeder.line.summary", path.size(), hooks.size());
    }

    @Override
    public List<Component> describe() {
        List<Component> out = new ArrayList<>();
        out.add(statusLine());
        if (status == Status.OK) {
            int live = 0, carcasses = 0;
            for (Hook hook : hooks) {
                live += hook.kind == LIVE ? 1 : 0;
                carcasses += hook.kind == CARCASS ? 1 : 0;
            }
            out.add(Component.translatable("info.autofeeder.line.cells", path.size(), hooks.size()));
            out.add(Component.translatable("info.autofeeder.line.load", live, carcasses).withStyle(ChatFormatting.GRAY));
            if (hooks.isEmpty()) {
                out.add(Component.translatable("info.autofeeder.line.no_hooks").withStyle(ChatFormatting.RED));
            } else if (halted) {
                out.add(Component.translatable("info.autofeeder.line.halted").withStyle(ChatFormatting.RED));
            } else if (level != null && level.hasNeighborSignal(worldPosition)) {
                out.add(Component.translatable("info.autofeeder.line.stopped").withStyle(ChatFormatting.RED));
            } else if (clearing) {
                out.add(Component.translatable(inWork() == 0 ? "report.autofeeder.cleared" : "report.autofeeder.clearing", inWork()).withStyle(ChatFormatting.YELLOW));
            }
        }
        out.add(Component.translatable("info.autofeeder.line.motor_hint").withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    // ---- saving and sending -----------------------------------------------------------------------------

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Production", daily.save());
        tag.putInt("Heading", heading.get2DDataValue());
        tag.putInt("Status", status.ordinal());
        tag.putInt("Step", step);
        tag.putBoolean("Moving", moving);
        tag.putBoolean("Halted", halted);
        tag.putBoolean("Clearing", clearing);
        ListTag kept = new ListTag();
        for (Order order : orders) {
            kept.add(order.save());
        }
        tag.put("Orders", kept);
        tag.putBoolean("FloorHeld", floorHeld);
        tag.putBoolean("Pending", pending);
        tag.putLong("PhaseStart", phaseStart);
        tag.putLongArray("Path", path.stream().mapToLong(BlockPos::asLong).toArray());
        ListTag list = new ListTag();
        for (Hook hook : hooks) {
            list.add(hook.save());
        }
        tag.put("Hooks", list);
        ListTag hides = new ListTag();
        for (ItemStack hide : waiting) {
            hides.add(hide.save(new CompoundTag()));
        }
        tag.put("Waiting", hides);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Production")) daily.load(tag.getCompound("Production"));
        heading = Direction.from2DDataValue(tag.getInt("Heading"));
        status = Status.values()[Mth.clamp(tag.getInt("Status"), 0, Status.values().length - 1)];
        step = tag.getInt("Step");
        moving = tag.getBoolean("Moving");
        halted = tag.getBoolean("Halted");
        clearing = tag.getBoolean("Clearing");
        orders.clear();
        ListTag kept = tag.getList("Orders", Tag.TAG_COMPOUND);
        for (int i = 0; i < kept.size() && i < LineDemand.MAX; i++) {
            Order order = Order.load(kept.getCompound(i));
            if (!order.sample.isEmpty()) {
                orders.add(order);
            }
        }
        // a line stopped at a console before the floor followed the switch: the floor stands with it from now on
        floorHeld = halted && (!tag.contains("FloorHeld") || tag.getBoolean("FloorHeld"));
        pending = tag.getBoolean("Pending");
        phaseStart = tag.getLong("PhaseStart");
        List<BlockPos> cells = new ArrayList<>();
        for (long packed : tag.getLongArray("Path")) {
            cells.add(BlockPos.of(packed));
        }
        path = cells;
        bounds = null;
        List<Hook> before = new ArrayList<>(hooks);
        hooks.clear();
        waiting.clear();
        ListTag hides = tag.getList("Waiting", Tag.TAG_COMPOUND);
        for (int i = 0; i < hides.size(); i++) {
            ItemStack hide = ItemStack.of(hides.getCompound(i));
            if (!hide.isEmpty()) {
                waiting.add(hide);
            }
        }
        ListTag list = tag.getList("Hooks", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            Hook hook = Hook.load(list.getCompound(i));
            for (Hook old : before) { // the same animal on the same hook: keep the one already made for drawing
                if (old.slot == hook.slot && old.shown != null && old.animal != null && old.animal.equals(hook.animal)) {
                    hook.shown = old.shown;
                }
            }
            hooks.add(hook);
        }
    }

    /** Of a saved animal, what a client does not need to draw it: most of the bytes. */
    private static final String[] NOT_FOR_DRAWING = {"Attributes", "Brain", "ForgeCaps", "ForgeData", "ActiveEffects", "HandItems", "ArmorItems",
            "HandDropChances", "ArmorDropChances", "Motion", "Pos", "Rotation", "UUID", "Leash", "DeathLootTable", "Passengers", "Tags"};

    @Override
    public @NotNull CompoundTag getUpdateTag() {
        CompoundTag tag = saveWithoutMetadata();
        ListTag list = tag.getList("Hooks", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag hook = list.getCompound(i);
            hook.remove("Idle");
            if (hook.contains("Animal")) {
                CompoundTag animal = hook.getCompound("Animal");
                for (String key : NOT_FOR_DRAWING) {
                    animal.remove(key);
                }
            }
        }
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AABB getRenderBoundingBox() {
        if (bounds == null) { // the hooks are drawn from here, wherever on the loop they are: the loop, and what hangs below it
            AABB box = new AABB(worldPosition);
            for (BlockPos cell : path) {
                box = box.minmax(new AABB(cell));
            }
            bounds = box.inflate(2, 0, 2).expandTowards(0, -8, 0);
        }
        return bounds;
    }

    /** Shared by the server (where the animal rises from) and the renderer. */
    public static final class LineRendererMath {
        /** From the underside of the rail down to the point things hang from: the length of the chain. */
        public static final double HANG = 0.5;

        private LineRendererMath() {
        }
    }
}
