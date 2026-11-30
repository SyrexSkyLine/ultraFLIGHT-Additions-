package dev.uf.plus.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Disables ultraFLIGHT's EVA floating/ragdoll pose while in creative mode. */
@Mixin(targets = "dev.spacemakers.ultraflight.client.FloatPose", remap = false)
public class FloatPoseMixin {
    @Inject(method = "out", at = @At("HEAD"), cancellable = true)
    private static void ufplus$noCreativeRagdoll(LivingEntity entity, Vector3f push, CallbackInfoReturnable<Float> cir) {
        if (entity instanceof Player p && p.isCreative()) {
            cir.setReturnValue(0f);
        }
    }
}
