package de.rehleiin.furniture;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/** Blocks that furniture can be built around: beds, cauldrons, and whatever opens when it is clicked. */
public final class Usable {
    private Usable() {
    }

    public static boolean is(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return !state.isAir() && (state.getBlock() instanceof AbstractBedBlock || state.getBlock() instanceof EnderChestBlock
                || state.is(BlockTags.CAULDRONS) || state.is(CozyFurniture.WORKBENCH) || state.getMenuProvider(level, pos) != null);
    }

    /** The usable block that a standing or hanging piece hides, or null. If there are more, the one closest to the given point. */
    public static @Nullable BlockPos inside(PieceEntity entity, Vec3 near) {
        if (entity.spot().pose() == Spot.Pose.TILTED) {
            return null;
        }
        Level level = entity.level();
        AABB box = entity.getBoundingBox();
        BlockPos best = null;
        for (BlockPos pos : BlockPos.betweenClosed(box)) {
            if (is(level, pos) && box.contains(middle(level, pos))
                    && (best == null || pos.distToCenterSqr(near) < best.distToCenterSqr(near))) {
                best = pos.immutable();
            }
        }
        return best;
    }

    private static Vec3 middle(Level level, BlockPos pos) {
        VoxelShape shape = level.getBlockState(pos).getShape(level, pos);
        return shape.isEmpty() ? Vec3.atCenterOf(pos) : shape.bounds().getCenter().add(Vec3.atLowerCornerOf(pos));
    }
}
