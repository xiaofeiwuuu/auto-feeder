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
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A station of the line (grabber, blade, tool arm). It does nothing by itself: the motor tells it when a hook has
 * stopped under it. Here is only what the station owns: the arm's tool, and when it last worked, for the animation.
 */
public class LineStationBlockEntity extends BlockEntity implements InfoSource {

    private final ItemStackHandler tool = new ItemStackHandler(1) {
        @Override
        protected void onContentsChanged(int slot) {
            if (!getStackInSlot(0).isEmpty()) {
                want = getStackInSlot(0).getItem();
            }
            sync();
        }
    };
    private final LazyOptional<ItemStackHandler> toolCap = LazyOptional.of(() -> tool);
    /** What this arm last held: what it takes from the box above it when that is gone. */
    @Nullable
    private net.minecraft.world.item.Item want;
    /** How many more of its tool the box above holds; -1 without a box. Counted on the server, sent to the clients. */
    private int spares = -1;
    /** Which station of its line this is, counted from the motor; 0 when no line has counted it. */
    private int number;
    private long workStart = Long.MIN_VALUE / 2;
    private int workTicks;
    /** The grabber: how far down its claw went for the last animal. */
    private float reach;

    public LineStationBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.LINE_STATION_BE.get(), pos, state);
    }

    public LineBlock.Kind kind() {
        return getBlockState().getBlock() instanceof LineBlock line ? line.kind() : LineBlock.Kind.RAIL;
    }

    public ItemStack tool() {
        return tool.getStackInSlot(0);
    }

    /** The box straight above an arm is its magazine: spare tools, more buckets. */
    @Nullable
    private net.minecraftforge.items.IItemHandler magazine() {
        if (level == null || kind() != LineBlock.Kind.ARM) {
            return null;
        }
        BlockEntity above = level.getBlockEntity(worldPosition.above());
        if (above == null || above instanceof LineStationBlockEntity || above instanceof LineMotorBlockEntity) {
            return null;
        }
        return above.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.DOWN).orElse(null);
    }

    /** Whether this arm, empty for now, is one that is kept supplied with such a tool. */
    public boolean wants(net.minecraft.world.item.crafting.Ingredient tool) {
        return want != null && want != net.minecraft.world.item.Items.AIR && tool.test(new ItemStack(want));
    }

    public int number() {
        return number;
    }

    public void setNumber(int number) {
        if (this.number != number) {
            this.number = number;
            sync();
        }
    }

    /** How many more of this arm's tool wait in the box above it; 0 when there is none, or no box. */
    public int spares() {
        return Math.max(0, spares);
    }

    public boolean hasMagazine() {
        return spares >= 0;
    }

    /** Takes the next tool from the box above when this one is gone, and tops a pile of buckets up. Then counts what is left there. */
    public void restock() {
        net.minecraftforge.items.IItemHandler box = magazine();
        int left = -1;
        if (box != null) {
            ItemStack held = tool.getStackInSlot(0);
            boolean pile = !held.isEmpty() && held.getMaxStackSize() > 1;
            if (held.isEmpty() || pile && held.getCount() < 4) {
                for (int i = 0; i < box.getSlots(); i++) {
                    ItemStack there = box.getStackInSlot(i);
                    if (there.isEmpty() || (held.isEmpty() ? want != null && !there.is(want) : !net.minecraftforge.items.ItemHandlerHelper.canItemStacksStack(held, there))) {
                        continue;
                    }
                    int room = there.getMaxStackSize() > 1 ? 16 - held.getCount() : 1;
                    ItemStack got = box.extractItem(i, room, false);
                    if (!got.isEmpty()) {
                        tool.insertItem(0, got, false);
                        level.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.ITEM_FRAME_ADD_ITEM, net.minecraft.sounds.SoundSource.BLOCKS, 0.7F, 1.2F);
                        break;
                    }
                }
            }
            held = tool.getStackInSlot(0);
            net.minecraft.world.item.Item item = held.isEmpty() ? want : held.getItem();
            left = 0;
            for (int i = 0; item != null && i < box.getSlots(); i++) {
                if (box.getStackInSlot(i).is(item)) {
                    left += box.getStackInSlot(i).getCount();
                }
            }
        }
        if (left != spares) {
            spares = left;
            sync();
        }
    }

    public void setTool(ItemStack stack) {
        tool.setStackInSlot(0, stack);
    }

    /** An emptied bucket comes back: onto the pile of the arm's tool when it is the same thing. Returns what does not fit. */
    public ItemStack giveBack(ItemStack stack) {
        return tool.insertItem(0, stack, false);
    }

    /** Starts the animation: the station works from now for this many ticks. */
    public void work(int ticks, float reach) {
        workStart = level.getGameTime();
        workTicks = ticks;
        this.reach = reach;
        sync();
    }

    /** 0 while idle, else how far through its work the station is (0..1). */
    public float working(float partialTick) {
        if (level == null || workTicks <= 0) {
            return 0;
        }
        float t = (level.getGameTime() - workStart + partialTick) / workTicks;
        return t < 0 || t >= 1 ? 0 : t;
    }

    public float reach() {
        return reach;
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public List<Component> describe() {
        List<Component> out = new ArrayList<>();
        if (kind() == LineBlock.Kind.ARM) {
            ItemStack held = tool();
            if (held.isEmpty()) {
                out.add(Component.translatable("info.autofeeder.line.arm_empty").withStyle(ChatFormatting.RED));
            } else {
                out.add(Component.translatable("info.autofeeder.line.arm_tool", held.getHoverName(), held.getCount()));
                if (held.isDamageableItem()) {
                    out.add(Component.translatable("info.autofeeder.line.durability", held.getMaxDamage() - held.getDamageValue(), held.getMaxDamage()).withStyle(ChatFormatting.GRAY));
                }
            }
            if (hasMagazine()) {
                out.add(Component.translatable("info.autofeeder.line.spares", spares()).withStyle(spares() > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
            }
            out.add(Component.translatable("info.autofeeder.line.arm_hint").withStyle(ChatFormatting.DARK_GRAY));
        } else {
            out.add(Component.translatable("info.autofeeder.line." + kind().name().toLowerCase(java.util.Locale.ROOT)).withStyle(ChatFormatting.GRAY));
        }
        return out;
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Tool", tool.serializeNBT());
        tag.putInt("Spares", spares);
        tag.putInt("Number", number);
        if (want != null) {
            tag.putString("Want", String.valueOf(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(want)));
        }
        tag.putLong("WorkStart", workStart);
        tag.putInt("WorkTicks", workTicks);
        tag.putFloat("Reach", reach);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        tool.deserializeNBT(tag.getCompound("Tool"));
        spares = tag.contains("Spares") ? tag.getInt("Spares") : -1;
        number = tag.getInt("Number");
        net.minecraft.resources.ResourceLocation wanted = tag.contains("Want") ? net.minecraft.resources.ResourceLocation.tryParse(tag.getString("Want")) : null;
        want = wanted == null ? null : net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(wanted);
        if (want == net.minecraft.world.item.Items.AIR) {
            want = null;
        }
        workStart = tag.getLong("WorkStart");
        workTicks = tag.getInt("WorkTicks");
        reach = tag.getFloat("Reach");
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
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(1, 8, 1);
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        return cap == ForgeCapabilities.ITEM_HANDLER && kind() == LineBlock.Kind.ARM ? toolCap.cast() : super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        toolCap.invalidate();
    }
}
