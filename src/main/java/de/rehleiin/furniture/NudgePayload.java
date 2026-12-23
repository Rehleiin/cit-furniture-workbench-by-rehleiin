package de.rehleiin.furniture;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;

/** Moves a placed piece by single pixels. */
public record NudgePayload(int entity, int x, int y, int z) implements CustomPacketPayload {
    public static final Type<NudgePayload> TYPE = new Type<>(CozyFurniture.id("nudge"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NudgePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, NudgePayload::entity,
            ByteBufCodecs.VAR_INT, NudgePayload::x,
            ByteBufCodecs.VAR_INT, NudgePayload::y,
            ByteBufCodecs.VAR_INT, NudgePayload::z,
            NudgePayload::new);

    void handle(ServerPlayer player) {
        if (player.level().getEntity(entity) instanceof PieceEntity piece && player.mayBuild() && !player.isSpectator()
                && UsePayload.isInReach(player, piece)) {
            piece.nudge(Mth.clamp(x, -1, 1), Mth.clamp(y, -1, 1), Mth.clamp(z, -1, 1));
        }
    }

    @Override
    public Type<NudgePayload> type() {
        return TYPE;
    }
}
