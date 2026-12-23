package de.rehleiin.furniture.client;

import de.rehleiin.furniture.Piece;
import de.rehleiin.furniture.PieceEntity;
import de.rehleiin.furniture.Sleeping;
import de.rehleiin.furniture.Spot;
import de.rehleiin.furniture.Usable;
import de.rehleiin.furniture.UsePayload;
import java.util.Objects;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** What a right click on a placed piece does: open what it hides, lie down, sit down or turn it. */
final class Uses {
    /** A frame for a real bed only has a thin plate in the middle, a mattress is higher. */
    private static final double MATTRESS = 7.5 / 16.0;
    private static final double LYING_FROM = 1.1;
    /** Seats are between these heights. */
    private static final double LOWEST = 2.0 / 16.0;
    private static final double HIGHEST = 19.0 / 16.0;
    /** No bar stool is higher. */
    private static final double HIGH = 16.5 / 16.0;
    private static final double SITTING_FROM = 20.0 / 16.0;
    /** Anything lower is rather a step in front of the seat, unless there is nothing else. */
    private static final double USUAL = 5.0 / 16.0;
    private static final double SEAT_DEPTH = 5.0 / 16.0;
    private static final double MIN_SEAT = 2.0 / 16.0;
    /** Cushions are not perfectly flat. */
    private static final double LEVEL = 1.2 / 16.0;
    private static final int MAX_GAP = 2;
    /** One player needs this much of a bench, and the arms of a sofa need some, too. */
    private static final double PLACE = 1.0;
    private static final double ARMS = 0.25;

    private Uses() {
    }

    static InteractionResult onEntity(Player player, Level level, InteractionHand hand, Entity entity, @Nullable EntityHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (!level.isClientSide() || player.isSpectator() || hand != InteractionHand.MAIN_HAND || !(entity instanceof PieceEntity piece)
                || piece.piece() == null || Placer.hand(player) != null || PieceEntity.isFromCameraMods(held)) {
            return InteractionResult.PASS;
        }
        if (Placer.isStillClicking()) {
            return InteractionResult.SUCCESS;
        }
        Vec3 at = hit == null ? piece.getBoundingBox().getCenter() : hit.getLocation();
        BlockPos hidden = Usable.inside(piece, at);
        Vec3 bed = hidden == null && isCompleteBed(piece) ? Sleeping.head(piece, at) : null;
        Vec3 seat = hidden == null && bed == null && held.isEmpty() ? seat(piece, at) : null;
        if (!player.isSecondaryUseActive()) {
            if (hidden != null) {
                BlockHitResult inside = new BlockHitResult(Vec3.atCenterOf(hidden), player.getDirection().getOpposite(), hidden, false);
                InteractionResult result = Objects.requireNonNull(Minecraft.getInstance().gameMode).useItemOn((LocalPlayer) player, hand, inside);
                return result.consumesAction() ? InteractionResult.SUCCESS : InteractionResult.PASS;
            }
            if (bed != null || seat != null) {
                send(piece, bed != null ? UsePayload.Action.LIE : UsePayload.Action.SIT, bed != null ? at : seat);
                return InteractionResult.SUCCESS;
            }
        }
        if (!held.isEmpty() || !player.mayBuild() || piece.spot().pose() != Spot.Pose.STANDING) {
            return InteractionResult.PASS;
        }
        // Where a plain click does something else there is only one way to turn it.
        boolean onlyWay = hidden != null || bed != null || seat != null;
        send(piece, player.isSecondaryUseActive() && !onlyWay ? UsePayload.Action.TURN_BACK : UsePayload.Action.TURN, Vec3.ZERO);
        return InteractionResult.SUCCESS;
    }

    private static void send(PieceEntity piece, UsePayload.Action action, Vec3 at) {
        ClientPlayNetworking.send(new UsePayload(piece.getId(), action, at));
    }

    static boolean isBed(Piece piece) {
        return Sleeping.isBedSized(piece) && Catalog.category(piece) == Category.BEDS;
    }

    private static boolean isCompleteBed(PieceEntity entity) {
        return entity.spot().pose() == Spot.Pose.STANDING && isBed(entity.piece()) && lying(entity.piece()) >= MATTRESS;
    }

    /** How high the lying surface is, in blocks. */
    private static double lying(@Nullable Piece piece) {
        FurnitureModel model = Catalog.model(piece);
        Double top = model == null ? null : model.topBelow(piece.width() >= 28 ? piece.width() / 64.0 : 0.0, LYING_FROM, 0.0);
        return top == null ? 0.0 : top;
    }

    static double mattress(PieceEntity bed) {
        double top = lying(bed.piece());
        return top < MATTRESS ? 10.0 / 16.0 : top;
    }

    /** Where to sit, or null if it is nothing to sit on. */
    private static @Nullable Vec3 seat(PieceEntity entity, Vec3 clicked) {
        Piece piece = entity.piece();
        FurnitureModel model = Catalog.model(piece);
        if (model == null || entity.spot().pose() != Spot.Pose.STANDING || Catalog.category(piece) != Category.SEATS) {
            return null;
        }
        Vec3 local = seat(piece, model, local(entity, clicked));
        return local == null ? null : entity.spot().toWorld(local.x, local.y, local.z);
    }

    /** The same in the space of the model. */
    private static @Nullable Vec3 seat(Piece piece, FurnitureModel model, Vec3 clicked) {
        double width = piece.width() / 16.0;
        int places = Math.max(1, (int) Math.round((width - ARMS) / PLACE));
        int place = Mth.clamp((int) Math.floor((clicked.x / width + 0.5) * places), 0, places - 1);
        double x = ((place + 0.5) / places - 0.5) * width;
        Vec3 seat = cushion(piece, model, x);
        // In the middle of some corner sofas there is already the backrest.
        for (int i = 1; seat != null && seat.y > HIGH && i <= 2; i++) {
            Vec3 other = cushion(piece, model, x + (i == 1 ? -0.25 : 0.25));
            seat = other != null && other.y < seat.y ? other : seat;
        }
        // Swings have their seats somewhere else.
        return seat != null ? seat : cushion(piece, model, clicked.x);
    }

    /** Goes from the front to the back and looks for something level to sit on. */
    private static @Nullable Vec3 cushion(Piece piece, FurnitureModel model, double x) {
        Vec3 best = null;
        double bestLength = 0.0;
        int start = 0;
        double before = Double.NaN;
        int gap = 0;
        for (int i = 0; i <= piece.depth(); i++) {
            Double top = i == piece.depth() ? null : model.topBelow(x, SITTING_FROM, (i + 0.5 - piece.depth() / 2.0) / 16.0);
            double height = top == null || top < LOWEST || top > HIGHEST ? Double.NaN : top;
            if (Math.abs(height - before) <= LEVEL) {
                gap = 0;
                continue;
            }
            if (Double.isNaN(height) && !Double.isNaN(before) && i < piece.depth() && gap++ < MAX_GAP) {
                // Benches are often made of slats.
                continue;
            }
            gap = 0;
            double length = (i - start) / 16.0;
            boolean chosen = best != null && best.y >= USUAL && bestLength >= SEAT_DEPTH;
            if (!Double.isNaN(before) && (best == null || (!chosen || before < USUAL) && length > bestLength
                    || !chosen && before >= USUAL && length >= SEAT_DEPTH || chosen && before >= USUAL && before < best.y && length >= SEAT_DEPTH)) {
                // In front of a backrest people lean back, on a stool they sit in the middle.
                double middle = (start + i) / 2.0;
                boolean backrest = i < piece.depth() - 1;
                double z = backrest ? Math.max(middle, i - 4.0) : middle;
                best = new Vec3(x, before, (z - piece.depth() / 2.0) / 16.0);
                bestLength = length;
            }
            start = i;
            before = height;
        }
        return bestLength < MIN_SEAT ? null : best;
    }

    private static Vec3 local(PieceEntity entity, Vec3 at) {
        return new Vec3(PieceRenderer.toWorld(Objects.requireNonNull(entity.piece()), entity.spot()).invert()
                .transformPosition(at.subtract(entity.position()).toVector3f()));
    }
}
