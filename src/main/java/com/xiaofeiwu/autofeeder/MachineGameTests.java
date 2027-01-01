package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.ItemStackHandler;

/**
 * The machines in a real world: run with {@code ./gradlew runGameTestServer}. Forge only registers this class when
 * the game is started with the mod's namespace enabled for game tests, so it does nothing for players.
 */
@GameTestHolder(AutoFeederMod.MODID)
@PrefixGameTestTemplate(false)
public class MachineGameTests {

    private static final BlockPos ORIGIN = new BlockPos(4, 1, 4);
    private static final Direction FACING = Direction.EAST;
    /** With Butchercraft a cow is not cut up in one go: it becomes its carcass, worked through its steps. */
    private static final boolean BUTCHERCRAFT = net.minecraftforge.fml.ModList.get().isLoaded("butchercraft");
    private static final int LONG_ENOUGH = 400; // two working rounds of the slowest machine, with room to spare
    private static final int STAND_TIME = 900; // two animals called to a stand one after the other, and walking there

    /** A stone floor and the machine on it; returns the machine's block entity. */
    @SuppressWarnings("unchecked")
    private static <T extends MachineBlockEntity> T build(GameTestHelper h, Block block) {
        // A batch is set up on the ground the batch before it stood on, and what that left behind is still there: water
        // from a test with a tank or a pond runs on, into this pen, and washes the machine away.
        for (int x = -4; x <= 12; x++) {
            for (int z = -4; z <= 12; z++) {
                for (int y = 0; y <= 4; y++) {
                    BlockPos at = new BlockPos(x, y, z);
                    if (!h.getBlockState(at).getFluidState().isEmpty()) {
                        h.setBlock(at, Blocks.AIR);
                    }
                }
            }
        }
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                if (x == 0 || z == 0 || x == 8 || z == 8) { // a pen: animals that walk stay with the machine
                    h.setBlock(new BlockPos(x, 1, z), Blocks.GLASS);
                    h.setBlock(new BlockPos(x, 2, z), Blocks.GLASS);
                }
            }
        }
        ServerLevel level = h.getLevel();
        BlockPos abs = h.absolutePos(ORIGIN);
        BlockState state = block.defaultBlockState().setValue(TwoPartBlock.FACING, FACING);
        level.setBlock(abs, state, Block.UPDATE_ALL);
        block.setPlacedBy(level, abs, state, null, ItemStack.EMPTY);
        if (!(level.getBlockEntity(abs) instanceof MachineBlockEntity be)) {
            throw new IllegalStateException("no machine block entity at the origin cell");
        }
        return (T) be;
    }

    /** The four cells of a machine built by {@link #build}. */
    private static BlockPos[] cells(GameTestHelper h) {
        BlockPos o = h.absolutePos(ORIGIN);
        return new BlockPos[]{o, o.relative(FACING), o.above(), o.relative(FACING).above()};
    }

    private static void click(GameTestHelper h, Player player, BlockPos abs) {
        BlockState state = h.getLevel().getBlockState(abs);
        state.use(h.getLevel(), player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false));
    }

    private static int count(ItemStackHandler handler, Item item) {
        int n = 0;
        for (int i = 0; i < handler.getSlots(); i++) {
            if (handler.getStackInSlot(i).is(item)) {
                n += handler.getStackInSlot(i).getCount();
            }
        }
        return n;
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new net.minecraft.gametest.framework.GameTestAssertException(what);
        }
    }

    @GameTest(template = "empty")
    public static void everyCellOfTheMachineTakesABucket(GameTestHelper h) {
        MilkerBlockEntity be = build(h, ModRegistry.MILKER.get());
        Player player = h.makeMockPlayer();
        BlockPos[] cells = cells(h);
        for (int i = 0; i < cells.length; i++) {
            check(h.getLevel().getBlockState(cells[i]).is(ModRegistry.MILKER.get()), "cell " + i + " is not part of the machine");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
            click(h, player, cells[i]);
            check(be.inputCount(Items.BUCKET) == i + 1, "clicking cell " + i + " loaded nothing");
            check(player.getMainHandItem().isEmpty(), "the bucket stayed in the hand after clicking cell " + i);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void milkerHoldsEightStacksOfBuckets(GameTestHelper h) {
        MilkerBlockEntity be = build(h, ModRegistry.MILKER.get());
        Player player = h.makeMockPlayer();
        for (int i = 0; i < 9; i++) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET, 16));
            click(h, player, cells(h)[0]);
        }
        check(be.inputCount(Items.BUCKET) == 128, "expected 128 buckets, got " + be.inputCount(Items.BUCKET));
        check(player.getMainHandItem().getCount() == 16, "the ninth stack should have stayed in the hand");
        check(be.output().getSlots() >= 128, "a full load of buckets must fit into the output as milk");
        check(!be.isInputValid(new ItemStack(Items.GLASS_BOTTLE)), "bottles must be refused while there is no milk bottle item");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = STAND_TIME)
    public static void milkerFillsBucketsAndSneakingTakesThem(GameTestHelper h) {
        MilkerBlockEntity be = build(h, ModRegistry.MILKER.get());
        h.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        h.spawn(EntityType.COW, new BlockPos(2, 1, 4));
        be.input().insertItem(0, new ItemStack(Items.BUCKET, 2), false);
        h.succeedWhen(() -> {
            check(count(be.output(), Items.MILK_BUCKET) == 2, "milk buckets so far: " + count(be.output(), Items.MILK_BUCKET));
            check(be.seen() == 2, "the machine should have seen two cows, saw " + be.seen());
            Player player = h.makeMockPlayer();
            player.setShiftKeyDown(true);
            click(h, player, cells(h)[3]); // the far upper cell, sneaking with an empty hand
            check(player.getInventory().countItem(Items.MILK_BUCKET) == 2, "the player did not get the milk");
            check(be.outputCount() == 0, "the output was not emptied");
        });
    }

    @GameTest(template = "empty", timeoutTicks = STAND_TIME, batch = "bottles")
    public static void milkerFillsFourBottlesAMilking(GameTestHelper h) {
        MilkerBlockEntity.milkBottleForTests = Items.HONEY_BOTTLE;
        MilkerBlockEntity be = build(h, ModRegistry.MILKER.get());
        h.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        h.spawn(EntityType.COW, new BlockPos(2, 1, 4));
        Player player = h.makeMockPlayer();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE, 6));
        click(h, player, cells(h)[1]);
        check(be.inputCount(Items.GLASS_BOTTLE) == 6, "the bottles were not loaded");
        boolean[] sawFour = {false};
        h.succeedWhen(() -> {
            int milk = count(be.output(), Items.HONEY_BOTTLE);
            if (milk == 4) {
                sawFour[0] = true; // the first milking: four bottles, two left for the next one
                check(be.inputCount(Items.GLASS_BOTTLE) == 2, "four bottles should have been used");
            }
            check(milk == 6 && sawFour[0], "bottles of milk so far: " + milk);
            check(be.inputCount() == 0, "all bottles should be used up");
        });
    }

    @AfterBatch(batch = "bottles")
    public static void forgetTheTestBottle(ServerLevel level) {
        MilkerBlockEntity.milkBottleForTests = null;
    }

    @GameTest(template = "empty", timeoutTicks = STAND_TIME)
    public static void shearerGoesOnWithTheNextShears(GameTestHelper h) {
        ShearerBlockEntity be = build(h, ModRegistry.SHEARER.get());
        Sheep a = h.spawn(EntityType.SHEEP, new BlockPos(2, 1, 2));
        Sheep b = h.spawn(EntityType.SHEEP, new BlockPos(2, 1, 6));
        ItemStack worn = new ItemStack(Items.SHEARS);
        worn.setDamageValue(worn.getMaxDamage() - 1); // one cut left
        Player player = h.makeMockPlayer();
        for (ItemStack shears : new ItemStack[]{worn, new ItemStack(Items.SHEARS), new ItemStack(Items.SHEARS)}) {
            player.setItemInHand(InteractionHand.MAIN_HAND, shears);
            click(h, player, cells(h)[2]);
        }
        check(be.inputCount() == 3, "three pairs of shears should be loaded, got " + be.inputCount());
        h.succeedWhen(() -> {
            check(a.isSheared() && b.isSheared(), "both sheep should be shorn");
            check(be.inputCount() == 2, "the worn shears should have broken, left: " + be.inputCount());
            check(be.outputCount() >= 2, "wool in the machine: " + be.outputCount());
            check(be.seen() == 2 && be.ready() == 0, "status says " + be.seen() + " sheep, " + be.ready() + " to shear");
        });
    }

    @GameTest(template = "empty")
    public static void shearerHoldsThirtyTwoPairs(GameTestHelper h) {
        ShearerBlockEntity be = build(h, ModRegistry.SHEARER.get());
        Player player = h.makeMockPlayer();
        for (int i = 0; i < 33; i++) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
            click(h, player, cells(h)[i % 4]);
        }
        check(be.inputCount() == 32, "expected 32 pairs of shears, got " + be.inputCount());
        check(!player.getMainHandItem().isEmpty(), "the 33rd pair should have stayed in the hand");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = LONG_ENOUGH)
    public static void shearerLeavesTheWoolOnTheSheepWhenItIsFull(GameTestHelper h) {
        ShearerBlockEntity be = build(h, ModRegistry.SHEARER.get());
        Sheep sheep = h.spawnWithNoFreeWill(EntityType.SHEEP, new BlockPos(2, 1, 2));
        be.input().insertItem(0, new ItemStack(Items.SHEARS), false);
        for (int i = 0; i < be.output().getSlots(); i++) {
            be.output().setStackInSlot(i, new ItemStack(Items.STONE, 64));
        }
        h.runAfterDelay(250, () -> { // more than two working rounds
            check(!sheep.isSheared(), "the sheep was shorn although the machine is full");
            check(be.ready() == 1, "the waiting sheep should be counted as ready, got " + be.ready());
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = LONG_ENOUGH)
    public static void eggCollectorPicksEggsUp(GameTestHelper h) {
        EggCollectorBlockEntity be = build(h, ModRegistry.EGG_COLLECTOR.get());
        h.spawnItem(Items.EGG, 2.5F, 1.5F, 2.5F);
        h.spawnItem(Items.FEATHER, 6.5F, 1.5F, 6.5F);
        h.succeedWhen(() -> {
            check(count(be.output(), Items.EGG) == 1, "eggs in the machine: " + count(be.output(), Items.EGG));
            check(be.outputCount() == 1, "only the egg should have been taken");
        });
    }

    @GameTest(template = "empty")
    public static void machineSavedByAnOlderVersionGetsTheNewSlots(GameTestHelper h) {
        ShearerBlockEntity be = build(h, ModRegistry.SHEARER.get());
        ItemStackHandler oldIn = new ItemStackHandler(1);
        oldIn.setStackInSlot(0, new ItemStack(Items.SHEARS));
        ItemStackHandler oldOut = new ItemStackHandler(9);
        oldOut.setStackInSlot(8, new ItemStack(Items.WHITE_WOOL, 5));
        CompoundTag tag = be.saveWithoutMetadata();
        tag.put("In", oldIn.serializeNBT());
        tag.put("Out", oldOut.serializeNBT());
        be.load(tag);
        check(be.input().getSlots() == ShearerBlockEntity.IN_SLOTS, "input slots: " + be.input().getSlots());
        check(be.output().getSlots() == MachineBlockEntity.BIG_OUT_SLOTS, "output slots: " + be.output().getSlots());
        check(be.inputCount() == 1 && count(be.output(), Items.WHITE_WOOL) == 5, "the old contents were lost");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void clientIsToldWhatIsInside(GameTestHelper h) {
        MilkerBlockEntity be = build(h, ModRegistry.MILKER.get());
        be.input().insertItem(0, new ItemStack(Items.BUCKET, 3), false);
        check(be.getUpdatePacket() != null, "no update packet");
        // What a client gets is exactly what describe() reads from.
        MilkerBlockEntity client = new MilkerBlockEntity(be.getBlockPos(), be.getBlockState());
        client.load(be.getUpdateTag());
        check(client.inputCount(Items.BUCKET) == 3, "the client copy has " + client.inputCount(Items.BUCKET) + " buckets");
        check(!client.describe().isEmpty(), "nothing to show");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void sneakingTakesOnlyWhatThePlayerCanCarry(GameTestHelper h) {
        MilkerBlockEntity be = build(h, ModRegistry.MILKER.get());
        for (int i = 0; i < be.output().getSlots(); i++) {
            be.output().setStackInSlot(i, new ItemStack(Items.MILK_BUCKET));
        }
        int full = be.outputCount();
        Player player = h.makeMockPlayer();
        player.setShiftKeyDown(true);
        click(h, player, cells(h)[0]);
        int carried = player.getInventory().countItem(Items.MILK_BUCKET);
        check(carried == 36, "an empty inventory takes 36 buckets, took " + carried);
        check(be.outputCount() == full - 36, "the rest should stay in the machine, left: " + be.outputCount());
        check(h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(h.absolutePos(ORIGIN)).inflate(6)).isEmpty(), "buckets were thrown on the ground");
        click(h, player, cells(h)[0]); // a full inventory: nothing moves, nothing drops
        check(be.outputCount() == full - 36, "a full inventory must not take anything");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = STAND_TIME)
    public static void milkerUsesTheBucketsBehindBottlesItCannotFill(GameTestHelper h) {
        MilkerBlockEntity be = build(h, ModRegistry.MILKER.get());
        h.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        be.input().setStackInSlot(0, new ItemStack(Items.GLASS_BOTTLE, 8)); // no milk bottle item in this game
        be.input().setStackInSlot(1, new ItemStack(Items.BUCKET));
        h.succeedWhen(() -> {
            check(count(be.output(), Items.MILK_BUCKET) == 1, "the bucket was not used");
            check(be.inputCount(Items.GLASS_BOTTLE) == 8, "the bottles should be untouched");
        });
    }

    // ---- the fisher ---------------------------------------------------------------------------------

    // Its own batch: it shortens the fisher's settings, which no other test may see.
    @GameTest(template = "empty", batch = "fisher", timeoutTicks = 500)
    public static void fisherTakesNineRodsAndGoesOnWhenOneBreaks(GameTestHelper h) {
        run(h, 2, "autofeeder config fisherIntervalTicks 100");
        run(h, 2, "autofeeder config fisherMinWater 1");
        FisherBlockEntity be = build(h, ModRegistry.FISHER.get());
        // A waterlogged slab is water that stays where it is put.
        h.setBlock(ORIGIN.offset(-2, 0, 0), Blocks.STONE_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.WATERLOGGED, true));
        ItemStack worn = new ItemStack(Items.FISHING_ROD);
        worn.setDamageValue(worn.getMaxDamage() - 1);
        be.input().setStackInSlot(0, worn);
        for (int i = 1; i < FisherBlockEntity.IN_SLOTS; i++) {
            be.input().setStackInSlot(i, new ItemStack(Items.FISHING_ROD));
        }
        check(be.input().getSlots() == 9 && be.output().getSlots() == 256, "slots: " + be.input().getSlots() + " / " + be.output().getSlots());
        check(!be.input().isItemValid(0, new ItemStack(Items.STICK)), "a stick is not a rod");
        // Its window: the last of the 256 slots is on the tenth page and can be emptied from there.
        Player player = h.makeMockPlayer();
        MachineMenu menu = new MachineMenu(1, player.getInventory(), be);
        check(menu.outPages() == 10 && menu.inPages() == 1, "pages: " + menu.inPages() + " / " + menu.outPages());
        be.output().setStackInSlot(255, new ItemStack(Items.COD, 5));
        menu.quickMoveStack(player, FisherBlockEntity.IN_SLOTS + 255);
        check(player.getInventory().countItem(Items.COD) == 5 && be.outputCount() == 0, "the cod on the last page did not come out");
        h.succeedWhen(() -> {
            // The worn rod broke on the first catch and the second catch used the next one.
            check(be.inputCount() == 8, "rods left: " + be.inputCount());
            check(be.input().getStackInSlot(1).getDamageValue() >= 1, "the second rod has not been used yet");
            check(be.outputCount() >= 2, "catches: " + be.outputCount());
            run(h, 2, "autofeeder config fisherIntervalTicks reset");
            run(h, 2, "autofeeder config fisherMinWater reset");
        });
    }

    // ---- the window ---------------------------------------------------------------------------------

    @GameTest(template = "empty")
    public static void windowMovesThingsBothWaysAndKeepsTheRules(GameTestHelper h) {
        MilkerBlockEntity be = build(h, ModRegistry.MILKER.get());
        Player player = h.makeMockPlayer();
        MachineMenu menu = new MachineMenu(1, player.getInventory(), be);
        int machineSlots = MilkerBlockEntity.IN_SLOTS + MilkerBlockEntity.MILK_OUT_SLOTS;
        check(menu.slots.size() == machineSlots + 36, "slots in the window: " + menu.slots.size());

        // Shift-click a stack of buckets in the inventory: it goes into the machine.
        player.getInventory().setItem(9, new ItemStack(Items.BUCKET, 16));
        menu.quickMoveStack(player, machineSlots);
        check(be.inputCount(Items.BUCKET) == 16 && player.getInventory().getItem(9).isEmpty(), "the buckets were not loaded");

        // A second, smaller stack merges into the first one, and the machine notices (this is what goes to clients).
        be.input().extractItem(0, 10, false);
        player.getInventory().setItem(9, new ItemStack(Items.BUCKET, 4));
        menu.quickMoveStack(player, machineSlots);
        MilkerBlockEntity client = new MilkerBlockEntity(be.getBlockPos(), be.getBlockState());
        client.load(be.getUpdateTag());
        check(be.inputCount(Items.BUCKET) == 10 && client.inputCount(Items.BUCKET) == 10, "merged buckets: " + be.inputCount(Items.BUCKET));

        // Something the machine has no use for stays where it is.
        player.getInventory().setItem(10, new ItemStack(Items.STONE, 3));
        menu.quickMoveStack(player, machineSlots + 1);
        check(player.getInventory().getItem(10).getCount() == 3 && be.inputCount() == 10, "stone must not go in");
        check(!menu.getSlot(0).mayPlace(new ItemStack(Items.STONE)), "an input slot accepted stone");
        check(!menu.getSlot(MilkerBlockEntity.IN_SLOTS).mayPlace(new ItemStack(Items.BUCKET)), "an output slot accepted an item");

        // Milk on the last page comes out with a shift-click, and the take-all button empties the rest.
        int last = MilkerBlockEntity.MILK_OUT_SLOTS - 1;
        be.output().setStackInSlot(last, new ItemStack(Items.MILK_BUCKET));
        menu.quickMoveStack(player, MilkerBlockEntity.IN_SLOTS + last);
        check(be.outputCount() == 0 && player.getInventory().countItem(Items.MILK_BUCKET) == 1, "the milk did not come out");
        for (int i = 0; i < 5; i++) {
            be.output().setStackInSlot(i * 20, new ItemStack(Items.MILK_BUCKET));
        }
        check(menu.clickMenuButton(player, MachineMenu.BUTTON_TAKE_ALL), "the button did nothing");
        check(be.outputCount() == 0 && player.getInventory().countItem(Items.MILK_BUCKET) == 6, "take all left " + be.outputCount());
        check(menu.outPages() == 5 && menu.inPages() == 1, "pages: " + menu.inPages() + " / " + menu.outPages());
        h.succeed();
    }

    // ---- the trough -----------------------------------------------------------------------------------

    private static FeedTroughBlockEntity buildTrough(GameTestHelper h) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                boolean wall = x == 0 || z == 0 || x == 8 || z == 8;
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                if (wall) { // a pen, so animals that can walk stay with the trough
                    h.setBlock(new BlockPos(x, 1, z), Blocks.GLASS);
                    h.setBlock(new BlockPos(x, 2, z), Blocks.GLASS);
                }
            }
        }
        h.setBlock(ORIGIN, ModRegistry.TROUGH.get());
        if (!(h.getBlockEntity(ORIGIN) instanceof FeedTroughBlockEntity be)) {
            throw new IllegalStateException("no trough block entity");
        }
        return be;
    }

    private static FeedTroughBlockEntity.Stat statOf(FeedTroughBlockEntity be, EntityType<?> type) {
        for (FeedTroughBlockEntity.Stat s : be.stats()) {
            if (s.type == type) {
                return s;
            }
        }
        return null;
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void troughBreedsCowsAndCountsThem(GameTestHelper h) {
        FeedTroughBlockEntity be = buildTrough(h);
        h.spawn(EntityType.COW, new BlockPos(3, 1, 3));
        h.spawn(EntityType.COW, new BlockPos(5, 1, 5));
        be.items().insertItem(0, new ItemStack(Items.WHEAT, 8), false);
        h.succeedWhen(() -> {
            FeedTroughBlockEntity.Stat cows = statOf(be, EntityType.COW);
            check(cows != null, "the trough has not seen the cows yet");
            check(cows.babies == 1 && cows.total == 3, "cows: " + cows.total + ", babies: " + cows.babies);
            check(cows.cooldown == 2 && cows.ready == 0, "the parents should be on cooldown: " + cows.cooldown);
            check(!cows.is(FeedTroughBlockEntity.Stat.PAUSED), "a pair that bred must not be paused");
            // The client learns the same numbers.
            FeedTroughBlockEntity client = new FeedTroughBlockEntity(be.getBlockPos(), be.getBlockState());
            client.load(be.getUpdateTag());
            FeedTroughBlockEntity.Stat seen = statOf(client, EntityType.COW);
            check(seen != null && seen.total == 3 && seen.babies == 1, "the client copy does not know about the calf");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 4000)
    public static void troughPausesASpeciesThatNeverBreeds(GameTestHelper h) {
        FeedTroughBlockEntity be = buildTrough(h);
        // Two cows that cannot move: they eat, fall in love, and never get together.
        h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 2));
        h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(6, 1, 6));
        be.items().insertItem(0, new ItemStack(Items.WHEAT, 64), false);
        int[] wheatWhenPaused = {-1};
        long[] pausedAt = {-1};
        h.succeedWhen(() -> {
            FeedTroughBlockEntity.Stat cows = statOf(be, EntityType.COW);
            check(cows != null && cows.is(FeedTroughBlockEntity.Stat.PAUSED), "not paused yet");
            int wheat = count(be.items(), Items.WHEAT);
            if (pausedAt[0] < 0) {
                pausedAt[0] = h.getTick();
                wheatWhenPaused[0] = wheat;
            }
            check(wheatWhenPaused[0] == 64 - 2 * FeederRules.BREED_FAILURES_BEFORE_PAUSE,
                    "two feedings of two cows should be gone when it pauses, wheat left then: " + wheatWhenPaused[0]);
            // Three more rounds must go by without a single piece of food being used.
            check(h.getTick() - pausedAt[0] >= 300, "watching the paused trough");
            check(wheat == wheatWhenPaused[0], "food was used while paused: " + wheat);
            check(cows.ready == 2, "the cows should be waiting unfed, ready: " + cows.ready);
            check(be.describe().stream().anyMatch(c -> c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                            && tc.getKey().equals("info.autofeeder.paused")),
                    "the player is not told about the pause");
        });
    }

    @GameTest(template = "empty", timeoutTicks = LONG_ENOUGH)
    public static void troughSaysWhenTheFoodIsNotToTheirTaste(GameTestHelper h) {
        FeedTroughBlockEntity be = buildTrough(h);
        h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 1, 2));
        h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(6, 1, 6));
        be.items().insertItem(0, new ItemStack(Items.WHEAT, 8), false);
        h.succeedWhen(() -> {
            FeedTroughBlockEntity.Stat pigs = statOf(be, EntityType.PIG);
            check(pigs != null && pigs.is(FeedTroughBlockEntity.Stat.NO_FOOD), "pigs next to wheat should be flagged");
            check(pigs.ready == 2 && count(be.items(), Items.WHEAT) == 8, "nothing should have been eaten");
        });
    }

    // ---- the command ------------------------------------------------------------------------------------

    private static int run(GameTestHelper h, int permission, String command) {
        var server = h.getLevel().getServer();
        return server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withPermission(permission).withSuppressedOutput(), command);
    }

    // On its own batch: it changes settings every trough reads, and must not do that under another test's feet.
    @GameTest(template = "empty", batch = "command")
    public static void operatorsChangeSettingsInTheGame(GameTestHelper h) {
        int before = FeederConfig.MAX_SAME_TYPE_NEARBY.get();
        try {
            run(h, 2, "autofeeder config maxSameTypeNearby 30");
            check(FeederConfig.MAX_SAME_TYPE_NEARBY.get() == 30, "the cap should be 30, is " + FeederConfig.MAX_SAME_TYPE_NEARBY.get());

            run(h, 2, "autofeeder config maxSameTypeNearby 999"); // above the allowed 64
            run(h, 2, "autofeeder config maxSameTypeNearby lots");
            check(FeederConfig.MAX_SAME_TYPE_NEARBY.get() == 30, "a value out of range or not a number must be refused");

            run(h, 0, "autofeeder config maxSameTypeNearby 5"); // not an operator
            check(FeederConfig.MAX_SAME_TYPE_NEARBY.get() == 30, "a player without operator rights changed a setting");

            run(h, 2, "autofeeder config collectXp false");
            check(!FeederConfig.COLLECT_XP.get(), "a yes/no setting was not changed");
            run(h, 2, "autofeeder config blacklist minecraft:cow, minecraft:pig");
            check(FeederConfig.BLACKLIST.get().equals(java.util.List.of("minecraft:cow", "minecraft:pig")), "blacklist: " + FeederConfig.BLACKLIST.get());
            run(h, 2, "autofeeder config autoDoorCloseMargin 1.5");
            check(FeederConfig.AUTO_DOOR_CLOSE_MARGIN.get() == 1.5, "a decimal setting was not changed");

            run(h, 2, "autofeeder config maxSameTypeNearby reset");
            check(FeederConfig.MAX_SAME_TYPE_NEARBY.get() == 12, "reset should give the default 12");
            check(run(h, 2, "autofeeder config") > 20, "the list of settings is too short");
            check(run(h, 2, "autofeeder config noSuchThing 1") == 0, "an unknown setting was accepted");
        } finally {
            for (String key : new String[]{"collectXp", "blacklist", "autoDoorCloseMargin"}) {
                run(h, 2, "autofeeder config " + key + " reset");
            }
            run(h, 2, "autofeeder config maxSameTypeNearby " + before);
        }
        check(FeederConfig.COLLECT_XP.get() && FeederConfig.BLACKLIST.get().isEmpty(), "the settings were not put back");
        h.succeed();
    }

    /** What the recipe of a machine gives, read from the server's own recipes. */
    private static ItemStack crafted(GameTestHelper h, String name) {
        var recipe = h.getLevel().getRecipeManager().byKey(new net.minecraft.resources.ResourceLocation(AutoFeederMod.MODID, name)).orElseThrow();
        return recipe.getResultItem(h.getLevel().registryAccess()).copy();
    }

    private static MachineBlockEntity place(GameTestHelper h, Block block, BlockPos rel, ItemStack item) {
        ServerLevel level = h.getLevel();
        BlockPos abs = h.absolutePos(rel);
        BlockState state = block.defaultBlockState();
        level.setBlock(abs, state, Block.UPDATE_ALL);
        block.setPlacedBy(level, abs, state, null, item);
        return (MachineBlockEntity) level.getBlockEntity(abs);
    }

    @GameTest(template = "empty")
    public static void aCraftedMachineComesWithTheToolOfItsRecipe(GameTestHelper h) {
        Object[][] machines = {
                {"fisher", ModRegistry.FISHER.get(), Items.FISHING_ROD},
                {"shearer", ModRegistry.SHEARER.get(), Items.SHEARS},
                {"milker", ModRegistry.MILKER.get(), Items.BUCKET}};
        int x = 1;
        for (Object[] m : machines) {
            Block block = (Block) m[1];
            Item tool = (Item) m[2];
            ItemStack item = crafted(h, (String) m[0]);
            check(item.is(block.asItem()) && item.hasTag() && item.getTag().getBoolean(MachineBlockEntity.WITH_TOOL), m[0] + ": the recipe's result is not marked");
            MachineBlockEntity fresh = place(h, block, new BlockPos(x, 1, 1), item);
            check(count(fresh.input(), tool) == 1, m[0] + ": a crafted machine should hold one tool, holds " + count(fresh.input(), tool));
            // What a broken machine drops has no mark: placing that again must not make a second tool.
            MachineBlockEntity again = place(h, block, new BlockPos(x, 1, 5), new ItemStack(block));
            check(count(again.input(), tool) == 0, m[0] + ": a machine placed a second time made a tool out of nothing");
            x += 3;
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void twoSmallTroughsSideBySideBecomeALongOne(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Block small = ModRegistry.TROUGH.get();
        BlockPos first = h.absolutePos(new BlockPos(2, 1, 2)), second = first.east(), third = first.south(), apart = first.offset(4, 0, 4);
        level.setBlock(first, small.defaultBlockState(), Block.UPDATE_ALL);
        small.setPlacedBy(level, first, small.defaultBlockState(), null, ItemStack.EMPTY);
        check(level.getBlockState(first).is(small), "a trough with nothing beside it must stay small");
        ((FeedTroughBlockEntity) level.getBlockEntity(first)).items().setStackInSlot(3, new ItemStack(Items.WHEAT, 40));
        ((FeedTroughBlockEntity) level.getBlockEntity(first)).addXp(7);

        level.setBlock(second, small.defaultBlockState(), Block.UPDATE_ALL);
        small.setPlacedBy(level, second, small.defaultBlockState(), null, ItemStack.EMPTY);
        Block longOne = ModRegistry.TROUGH_LONG.get();
        check(level.getBlockState(first).is(longOne) && level.getBlockState(second).is(longOne), "the two did not become a long trough");
        check(level.getBlockState(first).getValue(TwoPartBlock.PART) == TwoPartBlock.Part.FOOT
                && level.getBlockState(first).getValue(TwoPartBlock.FACING) == Direction.EAST
                && level.getBlockState(second).getValue(TwoPartBlock.PART) == TwoPartBlock.Part.HEAD, "the halves do not belong together");
        check(level.getBlockEntity(first) instanceof LongFeedTroughBlockEntity, "no long trough entity");
        FeedTroughBlockEntity joined = (FeedTroughBlockEntity) level.getBlockEntity(first);
        check(joined.items().getStackInSlot(3).getCount() == 40 && joined.storedXp() == 7, "what the first trough held was lost");
        check(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(first).inflate(3)).isEmpty(), "joining dropped something");

        // A third beside a long one stays small; so does one placed while sneaking.
        level.setBlock(third, small.defaultBlockState(), Block.UPDATE_ALL);
        small.setPlacedBy(level, third, small.defaultBlockState(), null, ItemStack.EMPTY);
        check(level.getBlockState(third).is(small) && level.getBlockState(first).is(longOne), "a third trough must leave the long one alone");
        Player sneaking = h.makeMockPlayer();
        sneaking.setShiftKeyDown(true);
        level.setBlock(apart, small.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(apart.east(), small.defaultBlockState(), Block.UPDATE_ALL);
        small.setPlacedBy(level, apart.east(), small.defaultBlockState(), sneaking, ItemStack.EMPTY);
        check(level.getBlockState(apart).is(small) && level.getBlockState(apart.east()).is(small), "sneaking should keep two troughs apart");
        h.succeed();
    }

    /** A loop of rail 5 by 3 under the ceiling of the test room, the stations in a row over one side. Returns the motor. */
    private static LineMotorBlockEntity line(GameTestHelper h) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        for (int x = 1; x <= 5; x++) {
            for (int z = 1; z <= 3; z++) {
                if (x == 1 || x == 5 || z == 1 || z == 3) {
                    h.setBlock(new BlockPos(x, 5, z), ModRegistry.LINE_RAIL.get());
                }
            }
        }
        h.setBlock(new BlockPos(1, 5, 2), ModRegistry.LINE_MOTOR.get());
        h.setBlock(new BlockPos(2, 5, 1), ModRegistry.LINE_GRABBER.get());
        h.setBlock(new BlockPos(3, 5, 1), ModRegistry.LINE_BLADE.get());
        h.setBlock(new BlockPos(4, 5, 1), ModRegistry.LINE_ARM.get());
        h.setBlock(new BlockPos(4, 1, 1), Blocks.CHEST);
        LineMotorBlockEntity motor = (LineMotorBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(1, 5, 2)));
        motor.setHeading(Direction.NORTH);
        return motor;
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void lineRetriesOnlyTheUnacceptedRemainder(GameTestHelper h) {
        line(h).setHalted(true);
        var arm = (LineStationBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 5, 1)));
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 1, 1)));
        for (int i = 0; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Items.BEEF, 64));
        chest.setItem(0, new ItemStack(Items.BEEF, 62));
        LineMotorBlockEntity.deliver(arm, java.util.List.of(new ItemStack(Items.BEEF, 5)));
        check(arm.blocked() && chest.getItem(0).getCount() == 64, "only two should fit");
        check(!arm.getUpdateTag().contains("Output"), "inventory leaked to client");
        arm.load(arm.saveWithoutMetadata());
        check(arm.blocked(), "lost remainder after save");
        chest.setItem(1, ItemStack.EMPTY);
        h.runAfterDelay(24, () -> {
            check(!arm.blocked() && chest.getItem(1).getCount() == 3, "retry lost or duplicated items");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void fullTankReturnsBucketOnlyAfterFilling(GameTestHelper h) {
        line(h);
        var at = new BlockPos(4, 1, 1);
        h.setBlock(at, ModRegistry.LINE_TANK.get());
        var arm = (LineStationBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 5, 1)));
        var tank = (LineTankBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(at));
        var go = net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        var water = new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 32000);
        tank.column().fill(water, go);
        LineMotorBlockEntity.deliver(arm, java.util.List.of(new ItemStack(Items.WATER_BUCKET)));
        check(arm.blocked() && arm.stream().isEmpty() && arm.tool().isEmpty(), "premature pour into full tank");
        tank.column().drain(1000, go);
        h.runAfterDelay(23, () -> {
            check(!arm.blocked() && tank.fluid().getAmount() == 32000, "held bucket did not refill tank");
            check(arm.tool().is(Items.BUCKET) && arm.tool().getCount() == 1, "bucket lost or duplicated");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void armOpensTrashOnlyForAReceipt(GameTestHelper h) {
        line(h);
        BlockPos pos = new BlockPos(4, 1, 1);
        h.setBlock(pos, ModRegistry.TRASH_CAN.get());
        var arm = (LineStationBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 5, 1)));
        LineMotorBlockEntity.deliver(arm, java.util.List.of(new ItemStack(Items.FEATHER)));
        check(h.getLevel().getBlockState(h.absolutePos(pos)).getValue(TrashCanBlock.OPEN), "trash stayed shut");
        h.runAfterDelay(10, () -> LineMotorBlockEntity.deliver(arm, java.util.List.of(new ItemStack(Items.BONE))));
        h.runAfterDelay(20, () -> check(h.getLevel().getBlockState(h.absolutePos(pos)).getValue(TrashCanBlock.OPEN), "lid shut during second drop"));
        h.runAfterDelay(32, () -> {
            check(!h.getLevel().getBlockState(h.absolutePos(pos)).getValue(TrashCanBlock.OPEN), "trash stayed open");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void emptyHookPassesIdleGrabber(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "missing hook");
        h.runAfterDelay(49, () -> {
            var at = motor.place(motor.hooks().get(0), 0, new Direction[1]);
            check(at.x > h.absolutePos(new BlockPos(2, 5, 1)).getX() + 0.51, "hook waited at idle grabber");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void tankColumnHasOneMouth(GameTestHelper h) {
        var base = new BlockPos(2, 1, 2);
        for (int i = 0; i < 3; i++) h.setBlock(base.above(i), ModRegistry.LINE_TANK.get());
        h.runAfterDelay(4, () -> {
            for (int i = 0; i < 3; i++) {
                var state = h.getLevel().getBlockState(h.absolutePos(base.above(i)));
                check(state.getValue(LineTankBlock.TOP) == (i == 2) && state.getValue(LineTankBlock.BOTTOM) == (i == 0), "wrong tank ends: tank " + i + " is " + state + ", t " + h.getTick());
            }
            h.setBlock(base.above(2), Blocks.AIR);
            check(h.getLevel().getBlockState(h.absolutePos(base.above())).getValue(LineTankBlock.TOP), "new top stayed closed");
            h.succeed();
        });
    }

    /** A monitor in a test looks no further than its own plot: the next test's grabber is 14 blocks on. */
    private static LineMonitorBlockEntity monitor(GameTestHelper h) {
        return monitor(h, new BlockPos(6, 1, 5));
    }

    private static LineMonitorBlockEntity monitor(GameTestHelper h, BlockPos at) {
        h.setBlock(at, ModRegistry.LINE_MONITOR.get());
        LineMonitorBlockEntity monitor = (LineMonitorBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(at));
        while (monitor.range() != 8) {
            monitor.nextRange();
        }
        return monitor;
    }

    /** lineKeep is 2. Two cows under the grabber and two behind a fence: a pen of two is left alone, a monitored range of four is not. */
    @GameTest(template = "empty", timeoutTicks = 500)
    public static void monitorCountsTheWholeRangeNotThePen(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        for (int z = 5; z <= 8; z++) {
            h.setBlock(new BlockPos(6, 1, z), Blocks.OAK_FENCE);
            h.setBlock(new BlockPos(8, 1, z), Blocks.OAK_FENCE);
        }
        h.setBlock(new BlockPos(7, 1, 5), Blocks.OAK_FENCE);
        h.setBlock(new BlockPos(7, 1, 8), Blocks.OAK_FENCE);
        var free = java.util.List.of(h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 1)), h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 2)));
        var penned = java.util.List.of(h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(7, 1, 6)), h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(7, 1, 7)));
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the first hook was refused: " + motor.status());
        check(motor.addHook(h.absolutePos(new BlockPos(5, 5, 3))) == null, "the second hook was refused");
        h.runAfterDelay(150, () -> {
            check(free.stream().allMatch(net.minecraft.world.entity.LivingEntity::isAlive), "without a monitor two cows in a pen are what is kept, and one was taken");
            h.setBlock(new BlockPos(6, 1, 4), ModRegistry.LINE_MONITOR.get());
            LineMonitorBlockEntity monitor = (LineMonitorBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(6, 1, 4)));
            while (monitor.range() != 8) {
                monitor.nextRange();
            }
            var cows = monitor.herds().stream().filter(herd -> herd.type() == EntityType.COW).findFirst().orElse(null);
            check(cows != null && cows.adults() == 4 && cows.keep() == 2 && cows.spare() == 2, "the monitor should see four cows, two to spare: " + monitor.herds());
            check(monitor.grabbers() == 1, "the monitor should see the grabber: " + monitor.grabbers());
        });
        h.runAfterDelay(450, () -> {
            check(free.stream().noneMatch(net.minecraft.world.entity.LivingEntity::isAlive), "with four cows in the range both under the grabber go");
            check(penned.stream().allMatch(net.minecraft.world.entity.LivingEntity::isAlive), "a cow the grabber cannot reach was taken");
            h.succeed();
        });
    }

    private static LineMonitorBlockEntity.Herd cows(LineMonitorBlockEntity monitor) {
        return monitor.herds().stream().filter(herd -> herd.type() == EntityType.COW).findFirst().orElse(null);
    }

    /**
     * Cows are given the far grabber, and that grabber is taken away: the cows under the near one wait, they are not
     * handed to it. The grabber comes back and is theirs again by itself. Only "the next one" on the screen moves them.
     */
    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void monitorWaitsForTheGrabberAKindWasGiven(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        BlockPos far = new BlockPos(5, 5, 2);
        h.setBlock(far, ModRegistry.LINE_GRABBER.get());
        java.util.List<net.minecraft.world.entity.animal.Cow> cows = new java.util.ArrayList<>();
        for (BlockPos at : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 1), new BlockPos(1, 1, 2), new BlockPos(2, 1, 2)}) {
            cows.add(h.spawnWithNoFreeWill(EntityType.COW, at));
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the first hook was refused: " + motor.status());
        LineMonitorBlockEntity monitor = monitor(h);
        monitor.toggleHeld(EntityType.COW); // until the line has found its loop and the monitor its grabbers
        h.runAfterDelay(30, () -> {
            monitor.nextGate(EntityType.COW);
            check(cows(monitor).gate() == 1 && h.absolutePos(far).equals(cows(monitor).gateAt()), "cows should be sent to the far grabber: " + cows(monitor));
            monitor.toggleHeld(EntityType.COW);
            h.setBlock(far, ModRegistry.LINE_RAIL.get());
        });
        h.runAfterDelay(300, () -> {
            check(cows.stream().allMatch(net.minecraft.world.entity.LivingEntity::isAlive), "cows whose grabber is gone were taken by another");
            check(cows(monitor).gate() == -1, "the monitor should show that the cows' grabber is gone: " + cows(monitor));
            check(cows.stream().allMatch(cow -> cow.getX() < h.absolutePos(new BlockPos(3, 1, 1)).getX()), "cows whose grabber is gone were led somewhere");
            monitor.toggleLead(); // from here on it is about who takes them: they stay where they are
            h.setBlock(far, ModRegistry.LINE_GRABBER.get());
        });
        h.runAfterDelay(500, () -> {
            check(cows.stream().allMatch(net.minecraft.world.entity.LivingEntity::isAlive), "cows were taken by a grabber that is not theirs");
            check(cows(monitor).gate() == 1, "the grabber is back and should be the cows' again by itself: " + cows(monitor) + ", line " + motor.status());
            monitor.nextGate(EntityType.COW); // by hand: on to the grabber over them
            check(cows(monitor).gate() == 2, "the next grabber should be the near one: " + cows(monitor));
        });
        h.runAfterDelay(501, () -> h.succeedWhen(() -> check(cows.stream().anyMatch(cow -> !cow.isAlive()), "no cow was taken by the grabber the cows were given by hand; line " + motor.status())));
    }

    /** Running out: the cow that hangs is worked on, the empty hook that passes the grabber takes no other; back to work, and it does. */
    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void lineThatRunsOutTakesNothingNewAndFinishesWhatHangs(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        java.util.List<net.minecraft.world.entity.animal.Cow> cows = new java.util.ArrayList<>();
        for (BlockPos at : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 1), new BlockPos(1, 1, 2), new BlockPos(2, 1, 2)}) {
            cows.add(h.spawnWithNoFreeWill(EntityType.COW, at));
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the first hook was refused: " + motor.status());
        check(motor.addHook(h.absolutePos(new BlockPos(5, 5, 3))) == null, "the second hook was refused");
        long[] since = {-1, -1};
        h.onEachTick(() -> {
            long now = h.getLevel().getGameTime();
            long alive = cows.stream().filter(net.minecraft.world.entity.LivingEntity::isAlive).count();
            if (since[0] < 0) {
                if (alive == 3) { // the first is taken: from here on the line runs out
                    since[0] = now;
                    motor.setClearing(true);
                    check(motor.hold() == LineMotorBlockEntity.Hold.CLEARING && !motor.halted() && !motor.stopped(), "a line that runs out should move on and say so: " + motor.hold());
                }
            } else if (since[1] < 0) {
                check(alive == 3, "a line that runs out took another animal");
                if (now - since[0] == 500) {
                    check(motor.hooks().stream().noneMatch(hook -> hook.kind == LineMotorBlockEntity.LIVE), "what hung on the line was not worked on while it ran out");
                    check(motor.hooks().stream().anyMatch(hook -> hook.kind == LineMotorBlockEntity.EMPTY), "there should be an empty hook that went past the grabber");
                    since[1] = now;
                    motor.setClearing(false);
                }
            } else if (alive < 3) {
                h.succeed();
            }
        });
    }

    /** The spare of a kind are neither led nor taken while their line stands, runs out or has a signal, and the monitor says which it is. */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void monitorSaysWhatTheSpareWaitFor(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        java.util.List<net.minecraft.world.entity.animal.Cow> cows = new java.util.ArrayList<>();
        for (BlockPos at : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 1), new BlockPos(1, 1, 2), new BlockPos(2, 1, 2)}) {
            cows.add(h.spawnWithNoFreeWill(EntityType.COW, at));
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused: " + motor.status());
        LineMonitorBlockEntity monitor = monitor(h);
        monitor.toggleHeld(EntityType.COW);
        Runnable look = () -> {
            for (int i = 0; i < LineMonitorBlockEntity.RANGES.length; i++) {
                monitor.nextRange(); // once round: the same range, and it has looked again
            }
        };
        h.runAfterDelay(30, () -> {
            motor.setSwitchedOff(true);
            monitor.toggleHeld(EntityType.COW);
            LineMonitorBlockEntity.Herd herd = cows(monitor);
            check(herd.spare() == 2 && herd.takeable() == 0 && "halted".equals(herd.waitsFor()), "two spare cows that wait for a stopped line: " + herd);
            check(monitor.grabbers() == 1, "the grabber of a stopped line is still there");
            motor.setSwitchedOff(false);
            motor.setClearing(true);
            look.run();
            check("clearing".equals(cows(monitor).waitsFor()), "cows that wait for a line that runs out: " + cows(monitor));
            motor.setClearing(false);
            look.run();
            check(cows(monitor).waitsFor() == null && cows(monitor).takeable() == 2, "nothing in the way: " + cows(monitor));
            h.setBlock(new BlockPos(1, 6, 2), Blocks.REDSTONE_BLOCK);
            look.run();
            check("redstone".equals(cows(monitor).waitsFor()), "cows that wait for a line with a signal: " + cows(monitor));
            check(motor.hold() == LineMotorBlockEntity.Hold.REDSTONE, "the line should say so itself: " + motor.hold());
            motor.setSwitchedOff(true);
            check(motor.hold() == LineMotorBlockEntity.Hold.HALTED, "the switch is stronger than the signal: " + motor.hold());
            motor.setSwitchedOff(false);
        });
        h.runAfterDelay(300, () -> {
            check(cows.stream().allMatch(net.minecraft.world.entity.LivingEntity::isAlive), "a line with a signal took a cow");
            h.setBlock(new BlockPos(1, 6, 2), Blocks.AIR);
        });
        h.runAfterDelay(301, () -> h.succeedWhen(() -> check(cows.stream().anyMatch(cow -> !cow.isAlive()), "the signal is gone and no cow is taken: " + cows(monitor) + ", line " + motor.hold())));
    }

    /** A store that has what it was told to hold: the line says so, the monitor says the cows wait for it, and when there is room again they go. */
    @GameTest(template = "empty", timeoutTicks = 900, batch = "floor38")
    public static void monitorWaitsForAFullStore(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        hopper(h, new BlockPos(4, 1, 1), Direction.SOUTH);
        BlockPos at = new BlockPos(4, 1, 2);
        h.setBlock(at, ModRegistry.LINE_FRIDGE.get());
        var fridge = (LineFridgeBlockEntity) h.getBlockEntity(at);
        fridge.setStockLimit(1);
        fridge.items().insertItem(0, new ItemStack(Items.APPLE), false);
        java.util.List<net.minecraft.world.entity.animal.Cow> cows = new java.util.ArrayList<>();
        for (BlockPos cow : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 1), new BlockPos(1, 1, 2), new BlockPos(2, 1, 2)}) {
            cows.add(h.spawnWithNoFreeWill(EntityType.COW, cow));
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused: " + motor.status());
        LineMonitorBlockEntity monitor = monitor(h);
        h.runAfterDelay(200, () -> {
            check(motor.hold() == LineMotorBlockEntity.Hold.FULL, "the line should say its store is full: " + motor.hold());
            check(cows.stream().allMatch(net.minecraft.world.entity.LivingEntity::isAlive), "a line with a full store took a cow");
            check("full".equals(cows(monitor).waitsFor()) && cows(monitor).takeable() == 0, "cows that wait for room in the store: " + cows(monitor));
            fridge.items().extractItem(0, 1, false);
        });
        h.runAfterDelay(201, () -> h.succeedWhen(() -> check(cows.stream().anyMatch(cow -> !cow.isAlive()), "there is room again and no cow is taken: " + cows(monitor) + ", line " + motor.hold())));
    }

    /** A floor line that two overhead lines drop into runs while one of them is not stopped; with both stopped it stands, unless it has a signal of its own. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void floorSharedByTwoLinesStopsOnlyWhenBothDo(GameTestHelper h) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        belt(h, new BlockPos(2, 1, 1), Direction.SOUTH);
        belt(h, new BlockPos(2, 1, 2), Direction.SOUTH);
        chest(h, new BlockPos(2, 1, 3));
        BlockPos first = h.absolutePos(new BlockPos(2, 1, 1)), other = h.absolutePos(new BlockPos(2, 1, 2));
        BlockPos a = h.absolutePos(new BlockPos(0, 6, 0)), b = h.absolutePos(new BlockPos(0, 7, 0)); // where two motors would be
        var level = h.getLevel();
        try {
            check(!FloorPower.runs(level, first), "a floor line nothing feeds should stand");
            FloorPower.feed(level, a, new FloorPower.Feed(java.util.Set.of(first), true));
            FloorPower.feed(level, b, new FloorPower.Feed(java.util.Set.of(other), true));
            check(FloorPower.runs(level, first) && FloorPower.runs(level, other), "a fed floor line should run");
            FloorPower.feed(level, a, new FloorPower.Feed(java.util.Set.of(first), false));
            check(FloorPower.runs(level, first) && FloorPower.runs(level, other), "one line was stopped, and it stopped the floor it shares with another");
            FloorPower.feed(level, b, new FloorPower.Feed(java.util.Set.of(other), false));
            check(!FloorPower.runs(level, first) && !FloorPower.runs(level, other), "both lines are stopped and the floor runs on");
            h.setBlock(new BlockPos(3, 1, 2), Blocks.REDSTONE_BLOCK);
            check(FloorPower.runs(level, other) && FloorPower.runs(level, first), "a floor line with a signal of its own runs whatever the consoles say");
        } finally {
            FloorPower.feed(level, a, null);
            FloorPower.feed(level, b, null);
        }
        h.succeed();
    }

    private static void beef(GameTestHelper h, BlockPos at, int pieces) {
        ((net.minecraft.world.level.block.entity.ChestBlockEntity) h.getBlockEntity(at)).setItem(0, new ItemStack(Items.BEEF, pieces));
    }

    /**
     * An order for beef, from 2 up to 5. Five in the box: the line takes nothing new. Three: it stays so, and stays so
     * through a save. The box gone: the stock cannot be read, and that is not taken for nought. One: it works again.
     */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void orderKeepsTheStockBetweenItsTwoNumbers(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        BlockPos box = new BlockPos(4, 1, 1);
        beef(h, box, 5);
        java.util.List<net.minecraft.world.entity.animal.Cow> cows = new java.util.ArrayList<>();
        for (BlockPos at : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 1), new BlockPos(1, 1, 2), new BlockPos(2, 1, 2)}) {
            cows.add(h.spawnWithNoFreeWill(EntityType.COW, at));
        }
        check(motor.addOrder(new ItemStack(Items.BEEF, 9)), "the order was refused");
        check(!motor.addOrder(new ItemStack(Items.BEEF)), "the same product was ordered twice");
        motor.changeOrder(0, false, -14);
        motor.changeOrder(0, true, -59);
        LineMotorBlockEntity.Order order = motor.orders().get(0);
        check(order.low == 2 && order.high == 5, "from 2 up to 5, not from " + order.low + " up to " + order.high);
        check(order.known && order.count == 5 && !order.producing && motor.ordersMet(), "five in the box is enough: " + order.count + ", known " + order.known + ", working " + order.producing);
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused: " + motor.status());
        check(motor.hold() == LineMotorBlockEntity.Hold.ORDERS, "the line should say its orders are met: " + motor.hold());
        beef(h, box, 3);
        motor.countOrders();
        check(order.count == 3 && !order.producing, "between the two numbers it stays as it was: " + order.count + ", working " + order.producing);
        motor.load(motor.saveWithoutMetadata());
        check(motor.orders().size() == 1 && !motor.orders().get(0).producing && motor.orders().get(0).low == 2 && motor.orders().get(0).high == 5, "the order did not come back from the save as it was");
        h.runAfterDelay(200, () -> {
            check(cows.stream().allMatch(net.minecraft.world.entity.LivingEntity::isAlive), "a line whose orders are met took a cow");
            h.setBlock(box, Blocks.AIR);
            motor.countOrders();
            LineMotorBlockEntity.Order now = motor.orders().get(0);
            check(!now.known && !now.producing && now.count == 3, "a stock that is gone was taken for nought: known " + now.known + ", working " + now.producing + ", " + now.count);
        });
        h.runAfterDelay(400, () -> {
            check(cows.stream().allMatch(net.minecraft.world.entity.LivingEntity::isAlive), "a line whose stock cannot be read started to work");
            h.setBlock(box, Blocks.CHEST);
            beef(h, box, 1);
            motor.countOrders();
            check(motor.orders().get(0).known && motor.orders().get(0).producing && motor.hold() == LineMotorBlockEntity.Hold.NONE, "one in the box is too little: " + motor.orders().get(0).count + ", " + motor.hold());
        });
        h.runAfterDelay(401, () -> h.succeedWhen(() -> check(cows.stream().anyMatch(cow -> !cow.isAlive()), "the stock is short and no cow is taken: " + motor.hold())));
    }

    /** Both halves of a large chest hand out the whole of it: it is counted once. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void orderCountsALargeChestOnce(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        var chest = Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, Direction.EAST);
        BlockPos one = new BlockPos(4, 1, 1), two = new BlockPos(4, 1, 2);
        h.setBlock(one, chest.setValue(net.minecraft.world.level.block.ChestBlock.TYPE, net.minecraft.world.level.block.state.properties.ChestType.LEFT));
        h.setBlock(two, chest.setValue(net.minecraft.world.level.block.ChestBlock.TYPE, net.minecraft.world.level.block.state.properties.ChestType.RIGHT));
        check(LineStock.whole(h.getLevel(), h.absolutePos(one)).equals(LineStock.whole(h.getLevel(), h.absolutePos(two))), "the two halves are not one chest; is it built as a large one?");
        beef(h, one, 3);
        beef(h, two, 4);
        check(motor.addOrder(new ItemStack(Items.BEEF)), "the order was refused");
        LineMotorBlockEntity.Order order = motor.orders().get(0);
        check(order.known && order.count == 7, "three and four make seven, not " + order.count + " (known " + order.known + ")");
        h.succeed();
    }

    /** With Refined Storage: what the network beside the box holds is counted with it, once; a device that has lost its network makes the stock unknown. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void orderCountsTheNetworkBesideTheBox(GameTestHelper h) {
        var controller = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation("refinedstorage", "creative_controller"));
        var cable = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation("refinedstorage", "cable"));
        var store = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation("refinedstorage", "1k_storage_block"));
        if (!net.minecraftforge.fml.ModList.get().isLoaded("refinedstorage") || controller == null || controller == Blocks.AIR || cable == Blocks.AIR || store == Blocks.AIR) {
            h.succeed();
            return;
        }
        LineMotorBlockEntity motor = line(h);
        beef(h, new BlockPos(4, 1, 1), 5);
        h.setBlock(new BlockPos(5, 1, 1), cable);
        h.setBlock(new BlockPos(6, 1, 1), controller);
        h.setBlock(new BlockPos(7, 1, 1), store);
        h.runAfterDelay(60, () -> {
            int in = RsStock.insert(h.getLevel(), h.absolutePos(new BlockPos(5, 1, 1)), new ItemStack(Items.BEEF), 7);
            check(in == 7, "the network did not take the seven pieces: " + in);
            check(motor.addOrder(new ItemStack(Items.BEEF)), "the order was refused");
            LineMotorBlockEntity.Order order = motor.orders().get(0);
            check(order.known && order.count == 12, "five in the box and seven in the network make twelve, not " + order.count + " (known " + order.known + ")");
            motor.countOrders();
            check(order.count == 12, "counted again it should be twelve again, not " + order.count);
            h.setBlock(new BlockPos(6, 1, 1), Blocks.AIR);
        });
        h.runAfterDelay(120, () -> {
            motor.countOrders();
            LineMotorBlockEntity.Order order = motor.orders().get(0);
            check(!order.known && order.count == 12 && order.producing, "a network that is cut off was taken for an empty one: known " + order.known + ", " + order.count + ", working " + order.producing);
            h.succeed();
        });
    }

    /** Two monitors whose boxes overlap: every cow is counted by one of them, the grabber answers to one, and a place that is as near to one as to the other always belongs to the same. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void monitorsThatOverlapShareNothing(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        LineMonitorBlockEntity south = monitor(h), north = monitor(h, new BlockPos(6, 1, 3));
        south.toggleHeld(EntityType.COW);
        north.toggleHeld(EntityType.COW);
        for (BlockPos at : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 1), new BlockPos(1, 1, 2), new BlockPos(2, 1, 2), new BlockPos(2, 1, 4), new BlockPos(2, 1, 7)}) {
            h.spawnWithNoFreeWill(EntityType.COW, at);
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused: " + motor.status());
        h.runAfterDelay(45, () -> {
            int a = cows(south) == null ? 0 : cows(south).adults(), b = cows(north) == null ? 0 : cows(north).adults();
            check(a + b == 6 && a > 0 && b > 0, "six cows, each counted once: south " + a + ", north " + b);
            check(south.grabbers() + north.grabbers() == 1, "one grabber, one monitor it answers to: south " + south.grabbers() + ", north " + north.grabbers());
            BlockPos between = h.absolutePos(new BlockPos(2, 1, 4)); // as far from the one as from the other
            LineMonitorBlockEntity first = LineMonitorBlockEntity.owner(h.getLevel(), between);
            LineMonitorBlockEntity lower = north.getBlockPos().asLong() < south.getBlockPos().asLong() ? north : south;
            check(first == lower, "of two monitors that are equally near, the one with the lower position owns the place");
            for (int i = 0; i < 20; i++) {
                check(LineMonitorBlockEntity.owner(h.getLevel(), between) == first, "the owner of a place changed");
            }
            h.succeed();
        });
    }

    /** An iron door is the redstone's: the monitor leads nothing through it and does not open it. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void monitorLeavesTheRedstonesDoorShut(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 8; z++) {
                boolean rim = x == 0 || x == 4 || z == 0 || z == 4 || z == 8;
                if (rim && !(x == 4 && z == 1) && !(x == 2 && z == 4)) {
                    h.setBlock(new BlockPos(x, 1, z), Blocks.OAK_FENCE);
                }
            }
        }
        var door = Blocks.IRON_DOOR.defaultBlockState();
        h.setBlock(new BlockPos(2, 1, 4), door);
        h.setBlock(new BlockPos(2, 2, 4), door.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        java.util.List<net.minecraft.world.entity.animal.Cow> cows = new java.util.ArrayList<>();
        for (BlockPos at : new BlockPos[]{new BlockPos(1, 1, 6), new BlockPos(3, 1, 6), new BlockPos(1, 1, 7), new BlockPos(3, 1, 7)}) {
            cows.add(h.spawn(EntityType.COW, at));
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused: " + motor.status());
        LineMonitorBlockEntity monitor = monitor(h);
        BlockPos at = h.absolutePos(new BlockPos(2, 1, 4));
        h.onEachTick(() -> check(!h.getLevel().getBlockState(at).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN), "the monitor opened a door that only redstone opens"));
        h.runAfterDelay(350, () -> {
            check(cows.stream().allMatch(net.minecraft.world.entity.LivingEntity::isAlive) && monitor.opened().isEmpty(), "something got through the iron door");
            h.succeed();
        });
    }

    /** The monitor is broken while a gate it opened stands open: the gate is shut. What it holds open is in its save, too. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void monitorThatIsTakenAwayShutsItsGate(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 8; z++) {
                boolean rim = x == 0 || x == 4 || z == 0 || z == 4 || z == 8;
                if (rim && !(x == 4 && z == 1)) {
                    h.setBlock(new BlockPos(x, 1, z), x == 2 && z == 4 ? Blocks.OAK_FENCE_GATE : Blocks.OAK_FENCE);
                }
            }
        }
        // a gate in the pen's side that stands open by the player's hand, with a fence behind it so that nothing gets out
        h.setBlock(new BlockPos(4, 1, 6), Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(net.minecraft.world.level.block.FenceGateBlock.FACING, Direction.EAST).setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN, true));
        h.setBlock(new BlockPos(5, 1, 6), Blocks.OAK_FENCE);
        h.setBlock(new BlockPos(5, 1, 5), Blocks.OAK_FENCE);
        h.setBlock(new BlockPos(5, 1, 7), Blocks.OAK_FENCE);
        for (BlockPos at : new BlockPos[]{new BlockPos(1, 1, 6), new BlockPos(3, 1, 6), new BlockPos(1, 1, 7), new BlockPos(3, 1, 7)}) {
            h.spawn(EntityType.COW, at);
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused: " + motor.status());
        LineMonitorBlockEntity monitor = monitor(h);
        BlockPos gate = h.absolutePos(new BlockPos(2, 1, 4)), side = h.absolutePos(new BlockPos(4, 1, 6));
        var open = net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN;
        boolean[] done = new boolean[1];
        h.onEachTick(() -> {
            if (done[0] || !h.getLevel().getBlockState(gate).getValue(open)) {
                return;
            }
            done[0] = true;
            check(monitor.opened().contains(gate), "the gate is open, and the monitor does not know it opened it");
            check(java.util.Arrays.stream(monitor.saveWithoutMetadata().getLongArray("Opened")).anyMatch(at -> at == gate.asLong()), "the open gate is not in the monitor's save");
            h.destroyBlock(new BlockPos(6, 1, 5));
            check(!h.getLevel().getBlockState(gate).getValue(open), "the monitor went and left its gate open");
            check(h.getLevel().getBlockState(side).getValue(open), "the monitor shut a gate the player had opened");
            h.succeed();
        });
    }

    /** Four cows behind a fence gate, lineKeep 2: the two that are led get the gate opened, and it is shut again after them. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void monitorOpensTheGateForWhatItLeads(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 8; z++) {
                boolean rim = x == 0 || x == 4 || z == 0 || z == 4 || z == 8;
                if (rim && !(x == 4 && z == 1)) { // the chest stands there
                    h.setBlock(new BlockPos(x, 1, z), x == 2 && z == 4 ? Blocks.OAK_FENCE_GATE : Blocks.OAK_FENCE);
                }
            }
        }
        java.util.List<net.minecraft.world.entity.animal.Cow> cows = new java.util.ArrayList<>();
        for (BlockPos at : new BlockPos[]{new BlockPos(1, 1, 6), new BlockPos(3, 1, 6), new BlockPos(1, 1, 7), new BlockPos(3, 1, 7)}) {
            cows.add(h.spawn(EntityType.COW, at));
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the first hook was refused: " + motor.status());
        check(motor.addHook(h.absolutePos(new BlockPos(5, 5, 3))) == null, "the second hook was refused");
        LineMonitorBlockEntity monitor = monitor(h);
        BlockPos gate = h.absolutePos(new BlockPos(2, 1, 4));
        h.succeedWhen(() -> {
            long left = cows.stream().filter(net.minecraft.world.entity.LivingEntity::isAlive).count();
            check(left == 2, left + " cows left, not 2; cows " + cows.stream().map(c -> c.position().subtract(net.minecraft.world.phys.Vec3.atLowerCornerOf(h.absolutePos(BlockPos.ZERO))) + (c.getNavigation().getPath() == null ? " idle" : " ->" + c.getNavigation().getPath().getTarget().subtract(h.absolutePos(BlockPos.ZERO)) + " node " + c.getNavigation().getPath().getNextNodeIndex() + "/" + c.getNavigation().getPath().getNodeCount() + (c.getNavigation().getPath().canReach() ? " reach" : " short"))).toList() + "; gate " + h.getLevel().getBlockState(gate).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN) + "; line " + motor.status() + "; " + monitor.herds());
            check(!h.getLevel().getBlockState(gate).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN), "the gate was left open");
        });
    }

    /** Four cows under one grabber, and the monitor sends cows to the other: they are left where they are. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void monitorGivesAKindAGrabberOfItsOwn(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        h.setBlock(new BlockPos(5, 5, 2), ModRegistry.LINE_GRABBER.get()); // two blocks clear of the cows
        java.util.List<net.minecraft.world.entity.animal.Cow> cows = new java.util.ArrayList<>();
        for (BlockPos at : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 1), new BlockPos(1, 1, 2), new BlockPos(2, 1, 2)}) {
            cows.add(h.spawnWithNoFreeWill(EntityType.COW, at));
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the first hook was refused: " + motor.status());
        check(motor.addHook(h.absolutePos(new BlockPos(5, 5, 3))) == null, "the second hook was refused");
        LineMonitorBlockEntity monitor = monitor(h);
        monitor.toggleLead();
        monitor.toggleHeld(EntityType.COW); // until the line has found its loop and the monitor its grabbers
        h.runAfterDelay(30, () -> {
            monitor.nextRange();
            while (monitor.range() != 8) {
                monitor.nextRange();
            }
            check(monitor.grabbers() == 2, "the monitor should see both grabbers: " + monitor.grabbers() + ", line " + motor.status());
            monitor.nextGate(EntityType.COW);
            var cow = monitor.herds().stream().filter(herd -> herd.type() == EntityType.COW).findFirst().orElseThrow();
            check(cow.gate() == 1 && h.absolutePos(new BlockPos(5, 5, 2)).equals(cow.gateAt()), "cows should be sent to the nearer grabber: " + cow);
            monitor.toggleHeld(EntityType.COW);
        });
        h.runAfterDelay(350, () -> {
            check(cows.stream().allMatch(net.minecraft.world.entity.LivingEntity::isAlive), "a grabber took a kind that belongs to another grabber");
            h.succeed();
        });
    }

    // a batch of its own: the monitor counts the cows of the tests that stand next to this one, too
    @GameTest(template = "empty", batch = "floor43", timeoutTicks = 800)
    public static void monitorKeepsWhatItIsToldTo(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        LineMonitorBlockEntity monitor = monitor(h);
        monitor.toggleLead(); // the cows of this test stand where they are
        java.util.List<net.minecraft.world.entity.animal.Cow> cows = new java.util.ArrayList<>();
        for (BlockPos at : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 2), new BlockPos(3, 1, 2), new BlockPos(2, 1, 2)}) {
            cows.add(h.spawnWithNoFreeWill(EntityType.COW, at));
        }
        monitor.toggleHeld(EntityType.COW);
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the first hook was refused: " + motor.status());
        check(motor.addHook(h.absolutePos(new BlockPos(5, 5, 3))) == null, "the second hook was refused");
        h.runAfterDelay(300, () -> {
            check(cows.stream().allMatch(net.minecraft.world.entity.LivingEntity::isAlive), "a kind that is held back was taken");
            monitor.toggleHeld(EntityType.COW);
            monitor.changeKeep(EntityType.COW, 1);
            check(monitor.keepOf(EntityType.COW) == 3, "keep should be 3: " + monitor.keepOf(EntityType.COW));
        });
        h.runAfterDelay(750, () -> {
            long alive = cows.stream().filter(net.minecraft.world.entity.LivingEntity::isAlive).count();
            check(alive == 3, "three cows were to be kept, alive: " + alive);
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 700)
    public static void lineGrabsSlaughtersAndCutsUp(GameTestHelper h) {
        if (BUTCHERCRAFT) {
            h.succeed(); // see lineWorksThroughButchercraftsSteps
            return;
        }
        LineMotorBlockEntity motor = line(h);
        ((LineStationBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 5, 1)))).setTool(new ItemStack(Items.IRON_SWORD));
        java.util.List<net.minecraft.world.entity.animal.Cow> cows = new java.util.ArrayList<>();
        for (BlockPos at : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 2), new BlockPos(3, 1, 2), new BlockPos(2, 1, 2)}) {
            cows.add(h.spawnWithNoFreeWill(EntityType.COW, at));
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the first hook was refused: " + motor.status());
        check(motor.addHook(h.absolutePos(new BlockPos(5, 5, 3))) == null, "the second hook was refused");
        check(motor.addHook(h.absolutePos(new BlockPos(5, 5, 3))) != null, "two hooks in one cell");
        check(motor.status() == LineMotorBlockEntity.Status.OK && motor.length() == 12, "loop: " + motor.status() + ", " + motor.length() + " cells");
        h.runAfterDelay(560, () -> {
            long alive = cows.stream().filter(net.minecraft.world.entity.LivingEntity::isAlive).count();
            check(alive == 2, "two cows should be left to breed, alive: " + alive);
            var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 1, 1)));
            int beef = chest.countItem(Items.BEEF);
            check(beef >= 4, "beef in the chest under the arm (two cows, rolled twice each): " + beef);
            check(motor.hooks().stream().allMatch(hook -> hook.kind == LineMotorBlockEntity.EMPTY), "a hook still carries something");
            check(h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(ORIGIN)).inflate(8)).isEmpty(), "something fell on the floor");
            ItemStack sword = ((LineStationBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 5, 1)))).tool();
            check(sword.getDamageValue() == 2, "the arm's sword should be worn by 2, is " + sword.getDamageValue());
            h.succeed();
        });
    }

    /** lineKeep is 2. Two cows under the grabber, two behind a fence, two on a floor above: none of them is one too many. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void grabberCountsOnlyTheAnimalsOfItsOwnPen(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        for (int x = 0; x < 9; x++) { // a fence all the way round the pen under the grabber: the ground outside the test goes on
            h.setBlock(new BlockPos(x, 1, 4), Blocks.OAK_FENCE);
            h.setBlock(new BlockPos(x, 1, 0), Blocks.OAK_FENCE);
        }
        for (int z = 0; z < 4; z++) {
            h.setBlock(new BlockPos(0, 1, z), Blocks.OAK_FENCE);
            h.setBlock(new BlockPos(8, 1, z), Blocks.OAK_FENCE);
        }
        for (int x = 6; x < 9; x++) {
            for (int z = 6; z < 9; z++) {
                h.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
            }
        }
        java.util.List<net.minecraft.world.entity.animal.Cow> cows = new java.util.ArrayList<>();
        for (BlockPos at : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(2, 1, 2), new BlockPos(2, 1, 6), new BlockPos(4, 1, 6), new BlockPos(7, 4, 7), new BlockPos(7, 4, 6)}) {
            cows.add(h.spawnWithNoFreeWill(EntityType.COW, at));
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused: " + motor.status());
        h.runAfterDelay(300, () -> {
            long alive = cows.stream().filter(net.minecraft.world.entity.LivingEntity::isAlive).count();
            check(alive == 6, "the pen under the grabber holds only the two it is to keep, alive: " + alive);
            h.succeed();
        });
    }

    /** One big pen: the animals to keep need not stand under the grabber, as long as they can walk there. */
    @GameTest(template = "empty", timeoutTicks = 500)
    public static void grabberCountsTheWholeOfItsPen(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        java.util.List<net.minecraft.world.entity.animal.Cow> cows = new java.util.ArrayList<>();
        for (BlockPos at : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(2, 1, 2), new BlockPos(7, 1, 7), new BlockPos(6, 1, 8)}) {
            cows.add(h.spawnWithNoFreeWill(EntityType.COW, at));
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused: " + motor.status());
        check(motor.addHook(h.absolutePos(new BlockPos(5, 5, 3))) == null, "the second hook was refused");
        h.runAfterDelay(400, () -> {
            check(!cows.get(0).isAlive() && !cows.get(1).isAlive(), "the two under the grabber are two too many");
            check(cows.get(2).isAlive() && cows.get(3).isAlive(), "the two it cannot reach were taken");
            h.succeed();
        });
    }

    // ---- the other two ways of dealing with a full container: each in a batch of its own, the setting is the world's ----

    @net.minecraft.gametest.framework.BeforeBatch(batch = "overflowNormal")
    public static void dropOverflow(ServerLevel level) {
        FeederConfig.LINE_OVERFLOW.set(FeederConfig.LineOverflow.NORMAL);
    }

    @AfterBatch(batch = "overflowNormal")
    public static void holdOverflowAgain(ServerLevel level) {
        FeederConfig.LINE_OVERFLOW.set(FeederConfig.LineOverflow.SMART);
    }

    /** NORMAL: what does not fit falls to the floor, all of it and once; the arm holds nothing and the line is not stopped. */
    @GameTest(template = "empty", batch = "overflowNormal", timeoutTicks = 200)
    public static void normalOverflowDropsWhatDoesNotFit(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        var arm = (LineStationBlockEntity) h.getBlockEntity(new BlockPos(4, 5, 1));
        var box = (net.minecraft.world.level.block.entity.ChestBlockEntity) h.getBlockEntity(new BlockPos(4, 1, 1));
        for (int i = 0; i < box.getContainerSize(); i++) {
            box.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        }
        box.setItem(0, new ItemStack(Items.BEEF, 62));
        LineMotorBlockEntity.deliver(arm, java.util.List.of(new ItemStack(Items.BEEF, 5), new ItemStack(Items.BONE, 2)));
        check(!arm.blocked(), "in NORMAL the arm holds nothing back");
        check(box.getItem(0).getCount() == 64, "what fits should still go in");
        java.util.Map<String, Integer> all = everything(h);
        check(all.get("minecraft:beef") == 67 && all.get("minecraft:bone") == 2, "chest and floor together: " + all);
        check(!nothingOnTheFloor(h), "the overflow should lie on the floor");
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused: " + motor.status());
        Vec3 start = motor.place(motor.hooks().get(0), 0, new Direction[1]);
        h.runAfterDelay(100, () -> {
            check(motor.place(motor.hooks().get(0), 0, new Direction[1]).distanceTo(start) > 0.9, "the line stood still in NORMAL");
            check(everything(h).equals(all), "the overflow was dropped more than once: " + everything(h));
            h.succeed();
        });
    }

    @net.minecraft.gametest.framework.BeforeBatch(batch = "overflowStrict")
    public static void stopOnOverflow(ServerLevel level) {
        FeederConfig.LINE_OVERFLOW.set(FeederConfig.LineOverflow.STRICT);
    }

    @AfterBatch(batch = "overflowStrict")
    public static void holdOverflowOnceMore(ServerLevel level) {
        FeederConfig.LINE_OVERFLOW.set(FeederConfig.LineOverflow.SMART);
    }

    /** STRICT: no container, or a full one, and the arm keeps its goods and the whole line waits; a container with room, and it goes on by itself. A switch thrown by hand still wins. */
    @GameTest(template = "empty", batch = "overflowStrict", timeoutTicks = 500)
    public static void strictOverflowStopsTheLineUntilThereIsRoom(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        var arm = (LineStationBlockEntity) h.getBlockEntity(new BlockPos(4, 5, 1));
        h.setBlock(new BlockPos(4, 1, 1), Blocks.AIR);
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused: " + motor.status());
        LineMotorBlockEntity.deliver(arm, java.util.List.of(new ItemStack(Items.BEEF, 5)));
        check(arm.blocked() && nothingOnTheFloor(h), "in STRICT an arm with no container keeps its goods");
        Vec3[] at = new Vec3[2];
        h.runAfterDelay(60, () -> at[0] = motor.place(motor.hooks().get(0), 1, new Direction[1])); // a move that had begun is finished
        h.runAfterDelay(160, () -> {
            check(motor.place(motor.hooks().get(0), 1, new Direction[1]).distanceTo(at[0]) < 0.01, "the line went on with an arm blocked");
            check(arm.blocked() && nothingOnTheFloor(h), "the held goods went somewhere");
            motor.setHalted(true); // stopped by hand as well
            chest(h, new BlockPos(4, 1, 1));
        });
        h.runAfterDelay(220, () -> {
            var box = (net.minecraft.world.Container) h.getBlockEntity(new BlockPos(4, 1, 1));
            check(!arm.blocked() && box.countItem(Items.BEEF) == 5, "the arm did not deliver when a chest came: " + inside(box));
            at[1] = motor.place(motor.hooks().get(0), 1, new Direction[1]);
        });
        h.runAfterDelay(300, () -> {
            check(motor.place(motor.hooks().get(0), 1, new Direction[1]).distanceTo(at[1]) < 0.01, "a line stopped by hand started when the jam cleared");
            motor.setHalted(false);
        });
        h.runAfterDelay(400, () -> {
            check(motor.place(motor.hooks().get(0), 1, new Direction[1]).distanceTo(at[1]) > 0.9, "the line did not start again");
            check(everything(h).getOrDefault("minecraft:beef", 0) == 5 && nothingOnTheFloor(h), "beef was made or lost: " + everything(h));
            h.succeed();
        });
    }

    // ---- hopper, belt, sorter --------------------------------------------------------------------------

    /** This test's own room and no more: the tests stand side by side, and what lies on a neighbour's floor is the neighbour's. */
    private static net.minecraft.world.phys.AABB room(GameTestHelper h) {
        return net.minecraft.world.phys.AABB.of(net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(h.absolutePos(new BlockPos(0, 0, 0)), h.absolutePos(new BlockPos(8, 7, 8))));
    }

    /**
     * A floor that switches on whatever line stands on it: a floor line does not run until it has a redstone signal
     * somewhere. The first row stays stone: the test frame keeps a command block just outside it that starts the
     * test next door again when it is powered.
     */
    private static void liveFloor(GameTestHelper h) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                h.setBlock(new BlockPos(x, 0, z), z == 0 ? Blocks.STONE : Blocks.REDSTONE_BLOCK);
            }
        }
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static void belt(GameTestHelper h, BlockPos at, Direction facing) {
        h.setBlock(at, ModRegistry.LINE_BELT.get().defaultBlockState().setValue(LineBeltBlock.FACING, facing));
    }

    private static LineHopperBlockEntity hopper(GameTestHelper h, BlockPos at, Direction facing) {
        h.setBlock(at, ModRegistry.LINE_HOPPER.get().defaultBlockState().setValue(LineHopperBlock.FACING, facing));
        return (LineHopperBlockEntity) h.getBlockEntity(at);
    }

    private static net.minecraft.world.level.block.entity.ChestBlockEntity chest(GameTestHelper h, BlockPos at) {
        h.setBlock(at, Blocks.CHEST);
        return (net.minecraft.world.level.block.entity.ChestBlockEntity) h.getBlockEntity(at);
    }

    /** What a thing is, for counting: its id and its tag. Two piles are the same goods only when both are. */
    private static String kind(ItemStack stack) {
        return net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem()) + (stack.hasTag() ? stack.getTag().toString() : "");
    }

    private static void tally(java.util.Map<String, Integer> into, ItemStack stack) {
        if (!stack.isEmpty()) {
            into.merge(kind(stack), stack.getCount(), Integer::sum);
        }
    }

    /** Everything in the test room, wherever it is: containers, hoppers, belts, sorters, and what lies on the floor. */
    private static java.util.Map<String, Integer> everything(GameTestHelper h) {
        java.util.Map<String, Integer> out = new java.util.TreeMap<>();
        for (int x = 0; x < 9; x++) {
            for (int y = 0; y < 7; y++) {
                for (int z = 0; z < 9; z++) {
                    var be = h.getBlockEntity(new BlockPos(x, y, z));
                    if (be instanceof LineBeltBlockEntity belt) {
                        tally(out, belt.item());
                    } else if (be instanceof LineSorterBlockEntity sorter) {
                        tally(out, sorter.item());
                    } else if (be instanceof LineHopperBlockEntity hopper) {
                        for (int i = 0; i < LineHopperBlockEntity.SLOTS; i++) {
                            tally(out, hopper.items().getStackInSlot(i));
                        }
                    } else if (be instanceof net.minecraft.world.Container box) {
                        for (int i = 0; i < box.getContainerSize(); i++) {
                            tally(out, box.getItem(i));
                        }
                    }
                }
            }
        }
        for (var drop : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, room(h))) {
            tally(out, drop.getItem());
        }
        return out;
    }

    private static java.util.Map<String, Integer> inside(net.minecraft.world.Container box) {
        java.util.Map<String, Integer> out = new java.util.TreeMap<>();
        for (int i = 0; i < box.getContainerSize(); i++) {
            tally(out, box.getItem(i));
        }
        return out;
    }

    private static boolean nothingOnTheFloor(GameTestHelper h) {
        return h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, room(h)).isEmpty();
    }

    /** Goods with a tag, goods without, a thing that does not stack, a full bucket: what must arrive as it left. */
    private static ItemStack[] mixedGoods() {
        ItemStack named = new ItemStack(Items.BEEF, 5);
        named.getOrCreateTag().putString("Batch", "A-17");
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(7);
        return new ItemStack[]{named, new ItemStack(Items.LEATHER, 64), sword, new ItemStack(Items.WATER_BUCKET)};
    }

    /** The first thing to build: hopper, three belts in a row, a chest. Everything arrives, as it was, and no faster than a belt runs. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void hopperAndBeltCarryGoodsToAChest(GameTestHelper h) {
        liveFloor(h);
        LineHopperBlockEntity hopper = hopper(h, new BlockPos(1, 1, 1), Direction.EAST);
        for (int x = 2; x <= 4; x++) {
            belt(h, new BlockPos(x, 1, 1), Direction.EAST);
        }
        var chest = chest(h, new BlockPos(5, 1, 1));
        for (ItemStack stack : mixedGoods()) {
            check(net.minecraftforge.items.ItemHandlerHelper.insertItemStacked(hopper.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElse(null), stack, false).isEmpty(), "the hopper refused " + stack);
        }
        java.util.Map<String, Integer> sent = everything(h);
        int travel = LineBeltBlockEntity.travel();
        h.runAfterDelay(3 * travel - 4, () -> {
            check(chest.isEmpty(), "goods crossed three belts in less than three belts' time");
            check(everything(h).equals(sent), "goods on the way are not what was sent: " + everything(h));
        });
        h.runAfterDelay(200, () -> {
            check(inside(chest).equals(sent), "the chest holds " + inside(chest) + ", sent " + sent);
            check(everything(h).equals(sent) && nothingOnTheFloor(h), "something was made or lost on the way");
            h.succeed();
        });
    }

    /** Round a corner, and off the end of the belt into a chest one block lower. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void beltTurnsACornerAndDropsOffItsEnd(GameTestHelper h) {
        liveFloor(h);
        for (int x = 1; x <= 4; x++) {
            for (int z = 1; z <= 4; z++) {
                h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
        h.setBlock(new BlockPos(4, 1, 4), Blocks.AIR);
        var chest = chest(h, new BlockPos(4, 1, 5)); // under the cell in front of the last belt
        LineHopperBlockEntity hopper = hopper(h, new BlockPos(1, 2, 1), Direction.EAST);
        h.setBlock(new BlockPos(0, 2, 1), Blocks.REDSTONE_BLOCK); // the line's switch, at its first block
        belt(h, new BlockPos(2, 2, 1), Direction.EAST);
        belt(h, new BlockPos(3, 2, 1), Direction.EAST);
        belt(h, new BlockPos(4, 2, 1), Direction.SOUTH);
        belt(h, new BlockPos(4, 2, 2), Direction.SOUTH);
        belt(h, new BlockPos(4, 2, 3), Direction.SOUTH);
        belt(h, new BlockPos(4, 2, 4), Direction.SOUTH);
        for (ItemStack stack : mixedGoods()) {
            hopper.items().insertItem(0, stack, false);
            hopper.items().insertItem(1, ItemStack.EMPTY, false);
        }
        for (ItemStack stack : mixedGoods()) {
            net.minecraftforge.items.ItemHandlerHelper.insertItemStacked(hopper.items(), stack, false);
        }
        java.util.Map<String, Integer> sent = everything(h);
        h.runAfterDelay(2, () -> check(h.getBlockState(new BlockPos(4, 2, 1)).getValue(LineBeltBlock.SHAPE) != LineBeltBlock.Turn.STRAIGHT, "the belt fed from its side is not drawn as a bend"));
        h.runAfterDelay(240, () -> {
            check(inside(chest).equals(sent), "the chest under the end holds " + inside(chest) + ", sent " + sent);
            check(everything(h).equals(sent) && nothingOnTheFloor(h), "something was made or lost on the way");
            h.succeed();
        });
    }

    /** A full chest at the end: the goods wait on the belts and in the hopper, none on the floor; room made, they go on by themselves. */
    @GameTest(template = "empty", timeoutTicks = 500)
    public static void fullChestBacksTheBeltUpAndRoomSetsItGoing(GameTestHelper h) {
        liveFloor(h);
        LineHopperBlockEntity hopper = hopper(h, new BlockPos(1, 1, 1), Direction.EAST);
        for (int x = 2; x <= 4; x++) {
            belt(h, new BlockPos(x, 1, 1), Direction.EAST);
        }
        var chest = chest(h, new BlockPos(5, 1, 1));
        for (int i = 0; i < chest.getContainerSize(); i++) {
            chest.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        }
        chest.setItem(0, new ItemStack(Items.BEEF, 63)); // room for one more beef, and for nothing else
        chest.setItem(1, new ItemStack(Items.BONE, 62));
        // 1, 63, 64 and 65 of a thing; what does not stack; the same thing with a different tag
        ItemStack tagged = new ItemStack(Items.BEEF, 63);
        tagged.getOrCreateTag().putInt("Lot", 2);
        hopper.items().setStackInSlot(0, new ItemStack(Items.BEEF, 64));
        hopper.items().setStackInSlot(1, new ItemStack(Items.BEEF, 1));
        hopper.items().setStackInSlot(2, tagged);
        hopper.items().setStackInSlot(3, new ItemStack(Items.IRON_SWORD));
        java.util.Map<String, Integer> all = everything(h);
        h.runAfterDelay(150, () -> {
            check(everything(h).equals(all) && nothingOnTheFloor(h), "blocked goods were lost, made or thrown down: " + everything(h));
            check(chest.getItem(0).getCount() == 64, "the one beef that fits did not go in");
            var last = (LineBeltBlockEntity) h.getBlockEntity(new BlockPos(4, 1, 1));
            check(last.item().getCount() == 63 && last.item().is(Items.BEEF), "the rest of the pile should wait at the end of the belt, there is " + last.item());
            check(hopper.count() > 0, "the hopper emptied itself into a blocked belt");
            for (int i = 2; i < chest.getContainerSize(); i++) {
                chest.setItem(i, ItemStack.EMPTY);
            }
        });
        h.runAfterDelay(400, () -> {
            all.remove("minecraft:cobblestone"); // taken out by hand, above
            java.util.Map<String, Integer> after = everything(h);
            after.remove("minecraft:cobblestone");
            check(after.equals(all) && nothingOnTheFloor(h), "after the jam: " + after + ", before " + all);
            check(hopper.count() == 0, "the hopper still holds " + hopper.count());
            for (int x = 2; x <= 4; x++) {
                check(((LineBeltBlockEntity) h.getBlockEntity(new BlockPos(x, 1, 1))).item().isEmpty(), "a belt still holds something");
            }
            h.succeed();
        });
    }

    /** Saved in the middle of a belt, loaded again: the same pile, as far along. A belt taken out drops its pile once; put back, the line goes on. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void beltKeepsItsPileThroughSavingTurningAndBreaking(GameTestHelper h) {
        liveFloor(h);
        for (int x = 1; x <= 4; x++) {
            belt(h, new BlockPos(x, 1, 1), Direction.EAST);
        }
        var chest = chest(h, new BlockPos(5, 1, 1));
        ItemStack pile = new ItemStack(Items.MUTTON, 17);
        pile.getOrCreateTag().putString("Note", "kept");
        var first = (LineBeltBlockEntity) h.getBlockEntity(new BlockPos(1, 1, 1));
        check(first.take(pile, Direction.UP), "the belt refused a pile");
        check(!first.take(new ItemStack(Items.BONE), Direction.UP), "a belt took a second pile");
        h.runAfterDelay(4, () -> {
            CompoundTag saved = first.saveWithoutMetadata();
            check(saved.getInt("Progress") >= 3, "progress was not saved: " + saved);
            first.load(saved);
            check(ItemStack.matches(first.item(), pile), "the pile changed in saving: " + first.item());
            check(ItemStack.matches(ItemStack.of(first.getUpdateTag().getCompound("Item")), pile), "the client is not told the pile");
            // turned to face a wall of nothing: the pile stays on it
            Player player = h.makeMockPlayer();
            player.setShiftKeyDown(true);
            click(h, player, h.absolutePos(new BlockPos(1, 1, 1)));
            check(h.getBlockState(new BlockPos(1, 1, 1)).getValue(LineBeltBlock.FACING) == Direction.SOUTH, "sneaking with an empty hand did not turn the belt");
            check(ItemStack.matches(((LineBeltBlockEntity) h.getBlockEntity(new BlockPos(1, 1, 1))).item(), pile), "turning the belt lost its pile");
        });
        h.runAfterDelay(40, () -> {
            var turned = (LineBeltBlockEntity) h.getBlockEntity(new BlockPos(1, 1, 1));
            check(ItemStack.matches(turned.item(), pile) && nothingOnTheFloor(h), "a belt with nothing in front of it let go of its pile");
            h.setBlock(new BlockPos(3, 1, 1), Blocks.AIR); // a gap further on
            belt(h, new BlockPos(1, 1, 1), Direction.EAST); // the same block, turned back: not a removal
            check(ItemStack.matches(((LineBeltBlockEntity) h.getBlockEntity(new BlockPos(1, 1, 1))).item(), pile), "turning the belt back lost its pile");
        });
        h.runAfterDelay(90, () -> {
            var second = (LineBeltBlockEntity) h.getBlockEntity(new BlockPos(2, 1, 1));
            check(ItemStack.matches(second.item(), pile) && nothingOnTheFloor(h), "the pile should wait before the gap, there is " + second.item());
            h.setBlock(new BlockPos(2, 1, 1), Blocks.AIR); // broken with the pile on it
            java.util.Map<String, Integer> all = everything(h);
            check(all.size() == 1 && all.containsValue(17), "breaking a belt should drop its pile once: " + all);
            for (var drop : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, room(h))) {
                drop.discard();
            }
            belt(h, new BlockPos(2, 1, 1), Direction.EAST);
            belt(h, new BlockPos(3, 1, 1), Direction.EAST);
            check(((LineBeltBlockEntity) h.getBlockEntity(new BlockPos(1, 1, 1))).take(pile, Direction.UP), "the mended line refused a pile");
        });
        h.runAfterDelay(200, () -> {
            check(chest.getItem(0).getCount() == 17 && ItemStack.isSameItemSameTags(chest.getItem(0), pile), "the mended line did not deliver: " + inside(chest));
            check(everything(h).values().stream().mapToInt(Integer::intValue).sum() == 17, "something was made or lost: " + everything(h));
            h.succeed();
        });
    }

    /** Two belts head-on, and a belt stopped by redstone: the piles stay where they are. Two hoppers into one belt: both get their turn. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void beltsHoldWhatTheyCannotDeliverAndShareAMerge(GameTestHelper h) {
        liveFloor(h);
        belt(h, new BlockPos(1, 1, 1), Direction.EAST);
        belt(h, new BlockPos(2, 1, 1), Direction.WEST);
        var a = (LineBeltBlockEntity) h.getBlockEntity(new BlockPos(1, 1, 1));
        var b = (LineBeltBlockEntity) h.getBlockEntity(new BlockPos(2, 1, 1));
        a.take(new ItemStack(Items.BEEF, 3), Direction.UP);
        b.take(new ItemStack(Items.BONE, 4), Direction.UP);
        // a merge: two hoppers, left and right of one belt, each with two piles of its own goods
        LineHopperBlockEntity north = hopper(h, new BlockPos(1, 1, 4), Direction.SOUTH), south = hopper(h, new BlockPos(1, 1, 6), Direction.NORTH);
        belt(h, new BlockPos(1, 1, 5), Direction.EAST);
        belt(h, new BlockPos(2, 1, 5), Direction.EAST);
        var chest = chest(h, new BlockPos(3, 1, 5));
        for (int i = 0; i < 3; i++) {
            north.items().setStackInSlot(i, new ItemStack(Items.PORKCHOP, 64));
            south.items().setStackInSlot(i, new ItemStack(Items.CHICKEN, 64));
        }
        // a line of its own with no signal anywhere: it stands, though the lines beside it run
        h.setBlock(new BlockPos(5, 0, 1), Blocks.STONE);
        h.setBlock(new BlockPos(6, 0, 1), Blocks.STONE);
        belt(h, new BlockPos(5, 1, 1), Direction.EAST);
        belt(h, new BlockPos(6, 1, 1), Direction.EAST);
        var stopped = (LineBeltBlockEntity) h.getBlockEntity(new BlockPos(5, 1, 1));
        var behind = chest(h, new BlockPos(7, 1, 1));
        stopped.take(new ItemStack(Items.FEATHER, 9), Direction.UP);
        java.util.Map<String, Integer> all = everything(h);
        h.runAfterDelay(120, () -> {
            check(a.item().getCount() == 3 && b.item().getCount() == 4, "belts head-on passed goods or lost them: " + a.item() + ", " + b.item());
            check(stopped.item().getCount() == 9 && behind.isEmpty(), "a line with no signal anywhere ran");
            check(chest.countItem(Items.PORKCHOP) > 0 && chest.countItem(Items.CHICKEN) > 0, "one of two hoppers feeding a belt never got its turn: " + inside(chest));
            h.setBlock(new BlockPos(6, 1, 2), Blocks.REDSTONE_BLOCK); // beside the second belt: the first, which holds the pile, runs too
        });
        h.runAfterDelay(300, () -> {
            check(behind.countItem(Items.FEATHER) == 9, "a signal at one belt did not set the whole joined line going");
            check(chest.countItem(Items.PORKCHOP) == 192 && chest.countItem(Items.CHICKEN) == 192, "the merge delivered " + inside(chest));
            check(everything(h).equals(all) && nothingOnTheFloor(h), "something was made or lost: " + everything(h));
            h.succeed();
        });
    }

    /** An arm over a hopper: what it drops is the hopper's at once but is not sent on while it is still falling; a full hopper leaves the rest with the arm. */
    @GameTest(template = "empty", timeoutTicks = 500)
    public static void armDropsIntoAHopperAndKeepsWhatDoesNotFit(GameTestHelper h) {
        line(h).setHalted(true);
        LineHopperBlockEntity hopper = hopper(h, new BlockPos(4, 1, 1), Direction.SOUTH);
        belt(h, new BlockPos(4, 1, 2), Direction.SOUTH);
        var box = chest(h, new BlockPos(4, 1, 3));
        var arm = (LineStationBlockEntity) h.getBlockEntity(new BlockPos(4, 5, 1));
        LineMotorBlockEntity.deliver(arm, java.util.List.of(new ItemStack(Items.BEEF, 3)));
        check(hopper.count() == 3 && !arm.blocked(), "the hopper under the arm did not take what it cut");
        check(hopper.receiving() && arm.sample().is(Items.BEEF), "no fall is shown for what the hopper took");
        var onBelt = (LineBeltBlockEntity) h.getBlockEntity(new BlockPos(4, 1, 2));
        h.runAfterDelay(LineStationBlockEntity.FALL_TICKS - 4, () -> check(hopper.count() == 3 && onBelt.item().isEmpty(), "goods were on the belt while they were still shown falling"));
        h.runAfterDelay(80, () -> {
            check(box.countItem(Items.BEEF) == 3, "what fell into the hopper did not reach the chest: " + inside(box));
            // now the way out is shut and the hopper fills: the pile after its last stays with the arm, and comes after when there is room
            h.setBlock(new BlockPos(4, 1, 2), Blocks.AIR);
            Item[] tools = {Items.IRON_SWORD, Items.IRON_AXE, Items.IRON_HOE, Items.IRON_PICKAXE, Items.IRON_SHOVEL, Items.STONE_SWORD, Items.STONE_AXE, Items.STONE_HOE, Items.STONE_PICKAXE, Items.STONE_SHOVEL, Items.WOODEN_SWORD};
            java.util.List<ItemStack> cut = new java.util.ArrayList<>();
            for (int i = 0; i <= LineHopperBlockEntity.SLOTS; i++) cut.add(new ItemStack(tools[i]));
            LineMotorBlockEntity.deliver(arm, cut);
            check(hopper.used() == LineHopperBlockEntity.SLOTS && arm.blocked(), "a full hopper: used " + hopper.used() + ", arm holding back " + arm.blocked());
            check(nothingOnTheFloor(h), "what a full hopper refused fell on the floor");
        });
        // The hopper holds what is still falling and then tries every few ticks, and says so only after waiting: 60 ticks
        // was within two of that, and passed or failed by the hour the world happened to be at.
        h.runAfterDelay(180, () -> {
            check(hopper.used() == LineHopperBlockEntity.SLOTS && arm.blocked() && nothingOnTheFloor(h), "a hopper with no way out let its goods go");
            check(hopper.worry() > 0 && hopper.trouble() != null, "a hopper that cannot send says nothing is wrong");
            belt(h, new BlockPos(4, 1, 2), Direction.SOUTH);
        });
        h.runAfterDelay(400, () -> {
            check(!arm.blocked() && hopper.count() == 0, "the jam did not clear: arm " + arm.blocked() + ", hopper " + hopper.count());
            java.util.Map<String, Integer> got = inside(box);
            check(got.size() == LineHopperBlockEntity.SLOTS + 2 && got.values().stream().mapToInt(Integer::intValue).sum() == LineHopperBlockEntity.SLOTS + 4, "the chest should hold 3 beef and every tool: " + got);
            check(nothingOnTheFloor(h), "something fell on the floor");
            h.succeed();
        });
    }

    /** The console's switch stops the floor under the line as well: every pile stays where it is, and goes on when the line does. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void consoleSwitchStopsTheFloorLineToo(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        hopper(h, new BlockPos(4, 1, 1), Direction.SOUTH);
        belt(h, new BlockPos(4, 1, 2), Direction.SOUTH);
        belt(h, new BlockPos(4, 1, 3), Direction.SOUTH);
        var box = chest(h, new BlockPos(4, 1, 4));
        var first = (LineBeltBlockEntity) h.getBlockEntity(new BlockPos(4, 1, 2));
        h.runAfterDelay(45, () -> {
            motor.setSwitchedOff(true);
            check(first.take(new ItemStack(Items.BEEF, 7), Direction.UP), "the belt would not take the test pile");
        });
        h.runAfterDelay(130, () -> {
            check(first.stopped() && first.item().getCount() == 7 && box.countItem(Items.BEEF) == 0, "a belt under a line switched off ran on: " + first.item() + ", chest " + inside(box));
            motor.setSwitchedOff(false);
        });
        h.runAfterDelay(230, () -> {
            check(!first.stopped() && box.countItem(Items.BEEF) == 7 && nothingOnTheFloor(h), "the floor did not start again with the line: " + inside(box));
            motor.setHalted(true); // stopped any other way, the floor runs on: that is how a jam under a stopped line clears
            check(first.take(new ItemStack(Items.BEEF, 2), Direction.UP), "the belt would not take the second pile");
        });
        h.runAfterDelay(330, () -> {
            check(box.countItem(Items.BEEF) == 9, "a line only halted should leave its floor running: " + inside(box));
            h.succeed();
        });
    }

    /** A box over a board or a mill joins the line that fills it to the line the machine sends on: no signal and both stand, one signal and both run. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void boxOverAMachineJoinsTheLineBeforeAndAfter(GameTestHelper h) {
        floor(h);
        BlockPos mill = new BlockPos(4, 1, 4);
        h.setBlock(mill, ModRegistry.LINE_GRINDER.get().defaultBlockState().setValue(LineGrinderBlock.FACING, Direction.EAST));
        chest(h, mill.above());
        belt(h, mill.east(), Direction.EAST); // what the mill sends on
        belt(h, mill.above().west(), Direction.EAST); // what fills the box over it
        var before = (LineBeltBlockEntity) h.getBlockEntity(mill.above().west());
        var after = (LineBeltBlockEntity) h.getBlockEntity(mill.east());
        check(before.take(new ItemStack(Items.COBBLESTONE, 5), Direction.UP), "the belt would not take the test pile");
        h.runAfterDelay(40, () -> {
            check(before.stopped() && after.stopped() && before.item().getCount() == 5, "a floor line with no signal anywhere ran: " + before.item());
            h.setBlock(mill.east().below(), Blocks.REDSTONE_BLOCK); // under the belt after the machine
        });
        h.runAfterDelay(110, () -> {
            check(!before.stopped() && !after.stopped() && before.item().isEmpty(), "a signal after the machine did not reach the belt before its box: " + before.item());
            h.succeed();
        });
    }

    /** A sorter: what is on the left's list goes left, what is on the right's right, the rest straight on; a full outlet is waited for, not gone round. */
    @GameTest(template = "empty", timeoutTicks = 500)
    public static void sorterSendsEachThingItsWayAndWaitsForAFullOutlet(GameTestHelper h) {
        liveFloor(h);
        LineHopperBlockEntity hopper = hopper(h, new BlockPos(1, 1, 4), Direction.EAST);
        belt(h, new BlockPos(2, 1, 4), Direction.EAST);
        h.setBlock(new BlockPos(3, 1, 4), ModRegistry.LINE_SORTER.get().defaultBlockState().setValue(LineSorterBlock.FACING, Direction.EAST));
        var sorter = (LineSorterBlockEntity) h.getBlockEntity(new BlockPos(3, 1, 4));
        var left = chest(h, new BlockPos(3, 1, 3)); // facing east: north is its left
        var right = chest(h, new BlockPos(3, 1, 5));
        var front = chest(h, new BlockPos(4, 1, 4));
        Player player = h.makeMockPlayer();
        BlockPos at = h.absolutePos(new BlockPos(3, 1, 4));
        var state = h.getLevel().getBlockState(at);
        Direction toLeft = state.getValue(LineSorterBlock.FACING).getCounterClockWise();
        java.util.function.BiConsumer<Item, Boolean> sample = (item, onLeft) -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 3));
            Vec3 where = Vec3.atCenterOf(at).add(Vec3.atLowerCornerOf(toLeft.getNormal()).scale(onLeft ? 0.3 : -0.3)).add(0, 0.5, 0);
            state.use(h.getLevel(), player, InteractionHand.MAIN_HAND, new BlockHitResult(where, Direction.UP, at, false));
            check(player.getMainHandItem().getCount() == 3, "setting a sample took it from the hand");
        };
        sample.accept(Items.BEEF, true);
        sample.accept(Items.LEATHER, false);
        sample.accept(Items.BONE, false);
        sample.accept(Items.BONE, false); // again: off the list
        check(sorter.samples(LineSorterBlockEntity.LEFT).equals(java.util.List.of(Items.BEEF)) && sorter.samples(LineSorterBlockEntity.RIGHT).equals(java.util.List.of(Items.LEATHER)), "samples: " + sorter.samples(0) + " / " + sorter.samples(1));
        sorter.load(sorter.saveWithoutMetadata());
        check(sorter.samples(LineSorterBlockEntity.LEFT).equals(java.util.List.of(Items.BEEF)), "the samples were not saved");
        for (int i = 0; i < left.getContainerSize(); i++) {
            left.setItem(i, new ItemStack(Items.COBBLESTONE, 64)); // the left outlet is full
        }
        hopper.items().setStackInSlot(0, new ItemStack(Items.LEATHER, 10));
        hopper.items().setStackInSlot(1, new ItemStack(Items.BONE, 7));
        hopper.items().setStackInSlot(2, new ItemStack(Items.BEEF, 12));
        hopper.items().setStackInSlot(3, new ItemStack(Items.FEATHER, 5));
        java.util.Map<String, Integer> all = everything(h);
        h.runAfterDelay(200, () -> {
            check(right.countItem(Items.LEATHER) == 10 && inside(right).size() == 1, "right outlet: " + inside(right));
            check(front.countItem(Items.BONE) == 7 && front.countItem(Items.BEEF) == 0, "front outlet: " + inside(front));
            check(sorter.item().is(Items.BEEF) && sorter.item().getCount() == 12, "the beef should wait in the sorter for its outlet, there is " + sorter.item());
            check(front.countItem(Items.FEATHER) == 0, "goods behind a waiting pile went round it");
            check(everything(h).equals(all) && nothingOnTheFloor(h), "something was made or lost: " + everything(h));
            left.setItem(0, ItemStack.EMPTY);
        });
        h.runAfterDelay(400, () -> {
            check(left.countItem(Items.BEEF) == 12 && front.countItem(Items.FEATHER) == 5, "after room was made: left " + inside(left).get("minecraft:beef") + ", front " + inside(front));
            all.merge("minecraft:cobblestone", -64, Integer::sum); // the pile taken out by hand
            check(everything(h).equals(all) && nothingOnTheFloor(h), "something was made or lost: " + everything(h));
            h.succeed();
        });
    }

    /** A console says which hopper, belt or sorter after which station is blocked, and by what; and a chest with room in a pile is not called full. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void consoleSaysWhereTheGoodsAreStuck(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        check(motor.addHook(h.absolutePos(new BlockPos(5, 5, 2))) == null, "the hook was refused: " + motor.status());
        motor.setHalted(true);
        var arm = (LineStationBlockEntity) h.getBlockEntity(new BlockPos(4, 5, 1));
        arm.setTool(new ItemStack(Items.IRON_SWORD));
        var box = (net.minecraft.world.level.block.entity.ChestBlockEntity) h.getBlockEntity(new BlockPos(4, 1, 1));
        for (int i = 0; i < box.getContainerSize(); i++) {
            box.setItem(i, new ItemStack(Items.BEEF, 40));
        }
        check(!says(motor.report(), "report.autofeeder.container_full", 2), "a chest with room in every pile is called full");
        for (int i = 0; i < box.getContainerSize(); i++) {
            box.setItem(i, new ItemStack(Items.BEEF, 64));
        }
        check(says(motor.report(), "report.autofeeder.container_full", 2), "a chest that is full is not called full: " + motor.report());
        LineHopperBlockEntity hopper = hopper(h, new BlockPos(4, 1, 1), Direction.SOUTH);
        belt(h, new BlockPos(4, 1, 2), Direction.SOUTH);
        belt(h, new BlockPos(4, 1, 3), Direction.SOUTH); // and nothing after it
        hopper.items().setStackInSlot(0, new ItemStack(Items.BEEF, 8));
        h.runAfterDelay(2 * LineBeltBlockEntity.travel() + Conveyor.WAIT_TICKS / 2, () -> check(!says(motor.report(), "report.autofeeder.downstream", 1) && !says(motor.report(), "report.autofeeder.downstream", 2), "a belt that has only just stopped raises the alarm"));
        h.runAfterDelay(Conveyor.ALARM_TICKS + 60, () -> {
            check(says(motor.report(), "report.autofeeder.downstream", 2), "nothing is said of the belt that has nowhere to send its goods: " + motor.report());
            h.succeed();
        });
    }

    /** A hundred belts in a ring, every one loaded: nothing is lost in ten rounds of ticks, and what it costs is written down. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aHundredBeltsRunWithoutLosingAnything(GameTestHelper h) {
        java.util.List<BlockPos> ring = new java.util.ArrayList<>();
        java.util.List<Direction> ways = new java.util.ArrayList<>();
        for (int layer = 0; layer < 4; layer++) { // four rings of 28 on top of one another: 112 belts
            int y = 1 + layer;
            for (int x = 0; x < 7; x++) { ring.add(new BlockPos(x, y, 0)); ways.add(Direction.EAST); }
            for (int z = 0; z < 7; z++) { ring.add(new BlockPos(7, y, z)); ways.add(Direction.SOUTH); }
            for (int x = 7; x > 0; x--) { ring.add(new BlockPos(x, y, 7)); ways.add(Direction.WEST); }
            for (int z = 7; z > 0; z--) { ring.add(new BlockPos(0, y, z)); ways.add(Direction.NORTH); }
        }
        for (int i = 0; i < ring.size(); i++) {
            belt(h, ring.get(i), ways.get(i));
        }
        for (int y = 1; y <= 4; y++) {
            h.setBlock(new BlockPos(1, y, 1), Blocks.REDSTONE_BLOCK); // each ring is a line of its own and wants its own signal
        }
        int loaded = 0;
        for (int i = 0; i < ring.size(); i += 2) { // every other cell: a ring with no gap in it could never move
            check(((LineBeltBlockEntity) h.getBlockEntity(ring.get(i))).take(new ItemStack(Items.BEEF, 1 + i % 64), Direction.UP), "a belt refused its pile");
            loaded += 1 + i % 64;
        }
        int total = loaded;
        long[] spent = {0};
        int[] ticks = {0};
        h.onEachTick(() -> {
            long t0 = System.nanoTime();
            for (BlockPos at : ring) {
                if (h.getBlockEntity(at) instanceof LineBeltBlockEntity belt) {
                    belt.serverTick(); // a second tick of each, timed: the game's own comes on top
                }
            }
            spent[0] += System.nanoTime() - t0;
            ticks[0]++;
        });
        h.runAfterDelay(300, () -> {
            int now = everything(h).values().stream().mapToInt(Integer::intValue).sum();
            check(now == total && nothingOnTheFloor(h), "a ring of belts held " + total + " and now holds " + now);
            org.slf4j.LoggerFactory.getLogger("autofeeder").info("[belts] {} belts, {} loaded: {} us a tick for all of them, over {} ticks", ring.size(), ring.size() / 2, spent[0] / 1000 / Math.max(1, ticks[0]), ticks[0]);
            h.succeed();
        });
    }

    /** A belt whose pile cannot go on is seen to stand, and to run again when the pile has gone; a sorter says which of its outlets it is that takes nothing. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void jammedBeltStandsAndSorterNamesTheOutlet(GameTestHelper h) {
        liveFloor(h);
        belt(h, new BlockPos(1, 1, 1), Direction.EAST);
        belt(h, new BlockPos(2, 1, 1), Direction.EAST);
        var first = (LineBeltBlockEntity) h.getBlockEntity(new BlockPos(1, 1, 1));
        var last = (LineBeltBlockEntity) h.getBlockEntity(new BlockPos(2, 1, 1));
        h.setBlock(new BlockPos(3, 1, 1), ModRegistry.LINE_SORTER.get().defaultBlockState().setValue(LineSorterBlock.FACING, Direction.EAST));
        var sorter = (LineSorterBlockEntity) h.getBlockEntity(new BlockPos(3, 1, 1));
        chest(h, new BlockPos(4, 1, 1));
        sorter.toggle(LineSorterBlockEntity.RIGHT, Items.BONE); // and nothing stands on its right
        first.take(new ItemStack(Items.BONE, 4), Direction.WEST);
        h.runAfterDelay(40, () -> first.take(new ItemStack(Items.BEEF, 2), Direction.WEST));
        h.runAfterDelay(120, () -> {
            String said = sorter.describe().toString();
            check(said.contains("info.autofeeder.sorter.blocked") && said.contains("info.autofeeder.sorter.way.1") && said.contains("info.autofeeder.sorter.why.2"), "the sorter does not say that its right outlet has nothing to send to: " + said);
            check(last.jammed() && last.item().is(Items.BEEF), "the belt before a blocked sorter should stand with its pile, it holds " + last.item());
            check(last.clock(0) == last.clock(0.5F), "a jammed belt's surface runs on");
            check(!first.jammed() && first.clock(0) != first.clock(0.5F), "an empty belt behind the jam should run");
            chest(h, new BlockPos(3, 1, 2));
        });
        h.runAfterDelay(200, () -> {
            check(!last.jammed() && last.item().isEmpty() && last.clock(0) != last.clock(0.5F), "the belt did not start again");
            check(((net.minecraft.world.Container) h.getBlockEntity(new BlockPos(3, 1, 2))).countItem(Items.BONE) == 4 && ((net.minecraft.world.Container) h.getBlockEntity(new BlockPos(4, 1, 1))).countItem(Items.BEEF) == 2, "the goods did not arrive");
            h.succeed();
        });
    }

    // ---- filling machine, cold store ---------------------------------------------------------------------

    private static LineBottlerBlockEntity bottler(GameTestHelper h, BlockPos at, Direction facing) {
        h.setBlock(at, ModRegistry.LINE_BOTTLER.get().defaultBlockState().setValue(LineBottlerBlock.FACING, facing));
        return (LineBottlerBlockEntity) h.getBlockEntity(at);
    }

    private static final net.minecraftforge.fluids.capability.IFluidHandler.FluidAction DO = net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;

    private static net.minecraftforge.fluids.FluidStack water(int amount) {
        return new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, amount);
    }

    /** Under a tank, set to bottles: without bottles it waits and uses nothing; with them it fills only what its output can take; the rest follows when there is somewhere for it to go. */
    @GameTest(template = "empty", timeoutTicks = 500)
    public static void bottlerWaitsForBottlesAndForRoom(GameTestHelper h) {
        liveFloor(h);
        LineBottlerBlockEntity bottler = bottler(h, new BlockPos(2, 1, 2), Direction.EAST);
        h.setBlock(new BlockPos(2, 2, 2), ModRegistry.LINE_TANK.get());
        var tank = (LineTankBlockEntity) h.getBlockEntity(new BlockPos(2, 2, 2));
        tank.column().fill(water(1000), DO);
        h.runAfterDelay(70, () -> {
            check(tank.fluid().isEmpty() && bottler.tank().getFluidAmount() == 1000, "the tank above did not run into the machine: " + bottler.tank().getFluidAmount());
            check(bottler.state() == LineBottlerBlockEntity.NO_EMPTIES && bottler.output().getStackInSlot(0).isEmpty(), "without bottles it should wait, state " + bottler.state());
            var side = bottler.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER, Direction.NORTH).orElse(null);
            check(net.minecraftforge.items.ItemHandlerHelper.insertItemStacked(side, new ItemStack(Items.GLASS_BOTTLE, 4), false).isEmpty(), "the machine refused empty bottles at its side");
            check(net.minecraftforge.items.ItemHandlerHelper.insertItemStacked(side, new ItemStack(Items.BEEF), false).getCount() == 1, "the machine took beef for a bottle");
            check(!bottler.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER, Direction.EAST).isPresent(), "its outlet takes things in");
        });
        h.runAfterDelay(140, () -> {
            // a water bottle does not stack: the slot holds one, and the machine has used exactly one bottle and a quarter bucket
            check(bottler.output().getStackInSlot(0).is(Items.POTION) && bottler.output().getStackInSlot(0).getCount() == 1, "output: " + bottler.output().getStackInSlot(0));
            check(bottler.tank().getFluidAmount() == 750 && bottler.empties().getStackInSlot(0).getCount() == 3, "it used more than it could put down: " + bottler.tank().getFluidAmount() + " mB, " + bottler.empties().getStackInSlot(0).getCount() + " bottles");
            check(bottler.state() == LineBottlerBlockEntity.OUT_FULL, "a full output should be said: " + bottler.state());
            bottler.load(bottler.saveWithoutMetadata());
            check(bottler.tank().getFluidAmount() == 750 && bottler.empties().getStackInSlot(0).getCount() == 3 && bottler.output().getStackInSlot(0).is(Items.POTION), "saving changed what it holds");
            chest(h, new BlockPos(3, 1, 2));
        });
        h.runAfterDelay(300, () -> {
            var box = (net.minecraft.world.Container) h.getBlockEntity(new BlockPos(3, 1, 2));
            check(box.countItem(Items.POTION) == 4, "four bottles of water should be in the chest: " + inside(box));
            check(bottler.tank().getFluidAmount() == 0 && bottler.empties().getStackInSlot(0).isEmpty() && bottler.output().getStackInSlot(0).isEmpty(), "something is left in the machine");
            check(nothingOnTheFloor(h), "something fell on the floor");
            h.succeed();
        });
    }

    /** Set to buckets it fills buckets; set to dye it makes nothing of water, and uses none. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void bottlerMakesOnlyWhatItIsSetTo(GameTestHelper h) {
        liveFloor(h);
        LineBottlerBlockEntity buckets = bottler(h, new BlockPos(2, 1, 2), Direction.EAST);
        var box = chest(h, new BlockPos(3, 1, 2));
        buckets.setMode(LineBottlerBlockEntity.Mode.BUCKET);
        buckets.tank().fill(water(2500), DO);
        buckets.empties().setStackInSlot(0, new ItemStack(Items.BUCKET, 3));
        LineBottlerBlockEntity dye = bottler(h, new BlockPos(2, 1, 5), Direction.EAST);
        var dyeBox = chest(h, new BlockPos(3, 1, 5));
        dye.setMode(LineBottlerBlockEntity.Mode.DYE);
        dye.tank().fill(water(1000), DO);
        dye.empties().setStackInSlot(0, new ItemStack(Items.GLASS_BOTTLE, 8));
        LineBottlerBlockEntity wrong = bottler(h, new BlockPos(2, 1, 7), Direction.EAST); // set to bottles, given buckets
        wrong.tank().fill(water(1000), DO);
        wrong.empties().setStackInSlot(0, new ItemStack(Items.BUCKET, 2));
        h.runAfterDelay(200, () -> {
            check(box.countItem(Items.WATER_BUCKET) == 2 && buckets.tank().getFluidAmount() == 500 && buckets.empties().getStackInSlot(0).getCount() == 1, "buckets: " + inside(box) + ", " + buckets.tank().getFluidAmount() + " mB left");
            check(buckets.state() == LineBottlerBlockEntity.NO_FLUID, "half a bucket is not enough for a bucket: state " + buckets.state());
            check(dyeBox.isEmpty() && dye.tank().getFluidAmount() == 1000 && dye.empties().getStackInSlot(0).getCount() == 8 && dye.state() == LineBottlerBlockEntity.CANNOT, "water was made into something in dye mode");
            check(wrong.tank().getFluidAmount() == 1000 && wrong.empties().getStackInSlot(0).getCount() == 2 && wrong.output().getStackInSlot(0).isEmpty() && wrong.state() == LineBottlerBlockEntity.NO_EMPTIES, "the wrong container was used");
            Player player = h.makeMockPlayer();
            click(h, player, h.absolutePos(new BlockPos(2, 1, 7)));
            check(wrong.mode() == LineBottlerBlockEntity.Mode.BUCKET, "an empty hand did not change the mode");
            h.succeed();
        });
    }

    /** Blood, with Butchercraft: bottles in bottle mode, dye in dye mode, and never the one for want of the other. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void bottlerPutsBloodUpAsItIsTold(GameTestHelper h) {
        net.minecraft.world.level.material.Fluid blood = null;
        for (var entry : net.minecraftforge.registries.ForgeRegistries.FLUIDS.getEntries()) {
            if (entry.getKey().location().getPath().contains("blood") && entry.getValue().isSource(entry.getValue().defaultFluidState())) {
                blood = entry.getValue();
            }
        }
        if (blood == null) {
            h.succeed(); // no mod with blood here
            return;
        }
        liveFloor(h);
        LineBottlerBlockEntity bottles = bottler(h, new BlockPos(2, 1, 2), Direction.EAST);
        var box = chest(h, new BlockPos(3, 1, 2));
        bottles.tank().fill(new net.minecraftforge.fluids.FluidStack(blood, 1000), DO);
        LineBottlerBlockEntity dye = bottler(h, new BlockPos(2, 1, 5), Direction.EAST);
        var dyeBox = chest(h, new BlockPos(3, 1, 5));
        dye.setMode(LineBottlerBlockEntity.Mode.DYE);
        dye.tank().fill(new net.minecraftforge.fluids.FluidStack(blood, 1000), DO);
        h.runAfterDelay(100, () -> {
            check(box.isEmpty() && bottles.tank().getFluidAmount() == 1000, "blood was made into something for want of bottles: " + inside(box));
            check(dyeBox.countItem(Items.RED_DYE) == 8 && dye.tank().getFluidAmount() == 0, "a bucket of blood is 8 red dye: " + inside(dyeBox));
            bottles.empties().setStackInSlot(0, new ItemStack(Items.GLASS_BOTTLE, 4));
        });
        h.runAfterDelay(250, () -> {
            java.util.Map<String, Integer> got = inside(box);
            check(got.size() == 1 && got.values().iterator().next() == 4 && got.keySet().iterator().next().contains("blood"), "four bottles of blood: " + got);
            check(bottles.tank().getFluidAmount() == 0 && bottles.empties().getStackInSlot(0).isEmpty(), "something is left in the machine");
            h.succeed();
        });
    }

    /** A cold store at the end of a belt takes food as it is and leaves the rest on the belt; broken, it gives back what it held, once. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void fridgeTakesFoodFromABeltAndNothingElse(GameTestHelper h) {
        liveFloor(h);
        LineHopperBlockEntity hopper = hopper(h, new BlockPos(1, 1, 1), Direction.EAST);
        belt(h, new BlockPos(2, 1, 1), Direction.EAST);
        h.setBlock(new BlockPos(3, 1, 1), ModRegistry.LINE_FRIDGE.get().defaultBlockState().setValue(LineFridgeBlock.FACING, Direction.NORTH));
        var fridge = (LineFridgeBlockEntity) h.getBlockEntity(new BlockPos(3, 1, 1));
        ItemStack marked = new ItemStack(Items.COOKED_BEEF, 20);
        marked.getOrCreateTag().putString("Cook", "line 3");
        hopper.items().setStackInSlot(0, marked.copy());
        hopper.items().setStackInSlot(1, new ItemStack(Items.EGG, 16));
        hopper.items().setStackInSlot(2, new ItemStack(Items.BONE, 5));
        hopper.items().setStackInSlot(3, new ItemStack(Items.BREAD, 3));
        java.util.Map<String, Integer> all = everything(h);
        h.runAfterDelay(150, () -> {
            check(ItemStack.matches(fridge.items().getStackInSlot(0), marked), "the cold store changed what it was given: " + fridge.items().getStackInSlot(0));
            check(fridge.items().getStackInSlot(1).is(Items.EGG) && fridge.used() == 2 && fridge.count() == 36, "in the store: " + fridge.used() + " slots, " + fridge.count());
            var belt = (LineBeltBlockEntity) h.getBlockEntity(new BlockPos(2, 1, 1));
            check(belt.item().is(Items.BONE) && belt.item().getCount() == 5, "the bones should wait on the belt, there is " + belt.item());
            check(hopper.count() == 3, "bread went past the bones");
            check(!fridge.items().isItemValid(5, new ItemStack(Items.IRON_SWORD)) && fridge.items().insertItem(5, new ItemStack(Items.IRON_SWORD), false).getCount() == 1, "a sword in the cold store");
            check(h.getLevel().getBlockState(h.absolutePos(new BlockPos(3, 1, 1))).getAnalogOutputSignal(h.getLevel(), h.absolutePos(new BlockPos(3, 1, 1))) == 1, "comparator reading of two slots in 54");
            CompoundTag saved = fridge.saveWithoutMetadata();
            fridge.load(saved);
            check(ItemStack.matches(fridge.items().getStackInSlot(0), marked), "saving changed the store");
            check(!fridge.getUpdateTag().contains("Items"), "the whole store is sent to every client that sees it");
            h.setBlock(new BlockPos(3, 1, 1), Blocks.AIR);
            check(everything(h).equals(all), "breaking the store: " + everything(h) + ", was " + all);
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void lineKnowsWhenItsLoopIsBroken(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        BlockPos anywhere = h.absolutePos(new BlockPos(5, 5, 2));
        check(motor.addHook(anywhere) == null && motor.status() == LineMotorBlockEntity.Status.OK, "a closed loop was refused");
        h.setBlock(new BlockPos(3, 5, 3), Blocks.AIR);
        h.runAfterDelay(80, () -> {
            check(motor.status() == LineMotorBlockEntity.Status.OPEN, "a gap in the rail: " + motor.status());
            check(motor.hookCount() == 1, "the hook was lost with the loop");
            h.setBlock(new BlockPos(3, 5, 3), ModRegistry.LINE_RAIL.get());
            h.setBlock(new BlockPos(3, 5, 2), ModRegistry.LINE_RAIL.get()); // joins the two long sides: a branch
            h.runAfterDelay(80, () -> {
                check(motor.status() == LineMotorBlockEntity.Status.BRANCH, "a branch in the rail: " + motor.status());
                check(LineBlock.motorOf(h.getLevel(), h.absolutePos(new BlockPos(5, 5, 3))) == motor, "the motor was not found from the far side");
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void lineWorksThroughButchercraftsSteps(GameTestHelper h) {
        if (!BUTCHERCRAFT) {
            h.succeed();
            return;
        }
        LineMotorBlockEntity motor = line(h);
        // After the grabber and the blade, an arm in each of the next seven cells of the loop, in the order a cow needs.
        BlockPos[] cells = {new BlockPos(4, 5, 1), new BlockPos(5, 5, 1), new BlockPos(5, 5, 2), new BlockPos(5, 5, 3), new BlockPos(4, 5, 3), new BlockPos(3, 5, 3), new BlockPos(2, 5, 3)};
        String[] tools = {"minecraft:bucket", "minecraft:bucket", "minecraft:bucket", "butchercraft:skinning_knife", "butchercraft:bone_saw", "butchercraft:gut_knife", "butchercraft:butcher_knife"};
        for (int i = 0; i < cells.length; i++) {
            h.setBlock(cells[i], ModRegistry.LINE_ARM.get());
            Item tool = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation(tools[i]));
            ((LineStationBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(cells[i]))).setTool(new ItemStack(tool));
        }
        for (BlockPos at : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 2), new BlockPos(3, 1, 2)}) {
            h.spawnWithNoFreeWill(EntityType.COW, at);
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused: " + motor.status());
        h.runAfterDelay(145, () -> {
            LineMotorBlockEntity.Hook hook = motor.hooks().get(0);
            check(hook.kind == LineMotorBlockEntity.CARCASS && !hook.carcass.isEmpty(), "after the blade the hook should carry Butchercraft's carcass, kind " + hook.kind + " " + hook.carcass);
            check(Butchering.steps(h.getLevel(), hook.carcass).size() == 7, "a cow carcass has 7 steps, read: " + Butchering.steps(h.getLevel(), hook.carcass).size());
        });
        h.runAfterDelay(520, () -> {
            java.util.Set<String> got = new java.util.HashSet<>();
            for (var drop : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(ORIGIN)).inflate(8))) {
                got.add(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(drop.getItem().getItem()).toString());
            }
            for (String wanted : new String[]{"butchercraft:blood_fluid_bucket", "butchercraft:cow_hide", "butchercraft:cow_head_item", "butchercraft:heart", "butchercraft:beef_roast"}) {
                check(got.contains(wanted), "no " + wanted + " came off the line; got " + got);
            }
            check(motor.hooks().get(0).kind == LineMotorBlockEntity.EMPTY, "the carcass was not finished: stage " + motor.hooks().get(0).stage);
            check(((LineStationBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(cells[0]))).tool().isEmpty(), "the bucket of the first arm should be used up");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1800)
    public static void hideGoesRoundTheLineAndComesOffAsLeather(GameTestHelper h) {
        if (!BUTCHERCRAFT) {
            h.succeed();
            return;
        }
        LineMotorBlockEntity motor = line(h);
        BlockPos[] cells = {new BlockPos(4, 5, 1), new BlockPos(5, 5, 1), new BlockPos(5, 5, 2), new BlockPos(5, 5, 3), new BlockPos(4, 5, 3), new BlockPos(3, 5, 3), new BlockPos(2, 5, 3), new BlockPos(1, 5, 3)};
        String[] tools = {"minecraft:bucket", "minecraft:bucket", "minecraft:bucket", "butchercraft:skinning_knife", "butchercraft:bone_saw", "butchercraft:gut_knife", "butchercraft:butcher_knife", "minecraft:shears"};
        for (int i = 0; i < cells.length; i++) {
            h.setBlock(cells[i], ModRegistry.LINE_ARM.get());
            Item tool = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation(tools[i]));
            ((LineStationBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(cells[i]))).setTool(new ItemStack(tool));
        }
        for (BlockPos at : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 2), new BlockPos(3, 1, 2)}) {
            h.spawnWithNoFreeWill(EntityType.COW, at);
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused: " + motor.status());
        boolean[] seen = {false};
        h.onEachTick(() -> {
            if (!motor.hooks().isEmpty() && net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(motor.hooks().get(0).carcass.getItem()).getPath().equals("cow_hide")) {
                seen[0] = true;
            }
        });
        h.runAfterDelay(1600, () -> {
            int leather = 0, hides = 0;
            for (var drop : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(ORIGIN)).inflate(8))) {
                leather += drop.getItem().is(Items.LEATHER) ? drop.getItem().getCount() : 0;
                hides += net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(drop.getItem().getItem()).getPath().equals("cow_hide") ? 1 : 0;
            }
            check(seen[0], "the hide never hung on the hook");
            check(hides == 0, "the hide should have stayed on the line, " + hides + " fell");
            check(leather >= 12, "a cow's hide gives 12 leather, " + leather + " came off; waiting " + motor.waiting() + " hook " + motor.hooks().get(0).kind + " " + motor.hooks().get(0).carcass + " stage " + motor.hooks().get(0).stage + " idle " + motor.hooks().get(0).idle);
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void benchCutsUpWhatItsToolsCanAndLeavesTheRest(GameTestHelper h) {
        BlockPos at = new BlockPos(2, 2, 2);
        h.setBlock(at.below(), Blocks.CHEST);
        h.setBlock(at, ModRegistry.LINE_BENCH.get());
        h.setBlock(at.above(), Blocks.CHEST);
        LineBenchBlockEntity bench = (LineBenchBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(at));
        net.minecraft.world.Container in = (net.minecraft.world.Container) h.getLevel().getBlockEntity(h.absolutePos(at.above()));
        net.minecraft.world.Container out = (net.minecraft.world.Container) h.getLevel().getBlockEntity(h.absolutePos(at.below()));
        if (!BUTCHERCRAFT) {
            in.setItem(0, new ItemStack(Items.BEEF, 4));
            bench.addTool(new ItemStack(Items.IRON_SWORD));
            h.runAfterDelay(60, () -> {
                check(in.getItem(0).getCount() == 4 && bench.state() == 4, "without Butchercraft the bench takes nothing and says why: state " + bench.state());
                h.succeed();
            });
            return;
        }
        java.util.function.Function<String, Item> item = id -> net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation(id));
        in.setItem(0, new ItemStack(Items.BEEF, 4));                                  // wants a butcher knife: must stay
        in.setItem(1, new ItemStack(item.apply("butchercraft:cow_head_item"), 2));    // wants a gut knife
        ItemStack knife = new ItemStack(item.apply("butchercraft:gut_knife"));
        check(bench.addTool(knife), "the bench refused the knife");
        h.runAfterDelay(160, () -> {
            check(in.getItem(0).getCount() == 4, "the beef is not for a gut knife and should still be above: " + in.getItem(0));
            check(in.getItem(1).isEmpty(), "both heads should have been taken: " + in.getItem(1));
            int got = 0;
            for (int i = 0; i < out.getContainerSize(); i++) {
                got += out.getItem(i).getCount();
            }
            check(got > 0, "nothing came out of two heads");
            check(bench.tool(0).getDamageValue() == 2, "two pieces, two points of wear: " + bench.tool(0).getDamageValue());
            check(h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(at)).inflate(4)).isEmpty(), "something fell on the floor");
            h.succeed();
        });
    }

    /** Chicken and rabbit: Butchercraft cuts them up on its block, the line does the same steps on its hooks. */
    private static void smallAnimal(GameTestHelper h, EntityType<? extends net.minecraft.world.entity.animal.Animal> type, String[] tools, String carcass, String[] wanted) {
        LineMotorBlockEntity motor = line(h);
        BlockPos[] cells = {new BlockPos(4, 5, 1), new BlockPos(5, 5, 1), new BlockPos(5, 5, 2)};
        for (int i = 0; i < cells.length; i++) {
            h.setBlock(cells[i], ModRegistry.LINE_ARM.get());
            Item tool = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation(tools[i]));
            ((LineStationBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(cells[i]))).setTool(new ItemStack(tool, tool == Items.GLASS_BOTTLE ? 8 : 1));
        }
        for (BlockPos at : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 2), new BlockPos(3, 1, 2)}) {
            h.spawnWithNoFreeWill(type, at);
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused: " + motor.status());
        boolean[] seen = {false};
        h.onEachTick(() -> {
            if (!motor.hooks().isEmpty() && net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(motor.hooks().get(0).carcass.getItem()).getPath().equals(carcass)) {
                seen[0] = true;
            }
        });
        h.runAfterDelay(330, () -> {
            java.util.Map<String, Integer> got = new java.util.TreeMap<>();
            for (var drop : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(ORIGIN)).inflate(8))) {
                got.merge(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(drop.getItem().getItem()).toString(), drop.getItem().getCount(), Integer::sum);
            }
            check(seen[0], "the hook never carried " + carcass + "; got " + got);
            for (String item : wanted) {
                check(got.containsKey(item), "no " + item + " came off the line; got " + got);
            }
            int blood = 0; // the chest under the first arm took them
            if (h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 1, 1))) instanceof net.minecraft.world.Container chest) {
                for (int i = 0; i < chest.getContainerSize(); i++) {
                    blood += net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(chest.getItem(i).getItem()).getPath().equals("blood_fluid_bottle") ? chest.getItem(i).getCount() : 0;
                }
            }
            check(blood == 2, "two bottles of blood from one small animal in one stop, in the chest: " + blood + "; on the floor " + got);
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 500)
    public static void chickenIsBledPluckedAndGutted(GameTestHelper h) {
        if (!BUTCHERCRAFT) {
            h.succeed();
            return;
        }
        smallAnimal(h, EntityType.CHICKEN, new String[]{"minecraft:glass_bottle", "minecraft:shears", "butchercraft:gut_knife"}, "chicken_carcass",
                new String[]{"minecraft:feather", "minecraft:chicken", "butchercraft:chicken_head_item"});
    }

    @GameTest(template = "empty", timeoutTicks = 500)
    public static void rabbitIsBledSkinnedAndGutted(GameTestHelper h) {
        if (!BUTCHERCRAFT) {
            h.succeed();
            return;
        }
        smallAnimal(h, EntityType.RABBIT, new String[]{"minecraft:glass_bottle", "butchercraft:skinning_knife", "butchercraft:gut_knife"}, "brown_rabbit_carcass",
                new String[]{"minecraft:rabbit_hide", "minecraft:rabbit"});
    }

    private static boolean says(java.util.List<LineMotorBlockEntity.Row> rows, String keyStart, int level) {
        for (LineMotorBlockEntity.Row row : rows) {
            if (row.level() == level && row.text().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text && text.getKey().startsWith(keyStart)) {
                return true;
            }
            // a station's row wraps the state in "N: name: state"
            if (row.level() == level && row.text().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text) {
                for (Object arg : text.getArgs()) {
                    if (arg instanceof net.minecraft.network.chat.Component c && c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents inner && inner.getKey().startsWith(keyStart)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @GameTest(template = "empty", timeoutTicks = 1000)
    public static void consoleRaisesTheAlarmAndSaysWhatIsMissing(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        h.setBlock(new BlockPos(7, 1, 7), ModRegistry.LINE_CONSOLE.get());
        BlockPos at = h.absolutePos(new BlockPos(7, 1, 7));
        LineConsoleBlockEntity console = (LineConsoleBlockEntity) h.getLevel().getBlockEntity(at);
        for (BlockPos cow : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 2), new BlockPos(3, 1, 2)}) {
            h.spawnWithNoFreeWill(EntityType.COW, cow);
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused");
        LineStationBlockEntity arm = (LineStationBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 5, 1)));
        h.runAfterDelay(45, () -> {
            check(LineMotorBlockEntity.nearest(h.getLevel(), at, 32) == motor, "the console did not find the motor");
            check(says(console.rows(), "report.autofeeder.arm_empty", 2), "an arm without a tool should be an alarm");
            check(h.getLevel().getBlockState(at).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT), "the lamp is not lit");
            check(h.getLevel().getBlockState(at).getSignal(h.getLevel(), at, Direction.UP) == 15, "no redstone signal with the alarm");
        });
        // Nobody loads the arm: the cow is grabbed and slaughtered, and its carcass goes round and round.
        h.runAfterDelay(900, () -> {
            check(says(console.rows(), "report.autofeeder.stuck", 2), "a carcass that has gone a whole loop untouched should be reported");
            arm.setTool(new ItemStack(Items.IRON_SWORD));
            h.setBlock(new BlockPos(3, 5, 3), Blocks.AIR); // and now the loop is broken
            h.runAfterDelay(60, () -> {
                check(console.rows().size() == 1 && console.worst() == 2, "a broken loop is the one thing to say: " + console.rows().size());
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void bucketComesBackWhenTheBloodHasSomewhereToGo(GameTestHelper h) {
        if (!BUTCHERCRAFT) {
            h.succeed();
            return;
        }
        LineMotorBlockEntity motor = line(h);
        h.setBlock(new BlockPos(4, 1, 1), ModRegistry.TRASH_CAN.get()); // under the arm: the blood is thrown away
        LineStationBlockEntity arm = (LineStationBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 5, 1)));
        arm.setTool(new ItemStack(Items.BUCKET));
        for (BlockPos cow : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 2), new BlockPos(3, 1, 2)}) {
            h.spawnWithNoFreeWill(EntityType.COW, cow);
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused");
        h.runAfterDelay(200, () -> {
            check(motor.hooks().get(0).stage == 3, "one arm whose bucket comes back bleeds the cow all three times in one stop, stage " + motor.hooks().get(0).stage);
            check(arm.tool().is(Items.BUCKET) && arm.tool().getCount() == 1, "the bucket should be back in the arm: " + arm.tool());
            check(h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(ORIGIN)).inflate(5)).isEmpty(), "something fell on the floor"); // this plot only: the next test is 11 blocks on
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void tanksOnTopOfOneAnotherAreOneTallTank(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), ModRegistry.LINE_TANK.get());
        h.setBlock(new BlockPos(1, 2, 1), ModRegistry.LINE_TANK.get());
        LineTankBlockEntity low = (LineTankBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(1, 1, 1)));
        LineTankBlockEntity high = (LineTankBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(1, 2, 1)));
        var all = high.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER).orElseThrow(() -> new IllegalStateException("no fluid handler"));
        var water = new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 40_000);
        var go = net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        check(all.getTankCapacity(0) == 64_000, "two blocks hold 64 buckets, not " + all.getTankCapacity(0));
        check(all.fill(water, go) == 40_000, "40 buckets should fit");
        check(low.fluid().getAmount() == 32_000 && high.fluid().getAmount() == 8_000, "it fills from the bottom: " + low.fluid().getAmount() + " / " + high.fluid().getAmount());
        check(all.fill(new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.LAVA, 1000), go) == 0, "lava went in on top of water");
        check(all.fill(water, go) == 24_000, "only 24 buckets of room were left");
        check(all.drain(10_000, go).getAmount() == 10_000 && high.fluid().getAmount() == 22_000 && low.fluid().getAmount() == 32_000, "it drains from the top");
        check(h.getLevel().getBlockState(h.absolutePos(new BlockPos(1, 1, 1))).getAnalogOutputSignal(h.getLevel(), h.absolutePos(new BlockPos(1, 1, 1))) == 15, "a full tank reads 15 on a comparator");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void bloodGoesIntoTheTankAndTheBucketBack(GameTestHelper h) {
        if (!BUTCHERCRAFT) {
            h.succeed();
            return;
        }
        LineMotorBlockEntity motor = line(h);
        h.setBlock(new BlockPos(4, 1, 1), ModRegistry.LINE_TANK.get());
        LineTankBlockEntity tank = (LineTankBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 1, 1)));
        LineStationBlockEntity arm = (LineStationBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 5, 1)));
        arm.setTool(new ItemStack(Items.BUCKET));
        for (BlockPos cow : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 2), new BlockPos(3, 1, 2)}) {
            h.spawnWithNoFreeWill(EntityType.COW, cow);
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused");
        h.runAfterDelay(200, () -> {
            check(tank.fluid().getAmount() == 3000, "all three buckets of a cow's blood should be in the tank, there is " + tank.fluid().getAmount() + " of " + tank.fluid().getDisplayName().getString());
            check(arm.tool().is(Items.BUCKET) && arm.tool().getCount() == 1, "the bucket should be back in the arm: " + arm.tool());
            check(h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(ORIGIN)).inflate(8)).isEmpty(), "something fell on the floor");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void consoleIsSixBlocksAndItsSwitchStopsTheLine(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        BlockPos main = h.absolutePos(new BlockPos(6, 1, 6));
        LineConsoleBlock.place(h.getLevel(), main, net.minecraft.core.Direction.NORTH);
        for (int part = 0; part < 6; part++) {
            check(h.getLevel().getBlockState(LineConsoleBlock.cell(main, net.minecraft.core.Direction.NORTH, part)).is(ModRegistry.LINE_CONSOLE.get()), "cell " + part + " of the console is missing");
        }
        check(LineConsoleBlock.cell(main, net.minecraft.core.Direction.NORTH, 5).equals(main.west().above().south()), "the cabinet stands behind the desk, the switch to the right");
        LineConsoleBlockEntity console = (LineConsoleBlockEntity) h.getLevel().getBlockEntity(main);
        for (BlockPos cow : new BlockPos[]{new BlockPos(2, 1, 1), new BlockPos(1, 1, 2), new BlockPos(3, 1, 2)}) {
            h.spawnWithNoFreeWill(EntityType.COW, cow);
        }
        check(motor.addHook(h.absolutePos(new BlockPos(1, 5, 1))) == null, "the hook was refused");
        console.toggleLine(null);
        check(motor.halted() && !h.getLevel().getBlockState(main).getValue(LineConsoleBlock.ON), "the switch should have stopped the line");
        LineStationBlockEntity arm = (LineStationBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 5, 1)));
        arm.setTool(new ItemStack(Items.IRON_AXE));
        h.runAfterDelay(50, () -> {
            check(!h.getLevel().getBlockState(main).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT), "nothing is wrong yet: " + motor.report());
            arm.setTool(ItemStack.EMPTY);
        });
        h.runAfterDelay(100, () -> {
            BlockPos far = LineConsoleBlock.cell(main, net.minecraft.core.Direction.NORTH, 5);
            check(h.getLevel().getBlockState(main).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT), "an arm lost its tool: the console should be lit");
            check(h.getLevel().getBlockState(far).getSignal(h.getLevel(), far, net.minecraft.core.Direction.UP) == 15, "every cell of the console gives the alarm signal");
            arm.setTool(new ItemStack(Items.IRON_AXE));
        });
        h.runAfterDelay(120, () -> {
            check(motor.hooks().get(0).kind == LineMotorBlockEntity.EMPTY, "a stopped line grabbed something");
            check(says(motor.report(), "info.autofeeder.line.halted", 1), "the report should say the line is stopped at the console");
            console.toggleLine(null);
            check(!motor.halted(), "the switch should have started the line again");
        });
        h.runAfterDelay(260, () -> {
            check(motor.hooks().get(0).kind != LineMotorBlockEntity.EMPTY || h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.animal.Cow.class, new net.minecraft.world.phys.AABB(h.absolutePos(ORIGIN)).inflate(8)).size() < 3, "a running line should have grabbed a cow by now");
            h.getLevel().destroyBlock(LineConsoleBlock.cell(main, net.minecraft.core.Direction.NORTH, 4), false);
            for (int part = 0; part < 6; part++) {
                check(h.getLevel().getBlockState(LineConsoleBlock.cell(main, net.minecraft.core.Direction.NORTH, part)).isAir(), "cell " + part + " stayed behind when the console was broken");
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void tankLetsItsFluidOutIntoTheBoxBelow(GameTestHelper h) {
        BlockPos box = new BlockPos(1, 1, 1), tankAt = new BlockPos(1, 2, 1);
        h.setBlock(box, Blocks.BARREL);
        h.setBlock(tankAt, ModRegistry.LINE_TANK.get());
        var barrel = (net.minecraft.world.level.block.entity.BarrelBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(box));
        barrel.setItem(0, new ItemStack(Items.GLASS_BOTTLE, 3));
        LineTankBlockEntity tank = (LineTankBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(tankAt));
        var all = tank.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER).orElseThrow(() -> new IllegalStateException("no fluid handler"));
        var go = net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        all.fill(new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 2000), go);
        h.runAfterDelay(50, () -> {
            check(barrel.countItem(Items.POTION) == 3 && barrel.countItem(Items.GLASS_BOTTLE) == 0, "three bottles of water should be in the barrel: " + barrel.countItem(Items.POTION) + ", tank " + tank.fluid().getAmount() + ", is " + h.getBlockState(tankAt) + ", t " + h.getTick() + ", time " + h.getLevel().getGameTime());
            check(tank.fluid().getAmount() == 1250, "three bottles are 750 of the 2000: " + tank.fluid().getAmount());
            all.drain(5000, go);
            var blood = net.minecraftforge.registries.ForgeRegistries.FLUIDS.getValue(new net.minecraft.resources.ResourceLocation("butchercraft", "blood_fluid"));
            if (!BUTCHERCRAFT || blood == null || blood == net.minecraft.world.level.material.Fluids.EMPTY) {
                h.succeed();
                return;
            }
            all.fill(new net.minecraftforge.fluids.FluidStack(blood, 1000), go);
            h.runAfterDelay(50, () -> {
                check(barrel.countItem(Items.RED_DYE) == 8 && tank.fluid().isEmpty(), "a bucket of blood with no bottles is 8 red dye: " + barrel.countItem(Items.RED_DYE) + ", left " + tank.fluid().getAmount());
                check(tank.outlet() == 4, "the tank should say it makes dye: " + tank.outlet());
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void armTakesItsNextToolFromTheBoxAbove(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        h.setBlock(new BlockPos(4, 6, 1), Blocks.BARREL);
        var barrel = (net.minecraft.world.level.block.entity.BarrelBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 6, 1)));
        LineStationBlockEntity arm = (LineStationBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 5, 1)));
        ItemStack worn = new ItemStack(Items.IRON_AXE);
        worn.setDamageValue(worn.getMaxDamage() - 2);
        arm.setTool(worn);
        barrel.setItem(0, new ItemStack(Items.IRON_SWORD));
        barrel.setItem(1, new ItemStack(Items.IRON_AXE));
        barrel.setItem(2, new ItemStack(Items.IRON_AXE));
        arm.restock();
        check(arm.spares() == 2 && arm.tool().getDamageValue() > 0, "two axes wait above, and the worn one stays while it lasts: " + arm.spares());
        h.runAfterDelay(30, () -> {
        check(says(motor.report(), "report.autofeeder.with_spares", 0), "a worn tool with spares above is nothing to worry about: " + motor.report());
        arm.setTool(ItemStack.EMPTY); // it broke
        arm.restock();
        check(arm.tool().is(Items.IRON_AXE) && arm.tool().getDamageValue() == 0 && arm.spares() == 1, "the arm should have taken a new axe, not the sword: " + arm.tool());
        check(barrel.getItem(0).is(Items.IRON_SWORD), "the sword is not what the arm had");
        arm.setTool(new ItemStack(Items.BUCKET, 2));
        barrel.setItem(3, new ItemStack(Items.BUCKET, 16));
        arm.restock();
        check(arm.tool().getCount() == 16 && arm.spares() == 2, "the buckets should be topped up to 16: " + arm.tool() + ", spare " + arm.spares());
        h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void consoleSwitchesBetweenTheLinesInReach(GameTestHelper h) {
        LineMotorBlockEntity motor = line(h);
        BlockPos other = h.absolutePos(new BlockPos(7, 3, 7)), main = h.absolutePos(new BlockPos(6, 1, 4));
        h.setBlock(new BlockPos(7, 3, 7), ModRegistry.LINE_MOTOR.get());
        LineConsoleBlock.place(h.getLevel(), main, net.minecraft.core.Direction.NORTH);
        LineConsoleBlockEntity console = (LineConsoleBlockEntity) h.getLevel().getBlockEntity(main);
        h.runAfterDelay(25, () -> {
            check(console.lines() >= 2, "two motors are in reach, the console sees " + console.lines());
            int first = console.index(), count = console.lines();
            console.nextLine(null);
            check(console.index() == (first + 1) % count && console.bound() != null, "the console should have gone on to the next line");
            BlockPos chosen = console.bound();
            for (int i = 1; i < count; i++) {
                console.nextLine(null);
            }
            check(console.index() == first && !console.bound().equals(chosen), "and round to the first one again");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void grinderTakesScrapsAllTheWayToSausages(GameTestHelper h) {
        BlockPos both = new BlockPos(1, 2, 2), one = new BlockPos(3, 2, 2);
        for (BlockPos at : new BlockPos[]{both, one}) {
            h.setBlock(at.below(), Blocks.CHEST);
            h.setBlock(at, ModRegistry.LINE_GRINDER.get());
            h.setBlock(at.above(), Blocks.CHEST);
        }
        java.util.function.Function<BlockPos, net.minecraft.world.Container> box = at -> (net.minecraft.world.Container) h.getLevel().getBlockEntity(h.absolutePos(at));
        LineGrinderBlockEntity a = (LineGrinderBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(both));
        LineGrinderBlockEntity b = (LineGrinderBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(one));
        if (!BUTCHERCRAFT) {
            box.apply(both.above()).setItem(0, new ItemStack(Items.BEEF, 4));
            check(!a.addHead(new ItemStack(Items.IRON_BARS)), "without Butchercraft nothing is a head");
            h.runAfterDelay(60, () -> {
                check(box.apply(both.above()).getItem(0).getCount() == 4 && a.state() == 4, "without Butchercraft the grinder takes nothing and says why: state " + a.state());
                h.succeed();
            });
            return;
        }
        java.util.function.Function<String, Item> item = id -> net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation("butchercraft", id));
        check(!a.addHead(new ItemStack(Items.IRON_BARS)), "iron bars are not a head");
        check(a.addHead(new ItemStack(item.apply("grinder_tip"))) && a.addHead(new ItemStack(item.apply("extruder_tip"))), "the grinder refused its heads");
        check(b.addHead(new ItemStack(item.apply("grinder_tip"))), "the second grinder refused its head");
        box.apply(both.above()).setItem(0, new ItemStack(item.apply("beef_scraps"), 8));   // 16 ground beef, 2 strings
        box.apply(both.above()).setItem(1, new ItemStack(item.apply("casing"), 3));
        box.apply(both.above()).setItem(2, new ItemStack(Items.BEEF, 4));                  // nothing for a grinder
        box.apply(one.above()).setItem(0, new ItemStack(item.apply("pork_scraps"), 4));    // 8 ground pork, and it stops there
        box.apply(one.above()).setItem(1, new ItemStack(item.apply("casing"), 3));         // no extruder: left alone
        h.runAfterDelay(700, () -> {
            java.util.Map<String, Integer> outA = new java.util.HashMap<>(), outB = new java.util.HashMap<>();
            for (int i = 0; i < 27; i++) {
                for (var pair : java.util.List.of(java.util.Map.entry(both, outA), java.util.Map.entry(one, outB))) {
                    ItemStack stack = box.apply(pair.getKey().below()).getItem(i);
                    if (!stack.isEmpty()) {
                        pair.getValue().merge(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem()).getPath(), stack.getCount(), Integer::sum);
                    }
                }
            }
            check(outA.getOrDefault("sausage_linked", 0) == 2 && outA.size() == 1, "8 scraps and casings should be 2 strings of sausage and nothing else: " + outA + " state " + a.state());
            check(box.apply(both.above()).getItem(1).getCount() + a.casings() == 1, "2 strings take 2 of the 3 casings: " + a.casings() + " inside");
            check(box.apply(both.above()).getItem(2).getCount() == 4, "the beef is not for a grinder");
            check(outB.getOrDefault("ground_pork", 0) == 8 && outB.size() == 1, "4 pork scraps should be 8 ground pork: " + outB + " state " + b.state());
            check(box.apply(one.above()).getItem(1).getCount() == 3, "a grinder with no extruder has no use for casings");
            check(h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(both)).inflate(4)).isEmpty(), "something fell on the floor");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 500)
    public static void henWalksToTheNestAndLaysThere(GameTestHelper h) {
        EggCollectorBlockEntity be = build(h, ModRegistry.EGG_COLLECTOR.get());
        net.minecraft.world.entity.animal.Chicken hen = h.spawn(EntityType.CHICKEN, ORIGIN.relative(FACING).relative(FACING.getClockWise(), 3));
        hen.eggTime = 200;
        boolean[] sat = {false};
        h.onEachTick(() -> sat[0] |= be.nest() == 2);
        h.succeedWhen(() -> {
            check(count(be.output(), Items.EGG) == 1, "eggs in the house: " + count(be.output(), Items.EGG) + ", nest " + be.nest() + ", hen at " + hen.position() + " egg time " + hen.eggTime);
            check(sat[0], "the egg got in without the hen sitting on the nest");
            check(hen.eggTime >= 5000, "she should not be due again for minutes: " + hen.eggTime);
            check(be.nest() == 0, "the nest should be free again");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 500)
    public static void henHouseIsFourCellsWithTwoNests(GameTestHelper h) {
        EggCollectorBlockEntity be = build(h, ModRegistry.EGG_COLLECTOR.get());
        ServerLevel level = h.getLevel();
        BlockPos home = h.absolutePos(ORIGIN);
        int[] cells = {0};
        EggCollectorBlock.others(home, level.getBlockState(home), (p, s) -> cells[0] += level.getBlockState(p) == s ? 1 : 0);
        check(cells[0] == 3, "three cells besides the one it was placed in: " + cells[0]);
        check(level.getBlockState(home.above()).isAir(), "it is one block high");
        for (int i = 0; i < 2; i++) {
            net.minecraft.world.entity.animal.Chicken hen = h.spawn(EntityType.CHICKEN, ORIGIN.relative(FACING, 3).relative(FACING.getClockWise(), i));
            hen.eggTime = 200;
        }
        boolean[] both = {false};
        h.onEachTick(() -> both[0] |= be.nest(0) == 2 && be.nest(1) == 2);
        h.succeedWhen(() -> {
            check(count(be.output(), Items.EGG) == 2, "eggs in the house: " + count(be.output(), Items.EGG) + ", nests " + be.nest(0) + " " + be.nest(1));
            check(both[0], "the two hens never sat side by side");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void henHouseFromAnOlderVersionBecomesTwoByTwoAndLow(GameTestHelper h) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        ServerLevel level = h.getLevel();
        BlockPos home = h.absolutePos(ORIGIN);
        BlockState state = ModRegistry.EGG_COLLECTOR.get().defaultBlockState().setValue(TwoPartBlock.FACING, FACING);
        level.setBlock(home, state, Block.UPDATE_ALL);
        // as the first version left it: one wide and two high
        BlockPos head = home.relative(FACING);
        level.setBlock(head, state.setValue(TwoPartBlock.PART, TwoPartBlock.Part.HEAD), Block.UPDATE_ALL);
        level.setBlock(home.above(), state.setValue(TallMachineBlock.LAYER, TallMachineBlock.Layer.UPPER), Block.UPDATE_ALL);
        level.setBlock(head.above(), state.setValue(TwoPartBlock.PART, TwoPartBlock.Part.HEAD).setValue(TallMachineBlock.LAYER, TallMachineBlock.Layer.UPPER), Block.UPDATE_ALL);
        h.runAfterDelay(100, () -> {
            int[] cells = {0};
            EggCollectorBlock.others(home, state, (p, s) -> cells[0] += level.getBlockState(p) == s ? 1 : 0);
            check(level.getBlockState(home) == state, "the old half fell apart: " + level.getBlockState(home));
            check(cells[0] == 3, "the right half should have been built: " + cells[0] + " of 3 cells");
            check(level.getBlockState(home.above()).isAir() && level.getBlockState(home.relative(FACING).above()).isAir(), "the upper half should be gone");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = STAND_TIME)
    public static void standMachineIsEightCellsAndTheAnimalStandsOnIt(GameTestHelper h) {
        ShearerBlockEntity be = build(h, ModRegistry.SHEARER.get());
        ServerLevel level = h.getLevel();
        BlockPos home = h.absolutePos(ORIGIN);
        int[] cells = {0};
        WideMachineBlock.others(home, level.getBlockState(home), (p, s) -> cells[0] += level.getBlockState(p) == s ? 1 : 0);
        check(cells[0] == 7, "seven cells besides the one it was placed in: " + cells[0]);
        be.input().insertItem(0, new ItemStack(Items.SHEARS), false);
        Sheep sheep = h.spawn(EntityType.SHEEP, new BlockPos(1, 1, 1));
        boolean[] stood = {false};
        h.onEachTick(() -> {
            if (be.stage() == 2 && sheep.position().distanceTo(be.stand()) < 0.05) {
                check(!sheep.isSheared() || stood[0], "shorn before it had stood its time");
                stood[0] = true;
            } else if (!stood[0]) {
                check(!sheep.isSheared(), "the sheep was shorn where it stood, not on the stand");
            }
        });
        h.succeedWhen(() -> check(sheep.isSheared() && stood[0] && be.stage() == 0, "shorn " + sheep.isSheared() + ", stood " + stood[0] + ", stage " + be.stage()));
    }

    @GameTest(template = "empty", timeoutTicks = 700)
    public static void aCowIsNotMilkedAgainBeforeItsTime(GameTestHelper h) {
        MilkerBlockEntity be = build(h, ModRegistry.MILKER.get());
        net.minecraft.world.entity.animal.Cow cow = h.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        be.input().insertItem(0, new ItemStack(Items.BUCKET, 4), false);
        h.runAfterDelay(600, () -> {
            check(count(be.output(), Items.MILK_BUCKET) == 1, "one cow, one bucket in five minutes; got " + count(be.output(), Items.MILK_BUCKET));
            check(cow.getPersistentData().contains(MilkerBlockEntity.MILKED), "the cow does not remember being milked");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 500)
    public static void anAnimalFencedOffIsLeftAlone(GameTestHelper h) {
        ShearerBlockEntity be = build(h, ModRegistry.SHEARER.get());
        be.input().insertItem(0, new ItemStack(Items.SHEARS), false);
        for (int x = 0; x <= 2; x++) {
            for (int z = 0; z <= 2; z++) {
                if (x != 1 || z != 1) {
                    h.setBlock(new BlockPos(x, 1, z), Blocks.OAK_FENCE);
                }
            }
        }
        Sheep sheep = h.spawn(EntityType.SHEEP, new BlockPos(1, 1, 1));
        h.runAfterDelay(400, () -> {
            check(!sheep.isSheared(), "a sheep behind a fence was shorn");
            check(be.outputCount() == 0, "wool from nowhere: " + be.outputCount());
            check(be.ready() == 1, "it should still be counted as having wool, got " + be.ready());
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void animalsWalkToTheTroughToEat(GameTestHelper h) {
        FeedTroughBlockEntity be = buildTrough(h);
        net.minecraft.world.entity.animal.Cow a = h.spawn(EntityType.COW, new BlockPos(1, 1, 1));
        net.minecraft.world.entity.animal.Cow b = h.spawn(EntityType.COW, new BlockPos(7, 1, 7));
        be.items().insertItem(0, new ItemStack(Items.WHEAT, 8), false);
        BlockPos trough = h.absolutePos(ORIGIN);
        h.onEachTick(() -> {
            for (net.minecraft.world.entity.animal.Cow cow : java.util.List.of(a, b)) {
                if (cow.isInLove() && cow.getInLoveTime() > 590) { // just fed
                    double d = Math.sqrt(cow.distanceToSqr(trough.getX() + 0.5, cow.getY(), trough.getZ() + 0.5));
                    check(d < 1.7, "a cow was fed " + d + " blocks from the trough");
                }
            }
        });
        h.succeedWhen(() -> check(count(be.items(), Items.WHEAT) == 6 , "wheat left: " + count(be.items(), Items.WHEAT)));
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void animalsThatCannotGetToTheTroughAreNotFed(GameTestHelper h) {
        FeedTroughBlockEntity be = buildTrough(h);
        for (int x = 1; x <= 7; x++) {
            h.setBlock(new BlockPos(x, 1, 2), Blocks.OAK_FENCE); // the cows on one side, the trough on the other
        }
        net.minecraft.world.entity.animal.Cow a = h.spawn(EntityType.COW, new BlockPos(2, 1, 1));
        net.minecraft.world.entity.animal.Cow b = h.spawn(EntityType.COW, new BlockPos(6, 1, 1));
        be.items().insertItem(0, new ItemStack(Items.WHEAT, 8), false);
        h.runAfterDelay(350, () -> {
            check(count(be.items(), Items.WHEAT) == 8, "wheat was used: " + count(be.items(), Items.WHEAT) + " left");
            check(!a.isInLove() && !b.isInLove(), "a cow behind the fence was fed");
            FeedTroughBlockEntity.Stat cows = statOf(be, EntityType.COW);
            check(cows != null && cows.is(FeedTroughBlockEntity.Stat.NO_WAY), "it should say that they cannot get here");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void grabberIgnoresSurplusBeyondFence(GameTestHelper h) {
        var motor = line(h);
        for (int x = 0; x < 9; x++) {
            h.setBlock(new BlockPos(x, 1, 0), Blocks.OAK_FENCE);
            h.setBlock(new BlockPos(x, 1, 2), Blocks.OAK_FENCE);
        }
        for (int x : new int[]{0, 8}) h.setBlock(new BlockPos(x, 1, 1), Blocks.OAK_FENCE);
        var home = h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 1));
        var other = h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 3));
        h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 4));
        h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 5));
        check(motor.addHook(h.absolutePos(new BlockPos(2, 5, 1))) == null, "add hook");
        check(home.isAlive() && other.isAlive(), "caught cow on opposite side of fence");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void sorterRejectsCachedPortAfterRotation(GameTestHelper h) {
        var pos = new BlockPos(4, 1, 4);
        h.setBlock(pos, ModRegistry.LINE_SORTER.get().defaultBlockState().setValue(LineSorterBlock.FACING, Direction.EAST));
        var sorter = (LineSorterBlockEntity)h.getBlockEntity(pos);
        var cap = sorter.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER, Direction.WEST);
        var handler = cap.orElseThrow(IllegalStateException::new);
        h.getLevel().setBlock(h.absolutePos(pos), h.getBlockState(pos).setValue(LineSorterBlock.FACING, Direction.SOUTH), 3);
        var left = handler.insertItem(0, new ItemStack(Items.BEEF, 5), false);
        check(!cap.isPresent() && left.getCount() == 5 && sorter.item().isEmpty(), "rotated sorter ate items through cached input");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void fridgeDistinguishesNonFoodFromFull(GameTestHelper h) {
        var pos = new BlockPos(4, 1, 4);
        h.setBlock(pos, ModRegistry.LINE_FRIDGE.get());
        var fridge = (LineFridgeBlockEntity)h.getBlockEntity(pos);
        var result = Conveyor.push(h.getLevel(), h.absolutePos(pos.west()), Direction.EAST, new ItemStack(Items.BONE), true);
        check(fridge.used() == 0 && result.left().getCount() == 1 && result.why() == Conveyor.NOT_FOOD, "empty fridge reported full");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void sorterKeepsUnlistedGoodsOutOfTrash(GameTestHelper h) {
        var pos = new BlockPos(4, 1, 4);
        h.setBlock(pos, ModRegistry.LINE_SORTER.get().defaultBlockState().setValue(LineSorterBlock.FACING, Direction.EAST));
        var sorter = (LineSorterBlockEntity)h.getBlockEntity(pos);
        h.setBlock(pos.east(), ModRegistry.TRASH_CAN.get());
        h.setBlock(pos.below(), Blocks.REDSTONE_BLOCK); // a floor line only runs with a signal
        sorter.toggle(LineSorterBlockEntity.LEFT, Items.BEEF);
        check(sorter.take(new ItemStack(Items.DIAMOND, 7), Direction.WEST), "failed to load");
        h.runAfterDelay(20, () -> {
            check(sorter.item().getCount() == 7, "unmatched diamonds sent to trash: holds " + sorter.item() + ", stopped " + sorter.stopped() + ", in front " + h.getBlockState(pos.east()).getBlock() + ", under " + h.getBlockState(pos.below()).getBlock() + ", t " + h.getTick());
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 350)
    public static void consoleFindsBlockedBeltOneLevelDown(GameTestHelper h) {
        var motor = line(h);
        motor.addHook(h.absolutePos(new BlockPos(1, 5, 1)));
        var inlet = hopper(h, new BlockPos(4, 2, 1), Direction.SOUTH);
        belt(h, new BlockPos(4, 2, 2), Direction.SOUTH);
        var low = new BlockPos(4, 1, 3);
        belt(h, low, Direction.SOUTH);
        inlet.items().setStackInSlot(0, new ItemStack(Items.BEEF, 3));
        h.runAfterDelay(280, () -> {
           var bottom = (LineBeltBlockEntity)h.getBlockEntity(low);
           boolean alarm = says(motor.report(), "report.autofeeder.downstream", 2);
           check(bottom.worry() == 2 && alarm, "console missed blocked lower belt");
           h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void bottlerCanExtractStaleEmpties(GameTestHelper h) {
        var b = bottler(h, new BlockPos(2, 1, 2), Direction.EAST);
        h.setBlock(new BlockPos(2, 0, 2), Blocks.REDSTONE_BLOCK); // a floor line only runs with a signal
        b.empties().setStackInSlot(0, new ItemStack(Items.GLASS_BOTTLE, 3));
        b.setMode(LineBottlerBlockEntity.Mode.BUCKET);
        b.tank().fill(water(1000), DO);
        var port = b.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER, Direction.NORTH).orElseThrow(IllegalStateException::new);
        var left = port.insertItem(0, new ItemStack(Items.BUCKET), false);
        h.runAfterDelay(30, () -> {
            check(left.isEmpty() || !port.extractItem(0, 3, true).isEmpty(), "stale empties slot locks new mode: left " + left + ", empties " + b.empties().getStackInSlot(0) + ", under " + h.getBlockState(new BlockPos(2, 0, 2)).getBlock());
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void bottlerRestoresFluidFromBlockDrop(GameTestHelper h) {
        floor(h);
        var at = new BlockPos(2, 1, 2);
        var b = bottler(h, at, Direction.EAST);
        check(b.tank().fill(water(4000), DO) == 4000, "fill failed");
        h.getLevel().destroyBlock(h.absolutePos(at), true);
        h.runAfterDelay(3, () -> {
            var drops = h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(at)).inflate(2));
            check(drops.size() == 1, "bottler should drop once");
            var saved = drops.get(0).getItem().getTagElement("BlockEntityTag");
            check(saved != null && saved.getCompound("Tank").getInt("Amount") == 4000, "lost 4000mB on break");
            var replaced = bottler(h, at, Direction.EAST);
            check(net.minecraft.world.item.BlockItem.updateCustomBlockEntityTag(h.getLevel(), h.makeMockPlayer(),
                    h.absolutePos(at), drops.get(0).getItem()), "placement did not apply the saved tank");
            check(replaced.tank().getFluidAmount() == 4000 && replaced.tank().getFluid().isFluidEqual(water(1)), "restored wrong fluid");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 150)
    public static void beltTestPieceClimbsAndKeepsItsData(GameTestHelper h) {
        liveFloor(h);
        var entrance = new BlockPos(1, 1, 1);
        var ramp = entrance.east();
        belt(h, entrance, Direction.EAST);
        belt(h, ramp, Direction.EAST);
        belt(h, ramp.east().above(), Direction.EAST);
        var box = chest(h, ramp.east(2).above());
        var player = h.makeMockPlayer();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        click(h, player, h.absolutePos(ramp));
        check(((LineBeltBlockEntity) h.getBlockEntity(ramp)).rising(), "stick did not raise belt");
        var beef = new ItemStack(Items.BEEF, 3);
        beef.getOrCreateTag().putString("Batch", "sample");
        player.setItemInHand(InteractionHand.MAIN_HAND, beef);
        click(h, player, h.absolutePos(entrance));
        click(h, player, h.absolutePos(entrance));
        check(beef.getCount() == (player.isCreative() ? 3 : 2), "manual input did not take exactly one");
        h.setBlock(ramp.above(), Blocks.STONE);
        h.runAfterDelay(45, () -> {
            var belt = (LineBeltBlockEntity) h.getBlockEntity(ramp);
            check(!belt.item().isEmpty() && box.isEmpty(), "blocked incline lost cargo or crossed an obstruction");
            h.setBlock(ramp.above(), Blocks.AIR);
        });
        h.runAfterDelay(95, () -> {
            check(box.countItem(Items.BEEF) == 1 && ItemStack.isSameItemSameTags(box.getItem(0), beef), "incline lost the sample");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void sorterPrefersAnExactExceptionOverFood(GameTestHelper h) {
        var pos = new BlockPos(2, 1, 2);
        h.setBlock(pos, ModRegistry.LINE_SORTER.get());
        var sorter = (LineSorterBlockEntity) h.getBlockEntity(pos);
        sorter.cycle(0);
        sorter.toggle(1, Items.BEEF);
        sorter.load(sorter.saveWithoutMetadata());
        check(sorter.wayOf(new ItemStack(Items.BEEF)) == 1, "exception ignored");
        check(sorter.wayOf(new ItemStack(Items.CARROT)) == 0, "food filter lost on reload");
        check(sorter.wayOf(new ItemStack(Items.BONE)) == 2, "unmatched item misrouted");
        sorter.cycle(0);
        check(sorter.wayOf(new ItemStack(Items.PORKCHOP)) == 0 && sorter.wayOf(new ItemStack(Items.BREAD)) == 2, "meat tag ignored");
        sorter.cycle(0);
        check(sorter.wayOf(new ItemStack(Items.LEATHER)) == 0, "leather tag ignored");
        sorter.cycle(0);
        check(sorter.wayOf(new ItemStack(Items.BONE)) == 0, "bone tag ignored");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void conveyorWasteRequiresAnExactSample(GameTestHelper h) {
        var pos = new BlockPos(4, 1, 4);
        h.setBlock(pos, ModRegistry.TRASH_CAN.get());
        var can = (TrashCanBlockEntity) h.getBlockEntity(pos);
        var bone = new ItemStack(Items.BONE);
        check(can.toggleWaste(bone) == 1, "could not register waste");
        can.load(can.saveWithoutMetadata());
        var special = bone.copy();
        special.getOrCreateTag().putString("Owner", "farm");
        var from = h.absolutePos(pos.west());
        check(Conveyor.push(h.getLevel(), from, Direction.EAST, special, true).why() == Conveyor.PROTECTED, "different NBT destroyed");
        check(Conveyor.push(h.getLevel(), from, Direction.EAST, bone, true).left().isEmpty(), "sample not recognized");
        check(can.toggleWaste(bone) == -1 && !can.permits(bone), "could not revoke sample");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void bottlerReturnsOldEmptiesToPlayer(GameTestHelper h) {
        var pos = new BlockPos(2, 1, 2);
        var machine = bottler(h, pos, Direction.EAST);
        var player = h.makeMockPlayer();
        machine.empties().insertItem(0, new ItemStack(Items.GLASS_BOTTLE, 5), false);
        click(h, player, h.absolutePos(pos));
        check(player.getInventory().countItem(Items.GLASS_BOTTLE) == 5, "wrong empties were not returned");
        check(machine.empties().getStackInSlot(0).isEmpty() && machine.acceptsEmpty(new ItemStack(Items.BUCKET)), "wrong mode");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 450)
    public static void milkerCowWalksAroundTank(GameTestHelper h) {
        MilkerBlockEntity be = build(h, ModRegistry.MILKER.get());
        // Directly behind the tank, opposite the deck. The cow must go around, not up.
        var cow = h.spawn(EntityType.COW, new BlockPos(5, 1, 6));
        be.input().insertItem(0, new ItemStack(Items.BUCKET), false);
        h.succeedWhen(() -> check(count(be.output(), Items.MILK_BUCKET) == 1,
                "cow stuck at " + cow.position() + " on the way to " + be.stand()));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "floor38")
    public static void dryRunUsesSamplesWithoutMovingGoods(GameTestHelper h) {
        BlockPos p = new BlockPos(2, 1, 3);
        h.setBlock(p.below(), Blocks.REDSTONE_BLOCK);
        belt(h, p, Direction.EAST);
        var start = (LineBeltBlockEntity) h.getBlockEntity(p);
        h.setBlock(p.east(), ModRegistry.LINE_SORTER.get().defaultBlockState().setValue(LineSorterBlock.FACING, Direction.EAST));
        var sort = (LineSorterBlockEntity) h.getBlockEntity(p.east());
        sort.toggle(LineSorterBlockEntity.RIGHT, Items.BEEF);
        h.setBlock(p.east().south(), ModRegistry.LINE_FRIDGE.get());
        h.setBlock(p.east(2), ModRegistry.TRASH_CAN.get());
        ItemStack sample = new ItemStack(Items.BEEF, 4);
        var ok = LineSurvey.inspect(start, sample);
        check(ok.route.size() == 3 && ok.faults.isEmpty() && ok.route.contains(h.absolutePos(p.east().south())), "sample went wrong way");
        var denied = LineSurvey.inspect(start, new ItemStack(Items.DIAMOND));
        check(denied.faults.containsKey(h.absolutePos(p.east(2))), "bin protection missing");
        check(sample.getCount() == 4 && start.item().isEmpty() && sort.item().isEmpty()
                && ((LineFridgeBlockEntity) h.getBlockEntity(p.east().south())).items().getStackInSlot(0).isEmpty(), "dry run committed");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "floor38")
    public static void stockLimitStopsOnlyNewGrabsAndSurvivesLoad(GameTestHelper h) {
        var motor = line(h);
        hopper(h, new BlockPos(4, 1, 1), Direction.SOUTH);
        var p = new BlockPos(4, 1, 2);
        h.setBlock(p, ModRegistry.LINE_FRIDGE.get());
        var fridge = (LineFridgeBlockEntity) h.getBlockEntity(p);
        fridge.setStockLimit(1);
        fridge.items().insertItem(0, new ItemStack(Items.APPLE), false);
        fridge.load(fridge.saveWithoutMetadata());
        var cows = new java.util.ArrayList<net.minecraft.world.entity.animal.Cow>();
        for (int x = 1; x <= 3; x++) cows.add(h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(x, 1, 1)));
        var grab = h.absolutePos(new BlockPos(2, 5, 1));
        check(motor.addHook(grab) == null && motor.stockReached(), "stock hold missing");
        check(cows.stream().allMatch(c -> c.isAlive()) && !motor.halted(), "stock hold killed or cut power");
        fridge.items().extractItem(0, 1, false);
        check(!motor.stockReached(), "stock hold stuck");
        check(motor.takeHook() && motor.addHook(grab) == null, "rehang");
        check(cows.stream().filter(c -> c.isAlive()).count() == 2, "new work did not resume");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "floor38")
    public static void dailyProductionPersistsAndResetsAtDawn(GameTestHelper h) {
        var log = new ProductionLog();
        log.today(23999);
        log.processed();
        log.produced(new ItemStack(Items.BEEF, 5));
        log.produced(new ItemStack(Items.BONE, 3));
        if (BUTCHERCRAFT) log.produced(new ItemStack(butcheryItem("blood_fluid_bottle"), 3));
        var loaded = new ProductionLog();
        loaded.load(log.save());
        loaded.today(23999);
        var saved = loaded.save();
        check(saved.getInt("Animals") == 1 && saved.getInt("Meat") == 5
                && saved.getInt("Blood") == (BUTCHERCRAFT ? 750 : 0), "wrong daily output " + saved);
        loaded.today(24000);
        check(loaded.save().getInt("Animals") + loaded.save().getInt("Meat") + loaded.save().getInt("Blood") == 0, "yesterday leaked");
        h.succeed();
    }

    private static Item butcheryItem(String path) {
        return net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("butchercraft", path));
    }

    @GameTest(template = "empty", timeoutTicks = 700, batch = "floor38")
    public static void boardSortsScrapsToMillAndColdStore(GameTestHelper h) {
        if (!BUTCHERCRAFT) { h.succeed(); return; }
        liveFloor(h);
        BlockPos board = new BlockPos(2, 1, 2), sorter = board.east(2), mill = sorter.south(2);
        h.setBlock(board, ModRegistry.LINE_BENCH.get().defaultBlockState().setValue(LineBenchBlock.FACING, Direction.EAST));
        var bench = (LineBenchBlockEntity) h.getBlockEntity(board);
        bench.addTool(new ItemStack(butcheryItem("gut_knife")));
        belt(h, board.west(), Direction.EAST);
        belt(h, board.east(), Direction.EAST);
        h.setBlock(sorter, ModRegistry.LINE_SORTER.get().defaultBlockState().setValue(LineSorterBlock.FACING, Direction.EAST));
        ((LineSorterBlockEntity) h.getBlockEntity(sorter)).toggle(LineSorterBlockEntity.RIGHT, butcheryItem("beef_scraps"));
        var other = chest(h, sorter.east());
        belt(h, sorter.south(), Direction.SOUTH);
        h.setBlock(mill, ModRegistry.LINE_GRINDER.get().defaultBlockState().setValue(LineGrinderBlock.FACING, Direction.SOUTH));
        var grinder = (LineGrinderBlockEntity) h.getBlockEntity(mill);
        grinder.addHead(new ItemStack(butcheryItem("grinder_tip")));
        belt(h, mill.south(), Direction.SOUTH);
        h.setBlock(mill.south(2), ModRegistry.LINE_FRIDGE.get());
        var cold = (LineFridgeBlockEntity) h.getBlockEntity(mill.south(2));
        var first = (LineBeltBlockEntity) h.getBlockEntity(board.west());
        var heads = new ItemStack(butcheryItem("cow_head_item"), 2);
        var survey = LineSurvey.inspect(first, heads);
        check(survey.faults.isEmpty() && survey.uncertain && bench.working().isEmpty(), "recipe preview changed machine " + survey.faults);
        check(first.take(heads, Direction.UP), "test input");
        h.runAfterDelay(620, () -> {
            int ground = count(cold.items(), butcheryItem("ground_beef"));
            check(first.item().isEmpty() && bench.tool(0).getDamageValue() == 2, "partial batch lost");
            check(ground >= 16 && ground <= 32 && ground == 2 * grinder.saveWithoutMetadata().getInt("Done"), "wrong ground beef: " + ground + " " + grinder.describe());
            check(inside(other).getOrDefault("butchercraft:horn", 0) == 4 && nothingOnTheFloor(h), "lost byproducts: " + inside(other));
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 250, batch = "floor38")
    public static void grinderRetainsOutputAcrossBrokenLine(GameTestHelper h) {
        if (!BUTCHERCRAFT) { h.succeed(); return; }
        liveFloor(h);
        BlockPos p = new BlockPos(4, 1, 4);
        h.setBlock(p, ModRegistry.LINE_GRINDER.get().defaultBlockState().setValue(LineGrinderBlock.FACING, Direction.EAST));
        var machine = (LineGrinderBlockEntity) h.getBlockEntity(p);
        machine.addHead(new ItemStack(butcheryItem("grinder_tip")));
        var src = h.absolutePos(p.west());
        var sample = new ItemStack(butcheryItem("beef_scraps"), 34);
        check(Conveyor.send(h.getLevel(), src, Direction.EAST, sample, true, true).left().getCount() == 2, "capacity");
        check(Conveyor.push(h.getLevel(), src, Direction.EAST, sample.copyWithCount(1), true).left().isEmpty(), "intake");
        h.runAfterDelay(90, () -> {
            check(machine.worry() > 0 && nothingOnTheFloor(h), "ground meat dropped at a broken outlet");
            machine.load(machine.saveWithoutMetadata());
            belt(h, p.east(), Direction.EAST);
            chest(h, p.east(2));
        });
        h.runAfterDelay(180, () -> {
            check(inside((net.minecraft.world.Container) h.getBlockEntity(p.east(2))).getOrDefault("butchercraft:ground_beef", 0) == 2
                    && machine.worry() == 0, "wrong output after reconnection");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "floor38")
    public static void inspectionFindsACycleWithoutCreatingItems(GameTestHelper h) {
        var p = new BlockPos(2, 1, 2);
        h.setBlock(p.below(), Blocks.REDSTONE_BLOCK);
        belt(h, p, Direction.EAST);
        belt(h, p.east(), Direction.SOUTH);
        belt(h, p.east().south(), Direction.WEST);
        belt(h, p.south(), Direction.NORTH);
        var route = LineSurvey.inspect(h.getBlockEntity(p), new ItemStack(Items.APPLE));
        check(route.faults.size() == 1 && route.route.size() == 4, "loop not diagnosed: " + route.faults);
        check(everything(h).isEmpty(), "diagnostics created an item");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "floor38")
    public static void inactiveSorterBranchDoesNotControlStock(GameTestHelper h) {
        var motor = line(h);
        var p = new BlockPos(4, 1, 1);
        h.setBlock(p, ModRegistry.LINE_SORTER.get().defaultBlockState().setValue(LineSorterBlock.FACING, Direction.EAST));
        var sorter = (LineSorterBlockEntity) h.getBlockEntity(p);
        h.setBlock(p.south(), ModRegistry.LINE_FRIDGE.get());
        var fridge = (LineFridgeBlockEntity) h.getBlockEntity(p.south());
        fridge.setStockLimit(1);
        fridge.items().insertItem(0, new ItemStack(Items.APPLE), false);
        motor.stations();
        check(!motor.stockReached(), "unused outlet stopped the whole line");
        sorter.cycle(LineSorterBlockEntity.RIGHT);
        check(motor.stockReached(), "connected food outlet ignored");
        fridge.setStockLimit(0);
        check(!motor.stockReached(), "off switch ignored");
        h.succeed();
    }

    /** What the game does with a right click: the block first, and the thing in the hand when the block lets it by. */
    private static void rightClick(GameTestHelper h, Player player, BlockPos abs, Direction face) {
        var level = h.getLevel();
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(abs).relative(face, 0.5), face, abs, false);
        ItemStack held = player.getMainHandItem();
        boolean skipBlock = player.isShiftKeyDown() && !held.isEmpty();
        if (!skipBlock && level.getBlockState(abs).use(level, player, InteractionHand.MAIN_HAND, hit).consumesAction()) {
            return;
        }
        if (!held.isEmpty()) {
            held.useOn(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        }
    }

    private static void stand(Player player, BlockPos abs, double dx, double dz, Direction look) {
        player.setPos(abs.getX() + 0.5 + dx, abs.getY() - 3, abs.getZ() + 0.5 + dz);
        player.setYRot(look.toYRot());
        player.setShiftKeyDown(false);
    }

    @GameTest(template = "empty", batch = "floor38")
    public static void railsGoUpOneAfterAnotherWithoutSneaking(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos first = h.absolutePos(new BlockPos(1, 4, 2));
        level.setBlockAndUpdate(first, ModRegistry.LINE_RAIL.get().defaultBlockState());
        Player player = h.makeMockPlayer();
        stand(player, first, 0, 2, Direction.NORTH);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModRegistry.LINE_RAIL_ITEM.get(), 8));
        rightClick(h, player, first, Direction.EAST);
        check(level.getBlockState(first.east()).is(ModRegistry.LINE_RAIL.get()), "a rail in the hand was not put up against a rail");
        rightClick(h, player, first.east(), Direction.EAST);
        check(level.getBlockState(first.east(2)).is(ModRegistry.LINE_RAIL.get()), "the second rail was not put up");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModRegistry.LINE_MOTOR_ITEM.get()));
        rightClick(h, player, first.east(2), Direction.EAST);
        check(level.getBlockState(first.east(3)).is(ModRegistry.LINE_MOTOR.get()), "a motor in the hand was not put up against a rail");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModRegistry.LINE_RAIL_ITEM.get(), 8));
        rightClick(h, player, first.east(3), Direction.EAST);
        check(level.getBlockState(first.east(4)).is(ModRegistry.LINE_RAIL.get()), "a rail in the hand was not put up against a motor");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModRegistry.LINE_ARM_ITEM.get()));
        rightClick(h, player, first.east(4), Direction.EAST);
        check(level.getBlockState(first.east(5)).is(ModRegistry.LINE_ARM.get()), "an arm in the hand was not put up against a rail");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModRegistry.LINE_RAIL_ITEM.get(), 8));
        rightClick(h, player, first.east(5), Direction.EAST);
        check(level.getBlockState(first.east(6)).is(ModRegistry.LINE_RAIL.get()), "a rail in the hand became the arm's tool instead of going up");
        check(((LineStationBlockEntity) level.getBlockEntity(first.east(5))).tool().isEmpty(), "the arm took the rail for a tool");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "floor38")
    public static void stationsFaceTheSideTheyArePutUpFrom(GameTestHelper h) {
        var level = h.getLevel();
        var facing = LineUnitBlock.FACING;
        check(ModRegistry.LINE_ARM.get().defaultBlockState().getValue(facing) == Direction.EAST, "an arm from an old save would not be on the east side");
        check(ModRegistry.LINE_GRABBER.get().defaultBlockState().getValue(facing) == Direction.NORTH, "a grabber from an old save would not face north");
        BlockPos west = h.absolutePos(new BlockPos(1, 4, 2)), at = west.east();
        level.setBlockAndUpdate(west, ModRegistry.LINE_RAIL.get().defaultBlockState());
        level.setBlockAndUpdate(at.east(), ModRegistry.LINE_RAIL.get().defaultBlockState());
        Player player = h.makeMockPlayer();
        Block[] units = {ModRegistry.LINE_ARM.get(), ModRegistry.LINE_GRABBER.get(), ModRegistry.LINE_BLADE.get(), ModRegistry.LINE_MOTOR.get()};
        for (Block unit : units) { // rails east and west of it: the front goes to the side the player is on
            for (Direction side : new Direction[]{Direction.SOUTH, Direction.NORTH}) {
                stand(player, at, 0, side.getStepZ() * 2, side.getOpposite());
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(unit));
                rightClick(h, player, west, Direction.EAST);
                check(level.getBlockState(at).is(unit), unit + " was not put up");
                check(level.getBlockState(at).getValue(facing) == side, unit + " put up from the " + side + " faces " + level.getBlockState(at).getValue(facing));
                level.removeBlock(at, false);
            }
            stand(player, at, -3, 0, Direction.EAST); // from under the rails, looking along them: still not in their way
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(unit));
            rightClick(h, player, west, Direction.EAST);
            check(level.getBlockState(at).getValue(facing) == Direction.SOUTH, unit + " put up from under the rails faces " + level.getBlockState(at).getValue(facing));
            level.removeBlock(at, false);
        }
        // put up before its rails: it steps aside when one is run into its front, and only then
        BlockPos lone = h.absolutePos(new BlockPos(2, 4, 5));
        stand(player, lone, 3, 0, Direction.WEST);
        level.setBlockAndUpdate(lone.below(), net.minecraft.world.level.block.Blocks.GLASS.defaultBlockState());
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModRegistry.LINE_ARM.get()));
        rightClick(h, player, lone.below(), Direction.UP);
        check(level.getBlockState(lone).getValue(facing) == Direction.EAST, "an arm with no rails does not face the player: " + level.getBlockState(lone).getValue(facing));
        level.setBlockAndUpdate(lone.east(), ModRegistry.LINE_RAIL.get().defaultBlockState());
        check(level.getBlockState(lone).getValue(facing) == Direction.SOUTH, "the arm stayed in the way of the rail run into it: " + level.getBlockState(lone).getValue(facing));
        level.setBlockAndUpdate(lone.west(), ModRegistry.LINE_RAIL.get().defaultBlockState());
        check(level.getBlockState(lone).getValue(facing) == Direction.SOUTH, "a rail on another side turned the arm");
        // turned by hand: a sneaking empty hand, and the wrench
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setShiftKeyDown(true);
        rightClick(h, player, lone, Direction.SOUTH);
        check(level.getBlockState(lone).getValue(facing) == Direction.WEST, "a sneaking empty hand did not turn the arm");
        LineUnitBlock.turn(level, lone, player);
        check(level.getBlockState(lone).getValue(facing) == Direction.NORTH, "turn() did not turn the arm");
        check(level.getBlockState(lone).getValue(net.minecraft.world.level.block.PipeBlock.EAST) && level.getBlockState(lone).getValue(net.minecraft.world.level.block.PipeBlock.WEST), "turning the arm lost its rails");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "floor38")
    public static void tanksTurnTogetherAndStackWithoutSneaking(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos floor = h.absolutePos(new BlockPos(2, 1, 2)), low = floor.above();
        level.setBlockAndUpdate(floor, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        check(ModRegistry.LINE_TANK.get().defaultBlockState().getValue(LineTankBlock.AXIS) == Direction.Axis.Z, "a tank from an old save would be turned");
        Player player = h.makeMockPlayer();
        stand(player, low, -3, 0, Direction.EAST);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModRegistry.LINE_TANK.get(), 4));
        rightClick(h, player, floor, Direction.UP);
        check(level.getBlockState(low).is(ModRegistry.LINE_TANK.get()), "the tank was not put down");
        check(level.getBlockState(low).getValue(LineTankBlock.AXIS) == Direction.Axis.X, "the tank's tap does not point at the player");
        stand(player, low, 0, 3, Direction.NORTH);
        rightClick(h, player, low, Direction.UP);
        check(level.getBlockState(low.above()).is(ModRegistry.LINE_TANK.get()), "a tank in the hand was not stood on a tank");
        check(level.getBlockState(low.above()).getValue(LineTankBlock.AXIS) == Direction.Axis.X, "the upper tank does not point the way of the one under it");
        LineTankBlock.turn(level, low.above(), player);
        check(level.getBlockState(low).getValue(LineTankBlock.AXIS) == Direction.Axis.Z && level.getBlockState(low.above()).getValue(LineTankBlock.AXIS) == Direction.Axis.Z, "the column did not turn together");
        check(!level.getBlockState(low).getValue(LineTankBlock.TOP) && level.getBlockState(low.above()).getValue(LineTankBlock.TOP), "turning the column broke how its tanks join");
        h.succeed();
    }

    /** Breaking any one cell of a machine of several, as a player in survival does it: the machine drops once. */
    @GameTest(template = "empty", batch = "floor38")
    public static void breakingAnyCellOfAMachineDropsItOnce(GameTestHelper h) {
        var level = h.getLevel();
        Block[] blocks = {ModRegistry.MILKER.get(), ModRegistry.SHEARER.get(), ModRegistry.EGG_COLLECTOR.get(), ModRegistry.INCUBATOR.get(), ModRegistry.FISHER.get(), ModRegistry.TROUGH_LONG.get(),
                ModRegistry.LINE_CONSOLE.get(), ModRegistry.AUTO_DOOR.get(), ModRegistry.SLIDING_DOOR.get(), ModRegistry.SLIDING_DOOR_TALL.get(), ModRegistry.ROLLER_SHUTTER.get()};
        var fake = net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(level);
        fake.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        fake.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
        BlockPos floor = h.absolutePos(new BlockPos(3, 1, 3));
        var room = new net.minecraft.world.phys.AABB(floor).inflate(8);
        for (BlockPos p : BlockPos.betweenClosed(floor.offset(-3, -1, -3), floor.offset(3, -1, 3))) {
            level.setBlock(p, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
        }
        for (Block block : blocks) {
            for (int cell = 0, cells = 1; cell < cells; cell++) {
                Player mock = h.makeMockPlayer();
                mock.setPos(floor.getX() + 0.5, floor.getY(), floor.getZ() + 3.5);
                mock.setYRot(180);
                ItemStack item = new ItemStack(block);
                mock.setItemInHand(InteractionHand.MAIN_HAND, item);
                item.useOn(new net.minecraft.world.item.context.UseOnContext(mock, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(floor.below()).add(0, 0.5, 0), Direction.UP, floor.below(), false)));
                java.util.List<BlockPos> made = new java.util.ArrayList<>();
                for (BlockPos p : BlockPos.betweenClosed(floor.offset(-3, 0, -3), floor.offset(3, 3, 3))) {
                    if (level.getBlockState(p).is(block)) made.add(p.immutable());
                }
                cells = made.size();
                check(cells > 1, block + " was not put down as a machine of several cells: " + cells);
                String broken = level.getBlockState(made.get(cell)).toString();
                fake.gameMode.destroyBlock(made.get(cell));
                for (BlockPos p : made) check(!level.getBlockState(p).is(block), "a cell of " + block + " was left standing after breaking " + broken);
                int dropped = 0;
                for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, room)) {
                    if (e.getItem().is(block.asItem())) dropped += e.getItem().getCount();
                    e.discard();
                }
                check(dropped == 1, "breaking " + broken + " dropped " + dropped + " of the machine");
            }
        }
        h.succeed();
    }

    /** An incubator whose left front cell is {@code at} and whose front looks the way given; its other cells lie behind and to the left of that. */
    private static IncubatorBlockEntity incubator(GameTestHelper h, BlockPos at, Direction front) {
        floor(h);
        BlockState state = ModRegistry.INCUBATOR.get().defaultBlockState().setValue(TwoPartBlock.FACING, front.getOpposite());
        h.getLevel().setBlock(h.absolutePos(at), state, Block.UPDATE_ALL);
        state.getBlock().setPlacedBy(h.getLevel(), h.absolutePos(at), state, null, ItemStack.EMPTY);
        return (IncubatorBlockEntity) h.getBlockEntity(at);
    }

    // Tests of one batch stand so close that their floors overlap: each of these has a batch of its own.
    private static java.util.List<net.minecraft.world.entity.animal.Chicken> chickens(GameTestHelper h) {
        return h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.animal.Chicken.class, new net.minecraft.world.phys.AABB(h.absolutePos(new BlockPos(4, 2, 4))).inflate(4.4, 3, 4.4)); // this test's floor, not its neighbours'
    }

    /** Eggs put in by hand: eight are kept warm at a time, every one hatches, and the chicks are babies in front of the machine. */
    @GameTest(template = "empty", batch = "floor39", timeoutTicks = 300)
    public static void incubatorHatchesEveryEgg(GameTestHelper h) {
        BlockPos at = new BlockPos(3, 1, 3);
        IncubatorBlockEntity incubator = incubator(h, at, Direction.EAST);
        int cells = 0;
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(1, 1, 1), new BlockPos(5, 1, 5))) {
            if (h.getBlockState(p).is(ModRegistry.INCUBATOR.get())) cells++;
        }
        check(cells == 4 && h.getBlockState(new BlockPos(2, 1, 2)).is(ModRegistry.INCUBATOR.get()), "it should stand on four blocks, behind and beside the one it was put on: " + cells);
        for (int x = 4; x <= 6; x++) { // a pen in front of it, so the chicks stay where they can be counted
            for (int z = 1; z <= 4; z++) {
                if (x == 6 || z == 1 || z == 4) h.setBlock(new BlockPos(x, 1, z), Blocks.GLASS);
                else h.setBlock(new BlockPos(x, 2, z), Blocks.GLASS); // and a roof: a chick jumps a block high
            }
        }
        chickens(h).forEach(net.minecraft.world.entity.Entity::discard);
        Player player = h.makeMockPlayer();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EGG, 10));
        click(h, player, h.absolutePos(new BlockPos(2, 1, 2))); // any of its cells will do
        check(incubator.waiting().getStackInSlot(0).getCount() == 10, "ten eggs should be in it: " + incubator.waiting().getStackInSlot(0));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT));
        click(h, player, h.absolutePos(at));
        check(player.getMainHandItem().getCount() == 1, "it took wheat for an egg");
        h.runAfterDelay(25, () -> {
            check(incubator.warming() == 8 && incubator.waiting().getStackInSlot(0).getCount() == 2, "eight at a time: " + incubator.warming() + " warm, " + incubator.waiting().getStackInSlot(0).getCount() + " waiting");
            check(chickens(h).isEmpty(), "a chick came before its time");
            incubator.load(incubator.saveWithoutMetadata());
            check(incubator.warming() == 8 && incubator.waiting().getStackInSlot(0).getCount() == 2, "saving changed what it holds");
            incubator.finishNow();
        });
        h.runAfterDelay(70, () -> {
            check(chickens(h).size() == 8, "eight chicks should be out: " + chickens(h).size());
            check(incubator.warming() == 2 && incubator.waiting().getStackInSlot(0).isEmpty(), "the two that waited should be warm now: " + incubator.warming());
            incubator.finishNow();
        });
        h.runAfterDelay(120, () -> {
            var chicks = chickens(h);
            check(chicks.size() == 10 && incubator.hatched() == 10, "ten eggs, ten chicks: " + chicks.size() + ", counted " + incubator.hatched());
            for (var chick : chicks) {
                check(chick.isBaby(), "a grown chicken came out of an egg");
                check(chick.getX() > h.absolutePos(at).getX() + 1, "a chick is not in front of the machine: " + chick.position());
            }
            check(incubator.state() == IncubatorBlockEntity.NO_EGGS, "empty, it should say so: " + incubator.state());
            check(nothingOnTheFloor(h), "something fell on the floor");
            chicks.forEach(net.minecraft.world.entity.Entity::discard);
            h.succeed();
        });
    }

    /** A hatched egg stays in its shell while the front is blocked or there are enough chickens around; nothing is lost. */
    @GameTest(template = "empty", batch = "floor40", timeoutTicks = 400)
    public static void incubatorWaitsForRoomAndForFewerChickens(GameTestHelper h) {
        BlockPos at = new BlockPos(3, 1, 3), front = new BlockPos(4, 1, 3), other = new BlockPos(4, 1, 2);
        IncubatorBlockEntity incubator = incubator(h, at, Direction.EAST);
        for (int x = 0; x <= 8; x++) {
            for (int z = 0; z <= 8; z++) {
                if (x == 0 || x == 8 || z == 0 || z == 8) h.setBlock(new BlockPos(x, 1, z), Blocks.GLASS);
            }
        }
        chickens(h).forEach(net.minecraft.world.entity.Entity::discard);
        h.setBlock(front, Blocks.STONE);
        h.setBlock(other, Blocks.STONE);
        incubator.waiting().insertItem(0, new ItemStack(Items.EGG, 2), false);
        h.runAfterDelay(25, incubator::finishNow);
        h.runAfterDelay(70, () -> {
            check(chickens(h).isEmpty() && incubator.warming() == 2, "with the front blocked nothing should come out: " + chickens(h).size());
            check(incubator.state() == IncubatorBlockEntity.BLOCKED, "a blocked front should be said: " + incubator.state());
            h.setBlock(other, Blocks.AIR); // one of the two cells at the front is enough
            int most = FeederConfig.INCUBATOR_MAX_CHICKENS.get();
            for (int i = 0; i < most; i++) {
                var hen = h.spawn(EntityType.CHICKEN, new BlockPos(6, 1, 6));
                hen.setNoAi(true);
            }
        });
        h.runAfterDelay(120, () -> {
            int most = FeederConfig.INCUBATOR_MAX_CHICKENS.get();
            check(chickens(h).size() == most && incubator.warming() == 2, "with " + most + " chickens around nothing should come out: " + chickens(h).size());
            check(incubator.state() == IncubatorBlockEntity.CROWDED, "enough chickens should be said: " + incubator.state());
            chickens(h).get(0).discard(); // room for one: one comes out, the other goes on waiting
        });
        h.runAfterDelay(170, () -> {
            int most = FeederConfig.INCUBATOR_MAX_CHICKENS.get();
            check(chickens(h).size() == most && incubator.warming() == 1 && incubator.hatched() == 1, "room for one chick, so one: " + chickens(h).size() + " chickens, " + incubator.warming() + " eggs");
            chickens(h).forEach(net.minecraft.world.entity.Entity::discard);
        });
        h.runAfterDelay(220, () -> {
            // counted by the machine: the chick itself has had time to hop out over the rim of the pen
            check(incubator.warming() == 0 && incubator.hatched() == 2, "the last one should be out: " + incubator.warming() + " eggs left, " + incubator.hatched() + " hatched");
            chickens(h).forEach(net.minecraft.world.entity.Entity::discard);
            h.succeed();
        });
    }

    /** A hopper feeds it and none takes eggs out again; a hand gets them back, and breaking it drops them. */
    @GameTest(template = "empty", batch = "floor41", timeoutTicks = 300)
    public static void incubatorIsFedByHoppersAndKeepsItsEggs(GameTestHelper h) {
        BlockPos at = new BlockPos(3, 2, 3);
        IncubatorBlockEntity incubator = incubator(h, at, Direction.EAST);
        chickens(h).forEach(net.minecraft.world.entity.Entity::discard);
        h.setBlock(at.above(), Blocks.HOPPER.defaultBlockState().setValue(net.minecraft.world.level.block.HopperBlock.FACING, Direction.DOWN));
        var above = (net.minecraft.world.level.block.entity.HopperBlockEntity) h.getBlockEntity(at.above());
        above.setItem(0, new ItemStack(Items.EGG, 16));
        above.setItem(1, new ItemStack(Items.EGG, 4));
        above.setItem(2, new ItemStack(Items.WHEAT, 3));
        h.setBlock(at.below(), Blocks.HOPPER.defaultBlockState().setValue(net.minecraft.world.level.block.HopperBlock.FACING, Direction.DOWN));
        var below = (net.minecraft.world.Container) h.getBlockEntity(at.below());
        h.runAfterDelay(240, () -> {
            check(above.countItem(Items.EGG) == 0 && above.countItem(Items.WHEAT) == 3, "the hopper should have put in its eggs and only those: " + inside(above));
            check(incubator.warming() == 8 && incubator.waiting().getStackInSlot(0).getCount() == 12, "twenty eggs: " + incubator.warming() + " warm, " + incubator.waiting().getStackInSlot(0).getCount() + " waiting");
            check(below.isEmpty(), "the hopper under it pulled eggs out: " + inside(below));
            Player player = h.makeMockPlayer();
            player.setShiftKeyDown(true);
            click(h, player, h.absolutePos(at));
            check(player.getInventory().countItem(Items.EGG) == 20, "a hand should get all twenty back: " + player.getInventory().countItem(Items.EGG));
            check(incubator.warming() == 0 && incubator.waiting().getStackInSlot(0).isEmpty(), "eggs were left in it");
            incubator.waiting().insertItem(0, new ItemStack(Items.EGG, 40), false);
            h.setBlock(at.above(), Blocks.AIR);
            h.setBlock(at.below(), Blocks.AIR);
            h.getLevel().destroyBlock(h.absolutePos(new BlockPos(2, 2, 2)), false); // the cell furthest from the one that holds them
            int dropped = 0;
            for (var e : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(at)).inflate(4))) {
                if (e.getItem().is(Items.EGG)) dropped += e.getItem().getCount();
                check(e.getItem().getCount() <= e.getItem().getMaxStackSize(), "a pile bigger than eggs stack: " + e.getItem());
                e.discard();
            }
            check(dropped == 40, "breaking it should drop its forty eggs: " + dropped);
            for (BlockPos p : BlockPos.betweenClosed(new BlockPos(1, 2, 1), new BlockPos(5, 2, 5))) {
                check(!h.getBlockState(p).is(ModRegistry.INCUBATOR.get()), "a cell of the machine is left at " + p);
            }
            h.succeed();
        });
    }

    /** What lies in a trough is what is in it: each food its share, more pieces the more there is, and potions never. */
    @GameTest(template = "empty", batch = "floor42")
    public static void troughShowsTheFoodThatIsInIt(GameTestHelper h) {
        FeedTroughBlockEntity trough = buildTrough(h);
        check(trough.shownFood(12).isEmpty(), "an empty trough shows food");
        trough.items().setStackInSlot(0, new ItemStack(ModRegistry.MUTE_POTION.get()));
        check(trough.shownFood(12).isEmpty(), "a potion is shown as food");
        trough.items().setStackInSlot(1, new ItemStack(Items.CARROT));
        check(trough.shownFood(12).size() == 1 && trough.shownFood(12).get(0).is(Items.CARROT), "one carrot, one piece: " + trough.shownFood(12));
        trough.items().setStackInSlot(1, new ItemStack(Items.CARROT, 4));
        trough.items().setStackInSlot(2, new ItemStack(Items.WHEAT_SEEDS, 60));
        var shown = trough.shownFood(12);
        long carrots = shown.stream().filter(s -> s.is(Items.CARROT)).count(), seeds = shown.stream().filter(s -> s.is(Items.WHEAT_SEEDS)).count();
        check(shown.size() == 8 && carrots == 1 && seeds == 7, "4 carrots and 60 seeds should lie there as 1 and 7: " + carrots + " and " + seeds);
        for (int i = 3; i < 9; i++) trough.items().setStackInSlot(i, new ItemStack(Items.WHEAT, 64));
        check(trough.shownFood(12).size() == 12, "a full trough shows as many pieces as it has room for: " + trough.shownFood(12).size());
        for (int i = 0; i < 9; i++) trough.items().setStackInSlot(i, ItemStack.EMPTY);
        h.succeed();
    }

    /**
     * Rabbits in a pen of glass panes with a wolf in it. They flee into the blocks the panes are in, where without
     * help they stay for good, hopping at the glass; put back each time, they are in the open when the wolf is gone.
     */
    @GameTest(template = "empty", batch = "floor44", timeoutTicks = 1000)
    public static void rabbitsDoNotStayInTheBlocksOfGlassPanes(GameTestHelper h) {
        floor(h);
        for (int pass = 0; pass < 2; pass++) { // twice: the second time every pane knows its neighbours
            for (int x = 1; x <= 7; x++) {
                for (int z = 1; z <= 7; z++) {
                    for (int y = 1; y <= 2 && (x == 1 || x == 7 || z == 1 || z == 7); y++) {
                        BlockPos abs = h.absolutePos(new BlockPos(x, y, z));
                        h.getLevel().setBlock(abs, Block.updateFromNeighbourShapes(Blocks.GLASS_PANE.defaultBlockState(), h.getLevel(), abs), Block.UPDATE_ALL);
                    }
                }
            }
        }
        java.util.List<net.minecraft.world.entity.animal.Rabbit> rabbits = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) {
            rabbits.add(h.spawn(EntityType.RABBIT, new BlockPos(3 + i % 3, 1, 3 + i / 3)));
        }
        var wolf = h.spawnWithNoFreeWill(EntityType.WOLF, new BlockPos(4, 1, 4));
        // A hop may end in the block of a pane, and the rabbit is out of it a tick later: none may be found there twice
        // running. Without the help all eight are, every time.
        int[] stayed = {0};
        java.util.Set<net.minecraft.world.entity.animal.Rabbit> seen = new java.util.HashSet<>();
        h.runAfterDelay(400, wolf::discard);
        for (int t = 500; t <= 900; t += 50) {
            h.runAfterDelay(t, () -> {
                seen.clear();
                rabbits.stream().filter(r -> SmallAnimalFix.isBarrier(h.getLevel().getBlockState(r.blockPosition()))).forEach(seen::add);
            });
            h.runAfterDelay(t + 3, () -> stayed[0] += (int) seen.stream().filter(r -> SmallAnimalFix.isBarrier(h.getLevel().getBlockState(r.blockPosition()))).count());
        }
        h.runAfterDelay(950, () -> {
            check(stayed[0] == 0, "rabbits stayed in the blocks of the panes, seen " + stayed[0] + " times");
            BlockPos o = h.absolutePos(BlockPos.ZERO);
            for (var rabbit : rabbits) {
                check(rabbit.isAlive() && rabbit.getX() > o.getX() + 1.5 && rabbit.getX() < o.getX() + 7.5 && rabbit.getZ() > o.getZ() + 1.5 && rabbit.getZ() < o.getZ() + 7.5,
                        "a rabbit got through the glass: " + rabbit.position().subtract(o.getX(), o.getY(), o.getZ()));
                rabbit.discard();
            }
            h.succeed();
        });
    }
}
