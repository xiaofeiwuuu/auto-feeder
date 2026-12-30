package com.xiaofeiwu.autofeeder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/** What a console knows: the report of the line it watches, made once a second on the server and sent when it changes. */
public class LineConsoleBlockEntity extends BlockEntity implements InfoSource {

    /** How far a console looks for a line motor. */
    public static final int REACH = 32;

    private Component title = Component.translatable("report.autofeeder.no_line", REACH);
    private List<LineMotorBlockEntity.Row> rows = List.of();
    private boolean found;
    private boolean muted;
    private boolean halted;
    private boolean clearing;
    /** The orders of the line this console watches, as the screen shows them. */
    private List<LineMotorBlockEntity.Order> orders = List.of();
    /** The motor this console was told to watch; null: the nearest. */
    @org.jetbrains.annotations.Nullable
    private BlockPos bound;
    private int lines, index;
    private boolean mended;
    private CompoundTag sent = new CompoundTag();

    public LineConsoleBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.LINE_CONSOLE_BE.get(), pos, state);
    }

    public Component title() {
        return title;
    }

    public List<LineMotorBlockEntity.Row> rows() {
        return rows;
    }

    public boolean found() {
        return found;
    }

    public boolean muted() {
        return muted;
    }

    /** The worst there is: 0 fine, 1 worth a look, 2 the line cannot do its work. */
    public int worst() {
        int worst = 0;
        for (LineMotorBlockEntity.Row row : rows) {
            worst = Math.max(worst, row.level());
        }
        return worst;
    }

    public int lines() {
        return lines;
    }

    public int index() {
        return index;
    }

    @org.jetbrains.annotations.Nullable
    public BlockPos bound() {
        return bound;
    }

    /** The line this console watches: the one it was switched to while that is there, else the nearest. */
    @org.jetbrains.annotations.Nullable
    LineMotorBlockEntity motor() {
        List<LineMotorBlockEntity> all = LineMotorBlockEntity.within(level, worldPosition, REACH);
        lines = all.size();
        index = 0;
        for (int i = 0; bound != null && i < all.size(); i++) {
            if (all.get(i).getBlockPos().equals(bound)) {
                index = i;
            }
        }
        return all.isEmpty() ? null : all.get(index);
    }

    /** On to the next line within reach; the console keeps to it from then on. */
    public void nextLine(@org.jetbrains.annotations.Nullable net.minecraft.world.entity.player.Player player) {
        motor();
        List<LineMotorBlockEntity> all = LineMotorBlockEntity.within(level, worldPosition, REACH);
        if (all.size() < 2) {
            if (player != null) {
                player.displayClientMessage(Component.translatable(all.isEmpty() ? "report.autofeeder.no_line" : "message.autofeeder.console.one_line", REACH), true);
            }
            return;
        }
        index = (index + 1) % all.size();
        bound = all.get(index).getBlockPos();
        refresh(level.getGameTime());
        level.playSound(null, worldPosition, SoundEvents.UI_BUTTON_CLICK.get(), SoundSource.BLOCKS, 0.4F, 1.2F);
        if (player != null) {
            player.displayClientMessage(Component.translatable("message.autofeeder.console.line", index + 1, all.size(), bound.getX(), bound.getY(), bound.getZ()), true);
        }
    }

    public boolean halted() {
        return halted;
    }

    public boolean clearing() {
        return clearing;
    }

    public List<LineMotorBlockEntity.Order> orders() {
        return orders;
    }

    /** What the screen's order page asks: a new order by what the player holds, one taken away, or a limit moved. */
    public void order(net.minecraft.world.entity.player.Player player, int action, int index, int by) {
        LineMotorBlockEntity motor = motor();
        if (motor == null) {
            player.displayClientMessage(Component.translatable("report.autofeeder.no_line", REACH), true);
            return;
        }
        switch (action) {
            case LineNet.ORDER_ADD -> {
                ItemStack held = player.getMainHandItem();
                if (held.isEmpty()) {
                    player.displayClientMessage(Component.translatable("message.autofeeder.order.hold_one"), true);
                } else if (!motor.addOrder(held)) {
                    player.displayClientMessage(Component.translatable(motor.orders().size() >= LineDemand.MAX ? "message.autofeeder.order.no_room" : "message.autofeeder.order.there", LineDemand.MAX), true);
                }
            }
            case LineNet.ORDER_REMOVE -> motor.removeOrder(index);
            case LineNet.ORDER_LOW -> motor.changeOrder(index, false, by);
            case LineNet.ORDER_HIGH -> motor.changeOrder(index, true, by);
            default -> {
            }
        }
        serverTick();
    }

    /**
     * Running the line out, or back to work. From a line that stands at the switch it is the way to empty it: the
     * line starts, takes nothing new, and finishes what hangs on it.
     */
    public void toggleClearing(@org.jetbrains.annotations.Nullable net.minecraft.world.entity.player.Player player) {
        LineMotorBlockEntity motor = motor();
        if (motor == null) {
            if (player != null) {
                player.displayClientMessage(Component.translatable("report.autofeeder.no_line", REACH), true);
            }
            return;
        }
        boolean to = motor.halted() || !motor.clearing();
        if (motor.halted()) {
            motor.setSwitchedOff(false);
        }
        motor.setClearing(to);
        halted = motor.halted();
        clearing = motor.clearing();
        level.setBlock(worldPosition, getBlockState().setValue(LineConsoleBlock.ON, !halted), Block.UPDATE_ALL);
        level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.6F, clearing ? 0.6F : 0.7F);
        if (player != null) {
            player.displayClientMessage(Component.translatable(clearing ? "message.autofeeder.console.line_clearing" : "message.autofeeder.console.line_started"), true);
        }
        tell();
    }

    /** The knife switch: stops the line this console watches, or starts it again. */
    public void toggleLine(@org.jetbrains.annotations.Nullable net.minecraft.world.entity.player.Player player) {
        LineMotorBlockEntity motor = motor();
        if (motor == null) {
            if (player != null) {
                player.displayClientMessage(Component.translatable("report.autofeeder.no_line", REACH), true);
            }
            return;
        }
        motor.setSwitchedOff(!motor.halted());
        halted = motor.halted();
        clearing = motor.clearing();
        level.setBlock(worldPosition, getBlockState().setValue(LineConsoleBlock.ON, !halted), Block.UPDATE_ALL);
        level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.6F, halted ? 0.5F : 0.7F);
        level.playSound(null, worldPosition, halted ? SoundEvents.BEACON_DEACTIVATE : SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.5F, 1.4F);
        if (player != null) {
            player.displayClientMessage(Component.translatable(halted ? "message.autofeeder.console.line_stopped" : "message.autofeeder.console.line_started"), true);
        }
        tell();
    }

    public boolean toggleMuted() {
        muted = !muted;
        tell();
        return muted;
    }

    public void serverTick() {
        long now = level.getGameTime();
        if (!mended) { // a console from before it grew to six blocks: give it the rest of itself where there is room
            mended = true;
            net.minecraft.core.Direction facing = getBlockState().getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
            for (int part = 1; part < 6; part++) {
                BlockPos at = LineConsoleBlock.cell(worldPosition, facing, part);
                if (level.getBlockState(at).canBeReplaced()) {
                    level.setBlock(at, getBlockState().setValue(LineConsoleBlock.PART, part), Block.UPDATE_ALL);
                }
            }
        }
        if ((now + worldPosition.asLong()) % 20 != 0) {
            return;
        }
        refresh(now);
    }

    private void refresh(long now) {
        LineMotorBlockEntity motor = motor();
        found = motor != null;
        title = found ? motor.title() : Component.translatable("report.autofeeder.no_line", REACH);
        rows = found ? motor.report() : List.of();
        halted = found && motor.halted();
        clearing = found && motor.clearing();
        orders = found ? List.copyOf(motor.orders()) : List.of();
        boolean alarm = worst() >= 2;
        BlockState now_ = getBlockState();
        if (now_.getValue(BlockStateProperties.LIT) != alarm || now_.getValue(LineConsoleBlock.ON) == halted) {
            boolean rang = now_.getValue(BlockStateProperties.LIT) != alarm;
            level.setBlock(worldPosition, now_.setValue(BlockStateProperties.LIT, alarm).setValue(LineConsoleBlock.ON, !halted), Block.UPDATE_ALL);
            if (rang) { // the signal comes out of every cell of it
                net.minecraft.core.Direction facing = now_.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
                for (int part = 1; part < 6; part++) {
                    level.updateNeighborsAt(LineConsoleBlock.cell(worldPosition, facing, part), now_.getBlock());
                }
            }
        }
        if (alarm && !muted && (now / 20) % 3 == 0) {
            level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BIT.get(), SoundSource.BLOCKS, 0.6F, 1.6F);
        }
        CompoundTag state = new CompoundTag();
        write(state);
        if (!state.equals(sent)) {
            sent = state;
            tell();
        }
    }

    private void tell() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public List<Component> describe() {
        List<Component> out = new ArrayList<>();
        out.add(title);
        int shown = 0;
        for (LineMotorBlockEntity.Row row : rows) {
            if (row.level() > 0 && shown++ < 5) {
                out.add(row.text().copy().withStyle(row.level() >= 2 ? ChatFormatting.RED : ChatFormatting.YELLOW));
            }
        }
        if (found && shown == 0) {
            out.add(Component.translatable("report.autofeeder.all_fine").withStyle(ChatFormatting.GREEN));
        }
        out.add(Component.translatable(muted ? "info.autofeeder.console.hint_muted" : "info.autofeeder.console.hint").withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    private void write(CompoundTag tag) {
        tag.putString("Title", Component.Serializer.toJson(title));
        tag.putBoolean("Found", found);
        tag.putBoolean("Muted", muted);
        tag.putBoolean("Halted", halted);
        tag.putBoolean("Clearing", clearing);
        ListTag kept = new ListTag();
        for (LineMotorBlockEntity.Order order : orders) {
            kept.add(order.save());
        }
        tag.put("Orders", kept);
        tag.putInt("Lines", lines);
        tag.putInt("Index", index);
        ListTag list = new ListTag();
        for (LineMotorBlockEntity.Row row : rows) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("Level", row.level());
            entry.put("Icon", row.icon().save(new CompoundTag()));
            entry.putString("Text", Component.Serializer.toJson(row.text()));
            list.add(entry);
        }
        tag.put("Rows", list);
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("Muted", muted);
        if (bound != null) {
            tag.putLong("Bound", bound.asLong());
        }
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        muted = tag.getBoolean("Muted");
        if (tag.contains("Bound")) {
            bound = BlockPos.of(tag.getLong("Bound"));
        }
        if (tag.contains("Rows")) { // what a client is sent
            Component read = Component.Serializer.fromJson(tag.getString("Title"));
            title = read == null ? Component.empty() : read;
            found = tag.getBoolean("Found");
            halted = tag.getBoolean("Halted");
            clearing = tag.getBoolean("Clearing");
            List<LineMotorBlockEntity.Order> kept = new ArrayList<>();
            ListTag savedOrders = tag.getList("Orders", Tag.TAG_COMPOUND);
            for (int i = 0; i < savedOrders.size(); i++) {
                kept.add(LineMotorBlockEntity.Order.load(savedOrders.getCompound(i)));
            }
            orders = kept;
            lines = tag.getInt("Lines");
            index = tag.getInt("Index");
            List<LineMotorBlockEntity.Row> list = new ArrayList<>();
            ListTag saved = tag.getList("Rows", Tag.TAG_COMPOUND);
            for (int i = 0; i < saved.size(); i++) {
                CompoundTag entry = saved.getCompound(i);
                Component text = Component.Serializer.fromJson(entry.getString("Text"));
                list.add(new LineMotorBlockEntity.Row(entry.getInt("Level"), ItemStack.of(entry.getCompound("Icon")), text == null ? Component.empty() : text));
            }
            rows = list;
        }
    }

    @Override
    public @NotNull CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        write(tag);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
