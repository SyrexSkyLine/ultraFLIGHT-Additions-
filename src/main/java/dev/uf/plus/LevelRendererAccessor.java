package dev.uf.plus.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Lets the CSM pass redraw the already-culled chunk sections with the light's view/projection. */
@Mixin(LevelRenderer.class)
public interface LevelRendererAccessor {
    @Invoker("renderSectionLayer")
    void ufplus$renderSectionLayer(RenderType type, double camX, double camY, double camZ, Matrix4f view, Matrix4f projection);
}
