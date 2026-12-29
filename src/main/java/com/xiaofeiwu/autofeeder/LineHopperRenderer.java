package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** What lies in a hopper's bowl, and its lamp: off when empty, yellow while something falls in, green with goods going out, red when they cannot. */
public class LineHopperRenderer implements BlockEntityRenderer<LineHopperBlockEntity> {

    public LineHopperRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(LineHopperBlockEntity hopper, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        FlowMarks.drawPorts(hopper, hopper.facing(), pose, buffers);
        LineBeltRenderer.handoff(hopper.transfer(), hopper.getLevel(), partialTick, pose, buffers, light);
        pose.pushPose();
        LineBeltRenderer.turn(pose, hopper.facing());
        int used = hopper.used();
        BlockState lamp = hopper.stuck() || hopper.stopped() && used > 0 ? Blocks.RED_CONCRETE.defaultBlockState()
                : hopper.receiving() ? Blocks.YELLOW_CONCRETE.defaultBlockState() : used > 0 ? Blocks.LIME_CONCRETE.defaultBlockState() : null;
        if (lamp != null) {
            LineRenderer.box(pose, buffers, lamp, 6.9 / 16, 11.4 / 16, 0.1 / 16, 9.1 / 16, 13.6 / 16, 0.5 / 16, 0xF000F0);
        }
        if (!hopper.receiving()) { // what an arm has dropped is still falling: the arm draws it until it lands
            int shown = 0;
            for (int slot = 0; slot < LineHopperBlockEntity.SLOTS && shown < 3; slot++) {
                ItemStack pile = hopper.items().getStackInSlot(slot);
                if (!pile.isEmpty()) {
                    LineBeltRenderer.pile(pile, hopper.getLevel(), pose, buffers, 0.5F + (shown - 1) * 0.12F * (shown % 2 == 0 ? 1 : -1), (10.6F + shown * 1.1F) / 16 + hopper.bounce(partialTick), 0.5F + (shown == 1 ? 0.1F : -0.06F), shown * 1.1F, light);
                    shown++;
                }
            }
        }
        pose.popPose();
    }
}
