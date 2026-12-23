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
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * A texture for furniture.
 *
 * @param frames     pictures below each other for a moving texture, or 1
 * @param frameTime  how long each is shown, in ticks
 * @param emissive   the parts that shine in the dark
 */
record PackTexture(Identifier id, int frames, int frameTime, boolean translucent, @Nullable PackTexture emissive) {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String ENDING = ".png";
    private static final String EMISSIVE = "_e.png";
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
        Identifier id = CozyFurniture.id("piece/" + count++);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> file, image));
        String shining = file.substring(0, file.length() - ENDING.length()) + EMISSIVE;
        return new PackTexture(id, frames, frameTime, translucent,
                file.endsWith(EMISSIVE) || !files.has(shining) ? null : load(files, shining));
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

    /** Where a height in the shown picture is in the whole texture. */
    float v(float v) {
        if (frames == 1) {
            return v;
        }
        long frame = Util.getMillis() / (50L * frameTime) % frames;
        return (v + frame) / frames;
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
