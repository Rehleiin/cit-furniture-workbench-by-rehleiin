package de.rehleiin.furniture;

import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

/**
 * One rule for every piece: it costs one of the item that the pack's author would have renamed for it.
 * If that would be a tool or something valuable, any planks do.
 */
public final class Price {
    private static final TagKey<Item> TOO_PRECIOUS = TagKey.create(Registries.ITEM, CozyFurniture.id("too_precious"));

    private Price() {
    }

    /** The item to pay with, or oak planks if any planks do. */
    public static Item of(Identifier material) {
        Item item = BuiltInRegistries.ITEM.getOptional(material).orElse(Items.AIR);
        ItemStack stack = item.getDefaultInstance();
        boolean cheap = item != Items.AIR && !stack.has(DataComponents.MAX_DAMAGE) && stack.getRarity() == Rarity.COMMON
                && !stack.is(TOO_PRECIOUS);
        return cheap ? item : Items.OAK_PLANKS;
    }

    public static boolean isAnyPlanks(Identifier material) {
        return of(material) == Items.OAK_PLANKS && !material.equals(BuiltInRegistries.ITEM.getKey(Items.OAK_PLANKS));
    }

    static Predicate<ItemStack> matcher(Identifier material) {
        Item item = of(material);
        return isAnyPlanks(material) ? stack -> stack.is(ItemTags.PLANKS) && isUsable(stack) : stack -> stack.is(item) && isUsable(stack);
    }

    /** How many pieces these items could pay for. */
    public static int affordable(Map<Item, Integer> items, Identifier material) {
        Item item = of(material);
        if (!isAnyPlanks(material)) {
            return items.getOrDefault(item, 0);
        }
        return items.entrySet().stream().filter(entry -> entry.getKey().getDefaultInstance().is(ItemTags.PLANKS)).mapToInt(Map.Entry::getValue).sum();
    }

    /** Nobody wants to lose something they gave a name or an enchantment to, or that has something inside. */
    static boolean isUsable(ItemStack stack) {
        return !stack.isEmpty() && !stack.has(DataComponents.CUSTOM_NAME) && !EnchantmentHelper.hasAnyEnchantments(stack)
                && stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItemCopyStream().findAny().isEmpty()
                && stack.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY).isEmpty();
    }
}
