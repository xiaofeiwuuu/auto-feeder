package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.Supplier;

/**
 * The hen house, two blocks each way and one high: across the back the chest the eggs are kept in, in front of it two
 * open nests hens walk into and sit on. It was two high for a while; the UPPER cells of one placed then are empty, and
 * its block entity takes them away.
 */
public class EggCollectorBlock extends WideMachineBlock {

    /** The floor of a nest: its low boards are only drawn, a hen steps over them. And the chest. */
    private static final VoxelShape NEST = Block.box(0, 0, 0, 16, 3, 16);
    private static final VoxelShape CHEST = Block.box(0, 0, 0, 16, 15, 16);

    public EggCollectorBlock(Properties properties, BlockEntityType.BlockEntitySupplier<? extends MachineBlockEntity> factory,
                             Supplier<? extends BlockEntityType<? extends MachineBlockEntity>> type) {
        super(properties, factory, type, false);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return state.getValue(LAYER) == Layer.UPPER ? RenderShape.INVISIBLE : super.getRenderShape(state);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if (state.getValue(LAYER) == Layer.UPPER) {
            return Shapes.empty();
        }
        return state.getValue(PART) == Part.HEAD ? NEST : CHEST;
    }
}
