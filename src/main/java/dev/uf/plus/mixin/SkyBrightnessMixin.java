package dev.uf.plus.mixin;

import dev.uf.plus.SkyBrightness;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Planet and star-of-the-system brightness inside ultraFLIGHT's CelestialSkyRenderer (sliders: Planet light, Self-luminosity). */
@Mixin(targets = "dev.spacemakers.ultraflight.client.CelestialSkyRenderer", remap = false)
public class SkyBrightnessMixin {
    // ---- planets: tint colour of every planet / moon disc (drawOrDefer is only used for non-star bodies). Dims only.
    @ModifyVariable(method = "drawOrDefer", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static int ufplus$planetR(int v) { return SkyBrightness.ch(v, SkyBrightness.planetDim()); }
    @ModifyVariable(method = "drawOrDefer", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private static int ufplus$planetG(int v) { return SkyBrightness.ch(v, SkyBrightness.planetDim()); }
    @ModifyVariable(method = "drawOrDefer", at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private static int ufplus$planetB(int v) { return SkyBrightness.ch(v, SkyBrightness.planetDim()); }

    // ---- planets drawn as a surface picture (Moon, planets with surfaces): display gain, this one goes above 255
    @Inject(method = "moonDisplayGain", at = @At("RETURN"), cancellable = true)
    private static void ufplus$pictureGain(CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(cir.getReturnValueD() * SkyBrightness.planetBoost());
    }

    // ---- stars of the system (Sun and the other catalogue stars): glare strength and disc opacity, each scaled once
    @Inject(method = "spaceGlareBrightness", at = @At("RETURN"), cancellable = true)
    private static void ufplus$glare(double a, double b, double c, CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(cir.getReturnValueD() * SkyBrightness.starGlare());
    }

    @ModifyArg(method = "drawStar", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderColor(FFFF)V", ordinal = 0), index = 3)
    private static float ufplus$starAlpha(float alpha) { return (float) (alpha * SkyBrightness.starDisc()); }
}
