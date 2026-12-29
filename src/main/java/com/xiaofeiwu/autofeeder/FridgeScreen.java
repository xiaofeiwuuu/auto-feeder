package com.xiaofeiwu.autofeeder;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/** Drawn with plain rectangles, like the trash can's window. Client only. */
public class FridgeScreen extends AbstractContainerScreen<FridgeMenu> {

    public FridgeScreen(FridgeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = 222;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelY = 128;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF000000);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, 0xFFC6C6C6);
        g.fill(x + 4, y + 15, x + imageWidth - 4, y + 127, 0xFFB4C8D6); // the cold part
        for (Slot slot : menu.slots) {
            g.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17, 0xFF373737);
            g.fill(x + slot.x, y + slot.y, x + slot.x + 16, y + slot.y + 16, 0xFF8B8B8B);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        int used = 0;
        for (int i = 0; i < LineFridgeBlockEntity.SLOTS; i++) {
            used += menu.slots.get(i).hasItem() ? 1 : 0;
        }
        g.drawString(font, title, titleLabelX, titleLabelY, 0xFF404040, false);
        Component load = Component.translatable("gui.autofeeder.fridge_load", used, LineFridgeBlockEntity.SLOTS);
        g.drawString(font, load, imageWidth - 8 - font.width(load), titleLabelY, used >= LineFridgeBlockEntity.SLOTS ? 0xFF7A3030 : 0xFF404040, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFF404040, false);
    }
}
