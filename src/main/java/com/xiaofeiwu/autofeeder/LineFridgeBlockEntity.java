package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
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
 * A cold store for food: fifty-four slots that take what can be eaten (and what the tag autofeeder:fridge adds)
 * from a belt, a hopper or a hand, and give it to any of them. It is a store and nothing more: the game has no
 * spoiling for it to stop, and a stack that goes in comes out as it went in, tag and all.
 */
public class LineFridgeBlockEntity extends BlockEntity implements InfoSource, MenuProvider {

    public static final int SLOTS = 54;
    /** Duration of the intake indicator. */
    private static final int PULSE_TICKS = 16;
    private static final int SHOWN = 6;

    private final ItemStackHandler items = new ItemStackHandler(SLOTS) {
        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return keeps(stack);
        }

        @Override
        protected void onContentsChanged(int slot) {
            changed = true;
            setChanged();
        }
    };
    /** What other blocks see: the same slots, and the intake light pulses on delivery. */
    private final LazyOptional<IItemHandler> cap = LazyOptional.of(() -> new IItemHandler() {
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
            ItemStack left = items.insertItem(slot, stack, simulate);
            if (!simulate && left.getCount() != stack.getCount() && level != null) {
                arrivalUntil = level.getGameTime() + PULSE_TICKS;
            }
            return left;
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return items.extractItem(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return items.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return keeps(stack);
        }
    });
    private boolean changed;
    private long arrivalUntil;
    private int viewers;
    // what the clients are told: enough to draw it and to say how full it is
    private boolean open;
    private int used, count;
    private List<ItemStack> shown = List.of();
    private long openChangedAt = -100;

    public LineFridgeBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.LINE_FRIDGE_BE.get(), pos, state);
    }

    public static boolean keeps(ItemStack stack) {
        return stack.isEdible() || stack.is(ModRegistry.FRIDGE_TAG);
    }

    public Direction facing() {
        return getBlockState().getValue(LineFridgeBlock.FACING);
    }

    public ItemStackHandler items() {
        return items;
    }

    public int used() {
        return used;
    }

    public int count() {
        return count;
    }

    public List<ItemStack> shown() {
        return shown;
    }

    void viewer(int by) {
        viewers = Math.max(0, viewers + by);
    }

    void serverTick() {
        long now = level.getGameTime();
        boolean door = viewers > 0;
        if (door != open || changed && (now + worldPosition.asLong()) % 5 == 0) {
            if (door != open) {
                FactorySounds.play(level, worldPosition, door ? net.minecraft.sounds.SoundEvents.IRON_DOOR_OPEN : net.minecraft.sounds.SoundEvents.IRON_DOOR_CLOSE, 0.4F, 1.3F, 7);
            }
            if (door && !open && level instanceof net.minecraft.server.level.ServerLevel server) {
                var at = worldPosition.relative(facing());
                server.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD,
                        at.getX() + 0.5, at.getY() + 0.36, at.getZ() + 0.5, 5, 0.18, 0.12, 0.18, 0.008);
            }
            open = door;
            changed = false;
            recount();
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
    }

    private void recount() {
        used = 0;
        count = 0;
        List<ItemStack> kinds = new ArrayList<>();
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = items.getStackInSlot(i);
            if (stack.isEmpty()) {
                continue;
            }
            used++;
            count += stack.getCount();
            if (kinds.size() < SHOWN && kinds.stream().noneMatch(k -> k.is(stack.getItem()))) {
                kinds.add(new ItemStack(stack.getItem()));
            }
        }
        shown = kinds;
    }

    private int stockLimit;

    int stockLimit() { return stockLimit; }

    void setStockLimit(int slots) {
        stockLimit = Math.max(0, Math.min(SLOTS, slots));
        changed = true;
        setChanged();
    }

    boolean atLimit() {
        if (stockLimit == 0) return false;
        if (changed && level != null && !level.isClientSide) recount();
        return used >= stockLimit;
    }

    Component stockMessage() {
        return stockLimit == 0 ? Component.translatable("info.autofeeder.stock.off")
                : Component.translatable("info.autofeeder.stock", stockLimit, SLOTS);
    }

    public int comparator() {
        return used == 0 ? 0 : 1 + used * 14 / SLOTS;
    }

    boolean receiving() {
        return level != null && level.getGameTime() < arrivalUntil;
    }

    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(1);
    }

    /** How far open the door is drawn, 0 to 1. */
    public float door(float partialTick) {
        if (level == null) {
            return 0;
        }
        float t = Math.min(1, (level.getGameTime() - openChangedAt + partialTick) / 6F);
        t = t * t * (3 - 2 * t);
        return open ? t : 1 - t;
    }

    @Override
    public List<Component> describe() {
        List<Component> out = new ArrayList<>();
        out.add(Component.translatable("info.autofeeder.fridge.load", used, SLOTS, count).withStyle(used >= SLOTS ? ChatFormatting.RED : ChatFormatting.WHITE));
        if (stockLimit > 0) out.add(stockMessage().copy().withStyle(ChatFormatting.AQUA));
        for (ItemStack kind : shown) {
            out.add(Component.literal("  ").append(kind.getHoverName()).withStyle(ChatFormatting.GRAY));
        }
        out.add(Component.translatable("info.autofeeder.fridge.hint").withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    @Override
    public @NotNull Component getDisplayName() {
        return Component.translatable("block.autofeeder.line_fridge");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, @NotNull Inventory inventory, @NotNull Player player) {
        return new FridgeMenu(id, inventory, items, ContainerLevelAccess.create(level, worldPosition), this);
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("StockLimit", stockLimit);
        tag.put("Items", items.serializeNBT());
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        stockLimit = Math.max(0, Math.min(SLOTS, tag.getInt("StockLimit")));
        if (tag.contains("Items")) {
            CompoundTag saved = tag.getCompound("Items");
            saved.putInt("Size", SLOTS);
            items.deserializeNBT(saved);
            recount();
        }
        if (tag.contains("Open")) { // from the server, for drawing
            arrivalUntil = tag.getLong("Arrival");
            boolean was = open;
            open = tag.getBoolean("Open");
            used = tag.getInt("Used");
            count = tag.getInt("Count");
            List<ItemStack> kinds = new ArrayList<>();
            for (Tag entry : tag.getList("Shown", Tag.TAG_COMPOUND)) {
                kinds.add(ItemStack.of((CompoundTag) entry));
            }
            shown = kinds;
            if (was != open && level != null) {
                openChangedAt = level.getGameTime();
            }
        }
    }

    @Override
    public @NotNull CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag(); // not the contents: a client that opens it gets them through the menu
        tag.putInt("StockLimit", stockLimit);
        tag.putBoolean("Open", open);
        tag.putLong("Arrival", arrivalUntil);
        tag.putInt("Used", used);
        tag.putInt("Count", count);
        ListTag kinds = new ListTag();
        for (ItemStack kind : shown) {
            kinds.add(kind.save(new CompoundTag()));
        }
        tag.put("Shown", kinds);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> capability, @Nullable Direction side) {
        return capability == ForgeCapabilities.ITEM_HANDLER ? cap.cast() : super.getCapability(capability, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        cap.invalidate();
    }
}
