package com.xiaofeiwu.autofeeder;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.SlotItemHandler;
import org.jetbrains.annotations.Nullable;

/** The cold store's window: its six rows over the player's inventory, like a large chest that takes only food. */
public class FridgeMenu extends AbstractContainerMenu {

    private final ContainerLevelAccess access;
    private final net.minecraft.world.inventory.DataSlot limit = net.minecraft.world.inventory.DataSlot.standalone();

    int stockLimit() { return limit.get(); }

    @Override
    public void broadcastChanges() {
        if (fridge != null) limit.set(fridge.stockLimit());
        super.broadcastChanges();
    }
    @Nullable
    private final LineFridgeBlockEntity fridge;

    /** Client side: the slots are filled by the server. */
    public FridgeMenu(int id, Inventory inventory, FriendlyByteBuf buf) {
        this(id, inventory, new ItemStackHandler(LineFridgeBlockEntity.SLOTS) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return LineFridgeBlockEntity.keeps(stack);
            }
        }, ContainerLevelAccess.NULL, null);
    }

    public FridgeMenu(int id, Inventory inventory, IItemHandler items, ContainerLevelAccess access, @Nullable LineFridgeBlockEntity fridge) {
        super(ModRegistry.FRIDGE_MENU.get(), id);
        this.access = access;
        this.fridge = fridge;
        if (fridge != null) limit.set(fridge.stockLimit());
        addDataSlot(limit);
        for (int row = 0; row < 6; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new SlotItemHandler(items, column + row * 9, 8 + column * 18, 18 + row * 18));
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + row * 9 + 9, 8 + column * 18, 140 + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, 8 + column * 18, 198));
        }
        if (fridge != null) {
            fridge.viewer(1); // the door stands open while somebody looks inside
        }
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (fridge != null) {
            fridge.viewer(-1);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int own = LineFridgeBlockEntity.SLOTS;
        if (index < own ? !moveItemStackTo(stack, own, slots.size(), true) : !moveItemStackTo(stack, 0, own, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModRegistry.LINE_FRIDGE.get());
    }
}
