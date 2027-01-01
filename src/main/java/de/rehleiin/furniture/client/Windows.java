package de.rehleiin.furniture.client;

import de.rehleiin.furniture.Piece;
import de.rehleiin.furniture.Spot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Window frames, sills and the like. Glass panes are in the middle of a wall, so there is a gap in front of them that is too narrow for
 * these pieces. Their authors made them for an item frame on the pane, which is flush with the wall. They go to the same place here.
 */
final class Windows {
    /** What goes further into the wall than this was made to fill the gap. */
    private static final double MIN_INSIDE = 2.0 / 16.0;
    /** Large frames cover several panes, and the player may point at any of them. */
    private static final int MAX_PANES = 4;
    /** So close to the glass a frame or sill means that window, in blocks. */
    private static final double NEAR = 0.5;
    private static final double TOLERANCE = 0.13;

    private Windows() {
    }

    private static boolean isWindow(BlockState state) {
        return state.getBlock() instanceof IronBarsBlock || state.is(BlockTags.IMPERMEABLE);
    }

    private static double inside(Piece piece, Shape shape) {
        return piece.depth() / 32.0 - shape.frame().z;
    }

    static boolean reachesIn(Piece piece) {
        FurnitureModel model = Catalog.model(piece);
        return model != null && inside(piece, model.shape()) > MIN_INSIDE;
    }

    /** Where the piece belongs on the window that the player points at, or null. */
    static @Nullable Spot find(LocalPlayer player, Piece piece, Placer.Surface surface) {
        FurnitureModel model = Catalog.model(piece);
        if (model == null || surface.block() == null || piece.mount() != Piece.Mount.WALL) {
            return null;
        }
        Level level = player.level();
        BlockPos pos = pane(level, surface, inside(piece, model.shape()) > MIN_INSIDE && !player.isSecondaryUseActive());
        if (pos == null) {
            return null;
        }
        Direction out = out(player, level.getBlockState(pos), pos, surface);
        Direction right = out.getCounterClockWise();
        Shape shape = model.shape();
        Spot best = null;
        int most = -1;
        double closest = Double.POSITIVE_INFINITY;
        for (int x = -MAX_PANES; x <= MAX_PANES; x++) {
            for (int y = -MAX_PANES; y <= MAX_PANES; y++) {
                Spot spot = on(piece, shape, pos.relative(right, x).above(y), out);
                AABB box = spot.box(piece).inflate(out.getStepX() == 0 ? 0.0 : 1.0, 0.0, out.getStepZ() == 0 ? 0.0 : 1.0);
                if (x == 0 && y == 0 || box.contains(Vec3.atCenterOf(pos))) {
                    int panes = panes(level, box, pos, right);
                    double distance = box.getCenter().subtract(surface.at()).multiply(1 - Math.abs(out.getStepX()), 1.0,
                            1 - Math.abs(out.getStepZ())).length();
                    if (panes > most || panes == most && distance < closest) {
                        most = panes;
                        closest = distance;
                        best = spot;
                    }
                }
            }
        }
        return best;
    }

    /** @param near whether the wall right beside the glass counts, too */
    private static @Nullable BlockPos pane(Level level, Placer.Surface surface, boolean near) {
        BlockPos pos = surface.block();
        // Or the edge of the gap in front of the glass.
        for (BlockPos at : new BlockPos[] {pos, pos.relative(Direction.getApproximateNearest(surface.normal()))}) {
            if (isWindow(level.getBlockState(at))) {
                return at;
            }
        }
        if (!near || Math.abs(surface.normal().y) > 0.6) {
            return null;
        }
        Direction right = Direction.getApproximateNearest(surface.normal()).getCounterClockWise();
        BlockPos best = null;
        double closest = NEAR;
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                BlockPos at = pos.relative(right, x).above(y);
                double distance = Math.sqrt(new AABB(at).distanceToSqr(surface.at()));
                if (distance < closest && isWindow(level.getBlockState(at))) {
                    closest = distance;
                    best = at;
                }
            }
        }
        return best;
    }

    /** The side of the window that the player is on. */
    private static Direction out(LocalPlayer player, BlockState state, BlockPos pos, Placer.Surface surface) {
        boolean alongX = connects(state, Direction.EAST) || connects(state, Direction.WEST);
        boolean alongZ = connects(state, Direction.NORTH) || connects(state, Direction.SOUTH);
        Direction.Axis axis = alongX != alongZ ? alongX ? Direction.Axis.Z : Direction.Axis.X
                : pos.equals(surface.block()) && Math.abs(surface.normal().y) < 0.6
                        ? Direction.getApproximateNearest(surface.normal()).getAxis() : player.getDirection().getAxis();
        boolean positive = player.getEyePosition().subtract(Vec3.atCenterOf(pos)).get(axis) > 0.0;
        return Direction.get(positive ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE, axis);
    }

    private static boolean connects(BlockState state, Direction side) {
        return state.getBlock() instanceof IronBarsBlock && state.getValue(switch (side) {
            case EAST -> IronBarsBlock.EAST;
            case WEST -> IronBarsBlock.WEST;
            case NORTH -> IronBarsBlock.NORTH;
            default -> IronBarsBlock.SOUTH;
        });
    }

    /** As if it was in an item frame on that block. */
    private static Spot on(Piece piece, Shape shape, BlockPos pos, Direction out) {
        Vector3f frame = shape.frame();
        double z = inside(piece, shape) > MIN_INSIDE ? frame.z : piece.depth() / 32.0;
        Vec3 wall = Vec3.atCenterOf(pos).relative(out, 0.5);
        Spot spot = new Spot(wall, out.get2DDataValue() * Spot.TURNS / 4, Spot.Pose.HUNG);
        return new Spot(wall.scale(2.0).subtract(spot.toWorld(frame.x, frame.y, z)), spot.turn(), spot.pose());
    }

    /** How many panes the piece goes around. */
    private static int panes(Level level, AABB box, BlockPos pos, Direction right) {
        int panes = 0;
        for (int x = -MAX_PANES; x <= MAX_PANES; x++) {
            for (int y = -MAX_PANES; y <= MAX_PANES; y++) {
                BlockPos other = pos.relative(right, x).above(y);
                panes += box.contains(Vec3.atCenterOf(other)) && isWindow(level.getBlockState(other)) ? 1 : 0;
            }
        }
        return panes;
    }

    /** What is inside of the wall does not matter. */
    static boolean isFree(Level level, Piece piece, Spot spot) {
        FurnitureModel model = Catalog.model(piece);
        double inside = model == null ? 0.0 : Math.max(0.0, inside(piece, model.shape()));
        AABB box = spot.box(piece);
        Direction out = spot.front();
        box = box.contract(-out.getStepX() * inside, 0.0, -out.getStepZ() * inside);
        box = box.deflate(Math.min(TOLERANCE, Math.min(box.getXsize(), box.getZsize()) / 3.0));
        for (VoxelShape shape : level.getBlockCollisions(null, box)) {
            if (shape.toAabbs().stream().anyMatch(box::intersects)) {
                return false;
            }
        }
        return true;
    }
}
