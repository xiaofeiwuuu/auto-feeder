package com.xiaofeiwu.autofeeder;

import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Loaded on the client only: the dedicated server never touches this class. */
@Mod.EventBusSubscriber(modid = AutoFeederMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {

    private ClientSetup() {
    }

    /** The potion model is a bottle with a grey liquid layer; this tints that layer (layer 0) lavender. */
    @SubscribeEvent
    public static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> tintIndex == 0 ? 0xFFC9B8F2 : 0xFFFFFFFF, ModRegistry.MUTE_POTION.get());
    }

    /** The panel that says what a machine holds while you look at it. */
    @SubscribeEvent
    public static void onRegisterOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("machine_info", MachineHud.INSTANCE);
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            MenuScreens.register(ModRegistry.TRASH_MENU.get(), TrashScreen::new);
            MenuScreens.register(ModRegistry.MACHINE_MENU.get(), MachineScreen::new);
        });
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModRegistry.SEAT.get(), NoopRenderer::new);
        event.registerBlockEntityRenderer(ModRegistry.FISHER_BE.get(), FisherRenderer::new);
        event.registerBlockEntityRenderer(ModRegistry.SLIDING_DOOR_BE.get(), SlidingDoorRenderer::new);
        event.registerBlockEntityRenderer(ModRegistry.ROLLER_SHUTTER_BE.get(), RollerShutterRenderer::new);
        event.registerBlockEntityRenderer(ModRegistry.LINE_MOTOR_BE.get(), LineRenderer::new);
        event.registerBlockEntityRenderer(ModRegistry.LINE_STATION_BE.get(), LineStationRenderer::new);
        event.registerBlockEntityRenderer(ModRegistry.LINE_TANK_BE.get(), LineTankRenderer::new);
        event.registerBlockEntityRenderer(ModRegistry.LINE_BENCH_BE.get(), LineBenchRenderer::new);
        event.registerBlockEntityRenderer(ModRegistry.LINE_GRINDER_BE.get(), LineGrinderRenderer::new);
    }
}
