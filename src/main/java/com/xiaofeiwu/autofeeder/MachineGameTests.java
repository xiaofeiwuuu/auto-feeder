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
            check(h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(ORIGIN)).inflate(8)).isEmpty(), "something fell on the floor");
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
            check(barrel.countItem(Items.POTION) == 3 && barrel.countItem(Items.GLASS_BOTTLE) == 0, "three bottles of water should be in the barrel: " + barrel.countItem(Items.POTION));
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
}
