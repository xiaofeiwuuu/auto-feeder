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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Milks adult cows, mooshrooms and goats, one at a time, on its stand, into the containers it was given: a bucket
 * makes a bucket of milk, and with Farmer's Delight installed four glass bottles make four bottles of milk (the same
 * amount). An animal that was milked is not milked again for a while, by any milker.
 */
public class MilkerBlockEntity extends StandBlockEntity {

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

    /** On the animal: the game time it was last milked by a machine. */
    public static final String MILKED = "autofeeder_milked";

    @Override
    protected boolean isKind(Animal animal) {
        return !animal.isBaby() && (animal instanceof Cow || animal instanceof Goat);
    }

    @Override
    protected boolean wants(Animal animal) {
        if (!isKind(animal)) {
            return false;
        }
        CompoundTag data = animal.getPersistentData();
        long now = animal.level().getGameTime(), milked = data.getLong(MILKED);
        // a time in the future is a world whose clock was set back: do not make the cow wait for it
        return !data.contains(MILKED) || milked > now || now - milked >= FeederConfig.MILK_COOLDOWN_SECONDS.get() * 20L;
    }

    /** The first container that can be filled and whose milk has room; bottles the machine cannot fill must not keep the buckets behind them from being used. */
    private int usableSlot() {
        for (int i = 0; i < input().getSlots(); i++) {
            ItemStack made = milkFrom(input().getStackInSlot(i));
            if (!made.isEmpty() && canOutput(made)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected boolean canServe() {
        return usableSlot() >= 0;
    }

    @Override
    protected void working(ServerLevel level, Animal animal, long t) {
        if (t % 20 == 0) {
            playAt(level, animal.getX(), animal.getY(), animal.getZ(), SoundEvents.COW_MILK, 0.6F);
        }
    }

    @Override
    protected void serve(ServerLevel level, Animal animal) {
        int slot = usableSlot();
        ItemStack milk = milkFrom(input().getStackInSlot(slot));
        input().extractItem(slot, milk.getCount(), false);
        outputOrDrop(level, milk);
        animal.getPersistentData().putLong(MILKED, level.getGameTime());
        playAt(level, animal.getX(), animal.getY(), animal.getZ(), SoundEvents.COW_MILK, 1.0F);
        particlesAt(level, new ItemParticleOption(ParticleTypes.ITEM, milk), animal.getX(), animal.getY() + animal.getBbHeight() * 0.5, animal.getZ(), 6, 0.2);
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
        describeStand(out, "milking");
        out.add(Component.translatable("info.autofeeder.milkable", seen(), ready()).withStyle(ChatFormatting.GRAY));
    }

    @Override
    public Component around() {
        return Component.translatable("gui.autofeeder.around_milker", seen(), ready());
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
