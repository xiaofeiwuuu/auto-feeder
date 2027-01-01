package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class FeedTroughBlockEntity extends BlockEntity implements InfoSource {

    public static final int SLOTS = 9;

    // Breeding drops XP a little after the animals were fed; only then does the trough collect, so XP from
    // kills or other sources next to it is left alone.
    private static final int COLLECT_WINDOW_TICKS = 900;
    private static final int COLLECT_PERIOD_TICKS = 20;

    private final ItemStackHandler items;
    private final LazyOptional<IItemHandler> handlerCap;

    private int storedXp;
    private int muteCharges; // silences left in the potion opened last
    private long collectUntil;

    public FeedTroughBlockEntity(BlockPos pos, BlockState state) {
        this(ModRegistry.TROUGH_BE.get(), pos, state, SLOTS);
    }

    protected FeedTroughBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, int slots) {
        super(type, pos, state);
        this.items = new ItemStackHandler(slots) {
            @Override
            public boolean isItemValid(int slot, @NotNull ItemStack stack) {
                return accepts(stack);
            }

            @Override
            protected void onContentsChanged(int slot) {
                setChanged();
                syncFilledState();
                syncToClients();
            }
        };
        this.handlerCap = LazyOptional.of(() -> items);
    }

    public ItemStackHandler items() {
        return items;
    }

    /** What can be put in: food for the animals, and the Potion of Silence. */
    public static boolean accepts(ItemStack stack) {
        return isFeed(stack) || stack.is(ModRegistry.MUTE_POTION.get());
    }

    static boolean isFeed(ItemStack stack) {
        return stack.is(ModRegistry.FEED_TAG);
    }

    /** How many pieces show {@code count} items, in a trough with room for {@code most} pieces. */
    static int pieces(int count, int most) {
        return count <= 0 ? 0 : Math.min(most, (int) Math.ceil(Math.sqrt(count)));
    }

    /**
     * Which stack each piece shows. Every food in the trough gets a piece while there are pieces for all, and the
     * rest go by how much of each there is; they take turns through the pile, so that a trough of mostly wheat with
     * a few carrots looks like that, and the carrots are not all under the wheat.
     */
    List<ItemStack> shownFood(int most) {
        List<ItemStack> foods = new ArrayList<>();
        int total = 0;
        for (int i = 0; i < items.getSlots(); i++) {
            ItemStack stack = items.getStackInSlot(i);
            if (isFeed(stack)) {
                foods.add(stack);
                total += stack.getCount();
            }
        }
        int n = pieces(total, most);
        int[] share = new int[foods.size()];
        int given = 0;
        for (int i = 0; i < share.length && n >= share.length; i++, given++) {
            share[i] = 1;
        }
        for (; given < n; given++) {
            int best = 0;
            for (int i = 1; i < share.length; i++) {
                if (foods.get(i).getCount() * (share[best] + 1L) > foods.get(best).getCount() * (share[i] + 1L)) {
                    best = i;
                }
            }
            share[best]++;
        }
        List<ItemStack> out = new ArrayList<>();
        int[] used = new int[share.length];
        for (int k = 0; k < n; k++) {
            int next = -1;
            for (int i = 0; i < share.length; i++) { // the food that is furthest behind its share
                if (used[i] < share[i] && (next < 0 || (2L * used[i] + 1) * share[next] < (2L * used[next] + 1) * share[i])) {
                    next = i;
                }
            }
            used[next]++;
            out.add(foods.get(next));
        }
        return out;
    }

    /** Food only: a trough with nothing but potions in it looks empty and does not feed. */
    public boolean hasFood() {
        for (int i = 0; i < items.getSlots(); i++) {
            if (isFeed(items.getStackInSlot(i))) {
                return true;
            }
        }
        return false;
    }

    private int countPotions() {
        int n = 0;
        for (int i = 0; i < items.getSlots(); i++) {
            ItemStack s = items.getStackInSlot(i);
            if (s.is(ModRegistry.MUTE_POTION.get())) {
                n += s.getCount();
            }
        }
        return n;
    }

    /** Opens one potion: it adds its silences to the charges, and the empty bottle drops on top of the trough. */
    private boolean openPotion() {
        for (int i = 0; i < items.getSlots(); i++) {
            if (items.getStackInSlot(i).is(ModRegistry.MUTE_POTION.get())) {
                items.extractItem(i, 1, false);
                muteCharges += FeederConfig.MUTES_PER_POTION.get();
                Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0, worldPosition.getZ() + 0.5,
                        new ItemStack(Items.GLASS_BOTTLE));
                return true;
            }
        }
        return false;
    }

    /** Silences the animals around that are not silent yet, using the potions in the trough. */
    private void silenceRound() {
        if (muteCharges <= 0 && countPotions() == 0) {
            return;
        }
        List<Animal> loud = level.getEntitiesOfClass(Animal.class, new AABB(worldPosition).inflate(FeederConfig.RANGE.get()), a -> !a.isSilent());
        FeederRules.MutePlan plan = FeederRules.planMute(loud.size(), muteCharges, countPotions(), FeederConfig.MUTES_PER_POTION.get());
        for (int i = 0; i < plan.potions(); i++) {
            openPotion();
        }
        for (int i = 0; i < plan.animals(); i++) {
            Animal a = loud.get(i);
            a.setSilent(true);
            muteCharges--;
            if (level instanceof ServerLevel server) {
                server.sendParticles(ParticleTypes.POOF, a.getX(), a.getY() + a.getBbHeight() * 0.8, a.getZ(), 3, 0.12, 0.08, 0.12, 0.01);
            }
        }
        if (plan.animals() > 0 || plan.potions() > 0) {
            setChanged();
        }
    }

    private void syncFilledState() {
        if (level == null || level.isClientSide) {
            return;
        }
        BlockState s = getBlockState();
        boolean filled = hasFood();
        if (!s.hasProperty(FeedTroughBlock.FILLED) || s.getValue(FeedTroughBlock.FILLED) == filled) {
            return;
        }
        level.setBlock(worldPosition, s.setValue(FeedTroughBlock.FILLED, filled), net.minecraft.world.level.block.Block.UPDATE_ALL);
        if (s.hasProperty(TwoPartBlock.PART)) {
            BlockPos headPos = TwoPartBlock.otherPos(s, worldPosition);
            BlockState head = level.getBlockState(headPos);
            if (head.is(s.getBlock())) {
                level.setBlock(headPos, head.setValue(FeedTroughBlock.FILLED, filled), net.minecraft.world.level.block.Block.UPDATE_ALL);
            }
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, FeedTroughBlockEntity be) {
        long now = level.getGameTime();
        if (now < be.collectUntil && (now + pos.asLong()) % COLLECT_PERIOD_TICKS == 0) {
            be.collectXp();
        }
        int interval = FeederConfig.INTERVAL_TICKS.get();
        if (!be.coming.isEmpty()) {
            be.tend(now);
        }
        if ((now + FeederRules.phase(pos.asLong(), interval)) % interval == 0) {
            be.round();
            be.silenceRound();
        }
    }

    private void collectXp() {
        if (!FeederConfig.COLLECT_XP.get()) {
            return;
        }
        int cap = FeederConfig.MAX_STORED_XP.get();
        AABB box = new AABB(worldPosition).inflate(FeederConfig.RANGE.get());
        boolean changed = false;
        for (ExperienceOrb orb : level.getEntitiesOfClass(ExperienceOrb.class, box)) {
            int after = FeederRules.tryStore(storedXp, orb.getValue(), cap);
            if (after != storedXp) {
                storedXp = after;
                orb.discard();
                changed = true;
            }
        }
        if (changed) {
            setChanged();
            syncToClients();
        }
    }

    public int storedXp() {
        return storedXp;
    }

    /** For a trough that takes over what another held (two small ones joined into a long one). */
    public void addXp(int xp) {
        if (xp > 0) {
            storedXp += xp;
            setChanged();
            syncToClients();
        }
    }

    /** Hands all stored XP over and returns how much it was. */
    public int takeXp() {
        int xp = storedXp;
        storedXp = 0;
        setChanged();
        syncToClients();
        return xp;
    }

    // ---- what is around, and whether feeding it leads anywhere --------------------------------------

    /** One species around the trough, as of the last round. This is what the player is shown. */
    public static final class Stat {
        public static final int CAPPED = 1;      // as many as the config allows: not fed any more
        public static final int PAUSED = 2;      // fed twice and no baby came of it: not fed for a while
        public static final int NO_FOOD = 4;     // a pair is ready but nothing in the trough is to its taste
        public static final int BLACKLISTED = 8; // the config says never to feed it
        public static final int NO_WAY = 16;     // a pair is ready but cannot walk to the trough

        public final EntityType<?> type;
        public int total;
        public int ready;
        public int inLove;
        public int cooldown;
        public int babies;
        public int flags;

        Stat(EntityType<?> type) {
            this.type = type;
        }

        public boolean is(int flag) {
            return (flags & flag) != 0;
        }

        boolean sameAs(Stat o) {
            return type == o.type && total == o.total && ready == o.ready && inLove == o.inLove && cooldown == o.cooldown
                    && babies == o.babies && flags == o.flags;
        }
    }

    /** A feeding the trough is waiting to see a baby from, and how often that went wrong lately. */
    private static final class Watch {
        long fedAt = -1; // -1: not waiting for anything
        int totalAtFeed;
        int babiesAtFeed;
        int failures;
        long pausedUntil;
    }

    private List<Stat> stats = List.of();
    // The range and cap of the last round. Sent along because a client's own copy of the config is only as fresh
    // as its login, and an operator may have changed them since.
    private int shownRange;
    private int shownCap;
    private final Map<EntityType<?>, Watch> watches = new HashMap<>();

    public List<Stat> stats() {
        return stats;
    }

    /** Forgets every pause, so the next round tries all species again. Called when a player puts food in. */
    public void retryPaused() {
        if (!watches.isEmpty()) {
            watches.clear();
            setChanged();
        }
    }

    /** One round: look at the animals, see what came of the last feeding, feed, and remember it all for the player. */
    private void round() {
        long now = level.getGameTime();
        List<Animal> animals = level.getEntitiesOfClass(Animal.class, new AABB(worldPosition).inflate(FeederConfig.RANGE.get()));
        List<? extends String> blacklist = FeederConfig.BLACKLIST.get();
        int babyMin = FeederConfig.BABY_FEED_MIN_SECONDS.get();
        int cap = FeederConfig.MAX_SAME_TYPE_NEARBY.get();

        Map<EntityType<?>, Stat> byType = new LinkedHashMap<>();
        Map<EntityType<?>, List<Animal>> ready = new HashMap<>();
        List<Animal> growing = new ArrayList<>();
        for (Animal a : animals) {
            Stat s = byType.computeIfAbsent(a.getType(), Stat::new); // blacklisted animals still count towards the crowd
            s.total++;
            boolean off = isBlacklisted(a, blacklist);
            if (off) {
                s.flags |= Stat.BLACKLISTED;
            }
            if (a.isBaby()) {
                s.babies++;
                if (!off && FeederRules.worthFeedingBaby(a.getAge(), babyMin)) {
                    growing.add(a);
                }
            } else if (a.isInLove()) {
                s.inLove++;
            } else if (a.getAge() != 0 || !a.canFallInLove()) {
                s.cooldown++;
            } else {
                s.ready++;
                if (!off) {
                    ready.computeIfAbsent(a.getType(), k -> new ArrayList<>()).add(a);
                }
            }
        }

        judgeWatches(byType, now);

        boolean food = hasFood();
        boolean pausing = FeederConfig.PAUSE_WHEN_BREEDING_FAILS.get();
        int budget = FeederConfig.MAX_FED_PER_CYCLE.get();
        for (Map.Entry<EntityType<?>, List<Animal>> e : ready.entrySet()) {
            Stat s = byType.get(e.getKey());
            List<Animal> group = e.getValue();
            // Breeding produces one more animal, so check the cap against the count after a litter.
            if (!FeederRules.underCap(s.total, cap)) {
                s.flags |= Stat.CAPPED;
                continue;
            }
            Watch w = watches.get(e.getKey());
            if (pausing && w != null && now < w.pausedUntil) {
                s.flags |= Stat.PAUSED;
                continue;
            }
            if (pausing && w != null && w.fedAt >= 0) {
                // Still waiting to see what the last feeding leads to. Feeding the same animals again the moment
                // love mode runs out would use up food twice before the first verdict is in.
                continue;
            }
            if (!FeederRules.worthFeeding(group.size())) {
                continue;
            }
            if (!food) {
                continue; // an empty trough says so itself
            }
            if (!hasFoodFor(group.get(0))) {
                s.flags |= Stat.NO_FOOD;
                continue;
            }
            // They come and eat: called here, fed when they stand at the trough. A pair, or nobody.
            List<Animal> can = new ArrayList<>();
            int onTheWay = 0;
            for (Animal a : group) {
                if (coming.containsKey(a.getUUID())) {
                    onTheWay++;
                } else if (can.size() < budget && hasWay(a, now)) {
                    can.add(a);
                }
            }
            if (can.size() + onTheWay < 2) {
                if (onTheWay == 0 && budget >= 2) {
                    s.flags |= Stat.NO_WAY;
                }
                continue;
            }
            for (Animal a : can) {
                call(a, now);
                budget--;
            }
        }
        if (food) {
            for (Animal baby : growing) {
                if (budget <= 0) {
                    break;
                }
                if (!coming.containsKey(baby.getUUID()) && hasFoodFor(baby, true) && hasWay(baby, now)) {
                    call(baby, now);
                    budget--;
                }
            }
        }
        remember(new ArrayList<>(byType.values()));
    }

    // ---- they walk over and eat -----------------------------------------------------------------------

    /** How long an animal is given to get here, and how long one that has no way is not asked again. */
    private static final int WALK = 300, AVOID = 600;
    /** Called and not here yet: who, and since when. Not saved: after a restart they are called again. */
    private final Map<java.util.UUID, Long> coming = new HashMap<>();
    private final Map<java.util.UUID, Long> avoid = new HashMap<>();

    /** The blocks of the trough: one, or the two of a long one. */
    private List<BlockPos> blocks() {
        BlockState state = getBlockState();
        if (state.getBlock() instanceof TwoPartBlock two) {
            BlockPos here = two.entityPos(state, worldPosition);
            return List.of(here, TwoPartBlock.otherPos(level.getBlockState(here).getBlock() == state.getBlock() ? level.getBlockState(here) : state, here));
        }
        return List.of(worldPosition);
    }

    /** Standing at the trough: right beside one of its blocks, on its level. */
    private boolean isAt(Animal a) {
        if (Math.abs(a.getY() - worldPosition.getY()) > 1.2) {
            return false;
        }
        double r = 1.1 + a.getBbWidth() / 2;
        for (BlockPos p : blocks()) {
            double dx = p.getX() + 0.5 - a.getX(), dz = p.getZ() + 0.5 - a.getZ();
            if (dx * dx + dz * dz <= r * r) {
                return true;
            }
        }
        return false;
    }

    /** Whether the animal is at the trough or can walk to it. One that cannot is not looked at again for a while. */
    private boolean hasWay(Animal a, long now) {
        if (isAt(a)) {
            return true;
        }
        Long until = avoid.get(a.getUUID());
        if (until != null && until > now || a.isNoAi() || a.isPassenger() || a.isLeashed()) {
            return false;
        }
        avoid.remove(a.getUUID());
        for (BlockPos p : blocks()) {
            net.minecraft.world.level.pathfinder.Path path = a.getNavigation().createPath(p, 1);
            if (path != null && path.canReach()) {
                return true;
            }
        }
        avoid.put(a.getUUID(), now + AVOID);
        return false;
    }

    private void call(Animal a, long now) {
        coming.put(a.getUUID(), now);
        a.getNavigation().moveTo(worldPosition.getX() + 0.5, worldPosition.getY(), worldPosition.getZ() + 0.5, 1.15);
    }

    private void tend(long now) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        var it = coming.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            long t = now - e.getValue();
            if (!(server.getEntity(e.getKey()) instanceof Animal a) || !a.isAlive()
                    || !a.isBaby() && (a.getAge() != 0 || !a.canFallInLove() || a.isInLove())) {
                it.remove(); // gone, or somebody else fed it
            } else if (isAt(a)) {
                it.remove();
                eat(a, now);
            } else if (t > WALK) {
                it.remove();
                avoid.put(e.getKey(), now + AVOID / 3); // held up on the way
            } else if (t % 20 == 0) {
                a.getNavigation().moveTo(worldPosition.getX() + 0.5, worldPosition.getY(), worldPosition.getZ() + 0.5, 1.15);
            }
        }
    }

    private void eat(Animal a, long now) {
        boolean baby = a.isBaby();
        ItemStack eaten = consumeFoodFor(a, baby);
        if (eaten.isEmpty()) {
            return; // the others were quicker
        }
        a.getNavigation().stop();
        a.getLookControl().setLookAt(worldPosition.getX() + 0.5, worldPosition.getY() + 0.6, worldPosition.getZ() + 0.5);
        if (baby) {
            a.ageUp(Animal.getSpeedUpSecondsWhenFeeding(-a.getAge()), true);
        } else {
            a.setInLove(null);
            collectUntil = now + COLLECT_WINDOW_TICKS;
            Watch w = watches.computeIfAbsent(a.getType(), k -> new Watch());
            if (w.fedAt < 0) {
                w.fedAt = now;
                for (Stat s : stats) {
                    if (s.type == a.getType()) {
                        w.totalAtFeed = s.total;
                        w.babiesAtFeed = s.babies;
                    }
                }
            }
            setChanged();
        }
        eatEffect(a, eaten);
        playEatSound(true);
    }

    /** Looks at the feedings still waited on: a baby clears the record, no baby in time counts against the species. */
    private void judgeWatches(Map<EntityType<?>, Stat> byType, long now) {
        var it = watches.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            Watch w = e.getValue();
            Stat s = byType.get(e.getKey());
            if (w.pausedUntil > 0 && now >= w.pausedUntil) {
                // The pause is over: one more try, and one more failure pauses it again.
                w.pausedUntil = 0;
                w.failures = FeederRules.BREED_FAILURES_BEFORE_PAUSE - 1;
                setChanged();
            }
            if (w.fedAt < 0) {
                continue;
            }
            if (s == null) {
                it.remove(); // they left or died: nothing to learn from that
                continue;
            }
            switch (FeederRules.judgeBreeding(w.totalAtFeed, w.babiesAtFeed, s.total, s.babies, w.fedAt, now)) {
                case BRED -> {
                    w.fedAt = -1;
                    w.failures = 0;
                    setChanged();
                }
                case FAILED -> {
                    w.fedAt = -1;
                    w.failures++;
                    if (w.failures >= FeederRules.BREED_FAILURES_BEFORE_PAUSE) {
                        w.pausedUntil = now + FeederRules.BREED_RETRY_TICKS;
                    }
                    setChanged();
                }
                case WAITING -> {
                }
            }
        }
    }

    private void remember(List<Stat> fresh) {
        int range = FeederConfig.RANGE.get();
        int cap = FeederConfig.MAX_SAME_TYPE_NEARBY.get();
        boolean same = fresh.size() == stats.size() && range == shownRange && cap == shownCap;
        shownRange = range;
        shownCap = cap;
        for (int i = 0; same && i < fresh.size(); i++) {
            same = fresh.get(i).sameAs(stats.get(i));
        }
        if (!same) {
            stats = fresh;
            syncToClients();
        }
    }

    private void syncToClients() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private boolean hasFoodFor(Animal animal, boolean baby) {
        for (int i = 0; i < items.getSlots(); i++) {
            ItemStack s = items.getStackInSlot(i);
            if (!s.isEmpty() && (baby ? animal.isFood(s) : breedingFood(animal, s))) {
                return true;
            }
        }
        return false;
    }

    private boolean hasFoodFor(Animal animal) {
        for (int i = 0; i < items.getSlots(); i++) {
            ItemStack s = items.getStackInSlot(i);
            if (!s.isEmpty() && breedingFood(animal, s)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBlacklisted(Animal a, List<? extends String> blacklist) {
        if (blacklist.isEmpty()) {
            return false;
        }
        var key = ForgeRegistries.ENTITY_TYPES.getKey(a.getType());
        return key != null && blacklist.contains(key.toString());
    }

    private void eatEffect(Animal a, ItemStack eaten) {
        if (level instanceof ServerLevel server) {
            server.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, eaten),
                    a.getX(), a.getY() + a.getBbHeight() * 0.7, a.getZ(), 6, 0.2, 0.2, 0.2, 0.05);
        }
    }

    /**
     * What makes an adult go into love mode. Vanilla's isFood is right for nearly everything, but horses, donkeys
     * and mules accept wheat, sugar and hay for healing and growing while only golden food makes them breed.
     */
    static boolean breedingFood(Animal a, ItemStack s) {
        if (a instanceof Llama) {
            return a.isFood(s);
        }
        if (a instanceof AbstractHorse) {
            return s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE) || s.is(Items.GOLDEN_CARROT);
        }
        return a.isFood(s);
    }

    private void playEatSound(boolean fedAny) {
        if (fedAny) {
            level.playSound(null, worldPosition, SoundEvents.GENERIC_EAT, SoundSource.BLOCKS, 0.6F, 0.9F + level.random.nextFloat() * 0.2F);
        }
    }

    /** Removes one item this animal accepts and returns it; empty when the trough has nothing it likes. */
    private ItemStack consumeFoodFor(Animal animal, boolean baby) {
        for (int i = 0; i < items.getSlots(); i++) {
            ItemStack s = items.getStackInSlot(i);
            if (!s.isEmpty() && (baby ? animal.isFood(s) : breedingFood(animal, s))) {
                return items.extractItem(i, 1, false);
            }
        }
        return ItemStack.EMPTY;
    }

    // ---- telling the player ----------------------------------------------------------------------------

    private static final int MAX_FOOD_LINES = 4;
    private static final int MAX_SPECIES_LINES = 8;

    /** The lines shown while a player looks at the trough. Reads only what is synced. */
    @Override
    public List<Component> describe() {
        List<Component> out = new ArrayList<>();
        Map<Item, Integer> food = new LinkedHashMap<>();
        for (int i = 0; i < items.getSlots(); i++) {
            ItemStack s = items.getStackInSlot(i);
            if (isFeed(s)) {
                food.merge(s.getItem(), s.getCount(), Integer::sum);
            }
        }
        if (food.isEmpty()) {
            out.add(Component.translatable("info.autofeeder.no_feed").withStyle(ChatFormatting.RED));
        } else {
            int shown = 0;
            for (Map.Entry<Item, Integer> e : food.entrySet()) {
                if (shown == MAX_FOOD_LINES) {
                    out.add(Component.translatable("info.autofeeder.more", food.size() - shown).withStyle(ChatFormatting.DARK_GRAY));
                    break;
                }
                out.add(Component.translatable("info.autofeeder.feed_line", e.getKey().getDescription(), e.getValue()));
                shown++;
            }
        }

        int range = shownRange > 0 ? shownRange : FeederConfig.RANGE.get();
        int cap = shownCap > 0 ? shownCap : FeederConfig.MAX_SAME_TYPE_NEARBY.get();
        if (stats.isEmpty()) {
            out.add(Component.translatable("message.autofeeder.no_animals", range).withStyle(ChatFormatting.GRAY));
        } else {
            out.add(Component.translatable("message.autofeeder.animals_header", range, cap)
                    .withStyle(ChatFormatting.GRAY));
            int shown = 0;
            for (Stat s : stats) {
                if (shown == MAX_SPECIES_LINES) {
                    out.add(Component.translatable("info.autofeeder.more", stats.size() - shown).withStyle(ChatFormatting.DARK_GRAY));
                    break;
                }
                out.add(Component.translatable("info.autofeeder.species", s.type.getDescription(), s.total,
                        s.ready, s.inLove, s.cooldown, s.babies));
                if (s.is(Stat.PAUSED)) {
                    out.add(Component.translatable("info.autofeeder.paused").withStyle(ChatFormatting.RED));
                } else if (s.is(Stat.CAPPED)) {
                    out.add(Component.translatable("info.autofeeder.capped").withStyle(ChatFormatting.YELLOW));
                } else if (s.is(Stat.NO_FOOD)) {
                    out.add(Component.translatable("info.autofeeder.wrong_feed").withStyle(ChatFormatting.YELLOW));
                } else if (s.is(Stat.NO_WAY)) {
                    out.add(Component.translatable("info.autofeeder.no_way").withStyle(ChatFormatting.YELLOW));
                } else if (s.is(Stat.BLACKLISTED)) {
                    out.add(Component.translatable("info.autofeeder.blacklisted").withStyle(ChatFormatting.DARK_GRAY));
                }
                shown++;
            }
        }
        if (storedXp > 0) {
            out.add(Component.translatable("info.autofeeder.xp", storedXp).withStyle(ChatFormatting.GREEN));
        }
        int stock = countPotions();
        if (stock > 0 || muteCharges > 0) {
            out.add(Component.translatable("message.autofeeder.mute_stock", stock, muteCharges).withStyle(ChatFormatting.GRAY));
        }
        out.add(Component.translatable("info.autofeeder.hint_trough").withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    /** The same, as one chat message, for the empty-hand click. As fresh as the last round, a few seconds at most. */
    public Component describeAnimals() {
        MutableComponent out = Component.empty();
        List<Component> lines = describe();
        for (int i = 0; i < lines.size() - 1; i++) { // the last line is the how-to-use hint, of no use in chat
            if (i > 0) {
                out.append("\n");
            }
            out.append(lines.get(i));
        }
        return out;
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Items", items.serializeNBT());
        tag.putInt("Xp", storedXp);
        tag.putInt("MuteCharges", muteCharges);
        ListTag seen = new ListTag();
        for (Stat s : stats) {
            ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(s.type);
            if (id == null) {
                continue;
            }
            CompoundTag st = new CompoundTag();
            st.putString("Type", id.toString());
            st.putIntArray("N", new int[]{s.total, s.ready, s.inLove, s.cooldown, s.babies, s.flags});
            seen.add(st);
        }
        tag.put("Stats", seen);
        tag.putInt("ShownRange", shownRange);
        tag.putInt("ShownCap", shownCap);
        ListTag paused = new ListTag();
        for (Map.Entry<EntityType<?>, Watch> e : watches.entrySet()) {
            ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(e.getKey());
            Watch w = e.getValue();
            if (id == null || (w.failures == 0 && w.pausedUntil == 0)) {
                continue; // a feeding still waited on is not worth keeping over a restart
            }
            CompoundTag wt = new CompoundTag();
            wt.putString("Type", id.toString());
            wt.putInt("Failures", w.failures);
            wt.putLong("PausedUntil", w.pausedUntil);
            paused.add(wt);
        }
        tag.put("Watches", paused);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        items.deserializeNBT(tag.getCompound("Items"));
        storedXp = tag.getInt("Xp");
        muteCharges = tag.getInt("MuteCharges");
        List<Stat> seen = new ArrayList<>();
        ListTag list = tag.getList("Stats", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag st = list.getCompound(i);
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.tryParse(st.getString("Type")));
            int[] n = st.getIntArray("N");
            if (type == null || n.length < 6) {
                continue;
            }
            Stat s = new Stat(type);
            s.total = n[0];
            s.ready = n[1];
            s.inLove = n[2];
            s.cooldown = n[3];
            s.babies = n[4];
            s.flags = n[5];
            seen.add(s);
        }
        stats = seen;
        shownRange = tag.getInt("ShownRange");
        shownCap = tag.getInt("ShownCap");
        watches.clear();
        ListTag paused = tag.getList("Watches", Tag.TAG_COMPOUND);
        for (int i = 0; i < paused.size(); i++) {
            CompoundTag wt = paused.getCompound(i);
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.tryParse(wt.getString("Type")));
            if (type == null) {
                continue;
            }
            Watch w = new Watch();
            w.failures = wt.getInt("Failures");
            w.pausedUntil = wt.getLong("PausedUntil");
            watches.put(type, w);
        }
    }

    /** The food drawn in a long trough lies over both of its blocks, and this is the entity of only one. */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(1, 0, 1);
    }

    /** Everything goes to the client: a few stacks and a few numbers, and the client shows them when you look. */
    @Override
    public @NotNull CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Nullable
    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return handlerCap.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        handlerCap.invalidate();
    }
}
