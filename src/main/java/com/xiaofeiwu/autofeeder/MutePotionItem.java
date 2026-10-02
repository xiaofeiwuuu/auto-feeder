package com.xiaofeiwu.autofeeder;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Potion of Silence. It uses vanilla's own "silent" flag on an entity, which stops all the sounds that entity makes
 * (ambient, hurt, death, steps), is saved with it and reaches every client without them needing the mod.
 * <ul>
 *   <li>Right-click a creature: it falls silent (uses one potion).</li>
 *   <li>Sneak + right-click a creature: its voice is back (costs nothing).</li>
 *   <li>Drink it (hold right-click on nothing): every creature around you falls silent (uses one potion).</li>
 * </ul>
 * Players are never affected.
 */
public class MutePotionItem extends Item {

    private static final int DRINK_TICKS = 32;
    private static final int MAX_PARTICLE_PUFFS = 30;

    public MutePotionItem(Properties properties) {
        super(properties);
    }

    // ---- on one creature ------------------------------------------------------------------------

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (target instanceof Player) {
            return InteractionResult.PASS;
        }
        Level level = player.level();
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player.isShiftKeyDown()) {
            if (target.isSilent()) {
                target.setSilent(false);
                say(player, "message.autofeeder.mute_restored", target);
            } else {
                say(player, "message.autofeeder.mute_not_silent", target);
            }
            return InteractionResult.CONSUME;
        }
        if (target.isSilent()) {
            say(player, "message.autofeeder.mute_already", target);
            return InteractionResult.CONSUME;
        }
        target.setSilent(true);
        puff(level, target);
        say(player, "message.autofeeder.mute_done", target);
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
            giveBottle(player, stack, hand);
        }
        return InteractionResult.CONSUME;
    }

    private static void say(Player player, String key, LivingEntity target) {
        player.displayClientMessage(Component.translatable(key, target.getDisplayName()), true);
    }

    private static void puff(Level level, LivingEntity target) {
        if (level instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.POOF, target.getX(), target.getY() + target.getBbHeight() * 0.8, target.getZ(), 4, 0.15, 0.1, 0.15, 0.01);
        }
    }

    /** The empty bottle goes back to the hand if it is now free, otherwise into the inventory. */
    private static void giveBottle(Player player, ItemStack stack, InteractionHand hand) {
        ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
        if (stack.isEmpty()) {
            player.setItemInHand(hand, bottle);
        } else if (!player.getInventory().add(bottle)) {
            player.drop(bottle, false);
        }
    }

    // ---- drinking it: everything around -----------------------------------------------------------

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.DRINK;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return DRINK_TICKS;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (!(entity instanceof Player player)) {
            return stack;
        }
        if (!level.isClientSide) {
            int radius = FeederConfig.MUTE_RADIUS.get();
            List<LivingEntity> around = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius),
                    e -> e != player && !(e instanceof Player) && !e.isSilent());
            int puffs = 0;
            for (LivingEntity e : around) {
                e.setSilent(true);
                if (puffs++ < MAX_PARTICLE_PUFFS) {
                    puff(level, e);
                }
            }
            player.displayClientMessage(Component.translatable("message.autofeeder.mute_area", around.size(), radius), true);
        }
        if (player.getAbilities().instabuild) {
            return stack;
        }
        stack.shrink(1);
        if (stack.isEmpty()) {
            return new ItemStack(Items.GLASS_BOTTLE);
        }
        ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
        if (!player.getInventory().add(bottle)) {
            player.drop(bottle, false);
        }
        return stack;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true; // shimmers like a potion
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.autofeeder.mute_potion.tip1"));
        tooltip.add(Component.translatable("item.autofeeder.mute_potion.tip2"));
        tooltip.add(Component.translatable("item.autofeeder.mute_potion.tip3"));
    }
}
