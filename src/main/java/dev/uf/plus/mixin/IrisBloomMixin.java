package dev.uf.plus.mixin;

import dev.uf.plus.IrisSpaceUniform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Avoid applying the addon bloom on top of an active shader pack. */
@Mixin(targets = "dev.uf.plus.UfPlus", remap = false)
public class IrisBloomMixin {
    @Shadow private static boolean bloomOn;

    @Redirect(method = "postPass", at = @At(value = "FIELD", opcode = 178,
        target = "Ldev/uf/plus/UfPlus;bloomOn:Z"), require = 0)
    private static boolean ufplus$shaderPackBloom() {
        return bloomOn && !IrisSpaceUniform.shadersActive();
    }
}
