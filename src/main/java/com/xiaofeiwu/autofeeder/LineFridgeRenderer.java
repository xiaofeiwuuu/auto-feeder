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
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** The cold store's door, swinging on its left edge; on it the row of lamps that says how full the store is; inside, on the shelves, some of what it holds. */
public class LineFridgeRenderer implements BlockEntityRenderer<LineFridgeBlockEntity> {

    private static final BlockState DOOR = Blocks.IRON_BLOCK.defaultBlockState(), SEAL = Blocks.GRAY_CONCRETE.defaultBlockState(), HANDLE = Blocks.BLACK_CONCRETE.defaultBlockState();

    public LineFridgeRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(LineFridgeBlockEntity fridge, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        LineBeltRenderer.turn(pose, fridge.facing());
        int front = LevelRenderer.getLightColor(fridge.getLevel(), fridge.getBlockPos().relative(fridge.facing()));
        float open = fridge.door(partialTick);
        if (open > 0.02F) {
            List<ItemStack> kinds = fridge.shown();
            for (int i = 0; i < kinds.size(); i++) {
                pose.pushPose();
                pose.translate((4.2 + (i % 3) * 3.8) / 16, (i < 3 ? 10.6 : 4.4) / 16, 7.0 / 16);
                pose.mulPose(Axis.YP.rotationDegrees(180));
                pose.scale(0.24F, 0.24F, 0.24F);
                Minecraft.getInstance().getItemRenderer().renderStatic(kinds.get(i), ItemDisplayContext.FIXED, front, OverlayTexture.NO_OVERLAY, pose, buffers, fridge.getLevel(), 0);
                pose.popPose();
            }
        }
        pose.translate(0.4 / 16, 0, 0.5 / 16); // the hinge
        pose.mulPose(Axis.YP.rotationDegrees(-105 * open));
        LineRenderer.box(pose, buffers, DOOR, 0, 0.5 / 16, -0.5 / 16, 15.2 / 16, 15.5 / 16, 0.3 / 16, front);
        LineRenderer.box(pose, buffers, SEAL, 0.5 / 16, 1.0 / 16, 0.3 / 16, 14.7 / 16, 15.0 / 16, 0.6 / 16, front);
        LineRenderer.box(pose, buffers, HANDLE, 12.6 / 16, 5.0 / 16, -1.2 / 16, 13.6 / 16, 11.0 / 16, -0.5 / 16, front);
        int lit = fridge.used() == 0 ? 0 : 1 + fridge.used() * 4 / LineFridgeBlockEntity.SLOTS;
        for (int i = 0; i < 5; i++) { // five lamps along the top of the door: green, the last one red when the store is full
            BlockState lamp = (i >= lit ? Blocks.GRAY_CONCRETE : i == 4 ? Blocks.RED_CONCRETE : Blocks.LIME_CONCRETE).defaultBlockState();
            LineRenderer.box(pose, buffers, lamp, (2.0 + i * 1.6) / 16, 13.0 / 16, -0.75 / 16, (3.2 + i * 1.6) / 16, 14.2 / 16, -0.5 / 16, i >= lit ? front : 0xF000F0);
        }
        pose.popPose();
    }
}
