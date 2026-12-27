package de.rehleiin.furniture;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.PlayerInventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import org.slf4j.Logger;

/**
 * Everything that the player carries inside other items. Most backpacks keep their contents the way shulker boxes or bundles do.
 * A few mods have their own way. They are optional, so they are only reached by name, and one that has changed too much is left out.
 */
final class Backpacks {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<String, Finder> MODS = Map.of(
            "yyzsbackpack", Backpacks::yyz,
            "travelersbackpack", Backpacks::travelers,
            "sophisticatedbackpacks", Backpacks::sophisticated,
            "packedup", Backpacks::packedUp);
    private static final Set<String> BROKEN = new java.util.HashSet<>();
    private static final Identifier TRAVELERS_CONTENTS = Identifier.fromNamespaceAndPath("travelersbackpack", "backpack_container");

    private final ServerPlayer player;
    private final List<Store> found = new ArrayList<>();
    /** Stacks whose contents are already found, or must not be touched. */
    private final Set<ItemStack> done = Collections.newSetFromMap(new IdentityHashMap<>());

    private Backpacks(ServerPlayer player) {
        this.player = player;
    }

    static List<Store> of(ServerPlayer player) {
        Backpacks backpacks = new Backpacks(player);
        MODS.forEach(backpacks::ask);
        PlayerInventoryStorage slots = PlayerInventoryStorage.of(player);
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            backpacks.inventorySlot(slots, slot);
        }
        backpacks.inventorySlot(slots, Inventory.SLOT_OFFHAND);
        backpacks.ask("trinkets", Backpacks::trinkets);
        return backpacks.found;
    }

    private interface Finder {
        void find(Backpacks backpacks) throws ReflectiveOperationException;
    }

    private void ask(String mod, Finder finder) {
        if (!FabricLoader.getInstance().isModLoaded(mod) || BROKEN.contains(mod)) {
            return;
        }
        int before = found.size();
        try {
            finder.find(this);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            found.subList(before, found.size()).clear();
            BROKEN.add(mod);
            LOGGER.warn("Materials inside backpacks from {} can not be used at the furniture workbench", mod, e);
        }
    }

    private void inventorySlot(PlayerInventoryStorage slots, int slot) {
        ItemStack stack = player.getInventory().getItem(slot);
        if (stack.getCount() != 1 || inside(stack, player.getInventory()::setChanged) || !done.add(stack)) {
            return;
        }
        Storage<ItemVariant> storage = ContainerItemContext.ofPlayerSlot(player, slots.getSlot(slot)).find(ItemStorage.ITEM);
        if (storage != null) {
            found.add(Store.of(storage));
        }
    }

    /** Whether the stack keeps its contents like a shulker box. */
    private boolean inside(ItemStack stack, Runnable changed) {
        if (stack.getCount() != 1 || done.contains(stack)) {
            return false;
        }
        DataComponentType<ItemContainerContents> type = contents(stack);
        if (type == null) {
            return false;
        }
        done.add(stack);
        found.add(Store.of(stack, type, changed));
        return true;
    }

    @SuppressWarnings("unchecked")
    private static @org.jspecify.annotations.Nullable DataComponentType<ItemContainerContents> contents(ItemStack stack) {
        if (stack.has(DataComponents.CONTAINER)) {
            return DataComponents.CONTAINER;
        }
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(TRAVELERS_CONTENTS);
        return type != null && stack.get(type) instanceof ItemContainerContents ? (DataComponentType<ItemContainerContents>) type : null;
    }

    private void trinkets() throws ReflectiveOperationException {
        Object worn = Class.forName("eu.pb4.trinkets.api.TrinketsApi").getMethod("getAttachment", LivingEntity.class).invoke(null, player);
        Map<?, ?> inventories = (Map<?, ?>) Class.forName("eu.pb4.trinkets.api.TrinketAttachment").getMethod("getInventories").invoke(worn);
        for (Object inventory : inventories.values()) {
            Container container = (Container) inventory;
            for (int slot = 0; slot < container.getContainerSize(); slot++) {
                inside(container.getItem(slot), container::setChanged);
            }
        }
    }

    /** The contents of the chosen backpack are extra slots of the inventory. The item itself only gets a copy of them. */
    private void yyz() throws ReflectiveOperationException {
        Class<?> helper = Class.forName("com.yyz.yyzsbackpack.api.helper.BackpackSlotHelper");
        Inventory inventory = player.getInventory();
        done.add((ItemStack) helper.getMethod("getSelectedBackpack", Player.class).invoke(null, player));
        int size = (int) Class.forName("com.yyz.yyzsbackpack.api.IExtendedInventory").getMethod("yyzsbackpack$getTotalSize").invoke(inventory);
        found.add(Store.of(inventory, inventory.getContainerSize(), size));
        for (Object stack : (Collection<?>) helper.getMethod("getAllBackpackStacks", Player.class).invoke(null, player)) {
            inside((ItemStack) stack, inventory::setChanged);
        }
    }

    /** Only the worn backpack needs this, the others keep their contents like a shulker box. */
    private void travelers() throws ReflectiveOperationException {
        Class<?> worn = Class.forName("com.tiviacz.travelersbackpack.attachment.AttachmentUtils");
        done.add((ItemStack) worn.getMethod("getWearingBackpack", Player.class).invoke(null, player));
        Object backpack = worn.getMethod("getBackpackWrapper", Player.class).invoke(null, player);
        if (backpack != null) {
            Container storage = (Container) backpack.getClass().getMethod("getStorage").invoke(backpack);
            found.add(Store.of(storage, 0, storage.getContainerSize()));
        }
    }

    @SuppressWarnings("unchecked")
    private void sophisticated() throws ReflectiveOperationException {
        String start = "net.p3pp3rf1y.sophisticatedbackpacks.";
        Class<?> provider = Class.forName(start + "util.PlayerInventoryProvider");
        Class<?> visitor = Class.forName(start + "util.PlayerInventoryProvider$BackpackInventorySlotConsumer");
        List<ItemStack> backpacks = new ArrayList<>();
        Object collect = Proxy.newProxyInstance(visitor.getClassLoader(), new Class<?>[] {visitor}, (proxy, method, arguments) -> {
            if (method.getName().equals("accept")) {
                backpacks.add((ItemStack) arguments[0]);
            }
            return false;
        });
        provider.getMethod("runOnBackpacks", Player.class, visitor).invoke(provider.getMethod("get").invoke(null), player, collect);
        Method open = Class.forName(start + "backpack.wrapper.BackpackWrapper").getMethod("fromStack", ItemStack.class);
        for (ItemStack stack : backpacks) {
            if (done.add(stack)) {
                Object backpack = open.invoke(null, stack);
                Object storage = open.getReturnType().getMethod("getInventoryHandler").invoke(backpack);
                found.add(Store.of((Storage<ItemVariant>) storage));
            }
        }
    }

    private void packedUp() throws ReflectiveOperationException {
        DataComponentType<?> id = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.fromNamespaceAndPath("packedup", "inventory_id"));
        Method find = Class.forName("com.supermartijn642.packedup.storage.BackpackStorageManager").getMethod("getInventory", int.class);
        Method stacks = find.getReturnType().getMethod("getStacks");
        Method extract = find.getReturnType().getMethod("extractItem", int.class, int.class);
        for (ItemStack stack : player.getInventory()) {
            Object backpack = id != null && stack.get(id) instanceof Integer number && done.add(stack) ? find.invoke(null, number) : null;
            if (backpack != null) {
                found.add(new Store() {
                    @Override
                    public void look(Consumer<ItemStack> viewer) {
                        stacks().forEach(viewer);
                    }

                    @Override
                    public int take(Predicate<ItemStack> wanted, int count) {
                        int taken = 0;
                        for (int slot = 0; slot < stacks().size() && taken < count; slot++) {
                            if (wanted.test(stacks().get(slot))) {
                                taken += ((ItemStack) call(extract, slot, count - taken)).getCount();
                            }
                        }
                        return taken;
                    }

                    @SuppressWarnings("unchecked")
                    private List<ItemStack> stacks() {
                        return (List<ItemStack>) call(stacks);
                    }

                    private Object call(Method method, Object... arguments) {
                        try {
                            return method.invoke(backpack, arguments);
                        } catch (ReflectiveOperationException e) {
                            throw new IllegalStateException(e);
                        }
                    }
                });
            }
        }
    }
}
