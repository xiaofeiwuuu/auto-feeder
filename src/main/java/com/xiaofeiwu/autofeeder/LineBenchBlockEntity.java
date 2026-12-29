package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The bench takes one thing at a time from the box above it, if the tools hung on it can do every step Butchercraft's
 * butcher block wants for that thing, works on it for a while, and puts what comes of it into the box below. Which
 * tools hang on it decides what it takes: with only a gut knife it takes heads and leaves the meat alone.
 */
public class LineBenchBlockEntity extends BlockEntity implements InfoSource {

    public static final int TOOLS = 3;
    /** Ticks one thing takes. */
    public static final int WORK = 40;

    private final NonNullList<ItemStack> tools = NonNullList.withSize(TOOLS, ItemStack.EMPTY);
    private ItemStack working = ItemStack.EMPTY;
    private long started;
    /** What is done and has not found room below yet: nothing more is taken while any of it waits. */
    private final List<ItemStack> out = new ArrayList<>();
    /** 0 waiting for something to cut, 1 working, 2 no room below, 3 no tool, 4 no Butchercraft. Synced. */
    private int state;
    private int done;

    public LineBenchBlockEntity(BlockPos pos, BlockState blockState) {
        super(ModRegistry.LINE_BENCH_BE.get(), pos, blockState);
    }

    public ItemStack tool(int slot) {
        return tools.get(slot);
    }

    public ItemStack working() {
        return working;
    }

    public int state() {
        return state;
    }

    /** How far through the piece on the block it is, 0..1; 0 when there is none. */
    public float progress(float partialTick) {
        return working.isEmpty() || level == null ? 0 : Math.min(1, (level.getGameTime() - started + partialTick) / WORK);
    }

    /** The tool the piece on the block is being cut with: the one its first step wants. */
    public ItemStack toolInUse() {
        if (working.isEmpty() || level == null) {
            return ItemStack.EMPTY;
        }
        for (Butchering.Step step : Butchering.onBlock(level, working)) {
            int slot = toolFor(step);
            if (slot >= 0) {
                return tools.get(slot);
            }
        }
        return ItemStack.EMPTY;
    }

    public boolean addTool(ItemStack tool) {
        for (int i = 0; i < TOOLS; i++) {
            if (tools.get(i).isEmpty()) {
                tools.set(i, tool);
                sync();
                return true;
            }
        }
        return false;
    }

    public ItemStack takeTool() {
        for (int i = TOOLS - 1; i >= 0; i--) {
            if (!tools.get(i).isEmpty()) {
                ItemStack taken = tools.get(i);
                tools.set(i, ItemStack.EMPTY);
                sync();
                return taken;
            }
        }
        return ItemStack.EMPTY;
    }

    private int toolFor(Butchering.Step step) {
        for (int i = 0; i < TOOLS; i++) {
            if (!tools.get(i).isEmpty() && step.tool().test(tools.get(i))) {
                return i;
            }
        }
        return -1;
    }

    /** Whether the tools here can do everything the block does to this thing. */
    public boolean canCut(ItemStack thing) {
        if (level == null || thing.isEmpty()) {
            return false;
        }
        List<Butchering.Step> steps = Butchering.onBlock(level, thing);
        if (steps.isEmpty()) {
            return false;
        }
        for (Butchering.Step step : steps) {
            if (toolFor(step) < 0) {
                return false;
            }
        }
        return true;
    }

    /** One of these goes on the block, when it is free and can cut it. The caller takes it from wherever it came. */
    public boolean feed(ItemStack thing) {
        if (!working.isEmpty() || !out.isEmpty() || !canCut(thing)) {
            return false;
        }
        working = ItemHandlerHelper.copyStackWithSize(thing, 1);
        started = level.getGameTime();
        sync();
        return true;
    }

    public void serverTick() {
        if (level == null) {
            return;
        }
        int now;
        if (!ModList.get().isLoaded("butchercraft")) {
            now = 4;
        } else if (!push()) {
            now = 2;
        } else if (!working.isEmpty()) {
            now = 1;
            if (level.getGameTime() - started >= WORK) {
                finish();
            } else if ((level.getGameTime() - started) % 10 == 5) {
                level.playSound(null, worldPosition, SoundEvents.SHEEP_SHEAR, SoundSource.BLOCKS, 0.4F, 0.8F + level.random.nextFloat() * 0.3F);
            }
        } else {
            boolean any = false;
            for (ItemStack tool : tools) {
                any |= !tool.isEmpty();
            }
            now = any ? 0 : 3;
            if (any && level.getGameTime() % 10 == 0) {
                pull();
            }
        }
        if (now != state) {
            state = now;
            sync();
        }
    }

    private void pull() {
        BlockEntity above = level.getBlockEntity(worldPosition.above());
        IItemHandler from = above == null ? null : above.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.DOWN).orElse(null);
        if (from == null) {
            return;
        }
        for (int slot = 0; slot < from.getSlots(); slot++) {
            ItemStack one = from.extractItem(slot, 1, true);
            if (!one.isEmpty() && canCut(one) && feed(from.extractItem(slot, 1, false))) {
                return;
            }
        }
    }

    private void finish() {
        ServerLevel server = (ServerLevel) level;
        for (Butchering.Step step : Butchering.onBlock(level, working)) {
            int slot = toolFor(step);
            if (slot < 0) {
                continue; // the tool broke on an earlier step: what the rest would have given is lost, as on a block left half done
            }
            out.addAll(Butchering.roll(server, step.loot()));
            ItemStack tool = tools.get(slot);
            if (!step.wearsTool()) {
                continue;
            }
            if (tool.isDamageableItem()) {
                if (tool.hurt(1, level.random, null)) {
                    tools.set(slot, ItemStack.EMPTY);
                    level.playSound(null, worldPosition, SoundEvents.ITEM_BREAK, SoundSource.BLOCKS, 0.8F, 1);
                }
            } else if (!tool.hasCraftingRemainingItem()) {
                tool.shrink(1); // an empty bottle comes back full, among what the step gives; a bucket of water is kept
            }
        }
        working = ItemStack.EMPTY;
        done++;
        push();
        sync();
    }

    /** Puts what is done into the box below; without one it falls off the front. False while something is left. */
    private boolean push() {
        if (out.isEmpty()) {
            return true;
        }
        BlockEntity below = level.getBlockEntity(worldPosition.below());
        IItemHandler into = below == null ? null : below.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElse(null);
        List<ItemStack> left = new ArrayList<>();
        for (ItemStack stack : out) {
            if (into == null) {
                Block.popResourceFromFace(level, worldPosition, getBlockState().getValue(LineBenchBlock.FACING), stack);
            } else {
                ItemStack rest = ItemHandlerHelper.insertItemStacked(into, stack, false);
                if (!rest.isEmpty()) {
                    left.add(rest);
                }
            }
        }
        boolean changed = left.size() != out.size();
        out.clear();
        out.addAll(left);
        if (changed) {
            setChanged();
        }
        return out.isEmpty();
    }

    public void dropEverything() {
        List<ItemStack> all = new ArrayList<>(tools);
        all.add(working);
        all.addAll(out);
        for (ItemStack stack : all) {
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, stack);
        }
        tools.clear();
        working = ItemStack.EMPTY;
        out.clear();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static final String[] STATES = {"waiting", "working", "blocked", "no_tool", "no_mod"};

    @Override
    public List<Component> describe() {
        List<Component> lines = new ArrayList<>();
        ChatFormatting colour = state == 1 ? ChatFormatting.GREEN : state == 0 ? ChatFormatting.GRAY : state == 2 ? ChatFormatting.RED : ChatFormatting.YELLOW;
        lines.add(state == 1 ? Component.translatable("info.autofeeder.bench.working", working.getHoverName()).withStyle(colour)
                : Component.translatable("info.autofeeder.bench." + STATES[state]).withStyle(colour));
        for (ItemStack tool : tools) {
            if (tool.isEmpty()) {
                continue;
            }
            lines.add(tool.isDamageableItem()
                    ? Component.translatable("info.autofeeder.bench.tool_wear", tool.getHoverName(), tool.getMaxDamage() - tool.getDamageValue(), tool.getMaxDamage())
                    : Component.translatable("info.autofeeder.bench.tool", tool.getHoverName(), tool.getCount()));
        }
        lines.add(Component.translatable("info.autofeeder.bench.done", done).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("info.autofeeder.bench.hint").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        ContainerHelper.saveAllItems(tag, tools);
        tag.put("Working", working.save(new CompoundTag()));
        tag.putLong("Started", started);
        tag.putInt("State", state);
        tag.putInt("Done", done);
        ListTag waiting = new ListTag();
        for (ItemStack stack : out) {
            waiting.add(stack.save(new CompoundTag()));
        }
        tag.put("Out", waiting);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        tools.clear();
        ContainerHelper.loadAllItems(tag, tools);
        working = ItemStack.of(tag.getCompound("Working"));
        started = tag.getLong("Started");
        state = Math.max(0, Math.min(STATES.length - 1, tag.getInt("State")));
        done = tag.getInt("Done");
        out.clear();
        ListTag waiting = tag.getList("Out", Tag.TAG_COMPOUND);
        for (int i = 0; i < waiting.size(); i++) {
            out.add(ItemStack.of(waiting.getCompound(i)));
        }
    }

    @Override
    public @NotNull CompoundTag getUpdateTag() {
        CompoundTag tag = saveWithoutMetadata();
        tag.remove("Out"); // nothing a client draws
        return tag;
    }

    @Nullable
    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
