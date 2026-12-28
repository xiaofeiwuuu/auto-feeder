package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

/**
 * The claw machine's window. It has no slots: the buttons go to the server as vanilla menu button clicks, and four
 * numbers (mode, what the claw is doing, animals inside, food stored) come back to be shown.
 */
public class ClawMenu extends AbstractContainerMenu {

    private final ContainerData data;
    private final ContainerLevelAccess access;
    private final BlockPos origin;

    /** The client side. */
    public ClawMenu(int id, Inventory inventory, FriendlyByteBuf buf) {
        this(id, inventory, new SimpleContainerData(4), ContainerLevelAccess.NULL, buf.readBlockPos());
    }

    public ClawMenu(int id, Inventory inventory, ContainerData data, ContainerLevelAccess access, BlockPos origin) {
        super(ModRegistry.CLAW_MENU.get(), id);
        this.data = data;
        this.access = access;
        this.origin = origin;
        addDataSlots(data);
    }

    public int mode() {
        return data.get(0);
    }

    public int phase() {
        return data.get(1);
    }

    public int animals() {
        return data.get(2);
    }

    public int food() {
        return data.get(3);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        access.execute((level, pos) -> {
            if (level.getBlockEntity(origin) instanceof ClawMachineBlockEntity machine) {
                machine.operate(id, player);
            }
        });
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModRegistry.CLAW_MACHINE.get());
    }
}
