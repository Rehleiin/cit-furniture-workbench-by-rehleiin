package de.rehleiin.furniture;

import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * How a piece is put somewhere.
 *
 * @param at   the middle of its underside
 * @param turn where the front looks, in {@link #TURNS} steps
 */
public record Spot(Vec3 at, int turn, Pose pose) {
    public enum Pose {
        STANDING,
        /** The back is against a wall. */
        HUNG,
        /** Something flat that would lie on the floor, with its underside against a wall. */
        TILTED;

        static final StreamCodec<io.netty.buffer.ByteBuf, Pose> STREAM_CODEC = ByteBufCodecs.idMapper(
                ByIdMap.continuous(Pose::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), Pose::ordinal);
    }

    /** A full circle has this many steps. */
    public static final int TURNS = 16;
    public static final StreamCodec<io.netty.buffer.ByteBuf, Spot> STREAM_CODEC = StreamCodec.composite(
            Vec3.STREAM_CODEC, Spot::at,
            ByteBufCodecs.VAR_INT, Spot::turn,
            Pose.STREAM_CODEC, Spot::pose,
            Spot::new);

    public Spot {
        turn = Math.floorMod(turn, TURNS);
    }

    public Spot moved(double x, double y, double z) {
        return new Spot(at.add(x, y, z), turn, pose);
    }

    public Spot turned(int steps) {
        return new Spot(at, turn + steps, pose);
    }

    /** The closest quarter turn, from 0 to 3. */
    private int quarters() {
        return Math.floorMod(Math.round(turn * 4.0F / TURNS), 4);
    }

    /** The side the front looks to, or the closest one. */
    public Direction front() {
        return Direction.from2DDataValue(quarters());
    }

    /** From the place in the piece to the world. The front is at negative z, and x is to the right of someone who looks at the front. */
    public Vec3 toWorld(double x, double y, double z) {
        double angle = turn * Mth.TWO_PI / TURNS;
        return at.add(-x * Math.cos(angle) + z * Math.sin(angle), y, -x * Math.sin(angle) - z * Math.cos(angle));
    }

    /** The space the piece takes. Boxes cannot be turned freely, so it is the closest quarter turn. */
    public AABB box(Piece piece) {
        double height = pose == Pose.TILTED ? piece.depth() : piece.height();
        double depth = pose == Pose.TILTED ? piece.height() : piece.depth();
        boolean sideways = quarters() % 2 == 1;
        double x = (sideways ? depth : piece.width()) / 32.0;
        double z = (sideways ? piece.width() : depth) / 32.0;
        return new AABB(at.x - x, at.y, at.z - z, at.x + x, at.y + height / 16.0, at.z + z);
    }

    public float degrees() {
        return turn * 360.0F / TURNS;
    }
}
