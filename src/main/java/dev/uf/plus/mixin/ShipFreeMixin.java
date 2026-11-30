package dev.uf.plus.mixin;

import dev.uf.plus.PhysicsFlags;
import dev.uf.plus.ShipFree;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ship free mode: after ExplorerDrive.step() builds its Flight, the velocity/position are replaced by "nose direction x wheel speed". COMMON mixin list. */
@Mixin(targets = "dev.spacemakers.ultraflight.explorer.ExplorerDrive", remap = false)
public class ShipFreeMixin {
    @Inject(method = "step", at = @At("RETURN"), cancellable = true, require = 0)
    private void ufplus$shipFree(@Coerce Object situation, CallbackInfoReturnable<Object> cir) {
        if (!PhysicsFlags.shipFree) return;
        Object r = ShipFree.apply(situation, cir.getReturnValue());
        if (r != null) cir.setReturnValue(r);
    }
}
