package de.rehleiin.furniture;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.item.ItemStack;

/** Makes pieces at a workbench. The material is the item the pack's author chose for the piece. */
public record CraftPayload(BlockPos workbench, Piece piece, Identifier material, int count) implements CustomPacketPayload {
    public static final Type<CraftPayload> TYPE = new Type<>(CozyFurniture.id("craft"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CraftPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, CraftPayload::workbench,
            Piece.STREAM_CODEC, CraftPayload::piece,
            Identifier.STREAM_CODEC, CraftPayload::material,
            ByteBufCodecs.VAR_INT, CraftPayload::count,
            CraftPayload::new);
    private static final double REACH = 4.0;

    void handle(ServerPlayer player) {
        if (player.isSpectator() || !player.isWithinBlockInteractionRange(workbench, REACH)
                || !player.level().getBlockState(workbench).is(CozyFurniture.WORKBENCH)) {
            return;
        }
        boolean free = player.hasInfiniteMaterials();
        int made = Math.min(Math.min(count, CozyFurniture.PIECE_ITEM.getDefaultMaxStackSize()),
                free ? Integer.MAX_VALUE : Price.affordable(player.getInventory(), material));
        if (made <= 0) {
            return;
        }
        if (!free) {
            Price.take(player.getInventory(), material, made);
        }
        ItemStack stack = new ItemStack(CozyFurniture.PIECE_ITEM, made);
        stack.set(CozyFurniture.PIECE, piece);
        player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
        player.level().playSound(null, workbench, SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.BLOCKS, 1.0F, 1.0F);
    }

    @Override
    public Type<CraftPayload> type() {
        return TYPE;
    }
}
