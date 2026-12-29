package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * What moves on the shearer and the milker: the shearing head over the stand and the wool in the crate; the milk in
 * the tank, the cups and their hose. Measures are sixteenths, as in the models: x across (the stand is 0 to 16, the
 * machine 16 to 32), z from the back (0) to the front (32).
 */
public class StandRenderer implements BlockEntityRenderer<StandBlockEntity> {

    private static final BlockState STEEL = Blocks.IRON_BLOCK.defaultBlockState(), DARK = Blocks.NETHERITE_BLOCK.defaultBlockState(),
            MILK = Blocks.SNOW_BLOCK.defaultBlockState(), HOSE = Blocks.BLACK_CONCRETE.defaultBlockState(), WOOL = Blocks.WHITE_WOOL.defaultBlockState();
    private static final BlockState BRASS = Blocks.GOLD_BLOCK.defaultBlockState();
    private static final int POUR_START = 12, POUR_END = StandBlockEntity.WORK + 6;

    // Each column starts on the basket floor. Even a single bundle should peek above the rim.
    private record Bundle(int count, double x, double z, double top) {}
    private static final Bundle[] BUNDLES = {
            new Bundle(1, 19, 19.5, 15), new Bundle(3, 24.25, 24.75, 14.25),
            new Bundle(6, 24.25, 19.5, 16.25), new Bundle(12, 19, 24.75, 13.75)
    };

    private PoseStack pose;
    private MultiBufferSource buffers;
    private int light;

    public StandRenderer(BlockEntityRendererProvider.Context context) {
    }

    private void box(BlockState state, double x0, double y0, double z0, double x1, double y1, double z1) {
        LineRenderer.box(pose, buffers, state, x0 / 16, y0 / 16, (z0 - 16) / 16, x1 / 16, y1 / 16, (z1 - 16) / 16, light);
    }

    @Override
    public void render(StandBlockEntity machine, float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight, int packedOverlay) {
        if (machine.getLevel() == null || !machine.getBlockState().hasProperty(TwoPartBlock.FACING)) {
            return;
        }
        Direction facing = machine.getBlockState().getValue(TwoPartBlock.FACING);
        this.pose = pose;
        this.buffers = buffers;
        this.light = LevelRenderer.getLightColor(machine.getLevel(), machine.getBlockPos().above(2));
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        pose.translate(-0.5, 0, -0.5);
        boolean busy = machine.stage() == 2;
        float t = busy ? machine.stageTime(partialTick) : 0;
        if (machine instanceof ShearerBlockEntity) {
            shearer(machine, busy, t);
        } else {
            milker(machine, busy, t);
        }
        pose.popPose();
    }

    private void shearer(StandBlockEntity machine, boolean busy, float t) {
        // The sliding shoe, piston and comb all follow the same point on the rail (z = 11.5 to 20.9).
        float down = busy ? Mth.clamp(Math.min(t - 8, StandBlockEntity.WORK + 10 - t) / 8F, 0, 1) : 0;
        double y = 24.2 - down * (1.8 + 0.12 * Math.sin(t * 0.9));
        double z = 15.6 + Math.sin(t * 0.25) * 2.6 * down;
        box(BRASS, 6.55, 26.55, z - 1.3, 9.45, 28.8, z + 1.3);
        box(STEEL, 7.3, y + 2, z - 0.7, 8.7, 26.55, z + 0.7);
        box(DARK, 6.7, y + 1.7, z - 1.4, 9.3, y + 2.1, z + 1.4);
        box(STEEL, 5, y + 0.8, z - 2, 11, y + 1.7, z + 2);
        for (int i = 0; i < 5; i++) {
            double x = 5.3 + i * 1.2;
            box(STEEL, x, y, z - 1.6, x + 0.6, y + 0.8, z + 1.6);
        }

        renderBasket(machine);
    }

    private void renderBasket(StandBlockEntity machine) {
        int total = 0;
        List<BlockState> kinds = new ArrayList<>(BUNDLES.length);
        for (int i = 0; i < machine.output().getSlots(); i++) {
            ItemStack stack = machine.output().getStackInSlot(i);
            if (stack.isEmpty()) {
                continue;
            }
            total += stack.getCount();
            BlockState state = stack.getItem() instanceof BlockItem item ? item.getBlock().defaultBlockState() : WOOL;
            if (kinds.size() < BUNDLES.length && !kinds.contains(state)) {
                kinds.add(state);
            }
            if (kinds.size() == BUNDLES.length && total >= 128) {
                break;
            }
        }
        double extra = total >= 128 ? 2 : total >= 64 ? 1.25 : total >= 32 ? 0.65 : 0;
        for (int i = 0; i < BUNDLES.length && total >= BUNDLES[i].count(); i++) {
            Bundle b = BUNDLES[i];
            BlockState wool = kinds.get(i % kinds.size());
            double top = b.top() + extra;
            box(wool, b.x(), 3, b.z(), b.x() + 4.75, top - 4, b.z() + 4.75);
            box(wool, b.x() + 0.15, top - 4, b.z() + 0.15, b.x() + 4.6, top, b.z() + 4.6);
        }
    }

    private void milker(StandBlockEntity machine, boolean busy, float t) {
        // the tank fills with what is in the machine: a bucket is a bucket, four bottles are one
        float buckets = 0;
        for (int i = 0; i < machine.output().getSlots(); i++) {
            ItemStack stack = machine.output().getStackInSlot(i);
            buckets += stack.is(Items.MILK_BUCKET) ? stack.getCount() : stack.getCount() / (float) FeederRules.BOTTLES_PER_BUCKET;
        }
        boolean pouring = busy && t >= POUR_START && t < POUR_END;
        if (buckets > 0) {
            double level = 17.3 + 9.2 * Math.min(1, 0.08 + 0.92 * buckets / MilkerBlockEntity.MILK_OUT_SLOTS);
            box(MILK, 19.2, 17.05, 8.2, 28.8, level, 25.8);
        }
        if (buckets > 0 || (busy && t >= POUR_START)) {
            double fill = buckets > 0 ? 1 : Mth.clamp((t - POUR_START) / (POUR_END - POUR_START), 0, 1);
            box(MILK, 21.35, 7.51, 24.65, 26.65, 7.55 + 0.4 * fill, 29.95);
        }
        // The valve pours only while the animal is in position.
        if (pouring) {
            double width = 0.28 + 0.04 * Math.sin(t * 0.8);
            box(MILK, 24 - width, 7.52, 29.2 - width, 24 + width, 10.8, 29.2 + width);
        }
        renderCups(busy && t >= 10, t);
    }

    private void renderCups(boolean attached, float t) {
        if (attached) {
            // A manifold connects all four pulsing cups to the same hose.
            double pulse = Math.sin(t * 0.8) * 0.25;
            for (int i = 0; i < 4; i++) {
                double x = 6.3 + (i % 2) * 2.2, z = 10.2 + (i / 2) * 2.2;
                double y = 9.4 + pulse * (i % 2 == 0 ? 1 : -1);
                box(BRASS, x + 0.15, 8.7, z + 0.15, x + 1.05, y, z + 1.05);
                box(STEEL, x, y, z, x + 1.2, 12.6, z + 1.2);
            }
            box(DARK, 6.25, 7.7, 10.15, 9.75, 8.7, 13.65);
            box(HOSE, 7.4, 2.2, 11.3, 8.6, 7.7, 12.5);
            box(HOSE, 7.4, 2.2, 12.5, 8.6, 3.4, 21.3);
            box(HOSE, 8.6, 2.2, 20.1, 12.2, 3.4, 21.3);
        } else {
            // Parked on the rack, still connected to the brass coupling on the deck.
            for (int i = 0; i < 4; i++) {
                double z = 18.2 + i * 1.5;
                box(STEEL, 15.2, 6.5, z, 16.3, 9.5, z + 1);
            }
            box(HOSE, 15, 9.5, 18, 16.4, 10.3, 24);
            box(HOSE, 13, 3.6, 20.1, 14, 7.6, 21.1);
            box(HOSE, 13, 7.6, 20.1, 15, 8.6, 21.1);
            box(HOSE, 14.1, 8.6, 20.1, 15.1, 10.3, 21.1);
        }
    }
}
