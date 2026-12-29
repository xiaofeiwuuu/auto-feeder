package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/** The heads on the barrel, the crank going round, the meat sinking into the hopper and what it becomes coming out. */
public class LineGrinderRenderer implements BlockEntityRenderer<LineGrinderBlockEntity> {

    public LineGrinderRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(LineGrinderBlockEntity grinder, float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight, int packedOverlay) {
        if (grinder.getLevel() == null) {
            return;
        }
        int light = LevelRenderer.getLightColor(grinder.getLevel(), grinder.getBlockPos().relative(grinder.getBlockState().getValue(LineGrinderBlock.FACING)));
        FlowMarks.drawPorts(grinder, grinder.facing(), pose, buffers);
        LineBeltRenderer.handoff(grinder.transfer(), grinder.getLevel(), partialTick, pose, buffers, light);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - grinder.getBlockState().getValue(LineGrinderBlock.FACING).toYRot()));
        // now -z is the front, and +x the side the crank is on
        float through = grinder.progress(partialTick);
        boolean busy = !grinder.working().isEmpty();
        int inUse = grinder.headInUse();
        int spare = 0;
        for (int slot = 0; slot < LineGrinderBlockEntity.HEADS; slot++) {
            ItemStack head = grinder.head(slot);
            if (head.isEmpty()) {
                continue;
            }
            boolean onBarrel = busy ? slot == inUse : spare == 0;
            pose.pushPose();
            if (onBarrel) {
                pose.translate(0, 5.25 / 16, -7.2 / 16);
                pose.scale(0.42F, 0.42F, 0.42F);
            } else { // the other one waits on the left side
                pose.translate(-5.4 / 16, 5 / 16.0, 1.0 / 16);
                pose.mulPose(Axis.YP.rotationDegrees(90));
                pose.scale(0.36F, 0.36F, 0.36F);
            }
            if (!busy) {
                spare++;
            }
            item(grinder, head, pose, buffers, light);
            pose.popPose();
        }
        // the crank: an arm and a handle on the hub, a turn for every turn the recipe counts
        pose.pushPose();
        pose.translate(6.0 / 16, 5.5 / 16, 1.0 / 16);
        float turns = busy ? through * grinder.turns() : 0;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(90));
        LineRenderer.wheel(pose, buffers, turns * 360, 0.161F, light);
        pose.popPose();
        pose.mulPose(Axis.XP.rotationDegrees(turns * 360));
        LineRenderer.box(pose, buffers, Blocks.IRON_BLOCK.defaultBlockState(), 0, -0.03, -0.03, 0.05, 0.22, 0.03, light);
        LineRenderer.box(pose, buffers, Blocks.NETHERITE_BLOCK.defaultBlockState(), 0.05, 0.17, -0.035, 0.16, 0.24, 0.035, light);
        pose.popPose();
        if (busy) {
            pose.pushPose(); // going down the hopper
            float intake = Math.max(0, 1 - through * 4);
            pose.translate(0, (14.6 - 2.4 * through) / 16 + 0.15 * intake, 1.0 / 16 + 0.32 * intake);
            pose.mulPose(Axis.XP.rotationDegrees(90));
            pose.mulPose(Axis.ZP.rotationDegrees(through * 220));
            float s = 0.5F * (1 - 0.5F * through);
            pose.scale(s, s, s);
            item(grinder, grinder.working(), pose, buffers, light);
            pose.popPose();
            float outF = Math.max(0, (through - 0.35F) / 0.65F);
            if (outF > 0) { // and coming out of the head
                pose.pushPose();
                pose.translate(0, 5.25 / 16 - 0.03 * outF, -7.6 / 16 - 0.16 * outF);
                pose.mulPose(Axis.XP.rotationDegrees(25 * outF));
                float o = 0.16F + 0.3F * outF;
                pose.scale(o, o, o);
                item(grinder, grinder.making(), pose, buffers, light);
                pose.popPose();
            }
        }
        pose.popPose();
    }

    private static void item(LineGrinderBlockEntity grinder, ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light) {
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, grinder.getLevel(), 0);
    }
}
