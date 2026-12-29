package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.model.data.ModelData;

import java.util.List;

/**
 * Draws the hooks of a line and what hangs on them, from the motor: a live animal hangs head down, a carcass is
 * Butchercraft's own model for the stage it is at (or, where it has none, the animal itself, still and reddened).
 */
public class LineRenderer implements BlockEntityRenderer<LineMotorBlockEntity> {

    private static final double HANG = LineMotorBlockEntity.LineRendererMath.HANG;
    /** The underside of the rail, in blocks from the bottom of its cell. */
    private static final double RAIL = 11 / 16.0;
    /** Hooks further from the eye than this are not drawn. */
    private static final double FAR = 64;
    /** Ticks the grabber shocks an animal for before it lifts it. */
    public static final int SHOCK = LineMotorBlockEntity.SHOCK_TICKS;

    public LineRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public boolean shouldRenderOffScreen(LineMotorBlockEntity motor) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override
    public void render(LineMotorBlockEntity motor, float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight, int packedOverlay) {
        Level level = motor.getLevel();
        if (level == null) {
            return;
        }
        BlockPos origin = motor.getBlockPos();
        Direction[] heading = new Direction[1];
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (origin.closerToCenterThan(camera, 24)) {
            float phase = motor.moved(partialTick);
            for (int side : new int[]{-1, 1}) {
                pose.pushPose();
                pose.translate(0.5, 0.65, 0.5 + side * 0.391);
                wheel(pose, buffers, phase * phase * (3 - 2 * phase) * 360, 0.137F, packedLight);
                pose.popPose();
            }
        }
        for (LineMotorBlockEntity.Hook hook : motor.hooks()) {
            Vec3 at = motor.place(hook, partialTick, heading);
            if (at == null || camera.distanceToSqr(at) > FAR * FAR) {
                continue; // a long line: only the hooks near enough to make out
            }
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(at.x, at.y - 0.6, at.z));
            pose.pushPose();
            pose.translate(at.x - origin.getX(), at.y - origin.getY(), at.z - origin.getZ());
            // The trolley rides on the bottom flange of the rail, which is 11/16 up the cell; the chain hangs from it.
            box(pose, buffers, Blocks.IRON_BLOCK.defaultBlockState(), -0.22, RAIL - 0.1, -0.22, 0.22, RAIL, 0.22, light);
            for (int side = -1; side <= 1; side += 2) { // its cheeks, either side of the flange
                box(pose, buffers, Blocks.POLISHED_DEEPSLATE.defaultBlockState(), side * 0.25 - 0.05, RAIL - 0.06, -0.14, side * 0.25 + 0.05, RAIL + 0.14, 0.14, light);
                box(pose, buffers, Blocks.POLISHED_DEEPSLATE.defaultBlockState(), -0.14, RAIL - 0.06, side * 0.25 - 0.05, 0.14, RAIL + 0.14, side * 0.25 + 0.05, light);
            }
            float sway = 3.5F * Mth.sin(2 * Mth.PI * motor.moved(partialTick));
            pose.translate(0, RAIL, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(-heading[0].getStepX() * sway));
            pose.mulPose(Axis.XP.rotationDegrees(heading[0].getStepZ() * sway));
            pose.translate(0, -RAIL, 0);
            pose.pushPose(); // the chain: the game's own chain block, stretched to the length it hangs
            pose.translate(-0.5, -HANG, -0.5);
            pose.scale(1, (float) (HANG + RAIL - 0.1), 1);
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(Blocks.CHAIN.defaultBlockState(), pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            pose.popPose();
            box(pose, buffers, Blocks.IRON_BLOCK.defaultBlockState(), -0.07, -HANG - 0.1, -0.07, 0.07, -HANG, 0.07, light); // the hook
            pose.translate(0, -HANG, 0);
            if (hook.kind == LineMotorBlockEntity.LIVE) {
                // Up it goes first; once it hangs from the hook, the shock that stuns it.
                float t = level.getGameTime() - hook.liftStart + partialTick;
                int lift = Math.max(1, LineMotorBlockEntity.dwellTicks() - SHOCK);
                float f = Mth.clamp((t / lift - 0.25F) / 0.75F, 0, 1);
                f = f * f * (3 - 2 * f);
                boolean shocked = t >= lift && t < lift + SHOCK;
                float height = hook.shown == null ? 1 : hook.shown.getBbHeight();
                if (shocked) {
                    long flicker = level.getGameTime() / 2;
                    java.util.Random around = new java.util.Random(flicker * 31 + hook.slot * 131L);
                    for (int i = 0; i < 4; i++) { // arcs from the hook down and around the body
                        bolt(pose, buffers, (around.nextFloat() - 0.5F) * 0.9F, -height * (0.35F + 0.2F * i), (around.nextFloat() - 0.5F) * 0.9F, around.nextLong());
                    }
                }
                // Where it stood was measured in the world, so this comes before the turn to the heading.
                pose.translate(hook.liftX * (1 - f), hook.liftY * (1 - f), hook.liftZ * (1 - f));
                if (shocked) {
                    pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(t * 13) * 7));
                    pose.mulPose(Axis.XP.rotationDegrees(Mth.cos(t * 11) * 5));
                }
                pose.mulPose(Axis.YP.rotationDegrees(-heading[0].toYRot()));
                animal(hook, level, partialTick, pose, buffers, light, f, shocked && ((int) t & 1) == 0 ? 5 : 0, t >= lift);
            } else if (hook.kind == LineMotorBlockEntity.CARCASS) {
                pose.mulPose(Axis.YP.rotationDegrees(-heading[0].toYRot()));
                if (!carcass(hook, level, pose, buffers, light)) {
                    animal(hook, level, partialTick, pose, buffers, light, 1, 5, false);
                }
            }
            pose.popPose();
        }
    }

    /** {@code lifted}: 0 where it was grabbed, standing; 1 hanging head down from the hook. */
    private void animal(LineMotorBlockEntity.Hook hook, Level level, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, float lifted, int hurt, boolean stunned) {
        if (hook.animal == null) {
            return;
        }
        if (hook.shown == null) {
            hook.shown = EntityType.create(hook.animal, level).orElse(null);
            if (hook.shown == null) {
                return;
            }
            hook.shown.setXRot(0); // the head level, so that the face is where the stunned eyes are drawn
            hook.shown.xRotO = 0;
            hook.shown.setYRot(0);
            hook.shown.yRotO = 0;
            if (hook.shown instanceof LivingEntity living) {
                living.yBodyRot = living.yBodyRotO = living.yHeadRot = living.yHeadRotO = 0;
            }
        }
        Entity entity = hook.shown;
        if (entity instanceof LivingEntity living) {
            living.hurtTime = hurt; // the red of a hit: held for a carcass, flickering under the shock
        }
        pose.pushPose();
        pose.mulPose(Axis.XP.rotationDegrees(180 * lifted));
        var dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        dispatcher.setRenderShadow(false); // a shadow up in the air, under nothing
        dispatcher.render(entity, 0, 0, 0, 0, partialTick, pose, buffers, light);
        dispatcher.setRenderShadow(true);
        if (stunned) {
            stunnedFace(entity, pose, buffers, light);
        }
        pose.popPose();
    }

    /** Butchercraft's model for the stage the carcass is at. False when there is none to draw. */
    private boolean carcass(LineMotorBlockEntity.Hook hook, Level level, PoseStack pose, MultiBufferSource buffers, int light) {
        if (hook.carcass.isEmpty()) {
            return false;
        }
        List<Butchering.Step> steps = Butchering.steps(level, hook.carcass);
        ResourceLocation id = hook.stage < steps.size() ? steps.get(hook.stage).model() : null;
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = id == null ? null : mc.getModelManager().getModel(id);
        pose.pushPose();
        if (model == null || model == mc.getModelManager().getMissingModel()) {
            pose.translate(0, -0.6, 0);
            pose.scale(1.2F, 1.2F, 1.2F);
            ResourceLocation item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(hook.carcass.getItem());
            if (item != null && item.getPath().endsWith("_carcass")) {
                pose.mulPose(Axis.ZP.rotationDegrees(180)); // a chicken or a rabbit: its item stands on its feet, on a hook it hangs head down like the rest
            }
            mc.getItemRenderer().renderStatic(hook.carcass, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, level, 0);
        } else {
            // The model is made for Butchercraft's own hook block, with the legs tied half way up it: that is where our chain ends.
            pose.translate(-0.5, -0.5, -0.5);
            mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()), null, model, 1, 1, 1, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        }
        pose.popPose();
        return true;
    }

    /**
     * The face of an animal that has had the shock: crosses for eyes. Drawn over the
     * animal, in its own space (feet at the origin, looking down +z). Where the eyes are is known for the game's own
     * cows, pigs and sheep; any other animal keeps its face.
     */
    private static void stunnedFace(Entity entity, PoseStack pose, MultiBufferSource buffers, int light) {
        EntityType<?> type = entity.getType();
        float px = 1 / 16F;
        // the middle of the face: how high, how far forward; the eyes: how far apart
        float y, z, apart;
        if (type == EntityType.COW || type == EntityType.MOOSHROOM) {
            y = 1.501F - 3.5F * px; z = 14 * px; apart = 3 * px;
        } else if (type == EntityType.PIG) {
            y = 1.501F - 11.5F * px; z = 14 * px; apart = 3 * px;
        } else if (type == EntityType.SHEEP) {
            y = 1.501F - 4.5F * px; z = 14 * px; apart = 2 * px;
        } else {
            return;
        }
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.translate(side * apart, y, z + 0.004);
            box(pose, buffers, Blocks.WHITE_CONCRETE.defaultBlockState(), -1.3 * px, -1.3 * px, 0, 1.3 * px, 1.3 * px, 0.006, light);
            for (int bar = -1; bar <= 1; bar += 2) {
                pose.pushPose();
                pose.mulPose(Axis.ZP.rotationDegrees(45 * bar));
                box(pose, buffers, Blocks.BLACK_CONCRETE.defaultBlockState(), -1.6 * px, -0.32 * px, 0.006, 1.6 * px, 0.32 * px, 0.012, light);
                pose.popPose();
            }
            pose.popPose();
        }
    }

    /** A jagged arc from here (the hook) to the given point: the grabber stunning the animal. Different every {@code seed}. */
    private static void bolt(PoseStack pose, MultiBufferSource buffers, float x, float y, float z, long seed) {
        java.util.Random random = new java.util.Random(seed);
        com.mojang.blaze3d.vertex.VertexConsumer out = buffers.getBuffer(net.minecraft.client.renderer.RenderType.lightning());
        org.joml.Matrix4f m = pose.last().pose();
        int parts = 7;
        float px = 0, py = 0, pz = 0;
        for (int i = 1; i <= parts; i++) {
            float k = i / (float) parts, wild = i == parts ? 0 : 0.22F;
            float nx = x * k + (random.nextFloat() - 0.5F) * wild * 2, ny = y * k + (random.nextFloat() - 0.5F) * wild, nz = z * k + (random.nextFloat() - 0.5F) * wild * 2;
            for (int pass = 0; pass < 2; pass++) { // a white core in a wider blue glow
                float w = pass == 0 ? 0.02F : 0.055F, a = pass == 0 ? 0.95F : 0.35F, r = pass == 0 ? 0.95F : 0.45F, g = pass == 0 ? 0.98F : 0.75F;
                quad(out, m, px - w, py, pz, px + w, py, pz, nx + w, ny, nz, nx - w, ny, nz, r, g, a);
                quad(out, m, px, py, pz - w, px, py, pz + w, nx, ny, nz + w, nx, ny, nz - w, r, g, a);
            }
            px = nx;
            py = ny;
            pz = nz;
        }
    }

    private static void quad(com.mojang.blaze3d.vertex.VertexConsumer out, org.joml.Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3, float r, float g, float a) {
        float[][] v = {{x0, y0, z0}, {x1, y1, z1}, {x2, y2, z2}, {x3, y3, z3}};
        for (int i = 0; i < 4; i++) {
            out.vertex(m, v[i][0], v[i][1], v[i][2]).color(r, g, 1F, a).endVertex();
        }
        for (int i = 3; i >= 0; i--) { // and the back of it
            out.vertex(m, v[i][0], v[i][1], v[i][2]).color(r, g, 1F, a).endVertex();
        }
    }

    /** Six-toothed hub with one amber index tooth, in the local XY plane. */
    static void wheel(PoseStack pose, MultiBufferSource buffers, float angle, float radius, int light) {
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(angle));
        pose.scale(radius, radius, radius);
        box(pose, buffers, Blocks.POLISHED_DEEPSLATE.defaultBlockState(), -0.61, -0.61, -0.17, 0.61, 0.61, 0.17, light);
        box(pose, buffers, Blocks.IRON_BLOCK.defaultBlockState(), -0.23, -0.23, -0.3, 0.23, 0.23, 0.3, light);
        for (int tooth = 0; tooth < 6; tooth++) {
            box(pose, buffers, (tooth == 0 ? Blocks.YELLOW_CONCRETE : Blocks.LIGHT_GRAY_CONCRETE).defaultBlockState(),
                    -0.21, 0.46, -0.15, 0.21, 1, 0.15, light);
            pose.mulPose(Axis.ZP.rotationDegrees(60));
        }
        pose.popPose();
    }

    static void box(PoseStack pose, MultiBufferSource buffers, BlockState block, double x0, double y0, double z0, double x1, double y1, double z1, int light) {
        pose.pushPose();
        pose.translate(x0, y0, z0);
        pose.scale((float) (x1 - x0), (float) (y1 - y0), (float) (z1 - z0));
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(block, pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        pose.popPose();
    }
}
