package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.SlotItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * The window of a machine: what is loaded on top, what it made below, then the player's inventory. A machine can
 * hold far more than fits on a screen (the milker: 128 buckets of milk), so both parts show a few rows at a time and
 * the mouse wheel turns the page. Pages rather than row-by-row scrolling because a slot cannot be moved once made:
 * every slot keeps its place on its page, and only the slots of the page in view are switched on.
 */
public class MachineMenu extends AbstractContainerMenu {

    public static final int COLUMNS = 9;
    public static final int CELL = 18;
    public static final int LEFT = 8;
    public static final int IN_ROWS_SHOWN = 2;
    public static final int OUT_ROWS_SHOWN = 3;
    /** The button that moves everything made into the player's inventory. */
    public static final int BUTTON_TAKE_ALL = 0;

    private static final int TITLE_HEIGHT = 17;
    private static final int LABEL_HEIGHT = 11;
    private static final int OUT_LABEL_HEIGHT = 16; // taller: the take-all button sits on this line

    private final BlockPos pos;
    private final int inSlots;
    private final int outSlots;
    @Nullable
    private final MachineBlockEntity machine; // the server's; on a client the screen looks its own copy up
    private final Player player;
    private final boolean pages; // only a client's window hides the pages that are not in view
    private int inPage;
    private int outPage;

    /** Client side: empty stand-ins of the right size, filled by the server's slot updates. */
    public MachineMenu(int id, Inventory inventory, FriendlyByteBuf buf) {
        this(id, inventory, buf.readBlockPos(), new ItemStackHandler(buf.readVarInt()), new ItemStackHandler(buf.readVarInt()), null);
    }

    public MachineMenu(int id, Inventory inventory, MachineBlockEntity machine) {
        this(id, inventory, machine.getBlockPos(), machine.input(), machine.output(), machine);
    }

    private MachineMenu(int id, Inventory inventory, BlockPos pos, IItemHandler in, IItemHandler out, @Nullable MachineBlockEntity machine) {
        super(ModRegistry.MACHINE_MENU.get(), id);
        this.pos = pos;
        this.inSlots = in.getSlots();
        this.outSlots = out.getSlots();
        this.machine = machine;
        this.player = inventory.player;
        this.pages = machine == null;
        for (int i = 0; i < inSlots; i++) {
            addSlot(new MachineSlot(in, i, false, inY(), IN_ROWS_SHOWN));
        }
        for (int i = 0; i < outSlots; i++) {
            addSlot(new MachineSlot(out, i, true, outY(), OUT_ROWS_SHOWN));
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < COLUMNS; col++) {
                addSlot(new Slot(inventory, col + row * COLUMNS + COLUMNS, LEFT + col * CELL, inventoryY() + row * CELL));
            }
        }
        for (int col = 0; col < COLUMNS; col++) {
            addSlot(new Slot(inventory, col, LEFT + col * CELL, hotbarY()));
        }
    }

    // ---- where things are; the screen draws by the same numbers ----------------------------------------

    public BlockPos pos() {
        return pos;
    }

    public int inSlots() {
        return inSlots;
    }

    public int outSlots() {
        return outSlots;
    }

    private static int rows(int slots) {
        return (slots + COLUMNS - 1) / COLUMNS;
    }

    public int inRowsShown() {
        return Math.min(IN_ROWS_SHOWN, rows(inSlots));
    }

    public int outRowsShown() {
        return Math.min(OUT_ROWS_SHOWN, rows(outSlots));
    }

    public int inLabelY() {
        return TITLE_HEIGHT;
    }

    public int inY() {
        return inLabelY() + LABEL_HEIGHT;
    }

    /** A machine with nothing to load (the egg collector) has no top part at all. */
    public int outLabelY() {
        return inSlots == 0 ? TITLE_HEIGHT : inY() + inRowsShown() * CELL + 4;
    }

    public int outY() {
        return outLabelY() + OUT_LABEL_HEIGHT;
    }

    public int inventoryLabelY() {
        return outY() + outRowsShown() * CELL + 4;
    }

    public int inventoryY() {
        return inventoryLabelY() + LABEL_HEIGHT;
    }

    public int hotbarY() {
        return inventoryY() + 3 * CELL + 4;
    }

    public int height() {
        return hotbarY() + CELL + 5;
    }

    public int inPage() {
        return inPage;
    }

    public int outPage() {
        return outPage;
    }

    public int inPages() {
        return Math.max(1, (rows(inSlots) + IN_ROWS_SHOWN - 1) / IN_ROWS_SHOWN);
    }

    public int outPages() {
        return Math.max(1, (rows(outSlots) + OUT_ROWS_SHOWN - 1) / OUT_ROWS_SHOWN);
    }

    /** Turns the page of the top part ({@code output} false) or the bottom part. Client only. */
    public void turnPage(boolean output, int by) {
        if (output) {
            outPage = Math.max(0, Math.min(outPages() - 1, outPage + by));
        } else {
            inPage = Math.max(0, Math.min(inPages() - 1, inPage + by));
        }
    }

    /** A slot of the machine. One on a page that is not in view is switched off: neither drawn nor clickable. */
    private final class MachineSlot extends SlotItemHandler {
        final boolean output;
        final int page;

        MachineSlot(IItemHandler handler, int index, boolean output, int top, int rowsShown) {
            super(handler, index, LEFT + (index % COLUMNS) * CELL, top + (index / COLUMNS % rowsShown) * CELL);
            this.output = output;
            this.page = index / COLUMNS / rowsShown;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return !output && accepts(stack) && super.mayPlace(stack);
        }

        @Override
        public boolean isActive() {
            return !pages || page == (output ? outPage : inPage);
        }

        @Override
        public void setChanged() {
            // Shift-clicking merges into the stack that is already there without telling the inventory behind it,
            // and then the machine would neither save nor show the change.
            if (machine != null) {
                machine.markChanged();
            }
        }
    }

    /** Whether the machine takes this as a tool or container. A client asks its copy of the machine. */
    private boolean accepts(ItemStack stack) {
        MachineBlockEntity be = machine != null ? machine
                : player.level().getBlockEntity(pos) instanceof MachineBlockEntity m ? m : null;
        return be == null || be.isInputValid(stack);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int machineSlots = inSlots + outSlots;
        if (index < machineSlots) {
            if (!moveItemStackTo(stack, machineSlots, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (inSlots == 0 || !accepts(stack) || !moveItemStackTo(stack, 0, inSlots, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (stack.getCount() == before.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.onTake(player, stack);
        return before;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == BUTTON_TAKE_ALL && machine != null) {
            MachineBlock.giveWhatFits(player, machine.output());
            return true;
        }
        return false;
    }

    @Override
    public boolean stillValid(Player player) {
        return machine == null || (!machine.isRemoved() && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0);
    }
}
