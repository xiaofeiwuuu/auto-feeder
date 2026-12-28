package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A door that opens by itself when a player comes near and closes again when they have gone. It is a normal door
 * otherwise: it can still be opened by hand and by redstone, and a door held open by redstone is left alone.
 */
public class AutoDoorBlock extends DoorBlock {

    /** Iron's sounds, but, unlike an iron door, it can be opened by hand. */
    public static final BlockSetType TYPE = BlockSetType.register(new BlockSetType("autofeeder_auto", true, SoundType.METAL,
            SoundEvents.IRON_DOOR_CLOSE, SoundEvents.IRON_DOOR_OPEN, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundEvents.IRON_TRAPDOOR_OPEN,
            SoundEvents.METAL_PRESSURE_PLATE_CLICK_OFF, SoundEvents.METAL_PRESSURE_PLATE_CLICK_ON,
            SoundEvents.STONE_BUTTON_CLICK_OFF, SoundEvents.STONE_BUTTON_CLICK_ON));

    private static final int CHECK_TICKS = 4;

    public AutoDoorBlock(Properties properties) {
        super(properties, TYPE);
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
        super.onPlace(state, level, pos, oldState, moving);
        if (!level.isClientSide && !oldState.is(this) && state.getValue(HALF) == DoubleBlockHalf.LOWER) {
            level.scheduleTick(pos, this, CHECK_TICKS);
        }
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.is(this) || state.getValue(HALF) != DoubleBlockHalf.LOWER) {
            return;
        }
        if (!state.getValue(POWERED)) {
            boolean open = state.getValue(OPEN);
            AABB base = new AABB(pos).minmax(new AABB(pos.above()));
            if (!open && wantsOpen(level, base, state.getValue(FACING))) {
                setOpen(null, level, state, pos, true);
            } else if (open && mayClose(level, base, state.getValue(FACING))) {
                setOpen(null, level, state, pos, false);
            }
        }
        level.scheduleTick(pos, this, CHECK_TICKS);
    }

    /**
     * The area in which a player makes a door open. The door's front is the side you stood on when placing it; its
     * back is the side it faces, normally the inside of a house. Players get a long reach on the front and only a
     * short one on the back, so in a small house a door that has closed does not open again just because you are
     * still in the room.
     *
     * @param base   the block (or blocks) of the door
     * @param facing the door's FACING property
     */
    static AABB detection(AABB base, Direction facing, double front, double back, double sideways, double vertical) {
        Vec3 towardsBack = Vec3.atLowerCornerOf(facing.getNormal()).scale(back);
        Vec3 towardsFront = Vec3.atLowerCornerOf(facing.getOpposite().getNormal()).scale(front);
        AABB box = base.expandTowards(towardsBack).expandTowards(towardsFront);
        boolean alongX = facing.getAxis() == Direction.Axis.X; // the door's width runs across the facing axis
        return box.inflate(alongX ? 0 : sideways, vertical, alongX ? sideways : 0);
    }

    static boolean playerIn(Level level, AABB box) {
        return !level.getEntitiesOfClass(Player.class, box, p -> !p.isSpectator()).isEmpty();
    }

    /** Whether the door should be opened for somebody now / may be closed now. */
    static boolean wantsOpen(Level level, AABB base, Direction facing) {
        double r = FeederConfig.AUTO_DOOR_RADIUS.get();
        return playerIn(level, detection(base, facing, r, FeederConfig.AUTO_DOOR_BACK_RADIUS.get(), r, 0.0));
    }

    static boolean mayClose(Level level, AABB base, Direction facing) {
        double margin = FeederConfig.AUTO_DOOR_CLOSE_MARGIN.get();
        double r = FeederConfig.AUTO_DOOR_RADIUS.get() + margin;
        return !playerIn(level, detection(base, facing, r, FeederConfig.AUTO_DOOR_BACK_RADIUS.get() + margin, r, 0.0));
    }
}
