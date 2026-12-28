package com.xiaofeiwu.autofeeder;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * The claw machine's small panel (sneak + right-click): the mode, what the claw is doing, how many animals and how much
 * food, a button to change the mode and one to let the animals out. The claw itself is steered by sitting at the
 * machine, so that the player can watch it: this window is never needed for playing. Client only.
 */
public class ClawScreen extends AbstractContainerScreen<ClawMenu> {

    private static final int PANEL = 0xFFC6C6C6;
    private static final int TEXT = 0xFF404040;
    private static final int HINT = 0xFF7A3030;

    private Button mode, release;

    public ClawScreen(ClawMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 170;
        this.imageHeight = 104;
        this.inventoryLabelY = 10_000;
        this.titleLabelY = 6;
    }

    @Override
    protected void init() {
        super.init();
        mode = addRenderableWidget(Button.builder(Component.empty(), b -> press(ClawMachineBlockEntity.BTN_MODE)).bounds(leftPos + 8, topPos + 62, 74, 20).build());
        release = addRenderableWidget(Button.builder(Component.translatable("gui.autofeeder.claw_release"), b -> press(ClawMachineBlockEntity.BTN_RELEASE)).bounds(leftPos + 88, topPos + 62, 74, 20).build());
    }

    private void press(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        boolean idle = menu.phase() == 0;
        mode.active = idle;
        release.active = idle;
        mode.setMessage(Component.translatable(menu.mode() == 0 ? "gui.autofeeder.claw_switch_to_play" : "gui.autofeeder.claw_switch_to_factory"));
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF000000);
        g.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + imageHeight - 1, PANEL);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 8, 6, TEXT, false);
        boolean factory = menu.mode() == ClawMachineBlockEntity.Mode.FACTORY.ordinal();
        g.drawString(font, Component.translatable(factory ? "gui.autofeeder.claw_factory_on" : "gui.autofeeder.claw_play_on"), 8, 18, factory ? HINT : TEXT, false);
        g.drawString(font, Component.translatable("gui.autofeeder.claw_phase_" + menu.phase()), 8, 30, TEXT, false);
        g.drawString(font, Component.translatable("gui.autofeeder.claw_animals", menu.animals()), 8, 42, TEXT, false);
        g.drawString(font, Component.translatable("gui.autofeeder.claw_food", menu.food()), 8, 52, TEXT, false);
        g.drawString(font, Component.translatable("gui.autofeeder.claw_how"), 8, 88, HINT, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
