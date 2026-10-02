package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws the fisher's spinning gear on its front panel. It is a thin plate of iron bars, scaled down and turned
 * round the axis that points out of the panel; it turns while the machine is really fishing (a rod is loaded, there is
 * water and room for the catch) and stands still otherwise.
 * Client only (see {@link ClientSetup}).
 */
public class FisherRenderer implements BlockEntityRenderer<FisherBlockEntity> {

    // A pane running east-west is a flat plate facing north-south: turned about that axis it spins like a fan.
    private static final BlockState PLATE = Blocks.IRON_BARS.defaultBlockState()
            .setValue(IronBarsBlock.EAST, true).setValue(IronBarsBlock.WEST, true);
    private static final float DEGREES_PER_TICK = 9.0F;
    private static final float SIZE = 0.375F; // 6 px of the 16 px plate

    // Where the gear sits, in pixels of the machine's own block (facing north): centre of the front panel.
    private static final double GEAR_X = 8.0, GEAR_Y = 9.0, GEAR_Z = 1.5;

    private final BlockRenderDispatcher blocks;

    public FisherRenderer(BlockEntityRendererProvider.Context context) {
        this.blocks = context.getBlockRenderDispatcher();
    }

    /** How the block state turns the model for each way the machine faces (see the blockstate file). */
    static int modelRotation(Direction facing) {
        return switch (facing) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }

    @Override
    public void render(FisherBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!state.hasProperty(FisherBlock.HAS_ROD) || be.getLevel() == null) {
            return;
        }
        float angle = be.isWorking() ? ((be.getLevel().getGameTime() + partialTick) * DEGREES_PER_TICK) % 360.0F : 0.0F;
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        // The blockstate turns the model clockwise seen from above; a pose rotation about +Y is counter-clockwise.
        pose.mulPose(Axis.YP.rotationDegrees(-modelRotation(state.getValue(TwoPartBlock.FACING))));
        pose.translate(GEAR_X / 16.0 - 0.5, GEAR_Y / 16.0 - 0.5, GEAR_Z / 16.0 - 0.5);
        pose.mulPose(Axis.ZP.rotationDegrees(angle));
        pose.scale(SIZE, SIZE, SIZE);
        pose.translate(-0.5, -0.5, -0.5);
        blocks.renderSingleBlock(PLATE, pose, buffers, light, overlay);
        pose.popPose();
    }
}
