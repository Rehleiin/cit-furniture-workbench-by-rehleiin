package de.rehleiin.furniture.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import de.rehleiin.furniture.Piece;
import de.rehleiin.furniture.PieceEntity;
import de.rehleiin.furniture.Spot;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/** Draws a placed piece with the look from the resource packs, or a plain box as long as its pack is off. */
public class PieceRenderer extends EntityRenderer<PieceEntity, PieceRenderer.State> {
    private static final Identifier MISSING = Identifier.withDefaultNamespace("textures/block/oak_planks.png");

    /** Many rugs and pictures have no thickness, so everything keeps a little away from the floor and the wall, and from each other. */
    private static final float GAP = 0.004F;
    private static final float LAYER = 0.0015F;
    private static final int LAYERS = 8;

    public static class State extends EntityRenderState {
        @Nullable Piece piece;
        @Nullable Spot spot;
        float gap;
    }

    public PieceRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(PieceEntity entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.piece = entity.piece();
        state.spot = entity.spot();
        state.gap = GAP + Math.floorMod(entity.getUUID().hashCode(), LAYERS) * LAYER;
    }

    /** Some models are a little larger than their box, and a turned one sticks out of it. */
    @Override
    protected AABB getBoundingBoxForCulling(PieceEntity entity, float partialTicks) {
        AABB box = super.getBoundingBoxForCulling(entity, partialTicks);
        return box.inflate(Math.max(box.getXsize(), box.getZsize()) * 0.25 + 0.0625);
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (state.piece != null && state.spot != null) {
            draw(state.piece, state.spot, state.gap, pose, out, state.lightCoords, FurnitureModel.OPAQUE, false);
        }
        super.submit(state, pose, out, camera);
    }

    static void draw(Piece piece, Spot spot, float gap, PoseStack pose, SubmitNodeCollector out, int light, int color, boolean ghost) {
        FurnitureModel model = Catalog.model(piece);
        pose.pushPose();
        pose.mulPose(toWorld(piece, spot));
        pose.translate(0.0F, gap, spot.pose() == Spot.Pose.HUNG ? -gap : 0.0F);
        if (model != null) {
            model.submit(pose, out, light, OverlayTexture.NO_OVERLAY, color, ghost);
        } else {
            box(piece, pose, out, light);
        }
        pose.popPose();
    }

    /** From the space of the model to the world, relative to the spot. */
    static Matrix4f toWorld(Piece piece, Spot spot) {
        Matrix4f matrix = new Matrix4f().rotate(Axis.YP.rotationDegrees(180.0F - spot.degrees()));
        if (spot.pose() == Spot.Pose.TILTED) {
            matrix.translate(0.0F, piece.depth() / 32.0F, piece.height() / 32.0F).rotate(Axis.XP.rotationDegrees(-90.0F));
        }
        return matrix;
    }

    private static void box(Piece piece, PoseStack pose, SubmitNodeCollector out, int light) {
        float x = piece.width() / 32.0F;
        float y = piece.height() / 16.0F;
        float z = piece.depth() / 32.0F;
        float[][] sides = {
                {-x, y, -z, -x, y, z, x, y, z, x, y, -z, 0, 1, 0}, {-x, 0, z, -x, 0, -z, x, 0, -z, x, 0, z, 0, -1, 0},
                {x, y, -z, x, 0, -z, -x, 0, -z, -x, y, -z, 0, 0, -1}, {-x, y, z, -x, 0, z, x, 0, z, x, y, z, 0, 0, 1},
                {-x, y, -z, -x, 0, -z, -x, 0, z, -x, y, z, -1, 0, 0}, {x, y, z, x, 0, z, x, 0, -z, x, y, -z, 1, 0, 0}};
        out.submitCustomGeometry(pose, RenderTypes.entityCutoutCull(MISSING), (at, vertices) -> {
            for (float[] side : sides) {
                for (int i = 0; i < 4; i++) {
                    vertices.addVertex(at, side[3 * i], side[3 * i + 1], side[3 * i + 2]).setColor(FurnitureModel.OPAQUE)
                            .setUv(i < 2 ? 0.0F : 1.0F, i == 0 || i == 3 ? 0.0F : 1.0F).setOverlay(OverlayTexture.NO_OVERLAY)
                            .setLight(light).setNormal(at, side[12], side[13], side[14]);
                }
            }
        });
    }
}
