package com.xiaofeiwu.autofeeder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Random;

/**
 * What is in a trough, lying in it: carrots look like carrots and seeds like seeds, whatever the food and whichever
 * mod it is from. The more there is, the more pieces lie there; when several foods are in it, each gets its share.
 */
public class FeedTroughRenderer implements BlockEntityRenderer<FeedTroughBlockEntity> {

    private static final int COLUMNS = 3;
    private static final float BED = 9.4F / 16; // the top of the bed the model puts under the food
    private static final float SIZE = 0.4F;

    public FeedTroughRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(FeedTroughBlockEntity trough, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = trough.getBlockState();
        boolean twoLong = state.hasProperty(TwoPartBlock.FACING);
        int rows = twoLong ? 6 : 3;
        int cells = COLUMNS * rows;
        List<ItemStack> shown = trough.shownFood(cells * 4 / 3);
        if (shown.isEmpty()) {
            return;
        }
        pose.pushPose();
        if (twoLong) {
            LineBeltRenderer.turn(pose, state.getValue(TwoPartBlock.FACING));
        }
        // The inside of the trough, as the model is drawn: the long one runs on into the block in front of this one.
        float x0 = 3.6F / 16, x1 = 12.4F / 16;
        float z0 = twoLong ? -12.4F / 16 : 3.6F / 16, z1 = 12.4F / 16;
        Random random = new Random(trough.getBlockPos().asLong() * 31 + 7);
        int[] order = new int[cells];
        for (int i = 0; i < cells; i++) {
            order[i] = i;
        }
        for (int i = cells - 1; i > 0; i--) { // where the pile starts differs from trough to trough, and stays
            int j = random.nextInt(i + 1);
            int swap = order[i];
            order[i] = order[j];
            order[j] = swap;
        }
        var items = Minecraft.getInstance().getItemRenderer();
        for (int k = 0; k < shown.size(); k++) {
            int cell = order[k % cells], layer = k / cells;
            int column = cell % COLUMNS, row = cell / COLUMNS;
            float jx = (random.nextFloat() - 0.5F) * 1.4F / 16, jz = (random.nextFloat() - 0.5F) * 1.4F / 16;
            float spin = random.nextFloat() * 360, tilt = (random.nextFloat() - 0.5F) * 14;
            float x = x0 + (x1 - x0) * (column + 0.5F) / COLUMNS + jx;
            float z = z0 + (z1 - z0) * (row + 0.5F) / rows + jz;
            if (layer > 0) { // the second layer lies on the joints of the first
                x = x0 + (x1 - x0) * (0.28F + 0.44F * random.nextFloat());
                z = z0 + (z1 - z0) * (0.15F + 0.7F * random.nextFloat());
            }
            // neighbours lie at different heights, so no two pieces that overlap share a plane
            float y = BED + (0.25F + 0.45F * ((column + 2 * row) % 4) + 1.9F * layer + 0.11F * (k % 4) * layer) / 16;
            pose.pushPose();
            pose.translate(x, y, z);
            pose.mulPose(Axis.YP.rotationDegrees(spin));
            pose.mulPose(Axis.XP.rotationDegrees(90 + tilt));
            pose.scale(SIZE, SIZE, SIZE);
            items.renderStatic(shown.get(k), ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, trough.getLevel(), k);
            pose.popPose();
        }
        pose.popPose();
    }
}
