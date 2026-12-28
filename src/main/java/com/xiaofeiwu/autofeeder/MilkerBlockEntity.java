package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Milks every adult cow, mooshroom and goat in range into the containers it was given: a bucket makes a bucket of
 * milk, and with Farmer's Delight installed four glass bottles make four bottles of milk (the same amount).
 * Containers are the limit, not the animals.
 */
public class MilkerBlockEntity extends MachineBlockEntity {

    /** Eight stacks: 128 buckets, or 512 bottles. */
    public static final int IN_SLOTS = 8;
    /** Buckets of milk do not stack, so every bucket that fits in needs a slot of its own to come out into. */
    public static final int MILK_OUT_SLOTS = IN_SLOTS * 16;

    private static final ResourceLocation MILK_BOTTLE_ID = new ResourceLocation("farmersdelight", "milk_bottle");

    public MilkerBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.MILKER_BE.get(), pos, state, IN_SLOTS, MILK_OUT_SLOTS);
    }

    /** Stands in for Farmer's Delight's item in the game tests, which run without that mod. */
    @Nullable
    static Item milkBottleForTests;

    /** Farmer's Delight's bottle of milk, or null when that mod is not there: then bottles are not accepted. */
    @Nullable
    static Item milkBottle() {
        if (milkBottleForTests != null) {
            return milkBottleForTests;
        }
        Item item = ForgeRegistries.ITEMS.getValue(MILK_BOTTLE_ID);
        return item == null || item == Items.AIR ? null : item;
    }

    @Override
    protected ItemStack starterTool() {
        return new ItemStack(net.minecraft.world.item.Items.BUCKET);
    }

    @Override
    public boolean isInputValid(ItemStack stack) {
        return stack.is(Items.BUCKET) || (stack.is(Items.GLASS_BOTTLE) && milkBottle() != null);
    }

    /** What one milking turns the container in this slot into; empty when there is nothing usable in it. */
    private ItemStack milkFrom(ItemStack container) {
        if (container.is(Items.BUCKET)) {
            return new ItemStack(Items.MILK_BUCKET);
        }
        Item bottle = milkBottle();
        if (container.is(Items.GLASS_BOTTLE) && bottle != null) {
            return new ItemStack(bottle, Math.min(FeederRules.BOTTLES_PER_BUCKET, container.getCount()));
        }
        return ItemStack.EMPTY;
    }

    @Override
    protected void work(Level level) {
        AABB box = new AABB(worldPosition).inflate(FeederConfig.MACHINE_RANGE.get());
        List<Animal> milkable = level.getEntitiesOfClass(Animal.class, box, a -> !a.isBaby() && (a instanceof Cow || a instanceof Goat));
        setStatus(milkable.size(), milkable.size());
        int budget = FeederConfig.MACHINE_MAX_PER_CYCLE.get();
        for (Animal animal : milkable) {
            if (budget <= 0) {
                break;
            }
            // Any container will do: bottles the machine cannot fill (or whose milk has no room) must not keep
            // the buckets behind them from being used.
            int slot = -1;
            ItemStack milk = ItemStack.EMPTY;
            for (int i = 0; i < input().getSlots() && slot < 0; i++) {
                ItemStack made = milkFrom(input().getStackInSlot(i));
                if (!made.isEmpty() && canOutput(made)) {
                    slot = i;
                    milk = made;
                }
            }
            if (slot < 0) {
                break; // no container, or the output is full: the animals are unharmed anyway
            }
            input().extractItem(slot, milk.getCount(), false);
            outputOrDrop(level, milk);
            playAt(level, animal.getX(), animal.getY(), animal.getZ(), SoundEvents.COW_MILK, 1.0F);
            particlesAt(level, new ItemParticleOption(ParticleTypes.ITEM, milk), animal.getX(), animal.getY() + animal.getBbHeight() * 0.5, animal.getZ(), 6, 0.2);
            budget--;
        }
    }

    @Override
    protected void describeInput(List<Component> out) {
        int buckets = inputCount(Items.BUCKET);
        int bottles = inputCount(Items.GLASS_BOTTLE);
        if (buckets + bottles == 0) {
            out.add(missing());
        }
        if (buckets > 0) {
            out.add(Component.translatable("info.autofeeder.buckets", buckets));
        }
        if (bottles > 0) {
            out.add(Component.translatable("info.autofeeder.bottles", bottles));
        }
        out.add(Component.translatable("info.autofeeder.milkable", seen()).withStyle(ChatFormatting.GRAY));
    }

    @Override
    public Component around() {
        return Component.translatable("gui.autofeeder.around_milker", seen());
    }

    @Override
    public Component missing() {
        if (inputCount() > 0) {
            return null;
        }
        return Component.translatable(milkBottle() != null ? "info.autofeeder.no_bucket_or_bottle" : "info.autofeeder.no_bucket")
                .withStyle(ChatFormatting.RED);
    }
}
