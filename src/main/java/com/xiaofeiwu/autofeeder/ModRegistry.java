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

    private static BlockBehaviour.Properties machineProps() {
        return BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.STONE).noOcclusion().requiresCorrectToolForDrops();
    }

    public static final RegistryObject<Block> SHEARER = BLOCKS.register("shearer",
            () -> new TallMachineBlock(machineProps(), ShearerBlockEntity::new, ModRegistry::shearerType));
    public static final RegistryObject<Block> MILKER = BLOCKS.register("milker",
            () -> new TallMachineBlock(machineProps(), MilkerBlockEntity::new, ModRegistry::milkerType));
    public static final RegistryObject<Block> EGG_COLLECTOR = BLOCKS.register("egg_collector",
            () -> new TallMachineBlock(machineProps(), EggCollectorBlockEntity::new, ModRegistry::eggType));

    public static final RegistryObject<Block> TRASH_CAN = BLOCKS.register("trash_can",
            () -> new TrashCanBlock(BlockBehaviour.Properties.of().strength(1.5F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()));
    public static final RegistryObject<Item> TRASH_CAN_ITEM = ITEMS.register("trash_can",
            () -> new BlockItem(TRASH_CAN.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<TrashCanBlockEntity>> TRASH_CAN_BE = BLOCK_ENTITIES.register("trash_can",
            () -> BlockEntityType.Builder.of(TrashCanBlockEntity::new, TRASH_CAN.get()).build(null));

    public static final RegistryObject<MenuType<ClawMenu>> CLAW_MENU = MENUS.register("claw_machine",
            () -> IForgeMenuType.create(ClawMenu::new));
    public static final RegistryObject<MenuType<MachineMenu>> MACHINE_MENU = MENUS.register("machine",
            () -> IForgeMenuType.create(MachineMenu::new));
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

    public static final RegistryObject<Block> CLAW_MACHINE = BLOCKS.register("claw_machine",
            () -> new ClawMachineBlock(BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion()
                    .isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false).requiresCorrectToolForDrops()));
    public static final RegistryObject<Item> CLAW_MACHINE_ITEM = ITEMS.register("claw_machine",
            () -> new BlockItem(CLAW_MACHINE.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<ClawMachineBlockEntity>> CLAW_MACHINE_BE = BLOCK_ENTITIES.register("claw_machine",
            () -> BlockEntityType.Builder.of(ClawMachineBlockEntity::new, CLAW_MACHINE.get()).build(null));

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
            event.accept(FISHER_ITEM);
            event.accept(TRASH_CAN_ITEM);
            event.accept(CLAW_MACHINE_ITEM);
        }
    }
}
