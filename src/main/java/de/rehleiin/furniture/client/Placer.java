package de.rehleiin.furniture.client;

import com.mojang.blaze3d.vertex.PoseStack;
import de.rehleiin.furniture.CozyFurniture;
import de.rehleiin.furniture.Piece;
import de.rehleiin.furniture.PieceEntity;
import de.rehleiin.furniture.PlacePayload;
import de.rehleiin.furniture.Spot;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** Works out where a held piece goes, shows it there and puts it there. */
public final class Placer {
    /** Things up to this height in pixels hang on a wall like a picture. */
    private static final int FLAT = 4;
    private static final int SLIDE = 16;
    /** Pieces of one row may stick a little into each other when they are put on the grid. */
    private static final double GRID_TOLERANCE = 0.13;
    private static final double TOLERANCE = 0.002;
    /** How far a part of a set may be away from where it would be if it was only put beside the other one. */
    private static final double SET_TOLERANCE = 5.0 / 16.0;
    private static final double MAX_RAISED = 3.0 / 16.0;
    private static final Set<Category> ROWS = Set.of(Category.SEATS, Category.KITCHEN, Category.STORAGE, Category.TABLES);
    /** Flatter pieces may hang on the side of others. */
    private static final int ROW_DEPTH = 12;
    /** So close to a row a piece joins it. */
    private static final double CATCH = 6.0 / 16.0;
    private static final int MAX_CATCH_TURN = 2;
    private static final double MAX_SQUEEZED = 2.0 / 16.0;
    private static final int GHOST = 0xB0FFFFFF;
    /** More than any placed piece has, so that the preview shows up on a rug. */
    private static final float GHOST_GAP = 0.02F;
    private static final int BLOCKED = 0x90FF7070;
    /** Every way to slide, the shortest first. */
    private static final List<int[]> SLIDES = slides();

    /** @param free whether it fits there */
    private record Aim(Spot spot, boolean free) {
    }

    /** Where the player looks: at a piece or at a block. */
    record Surface(Vec3 at, Vec3 normal, @Nullable PieceEntity piece, @Nullable BlockPos block) {
    }

    private static boolean stillClicking;

    private Placer() {
    }

    private static List<int[]> slides() {
        List<int[]> slides = new ArrayList<>();
        for (int a = -SLIDE; a <= SLIDE; a++) {
            for (int b = -SLIDE; b <= SLIDE; b++) {
                if (a * a + b * b <= SLIDE * SLIDE) {
                    slides.add(new int[] {a, b});
                }
            }
        }
        slides.sort(Comparator.comparingInt(slide -> slide[0] * slide[0] + slide[1] * slide[1]));
        return slides;
    }

    /** The hand that holds a piece, or null. */
    static @Nullable InteractionHand hand(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (Piece.of(player.getItemInHand(hand)) != null) {
                return hand;
            }
            if (!player.getItemInHand(hand).isEmpty()) {
                return null;
            }
        }
        return null;
    }

    static InteractionResult onBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        BlockState state = level.getBlockState(hit.getBlockPos());
        boolean opens = state.getMenuProvider(level, hit.getBlockPos()) != null || state.is(CozyFurniture.WORKBENCH)
                || state.getBlock() instanceof DoorBlock || state.getBlock() instanceof FenceGateBlock
                || state.getBlock() instanceof TrapDoorBlock;
        if (!level.isClientSide() || hand != hand(player)
                || opens && !player.isSecondaryUseActive() && !Fitting.goesAround(Piece.of(player.getItemInHand(hand)), level, hit.getBlockPos())) {
            return InteractionResult.PASS;
        }
        place((LocalPlayer) player, hand);
        // The server learns of it from our own message, it must not use the item a second time.
        return InteractionResult.FAIL;
    }

    static InteractionResult onEntity(Player player, Level level, InteractionHand hand, net.minecraft.world.entity.Entity entity,
            @Nullable EntityHitResult hit) {
        if (!level.isClientSide() || hand != hand(player) || !(entity instanceof PieceEntity)) {
            return InteractionResult.PASS;
        }
        place((LocalPlayer) player, hand);
        return InteractionResult.SUCCESS;
    }

    /** As long as the button of the last placement is still down, nothing else happens to the furniture. */
    static boolean isStillClicking() {
        return stillClicking;
    }

    static void tick(Minecraft minecraft) {
        stillClicking &= minecraft.options.keyUse.isDown();
    }

    private static void place(LocalPlayer player, InteractionHand hand) {
        if (stillClicking) {
            return;
        }
        Piece piece = Piece.of(player.getItemInHand(hand));
        Aim aim = piece == null ? null : aim(player, piece, 1.0F);
        if (aim == null) {
            return;
        }
        if (!aim.free) {
            player.sendOverlayMessage(Component.translatable("item.rehleiin_furniture.piece.no_room"));
            return;
        }
        ClientPlayNetworking.send(new PlacePayload(hand == InteractionHand.OFF_HAND, aim.spot));
        stillClicking = true;
        player.swing(hand, SwingAnimation.DEFAULT, true);
    }

    /** Shows the held piece where it would go. */
    static void preview(LevelRenderContext context) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        InteractionHand hand = player == null || player.isSpectator() ? null : hand(player);
        if (hand == null) {
            return;
        }
        Piece piece = Piece.of(player.getItemInHand(hand));
        Aim aim = piece == null || Catalog.model(piece) == null ? null
                : aim(player, piece, minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
        if (aim == null) {
            return;
        }
        Vec3 at = aim.spot.at().subtract(context.levelState().cameraRenderState.pos);
        PoseStack pose = context.poseStack();
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        PieceRenderer.draw(piece, aim.spot, GHOST_GAP, pose, context.submitNodeCollector(), LightCoordsUtil.FULL_BRIGHT,
                aim.free ? GHOST : BLOCKED, true);
        pose.popPose();
    }

    private static @Nullable Aim aim(LocalPlayer player, Piece piece, float partialTicks) {
        Surface surface = surface(player, partialTicks);
        if (surface == null) {
            return null;
        }
        boolean grid = player.isSecondaryUseActive();
        Spot fitting = grid ? null : Fitting.find(player, piece, surface);
        if (fitting != null) {
            return new Aim(fitting, true);
        }
        Spot beside = beside(piece, surface);
        if (beside != null) {
            return fit(player.level(), piece, beside, new int[] {1, 0, 0}, new int[] {0, 0, 1}, true, true);
        }
        Spot window = Windows.find(player, piece, surface);
        if (window != null && Windows.reachesIn(piece)) {
            return new Aim(window, Windows.isFree(player.level(), piece, window));
        }
        Vec3 normal = surface.normal;
        Spot spot;
        int[] a;
        int[] b;
        if (Math.abs(normal.y) > 0.6) {
            int turn = Math.round((player.getYRot(partialTicks) + 180.0F) * Spot.TURNS / 360.0F);
            spot = new Spot(surface.at, grid || Uses.isBed(piece) ? Math.round(turn / 4.0F) * 4 : turn, Spot.Pose.STANDING);
            double y = normal.y > 0.0 ? surface.at.y : surface.at.y - piece.height() / 16.0;
            AABB box = spot.box(piece);
            spot = new Spot(new Vec3(grid ? snap(surface.at.x, box.getXsize()) : pixel(surface.at.x), y,
                    grid ? snap(surface.at.z, box.getZsize()) : pixel(surface.at.z)), spot.turn(), Spot.Pose.STANDING);
            Spot row = grid || normal.y < 0.0 ? null : near(player.level(), piece, spot);
            if (row != null) {
                return fit(player.level(), piece, row, new int[] {1, 0, 0}, new int[] {0, 0, 1}, true, true);
            }
            a = new int[] {1, 0, 0};
            b = new int[] {0, 0, 1};
        } else {
            int turn = Math.round((float) (Mth.atan2(-normal.x, normal.z) * Mth.RAD_TO_DEG) * Spot.TURNS / 360.0F);
            turn = surface.piece == null ? Math.round(turn / 4.0F) * 4 : turn;
            Spot.Pose pose = piece.mount() != Piece.Mount.WALL && piece.height() <= FLAT ? Spot.Pose.TILTED : Spot.Pose.HUNG;
            double depth = (pose == Spot.Pose.TILTED ? piece.height() : piece.depth()) / 32.0;
            double height = (pose == Spot.Pose.TILTED ? piece.depth() : piece.height()) / 16.0;
            double angle = turn * Mth.TWO_PI / Spot.TURNS;
            Vec3 out = new Vec3(-Math.sin(angle), 0.0, Math.cos(angle));
            boolean alongX = Math.abs(out.z) > Math.abs(out.x);
            double x = alongX ? grid ? snap(surface.at.x, piece.width() / 16.0) : pixel(surface.at.x) : surface.at.x;
            double z = alongX ? surface.at.z : grid ? snap(surface.at.z, piece.width() / 16.0) : pixel(surface.at.z);
            double y = grid ? snap(surface.at.y, height) - height / 2.0 : pixel(surface.at.y - height / 2.0);
            spot = new Spot(new Vec3(x + out.x * depth, y, z + out.z * depth), turn, pose);
            a = alongX ? new int[] {1, 0, 0} : new int[] {0, 0, 1};
            b = new int[] {0, 1, 0};
        }
        Aim aim = fit(player.level(), piece, spot, a, b, grid, surface.piece != null);
        // What is too wide for the gap in front of the glass goes in front of the wall.
        boolean squeezed = !aim.free || aim.spot.at().distanceTo(spot.at()) > MAX_SQUEEZED;
        return window != null && spot.pose() == Spot.Pose.HUNG && squeezed && Windows.isFree(player.level(), piece, window)
                ? new Aim(window, true) : aim;
    }

    /** Pointing at the side of a counter or a sofa continues the row. */
    private static @Nullable Spot beside(Piece piece, Surface surface) {
        PieceEntity other = surface.piece;
        if (other == null || other.piece() == null || !other.piece().solid() || !piece.solid() || other.spot().pose() == Spot.Pose.TILTED) {
            return null;
        }
        Spot spot = other.spot();
        double side = surface.normal.dot(spot.toWorld(1.0, 0.0, 0.0).subtract(spot.at()));
        if (Math.abs(side) < 0.9) {
            // Nobody puts a sofa onto another one, or a counter onto the front of the next, so that means the closer end of the row.
            Category category = Catalog.category(piece);
            if (spot.pose() != Spot.Pose.STANDING || !ROWS.contains(category) || category != Catalog.category(other.piece())
                    || piece.depth() < ROW_DEPTH || category != Category.SEATS && Math.abs(surface.normal.y) > 0.6) {
                return null;
            }
            side = surface.at.subtract(spot.at()).dot(spot.toWorld(1.0, 0.0, 0.0).subtract(spot.at()));
        }
        return row(piece, other.piece(), spot, side > 0.0 ? 1 : -1);
    }

    /** Pointing at the floor close to where a matching piece would continue a row does the same. */
    private static @Nullable Spot near(Level level, Piece piece, Spot wanted) {
        Category category = Catalog.category(piece);
        if (!piece.solid() || !ROWS.contains(category)) {
            return null;
        }
        Spot best = null;
        double closest = CATCH;
        for (PieceEntity entity : level.getEntitiesOfClass(PieceEntity.class, wanted.box(piece).inflate(CATCH))) {
            Piece other = entity.piece();
            Spot spot = entity.spot();
            int turned = Math.floorMod(spot.turn() - wanted.turn() + Spot.TURNS / 2, Spot.TURNS) - Spot.TURNS / 2;
            if (other == null || !other.solid() || spot.pose() != Spot.Pose.STANDING || Math.abs(turned) > MAX_CATCH_TURN
                    || Math.abs(spot.at().y - wanted.at().y) > 0.03 || Catalog.category(other) != category || !Catalog.isSamePack(piece, other)) {
                continue;
            }
            for (int side = -1; side <= 1; side += 2) {
                Spot row = row(piece, other, spot, side);
                double distance = row.at().distanceTo(wanted.at());
                if (distance < closest) {
                    closest = distance;
                    best = row;
                }
            }
        }
        return best;
    }

    /** @param side 1 or -1, in the direction of x in the space of the other piece */
    private static Spot row(Piece piece, Piece other, Spot spot, int side) {
        double x = side * beside((piece.width() + other.width()) / 2.0) / 16.0;
        double y = 0.0;
        // Both backs in one line.
        double z = (other.depth() - piece.depth()) / 32.0;
        FurnitureModel model = Catalog.model(piece);
        FurnitureModel otherModel = Catalog.model(other);
        if (model != null && otherModel != null && Catalog.isSamePack(piece, other)) {
            // Parts of a set fit together like the blocks they were built in, whatever sticks out of them.
            double offset = otherModel.shape().anchorX() - model.shape().anchorX();
            double blocks = Math.round(x - offset) + offset;
            double back = otherModel.shape().anchorZ() - model.shape().anchorZ();
            if (Math.abs(blocks - x) <= SET_TOLERANCE && Math.abs(back - z) <= SET_TOLERANCE) {
                x = blocks;
                z = back;
                // The middle part of a table does not always touch the floor.
                double raised = otherModel.shape().anchorY() - model.shape().anchorY();
                y = raised > 0.0 && raised <= MAX_RAISED ? raised : 0.0;
            }
        }
        return new Spot(spot.toWorld(x, y, z), spot.turn(), spot.pose());
    }

    /** Pieces for one block are often a pixel wider, and are meant to stick into each other. */
    private static double beside(double pixels) {
        double blocks = Math.round(pixels / 8.0) * 8.0;
        return Math.abs(blocks - pixels) <= 1.5 ? blocks : pixels;
    }

    private static double pixel(double at) {
        return Math.round(at * 16.0) / 16.0;
    }

    /** The middle for something of that size so that it lines up with the blocks. */
    private static double snap(double at, double size) {
        int blocks = Math.max(1, Mth.ceil(size - 0.2));
        return blocks % 2 == 1 ? Math.floor(at) + 0.5 : Math.round(at);
    }

    /** Slides the piece away from whatever is in the way. */
    private static Aim fit(Level level, Piece piece, Spot wanted, int[] a, int[] b, boolean grid, boolean onPiece) {
        AABB box = wanted.box(piece);
        List<AABB> obstacles = new ArrayList<>();
        for (VoxelShape shape : level.getBlockCollisions(null, box.inflate(SLIDE / 16.0))) {
            obstacles.addAll(shape.toAabbs());
        }
        double smallest = Math.min(box.getXsize(), Math.min(box.getYsize(), box.getZsize()));
        AABB tested = box.deflate(Math.min(grid ? GRID_TOLERANCE : TOLERANCE, smallest / 3.0));
        if (grid) {
            return new Aim(wanted, obstacles.stream().noneMatch(tested::intersects));
        }
        if (!onPiece && piece.solid()) {
            level.getEntitiesOfClass(PieceEntity.class, box.inflate(SLIDE / 16.0), other -> other.canBeCollidedWith(null))
                    .forEach(other -> obstacles.add(other.getBoundingBox()));
        }
        for (int[] slide : SLIDES) {
            double x = (slide[0] * a[0] + slide[1] * b[0]) / 16.0;
            double y = (slide[0] * a[1] + slide[1] * b[1]) / 16.0;
            double z = (slide[0] * a[2] + slide[1] * b[2]) / 16.0;
            AABB moved = tested.move(x, y, z);
            if (obstacles.stream().noneMatch(moved::intersects)) {
                return new Aim(wanted.moved(x, y, z), true);
            }
        }
        return new Aim(wanted, false);
    }

    private static @Nullable Surface surface(LocalPlayer player, float partialTicks) {
        Vec3 from = player.getEyePosition(partialTicks);
        double reach = player.blockInteractionRange();
        Vec3 to = from.add(player.getViewVector(partialTicks).scale(reach));
        BlockHitResult block = player.level().clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        boolean blockHit = block.getType() == HitResult.Type.BLOCK;
        Surface piece = nearestPiece(player.level(), from, blockHit
                ? block.getLocation().add(player.getViewVector(partialTicks).scale(PieceEntity.IN_FRONT)) : to);
        if (piece != null) {
            return piece;
        }
        return blockHit ? new Surface(block.getLocation(), Vec3.atLowerCornerOf(block.getDirection().getUnitVec3i()), null,
                block.getBlockPos()) : null;
    }

    /** What the player really points at. Boxes are too coarse for this: a cup in a shelf is inside the box of the shelf. */
    private static @Nullable Surface nearestPiece(Level level, Vec3 from, Vec3 to) {
        double best = Double.POSITIVE_INFINITY;
        Surface found = null;
        for (PieceEntity entity : level.getEntitiesOfClass(PieceEntity.class, new AABB(from, to).inflate(0.5), PieceEntity::isPickable)) {
            Piece piece = entity.piece();
            FurnitureModel model = Catalog.model(piece);
            // A turned model sticks out of its box.
            AABB box = entity.getBoundingBox().inflate(0.5);
            if (model == null || !box.contains(from) && box.clip(from, to).isEmpty()) {
                continue;
            }
            Matrix4f toWorld = PieceRenderer.toWorld(piece, entity.spot());
            Matrix4f toModel = toWorld.invert(new Matrix4f());
            FurnitureModel.Hit hit = model.clip(transform(toModel, from.subtract(entity.position())), transform(toModel, to.subtract(entity.position())));
            if (hit != null && hit.distance() < best) {
                best = hit.distance();
                found = new Surface(from.add(to.subtract(from).normalize().scale(best)),
                        new Vec3(toWorld.transformDirection(new Vector3f(hit.normal()))), entity, null);
            }
        }
        return found;
    }

    private static Vec3 transform(Matrix4f matrix, Vec3 at) {
        return new Vec3(matrix.transformPosition(at.toVector3f()));
    }

    /** Albums and photos can only stand, so pointing at the edge of a table means the top of it. */
    private static Vec3 topOf(LocalPlayer player, Surface surface) {
        if (surface.normal.y > 0.6 || surface.piece == null) {
            return surface.at;
        }
        Vec3 inside = surface.at.subtract(surface.normal.scale(0.15));
        Surface top = nearestPiece(player.level(), new Vec3(inside.x, surface.piece.getBoundingBox().maxY + 0.05, inside.z), inside);
        return top != null && top.normal.y > 0.6 ? top.at : surface.at;
    }

    /** Replaces a hit on the box of a piece by what is really there. */
    public static HitResult refine(LocalPlayer player, float partialTicks, HitResult hit) {
        if (!(hit instanceof EntityHitResult entityHit) || !(entityHit.getEntity() instanceof PieceEntity boxed)
                || Catalog.model(boxed.piece()) == null) {
            return hit;
        }
        Surface surface = surface(player, partialTicks);
        if (surface != null && surface.piece != null) {
            return new EntityHitResult(surface.piece, PieceEntity.isFromCameraMods(player.getMainHandItem()) ? topOf(player, surface) : surface.at);
        }
        AABB box = boxed.getBoundingBox();
        boolean tiny = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) < 0.7;
        // Thin and small things would be hard to hit otherwise.
        return tiny ? hit : player.pick(player.blockInteractionRange(), partialTicks, false);
    }
}
