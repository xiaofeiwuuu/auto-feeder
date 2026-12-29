package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Fills containers from a tank of its own, which a line tank above it (or any pipe) keeps topped up. What it makes
 * is what it is set to: bottles, buckets, or red dye from blood, and nothing else. Without empty containers it
 * waits; it never turns the fluid into something that was not asked for. Nothing is used up until the result is
 * known to fit in its output slot, and from there it goes out of the front, onto a belt or into a container.
 */
public class LineBottlerBlockEntity extends BlockEntity implements InfoSource, Conveyor {
    private final LineTransfer transfer = new LineTransfer();

    @Override
    public LineTransfer transfer() {
        return transfer;
    }


    public enum Mode {
        BOTTLE(250), BUCKET(FluidType.BUCKET_VOLUME), DYE(250);

        public final int amount;

        Mode(int amount) {
            this.amount = amount;
        }
    }

    /** Why it stands still: 0 working or nothing to do, 1 no fluid, 2 no empties, 3 the output is full, 4 this fluid cannot be put up this way. */
    public static final int IDLE = 0, NO_FLUID = 1, NO_EMPTIES = 2, OUT_FULL = 3, CANNOT = 4;
    public static final int FILL_TICKS = 12;
    private static final int CAPACITY = 4 * FluidType.BUCKET_VOLUME;

    private final FluidTank tank = new FluidTank(CAPACITY) {
        @Override
        protected void onContentsChanged() {
            sync();
        }
    };
    private final ItemStackHandler empties = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return stack.is(Items.GLASS_BOTTLE) || stack.is(Items.BUCKET);
        }

        @Override
        protected void onContentsChanged(int slot) {
            sync();
        }
    };
    private final ItemStackHandler output = new ItemStackHandler(1) {
        @Override
        protected void onContentsChanged(int slot) {
            sync();
        }
    };
    private Mode mode = Mode.BOTTLE;
    private int state;
    private FluidStack lastDose = FluidStack.EMPTY;
    private long filledAt = -100;
    private long stuckSince = -1;
    private int why;
    private boolean stopped;

    private final LazyOptional<IFluidHandler> fluidCap = LazyOptional.of(() -> new IFluidHandler() { // in only: what is in here is for putting up
        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public @NotNull FluidStack getFluidInTank(int index) {
            return tank.getFluid();
        }

        @Override
        public int getTankCapacity(int index) {
            return CAPACITY;
        }

        @Override
        public boolean isFluidValid(int index, @NotNull FluidStack stack) {
            return tank.isFluidValid(stack);
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            return tank.fill(resource, action);
        }

        @Override
        public @NotNull FluidStack drain(FluidStack resource, FluidAction action) {
            return FluidStack.EMPTY;
        }

        @Override
        public @NotNull FluidStack drain(int maxDrain, FluidAction action) {
            return FluidStack.EMPTY;
        }
    });
    private final LazyOptional<IItemHandler> in = LazyOptional.of(() -> new Gate(true));
    private final LazyOptional<IItemHandler> out = LazyOptional.of(() -> new Gate(false));

    public LineBottlerBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.LINE_BOTTLER_BE.get(), pos, state);
    }

    public Direction facing() {
        return getBlockState().getValue(LineBottlerBlock.FACING);
    }

    public Mode mode() {
        return mode;
    }

    boolean wrongContainer() {
        ItemStack current = empties.getStackInSlot(0);
        return !current.isEmpty() && !current.is(container(mode));
    }

    boolean acceptsEmpty(ItemStack stack) {
        return !stack.isEmpty() && stack.is(container(mode));
    }

    FluidStack lastDose() {
        return lastDose;
    }

    public void nextMode() {
        mode = Mode.values()[(mode.ordinal() + 1) % Mode.values().length];
        state = IDLE;
        sync();
    }

    public void setMode(Mode mode) {
        this.mode = mode;
        sync();
    }

    public FluidTank tank() {
        return tank;
    }

    public ItemStackHandler empties() {
        return empties;
    }

    public ItemStackHandler output() {
        return output;
    }

    public int state() {
        return state;
    }

    /** What one filling gives of this fluid in this mode; empty when it cannot be put up that way. */
    static ItemStack product(Mode mode, FluidStack fluid) {
        if (fluid.isEmpty()) {
            return ItemStack.EMPTY;
        }
        return switch (mode) {
            case BOTTLE -> LineTankBlockEntity.bottleOf(fluid);
            case BUCKET -> {
                net.minecraft.world.item.Item bucket = fluid.getFluid().getBucket();
                yield bucket == Items.AIR ? ItemStack.EMPTY : new ItemStack(bucket);
            }
            case DYE -> String.valueOf(ForgeRegistries.FLUIDS.getKey(fluid.getFluid())).contains("blood") ? new ItemStack(Items.RED_DYE, 2) : ItemStack.EMPTY;
        };
    }

    private static net.minecraft.world.item.Item container(Mode mode) {
        return mode == Mode.BOTTLE ? Items.GLASS_BOTTLE : mode == Mode.BUCKET ? Items.BUCKET : Items.AIR;
    }

    void serverTick() {
        long now = level.getGameTime();
        if (now - filledAt == 8 && mode == Mode.BOTTLE)
            FactorySounds.play(level, worldPosition, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_HIT, 0.26F, 1.32F, 9);
        if ((now + worldPosition.asLong()) % 10 != 0) {
            return;
        }
        boolean off = !FloorPower.runs(level, worldPosition);
        if (off != stopped) {
            stopped = off;
            sync();
        }
        if (stopped) {
            return;
        }
        sendOut(now);
        int next = IDLE;
        ItemStack made = product(mode, tank.getFluid());
        net.minecraft.world.item.Item wanted = container(mode);
        if (tank.getFluidAmount() < mode.amount) {
            next = NO_FLUID;
        } else if (made.isEmpty()) {
            next = CANNOT;
        } else if (wanted != Items.AIR && !empties.getStackInSlot(0).is(wanted)) {
            next = NO_EMPTIES;
        } else if (!output.insertItem(0, made, true).isEmpty()) {
            next = OUT_FULL; // nothing is taken until what it makes has somewhere to go
        } else {
            if (wanted != Items.AIR) {
                empties.extractItem(0, 1, false);
            }
            lastDose = tank.drain(mode.amount, IFluidHandler.FluidAction.EXECUTE);
            output.insertItem(0, made, false);
            filledAt = now;
            FactorySounds.play(level, worldPosition, mode == Mode.BUCKET ? net.minecraft.sounds.SoundEvents.BUCKET_FILL : net.minecraft.sounds.SoundEvents.BOTTLE_FILL, 0.5F, 1F, 7);
            sync();
        }
        if (next != state) {
            state = next;
            sync();
        }
    }

    /** What has been filled goes out of the front; what the thing there does not take stays in the slot. */
    private void sendOut(long now) {
        ItemStack ready = output.getStackInSlot(0);
        if (ready.isEmpty()) {
            if (stuckSince >= 0) {
                stuckSince = -1;
                why = MOVING;
            }
            return;
        }
        Result result = Conveyor.push(level, worldPosition, facing(), ready, true);
        if (result.left().getCount() != ready.getCount()) {
            output.setStackInSlot(0, result.left());
            stuckSince = -1;
            why = MOVING;
        } else {
            why = result.why();
            if (stuckSince < 0) {
                stuckSince = now;
                sync();
            }
        }
    }

    /** How far through a filling the picture is, 0 to 1; over 1 when none is going on. */
    public float filling(float partialTick) {
        return level == null ? 2 : (level.getGameTime() - filledAt + partialTick) / FILL_TICKS;
    }

    @Override
    public List<BlockPos> outlets() {
        return List.of(Conveyor.target(level, worldPosition, facing(), true));
    }

    @Override
    public int worry() {
        if (stuckSince < 0 || level == null || output.getStackInSlot(0).isEmpty() || why == NO_TARGET) {
            return state == OUT_FULL ? 1 : 0; // nothing in front is a way to use it too: it fills its slot and is emptied by hand
        }
        long waited = level.getGameTime() - stuckSince;
        return waited >= ALARM_TICKS ? 2 : waited >= WAIT_TICKS ? 1 : 0;
    }

    @Nullable
    @Override
    public Component trouble() {
        ItemStack ready = output.getStackInSlot(0);
        return worry() == 0 ? null : Component.translatable("report.autofeeder.bottler_stuck", Conveyor.where(worldPosition), Conveyor.why(why == MOVING ? FULL : why), ready.getHoverName(), ready.getCount());
    }

    @Override
    public List<Component> describe() {
        List<Component> lines = new ArrayList<>();
        if (stopped) {
            lines.add(Component.translatable("info.autofeeder.conveyor.stopped").withStyle(ChatFormatting.RED));
        }
        lines.add(Component.translatable("info.autofeeder.bottler.mode." + mode.name().toLowerCase(java.util.Locale.ROOT)).withStyle(ChatFormatting.GOLD));
        FluidStack inside = tank.getFluid();
        lines.add(inside.isEmpty() ? Component.translatable("info.autofeeder.bottler.dry", CAPACITY / FluidType.BUCKET_VOLUME)
                : Component.translatable("info.autofeeder.tank.holds", LineTankBlockEntity.nameOf(inside), String.format("%.2f", inside.getAmount() / (float) FluidType.BUCKET_VOLUME), CAPACITY / FluidType.BUCKET_VOLUME));
        ItemStack waiting = empties.getStackInSlot(0);
        lines.add(Component.translatable("info.autofeeder.bottler.empties", waiting.isEmpty() ? Component.translatable("info.autofeeder.conveyor.empty") : Component.translatable("info.autofeeder.conveyor.pile", waiting.getHoverName(), waiting.getCount())).withStyle(ChatFormatting.GRAY));
        ItemStack ready = output.getStackInSlot(0);
        if (!ready.isEmpty()) {
            lines.add(Component.translatable("info.autofeeder.bottler.ready", ready.getHoverName(), ready.getCount()).withStyle(ChatFormatting.GRAY));
        }
        if (wrongContainer()) {
            lines.add(Component.translatable("info.autofeeder.bottler.swap").withStyle(ChatFormatting.YELLOW));
        } else if (state != IDLE) {
            lines.add(Component.translatable("info.autofeeder.bottler.state." + state).withStyle(state == NO_FLUID ? ChatFormatting.GRAY : ChatFormatting.RED));
        }
        lines.add(Component.translatable("info.autofeeder.bottler.hint").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        if (!tank.isEmpty()) tag.put("Tank", tank.writeToNBT(new CompoundTag()));
        tag.put("Empties", empties.serializeNBT());
        tag.put("Output", output.serializeNBT());
        tag.putInt("Mode", mode.ordinal());
        tag.putInt("State", state);
        tag.putLong("FilledAt", filledAt);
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
        if (tag.contains("Tank")) tank.readFromNBT(tag.getCompound("Tank"));
        else tank.setFluid(FluidStack.EMPTY);
        lastDose = tag.contains("Dose") ? FluidStack.loadFluidStackFromNBT(tag.getCompound("Dose")) : FluidStack.EMPTY;
        CompoundTag saved = tag.getCompound("Empties");
        saved.putInt("Size", 1);
        empties.deserializeNBT(saved);
        saved = tag.getCompound("Output");
        saved.putInt("Size", 1);
        output.deserializeNBT(saved);
        mode = Mode.values()[Math.max(0, Math.min(Mode.values().length - 1, tag.getInt("Mode")))];
        state = tag.getInt("State");
        filledAt = tag.contains("FilledAt") ? tag.getLong("FilledAt") : -100;
        why = tag.getInt("Why");
        stopped = tag.getBoolean("Stopped");
        stuckSince = tag.contains("Waited") ? (level == null ? 0 : level.getGameTime() - tag.getLong("Waited")) : -1;
    }

    @Override
    public @NotNull CompoundTag getUpdateTag() {
        CompoundTag tag = saveWithoutMetadata();
        if (!lastDose.isEmpty() && filling(0) < 1) tag.put("Dose", lastDose.writeToNBT(new CompoundTag()));
        return transfer.update(tag, level);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** Empties in at the sides, the back and the top; what is filled out at the bottom, for a hopper under it. */
    private final class Gate implements IItemHandler {
        private final boolean in;

        private Gate(boolean in) {
            this.in = in;
        }

        @Override
        public int getSlots() {
            return 1;
        }

        @Override
        public @NotNull ItemStack getStackInSlot(int slot) {
            return (in ? empties : output).getStackInSlot(0);
        }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            return in && acceptsEmpty(stack) ? empties.insertItem(0, stack, simulate) : stack;
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (in) return wrongContainer() ? empties.extractItem(0, amount, simulate) : ItemStack.EMPTY;
            return output.extractItem(0, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return 64;
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return in && acceptsEmpty(stack);
        }
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.FLUID_HANDLER && side != facing() && side != Direction.DOWN) {
            return fluidCap.cast();
        }
        if (cap == ForgeCapabilities.ITEM_HANDLER && side != facing()) {
            return (side == Direction.DOWN ? out : in).cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        fluidCap.invalidate();
        in.invalidate();
        out.invalidate();
    }
}
