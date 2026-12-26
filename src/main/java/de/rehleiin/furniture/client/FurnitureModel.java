package de.rehleiin.furniture.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/** A shape with its textures, ready to be drawn. The middle of its underside is at the origin. */
final class FurnitureModel {
    static final int OPAQUE = -1;

    /** Where a ray meets the model. */
    record Hit(double distance, Vector3f normal) {
    }

    private final Shape shape;
    private final Map<PackTexture, List<Shape.Face>> faces = new IdentityHashMap<>();

    FurnitureModel(Shape shape, Function<String, @Nullable PackTexture> textures) {
        this.shape = shape;
        for (Shape.Face face : shape.faces()) {
            PackTexture texture = textures.apply(face.texture());
            if (texture != null) {
                faces.computeIfAbsent(texture, key -> new ArrayList<>()).add(face);
            }
        }
    }

    Shape shape() {
        return shape;
    }

    void submit(PoseStack pose, SubmitNodeCollector out, int light, int overlay) {
        submit(pose, out, light, overlay, OPAQUE, false);
    }

    void submit(PoseStack pose, SubmitNodeCollector out, int light, int overlay, int color, boolean ghost) {
        faces.forEach((texture, list) -> {
            out.submitCustomGeometry(pose, texture.renderType(ghost),
                    (at, vertices) -> draw(list, texture, at, vertices, light, overlay, color));
            if (texture.emissive() != null) {
                out.order(1).submitCustomGeometry(pose, texture.emissive().renderType(ghost),
                        (at, vertices) -> draw(list, texture.emissive(), at, vertices, LightCoordsUtil.FULL_BRIGHT, overlay, color));
            }
        });
    }

    private static void draw(List<Shape.Face> faces, PackTexture texture, PoseStack.Pose at,
            com.mojang.blaze3d.vertex.VertexConsumer vertices, int light, int overlay, int color) {
        int frame = texture.frame();
        for (Shape.Face face : faces) {
            for (int i = 0; i < 4; i++) {
                vertices.addVertex(at, face.corners()[i]).setColor(color).setUv(texture.u(face.us()[i], frame), texture.v(face.vs()[i], frame))
                        .setOverlay(overlay).setLight(light).setNormal(at, face.normal());
            }
        }
    }

    /** The nearest face that looks towards the start of the ray, or null. All in the space of the model. */
    @Nullable Hit clip(Vec3 from, Vec3 to) {
        Vector3f start = from.toVector3f();
        Vector3f way = to.subtract(from).toVector3f();
        double best = 1.0;
        Shape.Face found = null;
        for (Shape.Face face : shape.faces()) {
            if (face.normal().dot(way) >= 0.0F) {
                continue;
            }
            Vector3f[] corners = face.corners();
            double at = Math.min(triangle(start, way, corners[0], corners[1], corners[2]),
                    triangle(start, way, corners[0], corners[2], corners[3]));
            if (at < best) {
                best = at;
                found = face;
            }
        }
        return found == null ? null : new Hit(best * way.length(), new Vector3f(found.normal()));
    }

    /** How far along the ray it meets the triangle, from 0 to 1, or infinity. */
    private static double triangle(Vector3f start, Vector3f way, Vector3f a, Vector3f b, Vector3f c) {
        Vector3f ab = b.sub(a, new Vector3f());
        Vector3f ac = c.sub(a, new Vector3f());
        Vector3f p = way.cross(ac, new Vector3f());
        float det = ab.dot(p);
        if (Math.abs(det) < 1.0E-9F) {
            return Double.POSITIVE_INFINITY;
        }
        Vector3f s = start.sub(a, new Vector3f());
        float u = s.dot(p) / det;
        Vector3f q = s.cross(ab, new Vector3f());
        float v = way.dot(q) / det;
        float t = ac.dot(q) / det;
        return u < 0.0F || v < 0.0F || u + v > 1.0F || t < 0.0F ? Double.POSITIVE_INFINITY : t;
    }

    /** The height of the top below that point, in blocks, or null if there is nothing. */
    @Nullable Double topBelow(double x, double y, double z) {
        Hit hit = clip(new Vec3(x, y, z), new Vec3(x, -0.01, z));
        return hit == null ? null : y - hit.distance();
    }

    /** The height of the lowest underside at that point, or null. */
    @Nullable Double underside(double x, double z) {
        double from = -0.01;
        Hit hit = clip(new Vec3(x, from, z), new Vec3(x, shape.height() + 1.0, z));
        return hit == null ? null : from + hit.distance();
    }

    /**
     * Something that is made to lie on an edge, such as a scroll whose end hangs down in front.
     *
     * @param height    how far it hangs down, in blocks
     * @param thickness how far the hanging part sticks out
     */
    record Ledge(double height, double thickness) {
    }

    private static final int LEDGE_STEPS = 48;
    private static final double MIN_HANG = 2.9 / 16.0;
    private static final double MAX_THICKNESS = 5.0 / 16.0;
    private @Nullable Ledge ledge;
    private boolean ledgeKnown;

    @Nullable Ledge ledge() {
        if (!ledgeKnown) {
            ledge = findLedge();
            ledgeKnown = true;
        }
        return ledge;
    }

    /** Goes from the front to the back: first something thin reaches down, and all of the rest stays up. */
    private @Nullable Ledge findLedge() {
        if (shape.mount() != de.rehleiin.furniture.Piece.Mount.FLOOR || shape.width() < 0.5F) {
            return null;
        }
        int hanging = 0;
        double lowest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < LEDGE_STEPS; i++) {
            double z = ((i + 0.5) / LEDGE_STEPS - 0.5) * shape.depth();
            double low = lowest(z);
            if (low < MIN_HANG) {
                if (hanging < i) {
                    return null;
                }
                hanging++;
            } else {
                lowest = Math.min(lowest, low);
            }
        }
        double thickness = (double) hanging / LEDGE_STEPS * shape.depth();
        return hanging == 0 || thickness > MAX_THICKNESS || lowest > shape.height() || thickness > shape.depth() / 2.0F ? null
                : new Ledge(lowest, thickness);
    }

    private double lowest(double z) {
        double low = Double.POSITIVE_INFINITY;
        for (Shape.Face face : shape.faces()) {
            float near = Float.POSITIVE_INFINITY;
            float far = Float.NEGATIVE_INFINITY;
            float bottom = Float.POSITIVE_INFINITY;
            for (Vector3f corner : face.corners()) {
                near = Math.min(near, corner.z);
                far = Math.max(far, corner.z);
                bottom = Math.min(bottom, corner.y);
            }
            if (near <= z && z <= far) {
                low = Math.min(low, bottom);
            }
        }
        return low;
    }

    void forEachCorner(Consumer<? super Vector3fc> action) {
        shape.faces().forEach(face -> List.of(face.corners()).forEach(action));
    }
}
