package de.rehleiin.furniture;

import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** What a player really sits on. Nobody sees it, and it is gone as soon as the player gets up. */
public class SeatEntity extends Entity {
    /** How far the head turns to each side, the same as in a boat. */
    private static final float MAX_TURN = 105.0F;
    /** Two players do not fit onto the same cushion. */
    private static final double WIDTH = 0.4;

    private @Nullable PieceEntity piece;
    private @Nullable Spot spot;
    /** Where the player got on, so that nobody gets up inside a table. */
    private @Nullable Vec3 stood;

    public SeatEntity(EntityType<? extends SeatEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    static void sit(ServerPlayer player, PieceEntity piece, Vec3 at) {
        ServerLevel level = player.level();
        if (player.isPassenger() || player.isSleeping() || !piece.getBoundingBox().inflate(0.5).contains(at)
                || !level.getEntitiesOfClass(SeatEntity.class, new AABB(at, at).inflate(WIDTH)).isEmpty()) {
            return;
        }
        SeatEntity seat = new SeatEntity(CozyFurniture.SEAT_ENTITY, level);
        seat.piece = piece;
        seat.spot = piece.spot();
        seat.stood = player.position();
        seat.setPos(at);
        seat.setYRot(piece.spot().degrees());
        level.addFreshEntity(seat);
        if (!player.startRiding(seat)) {
            seat.discard();
        }
    }

    @Override
    public void tick() {
        if (!level().isClientSide() && (!isVehicle() || piece == null || piece.isRemoved() || !piece.spot().equals(spot))) {
            ejectPassengers();
            discard();
        }
    }

    @Override
    protected void addPassenger(Entity passenger) {
        super.addPassenger(passenger);
        passenger.setYRot(getYRot());
        passenger.yRotO = getYRot();
        passenger.setYHeadRot(getYRot());
        passenger.setYBodyRot(getYRot());
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        super.positionRider(passenger, move);
        passenger.setYBodyRot(getYRot());
    }

    @Override
    public void onPassengerTurned(Entity passenger) {
        passenger.setYBodyRot(getYRot());
        float turned = Mth.wrapDegrees(passenger.getYRot() - getYRot());
        float allowed = Mth.clamp(turned, -MAX_TURN, MAX_TURN);
        passenger.yRotO += allowed - turned;
        passenger.setYRot(passenger.getYRot() + allowed - turned);
        passenger.setYHeadRot(passenger.getYRot());
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return stood != null ? stood : super.getDismountLocationForPassenger(passenger);
    }

    /** Nobody can ride something that is never saved, so it is left out here instead of in its type. */
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
    }
}
