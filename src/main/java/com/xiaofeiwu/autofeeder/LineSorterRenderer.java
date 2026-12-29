package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * A sorter at work: the pile crossing its table to the way out it was given, the flap under the roof turned that
 * way, the lamp over that outlet lit (red while the pile waits there), and on the roof the samples of each side,
 * on the side they send things to.
 */
public class LineSorterRenderer implements BlockEntityRenderer<LineSorterBlockEntity> {

    private static final BlockState STEEL = Blocks.IRON_BLOCK.defaultBlockState();

    public LineSorterRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(LineSorterBlockEntity sorter, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        LineBeltRenderer.turn(pose, sorter.facing());
        int way = sorter.way();
        ItemStack pile = sorter.item();
        if (!pile.isEmpty()) {
            float[] at = new float[4];
            int out = way == LineSorterBlockEntity.LEFT ? 1 : way == LineSorterBlockEntity.RIGHT ? 2 : 3;
            LineBeltRenderer.along(LineBeltRenderer.side(sorter.from(), sorter.facing()), out, sorter.shown(partialTick), at);
            LineBeltRenderer.pile(pile, sorter.getLevel(), pose, buffers, at[0], LineBeltRenderer.TOP + at[1], at[2], at[3], light);
        }
        // the flap: hinged at the middle of the back, swung across the table to turn the goods to a side
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(way == LineSorterBlockEntity.LEFT ? 40 : way == LineSorterBlockEntity.RIGHT ? -40 : 0));
        LineRenderer.box(pose, buffers, Blocks.YELLOW_CONCRETE.defaultBlockState(), -0.02, 10.6 / 16, -0.34, 0.02, 12.9 / 16, 0.02, light);
        LineRenderer.box(pose, buffers, STEEL, -0.035, 10.2 / 16, -0.035, 0.035, 13.0 / 16, 0.035, light);
        pose.popPose();
        // the lamp over the outlet in use
        BlockState lit = pile.isEmpty() ? null : (sorter.waiting() || sorter.stopped() ? Blocks.RED_CONCRETE : Blocks.LIME_CONCRETE).defaultBlockState();
        if (lit != null) {
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(way == LineSorterBlockEntity.LEFT ? 90 : way == LineSorterBlockEntity.RIGHT ? -90 : 0));
            LineRenderer.box(pose, buffers, lit, -1.1 / 16, 13.9 / 16, -0.5 - 0.3 / 16, 1.1 / 16, 15.3 / 16, -0.5 + 0.2 / 16, 0xF000F0);
            pose.popPose();
        }
        int roofLight = net.minecraft.client.renderer.LevelRenderer.getLightColor(sorter.getLevel(), sorter.getBlockPos().above());
        for (int side = LineSorterBlockEntity.LEFT; side <= LineSorterBlockEntity.RIGHT; side++) {
            List<Item> samples = sorter.samples(side);
            for (int i = 0; i < samples.size(); i++) {
                pose.pushPose();
                pose.translate(side == LineSorterBlockEntity.LEFT ? 4.3 / 16 : 11.7 / 16, 16.3 / 16, (3.2 + i * 3.2) / 16);
                pose.mulPose(Axis.XP.rotationDegrees(90));
                pose.mulPose(Axis.ZP.rotationDegrees(180));
                pose.scale(0.19F, 0.19F, 0.19F);
                Minecraft.getInstance().getItemRenderer().renderStatic(new ItemStack(samples.get(i)), ItemDisplayContext.GUI, roofLight, OverlayTexture.NO_OVERLAY, pose, buffers, sorter.getLevel(), 0);
                pose.popPose();
            }
        }
        pose.popPose();
    }
}
