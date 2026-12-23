package de.rehleiin.furniture.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import de.rehleiin.furniture.Piece;
import java.util.function.Consumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/** Shows a piece in the inventory, as large as fits. */
public class PieceItemRenderer implements SpecialModelRenderer<Piece> {
    /** Small things stay a little smaller than large ones. */
    private static final float MAX_SCALE = 2.2F;
    private static final float SIZE = 1.1F;

    @Override
    public void submit(@Nullable Piece piece, PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
        FurnitureModel model = Catalog.model(piece);
        if (model == null) {
            return;
        }
        Shape shape = model.shape();
        float largest = Math.max(shape.height(), (shape.width() + shape.depth()) * 0.6F);
        float scale = Math.min(MAX_SCALE, SIZE / largest);
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        pose.scale(scale, scale, scale);
        pose.translate(0.0F, -shape.height() / 2.0F, 0.0F);
        model.submit(pose, out, light, overlay);
        pose.popPose();
    }

    @Override
    public void getExtents(Consumer<Vector3fc> output) {
        output.accept(new Vector3f());
        output.accept(new Vector3f(1.0F));
    }

    @Override
    public @Nullable Piece extractArgument(ItemStack stack) {
        return Piece.of(stack);
    }

    public record Unbaked() implements SpecialModelRenderer.Unbaked<Piece> {
        static final MapCodec<Unbaked> CODEC = MapCodec.unit(new Unbaked());

        @Override
        public SpecialModelRenderer<Piece> bake(SpecialModelRenderer.BakingContext context) {
            return new PieceItemRenderer();
        }

        @Override
        public MapCodec<Unbaked> type() {
            return CODEC;
        }
    }
}
