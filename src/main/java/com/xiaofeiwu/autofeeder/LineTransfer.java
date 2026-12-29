package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** The last successful hand-off, sent only in client updates. No inventory is stored here. */
@Mod.EventBusSubscriber(modid = AutoFeederMod.MODID)
public final class LineTransfer {
    static final int TICKS = 10;
    private static final Map<ServerLevel, Map<BlockPos, Long>> LIDS = new WeakHashMap<>();
    private long start = -100;
    private Direction way = Direction.NORTH;
    private int height;
    private ItemStack icon = ItemStack.EMPTY;

    static void open(ServerLevel level, BlockPos pos, int ticks) {
        Map<BlockPos, Long> lids = LIDS.computeIfAbsent(level, unused -> new HashMap<>());
        if (!lids.containsKey(pos)) level.blockEvent(pos, level.getBlockState(pos).getBlock(), 1, 1);
        lids.merge(pos.immutable(), level.getGameTime() + ticks, Math::max);
    }

    @SubscribeEvent
    public static void closeLids(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        var lids = LIDS.get(level);
        if (lids == null) return;
        lids.entrySet().removeIf(entry -> {
            if (level.getGameTime() < entry.getValue()) return false;
            BlockPos pos = entry.getKey();
            if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof ChestBlockEntity chest
                    && ChestBlockEntity.getOpenCount(level, pos) == 0) {
                level.blockEvent(pos, chest.getBlockState().getBlock(), 1, 0);
            }
            return true;
        });
        if (lids.isEmpty()) LIDS.remove(level);
    }

    static void received(Level level, BlockPos from, Direction way, BlockEntity target, ItemStack stack) {
        if (!(level instanceof ServerLevel server) || !way.getAxis().isHorizontal()) return;
        if (target instanceof ChestBlockEntity) open(server, target.getBlockPos(), TICKS + 4);
        else if (target instanceof TrashCanBlockEntity can) can.openForDelivery(TICKS + 4);
        else return;
        if (!(level.getBlockEntity(from) instanceof Conveyor source)) return;
        LineTransfer flight = source.transfer();
        flight.start = level.getGameTime();
        flight.way = way;
        flight.height = target.getBlockPos().getY() - from.getY();
        flight.icon = new ItemStack(stack.getItem());
    }

    float fraction(Level level, float partial) {
        return level == null ? 1 : (level.getGameTime() - start + partial) / TICKS;
    }

    ItemStack icon() { return icon; }
    int height() { return height; }
    Direction way() { return way; }

    CompoundTag update(CompoundTag tag, Level level) {
        if (!icon.isEmpty() && fraction(level, 0) < 1) {
            tag.putLong("FlightStart", start);
            tag.putInt("FlightSide", way.get2DDataValue());
            tag.putInt("FlightY", height);
            tag.put("FlightIcon", icon.save(new CompoundTag()));
        }
        return tag;
    }

    void read(CompoundTag tag) {
        if (!tag.contains("FlightIcon")) {
            icon = ItemStack.EMPTY;
            return;
        }
        start = tag.getLong("FlightStart");
        way = Direction.from2DDataValue(tag.getInt("FlightSide"));
        height = tag.getInt("FlightY");
        icon = ItemStack.of(tag.getCompound("FlightIcon"));
    }
}
