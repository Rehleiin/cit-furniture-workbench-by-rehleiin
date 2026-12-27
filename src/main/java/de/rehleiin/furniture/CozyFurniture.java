package de.rehleiin.furniture;

import java.util.function.Function;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

public class CozyFurniture implements ModInitializer {
    public static final String MOD_ID = "rehleiin_furniture";

    public static final WorkbenchBlock WORKBENCH = workbench();
    public static final Item WORKBENCH_ITEM = item("workbench", new Item.Properties().useBlockDescriptionPrefix(),
            properties -> new BlockItem(WORKBENCH, properties));
    public static final DataComponentType<Piece> PIECE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("piece"),
            DataComponentType.<Piece>builder().persistent(Piece.CODEC).networkSynchronized(Piece.STREAM_CODEC).build());
    /** Every piece from the CIT packs is this item, the component says which one. */
    public static final Item PIECE_ITEM = item("piece", new Item.Properties(), PieceItem::new);
    public static final EntityType<PieceEntity> PIECE_ENTITY = pieceEntity();
    public static final EntityType<SeatEntity> SEAT_ENTITY = seatEntity();

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    private static WorkbenchBlock workbench() {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id("workbench"));
        return Registry.register(BuiltInRegistries.BLOCK, key, new WorkbenchBlock(BlockBehaviour.Properties.of()
                .mapColor(MapColor.WOOD).strength(2.5F).sound(SoundType.WOOD).noOcclusion().ignitedByLava().setId(key)));
    }

    private static EntityType<PieceEntity> pieceEntity() {
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id("piece"));
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
                EntityType.Builder.<PieceEntity>of(PieceEntity::new, MobCategory.MISC).noLootTable().fireImmune()
                        .sized(0.5F, 0.5F).clientTrackingRange(10).updateInterval(Integer.MAX_VALUE).build(key));
    }

    private static EntityType<SeatEntity> seatEntity() {
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id("seat"));
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
                EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC).noLootTable().noSummon().fireImmune()
                        .sized(0.01F, 0.01F).passengerAttachments(0.0F).clientTrackingRange(10).updateInterval(Integer.MAX_VALUE).build(key));
    }

    private static Item item(String path, Item.Properties properties, Function<Item.Properties, Item> factory) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(path));
        Item item = factory.apply(properties.setId(key));
        if (item instanceof BlockItem block) {
            block.registerBlocks(Item.BY_BLOCK, block);
        }
        return Registry.register(BuiltInRegistries.ITEM, key, item);
    }

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("main"), FabricCreativeModeTab.builder()
                .title(Component.translatable("itemGroup.rehleiin_furniture"))
                .icon(WORKBENCH_ITEM::getDefaultInstance)
                .displayItems((parameters, output) -> output.accept(WORKBENCH_ITEM)).build());
        PayloadTypeRegistry.serverboundPlay().register(CraftPayload.TYPE, CraftPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PlacePayload.TYPE, PlacePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(CraftPayload.TYPE, (payload, context) -> payload.handle(context.player()));
        ServerPlayNetworking.registerGlobalReceiver(PlacePayload.TYPE, (payload, context) -> payload.handle(context.player()));
        PayloadTypeRegistry.serverboundPlay().register(UsePayload.TYPE, UsePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(NudgePayload.TYPE, NudgePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(UsePayload.TYPE, (payload, context) -> payload.handle(context.player()));
        ServerPlayNetworking.registerGlobalReceiver(NudgePayload.TYPE, (payload, context) -> payload.handle(context.player()));
        PayloadTypeRegistry.serverboundPlay().register(LookPayload.TYPE, LookPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SuppliesPayload.TYPE, SuppliesPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(LookPayload.TYPE, (payload, context) -> payload.handle(context.player()));
        Sleeping.register();
    }
}
