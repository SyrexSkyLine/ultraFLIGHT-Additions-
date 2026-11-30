#version 150
uniform sampler2D DiffuseSampler;   // graded frame (linear filtering)
uniform sampler2D Depth;            // main depth buffer
uniform sampler2D Src;              // 5x1 star finder (slot 4 = brightest star), fallback when the sky renderer gave no star direction
uniform sampler2D Bloom;            // CoD bloom (half-res, camera_bloom chain); only read when Bloom0.x > 0
uniform sampler2D Vol;              // real volumetric light shafts (half-res, sqrt-encoded, camera_vol); only read when VolM.x > 0
uniform sampler2D Focus;            // 1x1 auto-focus distance (log-encoded, written by camera_focus); only read when Dof1.z > 0.5
uniform mat4 Proj;
uniform mat4 InvProj;
uniform vec4 PostA;   // x = fisheye strength, y = chromatic aberration, z = VHS, w = time (s)
uniform vec4 PostB;   // x = vignette, y = grain, z = bodycam (0/1), w = aspect
uniform vec4 PostC;   // x = sharpen, y = letterbox bar size (0..0.4 of the height, split top/bottom)
uniform vec4 Dof0;    // x = on, y = focus distance (blocks), z = aperture, w = max blur radius (px at 1080p)
uniform vec4 Dof1;    // x = chromatic dispersion, y = sky blur multiplier, z = auto focus on (focus distance comes from the Focus texture)
uniform vec4 Bloom0;  // x = bloom intensity (0 = off)
uniform vec4 VolM;    // x = volumetric ray intensity (0 = off)
uniform vec4 Vol0;    // SCREEN-SPACE god rays: x = on, y = intensity, z = decay, w = ray length (0..1 of the way to the star)
uniform vec4 Star;    // view-space unit direction to the star (0 = unknown), w = angular radius
uniform vec4 Screen;  // x = width, y = height
uniform mat4 InvView;   // view -> camera-relative world (rotation only)
uniform mat4 PrevView;  // previous frame world -> view (rotation only)
uniform mat4 PrevProj;  // previous frame projection
uniform vec4 CamDelta;  // xyz = camera movement since last frame (blocks), w = history valid
uniform vec4 MoStar;   // x = gain applied to the camera movement for sky pixels (stars sit at infinity: no parallax, so the movement is exaggerated for them)
uniform vec4 MoMode;   // x = motion blur mode: 0 = camera rotation only (default), 1 = movement only (no blur when turning), 2 = camera + movement
uniform vec4 Mo;        // x = motion blur strength (0 = off), y = max blur length (uv), z = samples, w = shutter scale (shutter time / frame time)
in vec2 uv;
out vec4 fragColor;

const float SKY = 0.9995;
float gFocus = 20.0;   // focus distance used by coc(): the slider value, or the auto-focus result
float focusDist(){
  if (Dof1.z > 0.5) { vec4 t = texture(Focus, vec2(0.5)); return 0.1 * exp((t.r + t.g / 255.0) * log(60000.0)); }
  return Dof0.y;
}
float hash(vec2 p){ vec3 p3 = fract(vec3(p.xyx) * 0.1031); p3 += dot(p3, p3.yzx + 33.33); return fract((p3.x + p3.y) * p3.z); }
float luma(vec3 c){ return dot(c, vec3(0.299, 0.587, 0.114)); }
float linDepth(vec2 p){
  float d = texture(Depth, p).r;
  if (d >= SKY) return 6000.0;
  vec4 c = InvProj * vec4(p * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);
  return max(-c.z / c.w, 0.01);
}
// circle of confusion in pixels (thin-lens-like: grows with |z - focus| / z, scaled to resolution)
float coc(float z){
  float k = Dof0.z * 18.0 * abs(1.0 - gFocus / z) * (Screen.y / 1080.0);
  if (z >= 5999.0) k *= Dof1.y;
  return clamp(k, 0.0, Dof0.w * (Screen.y / 1080.0));
}
vec3 tap(vec2 p, vec2 oR, vec2 oG, vec2 oB, vec2 ca){
  return vec3(texture(DiffuseSampler, p + oR + ca).r, texture(DiffuseSampler, p + oG).g, texture(DiffuseSampler, p + oB - ca).b);
}
const mat3 RGB2YIQ = mat3(0.299, 0.596, 0.211, 0.587, -0.274, -0.523, 0.114, -0.322, 0.312);
const mat3 YIQ2RGB = mat3(1.0, 1.0, 1.0, 0.956, -0.272, -1.106, 0.621, -0.647, 1.703);

void main(){
  float t = PostA.w, asp = PostB.w;
  vec2 px = 1.0 / Screen.xy;
  // ---- fisheye / bodycam lens: barrel warp, scaled so the corners stay inside the picture (no black borders)
  vec2 p = uv;
  if (PostA.x > 0.001) {
    vec2 d = (uv - 0.5) * vec2(asp, 1.0);
    float r2 = dot(d, d), r2max = 0.25 * (asp * asp + 1.0);
    d *= (1.0 + PostA.x * r2) / (1.0 + PostA.x * r2max);
    p = d / vec2(asp, 1.0) + 0.5;
  }
  // ---- bodycam: tiny handheld wobble (the fisheye zoom hides the edge)
  if (PostB.z > 0.5) {
    p += vec2(sin(t * 1.7) + sin(t * 3.1 + 1.0), cos(t * 1.3) + sin(t * 2.7 + 2.0)) * 0.00035;
  }
  // ---- VHS: line wobble, tracking band at the bottom, a slow rolling glitch band
  float vhs = PostA.z;
  if (vhs > 0.001) {
    float line = floor(p.y * Screen.y * 0.5);
    p.x += (hash(vec2(line, floor(t * 30.0))) - 0.5) * 0.0025 * vhs;
    float band = smoothstep(0.10, 0.0, p.y);
    p.x += band * (sin(p.y * 90.0 + t * 20.0) * 0.008 + (hash(vec2(line, floor(t * 25.0))) - 0.5) * 0.03) * vhs;
    float roll = smoothstep(0.035, 0.0, abs(p.y - fract(t * 0.06)));
    p.x += roll * 0.015 * vhs * sin(p.y * 400.0 + t * 8.0);
  }
  // ---- chromatic aberration (radial) + DoF with per-channel (dispersion) blur radius
  vec2 cd = (p - 0.5) * vec2(asp, 1.0);
  vec2 ca = (p - 0.5) * dot(cd, cd) * PostA.y * 0.06;
  vec3 col;
  float z = 0.0;
  if (Dof0.x > 0.5) {
    gFocus = focusDist();
    z = linDepth(p);
    float c0 = coc(z);
    if (c0 < 0.6) col = tap(p, vec2(0.0), vec2(0.0), vec2(0.0), ca);
    else {
      vec3 acc = tap(p, vec2(0.0), vec2(0.0), vec2(0.0), ca), ws = vec3(1.0);
      float rot = hash(gl_FragCoord.xy) * 6.2831853;
      const int N = 28;
      for (int i = 0; i < N; i++) {
        float r = sqrt((float(i) + 0.5) / float(N));
        float a = float(i) * 2.39996323 + rot;
        vec2 o = vec2(cos(a), sin(a)) * r * c0 * px;
        float sc = coc(linDepth(p + o));
        float w = clamp(sc / max(r * c0, 0.5) + 0.05, 0.0, 1.0);        // sharper neighbours do not bleed into a blurred pixel
        vec2 oR = o * (1.0 + Dof1.x), oB = o * (1.0 - Dof1.x);
        acc += tap(p, oR, o, oB, ca) * w;
        ws += w;
      }
      col = acc / ws;
    }
  } else col = tap(p, vec2(0.0), vec2(0.0), vec2(0.0), ca);

  // ---- motion blur: per-pixel velocity from depth + last frame's camera (rotation AND movement), blur along it
  if (Mo.x > 0.001 && CamDelta.w > 0.5) {
    float dd = texture(Depth, p).r;
    vec4 vp4 = InvProj * vec4(p * 2.0 - 1.0, (dd >= SKY ? 1.0 : dd * 2.0 - 1.0), 1.0);
    vec3 vv = vp4.xyz / vp4.w;
    bool isSky = dd >= SKY;
    if (isSky) vv = normalize(vv) * 1000.0;                           // sky / stars: pretend 1000 blocks away
    vec3 wp = (InvView * vec4(vv, 1.0)).xyz;                          // this frame's camera-relative world
    vec3 cdl = CamDelta.xyz * (isSky ? MoStar.x : 1.0);               // stars: movement scaled up so they streak even at slow speed
    vec4 pq;
    if (MoMode.x < 0.5) pq = PrevProj * vec4((PrevView * vec4(wp, 1.0)).xyz, 1.0);                       // 0: turning only (no translation)
    else if (MoMode.x < 1.5) pq = Proj * vec4(transpose(mat3(InvView)) * (wp + cdl), 1.0);     // 1: translation only (rotation stays the current one)
    else pq = PrevProj * vec4((PrevView * vec4(wp + cdl, 1.0)).xyz, 1.0);                      // 2: both
    if (pq.w > 0.01) {
      vec2 vel = p - (pq.xy / pq.w * 0.5 + 0.5);
      // Walking / flying forward: every pixel streams away from ONE point (where you are heading) and the flow there is exactly zero, which used to leave
      // a round blur-free spot on the screen. Below a minimum streak length the flow is replaced by a radial one pointing away from that point.
      float mvl = length(CamDelta.xyz);
      if (MoMode.x > 0.5 && mvl > 1e-6) {
        vec3 dv = transpose(mat3(InvView)) * CamDelta.xyz;                       // camera movement in the current view space
        vec3 fd = dv.z < 0.0 ? dv : -dv;                                         // heading, flipped so it always points in front of the camera
        vec4 fc = Proj * vec4(fd, 0.0);
        vec2 foe = fc.w > 1e-5 ? fc.xy / fc.w * 0.5 + 0.5 : vec2(0.5);
        vec2 rv = (p - foe) * vec2(PostB.w, 1.0);
        float rl = length(rv);
        vec2 rdir = rl > 1e-5 ? normalize(rv) / vec2(PostB.w, 1.0) : vec2(0.0, 1.0);
        rdir = normalize(rdir);
        float minV = 0.006 * smoothstep(0.0005, 0.03, mvl);                     // streak floor (uv), 0 when standing still
        float l0 = length(vel);
        if (l0 < minV) vel = mix(rdir * minV, vel, l0 / max(minV, 1e-6));
      }
      float px1 = length(vel * Screen.xy);
      if (px1 * Mo.w > 1.5) {                                                // below ~1.5 px = TAA jitter / noise, leave it sharp
        float l = length(vel);
        vel *= min(1.0, Mo.y / (l * Mo.w)) * Mo.x * Mo.w;   // blur = motion during the SHUTTER time: same look at 60 and 240 fps
        float jn = hash(gl_FragCoord.xy + fract(t) * 17.0);
        int n = clamp(int(Mo.z), 4, 24);
        vec3 acc = vec3(0.0);
        for (int i = 0; i < 24; i++) {
          if (i >= n) break;
          float f = (float(i) + jn) / float(n) - 0.5;
          acc += texture(DiffuseSampler, p + vel * f).rgb;
        }
        col = mix(col, acc / float(n), smoothstep(1.5, 6.0, px1 * Mo.w));    // fade in so slow drifts do not shimmer
      }
    }
  }

  // ---- VHS colour: chroma smeared sideways, scanlines, static, tape tint
  if (vhs > 0.001) {
    vec3 yiq = RGB2YIQ * col;
    vec2 iq = vec2(0.0);
    for (int k = -3; k <= 3; k++) iq += (RGB2YIQ * texture(DiffuseSampler, p + vec2(float(k) * 2.5 * px.x, 0.0)).rgb).yz;
    iq /= 7.0;
    col = YIQ2RGB * vec3(yiq.x, mix(yiq.yz, iq, 0.85 * vhs));
    col *= 1.0 - 0.16 * vhs * (0.5 + 0.5 * sin(p.y * Screen.y * 3.14159));
    float line = floor(p.y * Screen.y * 0.5);
    if (hash(vec2(line, floor(t * 60.0))) > 0.996) col += 0.25 * vhs;       // white dropout streaks
    col += (hash(gl_FragCoord.xy + fract(t) * 91.7) - 0.5) * 0.10 * vhs;
    col = mix(col, col * vec3(1.04, 0.98, 1.06) * 0.95 + 0.02, vhs);
  }
  // ---- bodycam grade: slightly washed, a bit punchy, camera-sensor feel
  if (PostB.z > 0.5) {
    col = mix(vec3(luma(col)), col, 0.80);                              // slightly washed
    col = (col - 0.5) * 1.10 + 0.5;                                     // a bit punchy
    col = col * 0.94 + 0.03;                                            // lifted blacks, softly clipped whites
    col = mix(col, col / (1.0 + 0.18 * col), 0.6);
    col *= vec3(0.97, 1.0, 0.96);                                       // cheap-sensor green-ish cast
    col += (hash(gl_FragCoord.xy * 0.5 + fract(t * 3.0) * 51.0) - 0.5) * 0.045 * (1.0 - luma(col));   // sensor noise, strongest in the shadows
  }

  // ---- CoD bloom: the blurred glow chain computed by camera_bloom, added on top of the frame
  if (Bloom0.x > 0.001) col += texture(Bloom, p).rgb * Bloom0.x;

  // ---- REAL volumetric rays: light scattered in the air, shadowed by the cascaded shadow maps (camera_vol)
  if (VolM.x > 0.001) { float vs = texture(Vol, p).r; col += vec3(1.0, 0.93, 0.78) * vs * vs * VolM.x; }

  // ---- SCREEN-SPACE god rays: radial march toward the star on the screen, light only comes from the sky near the star, geometry carves shafts
  if (Vol0.x > 0.5) {
    vec2 sun = vec2(-9.0); bool ok = false;
    if (dot(Star.xyz, Star.xyz) > 0.5) {
      vec4 q = Proj * vec4(normalize(Star.xyz), 0.0);
      if (q.w > 0.0) { sun = q.xy / q.w * 0.5 + 0.5; ok = true; }
    } else {
      vec4 s = texture(Src, vec2(0.9, 0.5));
      if (dot(s, vec4(1.0)) > 0.0) { sun = vec2(s.r + s.g / 255.0, s.b + s.a / 255.0); ok = true; }
    }
    if (ok) {
      float edge = max(abs(sun.x - 0.5), abs(sun.y - 0.5)) * 2.0;
      float fade = 1.0 - smoothstep(1.0, 2.6, edge);
      if (fade > 0.001) {
        const int N = 48;
        vec2 stepv = (sun - p) * Vol0.w / float(N);
        float jit = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
        vec2 s = p + stepv * jit;
        float w = 1.0, acc = 0.0;
        for (int i = 0; i < N; i++) {
          s += stepv;
          bool open = s.x < 0.0 || s.y < 0.0 || s.x > 1.0 || s.y > 1.0 || texture(Depth, s).r >= SKY;
          vec2 g = (s - sun) * vec2(asp, 1.0);
          acc += open ? exp(-dot(g, g) * 5.0) * w : 0.0;
          w *= Vol0.z;
        }
        acc /= float(N);
        col += vec3(1.0, 0.93, 0.78) * acc * Vol0.y * fade * 1.6;
      }
    }
  }

  // ---- sharpen (unsharp mask on the 4 direct neighbours)
  if (PostC.x > 0.001) {
    vec3 bl = (texture(DiffuseSampler, p + vec2(px.x, 0.0)).rgb + texture(DiffuseSampler, p - vec2(px.x, 0.0)).rgb
             + texture(DiffuseSampler, p + vec2(0.0, px.y)).rgb + texture(DiffuseSampler, p - vec2(0.0, px.y)).rgb) * 0.25;
    col += (col - bl) * PostC.x * 1.5;
  }

  // ---- vignette + grain (last, so they sit on top of everything)
  vec2 vd = (uv - 0.5) * vec2(asp, 1.0) * 1.1;
  col *= 1.0 - PostB.x * smoothstep(0.35, 1.05, length(vd));
  col += (hash(gl_FragCoord.xy + fract(t * 7.0) * 113.0) - 0.5) * PostB.y * 0.22 * (0.4 + luma(col));
  // ---- cinema bars
  float bar = PostC.y * 0.5;
  col *= (bar > 0.0005 && (uv.y < bar || uv.y > 1.0 - bar)) ? 0.0 : 1.0;
  fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
