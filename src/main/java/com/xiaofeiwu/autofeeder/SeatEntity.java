package com.xiaofeiwu.autofeeder;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

/**
 * An invisible entity a player rides to sit on the fisher's stool. It exists only while somebody sits on it:
 * it goes away when the rider gets off, or when the stool is gone.
 */
public class SeatEntity extends Entity {

    private BlockPos stool = BlockPos.ZERO;

    public SeatEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    /** Where the stool is, so the seat can tell when it has been broken. */
    public void setStool(BlockPos pos) {
        this.stool = pos;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            return;
        }
        if (getPassengers().isEmpty() || !isSeatBlock(level().getBlockState(stool).getBlock())) {
            discard();
        }
    }

    /** The blocks a seat belongs to: the fisher's stool and the claw machine's. */
    private static boolean isSeatBlock(net.minecraft.world.level.block.Block block) {
        return block instanceof FisherBlock || block instanceof ClawMachineBlock;
    }

    public BlockPos stool() {
        return stool;
    }

    @Override
    public double getPassengersRidingOffset() {
        return 0.0;
    }

    @Override
    protected boolean canRide(Entity vehicle) {
        return false;
    }

    /** Gets the rider off next to the stool, not inside it. */
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return new Vec3(getX(), getY() + 0.6, getZ());
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
