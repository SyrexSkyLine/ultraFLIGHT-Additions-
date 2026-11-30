package dev.uf.plus.mixin;

import dev.uf.plus.StarColours;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Background star colours: Field.colours() is replaced by a tinted copy (blue / yellow / orange mix). The field's own array is never touched. */
@Mixin(targets = "dev.spacemakers.ultraflight.client.SkyStars", remap = false)
public class SkyStarsColourMixin {
    @Redirect(method = "renderField", require = 0, at = @At(value = "INVOKE", target = "Ldev/spacemakers/ultraflight/client/SkyStars$Field;colours()[I"))
    private static int[] ufplus$colours(@Coerce Object field) { return StarColours.fieldColours(field); }
}
