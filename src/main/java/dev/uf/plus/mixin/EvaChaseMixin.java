package dev.uf.plus.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Disables ultraFLIGHT's EVA third-person chase camera roll/tilt in creative mode. */
@Mixin(targets = "dev.spacemakers.ultraflight.client.EvaChase", remap = false)
public class EvaChaseMixin {
    @Inject(method = "active", at = @At("HEAD"), cancellable = true)
    private static void ufplus$noEvaChase(CallbackInfoReturnable<Boolean> cir) {
        var p = Minecraft.getInstance().player;
        if (p != null && p.isCreative()) cir.setReturnValue(false);
    }
}
