package de.rehleiin.furniture.client;

import de.rehleiin.furniture.Piece;
import java.util.Locale;
import java.util.regex.Pattern;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

/** The shelves of the workbench. The packs do not sort their pieces, so the names have to do. The first that fits counts. */
public enum Category {
    SEATS(Items.OAK_STAIRS, "chair|sofa|stool|bench|couch|throne|loveseat|ottoman|pouf|window ?seat|swing ?set|armchair|recliner|[lrcms]sofa"),
    BEDS(Items.BED.red(), "(?<!pet |cat |dog |flower ?|plant ?|garden ?)beds?\\b|bed ?frame|bunk|crib|canopy|canmatch|headboard|hammock"),
    KITCHEN(Items.FURNACE, "counter|sink|stove|oven|fridge|refrigerator|microwave|toaster|blender|kettle|teapot|\\bpots?\\b(?! ?plant)|\\bpans?\\b|plates?\\b|\\bcups?\\b|mugs?\\b|cutting ?board|coffee|kitchen|dish|grill|cooker|mixer|spice|knife|utensil|bowl|faucet"),
    TABLES(Items.CRAFTING_TABLE, "table(?!cloth)|desk|vanity"),
    STORAGE(Items.CHEST, "cabinet|drawer|dresser|shelf|shelves|bookcase|wardrobe|closet|cupboard|night ?stand|chest|barrel|crate|\\bbox(es)?\\b|basket|trunk|rack"),
    LIGHTS(Items.LANTERN, "lamp|lantern|candle|torch|chandelier|sconce|fire ?place|lights?\\b(?! (blue|gray|grey))"),
    TEXTILES(Items.CARPET.red(), "rugs?\\b|carpet|blanket|pillow|cushion|curtain|table ?cloth|towel|awning|tapestry|bunting"),
    PLANTS(Items.FLOWERING_AZALEA, "flower|plant|fern|vine|succulent|bouquet|lattice|wisteria|leaves|sapling|bush|cactus|mushroom|hedge|garden|seedling|tree\\b"),
    FOOD(Items.CAKE, "cake|pie\\b|bread|cookie|donut|muffin|ice cream|pizza|sushi|ramen|soup|fruit|food|\\btea\\b|candy|chocolate|sandwich|burger"),
    WALL(Items.PAINTING, "painting|picture|poster|frame|sign\\b|clock|mirror|banner|flag|shutter|window|wreath|garland"),
    DECORATION(Items.FLOWER_POT, ""),
    WEARABLES(Items.CARVED_PUMPKIN, "");

    static final int LAMP = 14;
    private static final Pattern GLOWS = Pattern.compile(
            "lamp|lantern|candle|torch|chandelier|sconce|fire ?place|camp ?fire|(string|fairy|night|ceiling|wall) ?lights?|neon|bonfire");
    private static final Pattern DARK = Pattern.compile("unlit|\\boff\\b|street sign");
    private static final int DIM = 7;
    private static final TagKey<Item> FLOWERS = TagKey.create(Registries.ITEM, Identifier.withDefaultNamespace("flowers"));

    private final Item icon;
    private final Pattern words;

    Category(Item icon, String words) {
        this.icon = icon;
        this.words = words.isEmpty() ? null : Pattern.compile(words);
    }

    ItemStack icon() {
        return icon.getDefaultInstance();
    }

    Component title() {
        return Component.translatable("rehleiin_furniture.category." + name().toLowerCase(Locale.ROOT));
    }

    static Category of(Piece piece, Identifier material) {
        String name = piece.name().toLowerCase(Locale.ROOT);
        ItemStack stack = BuiltInRegistries.ITEM.getValue(material).getDefaultInstance();
        if (isWearable(stack)) {
            return WEARABLES;
        }
        for (Category category : values()) {
            if (category.words != null && category.words.matcher(name).find()) {
                return category;
            }
        }
        if (piece.light() > 0) {
            return LIGHTS;
        }
        if (stack.has(DataComponents.FOOD)) {
            return FOOD;
        }
        return stack.is(ItemTags.SAPLINGS) || stack.is(ItemTags.LEAVES) || stack.is(FLOWERS) ? PLANTS : DECORATION;
    }

    /** Swords, hats and other things that packs hold or wear rather than put into a room. */
    private static boolean isWearable(ItemStack stack) {
        return stack.has(DataComponents.EQUIPPABLE) && !stack.is(ItemTags.WOOL_CARPETS) || stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES)
                || stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES)
                || stack.is(Items.BOW) || stack.is(Items.CROSSBOW) || stack.is(Items.SHIELD);
    }

    /** The light level a piece gives off. */
    static int lightOf(String name, Identifier material) {
        String text = name.toLowerCase(Locale.ROOT);
        if (DARK.matcher(text).find()) {
            return 0;
        }
        if (GLOWS.matcher(text).find()) {
            return LAMP;
        }
        int blockLight = Block.byItem(BuiltInRegistries.ITEM.getValue(material)).defaultBlockState().getLightEmission();
        return blockLight >= DIM ? LAMP : 0;
    }
}
