package com.xiaofeiwu.autofeeder;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/** Server-side tuning. Lives in the world's serverconfig folder, so each world/server can differ. */
public final class FeederConfig {

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.IntValue RANGE;
    public static final ForgeConfigSpec.IntValue INTERVAL_TICKS;
    public static final ForgeConfigSpec.IntValue MAX_SAME_TYPE_NEARBY;
    public static final ForgeConfigSpec.IntValue MAX_FED_PER_CYCLE;
    public static final ForgeConfigSpec.IntValue BABY_FEED_MIN_SECONDS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> BLACKLIST;
    public static final ForgeConfigSpec.IntValue MACHINE_RANGE;
    public static final ForgeConfigSpec.IntValue MACHINE_INTERVAL_TICKS;
    public static final ForgeConfigSpec.IntValue MACHINE_MAX_PER_CYCLE;
    public static final ForgeConfigSpec.IntValue MILK_COOLDOWN_SECONDS;
    public static final ForgeConfigSpec.IntValue INCUBATOR_SECONDS;
    public static final ForgeConfigSpec.IntValue INCUBATOR_MAX_CHICKENS;
    public static final ForgeConfigSpec.IntValue FISHER_INTERVAL_TICKS;
    public static final ForgeConfigSpec.IntValue FISHER_SEATED_INTERVAL_TICKS;
    public static final ForgeConfigSpec.IntValue FISHER_MIN_WATER;
    public static final ForgeConfigSpec.IntValue FISHER_RANGE;
    public static final ForgeConfigSpec.IntValue AUTO_DOOR_RADIUS;
    public static final ForgeConfigSpec.IntValue AUTO_DOOR_BACK_RADIUS;
    public static final ForgeConfigSpec.DoubleValue AUTO_DOOR_CLOSE_MARGIN;
    public enum LineOverflow { NORMAL, SMART, STRICT }
    public static final ForgeConfigSpec.EnumValue<LineOverflow> LINE_OVERFLOW;
    public static final ForgeConfigSpec.BooleanValue LINE_SKIP_IDLE;
    public static final ForgeConfigSpec.IntValue LINE_KEEP;
    public static final ForgeConfigSpec.IntValue LINE_MOVE_TICKS;
    public static final ForgeConfigSpec.IntValue LINE_DWELL_TICKS;
    public static final ForgeConfigSpec.IntValue LINE_VOLUME;
    public static final ForgeConfigSpec.IntValue LINE_BELT_TICKS;
    public static final ForgeConfigSpec.IntValue MUTE_RADIUS;
    public static final ForgeConfigSpec.IntValue MUTES_PER_POTION;
    public static final ForgeConfigSpec.BooleanValue COLLECT_XP;
    public static final ForgeConfigSpec.BooleanValue FREE_SMALL_ANIMALS;
    public static final ForgeConfigSpec.BooleanValue PAUSE_WHEN_BREEDING_FAILS;
    public static final ForgeConfigSpec.IntValue MAX_STORED_XP;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        RANGE = b.comment("Horizontal/vertical radius (blocks) in which a trough looks for animals.")
                .defineInRange("range", 6, 1, 16);
        INTERVAL_TICKS = b.comment("Ticks between two feeding rounds (20 ticks = 1 second).")
                .defineInRange("intervalTicks", 100, 20, 1200);
        MAX_SAME_TYPE_NEARBY = b.comment("Stop feeding a species once this many of it (babies included) are within range. Protects server performance.")
                .defineInRange("maxSameTypeNearby", 12, 2, 64);
        MAX_FED_PER_CYCLE = b.comment("At most this many animals are fed per round.")
                .defineInRange("maxFedPerCycle", 4, 1, 16);
        BABY_FEED_MIN_SECONDS = b.comment("Babies are fed to grow up faster only while they still need more than this many seconds to mature. "
                        + "Each feeding takes off 10% of the time that is left, so late feedings are mostly wasted food.")
                .defineInRange("babyFeedMinSeconds", 300, 30, 1200);
        BLACKLIST = b.comment("Entity ids the troughs never feed, e.g. [\"alexsmobs:grizzly_bear\"]. Use it to keep rare or dangerous animals from multiplying.")
                .defineListAllowEmpty("blacklist", List.of(), o -> o instanceof String);
        MACHINE_RANGE = b.comment("Radius (blocks) in which the shearer / milker / egg collector work.")
                .defineInRange("machineRange", 6, 1, 16);
        MACHINE_INTERVAL_TICKS = b.comment("Ticks between two working rounds of the shearer / milker / egg collector.")
                .defineInRange("machineIntervalTicks", 100, 20, 1200);
        MACHINE_MAX_PER_CYCLE = b.comment("No longer used: the shearer and the milker take one animal at a time, on their stand.")
                .defineInRange("machineMaxPerCycle", 4, 1, 16);
        MILK_COOLDOWN_SECONDS = b.comment("A cow or goat a milker has milked is not milked again by any milker for this many seconds (300 = 5 minutes; 0 = no wait).")
                .defineInRange("milkCooldownSeconds", 300, 0, 7200);
        INCUBATOR_SECONDS = b.comment("Seconds an incubator keeps an egg warm before it hatches (300 = 5 minutes). Every egg hatches.")
                .defineInRange("incubatorSeconds", 300, 5, 7200);
        INCUBATOR_MAX_CHICKENS = b.comment("An incubator lets no chick out while this many chickens (chicks included) are within machineRange of it; the eggs wait in their shells. Protects server performance.")
                .defineInRange("incubatorMaxChickens", 24, 1, 256);
        FISHER_INTERVAL_TICKS = b.comment("Ticks between two catches of the auto fisher on its own (500 = 25 s). Each level of Lure on the rod shortens it by 100 ticks, never below 100.")
                .defineInRange("fisherIntervalTicks", 500, 100, 24000);
        FISHER_SEATED_INTERVAL_TICKS = b.comment("The same while somebody sits on its stool (200 = 10 s). Lure shortens it too.")
                .defineInRange("fisherSeatedIntervalTicks", 200, 100, 24000);
        FISHER_MIN_WATER = b.comment("The fisher only works when at least this many water blocks are within its range.")
                .defineInRange("fisherMinWater", 9, 1, 200);
        FISHER_RANGE = b.comment("Horizontal radius (blocks) in which the fisher looks for water; it also looks 3 blocks down.")
                .defineInRange("fisherRange", 3, 1, 8);
        AUTO_DOOR_RADIUS = b.comment("An automatic door or gate opens when a player comes within this many blocks, and closes again "
                        + "once every player is at least 1.5 blocks further away.")
                .defineInRange("autoDoorRadius", 2, 1, 8);
        AUTO_DOOR_BACK_RADIUS = b.comment("On the BACK of an automatic door (the side it faces when placed, i.e. the inside of a house), "
                        + "a player only opens it from this close. Keeps the door shut in a small house.")
                .defineInRange("autoDoorBackRadius", 1, 0, 8);
        AUTO_DOOR_CLOSE_MARGIN = b.comment("An automatic door closes once every player is this many blocks further away than the distance that "
                        + "opens it. 0 closes it as soon as they are out of reach; raise it if it flutters when somebody stands on the edge.")
                .defineInRange("autoDoorCloseMargin", 0.0, 0.0, 4.0);
        LINE_OVERFLOW = b.comment("NORMAL drops overflow; SMART holds it at the arm if a receiver is present; STRICT also requires a receiver and pauses the line until clear.")
                .defineEnum("lineOverflow", LineOverflow.SMART);
        LINE_SKIP_IDLE = b.comment("Continue immediately when no hook needs work at this stop.")
                .define("lineSkipIdle", true);
        LINE_KEEP = b.comment("A grabber of a conveyor line leaves this many adults of each species alive in the pen under it (the ground they can walk to, up to 8 blocks away), so they can keep breeding. Animals behind a fence, a wall or a shut gate, or on another floor, are not counted.")
                .defineInRange("lineKeep", 2, 0, 64);
        LINE_MOVE_TICKS = b.comment("Ticks the hooks of a conveyor line take to move on by one block.")
                .defineInRange("lineMoveTicks", 20, 5, 200);
        LINE_DWELL_TICKS = b.comment("Ticks the hooks of a conveyor line stand still between two moves, while the stations work.")
                .defineInRange("lineDwellTicks", 30, 10, 400);
        LINE_VOLUME = b.comment("Mechanical sound volume in percent. Does not silence the console alarm.")
                .defineInRange("lineVolume", 65, 0, 100);
        LINE_BELT_TICKS = b.comment("Ticks a pile of goods takes to cross one block of belt (10 = two blocks a second). A sorter takes as long.")
                .defineInRange("lineBeltTicks", 10, 2, 200);
        MUTE_RADIUS = b.comment("Drinking a Potion of Silence silences every creature this many blocks around you.")
                .defineInRange("muteRadius", 6, 1, 32);
        MUTES_PER_POTION = b.comment("A Potion of Silence in a trough silences this many animals before the next one is opened.")
                .defineInRange("mutesPerPotion", 8, 1, 64);
        PAUSE_WHEN_BREEDING_FAILS = b.comment("Stop feeding a species for 10 minutes when it was fed twice in a row and no baby came of it "
                        + "(another mod's breeding cap, or animals that cannot reach each other). Saves the food; the trough says so when you look at it.")
                .define("pauseWhenBreedingFails", true);
        FREE_SMALL_ANIMALS = b.comment("Rabbits, chicks and other animals narrow enough to slip into the block of a glass pane, iron bars, a fence or a wall "
                        + "are put back on their own side of it. Without this they hop at the barrier for good and no trough or monitor can reach them.")
                .define("freeSmallAnimals", true);
        COLLECT_XP = b.comment("Absorb the XP orbs dropped by breeding (only shortly after a feeding round) and hand them out on right-click.")
                .define("collectXp", true);
        MAX_STORED_XP = b.comment("How many XP points one trough can hold. A full trough leaves new orbs on the ground.")
                .defineInRange("maxStoredXp", 2000, 1, 100000);
        SPEC = b.build();
    }

    private FeederConfig() {
    }
}
