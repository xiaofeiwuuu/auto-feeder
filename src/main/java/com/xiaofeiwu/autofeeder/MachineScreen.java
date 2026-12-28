package com.xiaofeiwu.autofeeder;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;

/** Drawn with plain rectangles like the trash can's window, so it needs no texture file. Client only. */
public class MachineScreen extends AbstractContainerScreen<MachineMenu> {

    private static final int PANEL = 0xFFC6C6C6;
    private static final int SLOT_DARK = 0xFF373737;
    private static final int SLOT_FACE = 0xFF8B8B8B;
    private static final int TEXT = 0xFF404040;
    private static final int WARN = 0xFF9A2020;
    private static final int TRACK = 0xFF9A9A9A;
    private static final int THUMB = 0xFF4A4A4A;
    private static final int BAR_X = 171;
    private static final int BAR_W = 3;
    private static final int BUTTON_W = 48;
    private static final int BUTTON_H = 14;
    private static final int ARROW = 10;
    private static final int PAGE_TEXT_W = 34; // room for "10/10" between the two arrows
    private static final int PAGER_W = ARROW + PAGE_TEXT_W + ARROW;

    private Button inPrev, inNext, outPrev, outNext;

    public MachineScreen(MachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = menu.height();
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelX = 8;
        this.inventoryLabelY = menu.inventoryLabelY();
    }

    /** Where the "< 2/5 >" of a part starts: at the right for what is loaded, left of the button for what is made. */
    private int pagerX(boolean output) {
        return output ? imageWidth - 8 - BUTTON_W - 4 - PAGER_W : imageWidth - 8 - PAGER_W;
    }

    private int pagerY(boolean output) {
        return output ? menu.outLabelY() + 1 : menu.inLabelY() - 2;
    }

    private Button arrow(boolean output, int by) {
        int x = leftPos + pagerX(output) + (by < 0 ? 0 : ARROW + PAGE_TEXT_W);
        return addRenderableWidget(Button.builder(Component.literal(by < 0 ? "<" : ">"), b -> menu.turnPage(output, by))
                .bounds(x, topPos + pagerY(output), ARROW, ARROW)
                .tooltip(Tooltip.create(Component.translatable("gui.autofeeder.page_hint")))
                .build());
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(Button.builder(Component.translatable("gui.autofeeder.take_all"),
                        b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, MachineMenu.BUTTON_TAKE_ALL))
                .bounds(leftPos + imageWidth - 8 - BUTTON_W, topPos + menu.outLabelY() - 1, BUTTON_W, BUTTON_H)
                .build());
        inPrev = arrow(false, -1);
        inNext = arrow(false, 1);
        outPrev = arrow(true, -1);
        outNext = arrow(true, 1);
        updateArrows();
    }

    private void updateArrows() {
        inPrev.visible = inNext.visible = menu.inSlots() > 0 && menu.inPages() > 1;
        outPrev.visible = outNext.visible = menu.outPages() > 1;
        inPrev.active = menu.inPage() > 0;
        inNext.active = menu.inPage() < menu.inPages() - 1;
        outPrev.active = menu.outPage() > 0;
        outNext.active = menu.outPage() < menu.outPages() - 1;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateArrows();
    }

    /** This client's copy of the machine; it knows what is around, which the window itself does not. */
    @Nullable
    private MachineBlockEntity machine() {
        return minecraft != null && minecraft.level != null
                && minecraft.level.getBlockEntity(menu.pos()) instanceof MachineBlockEntity be ? be : null;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF000000);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, PANEL);
        for (Slot slot : menu.slots) {
            if (slot.isActive()) {
                g.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17, SLOT_DARK);
                g.fill(x + slot.x, y + slot.y, x + slot.x + 16, y + slot.y + 16, SLOT_FACE);
            }
        }
        pageBar(g, menu.inY(), menu.inRowsShown(), menu.inPage(), menu.inPages());
        pageBar(g, menu.outY(), menu.outRowsShown(), menu.outPage(), menu.outPages());
    }

    /** The strip at the right of a part with more than one page: where you are in it. */
    private void pageBar(GuiGraphics g, int top, int rowsShown, int page, int pages) {
        if (pages <= 1) {
            return;
        }
        int x = leftPos + BAR_X, y = topPos + top - 1;
        int height = rowsShown * MachineMenu.CELL;
        int thumb = Math.max(8, height / pages);
        int offset = (height - thumb) * page / (pages - 1);
        g.fill(x, y, x + BAR_W, y + height, TRACK);
        g.fill(x, y + offset, x + BAR_W, y + offset + thumb, THUMB);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY, TEXT, false);
        MachineBlockEntity be = machine();
        if (be != null) {
            Component missing = be.missing();
            Component status = missing != null ? missing : be.around();
            if (status != null) {
                // Beside the title, and never over it: what does not fit is cut off.
                int room = imageWidth - 16 - font.width(title) - 8;
                String text = status.getString();
                if (font.width(text) > room) {
                    text = font.plainSubstrByWidth(text, room - font.width("…")) + "…";
                }
                g.drawString(font, text, imageWidth - 8 - font.width(text), titleLabelY, missing != null ? WARN : TEXT, false);
            }
        }
        if (menu.inSlots() > 0) {
            g.drawString(font, Component.translatable("gui.autofeeder.loaded", count(0, menu.inSlots())), 8, menu.inLabelY(), TEXT, false);
            pageNumber(g, false, menu.inPage(), menu.inPages());
        }
        int made = count(menu.inSlots(), menu.inSlots() + menu.outSlots());
        g.drawString(font, Component.translatable("gui.autofeeder.made", made), 8, menu.outLabelY() + 2, TEXT, false);
        pageNumber(g, true, menu.outPage(), menu.outPages());
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, TEXT, false);
    }

    /** "2/5", centred between the two arrows. */
    private void pageNumber(GuiGraphics g, boolean output, int page, int pages) {
        if (pages > 1) {
            String text = (page + 1) + "/" + pages;
            int x = pagerX(output) + ARROW + (PAGE_TEXT_W - font.width(text)) / 2;
            g.drawString(font, text, x, pagerY(output) + 1, TEXT, false);
        }
    }

    private int count(int from, int to) {
        int n = 0;
        for (int i = from; i < to; i++) {
            n += menu.slots.get(i).getItem().getCount();
        }
        return n;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        double y = mouseY - topPos;
        int by = delta > 0 ? -1 : 1;
        // The label line above a part counts as the part, so the wheel works over "page 2 / 5" too.
        if (y >= menu.outLabelY() && y < menu.outY() + menu.outRowsShown() * MachineMenu.CELL) {
            menu.turnPage(true, by);
            return true;
        }
        if (menu.inSlots() > 0 && y >= menu.inLabelY() && y < menu.inY() + menu.inRowsShown() * MachineMenu.CELL) {
            menu.turnPage(false, by);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
