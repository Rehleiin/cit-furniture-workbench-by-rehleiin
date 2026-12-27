package de.rehleiin.furniture;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Asks for the materials at a workbench. The open screen repeats this, so that it notices changes. */
public record LookPayload(BlockPos workbench) implements CustomPacketPayload {
    public static final Type<LookPayload> TYPE = new Type<>(CozyFurniture.id("look"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LookPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, LookPayload::workbench, LookPayload::new);

    void handle(ServerPlayer player) {
        if (CraftPayload.canUse(player, workbench)) {
            ServerPlayNetworking.send(player, new Supplies(player, workbench).count());
        }
    }

    @Override
    public Type<LookPayload> type() {
        return TYPE;
    }
}
