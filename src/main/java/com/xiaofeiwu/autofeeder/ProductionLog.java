package com.xiaofeiwu.autofeeder;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/** Per motor, per Minecraft day. Count a cut once, before delivery (which may be retried). */
final class ProductionLog {
    private long day = -1;
    private int animals, meat, blood;

    void today(long time) {
        long date = Math.floorDiv(time, 24000L);
        if (date != day) {
            day = date;
            animals = meat = blood = 0;
        }
    }

    void processed() { animals++; }

    void produced(ItemStack stack) {
        var id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null) return;
        int count = stack.getCount();
        switch (id.toString()) {
            case "butchercraft:blood_fluid_bucket" -> blood += 1000 * count;
            case "butchercraft:blood_bottle", "butchercraft:blood_fluid_bottle" -> blood += 250 * count;
            default -> {
                if (LineSorterBlockEntity.Filter.MEAT.matches(stack)) meat += count;
            }
        }
    }

    Component row() {
        return Component.translatable("report.autofeeder.today", animals, meat, blood);
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Day", day);
        tag.putInt("Animals", animals);
        tag.putInt("Meat", meat);
        tag.putInt("Blood", blood);
        return tag;
    }

    void load(CompoundTag tag) {
        day = tag.getLong("Day");
        animals = tag.getInt("Animals");
        meat = tag.getInt("Meat");
        blood = tag.getInt("Blood");
    }
}
