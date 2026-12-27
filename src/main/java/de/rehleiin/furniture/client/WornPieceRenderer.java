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

/** Shows a hat on a head, the way the pack's author wants it to sit there. */
public class WornPieceRenderer implements SpecialModelRenderer<Piece> {
    @Override
    public void submit(@Nullable Piece piece, PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
        FurnitureModel model = Catalog.model(piece);
        if (model == null) {
            return;
        }
        pose.pushPose();
        pose.mulPose(model.shape().worn());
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
            return new WornPieceRenderer();
        }

        @Override
        public MapCodec<Unbaked> type() {
            return CODEC;
        }
    }
}
