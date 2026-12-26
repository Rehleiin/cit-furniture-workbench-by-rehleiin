package de.rehleiin.furniture.client;

import de.rehleiin.furniture.Piece;
import de.rehleiin.furniture.PieceEntity;
import de.rehleiin.furniture.Spot;
import de.rehleiin.furniture.Usable;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/** Pieces that belong onto something: frames around beds, cabinets around chests and cauldrons, cloths over tables and scrolls over edges. */
final class Fitting {
    /** What can hide a block, in pixels. */
    private static final int MIN_WIDTH = 13;
    private static final int MIN_HEIGHT = 12;
    private static final int MIN_DEPTH = 12;
    /** From this size on it covers two blocks. */
    private static final int WIDE = 26;
    private static final int TALL = 28;
    private static final Set<Category> NOT_AROUND = Set.of(Category.SEATS, Category.BEDS, Category.PLANTS, Category.FOOD,
            Category.TEXTILES, Category.WALL, Category.WEARABLES);
    private static final Pattern CLOTH = Pattern.compile("table ?cloth|table ?runner");
    private static final double MIN_CLOTH = 2.0 / 16.0;
    /** Just outside of an edge. */
    private static final double BESIDE = 1.0 / 16.0;

    /** What carries a piece: the middle of its top, and which way its sides look. */
    private record Support(Vec3 top, int turn, double width, double depth, @Nullable BlockPos block, @Nullable PieceEntity piece) {
        /** Without the height. In the same directions as in {@link Spot#toWorld}. */
        Vec3 at(double x, double z) {
            return new Spot(top, turn, Spot.Pose.STANDING).toWorld(x, 0.0, z);
        }

        double x(Vec3 at) {
            double angle = turn * Mth.TWO_PI / Spot.TURNS;
            return -(at.x - top.x) * Math.cos(angle) - (at.z - top.z) * Math.sin(angle);
        }

        double z(Vec3 at) {
            double angle = turn * Mth.TWO_PI / Spot.TURNS;
            return (at.x - top.x) * Math.sin(angle) - (at.z - top.z) * Math.cos(angle);
        }
    }

    private Fitting() {
    }

    static @Nullable Spot find(LocalPlayer player, Piece piece, Placer.Surface surface) {
        Level level = player.level();
        if (surface.block() != null && goesAround(piece, level, surface.block())) {
            return around(player, piece, surface.block());
        }
        FurnitureModel model = Catalog.model(piece);
        if (model == null || surface.normal().y < -0.6) {
            return null;
        }
        boolean cloth = CLOTH.matcher(piece.name().toLowerCase(java.util.Locale.ROOT)).find();
        FurnitureModel.Ledge ledge = cloth ? null : model.ledge();
        Support support = cloth || ledge != null ? support(level, surface) : null;
        if (support == null) {
            return null;
        }
        return cloth ? over(player, piece, model, support, surface.at()) : onEdge(level, piece, ledge, support, surface);
    }

    /** Whether the piece is made to hide that block. */
    static boolean goesAround(@Nullable Piece piece, Level level, BlockPos pos) {
        if (piece == null || !Usable.is(level, pos)) {
            return false;
        }
        return level.getBlockState(pos).getBlock() instanceof AbstractBedBlock ? Uses.isBed(piece)
                : piece.width() >= MIN_WIDTH && piece.height() >= MIN_HEIGHT && piece.depth() >= MIN_DEPTH
                        && piece.mount() != Piece.Mount.CEILING && !NOT_AROUND.contains(Catalog.category(piece));
    }

    private static Spot around(LocalPlayer player, Piece piece, BlockPos pos) {
        Level level = player.level();
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof AbstractBedBlock) {
            Direction head = state.getValue(AbstractBedBlock.FACING);
            Vec3 middle = Vec3.atBottomCenterOf(pos)
                    .relative(state.getValue(AbstractBedBlock.PART) == BedPart.HEAD ? head.getOpposite() : head, 0.5);
            return new Spot(beside(level, piece, pos, state, head, middle), turn(head.getOpposite()), Spot.Pose.STANDING);
        }
        Direction front = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? state.getValue(BlockStateProperties.HORIZONTAL_FACING)
                : state.hasProperty(BlockStateProperties.FACING) && state.getValue(BlockStateProperties.FACING).getAxis().isHorizontal()
                        ? state.getValue(BlockStateProperties.FACING) : player.getDirection().getOpposite();
        while (piece.height() >= TALL && level.getBlockState(pos.below()).is(state.getBlock())) {
            pos = pos.below();
        }
        return new Spot(beside(level, piece, pos, state, front, Vec3.atBottomCenterOf(pos)), turn(front), Spot.Pose.STANDING);
    }

    /** Wide pieces cover two beds, two cauldrons or both halves of a large chest. */
    private static Vec3 beside(Level level, Piece piece, BlockPos pos, BlockState state, Direction front, Vec3 middle) {
        if (piece.width() < WIDE) {
            return middle;
        }
        Direction first = front.getClockWise();
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            first = ChestBlock.getConnectedDirection(state);
        }
        for (Direction side : new Direction[] {first, first.getOpposite()}) {
            BlockState other = level.getBlockState(pos.relative(side));
            boolean same = other.is(state.getBlock()) || other.is(BlockTags.CAULDRONS) && state.is(BlockTags.CAULDRONS)
                    || other.getBlock() instanceof AbstractBedBlock && state.getBlock() instanceof AbstractBedBlock;
            if (same && (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                    || other.getValue(BlockStateProperties.HORIZONTAL_FACING) == state.getValue(BlockStateProperties.HORIZONTAL_FACING))
                    && (!state.hasProperty(BlockStateProperties.BED_PART)
                    || other.getValue(BlockStateProperties.BED_PART) == state.getValue(BlockStateProperties.BED_PART))) {
                return middle.relative(side, 0.5);
            }
        }
        return middle;
    }

    private static int turn(Direction front) {
        return front.get2DDataValue() * Spot.TURNS / 4;
    }

    private static @Nullable Support support(Level level, Placer.Surface surface) {
        PieceEntity entity = surface.piece();
        if (entity != null) {
            Piece piece = entity.piece();
            Spot spot = entity.spot();
            if (piece == null || spot.pose() != Spot.Pose.STANDING || piece.width() < 6 || piece.depth() < 6) {
                return null;
            }
            double top = surface.normal().y > 0.6 ? surface.at().y : spot.at().y + piece.height() / 16.0;
            return new Support(new Vec3(spot.at().x, top, spot.at().z), spot.turn(), piece.width() / 16.0, piece.depth() / 16.0, null, entity);
        }
        BlockPos pos = surface.block();
        VoxelShape shape = pos == null ? null : level.getBlockState(pos).getShape(level, pos);
        if (shape == null || shape.isEmpty()) {
            return null;
        }
        AABB box = shape.bounds().move(pos);
        return new Support(new Vec3(box.getCenter().x, box.maxY, box.getCenter().z), 0, box.getXsize(), box.getZsize(), pos, null);
    }

    /** Whether something can hang down there. */
    private static boolean isOpen(Level level, Support support, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        if (!pos.equals(support.block) && !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
            return false;
        }
        return level.getEntitiesOfClass(PieceEntity.class, new AABB(at, at).inflate(0.01),
                other -> other != support.piece && other.canBeCollidedWith(null)).isEmpty();
    }

    private static @Nullable Spot over(LocalPlayer player, Piece piece, FurnitureModel model, Support support, Vec3 at) {
        Double hangs = model.underside(0.0, 0.0);
        if (hangs == null || hangs < MIN_CLOTH) {
            return null;
        }
        boolean open = false;
        for (Vec3 side : new Vec3[] {support.at(support.width / 2.0 + BESIDE, 0.0), support.at(-support.width / 2.0 - BESIDE, 0.0),
                support.at(0.0, support.depth / 2.0 + BESIDE), support.at(0.0, -support.depth / 2.0 - BESIDE)}) {
            open |= isOpen(player.level(), support, side.subtract(0.0, 0.1, 0.0));
        }
        if (!open) {
            return null;
        }
        // Long ones lie along the longer side, all others with their front towards the player.
        int quarter = Spot.TURNS / 4;
        int turn = support.turn + Math.round(((player.getYRot() + 180.0F) * Spot.TURNS / 360.0F - support.turn) / quarter) * quarter;
        boolean across = Math.floorMod(turn - support.turn, Spot.TURNS / 2) == quarter;
        if (Math.abs(support.width - support.depth) > 0.4 && Math.abs(piece.width() - piece.depth()) > 6
                && across != (support.width > support.depth) != (piece.width() > piece.depth())) {
            turn += quarter;
            across = !across;
        }
        double x = cell(support.x(at), support.width, (across ? piece.depth() : piece.width()) / 16.0);
        double z = cell(support.z(at), support.depth, (across ? piece.width() : piece.depth()) / 16.0);
        return new Spot(support.at(x, z).subtract(0.0, hangs, 0.0), turn, Spot.Pose.STANDING);
    }

    /** The middle, or on a large table the part the player points at. */
    private static double cell(double at, double size, double part) {
        int parts = Math.max(1, (int) Math.round(size / part));
        int index = Mth.clamp((int) Math.floor((at / size + 0.5) * parts), 0, parts - 1);
        return ((index + 0.5) / parts - 0.5) * size;
    }

    private static @Nullable Spot onEdge(Level level, Piece piece, FurnitureModel.Ledge ledge, Support support, Placer.Surface surface) {
        double x = support.x(surface.at());
        double z = support.z(surface.at());
        boolean onTop = surface.normal().y > 0.6;
        double best = Double.POSITIVE_INFINITY;
        Spot found = null;
        // For each edge the way it looks: to the front, to the left, to the back and to the right.
        int[][] edges = {{0, -1, 0}, {-1, 0, 1}, {0, 1, 2}, {1, 0, 3}};
        for (int[] edge : edges) {
            double half = (edge[0] == 0 ? support.depth : support.width) / 2.0;
            double along = edge[0] == 0 ? x : z;
            Vec3 out = support.at(edge[0], edge[1]).subtract(support.top);
            double distance = onTop ? half - (x * edge[0] + z * edge[1]) : -surface.normal().dot(out);
            double length = (edge[0] == 0 ? support.width : support.depth) / 2.0 - piece.width() / 32.0;
            along = Mth.clamp(Math.round(along * 16.0) / 16.0, Math.min(-length, 0.0), Math.max(length, 0.0));
            double middle = half + ledge.thickness() - piece.depth() / 32.0;
            Vec3 edgeAt = support.at(edge[0] == 0 ? along : edge[0] * (half + BESIDE), edge[0] == 0 ? edge[1] * (half + BESIDE) : along);
            if (distance < best && isOpen(level, support, edgeAt.subtract(0.0, 0.1, 0.0))
                    && isOpen(level, support, edgeAt.subtract(0.0, ledge.height() - 0.03, 0.0))) {
                best = distance;
                Vec3 at = support.at(edge[0] == 0 ? along : edge[0] * middle, edge[0] == 0 ? edge[1] * middle : along);
                int turn = Math.round((float) (Mth.atan2(-out.x, out.z) * Mth.RAD_TO_DEG) * Spot.TURNS / 360.0F);
                found = new Spot(at.subtract(0.0, ledge.height(), 0.0), turn, Spot.Pose.STANDING);
            }
        }
        return found;
    }
}
