package dev.uf.plus.mixin;

import dev.uf.plus.CsmAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Same as FrustumWideMixin, for Sodium 0.6.x (its own viewport test). Harmless no-op when Sodium is absent or the signature differs (require = 0). */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.viewport.Viewport", remap = false)
public class SodiumViewportMixin {
    @Inject(method = "isBoxVisible(DDDFFF)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void ufplus$keepBehind(double x, double y, double z, float sx, float sy, float sz, CallbackInfoReturnable<Boolean> cir) {
        if (CsmAccess.wideKeep(x, y, z)) cir.setReturnValue(true);
    }
}
