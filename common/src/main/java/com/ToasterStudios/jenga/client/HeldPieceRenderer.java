package com.ToasterStudios.jenga.client;

import com.ToasterStudios.jenga.JengaDragHandler;
import com.ToasterStudios.jenga.network.HeldPiecePayload;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Draws the piece the local player is holding exactly at the crosshair, every
 * frame.
 *
 * <p>The server owns the piece and moves it once per tick. Sable then shows
 * those moves about 2.5 ticks late, because it buffers them to keep physics
 * smooth. The camera has no such delay, so a held piece visibly trailed behind
 * the view. The held piece's target depends only on the player's own view, so
 * the client can work it out itself: same formula as the server
 * ({@link JengaDragHandler#holdPosition}), but with this frame's camera.
 *
 * <p>Only the drawn pose changes (and the crosshair pick, which uses it).
 * Physics, collisions and everyone else's view still come from the server.
 * Grabbing and releasing blend between the two poses so nothing jumps.
 */
@Environment(EnvType.CLIENT)
public final class HeldPieceRenderer {

    /** Moving from where the piece was to the crosshair, and easing scroll steps. */
    private static final double GRAB_SECONDS = 0.12;
    /** Longer than Sable's display delay, so the server's pose has caught up by the end. */
    private static final double RELEASE_SECONDS = 0.25;

    private static final Map<UUID, Held> HELD = new ConcurrentHashMap<>();

    /** Same smoothing the vanilla camera applies to eye height, so sneaking doesn't jolt the piece. */
    private static float eyeHeight;
    private static float lastEyeHeight;

    /** Set while working out a pose: standing on the held piece would otherwise recurse. */
    private static boolean computing = false;

    private static final class Held {
        final Eased distance;
        final Eased rotationDeg;
        /** 0 = where Sable shows the piece, 1 = at the crosshair. */
        final Eased weight = new Eased(0.0);
        boolean released = false;

        /** Where the piece was last held; frozen on release. */
        final Vector3d holdPos = new Vector3d();
        final Quaterniond holdRot = new Quaterniond();
        boolean hasHoldPose = false;

        final Pose3d pose = new Pose3d();
        final BoundingBox3d bounds = new BoundingBox3d();
        final Matrix4d boundsTransform = new Matrix4d();

        Held(double distance, double rotationDeg) {
            this.distance = new Eased(distance);
            this.rotationDeg = new Eased(rotationDeg);
        }
    }

    /** A value that glides to each new target over a fixed time. */
    private static final class Eased {
        private double from;
        private double to;
        private long startNanos;
        private double seconds;

        Eased(double value) {
            this.from = this.to = value;
            this.startNanos = System.nanoTime();
            this.seconds = GRAB_SECONDS;
        }

        void glideTo(double target, double seconds) {
            if (target == this.to) return;
            this.from = get();
            this.to = target;
            this.startNanos = System.nanoTime();
            this.seconds = seconds;
        }

        double get() {
            double t = MathHelper.clamp((System.nanoTime() - this.startNanos) / 1.0e9 / this.seconds, 0.0, 1.0);
            return MathHelper.lerp(t * t * (3.0 - 2.0 * t), this.from, this.to);
        }
    }

    /** The server says we grabbed, adjusted or released a piece. */
    public static void onPayload(HeldPiecePayload payload) {
        Held held = HELD.get(payload.pieceId());
        if (!payload.held()) {
            if (held != null) {
                held.released = true;
                held.weight.glideTo(0.0, RELEASE_SECONDS);
            }
            return;
        }
        if (held == null) {
            held = new Held(payload.distance(), payload.rotationDeg());
            HELD.put(payload.pieceId(), held);
        }
        stopRiding(payload.pieceId());
        held.released = false;
        held.weight.glideTo(1.0, GRAB_SECONDS);
        held.distance.glideTo(payload.distance(), GRAB_SECONDS);
        held.rotationDeg.glideTo(payload.rotationDeg(), GRAB_SECONDS);
    }

    /** Grabbing the piece you stand on: step off it, or it would carry you while it follows you. */
    private static void stopRiding(UUID pieceId) {
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (player == null) return;
        for (Entity entity = player; entity != null; entity = entity.getVehicle()) {
            SubLevel riding = Sable.HELPER.getTrackingSubLevel(entity);
            if (riding != null && pieceId.equals(riding.getUniqueId())) {
                ((EntityMovementExtension) entity).sable$setTrackingSubLevel(null);
            }
        }
    }

    /**
     * Whether the local player holds this piece ({@code null} = any) and
     * {@code entity} is them or their vehicle. Still true for the moment after
     * release while the piece settles into Sable's pose.
     */
    public static boolean isHolding(Entity entity, UUID pieceId) {
        if (HELD.isEmpty() || (pieceId != null && !HELD.containsKey(pieceId))) return false;
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        return player != null && (entity == player || entity.hasPassengerDeep(player));
    }

    public static void onClientTickEnd() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null) {
            HELD.clear();
            return;
        }
        lastEyeHeight = eyeHeight;
        eyeHeight += (mc.player.getStandingEyeHeight() - eyeHeight) * 0.5F;
        HELD.values().removeIf(held -> held.released && held.weight.get() <= 0.0);
    }

    /** The pose to draw this sub-level at, or null to let Sable decide. */
    public static Pose3dc renderPose(ClientSubLevel subLevel, float tickDelta) {
        if (HELD.isEmpty() || computing) return null;
        Held held = HELD.get(subLevel.getUniqueId());
        if (held == null) return null;
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (player == null) return null;

        if (!held.released) {
            computing = true;
            try {
                // Sable's version of the eye position also handles riding on a sub-level.
                Vec3d eye = Sable.HELPER.getEyePositionInterpolated(player, tickDelta)
                    .add(0.0, MathHelper.lerp(tickDelta, lastEyeHeight, eyeHeight) - player.getStandingEyeHeight(), 0.0);
                JengaDragHandler.holdPosition(eye, player.getRotationVec(tickDelta), held.distance.get(), held.holdPos);
                JengaDragHandler.holdOrientation(held.rotationDeg.get(), held.holdRot);
                held.hasHoldPose = true;
            } finally {
                computing = false;
            }
        }

        // Same interpolation Sable does for every other sub-level.
        Pose3dc target = subLevel.logicalPose();
        Pose3d pose = held.pose.set(subLevel.lastPose());
        pose.position().lerp(target.position(), tickDelta);
        pose.orientation().slerp(target.orientation(), tickDelta);
        pose.rotationPoint().lerp(target.rotationPoint(), tickDelta);
        pose.scale().lerp(target.scale(), tickDelta);

        if (held.hasHoldPose) {
            double weight = held.weight.get();
            pose.position().lerp(held.holdPos, weight);
            pose.orientation().slerp(held.holdRot, weight);
        }
        return pose;
    }

    /**
     * Bounds covering both where Sable thinks the piece is and where it is
     * drawn. Sable skips sub-levels outside the crosshair ray by these bounds,
     * so without this a fast-moving held piece couldn't be clicked to release.
     */
    public static BoundingBox3dc bounds(ClientSubLevel subLevel, BoundingBox3dc original) {
        if (HELD.isEmpty() || computing) return original;
        Held held = HELD.get(subLevel.getUniqueId());
        BoundingBox3ic plot = subLevel.getPlot().getBoundingBox();
        if (held == null || plot == null) return original;
        Pose3dc pose = renderPose(subLevel, MinecraftClient.getInstance().getRenderTickCounter().getTickDelta(true));
        if (pose == null) return original;
        held.bounds.set(plot.minX(), plot.minY(), plot.minZ(), plot.maxX() + 1.0, plot.maxY() + 1.0, plot.maxZ() + 1.0);
        held.bounds.transform(pose, held.boundsTransform, held.bounds);
        return held.bounds.expandTo(original, held.bounds);
    }

    private HeldPieceRenderer() {}
}
