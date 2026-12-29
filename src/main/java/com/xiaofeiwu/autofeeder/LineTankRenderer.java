package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.fluids.FluidStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** What is in a tank, seen through its windows: the fluid's own texture and colour, as high as the tank is full. */
public class LineTankRenderer implements BlockEntityRenderer<LineTankBlockEntity> {

    private static final float IN = 2.1F / 16, BOTTOM = 1.6F / 16, TOP = 12.7F / 16;

    public LineTankRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(LineTankBlockEntity tank, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        FluidStack fluid = tank.fluid();
        if (fluid.isEmpty()) {
            return;
        }
        float full = Math.min(1, tank.shownAmount(partialTick) / (LineTankBlockEntity.BUCKETS * 1000F));
        float bottom = tank.getBlockState().getValue(LineTankBlock.BOTTOM) ? BOTTOM : 0;
        float top = tank.getBlockState().getValue(LineTankBlock.TOP) ? TOP : 1;
        if (full > 0) {
            drawFluid(fluid, pose, buffers, light, IN, bottom, Math.min(top, Math.max(bottom, bottom + (top - bottom) * full + tank.ripple(partialTick))));
        }
    }

    static void drawFluid(FluidStack fluid, PoseStack pose, MultiBufferSource buffers, int light, float inset, float y0, float y1) {
        IClientFluidTypeExtensions look = IClientFluidTypeExtensions.of(fluid.getFluid());
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(look.getStillTexture(fluid));
        int tint = look.getTintColor(fluid);
        float r = (tint >> 16 & 255) / 255F, g = (tint >> 8 & 255) / 255F, b = (tint & 255) / 255F, a = 1; // solid: a thin see-through sheet in front of the tank's pale inside looks like dishwater, whatever the fluid
        float full = Math.min(1, y1 - y0);
        float x0 = inset, x1 = 1 - inset;
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float u0 = sprite.getU(2), u1 = sprite.getU(14), v0 = sprite.getV(16 - 16 * full * 0.9F - 1), v1 = sprite.getV(16);
        float[][][] sides = { // the four walls, seen from outside
                {{x0, y0, x0}, {x0, y1, x0}, {x1, y1, x0}, {x1, y0, x0}, {0, 0, -1}},
                {{x1, y0, x1}, {x1, y1, x1}, {x0, y1, x1}, {x0, y0, x1}, {0, 0, 1}},
                {{x0, y0, x1}, {x0, y1, x1}, {x0, y1, x0}, {x0, y0, x0}, {-1, 0, 0}},
                {{x1, y0, x0}, {x1, y1, x0}, {x1, y1, x1}, {x1, y0, x1}, {1, 0, 0}}};
        for (float[][] q : sides) {
            vertex(out, m, n, q[0], u0, v1, q[4], r, g, b, a, light);
            vertex(out, m, n, q[1], u0, v0, q[4], r, g, b, a, light);
            vertex(out, m, n, q[2], u1, v0, q[4], r, g, b, a, light);
            vertex(out, m, n, q[3], u1, v1, q[4], r, g, b, a, light);
        }
        float[] up = {0, 1, 0};
        float w0 = sprite.getV(2), w1 = sprite.getV(14);
        vertex(out, m, n, new float[]{x0, y1, x0}, u0, w0, up, r, g, b, a, light); // the surface
        vertex(out, m, n, new float[]{x0, y1, x1}, u0, w1, up, r, g, b, a, light);
        vertex(out, m, n, new float[]{x1, y1, x1}, u1, w1, up, r, g, b, a, light);
        vertex(out, m, n, new float[]{x1, y1, x0}, u1, w0, up, r, g, b, a, light);
    }

    private static void vertex(VertexConsumer out, Matrix4f m, Matrix3f n, float[] at, float u, float v, float[] normal, float r, float g, float b, float a, int light) {
        out.vertex(m, at[0], at[1], at[2]).color(r, g, b, a).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, normal[0], normal[1], normal[2]).endVertex();
    }
}
