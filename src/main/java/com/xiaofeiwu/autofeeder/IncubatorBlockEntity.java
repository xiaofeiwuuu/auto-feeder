package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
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
 * Eight eggs are kept warm at a time, each for as long as the config says, and each of them hatches: a chick walks
 * out of the front. More eggs wait their turn inside. A hatched egg stays in its shell while the front is blocked
 * or there are already as many chickens around as the config allows, so the machine never fills a pen without end.
 */
public class IncubatorBlockEntity extends BlockEntity implements InfoSource {

    public static final int TRAYS = 8;
    public static final int WAITING = 64;
    public static final int WARMING = 0, NO_EGGS = 1, CROWDED = 2, BLOCKED = 3;
    private static final int PERIOD = 20;

    private final ItemStackHandler waiting = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return stack.is(Items.EGG);
        }

        @Override
        public int getSlotLimit(int slot) {
            return WAITING;
        }

        @Override
        protected int getStackLimit(int slot, @NotNull ItemStack stack) {
            return WAITING; // eggs stack to 16 in the hand; in here they are counted, not stacked
        }

        @Override
        protected void onContentsChanged(int slot) {
            sync();
        }
    };
    /** What hoppers, belts and pipes see: eggs go in from any side, and nothing is ever taken out that way. */
    private final IItemHandler door = new IItemHandler() {
        @Override
        public int getSlots() {
            return 1;
        }

        @Override
        public @NotNull ItemStack getStackInSlot(int slot) {
            return waiting.getStackInSlot(slot);
        }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            return waiting.insertItem(slot, stack, simulate);
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return WAITING;
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return stack.is(Items.EGG);
        }
    };
    private final LazyOptional<IItemHandler> cap = LazyOptional.of(() -> door);

    /** When the egg on each tray is done, in game time; 0 for an empty tray. */
    private final long[] due = new long[TRAYS];
    private int state = NO_EGGS;
    private int around;
    private int hatched;

    public IncubatorBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.INCUBATOR_BE.get(), pos, state);
    }

    public ItemStackHandler waiting() {
        return waiting;
    }

    public Direction facing() {
        return IncubatorBlock.front(getBlockState());
    }

    public int state() {
        return state;
    }

    public int hatched() {
        return hatched;
    }

    public boolean warming(int tray) {
        return due[tray] != 0;
    }

    public int warming() {
        int n = 0;
        for (long d : due) {
            if (d != 0) {
                n++;
            }
        }
        return n;
    }

    /** How far the egg on a tray is, 0 to 1; 1 when it is only waiting to be let out. */
    public float progress(int tray, float partialTick) {
        if (due[tray] == 0 || level == null) {
            return 0;
        }
        float whole = FeederConfig.INCUBATOR_SECONDS.get() * 20F;
        return Math.max(0, Math.min(1, 1 - (due[tray] - level.getGameTime() - partialTick) / whole));
    }

    /** For tests: every egg on a tray is done now. */
    void finishNow() {
        for (int i = 0; i < TRAYS; i++) {
            if (due[i] != 0) {
                due[i] = 1;
            }
        }
    }

    /** Every egg that has not hatched, the ones being kept warm included: those start again when they are put back. */
    List<ItemStack> takeEggs() {
        int n = waiting.getStackInSlot(0).getCount() + warming();
        waiting.setStackInSlot(0, ItemStack.EMPTY);
        java.util.Arrays.fill(due, 0);
        sync(); // the lamp goes out at the next round: this also runs while the block is being taken away
        List<ItemStack> stacks = new ArrayList<>();
        for (int most = Items.EGG.getMaxStackSize(); n > 0; n -= most) {
            stacks.add(new ItemStack(Items.EGG, Math.min(n, most)));
        }
        return stacks;
    }

    void serverTick() {
        long now = level.getGameTime();
        if ((now + worldPosition.asLong()) % PERIOD != 0) {
            return;
        }
        boolean changed = false;
        long whole = FeederConfig.INCUBATOR_SECONDS.get() * 20L;
        for (int i = 0; i < TRAYS; i++) {
            if (due[i] == 0 && !waiting.extractItem(0, 1, false).isEmpty()) {
                due[i] = now + whole;
                changed = true;
            }
        }
        int next = warming() > 0 ? WARMING : NO_EGGS;
        int chickens = -1;
        for (int i = 0; i < TRAYS; i++) {
            if (due[i] == 0 || now < due[i]) {
                continue;
            }
            if (chickens < 0) {
                chickens = level.getEntitiesOfClass(Chicken.class, new AABB(worldPosition).inflate(FeederConfig.MACHINE_RANGE.get())).size();
            }
            if (chickens >= FeederConfig.INCUBATOR_MAX_CHICKENS.get()) {
                next = CROWDED;
                break;
            }
            if (!hatch()) {
                next = BLOCKED;
                break;
            }
            chickens++;
            hatched++;
            due[i] = 0;
            changed = true;
        }
        if (chickens >= 0 && chickens != around) {
            around = chickens;
            changed = true;
        }
        if (next == WARMING && warming() == 0) {
            next = NO_EGGS;
        }
        if (next != state) {
            state = next;
            changed = true;
        }
        if (changed) {
            sync();
        }
    }

    /** A chick in front of the machine; false when there is no room for it there. */
    private boolean hatch() {
        Chicken chick = EntityType.CHICKEN.create(level);
        if (chick == null) {
            return false;
        }
        chick.setAge(-24000);
        // either of the two cells at the front, and not always the same one first
        BlockPos left = worldPosition.relative(facing()), right = left.relative(facing().getCounterClockWise());
        boolean found = false;
        for (BlockPos out : hatched % 2 == 0 ? new BlockPos[]{left, right} : new BlockPos[]{right, left}) {
            chick.moveTo(out.getX() + 0.5, out.getY() + 0.05, out.getZ() + 0.5, facing().toYRot(), 0);
            if (level.noCollision(chick)) {
                found = true;
                break;
            }
        }
        if (!found) {
            chick.discard();
            return false;
        }
        level.addFreshEntity(chick);
        if (level instanceof ServerLevel server) {
            server.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.EGG)),
                    chick.getX(), chick.getY() + 0.3, chick.getZ(),
                    8, 0.12, 0.1, 0.12, 0.04);
        }
        level.playSound(null, worldPosition, SoundEvents.TURTLE_EGG_HATCH, SoundSource.BLOCKS, 0.7F, 1.25F);
        return true;
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** The eggs are drawn over all four of its blocks, and this is the entity of only one. */
    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(2, 0.5, 2);
    }

    @Override
    public List<Component> describe() {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("info.autofeeder.incubator.eggs", warming(), TRAYS, waiting.getStackInSlot(0).getCount()));
        long soonest = Long.MAX_VALUE;
        for (long d : due) {
            if (d != 0) {
                soonest = Math.min(soonest, d);
            }
        }
        if (state == CROWDED) {
            lines.add(Component.translatable("info.autofeeder.incubator.state.2", around, FeederConfig.INCUBATOR_MAX_CHICKENS.get()));
        } else if (state == BLOCKED) {
            lines.add(Component.translatable("info.autofeeder.incubator.state.3"));
        } else if (soonest != Long.MAX_VALUE && level != null) {
            long seconds = Math.max(0, (soonest - level.getGameTime() + 19) / 20);
            lines.add(Component.translatable("info.autofeeder.incubator.next", seconds / 60, seconds % 60));
        } else {
            lines.add(Component.translatable("info.autofeeder.incubator.state.1"));
        }
        if (hatched > 0) {
            lines.add(Component.translatable("info.autofeeder.incubator.hatched", hatched));
        }
        lines.add(Component.translatable("info.autofeeder.incubator.hint"));
        return lines;
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Eggs", waiting.serializeNBT());
        tag.putLongArray("Due", due);
        tag.putInt("State", state);
        tag.putInt("Around", around);
        tag.putInt("Hatched", hatched);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        waiting.deserializeNBT(tag.getCompound("Eggs"));
        long[] saved = tag.getLongArray("Due");
        for (int i = 0; i < TRAYS; i++) {
            due[i] = i < saved.length ? saved[i] : 0;
        }
        state = tag.getInt("State");
        around = tag.getInt("Around");
        hatched = tag.getInt("Hatched");
    }

    @Override
    public @NotNull CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Nullable
    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> wanted, @Nullable Direction side) {
        return wanted == ForgeCapabilities.ITEM_HANDLER ? cap.cast() : super.getCapability(wanted, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        cap.invalidate();
    }
}
