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
    private static final int LONG_ENOUGH = 400; // two working rounds of the slowest machine, with room to spare

    /** A stone floor and the machine on it; returns the machine's block entity. */
    @SuppressWarnings("unchecked")
    private static <T extends MachineBlockEntity> T build(GameTestHelper h, Block block) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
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

    @GameTest(template = "empty", timeoutTicks = LONG_ENOUGH)
    public static void milkerFillsBucketsAndSneakingTakesThem(GameTestHelper h) {
        MilkerBlockEntity be = build(h, ModRegistry.MILKER.get());
        h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 2));
        be.input().insertItem(0, new ItemStack(Items.BUCKET, 2), false);
        h.succeedWhen(() -> {
            check(count(be.output(), Items.MILK_BUCKET) == 2, "milk buckets so far: " + count(be.output(), Items.MILK_BUCKET));
            check(be.seen() == 1, "the machine should have seen one cow, saw " + be.seen());
            Player player = h.makeMockPlayer();
            player.setShiftKeyDown(true);
            click(h, player, cells(h)[3]); // the far upper cell, sneaking with an empty hand
            check(player.getInventory().countItem(Items.MILK_BUCKET) == 2, "the player did not get the milk");
            check(be.outputCount() == 0, "the output was not emptied");
        });
    }

    @GameTest(template = "empty", timeoutTicks = LONG_ENOUGH, batch = "bottles")
    public static void milkerFillsFourBottlesAMilking(GameTestHelper h) {
        MilkerBlockEntity.milkBottleForTests = Items.HONEY_BOTTLE;
        MilkerBlockEntity be = build(h, ModRegistry.MILKER.get());
        h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 2));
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

    @GameTest(template = "empty", timeoutTicks = LONG_ENOUGH)
    public static void shearerGoesOnWithTheNextShears(GameTestHelper h) {
        ShearerBlockEntity be = build(h, ModRegistry.SHEARER.get());
        Sheep a = h.spawnWithNoFreeWill(EntityType.SHEEP, new BlockPos(2, 1, 2));
        Sheep b = h.spawnWithNoFreeWill(EntityType.SHEEP, new BlockPos(2, 1, 6));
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

    @GameTest(template = "empty", timeoutTicks = LONG_ENOUGH)
    public static void milkerUsesTheBucketsBehindBottlesItCannotFill(GameTestHelper h) {
        MilkerBlockEntity be = build(h, ModRegistry.MILKER.get());
        h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 2));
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
}
