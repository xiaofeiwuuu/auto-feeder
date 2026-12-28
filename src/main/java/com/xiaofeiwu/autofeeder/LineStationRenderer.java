package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.client.model.data.ModelData;

/** The moving part of a station: the grabber's claw going down for an animal, the blade's swing, the arm's tool at work. */
public class LineStationRenderer implements BlockEntityRenderer<LineStationBlockEntity> {

    private static final ItemStack BLADE = new ItemStack(Items.IRON_AXE);
    /** The underside of a station's body, in blocks from the bottom of its cell. */
    private static final double BODY = 6 / 16.0;

    public LineStationRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(LineStationBlockEntity station, float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight, int packedOverlay) {
        if (station.getLevel() == null) {
            return;
        }
        int light = LevelRenderer.getLightColor(station.getLevel(), station.getBlockPos().below());
        float w = station.working(partialTick);
        switch (station.kind()) {
            case GRABBER -> {
                // Down at once, then up with the animal: the hook draws the animal rising, this draws what pulls it.
                // Down at once, then up with the animal; it is back up when the shock comes.
                int dwell = LineMotorBlockEntity.dwellTicks();
                float up = Mth.clamp(w * dwell / (dwell - LineMotorBlockEntity.SHOCK_TICKS), 0, 1);
                float eased = up * up * (3 - 2 * up);
                double out = w == 0 ? 0.15 : Math.max(0.15, (station.reach() - BODY) * (1 - eased) + BODY * 0);
                chain(pose, buffers, 0.5, BODY, 0.5, out, light);
                double tip = BODY - out;
                float open = w == 0 ? 0.16F : 0.08F;
                for (int i = 0; i < 4; i++) { // four fingers
                    double dx = (i % 2 == 0 ? 1 : -1) * open, dz = (i < 2 ? 1 : -1) * open;
                    LineRenderer.box(pose, buffers, Blocks.IRON_BLOCK.defaultBlockState(), 0.5 + dx - 0.04, tip - 0.22, 0.5 + dz - 0.04, 0.5 + dx + 0.04, tip, 0.5 + dz + 0.04, light);
                }
                LineRenderer.box(pose, buffers, Blocks.YELLOW_CONCRETE.defaultBlockState(), 0.5 - 0.2, tip - 0.04, 0.5 - 0.2, 0.5 + 0.2, tip + 0.04, 0.5 + 0.2, light);
            }
            case BLADE -> {
                float swing = w == 0 ? 0 : Mth.sin(w * Mth.PI * 3); // three chops in a stop
                for (int turn = 0; turn < 2; turn++) { // two pairs of blades, crossed, so that they show from every side
                    pose.pushPose();
                    pose.translate(0.5, 0, 0.5);
                    pose.mulPose(Axis.YP.rotationDegrees(90 * turn));
                    pose.translate(-0.5, 0, -0.5);
                    tool(station, pose, buffers, BLADE, 0.3, BODY - 0.35 - 0.25 * Math.abs(swing), 0.5, 55 * swing, 1.1F, light);
                    tool(station, pose, buffers, BLADE, 0.7, BODY - 0.35 - 0.25 * Math.abs(swing), 0.5, -55 * swing + 180, 1.1F, light);
                    pose.popPose();
                }
            }
            case ARM -> {
                ItemStack held = station.tool();
                double reach = w == 0 ? 0.25 : 0.25 + 0.75 * Mth.sin(w * Mth.PI);
                LineRenderer.box(pose, buffers, Blocks.POLISHED_DEEPSLATE.defaultBlockState(), 0.78, BODY - reach, 0.46, 0.86, BODY, 0.54, light);
                if (!held.isEmpty()) {
                    float saw = w == 0 ? 0 : Mth.sin(w * Mth.PI * 8) * 20;
                    tool(station, pose, buffers, held, 0.72, BODY - reach - 0.2, 0.5, 90 + saw, 0.8F, light);
                }
            }
            default -> {
            }
        }
    }

    private static void chain(PoseStack pose, MultiBufferSource buffers, double x, double top, double z, double length, int light) {
        pose.pushPose();
        pose.translate(x - 0.5, top - length, z - 0.5);
        pose.scale(1, (float) length, 1);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(Blocks.CHAIN.defaultBlockState(), pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        pose.popPose();
    }

    private static void tool(LineStationBlockEntity station, PoseStack pose, MultiBufferSource buffers, ItemStack stack, double x, double y, double z, float roll, float scale, int light) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Axis.ZP.rotationDegrees(roll));
        pose.scale(scale, scale, scale);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, station.getLevel(), 0);
        pose.popPose();
    }
}
