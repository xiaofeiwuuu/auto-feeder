package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.Supplier;

/**
 * The shearer and the milker: on the left a low stand an animal walks onto, open in front, behind and to the left; on
 * the right the machine. Above the stand there is nothing to bump into, whatever is drawn there.
 */
public class StandBlock extends WideMachineBlock {

    private static final VoxelShape DECK = Block.box(0, 0, 0, 16, 2, 16);
    private static final VoxelShape POST = Block.box(4, 0, 4, 12, 16, 12);
    private static final VoxelShape TANK = Block.box(1, 0, 1, 15, 16, 15);

    /** What stands on top of the machine's half: a post at the back (the shearer), or a tank over both cells. */
    private final boolean post;

    public StandBlock(Properties properties, BlockEntityType.BlockEntitySupplier<? extends MachineBlockEntity> factory,
                      Supplier<? extends BlockEntityType<? extends MachineBlockEntity>> type, boolean post) {
        super(properties, factory, type, true);
        this.post = post;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        boolean upper = state.getValue(LAYER) == Layer.UPPER;
        if (!state.getValue(SIDE)) {
            return upper ? Shapes.empty() : DECK;
        }
        if (!upper) {
            return Shapes.block();
        }
        return !post ? TANK : state.getValue(PART) == Part.HEAD ? POST : Shapes.empty();
    }
}
