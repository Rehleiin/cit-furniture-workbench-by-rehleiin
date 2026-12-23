package de.rehleiin.furniture.client;

import com.mojang.logging.LogUtils;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;

/**
 * The files of all active resource packs. Many CIT packs have spaces and capital letters in their file names.
 * The game leaves such files out, so the packs are read a second time here.
 */
final class PackFiles implements AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String ROOT = "assets/minecraft/";
    private static final String USER_PACK = "file/";

    /** @param path below assets/minecraft/ */
    record CitFile(String pack, String path, IoSupplier<InputStream> content) {
    }

    private final ResourceManager resources;
    private final Map<String, IoSupplier<InputStream>> files = new HashMap<>();
    private final List<CitFile> citProperties = new ArrayList<>();
    private final List<ZipFile> zips = new ArrayList<>();

    PackFiles(ResourceManager resources, Path packFolder) {
        this.resources = resources;
        resources.listPacks().map(pack -> pack.packId()).filter(id -> id.startsWith(USER_PACK)).distinct().forEach(id -> {
            String name = id.substring(USER_PACK.length());
            Path pack = packFolder.resolve(name);
            try {
                if (Files.isDirectory(pack)) {
                    addFolder(name, pack);
                } else {
                    addZip(name, pack);
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Could not look for furniture in {}", name, e);
            }
        });
    }

    private void addFolder(String name, Path pack) throws IOException {
        Path root = pack.resolve(ROOT);
        if (!Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(Files::isRegularFile).forEach(path ->
                    add(name, root.relativize(path).toString().replace('\\', '/'), IoSupplier.create(path)));
        }
    }

    private void addZip(String name, Path pack) throws IOException {
        ZipFile zip = new ZipFile(pack.toFile());
        zips.add(zip);
        for (ZipEntry entry : Collections.list(zip.entries())) {
            if (!entry.isDirectory() && entry.getName().startsWith(ROOT)) {
                add(name, entry.getName().substring(ROOT.length()), IoSupplier.create(zip, entry));
            }
        }
    }

    /** Later packs are further up in the list and win. */
    private void add(String pack, String path, IoSupplier<InputStream> content) {
        files.put(path, content);
        if (path.endsWith(".properties") && path.contains("/cit/")) {
            citProperties.add(new CitFile(pack, path, content));
        }
    }

    List<CitFile> citProperties() {
        return citProperties;
    }

    private Resource resource(String path) {
        Identifier id = Identifier.tryParse(path);
        return id == null ? null : resources.getResource(id).orElse(null);
    }

    /** @param path below assets/minecraft/, or with another namespace in front */
    boolean has(String path) {
        return files.containsKey(path) || resource(path) != null;
    }

    InputStream open(String path) throws IOException {
        Resource resource = resource(path);
        if (resource != null) {
            return resource.open();
        }
        IoSupplier<InputStream> file = files.get(path);
        if (file == null) {
            throw new FileNotFoundException(path);
        }
        return file.get();
    }

    @Override
    public void close() {
        for (ZipFile zip : zips) {
            try {
                zip.close();
            } catch (IOException e) {
                LOGGER.warn("Could not close {}", zip.getName(), e);
            }
        }
    }
}
