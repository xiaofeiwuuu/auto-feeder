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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

/** The moving part of a station: the grabber's claw going down for an animal, the blade's swing, the arm's tool at work. */
public class LineStationRenderer implements BlockEntityRenderer<LineStationBlockEntity> {

    private static final ItemStack BLADE = new ItemStack(Items.IRON_AXE);
    /** The underside of a station's body, in blocks from the bottom of its cell. */
    private static final double BODY = 6 / 16.0;
    private static final BlockState STEEL = Blocks.IRON_BLOCK.defaultBlockState(), DARK = Blocks.NETHERITE_BLOCK.defaultBlockState();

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
                float out = w == 0 ? 0 : Mth.sin(w * Mth.PI); // folded under the station at rest, stretched out to the carcass at work
                float saw = w == 0 ? 0 : Mth.sin(w * Mth.PI * 8);
                float shoulder = Mth.lerp(out, -24, -20), elbow = Mth.lerp(out, 148, 14) + saw * 7;
                double upper = 0.42, fore = 0.4;
                pose.pushPose();
                pose.translate(0.825, BODY - 0.07, 0.5);
                LineRenderer.box(pose, buffers, STEEL, -0.075, -0.075, -0.075, 0.075, 0.075, 0.075, light);   // the shoulder joint
                pose.mulPose(Axis.ZP.rotationDegrees(shoulder));
                LineRenderer.box(pose, buffers, DARK, -0.045, -upper, -0.045, 0.045, 0, 0.045, light);          // the upper arm
                LineRenderer.box(pose, buffers, STEEL, -0.02, -upper * 0.8, 0.045, 0.02, -upper * 0.2, 0.07, light);  // its piston
                pose.translate(0, -upper, 0);
                LineRenderer.box(pose, buffers, STEEL, -0.065, -0.065, -0.065, 0.065, 0.065, 0.065, light);     // the elbow
                pose.mulPose(Axis.ZP.rotationDegrees(elbow));
                LineRenderer.box(pose, buffers, DARK, -0.035, -fore, -0.035, 0.035, 0, 0.035, light);           // the forearm
                pose.translate(0, -fore, 0);
                LineRenderer.box(pose, buffers, Blocks.YELLOW_CONCRETE.defaultBlockState(), -0.055, -0.03, -0.055, 0.055, 0.03, 0.055, light); // the wrist
                LineRenderer.box(pose, buffers, STEEL, -0.05, -0.1, -0.02, -0.025, -0.03, 0.02, light);          // two fingers of the clamp
                LineRenderer.box(pose, buffers, STEEL, 0.025, -0.1, -0.02, 0.05, -0.03, 0.02, light);
                if (!held.isEmpty()) {
                    tool(station, pose, buffers, held, 0, -0.2, 0, 90 + saw * 14, 0.8F, light);
                }
                pose.popPose();
            }
            default -> {
            }
        }
        if (station.kind() != LineBlock.Kind.RAIL && station.kind() != LineBlock.Kind.MOTOR) {
            dressing(station, pose, buffers);
        }
    }

    /** On each side of a station: its number on the nameplate, and the one lamp of the three that is lit. */
    private static void dressing(LineStationBlockEntity station, PoseStack pose, MultiBufferSource buffers) {
        int state = 0; // green: ready
        if (station.kind() == LineBlock.Kind.ARM) {
            ItemStack held = station.tool();
            boolean low = !held.isEmpty() && (held.isDamageableItem() ? held.getMaxDamage() - held.getDamageValue() <= Math.max(3, held.getMaxDamage() / 10) : held.getCount() <= 2);
            state = held.isEmpty() ? 2 : low && station.spares() == 0 ? 1 : 0;
        }
        BlockState lit = (state == 2 ? Blocks.RED_CONCRETE : state == 1 ? Blocks.YELLOW_CONCRETE : Blocks.LIME_CONCRETE).defaultBlockState();
        double x0 = (5.2 + state * 2.1) / 16 - 0.5, x1 = x0 + 1.4 / 16; // green, yellow, red: left to right, as on the model
        String text = station.number() > 0 ? String.format("%02d", station.number()) : "--";
        net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
        int plateLight = LevelRenderer.getLightColor(station.getLevel(), station.getBlockPos());
        for (int side = 0; side < 4; side++) {
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(90 * side));
            LineRenderer.box(pose, buffers, lit, -x1, 8.4 / 16, 0.5 - 2.75 / 16, -x0, 10.0 / 16, 0.5 - 2.55 / 16 + 0.012, 0xF000F0);
            pose.translate(0, 14.5 / 16.0, 0.5 - 2.7 / 16.0 + 0.002);
            pose.scale(0.0155F, -0.0155F, 0.0155F);
            font.drawInBatch(text, -font.width(text) / 2F, -3.5F, 0xFF1D1E22, false, pose.last().pose(), buffers, net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, plateLight);
            pose.popPose();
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
