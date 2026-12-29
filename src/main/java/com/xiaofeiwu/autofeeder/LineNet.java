package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

/** What a console's screen asks the server to do: its buttons. */
public final class LineNet {

    public static final int POWER = 0, SOUND = 1, NEXT_LINE = 2;
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(new ResourceLocation(AutoFeederMod.MODID, "line"), () -> "1", v -> true, v -> true);

    private LineNet() {
    }

    static void register() {
        CHANNEL.registerMessage(0, Console.class, Console::write, Console::read, Console::handle);
    }

    public static void console(BlockPos pos, int action) {
        CHANNEL.sendToServer(new Console(pos, action));
    }

    record Console(BlockPos pos, int action) {
        static void write(Console message, FriendlyByteBuf buf) {
            buf.writeBlockPos(message.pos);
            buf.writeByte(message.action);
        }

        static Console read(FriendlyByteBuf buf) {
            return new Console(buf.readBlockPos(), buf.readByte());
        }

        static void handle(Console message, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player == null || !player.level().isLoaded(message.pos) || player.distanceToSqr(Vec3.atCenterOf(message.pos)) > 100
                        || !(player.level().getBlockEntity(message.pos) instanceof LineConsoleBlockEntity console)) {
                    return;
                }
                switch (message.action) {
                    case POWER -> console.toggleLine(player);
                    case SOUND -> console.toggleMuted();
                    case NEXT_LINE -> console.nextLine(player);
                    default -> {
                    }
                }
            });
            ctx.get().setPacketHandled(true);
        }
    }
}
