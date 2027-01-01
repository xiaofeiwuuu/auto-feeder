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
                int dwell = LineMotorBlockEntity.dwellTicks();
                float up = w * dwell / Math.max(1, dwell - LineMotorBlockEntity.SHOCK_TICKS);
                float grip = smooth(up * 4) * (1 - smooth((up - 0.25F) / 0.75F));
                double out = Mth.lerp(grip, 0.15, Math.max(0.15, station.reach() + BODY));
                float x = station.gripX * grip, z = station.gripZ * grip;
                pose.pushPose();
                pose.translate(0.5, BODY, 0.5);
                pose.mulPose(new org.joml.Quaternionf().rotationTo(0, -1, 0, x, (float) -out, z));
                chain(pose, buffers, 0, 0, 0, Math.sqrt(out * out + x * x + z * z), light);
                pose.popPose();
                pose.pushPose();
                pose.translate(x, 0, z);
                double tip = BODY - out;
                float closed = smooth((up - 0.16F) / 0.10F) * (1 - smooth((up - 0.88F) / 0.12F));
                float open = 0.175F - closed * 0.098F;
                for (int i = 0; i < 4; i++) { // four fingers
                    double dx = (i % 2 == 0 ? 1 : -1) * open, dz = (i < 2 ? 1 : -1) * open;
                    LineRenderer.box(pose, buffers, Blocks.IRON_BLOCK.defaultBlockState(), 0.5 + dx - 0.04, tip - 0.22, 0.5 + dz - 0.04, 0.5 + dx + 0.04, tip - 0.01, 0.5 + dz + 0.04, light);
                    LineRenderer.box(pose, buffers, DARK, 0.5 + dx - 0.048, tip - 0.23, 0.5 + dz - 0.048, 0.5 + dx + 0.048, tip - 0.17, 0.5 + dz + 0.048, light);
                }
                LineRenderer.box(pose, buffers, Blocks.YELLOW_CONCRETE.defaultBlockState(), 0.5 - 0.215, tip - 0.04, 0.5 - 0.215, 0.5 + 0.215, tip + 0.04, 0.5 + 0.215, light); // wider than the open fingers: their outer sides are not level with its own
                pose.popPose();
            }
            case BLADE -> {
                float swing = w == 0 ? 0 : Mth.sin(w * Mth.PI * 3); // three chops in a stop
                for (int turn = 0; turn < 2; turn++) { // two pairs of blades, crossed, so that they show from every side
                    pose.pushPose();
                    pose.translate(0.5, 0, 0.5);
                    pose.mulPose(Axis.YP.rotationDegrees(90 * turn));
                    pose.translate(-0.5, 0, -0.5);
                    // hung by the end of their handles, swinging from there
                    gripped(station, pose, buffers, BLADE, 0.36, BODY - 0.02, 0.5, 48 * swing, 1.05F, light);
                    gripped(station, pose, buffers, BLADE, 0.64, BODY - 0.02, 0.5, -48 * swing, 1.05F, light);
                    pose.popPose();
                }
            }
            case ARM -> {
                ItemStack held = station.tool();
                float out = smooth(w / 0.24F) * smooth((1 - w) / 0.22F);
                float action = Mth.clamp((w - 0.22F) / 0.56F, 0, 1);
                var id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(held.getItem());
                String name = id == null ? "" : id.getPath();
                float stroke = switch (name) {
                    case "bone_saw" -> Mth.sin(action * 10 * Mth.PI);
                    case "bucket", "glass_bottle" -> -smooth(action);
                    case "skinning_knife" -> Mth.sin(action * Mth.PI);
                    case "gut_knife" -> -Mth.sin(action * 2 * Mth.PI);
                    case "shears" -> Mth.sin(action * 6 * Mth.PI);
                    default -> Mth.sin(action * 4 * Mth.PI);
                };
                stroke *= out;
                boolean collecting = held.is(Items.BUCKET) || held.is(Items.GLASS_BOTTLE);
                float flight = station.flight(partialTick);
                boolean pouring = collecting && !station.stream().isEmpty() && flight >= 0 && flight < 1;
                if (collecting) {
                    out = pouring ? 1 - smooth((flight - 0.55F) / 0.45F) : smooth(w / 0.25F);
                    stroke = pouring ? -out : -smooth(action);
                }
                float shoulder = Mth.lerp(out, -24, -21) + stroke * 6;
                float elbow = Mth.lerp(out, 148, 14) + stroke * (collecting ? 5 : 11);
                float tilt = pouring ? smooth(flight * 4) * out : 0;
                float roll = collecting ? -shoulder - elbow - 112 * tilt : switch (name) {
                    case "bone_saw" -> -16 * out + 4 * stroke;
                    case "skinning_knife" -> 38 * stroke;
                    case "butcher_knife" -> -34 * Math.abs(stroke);
                    default -> stroke * 20;
                };
                double upper = 0.46, fore = 0.43;
                // drawn for an arm on the east side, and turned to the side it is on
                BlockState unit = station.getBlockState();
                float turned = unit.hasProperty(LineUnitBlock.FACING) ? 270 - unit.getValue(LineUnitBlock.FACING).toYRot() : 0;
                pose.pushPose();
                pose.translate(0.5, 0, 0.5);
                pose.mulPose(Axis.YP.rotationDegrees(turned));
                pose.translate(-0.5, 0, -0.5);
                pose.pushPose();
                pose.translate(0.825, BODY - 0.07, 0.5);
                if (name.equals("bone_saw")) pose.translate(0, 0, stroke * 0.14);
                if (name.equals("skinning_knife")) pose.translate(0, -0.18 * stroke, 0);
                LineRenderer.box(pose, buffers, STEEL, -0.082, -0.082, -0.082, 0.082, 0.082, 0.082, light);   // the shoulder joint: just larger than the body's stub it turns on, or their sides flicker
                pose.mulPose(Axis.ZP.rotationDegrees(shoulder));
                LineRenderer.box(pose, buffers, DARK, -0.045, -upper, -0.045, 0.045, 0, 0.045, light);          // the upper arm
                LineRenderer.box(pose, buffers, STEEL, -0.02, -upper * 0.8, 0.045, 0.02, -upper * 0.2, 0.07, light);  // its piston
                pose.translate(0, -upper, 0);
                LineRenderer.box(pose, buffers, STEEL, -0.065, -0.065, -0.065, 0.065, 0.065, 0.065, light);     // the elbow
                LineRenderer.box(pose, buffers, Blocks.YELLOW_CONCRETE.defaultBlockState(), -0.045, -0.045, -0.085, 0.045, 0.045, 0.085, light);
                pose.mulPose(Axis.ZP.rotationDegrees(elbow));
                LineRenderer.box(pose, buffers, DARK, -0.035, -fore, -0.035, 0.035, 0, 0.035, light);           // the forearm
                pose.translate(0, -fore, 0);
                LineRenderer.box(pose, buffers, Blocks.YELLOW_CONCRETE.defaultBlockState(), -0.055, -0.03, -0.055, 0.055, 0.03, 0.055, light); // the wrist
                LineRenderer.box(pose, buffers, STEEL, -0.05, -0.1, -0.02, -0.025, -0.03, 0.02, light);          // two fingers of the clamp
                LineRenderer.box(pose, buffers, STEEL, 0.025, -0.1, -0.02, 0.05, -0.03, 0.02, light);
                if (!held.isEmpty()) {
                    if (collecting) {
                        LineRenderer.box(pose, buffers, STEEL, -0.026, -0.20, -0.025, 0.026, -0.08, 0.025, light);
                        tool(station, pose, buffers, held, 0, -0.27, 0, roll, 0.7F, light);
                    } else {
                        gripped(station, pose, buffers, held, 0, -0.065, 0, roll, 0.8F, light); // the handle between the fingers, the blade out
                    }
                }
                pose.popPose();
                delivery(station, partialTick, pose, buffers, light, turned);
                pose.popPose();
            }
            default -> {
            }
        }
        if (station.kind() != LineBlock.Kind.RAIL && station.kind() != LineBlock.Kind.MOTOR) {
            dressing(station, pose, buffers);
        }
    }

    private static float smooth(float x) {
        float t = Mth.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static void delivery(LineStationBlockEntity station, float partial, PoseStack pose, MultiBufferSource buffers, int light, float turned) {
        float t = station.flight(partial);
        if (t < 0 || t >= 1 || station.distance() < 1) return;
        float end = 1 - station.distance() - 0.23F;
        float start = Math.max(station.stream().isEmpty() ? -1.15F : -0.87F, end + 0.42F);
        if (!station.stream().isEmpty()) {
            float fall = Mth.clamp(0.23F + station.distance() * 0.045F, 0.29F, 0.59F);
            float bottom = Mth.lerp(smooth((t - 0.09F) / fall), start, end);
            float top = Mth.lerp(smooth((t - 0.55F) / 0.45F), start, end);
            float width = 0.062F + 0.008F * Mth.sin(t * 6 * Mth.PI);
            if (top > bottom) LineTankRenderer.drawFluid(station.stream(), pose, buffers, light, 0.5F - width, bottom, top);
            if (t > fall + 0.09F && t < 0.98F) {
                float splash = (t - fall - 0.09F) / (0.89F - fall);
                for (int i = 0; i < 3; i++) {
                    pose.pushPose();
                    float angle = i * 2 * Mth.PI / 3;
                    pose.translate(Mth.sin(angle) * splash * 0.22, 0, Mth.cos(angle) * splash * 0.22);
                    float y = end + 0.16F + Mth.sin(splash * Mth.PI) * (0.15F + i * 0.05F);
                    LineTankRenderer.drawFluid(station.stream(), pose, buffers, light, 0.472F, y, y + 0.065F);
                    pose.popPose();
                }
            }
        }
        if (!station.sample().isEmpty()) {
            float arc = Mth.sin(t * Mth.PI) * Math.min(1F, station.distance() * 0.28F);
            pose.pushPose();
            pose.translate(0.5 + 0.13 * arc, Mth.lerp(t * t, start, end - 0.12F) + 0.08 * arc, 0.5);
            // Butchercraft hides are two-block, one-sided carpets. Their FIXED transform faces into the wall.
            var id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(station.sample().getItem());
            boolean hide = id != null && id.getNamespace().equals("butchercraft") && id.getPath().endsWith("_hide");
            float size = (hide ? 0.32F : 0.66F) * (1 - smooth((t - 0.82F) / 0.18F));
            if (hide) {
                float yaw = Minecraft.getInstance().gameRenderer.getMainCamera().getYRot();
                pose.mulPose(Axis.YP.rotationDegrees(180 - yaw - turned + 24 * arc)); // towards the camera, whichever way the arm is turned
                pose.mulPose(Axis.ZP.rotationDegrees(32 - 110 * t));
                pose.mulPose(Axis.XP.rotationDegrees(72));
                pose.scale(size, size, size);
                pose.translate(0, 0.48, 0);
                Minecraft.getInstance().getItemRenderer().renderStatic(station.sample(), ItemDisplayContext.NONE, light,
                        OverlayTexture.NO_OVERLAY, pose, buffers, station.getLevel(), 0);
            } else {
                pose.mulPose(Axis.YP.rotationDegrees(145 * t - 35));
                tool(station, pose, buffers, station.sample(), 0, 0, 0, -155 * t, size, light);
            }
            pose.popPose();
        }
    }

    /** On each side of a station: its number on the nameplate, and the one lamp of the three that is lit. */
    private static void dressing(LineStationBlockEntity station, PoseStack pose, MultiBufferSource buffers) {
        int state = 0; // green: ready
        if (station.kind() == LineBlock.Kind.ARM) {
            ItemStack held = station.tool();
            boolean low = !held.isEmpty() && (held.isDamageableItem() ? held.getMaxDamage() - held.getDamageValue() <= Math.max(3, held.getMaxDamage() / 10) : held.getCount() <= 2);
            state = station.blocked() || held.isEmpty() ? 2 : low && station.spares() == 0 ? 1 : 0;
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
            LineRenderer.box(pose, buffers, lit, -x1 - 0.003, 8.4 / 16, 0.5 - 2.75 / 16, -x0 + 0.003, 10.0 / 16, 0.5 - 2.55 / 16 + 0.012, 0xF000F0); // a hair wider than the lamp under it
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

    /**
     * A tool held by its handle: the handle's end at (x, y, z), the blade straight down from there, turned by
     * {@code swing}. Where the handle is in the item's picture, and which way the blade runs, is {@link ToolGrip}'s to say.
     */
    private static void gripped(LineStationBlockEntity station, PoseStack pose, MultiBufferSource buffers, ItemStack stack, double x, double y, double z, float swing, float scale, int light) {
        pose.pushPose();
        pose.translate(x, y, z);
        ToolGrip grip = ToolGrip.of(stack);
        pose.mulPose(Axis.ZP.rotationDegrees(270 - grip.angle() + swing));
        pose.scale(scale, scale, scale);
        pose.translate(-grip.x(), -grip.y(), 0);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, station.getLevel(), 0);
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
