package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds what a player destroyed last, so an accident can be undone from the window (see {@link TrashMenu}).
 * Anything a hopper pushes in is destroyed and not remembered: a belt of items would wipe the memory at once.
 */
public class TrashCanBlockEntity extends BlockEntity implements MenuProvider {

    private long lidUntil;
    // Only conveyor deliveries require an explicit sample. Plain hoppers and players retain their old behaviour.
    private final java.util.List<ItemStack> waste = new java.util.ArrayList<>();

    boolean permits(ItemStack stack) {
        return waste.stream().anyMatch(sample -> ItemStack.isSameItemSameTags(sample, stack));
    }

    int toggleWaste(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        boolean removed = waste.removeIf(sample -> ItemStack.isSameItemSameTags(sample, stack));
        if (!removed) {
            if (waste.size() >= 8) return 0;
            waste.add(stack.copyWithCount(1));
        }
        setChanged();
        return removed ? -1 : 1;
    }

    void openForDelivery(int ticks) {
        lidUntil = level.getGameTime() + ticks;
        if (!getBlockState().getValue(TrashCanBlock.OPEN)) {
            level.setBlock(worldPosition, getBlockState().setValue(TrashCanBlock.OPEN, true), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
        level.scheduleTick(worldPosition, getBlockState().getBlock(), ticks);
    }

    boolean keepLidOpen() {
        long remaining = lidUntil - level.getGameTime();
        if (remaining > 0) {
            level.scheduleTick(worldPosition, getBlockState().getBlock(), (int) remaining);
            return true;
        }
        return level.players().stream().anyMatch(p -> p.containerMenu instanceof TrashMenu menu && menu.shows(undo));
    }

    /** The one slot of "what was destroyed last"; tells the block entity when it changes so it gets saved. */
    private final SimpleContainer undo = new SimpleContainer(1) {
        @Override
        public void setChanged() {
            super.setChanged();
            TrashCanBlockEntity.this.setChanged();
        }
    };

    /** Accepts everything and keeps nothing: this is what hoppers and pipes see. */
    private final LazyOptional<IItemHandler> voidHandler = LazyOptional.of(() -> new IItemHandler() {
        @Override
        public int getSlots() {
            return 1;
        }

        @Override
        public @NotNull ItemStack getStackInSlot(int slot) {
            return ItemStack.EMPTY;
        }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            return ItemStack.EMPTY;
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 64;
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return true;
        }
    });

    public TrashCanBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.TRASH_CAN_BE.get(), pos, state);
    }

    public SimpleContainer undoContainer() {
        return undo;
    }

    @Override
    public @NotNull Component getDisplayName() {
        return Component.translatable("container.autofeeder.trash_can");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, @NotNull Inventory inventory, @NotNull Player player) {
        return new TrashMenu(id, inventory, undo, ContainerLevelAccess.create(level, worldPosition));
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        net.minecraft.nbt.ListTag samples = new net.minecraft.nbt.ListTag();
        for (ItemStack stack : waste) samples.add(stack.save(new CompoundTag()));
        tag.put("BeltWaste", samples);
        if (!undo.getItem(0).isEmpty()) {
            tag.put("Last", undo.getItem(0).save(new CompoundTag()));
        }
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        waste.clear();
        for (var entry : tag.getList("BeltWaste", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            ItemStack stack = ItemStack.of((CompoundTag) entry);
            if (!stack.isEmpty() && waste.size() < 8) waste.add(stack);
        }
        undo.setItem(0, tag.contains("Last") ? ItemStack.of(tag.getCompound("Last")) : ItemStack.EMPTY);
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return voidHandler.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        voidHandler.invalidate();
    }
}
