package de.rehleiin.furniture;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

/** Puts the held piece where the player saw the preview. */
public record PlacePayload(boolean offHand, Spot spot) implements CustomPacketPayload {
    public static final Type<PlacePayload> TYPE = new Type<>(CozyFurniture.id("place"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PlacePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, PlacePayload::offHand,
            Spot.STREAM_CODEC, PlacePayload::spot,
            PlacePayload::new);
    /** Large pieces can have their middle further away than the spot the player points at. */
    private static final double EXTRA_REACH = 3.0;

    void handle(ServerPlayer player) {
        ItemStack stack = player.getItemInHand(offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        Piece piece = Piece.of(stack);
        if (piece == null || !stack.is(CozyFurniture.PIECE_ITEM) || player.isSpectator()) {
            return;
        }
        Level level = player.level();
        double reach = player.blockInteractionRange() + EXTRA_REACH;
        // Written so that broken numbers do not pass.
        if (!(spot.box(piece).distanceToSqr(player.getEyePosition()) <= reach * reach)
                || !player.mayUseItemAt(BlockPos.containing(spot.at()), Direction.UP, stack)) {
            return;
        }
        PieceEntity entity = new PieceEntity(level, stack.copyWithCount(1), spot);
        level.addFreshEntity(entity);
        entity.lightUp();
        level.gameEvent(player, GameEvent.ENTITY_PLACE, entity.position());
        entity.playSound(SoundEvents.WOOD_PLACE, 1.0F, 0.9F);
        stack.consume(1, player);
    }

    @Override
    public Type<PlacePayload> type() {
        return TYPE;
    }
}
