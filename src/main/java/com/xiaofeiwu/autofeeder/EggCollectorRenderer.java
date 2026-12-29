package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Eggs in the straw, more of them the more there are in the chest; none when it is empty. */
public class EggCollectorRenderer implements BlockEntityRenderer<EggCollectorBlockEntity> {

    private static final BlockState SHELL = Blocks.SNOW_BLOCK.defaultBlockState();
    /** Where they lie, in sixteenths, for a house facing north: off the middle of each nest, where a hen sits. */
    private static final float[][] EGGS = {
            {25.9F, -6.8F}, {5.85F, -6.4F}, {20.75F, -9.6F},
            {10.7F, -9.85F}, {26.3F, -10.55F}, {5.6F, -10.55F}
    };
    private static final int[] FROM = {1, 8, 16, 32, 64, 128};

    public EggCollectorRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(EggCollectorBlockEntity house, float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight, int packedOverlay) {
        if (house.getLevel() == null || !house.getBlockState().hasProperty(TwoPartBlock.FACING)) {
            return;
        }
        int eggs = house.outputCount();
        if (eggs <= 0) {
            return;
        }
        Direction facing = house.getBlockState().getValue(TwoPartBlock.FACING);
        int light = LevelRenderer.getLightColor(house.getLevel(), house.getBlockPos().relative(facing).above());
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        pose.translate(-0.5, 0, -0.5);
        for (int i = 0; i < EGGS.length && eggs >= FROM[i]; i++) {
            double x = EGGS[i][0], z = EGGS[i][1];
            pose.pushPose();
            pose.translate(x / 16, 3.4 / 16, z / 16);
            pose.mulPose(Axis.ZP.rotationDegrees(i % 2 == 0 ? 9 : -12));
            pose.scale(1 / 16F, 1 / 16F, 1 / 16F);
            LineRenderer.box(pose, buffers, SHELL, -1.32, -0.24, -1.28, 1.32, 1.94, 1.28, light);
            LineRenderer.box(pose, buffers, SHELL, -1.03, 1.94, -1, 1.03, 2.8, 1, light);
            LineRenderer.box(pose, buffers, SHELL, -0.65, 2.8, -0.65, 0.65, 3.28, 0.65, light);
            pose.popPose();
        }
        pose.popPose();
    }
}
