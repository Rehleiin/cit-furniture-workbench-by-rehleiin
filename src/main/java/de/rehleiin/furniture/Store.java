package de.rehleiin.furniture;

import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/** Something that materials can be taken from, such as a chest or a backpack. */
interface Store {
    /** Shows every stack inside. They must not be changed. */
    void look(Consumer<ItemStack> viewer);

    /** Takes up to this many matching items and returns how many there were. */
    int take(Predicate<ItemStack> wanted, int count);

    /** The slots from first up to, but without, end. */
    static Store of(Container container, int first, int end) {
        return new Store() {
            @Override
            public void look(Consumer<ItemStack> viewer) {
                for (int slot = first; slot < end; slot++) {
                    viewer.accept(container.getItem(slot));
                }
            }

            @Override
            public int take(Predicate<ItemStack> wanted, int count) {
                int taken = 0;
                for (int slot = first; slot < end && taken < count; slot++) {
                    if (wanted.test(container.getItem(slot))) {
                        taken += container.removeItem(slot, count - taken).getCount();
                    }
                }
                if (taken > 0) {
                    container.setChanged();
                }
                return taken;
            }
        };
    }

    static Store of(Storage<ItemVariant> storage) {
        return new Store() {
            @Override
            public void look(Consumer<ItemStack> viewer) {
                for (StorageView<ItemVariant> view : storage.nonEmptyViews()) {
                    viewer.accept(view.getResource().toStack((int) Math.min(view.getAmount(), Integer.MAX_VALUE)));
                }
            }

            @Override
            public int take(Predicate<ItemStack> wanted, int count) {
                int taken = 0;
                try (Transaction transaction = Transaction.openOuter()) {
                    for (StorageView<ItemVariant> view : storage.nonEmptyViews()) {
                        if (taken < count && wanted.test(view.getResource().toStack())) {
                            taken += (int) view.extract(view.getResource(), count - taken, transaction);
                        }
                    }
                    transaction.commit();
                }
                return taken;
            }
        };
    }

    /** What an item carries inside it, the way a shulker box does. */
    static Store of(ItemStack holder, DataComponentType<ItemContainerContents> type, Runnable changed) {
        return new Store() {
            @Override
            public void look(Consumer<ItemStack> viewer) {
                holder.getOrDefault(type, ItemContainerContents.EMPTY).nonEmptyItemCopyStream().forEach(viewer);
            }

            @Override
            public int take(Predicate<ItemStack> wanted, int count) {
                ItemContainerContents contents = holder.getOrDefault(type, ItemContainerContents.EMPTY);
                NonNullList<ItemStack> stacks = NonNullList.withSize(contents.size(), ItemStack.EMPTY);
                contents.copyInto(stacks);
                int taken = 0;
                for (ItemStack stack : stacks) {
                    if (taken < count && wanted.test(stack)) {
                        int part = Math.min(count - taken, stack.getCount());
                        stack.shrink(part);
                        taken += part;
                    }
                }
                if (taken > 0) {
                    holder.set(type, ItemContainerContents.fromItems(stacks));
                    changed.run();
                }
                return taken;
            }
        };
    }
}
