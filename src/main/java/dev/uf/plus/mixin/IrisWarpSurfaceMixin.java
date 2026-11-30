package dev.uf.plus.mixin;

import dev.uf.plus.IrisSpaceUniform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ITT's opaque basic pass turns the translucent hull streaks into polygons. */
@Mixin(targets = "dev.spacemakers.ultraflight.client.WarpSurfaceFlow", remap = false)
public class IrisWarpSurfaceMixin {
    @Inject(method = "draw", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ufplus$skipBrokenStreaks(CallbackInfo ci) {
        if (IrisSpaceUniform.shadersActive() && IrisSpaceUniform.space() != 0) ci.cancel();
    }
}
