package de.rehleiin.furniture;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.jspecify.annotations.Nullable;

/** Finds the chests that touch a workbench, and from there every chest that a hopper connects to them. */
final class Chests {
    /** For storage from other mods that is not recognized on its own. */
    private static final TagKey<Block> SUPPLIES = TagKey.create(Registries.BLOCK, CozyFurniture.id("supplies"));
    private static final int MOST = 32;
    private static final int MOST_HOPPERS = 128;

    private final ServerLevel level;
    private final Set<BlockPos> seen = new HashSet<>();
    private final Deque<BlockPos> hoppers = new ArrayDeque<>();
    private final List<Store> found = new ArrayList<>();

    private Chests(ServerLevel level) {
        this.level = level;
    }

    static List<Store> around(ServerLevel level, BlockPos workbench) {
        Chests chests = new Chests(level);
        for (Direction side : Direction.values()) {
            chests.visit(workbench.relative(side), false);
        }
        for (int i = 0; i < MOST_HOPPERS && !chests.hoppers.isEmpty(); i++) {
            BlockPos hopper = chests.hoppers.remove();
            for (Direction side : Direction.values()) {
                chests.visit(hopper.relative(side), true);
            }
        }
        return chests.found;
    }

    /** Hoppers only count once a chest or another hopper leads to them. */
    private void visit(BlockPos pos, boolean fromHopper) {
        if (found.size() >= MOST || !level.isLoaded(pos) || seen.contains(pos)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof HopperBlock) {
            if (fromHopper) {
                seen.add(pos);
                hoppers.add(pos);
            }
            return;
        }
        if (!isStorage(state)) {
            return;
        }
        List<BlockPos> parts = new ArrayList<>(List.of(pos));
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos other = ChestBlock.getConnectedBlockPos(pos, state);
            if (level.isLoaded(other) && level.getBlockState(other).is(state.getBlock())) {
                parts.add(other);
            }
        }
        seen.addAll(parts);
        Store store = parts.stream().anyMatch(this::isClosed) ? null : store(pos, state);
        if (store == null) {
            return;
        }
        found.add(store);
        for (BlockPos part : parts) {
            for (Direction side : Direction.values()) {
                BlockPos next = part.relative(side);
                if (level.isLoaded(next) && level.getBlockState(next).getBlock() instanceof HopperBlock) {
                    visit(next, true);
                }
            }
        }
    }

    private static boolean isStorage(BlockState state) {
        Block block = state.getBlock();
        return block instanceof ChestBlock || block instanceof BarrelBlock || block instanceof ShulkerBoxBlock
                || state.is(SUPPLIES) || state.is(ConventionalBlockTags.BARRELS)
                || state.is(ConventionalBlockTags.CHESTS) && !state.is(ConventionalBlockTags.ENDER_CHESTS)
                || BuiltInRegistries.BLOCK.getKey(block).toString().contains("backpack");
    }

    /** Looking into a chest with loot would roll the loot, and a locked one is nobody else's business. */
    private boolean isClosed(BlockPos pos) {
        BlockEntity entity = level.getBlockEntity(pos);
        return entity instanceof RandomizableContainer loot && loot.getLootTable() != null
                || entity instanceof BaseContainerBlockEntity container && container.isLocked();
    }

    private @Nullable Store store(BlockPos pos, BlockState state) {
        Container container = state.getBlock() instanceof ChestBlock chest ? ChestBlock.getContainer(chest, state, level, pos, true)
                : level.getBlockEntity(pos) instanceof Container inside ? inside : null;
        if (container != null) {
            return Store.of(container, 0, container.getContainerSize());
        }
        Storage<ItemVariant> storage = ItemStorage.SIDED.find(level, pos, state, level.getBlockEntity(pos), Direction.UP);
        return storage == null ? null : Store.of(storage);
    }
}
