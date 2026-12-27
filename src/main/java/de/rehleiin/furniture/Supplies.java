package de.rehleiin.furniture;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** All the materials that a player can use at a workbench: first their own, then those from the chests around it. */
final class Supplies {
    private final List<Store> carried = new ArrayList<>();
    private final List<Store> chests;

    Supplies(ServerPlayer player, BlockPos workbench) {
        Inventory inventory = player.getInventory();
        carried.add(Store.of(inventory, 0, Inventory.INVENTORY_SIZE));
        carried.add(Store.of(inventory, Inventory.SLOT_OFFHAND, Inventory.SLOT_OFFHAND + 1));
        carried.addAll(Backpacks.of(player));
        chests = Chests.around(player.level(), workbench);
    }

    SuppliesPayload count() {
        return new SuppliesPayload(chests.size(), count(carried), count(chests));
    }

    private static Map<Item, Integer> count(List<Store> stores) {
        Map<Item, Integer> counts = new HashMap<>();
        for (Store store : stores) {
            store.look(stack -> {
                if (Price.isUsable(stack)) {
                    counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
                }
            });
        }
        return counts;
    }

    /** Returns how many there really were. */
    int take(Predicate<ItemStack> wanted, int count) {
        int taken = 0;
        for (List<Store> stores : List.of(carried, chests)) {
            for (Store store : stores) {
                if (taken < count) {
                    taken += store.take(wanted, count - taken);
                }
            }
        }
        return taken;
    }
}
