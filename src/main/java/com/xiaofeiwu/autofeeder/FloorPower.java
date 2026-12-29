package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Whether a floor line runs. A floor line is every hopper, belt, sorter, filler, board and mill joined by the way
 * the goods go, whichever way one looks along it; a box that feeds a board or a mill from above joins what comes
 * before it to what comes after. A line stands still until something switches it on:
 * <ul>
 * <li>a redstone signal at any one of its blocks (a lever beside one belt runs the whole line), or</li>
 * <li>an overhead line whose arms drop into it, unless a console has switched that line off.</li>
 * </ul>
 * Lines that are not joined know nothing of each other. The answer is worked out for a whole line at once and kept
 * for a second; a signal that changes at one of its blocks, or a console's switch, has it worked out again at once.
 */
public final class FloorPower {

    private static final int MAX_LINE = 512;
    private static final int KEEP_TICKS = 20;

    /** What an overhead line drops into, and whether its console lets the floor run. */
    record Feed(Set<BlockPos> first, boolean on) {
    }

    /** One joined line as it was last looked at: whether it runs, and which of its blocks had a signal. */
    private record Line(boolean on, Set<BlockPos> signals) {
    }

    private static final class Known {
        final Map<BlockPos, Line> lines = new HashMap<>();
        final Map<BlockPos, Feed> feeds = new HashMap<>();
        long since = -KEEP_TICKS;
    }

    private static final Map<Level, Known> LEVELS = new WeakHashMap<>();

    private FloorPower() {
    }

    /** A motor says what its arms drop into; null when it is gone. */
    static void feed(Level level, BlockPos motor, Feed feed) {
        Known known = LEVELS.computeIfAbsent(level, l -> new Known());
        Feed before = feed == null ? known.feeds.remove(motor) : known.feeds.put(motor.immutable(), feed);
        if (before == null ? feed != null : !before.equals(feed)) {
            known.lines.clear();
        }
    }

    /** For a conveyor's own tick: whether its line runs. */
    static boolean runs(Level level, BlockPos pos) {
        Known known = LEVELS.computeIfAbsent(level, l -> new Known());
        long now = level.getGameTime();
        if (now - known.since >= KEEP_TICKS || now < known.since) {
            known.lines.clear();
            known.since = now;
        }
        Line line = known.lines.get(pos);
        if (line == null || line.signals().contains(pos) != level.hasNeighborSignal(pos)) {
            line = survey(level, pos, known);
        }
        return line.on();
    }

    private static Line survey(Level level, BlockPos start, Known known) {
        Set<BlockPos> members = new HashSet<>();
        Set<BlockPos> signals = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        todo.add(start.immutable());
        while (!todo.isEmpty() && members.size() < MAX_LINE) {
            BlockPos at = todo.poll();
            if (members.contains(at) || !level.isLoaded(at) || !(level.getBlockEntity(at) instanceof Conveyor conveyor)) {
                continue;
            }
            members.add(at);
            if (level.hasNeighborSignal(at)) {
                signals.add(at);
            }
            for (BlockPos out : conveyor.outlets()) {
                BlockPos to = out.immutable();
                todo.add(to);
                // a box that a board or a mill under it works from
                if (level.isLoaded(to) && !(level.getBlockEntity(to) instanceof Conveyor) && level.getBlockEntity(to.below()) instanceof LineProcessor) {
                    todo.add(to.below());
                }
            }
            senders(level, at, members, todo);
            if (conveyor instanceof LineProcessor) {
                BlockPos box = at.above();
                BlockEntity above = level.getBlockEntity(box);
                if (above != null && !(above instanceof Conveyor)) {
                    senders(level, box, members, todo);
                }
            }
        }
        boolean on = !signals.isEmpty();
        if (!on) {
            feeds:
            for (Feed feed : known.feeds.values()) {
                if (feed.on()) {
                    for (BlockPos first : feed.first()) {
                        if (members.contains(first)) {
                            on = true;
                            break feeds;
                        }
                    }
                }
            }
        }
        Line line = new Line(on, signals);
        for (BlockPos at : members) {
            known.lines.put(at, line);
        }
        known.lines.put(start.immutable(), line);
        return line;
    }

    /** Whatever sends its goods to {@code to}: beside it, a ramp from one lower, a drop from one higher, a machine above. */
    private static void senders(Level level, BlockPos to, Set<BlockPos> members, ArrayDeque<BlockPos> todo) {
        for (int dy = -1; dy <= 1; dy++) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                sender(level, to.relative(side).above(dy), to, members, todo);
            }
        }
        sender(level, to.above(), to, members, todo);
    }

    private static void sender(Level level, BlockPos from, BlockPos to, Set<BlockPos> members, ArrayDeque<BlockPos> todo) {
        if (members.contains(from) || !level.isLoaded(from) || !(level.getBlockEntity(from) instanceof Conveyor conveyor)) {
            return;
        }
        for (BlockPos outlet : conveyor.outlets()) {
            if (outlet.equals(to)) {
                todo.add(from.immutable());
                return;
            }
        }
    }
}
