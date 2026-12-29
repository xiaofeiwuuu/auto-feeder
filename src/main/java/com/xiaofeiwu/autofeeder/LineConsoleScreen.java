package com.xiaofeiwu.autofeeder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/** The console's screen: the state of the line in a line, then what is wrong, then every station in turn. It is live. */
public class LineConsoleScreen extends Screen {

    private static final int W = 280, H = 206, PAD = 8, HEAD = 34, ROW = 20;
    private static final int[] COLOR = {0xFFD8DCE2, 0xFFFFD75E, 0xFFFF6B6B};
    private static final int[] BAR = {0xFF4CAF6A, 0xFFE0B030, 0xFFD64545};

    private final BlockPos pos;
    private int scroll;
    private net.minecraft.client.gui.components.Button power, sound, next;

    @Override
    protected void init() {
        int x = (width - W) / 2, y = (height - H) / 2 + H - 22, w = (W - PAD * 2 - 8) / 3;
        power = addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.empty(), b -> LineNet.console(pos, LineNet.POWER)).bounds(x + PAD, y, w, 16).build());
        sound = addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.empty(), b -> LineNet.console(pos, LineNet.SOUND)).bounds(x + PAD + w + 4, y, w, 16).build());
        next = addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.empty(), b -> LineNet.console(pos, LineNet.NEXT_LINE)).bounds(x + PAD + (w + 4) * 2, y, w, 16).build());
    }

    private LineConsoleScreen(BlockPos pos) {
        super(Component.translatable("block.autofeeder.line_console"));
        this.pos = pos;
    }

    public static void open(BlockPos pos) {
        Minecraft.getInstance().setScreen(new LineConsoleScreen(pos));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        if (minecraft == null || minecraft.level == null || !(minecraft.level.getBlockEntity(pos) instanceof LineConsoleBlockEntity console)) {
            onClose();
            return;
        }
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, 0xFF0B0D11);
        g.fill(x, y, x + W, y + H, 0xFF1C2027);
        g.fill(x, y, x + W, y + HEAD, 0xFF272C36);
        int worst = console.worst();
        g.fill(x, y + HEAD - 2, x + W, y + HEAD, console.found() ? BAR[worst] : 0xFF596070);
        g.drawString(font, title, x + PAD, y + 7, 0xFFFFFFFF, false);
        Component state = Component.translatable(!console.found() ? "report.autofeeder.head_none" : console.halted() && worst < 2 ? "report.autofeeder.head_halted" : worst >= 2 ? "report.autofeeder.head_alarm" : worst == 1 ? "report.autofeeder.head_warn" : "report.autofeeder.head_fine");
        g.drawString(font, state, x + W - PAD - font.width(state), y + 7, console.found() ? BAR[worst] : 0xFF9AA2B1, false);
        g.drawString(font, console.title(), x + PAD, y + 19, 0xFFAEB6C4, false);

        // every row, wrapped to the width; then the part of them that fits
        List<Object[]> lines = new ArrayList<>(); // row, wrapped text, first line of its row?
        for (LineMotorBlockEntity.Row row : console.rows()) {
            List<FormattedCharSequence> wrapped = font.split(row.text(), W - PAD * 2 - 30);
            for (int i = 0; i < wrapped.size(); i++) {
                lines.add(new Object[]{row, wrapped.get(i), i == 0, wrapped.size()});
            }
        }
        int top = y + HEAD + 4, bottom = y + H - 28;
        int room = (bottom - top) / 10;
        scroll = Mth.clamp(scroll, 0, Math.max(0, lines.size() - room));
        if (console.rows().isEmpty()) {
            Component none = Component.translatable(console.found() ? "report.autofeeder.all_fine" : "report.autofeeder.no_line_hint");
            g.drawString(font, none, x + PAD, top + 4, 0xFF9AA2B1, false);
        }
        g.enableScissor(x, top, x + W, bottom);
        for (int i = scroll; i < lines.size() && i < scroll + room + 1; i++) {
            LineMotorBlockEntity.Row row = (LineMotorBlockEntity.Row) lines.get(i)[0];
            int ly = top + (i - scroll) * 10;
            if ((boolean) lines.get(i)[2]) {
                g.fill(x + PAD - 4, ly, x + PAD - 2, ly + 10 * (int) lines.get(i)[3] - 1, BAR[Mth.clamp(row.level(), 0, 2)]);
                g.pose().pushPose();
                g.pose().translate(x + PAD + 1, ly - 1, 0);
                g.pose().scale(0.625F, 0.625F, 1);
                g.renderItem(row.icon(), 0, 0);
                g.pose().popPose();
            }
            g.drawString(font, (FormattedCharSequence) lines.get(i)[1], x + PAD + 16, ly + 1, COLOR[Mth.clamp(row.level(), 0, 2)], false);
        }
        g.disableScissor();
        if (lines.size() > room) { // where in the list this is
            int track = bottom - top, thumb = Math.max(10, track * room / lines.size());
            int at = top + (track - thumb) * scroll / Math.max(1, lines.size() - room);
            g.fill(x + W - 4, top, x + W - 2, bottom, 0xFF2C323D);
            g.fill(x + W - 4, at, x + W - 2, at + thumb, 0xFF7B8496);
        }
        power.setMessage(Component.translatable(console.halted() ? "button.autofeeder.console.start" : "button.autofeeder.console.stop"));
        power.active = console.found();
        sound.setMessage(Component.translatable(console.muted() ? "button.autofeeder.console.unmute" : "button.autofeeder.console.mute"));
        next.setMessage(Component.translatable("button.autofeeder.console.next", console.lines() == 0 ? 0 : console.index() + 1, console.lines()));
        next.active = console.lines() > 1;
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        scroll -= (int) Math.signum(delta) * 2;
        return true;
    }
}
