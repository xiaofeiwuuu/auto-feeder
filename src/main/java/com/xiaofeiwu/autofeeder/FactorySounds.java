package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** Keep the nearest workshop audible without a separate audio loop for every belt. */
final class FactorySounds {
    private record Zone(int x, int y, int z, SoundEvent event) {}
    private static final Map<Level, Map<Zone, Long>> ACTIVE = new WeakHashMap<>();

    static void play(Level level, BlockPos pos, SoundEvent event, float volume, float pitch, int interval) {
        if (level == null || level.isClientSide || FeederConfig.LINE_VOLUME.get() == 0) return;
        long now = level.getGameTime();
        var zones = ACTIVE.computeIfAbsent(level, l -> new HashMap<>());
        if (zones.size() > 512) zones.values().removeIf(until -> now >= until);
        var key = new Zone(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4, event);
        if (zones.getOrDefault(key, -1L) > now) return;
        zones.put(key, now + interval);
        level.playSound(null, pos, event, SoundSource.BLOCKS, volume * FeederConfig.LINE_VOLUME.get() / 100F, pitch);
    }
}
