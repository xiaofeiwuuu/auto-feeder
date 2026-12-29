package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fluids.FluidStack;

/**
 * The filling machine at work: in its bay the container under the nozzle (the next empty one, or the one just
 * filled), the jet from the nozzle while one is filled, the level of its tank behind the glass on its sides, and
 * its lamp.
 */
public class LineBottlerRenderer implements BlockEntityRenderer<LineBottlerBlockEntity> {

    public LineBottlerRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(LineBottlerBlockEntity bottler, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        FlowMarks.drawPorts(bottler, bottler.facing(), pose, buffers);
        LineBeltRenderer.handoff(bottler.transfer(), bottler.getLevel(), partialTick, pose, buffers, light);
        pose.pushPose();
        LineBeltRenderer.turn(pose, bottler.facing());
        FluidStack fluid = bottler.tank().getFluid();
        if (!fluid.isEmpty()) { // the tank, seen through the slits in the sides
            float full = fluid.getAmount() / (float) bottler.tank().getCapacity();
            LineTankRenderer.drawFluid(fluid, pose, buffers, light, 0.6F / 16, 9.2F / 16, (9.2F + 5.2F * full) / 16);
        }
        float t = bottler.filling(partialTick);
        int bay = net.minecraft.client.renderer.LevelRenderer.getLightColor(bottler.getLevel(), bottler.getBlockPos().relative(bottler.facing()));
        ItemStack shown = t < 1.6F && !bottler.output().getStackInSlot(0).isEmpty() ? bottler.output().getStackInSlot(0)
                : bottler.mode() == LineBottlerBlockEntity.Mode.DYE ? ItemStack.EMPTY : bottler.empties().getStackInSlot(0);
        if (!shown.isEmpty()) {
            pose.pushPose();
            pose.translate(0.5, 4.6 / 16, 3.2 / 16);
            pose.mulPose(Axis.YP.rotationDegrees(180));
            pose.scale(0.36F, 0.36F, 0.36F);
            Minecraft.getInstance().getItemRenderer().renderStatic(shown, ItemDisplayContext.FIXED, bay, OverlayTexture.NO_OVERLAY, pose, buffers, bottler.getLevel(), 0);
            pose.popPose();
        }
        if (t >= 0 && t < 1 && !bottler.lastDose().isEmpty()) {
            float bottom = (8.6F - 3.4F * Math.min(1, t * 3)) / 16;
            pose.pushPose();
            pose.translate(0, 0, 3.2 / 16 - 0.5);
            LineTankRenderer.drawFluid(bottler.lastDose(), pose, buffers, bay, 0.5F - 0.03F, bottom, 8.7F / 16);
            pose.popPose();
        }
        int state = bottler.state();
        BlockState lamp = (state == LineBottlerBlockEntity.OUT_FULL || state == LineBottlerBlockEntity.CANNOT ? Blocks.RED_CONCRETE
                : state == LineBottlerBlockEntity.NO_EMPTIES ? Blocks.YELLOW_CONCRETE : state == LineBottlerBlockEntity.NO_FLUID ? Blocks.GRAY_CONCRETE : Blocks.LIME_CONCRETE).defaultBlockState();
        LineRenderer.box(pose, buffers, lamp, 11.9 / 16, 11.4 / 16, -0.3 / 16, 14.1 / 16, 13.6 / 16, 0.1 / 16, state == LineBottlerBlockEntity.NO_FLUID ? light : 0xF000F0);
        // what it is set to make, on the plate over the bay
        ItemStack sign = new ItemStack(bottler.mode() == LineBottlerBlockEntity.Mode.BOTTLE ? Items.GLASS_BOTTLE : bottler.mode() == LineBottlerBlockEntity.Mode.BUCKET ? Items.BUCKET : Items.RED_DYE);
        pose.pushPose();
        pose.translate(4.5 / 16, 12.5 / 16, -0.32 / 16);
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.scale(0.2F, 0.2F, 0.02F);
        Minecraft.getInstance().getItemRenderer().renderStatic(sign, ItemDisplayContext.GUI, 0xF000F0, OverlayTexture.NO_OVERLAY, pose, buffers, bottler.getLevel(), 0);
        pose.popPose();
        pose.popPose();
    }
}
