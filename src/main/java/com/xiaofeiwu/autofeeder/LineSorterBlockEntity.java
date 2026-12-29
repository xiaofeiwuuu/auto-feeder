package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A sorter: goods come in at the back and leave by the left, the right or the front. Each side has a short list of
 * samples; what is on the left's list goes left, what is on the right's goes right (the left wins when it is on
 * both), everything else goes straight on. A sample is a mark, not an item: setting one takes nothing from the
 * player and nothing ever comes out of the list. A pile whose way is shut waits; it is never sent another way.
 */
public class LineSorterBlockEntity extends BlockEntity implements InfoSource, Conveyor {
    private final LineTransfer transfer = new LineTransfer();

    @Override
    public LineTransfer transfer() {
        return transfer;
    }


    public static final int SAMPLES = 4;
    public static final int LEFT = 0, RIGHT = 1, FRONT = 2;

    public enum Filter {
        NONE, FOOD, MEAT, LEATHER, BONE;

        private final net.minecraft.tags.TagKey<Item> tag = net.minecraft.tags.TagKey.create(
                net.minecraft.core.registries.Registries.ITEM, new ResourceLocation(AutoFeederMod.MODID, "sorting/" + name().toLowerCase(java.util.Locale.ROOT)));

        boolean matches(ItemStack stack) {
            return this != NONE && (stack.is(tag) || this == FOOD && LineFridgeBlockEntity.keeps(stack));
        }

        Component label() {
            return Component.translatable("info.autofeeder.filter." + name().toLowerCase(java.util.Locale.ROOT));
        }

        static Filter read(String id) {
            for (Filter filter : values()) if (filter.name().equals(id)) return filter;
            return NONE;
        }
    }

    private final Filter[] filters = {Filter.NONE, Filter.NONE};

    public Filter filter(int side) {
        return filters[side];
    }

    public Filter cycle(int side) {
        filters[side] = Filter.values()[(filters[side].ordinal() + 1) % Filter.values().length];
        reroute();
        return filters[side];
    }

    private void reroute() {
        if (!item.isEmpty()) {
            way = wayOf(item);
            stuckSince = -1;
            why = MOVING;
        }
        sync();
    }

    private final List<Item> left = new ArrayList<>(), right = new ArrayList<>();
    private ItemStack item = ItemStack.EMPTY;
    private int progress;
    private Direction from = Direction.UP;
    /** Which way the pile inside goes, and the last one went: what the flap points at. */
    private int way = FRONT;
    private boolean stopped;
    private long stuckSince = -1;
    private int why;
    private long syncedAt = -1;
    private final LazyOptional<?>[] sides = new LazyOptional<?>[6];

    public LineSorterBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.LINE_SORTER_BE.get(), pos, state);
    }

    public Direction facing() {
        return getBlockState().getValue(LineSorterBlock.FACING);
    }

    public Direction outlet(int way) {
        Direction front = facing();
        return way == LEFT ? front.getCounterClockWise() : way == RIGHT ? front.getClockWise() : front;
    }

    public List<Item> samples(int side) {
        return side == LEFT ? left : right;
    }

    public ItemStack item() {
        return item;
    }

    public Direction from() {
        return from;
    }

    public int way() {
        return way;
    }

    public boolean stopped() {
        return stopped;
    }

    public boolean waiting() {
        return stuckSince >= 0;
    }

    /** Where such a thing goes. */
    public int wayOf(ItemStack stack) {
        // An exact exception on either side beats a broad category on the other.
        if (left.contains(stack.getItem())) return LEFT;
        if (right.contains(stack.getItem())) return RIGHT;
        if (filters[LEFT].matches(stack)) return LEFT;
        return filters[RIGHT].matches(stack) ? RIGHT : FRONT;
    }

    /** Puts this thing on a side's list, or takes it off when it is there. Returns 1 added, -1 removed, 0 the list is full. */
    public int toggle(int side, Item sample) {
        List<Item> list = samples(side);
        int result;
        if (list.remove(sample)) {
            result = -1;
        } else if (list.size() >= SAMPLES) {
            return 0;
        } else {
            list.add(sample);
            result = 1;
        }
        reroute();
        return result;
    }

    public void clear(int side) {
        samples(side).clear();
        reroute();
    }

    public boolean take(ItemStack stack, Direction side) {
        Direction front = facing();
        if (!item.isEmpty() || stack.isEmpty() || side == front || side == front.getClockWise() || side == front.getCounterClockWise() || side == Direction.DOWN) {
            return false;
        }
        item = stack.copy();
        progress = 0;
        from = side;
        way = wayOf(item);
        if (way != FRONT) FactorySounds.play(level, worldPosition, net.minecraft.sounds.SoundEvents.TRIPWIRE_CLICK_ON, 0.22F, 1.25F, 7);
        stuckSince = -1;
        why = MOVING;
        sync();
        return true;
    }

    public ItemStack removeItem() {
        ItemStack out = item;
        item = ItemStack.EMPTY;
        progress = 0;
        stuckSince = -1;
        why = MOVING;
        sync();
        return out;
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
        int travel = LineBeltBlockEntity.travel();
        if (progress < travel && ++progress < travel) {
            return;
        }
        long now = level.getGameTime();
        if (stuckSince >= 0 && (now + worldPosition.asLong()) % 4 != 0) {
            return;
        }
        int before = item.getCount();
        Result result = Conveyor.push(level, worldPosition, outlet(way), item, true);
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

    public float shown(float partialTick) {
        if (level == null) {
            return 0;
        }
        if (syncedAt < 0) {
            syncedAt = level.getGameTime();
        }
        float ticks = stopped ? progress : progress + (level.getGameTime() - syncedAt) + partialTick;
        return Math.min(1, ticks / LineBeltBlockEntity.travel());
    }

    // ---- telling ----------------------------------------------------------------------------------------

    @Override
    public List<BlockPos> outlets() {
        return List.of(Conveyor.target(level, worldPosition, outlet(LEFT), true),
                Conveyor.target(level, worldPosition, outlet(RIGHT), true),
                Conveyor.target(level, worldPosition, outlet(FRONT), true));
    }

    @Override
    public int worry() {
        if (item.isEmpty() || stuckSince < 0 || level == null) {
            return 0;
        }
        long waited = level.getGameTime() - stuckSince;
        return waited >= ALARM_TICKS ? 2 : waited >= WAIT_TICKS ? 1 : 0;
    }

    private Component wayName(int way) {
        return Component.translatable("info.autofeeder.sorter.way." + way);
    }

    @Nullable
    @Override
    public Component trouble() {
        return worry() == 0 ? null : Component.translatable("report.autofeeder.sorter_stuck", Conveyor.where(worldPosition), wayName(way), outletWhy(), item.getHoverName(), item.getCount());
    }

    /** Why the outlet the pile is for does not take it, said of that outlet: "ahead" would be taken for the front. */
    private Component outletWhy() {
        return Component.translatable("info.autofeeder.sorter.why." + why);
    }

    @Override
    public List<Component> describe() {
        List<Component> out = new ArrayList<>();
        if (stopped) {
            out.add(Component.translatable("info.autofeeder.conveyor.stopped").withStyle(ChatFormatting.RED));
        }
        for (int side = LEFT; side <= RIGHT; side++) {
            if (filter(side) != Filter.NONE) {
                out.add(Component.translatable("info.autofeeder.sorter.category", wayName(side), filter(side).label()).withStyle(ChatFormatting.AQUA));
            }
            List<Item> list = samples(side);
            if (list.isEmpty()) {
                if (filter(side) != Filter.NONE) continue;
                out.add(Component.translatable("info.autofeeder.sorter.none", wayName(side)).withStyle(ChatFormatting.GRAY));
            } else {
                net.minecraft.network.chat.MutableComponent names = Component.empty();
                for (int i = 0; i < list.size(); i++) {
                    names.append(i == 0 ? "" : "、").append(new ItemStack(list.get(i)).getHoverName());
                }
                out.add(Component.translatable("info.autofeeder.sorter.list", wayName(side), names));
            }
        }
        out.add(Component.translatable("info.autofeeder.sorter.rest", wayName(FRONT)).withStyle(ChatFormatting.GRAY));
        if (!item.isEmpty()) {
            out.add(Component.translatable("info.autofeeder.sorter.inside", item.getHoverName(), item.getCount(), wayName(way)));
            if (why != MOVING) {
                out.add(Component.translatable("info.autofeeder.sorter.blocked", wayName(way), outletWhy()).withStyle(ChatFormatting.RED));
            }
        }
        out.add(Component.translatable("info.autofeeder.sorter.hint").withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    // ---- saving and sending -----------------------------------------------------------------------------

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static ListTag names(List<Item> list) {
        ListTag out = new ListTag();
        for (Item sample : list) {
            out.add(StringTag.valueOf(String.valueOf(ForgeRegistries.ITEMS.getKey(sample))));
        }
        return out;
    }

    private static void read(ListTag from, List<Item> into) {
        into.clear();
        for (int i = 0; i < from.size() && into.size() < SAMPLES; i++) {
            ResourceLocation id = ResourceLocation.tryParse(from.getString(i));
            Item sample = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
            if (sample != null && sample != net.minecraft.world.item.Items.AIR && !into.contains(sample)) {
                into.add(sample); // a sample of a mod that is gone is dropped from the list, and nothing else is lost
            }
        }
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("LeftFilter", filter(LEFT).name());
        tag.putString("RightFilter", filter(RIGHT).name());
        tag.put("Left", names(left));
        tag.put("Right", names(right));
        tag.putInt("Way", way);
        tag.putBoolean("Stopped", stopped);
        if (!item.isEmpty()) {
            tag.put("Item", item.save(new CompoundTag()));
            tag.putInt("Progress", progress);
            tag.putInt("From", from.get3DDataValue());
            tag.putInt("Why", why);
            if (stuckSince >= 0 && level != null) {
                tag.putLong("Waited", level.getGameTime() - stuckSince);
            }
        }
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        transfer.read(tag);
        filters[LEFT] = Filter.read(tag.getString("LeftFilter"));
        filters[RIGHT] = Filter.read(tag.getString("RightFilter"));
        read(tag.getList("Left", Tag.TAG_STRING), left);
        read(tag.getList("Right", Tag.TAG_STRING), right);
        way = Math.max(LEFT, Math.min(FRONT, tag.getInt("Way")));
        stopped = tag.getBoolean("Stopped");
        item = tag.contains("Item") ? ItemStack.of(tag.getCompound("Item")) : ItemStack.EMPTY;
        progress = tag.getInt("Progress");
        from = tag.contains("From") ? Direction.from3DDataValue(tag.getInt("From")) : Direction.UP;
        why = tag.getInt("Why");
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

    private boolean accepts(Direction side) {
        return !isRemoved() && (side == Direction.UP || side == facing().getOpposite());
    }

    @Override
    public void setBlockState(BlockState state) {
        Direction old = facing();
        super.setBlockState(state);
        if (old != facing()) invalidatePorts();
    }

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
                if (!accepts(side) || !item.isEmpty() || stack.isEmpty()) return stack;
                return simulate || take(stack, side) ? ItemStack.EMPTY : stack;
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
                return accepts(side);
            }
        };
    }

    /** In at the back and from above; the three outlets take nothing. */
    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            Direction by = side == null ? Direction.UP : side;
            if (accepts(by)) {
                if (sides[by.ordinal()] == null) {
                    sides[by.ordinal()] = LazyOptional.of(() -> handler(by));
                }
                return sides[by.ordinal()].cast();
            }
            return LazyOptional.empty();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        invalidatePorts();
    }

    private void invalidatePorts() {
        for (int i = 0; i < sides.length; i++) {
            if (sides[i] != null) {
                sides[i].invalidate();
                sides[i] = null;
            }
        }
    }
}
