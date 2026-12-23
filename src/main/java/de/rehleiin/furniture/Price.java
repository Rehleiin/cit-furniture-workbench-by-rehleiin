package de.rehleiin.furniture;

import java.util.function.Predicate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;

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

    private static Predicate<ItemStack> matcher(Identifier material) {
        Item item = of(material);
        return isAnyPlanks(material) ? stack -> stack.is(ItemTags.PLANKS) : stack -> stack.is(item);
    }

    /** How many pieces the player could pay for. */
    public static int affordable(Inventory inventory, Identifier material) {
        Predicate<ItemStack> matcher = matcher(material);
        int count = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            count += matcher.test(stack) ? stack.getCount() : 0;
        }
        return count;
    }

    static void take(Inventory inventory, Identifier material, int count) {
        Predicate<ItemStack> matcher = matcher(material);
        for (int slot = 0; slot < inventory.getContainerSize() && count > 0; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (matcher.test(stack)) {
                int taken = Math.min(count, stack.getCount());
                stack.shrink(taken);
                count -= taken;
            }
        }
        inventory.setChanged();
    }
}
