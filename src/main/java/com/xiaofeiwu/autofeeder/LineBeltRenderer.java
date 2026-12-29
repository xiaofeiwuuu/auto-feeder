package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * A belt's moving parts: its surface running towards the front, and the pile on it, where the time says it is. The
 * pile comes on at the edge it was handed over at and leaves at the front edge, so from one cell to the next it is
 * one unbroken ride; from a side it rounds the bend.
 */
public class LineBeltRenderer implements BlockEntityRenderer<LineBeltBlockEntity> {

    static final ResourceLocation SURFACE = new ResourceLocation(AutoFeederMod.MODID, "block/line_belt_top");
    /** The top of the belt, and a hair over it for the moving surface. */
    static final float TOP = 8 / 16F;

    public LineBeltRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(LineBeltBlockEntity belt, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Direction front = belt.facing();
        FlowMarks.drawPorts(belt, belt.facing(), pose, buffers);
        LineBeltRenderer.handoff(belt.transfer(), belt.getLevel(), partialTick, pose, buffers, light);
        pose.pushPose();
        turn(pose, front);
        if (belt.rising()) {
            pose.translate(0, TOP, 1);
            pose.mulPose(Axis.XP.rotationDegrees(45));
            pose.scale(1, 1, (float) Math.sqrt(2));
            pose.translate(0, -TOP, -1);
        }
        float phase = belt.clock(partialTick) / LineBeltBlockEntity.travel();
        // Keep one bright direction marker per three straight cells. The others use the dark rubber strip.
        var pos = belt.getBlockPos();
        boolean marked = belt.getBlockState().getValue(LineBeltBlock.SHAPE) != LineBeltBlock.Turn.STRAIGHT
                || Math.floorMod(pos.getX() + pos.getZ(), 3) == 0;
        surface(pose, buffers, phase, 2 / 16F, 14 / 16F, light, marked);
        if (belt.rising()) {
            pose.translate(0, TOP, 1);
            pose.scale(1, 1, (float) (1 / Math.sqrt(2)));
            pose.translate(0, -TOP, -1);
        }
        if (pos.closerToCenterThan(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), 10)) {
            for (int sign : new int[]{-1, 1}) {
                pose.pushPose();
                pose.translate(0.5 + sign * 0.483, 0.37, belt.rising() ? 0.32 : 0.5);
                pose.mulPose(Axis.XP.rotationDegrees(phase * 360));
                LineRenderer.box(pose, buffers, net.minecraft.world.level.block.Blocks.POLISHED_DEEPSLATE.defaultBlockState(),
                        -0.013, -0.088, -0.088, 0.013, 0.088, 0.088, light);
                LineRenderer.box(pose, buffers, net.minecraft.world.level.block.Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState(),
                        -0.022, -0.02, -0.077, 0.022, 0.02, 0.077, light);
                pose.popPose();
            }
        }
        ItemStack pile = belt.item();
        if (!pile.isEmpty()) {
            float[] at = new float[4];
            along(side(belt.from(), front), -1, belt.shown(partialTick), at);
            if (belt.jammed()) at[2] = Math.max(0.22F, at[2]);
            if (belt.rising()) at[2] = 1 - (1 - at[2]) * (float) Math.sqrt(2);
            pile(pile, belt.getLevel(), pose, buffers, at[0], TOP + at[1], at[2], at[3], light);
        }
        if (belt.jammed()) {
            double z = belt.rising() ? 1 - Math.sqrt(2) : 0;
            var color = belt.worry() == 2 ? net.minecraft.world.level.block.Blocks.RED_CONCRETE : net.minecraft.world.level.block.Blocks.YELLOW_CONCRETE;
            LineRenderer.box(pose, buffers, color.defaultBlockState(), 0.14, TOP, z, 0.86, TOP + 0.095, z + 0.05, light);
        }
        pose.popPose();
    }

    /** The server has already committed this item. Only draw its short trip over the rim. */
    static void handoff(LineTransfer flight, Level level, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (flight.icon().isEmpty()) return;
        float t = flight.fraction(level, partial);
        if (t < 0 || t >= 1) return;
        pose.pushPose();
        turn(pose, flight.way());
        float over = flight.height() < 0 ? t : Mth.clamp((t - 0.17F) / 0.83F, 0, 1);
        float z = -0.49F * (1 - (1 - over) * (1 - over));
        float arc = Mth.sin(t * Mth.PI);
        float y = flight.height() < 0 ? TOP + 0.13F * arc - 0.82F * t * t
                : TOP + flight.height() + 0.68F * arc + 0.09F * t;
        pose.translate(0.5, y, z);
        pose.mulPose(Axis.XP.rotationDegrees(32 - 115 * t));
        float size = 1 - Mth.clamp((t - 0.73F) / 0.27F, 0, 1);
        pose.scale(size, size, size);
        pile(flight.icon(), level, pose, buffers, 0, 0, 0, 0, light);
        pose.popPose();
    }

    /** From here on the cell is drawn as if it faced north: its front at z 0, its back at z 1, its left at x 0. */
    static void turn(PoseStack pose, Direction front) {
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - front.toYRot()));
        pose.translate(-0.5, 0, -0.5);
    }

    /** A side of the block as the drawing sees it: 0 back, 1 left, 2 right, 3 front, 4 above. */
    static int side(Direction world, Direction front) {
        return world == front.getOpposite() ? 0 : world == front.getCounterClockWise() ? 1 : world == front.getClockWise() ? 2 : world == front ? 3 : 4;
    }

    private static final float[][] EDGE = {{0.5F, 1}, {0, 0.5F}, {1, 0.5F}, {0.5F, 0}};

    /**
     * Where a pile is that came in by {@code in} and leaves by {@code out} (-1: the front), {@code t} of the way:
     * x, height over the surface, z, and the way it points. Straight through it runs straight; round a corner it
     * rounds it; from above it drops onto the middle first.
     */
    static void along(int in, int out, float t, float[] at) {
        float[] to = EDGE[out < 0 ? 3 : out];
        float x, z, up = 0, dx, dz;
        if (in == 4 || in == 3) {
            float fall = Mth.clamp(t / 0.35F, 0, 1), run = Mth.clamp((t - 0.35F) / 0.65F, 0, 1);
            up = 0.45F * (1 - fall * fall);
            x = Mth.lerp(run, 0.5F, to[0]);
            z = Mth.lerp(run, 0.5F, to[1]);
            dx = to[0] - 0.5F;
            dz = to[1] - 0.5F;
        } else {
            float[] from = EDGE[in];
            float a = (1 - t) * (1 - t), b = 2 * t * (1 - t), c = t * t;
            x = a * from[0] + b * 0.5F + c * to[0];
            z = a * from[1] + b * 0.5F + c * to[1];
            dx = 2 * (1 - t) * (0.5F - from[0]) + 2 * t * (to[0] - 0.5F);
            dz = 2 * (1 - t) * (0.5F - from[1]) + 2 * t * (to[1] - 0.5F);
        }
        at[0] = x;
        at[1] = up;
        at[2] = z;
        at[3] = (float) Mth.atan2(-dx, -dz);
    }

    /** A pile lying on a surface at this place: flat things flat, blocks standing, a second one on top when there are several. */
    static void pile(ItemStack stack, Level level, PoseStack pose, MultiBufferSource buffers, float x, float y, float z, float yaw, int light) {
        var renderer = Minecraft.getInstance().getItemRenderer();
        boolean block = renderer.getModel(stack, level, null, 0).isGui3d();
        ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
        boolean hide = id != null && id.getNamespace().equals("butchercraft") && id.getPath().endsWith("_hide"); // a carpet two blocks long
        int copies = stack.getCount() > 1 ? 2 : 1;
        for (int i = 0; i < copies; i++) {
            pose.pushPose();
            pose.translate(x + i * 0.05, y + i * (block ? 0.02 : 0.034), z + i * 0.04);
            pose.mulPose(Axis.YP.rotation(yaw + i * 0.5F));
            if (hide) {
                pose.scale(0.3F, 0.3F, 0.3F);
                pose.translate(0, 0.02, 0);
                renderer.renderStatic(stack, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY, pose, buffers, level, 0);
            } else if (block) {
                pose.translate(0, 0.14, 0);
                pose.scale(0.56F, 0.56F, 0.56F);
                renderer.renderStatic(stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, level, 0);
            } else {
                pose.translate(0, 0.02, 0);
                pose.mulPose(Axis.XP.rotationDegrees(90));
                pose.scale(0.5F, 0.5F, 0.5F);
                renderer.renderStatic(stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, level, 0);
            }
            pose.popPose();
        }
    }

    /** The running surface: the belt's pattern, moved on by {@code turns} of its length, between x0 and x1. */
    static void surface(PoseStack pose, MultiBufferSource buffers, float turns, float x0, float x1, int light, boolean marked) {
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(SURFACE);
        float f = turns - Mth.floor(turns);
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutout(InventoryMenu.BLOCK_ATLAS));
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float y = TOP + 0.002F;
        float u0 = sprite.getU(marked ? x0 * 16 : 0.1F), u1 = sprite.getU(marked ? x1 * 16 : 1.85F);
        strip(out, m, n, x0, x1, y, 0, 1 - f, u0, u1, sprite.getV(f * 16), sprite.getV(16), light);
        strip(out, m, n, x0, x1, y, 1 - f, 1, u0, u1, sprite.getV(0), sprite.getV(f * 16), light);
    }

    private static void strip(VertexConsumer out, Matrix4f m, Matrix3f n, float x0, float x1, float y, float z0, float z1, float u0, float u1, float v0, float v1, int light) {
        if (z1 - z0 < 0.001F) {
            return;
        }
        vertex(out, m, n, x0, y, z0, u0, v0, light);
        vertex(out, m, n, x0, y, z1, u0, v1, light);
        vertex(out, m, n, x1, y, z1, u1, v1, light);
        vertex(out, m, n, x1, y, z0, u1, v0, light);
    }

    private static void vertex(VertexConsumer out, Matrix4f m, Matrix3f n, float x, float y, float z, float u, float v, int light) {
        out.vertex(m, x, y, z).color(1F, 1F, 1F, 1F).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, 0, 1, 0).endVertex();
    }
}
