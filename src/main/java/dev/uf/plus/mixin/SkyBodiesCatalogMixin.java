package dev.uf.plus.mixin;

import dev.uf.plus.BodyCatalog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Grabs ultraFLIGHT's CelestialBodyCatalog (the first argument of every SkyBodies.appearanceOf overload) so the Planet info page can list the
 * bodies of whatever system the player is in, procedurally generated ones included. Three overloads, all require = 0: whichever the sky renderer
 * uses is enough, the others simply never match.
 */
@Mixin(targets = "dev.spacemakers.ultraflight.physics.SkyBodies", remap = false)
public class SkyBodiesCatalogMixin {
    @Inject(method = "appearanceOf(Ldev/spacemakers/ultraflight/body/CelestialBodyCatalog;Ljava/lang/String;Ljava/lang/String;D)Ldev/spacemakers/ultraflight/physics/SkyBodies$Appearance;",
        at = @At("HEAD"), require = 0)
    private static void ufplus$cat4(@Coerce Object catalog, String a, String b, double t, CallbackInfoReturnable<Object> cir) { BodyCatalog.offer(catalog); }

    @Inject(method = "appearanceOf(Ldev/spacemakers/ultraflight/body/CelestialBodyCatalog;Ljava/lang/String;Ljava/lang/String;DLdev/spacemakers/ultraflight/math/Vector3d;)Ldev/spacemakers/ultraflight/physics/SkyBodies$Appearance;",
        at = @At("HEAD"), require = 0)
    private static void ufplus$cat5(@Coerce Object catalog, String a, String b, double t, @Coerce Object v, CallbackInfoReturnable<Object> cir) { BodyCatalog.offer(catalog); }

    @Inject(method = "appearanceOf(Ldev/spacemakers/ultraflight/body/CelestialBodyCatalog;Ljava/lang/String;Ljava/lang/String;DLdev/spacemakers/ultraflight/math/Vector3d;Z)Ldev/spacemakers/ultraflight/physics/SkyBodies$Appearance;",
        at = @At("HEAD"), require = 0)
    private static void ufplus$cat6(@Coerce Object catalog, String a, String b, double t, @Coerce Object v, boolean f, CallbackInfoReturnable<Object> cir) { BodyCatalog.offer(catalog); }
}
