package dev.uf.plus.mixin;

import dev.uf.plus.Taa;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * TAA: sub-pixel jitter of the world projection. The first-person hand is drawn AFTER the TAA resolve, so it must stay un-jittered
 * (otherwise it would shimmer): getProjectionMatrix() is skipped while renderItemInHand runs, and a projection matrix that is passed
 * INTO renderItemInHand gets the jitter taken out again. Both injections are require=0-safe (defaultRequire is 0 in ufplus.mixins.json):
 * if a name does not match your mappings the game still starts, only the hand would shake while TAA is on.
 */
@Mixin(net.minecraft.client.renderer.GameRenderer.class)
public class GameRendererJitterMixin {
    @Unique private static boolean ufplus$inHand;

    @Inject(method = "renderItemInHand", at = @At("HEAD"))
    private void ufplus$handIn(CallbackInfo ci) { ufplus$inHand = true; }

    @Inject(method = "renderItemInHand", at = @At("RETURN"))
    private void ufplus$handOut(CallbackInfo ci) { ufplus$inHand = false; }

    @ModifyVariable(method = "renderItemInHand", at = @At("HEAD"), argsOnly = true, require = 0)
    private Matrix4f ufplus$unjitterHand(Matrix4f m) {
        return Taa.jitterOn() ? new Matrix4f().translation(-Taa.jx, -Taa.jy, 0f).mul(m) : m;
    }

    @Inject(method = "getProjectionMatrix", at = @At("RETURN"), cancellable = true, require = 0)
    private void ufplus$jitter(double fov, CallbackInfoReturnable<Matrix4f> cir) {
        if (ufplus$inHand || !Taa.jitterOn()) return;
        cir.setReturnValue(new Matrix4f().translation(Taa.jx, Taa.jy, 0f).mul(cir.getReturnValue()));
    }
}
