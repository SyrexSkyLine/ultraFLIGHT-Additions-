package dev.uf.plus.mixin;

import dev.uf.plus.PhysicsFlags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * "Inertia off": ExplorerDrive.step() eases the ship's speed toward the wanted speed with per-second response rates
 * (RESPONSE 1.2, BRAKE 3.0, IDLE 0.8, HYPERDRIVE 0.6, inlined as literals; each occurs exactly once in step()).
 * With a huge rate the ease is complete within one tick, so the ship gets the wanted velocity at once and stops at once.
 * Add to the COMMON "mixins" list (the drive runs on the logical server). On a dedicated server the toggle reads false (see PhysicsFlags).
 */
@Mixin(targets = "dev.spacemakers.ultraflight.explorer.ExplorerDrive", remap = false)
public class ExplorerInertiaMixin {
    private static final double INSTANT = 1000.0;

    @ModifyConstant(method = "step", constant = @Constant(doubleValue = 1.2), require = 0)
    private double ufplus$response(double v) { return PhysicsFlags.inertiaOff() ? INSTANT : v; }

    @ModifyConstant(method = "step", constant = @Constant(doubleValue = 3.0), require = 0)
    private double ufplus$brake(double v) { return PhysicsFlags.inertiaOff() ? INSTANT : v; }

    @ModifyConstant(method = "step", constant = @Constant(doubleValue = 0.8), require = 0)
    private double ufplus$idle(double v) { return PhysicsFlags.inertiaOff() ? INSTANT : v; }

    @ModifyConstant(method = "step", constant = @Constant(doubleValue = 0.6), require = 0)
    private double ufplus$hyper(double v) { return PhysicsFlags.inertiaOff() ? INSTANT : v; }
}
