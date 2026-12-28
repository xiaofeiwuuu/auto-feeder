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
 * Draws the claw: a bridge across the rails, a trolley on it, a cable, and a head with three prongs that close. All of
 * them are vanilla blocks squashed to the right size. The pose comes from the block entity; everything here is in
 * blocks, in the machine's own frame measured from the bottom-front-left block (see {@link ClawGeometry}). Client only.
 */
public class ClawMachineRenderer implements BlockEntityRenderer<ClawMachineBlockEntity> {

    private static final BlockState IRON = Blocks.IRON_BLOCK.defaultBlockState();
    private static final BlockState HEAD = Blocks.RED_CONCRETE.defaultBlockState();
    private static final BlockState CHAIN = Blocks.CHAIN.defaultBlockState();
    private static final BlockState PRONG = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();

    private static final double CEILING = ClawGeometry.CEILING;
    private static final double HEAD_SIZE = 0.2;
    private static final double PRONG_LENGTH = 0.34, PRONG_WIDTH = 0.07;
    private static final double OPEN_RADIUS = 0.2, CLOSED_RADIUS = 0.035;

    private final BlockRenderDispatcher blocks;

    public ClawMachineRenderer(BlockEntityRendererProvider.Context context) {
        this.blocks = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(ClawMachineBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!state.is(ModRegistry.CLAW_MACHINE.get())) {
            return;
        }
        float[] p = be.shownPose();
        double x = p[0], z = p[1] - (ClawGeometry.DEPTH - 1);   // the origin block covers z DEPTH-1..DEPTH of the machine's frame
        double drop = p[2], grip = p[3];
        double headY = CEILING - drop;

        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-FisherRenderer.modelRotation(state.getValue(ClawMachineBlock.FACING))));
        pose.translate(-0.5, -0.5, -0.5);

        box(pose, buffers, IRON, 0.18, CEILING - 0.09, z - 0.045, ClawGeometry.WIDTH - 0.18, CEILING - 0.005, z + 0.045, light, overlay);           // the bridge
        box(pose, buffers, IRON, x - 0.13, CEILING - 0.2, z - 0.13, x + 0.13, CEILING - 0.005, z + 0.13, light, overlay);        // the trolley
        double cableTop = CEILING - 0.2, cableBottom = headY + HEAD_SIZE;
        if (cableTop > cableBottom) {
            box(pose, buffers, CHAIN, x - 0.08, cableBottom, z - 0.08, x + 0.08, cableTop, z + 0.08, light, overlay);            // the cable
        }
        box(pose, buffers, HEAD, x - HEAD_SIZE / 2, headY, z - HEAD_SIZE / 2, x + HEAD_SIZE / 2, headY + HEAD_SIZE, z + HEAD_SIZE / 2, light, overlay);

        double radius = OPEN_RADIUS + (CLOSED_RADIUS - OPEN_RADIUS) * grip;
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            pose.translate(x, headY, z);
            pose.mulPose(Axis.YP.rotationDegrees(i * 120.0F));
            // each prong leans in as the claw closes
            pose.mulPose(Axis.ZP.rotationDegrees((float) (18.0 * (1.0 - grip))));
            box(pose, buffers, PRONG, radius - PRONG_WIDTH / 2, -PRONG_LENGTH, -PRONG_WIDTH / 2, radius + PRONG_WIDTH / 2, 0.0, PRONG_WIDTH / 2, light, overlay);
            pose.popPose();
        }
        pose.popPose();
    }

    private void box(PoseStack pose, MultiBufferSource buffers, BlockState block, double x0, double y0, double z0, double x1, double y1, double z1,
                     int light, int overlay) {
        pose.pushPose();
        pose.translate(x0, y0, z0);
        pose.scale((float) (x1 - x0), (float) (y1 - y0), (float) (z1 - z0));
        blocks.renderSingleBlock(block, pose, buffers, light, overlay);
        pose.popPose();
    }
}
