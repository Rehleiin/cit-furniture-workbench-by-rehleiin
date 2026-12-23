package de.rehleiin.furniture;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ByIdMap;
import net.minecraft.world.phys.Vec3;

/**
 * What the player does with a placed piece. The client decides this, because it alone knows the shape.
 *
 * @param at where to sit or lie
 */
public record UsePayload(int entity, Action action, Vec3 at) implements CustomPacketPayload {
    public enum Action {
        TURN, TURN_BACK, SIT, LIE;

        static final StreamCodec<io.netty.buffer.ByteBuf, Action> STREAM_CODEC = ByteBufCodecs.idMapper(
                ByIdMap.continuous(Action::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), Action::ordinal);
    }

    public static final Type<UsePayload> TYPE = new Type<>(CozyFurniture.id("use"));
    public static final StreamCodec<RegistryFriendlyByteBuf, UsePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, UsePayload::entity,
            Action.STREAM_CODEC, UsePayload::action,
            Vec3.STREAM_CODEC, UsePayload::at,
            UsePayload::new);
    private static final double EXTRA_REACH = 1.0;

    void handle(ServerPlayer player) {
        if (!(player.level().getEntity(entity) instanceof PieceEntity piece) || player.isSpectator()
                || !isInReach(player, piece)) {
            return;
        }
        switch (action) {
            case TURN -> piece.turn(player, 1);
            case TURN_BACK -> piece.turn(player, -1);
            case SIT -> SeatEntity.sit(player, piece, at);
            case LIE -> Sleeping.lie(player, piece, at);
        }
    }

    static boolean isInReach(ServerPlayer player, PieceEntity piece) {
        double reach = player.entityInteractionRange() + EXTRA_REACH;
        return piece.getBoundingBox().distanceToSqr(player.getEyePosition()) <= reach * reach;
    }

    @Override
    public Type<UsePayload> type() {
        return TYPE;
    }
}
