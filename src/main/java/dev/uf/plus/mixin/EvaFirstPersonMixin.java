package dev.uf.plus.mixin;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Disables ultraFLIGHT's EVA first-person camera roll/tilt, head-yaw limit,
 * and EVA tick alignment while in creative mode.
 */
@Mixin(targets = "dev.spacemakers.ultraflight.client.EvaFirstPerson", remap = false)
public class EvaFirstPersonMixin {
    private static boolean ufplus$isCreative() {
        var p = Minecraft.getInstance().player;
        return p != null && p.isCreative();
    }

    @Inject(method = "active", at = @At("HEAD"), cancellable = true)
    private static void ufplus$noEvaCamera(CallbackInfoReturnable<Boolean> cir) {
        if (ufplus$isCreative()) cir.setReturnValue(false);
    }

    @Inject(method = "limitedYaw", at = @At("HEAD"), cancellable = true)
    private static void ufplus$noYawLimit(float before, float current, CallbackInfoReturnable<Float> cir) {
        if (ufplus$isCreative()) cir.setReturnValue(current);
    }

    @Inject(method = "lambda$register$0", at = @At("HEAD"), cancellable = true)
    private static void ufplus$noEvaTick(ClientTickEvent.Post e, CallbackInfo ci) {
        if (ufplus$isCreative()) ci.cancel();
    }
}
