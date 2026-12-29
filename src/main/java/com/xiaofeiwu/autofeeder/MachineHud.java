package com.xiaofeiwu.autofeeder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The small panel next to the crosshair while you look at a machine or a trough: what is loaded, what it has made, what is
 * around. Long lines wrap, the how-to-use line only shows while sneaking, and on a large interface scale the panel is drawn smaller. Client only. With Jade installed the same lines go into Jade's tooltip instead, see {@link JadeCompat}.
 */
public final class MachineHud implements IGuiOverlay {

    public static final MachineHud INSTANCE = new MachineHud();

    private static final int PAD = 4;
    private static final int LINE = 10;
    private static final int GAP_FROM_CROSSHAIR = 14;
    /** The widest a line of text may be before it wraps. */
    private static final int MAX_TEXT = 170;
    private static final int BACKGROUND = 0xC0101018;
    private static final int BORDER = 0xFF5A4FCF;
    private static final int TITLE = 0xFFFFE08A;

    private final boolean jade = ModList.get().isLoaded("jade");

    private MachineHud() {
    }

    /** What the player's crosshair is on, whichever cell of it that is; null when it has nothing to say. */
    @Nullable
    public static InfoSource lookedAt(Minecraft mc) {
        if (mc.level == null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        return sourceAt(mc.level, hit.getBlockPos());
    }

    @Nullable
    public static InfoSource sourceAt(net.minecraft.world.level.Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockPos at = state.getBlock() instanceof TwoPartBlock block ? block.entityPos(state, pos) : state.getBlock() instanceof LineConsoleBlock ? LineConsoleBlock.main(state, pos) : pos;
        return level.getBlockEntity(at) instanceof InfoSource source ? source : null;
    }

    /** A how-to-use line: only shown while sneaking, so the panel is short the rest of the time. */
    static boolean isHint(Component line) {
        return line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text && text.getKey().contains("hint");
    }

    /**
     * How much smaller than the rest of the interface the panel is drawn. On a large interface scale the text is
     * bigger than it needs to be to be read; whole pixels are kept so the letters stay sharp.
     */
    private static float shrink(double guiScale) {
        int scale = (int) Math.round(guiScale);
        int drawn = scale >= 6 ? scale - 2 : scale >= 4 ? scale - 1 : scale;
        return (float) drawn / scale;
    }

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        if (jade || mc.options.hideGui || mc.screen != null || mc.player == null || mc.player.isSpectator()) {
            return;
        }
        InfoSource source = lookedAt(mc);
        if (source == null) {
            return;
        }
        Font font = mc.font;
        float shrink = shrink(mc.getWindow().getGuiScale());
        // Everything below is in the panel's own, smaller units.
        int viewW = (int) (screenWidth / shrink), viewH = (int) (screenHeight / shrink);
        int gap = (int) (GAP_FROM_CROSSHAIR / shrink);
        // Never wider than the room beside the crosshair: long lines wrap instead of covering what is being looked at.
        int maxText = Math.max(80, Math.min(MAX_TEXT, viewW / 2 - gap - PAD * 2 - 4));

        boolean sneaking = mc.player.isShiftKeyDown();
        boolean hidden = false;
        List<net.minecraft.util.FormattedCharSequence> rows = new java.util.ArrayList<>();
        for (Component line : source.describe()) {
            if (isHint(line) && !sneaking) {
                hidden = true;
                continue;
            }
            rows.addAll(font.split(line, maxText));
        }
        net.minecraft.network.chat.MutableComponent title = mc.level.getBlockState(((BlockHitResult) mc.hitResult).getBlockPos()).getBlock().getName();
        if (hidden) {
            title = title.copy().append(Component.translatable("info.autofeeder.more").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }

        int width = font.width(title);
        for (net.minecraft.util.FormattedCharSequence row : rows) {
            width = Math.max(width, font.width(row));
        }
        int boxW = width + PAD * 2;
        int boxH = (rows.size() + 1) * LINE + PAD * 2 + (rows.isEmpty() ? -1 : 2);
        int x = viewW / 2 + gap;
        int y = viewH / 2 - boxH / 2;
        if (x + boxW > viewW - 2) {
            x = Math.max(2, viewW / 2 - gap - boxW);
        }
        y = Math.max(2, Math.min(y, viewH - boxH - 2));

        graphics.pose().pushPose();
        graphics.pose().scale(shrink, shrink, 1);
        graphics.fill(x, y, x + boxW, y + boxH, BACKGROUND);
        graphics.fill(x, y, x + boxW, y + 1, BORDER);
        graphics.fill(x, y + boxH - 1, x + boxW, y + boxH, BORDER);
        graphics.fill(x, y, x + 1, y + boxH, BORDER);
        graphics.fill(x + boxW - 1, y, x + boxW, y + boxH, BORDER);

        int ty = y + PAD;
        graphics.drawString(font, title, x + PAD, ty, TITLE, true);
        ty += LINE + 2;
        for (net.minecraft.util.FormattedCharSequence row : rows) {
            graphics.drawString(font, row, x + PAD, ty, 0xFFFFFFFF, true);
            ty += LINE;
        }
        graphics.pose().popPose();
    }
}
