package de.rehleiin.furniture;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.util.EventResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.attribute.BedRule;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Beds from the packs that have their own mattress, so that nobody needs to hide a real bed in them. */
public final class Sleeping {
    private static final int MIN_WIDTH = 12;
    private static final int MIN_LENGTH = 28;
    /** From here on there is room for two. */
    private static final int DOUBLE = 28;
    /** From the end of the bed to the middle of the head, in pixels. */
    private static final double HEAD = 10.0;
    private static final double SOME_HEIGHT = 10.0 / 16.0;
    /** Only the client knows the shape. The server does not need the exact height. */
    public static ToDoubleFunction<PieceEntity> height = bed -> SOME_HEIGHT;
    /** Where players stood before they went to bed. */
    private static final Map<LivingEntity, Vec3> STOOD = new WeakHashMap<>();

    private Sleeping() {
    }

    static void register() {
        EntitySleepEvents.ALLOW_BED.register((entity, pos, state, vanilla) ->
                !vanilla && bedAt(entity.level(), pos) != null ? EventResult.ALLOW : EventResult.PASS);
        EntitySleepEvents.MODIFY_SLEEPING_DIRECTION.register((entity, pos, direction) -> {
            PieceEntity bed = direction == null ? bedAt(entity.level(), pos) : null;
            return bed == null ? direction : bed.spot().front().getOpposite();
        });
        EntitySleepEvents.SET_BED_OCCUPATION_STATE.register((entity, pos, state, occupied) -> bedAt(entity.level(), pos) != null);
        // The spot in the bed is no good place to come back to, see lie.
        EntitySleepEvents.ALLOW_SETTING_SPAWN.register((player, pos) -> bedAt(player.level(), pos) == null);
        EntitySleepEvents.MODIFY_WAKE_UP_POSITION.register((entity, pos, state, wanted) -> {
            Vec3 stood = bedAt(entity.level(), pos) == null ? null : STOOD.remove(entity);
            return stood == null ? wanted : stood;
        });
    }

    /** Whether it is long enough for a player. */
    public static boolean isBedSized(Piece piece) {
        return piece.width() >= MIN_WIDTH && piece.depth() >= MIN_LENGTH;
    }

    /** Where the head lies, in the half of the bed that is closest to the given point. */
    public static Vec3 head(PieceEntity bed, Vec3 near) {
        Piece piece = bed.piece();
        if (piece == null) {
            return bed.position();
        }
        double back = (piece.depth() / 2.0 - HEAD) / 16.0;
        if (piece.width() < DOUBLE) {
            return bed.spot().toWorld(0.0, 0.0, back);
        }
        double side = piece.width() / 64.0;
        Vec3 left = bed.spot().toWorld(-side, 0.0, back);
        Vec3 right = bed.spot().toWorld(side, 0.0, back);
        return left.distanceToSqr(near) < right.distanceToSqr(near) ? left : right;
    }

    private static BlockPos block(Vec3 head) {
        return BlockPos.containing(head.x, head.y + 0.05, head.z);
    }

    /** The bed whose sleeper would be at that block, unless there is a real bed. */
    private static @Nullable PieceEntity bedAt(Level level, BlockPos pos) {
        if (level.getBlockState(pos).getBlock() instanceof AbstractBedBlock) {
            return null;
        }
        for (PieceEntity bed : level.getEntitiesOfClass(PieceEntity.class, new AABB(pos))) {
            if (bed.piece() != null && isBedSized(bed.piece()) && block(head(bed, Vec3.atCenterOf(pos))).equals(pos)) {
                return bed;
            }
        }
        return null;
    }

    static void lie(ServerPlayer player, PieceEntity bed, Vec3 at) {
        if (bed.piece() == null || !isBedSized(bed.piece()) || bed.spot().pose() != Spot.Pose.STANDING || player.isSleeping()) {
            return;
        }
        Level level = player.level();
        BlockPos pos = block(head(bed, at));
        if (bedAt(level, pos) == null) {
            return;
        }
        if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(1.0), other -> other != player && other.isSleeping()
                && other.getSleepingPos().filter(pos::equals).isPresent()).isEmpty()) {
            player.sendOverlayMessage(Component.translatable("block.minecraft.bed.occupied"));
            return;
        }
        BlockState state = Blocks.BED.red().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, bed.spot().front().getOpposite());
        AbstractBedBlock block = (AbstractBedBlock) state.getBlock();
        BedRule rule = block.getBedRule(level, pos);
        if (rule.destroyOnUse()) {
            // Real beds explode here. That would be a pity for the room.
            rule.errorMessage().ifPresent(player::sendOverlayMessage);
            return;
        }
        Vec3 stood = player.position();
        STOOD.put(player, stood);
        player.startSleepInBed(block, state, rule, pos).ifLeft(problem -> {
            STOOD.remove(player);
            if (problem.message() != null) {
                player.sendOverlayMessage(problem.message());
            }
        });
        if (rule.canSetSpawn(level)) {
            player.setRespawnPosition(new ServerPlayer.RespawnConfig(LevelData.RespawnData.of(level.dimension(),
                    BlockPos.containing(stood), player.getYRot(), player.getXRot()), true), true);
        }
    }

    /** Puts a sleeper onto the mattress of a bed from a pack, if there is one. Real beds have the same height everywhere, these do not. */
    public static boolean settle(LivingEntity sleeper, BlockPos pos) {
        PieceEntity bed = bedAt(sleeper.level(), pos);
        if (bed != null) {
            Vec3 head = head(bed, Vec3.atCenterOf(pos));
            sleeper.setDeltaMovement(Vec3.ZERO);
            sleeper.setPos(head.x, head.y + height.applyAsDouble(bed), head.z);
        }
        return bed != null;
    }
}
