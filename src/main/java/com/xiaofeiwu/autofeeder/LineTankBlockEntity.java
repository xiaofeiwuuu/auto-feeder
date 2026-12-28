package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** One block of tank. Whoever asks it for fluid handling gets the whole column it stands in: it fills from the bottom up. */
public class LineTankBlockEntity extends BlockEntity implements InfoSource {

    /** What one block holds, in buckets. */
    public static final int BUCKETS = 32;
    private static final int TALLEST = 16;

    private final FluidTank tank = new FluidTank(BUCKETS * FluidType.BUCKET_VOLUME) {
        @Override
        protected void onContentsChanged() {
            setChanged();
            if (level != null && !level.isClientSide) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
                level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
            }
        }
    };
    private final IFluidHandler column = new Column();
    private final LazyOptional<IFluidHandler> cap = LazyOptional.of(() -> column);

    public LineTankBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.LINE_TANK_BE.get(), pos, state);
    }

    /** What is in this one block. */
    public FluidStack fluid() {
        return tank.getFluid();
    }

    public IFluidHandler column() {
        return column;
    }

    public int comparator() {
        return tank.getFluidAmount() == 0 ? 0 : 1 + tank.getFluidAmount() * 14 / tank.getCapacity();
    }

    /** The tanks of this column, the lowest first. */
    private List<LineTankBlockEntity> tanks() {
        List<LineTankBlockEntity> out = new ArrayList<>();
        if (level == null) {
            out.add(this);
            return out;
        }
        BlockPos at = worldPosition;
        for (int i = 0; i < TALLEST && level.getBlockEntity(at.below()) instanceof LineTankBlockEntity; i++) {
            at = at.below();
        }
        for (int i = 0; i < TALLEST && level.getBlockEntity(at) instanceof LineTankBlockEntity one; i++) {
            out.add(one);
            at = at.above();
        }
        return out;
    }

    private final class Column implements IFluidHandler {
        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public @NotNull FluidStack getFluidInTank(int index) {
            FluidStack sum = FluidStack.EMPTY;
            for (LineTankBlockEntity one : tanks()) {
                if (!one.tank.isEmpty()) {
                    if (sum.isEmpty()) {
                        sum = one.tank.getFluid().copy();
                    } else if (sum.isFluidEqual(one.tank.getFluid())) {
                        sum.grow(one.tank.getFluidAmount());
                    }
                }
            }
            return sum;
        }

        @Override
        public int getTankCapacity(int index) {
            return tanks().size() * tank.getCapacity();
        }

        @Override
        public boolean isFluidValid(int index, @NotNull FluidStack stack) {
            FluidStack inside = getFluidInTank(0);
            return inside.isEmpty() || inside.isFluidEqual(stack);
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            if (resource.isEmpty() || !isFluidValid(0, resource)) {
                return 0;
            }
            FluidStack left = resource.copy();
            for (LineTankBlockEntity one : tanks()) {
                left.shrink(one.tank.fill(left, action));
                if (left.isEmpty()) {
                    break;
                }
            }
            return resource.getAmount() - left.getAmount();
        }

        @Override
        public @NotNull FluidStack drain(FluidStack resource, FluidAction action) {
            return resource.isEmpty() || !resource.isFluidEqual(getFluidInTank(0)) ? FluidStack.EMPTY : drain(resource.getAmount(), action);
        }

        @Override
        public @NotNull FluidStack drain(int maxDrain, FluidAction action) {
            FluidStack out = FluidStack.EMPTY;
            List<LineTankBlockEntity> all = tanks();
            for (int i = all.size() - 1; i >= 0 && maxDrain > 0; i--) { // from the top down
                FluidStack got = all.get(i).tank.drain(maxDrain, action);
                if (got.isEmpty()) {
                    continue;
                }
                if (out.isEmpty()) {
                    out = got;
                } else {
                    out.grow(got.getAmount());
                }
                maxDrain -= got.getAmount();
            }
            return out;
        }
    }

    public Component summary() {
        FluidStack inside = column.getFluidInTank(0);
        int room = column.getTankCapacity(0) / FluidType.BUCKET_VOLUME;
        return inside.isEmpty() ? Component.translatable("info.autofeeder.tank.empty", room)
                : Component.translatable("info.autofeeder.tank.holds", inside.getDisplayName(), String.format("%.1f", inside.getAmount() / (float) FluidType.BUCKET_VOLUME), room);
    }

    @Override
    public List<Component> describe() {
        List<Component> out = new ArrayList<>();
        out.add(summary());
        out.add(Component.translatable("info.autofeeder.tank.hint").withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tank.writeToNBT(tag);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        tank.readFromNBT(tag);
    }

    @Override
    public @NotNull CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> wanted, @Nullable Direction side) {
        return wanted == ForgeCapabilities.FLUID_HANDLER ? cap.cast() : super.getCapability(wanted, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        cap.invalidate();
    }
}
