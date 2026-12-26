package de.rehleiin.furniture.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import de.rehleiin.furniture.CozyFurniture;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * A texture for furniture.
 *
 * @param frames     how many pictures a moving texture has, or 1
 * @param columns    in how many columns they are, from top to bottom and then from left to right
 * @param frameTime  how long each is shown, in ticks
 * @param emissive   the parts that shine in the dark
 */
record PackTexture(Identifier id, int frames, int columns, int frameTime, boolean translucent, @Nullable PackTexture emissive) {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String ENDING = ".png";
    private static final String EMISSIVE = "_e.png";
    /** Some packs have animations that are higher than graphics cards allow, which would be black. All of them can show this. */
    private static final int MAX_HEIGHT = 8192;
    private static int count;

    static @Nullable PackTexture load(PackFiles files, String file) {
        NativeImage image;
        try (InputStream in = files.open(file)) {
            image = NativeImage.read(in);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read the texture {}", file, e);
            return null;
        }
        int frames = 1;
        int frameTime = 1;
        if (files.has(file + ".mcmeta") && image.getHeight() > image.getWidth()) {
            try (Reader reader = new InputStreamReader(files.open(file + ".mcmeta"), StandardCharsets.UTF_8)) {
                JsonObject animation = GsonHelper.getAsJsonObject(JsonParser.parseReader(reader).getAsJsonObject(), "animation", null);
                if (animation != null) {
                    int height = GsonHelper.getAsInt(animation, "height", image.getWidth());
                    frames = Math.max(1, image.getHeight() / Math.max(1, height));
                    frameTime = Math.max(1, GsonHelper.getAsInt(animation, "frametime", 1));
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Could not read the animation of {}", file, e);
            }
        }
        boolean translucent = isTranslucent(image);
        int columns = 1;
        if (frames > 1 && image.getHeight() > MAX_HEIGHT) {
            int height = image.getHeight() / frames;
            int rows = Math.max(1, MAX_HEIGHT / height);
            columns = Mth.positiveCeilDiv(frames, rows);
            image = inColumns(image, frames, columns);
        }
        NativeImage pixels = image;
        Identifier id = CozyFurniture.id("piece/" + count++);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> file, pixels));
        String shining = file.substring(0, file.length() - ENDING.length()) + EMISSIVE;
        return new PackTexture(id, frames, columns, frameTime, translucent,
                file.endsWith(EMISSIVE) || !files.has(shining) ? null : load(files, shining));
    }

    /** Closes the given picture. */
    private static NativeImage inColumns(NativeImage image, int frames, int columns) {
        int width = image.getWidth();
        int height = image.getHeight() / frames;
        int rows = Mth.positiveCeilDiv(frames, columns);
        NativeImage result = new NativeImage(width * columns, height * rows, true);
        try (image) {
            for (int frame = 0; frame < frames; frame++) {
                image.copyRect(result, 0, frame * height, frame / rows * width, frame % rows * height, width, height, false, false);
            }
        }
        return result;
    }

    private static boolean isTranslucent(NativeImage image) {
        for (int pixel : image.getPixels()) {
            int alpha = pixel >>> 24;
            if (alpha > 25 && alpha < 230) {
                return true;
            }
        }
        return false;
    }

    /** The picture to show now, from 0. */
    int frame() {
        return frames == 1 ? 0 : (int) (Util.getMillis() / (50L * frameTime) % frames);
    }

    /** Where a place in that picture is in the whole texture. */
    float u(float u, int frame) {
        return columns == 1 ? u : (u + frame / rows()) / columns;
    }

    float v(float v, int frame) {
        return frames == 1 ? v : (v + frame % rows()) / rows();
    }

    private int rows() {
        return Mth.positiveCeilDiv(frames, columns);
    }

    RenderType renderType(boolean ghost) {
        return translucent || ghost ? RenderTypes.entityTranslucentCull(id) : RenderTypes.entityCutoutCull(id);
    }

    void release() {
        Minecraft.getInstance().getTextureManager().release(id);
        if (emissive != null) {
            emissive.release();
        }
    }
}
