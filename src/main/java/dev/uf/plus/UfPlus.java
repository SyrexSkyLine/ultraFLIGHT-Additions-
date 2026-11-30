package dev.uf.plus;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL30;

@Mod(value = "ufplus", dist = Dist.CLIENT)
public class UfPlus {
    static final KeyMapping FLY = new KeyMapping("key.ufplus.fly", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F, "key.categories.ufplus");
    static final KeyMapping CAM = new KeyMapping("key.ufplus.cam", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.ufplus");
    static final KeyMapping GUI = new KeyMapping("key.ufplus.gui", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "key.categories.ufplus");
    static final KeyMapping MUSIC = new KeyMapping("key.ufplus.music", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, "key.categories.ufplus");   // unbound by default
    static final KeyMapping UI = new KeyMapping("key.ufplus.ui", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, "key.categories.ufplus");          // on-screen SpaceEngine-style UI
    static final KeyMapping SHIP = new KeyMapping("key.ufplus.ship", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, "key.categories.ufplus");      // ship free (fling) mode
    static final KeyMapping INFO = new KeyMapping("key.ufplus.info", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I, "key.categories.ufplus");
    static final List<String> MODES = List.of("Default", "HDR", "Custom", "Custom 2");   // Custom 2 = Default picture (no grade / tonemap) with every effect working
    static final List<String> TONEMAPS = List.of("ACES", "ACES Fitted", "AgX", "AgX Punchy", "Bruneton", "Exposure", "Filmic Hejl", "Filmic", "Rec 709", "Reinhard", "Reinhard SE", "sRGB", "Lottes", "Uchimura", "Khronos Neutral", "Linear", "BedrockRTX", "Bliss", "Frostbite", "IterationT AgX", "Drago", "Photographic Reinhard", "Jodie Reinhard", "SEUS Renewed", "KUDA");
    static final List<String> RAYSTYLES = List.of("Anamorphic", "Astroniki", "Astroniki2", "Astroniki3", "Classic", "Duality", "EVolution", "Eden", "Fireinthehole", "Nostalgic");
    static final List<String> FLARES = List.of("Cinematic", "Hexagon", "Rings", "Anamorphic", "Prism", "Minimal");
    /** Lens style: 0 = the built-in shader lens (RAYSTYLES = spike style, FLARES = ghost style), 1 = SpaceEngine presets (see SeLens). */
    static final List<String> LENSSTYLES = List.of("Default", "SpaceEngine");
    /** SpaceEngine style: "rays" picks the flares preset (RAYSTYLES has exactly the SE flares names), these two pick ghosts and the pseudo lens. */
    static final List<String> SE_GHOSTS = List.of("None", "Anamorphic", "Astroniki", "Astroniki2", "Astroniki3", "Astroniki4", "Classic", "Duality", "Eden", "Fireinthehole");
    static final List<String> SE_PSEUDO = List.of("None", "Clean lens", "Default", "Doc", "Shiny");
    /** Labels for the lens rows, used when the language file has no entry for them yet. */
    static final List<String> SE_RAYSTEX = List.of("Preset", "None", "LensRays", "LensRays2", "Ring");
    static final List<String> SE_DIRTTEX = List.of("Preset", "None", "LensDust", "LensDirt");
    static final Map<String, String> FALLBACK = Map.ofEntries(
        Map.entry("resetall", "Reset all"), Map.entry("resetall.confirm", "Click to confirm"),
        Map.entry("cam.lensstyle", "Lens style"), Map.entry("cam.seghosts", "Ghosts"), Map.entry("cam.sepseudo", "Pseudo lens"),
        Map.entry("cam.seraystex", "Rays texture"), Map.entry("cam.lensdirt", "Lens dirt"), Map.entry("cam.sedirttex", "Dirt texture"),
        Map.entry("cam.dirtbright", "Dirt brightness"),
        Map.entry("post.motionmode", "Blur mode"), Map.entry("post.motionstars", "Star streaks"), Map.entry("music.events", "Music by location"), Map.entry("cam.ao", "Ambient occlusion"), Map.entry("cam.aostrength", "AO strength"), Map.entry("cam.aoradius", "AO radius"), Map.entry("cam.aoquality", "AO quality"),
        Map.entry("post.h.bloom", "Bloom (CoD)"), Map.entry("post.bloom", "CoD bloom"), Map.entry("post.bloomamt", "Bloom intensity"), Map.entry("post.bloomthr", "Bloom threshold"), Map.entry("post.bloomscatter", "Bloom spread"),
        Map.entry("post.h.volm", "Volumetric rays (real)"), Map.entry("post.volm", "Volumetric rays"), Map.entry("post.volmdensity", "Air density"), Map.entry("post.volmaniso", "Forward scatter"), Map.entry("post.volmint", "Ray intensity"),
        Map.entry("post.volm.note", "Real volumetric rays need the shadow mode \"Cascaded shadow map\" (Camera tab) and a star in the sky."),
        Map.entry("space.inertiaoff", "Inertia off"),
        Map.entry("space.starcolor", "Star colour variety"),
        Map.entry("info.system", "System"));
    static final String[] KEYS = {"guiStyle", "starSource", "musicVol", "musicShuffle", "musicRepeat", "musicEvents", "flareStyle", "blackLevel", "maxBoost", "mode", "tonemap", "auto", "rays", "raysOn", "flare", "exposure", "contrast", "saturation", "temp", "tint", "raySize", "rayBright", "flareBright", "speed",
        "profile", "shadowMode", "shadowStrength", "shadowRange", "magPlanets", "magStars", "magClusters", "magNebulae", "magGalaxies", "magDeep", "intergalactic", "inertiaOff", "starColor", "bgGlow", "planetLight", "selfLum", "thermal", "comets", "auroras", "distantPlanetOn", "distantPlanetSize",
        "shadowSteps", "shadowMaxOcc", "shadowMaxStarAu", "planetShadows", "csmCascades", "csmRes", "csmDist", "aoMode", "aoStrength", "aoRadius", "aoQuality",
        "lensStyle", "seGhosts", "sePseudo", "dirtOn", "dirtBright", "seRaysTex", "seDirtTex",
        "postCa", "postFish", "postVignette", "postGrain", "postSharpen", "postLetterbox", "postVhs", "postBodycam", "postDof", "postVol", "bodycamFish", "bodycamCa", "postMotion", "motionMode", "motionStars",
        "dofFocus", "dofAperture", "dofMax", "dofDisp", "dofSky", "dofAuto", "dofSpeed", "volIntensity", "volDecay", "volLength",
        "taaOn", "taaJitter", "taaFeedback", "taaSharpen", "lensContrast", "lensSat",
        "lxStreak", "lxHalo", "lxPrism", "lxDrops", "lxRing", "lxBloom", "lxStreakAmt", "lxHaloAmt", "lxPrismAmt", "lxDropsAmt", "lxRingAmt", "lxBloomAmt", "lxHaloRadius", "lxStreakLen",
        "bloomOn", "bloomAmt", "bloomThr", "bloomScatter", "postVolumetric", "volmDensity", "volmAniso", "volmIntensity",
        "waterOn", "waterSpeed", "waterScale", "waterStrength", "waterOpacity"};

    static ShaderInstance gradeShader, lumShader, brightShader, fxShader, srcShader, lightShader, postShader;
    static RenderTarget bT, fT, sT, post2;
    static long lastNs;
    static RenderTarget tmp;
    static final RenderTarget[] lightT = new RenderTarget[2]; // remembered star direction (world space), ping-pong
    static int lightI;
    static final RenderTarget[] lum = new RenderTarget[2];
    static int li;
    static boolean lumInit, flying;
    // saved settings
    static int mode, tonemap = 1, rays, flareStyle;
    static boolean dirtOn = true;                          // SE style: lens dirt layer (needs a star on screen to light it)
    static float dirtBright = 1f;
    static int seRaysTex, seDirtTex;                       // 0 = texture taken from the pseudo preset
    static int lensStyle = 1, seGhosts = 6, sePseudo = 2;   // lens style 1 (SpaceEngine) by default; ghosts "Classic", pseudo "Default"
    static boolean auto = true, raysOn, flare;
    static float exposure, contrast = 1f, saturation = 1f, temp, tint, raySize = 1f, blackLevel = 0.35f, maxBoost = 1f, rayBright = 1f, flareBright = 1f;
    static double speed = 1.0;
    // "space & visibility" settings (SpaceEngine-style). Limits are limiting magnitudes. See getters at the bottom for other mods / mixins.
    static float magPlanets = 6f, magStars = 6f, magClusters = 6f, magNebulae = 6f, magGalaxies = 6f, magDeep = 6f;
    static boolean inertiaOff;            // ship drive: no easing, speed follows the controls at once
    static float starColor;               // background star colour randomiser 0..1 (blue / yellow / orange mix)
    static boolean intergalactic;   // "dark-adapted" vision: extra auto-exposure headroom, lower black point, faint ambient floor
    static int profile, shadowMode = 2;
    static int musicVol = 44;                          // music player volume 0..100
    static boolean musicEvents = true;                 // switch to a random track when the nearest body (planet / star / system) changes
    static boolean musicShuffle, musicRepeat;          // music player: random next track / loop the current track
    static int starSource;                             // star direction for shadows: 0 = auto (what is drawn on screen, sky renderer as fallback), 1 = sky renderer only, 2 = screen detect only
    static final List<String> STAR_SRC = List.of("Auto (screen-checked)", "Sky renderer", "Screen detect");
    static int guiStyle = -1;                          // menu style: -1 = not chosen yet (ask on first open), 1 = SpaceEngine-like SeGui (style 2), 3 = classic SpaceEngine copy (style 4). Styles 1 and 3 were removed: old saved 0 / 2 become 1
    static float shadowStrength = 0.85f, shadowRange = 256f;
    static int shadowSteps = 64;            // shadow quality: ray-march steps per pixel (16..128)
    static int shadowMaxOcc = 4;            // max planets/moons that may shadow at once (1..ShadowData.MAX)
    static float shadowMaxStarAu = 100f;    // planets farther than this from their star cast no shadow (AU)
    static int csmCascades = 2, csmRes = 1024;   // CSM: cascades 1..6, shadow-map resolution 128..2048
    static float csmDist = 512f;                 // CSM: shadow distance in blocks 128..2048
    static boolean planetShadows = true;    // star -> planet -> shadow (eclipses etc.)
    static boolean distantPlanetOn = true;
    static float distantPlanetSize = 4f;
    /** Menu list. CSM is NOT in here on purpose (hidden from the menu, code kept): it lives at mode SHADOW_CSM. */
    static final List<String> SHADOWS = List.of("Off", "Screen-space RT", "Soft (shader-style)", "Hybrid (contact + long)", "Area light (star size)", "Cone soft (multi-ray)", "Cascaded shadow map (world-space)", "CSM + contact (screen-space)");
    static final int SHADOW_CSM = 6, SHADOW_CSM_SSR = 7;
    static boolean csmMode() { return shadowMode == SHADOW_CSM || shadowMode == SHADOW_CSM_SSR; }
    // ambient occlusion (applied in camera_grade): 0 off, 1 SSAO, 2 GTAO
    static final List<String> AO_MODES = List.of("Off", "SSAO", "GTAO");
    static int aoMode, aoQuality = 2;
    static float aoStrength = 0.8f, aoRadius = 2f;
    /** One-click looks. rays/flare: -1 = leave as is, 0 = off, 1 = on. Non-default presets also switch the camera to Custom so the values apply. */
    record Profile(String name, float exp, float[] mags, boolean ig, float boost, float black, float glow, int tonemap, float contrast, float sat, float temp, int rays, int flare) { }
    static Profile pr(String n, float exp, float[] m, boolean ig, float boost, float black, float glow, int tm, float ct, float sat, float temp, int rays, int flare) {
        return new Profile(n, exp, m, ig, boost, black, glow, tm, ct, sat, temp, rays, flare);
    }
    static final float[] M6 = {6, 6, 6, 6, 6, 6};
    static final List<Profile> PROFILES = List.of(
        pr("Default", 0f, M6, false, 1f, 0.35f, 0f, 1, 1f, 1f, 0f, -1, -1),
        pr("Naked eye", 0f, M6, false, 1.5f, 0.30f, 0.08f, 14, 1f, 1f, 0f, -1, -1),
        pr("Binoculars", 0.2f, new float[]{9, 9, 9, 9, 10, 10}, false, 1.8f, 0.28f, 0.10f, 14, 1.05f, 1.05f, 0f, -1, -1),
        pr("Telescope", 0.4f, new float[]{12, 12, 12, 12, 14, 14}, false, 2.2f, 0.25f, 0.15f, 2, 1.05f, 1.05f, 0f, -1, -1),
        pr("Observatory", 0.8f, new float[]{14, 14, 14, 15, 18, 18}, false, 2.6f, 0.20f, 0.20f, 3, 1.10f, 1.10f, -0.05f, -1, -1),
        pr("Intergalactic", 1.0f, new float[]{8, 10, 14, 16, 25, 25}, true, 3.0f, 0.15f, 0.35f, 2, 1.10f, 1.15f, 0f, -1, -1),
        pr("Deep field", 1.8f, new float[]{6, 20, 20, 22, 30, 30}, true, 4.0f, 0.05f, 0.60f, 19, 1.15f, 1.25f, -0.10f, -1, -1),
        pr("Long exposure", 2.4f, new float[]{10, 16, 16, 18, 22, 22}, true, 4.0f, 0.02f, 0.80f, 7, 1.0f, 1.2f, 0f, 0, 0),
        pr("Hubble palette", 1.2f, new float[]{12, 14, 14, 16, 20, 20}, true, 3.2f, 0.10f, 0.40f, 3, 1.25f, 1.5f, -0.2f, -1, -1),
        pr("Dark adapted", 1.5f, new float[]{9, 9, 9, 9, 12, 12}, true, 3.5f, 0.10f, 0.30f, 2, 1.0f, 0.9f, -0.3f, 0, 0),
        pr("Cinematic", 0.1f, M6, false, 1.5f, 0.40f, 0.05f, 0, 1.15f, 1.1f, 0.12f, 1, 1),
        pr("Anamorphic film", 0.2f, M6, false, 1.5f, 0.40f, 0.05f, 7, 1.12f, 1.05f, -0.08f, 1, 1),
        pr("Documentary", 0f, M6, false, 1.2f, 0.35f, 0.05f, 14, 1f, 0.95f, 0f, 0, 0),
        pr("IMAX vivid", 0.2f, M6, false, 1.5f, 0.30f, 0.05f, 13, 1.2f, 1.3f, 0.05f, -1, -1),
        pr("Bright sun", -1.0f, M6, false, 0.5f, 0.45f, 0f, 1, 1.1f, 1f, 0.05f, 1, 1),
        pr("Sci-fi cold", 0.3f, M6, false, 2f, 0.25f, 0.15f, 3, 1.2f, 1.1f, -0.35f, 1, 1),
        pr("Warm sunset", 0.2f, M6, false, 1.5f, 0.30f, 0.05f, 17, 1.1f, 1.15f, 0.4f, -1, -1),
        pr("Noir", 0f, M6, false, 1.2f, 0.40f, 0f, 8, 1.35f, 0f, 0f, -1, -1));

    static void applyProfile(int i) {
        Profile p = PROFILES.get(i); profile = i;
        exposure = p.exp; intergalactic = p.ig; maxBoost = p.boost; blackLevel = p.black; bgGlow = p.glow;
        magPlanets = p.mags[0]; magStars = p.mags[1]; magClusters = p.mags[2]; magNebulae = p.mags[3]; magGalaxies = p.mags[4]; magDeep = p.mags[5];
        tonemap = p.tonemap; contrast = p.contrast; saturation = p.sat; temp = p.temp; tint = 0f;
        if (p.rays >= 0) raysOn = p.rays == 1;
        if (p.flare >= 0) flare = p.flare == 1;
        if (i != 0) mode = 2;
    }
    static float bgGlow, planetLight = 1f, selfLum = 1f, thermal, comets = 1f, auroras = 1f;

    // ---- "Post" tab. Everything new is OFF by default (0 / unchecked).
    static float postCa, postFish, postVignette, postGrain, postSharpen, postLetterbox, postVhs;
    static boolean postBodycam, postDof, postVol;
    static float bodycamFish = 0.55f, bodycamCa = 0.7f;   // bodycam look: fisheye barrel (0..1.5) and chromatic aberration (0..3), own sliders
    static float postMotion;                               // motion blur strength, 0 = off
    static float motionStars = 1f;                         // streaks on the sky/stars when moving (stars are at infinity, so real parallax is zero): 0 = off, 1 = default
    static int motionMode;                                 // 0 = camera rotation (default), 1 = movement only, 2 = camera + movement
    static final List<String> MOTION_MODES = List.of("Default (camera)", "Movement only", "Camera + movement");
    // motion blur history (last frame's camera)
    static final Matrix4f mbPrevView = new Matrix4f(), mbPrevProj = new Matrix4f();
    static double mbX, mbY, mbZ;
    static boolean mbValid;
    static double mbFrameDt = 0.016;   // seconds between the last two frames, set in render()
    static int mbW, mbH;
    static float dofFocus = 20f, dofAperture = 1f, dofMax = 12f, dofDisp = 0.5f, dofSky = 0.3f;
    static boolean dofAuto;                 // auto focus: the focus distance follows whatever is at the screen centre (the Focus slider is used when this is off)
    static float dofSpeed = 3f;             // how fast the auto focus racks (1/s)
    static ShaderInstance focusShader;
    static final RenderTarget[] focusT = new RenderTarget[2];   // 1x1 ping-pong, log-encoded focus distance
    static int fi;
    static boolean focusInit;
    static long focusNs;
    static float volIntensity = 0.6f, volDecay = 0.96f, volLength = 1f;
    // CoD bloom (camera_bloom chain) and REAL volumetric rays (camera_vol, needs the cascaded shadow map). Both OFF by default.
    static boolean bloomOn, postVolumetric;
    static boolean waterOn = true;
    static float waterSpeed = 1f, waterScale = 0.4f, waterStrength = 1f, waterOpacity = 0.35f;
    static float bloomAmt = 0.6f, bloomThr = 0.55f, bloomScatter = 0.7f;
    static float volmDensity = 1f, volmAniso = 0.6f, volmIntensity = 1f;
    static boolean taaOn;
    static float taaJitter = 1f, taaFeedback = 0.9f, taaSharpen = 0.25f;
    // lens layer (rays / flares / ghosts / dirt): contrast + saturation, and the extra mechanics (each its own switch, all OFF by default)
    static float lensContrast = 1f, lensSat = 1f;
    static boolean lxStreak, lxHalo, lxPrism, lxDrops, lxRing, lxBloom;
    static float lxStreakAmt = 0.5f, lxHaloAmt = 0.5f, lxPrismAmt = 0.5f, lxDropsAmt = 0.5f, lxRingAmt = 0.5f, lxBloomAmt = 0.5f, lxHaloRadius = 0.18f, lxStreakLen = 0.25f;

    static int lxMask() { return (lxStreak ? 1 : 0) | (lxHalo ? 2 : 0) | (lxPrism ? 4 : 0) | (lxDrops ? 8 : 0) | (lxRing ? 16 : 0) | (lxBloom ? 32 : 0); }
    static boolean postActive() {
        return postShader != null && (postCa > 0.001f || postFish > 0.001f || postVignette > 0.001f || postGrain > 0.001f || postSharpen > 0.001f
            || postLetterbox > 0.001f || postVhs > 0.001f || postBodycam || postDof || postVol || postMotion > 0.001f
            || bloomOn || postVolumetric);
    }
    public static boolean coreReady() {
        return gradeShader != null && lumShader != null && brightShader != null && fxShader != null && srcShader != null && lightShader != null;
    }

    public UfPlus(IEventBus bus) {
        captureDefaults();
        load();
        bus.addListener((RegisterKeyMappingsEvent e) -> { e.register(FLY); e.register(CAM); e.register(GUI); e.register(INFO); e.register(MUSIC); e.register(UI); e.register(SHIP); });
        bus.addListener((RegisterShadersEvent e) -> {
            try {
                e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("ufplus", "camera_grade"), DefaultVertexFormat.POSITION), s -> gradeShader = s);
                e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("ufplus", "camera_lum"), DefaultVertexFormat.POSITION), s -> lumShader = s);
                e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("ufplus", "camera_bright"), DefaultVertexFormat.POSITION), s -> brightShader = s);
                e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("ufplus", "camera_fx"), DefaultVertexFormat.POSITION), s -> fxShader = s);
                e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("ufplus", "camera_src"), DefaultVertexFormat.POSITION), s -> srcShader = s);
                e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("ufplus", "camera_light"), DefaultVertexFormat.POSITION), s -> lightShader = s);
                e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("ufplus", "camera_sprite"), DefaultVertexFormat.POSITION), s -> SeLens.spriteShader = s);
                e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("ufplus", "camera_pseudo"), DefaultVertexFormat.POSITION), s -> SeLens.pseudoShader = s);
                e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("ufplus", "camera_post"), DefaultVertexFormat.POSITION), s -> postShader = s);
                e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("ufplus", "camera_focus"), DefaultVertexFormat.POSITION), s -> focusShader = s);
                e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("ufplus", "camera_bloom"), DefaultVertexFormat.POSITION), s -> Bloom.bloomShader = s);
                e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("ufplus", "camera_vol"), DefaultVertexFormat.POSITION), s -> Bloom.volShader = s);
                e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("ufplus", "camera_taa"), DefaultVertexFormat.POSITION), s -> Taa.shader = s);
                e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("ufplus", "water_surface"), DefaultVertexFormat.POSITION_COLOR), s -> WaterFx.shader = s);
            } catch (IOException ex) { throw new RuntimeException(ex); }
        });
        NeoForge.EVENT_BUS.addListener(UfPlus::tickPre);
        NeoForge.EVENT_BUS.addListener(UfPlus::scroll);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, UiOverlay::mouse);   // before AimAssist: with the UI on it owns every click
        NeoForge.EVENT_BUS.addListener(AimAssist::mouse);
        NeoForge.EVENT_BUS.addListener(UiOverlay::render);
        NeoForge.EVENT_BUS.addListener(UfPlus::renderCsm);
        NeoForge.EVENT_BUS.addListener(WaterFx::render);
        NeoForge.EVENT_BUS.addListener(UfPlus::render);
        NeoForge.EVENT_BUS.addListener(UfPlus::renderHud);
    }

    static Path file() { return FMLPaths.CONFIGDIR.get().resolve("ufplus.properties"); }

    static void save() {
        Properties p = new Properties();
        try {
            for (String k : KEYS) p.setProperty(k, String.valueOf(UfPlus.class.getDeclaredField(k).get(null)));
            try (var w = Files.newBufferedWriter(file())) { p.store(w, null); }
        } catch (Exception ignored) { }
    }

    static void load() {
        if (!Files.exists(file())) return;
        Properties p = new Properties();
        try (var r = Files.newBufferedReader(file())) {
            p.load(r);
            for (String k : KEYS) {
                String v = p.getProperty(k);
                if (v == null) continue;
                var f = UfPlus.class.getDeclaredField(k);
                Class<?> t = f.getType();
                if (t == int.class) f.setInt(null, Integer.parseInt(v));
                else if (t == boolean.class) f.setBoolean(null, Boolean.parseBoolean(v));
                else if (t == double.class) f.setDouble(null, Double.parseDouble(v));
                else f.setFloat(null, Float.parseFloat(v));
            }
        } catch (Exception ignored) { }
        if (shadowMode < 0 || shadowMode >= SHADOWS.size()) shadowMode = 2;
        if (guiStyle == 0 || guiStyle == 2) guiStyle = 1;      // the old default pages and the translucent style no longer exist
    }

    // ---- reset to defaults: the initial values of every saved field are captured BEFORE load() overwrites them
    static final Map<String, Object> DEFAULTS = new HashMap<>();
    static void captureDefaults() {
        for (String k : KEYS) try { DEFAULTS.put(k, UfPlus.class.getDeclaredField(k).get(null)); } catch (Exception ignored) { }
    }
    /** Every setting (camera, space, shadows, post, TAA, lens, flight speed) back to its default, saved to disk. */
    static void resetAll() {
        int keepStyle = guiStyle;                                     // "reset all" must not forget which menu style was picked
        for (var en : DEFAULTS.entrySet()) try { UfPlus.class.getDeclaredField(en.getKey()).set(null, en.getValue()); } catch (Exception ignored) { }
        guiStyle = keepStyle;
        Taa.reset();
        save();
    }

    static Component T(String k, Object... a) { return Component.translatable("ufplus." + k, a); }
    /** Translation with an English fallback for keys the language file does not have yet. */
    static Component L(String key) { return !I18n.exists("ufplus." + key) && FALLBACK.containsKey(key) ? Component.literal(FALLBACK.get(key)) : T(key); }
    static String TS(String k, Object... a) { return T(k, a).getString(); }
    static void msg(Component c) { var p = Minecraft.getInstance().player; if (p != null) p.displayClientMessage(c, true); }

    static void stopFly(LocalPlayer p) { p.setNoGravity(false); p.getAbilities().setFlyingSpeed(0.05f); }

    static void tickPre(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        var p = mc.player;
        while (CAM.consumeClick()) { mode = (mode + 1) % MODES.size(); msg(T("msg.camera", MODES.get(mode))); save(); }
        while (GUI.consumeClick()) if (mc.screen == null) mc.setScreen(guiStyle < 0 ? new SeGui.StyleScreen() : new SeGui(0));
        while (INFO.consumeClick()) if (mc.screen == null) mc.setScreen(new SeGui(2));
        while (MUSIC.consumeClick()) if (mc.screen == null) mc.setScreen(new MusicWindow.PlayerScreen());
        while (UI.consumeClick()) UiOverlay.toggle();
        UiOverlay.tick(mc);
        if (p == null) { flying = false; PhysicsFlags.shipFree = false; UiOverlay.on = false; return; }
        while (SHIP.consumeClick()) {
            PhysicsFlags.shipFree = !PhysicsFlags.shipFree;
            if (!PhysicsFlags.shipFree) { PhysicsFlags.capMps = Double.MAX_VALUE; if (!flying) AimAssist.clear(); }
            msg(T("ship.mode", T(PhysicsFlags.shipFree ? "on" : "off")));
        }
        if (PhysicsFlags.shipFree && p.isPassenger() && !flying) {
            AimAssist.tick(p);                                   // keeps the lock, turns the view and writes PhysicsFlags.capMps
        } else if (!flying) PhysicsFlags.capMps = Double.MAX_VALUE;
        while (FLY.consumeClick()) {
            flying = !flying;
            if (!flying) { stopFly(p); AimAssist.clear(); }
            msg(T("msg.fly", T(flying ? "on" : "off")));
        }
        if (!flying) return;
        if (p.isPassenger() || !p.isAlive()) { flying = false; stopFly(p); return; }
        speed = Math.max(SPEED_MIN, Math.min(SPEED_MAX, speed));
        double aimCap = AimAssist.tick(p);
        var ab = p.getAbilities();
        p.setNoGravity(true);
        p.fallDistance = 0;
        if (ab.mayfly) { ab.flying = true; ab.setFlyingSpeed(0f); } // creative/spectator: vanilla flight stays on, our speed replaces its acceleration
        var o = mc.options;
        Vec3 look = p.getLookAngle();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 v = Vec3.ZERO;
        if (o.keyUp.isDown()) v = v.add(look);
        if (o.keyDown.isDown()) v = v.subtract(look);
        if (o.keyRight.isDown()) v = v.add(right);
        if (o.keyLeft.isDown()) v = v.subtract(right);
        if (o.keyJump.isDown()) v = v.add(0, 1, 0);
        if (o.keyShift.isDown()) v = v.add(0, -1, 0);
        p.setDeltaMovement(v.lengthSqr() > 1e-6 ? v.normalize().scale(Math.min(speed, aimCap)) : Vec3.ZERO);
    }

    static final double LY_M = 9.4607304725808e15;          // metres in a light year
    static final double SPEED_MIN = 125.0 / 3.6 / 20.0;     // 125 km/h in blocks per tick
    static final double SPEED_MAX = 256.0 * LY_M / 20.0;    // 256 light years per second
    static final double SPEED_STEP = Math.pow(10.0, 0.1);   // 0.1 dex per notch (hold Shift: 5 notches)
    static final double C_MPS = 299_792_458.0;

    static void scroll(InputEvent.MouseScrollingEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) return;
        double d = e.getScrollDeltaY();
        if (d == 0) return;
        if (Screen.hasShiftDown()) d *= 5.0;
        if (!flying) {
            if (!PhysicsFlags.shipFree || mc.player == null || !mc.player.isPassenger()) return;
            double mps = PhysicsFlags.shipSpeedMps * Math.pow(SPEED_STEP, d);          // ship free mode: the wheel sets the ship speed
            PhysicsFlags.shipSpeedMps = Math.max(SPEED_MIN * 20.0, Math.min(SPEED_MAX * 20.0, mps));
            e.setCanceled(true);
            return;
        }
        speed = Math.max(SPEED_MIN, Math.min(SPEED_MAX, speed * Math.pow(SPEED_STEP, d)));
        e.setCanceled(true);
    }

    static String formatSpeed(double blkPerTick) {
        double mps = blkPerTick * 20.0;
        if (mps < 1000.0) return String.format(Locale.ROOT, "%.0f km/h", mps * 3.6);
        if (mps < 1_000_000.0) return String.format(Locale.ROOT, "%.2f km/s", mps / 1_000.0);
        if (mps < 0.1 * C_MPS) return String.format(Locale.ROOT, "%.2f Mm/s", mps / 1_000_000.0);
        if (mps < LY_M) return String.format(Locale.ROOT, "%.3f c", mps / C_MPS);
        return String.format(Locale.ROOT, "%.3f ly/s", mps / LY_M);
    }

    static void renderHud(RenderGuiEvent.Post e) {
        csmStatusHud(e.getGuiGraphics());
        Minecraft mc = Minecraft.getInstance();
        boolean shipHud = !flying && PhysicsFlags.shipFree && mc.player != null && mc.player.isPassenger();
        if (!flying && !shipHud) return;
        if (mc.player == null || mc.options.hideGui) return;
        double speed = shipHud ? PhysicsFlags.shipSpeedMps / 20.0 : UfPlus.speed;
        GuiGraphics g = e.getGuiGraphics();
        Font font = mc.font;
        String val = formatSpeed(speed);
        String label = "SPEED  " + val;
        int tw = font.width(label);
        int padX = 7, padY = 5;
        int bw = Math.max(118, tw + padX * 2);
        int bh = 22;
        int x = 10;
        int y = g.guiHeight() - bh - (UiOverlay.on ? 100 : 10);   // the on-screen UI uses the bottom left corner
        AimAssist.hud(g, font, x, y - 24);
        g.fill(x, y, x + bw, y + bh, 0x99080B12);
        g.fill(x, y, x + 2, y + bh, 0xFF56B4E9);
        g.drawString(font, shipHud ? "SHIP" : "SPEED", x + padX, y + padY, 0xFF8AB4D0, false);
        g.drawString(font, val, x + padX + font.width("SPEED  "), y + padY, 0xFFFFFFFF, false);
        double frac = Math.log10(speed / SPEED_MIN) / Math.log10(SPEED_MAX / SPEED_MIN);
        frac = Math.max(0.0, Math.min(1.0, frac));
        int barX = x + padX, barY = y + bh - 5, barW = bw - padX * 2;
        g.fill(barX, barY, barX + barW, barY + 2, 0x33FFFFFF);
        g.fill(barX, barY, barX + Math.max(1, (int) Math.round(barW * frac)), barY + 2, 0xFF56B4E9);
    }

    static void quad(ShaderInstance s) {
        RenderSystem.setShader(() -> s);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        b.addVertex(-1, -1, 0); b.addVertex(1, -1, 0); b.addVertex(1, 1, 0); b.addVertex(-1, 1, 0);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    static RenderTarget fit(RenderTarget t, int w, int h, boolean linear, boolean mips) {
        if (t == null) t = new TextureTarget(w, h, false, Minecraft.ON_OSX);
        else if (t.width != w || t.height != h) t.resize(w, h, Minecraft.ON_OSX);
        else return t;
        if (linear) t.setFilterMode(9729);
        if (mips) { // trilinear: the source-finder reads coarse mips so even a 2px sun cannot slip between its samples
            GlStateManager._bindTexture(t.getColorTextureId());
            GlStateManager._texParameter(3553, 10241, 9987);
            GlStateManager._bindTexture(0);
        }
        return t;
    }

    static ShadowData.Result sdFrame;      // this frame's star / occluders, resolved in the early stage and reused by render()
    static boolean csmFrame;               // true when this frame's cascades were drawn

    static final Matrix4f stageView = new Matrix4f();
    static boolean stageViewOk;
    /** Rotation part of the modelview the level is really drawn with (keeps roll / ship orientation / bobbing). */
    static void captureView(RenderLevelStageEvent e) {
        try {
            Matrix4f m = e.getModelViewMatrix();
            if (m == null) return;
            stageView.set(m).setTranslation(0f, 0f, 0f);
            stageViewOk = Math.abs(stageView.determinant3x3() - 1f) < 0.05f;    // sane rotation only
        } catch (Throwable t) { stageViewOk = false; }
    }

    /** Reads the 2x1 "remembered star" texture (camera_light) back: world-space direction packed in 16-bit pairs. Returns a view-space unit vector or null. */
    static float[] lightFallback(Matrix4f view) {
        try {
            RenderTarget t = lightT[lightI];
            if (t == null) return null;
            java.nio.ByteBuffer bb = org.lwjgl.BufferUtils.createByteBuffer(8);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, t.frameBufferId);
            org.lwjgl.opengl.GL11.glReadPixels(0, 0, 2, 1, org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, bb);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, Minecraft.getInstance().getMainRenderTarget().frameBufferId);
            int[] b = new int[8];
            for (int i = 0; i < 8; i++) b[i] = bb.get(i) & 255;
            if (b[6] < 128) return null;                        // "no star seen yet"
            org.joml.Vector3f w = new org.joml.Vector3f(
                (b[0] * 256f + b[1]) / 65535f * 2f - 1f, (b[2] * 256f + b[3]) / 65535f * 2f - 1f, (b[4] * 256f + b[5]) / 65535f * 2f - 1f);
            if (w.lengthSquared() < 1e-6f) return null;
            view.transformDirection(w.normalize());
            return new float[]{w.x, w.y, w.z};
        } catch (Throwable ex) { return null; }
    }

    /** Tiny red line while the CSM mode is selected but no cascades were drawn: says WHY. */
    static void csmStatusHud(GuiGraphics g) {
        if (!csmMode() || Csm.count > 0 && !Csm.failed) return;
        var f = Minecraft.getInstance().font;
        g.drawString(f, "CSM: " + Csm.status, 6, 6, 0xFFFF6060, true);
    }

    static Matrix4f viewMatrix() {
        if (stageViewOk) return new Matrix4f(stageView);
        var cam = Minecraft.getInstance().gameRenderer.getMainCamera();
        return new Matrix4f().rotateX((float) Math.toRadians(cam.getXRot())).rotateY((float) Math.toRadians(cam.getYRot() + 180f)); // world -> view (rotation only)
    }

    /**
     * CSM pass. It must run INSIDE LevelRenderer.renderLevel: at AFTER_LEVEL Iris' terrain hooks (and Sodium's render lists)
     * are already torn down, and renderSectionLayer throws a NullPointerException there.
     */
    private static boolean csmBusy;       // Sodium (and NeoForge) fire AFTER_CUTOUT_BLOCKS from INSIDE renderSectionLayer: without this guard the shadow pass re-enters itself forever

    private static int seenSwitches;

    /** The nearest star changed (or we teleported): the remembered screen detection belongs to the old one. */
    private static void forgetDetectedStar() {
        for (RenderTarget t : lightT) if (t != null) { t.setClearColor(0f, 0f, 0f, 0f); t.clear(Minecraft.ON_OSX); }
        Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
    }

    /**
     * Star direction for every shadow mode. The sky renderer's direction comes from a matrix that is not guaranteed to be the one the picture
     * is really drawn with (ship / EVA orientation, roll...), which shows as shadows falling from the side of the star you see. The screen-space
     * star finder (camera_light) remembers where the star was actually DRAWN, in world space, so in Auto it wins; the sky renderer is the fallback
     * until the star has been on screen once. Occluders (planets / moons) are rotated by the same correction to keep their geometry.
     */
    private static void pickStar(ShadowData.Result sd, Minecraft mc) {
        if (ShadowData.switches != seenSwitches) { seenSwitches = ShadowData.switches; forgetDetectedStar(); }
        float[] st = sd.star;
        boolean skyOk = st[3] > 0f && st[0] * st[0] + st[1] * st[1] + st[2] * st[2] >= 0.25f;
        float[] det = starSource == 1 ? null : lightFallback(viewMatrix());
        if (det == null) {
            if (starSource == 2) { st[0] = st[1] = st[2] = st[3] = 0f; }      // screen-only and nothing seen yet: no shadows rather than wrong ones
            return;
        }
        if (skyOk) {
            org.joml.Vector3f a = new org.joml.Vector3f(st[0], st[1], st[2]).normalize(), b = new org.joml.Vector3f(det[0], det[1], det[2]).normalize();
            float off = (float) Math.toDegrees(a.angle(b));
            Csm.log("star: sky renderer vs screen detect differ by " + off + " deg -> using the screen detect");
            if (off > 0.01f) {
                org.joml.Quaternionf q = new org.joml.Quaternionf().rotationTo(a, b);
                for (int i = 0; i < sd.count; i++) { org.joml.Vector3f o = q.transform(new org.joml.Vector3f(sd.occ[i][0], sd.occ[i][1], sd.occ[i][2])); sd.occ[i][0] = o.x; sd.occ[i][1] = o.y; sd.occ[i][2] = o.z; }
            }
        } else st[3] = 0.0047f;
        st[0] = det[0]; st[1] = det[1]; st[2] = det[2];
    }

    static void renderCsm(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) return;
        if (csmBusy) return;              // the event was fired by our own shadow draw: ignore it (and never capture its light-space matrices)
        csmBusy = true;
        try { renderCsm0(e); } finally { csmBusy = false; }
    }

    private static void renderCsm0(RenderLevelStageEvent e) {
        captureView(e);
        if (Csm.failed && !csmMode()) Csm.failed = false;
        Csm.wide = csmMode(); Csm.wideDist = csmDist;
        csmFrame = false;
        sdFrame = ShadowData.resolve(planetShadows && shadowMode != 0 ? shadowMaxOcc : 0, shadowMaxStarAu * Planetology.AU);   // sky bodies were reported during the sky stage
        if (!csmMode()) return;
        Minecraft mc = Minecraft.getInstance();
        Csm.camX = mc.gameRenderer.getMainCamera().getPosition().x; Csm.camY = mc.gameRenderer.getMainCamera().getPosition().y; Csm.camZ = mc.gameRenderer.getMainCamera().getPosition().z;
        pickStar(sdFrame, mc);
        csmFrame = Csm.render(mc, mc.getMainRenderTarget(), e.getProjectionMatrix(), viewMatrix(), sdFrame.star, csmCascades, csmRes, csmDist, e.getPartialTick().getGameTimeDeltaPartialTick(false));
    }

    static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !coreReady()) return;
        boolean taa = Taa.on(), postOn = postActive();
        if (!taa) Taa.reset();
        if (!postOn) mbValid = false;
        if (mode == 0 && shadowMode == 0 && aoMode == 0 && !taa && !postOn) return;
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        int w = main.width, h = main.height, hw = Math.max(1, w / 2), hh = Math.max(1, h / 2);
        tmp = fit(tmp, w, h, true, false);   // linear: the post shader warps / blurs it
        bT = fit(bT, hw, hh, true, true);
        fT = fit(fT, hw, hh, true, false);
        if (sT == null) sT = new TextureTarget(5, 1, false, Minecraft.ON_OSX); // 4 flare sources + 1 star
        long now = System.nanoTime(); double dt = lastNs == 0 ? 0.016 : Math.min(0.2, (now - lastNs) / 1e9); lastNs = now; mbFrameDt = dt;
        if (lum[0] == null) { lum[0] = new TextureTarget(1, 1, false, Minecraft.ON_OSX); lum[1] = new TextureTarget(1, 1, false, Minecraft.ON_OSX); }
        if (lightT[0] == null) for (int i = 0; i < 2; i++) { // must start zeroed (default clear colour is white = "valid")
            lightT[i] = new TextureTarget(2, 1, false, Minecraft.ON_OSX);
            lightT[i].setClearColor(0f, 0f, 0f, 0f); lightT[i].clear(Minecraft.ON_OSX);
        }
        Matrix4f proj = e.getProjectionMatrix();
        var cam = mc.gameRenderer.getMainCamera();
        Matrix4f view = viewMatrix(); // world -> view (rotation only), the same matrix the CSM pass used
        ShadowData.Result sd = sdFrame != null ? sdFrame : ShadowData.resolve(planetShadows && shadowMode != 0 ? shadowMaxOcc : 0, shadowMaxStarAu * Planetology.AU);
        boolean csmOn = csmMode() && csmFrame;
        sdFrame = null; csmFrame = false;
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();
        if (taa) Taa.resolve(main, w, h, proj, view, cam.getPosition());   // before the bright pass: flares / grade / post see the resolved frame
        if (mode == 0 && shadowMode == 0 && aoMode == 0 && !postOn) { RenderSystem.enableDepthTest(); return; }
        boolean se = lensStyle == 1 && SeLens.ready();             // lens style 1: SpaceEngine presets (falls back to style 0 if its shaders failed to load)
        int flags = mode == 0 ? 0 : (raysOn ? 1 : 0) | (flare ? 2 : 0) | (se && dirtOn ? 8 : 0) | (lxMask() != 0 ? 16 : 0);   // camera Default (mode 0) never shows rays / flares: skip the work (shadows can still run)
        if (lensStyle == 1 && !SeLens.ready()) SeLens.warnNotReady();
        boolean needSrc = (flags & 2) != 0 || (flags & 16) != 0 || shadowMode != 0 || (se && flags != 0) || (postOn && postVol);   // flares, SE lens and shadows all need to know where the bright objects are
        if (flags != 0 || needSrc) {
            bT.bindWrite(true);
            brightShader.setSampler("DiffuseSampler", main.getColorTextureId());
            brightShader.safeGetUniform("Screen").set((float) w, (float) h, 0f, 0f);
            quad(brightShader);
            // the mip chain MUST be rebuilt every time the bright pass runs: rays and the source finder read coarse mips,
            // stale mips = rays frozen on screen
            GlStateManager._bindTexture(bT.getColorTextureId());
            GL30.glGenerateMipmap(3553);
            GlStateManager._bindTexture(0);
            if (needSrc) {
                sT.bindWrite(true);
                srcShader.setSampler("Bright", bT.getColorTextureId());
                srcShader.setSampler("Depth", main.getDepthTextureId());
                quad(srcShader);
                if (se && flags != 0) SeLens.debugSrc();   // logs once per 5 s what the star finder found
            }
            if (shadowMode != 0) { // remember where the star is in world space so shadows survive looking away from it
                RenderTarget prevL = lightT[lightI], curL = lightT[1 - lightI];
                curL.bindWrite(true);
                lightShader.setSampler("Src", sT.getColorTextureId());
                lightShader.setSampler("PrevL", prevL.getColorTextureId());
                lightShader.safeGetUniform("InvProj").set(new Matrix4f(proj).invert());
                lightShader.safeGetUniform("InvView").set(new Matrix4f(view).invert());
                quad(lightShader);
                lightI = 1 - lightI;
            }
            if (flags != 0) {
                int fxFlags = flags, sprTex = bT.getColorTextureId();   // Spr is unused (flag off) in style 0: bind any texture that is not the render target
                if (se) {
                    SeLens.render(main, bT, sT, hw, hh, raysOn, rays, raySize, rayBright, flare, seGhosts, sePseudo, flareBright, dirtOn, dirtBright, seRaysTex, seDirtTex);
                    fxFlags = 4 | (flags & 16);                           // the SE layer replaces the built-in rays / flare (the extras stay)
                    sprTex = SeLens.spr.getColorTextureId();
                }
                fT.bindWrite(true);
                fxShader.setSampler("Bright", bT.getColorTextureId());
                fxShader.setSampler("Src", sT.getColorTextureId());
                fxShader.setSampler("Spr", sprTex);
                fxShader.safeGetUniform("Rays").set((float) rays, raySize, rayBright, (float) fxFlags);
                fxShader.safeGetUniform("Screen").set((float) hw, (float) hh, flareBright, (float) flareStyle);
                fxShader.safeGetUniform("FxGrade").set(lensContrast, lensSat, (float) lxMask(), (float) ((System.nanoTime() / 1_000_000_000.0) % 3600.0));
                fxShader.safeGetUniform("FxA").set(lxStreakAmt, lxHaloAmt, lxPrismAmt, lxDropsAmt);
                fxShader.safeGetUniform("FxB").set(lxRingAmt, lxBloomAmt, lxHaloRadius, lxStreakLen);
                quad(fxShader);
            }
        }
        if (auto && (mode != 0 || shadowMode != 0)) {   // nothing to expose when the grade pass is only a passthrough
            RenderTarget prev = lum[li], cur = lum[1 - li];
            cur.bindWrite(true);
            lumShader.setSampler("DiffuseSampler", main.getColorTextureId());
            lumShader.setSampler("PrevLum", prev.getColorTextureId());
            lumShader.safeGetUniform("Adapt").set((float) Math.exp(-1.5 * dt * 1.2), lumInit ? 0f : 1f, (float) Math.exp(-1.0 * dt * 1.2), 0f);
            quad(lumShader);
            li = 1 - li; lumInit = true;
        }
        tmp.bindWrite(true);
        gradeShader.setSampler("DiffuseSampler", main.getColorTextureId());
        gradeShader.setSampler("Lum", lum[li].getColorTextureId());
        gradeShader.setSampler("Fx", fT.getColorTextureId());
        gradeShader.setSampler("Depth", main.getDepthTextureId());
        gradeShader.setSampler("Light", lightT[lightI].getColorTextureId());
        gradeShader.safeGetUniform("View").set(view);
        gradeShader.safeGetUniform("Proj").set(proj);
        gradeShader.safeGetUniform("InvProj").set(new Matrix4f(proj).invert());
        gradeShader.safeGetUniform("Shadow").set((float) shadowMode, shadowStrength, shadowRange, 0f);
        gradeShader.safeGetUniform("Star").set(sd.star[0], sd.star[1], sd.star[2], sd.star[3]);
        gradeShader.safeGetUniform("ShadowEx").set((float) shadowSteps, planetShadows ? 1f : 0f, (float) sd.count, 0f);
        for (int i = 0; i < ShadowData.MAX; i++) gradeShader.safeGetUniform("Occ" + i).set(sd.occ[i][0], sd.occ[i][1], sd.occ[i][2], sd.occ[i][3]);
        boolean hdr = mode == 1;
        gradeShader.safeGetUniform("Grade").set(exposure, hdr ? 1.05f : contrast, hdr ? 1.1f : saturation, (float) mode);
        gradeShader.safeGetUniform("Balance").set(hdr ? 0f : temp, hdr ? 0f : tint, auto ? 1f : 0f, (float) tonemap);
        float ig = intergalactic ? 1f : 0f; // intergalactic vision: more auto-exposure headroom, deeper blacks, faint ambient floor
        gradeShader.safeGetUniform("Extra").set(blackLevel * (1f - 0.4f * ig), -3f, maxBoost + 1.5f * ig, bgGlow + 0.15f * ig);
        gradeShader.safeGetUniform("Rays").set(0f, 0f, 0f, flags != 0 ? 1f : 0f);
        gradeShader.safeGetUniform("Ao").set((float) aoMode, aoStrength, aoRadius, (float) aoQuality);
        Csm.bind(gradeShader, csmOn, main.getDepthTextureId());
        quad(gradeShader);
        RenderTarget outT = tmp;
        if (postOn) outT = postPass(main, tmp, w, h, proj, view, cam.getPosition(), sd, csmOn);
        main.bindWrite(true);
        outT.blitToScreen(w, h);
        RenderSystem.enableDepthTest();
    }

    /** Post stack (fisheye, chromatic aberration, VHS, bodycam, DoF, god rays, sharpen, grain, vignette, cinema bars) on the graded frame. */
    /** Auto focus: measures the distance at the screen centre on the GPU and eases the stored focus toward it (no read-back). */
    static boolean focusPass(RenderTarget main, Matrix4f proj) {
        if (focusT[0] == null) for (int i = 0; i < 2; i++) focusT[i] = new TextureTarget(1, 1, false, Minecraft.ON_OSX);
        long now = System.nanoTime();
        double dt = focusNs == 0 ? 0.016 : Math.min(0.2, (now - focusNs) / 1e9);
        focusNs = now;
        if (!(postDof && dofAuto) || focusShader == null) { focusInit = false; return false; }   // next time it is switched on it snaps to the first measurement
        RenderTarget prev = focusT[fi], cur = focusT[1 - fi];
        cur.bindWrite(true);
        focusShader.setSampler("Depth", main.getDepthTextureId());
        focusShader.setSampler("PrevFocus", prev.getColorTextureId());
        focusShader.safeGetUniform("InvProj").set(new Matrix4f(proj).invert());
        focusShader.safeGetUniform("Focus").set((float) Math.exp(-dofSpeed * dt), focusInit ? 0f : 1f, 0.03f, 0f);
        quad(focusShader);
        fi = 1 - fi; focusInit = true;
        return true;
    }

    static RenderTarget postPass(RenderTarget main, RenderTarget src, int w, int h, Matrix4f proj, Matrix4f view, Vec3 camPos, ShadowData.Result sd, boolean csmOn) {
        boolean autoFocus = focusPass(main, proj);
        // CoD bloom and the real volumetric rays are rendered first (each into its own half-res target); the post shader only adds them
        RenderTarget bloomT = bloomOn ? Bloom.bloom(src, w, h, bloomThr, 0.5f * bloomThr + 0.05f, bloomScatter) : null;
        RenderTarget volT = postVolumetric ? Bloom.volumetric(main, w, h, proj, view, sd.star, csmOn, volmDensity, volmAniso, volmIntensity) : null;
        post2 = fit(post2, w, h, false, false);
        post2.bindWrite(true);
        ShaderInstance p = postShader;
        p.setSampler("DiffuseSampler", src.getColorTextureId());
        p.setSampler("Depth", main.getDepthTextureId());
        p.setSampler("Src", sT.getColorTextureId());
        p.setSampler("Focus", focusT[fi].getColorTextureId());
        p.setSampler("Bloom", (bloomT != null ? bloomT : sT).getColorTextureId());   // always bound; only read when the matching uniform is > 0
        p.setSampler("Vol", (volT != null ? volT : sT).getColorTextureId());
        p.safeGetUniform("Bloom0").set(bloomT != null ? bloomAmt * 1.5f : 0f, 0f, 0f, 0f);
        p.safeGetUniform("VolM").set(volT != null ? 1f : 0f, 0f, 0f, 0f);
        p.safeGetUniform("Proj").set(proj);
        p.safeGetUniform("InvProj").set(new Matrix4f(proj).invert());
        // bodycam = wide-angle fisheye barrel + a little chromatic aberration, vignette, grain and sharpening (+ the colour grade in the shader)
        float fish = Math.max(postFish, postBodycam ? bodycamFish : 0f);
        float ca = Math.max(postCa, postBodycam ? bodycamCa : 0f);
        float vig = Math.max(postVignette, postBodycam ? 0.40f : 0f);
        float grain = Math.max(postGrain, postBodycam ? 0.12f : 0f);
        float sharp = Math.max(postSharpen, postBodycam ? 0.25f : 0f);
        p.safeGetUniform("PostA").set(fish, ca, postVhs, (float) ((System.nanoTime() / 1_000_000_000.0) % 3600.0));
        p.safeGetUniform("PostB").set(vig, grain, postBodycam ? 1f : 0f, (float) w / (float) h);
        p.safeGetUniform("PostC").set(sharp, postLetterbox, 0f, 0f);
        p.safeGetUniform("Dof0").set(postDof ? 1f : 0f, dofFocus, dofAperture, dofMax);
        p.safeGetUniform("Dof1").set(dofDisp, dofSky, autoFocus ? 1f : 0f, 0f);
        p.safeGetUniform("Vol0").set(postVol ? 1f : 0f, volIntensity, volDecay, volLength);
        p.safeGetUniform("Star").set(sd.star[0], sd.star[1], sd.star[2], sd.star[3]);
        p.safeGetUniform("Screen").set((float) w, (float) h, 0f, 0f);
        double mdx = camPos.x - mbX, mdy = camPos.y - mbY, mdz = camPos.z - mbZ;
        boolean mbOk = mbValid && w == mbW && h == mbH && mdx * mdx + mdy * mdy + mdz * mdz < 64.0 * 64.0;   // teleport / floating-origin rebase: no history
        p.safeGetUniform("InvView").set(new Matrix4f(view).invert());
        p.safeGetUniform("PrevView").set(mbPrevView);
        p.safeGetUniform("PrevProj").set(mbPrevProj);
        p.safeGetUniform("CamDelta").set((float) mdx, (float) mdy, (float) mdz, mbOk ? 1f : 0f);
        // shutter = 1/60 s (180 deg at 30 fps look); scale > 1 at high fps so the blur does not vanish when the frame is short
        float mbDt = (float) Math.max(0.002, Math.min(0.1, mbFrameDt));
        float shutter = Math.max(0.25f, Math.min(6f, (1f / 60f) / mbDt));
        p.safeGetUniform("Mo").set(postMotion, 0.08f, 16f, shutter);
        p.safeGetUniform("MoMode").set((float) motionMode, 0f, 0f, 0f);
        // stars / sky have no parallax (they sit at infinity), so the shader pretends they are 1000 blocks away and scales the camera movement:
        // gain = wanted angle per frame (0.02 rad * slider) * 1000 / real movement. The effect is full from ~0.1 blocks/s up (slow flight still streaks).
        double mvL = Math.sqrt(mdx * mdx + mdy * mdy + mdz * mdz), mvV = mvL / mbDt;
        double mvF = mvV > 1e-9 ? Math.max(0.0, Math.min(1.0, (Math.log10(mvV) + 3.0) / 2.0)) : 0.0;
        p.safeGetUniform("MoStar").set(mvL > 1e-12 ? (float) (0.02 * motionStars * mvF * 1000.0 / mvL) : 0f, 0f, 0f, 0f);
        quad(p);
        mbPrevView.set(view); mbPrevProj.set(proj);
        mbX = camPos.x; mbY = camPos.y; mbZ = camPos.z; mbW = w; mbH = h; mbValid = true;
        return post2;
    }

    // ---------------------------------------------------------------- hook points (read these from ultraFLIGHT mixins / other mods)
    public static float limitPlanets() { return magPlanets; }
    public static float limitStars() { return magStars; }
    public static float limitClusters() { return magClusters; }
    public static float limitNebulae() { return magNebulae; }
    public static float limitGalaxies() { return magGalaxies; }
    public static float limitDeepSpace() { return magDeep; }
    public static boolean intergalacticVision() { return intergalactic; }
    public static float planetLightScale() { return planetLight; }
    public static float selfLuminosityScale() { return selfLum; }
    public static float thermalRadiationScale() { return thermal; }
    public static float cometTailScale() { return comets; }
    public static float auroraScale() { return auroras; }
    public static boolean distantPlanetScaleOn() { return distantPlanetOn; }
    public static float distantPlanetSize() { return distantPlanetSize; }

    // ---------------------------------------------------------------- GUI
    static String mag(double v) { int w = (int) Math.floor(v), f = (int) Math.round((v - w) * 100); if (f >= 100) { w++; f = 0; } return w + "m" + (f < 10 ? "0" : "") + f; }
    static String num(double v) { return Math.abs(v - Math.rint(v)) < 0.005 ? String.valueOf((long) Math.rint(v)) : String.format("%.2f", v); }

    // ---------------------------------------------------------------- planet info (solar_system.json + procedural estimates)
    static class Body { String id, name, parent; double r, gm, a, rot; boolean star; }

    /** Every body of the catalog ultraFLIGHT is using right now (procedural systems included); solar_system.json only until the first sky frame. */
    static List<Body> bodies;
    /** The bodies of the system the player is in (same star as the nearest body), this is what the Planet info page lists. */
    static List<Body> shown = new ArrayList<>();
    static int sel = -1;
    private static int bodiesVersion = -1;
    private static String shownRoot;
    /** Set every sky frame by ShadowData: the body that is nearest to the camera right now (null = unknown). */
    static volatile String nearestId;

    static Body byId(String id) { if (id == null || bodies == null) return null; for (Body b : bodies) if (b.id.equals(id)) return b; return null; }

    static String rootOf(Body b) {
        Body c = b; int guard = 0;
        while (c != null && c.parent != null && !c.star && guard++ < 16) { Body p = byId(c.parent); if (p == null) break; c = p; }
        return c == null ? null : c.id;
    }

    private static List<Body> loadJson() {
        List<Body> out = new ArrayList<>();
        for (String p : new String[]{"ultraflight/solar_system.json", "ufplus/solar_system.json"}) {
            try (var in = UfPlus.class.getClassLoader().getResourceAsStream(p)) {
                if (in == null) continue;
                JsonArray arr = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("bodies");
                for (JsonElement el : arr) {
                    JsonObject o = el.getAsJsonObject(); Body b = new Body();
                    b.id = o.get("id").getAsString(); b.name = o.get("displayName").getAsString();
                    b.parent = o.has("parentId") && !o.get("parentId").isJsonNull() ? o.get("parentId").getAsString() : null;
                    b.star = b.parent == null;
                    b.r = o.get("radiusMeters").getAsDouble(); b.gm = o.get("gravitationalParameterM3S2").getAsDouble();
                    b.a = o.has("orbit") ? o.getAsJsonObject("orbit").get("semiMajorAxisMeters").getAsDouble() : o.get("meanOrbitRadiusMeters").getAsDouble();
                    b.rot = o.get("rotationPeriodSeconds").getAsDouble();
                    out.add(b);
                }
                if (!out.isEmpty()) break;
            } catch (Exception ignored) { }
        }
        return out;
    }

    /** (Re)builds the body list when ultraFLIGHT's catalog changed, and the "shown" subset when the nearest body moved to another system. */
    static void loadBodies() {
        if (bodies == null || bodiesVersion != BodyCatalog.version()) {
            bodiesVersion = BodyCatalog.version();
            List<Body> l = BodyCatalog.read();
            bodies = l.isEmpty() ? loadJson() : l;
            shown = new ArrayList<>();          // the old Body objects are stale now
            shownRoot = null;
        }
        Body near = byId(nearestId);
        String root = near != null ? rootOf(near) : null;
        if (shown.isEmpty() || !Objects.equals(root, shownRoot)) {
            shownRoot = root;
            String selId = sel >= 0 && sel < shown.size() ? shown.get(sel).id : null;
            shown = new ArrayList<>();
            for (Body b : bodies) if (root == null || root.equals(rootOf(b))) shown.add(b);
            if (shown.isEmpty()) shown.addAll(bodies);
            sel = -1;
            if (selId != null) for (int i = 0; i < shown.size(); i++) if (shown.get(i).id.equals(selId)) sel = i;
            if (sel < 0 && near != null) for (int i = 0; i < shown.size(); i++) if (shown.get(i).id.equals(near.id)) sel = i;   // start on the body you are at
            if (sel < 0) { sel = 0; for (int i = 0; i < shown.size(); i++) if (shown.get(i).id.equals("earth")) sel = i; }
        }
    }

    static String[] kv(String key, String v) { return new String[]{TS(key), v}; }
    static String[] hdr(String key) { return new String[]{"#" + TS(key), ""}; }

    static List<String[]> info(Body b) {
        List<String[]> l = new ArrayList<>();
        Body par = byId(b.parent), star = null; double aStar = 0;
        boolean isStar = b.star;
        for (Body cur = b; !isStar && cur.parent != null; ) {
            Body p = byId(cur.parent);
            if (p == null) break;
            if (p.star) { star = p; aStar = cur.a; break; }
            cur = p;
        }
        boolean moon = par != null && !par.star;
        Planetology.Info pi = Planetology.analyse(b.id, b.r, b.gm, b.rot, isStar, moon, star != null ? star.gm : 0, star != null ? star.r : 0, aStar);
        String est = pi.estimated ? " *" : "";

        l.add(hdr("info.general"));
        l.add(kv("info.class", TS("cls." + pi.cls, pi.spectral) + est));
        l.add(kv("info.mass", String.format("%.3e kg  (%.4g %s)", pi.mass, pi.mass / (isStar ? Planetology.MSUN : Planetology.MEARTH), TS(isStar ? "unit.sun" : "unit.earth"))));
        l.add(kv("info.radius", String.format("%.1f km", pi.radius / 1000)));
        l.add(kv("info.gravity", String.format("%.2f m/s2  (%.2f g)", pi.gravity, pi.gravity / 9.80665)));
        l.add(kv("info.vesc", String.format("%.2f km/s", pi.vEsc / 1000)));
        l.add(kv("info.density", String.format("%.0f kg/m3", pi.density)));
        l.add(kv("info.rot", String.format("%.2f h", b.rot / 3600)));
        if (par != null) {
            double per = 2 * Math.PI * Math.sqrt(b.a * b.a * b.a / par.gm);
            l.add(kv("info.orbit", String.format("%s, %.4g km, %s %.2f d", par.name, b.a / 1000, TS("info.period"), per / 86400)));
        }
        l.add(hdr("info.thermal"));
        if (isStar) {
            l.add(kv("info.tphoto", Planetology.temp(pi.teff) + est));
            l.add(kv("info.lum", String.format("%.3g %s", pi.lum / Planetology.LSUN, TS("unit.sun")) + est));
        } else {
            l.add(kv("info.teq", Planetology.temp(pi.teq) + est));
            l.add(kv(pi.tempLabel, Planetology.temp(pi.tSurf) + est));
            l.add(kv("info.pressure", Planetology.pa(pi.pressure) + est));
            if (!Double.isNaN(pi.scaleHeight)) l.add(kv("info.scaleh", String.format("%.1f km", pi.scaleHeight / 1000) + est));
            l.add(hdr("info.atmosphere"));
            l.add(new String[]{"", pi.atmosphere.startsWith("none") ? TS("info.noatm") : pi.atmosphere + est});
        }
        l.add(hdr("info.elements"));
        l.add(new String[]{"", String.join(", ", pi.elements) + est});
        var mc = Minecraft.getInstance();
        if (mc.level != null && mc.player != null) {
            var h = mc.level.getBiome(mc.player.blockPosition());
            l.add(hdr("info.here"));
            l.add(kv("info.biome", h.unwrapKey().map(k -> k.location().toString()).orElse("?")));
            l.add(kv("info.biomet", String.format("%.2f%s", h.value().getBaseTemperature(), h.value().hasPrecipitation() ? ", " + TS("info.precip") : "")));
        }
        return l;
    }
}
