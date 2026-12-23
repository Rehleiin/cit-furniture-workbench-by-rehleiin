package de.rehleiin.furniture;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.Nullable;

/**
 * What the game has to know about a piece of furniture without its files: the server never sees the resource packs.
 *
 * @param model  the file in the CIT pack that gives the look
 * @param name   shown to the player
 * @param width  in pixels, like height and depth, when the piece stands upright and its front is towards the player
 * @param light  the light level it gives off
 * @param solid  whether it can be walked into and stood on
 */
public record Piece(String model, String name, Mount mount, int width, int height, int depth, int light, boolean solid) {
    public static final int MAX_SIZE = 80;

    /** Where the pack's author wants it to be. */
    public enum Mount implements StringRepresentable {
        FLOOR, WALL, CEILING;

        static final Codec<Mount> CODEC = StringRepresentable.fromEnum(Mount::values);
        static final StreamCodec<io.netty.buffer.ByteBuf, Mount> STREAM_CODEC = ByteBufCodecs.idMapper(
                ByIdMap.continuous(Mount::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), Mount::ordinal);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private static final Codec<Integer> SIZE = Codec.intRange(1, MAX_SIZE);
    public static final Codec<Piece> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("model").forGetter(Piece::model),
            Codec.STRING.fieldOf("name").forGetter(Piece::name),
            Mount.CODEC.optionalFieldOf("mount", Mount.FLOOR).forGetter(Piece::mount),
            SIZE.fieldOf("width").forGetter(Piece::width),
            SIZE.fieldOf("height").forGetter(Piece::height),
            SIZE.fieldOf("depth").forGetter(Piece::depth),
            Codec.intRange(0, 15).optionalFieldOf("light", 0).forGetter(Piece::light),
            Codec.BOOL.optionalFieldOf("solid", false).forGetter(Piece::solid)).apply(instance, Piece::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, Piece> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(512), Piece::model,
            ByteBufCodecs.stringUtf8(256), Piece::name,
            Mount.STREAM_CODEC, Piece::mount,
            ByteBufCodecs.VAR_INT, Piece::width,
            ByteBufCodecs.VAR_INT, Piece::height,
            ByteBufCodecs.VAR_INT, Piece::depth,
            ByteBufCodecs.VAR_INT, Piece::light,
            ByteBufCodecs.BOOL, Piece::solid,
            Piece::new);

    public Piece {
        width = Mth.clamp(width, 1, MAX_SIZE);
        height = Mth.clamp(height, 1, MAX_SIZE);
        depth = Mth.clamp(depth, 1, MAX_SIZE);
        light = Mth.clamp(light, 0, 15);
    }

    public static @Nullable Piece of(net.minecraft.world.item.ItemStack stack) {
        return stack.get(CozyFurniture.PIECE);
    }
}
