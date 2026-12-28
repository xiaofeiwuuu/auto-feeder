package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.IForgeShearable;
import net.minecraftforge.common.ToolActions;

import java.util.List;

/**
 * Shears sheep, mooshrooms and any modded animal that is shearable. Wears the shears down like a player would, and
 * goes on with the next pair when one breaks.
 */
public class ShearerBlockEntity extends MachineBlockEntity {

    /** Shears do not stack, so this is how many pairs fit. */
    public static final int IN_SLOTS = 32;

    // Only asks animals whether they have wool to give while the machine itself has no shears to ask with.
    private static final ItemStack PROBE = new ItemStack(Items.SHEARS);

    public ShearerBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.SHEARER_BE.get(), pos, state, IN_SLOTS, BIG_OUT_SLOTS);
    }

    @Override
    protected ItemStack starterTool() {
        return new ItemStack(net.minecraft.world.item.Items.SHEARS);
    }

    @Override
    public boolean isInputValid(ItemStack stack) {
        return stack.canPerformAction(ToolActions.SHEARS_HARVEST);
    }

    @Override
    protected void work(Level level) {
        AABB box = new AABB(worldPosition).inflate(FeederConfig.MACHINE_RANGE.get());
        List<Animal> animals = level.getEntitiesOfClass(Animal.class, box, a -> a instanceof IForgeShearable);
        int woolly = 0;
        int budget = FeederConfig.MACHINE_MAX_PER_CYCLE.get();
        for (Animal animal : animals) {
            IForgeShearable target = (IForgeShearable) animal;
            int slot = firstInputSlot();
            ItemStack shears = slot < 0 ? PROBE : input().getStackInSlot(slot);
            if (!target.isShearable(shears, level, animal.blockPosition())) {
                continue;
            }
            woolly++;
            if (slot < 0 || budget <= 0 || !hasFreeOutputSlot()) {
                // Nothing to cut with, enough for this round, or nowhere to put the wool: the sheep keeps it rather
                // than the machine throwing it on the ground. Still counted, for the display.
                continue;
            }
            int fortune = shears.getEnchantmentLevel(Enchantments.BLOCK_FORTUNE);
            for (ItemStack drop : target.onSheared(null, shears, level, animal.blockPosition(), fortune)) {
                outputOrDrop(level, drop);
            }
            playAt(level, animal.getX(), animal.getY(), animal.getZ(), SoundEvents.SHEEP_SHEAR, 1.0F);
            particlesAt(level, ParticleTypes.CLOUD, animal.getX(), animal.getY() + animal.getBbHeight() * 0.6, animal.getZ(), 6, 0.25);
            if (shears.hurt(1, level.random, null)) {
                shears.shrink(1);
                playAt(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, SoundEvents.ITEM_BREAK, 0.8F);
            }
            input().setStackInSlot(slot, shears);
            woolly--; // this one is done
            budget--;
        }
        setStatus(animals.size(), woolly);
    }

    @Override
    protected void describeInput(List<Component> out) {
        if (inputCount() == 0) {
            out.add(missing());
        } else {
            describeTool(out, "info.autofeeder.shears");
        }
        out.add(Component.translatable("info.autofeeder.shearable", seen(), ready()).withStyle(ChatFormatting.GRAY));
    }

    @Override
    public Component around() {
        return Component.translatable("gui.autofeeder.around_shearer", seen(), ready());
    }

    @Override
    public Component missing() {
        return inputCount() > 0 ? null : Component.translatable("info.autofeeder.no_shears").withStyle(ChatFormatting.RED);
    }
}
