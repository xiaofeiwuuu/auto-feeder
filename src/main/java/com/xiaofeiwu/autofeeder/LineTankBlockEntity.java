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
    /** What the block under the column does with what is in it: 0 nothing, 1 a pipe or tank, 2 thrown away, 3 bottled, 4 made into dye, 5 the box is full. */
    private int outlet;
    private boolean refreshEnds = true;
    private long fillStart = -100;
    private float previousAmount;

    float ripple(float partial) {
        float t = (level.getGameTime() - fillStart + partial - 5) / 13F;
        return t >= 0 && t < 1 && previousAmount < tank.getFluidAmount()
                ? net.minecraft.util.Mth.sin(t * 12.56F) * (1 - t) * 0.013F : 0;
    }

    float shownAmount(float partial) {
        float t = net.minecraft.util.Mth.clamp((level.getGameTime() - fillStart + partial - 4) / 10F, 0, 1);
        return net.minecraft.util.Mth.lerp(t * t * (3 - 2 * t), previousAmount, tank.getFluidAmount());
    }
    private static final String[] OUTLETS = {"none", "pipe", "away", "bottle", "dye", "blocked", "box"};
    private final LazyOptional<IFluidHandler> cap = LazyOptional.of(() -> column);

    public LineTankBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.LINE_TANK_BE.get(), pos, state);
    }

    /**
     * The bottom tank of a column lets what it holds out into the block below, a bucket a second at most: into a pipe
     * or another mod's tank; away, into a trash can; into a box as bottles, when the box has empty ones, or (blood) as red dye.
     */
    public void serverTick() {
        if (refreshEnds) {
            // Old saves had no top/bottom properties. Repair once, without replacing the tank entity.
            refreshEnds = false;
            BlockState connected = LineTankBlock.connected(getBlockState(), level, worldPosition);
            if (connected != getBlockState()) level.setBlock(worldPosition, connected, Block.UPDATE_CLIENTS);
        }
        if ((level.getGameTime() + worldPosition.asLong()) % 20 != 0 || level.getBlockEntity(worldPosition.below()) instanceof LineTankBlockEntity) {
            return;
        }
        net.minecraft.world.level.block.entity.BlockEntity below = level.getBlockEntity(worldPosition.below());
        FluidStack inside = column.getFluidInTank(0);
        int now = 0;
        if (below instanceof TrashCanBlockEntity) {
            now = 2;
            column.drain(FluidType.BUCKET_VOLUME, IFluidHandler.FluidAction.EXECUTE);
        } else if (below != null && below.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP).isPresent()) {
            now = 1;
            below.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP).ifPresent(to -> net.minecraftforge.fluids.FluidUtil.tryFluidTransfer(to, column, FluidType.BUCKET_VOLUME, true));
        } else if (below != null && below.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).isPresent()) {
            net.minecraftforge.items.IItemHandler box = below.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElse(null);
            net.minecraft.world.item.ItemStack bottle = inside.isEmpty() ? net.minecraft.world.item.ItemStack.EMPTY : bottleOf(inside);
            boolean blood = !inside.isEmpty() && String.valueOf(net.minecraftforge.registries.ForgeRegistries.FLUIDS.getKey(inside.getFluid())).contains("blood");
            int empties = -1;
            for (int i = 0; i < box.getSlots() && empties < 0; i++) {
                if (box.getStackInSlot(i).is(net.minecraft.world.item.Items.GLASS_BOTTLE)) {
                    empties = i;
                }
            }
            now = !bottle.isEmpty() && empties >= 0 ? 3 : blood ? 4 : 0;
            if (inside.isEmpty()) {
                now = empties >= 0 ? 3 : outlet == 4 ? 4 : 6; // nothing to do: what it would do, or did with the last of it
            }
            for (int n = 0; n < 4 && now >= 3 && column.getFluidInTank(0).getAmount() >= 250; n++) {
                net.minecraft.world.item.ItemStack out = now == 3 ? bottle.copy() : new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.RED_DYE, 2);
                if (now == 3 && (!box.getStackInSlot(empties).is(net.minecraft.world.item.Items.GLASS_BOTTLE) || box.extractItem(empties, 1, true).isEmpty())) {
                    break; // the empties are used up: dye from the next second on, if it is blood
                }
                if (!net.minecraftforge.items.ItemHandlerHelper.insertItemStacked(box, out, true).isEmpty()) {
                    now = 5;
                    break;
                }
                if (now == 3) {
                    box.extractItem(empties, 1, false);
                }
                column.drain(250, IFluidHandler.FluidAction.EXECUTE);
                net.minecraftforge.items.ItemHandlerHelper.insertItemStacked(box, out, false);
            }
        }
        if (now != outlet) {
            outlet = now;
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** A bottle of this fluid: water as a water bottle; another mod's fluid as its own bottle, when it has one by the usual name. */
    static net.minecraft.world.item.ItemStack bottleOf(FluidStack fluid) {
        if (fluid.getFluid().isSame(net.minecraft.world.level.material.Fluids.WATER)) {
            return net.minecraft.world.item.alchemy.PotionUtils.setPotion(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.POTION), net.minecraft.world.item.alchemy.Potions.WATER);
        }
        net.minecraft.resources.ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.FLUIDS.getKey(fluid.getFluid());
        if (id == null || id.getNamespace().equals("minecraft")) {
            return net.minecraft.world.item.ItemStack.EMPTY;
        }
        net.minecraft.world.item.Item item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation(id.getNamespace(), id.getPath() + "_bottle"));
        return item == null || item == net.minecraft.world.item.Items.AIR ? net.minecraft.world.item.ItemStack.EMPTY : new net.minecraft.world.item.ItemStack(item);
    }

    /** What the column's outlet is doing, as the bottom tank last saw it. */
    public int outlet() {
        return tanks().get(0).outlet;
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

    /** The fluid's name; some mods give their fluid type none, and then it is the name of the fluid's block or bucket. */
    static Component nameOf(FluidStack fluid) {
        net.minecraft.locale.Language words = net.minecraft.locale.Language.getInstance();
        if (words.has(fluid.getTranslationKey())) {
            return fluid.getDisplayName();
        }
        net.minecraft.resources.ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.FLUIDS.getKey(fluid.getFluid());
        if (id != null) {
            for (String key : new String[]{"fluid." + id.getNamespace() + "." + id.getPath(), "block." + id.getNamespace() + "." + id.getPath(), "block." + id.getNamespace() + "." + id.getPath() + "_block"}) {
                if (words.has(key)) {
                    return Component.translatable(key);
                }
            }
            if (id.getPath().contains("blood")) {
                return Component.translatable("info.autofeeder.tank.blood");
            }
        }
        return fluid.getDisplayName();
    }

    public Component summary() {
        FluidStack inside = column.getFluidInTank(0);
        int room = column.getTankCapacity(0) / FluidType.BUCKET_VOLUME;
        return inside.isEmpty() ? Component.translatable("info.autofeeder.tank.empty", room)
                : Component.translatable("info.autofeeder.tank.holds", nameOf(inside), String.format("%.1f", inside.getAmount() / (float) FluidType.BUCKET_VOLUME), room);
    }

    @Override
    public List<Component> describe() {
        List<Component> out = new ArrayList<>();
        out.add(summary());
        int doing = outlet();
        out.add(Component.translatable("info.autofeeder.tank.outlet." + OUTLETS[doing]).withStyle(doing == 5 ? ChatFormatting.RED : doing == 0 ? ChatFormatting.GRAY : ChatFormatting.GREEN));
        out.add(Component.translatable("info.autofeeder.tank.hint").withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tank.writeToNBT(tag);
        tag.putInt("Outlet", outlet);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        boolean animate = level != null && level.isClientSide;
        float before = animate ? shownAmount(0) : 0;
        int old = tank.getFluidAmount();
        tank.readFromNBT(tag);
        if (animate && old != tank.getFluidAmount()) {
            previousAmount = before;
            fillStart = level.getGameTime();
        }
        outlet = net.minecraft.util.Mth.clamp(tag.getInt("Outlet"), 0, 6);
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
