package de.rehleiin.furniture.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.math.Axis;
import de.rehleiin.furniture.Piece;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.core.Direction;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The faces of a model file, in blocks. The middle of the underside is at the origin and the front looks north,
 * just as the piece would look in the item frame it was made for.
 *
 * @param anchorX where the middle of the block is that the author built it in. Parts of one sofa only fit together by this,
 *                because one of them has an arm that sticks out
 * @param frame   where the item frame is that the author made it for: the middle of the surface that the frame is on
 * @param worn    from this shape to how it is worn on a head, in the space that the game draws head items in
 */
record Shape(List<Face> faces, Piece.Mount mount, float width, float height, float depth, float anchorX, float anchorY, float anchorZ,
        Vector3f frame, Matrix4f worn) {
    private static final int MAX_PARENTS = 16;
    private static final float DEFAULT_FRAME_SCALE = 1.0F;
    /** Item frames show items at half their size, and packs make up for it. */
    private static final float FRAME = 2.0F;
    /** The middle of an item in a frame is this far in front of the wall. */
    private static final float FRAME_GAP = 1.0F / 16.0F;
    /** The game does not move items further than this, in blocks, or make them larger. */
    private static final float MAX_MOVE = 5.0F;
    private static final float MAX_SCALE = 4.0F;

    /** Some things for the ceiling were made upside down and turned like something for the floor. The frame on the ceiling turns them back. */
    private static final Pattern UPSIDE_DOWN = Pattern.compile("ceiling|_fan\\.json$|light_hanging");

    /** Thinner than this is only a picture, in blocks. */
    private static final float PRINT = 0.002F;
    /** Glowing eyes look out of the dark, they do not lie around. */
    private static final Pattern UPRIGHT = Pattern.compile("eyes");

    /** @param texture a file, such as textures/block/oak_planks.png */
    record Face(String texture, Vector3f[] corners, float[] us, float[] vs, Vector3f normal) {
    }

    /** A model with everything it inherits. */
    private record Source(Map<String, String> textures, @Nullable JsonArray elements, @Nullable JsonObject frame, @Nullable JsonObject head) {
    }

    /** null if the file has no shape of its own, such as a flat item. */
    static @Nullable Shape load(PackFiles files, String file) throws IOException {
        Source source = read(files, file);
        if (source.elements == null) {
            return null;
        }
        List<Face> faces = faces(source);
        Matrix4f turn = new Matrix4f();
        Piece.Mount mount = Piece.Mount.WALL;
        float scale = DEFAULT_FRAME_SCALE;
        Vector3f move = new Vector3f();
        if (source.frame != null) {
            Vector3f angles = source.frame.has("rotation") ? vector(source.frame.get("rotation")) : new Vector3f();
            Quaternionf rotation = new Quaternionf().rotationXYZ(angles.x * Mth.DEG_TO_RAD, angles.y * Mth.DEG_TO_RAD, angles.z * Mth.DEG_TO_RAD);
            mount = mount(rotation);
            if (mount == Piece.Mount.FLOOR && UPSIDE_DOWN.matcher(file).find()) {
                mount = Piece.Mount.CEILING;
            } else if (mount == Piece.Mount.WALL && isPrint(faces, rotation) && !UPRIGHT.matcher(file).find()) {
                mount = Piece.Mount.FLOOR;
            }
            turn.set(outOfFrame(mount).mul(rotation));
            Vector3f size = source.frame.has("scale") ? vector(source.frame.get("scale")) : new Vector3f(1.0F);
            turn.scale(size.x / FRAME, size.y / FRAME, size.z / FRAME);
            if (source.frame.has("translation")) {
                outOfFrame(mount).transform(limit(vector(source.frame.get("translation")).div(16.0F), MAX_MOVE), move).div(FRAME);
            }
        }
        return place(faces, turn, mount, move, onHead(source.head));
    }

    /** Something whose top looks out of the frame was made for a frame on the floor, and the other way round for the ceiling. */
    private static Piece.Mount mount(Quaternionf rotation) {
        float out = -rotation.transform(new Vector3f(0.0F, 1.0F, 0.0F)).z;
        return out > 0.7F ? Piece.Mount.FLOOR : out < -0.7F ? Piece.Mount.CEILING : Piece.Mount.WALL;
    }

    /** Footprints and the like have no thickness at all. They lie on the floor, and on a wall they look the same as before. */
    private static boolean isPrint(List<Face> faces, Quaternionf rotation) {
        float near = Float.POSITIVE_INFINITY;
        float far = Float.NEGATIVE_INFINITY;
        for (Face face : faces) {
            for (Vector3f corner : face.corners) {
                float z = rotation.transform(corner, new Vector3f()).z;
                near = Math.min(near, z);
                far = Math.max(far, z);
            }
        }
        return far - near < PRINT;
    }

    /** From a frame that looks north to one on the floor or the ceiling. The top edge of the frame becomes the back. */
    private static Quaternionf outOfFrame(Piece.Mount mount) {
        return switch (mount) {
            case WALL -> new Quaternionf();
            case FLOOR -> new Quaternionf().rotationX(Mth.HALF_PI);
            case CEILING -> new Quaternionf().rotationX(Mth.HALF_PI).rotateY(Mth.PI);
        };
    }

    /** What the game does with an item on a head, with the same limits. */
    private static Matrix4f onHead(@Nullable JsonObject head) {
        Matrix4f matrix = new Matrix4f().translate(0.5F, 0.5F, 0.5F);
        if (head != null) {
            Vector3f move = head.has("translation") ? vector(head.get("translation")).div(16.0F) : new Vector3f();
            Vector3f angles = head.has("rotation") ? vector(head.get("rotation")).mul(Mth.DEG_TO_RAD) : new Vector3f();
            Vector3f size = head.has("scale") ? vector(head.get("scale")) : new Vector3f(1.0F);
            matrix.translate(limit(move, MAX_MOVE)).rotateXYZ(angles.x, angles.y, angles.z).scale(limit(size, MAX_SCALE));
        }
        return matrix.translate(-0.5F, -0.5F, -0.5F);
    }

    private static Vector3f limit(Vector3f vector, float most) {
        return vector.min(new Vector3f(most)).max(new Vector3f(-most));
    }

    private static @Nullable Shape place(List<Face> faces, Matrix4f turn, Piece.Mount mount, Vector3f move, Matrix4f onHead) {
        Vector3f min = new Vector3f(Float.POSITIVE_INFINITY);
        Vector3f max = new Vector3f(Float.NEGATIVE_INFINITY);
        boolean mirrored = turn.determinant() < 0.0F;
        for (Face face : faces) {
            for (Vector3f corner : face.corners) {
                turn.transformPosition(corner);
                min.min(corner);
                max.max(corner);
            }
            turn.transformDirection(face.normal).normalize();
            if (mirrored) {
                swap(face);
            }
        }
        if (faces.isEmpty()) {
            return null;
        }
        Vector3f origin = new Vector3f((min.x + max.x) / 2.0F, min.y, (min.z + max.z) / 2.0F);
        faces.forEach(face -> List.of(face.corners).forEach(corner -> corner.sub(origin)));
        max.sub(min);
        Vector3f anchor = turn.transformPosition(new Vector3f(0.5F)).sub(origin);
        Vector3f frame = new Vector3f(anchor).sub(move).add(0.0F, 0.0F, FRAME_GAP);
        Matrix4f worn = onHead.mul(new Matrix4f().translation(-origin.x, -origin.y, -origin.z).mul(turn).invert());
        return new Shape(faces, mount, max.x, max.y, max.z, anchor.x, anchor.y, anchor.z, frame, worn);
    }

    /** Keeps the outside of a mirrored face outside. */
    private static void swap(Face face) {
        Vector3f corner = face.corners[1];
        face.corners[1] = face.corners[3];
        face.corners[3] = corner;
        float u = face.us[1];
        face.us[1] = face.us[3];
        face.us[3] = u;
        float v = face.vs[1];
        face.vs[1] = face.vs[3];
        face.vs[3] = v;
    }

    private static Source read(PackFiles files, String file) throws IOException {
        Map<String, String> textures = new HashMap<>();
        JsonArray elements = null;
        JsonObject frame = null;
        JsonObject head = null;
        String next = file;
        for (int depth = 0; next != null && depth < MAX_PARENTS; depth++) {
            JsonObject json;
            try (Reader reader = new InputStreamReader(files.open(next), StandardCharsets.UTF_8)) {
                json = JsonParser.parseReader(reader).getAsJsonObject();
            }
            String current = next;
            for (Map.Entry<String, JsonElement> entry : GsonHelper.getAsJsonObject(json, "textures", new JsonObject()).entrySet()) {
                JsonElement value = entry.getValue().isJsonObject() ? entry.getValue().getAsJsonObject().get("sprite") : entry.getValue();
                if (value != null && value.isJsonPrimitive() && !textures.containsKey(entry.getKey())) {
                    String name = value.getAsString();
                    String found = name.startsWith("#") ? name : find(files, current, name, "textures/", ".png");
                    if (found != null) {
                        textures.put(entry.getKey(), found);
                    }
                }
            }
            if (elements == null && json.has("elements")) {
                elements = GsonHelper.getAsJsonArray(json, "elements");
            }
            JsonObject display = GsonHelper.getAsJsonObject(json, "display", new JsonObject());
            frame = frame == null ? GsonHelper.getAsJsonObject(display, "fixed", null) : frame;
            head = head == null ? GsonHelper.getAsJsonObject(display, "head", null) : head;
            next = json.has("parent") ? find(files, current, GsonHelper.getAsString(json, "parent"), "models/", ".json") : null;
        }
        return new Source(textures, elements, frame, head);
    }

    /**
     * Finds what a file means by a name: "./name" is next to it, anything else is in the usual folder.
     * Some packs still have their textures in the folders from before Minecraft 1.13. null if there is no such file.
     */
    static @Nullable String find(PackFiles files, String from, String name, String folder, String ending) {
        String plain = name.replace('\\', '/').trim();
        plain = plain.startsWith("minecraft:") ? plain.substring("minecraft:".length()) : plain;
        plain = plain.endsWith(ending) ? plain : plain + ending;
        String beside = from.substring(0, from.lastIndexOf('/') + 1);
        List<String> places = new ArrayList<>();
        if (plain.startsWith("./") || plain.startsWith("../")) {
            places.add(clean(beside + plain));
        } else if (plain.startsWith("~/")) {
            places.add("optifine/" + plain.substring(2));
        } else if (plain.contains(":")) {
            places.add(plain.replace(":", ":" + folder));
        } else {
            places.add(folder + plain);
            places.add(folder + plain.replaceFirst("^block/", "blocks/").replaceFirst("^item/", "items/"));
            places.add(folder + plain.replaceFirst("^blocks/", "block/").replaceFirst("^items/", "item/"));
            places.add(plain);
            places.add(clean(beside + plain));
        }
        return places.stream().filter(files::has).findFirst().orElse(null);
    }

    private static String clean(String path) {
        List<String> parts = new ArrayList<>();
        for (String part : path.split("/")) {
            if (part.equals("..") && !parts.isEmpty()) {
                parts.removeLast();
            } else if (!part.equals(".") && !part.isEmpty()) {
                parts.add(part);
            }
        }
        return String.join("/", parts);
    }

    private static List<Face> faces(Source source) {
        List<Face> faces = new ArrayList<>();
        for (JsonElement element : source.elements) {
            addElement(element.getAsJsonObject(), source.textures, faces);
        }
        return faces;
    }

    private static @Nullable String texture(Map<String, String> textures, String name) {
        String value = name.startsWith("#") ? name : "#" + name;
        for (int depth = 0; value != null && value.startsWith("#") && depth < MAX_PARENTS; depth++) {
            value = textures.get(value.substring(1));
        }
        return value == null || value.startsWith("#") ? null : value;
    }

    private static void addElement(JsonObject element, Map<String, String> textures, List<Face> faces) {
        Vector3f from = vector(element.get("from"));
        Vector3f to = vector(element.get("to"));
        Matrix4f rotation = element.has("rotation") ? rotation(GsonHelper.getAsJsonObject(element, "rotation")) : new Matrix4f();
        for (Map.Entry<String, JsonElement> entry : GsonHelper.getAsJsonObject(element, "faces", new JsonObject()).entrySet()) {
            Direction side = Direction.byName(entry.getKey());
            JsonObject face = entry.getValue().getAsJsonObject();
            String texture = side == null ? null : texture(textures, GsonHelper.getAsString(face, "texture", "#missing"));
            if (texture == null) {
                continue;
            }
            float[] uv = face.has("uv") ? floats(face.get("uv"), 4) : defaultUv(side, from, to);
            Vector3f[] corners = corners(side, from, to);
            float[] us = new float[4];
            float[] vs = new float[4];
            int shift = GsonHelper.getAsInt(face, "rotation", 0) / 90;
            for (int i = 0; i < 4; i++) {
                rotation.transformPosition(corners[i]).div(16.0F);
                int corner = Math.floorMod(i + shift, 4);
                us[i] = (corner < 2 ? uv[0] : uv[2]) / 16.0F;
                vs[i] = (corner == 0 || corner == 3 ? uv[1] : uv[3]) / 16.0F;
            }
            Vector3f normal = rotation.transformDirection(new Vector3f(side.getStepX(), side.getStepY(), side.getStepZ())).normalize();
            faces.add(new Face(texture, corners, us, vs, normal));
        }
    }

    private static Matrix4f rotation(JsonObject json) {
        Vector3f origin = json.has("origin") ? vector(json.get("origin")) : new Vector3f(8.0F);
        float angle = GsonHelper.getAsFloat(json, "angle", 0.0F);
        String name = GsonHelper.getAsString(json, "axis", "y");
        Axis axis = switch (name) {
            case "x" -> Axis.XP;
            case "z" -> Axis.ZP;
            default -> Axis.YP;
        };
        Matrix4f matrix = new Matrix4f().translate(origin).rotate(axis.rotationDegrees(angle));
        if (GsonHelper.getAsBoolean(json, "rescale", false)) {
            float grow = 1.0F / Mth.cos(Math.abs(angle) * Mth.DEG_TO_RAD);
            matrix.scale(name.equals("x") ? 1.0F : grow, name.equals("y") ? 1.0F : grow, name.equals("z") ? 1.0F : grow);
        }
        return matrix.translate(origin.negate(new Vector3f()));
    }

    /** Upper left, lower left, lower right and upper right, as seen from outside. */
    private static Vector3f[] corners(Direction side, Vector3f a, Vector3f b) {
        return switch (side) {
            case UP -> square(a.x, b.y, a.z, a.x, b.y, b.z, b.x, b.y, b.z, b.x, b.y, a.z);
            case DOWN -> square(a.x, a.y, b.z, a.x, a.y, a.z, b.x, a.y, a.z, b.x, a.y, b.z);
            case NORTH -> square(b.x, b.y, a.z, b.x, a.y, a.z, a.x, a.y, a.z, a.x, b.y, a.z);
            case SOUTH -> square(a.x, b.y, b.z, a.x, a.y, b.z, b.x, a.y, b.z, b.x, b.y, b.z);
            case WEST -> square(a.x, b.y, a.z, a.x, a.y, a.z, a.x, a.y, b.z, a.x, b.y, b.z);
            case EAST -> square(b.x, b.y, b.z, b.x, a.y, b.z, b.x, a.y, a.z, b.x, b.y, a.z);
        };
    }

    private static Vector3f[] square(float... at) {
        Vector3f[] corners = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            corners[i] = new Vector3f(at[3 * i], at[3 * i + 1], at[3 * i + 2]);
        }
        return corners;
    }

    private static float[] defaultUv(Direction side, Vector3f a, Vector3f b) {
        return switch (side) {
            case UP -> new float[] {a.x, a.z, b.x, b.z};
            case DOWN -> new float[] {a.x, 16.0F - b.z, b.x, 16.0F - a.z};
            case NORTH -> new float[] {16.0F - b.x, 16.0F - b.y, 16.0F - a.x, 16.0F - a.y};
            case SOUTH -> new float[] {a.x, 16.0F - b.y, b.x, 16.0F - a.y};
            case WEST -> new float[] {a.z, 16.0F - b.y, b.z, 16.0F - a.y};
            case EAST -> new float[] {16.0F - b.z, 16.0F - b.y, 16.0F - a.z, 16.0F - a.y};
        };
    }

    private static Vector3f vector(JsonElement json) {
        float[] values = floats(json, 3);
        return new Vector3f(values[0], values[1], values[2]);
    }

    private static float[] floats(JsonElement json, int count) {
        if (json == null || !json.isJsonArray() || json.getAsJsonArray().size() != count) {
            throw new JsonParseException("Expected " + count + " numbers, found " + json);
        }
        float[] values = new float[count];
        for (int i = 0; i < count; i++) {
            values[i] = json.getAsJsonArray().get(i).getAsFloat();
        }
        return values;
    }

    /** Whether most of the lower part is filled, so that it feels like something to walk into: a table, but no arch. */
    boolean isSolid() {
        int columns = Mth.clamp(Math.round(width * 16.0F), 1, Piece.MAX_SIZE);
        int rows = Mth.clamp(Math.round(depth * 16.0F), 1, Piece.MAX_SIZE);
        boolean[] filled = new boolean[columns * rows];
        for (Face face : faces) {
            if (Math.abs(face.normal.y) < 0.5F) {
                continue;
            }
            Vector3f min = new Vector3f(face.corners[0]);
            Vector3f max = new Vector3f(face.corners[0]);
            for (Vector3f corner : face.corners) {
                min.min(corner);
                max.max(corner);
            }
            if (min.y > 1.3F) {
                continue;
            }
            for (int x = Math.max(0, Math.round((min.x + width / 2.0F) * 16.0F)); x < Math.min(columns, Math.round((max.x + width / 2.0F) * 16.0F)); x++) {
                for (int z = Math.max(0, Math.round((min.z + depth / 2.0F) * 16.0F)); z < Math.min(rows, Math.round((max.z + depth / 2.0F) * 16.0F)); z++) {
                    filled[x * rows + z] = true;
                }
            }
        }
        int count = 0;
        for (boolean one : filled) {
            count += one ? 1 : 0;
        }
        return count * 2 > filled.length;
    }
}
