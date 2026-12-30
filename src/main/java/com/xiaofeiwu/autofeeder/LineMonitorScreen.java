package com.xiaofeiwu.autofeeder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.ForgeSpawnEggItem;

import java.util.List;

/** The monitor's screen: every kind of animal in its range with how many there are, how many to keep, and whether to take them. It is live. */
public class LineMonitorScreen extends Screen {

    private static final int W = 344, H = 206, PAD = 8, HEAD = 34, ROW = 20, ROWS = 7;

    private final BlockPos pos;
    private int scroll;
    private Button range, lead;
    private Button doors;

    private LineMonitorScreen(BlockPos pos) {
        super(Component.translatable("block.autofeeder.line_monitor"));
        this.pos = pos;
    }

    public static void open(BlockPos pos) {
        Minecraft.getInstance().setScreen(new LineMonitorScreen(pos));
    }

    @Override
    protected void init() {
        int x = (width - W) / 2, y = (height - H) / 2 + H - 22, w = (W - PAD * 2 - 8) / 3;
        range = addRenderableWidget(Button.builder(Component.empty(), b -> LineNet.monitor(pos, LineNet.RANGE, "", 0)).bounds(x + PAD, y, w, 16).build());
        lead = addRenderableWidget(Button.builder(Component.empty(), b -> LineNet.monitor(pos, LineNet.LEAD, "", 0)).bounds(x + PAD + w + 4, y, w, 16).build());
        doors = addRenderableWidget(Button.builder(Component.empty(), b -> LineNet.monitor(pos, LineNet.DOORS, "", 0)).bounds(x + PAD + (w + 4) * 2, y, w, 16).build());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private LineMonitorBlockEntity monitor() {
        return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof LineMonitorBlockEntity m ? m : null;
    }

    // where the controls of a row are, from the left edge of the panel
    private static final int GATE = W - 196, GATE_W = 50, MINUS = W - 140, PLUS = W - 96, TAKE = W - 78, TAKE_W = 70;

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        LineMonitorBlockEntity monitor = monitor();
        if (monitor == null) {
            onClose();
            return;
        }
        int x = (width - W) / 2, y = (height - H) / 2;
        List<LineMonitorBlockEntity.Herd> herds = monitor.herds();
        int adults = 0, young = 0, spare = 0, waiting = 0;
        for (LineMonitorBlockEntity.Herd herd : herds) {
            adults += herd.adults();
            young += herd.young();
            spare += herd.takeable();
            waiting += herd.spare() - herd.takeable();
        }
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, 0xFF0B0D11);
        g.fill(x, y, x + W, y + H, 0xFF1C2027);
        g.fill(x, y, x + W, y + HEAD, 0xFF272C36);
        g.fill(x, y + HEAD - 2, x + W, y + HEAD, monitor.grabbers() == 0 ? 0xFFE0B030 : spare == 0 && waiting > 0 ? 0xFFFF9D3C : 0xFF4CAF6A);
        g.drawString(font, title, x + PAD, y + 7, 0xFFFFFFFF, false);
        Component state = monitor.grabbers() == 0 ? Component.translatable("screen.autofeeder.monitor.no_grabber") : spare > 0 ? Component.translatable(waiting > 0 ? "screen.autofeeder.monitor.taking_waiting" : "screen.autofeeder.monitor.taking", spare, waiting) : waiting > 0 ? Component.translatable("screen.autofeeder.monitor.waiting", waiting) : Component.translatable("screen.autofeeder.monitor.watching");
        g.drawString(font, state, x + W - PAD - font.width(state), y + 7, monitor.grabbers() == 0 ? 0xFFE0B030 : spare == 0 && waiting > 0 ? 0xFFFF9D3C : 0xFF4CAF6A, false);
        g.drawString(font, Component.translatable("screen.autofeeder.monitor.sum", herds.size(), adults, young, monitor.grabbers()), x + PAD, y + 19, 0xFFAEB6C4, false);

        int top = y + HEAD + 4;
        scroll = Mth.clamp(scroll, 0, Math.max(0, herds.size() - ROWS));
        if (herds.isEmpty()) {
            g.drawString(font, Component.translatable("screen.autofeeder.monitor.none", monitor.range()), x + PAD, top + 4, 0xFF9AA2B1, false);
        }
        Component hover = null;
        for (int i = scroll; i < herds.size() && i < scroll + ROWS; i++) {
            LineMonitorBlockEntity.Herd herd = herds.get(i);
            int ry = top + (i - scroll) * ROW;
            g.fill(x + PAD - 4, ry, x + W - PAD + 4, ry + ROW - 2, (i & 1) == 0 ? 0xFF222731 : 0xFF1F232B);
            g.fill(x + PAD - 4, ry, x + PAD - 2, ry + ROW - 2, herd.held() ? 0xFF596070 : herd.takeable() > 0 ? 0xFF4CAF6A : herd.spare() > 0 ? 0xFFFF9D3C : 0xFFE0B030);
            net.minecraft.world.item.SpawnEggItem egg = ForgeSpawnEggItem.fromEntityType(herd.type());
            g.renderItem(egg == null ? new ItemStack(Items.NAME_TAG) : new ItemStack(egg), x + PAD + 1, ry + 1);
            g.drawString(font, herd.type().getDescription(), x + PAD + 21, ry + 1, 0xFFFFFFFF, false);
            g.drawString(font, Component.translatable("screen.autofeeder.monitor.row", herd.adults(), herd.young()), x + PAD + 21, ry + 10, 0xFF9AA2B1, false);
            // which grabber this kind is led to
            int gx = x + GATE;
            boolean atGate = mouseX >= gx && mouseX < gx + GATE_W && mouseY >= ry + 2 && mouseY < ry + 16;
            g.fill(gx, ry + 2, gx + GATE_W, ry + 16, atGate ? 0xFF3A4352 : 0xFF2C323D);
            Component way = herd.gate() > 0 ? Component.translatable("screen.autofeeder.monitor.gate", herd.gate()) : Component.translatable(herd.gate() < 0 ? "screen.autofeeder.monitor.gate_gone" : "screen.autofeeder.monitor.gate_near");
            g.drawString(font, way, gx + (GATE_W - font.width(way)) / 2, ry + 5, herd.gate() > 0 ? 0xFF7FC8FF : herd.gate() < 0 ? 0xFFFF6B6B : 0xFFD8DCE2, false);
            if (atGate) {
                hover = herd.gateAt() != null ? Component.translatable("screen.autofeeder.monitor.gate_tip_at", herd.gateAt().getX(), herd.gateAt().getY(), herd.gateAt().getZ()) : Component.translatable("screen.autofeeder.monitor.gate_tip");
            }
            // keep: - n +
            hover = pick(hover, box(g, x + MINUS, ry + 2, 14, "-", mouseX, mouseY), "screen.autofeeder.monitor.keep_tip");
            String n = String.valueOf(herd.keep());
            g.drawString(font, Component.translatable("screen.autofeeder.monitor.keep", n), x + MINUS + 18, ry + 5, 0xFFD8DCE2, false);
            hover = pick(hover, box(g, x + PLUS + 4, ry + 2, 14, "+", mouseX, mouseY), "screen.autofeeder.monitor.keep_tip");
            // take or leave alone
            int tx = x + TAKE + 4;
            boolean over = mouseX >= tx && mouseX < tx + TAKE_W - 4 && mouseY >= ry + 2 && mouseY < ry + 16;
            g.fill(tx, ry + 2, tx + TAKE_W - 4, ry + 16, over ? 0xFF3A4352 : 0xFF2C323D);
            String wait = herd.waitsFor();
            Component what = wait != null ? Component.translatable("screen.autofeeder.monitor.wait." + wait) : Component.translatable(herd.held() ? "screen.autofeeder.monitor.held" : herd.spare() > 0 ? "screen.autofeeder.monitor.spare" : "screen.autofeeder.monitor.enough", herd.spare());
            g.drawString(font, what, tx + (TAKE_W - 4 - font.width(what)) / 2, ry + 5, wait != null ? 0xFFFF9D3C : herd.held() ? 0xFF9AA2B1 : herd.spare() > 0 ? 0xFF7FE09A : 0xFFFFD75E, false);
            if (over) {
                hover = Component.translatable(herd.held() ? "screen.autofeeder.monitor.held_tip" : "screen.autofeeder.monitor.take_tip");
                if (wait != null) { // how many wait, for what, and where their grabber is
                    net.minecraft.network.chat.MutableComponent why = Component.translatable("screen.autofeeder.monitor.wait_tip", herd.spare(), Component.translatable("screen.autofeeder.monitor.wait_tip." + wait));
                    if (herd.gateAt() != null) {
                        why.append(Component.translatable("screen.autofeeder.monitor.wait_at", herd.gateAt().getX(), herd.gateAt().getY(), herd.gateAt().getZ()));
                    }
                    hover = why.append("\n").append(hover);
                }
            }
        }
        if (herds.size() > ROWS) {
            int track = ROWS * ROW, thumb = Math.max(10, track * ROWS / herds.size());
            int at = top + (track - thumb) * scroll / Math.max(1, herds.size() - ROWS);
            g.fill(x + W - 3, top, x + W - 1, top + track, 0xFF2C323D);
            g.fill(x + W - 3, at, x + W - 1, at + thumb, 0xFF7B8496);
        }
        range.setMessage(Component.translatable("button.autofeeder.monitor.range", monitor.range()));
        lead.setMessage(Component.translatable(monitor.lead() ? "button.autofeeder.monitor.lead_on" : "button.autofeeder.monitor.lead_off"));
        doors.setMessage(Component.translatable(monitor.doors() ? "button.autofeeder.monitor.doors_on" : "button.autofeeder.monitor.doors_off"));
        doors.active = monitor.lead();
        super.render(g, mouseX, mouseY, partialTick);
        if (hover != null) {
            g.renderTooltip(font, font.split(hover, 170), mouseX, mouseY);
        }
    }

    private static Component pick(Component already, boolean over, String key) {
        return over ? Component.translatable(key) : already;
    }

    private boolean box(GuiGraphics g, int bx, int by, int size, String sign, int mouseX, int mouseY) {
        boolean over = mouseX >= bx && mouseX < bx + size && mouseY >= by && mouseY < by + size;
        g.fill(bx, by, bx + size, by + size, over ? 0xFF3A4352 : 0xFF2C323D);
        g.drawString(font, sign, bx + (size - font.width(sign)) / 2 + 1, by + 3, 0xFFFFFFFF, false);
        return over;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        LineMonitorBlockEntity monitor = monitor();
        if (monitor != null && button == 0) {
            int x = (width - W) / 2, top = (height - H) / 2 + HEAD + 4;
            List<LineMonitorBlockEntity.Herd> herds = monitor.herds();
            for (int i = scroll; i < herds.size() && i < scroll + ROWS; i++) {
                int ry = top + (i - scroll) * ROW;
                if (mouseY < ry + 2 || mouseY >= ry + 16) {
                    continue;
                }
                String type = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(herds.get(i).type()).toString();
                int step = hasShiftDown() ? 5 : 1;
                if (mouseX >= x + GATE && mouseX < x + GATE + GATE_W) {
                    return sent(LineNet.GATE, type, 0);
                }
                if (mouseX >= x + MINUS && mouseX < x + MINUS + 14) {
                    return sent(LineNet.KEEP, type, -step);
                }
                if (mouseX >= x + PLUS + 4 && mouseX < x + PLUS + 18) {
                    return sent(LineNet.KEEP, type, step);
                }
                if (mouseX >= x + TAKE + 4 && mouseX < x + TAKE + TAKE_W) {
                    return sent(LineNet.HOLD, type, 0);
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean sent(int action, String type, int amount) {
        LineNet.monitor(pos, action, type, amount);
        if (minecraft != null) {
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1));
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        scroll -= (int) Math.signum(delta);
        return true;
    }
}
