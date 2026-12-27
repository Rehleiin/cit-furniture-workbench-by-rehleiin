package de.rehleiin.furniture;

import java.util.regex.Pattern;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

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
    private static final Pattern HAT = Pattern.compile("\\bhats?\\b", Pattern.CASE_INSENSITIVE);

    void handle(ServerPlayer player) {
        if (!canUse(player, workbench)) {
            return;
        }
        int made = Mth.clamp(count, 0, CozyFurniture.PIECE_ITEM.getDefaultMaxStackSize());
        if (!player.hasInfiniteMaterials()) {
            made = new Supplies(player, workbench).take(Price.matcher(material), made);
        }
        if (made <= 0) {
            return;
        }
        ItemStack stack = new ItemStack(CozyFurniture.PIECE_ITEM, made);
        stack.set(CozyFurniture.PIECE, piece);
        if (isForHead()) {
            stack.set(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.HEAD).setDamageOnHurt(false).build());
        }
        player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
        player.level().playSound(null, workbench, SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.BLOCKS, 1.0F, 1.0F);
        ServerPlayNetworking.send(player, new Supplies(player, workbench).count());
    }

    static boolean canUse(ServerPlayer player, BlockPos workbench) {
        return !player.isSpectator() && player.isWithinBlockInteractionRange(workbench, REACH)
                && player.level().getBlockState(workbench).is(CozyFurniture.WORKBENCH);
    }

    /**
     * Packs make hats and masks out of something that can be worn on the head, such as a carved pumpkin.
     * Heads of monsters are only decoration there.
     */
    private boolean isForHead() {
        ItemStack stack = BuiltInRegistries.ITEM.getValue(material).getDefaultInstance();
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.slot() == EquipmentSlot.HEAD && !stack.is(ItemTags.SKULLS) || HAT.matcher(piece.name()).find();
    }

    @Override
    public Type<CraftPayload> type() {
        return TYPE;
    }
}
