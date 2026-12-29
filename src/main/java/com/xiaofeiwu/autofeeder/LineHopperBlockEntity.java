package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The hopper under an arm: four piles of room, open at the top, a spout on one side. What falls in is pushed out of
 * the spout, a pile at a time, onto a belt or into a container. Full, it says so by taking no more, and the arm's
 * own way of dealing with that (hold, drop or stop the line) does the rest.
 */
public class LineHopperBlockEntity extends BlockEntity implements InfoSource, Conveyor {
    private final LineTransfer transfer = new LineTransfer();

    @Override
    public LineTransfer transfer() {
        return transfer;
    }


    public static final int SLOTS = 10;
    /** Ticks between two piles out of the spout. */
    private static final int PACE = 4;

    private final ItemStackHandler items = new ItemStackHandler(SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            sync();
        }
    };
    /** What an arm has let go of is still in the air until then: it is neither shown nor sent on before. */
    private long holdUntil;
    float bounce(float partial) {
        float t = (level.getGameTime() - holdUntil + partial) / 5F;
        return holdUntil == 0 || t <= 0 || t >= 1 ? 0 : net.minecraft.util.Mth.sin(t * net.minecraft.util.Mth.PI) * (1 - t) * 0.13F;
    }
    private long stuckSince = -1;
    private int why;
    private boolean stopped;

    private final LazyOptional<IItemHandler> in = LazyOptional.of(() -> new Gate(true));
    private final LazyOptional<IItemHandler> out = LazyOptional.of(() -> new Gate(false));

    public LineHopperBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.LINE_HOPPER_BE.get(), pos, state);
    }

    public Direction facing() {
        return getBlockState().getValue(LineHopperBlock.FACING);
    }

    public ItemStackHandler items() {
        return items;
    }

    public int used() {
        int n = 0;
        for (int i = 0; i < SLOTS; i++) {
            n += items.getStackInSlot(i).isEmpty() ? 0 : 1;
        }
        return n;
    }

    public int count() {
        int n = 0;
        for (int i = 0; i < SLOTS; i++) {
            n += items.getStackInSlot(i).getCount();
        }
        return n;
    }

    /** The pile that goes out next. */
    public ItemStack first() {
        for (int i = 0; i < SLOTS; i++) {
            if (!items.getStackInSlot(i).isEmpty()) {
                return items.getStackInSlot(i);
            }
        }
        return ItemStack.EMPTY;
    }

    /** An arm above has just let something fall: it takes this long to get here. */
    void incoming(int ticks) {
        holdUntil = Math.max(holdUntil, level.getGameTime() + ticks);
        sync();
    }

    /** Whether something is on its way down and not here yet. */
    public boolean receiving() {
        return level != null && level.getGameTime() < holdUntil;
    }

    void serverTick() {
        long now = level.getGameTime();
        if ((now + worldPosition.asLong()) % PACE != 0) {
            return;
        }
        boolean off = !FloorPower.runs(level, worldPosition);
        if (off != stopped) {
            stopped = off;
            sync();
        }
        if (stopped || now < holdUntil + 4) {
            return;
        }
        for (int slot = 0; slot < SLOTS; slot++) {
            ItemStack pile = items.getStackInSlot(slot);
            if (pile.isEmpty()) {
                continue;
            }
            Result result = Conveyor.push(level, worldPosition, facing(), pile, false);
            boolean moved = result.left().getCount() != pile.getCount();
            boolean waits = !moved;
            boolean news = waits != (stuckSince >= 0) || waits && result.why() != why;
            if (moved) {
                stuckSince = -1;
                why = MOVING;
                items.setStackInSlot(slot, result.left()); // tells the clients, too
            } else {
                why = result.why();
                if (stuckSince < 0) {
                    stuckSince = now;
                }
                if (news) {
                    sync();
                }
            }
            return; // one pile a turn, the oldest first: the rest wait behind it
        }
        if (stuckSince >= 0) {
            stuckSince = -1;
            why = MOVING;
            sync();
        }
    }

    // ---- telling ----------------------------------------------------------------------------------------

    public boolean stuck() {
        return stuckSince >= 0 && level != null && level.getGameTime() - stuckSince >= WAIT_TICKS;
    }

    public boolean stopped() {
        return stopped;
    }

    @Override
    public List<BlockPos> outlets() {
        return List.of(worldPosition.relative(facing()));
    }

    @Override
    public int worry() {
        if (stuckSince < 0 || level == null || count() == 0) {
            return 0;
        }
        long waited = level.getGameTime() - stuckSince;
        return waited >= ALARM_TICKS ? 2 : waited >= WAIT_TICKS ? 1 : 0;
    }

    @Nullable
    @Override
    public Component trouble() {
        ItemStack pile = first();
        return worry() == 0 ? null : Component.translatable("report.autofeeder.hopper_stuck", Conveyor.where(worldPosition), Conveyor.why(why), pile.getHoverName(), count(), used(), SLOTS);
    }

    @Override
    public List<Component> describe() {
        List<Component> lines = new ArrayList<>();
        if (stopped) {
            lines.add(Component.translatable("info.autofeeder.conveyor.stopped").withStyle(ChatFormatting.RED));
        }
        lines.add(Component.translatable("info.autofeeder.hopper.load", used(), SLOTS, count()).withStyle(used() == SLOTS ? ChatFormatting.RED : ChatFormatting.WHITE));
        for (int i = 0; i < SLOTS; i++) {
            ItemStack pile = items.getStackInSlot(i);
            if (!pile.isEmpty()) {
                lines.add(Component.translatable("info.autofeeder.conveyor.pile", pile.getHoverName(), pile.getCount()).withStyle(ChatFormatting.GRAY));
            }
        }
        if (why != MOVING && count() > 0) {
            lines.add(Conveyor.why(why).copy().withStyle(ChatFormatting.RED));
        }
        lines.add(Component.translatable("info.autofeeder.hopper.hint").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    // ---- saving and sending -----------------------------------------------------------------------------

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Items", items.serializeNBT());
        tag.putLong("HoldUntil", holdUntil);
        tag.putInt("Why", why);
        tag.putBoolean("Stopped", stopped);
        if (stuckSince >= 0 && level != null) {
            tag.putLong("Waited", level.getGameTime() - stuckSince);
        }
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        transfer.read(tag);
        CompoundTag saved = tag.getCompound("Items");
        saved.putInt("Size", SLOTS);
        items.deserializeNBT(saved);
        holdUntil = tag.getLong("HoldUntil");
        why = tag.getInt("Why");
        stopped = tag.getBoolean("Stopped");
        stuckSince = tag.contains("Waited") ? (level == null ? 0 : level.getGameTime() - tag.getLong("Waited")) : -1;
    }

    @Override
    public @NotNull CompoundTag getUpdateTag() {
        return transfer.update(saveWithoutMetadata(), level);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** In at the top and the closed sides, out at the bottom (for a vanilla hopper under it); the spout is its own. */
    private final class Gate implements IItemHandler {
        private final boolean in;

        private Gate(boolean in) {
            this.in = in;
        }

        @Override
        public int getSlots() {
            return SLOTS;
        }

        @Override
        public @NotNull ItemStack getStackInSlot(int slot) {
            return items.getStackInSlot(slot);
        }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            return in ? items.insertItem(slot, stack, simulate) : stack;
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return in || receiving() ? ItemStack.EMPTY : items.extractItem(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return items.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return in;
        }
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER && side != facing()) {
            return (side == Direction.DOWN ? out : in).cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        in.invalidate();
        out.invalidate();
    }
}
