package de.rehleiin.furniture.client;

import com.mojang.blaze3d.platform.InputConstants;
import de.rehleiin.furniture.CozyFurniture;
import de.rehleiin.furniture.NudgePayload;
import de.rehleiin.furniture.PieceEntity;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.EntityHitResult;
import org.jspecify.annotations.Nullable;

/** Moves the piece the player looks at pixel by pixel, for everything that does not fit by itself. */
final class Nudger {
    /** A key that is held down starts to repeat after this many ticks. */
    private static final int DELAY = 6;
    /** The same piece stays the one to move for this long, even if it moves out of sight. */
    private static final int MEMORY = 40;
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(CozyFurniture.id("main"));
    private static final KeyMapping AWAY = key("away", InputConstants.KEY_UP);
    private static final KeyMapping CLOSER = key("closer", InputConstants.KEY_DOWN);
    private static final KeyMapping LEFT = key("left", InputConstants.KEY_LEFT);
    private static final KeyMapping RIGHT = key("right", InputConstants.KEY_RIGHT);
    private static final KeyMapping UP = key("up", InputConstants.KEY_PAGEUP);
    private static final KeyMapping DOWN = key("down", InputConstants.KEY_PAGEDOWN);

    private static @Nullable PieceEntity last;
    private static int idle;
    private static int held;

    private Nudger() {
    }

    private static KeyMapping key(String name, int key) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping("key." + CozyFurniture.MOD_ID + "." + name, key, CATEGORY));
    }

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(Nudger::tick);
    }

    /** 1 or -1, also if the key was only down between two ticks. */
    private static int way(KeyMapping plus, KeyMapping minus) {
        return (isPressed(plus) ? 1 : 0) - (isPressed(minus) ? 1 : 0);
    }

    private static boolean isPressed(KeyMapping key) {
        boolean clicked = false;
        while (key.consumeClick()) {
            clicked = true;
        }
        return clicked || key.isDown();
    }

    private static void tick(Minecraft minecraft) {
        int away = way(AWAY, CLOSER);
        int right = way(RIGHT, LEFT);
        int up = way(UP, DOWN);
        if (minecraft.player == null || away == 0 && right == 0 && up == 0) {
            held = 0;
            if (++idle > MEMORY || minecraft.player == null) {
                last = null;
            }
            return;
        }
        boolean moves = held == 0 || held > DELAY && held % 2 == 0;
        held++;
        if (last == null || last.isRemoved()) {
            last = minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof PieceEntity piece ? piece : null;
        }
        idle = 0;
        if (moves && last != null) {
            Direction forward = minecraft.player.getDirection();
            Direction side = forward.getClockWise();
            ClientPlayNetworking.send(new NudgePayload(last.getId(), forward.getStepX() * away + side.getStepX() * right, up,
                    forward.getStepZ() * away + side.getStepZ() * right));
        }
    }
}
