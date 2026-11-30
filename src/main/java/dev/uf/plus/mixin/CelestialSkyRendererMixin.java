package dev.uf.plus.mixin;

import dev.spacemakers.ultraflight.physics.SkyBodies;
import dev.uf.plus.ShadowData;
import dev.uf.plus.UfPlus;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * SpaceEngine-style minimum apparent angular size for distant planets/moons in CelestialSkyRenderer.drawBody.
 * When far away, planets stay visible as spheres/discs; as you approach and true angular radius exceeds
 * the minimum, they seamlessly transition to their true physical size.
 *
 * Also feeds the planet-shadow system: every body's position in the sky is reported to ShadowData each frame.
 */
@Mixin(targets = "dev.spacemakers.ultraflight.client.CelestialSkyRenderer", remap = false)
public class CelestialSkyRendererMixin {
    @Unique
    private static boolean ufplus$inDrawBody;

    @Inject(method = "drawBody", at = @At("HEAD"))
    private static void ufplus$enterDrawBody(CallbackInfo ci) {
        ufplus$inDrawBody = true;
    }

    @Inject(method = "drawBody", at = @At("RETURN"))
    private static void ufplus$exitDrawBody(CallbackInfo ci) {
        ufplus$inDrawBody = false;
    }

    @Inject(method = "apparentAngularRadiusAtTime", at = @At("RETURN"), cancellable = true)
    private static void ufplus$boostDistantPlanet(String observerId, SkyBodies.Appearance app, double t, CallbackInfoReturnable<Double> cir) {
        if (!ufplus$inDrawBody || !UfPlus.distantPlanetScaleOn()) return;
        double trueRad = cir.getReturnValueD();
        double minRad = Math.toRadians(0.25 * UfPlus.distantPlanetSize());
        if (trueRad < minRad) {
            cir.setReturnValue(Math.min(Math.toRadians(40.0), minRad));
        }
    }

    // ---- planet shadows -------------------------------------------------------------------------------------------
    /** New sky frame: remember the sky model-view matrix so body directions can be turned into view space. */
    @Inject(method = "render", at = @At("HEAD"))
    private static void ufplus$shadowFrame(Matrix4f skyMatrix, CallbackInfo ci) {
        ShadowData.beginSky(skyMatrix);
    }

    /** Every body's Appearance (direction, distance, true angular radius) passes through here. */
    @Inject(method = "appearanceOf", at = @At("RETURN"))
    private static void ufplus$shadowBody(CallbackInfoReturnable<SkyBodies.Appearance> cir) {
        ShadowData.note(cir.getReturnValue());
    }
}
