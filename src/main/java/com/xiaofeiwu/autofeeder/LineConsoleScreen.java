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

    private static final int W = 300, H = 206, PAD = 8, HEAD = 34, ROW = 20;
    private static final int[] COLOR = {0xFFD8DCE2, 0xFFFFD75E, 0xFFFF6B6B};
    private static final int[] BAR = {0xFF4CAF6A, 0xFFE0B030, 0xFFD64545};

    private final BlockPos pos;
    private int scroll;
    /** The second page: what the line keeps in stock. */
    private boolean orderPage;
    private static final int O_ROW = 24, O_LOW = 128, O_HIGH = 196, O_DEL = W - PAD - 14;
    private net.minecraft.client.gui.components.Button power, clear, sound, next;

    @Override
    protected void init() {
        int x = (width - W) / 2, y = (height - H) / 2 + H - 22, w = (W - PAD * 2 - 12) / 4;
        power = addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.empty(), b -> LineNet.console(pos, LineNet.POWER)).bounds(x + PAD, y, w, 16).build());
        sound = addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.empty(), b -> LineNet.console(pos, LineNet.SOUND)).bounds(x + PAD + (w + 4) * 2, y, w, 16).build());
        clear = addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.empty(), b -> LineNet.console(pos, LineNet.CLEAR)).bounds(x + PAD + w + 4, y, w, 16).build());
        next = addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.empty(), b -> LineNet.console(pos, LineNet.NEXT_LINE)).bounds(x + PAD + (w + 4) * 3, y, w, 16).build());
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
        Component state = Component.translatable(!console.found() ? "report.autofeeder.head_none" : console.halted() && worst < 2 ? "report.autofeeder.head_halted" : console.clearing() && worst < 2 ? "report.autofeeder.head_clearing" : worst >= 2 ? "report.autofeeder.head_alarm" : worst == 1 ? "report.autofeeder.head_warn" : "report.autofeeder.head_fine");
        g.drawString(font, state, x + W - PAD - font.width(state), y + 7, console.found() ? BAR[worst] : 0xFF9AA2B1, false);
        g.drawString(font, console.title(), x + PAD, y + 19, 0xFFAEB6C4, false);

        // the way to the other page, at the right of the second line of the head
        Component tab = Component.translatable(orderPage ? "screen.autofeeder.console.to_rows" : "screen.autofeeder.console.to_orders", console.orders().size());
        int tabX = x + W - PAD - font.width(tab);
        boolean onTab = mouseX >= tabX - 2 && mouseX < x + W - PAD + 2 && mouseY >= y + 17 && mouseY < y + 29;
        g.drawString(font, tab, tabX, y + 19, onTab ? 0xFFFFFFFF : 0xFF7FC8FF, false);
        if (orderPage) {
            orders(g, console, x, y, mouseX, mouseY);
            buttons(console);
            super.render(g, mouseX, mouseY, partialTick);
            return;
        }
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
        buttons(console);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void buttons(LineConsoleBlockEntity console) {
        power.setMessage(Component.translatable(console.halted() ? "button.autofeeder.console.start" : "button.autofeeder.console.stop"));
        power.active = console.found();
        clear.setMessage(Component.translatable(console.clearing() && !console.halted() ? "button.autofeeder.console.resume" : "button.autofeeder.console.clear"));
        clear.active = console.found();
        clear.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("button.autofeeder.console.clear_tip")));
        power.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("button.autofeeder.console.stop_tip")));
        sound.setMessage(Component.translatable(console.muted() ? "button.autofeeder.console.unmute" : "button.autofeeder.console.mute"));
        next.setMessage(Component.translatable("button.autofeeder.console.next", console.lines() == 0 ? 0 : console.index() + 1, console.lines()));
        next.active = console.lines() > 1;
    }

    private boolean in(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private void box(GuiGraphics g, int x, int y, int w, String text, int mouseX, int mouseY) {
        g.fill(x, y, x + w, y + 14, in(mouseX, mouseY, x, y, w, 14) ? 0xFF3A4352 : 0xFF2C323D);
        g.drawString(font, text, x + (w - font.width(text)) / 2, y + 3, 0xFFD8DCE2, false);
    }

    /** The order page: one row for each product the line keeps, and a way to add what the player holds. */
    private void orders(GuiGraphics g, LineConsoleBlockEntity console, int x, int y, int mouseX, int mouseY) {
        int top = y + HEAD + 4;
        g.drawString(font, Component.translatable("screen.autofeeder.console.low"), x + O_LOW, top, 0xFF9AA2B1, false);
        g.drawString(font, Component.translatable("screen.autofeeder.console.high"), x + O_HIGH, top, 0xFF9AA2B1, false);
        List<LineMotorBlockEntity.Order> orders = console.orders();
        Component hover = null;
        for (int i = 0; i < orders.size(); i++) {
            LineMotorBlockEntity.Order order = orders.get(i);
            int ry = top + 12 + i * O_ROW;
            g.fill(x + PAD - 4, ry, x + W - PAD + 4, ry + O_ROW - 2, (i & 1) == 0 ? 0xFF222731 : 0xFF1F232B);
            g.fill(x + PAD - 4, ry, x + PAD - 2, ry + O_ROW - 2, !order.known ? 0xFFFF9D3C : order.producing ? 0xFF4CAF6A : 0xFF596070);
            g.renderItem(order.sample, x + PAD + 1, ry + 3);
            g.drawString(font, font.plainSubstrByWidth(order.sample.getHoverName().getString(), O_LOW - PAD - 26), x + PAD + 21, ry + 2, 0xFFFFFFFF, false);
            Component state = Component.translatable(!order.known ? (order.producing ? "screen.autofeeder.console.order_unknown_on" : "screen.autofeeder.console.order_unknown_off") : order.producing ? "screen.autofeeder.console.order_on" : "screen.autofeeder.console.order_off", order.count);
            g.drawString(font, state, x + PAD + 21, ry + 12, !order.known ? 0xFFFF9D3C : order.producing ? 0xFF7FE09A : 0xFF9AA2B1, false);
            if (in(mouseX, mouseY, x + PAD, ry, O_LOW - PAD - 4, O_ROW - 2)) {
                hover = Component.translatable(order.known ? "screen.autofeeder.console.order_tip" : "screen.autofeeder.console.order_unknown_tip");
            }
            for (int side = 0; side < 2; side++) {
                int bx = x + (side == 0 ? O_LOW : O_HIGH);
                box(g, bx, ry + 4, 12, "-", mouseX, mouseY);
                String n = String.valueOf(side == 0 ? order.low : order.high);
                g.drawString(font, n, bx + 14 + (30 - font.width(n)) / 2, ry + 7, 0xFFD8DCE2, false);
                box(g, bx + 46, ry + 4, 12, "+", mouseX, mouseY);
                if (in(mouseX, mouseY, bx, ry + 4, 58, 14)) {
                    hover = Component.translatable(side == 0 ? "screen.autofeeder.console.low_tip" : "screen.autofeeder.console.high_tip");
                }
            }
            box(g, x + O_DEL, ry + 4, 14, "x", mouseX, mouseY);
            if (in(mouseX, mouseY, x + O_DEL, ry + 4, 14, 14)) {
                hover = Component.translatable("screen.autofeeder.console.order_remove");
            }
        }
        int ay = top + 12 + orders.size() * O_ROW + 2;
        if (orders.size() < LineDemand.MAX) {
            Component add = Component.translatable("screen.autofeeder.console.order_add");
            int w = font.width(add) + 12;
            g.fill(x + PAD - 4, ay, x + PAD - 4 + w, ay + 14, in(mouseX, mouseY, x + PAD - 4, ay, w, 14) ? 0xFF3A4352 : 0xFF2C323D);
            g.drawString(font, add, x + PAD + 2, ay + 3, 0xFF7FC8FF, false);
            ay += 18;
        }
        if (orders.isEmpty()) {
            for (FormattedCharSequence line : font.split(Component.translatable("screen.autofeeder.console.order_none"), W - PAD * 2)) {
                g.drawString(font, line, x + PAD, ay, 0xFF9AA2B1, false);
                ay += 10;
            }
        }
        if (hover != null) {
            g.renderTooltip(font, font.split(hover, 180), mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (minecraft == null || minecraft.level == null || !(minecraft.level.getBlockEntity(pos) instanceof LineConsoleBlockEntity console)) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        int x = (width - W) / 2, y = (height - H) / 2;
        Component tab = Component.translatable(orderPage ? "screen.autofeeder.console.to_rows" : "screen.autofeeder.console.to_orders", console.orders().size());
        if (in(mouseX, mouseY, x + W - PAD - font.width(tab) - 2, y + 17, font.width(tab) + 4, 12)) {
            orderPage = !orderPage;
            click();
            return true;
        }
        if (orderPage) {
            int top = y + HEAD + 4, by = hasShiftDown() ? 16 : 1;
            List<LineMotorBlockEntity.Order> orders = console.orders();
            for (int i = 0; i < orders.size(); i++) {
                int ry = top + 12 + i * O_ROW + 4;
                for (int side = 0; side < 2; side++) {
                    int bx = x + (side == 0 ? O_LOW : O_HIGH), action = side == 0 ? LineNet.ORDER_LOW : LineNet.ORDER_HIGH;
                    if (in(mouseX, mouseY, bx, ry, 12, 14)) {
                        return sent(action, i, -by);
                    }
                    if (in(mouseX, mouseY, bx + 46, ry, 12, 14)) {
                        return sent(action, i, by);
                    }
                }
                if (in(mouseX, mouseY, x + O_DEL, ry, 14, 14)) {
                    return sent(LineNet.ORDER_REMOVE, i, 0);
                }
            }
            int ay = top + 12 + orders.size() * O_ROW + 2;
            Component add = Component.translatable("screen.autofeeder.console.order_add");
            if (orders.size() < LineDemand.MAX && in(mouseX, mouseY, x + PAD - 4, ay, font.width(add) + 12, 14)) {
                return sent(LineNet.ORDER_ADD, 0, 0);
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void click() {
        Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1));
    }

    private boolean sent(int action, int index, int by) {
        LineNet.order(pos, action, index, by);
        click();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        scroll -= (int) Math.signum(delta) * 2;
        return true;
    }
}
