package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Brass flywheel on the fisher's water-facing panel. Only turns while it can actually fish. */
public class FisherRenderer implements BlockEntityRenderer<FisherBlockEntity> {

    private static final BlockState BRASS = Blocks.GOLD_BLOCK.defaultBlockState();
    private static final BlockState HUB = Blocks.NETHERITE_BLOCK.defaultBlockState();
    private static final BlockState PIN = Blocks.IRON_BLOCK.defaultBlockState();
    private static final int REVOLUTION_TICKS = 90;

    // Where the gear sits, in pixels of the machine's own block (facing north): centre of the front panel.
    private static final double GEAR_X = 8.0, GEAR_Y = 9.0, GEAR_Z = 1.5;

    public FisherRenderer(BlockEntityRendererProvider.Context context) {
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
        float angle = be.isWorking()
                ? (be.getLevel().getGameTime() % REVOLUTION_TICKS + partialTick) * (360F / REVOLUTION_TICKS)
                : 0;
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        // The blockstate turns the model clockwise seen from above; a pose rotation about +Y is counter-clockwise.
        pose.mulPose(Axis.YP.rotationDegrees(-modelRotation(state.getValue(TwoPartBlock.FACING))));
        pose.translate(GEAR_X / 16.0 - 0.5, GEAR_Y / 16.0 - 0.5, GEAR_Z / 16.0 - 0.5);
        pose.mulPose(Axis.ZP.rotationDegrees(angle));
        // Dimensions below are in model pixels. Leave the axle clear of the pipe underneath.
        pose.scale(1 / 16F, 1 / 16F, 1 / 16F);
        LineRenderer.box(pose, buffers, HUB, -2, -2, -0.7, 2, 2, 0.9, light);
        // Offset each pair of teeth very slightly in depth to avoid flicker where the spokes cross.
        for (int i = 0; i < 4; i++) {
            LineRenderer.box(pose, buffers, BRASS, -0.63, -3.15, -0.8 - i * 0.02, 0.63, 3.15, 0.5, light);
            pose.mulPose(Axis.ZP.rotationDegrees(45));
        }
        LineRenderer.box(pose, buffers, PIN, -0.92, -0.92, -1.2, 0.92, 0.92, -0.78, light);
        pose.popPose();
    }
}
