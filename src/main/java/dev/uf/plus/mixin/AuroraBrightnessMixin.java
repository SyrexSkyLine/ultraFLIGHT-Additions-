package dev.uf.plus.mixin;

import dev.uf.plus.SkyBrightness;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** "Auroras" slider: scales the alpha of every aurora vertex. */
@Mixin(targets = "dev.spacemakers.ultraflight.client.AuroraClient", remap = false)
public class AuroraBrightnessMixin {
    @ModifyArg(method = "vertex", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;setColor(I)Lcom/mojang/blaze3d/vertex/VertexConsumer;"), index = 0)
    private static int ufplus$aurora(int argb) { return SkyBrightness.alpha(argb, SkyBrightness.aurora()); }
}
