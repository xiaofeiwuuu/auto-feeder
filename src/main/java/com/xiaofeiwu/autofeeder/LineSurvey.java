package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;

import java.util.*;

/** Bounded walk of loaded outputs. Simulation never starts a job, rolls loot or commits a transfer. */
final class LineSurvey {
    static final int LIMIT = 512;
    private record Hop(BlockPos pos, ItemStack sample) {}
    private final ArrayDeque<Hop> queue = new ArrayDeque<>();
    final Set<BlockPos> route = new LinkedHashSet<>();
    final Map<BlockPos, Component> faults = new LinkedHashMap<>();
    private final Map<BlockPos, List<BlockPos>> edges = new HashMap<>();
    private final Level level;
    private final boolean stockOnly;
    private boolean full;
    boolean uncertain;
    /** For a count of the stock: the boxes the goods end up in, and whether a part of the way could not be looked at. */
    private boolean collect;
    final Set<BlockPos> stores = new LinkedHashSet<>();
    boolean unseen;

    private LineSurvey(Level level, boolean stockOnly) {
        this.level = level;
        this.stockOnly = stockOnly;
    }

    static boolean fullStore(Level level, List<BlockPos> path) {
        LineSurvey survey = new LineSurvey(level, true);
        survey.arms(path, ItemStack.EMPTY);
        survey.walk();
        return survey.full;
    }

    static LineSurvey stores(Level level, List<BlockPos> path) {
        LineSurvey survey = new LineSurvey(level, true);
        survey.collect = true;
        survey.arms(path, ItemStack.EMPTY);
        survey.walk();
        if (!survey.queue.isEmpty()) survey.unseen = true;
        return survey;
    }

    static LineSurvey inspect(BlockEntity start, ItemStack sample) {
        LineSurvey s = new LineSurvey(Objects.requireNonNull(start.getLevel()), false);
        ItemStack one = sample.isEmpty() ? ItemStack.EMPTY : sample.copyWithCount(1);
        if (start instanceof LineMotorBlockEntity motor) {
            List<BlockPos> path = motor.stations();
            if (path.isEmpty()) s.faults.put(motor.getBlockPos(), motor.statusLine());
            s.arms(path, one);
        } else {
            s.queue.add(new Hop(start.getBlockPos(), one));
        }
        s.walk();
        return s;
    }

    private void arms(List<BlockPos> path, ItemStack sample) {
        for (BlockPos p : path) {
            if (!level.isLoaded(p) || !(level.getBlockEntity(p) instanceof LineStationBlockEntity station)) continue;
            if (station.kind() != LineBlock.Kind.ARM) continue;
            if (!stockOnly && (station.blocked() || station.tool().isEmpty()))
                faults.put(p, Component.translatable("info.autofeeder.check_arm"));
            BlockEntity receiver = LineMotorBlockEntity.receiver(level, p);
            if (receiver != null) queue.add(new Hop(receiver.getBlockPos(), sample));
            else if (!stockOnly) faults.put(p, Conveyor.why(Conveyor.NO_TARGET));
        }
    }

    private void walk() {
        while (!queue.isEmpty() && route.size() < LIMIT) {
            Hop node = queue.remove();
            BlockPos p = node.pos();
            if (!route.add(p)) continue;
            if (!level.isLoaded(p)) {
                unseen = true;
                if (!stockOnly) faults.put(p, Conveyor.why(Conveyor.NOT_LOADED));
                continue;
            }
            BlockEntity be = level.getBlockEntity(p);
            if (be instanceof LineFridgeBlockEntity fridge && fridge.atLimit()) {
                full = true;
                if (stockOnly && !collect) return;
            }
            if (be instanceof LineTankBlockEntity) {
                BlockEntity below = level.getBlockEntity(p.below());
                if (below instanceof LineTankBlockEntity || below instanceof LineBottlerBlockEntity)
                    queue.add(new Hop(p.below(), ItemStack.EMPTY));
                continue;
            }
            if (collect && be != null && (!(be instanceof Conveyor) || be instanceof LineFridgeBlockEntity) && be.getCapability(ForgeCapabilities.ITEM_HANDLER).isPresent()) stores.add(p);
            if (!(be instanceof Conveyor conveyor)) {
                if (!stockOnly && be == null) faults.put(p, Conveyor.why(Conveyor.NO_TARGET));
                continue;
            }
            if (!stockOnly) {
                Component reason = conveyor.trouble();
                if (reason != null && conveyor.worry() >= 2) faults.put(p, reason);
                if (!(be instanceof LineProcessor) && !FloorPower.runs(level, p))
                    faults.put(p, Component.translatable("info.autofeeder.conveyor.stopped"));
            }
            ItemStack sample = node.sample();
            if (be instanceof LineProcessor machine) {
                if (!sample.isEmpty() && !machine.acceptsMaterial(sample)) {
                    faults.put(p, Conveyor.why(Conveyor.REJECTED));
                    continue;
                }
                // A board can have multiple randomized yields. Never predict those by consuming world RNG.
                if (!sample.isEmpty()) uncertain = true;
                sample = ItemStack.EMPTY;
            }
            List<BlockPos> outputs = conveyor.outlets();
            for (int i = 0; i < outputs.size(); i++) {
                if (be instanceof LineSorterBlockEntity sorter) {
                    if (!sample.isEmpty() && i != sorter.wayOf(sample)) continue;
                    if (sample.isEmpty() && i != LineSorterBlockEntity.FRONT && sorter.samples(i).isEmpty()
                            && sorter.filter(i) == LineSorterBlockEntity.Filter.NONE) continue;
                }
                BlockPos to = outputs.get(i);
                if (!checkEdge(be, to, sample)) continue;
                if (!stockOnly) edges.computeIfAbsent(p, unused -> new ArrayList<>()).add(to);
                queue.add(new Hop(to, sample));
            }
        }
        if (stockOnly) return;
        if (!queue.isEmpty()) faults.put(queue.peek().pos(), Component.translatable("info.autofeeder.route_limit"));
        // Remove sources one by one. A merge is legal; a closed circulation still has an incoming edge.
        Map<BlockPos, Integer> incoming = new LinkedHashMap<>();
        edges.forEach((from, destinations) -> {
            incoming.putIfAbsent(from, 0);
            for (BlockPos to : destinations) incoming.merge(to, 1, Integer::sum);
        });
        ArrayDeque<BlockPos> leaves = new ArrayDeque<>();
        incoming.forEach((p, n) -> { if (n == 0) leaves.add(p); });
        while (!leaves.isEmpty()) {
            BlockPos p = leaves.remove();
            incoming.remove(p);
            for (BlockPos to : edges.getOrDefault(p, List.of()))
                if (incoming.merge(to, -1, Integer::sum) == 0) leaves.add(to);
        }
        if (!incoming.isEmpty()) faults.put(incoming.keySet().iterator().next(), Component.translatable("info.autofeeder.loop"));
    }

    private boolean checkEdge(BlockEntity be, BlockPos to, ItemStack sample) {
        BlockPos p = be.getBlockPos();
        int x = to.getX() - p.getX(), z = to.getZ() - p.getZ();
        Direction way = x == 0 && z == 0 ? Direction.DOWN : Direction.fromDelta(x, 0, z);
        if (way == null) return false;
        int why = Conveyor.MOVING;
        if (!level.isLoaded(to)) { why = Conveyor.NOT_LOADED; unseen = true; }
        else if (!sample.isEmpty()) {
            var result = Conveyor.send(level, p, way, sample, !(be instanceof LineHopperBlockEntity) && way != Direction.DOWN, true);
            if (!result.left().isEmpty()) why = result.why();
        } else {
            var target = level.getBlockEntity(to);
            Direction side = to.getY() < p.getY() ? Direction.UP : way.getOpposite();
            if (target instanceof LineBeltBlockEntity belt && belt.facing() == side) why = Conveyor.HEAD_ON;
            else if (target instanceof LineBeltBlockEntity belt && belt.rising() && side != Direction.UP && side != belt.facing().getOpposite()) why = Conveyor.REJECTED;
            else if (target == null || !target.getCapability(ForgeCapabilities.ITEM_HANDLER, side).isPresent()) why = Conveyor.NO_TARGET;
            if (to.getY() > p.getY() && !level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty())
                why = Conveyor.OBSTRUCTED;
        }
        if (why == Conveyor.MOVING) return true;
        if (!stockOnly) faults.put(to, Conveyor.why(why));
        return false;
    }
}
