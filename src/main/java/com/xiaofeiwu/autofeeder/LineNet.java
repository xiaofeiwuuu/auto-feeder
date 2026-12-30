package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

/** What a console's screen asks the server to do: its buttons. */
public final class LineNet {

    public static final int POWER = 0, SOUND = 1, NEXT_LINE = 2, CLEAR = 3;
    public static final int ORDER_ADD = 0, ORDER_REMOVE = 1, ORDER_LOW = 2, ORDER_HIGH = 3;
    /** What a monitor's screen asks for. */
    public static final int RANGE = 0, LEAD = 1, KEEP = 2, HOLD = 3, GATE = 4, DOORS = 5;
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(new ResourceLocation(AutoFeederMod.MODID, "line"), () -> "1", v -> true, v -> true);

    private LineNet() {
    }

    static void register() {
        CHANNEL.registerMessage(0, Console.class, Console::write, Console::read, Console::handle);
        CHANNEL.registerMessage(1, Highlight.class, Highlight::write, Highlight::read, Highlight::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, Monitor.class, Monitor::write, Monitor::read, Monitor::handle);
        CHANNEL.registerMessage(3, Order.class, Order::write, Order::read, Order::handle);
    }

    static void highlight(ServerPlayer player, LineSurvey survey) {
        CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player),
                new Highlight(pack(survey.route), pack(survey.faults.keySet())));
    }

    private static long[] pack(java.util.Collection<BlockPos> positions) {
        return positions.stream().limit(LineSurvey.LIMIT).mapToLong(BlockPos::asLong).toArray();
    }

    record Highlight(long[] route, long[] faults) {
        static void write(Highlight message, FriendlyByteBuf buf) {
            buf.writeLongArray(message.route);
            buf.writeLongArray(message.faults);
        }

        static Highlight read(FriendlyByteBuf buf) {
            return new Highlight(buf.readLongArray(null, LineSurvey.LIMIT), buf.readLongArray(null, LineSurvey.LIMIT));
        }

        static void handle(Highlight message, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> FlowMarks.show(message.route, message.faults));
            ctx.get().setPacketHandled(true);
        }
    }

    public static void monitor(BlockPos pos, int action, String type, int amount) {
        CHANNEL.sendToServer(new Monitor(pos, action, type, amount));
    }

    record Monitor(BlockPos pos, int action, String type, int amount) {
        static void write(Monitor message, FriendlyByteBuf buf) {
            buf.writeBlockPos(message.pos);
            buf.writeByte(message.action);
            buf.writeUtf(message.type, 128);
            buf.writeVarInt(message.amount);
        }

        static Monitor read(FriendlyByteBuf buf) {
            return new Monitor(buf.readBlockPos(), buf.readByte(), buf.readUtf(128), buf.readVarInt());
        }

        static void handle(Monitor message, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player == null || !player.level().isLoaded(message.pos) || player.distanceToSqr(Vec3.atCenterOf(message.pos)) > 100
                        || !(player.level().getBlockEntity(message.pos) instanceof LineMonitorBlockEntity monitor)) {
                    return;
                }
                ResourceLocation id = ResourceLocation.tryParse(message.type);
                net.minecraft.world.entity.EntityType<?> type = id == null || !net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.containsKey(id) ? null : net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getValue(id);
                switch (message.action) {
                    case RANGE -> monitor.nextRange();
                    case LEAD -> monitor.toggleLead();
                    case DOORS -> monitor.toggleDoors();
                    case KEEP -> {
                        if (type != null) monitor.changeKeep(type, Mth.clamp(message.amount, -5, 5));
                    }
                    case HOLD -> {
                        if (type != null) monitor.toggleHeld(type);
                    }
                    case GATE -> {
                        if (type != null) monitor.nextGate(type);
                    }
                    default -> {
                    }
                }
            });
            ctx.get().setPacketHandled(true);
        }
    }

    public static void order(BlockPos pos, int action, int index, int by) {
        CHANNEL.sendToServer(new Order(pos, action, index, by));
    }

    record Order(BlockPos pos, int action, int index, int by) {
        static void write(Order message, FriendlyByteBuf buf) {
            buf.writeBlockPos(message.pos);
            buf.writeByte(message.action);
            buf.writeByte(message.index);
            buf.writeVarInt(message.by);
        }

        static Order read(FriendlyByteBuf buf) {
            return new Order(buf.readBlockPos(), buf.readByte(), buf.readByte(), buf.readVarInt());
        }

        static void handle(Order message, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player == null || !player.level().isLoaded(message.pos) || player.distanceToSqr(Vec3.atCenterOf(message.pos)) > 100
                        || !(player.level().getBlockEntity(message.pos) instanceof LineConsoleBlockEntity console)) {
                    return;
                }
                console.order(player, message.action, message.index, Math.max(-1024, Math.min(1024, message.by)));
            });
            ctx.get().setPacketHandled(true);
        }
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
                    case CLEAR -> console.toggleClearing(player);
                    default -> {
                    }
                }
            });
            ctx.get().setPacketHandled(true);
        }
    }
}
