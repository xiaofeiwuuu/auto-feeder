package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = AutoFeederMod.MODID, value = Dist.CLIENT)
public final class FlowMarks {
    private static long[] route = {}, faults = {};
    private static long until;
    private static java.lang.ref.WeakReference<net.minecraft.world.level.Level> scene = new java.lang.ref.WeakReference<>(null);

    static void show(long[] path, long[] bad) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        route = path;
        faults = bad;
        scene = new java.lang.ref.WeakReference<>(level);
        until = level.getGameTime() + 160;
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != scene.get() || mc.level.getGameTime() >= until) return;
        PoseStack pose = event.getPoseStack();
        var eye = event.getCamera().getPosition();
        var source = mc.renderBuffers().bufferSource();
        var lines = source.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-eye.x, -eye.y, -eye.z);
        for (long packed : route) {
            var p = BlockPos.of(packed);
            if (p.closerToCenterThan(eye, 40))
                LevelRenderer.renderLineBox(pose, lines, new AABB(p).inflate(0.008), 0.08F, 0.84F, 0.95F, 0.68F);
        }
        for (long packed : faults) {
            var p = BlockPos.of(packed);
            if (!p.closerToCenterThan(eye, 64)) continue;
            LevelRenderer.renderLineBox(pose, lines, new AABB(p).inflate(0.035), 1F, 0.12F, 0.05F, 1);
            LevelRenderer.renderLineBox(pose, lines, new AABB(p).deflate(0.42, 0, 0.42).expandTowards(0, 1.6, 0), 1, 0.22F, 0.04F, 1);
        }
        pose.popPose();
        source.endBatch(RenderType.lines());
    }

    private static boolean builder(ItemStack held) {
        if (held.is(ModRegistry.LINE_WRENCH.get())) return true;
        if (!(held.getItem() instanceof BlockItem item)) return false;
        var b = item.getBlock();
        return b instanceof LineBeltBlock || b instanceof LineHopperBlock || b instanceof LineSorterBlock
                || b instanceof LineBottlerBlock || b instanceof LineBenchBlock || b instanceof LineGrinderBlock
                || b instanceof LineFridgeBlock;
    }

    static void drawPorts(BlockEntity be, Direction front, PoseStack pose, MultiBufferSource buffers) {
        var player = Minecraft.getInstance().player;
        if (player == null || !be.getBlockPos().closerToCenterThan(player.position(), 12)
                || !(builder(player.getMainHandItem()) || builder(player.getOffhandItem()))) return;
        boolean ramp = be instanceof LineBeltBlockEntity belt && belt.rising();
        boolean low = be instanceof LineBeltBlockEntity;
        pose.pushPose();
        pose.translate(0.5, low ? 0.66 : 1.11, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - front.toYRot()));
        if (ramp) pose.translate(0, 0.16, 0);
        if (!(be instanceof LineHopperBlockEntity)) arrow(pose, buffers, 0.31, true);
        if (be instanceof LineProcessor || be instanceof LineBottlerBlockEntity) {
            for (int side : new int[]{-90, 90}) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(side));
                arrow(pose, buffers, 0.31, true);
                pose.popPose();
            }
        }
        if (ramp) pose.translate(0, 0.73, 0);
        if (be instanceof LineProcessor proc && proc.exit() == Direction.DOWN) {
            pose.translate(0, 0.07, -0.34);
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            arrow(pose, buffers, -0.02, false);
        } else arrow(pose, buffers, -0.31, false);
        if (be instanceof LineSorterBlockEntity) {
            pose.mulPose(Axis.YP.rotationDegrees(90));
            arrow(pose, buffers, -0.31, false);
            pose.mulPose(Axis.YP.rotationDegrees(180));
            arrow(pose, buffers, -0.31, false);
        }
        pose.popPose();
    }

    private static void arrow(PoseStack pose, MultiBufferSource buffers, double z, boolean in) {
        var block = (in ? Blocks.CYAN_CONCRETE : Blocks.YELLOW_CONCRETE).defaultBlockState();
        pose.pushPose();
        pose.translate(0, 0, z);
        LineRenderer.box(pose, buffers, block, -0.035, 0, -0.03, 0.035, 0.025, 0.13, 0xF000F0);
        for (int i = 0; i < 3; i++) {
            double w = 0.115 - i * 0.035;
            LineRenderer.box(pose, buffers, block, -w, 0, -0.07 - i * 0.04, w, 0.025, -0.03 - i * 0.04, 0xF000F0);
        }
        pose.popPose();
    }
}
