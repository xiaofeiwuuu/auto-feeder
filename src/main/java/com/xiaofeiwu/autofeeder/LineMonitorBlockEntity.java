package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.level.Level;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.WeakHashMap;

/**
 * Counts the animals in a box around it, kind by kind, once a second. A grabber that stands inside the box no longer
 * counts the stock of its own pen: it asks the monitor, which answers for the whole box, with a number to keep that
 * is set per kind and kinds that are not to be taken at all. With leading on, animals there are too many of are
 * walked under the nearest grabber instead of waiting until they stray there.
 */
public class LineMonitorBlockEntity extends BlockEntity implements InfoSource {

    public static final int[] RANGES = {8, 16, 24, 32};
    /** How far up and down the box goes: the grabbers hang some blocks over the ground the monitor stands on. */
    public static final int HEIGHT = 8;
    /** An animal is not walked further than this to a grabber. */
    private static final int LEAD_REACH = 64;
    private static final int LEAD_AT_ONCE = 3;
    private static final Map<Level, Set<BlockPos>> MONITORS = new WeakHashMap<>();

    /** One kind of animal in the box, as the screen shows it. */
    public record Herd(EntityType<?> type, int adults, int young, int keep, boolean held, int gate, @Nullable BlockPos gateAt, int why) {
        /** More adults than are kept: what could go. */
        public int spare() {
            return held ? 0 : Math.max(0, adults - keep);
        }

        /** What a grabber takes as things stand: the spare, unless they wait for something. */
        public int takeable() {
            return why == GO ? spare() : 0;
        }

        /** What the spare wait for, as the end of a translation key; null when they wait for nothing. */
        @Nullable
        public String waitsFor() {
            return spare() <= 0 || why == GO ? null : why == NO_GRABBER ? "no_grabber" : why == GATE_GONE ? "gate_gone"
                    : LineMotorBlockEntity.Hold.values()[Mth.clamp(why - LINE, 1, LineMotorBlockEntity.Hold.values().length - 1)].name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Why the spare of a kind are not taken: nothing in the way, no grabber here, theirs is gone, or 10 + what their line says. */
    public static final int GO = 0, NO_GRABBER = 3, GATE_GONE = 4, LINE = 10;

    private int range = 16;
    private boolean lead = true;
    /** Whether fence gates and doors in the range open for the animals that are led, and shut behind them. */
    private boolean doors = true;
    /** An animal on its way to a grabber: until when, and the shut gates its way goes through. */
    private static final class Led {
        long until;
        Set<BlockPos> gates = Set.of();
    }

    private final Map<Animal, Led> led = new WeakHashMap<>();
    /**
     * Looks for a way as if the gates this monitor may open stood open. Nothing in the world is touched for it: the
     * gate itself only opens when the animal has come to it.
     */
    private final WalkNodeEvaluator through = new WalkNodeEvaluator() {
        @Override
        public BlockPathTypes getBlockPathType(BlockGetter world, int x, int y, int z) {
            if (doors) {
                BlockState state = world.getBlockState(new BlockPos(x, y, z));
                if (opensFor(state)) {
                    boolean top = state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER;
                    return top ? BlockPathTypes.OPEN : BlockPathTypes.WALKABLE;
                }
            }
            return super.getBlockPathType(world, x, y, z);
        }
    };
    private final PathFinder finder = new PathFinder(through, (LEAD_REACH + 16) * 16);
    /** What this monitor has opened and has to shut again. */
    private final Set<BlockPos> opened = new HashSet<>();
    private final Map<ResourceLocation, Integer> keep = new TreeMap<>();
    private final Set<ResourceLocation> held = new HashSet<>();
    /** The grabber a kind is sent to, and the only one that takes it; a kind that is not in here goes to the nearest. */
    private final Map<ResourceLocation, BlockPos> gate = new TreeMap<>();
    private List<Herd> herds = List.of();
    private int grabbers;
    private CompoundTag sent = new CompoundTag();

    public LineMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.LINE_MONITOR_BE.get(), pos, state);
    }

    public int range() {
        return range;
    }

    public boolean lead() {
        return lead;
    }

    public boolean doors() {
        return doors;
    }

    public List<Herd> herds() {
        return herds;
    }

    public int grabbers() {
        return grabbers;
    }

    private AABB box() {
        return new AABB(worldPosition).inflate(range, HEIGHT, range);
    }

    private boolean covers(BlockPos pos) {
        return Math.abs(pos.getX() - worldPosition.getX()) <= range && Math.abs(pos.getZ() - worldPosition.getZ()) <= range
                && Math.abs(pos.getY() - worldPosition.getY()) <= HEIGHT;
    }

    /**
     * The one monitor a place belongs to: the nearest whose box it lies in, and of two that are equally near always
     * the same one. A grabber answers to the monitor it belongs to, an animal is counted and led by the monitor it
     * stands with, so two monitors whose boxes overlap never count or take the same animal. Null when there is none.
     */
    @Nullable
    public static LineMonitorBlockEntity owner(Level level, BlockPos place) {
        LineMonitorBlockEntity best = null;
        for (BlockPos at : MONITORS.getOrDefault(level, Set.of())) {
            if (level.isLoaded(at) && level.getBlockEntity(at) instanceof LineMonitorBlockEntity monitor && monitor.covers(place)
                    && (best == null || nearer(at, best.worldPosition, place))) {
                best = monitor;
            }
        }
        return best;
    }

    /** Whether a is nearer to the place than b; of two that are equally near, the one with the lower position. */
    static boolean nearer(BlockPos a, BlockPos b, BlockPos place) {
        double da = a.distSqr(place), db = b.distSqr(place);
        return da < db || da == db && a.asLong() < b.asLong();
    }

    @Nullable
    public static LineMonitorBlockEntity covering(Level level, BlockPos grabber) {
        return owner(level, grabber);
    }

    private boolean owns(BlockPos place) {
        return owner(level, place) == this;
    }

    private static ResourceLocation id(EntityType<?> type) {
        return ForgeRegistries.ENTITY_TYPES.getKey(type);
    }

    public int keepOf(EntityType<?> type) {
        return keep.getOrDefault(id(type), FeederConfig.LINE_KEEP.get());
    }

    private List<Animal> adults(EntityType<?> type) {
        return level.getEntitiesOfClass(Animal.class, box(), a -> a.isAlive() && !a.isBaby() && a.getType() == type && !LineMotorBlockEntity.spared(a) && owns(a.blockPosition()));
    }

    /** Whether a grabber may take this animal now: its kind is not held back, and there are more adults than are kept. Counted afresh. */
    public boolean spares(Animal animal, BlockPos grabber) {
        if (!owns(animal.blockPosition())) {
            return false; // it stands with another monitor's herd
        }
        BlockPos its = gate.get(id(animal.getType()));
        if (its != null && !its.equals(grabber)) {
            // this kind has a grabber of its own, and it is another one. That holds while that grabber is gone or
            // stands still as well: the kind waits for it, and nothing else takes it
            return false;
        }
        return !held.contains(id(animal.getType())) && adults(animal.getType()).size() > keepOf(animal.getType());
    }

    // --------------------------------------------------------------------------------------------- what the screen asks

    public void nextRange() {
        int i = 0;
        while (i < RANGES.length && RANGES[i] != range) i++;
        range = RANGES[(i + 1) % RANGES.length];
        scan();
    }

    public void toggleLead() {
        lead = !lead;
        scan();
    }

    public void toggleDoors() {
        doors = !doors;
        scan();
    }

    public void changeKeep(EntityType<?> type, int by) {
        keep.put(id(type), Math.max(0, Math.min(999, keepOf(type) + by)));
        scan();
    }

    /** On to the next grabber in range for this kind; after the last one, back to "the nearest". */
    public void nextGate(EntityType<?> type) {
        List<BlockPos> cells = grabberCells();
        int next = cells.indexOf(gate.get(id(type))) + 1;
        if (next >= cells.size()) {
            gate.remove(id(type));
        } else {
            gate.put(id(type), cells.get(next));
        }
        scan();
    }

    public void toggleHeld(EntityType<?> type) {
        if (!held.remove(id(type))) {
            held.add(id(type));
        }
        scan();
    }

    // ----------------------------------------------------------------------------------------------------- the work

    void serverTick() {
        long now = level.getGameTime() + worldPosition.asLong();
        if (now % 20 == 0) {
            scan();
        }
        if (lead && now % 40 == 0) {
            walkTheSpare();
        }
        if (now % 5 == 0 && (!led.isEmpty() || !opened.isEmpty())) {
            tendTheDoors();
        }
    }

    private void scan() {
        if (level == null || level.isClientSide) {
            return;
        }
        Map<ResourceLocation, int[]> seen = new TreeMap<>();
        for (Animal animal : level.getEntitiesOfClass(Animal.class, box(), a -> a.isAlive() && !LineMotorBlockEntity.spared(a) && owns(a.blockPosition()))) {
            seen.computeIfAbsent(id(animal.getType()), k -> new int[2])[animal.isBaby() ? 1 : 0]++;
        }
        for (ResourceLocation set : keep.keySet()) seen.computeIfAbsent(set, k -> new int[2]);
        for (ResourceLocation set : held) seen.computeIfAbsent(set, k -> new int[2]);
        for (ResourceLocation set : gate.keySet()) seen.computeIfAbsent(set, k -> new int[2]);
        Map<BlockPos, LineMotorBlockEntity.Hold> holds = grabberHolds();
        List<BlockPos> cells = new ArrayList<>(holds.keySet());
        List<Herd> list = new ArrayList<>();
        for (Map.Entry<ResourceLocation, int[]> entry : seen.entrySet()) {
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(entry.getKey());
            if (type != null) {
                BlockPos its = gate.get(entry.getKey());
                int why;
                if (cells.isEmpty()) {
                    why = NO_GRABBER;
                } else if (its != null) {
                    why = !cells.contains(its) ? GATE_GONE : holds.get(its) == LineMotorBlockEntity.Hold.NONE ? GO : LINE + holds.get(its).ordinal();
                } else { // the nearest that takes anything; when none does, what the nearest of all says
                    why = holds.containsValue(LineMotorBlockEntity.Hold.NONE) ? GO : LINE + holds.get(cells.get(0)).ordinal();
                }
                list.add(new Herd(type, entry.getValue()[0], entry.getValue()[1], keepOf(type), held.contains(entry.getKey()), its == null ? 0 : cells.contains(its) ? cells.indexOf(its) + 1 : -1, its, why));
            }
        }
        herds = list;
        grabbers = cells.size();
        CompoundTag state = new CompoundTag();
        write(state);
        if (!state.equals(sent)) {
            sent = state;
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** The grabbers of whole lines that belong to this monitor, the nearest first, and why each takes nothing just now. */
    private Map<BlockPos, LineMotorBlockEntity.Hold> grabberHolds() {
        Map<BlockPos, LineMotorBlockEntity.Hold> found = new java.util.HashMap<>();
        for (LineMotorBlockEntity motor : LineMotorBlockEntity.within(level, worldPosition, range + 64)) {
            LineMotorBlockEntity.Hold hold = null;
            for (BlockPos cell : motor.grabbers()) {
                if (owns(cell)) {
                    if (hold == null) {
                        hold = motor.hold();
                    }
                    found.put(cell, hold);
                }
            }
        }
        // always in the same order, so that "grabber 2" stays the same grabber
        List<BlockPos> order = new ArrayList<>(found.keySet());
        order.sort(Comparator.comparingDouble((BlockPos cell) -> cell.distSqr(worldPosition)).thenComparingLong(BlockPos::asLong));
        Map<BlockPos, LineMotorBlockEntity.Hold> out = new java.util.LinkedHashMap<>();
        for (BlockPos cell : order) {
            out.put(cell, found.get(cell));
        }
        return out;
    }

    private List<BlockPos> grabberCells() {
        return new ArrayList<>(grabberHolds().keySet());
    }

    /** Walks some of the animals there are too many of to the grabber of their kind, or to the one nearest to each. */
    private void walkTheSpare() {
        // only to grabbers whose line takes animals now: nothing is sent to crowd a gate before a line that stands,
        // runs out, or has its store full
        List<BlockPos> cells = new ArrayList<>();
        grabberHolds().forEach((cell, hold) -> {
            if (hold == LineMotorBlockEntity.Hold.NONE) {
                cells.add(cell);
            }
        });
        if (cells.isEmpty()) {
            return;
        }
        for (Herd herd : herds) {
            if (herd.spare() <= 0) {
                continue;
            }
            BlockPos only = gate.get(id(herd.type()));
            if (only != null && !cells.contains(only)) {
                continue; // its grabber is gone or takes nothing: the kind waits, it is not sent elsewhere
            }
            List<Animal> all = adults(herd.type());
            int spare = all.size() - keepOf(herd.type());
            // those nearest to a grabber go first: the ones that have the shortest way
            all.sort(Comparator.comparingDouble(a -> (only != null ? only : nearest(cells, a)).distSqr(a.blockPosition())));
            int sent = 0;
            for (Animal animal : all) {
                if (sent >= Math.min(spare, LEAD_AT_ONCE)) {
                    break;
                }
                BlockPos cell = only != null ? only : nearest(cells, animal);
                double dx = cell.getX() + 0.5 - animal.getX(), dz = cell.getZ() + 0.5 - animal.getZ();
                if (dx * dx + dz * dz > LEAD_REACH * LEAD_REACH) {
                    break;
                }
                sent++;
                if (dx * dx + dz * dz > 0.6 && !animal.isInLove()) {
                    walk(animal, floorUnder(cell));
                }
            }
        }
    }

    /** Sends one animal on its way, and notes the shut gates on it: those, and no others, open when it gets there. */
    private void walk(Animal animal, BlockPos to) {
        int far = LEAD_REACH + 24;
        BlockPos from = animal.blockPosition();
        PathNavigationRegion region = new PathNavigationRegion(level, from.offset(-far, -far, -far), from.offset(far, far, far));
        through.setCanPassDoors(true);
        through.setCanFloat(true);
        Path path = finder.findPath(region, animal, Set.of(to), LEAD_REACH + 16, 0, 1);
        if (path == null || !animal.getNavigation().moveTo(path, 1.1)) {
            return;
        }
        Led its = led.computeIfAbsent(animal, a -> new Led());
        its.until = level.getGameTime() + 60;
        Set<BlockPos> gates = new HashSet<>();
        for (int i = 0; i < path.getNodeCount(); i++) {
            BlockPos at = path.getNodePos(i);
            if (opensFor(level.getBlockState(at))) {
                gates.add(at);
            }
        }
        its.gates = gates;
    }

    private static boolean isWay(BlockState state) {
        return state.getBlock() instanceof FenceGateBlock || state.getBlock() instanceof DoorBlock;
    }

    /**
     * Whether this is a shut gate or door the monitor may open: one that a hand can open. A door that only redstone
     * opens is left to the redstone, and so is anything that stands open already.
     */
    private static boolean opensFor(BlockState state) {
        if (state.getBlock() instanceof DoorBlock door && !door.type().canOpenByHand()) {
            return false;
        }
        return isWay(state) && !state.getValue(BlockStateProperties.OPEN);
    }

    /** Opens the gates the led animals have come to, and shuts those they have left behind. */
    private void tendTheDoors() {
        long now = level.getGameTime();
        led.entrySet().removeIf(entry -> entry.getValue().until < now || !entry.getKey().isAlive());
        int before = opened.hashCode();
        if (doors && lead) {
            for (Map.Entry<Animal, Led> entry : led.entrySet()) {
                for (BlockPos at : entry.getValue().gates) {
                    BlockState state = level.getBlockState(at);
                    if (opensFor(state) && near(entry.getKey(), at, 1.8)) {
                        swing(at, state, true);
                        opened.add(at);
                    }
                }
            }
        }
        opened.removeIf(at -> {
            if (!level.isLoaded(at)) {
                return false; // it is seen to when it is there again
            }
            BlockState state = level.getBlockState(at);
            if (!isWay(state) || !state.getValue(BlockStateProperties.OPEN)) {
                return true; // somebody else has shut it, or taken it away
            }
            if (state.hasProperty(BlockStateProperties.POWERED) && state.getValue(BlockStateProperties.POWERED)) {
                return true; // redstone holds it open now: it is the redstone's to shut
            }
            if (doors && lead && ledNear(at, 2.2) || !level.getEntitiesOfClass(LivingEntity.class, new AABB(at)).isEmpty()) {
                return false; // nothing is shut on an animal, or on the player, that stands in it
            }
            swing(at, state, false);
            return true;
        });
        if (opened.hashCode() != before) {
            setChanged();
        }
    }

    /** Shuts at once whatever this monitor holds open: it is taken away. */
    void release() {
        if (level == null || level.isClientSide) {
            return;
        }
        for (BlockPos at : opened) {
            if (level.isLoaded(at)) {
                BlockState state = level.getBlockState(at);
                boolean powered = state.hasProperty(BlockStateProperties.POWERED) && state.getValue(BlockStateProperties.POWERED);
                if (isWay(state) && state.getValue(BlockStateProperties.OPEN) && !powered) {
                    swing(at, state, false);
                }
            }
        }
        opened.clear();
        led.clear();
    }

    /** What this monitor holds open at the moment. */
    public Set<BlockPos> opened() {
        return Set.copyOf(opened);
    }

    private static boolean near(Animal animal, BlockPos at, double within) {
        return animal.isAlive() && animal.distanceToSqr(at.getX() + 0.5, at.getY(), at.getZ() + 0.5) <= within * within;
    }

    private boolean ledNear(BlockPos at, double within) {
        for (Map.Entry<Animal, Led> entry : led.entrySet()) {
            if (entry.getValue().gates.contains(at) && near(entry.getKey(), at, within)) {
                return true;
            }
        }
        return false;
    }

    private void swing(BlockPos at, BlockState state, boolean open) {
        if (state.getBlock() instanceof DoorBlock door) {
            door.setOpen(null, level, state, at, open); // both halves, and its own sound
        } else {
            level.setBlock(at, state.setValue(BlockStateProperties.OPEN, open), Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
            level.playSound(null, at, open ? SoundEvents.FENCE_GATE_OPEN : SoundEvents.FENCE_GATE_CLOSE, SoundSource.BLOCKS, 1, level.random.nextFloat() * 0.1F + 0.9F);
        }
    }

    /** Where an animal stands that is right under this grabber: the way there may go down a step it cannot climb again. */
    private BlockPos floorUnder(BlockPos cell) {
        for (int down = 1; down <= 8; down++) {
            BlockPos at = cell.below(down);
            if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
                return at.above();
            }
        }
        return cell.below(5);
    }

    private static BlockPos nearest(List<BlockPos> cells, Animal animal) {
        BlockPos best = cells.get(0);
        for (BlockPos cell : cells) {
            if (flat(cell, animal) < flat(best, animal)) {
                best = cell;
            }
        }
        return best;
    }

    private static double flat(BlockPos cell, Animal animal) {
        double dx = cell.getX() + 0.5 - animal.getX(), dz = cell.getZ() + 0.5 - animal.getZ();
        return dx * dx + dz * dz;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            MONITORS.computeIfAbsent(level, l -> new HashSet<>()).add(worldPosition);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && !level.isClientSide) {
            Set<BlockPos> known = MONITORS.get(level);
            if (known != null) {
                known.remove(worldPosition);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ told and kept

    @Override
    public List<Component> describe() {
        List<Component> out = new ArrayList<>();
        int adults = 0, young = 0, spare = 0, waiting = 0;
        for (Herd herd : herds) {
            adults += herd.adults();
            young += herd.young();
            spare += herd.takeable();
            waiting += herd.spare() - herd.takeable();
        }
        out.add(Component.translatable("info.autofeeder.monitor.range", range, grabbers).withStyle(grabbers == 0 ? ChatFormatting.YELLOW : ChatFormatting.WHITE));
        out.add(Component.translatable("info.autofeeder.monitor.count", herds.size(), adults, young));
        if (spare > 0) {
            out.add(Component.translatable("info.autofeeder.monitor.spare", spare).withStyle(ChatFormatting.GREEN));
        }
        if (waiting > 0) {
            out.add(Component.translatable("info.autofeeder.monitor.waiting", waiting).withStyle(ChatFormatting.GOLD));
        }
        out.add(Component.translatable("info.autofeeder.monitor.hint").withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    private void write(CompoundTag tag) {
        tag.putInt("Range", range);
        tag.putBoolean("Lead", lead);
        tag.putBoolean("Doors", doors);
        tag.putInt("Grabbers", grabbers);
        ListTag list = new ListTag();
        for (Herd herd : herds) {
            CompoundTag entry = new CompoundTag();
            entry.putString("Type", id(herd.type()).toString());
            entry.putInt("Adults", herd.adults());
            entry.putInt("Young", herd.young());
            entry.putInt("Keep", herd.keep());
            entry.putBoolean("Held", herd.held());
            entry.putInt("Gate", herd.gate());
            entry.putInt("Why", herd.why());
            if (herd.gateAt() != null) entry.putLong("GateAt", herd.gateAt().asLong());
            list.add(entry);
        }
        tag.put("Herds", list);
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("Range", range);
        tag.putBoolean("Lead", lead);
        tag.putBoolean("Doors", doors);
        tag.putLongArray("Opened", opened.stream().mapToLong(BlockPos::asLong).toArray());
        CompoundTag kept = new CompoundTag();
        keep.forEach((type, n) -> kept.putInt(type.toString(), n));
        tag.put("Keep", kept);
        ListTag list = new ListTag();
        held.forEach(type -> list.add(net.minecraft.nbt.StringTag.valueOf(type.toString())));
        tag.put("Held", list);
        CompoundTag gates = new CompoundTag();
        gate.forEach((type, at) -> gates.putLong(type.toString(), at.asLong()));
        tag.put("Gate", gates);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Range")) {
            range = tag.getInt("Range");
            lead = tag.getBoolean("Lead");
            doors = !tag.contains("Doors") || tag.getBoolean("Doors");
        }
        if (tag.contains("Opened")) {
            opened.clear();
            for (long at : tag.getLongArray("Opened")) {
                opened.add(BlockPos.of(at));
            }
        }
        if (tag.contains("Keep")) {
            keep.clear();
            held.clear();
            CompoundTag kept = tag.getCompound("Keep");
            for (String key : kept.getAllKeys()) {
                ResourceLocation type = ResourceLocation.tryParse(key);
                if (type != null) keep.put(type, kept.getInt(key));
            }
            gate.clear();
            CompoundTag gates = tag.getCompound("Gate");
            for (String key : gates.getAllKeys()) {
                ResourceLocation type = ResourceLocation.tryParse(key);
                if (type != null) gate.put(type, BlockPos.of(gates.getLong(key)));
            }
            ListTag list = tag.getList("Held", Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                ResourceLocation type = ResourceLocation.tryParse(list.getString(i));
                if (type != null) held.add(type);
            }
        }
        if (tag.contains("Herds")) { // what a client is sent
            grabbers = tag.getInt("Grabbers");
            List<Herd> list = new ArrayList<>();
            ListTag saved = tag.getList("Herds", Tag.TAG_COMPOUND);
            for (int i = 0; i < saved.size(); i++) {
                CompoundTag entry = saved.getCompound(i);
                ResourceLocation id = ResourceLocation.tryParse(entry.getString("Type"));
                EntityType<?> type = id == null ? null : ForgeRegistries.ENTITY_TYPES.getValue(id);
                if (type != null) {
                    list.add(new Herd(type, entry.getInt("Adults"), entry.getInt("Young"), entry.getInt("Keep"), entry.getBoolean("Held"), entry.getInt("Gate"), entry.contains("GateAt") ? BlockPos.of(entry.getLong("GateAt")) : null, entry.getInt("Why")));
                }
            }
            herds = list;
        }
    }

    @Override
    public @NotNull CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        write(tag);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
