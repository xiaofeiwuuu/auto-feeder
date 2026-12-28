package com.xiaofeiwu.autofeeder;

/** The pure decisions behind a feeding round, kept free of Minecraft types so they can be unit tested. */
public final class FeederRules {

    private FeederRules() {
    }

    /**
     * How long after a feeding a baby has to show up. Love mode lasts 30 s and the pair needs a few more to meet,
     * so by now it either worked or it will not.
     */
    public static final int BREED_WAIT_TICKS = 700;
    /** This many feedings in a row without a baby and the trough stops wasting food on that species. */
    public static final int BREED_FAILURES_BEFORE_PAUSE = 2;
    /** How long it then waits before it tries that species once more (10 minutes). */
    public static final int BREED_RETRY_TICKS = 12000;

    /** What became of a feeding the trough is still waiting on. */
    public enum BreedResult { WAITING, BRED, FAILED }

    /**
     * Whether the animals fed at {@code fedAt} have bred. A baby in range is the proof; the total is checked too,
     * because a baby can grow up fast when the trough feeds it.
     */
    public static BreedResult judgeBreeding(int totalAtFeed, int babiesAtFeed, int totalNow, int babiesNow, long fedAt, long now) {
        if (totalNow > totalAtFeed || babiesNow > babiesAtFeed) {
            return BreedResult.BRED;
        }
        return now - fedAt >= BREED_WAIT_TICKS ? BreedResult.FAILED : BreedResult.WAITING;
    }

    /** A bucket of milk is four bottles (Farmer's Delight's recipe), so one milking fills up to this many bottles. */
    public static final int BOTTLES_PER_BUCKET = 4;

    /**
     * Whether one more animal of a species may be put into love mode.
     *
     * @param sameTypeNearby how many of this species (babies included) are in range now
     * @param max            configured cap
     */
    public static boolean underCap(int sameTypeNearby, int max) {
        return sameTypeNearby < max;
    }

    /**
     * Breeding needs two animals in love mode, and each costs one food. Feeding a lone animal wastes food
     * and, if its partner never comes, leaves it standing around in love mode for nothing.
     *
     * @param breedableOfSpecies adult, off-cooldown, not-yet-in-love animals of this species in range
     */
    public static boolean worthFeeding(int breedableOfSpecies) {
        return breedableOfSpecies >= 2;
    }

    /** Offset so troughs placed in the same tick don't all scan on the same tick. */
    public static int phase(long posHash, int interval) {
        return (int) Math.floorMod(posHash, (long) interval);
    }

    /** Adds {@code add} to the stored XP, or returns {@code stored} unchanged when it would not fit. */
    public static int tryStore(int stored, int add, int cap) {
        if (add <= 0 || (long) stored + add > cap) {
            return stored;
        }
        return stored + add;
    }

    /**
     * Whether a baby is worth a piece of food. A feeding shortens the remaining growing time by 10 % of what is
     * left (vanilla), so the same food buys less and less; below the threshold it is better to wait.
     *
     * @param ageTicks vanilla age: negative while a baby, counting up to 0
     */
    public static boolean worthFeedingBaby(int ageTicks, int minSeconds) {
        return ageTicks < 0 && (-ageTicks) / 20 > minSeconds;
    }

    /** How many animals get silenced, and how many potions have to be opened for it. */
    public record MutePlan(int animals, int potions) {
    }

    /**
     * One potion silences {@code perPotion} animals. Charges left from an opened potion are used first; a new potion
     * is only opened when there is an animal that needs it, so none is wasted.
     *
     * @param needing   animals around that are not silent yet
     * @param charges   silences still left in the potion opened last
     * @param potions   potions in the trough
     * @param perPotion animals one potion silences
     */
    public static MutePlan planMute(int needing, int charges, int potions, int perPotion) {
        if (needing <= 0 || perPotion <= 0) {
            return new MutePlan(0, 0);
        }
        int short_ = Math.max(0, needing - charges);               // animals the old charges cannot cover
        int wanted = (short_ + perPotion - 1) / perPotion;         // potions to cover them
        int opened = Math.min(wanted, Math.max(0, potions));
        int animals = Math.min(needing, charges + opened * perPotion);
        return new MutePlan(animals, opened);
    }
}
