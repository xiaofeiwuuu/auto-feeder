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
 * around. Client only. With Jade installed the same lines go into Jade's tooltip instead, see {@link JadeCompat}.
 */
public final class MachineHud implements IGuiOverlay {

    public static final MachineHud INSTANCE = new MachineHud();

    private static final int PAD = 4;
    private static final int LINE = 10;
    private static final int GAP_FROM_CROSSHAIR = 14;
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
        Component title = mc.level.getBlockState(((BlockHitResult) mc.hitResult).getBlockPos()).getBlock().getName();
        List<Component> lines = source.describe();

        int width = font.width(title);
        for (Component line : lines) {
            width = Math.max(width, font.width(line));
        }
        int boxW = width + PAD * 2;
        int boxH = (lines.size() + 1) * LINE + PAD * 2 + 2;
        int x = screenWidth / 2 + GAP_FROM_CROSSHAIR;
        int y = screenHeight / 2 - boxH / 2;
        // Keep it on the screen: a long line on a small window flips the panel to the left of the crosshair.
        if (x + boxW > screenWidth - 2) {
            x = Math.max(2, screenWidth / 2 - GAP_FROM_CROSSHAIR - boxW);
        }
        y = Math.max(2, Math.min(y, screenHeight - boxH - 2));

        graphics.fill(x, y, x + boxW, y + boxH, BACKGROUND);
        graphics.fill(x, y, x + boxW, y + 1, BORDER);
        graphics.fill(x, y + boxH - 1, x + boxW, y + boxH, BORDER);
        graphics.fill(x, y, x + 1, y + boxH, BORDER);
        graphics.fill(x + boxW - 1, y, x + boxW, y + boxH, BORDER);

        int ty = y + PAD;
        graphics.drawString(font, title, x + PAD, ty, TITLE, true);
        ty += LINE + 2;
        for (Component line : lines) {
            graphics.drawString(font, line, x + PAD, ty, 0xFFFFFFFF, true);
            ty += LINE;
        }
    }
}
