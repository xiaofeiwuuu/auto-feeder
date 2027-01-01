package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Intercept before the block handles a held item as a tool, sample or new batch. */
public final class LineWrench extends Item {
    public LineWrench() { super(new Properties().stacksTo(1)); }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        for (int i = 1; i <= 4; i++)
            lines.add(Component.translatable("info.autofeeder.wrench." + i).withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext ctx) {
        Level level = ctx.getLevel();
        var pos = ctx.getClickedPos();
        var state = level.getBlockState(pos);
        var block = state.getBlock();
        var be = level.getBlockEntity(pos);
        if (!(block instanceof LineConsoleBlock || block instanceof LineBlock || be instanceof Conveyor
                || be instanceof LineFridgeBlockEntity || be instanceof LineTankBlockEntity)) return InteractionResult.PASS;
        if (!(ctx.getPlayer() instanceof ServerPlayer player)) return InteractionResult.SUCCESS;
        if (player.getCooldowns().isOnCooldown(this)) return InteractionResult.CONSUME;
        player.getCooldowns().addCooldown(this, 6);
        ItemStack sample = ctx.getHand() == InteractionHand.MAIN_HAND ? player.getOffhandItem() : player.getMainHandItem();
        if (be instanceof LineFridgeBlockEntity fridge) {
            if (player.isShiftKeyDown() && player.mayBuild() && level.mayInteract(player, pos)) {
                int next = sample.isEmpty() ? switch (fridge.stockLimit()) {
                    case 0 -> 12;
                    case 12 -> 27;
                    case 27 -> 45;
                    case 45 -> 54;
                    default -> 0;
                } : sample.getCount();
                fridge.setStockLimit(next);
            }
            player.displayClientMessage(fridge.stockMessage(), true);
            return InteractionResult.CONSUME;
        }
        if (player.isShiftKeyDown() && (state.hasProperty(LineUnitBlock.FACING) && block instanceof LineUnitBlock || block instanceof LineTankBlock)) {
            if (player.mayBuild() && level.mayInteract(player, pos)) {
                if (block instanceof LineTankBlock) LineTankBlock.turn(level, pos, player);
                else LineUnitBlock.turn(level, pos, player);
            }
            return InteractionResult.CONSUME;
        }
        if (block instanceof LineConsoleBlock)
            be = level.getBlockEntity(LineConsoleBlock.main(state, pos)) instanceof LineConsoleBlockEntity c ? c.motor() : null;
        if (block instanceof LineBlock) be = LineBlock.motorOf(level, pos);
        if (be == null) {
            player.displayClientMessage(Component.translatable("message.autofeeder.line.no_motor"), true);
            return InteractionResult.CONSUME;
        }
        LineSurvey result = LineSurvey.inspect(be, sample);
        LineNet.highlight(player, result);
        var message = Component.translatable("info.autofeeder.route", result.route.size(), result.faults.size());
        if (!result.faults.isEmpty()) {
            var first = result.faults.entrySet().iterator().next();
            message.append(" · ").append(Conveyor.where(first.getKey())).append(" ").append(first.getValue()).withStyle(ChatFormatting.GOLD);
        } else if (result.uncertain) message.append(Component.translatable("info.autofeeder.route_recipe"));
        player.displayClientMessage(message, true);
        return InteractionResult.CONSUME;
    }
}
