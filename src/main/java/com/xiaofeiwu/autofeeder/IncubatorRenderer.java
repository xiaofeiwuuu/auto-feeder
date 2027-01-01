package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The eggs on the straw of an incubator, one for each that is kept warm, and its lamp; an egg about to hatch rocks. */
public class IncubatorRenderer implements BlockEntityRenderer<IncubatorBlockEntity> {

    private static final BlockState SHELL = Blocks.SNOW_BLOCK.defaultBlockState();
    private static final BlockState LAMP = Blocks.YELLOW_CONCRETE.defaultBlockState();
    /**
     * Where they stand, in sixteenths from the corner of the cell that holds the entity, for a machine whose front
     * is north, and how each is turned.
     */
    private static final float[][] EGGS = {
            {-10.5F, 5.5F, 12}, {11.2F, 6.2F, -20}, {-3.5F, 6.8F, -8}, {4.3F, 5.1F, 25},
            {-9.2F, 21.5F, 30}, {10.1F, 22.4F, -14}, {-2.8F, 20.6F, 6}, {3.6F, 23.3F, -26}};

    public IncubatorRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(IncubatorBlockEntity incubator, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (incubator.getLevel() == null || incubator.warming() == 0) {
            return;
        }
        float time = incubator.getLevel().getGameTime() + partialTick;
        pose.pushPose();
        LineBeltRenderer.turn(pose, incubator.facing());
        // the lamp in the middle of the roof, lit while it works
        LineRenderer.box(pose, buffers, LAMP, -4.4 / 16, 15.25 / 16, 11.6 / 16, 4.4 / 16, 16.1 / 16, 20.4 / 16, 0xF000F0);
        for (int i = 0; i < IncubatorBlockEntity.TRAYS; i++) {
            if (!incubator.warming(i)) {
                continue;
            }
            float done = incubator.progress(i, partialTick);
            // the last tenth of the time it rocks, harder and harder; one that is only waiting to be let out keeps still
            float rock = done > 0.9F && done < 1 ? (float) Math.sin(time * 0.9F + i * 1.7F) * 14 * (done - 0.9F) * 10 : 0;
            pose.pushPose();
            pose.translate(EGGS[i][0] / 16, 4.7 / 16, EGGS[i][1] / 16);
            pose.mulPose(Axis.YP.rotationDegrees(EGGS[i][2]));
            pose.mulPose(Axis.ZP.rotationDegrees(rock));
            pose.scale(1 / 16F, 1 / 16F, 1 / 16F);
            LineRenderer.box(pose, buffers, SHELL, -1.32, -0.24, -1.28, 1.32, 1.94, 1.28, light);
            LineRenderer.box(pose, buffers, SHELL, -1.03, 1.94, -1, 1.03, 2.8, 1, light);
            LineRenderer.box(pose, buffers, SHELL, -0.65, 2.8, -0.65, 0.65, 3.28, 0.65, light);
            pose.popPose();
        }
        pose.popPose();
    }
}
