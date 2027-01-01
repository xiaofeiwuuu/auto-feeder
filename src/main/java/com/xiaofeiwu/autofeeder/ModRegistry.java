package com.xiaofeiwu.autofeeder;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModRegistry {

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, AutoFeederMod.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, AutoFeederMod.MODID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, AutoFeederMod.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, AutoFeederMod.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, AutoFeederMod.MODID);

    public static final RegistryObject<Block> TROUGH = BLOCKS.register("feed_trough",
            () -> new FeedTroughBlock(BlockBehaviour.Properties.of()
                    .strength(2.0F, 6.0F)
                    .sound(SoundType.STONE)
                    .noOcclusion()
                    .requiresCorrectToolForDrops()));

    public static final RegistryObject<Item> TROUGH_ITEM = ITEMS.register("feed_trough",
            () -> new BlockItem(TROUGH.get(), new Item.Properties()));

    public static final RegistryObject<BlockEntityType<FeedTroughBlockEntity>> TROUGH_BE = BLOCK_ENTITIES.register("feed_trough",
            () -> BlockEntityType.Builder.of(FeedTroughBlockEntity::new, TROUGH.get()).build(null));

    public static final RegistryObject<Block> TROUGH_LONG = BLOCKS.register("feed_trough_long",
            () -> new LongFeedTroughBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.STONE).noOcclusion().requiresCorrectToolForDrops()));
    public static final RegistryObject<Item> TROUGH_LONG_ITEM = ITEMS.register("feed_trough_long",
            () -> new BlockItem(TROUGH_LONG.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<LongFeedTroughBlockEntity>> TROUGH_LONG_BE = BLOCK_ENTITIES.register("feed_trough_long",
            () -> BlockEntityType.Builder.of(LongFeedTroughBlockEntity::new, TROUGH_LONG.get()).build(null));


    // ---- the overhead conveyor line ----
    public static final RegistryObject<Block> LINE_RAIL = BLOCKS.register("line_rail",
            () -> new LineBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops(), LineBlock.Kind.RAIL));
    public static final RegistryObject<Item> LINE_RAIL_ITEM = ITEMS.register("line_rail",
            () -> new BlockItem(LINE_RAIL.get(), new Item.Properties()));
    public static final RegistryObject<Block> LINE_MOTOR = BLOCKS.register("line_motor",
            () -> new LineUnitBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops(), LineBlock.Kind.MOTOR));
    public static final RegistryObject<Item> LINE_MOTOR_ITEM = ITEMS.register("line_motor",
            () -> new BlockItem(LINE_MOTOR.get(), new Item.Properties()));
    public static final RegistryObject<Block> LINE_GRABBER = BLOCKS.register("line_grabber",
            () -> new LineUnitBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops(), LineBlock.Kind.GRABBER));
    public static final RegistryObject<Item> LINE_GRABBER_ITEM = ITEMS.register("line_grabber",
            () -> new BlockItem(LINE_GRABBER.get(), new Item.Properties()));
    public static final RegistryObject<Block> LINE_BLADE = BLOCKS.register("line_blade",
            () -> new LineUnitBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops(), LineBlock.Kind.BLADE));
    public static final RegistryObject<Item> LINE_BLADE_ITEM = ITEMS.register("line_blade",
            () -> new BlockItem(LINE_BLADE.get(), new Item.Properties()));
    public static final RegistryObject<Block> LINE_ARM = BLOCKS.register("line_arm",
            () -> new LineUnitBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops(), LineBlock.Kind.ARM));
    public static final RegistryObject<Item> LINE_ARM_ITEM = ITEMS.register("line_arm",
            () -> new BlockItem(LINE_ARM.get(), new Item.Properties()));
    public static final RegistryObject<Block> LINE_CONSOLE = BLOCKS.register("line_console",
            () -> new LineConsoleBlock(BlockBehaviour.Properties.of().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).strength(2.0F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()
                    .lightLevel(state -> state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT) ? 7 : 3)));
    public static final RegistryObject<Item> LINE_CONSOLE_ITEM = ITEMS.register("line_console",
            () -> new BlockItem(LINE_CONSOLE.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<LineConsoleBlockEntity>> LINE_CONSOLE_BE = BLOCK_ENTITIES.register("line_console",
            () -> BlockEntityType.Builder.of(LineConsoleBlockEntity::new, LINE_CONSOLE.get()).build(null));
    public static final RegistryObject<Block> LINE_TANK = BLOCKS.register("line_tank",
            () -> new LineTankBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()
                    .isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false)));
    public static final RegistryObject<Item> LINE_TANK_ITEM = ITEMS.register("line_tank",
            () -> new BlockItem(LINE_TANK.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<LineTankBlockEntity>> LINE_TANK_BE = BLOCK_ENTITIES.register("line_tank",
            () -> BlockEntityType.Builder.of(LineTankBlockEntity::new, LINE_TANK.get()).build(null));
    public static final RegistryObject<Block> LINE_BENCH = BLOCKS.register("line_bench",
            () -> new LineBenchBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()));
    public static final RegistryObject<Item> LINE_BENCH_ITEM = ITEMS.register("line_bench",
            () -> new BlockItem(LINE_BENCH.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<LineBenchBlockEntity>> LINE_BENCH_BE = BLOCK_ENTITIES.register("line_bench",
            () -> BlockEntityType.Builder.of(LineBenchBlockEntity::new, LINE_BENCH.get()).build(null));
    public static final RegistryObject<Block> LINE_GRINDER = BLOCKS.register("line_grinder",
            () -> new LineGrinderBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()));
    public static final RegistryObject<Item> LINE_GRINDER_ITEM = ITEMS.register("line_grinder",
            () -> new BlockItem(LINE_GRINDER.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<LineGrinderBlockEntity>> LINE_GRINDER_BE = BLOCK_ENTITIES.register("line_grinder",
            () -> BlockEntityType.Builder.of(LineGrinderBlockEntity::new, LINE_GRINDER.get()).build(null));
    // ---- on the floor under the line: hopper, belt, sorter ----
    private static BlockBehaviour.Properties floorProps() {
        return BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()
                .isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false);
    }

    public static final RegistryObject<Block> LINE_HOPPER = BLOCKS.register("line_hopper", () -> new LineHopperBlock(floorProps()));
    public static final RegistryObject<Item> LINE_HOPPER_ITEM = ITEMS.register("line_hopper",
            () -> new BlockItem(LINE_HOPPER.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<LineHopperBlockEntity>> LINE_HOPPER_BE = BLOCK_ENTITIES.register("line_hopper",
            () -> BlockEntityType.Builder.of(LineHopperBlockEntity::new, LINE_HOPPER.get()).build(null));
    public static final RegistryObject<Block> LINE_BELT = BLOCKS.register("line_belt", () -> new LineBeltBlock(floorProps()));
    public static final RegistryObject<Item> LINE_BELT_ITEM = ITEMS.register("line_belt",
            () -> new BlockItem(LINE_BELT.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<LineBeltBlockEntity>> LINE_BELT_BE = BLOCK_ENTITIES.register("line_belt",
            () -> BlockEntityType.Builder.of(LineBeltBlockEntity::new, LINE_BELT.get()).build(null));
    public static final RegistryObject<Block> LINE_SORTER = BLOCKS.register("line_sorter", () -> new LineSorterBlock(floorProps()));
    public static final RegistryObject<Item> LINE_SORTER_ITEM = ITEMS.register("line_sorter",
            () -> new BlockItem(LINE_SORTER.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<LineSorterBlockEntity>> LINE_SORTER_BE = BLOCK_ENTITIES.register("line_sorter",
            () -> BlockEntityType.Builder.of(LineSorterBlockEntity::new, LINE_SORTER.get()).build(null));
    public static final RegistryObject<Block> LINE_BOTTLER = BLOCKS.register("line_bottler", () -> new LineBottlerBlock(floorProps()));
    public static final RegistryObject<Item> LINE_BOTTLER_ITEM = ITEMS.register("line_bottler",
            () -> new BlockItem(LINE_BOTTLER.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<LineBottlerBlockEntity>> LINE_BOTTLER_BE = BLOCK_ENTITIES.register("line_bottler",
            () -> BlockEntityType.Builder.of(LineBottlerBlockEntity::new, LINE_BOTTLER.get()).build(null));
    public static final RegistryObject<Block> LINE_MONITOR = BLOCKS.register("line_monitor", () -> new LineMonitorBlock(floorProps()));
    public static final RegistryObject<Item> LINE_MONITOR_ITEM = ITEMS.register("line_monitor",
            () -> new BlockItem(LINE_MONITOR.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<LineMonitorBlockEntity>> LINE_MONITOR_BE = BLOCK_ENTITIES.register("line_monitor",
            () -> BlockEntityType.Builder.of(LineMonitorBlockEntity::new, LINE_MONITOR.get()).build(null));
    public static final RegistryObject<Block> LINE_FRIDGE = BLOCKS.register("line_fridge", () -> new LineFridgeBlock(floorProps()));
    public static final RegistryObject<Item> LINE_FRIDGE_ITEM = ITEMS.register("line_fridge",
            () -> new BlockItem(LINE_FRIDGE.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<LineFridgeBlockEntity>> LINE_FRIDGE_BE = BLOCK_ENTITIES.register("line_fridge",
            () -> BlockEntityType.Builder.of(LineFridgeBlockEntity::new, LINE_FRIDGE.get()).build(null));
    public static final RegistryObject<Item> LINE_WRENCH = ITEMS.register("line_wrench", LineWrench::new);
    public static final RegistryObject<Item> LINE_HOOK = ITEMS.register("line_hook", () -> new Item(new Item.Properties()));
    public static final RegistryObject<BlockEntityType<LineMotorBlockEntity>> LINE_MOTOR_BE = BLOCK_ENTITIES.register("line_motor",
            () -> BlockEntityType.Builder.of(LineMotorBlockEntity::new, LINE_MOTOR.get()).build(null));
    public static final RegistryObject<BlockEntityType<LineStationBlockEntity>> LINE_STATION_BE = BLOCK_ENTITIES.register("line_station",
            () -> BlockEntityType.Builder.of(LineStationBlockEntity::new, LINE_GRABBER.get(), LINE_BLADE.get(), LINE_ARM.get()).build(null));

    private static BlockBehaviour.Properties machineProps() {
        return BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.STONE).noOcclusion().requiresCorrectToolForDrops();
    }

    public static final RegistryObject<Block> SHEARER = BLOCKS.register("shearer",
            () -> new StandBlock(machineProps(), ShearerBlockEntity::new, ModRegistry::shearerType, true));
    public static final RegistryObject<Block> MILKER = BLOCKS.register("milker",
            () -> new StandBlock(machineProps(), MilkerBlockEntity::new, ModRegistry::milkerType, false));
    public static final RegistryObject<Block> EGG_COLLECTOR = BLOCKS.register("egg_collector",
            () -> new EggCollectorBlock(machineProps(), EggCollectorBlockEntity::new, ModRegistry::eggType));

    public static final RegistryObject<Block> INCUBATOR = BLOCKS.register("incubator",
            () -> new IncubatorBlock(machineProps().sound(SoundType.WOOD)));
    public static final RegistryObject<Item> INCUBATOR_ITEM = ITEMS.register("incubator",
            () -> new BlockItem(INCUBATOR.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<IncubatorBlockEntity>> INCUBATOR_BE = BLOCK_ENTITIES.register("incubator",
            () -> BlockEntityType.Builder.of(IncubatorBlockEntity::new, INCUBATOR.get()).build(null));

    public static final RegistryObject<Block> TRASH_CAN = BLOCKS.register("trash_can",
            () -> new TrashCanBlock(BlockBehaviour.Properties.of().strength(1.5F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()));
    public static final RegistryObject<Item> TRASH_CAN_ITEM = ITEMS.register("trash_can",
            () -> new BlockItem(TRASH_CAN.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<TrashCanBlockEntity>> TRASH_CAN_BE = BLOCK_ENTITIES.register("trash_can",
            () -> BlockEntityType.Builder.of(TrashCanBlockEntity::new, TRASH_CAN.get()).build(null));

    public static final RegistryObject<MenuType<MachineMenu>> MACHINE_MENU = MENUS.register("machine",
            () -> IForgeMenuType.create(MachineMenu::new));
    public static final RegistryObject<MenuType<FridgeMenu>> FRIDGE_MENU = MENUS.register("line_fridge",
            () -> IForgeMenuType.create(FridgeMenu::new));
    public static final RegistryObject<MenuType<TrashMenu>> TRASH_MENU = MENUS.register("trash_can",
            () -> IForgeMenuType.create(TrashMenu::new));

    public static final RegistryObject<Item> MUTE_POTION = ITEMS.register("mute_potion",
            () -> new MutePotionItem(new Item.Properties().stacksTo(16)));

    public static final RegistryObject<Block> AUTO_DOOR = BLOCKS.register("auto_door",
            () -> new AutoDoorBlock(BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()));
    public static final RegistryObject<Item> AUTO_DOOR_ITEM = ITEMS.register("auto_door",
            () -> new DoubleHighBlockItem(AUTO_DOOR.get(), new Item.Properties()));
    public static final RegistryObject<Block> AUTO_GATE = BLOCKS.register("auto_gate",
            () -> new AutoGateBlock(BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops()));
    public static final RegistryObject<Item> AUTO_GATE_ITEM = ITEMS.register("auto_gate",
            () -> new BlockItem(AUTO_GATE.get(), new Item.Properties()));

    public static final RegistryObject<Block> SLIDING_DOOR = BLOCKS.register("slide_door",
            () -> new SlidingDoorBlock(BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.GLASS).noOcclusion()
                    .isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false).requiresCorrectToolForDrops(), 2));
    public static final RegistryObject<Block> SLIDING_DOOR_TALL = BLOCKS.register("slide_door_tall",
            () -> new SlidingDoorBlock(BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.GLASS).noOcclusion()
                    .isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false).requiresCorrectToolForDrops(), 3));
    public static final RegistryObject<Item> SLIDING_DOOR_TALL_ITEM = ITEMS.register("slide_door_tall",
            () -> new BlockItem(SLIDING_DOOR_TALL.get(), new Item.Properties()));
    public static final RegistryObject<Item> SLIDING_DOOR_ITEM = ITEMS.register("slide_door",
            () -> new BlockItem(SLIDING_DOOR.get(), new Item.Properties()));

    public static final RegistryObject<Block> ROLLER_SHUTTER = BLOCKS.register("roller_shutter",
            () -> new RollerShutterBlock(BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()));
    public static final RegistryObject<BlockEntityType<SlidingDoorBlockEntity>> SLIDING_DOOR_BE = BLOCK_ENTITIES.register("slide_door",
            () -> BlockEntityType.Builder.of(SlidingDoorBlockEntity::new, SLIDING_DOOR.get(), SLIDING_DOOR_TALL.get()).build(null));
    public static final RegistryObject<BlockEntityType<RollerShutterBlockEntity>> ROLLER_SHUTTER_BE = BLOCK_ENTITIES.register("roller_shutter",
            () -> BlockEntityType.Builder.of(RollerShutterBlockEntity::new, ROLLER_SHUTTER.get()).build(null));
    public static final RegistryObject<Item> ROLLER_SHUTTER_ITEM = ITEMS.register("roller_shutter",
            () -> new BlockItem(ROLLER_SHUTTER.get(), new Item.Properties()));

    /** Invisible: what a player rides to sit on the fisher's stool. */
    public static final RegistryObject<EntityType<SeatEntity>> SEAT = ENTITIES.register("seat",
            () -> EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC)
                    .sized(0.0F, 0.0F).clientTrackingRange(10).updateInterval(20).noSave().noSummon().fireImmune()
                    .build("seat"));

    public static final RegistryObject<Block> FISHER = BLOCKS.register("fisher",
            () -> new FisherBlock(machineProps(), FisherBlockEntity::new, ModRegistry::fisherType));
    public static final RegistryObject<Item> FISHER_ITEM = ITEMS.register("fisher",
            () -> new BlockItem(FISHER.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<FisherBlockEntity>> FISHER_BE = BLOCK_ENTITIES.register("fisher",
            () -> BlockEntityType.Builder.of(FisherBlockEntity::new, FISHER.get()).build(null));
    private static BlockEntityType<? extends MachineBlockEntity> fisherType() { return FISHER_BE.get(); }

    public static final RegistryObject<Item> SHEARER_ITEM = ITEMS.register("shearer",
            () -> new BlockItem(SHEARER.get(), new Item.Properties()));
    public static final RegistryObject<Item> MILKER_ITEM = ITEMS.register("milker",
            () -> new BlockItem(MILKER.get(), new Item.Properties()));
    public static final RegistryObject<Item> EGG_COLLECTOR_ITEM = ITEMS.register("egg_collector",
            () -> new BlockItem(EGG_COLLECTOR.get(), new Item.Properties()));

    public static final RegistryObject<BlockEntityType<ShearerBlockEntity>> SHEARER_BE = BLOCK_ENTITIES.register("shearer",
            () -> BlockEntityType.Builder.of(ShearerBlockEntity::new, SHEARER.get()).build(null));
    public static final RegistryObject<BlockEntityType<MilkerBlockEntity>> MILKER_BE = BLOCK_ENTITIES.register("milker",
            () -> BlockEntityType.Builder.of(MilkerBlockEntity::new, MILKER.get()).build(null));
    public static final RegistryObject<BlockEntityType<EggCollectorBlockEntity>> EGG_COLLECTOR_BE = BLOCK_ENTITIES.register("egg_collector",
            () -> BlockEntityType.Builder.of(EggCollectorBlockEntity::new, EGG_COLLECTOR.get()).build(null));

    private static BlockEntityType<? extends MachineBlockEntity> shearerType() { return SHEARER_BE.get(); }
    private static BlockEntityType<? extends MachineBlockEntity> milkerType() { return MILKER_BE.get(); }
    private static BlockEntityType<? extends MachineBlockEntity> eggType() { return EGG_COLLECTOR_BE.get(); }

    /** Items a trough accepts. A data tag, so packs and modpacks can add their own feeds. */
    public static final TagKey<Item> FEED_TAG = TagKey.create(Registries.ITEM, new ResourceLocation(AutoFeederMod.MODID, "feed"));

    /** Things a cold store keeps although they cannot be eaten as they are: eggs, milk, a cake. */
    public static final TagKey<Item> FRIDGE_TAG = TagKey.create(Registries.ITEM, new ResourceLocation(AutoFeederMod.MODID, "fridge"));

    private ModRegistry() {
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        bus.addListener(ModRegistry::addToCreativeTab);
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) {
            event.accept(AUTO_DOOR_ITEM);
            event.accept(AUTO_GATE_ITEM);
            event.accept(SLIDING_DOOR_ITEM);
            event.accept(SLIDING_DOOR_TALL_ITEM);
            event.accept(ROLLER_SHUTTER_ITEM);
        }
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(MUTE_POTION);
        }
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(TROUGH_ITEM);
            event.accept(TROUGH_LONG_ITEM);
            event.accept(SHEARER_ITEM);
            event.accept(MILKER_ITEM);
            event.accept(EGG_COLLECTOR_ITEM);
            event.accept(INCUBATOR_ITEM);
            event.accept(LINE_RAIL_ITEM);
            event.accept(LINE_MOTOR_ITEM);
            event.accept(LINE_GRABBER_ITEM);
            event.accept(LINE_BLADE_ITEM);
            event.accept(LINE_ARM_ITEM);
            event.accept(LINE_HOOK);
            event.accept(LINE_WRENCH);
            event.accept(LINE_CONSOLE_ITEM);
            event.accept(LINE_MONITOR_ITEM);
            event.accept(LINE_TANK_ITEM);
            event.accept(LINE_BENCH_ITEM);
            event.accept(LINE_GRINDER_ITEM);
            event.accept(LINE_HOPPER_ITEM);
            event.accept(LINE_BELT_ITEM);
            event.accept(LINE_SORTER_ITEM);
            event.accept(LINE_BOTTLER_ITEM);
            event.accept(LINE_FRIDGE_ITEM);
            event.accept(FISHER_ITEM);
            event.accept(TRASH_CAN_ITEM);
        }
    }
}
