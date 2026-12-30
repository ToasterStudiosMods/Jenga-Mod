package com.ToasterStudios.jenga.mixin.client;

import com.ToasterStudios.jenga.client.HeldPieceRenderer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets {@link HeldPieceRenderer} choose where the piece in the player's hand is drawn. */
@Environment(EnvType.CLIENT)
@Mixin(value = ClientSubLevel.class, remap = false)
public class ClientSubLevelMixin {

    // Both overloads: HEAD skips Sable's per-frame cache, which can hold a pose
    // worked out before this frame's mouse movement was applied.

    @Inject(method = "renderPose(F)Ldev/ryanhcode/sable/companion/math/Pose3dc;", at = @At("HEAD"), cancellable = true)
    private void jengamod$heldPose(float tickDelta, CallbackInfoReturnable<Pose3dc> cir) {
        Pose3dc pose = HeldPieceRenderer.renderPose((ClientSubLevel) (Object) this, tickDelta);
        if (pose != null) cir.setReturnValue(pose);
    }

    @Inject(method = "renderPose()Ldev/ryanhcode/sable/companion/math/Pose3dc;", at = @At("HEAD"), cancellable = true)
    private void jengamod$heldPoseNow(CallbackInfoReturnable<Pose3dc> cir) {
        float tickDelta = MinecraftClient.getInstance().getRenderTickCounter().getTickDelta(true);
        Pose3dc pose = HeldPieceRenderer.renderPose((ClientSubLevel) (Object) this, tickDelta);
        if (pose != null) cir.setReturnValue(pose);
    }

    @Inject(method = "boundingBox()Ldev/ryanhcode/sable/companion/math/BoundingBox3dc;", at = @At("RETURN"), cancellable = true)
    private void jengamod$heldBounds(CallbackInfoReturnable<BoundingBox3dc> cir) {
        BoundingBox3dc original = cir.getReturnValue();
        BoundingBox3dc bounds = HeldPieceRenderer.bounds((ClientSubLevel) (Object) this, original);
        if (bounds != original) cir.setReturnValue(bounds);
    }
}
