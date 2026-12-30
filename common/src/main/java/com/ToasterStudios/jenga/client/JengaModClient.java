package com.ToasterStudios.jenga.client;

import com.ToasterStudios.jenga.config.JengaConfig;
import com.ToasterStudios.jenga.network.ModifierKeyPayload;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/**
 * Loader-independent client logic. Each loader's client entry point calls
 * {@link #init()}, registers {@link #createDistanceModifierKey()} with its
 * keybind API, and calls {@link #onClientTickEnd()} at the end of every
 * client tick.
 *
 * <p>The "Drag Distance Modifier" keybind (default {@code LEFT_CTRL},
 * rebindable in vanilla Controls) is polled every client tick and any change
 * is shipped up to the server as a {@link ModifierKeyPayload}. Server uses that
 * state in {@code ScrollMixin} to branch scroll behaviour between yaw and
 * distance.
 */
@Environment(EnvType.CLIENT)
public final class JengaModClient {

    public static KeyBinding distanceModifierKey;

    private static boolean lastState = false;

    public static void init() {
        // Idempotent: if main entrypoint already loaded the config, this is a no-op.
        // Ensures the screen can read the block list even before the integrated
        // server boots (e.g. from the title-screen Options button).
        JengaConfig.load();
    }

    /** Creates the keybind once; the loader registers the returned object. */
    public static KeyBinding createDistanceModifierKey() {
        if (distanceModifierKey == null) {
            distanceModifierKey = new KeyBinding(
                "key.jengamod.distance_modifier",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_LEFT_CONTROL,
                "category.jengamod.general"
            );
        }
        return distanceModifierKey;
    }

    /**
     * Poll keybind each tick. We can't use a mixin reliably for non-tap
     * keys (KeyBinding only fires wasPressed events, not held-state
     * edges), so we just diff against last frame and send on change.
     */
    public static void onClientTickEnd() {
        HeldPieceRenderer.onClientTickEnd();
        if (distanceModifierKey == null) return;
        boolean held = distanceModifierKey.isPressed();
        if (held != lastState) {
            lastState = held;
            if (JengaClientNetworking.canSend(ModifierKeyPayload.ID)) {
                JengaClientNetworking.send(new ModifierKeyPayload(held));
            }
        }
    }

    private JengaModClient() {}
}
