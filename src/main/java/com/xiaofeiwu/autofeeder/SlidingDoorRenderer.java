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
 * Draws the two glass leaves of a sliding door, sliding. Each is a clear glass block squashed to a thin sheet. The
 * rest of the door (header, fixed panes) is the normal block model. Client only.
 *
 * Everything is in pixels of a door facing north, measured from the bottom-left block's corner: x along the door,
 * z the depth. The leaves meet exactly in the middle and run right behind the fixed panes, so there is no crack.
 */
public class SlidingDoorRenderer implements BlockEntityRenderer<SlidingDoorBlockEntity> {

    private static final BlockState GLASS = Blocks.GLASS.defaultBlockState();
    private static final BlockState HANDLE = Blocks.IRON_BLOCK.defaultBlockState();
    private static final float TRAVEL_SECONDS = 0.7F;
    private static final double TRAVEL_PX = 15.5;
    private static final double LEAF_WIDTH = 16.5, LEAF_DEPTH = 1.2, LEAF_Z = 9.2;
    private static final double LEFT_CLOSED = 15.5, RIGHT_CLOSED = 32.0;   // the leaves butt at x = 32, and overlap the fixed panes by half a pixel
    private static final double HEADER = 2.5;

    private final BlockRenderDispatcher blocks;

    public SlidingDoorRenderer(BlockEntityRendererProvider.Context context) {
        this.blocks = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(SlidingDoorBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof SlidingDoorBlock door)) {
            return;
        }
        float open = DoorAnimation.ease(be.animation.advance(state.getValue(SlidingDoorBlock.OPEN) ? 1.0F : 0.0F, 1.0F / TRAVEL_SECONDS));
        double slide = TRAVEL_PX * open;
        double leafHeight = door.height() * 16.0 - HEADER;

        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-FisherRenderer.modelRotation(state.getValue(SlidingDoorBlock.FACING))));
        pose.translate(-0.5, -0.5, -0.5);
        leaf(pose, buffers, light, overlay, LEFT_CLOSED - slide, 30.9 - slide, leafHeight);
        leaf(pose, buffers, light, overlay, RIGHT_CLOSED + slide, 32.1 + slide, leafHeight);
        pose.popPose();
    }

    private void leaf(PoseStack pose, MultiBufferSource buffers, int light, int overlay, double x, double handleX, double height) {
        pose.pushPose();
        pose.translate(x / 16.0, 0, LEAF_Z / 16.0);
        pose.scale((float) (LEAF_WIDTH / 16.0), (float) (height / 16.0), (float) (LEAF_DEPTH / 16.0));
        blocks.renderSingleBlock(GLASS, pose, buffers, light, overlay);
        pose.popPose();
        // a slim handle strip on the leaf's inner edge, a little below the middle
        pose.pushPose();
        pose.translate(handleX / 16.0, height * 0.34 / 16.0, (LEAF_Z - 0.4) / 16.0);
        pose.scale(0.8F / 16.0F, 12.0F / 16.0F, 2.0F / 16.0F);
        blocks.renderSingleBlock(HANDLE, pose, buffers, light, overlay);
        pose.popPose();
    }
}
