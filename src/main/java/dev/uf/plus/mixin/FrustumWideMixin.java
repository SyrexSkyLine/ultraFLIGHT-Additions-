package dev.uf.plus.mixin;

import dev.uf.plus.CsmAccess;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * CSM fix for "shadows go crazy when I turn my back to the star": vanilla only keeps chunk sections that are inside the CAMERA frustum,
 * and the shadow pass re-draws exactly that list. Everything behind the player (the wall / door that shades what is in front) was missing.
 * While the cascaded shadow map is on, sections within the shadow distance are reported as visible, so they stay in the list.
 */
@Mixin(Frustum.class)
public class FrustumWideMixin {
    @Inject(method = "isVisible(Lnet/minecraft/world/phys/AABB;)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void ufplus$keepBehind(AABB b, CallbackInfoReturnable<Boolean> cir) {
        if (CsmAccess.wideKeep((b.minX + b.maxX) * 0.5, (b.minY + b.maxY) * 0.5, (b.minZ + b.maxZ) * 0.5)) cir.setReturnValue(true);
    }
}
