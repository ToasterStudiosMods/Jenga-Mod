package com.ToasterStudios.jenga.mixin;

import com.ToasterStudios.jenga.JengaDragHandler;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.entity_collision.SubLevelEntityCollision;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.List;

/**
 * Stops a held piece from colliding with the player holding it.
 *
 * <p>Sable carries whatever touches a sub-level along with it. A held piece
 * follows its holder, so if its end swung into them the two dragged each other
 * across the world. Everyone else still collides with the piece as normal.
 */
@Mixin(value = SubLevelEntityCollision.class, remap = false)
public class SubLevelEntityCollisionMixin {

    @ModifyExpressionValue(method = "collide", at = @At(value = "INVOKE",
        target = "Ldev/ryanhcode/sable/ActiveSableCompanion;getAllIntersecting"))
    private static Iterable<SubLevel> jengamod$skipOwnHeldPiece(Iterable<SubLevel> original,
                                                                @Local(argsOnly = true) Entity entity) {
        if (!JengaDragHandler.isHolding(entity)) return original;
        List<SubLevel> others = new ArrayList<>();
        for (SubLevel subLevel : original) {
            if (!JengaDragHandler.isHolding(entity, subLevel.getUniqueId())) others.add(subLevel);
        }
        return others;
    }
}
