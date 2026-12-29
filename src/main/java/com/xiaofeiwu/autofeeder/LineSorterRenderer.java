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
        FlowMarks.drawPorts(sorter, sorter.facing(), pose, buffers);
        LineBeltRenderer.handoff(sorter.transfer(), sorter.getLevel(), partialTick, pose, buffers, light);
        pose.pushPose();
        LineBeltRenderer.turn(pose, sorter.facing());
        int way = sorter.way();
        ItemStack pile = sorter.item();
        if (!pile.isEmpty()) {
            float[] at = new float[4];
            int out = way == LineSorterBlockEntity.LEFT ? 1 : way == LineSorterBlockEntity.RIGHT ? 2 : 3;
            LineBeltRenderer.along(LineBeltRenderer.side(sorter.from(), sorter.facing()), out, sorter.shown(partialTick), at);
            if (sorter.waiting()) {
                at[0] = Math.max(0.22F, Math.min(0.78F, at[0]));
                at[2] = Math.max(0.22F, at[2]);
            }
            LineBeltRenderer.pile(pile, sorter.getLevel(), pose, buffers, at[0], LineBeltRenderer.TOP + at[1], at[2], at[3], light);
        }
        // the flap: hinged at the middle of the back, swung across the table to turn the goods to a side
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        float t = sorter.shown(partialTick);
        float sweep = pile.isEmpty() ? 0 : sorter.waiting() ? 1 : Math.min(1, Math.min(t * 4, (1 - t) * 4));
        sweep = sweep * sweep * (3 - 2 * sweep);
        pose.mulPose(Axis.YP.rotationDegrees(sweep * (way == LineSorterBlockEntity.LEFT ? 57 : way == LineSorterBlockEntity.RIGHT ? -57 : 0)));
        LineRenderer.box(pose, buffers, Blocks.YELLOW_CONCRETE.defaultBlockState(), -0.02, 10.6 / 16, -0.34, 0.02, 12.9 / 16, 0.02, light);
        LineRenderer.box(pose, buffers, STEEL, -0.035, 10.2 / 16, -0.035, 0.035, 13.0 / 16, 0.035, light);
        pose.popPose();
        // the lamp over the outlet in use
        BlockState lit = pile.isEmpty() ? null : (sorter.waiting() || sorter.stopped() ? Blocks.RED_CONCRETE : Blocks.LIME_CONCRETE).defaultBlockState();
        if (lit != null) {
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(way == LineSorterBlockEntity.LEFT ? 90 : way == LineSorterBlockEntity.RIGHT ? -90 : 0));
            if (sorter.waiting()) {
                LineRenderer.box(pose, buffers, STEEL, -0.34, 0.50, -0.49, 0.34, 0.63, -0.44, light);
                LineRenderer.box(pose, buffers, lit, -0.21, 0.52, -0.495, 0.21, 0.61, -0.49, 0xF000F0);
            }
            LineRenderer.box(pose, buffers, lit, -1.1 / 16, 13.9 / 16, -0.5 - 0.3 / 16, 1.1 / 16, 15.3 / 16, -0.5 + 0.2 / 16, 0xF000F0);
            pose.popPose();
        }
        int roofLight = net.minecraft.client.renderer.LevelRenderer.getLightColor(sorter.getLevel(), sorter.getBlockPos().above());
        for (int side = LineSorterBlockEntity.LEFT; side <= LineSorterBlockEntity.RIGHT; side++) {
            List<Item> samples = sorter.samples(side);
            Item category = switch (sorter.filter(side)) {
                case FOOD -> net.minecraft.world.item.Items.APPLE;
                case MEAT -> net.minecraft.world.item.Items.COOKED_BEEF;
                case LEATHER -> net.minecraft.world.item.Items.LEATHER;
                case BONE -> net.minecraft.world.item.Items.BONE;
                case NONE -> null;
            };
            if (category != null) {
                pose.pushPose();
                pose.translate(side == 0 ? 4.2 / 16 : 11.8 / 16, 16.51 / 16, 3.1 / 16);
                LineRenderer.box(pose, buffers, Blocks.CYAN_CONCRETE.defaultBlockState(), -.14, -.023, -.106, .14, 0, .106, light);
                pose.translate(0, .01, 0);
                pose.mulPose(Axis.XP.rotationDegrees(90));
                pose.scale(.18F, .18F, .18F);
                Minecraft.getInstance().getItemRenderer().renderStatic(new ItemStack(category), ItemDisplayContext.GUI, roofLight, OverlayTexture.NO_OVERLAY, pose, buffers, sorter.getLevel(), 0);
                pose.popPose();
            }
            for (int i = 0; i < samples.size(); i++) {
                pose.pushPose();
                pose.translate(side == LineSorterBlockEntity.LEFT ? 4.3 / 16 : 11.7 / 16, 16.4 / 16, (category == null ? 3.2 + i * 3.2 : 6.1 + i * 2.4) / 16);
                pose.mulPose(Axis.XP.rotationDegrees(90));
                pose.mulPose(Axis.ZP.rotationDegrees(180));
                float size = category == null ? 0.19F : 0.145F;
                pose.scale(size, size, size);
                Minecraft.getInstance().getItemRenderer().renderStatic(new ItemStack(samples.get(i)), ItemDisplayContext.GUI, roofLight, OverlayTexture.NO_OVERLAY, pose, buffers, sorter.getLevel(), 0);
                pose.popPose();
            }
        }
        pose.popPose();
    }
}
