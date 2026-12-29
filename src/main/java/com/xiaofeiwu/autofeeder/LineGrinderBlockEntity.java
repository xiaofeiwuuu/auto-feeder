package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Butchercraft's meat grinder, cranked by a motor. The heads fitted to it decide what it does: with the grinder tip
 * scraps become ground meat, with the extruder tip ground meat and a casing become a string of sausages, and with both
 * the scraps go all the way. It takes what it can use from the box above and puts what is finished into the box below.
 */
public class LineGrinderBlockEntity extends BlockEntity implements InfoSource {

    public static final int HEADS = 2;
    /** Ticks a turn of the crank takes; a recipe says how many turns it wants. */
    public static final int TURN = 5;
    /** It stops taking from above while it holds this many pieces. */
    private static final int HOLD = 32;
    private static final int CASINGS = 16;
    private static final TagKey<Item> CASING = TagKey.create(Registries.ITEM, new ResourceLocation("butchercraft", "sausage_casing"));

    private final NonNullList<ItemStack> heads = NonNullList.withSize(HEADS, ItemStack.EMPTY);
    /** What it has taken and not ground yet. */
    private final List<ItemStack> held = new ArrayList<>();
    private ItemStack casings = ItemStack.EMPTY;
    /** What is going through now, what will come of it, and with which head. */
    private ItemStack working = ItemStack.EMPTY;
    private ItemStack making = ItemStack.EMPTY;
    private int head = -1;
    private long started;
    private int duration;
    private final List<ItemStack> out = new ArrayList<>();
    /** 0 waiting, 1 working, 2 no room below, 3 no head, 4 no Butchercraft, 5 wants a casing. Synced. */
    private int state;
    private int done;

    public LineGrinderBlockEntity(BlockPos pos, BlockState blockState) {
        super(ModRegistry.LINE_GRINDER_BE.get(), pos, blockState);
    }

    public ItemStack head(int slot) {
        return heads.get(slot);
    }

    /** The slot of the head in use, -1 when idle. */
    public int headInUse() {
        return working.isEmpty() ? -1 : head;
    }

    public ItemStack working() {
        return working;
    }

    public ItemStack making() {
        return making;
    }

    public int state() {
        return state;
    }

    public float progress(float partialTick) {
        return working.isEmpty() || level == null || duration <= 0 ? 0 : Math.min(1, (level.getGameTime() - started + partialTick) / duration);
    }

    /** How many turns of the crank the piece going through takes. */
    public int turns() {
        return Math.max(1, duration / TURN);
    }

    public int casings() {
        return casings.getCount();
    }

    private static boolean isCasing(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return stack.is(CASING) || id != null && id.getNamespace().equals("butchercraft") && id.getPath().equals("casing");
    }

    /** Sausages are stuffed into a casing; grinding wants none. */
    private static boolean wantsCasing(ItemStack head) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(head.getItem());
        return id != null && id.getPath().contains("extruder");
    }

    public boolean isHead(ItemStack stack) {
        if (level == null || stack.isEmpty()) {
            return false;
        }
        for (Butchering.Grind grind : Butchering.grinds(level)) {
            if (grind.head().test(stack)) {
                return true;
            }
        }
        return false;
    }

    public boolean addHead(ItemStack stack) {
        if (!isHead(stack)) {
            return false;
        }
        for (int i = 0; i < HEADS; i++) {
            if (heads.get(i).isEmpty()) {
                heads.set(i, ItemHandlerHelper.copyStackWithSize(stack, 1));
                sync();
                return true;
            }
        }
        return false;
    }

    public ItemStack takeHead() {
        for (int i = HEADS - 1; i >= 0; i--) {
            if (!heads.get(i).isEmpty() && i != headInUse()) {
                ItemStack taken = heads.get(i);
                heads.set(i, ItemStack.EMPTY);
                sync();
                return taken;
            }
        }
        return ItemStack.EMPTY;
    }

    private int headFor(Butchering.Grind grind) {
        for (int i = 0; i < HEADS; i++) {
            if (!heads.get(i).isEmpty() && grind.head().test(heads.get(i))) {
                return i;
            }
        }
        return -1;
    }

    /** Whether a head fitted here does something with this. */
    public boolean canGrind(ItemStack thing) {
        if (level == null || thing.isEmpty()) {
            return false;
        }
        for (Butchering.Grind grind : Butchering.grinds(level)) {
            if (headFor(grind) >= 0 && grind.ingredient().test(thing)) {
                return true;
            }
        }
        return false;
    }

    private boolean stuffs() {
        for (ItemStack fitted : heads) {
            if (!fitted.isEmpty() && wantsCasing(fitted)) {
                return true;
            }
        }
        return false;
    }

    private int holding() {
        int n = 0;
        for (ItemStack stack : held) {
            n += stack.getCount();
        }
        return n;
    }

    /** How many of these it would take now: meat to grind, or casings when it stuffs sausages. */
    public int room(ItemStack thing) {
        if (isCasing(thing)) {
            return stuffs() && (casings.isEmpty() || ItemStack.isSameItemSameTags(casings, thing)) ? CASINGS - casings.getCount() : 0;
        }
        return canGrind(thing) ? Math.max(0, HOLD - holding()) : 0;
    }

    /** Takes all of the stack given; ask {@link #room} first. */
    public void take(ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        if (isCasing(stack)) {
            if (casings.isEmpty()) {
                casings = stack.copy();
            } else {
                casings.grow(stack.getCount());
            }
        } else {
            hold(stack.copy());
        }
        sync();
    }

    private void hold(ItemStack stack) {
        for (ItemStack have : held) {
            if (ItemStack.isSameItemSameTags(have, stack)) {
                have.grow(stack.getCount());
                return;
            }
        }
        held.add(stack);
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
            if (level.getGameTime() % 10 == 0) {
                pull(); // it fills while it turns
            }
            long t = level.getGameTime() - started;
            if (t >= duration) {
                finish();
            } else if (t % TURN == 0) {
                level.playSound(null, worldPosition, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.25F, 0.7F + level.random.nextFloat() * 0.2F);
            }
        } else {
            boolean any = false;
            for (ItemStack fitted : heads) {
                any |= !fitted.isEmpty();
            }
            if (!any) {
                now = 3;
            } else {
                if (level.getGameTime() % 10 == 0) {
                    pull();
                }
                now = start();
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
        boolean casingFirst = stuffs() && casings.isEmpty(); // or meat in an earlier slot would keep it waiting for one
        for (int pass = casingFirst ? 0 : 1; pass < 2; pass++) {
          for (int slot = 0; slot < from.getSlots(); slot++) {
            ItemStack there = from.getStackInSlot(slot);
            int want = there.isEmpty() || pass == 0 && !isCasing(there) ? 0 : Math.min(room(there), 8);
            if (want > 0) {
                ItemStack got = from.extractItem(slot, want, false);
                if (!got.isEmpty()) {
                    take(got);
                    return; // one stack a visit, like a hopper
                }
            }
        }
        }
    }

    private int count(Butchering.Grind grind) {
        int n = 0;
        for (ItemStack stack : held) {
            if (grind.ingredient().test(stack)) {
                n += stack.getCount();
            }
        }
        return n;
    }

    /** Starts whatever there is enough for, the last stage first so that nothing piles up half done. The state to show. */
    private int start() {
        boolean wantsCasing = false;
        Butchering.Grind chosen = null;
        for (Butchering.Grind grind : Butchering.grinds(level)) {
            int slot = headFor(grind);
            if (slot < 0 || count(grind) < grind.count()) {
                continue;
            }
            boolean stuffing = wantsCasing(heads.get(slot));
            if (stuffing && casings.isEmpty()) {
                wantsCasing = true;
                continue;
            }
            if (chosen == null || stuffing) {
                chosen = grind;
            }
        }
        if (chosen == null) {
            return wantsCasing ? 5 : 0;
        }
        head = headFor(chosen);
        int left = chosen.count();
        for (var it = held.iterator(); it.hasNext() && left > 0; ) {
            ItemStack stack = it.next();
            if (!chosen.ingredient().test(stack)) {
                continue;
            }
            if (working.isEmpty()) {
                working = ItemHandlerHelper.copyStackWithSize(stack, 1);
            }
            int used = Math.min(left, stack.getCount());
            stack.shrink(used);
            left -= used;
            if (stack.isEmpty()) {
                it.remove();
            }
        }
        if (wantsCasing(heads.get(head))) {
            casings.shrink(1);
        }
        making = chosen.result().copy();
        duration = Math.max(1, chosen.grinds()) * TURN;
        started = level.getGameTime();
        sync();
        return 1;
    }

    private void finish() {
        if (canGrind(making)) {
            hold(making); // ground meat with the extruder fitted too: it goes round again as sausage
        } else {
            out.add(making);
        }
        working = ItemStack.EMPTY;
        making = ItemStack.EMPTY;
        head = -1;
        done++;
        push();
        sync();
    }

    private boolean push() {
        if (out.isEmpty()) {
            return true;
        }
        BlockEntity below = level.getBlockEntity(worldPosition.below());
        IItemHandler into = below == null ? null : below.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElse(null);
        List<ItemStack> left = new ArrayList<>();
        for (ItemStack stack : out) {
            if (into == null) {
                Block.popResourceFromFace(level, worldPosition, getBlockState().getValue(LineGrinderBlock.FACING), stack);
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
        List<ItemStack> all = new ArrayList<>(heads);
        all.addAll(held);
        all.add(casings);
        all.addAll(out);
        // what is half way through is lost with the machine, as the meat in a grinder taken apart would be
        for (ItemStack stack : all) {
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, stack);
        }
        heads.clear();
        held.clear();
        casings = ItemStack.EMPTY;
        out.clear();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static final String[] STATES = {"waiting", "working", "blocked", "no_head", "no_mod", "no_casing"};

    @Override
    public List<Component> describe() {
        List<Component> lines = new ArrayList<>();
        ChatFormatting colour = state == 1 ? ChatFormatting.GREEN : state == 0 ? ChatFormatting.GRAY : state == 2 ? ChatFormatting.RED : ChatFormatting.YELLOW;
        lines.add(state == 1 ? Component.translatable("info.autofeeder.grinder.working", working.getHoverName(), making.getHoverName()).withStyle(colour)
                : Component.translatable("info.autofeeder.grinder." + STATES[state]).withStyle(colour));
        for (ItemStack fitted : heads) {
            if (!fitted.isEmpty()) {
                lines.add(Component.translatable("info.autofeeder.grinder.head", fitted.getHoverName()));
            }
        }
        if (stuffs()) {
            lines.add(Component.translatable("info.autofeeder.grinder.casings", casings.getCount()).withStyle(casings.isEmpty() ? ChatFormatting.YELLOW : ChatFormatting.WHITE));
        }
        lines.add(Component.translatable("info.autofeeder.grinder.held", holding(), done).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("info.autofeeder.grinder.hint").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    private static ListTag list(List<ItemStack> stacks) {
        ListTag tag = new ListTag();
        for (ItemStack stack : stacks) {
            tag.add(stack.save(new CompoundTag()));
        }
        return tag;
    }

    private static void read(ListTag tag, List<ItemStack> into) {
        into.clear();
        for (int i = 0; i < tag.size(); i++) {
            ItemStack stack = ItemStack.of(tag.getCompound(i));
            if (!stack.isEmpty()) {
                into.add(stack);
            }
        }
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        ContainerHelper.saveAllItems(tag, heads);
        tag.put("Held", list(held));
        tag.put("Casings", casings.save(new CompoundTag()));
        tag.put("Working", working.save(new CompoundTag()));
        tag.put("Making", making.save(new CompoundTag()));
        tag.putInt("Head", head);
        tag.putLong("Started", started);
        tag.putInt("Duration", duration);
        tag.putInt("State", state);
        tag.putInt("Done", done);
        tag.put("Out", list(out));
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        heads.clear();
        ContainerHelper.loadAllItems(tag, heads);
        read(tag.getList("Held", Tag.TAG_COMPOUND), held);
        casings = ItemStack.of(tag.getCompound("Casings"));
        working = ItemStack.of(tag.getCompound("Working"));
        making = ItemStack.of(tag.getCompound("Making"));
        head = tag.getInt("Head");
        started = tag.getLong("Started");
        duration = tag.getInt("Duration");
        state = Math.max(0, Math.min(STATES.length - 1, tag.getInt("State")));
        done = tag.getInt("Done");
        read(tag.getList("Out", Tag.TAG_COMPOUND), out);
    }

    @Override
    public @NotNull CompoundTag getUpdateTag() {
        CompoundTag tag = saveWithoutMetadata();
        tag.remove("Out");
        return tag;
    }

    @Nullable
    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
