package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;

/** A fence gate that opens by itself when a player comes near and closes when they have gone; see {@link AutoDoorBlock}. */
public class AutoGateBlock extends FenceGateBlock {

    private static final int CHECK_TICKS = 4;

    public AutoGateBlock(Properties properties) {
        super(properties, WoodType.OAK);
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
        super.onPlace(state, level, pos, oldState, moving);
        if (!level.isClientSide && !oldState.is(this)) {
            level.scheduleTick(pos, this, CHECK_TICKS);
        }
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.is(this)) {
            return;
        }
        if (!state.getValue(POWERED)) {
            boolean open = state.getValue(OPEN);
            AABB base = new AABB(pos);
            if (!open && AutoDoorBlock.wantsOpen(level, base, state.getValue(FACING))) {
                setOpen(level, state, pos, true);
            } else if (open && AutoDoorBlock.mayClose(level, base, state.getValue(FACING))) {
                setOpen(level, state, pos, false);
            }
        }
        level.scheduleTick(pos, this, CHECK_TICKS);
    }

    private void setOpen(Level level, BlockState state, BlockPos pos, boolean open) {
        level.setBlock(pos, state.setValue(OPEN, open), 10);
        level.playSound(null, pos, open ? SoundEvents.FENCE_GATE_OPEN : SoundEvents.FENCE_GATE_CLOSE, SoundSource.BLOCKS, 1.0F, 1.0F);
        level.gameEvent(null, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
    }
}
