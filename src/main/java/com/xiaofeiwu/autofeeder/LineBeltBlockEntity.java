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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * One cell of belt. It carries one pile at a time from where the pile came on (the back, a side, or above) to its
 * front, and hands it on there when the next thing has room; until then the pile waits at the end and the belts
 * behind fill up in turn. The pile is a real stack owned by this cell, saved with it; what a client sees is that
 * stack drawn at the place the time says it has reached.
 */
public class LineBeltBlockEntity extends BlockEntity implements InfoSource, Conveyor {
    private final LineTransfer transfer = new LineTransfer();

    @Override
    public LineTransfer transfer() {
        return transfer;
    }


    private ItemStack item = ItemStack.EMPTY;
    /** Ticks the pile has travelled on this cell; it can be handed on at {@link #travel()}. */
    private int progress;
    /** The side the pile came on by. */
    private Direction from = Direction.UP;
    /** A redstone signal stops a belt: the pile, the rollers and the surface stand still. */
    private boolean stopped;
    /** Since when the pile has waited at the end; -1 when it does not. */
    private long stuckSince = -1;
    private int why;
    /** Client: the game time the last news of this cell came, to count on from. */
    private long syncedAt = -1;
    private final LazyOptional<?>[] sides = new LazyOptional<?>[6];

    public LineBeltBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.LINE_BELT_BE.get(), pos, state);
    }

    public static int travel() {
        return FeederConfig.LINE_BELT_TICKS.get();
    }

    public Direction facing() {
        return getBlockState().getValue(LineBeltBlock.FACING);
    }

    public boolean rising() {
        return getBlockState().getValue(LineBeltBlock.SHAPE) == LineBeltBlock.Turn.RISING;
    }

    private boolean accepts(Direction side) {
        return !isRemoved() && side != Direction.DOWN && side != facing()
                && (!rising() || side == Direction.UP || side == facing().getOpposite());
    }

    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(1);
    }

    public ItemStack item() {
        return item;
    }

    public Direction from() {
        return from;
    }

    public boolean stopped() {
        return stopped;
    }

    /** Puts a pile on the belt, from that side. All of it or none: a cell carries one pile. */
    public boolean take(ItemStack stack, Direction side) {
        if (!item.isEmpty() || stack.isEmpty() || !accepts(side)) {
            return false;
        }
        item = stack.copy();
        progress = 0;
        from = side;
        stuckSince = -1;
        why = MOVING;
        sync();
        return true;
    }

    /** Takes the pile off: a player's hand, or the belt being broken. */
    public ItemStack removeItem() {
        ItemStack out = item;
        item = ItemStack.EMPTY;
        progress = 0;
        stuckSince = -1;
        why = MOVING;
        sync();
        return out;
    }

    /** The belt was turned with a pile on it: the pile stays, and leaves by the new front. */
    void turned(Direction front) {
        if (from == front) {
            from = front.getOpposite();
        }
        stuckSince = -1;
        sync();
    }

    void serverTick() {
        boolean off = !FloorPower.runs(level, worldPosition);
        if (off != stopped) {
            stopped = off;
            sync();
        }
        if (item.isEmpty() || stopped) {
            return;
        }
        if (progress == 0) FactorySounds.play(level, worldPosition, net.minecraft.sounds.SoundEvents.GRAVEL_STEP, 0.14F, 0.61F, 12);
        if (progress < travel() && ++progress < travel()) {
            return;
        }
        long now = level.getGameTime();
        if (stuckSince >= 0 && (now + worldPosition.asLong()) % 4 != 0) {
            return; // the way was shut a moment ago: a look every few ticks is enough
        }
        int before = item.getCount();
        Result result = Conveyor.push(level, worldPosition, facing(), item, true);
        boolean waits = !result.left().isEmpty();
        boolean news = result.left().getCount() != before || waits != (stuckSince >= 0) || waits && result.why() != why;
        item = result.left();
        why = waits ? result.why() : MOVING;
        if (!waits) {
            progress = 0;
            stuckSince = -1;
        } else if (stuckSince < 0 || result.left().getCount() != before) {
            stuckSince = now;
        }
        if (news) {
            sync();
        }
    }

    // ---- for drawing ------------------------------------------------------------------------------------

    /** How far along the cell the pile is, 0 to 1, as a client should draw it now. */
    public float shown(float partialTick) {
        return Math.min(1, ticksShown(partialTick) / travel());
    }

    /** How long a pile must have waited at the end before the belt under it is seen to stand: not for the moment a neighbour needs to move on. */
    public static final int JAM_TICKS = 10;

    /** The pile at the end cannot go on, and has not been able to for a moment. */
    public boolean jammed() {
        return !item.isEmpty() && stuckSince >= 0 && level != null && level.getGameTime() - stuckSince >= JAM_TICKS;
    }

    /** The time the surface has run by, for its moving pattern: it stands when the belt is stopped, and when what it carries cannot go on. */
    public float clock(float partialTick) {
        if (level == null) {
            return 0;
        }
        if (syncedAt < 0) {
            syncedAt = level.getGameTime();
        }
        return stopped ? syncedAt : jammed() ? stuckSince + JAM_TICKS : level.getGameTime() + partialTick;
    }

    private float ticksShown(float partialTick) {
        if (level == null) {
            return progress;
        }
        if (syncedAt < 0) {
            syncedAt = level.getGameTime();
        }
        return stopped ? progress : progress + (level.getGameTime() - syncedAt) + partialTick;
    }

    // ---- telling ----------------------------------------------------------------------------------------

    @Override
    public List<BlockPos> outlets() {
        return List.of(Conveyor.target(level, worldPosition, facing(), true));
    }

    @Override
    public int worry() {
        if (item.isEmpty() || stuckSince < 0 || level == null) {
            return 0;
        }
        long waited = level.getGameTime() - stuckSince;
        return waited >= ALARM_TICKS ? 2 : waited >= WAIT_TICKS ? 1 : 0;
    }

    @Nullable
    @Override
    public Component trouble() {
        return worry() == 0 ? null : Component.translatable("report.autofeeder.belt_stuck", Conveyor.where(worldPosition), Conveyor.why(why), item.getHoverName(), item.getCount());
    }

    @Override
    public List<Component> describe() {
        List<Component> out = new ArrayList<>();
        if (rising()) out.add(Component.translatable("message.autofeeder.belt.up").withStyle(ChatFormatting.AQUA));
        if (stopped) {
            out.add(Component.translatable("info.autofeeder.conveyor.stopped").withStyle(ChatFormatting.RED));
        }
        if (item.isEmpty()) {
            out.add(Component.translatable("info.autofeeder.conveyor.empty").withStyle(ChatFormatting.GRAY));
        } else {
            out.add(Component.translatable("info.autofeeder.conveyor.carrying", item.getHoverName(), item.getCount()));
            if (why != MOVING) {
                out.add(Conveyor.why(why).copy().withStyle(ChatFormatting.RED));
            }
        }
        out.add(Component.translatable("info.autofeeder.belt.hint").withStyle(ChatFormatting.DARK_GRAY));
        return out;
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
        if (!item.isEmpty()) {
            tag.put("Item", item.save(new CompoundTag()));
            tag.putInt("Progress", progress);
            tag.putInt("From", from.get3DDataValue());
            tag.putInt("Why", why);
            if (stuckSince >= 0 && level != null) {
                tag.putLong("Waited", level.getGameTime() - stuckSince);
            }
        }
        tag.putBoolean("Stopped", stopped);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        transfer.read(tag);
        item = tag.contains("Item") ? ItemStack.of(tag.getCompound("Item")) : ItemStack.EMPTY;
        progress = tag.getInt("Progress");
        from = tag.contains("From") ? Direction.from3DDataValue(tag.getInt("From")) : Direction.UP;
        why = tag.getInt("Why");
        stopped = tag.getBoolean("Stopped");
        stuckSince = tag.contains("Waited") ? (level == null ? 0 : level.getGameTime() - tag.getLong("Waited")) : -1;
        syncedAt = level == null ? -1 : level.getGameTime();
    }

    @Override
    public @NotNull CompoundTag getUpdateTag() {
        return transfer.update(saveWithoutMetadata(), level);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // ---- what other blocks see: a place to put one pile, from above, behind or a side ---------------------

    private IItemHandler handler(Direction side) {
        return new IItemHandler() {
            @Override
            public int getSlots() {
                return 1;
            }

            @Override
            public @NotNull ItemStack getStackInSlot(int slot) {
                return item;
            }

            @Override
            public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
                if (!item.isEmpty() || stack.isEmpty() || !accepts(side)) return stack;
                return simulate || take(stack, side) ? ItemStack.EMPTY : stack;
            }

            @Override
            public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
                return ItemStack.EMPTY; // a belt gives to what is in front of it, and to nothing else
            }

            @Override
            public int getSlotLimit(int slot) {
                return 64;
            }

            @Override
            public boolean isItemValid(int slot, @NotNull ItemStack stack) {
                return accepts(side);
            }
        };
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER && side != Direction.DOWN) {
            Direction by = side == null ? Direction.UP : side;
            if (sides[by.ordinal()] == null) {
                sides[by.ordinal()] = LazyOptional.of(() -> handler(by));
            }
            return sides[by.ordinal()].cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        for (int i = 0; i < sides.length; i++) {
            if (sides[i] != null) {
                sides[i].invalidate();
                sides[i] = null;
            }
        }
    }
}
