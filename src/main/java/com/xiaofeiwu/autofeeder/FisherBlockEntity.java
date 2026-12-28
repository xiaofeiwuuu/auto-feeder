package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import net.minecraftforge.common.ToolActions;

/**
 * Rolls the vanilla fishing loot table (so biomes, Luck of the Sea and Lure behave like the real thing) while a
 * rod is loaded and there is enough water around. It is quicker while somebody sits on its stool. No hook entity exists, so the "open water" treasure entries
 * never apply: it catches fish and junk, not treasure.
 */
public class FisherBlockEntity extends MachineBlockEntity {

    private static final int LURE_TICKS_PER_LEVEL = 100;
    private static final int MIN_INTERVAL = 100;

    /** Spare rods: when one wears out the next takes over, so the machine does not stop for want of a rod. */
    public static final int IN_SLOTS = 9;
    /** A lot of room: much of what is fished up (bows, boots, rods) does not stack and takes a slot apiece. */
    public static final int CATCH_SLOTS = 256;

    public FisherBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.FISHER_BE.get(), pos, state, IN_SLOTS, CATCH_SLOTS);
    }

    /** The rod in use: the first one loaded. Empty when there is none. */
    private ItemStack rod() {
        int slot = firstInputSlot();
        return slot < 0 ? ItemStack.EMPTY : input().getStackInSlot(slot);
    }

    // How much water was around at the last look; goes to the client with the rest, for the tooltip and the window.
    private int water;

    @Override
    protected ItemStack starterTool() {
        return new ItemStack(net.minecraft.world.item.Items.FISHING_ROD);
    }

    @Override
    public boolean isInputValid(ItemStack stack) {
        return stack.canPerformAction(ToolActions.FISHING_ROD_CAST);
    }

    // Whether the machine could fish right now (rod, room for the catch, enough water). Only this one flag goes to
    // the client, so the gear on the front panel turns exactly while the machine is really at work.
    private boolean working;
    private static final int WORKING_CHECK_TICKS = 20;

    public boolean isWorking() {
        return working;
    }

    @Override
    public void serverTick(Level level, BlockPos pos) {
        super.serverTick(level, pos);
        if (level.getGameTime() % WORKING_CHECK_TICKS == 0) {
            refreshWorking(level);
        }
    }

    private void refreshWorking(Level level) {
        int waterNow = countWater(level);
        boolean now = !rod().isEmpty() && hasFreeOutputSlot() && waterNow >= FeederConfig.FISHER_MIN_WATER.get();
        if (now != working || waterNow != water) {
            working = now;
            water = waterNow;
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("Working", working);
        tag.putInt("Water", water);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        working = tag.getBoolean("Working");
        water = tag.getInt("Water");
    }

    @Override
    protected void describeInput(java.util.List<net.minecraft.network.chat.Component> out) {
        if (rod().isEmpty()) {
            out.add(missing());
            return;
        }
        describeTool(out, "info.autofeeder.rods");
        net.minecraft.network.chat.Component why = missing();
        out.add(why != null ? why : net.minecraft.network.chat.Component.translatable("info.autofeeder.water", water, FeederConfig.FISHER_MIN_WATER.get())
                .withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    @Override
    public net.minecraft.network.chat.Component around() {
        return net.minecraft.network.chat.Component.translatable("gui.autofeeder.around_fisher", water, FeederConfig.FISHER_MIN_WATER.get());
    }

    @Override
    public net.minecraft.network.chat.Component missing() {
        if (rod().isEmpty()) {
            return net.minecraft.network.chat.Component.translatable("info.autofeeder.no_rod").withStyle(net.minecraft.ChatFormatting.RED);
        }
        if (water < FeederConfig.FISHER_MIN_WATER.get()) { // the commonest reason a fisher with a rod stands still
            return net.minecraft.network.chat.Component.translatable("info.autofeeder.no_water", water, FeederConfig.FISHER_MIN_WATER.get())
                    .withStyle(net.minecraft.ChatFormatting.RED);
        }
        if (!hasFreeOutputSlot()) {
            return net.minecraft.network.chat.Component.translatable("info.autofeeder.fisher_full").withStyle(net.minecraft.ChatFormatting.RED);
        }
        return null;
    }

    // Whether somebody sits on the stool, looked up every few ticks rather than on every one.
    private boolean seated;
    private long seatCheckedAt = Long.MIN_VALUE;

    private boolean isSeated() {
        long now = level.getGameTime();
        if (now - seatCheckedAt >= 10) {
            seatCheckedAt = now;
            BlockPos stool = FisherBlock.cell(worldPosition, getBlockState().getValue(TwoPartBlock.FACING),
                    TwoPartBlock.Part.HEAD, FisherBlock.Side.SEAT, 0);
            seated = level.getEntitiesOfClass(SeatEntity.class, new AABB(stool), e -> !e.getPassengers().isEmpty()).size() > 0;
        }
        return seated;
    }

    @Override
    protected int intervalTicks() {
        int lure = EnchantmentHelper.getFishingSpeedBonus(rod());
        int base = isSeated() ? FeederConfig.FISHER_SEATED_INTERVAL_TICKS.get() : FeederConfig.FISHER_INTERVAL_TICKS.get();
        return Math.max(MIN_INTERVAL, base - lure * LURE_TICKS_PER_LEVEL);
    }

    /** Keeps the rod visible on the model in step with the inventory: every one of the eight cells carries the flag. */
    @Override
    protected void onInputChanged() {
        if (level == null || level.isClientSide) {
            return;
        }
        refreshWorking(level);
        boolean hasRod = !rod().isEmpty();
        BlockState origin = getBlockState();
        if (!origin.hasProperty(FisherBlock.HAS_ROD)) {
            return;
        }
        FisherBlock.forEachCell(worldPosition, origin.getValue(TwoPartBlock.FACING), (pos, part, side, tier) -> {
            BlockState st = level.getBlockState(pos);
            if (st.is(origin.getBlock()) && st.getValue(FisherBlock.HAS_ROD) != hasRod) {
                level.setBlock(pos, st.setValue(FisherBlock.HAS_ROD, hasRod), Block.UPDATE_ALL);
            }
        });
    }

    @Override
    protected void work(Level level) {
        int slot = firstInputSlot();
        ItemStack rod = rod();
        if (rod.isEmpty() || !(level instanceof ServerLevel server)) {
            return;
        }
        if (!hasFreeOutputSlot() || countWater(level) < FeederConfig.FISHER_MIN_WATER.get()) {
            return;
        }
        LootParams params = new LootParams.Builder(server)
                .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(worldPosition))
                .withParameter(LootContextParams.TOOL, rod)
                .withLuck(EnchantmentHelper.getFishingLuckBonus(rod))
                .create(LootContextParamSets.FISHING);
        for (ItemStack catchItem : server.getServer().getLootData().getLootTable(BuiltInLootTables.FISHING).getRandomItems(params)) {
            outputOrDrop(level, catchItem);
        }
        addXp(1 + level.random.nextInt(6)); // same 1..6 a hooked fish gives

        // The bobber is drawn over the block in front of the machine, at the surface of the water one block down.
        BlockPos front = worldPosition.relative(getBlockState().getValue(TwoPartBlock.FACING), 2);
        double bx = front.getX() + 0.5;
        double by = front.getY() - 0.125;
        double bz = front.getZ() + 0.5;
        playAt(level, bx, by, bz, SoundEvents.FISHING_BOBBER_SPLASH, 0.6F);
        particlesAt(level, ParticleTypes.FISHING, bx, by, bz, 8, 0.2);
        smokeFromExhaust(level);

        if (rod.hurt(1, level.random, null)) {
            rod.shrink(1); // worn out; the next catch takes the next rod
            playAt(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, SoundEvents.ITEM_BREAK, 0.8F);
        }
        input().setStackInSlot(slot, rod);
    }

    // The exhaust pipe on top of the engine, in pixels of the machine's own block when it faces north.
    private static final double EXHAUST_X = 11.5, EXHAUST_Y = 16.5, EXHAUST_Z = 12.0;

    /** A puff over the exhaust pipe, turned to wherever the machine faces. */
    private void smokeFromExhaust(Level level) {
        double dx = EXHAUST_X / 16.0 - 0.5;
        double dz = EXHAUST_Z / 16.0 - 0.5;
        int quarterTurns = switch (getBlockState().getValue(TwoPartBlock.FACING)) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
        for (int i = 0; i < quarterTurns; i++) { // a quarter turn clockwise seen from above: east becomes south
            double nx = -dz;
            dz = dx;
            dx = nx;
        }
        particlesAt(level, ParticleTypes.SMOKE, worldPosition.getX() + 0.5 + dx, worldPosition.getY() + EXHAUST_Y / 16.0,
                worldPosition.getZ() + 0.5 + dz, 4, 0.04);
    }

    private int countWater(Level level) {
        int r = FeederConfig.FISHER_RANGE.get();
        int count = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = -3; dy <= 0; dy++) {
                    p.set(worldPosition.getX() + dx, worldPosition.getY() + dy, worldPosition.getZ() + dz);
                    if (level.getFluidState(p).is(FluidTags.WATER)) {
                        count++;
                    }
                }
            }
        }
        return count;
    }
}
