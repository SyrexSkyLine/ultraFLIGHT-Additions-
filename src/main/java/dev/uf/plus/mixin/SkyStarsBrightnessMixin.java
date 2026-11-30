package dev.uf.plus.mixin;

import dev.uf.plus.SkyBrightness;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Background stars (per-star brightness = limiting magnitude shift) and the Milky Way / galaxies / nebulae backdrop. */
@Mixin(targets = "dev.spacemakers.ultraflight.client.SkyStars", remap = false)
public class SkyStarsBrightnessMixin {
    @Shadow @Final private static int[] BRIGHTNESS;

    /** The installed star field (Gaia) hands out one brightness per star (3..255); return a scaled copy. */
    @Redirect(method = "renderField", at = @At(value = "INVOKE", target = "Ldev/spacemakers/ultraflight/client/SkyStars$Field;brightness()[I"))
    private static int[] ufplus$starBrightness(@Coerce Object field) { return SkyBrightness.fieldBrightness(field); }

    /** Fallback path: no star field installed, the built-in 1800 stars are used. */
    @Redirect(method = "renderField", at = @At(value = "FIELD", opcode = 178 /* GETSTATIC */, target = "Ldev/spacemakers/ultraflight/client/SkyStars;BRIGHTNESS:[I"))
    private static int[] ufplus$builtInBrightness() { return SkyBrightness.stars(BRIGHTNESS); }

    /** Backdrop strength (second argument = the sky visibility factor). */
    @ModifyArg(method = "renderField", at = @At(value = "INVOKE", target = "Ldev/spacemakers/ultraflight/client/SkyStars$Field;renderBackdrop(Lorg/joml/Matrix4f;D)V"), index = 1)
    private static double ufplus$backdrop(double visibility) { return visibility * SkyBrightness.backdrop(); }

    /** Same for the fallback path (no star field installed). */
    @ModifyArg(method = "renderField", at = @At(value = "INVOKE", target = "Ldev/spacemakers/ultraflight/client/MilkyWay;render(Lorg/joml/Matrix4f;D)V"), index = 1)
    private static double ufplus$milkyWay(double visibility) { return visibility * SkyBrightness.backdrop(); }
}
