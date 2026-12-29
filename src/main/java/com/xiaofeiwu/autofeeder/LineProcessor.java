package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Shared feed port and back-pressure for the board and mill. The existing recipe buffers own all items. */
abstract class LineProcessor extends BlockEntity implements Conveyor {
    private final LineTransfer flight = new LineTransfer();
    private boolean linked;
    private long waiting = -1;
    private int reason;
    private LazyOptional<IItemHandler> input = LazyOptional.of(Feed::new);

    LineProcessor(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    abstract boolean acceptsMaterial(ItemStack sample);
    abstract int capacity(ItemStack sample);
    abstract void startBatch(ItemStack stack);

    public Direction facing() {
        return getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(1);
    }

    @Override public LineTransfer transfer() { return flight; }

    private final class Feed implements IItemHandler {
        @Override public int getSlots() { return 1; }
        @Override public int getSlotLimit(int slot) { return 64; }
        @Override public @NotNull ItemStack getStackInSlot(int slot) { return ItemStack.EMPTY; }
        @Override public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
        @Override public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return slot == 0 && !isRemoved() && level != null && !stack.isEmpty() && acceptsMaterial(stack);
        }
        @Override public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            if (!isItemValid(slot, stack)) return stack;
            int n = Math.min(capacity(stack), stack.getCount());
            if (n <= 0) return stack;
            if (!simulate) {
                linked = true;
                startBatch(stack.copyWithCount(n));
            }
            return stack.copyWithCount(stack.getCount() - n);
        }
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (!isRemoved() && cap == ForgeCapabilities.ITEM_HANDLER && side != facing() && side != Direction.DOWN)
            return input.cast();
        return super.getCapability(cap, side);
    }

    @Override public void invalidateCaps() {
        super.invalidateCaps();
        input.invalidate();
    }

    @Override public void reviveCaps() {
        super.reviveCaps();
        input = LazyOptional.of(Feed::new);
    }

    Direction exit() {
        BlockEntity below = level.getBlockEntity(worldPosition.below());
        return below != null && below.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).isPresent()
                ? Direction.DOWN : facing();
    }

    @Override public List<BlockPos> outlets() {
        Direction d = exit();
        return List.of(Conveyor.target(level, worldPosition, d, d != Direction.DOWN));
    }

    /** Keep legacy free drops only on an unconnected, manually or top-box fed machine. */
    boolean dispatch(List<ItemStack> output) {
        if (output.isEmpty()) return true;
        long now = level.getGameTime();
        if (waiting >= 0 && (now - waiting) % 5 != 0) return false;
        Direction dir = exit();
        boolean down = dir == Direction.DOWN;
        BlockPos to = Conveyor.target(level, worldPosition, dir, !down);
        if (!linked && !down && level.isLoaded(to) && level.getBlockEntity(to) != null) {
            linked = true;
            setChanged();
        }
        int blocked = MOVING;
        boolean changed = false;
        for (var it = output.listIterator(); it.hasNext();) {
            ItemStack stack = it.next();
            if (stack.isEmpty()) { it.remove(); continue; }
            if (!down && !linked && level.isLoaded(to)) {
                Block.popResourceFromFace(level, worldPosition, dir, stack);
                it.remove();
                changed = true;
                continue;
            }
            Result result = Conveyor.push(level, worldPosition, dir, stack, !down);
            changed |= result.left().getCount() != stack.getCount();
            if (result.left().isEmpty()) it.remove();
            else {
                it.set(result.left());
                blocked = result.why();
            }
        }
        if (blocked == MOVING) waiting = -1;
        else if (waiting < 0 || changed) waiting = now;
        if (changed || reason != blocked) {
            reason = blocked;
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
        return output.isEmpty();
    }

    @Override public int worry() {
        if (waiting < 0 || level == null) return 0;
        long age = level.getGameTime() - waiting;
        return age >= ALARM_TICKS ? 2 : age >= WAIT_TICKS ? 1 : 0;
    }

    @Override public Component trouble() {
        return worry() == 0 ? null : Component.translatable("info.autofeeder.processor.blocked",
                Conveyor.where(worldPosition), Conveyor.why(reason));
    }

    @Override protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("FloorLinked", linked);
        if (waiting >= 0) {
            tag.putLong("OutputWait", waiting);
            tag.putInt("OutputReason", reason);
        }
    }

    @Override public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        linked = tag.getBoolean("FloorLinked");
        waiting = tag.contains("OutputWait") ? tag.getLong("OutputWait") : -1;
        reason = tag.getInt("OutputReason");
        flight.read(tag);
    }
}
