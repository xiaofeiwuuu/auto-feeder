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

/** The piece on the block, the arm drawing a tool across it, and the other tools on the rail at the back. */
public class LineBenchRenderer implements BlockEntityRenderer<LineBenchBlockEntity> {

    public LineBenchRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(LineBenchBlockEntity bench, float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight, int packedOverlay) {
        if (bench.getLevel() == null) {
            return;
        }
        // lit as the air in front of it is: the block above is usually a box, and dark inside
        int light = Math.max(LevelRenderer.getLightColor(bench.getLevel(), bench.getBlockPos().above()),
                LevelRenderer.getLightColor(bench.getLevel(), bench.getBlockPos().relative(bench.getBlockState().getValue(LineBenchBlock.FACING))));
        FlowMarks.drawPorts(bench, bench.facing(), pose, buffers);
        LineBeltRenderer.handoff(bench.transfer(), bench.getLevel(), partialTick, pose, buffers, light);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - bench.getBlockState().getValue(LineBenchBlock.FACING).toYRot()));
        // now -z is the front
        ItemStack piece = bench.working();
        ItemStack using = bench.toolInUse();
        float through = bench.progress(partialTick);
        if (!piece.isEmpty()) {
            pose.pushPose();
            float intake = Math.max(0, 1 - through * 6);
            pose.translate(0, 13.3 / 16 + intake * 0.26, -1.0 / 16 + intake * 0.47);
            pose.mulPose(Axis.XP.rotationDegrees(90));
            pose.scale(0.55F, 0.55F, 0.55F);
            item(bench, piece, pose, buffers, light);
            pose.popPose();
        }
        int hung = 0;
        for (int slot = 0; slot < LineBenchBlockEntity.TOOLS; slot++) { // the tools not in hand, on the rail at the back
            ItemStack tool = bench.tool(slot);
            if (tool.isEmpty() || !piece.isEmpty() && tool == using) {
                continue;
            }
            pose.pushPose();
            pose.translate(-0.3 + 0.2 * hung++, 14.4 / 16, 4.1 / 16);
            pose.mulPose(Axis.ZP.rotationDegrees(180));
            pose.scale(0.34F, 0.34F, 0.34F);
            item(bench, tool, pose, buffers, light);
            pose.popPose();
        }
        // The arm: a shoulder on the rail, two links that swing level over the board (there is a box right above),
        // and a clamp that draws the tool back and forth across the piece. Folded against the rail when idle.
        boolean cutting = through > 0.15F && !piece.isEmpty() && !using.isEmpty();
        double sx = 0.3, sz = 0.2, y = 14.35 / 16;
        double tx, tz;
        if (cutting) {
            float stroke = Mth.sin(through * Mth.TWO_PI * 5); // five strokes a piece
            tx = 0.05 + 0.015 * Mth.cos(through * Mth.TWO_PI * 5);
            tz = 0.11 + 0.075 * stroke; // behind the piece, the blade drawn back and forth across it
        } else {
            tx = 0.0;
            tz = 0.16;
        }
        double l1 = 0.25, l2 = 0.24;
        double dx = tx - sx, dz = tz - sz, d = Math.min(Math.sqrt(dx * dx + dz * dz), l1 + l2 - 0.001);
        double toTarget = Math.atan2(dz, dx);
        double a1 = toTarget + Math.acos(Mth.clamp((l1 * l1 + d * d - l2 * l2) / (2 * l1 * d), -1, 1));
        double ex = sx + l1 * Math.cos(a1), ez = sz + l1 * Math.sin(a1);
        double a2 = Math.atan2(tz - ez, tx - ex);
        LineRenderer.box(pose, buffers, STEEL, sx - 0.06, y - 0.05, sz - 0.06, sx + 0.06, y + 0.07, sz + 0.06, light);            // the shoulder
        LineRenderer.box(pose, buffers, DARK, sx - 0.03, y - 0.02, sz, sx + 0.03, y + 0.04, 4.5 / 16, light);                      // its bracket to the rail
        link(pose, buffers, DARK, sx, y + 0.012, sz, a1, l1, 0.036, light);
        LineRenderer.box(pose, buffers, STEEL, ex - 0.045, y - 0.035, ez - 0.045, ex + 0.045, y + 0.055, ez + 0.045, light);       // the elbow
        link(pose, buffers, DARK, ex, y - 0.012, ez, a2, l2, 0.03, light);
        LineRenderer.box(pose, buffers, STEEL, tx - 0.035, y - 0.045, tz - 0.035, tx + 0.035, y + 0.035, tz + 0.035, light);       // the wrist and its clamp
        if (cutting) {
            pose.pushPose();
            pose.translate(tx, 14.55 / 16, tz); // level with the arm: over a flat cut, through the top of a head
            pose.mulPose(Axis.XP.rotationDegrees(90));
            ToolGrip grip = ToolGrip.of(using);
            pose.mulPose(Axis.ZP.rotationDegrees(255 - grip.angle())); // the handle in the clamp, the blade out over the piece to the front
            pose.scale(0.42F, 0.42F, 0.42F);
            pose.translate(-grip.x(), -grip.y(), 0);
            item(bench, using, pose, buffers, light);
            pose.popPose();
        }
        pose.popPose();
    }

    private static final net.minecraft.world.level.block.state.BlockState STEEL = net.minecraft.world.level.block.Blocks.IRON_BLOCK.defaultBlockState(),
            DARK = net.minecraft.world.level.block.Blocks.NETHERITE_BLOCK.defaultBlockState();

    /** A bar from a point, level, at an angle in the x-z plane. */
    private static void link(PoseStack pose, MultiBufferSource buffers, net.minecraft.world.level.block.state.BlockState of, double x, double y, double z, double angle, double length, double half, int light) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Axis.YP.rotation((float) -angle));
        LineRenderer.box(pose, buffers, of, 0, -half * 0.6, -half, length, half * 0.6, half, light);
        pose.popPose();
    }

    private static void item(LineBenchBlockEntity bench, ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light) {
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, bench.getLevel(), 0);
    }
}
