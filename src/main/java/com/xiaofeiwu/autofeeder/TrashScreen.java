package com.xiaofeiwu.autofeeder;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/** Drawn with plain rectangles, so the mod needs no texture file for it. Client only. */
public class TrashScreen extends AbstractContainerScreen<TrashMenu> {

    private static final int PANEL = 0xFFC6C6C6;
    private static final int SLOT_DARK = 0xFF373737;
    private static final int SLOT_FACE = 0xFF8B8B8B;
    private static final int TEXT = 0xFF404040;
    private static final int HINT = 0xFF7A3030;

    public TrashScreen(TrashMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = 148;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelY = 10_000; // the hint below does the job of the "Inventory" label
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF000000);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, PANEL);
        for (Slot slot : menu.slots) {
            g.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17, SLOT_DARK);
            g.fill(x + slot.x, y + slot.y, x + slot.x + 16, y + slot.y + 16, SLOT_FACE);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY, TEXT, false);
        g.drawString(font, Component.translatable("gui.autofeeder.trash_hint"), 8, 19, HINT, false);
        g.drawString(font, Component.translatable("gui.autofeeder.trash_undo"), 30, 38, TEXT, false);
        g.drawString(font, Component.translatable("gui.autofeeder.trash_inventory"), 8, 55, TEXT, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
