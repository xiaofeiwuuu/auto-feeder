package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared plumbing of the shearer, milker, egg collector and fisher: an input inventory, an output, a tick loop.
 * The contents are sent to the clients too, so the machine can tell what is in it when somebody looks at it.
 */
public abstract class MachineBlockEntity extends BlockEntity implements InfoSource {

    public static final int OUT_SLOTS = 9;
    /** Output of the farm machines: three rows, so a full pen does not fill it in a few minutes. */
    public static final int BIG_OUT_SLOTS = 27;

    private final ItemStackHandler input;
    private final ItemStackHandler output;
    private final LazyOptional<IItemHandler> ioCap;
    private int storedXp;
    // What the last working round saw around the machine; only there to be shown to the player.
    private int seen;
    private int ready;

    protected MachineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, int inSlots) {
        this(type, pos, state, inSlots, OUT_SLOTS);
    }

    protected MachineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, int inSlots, int outSlots) {
        super(type, pos, state);
        this.input = new ItemStackHandler(inSlots) {
            @Override
            public boolean isItemValid(int slot, @NotNull ItemStack stack) {
                return isInputValid(stack);
            }

            @Override
            protected void onContentsChanged(int slot) {
                contentsChanged();
                onInputChanged();
            }
        };
        this.output = new ItemStackHandler(outSlots) {
            @Override
            protected void onContentsChanged(int slot) {
                contentsChanged();
            }
        };
        this.ioCap = LazyOptional.of(() -> new Io(input, output));
    }

    private void contentsChanged() {
        setChanged();
        syncToClients();
    }

    /** For the window: a stack was changed in place, behind the inventory's back. */
    public final void markChanged() {
        contentsChanged();
    }

    /** What is around the machine, in a few words (it has to fit beside the window's title); null for nothing. */
    @Nullable
    public Component around() {
        return null;
    }

    /** Sends the block entity to the players watching it. Several calls in one tick still make one packet. */
    protected final void syncToClients() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** What the player / a hopper may put into the input slots. */
    public abstract boolean isInputValid(ItemStack stack);

    /** Called after the input slots changed (a tool was loaded, taken out or broke). */
    protected void onInputChanged() {
    }

    protected final void addXp(int xp) {
        storedXp = Math.min(FeederConfig.MAX_STORED_XP.get(), storedXp + xp);
        contentsChanged();
    }

    /** Remembers what this round found, for the player: how many animals are in range and how many it can work on. */
    protected final void setStatus(int seen, int ready) {
        if (seen != this.seen || ready != this.ready) {
            this.seen = seen;
            this.ready = ready;
            contentsChanged();
        }
    }

    public int seen() {
        return seen;
    }

    public int ready() {
        return ready;
    }

    public int storedXp() {
        return storedXp;
    }

    public int takeXp() {
        int xp = storedXp;
        storedXp = 0;
        contentsChanged();
        return xp;
    }

    protected final void playAt(Level level, double x, double y, double z, SoundEvent sound, float volume) {
        level.playSound(null, x, y, z, sound, SoundSource.BLOCKS, volume, 0.9F + level.random.nextFloat() * 0.2F);
    }

    protected final void particlesAt(Level level, ParticleOptions particle, double x, double y, double z, int count, double spread) {
        if (level instanceof ServerLevel server) {
            server.sendParticles(particle, x, y, z, count, spread, spread, spread, 0.02);
        }
    }

    /** True when at least one output slot is completely empty. */
    protected final boolean hasFreeOutputSlot() {
        for (int i = 0; i < output.getSlots(); i++) {
            if (output.getStackInSlot(i).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** One working round. Runs on the server every {@code machineIntervalTicks}. */
    protected abstract void work(Level level);

    /** Ticks between rounds; the egg collector overrides it with something quicker. */
    protected int intervalTicks() {
        return FeederConfig.MACHINE_INTERVAL_TICKS.get();
    }

    /** On the item of a machine that has just been crafted: the tool that went into the recipe is still to be handed over. */
    public static final String WITH_TOOL = "WithTool";

    /** The tool the recipe is made with (rod, shears, bucket); a freshly crafted machine starts with it loaded. */
    protected ItemStack starterTool() {
        return ItemStack.EMPTY;
    }

    /**
     * Called when a machine is placed. Only an item straight from the crafting grid carries the mark; what a broken
     * machine drops does not (its tool drops beside it), so breaking and placing again makes no tools out of nothing.
     */
    public static void loadStarterTool(Level level, BlockPos pos, ItemStack placed) {
        if (placed.hasTag() && placed.getTag().getBoolean(WITH_TOOL) && level.getBlockEntity(pos) instanceof MachineBlockEntity machine) {
            ItemStack tool = machine.starterTool();
            for (int i = 0; i < machine.input.getSlots() && !tool.isEmpty(); i++) {
                tool = machine.input.insertItem(i, tool, false);
            }
        }
    }

    public static void starterToolTooltip(ItemStack stack, java.util.List<net.minecraft.network.chat.Component> tooltip) {
        if (stack.hasTag() && stack.getTag().getBoolean(WITH_TOOL)) {
            tooltip.add(net.minecraft.network.chat.Component.translatable("info.autofeeder.with_tool").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }

    public ItemStackHandler input() {
        return input;
    }

    public ItemStackHandler output() {
        return output;
    }

    public void serverTick(Level level, BlockPos pos) {
        int interval = intervalTicks();
        if ((level.getGameTime() + FeederRules.phase(pos.asLong(), interval)) % interval == 0) {
            work(level);
        }
    }

    /** True when {@code stack} would fit into the output completely. */
    protected final boolean canOutput(ItemStack stack) {
        ItemStack left = stack.copy();
        for (int i = 0; i < output.getSlots() && !left.isEmpty(); i++) {
            left = output.insertItem(i, left, true);
        }
        return left.isEmpty();
    }

    /** Puts {@code stack} into the output; whatever does not fit is dropped next to the machine. */
    protected final void outputOrDrop(Level level, ItemStack stack) {
        ItemStack left = stack;
        for (int i = 0; i < output.getSlots() && !left.isEmpty(); i++) {
            left = output.insertItem(i, left, false);
        }
        if (!left.isEmpty()) {
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0, worldPosition.getZ() + 0.5, left);
        }
    }

    /** The first input slot that holds something, or -1. */
    protected final int firstInputSlot() {
        for (int i = 0; i < input.getSlots(); i++) {
            if (!input.getStackInSlot(i).isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    public int inputCount() {
        int n = 0;
        for (int i = 0; i < input.getSlots(); i++) {
            n += input.getStackInSlot(i).getCount();
        }
        return n;
    }

    public int inputCount(Item item) {
        int n = 0;
        for (int i = 0; i < input.getSlots(); i++) {
            if (input.getStackInSlot(i).is(item)) {
                n += input.getStackInSlot(i).getCount();
            }
        }
        return n;
    }

    // ---- telling the player what is going on ----------------------------------------------------------

    /** At most this many different items are listed; a shearer in a rainbow pen would fill the screen otherwise. */
    private static final int MAX_OUTPUT_LINES = 5;

    /** The lines shown when a player looks at the machine. Only reads what is synced, so it works on the client. */
    @Override
    public final List<Component> describe() {
        List<Component> out = new ArrayList<>();
        describeInput(out);
        describeOutput(out);
        if (storedXp > 0) {
            out.add(Component.translatable("info.autofeeder.xp", storedXp).withStyle(ChatFormatting.GREEN));
        }
        out.add(Component.translatable(input.getSlots() > 0 ? "info.autofeeder.hint_tool" : "info.autofeeder.hint")
                .withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    /** What is loaded and what is around; each machine says it its own way. */
    protected abstract void describeInput(List<Component> out);

    /** Why nothing comes out, in one line for the action bar; null when the machine has all it needs. */
    @Nullable
    public Component missing() {
        return null;
    }

    private void describeOutput(List<Component> out) {
        Map<Item, Integer> counts = new LinkedHashMap<>();
        for (int i = 0; i < output.getSlots(); i++) {
            ItemStack s = output.getStackInSlot(i);
            if (!s.isEmpty()) {
                counts.merge(s.getItem(), s.getCount(), Integer::sum);
            }
        }
        if (counts.isEmpty()) {
            out.add(Component.translatable("info.autofeeder.output_empty").withStyle(ChatFormatting.GRAY));
            return;
        }
        out.add(Component.translatable("info.autofeeder.output", outputCount()).withStyle(ChatFormatting.GRAY));
        int shown = 0;
        for (Map.Entry<Item, Integer> e : counts.entrySet()) {
            if (shown == MAX_OUTPUT_LINES) {
                out.add(Component.translatable("info.autofeeder.more", counts.size() - shown).withStyle(ChatFormatting.DARK_GRAY));
                break;
            }
            out.add(Component.translatable("info.autofeeder.item_line", e.getKey().getDescription(), e.getValue()));
            shown++;
        }
        if (!hasFreeOutputSlot()) {
            out.add(Component.translatable("info.autofeeder.output_full").withStyle(ChatFormatting.RED));
        }
    }

    /** One tool line: how many are loaded, what is left of the one in use, and its enchantments. */
    protected final void describeTool(List<Component> out, String key) {
        int slot = firstInputSlot();
        if (slot < 0) {
            return;
        }
        ItemStack tool = input.getStackInSlot(slot);
        out.add(Component.translatable(key, inputCount()));
        if (tool.isDamageableItem()) {
            int max = tool.getMaxDamage();
            int left = max - tool.getDamageValue();
            out.add(Component.translatable("info.autofeeder.durability", left, max)
                    .withStyle(left * 5 <= max ? ChatFormatting.RED : ChatFormatting.GRAY));
        }
        for (Map.Entry<Enchantment, Integer> e : EnchantmentHelper.getEnchantments(tool).entrySet()) {
            out.add(Component.literal("  ").append(e.getKey().getFullname(e.getValue())));
        }
    }

    public int outputCount() {
        int n = 0;
        for (int i = 0; i < output.getSlots(); i++) {
            n += output.getStackInSlot(i).getCount();
        }
        return n;
    }

    public void dropAllContents(Level level, BlockPos pos) {
        for (ItemStackHandler h : new ItemStackHandler[]{input, output}) {
            for (int i = 0; i < h.getSlots(); i++) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), h.getStackInSlot(i));
            }
        }
        if (storedXp > 0 && level instanceof ServerLevel server) {
            ExperienceOrb.award(server, Vec3.atCenterOf(pos), takeXp());
        }
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("In", input.serializeNBT());
        tag.put("Out", output.serializeNBT());
        tag.putInt("Xp", storedXp);
        tag.putInt("Seen", seen);
        tag.putInt("Ready", ready);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        readKeepingSize(input, tag.getCompound("In"));
        readKeepingSize(output, tag.getCompound("Out"));
        storedXp = tag.getInt("Xp");
        seen = tag.getInt("Seen");
        ready = tag.getInt("Ready");
    }

    /**
     * Reads an inventory without letting the save shrink it. ItemStackHandler takes its size from the tag, so a machine
     * saved by a version with fewer slots would otherwise keep the old number for ever.
     */
    static void readKeepingSize(ItemStackHandler handler, CompoundTag tag) {
        int size = handler.getSlots();
        handler.deserializeNBT(tag);
        if (handler.getSlots() >= size) {
            return;
        }
        List<ItemStack> saved = new ArrayList<>();
        for (int i = 0; i < handler.getSlots(); i++) {
            saved.add(handler.getStackInSlot(i));
        }
        handler.setSize(size);
        for (int i = 0; i < saved.size(); i++) {
            handler.setStackInSlot(i, saved.get(i));
        }
    }

    /** The whole machine goes to the client: it is a few stacks, and the client shows them when you look at it. */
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
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return ioCap.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        ioCap.invalidate();
    }

    /** What hoppers see: input slots accept items only, output slots give items only. */
    private record Io(ItemStackHandler in, ItemStackHandler out) implements IItemHandler {
        @Override
        public int getSlots() {
            return in.getSlots() + out.getSlots();
        }

        @Override
        public @NotNull ItemStack getStackInSlot(int slot) {
            return slot < in.getSlots() ? in.getStackInSlot(slot) : out.getStackInSlot(slot - in.getSlots());
        }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            return slot < in.getSlots() ? in.insertItem(slot, stack, simulate) : stack;
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return slot < in.getSlots() ? ItemStack.EMPTY : out.extractItem(slot - in.getSlots(), amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return slot < in.getSlots() ? in.getSlotLimit(slot) : out.getSlotLimit(slot - in.getSlots());
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return slot < in.getSlots() && in.isItemValid(slot, stack);
        }
    }
}
