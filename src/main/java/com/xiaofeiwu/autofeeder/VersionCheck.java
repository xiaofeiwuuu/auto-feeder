package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

/**
 * Tells a player who joins a world with another build of the mod than the world's host has. Two builds usually work
 * together, but recipes and machine behaviour follow the host's, and "why is mine different" is then hard to see.
 * The channel is optional on both sides: a host or a player without it (an old build) can still connect.
 */
public final class VersionCheck {

    private static final ResourceLocation NAME = new ResourceLocation(AutoFeederMod.MODID, "version");
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(NAME, () -> "1", v -> true, v -> true);

    private VersionCheck() {
    }

    public static String ours() {
        return ModList.get().getModContainerById(AutoFeederMod.MODID).map(c -> c.getModInfo().getVersion().toString()).orElse("?");
    }

    static void register() {
        CHANNEL.registerMessage(0, Hello.class, Hello::write, Hello::read, Hello::handle);
    }

    /** Whether the player should hear about it: only when the two differ. */
    static boolean differs(String theirs, String ours) {
        return !theirs.equals(ours);
    }

    record Hello(String version) {
        static void write(Hello hello, FriendlyByteBuf buf) {
            buf.writeUtf(hello.version, 64);
        }

        static Hello read(FriendlyByteBuf buf) {
            return new Hello(buf.readUtf(64));
        }

        static void handle(Hello hello, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player != null && differs(hello.version, ours())) {
                    player.sendSystemMessage(Component.translatable("message.autofeeder.version_differs", hello.version, ours()).withStyle(ChatFormatting.YELLOW));
                }
            });
            ctx.get().setPacketHandled(true);
        }
    }

    @Mod.EventBusSubscriber(modid = AutoFeederMod.MODID, value = Dist.CLIENT)
    public static final class Client {
        @SubscribeEvent
        public static void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
            if (CHANNEL.isRemotePresent(event.getConnection())) {
                CHANNEL.sendToServer(new Hello(ours()));
            }
        }
    }
}
