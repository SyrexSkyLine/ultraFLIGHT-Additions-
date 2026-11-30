package dev.uf.plus.mixin;

import dev.uf.plus.IrisSpaceUniform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The chase-camera variant uses the same incompatible translucent pass. */
@Mixin(targets = "dev.spacemakers.ultraflight.client.WarpHullFlow", remap = false)
public class IrisWarpHullMixin {
    @Inject(method = "draw", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ufplus$skipBrokenStreaks(CallbackInfo ci) {
        if (IrisSpaceUniform.shadersActive() && IrisSpaceUniform.space() != 0) ci.cancel();
    }
}
