package de.rehleiin.furniture;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.Item;

/** Tells the open workbench which materials there are. Only the server can look into chests. */
public record SuppliesPayload(int chests, Map<Item, Integer> carried, Map<Item, Integer> stored) implements CustomPacketPayload {
    public static final Type<SuppliesPayload> TYPE = new Type<>(CozyFurniture.id("supplies"));
    private static final StreamCodec<RegistryFriendlyByteBuf, Map<Item, Integer>> COUNTS = ByteBufCodecs.map(HashMap::new,
            ByteBufCodecs.registry(Registries.ITEM), ByteBufCodecs.VAR_INT);
    public static final StreamCodec<RegistryFriendlyByteBuf, SuppliesPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SuppliesPayload::chests,
            COUNTS, SuppliesPayload::carried,
            COUNTS, SuppliesPayload::stored,
            SuppliesPayload::new);
    public static final SuppliesPayload NONE = new SuppliesPayload(0, Map.of(), Map.of());

    @Override
    public Type<SuppliesPayload> type() {
        return TYPE;
    }
}
