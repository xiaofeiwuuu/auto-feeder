package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Shearer, milker and egg collector: a machine two blocks long. Tool/bucket in hand: load it.
 * Empty hand: open its window. Sneak + empty hand: take everything it made at once. Every click answers in the
 * action bar, and every cell of the machine works the same.
 */
public class MachineBlock extends TwoPartBlock {

    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 16, 16);

    private final BlockEntityType.BlockEntitySupplier<? extends MachineBlockEntity> factory;
    private final Supplier<? extends BlockEntityType<? extends MachineBlockEntity>> type;

    public MachineBlock(Properties properties,
                        BlockEntityType.BlockEntitySupplier<? extends MachineBlockEntity> factory,
                        Supplier<? extends BlockEntityType<? extends MachineBlockEntity>> type) {
        super(properties);
        this.factory = factory;
        this.type = type;
    }

    @Override
    protected VoxelShape shape() {
        return SHAPE;
    }

    @Override
    protected BlockEntity createFootEntity(BlockPos pos, BlockState state) {
        return factory.create(pos, state);
    }

    @Nullable
    @Override
    protected <T extends BlockEntity> BlockEntityTicker<T> footTicker(BlockEntityType<T> given) {
        if (given != type.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> ((MachineBlockEntity) be).serverTick(lvl, pos);
    }

    @Override
    protected InteractionResult useFoot(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand) {
        if (!(level.getBlockEntity(pos) instanceof MachineBlockEntity be)) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getItemInHand(hand);
        if (!held.isEmpty()) {
            if (be.input().getSlots() == 0 || !be.isInputValid(held)) {
                return InteractionResult.PASS;
            }
            Component name = held.getHoverName();
            ItemStack rest = ItemHandlerHelper.insertItem(be.input(), held.copy(), false);
            int loaded = held.getCount() - rest.getCount();
            if (loaded > 0 && !player.getAbilities().instabuild) {
                player.setItemInHand(hand, rest);
            }
            player.displayClientMessage(loaded > 0
                    ? Component.translatable("message.autofeeder.loaded", name, loaded, be.inputCount())
                    : Component.translatable("message.autofeeder.input_full"), true);
            return InteractionResult.CONSUME;
        }
        int xp = be.storedXp();
        if (!player.isShiftKeyDown()) {
            // Empty hand: the window, where tools and products can be moved one by one.
            if (player instanceof ServerPlayer serverPlayer) {
                if (xp > 0) {
                    player.giveExperiencePoints(be.takeXp());
                    player.displayClientMessage(Component.translatable("message.autofeeder.xp_taken", xp), true);
                }
                NetworkHooks.openScreen(serverPlayer,
                        new SimpleMenuProvider((id, inventory, p) -> new MachineMenu(id, inventory, be), state.getBlock().getName()),
                        buf -> {
                            buf.writeBlockPos(pos);
                            buf.writeVarInt(be.input().getSlots());
                            buf.writeVarInt(be.output().getSlots());
                        });
            }
            return InteractionResult.CONSUME;
        }
        // Sneaking: take everything made without opening anything, for a quick round through the farm.
        int stored = be.outputCount();
        if (stored <= 0 && xp <= 0) {
            // Nothing to hand over: say why, so an idle machine does not look like a broken one.
            Component why = be.missing();
            player.displayClientMessage(why != null ? why : Component.translatable("message.autofeeder.nothing_yet"), true);
            return InteractionResult.CONSUME;
        }
        int taken = giveWhatFits(player, be.output());
        if (xp > 0) {
            player.giveExperiencePoints(be.takeXp());
        }
        Component said = stored > 0 ? takenMessage("message.autofeeder.output_taken", taken, stored - taken)
                : Component.translatable("message.autofeeder.output_taken", 0);
        player.displayClientMessage(xp > 0 ? Component.translatable("message.autofeeder.with_xp", said, xp) : said, true);
        return InteractionResult.CONSUME;
    }

    /**
     * Moves what the player can carry and leaves the rest in the machine. A full milker holds far more than an
     * inventory does; throwing the surplus at the player's feet would bury the pen in buckets.
     */
    static int giveWhatFits(Player player, ItemStackHandler from) {
        int given = 0;
        for (int i = 0; i < from.getSlots(); i++) {
            ItemStack stored = from.getStackInSlot(i);
            if (stored.isEmpty()) {
                continue;
            }
            ItemStack offered = stored.copy();
            player.getInventory().add(offered); // takes what fits and leaves the rest in `offered`
            int moved = stored.getCount() - offered.getCount();
            if (moved > 0) {
                from.extractItem(i, moved, false);
                given += moved;
            }
        }
        return given;
    }

    private static Component takenMessage(String key, int taken, int left) {
        if (taken == 0) {
            return Component.translatable("message.autofeeder.inventory_full");
        }
        Component said = Component.translatable(key, taken);
        return left > 0 ? Component.translatable("message.autofeeder.and_left", said, left) : said;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof MachineBlockEntity be) {
            be.dropAllContents(level, pos);
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
