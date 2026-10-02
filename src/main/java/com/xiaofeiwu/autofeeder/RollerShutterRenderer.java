package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws the curtain of a roller shutter door, rolling up and down. It is a stack of one-block tiles of slats (a block
 * state that is never placed, STAGE 4, has that model) stretched across the width, with a heavy bar along the bottom.
 * Client only.
 */
public class RollerShutterRenderer implements BlockEntityRenderer<RollerShutterBlockEntity> {

    private static final double HOUSING_BOTTOM = 38.0;
    private static final double X0 = 1.5, WIDTH = 45.0;      // between the guide rails
    private static final float PX_PER_SECOND = 90.0F;         // about 0.45 s from the floor to the housing

    private final BlockRenderDispatcher blocks;

    public RollerShutterRenderer(BlockEntityRendererProvider.Context context) {
        this.blocks = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(RollerShutterBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!state.is(ModRegistry.ROLLER_SHUTTER.get())) {
            return;
        }
        double target = RollerShutterBlock.bottomOf(state.getValue(RollerShutterBlock.STAGE));
        double bottom = be.animation.advance((float) target, PX_PER_SECOND);
        if (bottom >= HOUSING_BOTTOM - 0.01) {
            return; // rolled all the way up: it is inside the housing
        }
        BlockState tile = ModRegistry.ROLLER_SHUTTER.get().defaultBlockState().setValue(RollerShutterBlock.STAGE, 4)
                .setValue(RollerShutterBlock.INDEX, 1).setValue(RollerShutterBlock.TIER, 1);

        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-FisherRenderer.modelRotation(state.getValue(RollerShutterBlock.FACING))));
        pose.translate(-0.5, -0.5, -0.5);
        // Tiles are hung from the housing downwards, so the slats stay in place and only the bottom one is cut short.
        for (double top = HOUSING_BOTTOM; top > bottom + 1.0e-3; top -= 16.0) {
            double lo = Math.max(bottom, top - 16.0);
            pose.pushPose();
            pose.translate(X0 / 16.0, lo / 16.0, 0);
            pose.scale((float) (WIDTH / 16.0), (float) ((top - lo) / 16.0), 1.0F);
            blocks.renderSingleBlock(tile, pose, buffers, light, overlay);
            pose.popPose();
        }
        // the heavy bottom bar
        pose.pushPose();
        pose.translate(X0 / 16.0, bottom / 16.0, 6.3 / 16.0);
        pose.scale((float) (WIDTH / 16.0), 1.6F / 16.0F, 3.4F / 16.0F);
        blocks.renderSingleBlock(Blocks.IRON_BLOCK.defaultBlockState(), pose, buffers, light, overlay);
        pose.popPose();
        pose.popPose();
    }
}
