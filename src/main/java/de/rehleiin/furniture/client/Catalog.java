package de.rehleiin.furniture.client;

import com.mojang.logging.LogUtils;
import de.rehleiin.furniture.CozyFurniture;
import de.rehleiin.furniture.Piece;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Every piece of furniture in the player's own CIT packs. Nothing of them is part of this mod,
 * the files are read whenever the resource packs change.
 */
public final class Catalog extends SimplePreparableReloadListener<Catalog.Contents> {
    static final Identifier ID = CozyFurniture.id("catalog");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_LOADED = 1500;

    /**
     * @param material what the pack's author renames for this piece
     * @param search   all its names in lower case
     */
    public record Entry(Piece piece, Identifier material, String pack, String search) {
    }

    record Contents(PackFiles files, List<Entry> entries, Map<String, Entry> byModel, Map<Entry, Category> categories) {
    }

    private static @Nullable Contents contents;
    private static final Map<String, @Nullable PackTexture> TEXTURES = new HashMap<>();
    /** The least recently used first. A null stands for a model that cannot be shown. */
    private static final Map<String, @Nullable FurnitureModel> MODELS = new LinkedHashMap<>(64, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, FurnitureModel> eldest) {
            return size() > MAX_LOADED;
        }
    };

    public static List<Entry> entries() {
        return contents == null ? List.of() : contents.entries;
    }

    /** Only works in a world: before that the game does not know yet what its items are like. */
    static Category category(Entry entry) {
        return Objects.requireNonNull(contents).categories.computeIfAbsent(entry, key -> Category.of(key.piece, key.material));
    }

    /** What a placed or held piece is. Anything whose pack is off is decoration. */
    static Category category(Piece piece) {
        Entry entry = contents == null ? null : contents.byModel.get(piece.model());
        return entry == null ? Category.DECORATION : category(entry);
    }

    static boolean isSamePack(Piece one, Piece other) {
        Entry a = contents == null ? null : contents.byModel.get(one.model());
        Entry b = contents == null ? null : contents.byModel.get(other.model());
        return a != null && b != null && a.pack.equals(b.pack);
    }

    static boolean isLoaded(Piece piece) {
        return MODELS.containsKey(piece.model());
    }

    /** null if the pack is not active. */
    static @Nullable FurnitureModel model(@Nullable Piece piece) {
        if (piece == null || contents == null) {
            return null;
        }
        if (!MODELS.containsKey(piece.model())) {
            MODELS.put(piece.model(), load(piece.model()));
        }
        return MODELS.get(piece.model());
    }

    private static @Nullable FurnitureModel load(String file) {
        PackFiles files = Objects.requireNonNull(contents).files;
        if (!files.has(file)) {
            return null;
        }
        try {
            Shape shape = Shape.load(files, file);
            return shape == null ? null : new FurnitureModel(shape, texture ->
                    TEXTURES.computeIfAbsent(texture, key -> PackTexture.load(files, key)));
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read {}", file, e);
            return null;
        }
    }

    @Override
    protected Contents prepare(ResourceManager resources, ProfilerFiller profiler) {
        long start = System.nanoTime();
        PackFiles files = new PackFiles(resources, Minecraft.getInstance().getResourcePackDirectory());
        Map<String, Entry> byModel = new LinkedHashMap<>();
        files.citProperties().parallelStream().map(file -> read(files, file)).filter(Objects::nonNull).toList()
                .forEach(entry -> byModel.merge(entry.piece.model(), entry, Catalog::join));
        List<Entry> entries = new ArrayList<>(byModel.values());
        entries.sort(Comparator.comparing((Entry entry) -> entry.piece().name(), Names.ORDER));
        LOGGER.info("Found {} pieces of furniture in {} files in {} ms", entries.size(), files.citProperties().size(),
                (System.nanoTime() - start) / 1_000_000L);
        return new Contents(files, List.copyOf(entries), byModel, new IdentityHashMap<>());
    }

    /** The same model under another name. The pack further up wins, but it can be found by both names. */
    private static Entry join(Entry lower, Entry upper) {
        return new Entry(upper.piece, upper.material, upper.pack, lower.search + " " + upper.search);
    }

    private static @Nullable Entry read(PackFiles files, PackFiles.CitFile file) {
        Properties properties = new Properties();
        try (Reader reader = new InputStreamReader(file.content().get(), StandardCharsets.UTF_8)) {
            properties.load(reader);
            String pattern = properties.getProperty("nbt.display.Name", properties.getProperty("components.custom_name"));
            String items = properties.getProperty("matchItems", properties.getProperty("items"));
            String model = properties.getProperty("model");
            if (pattern == null || items == null || model == null) {
                return null;
            }
            String path = Shape.find(files, file.path(), model.contains("/") ? model : "./" + model, "models/", ".json");
            Shape shape = path == null ? null : Shape.load(files, path);
            if (shape == null) {
                return null;
            }
            Identifier material = Names.material(items);
            String name = Names.of(pattern, material);
            int light = Category.lightOf(name, material);
            // Cups and pictures are nothing to bump into.
            boolean large = shape.height() > 0.15F && Math.min(shape.width(), shape.depth()) > 0.3F
                    && Math.max(shape.width(), shape.depth()) > 0.45F;
            Piece piece = new Piece(path, name, shape.mount(), pixels(shape.width()), pixels(shape.height()), pixels(shape.depth()),
                    light, large && shape.mount() != Piece.Mount.CEILING && shape.isSolid());
            return new Entry(piece, material, Names.pack(file.pack()),
                    Names.search(name + " " + pattern + " " + material.getPath()));
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("Left out {} from {}", file.path(), file.pack(), e);
            return null;
        }
    }

    private static int pixels(float blocks) {
        return Mth.clamp(Mth.ceil(blocks * 16.0F - 0.05F), 1, Piece.MAX_SIZE);
    }

    @Override
    protected void apply(Contents prepared, ResourceManager resources, ProfilerFiller profiler) {
        TEXTURES.values().stream().filter(Objects::nonNull).forEach(PackTexture::release);
        TEXTURES.clear();
        MODELS.clear();
        if (contents != null) {
            contents.files.close();
        }
        contents = prepared;
    }
}
