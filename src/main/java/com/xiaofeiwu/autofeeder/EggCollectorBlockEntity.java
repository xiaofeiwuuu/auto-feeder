package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.Tags;

import java.util.List;

/** Picks the eggs chickens (and other mods' birds) lay off the ground. Has no input; only eggs are taken, other items stay put. */
public class EggCollectorBlockEntity extends MachineBlockEntity {

    public EggCollectorBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.EGG_COLLECTOR_BE.get(), pos, state, 0, BIG_OUT_SLOTS);
    }

    @Override
    public boolean isInputValid(ItemStack stack) {
        return false;
    }

    /** A chicken egg, or whatever another mod's birds lay and tagged as an egg. */
    static boolean isEgg(ItemStack stack) {
        return stack.is(Items.EGG) || stack.is(Tags.Items.EGGS);
    }

    @Override
    protected int intervalTicks() {
        return 40;
    }

    @Override
    protected void work(Level level) {
        AABB box = new AABB(worldPosition).inflate(FeederConfig.MACHINE_RANGE.get());
        int hens = level.getEntitiesOfClass(Chicken.class, box, c -> !c.isBaby()).size();
        setStatus(hens, hens);
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, box, i -> i.isAlive() && isEgg(i.getItem()))) {
            ItemStack stack = e.getItem();
            if (!canOutput(stack.copyWithCount(1))) {
                return;
            }
            ItemStack left = stack.copy();
            for (int i = 0; i < output().getSlots() && !left.isEmpty(); i++) {
                left = output().insertItem(i, left, false);
            }
            playAt(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, SoundEvents.ITEM_PICKUP, 0.4F);
            if (left.isEmpty()) {
                e.discard();
            } else {
                e.setItem(left);
            }
        }
    }

    @Override
    protected void describeInput(List<Component> out) {
        out.add(Component.translatable("info.autofeeder.hens", seen()).withStyle(ChatFormatting.GRAY));
    }

    @Override
    public Component around() {
        return Component.translatable("gui.autofeeder.around_eggs", seen());
    }
}
