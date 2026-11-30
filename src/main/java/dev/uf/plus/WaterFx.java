package dev.uf.plus;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** A bounded overlay for exposed block-water surfaces; Iris shaderpacks own water when active. */
final class WaterFx {
    static ShaderInstance shader;
    private static final int RADIUS = 20, VERTICAL = 12;
    private record Surface(int x, int y, int z, float height, int colour) { }
    private static List<Surface> surfaces = List.of();
    private static Object lastLevel;
    private static long nextScan;

    private WaterFx() { }

    private static void scan(Minecraft mc, Vec3 eye) {
        int x0 = (int) Math.floor(eye.x), y0 = (int) Math.floor(eye.y), z0 = (int) Math.floor(eye.z);
        long now = System.nanoTime();
        if (mc.level == lastLevel && now < nextScan) return;
        lastLevel = mc.level;
        nextScan = now + 1_000_000_000L;
        var level = mc.level;
        var pos = new BlockPos.MutableBlockPos();
        var above = new BlockPos.MutableBlockPos();
        List<Surface> found = new ArrayList<>();
        int low = Math.max(level.getMinBuildHeight(), y0 - VERTICAL);
        int high = Math.min(level.getMaxBuildHeight() - 1, y0 + VERTICAL);
        for (int x = x0 - RADIUS; x <= x0 + RADIUS; x++) {
            for (int z = z0 - RADIUS; z <= z0 + RADIUS; z++) {
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                for (int y = low; y <= high; y++) {
                    pos.set(x, y, z);
                    var state = level.getBlockState(pos);
                    if (!state.is(Blocks.WATER)) continue;
                    var fluid = state.getFluidState();
                    if (!fluid.is(FluidTags.WATER)) continue;
                    above.set(x, y + 1, z);
                    var upper = level.getBlockState(above);
                    if (upper.getFluidState().is(FluidTags.WATER) || upper.isSolidRender(level, above)) continue;
                    found.add(new Surface(x, y, z, fluid.getOwnHeight(), BiomeColors.getAverageWaterColor(level, pos)));
                }
            }
        }
        surfaces = found;
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (!UfPlus.waterOn || shader == null || IrisSpaceUniform.shadersActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Vec3 eye = event.getCamera().getPosition();
        scan(mc, eye);
        if (surfaces.isEmpty()) return;

        Matrix4f view = new Matrix4f(event.getModelViewMatrix()).setTranslation(0f, 0f, 0f);
        shader.safeGetUniform("WaterView").set(view);
        shader.safeGetUniform("WaterProj").set(event.getProjectionMatrix());
        shader.safeGetUniform("WaterParams").set(UfPlus.waterSpeed, UfPlus.waterScale, UfPlus.waterStrength, UfPlus.waterOpacity);
        shader.safeGetUniform("WaterOrigin").set((float) (eye.x % 4096.0), (float) (eye.z % 4096.0),
                (float) ((System.nanoTime() / 1_000_000_000.0) % 4096.0), 0f);

        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        try {
            RenderSystem.setShader(() -> shader);
            BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (Surface s : surfaces) {
                float x = (float) (s.x - eye.x), y = (float) (s.y + s.height + 0.003 - eye.y), z = (float) (s.z - eye.z);
                int c = 0xff000000 | s.colour;
                b.addVertex(x, y, z).setColor(c);
                b.addVertex(x, y, z + 1f).setColor(c);
                b.addVertex(x + 1f, y, z + 1f).setColor(c);
                b.addVertex(x + 1f, y, z).setColor(c);
            }
            BufferUploader.drawWithShader(b.buildOrThrow());
        } finally {
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
        }
    }
}
