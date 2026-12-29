package com.xiaofeiwu.autofeeder;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The trash can's window: the player's inventory, where clicking an item destroys it (left: the whole stack, right:
 * one), and one extra slot holding what was destroyed last, to take it back from.
 */
public class TrashMenu extends AbstractContainerMenu {

    public static final int UNDO_SLOT = 0;
    public static final int INV_START = 1;
    public static final int INV_END = 37;

    // Where the slots are, in the window (see TrashScreen).
    public static final int UNDO_X = 8, UNDO_Y = 34, INV_X = 8, INV_Y = 66, HOTBAR_Y = 124;

    private final ContainerLevelAccess access;
    private final Container undo;

    /** The client side: the undo slot is filled in by the server's slot updates. */
    public TrashMenu(int id, Inventory inventory, FriendlyByteBuf buf) {
        this(id, inventory, new SimpleContainer(1), ContainerLevelAccess.NULL);
    }

    public TrashMenu(int id, Inventory inventory, Container undo, ContainerLevelAccess access) {
        super(ModRegistry.TRASH_MENU.get(), id);
        this.undo = undo;
        this.access = access;
        addSlot(new Slot(undo, 0, UNDO_X, UNDO_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false; // it only gives back
            }
        });
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, INV_X + col * 18, HOTBAR_Y));
        }
    }

    @Override
    public void clicked(int slotId, int button, ClickType type, Player player) {
        boolean inventorySlot = slotId >= INV_START && slotId < INV_END;
        if (inventorySlot && getCarried().isEmpty()) {
            if (type == ClickType.PICKUP || type == ClickType.QUICK_MOVE) {
                destroy(slotId, type == ClickType.QUICK_MOVE || button == 0, player);
            }
            return; // every other kind of click (swap, throw, drag, ...) on an item would move it: ignore them
        }
        super.clicked(slotId, button, type, player); // taking back from the undo slot, or putting a held item down
    }

    private void destroy(int slotId, boolean wholeStack, Player player) {
        Slot slot = slots.get(slotId);
        ItemStack stack = slot.getItem();
        if (stack.isEmpty()) {
            return;
        }
        ItemStack removed = slot.remove(wholeStack ? stack.getCount() : 1);
        rememberLast(removed);
        slot.setChanged();
        if (!player.level().isClientSide) {
            access.execute((level, pos) -> {
                level.playSound(null, pos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.3F, 1.5F);
                if (level instanceof ServerLevel server) {
                    server.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 3, 0.12, 0.05, 0.12, 0.02);
                }
            });
        }
    }

    /** Destroying several of the same thing in a row adds up in the undo slot; anything else replaces it. */
    private void rememberLast(ItemStack removed) {
        ItemStack last = undo.getItem(0);
        if (!last.isEmpty() && ItemStack.isSameItemSameTags(last, removed)
                && last.getCount() + removed.getCount() <= last.getMaxStackSize()) {
            last.grow(removed.getCount());
            undo.setChanged();
        } else {
            undo.setItem(0, removed.copy());
        }
    }

    /** Shift-click on the undo slot puts the item back in the inventory. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index != UNDO_SLOT) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(UNDO_SLOT);
        ItemStack stack = slot.getItem();
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack copy = stack.copy();
        if (!moveItemStackTo(stack, INV_START, INV_END, true)) {
            return ItemStack.EMPTY;
        }
        slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModRegistry.TRASH_CAN.get());
    }

    boolean shows(Container container) {
        return undo == container;
    }

    /** The lid stays up while the window is open. */
    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide) {
            access.execute((level, pos) -> {
                BlockState state = level.getBlockState(pos);
                if (state.is(ModRegistry.TRASH_CAN.get())) {
                    level.scheduleTick(pos, state.getBlock(), 4);
                }
            });
        }
    }
}
