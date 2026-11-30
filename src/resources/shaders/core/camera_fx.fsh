#version 150
uniform sampler2D Bright;
uniform sampler2D Src;
uniform sampler2D Spr;   // SpaceEngine-style lens layer (linear HDR, half-res): sprites + pseudo lens, see SeLens
uniform vec4 Rays;   // x=style, y=size, z=brightness, w=flags (1 rays, 2 flare, 4 SpaceEngine layer)
uniform vec4 Screen; // x=w, y=h, z=flare brightness, w=flare style
uniform vec4 FxGrade; // x = lens contrast, y = lens saturation, z = extras mask (1 streak, 2 halo, 4 prism, 8 drops, 16 gravity ring, 32 bloom), w = time (s)
uniform vec4 FxA;     // x = streak, y = halo, z = prism, w = water drops   (strengths)
uniform vec4 FxB;     // x = gravity ring, y = soft bloom, z = halo radius (screen heights), w = streak length (screen widths)
in vec2 uv;
out vec4 fragColor;

const float PI = 3.14159265;

vec3 B(vec2 p, float lod){
  if (p.x < 0.0 || p.y < 0.0 || p.x > 1.0 || p.y > 1.0) return vec3(0.0);
  return textureLod(Bright, p, lod).rgb;
}
vec3 B(vec2 p){ return B(p, 0.0); }
vec3 spec(float t){ return 0.5 + 0.5 * cos(6.28318 * (t + vec3(0.0, 0.33, 0.67))); }

// ------------------------------------------------------------------ diffraction spikes
vec3 rays(){
  int s = int(Rays.x + 0.5); int arms = 4; float rot = 0.0, len = 1.0, fall = 4.0, alt = 1.0; vec3 tint = vec3(1.0);
  if (s == 0) { arms = 2; len = 1.9; fall = 3.0; tint = vec3(0.55, 0.8, 1.0); }
  else if (s == 1) { arms = 6; rot = 1.5708; tint = vec3(1.0, 0.95, 0.85); }
  else if (s == 2) { arms = 8; alt = 0.5; }
  else if (s == 3) { arms = 12; len = 0.8; fall = 5.0; alt = 0.6; }
  else if (s == 5) { rot = 0.7854; fall = 3.0; alt = 0.35; tint = vec3(0.85, 0.9, 1.0); }
  else if (s == 6) { arms = 6; rot = 0.2; len = 1.2; fall = 3.0; alt = 0.7; }
  else if (s == 7) { arms = 5; rot = 1.5708; tint = vec3(0.8, 1.0, 0.85); }
  else if (s == 8) { arms = 8; len = 1.6; fall = 6.0; alt = 0.3; tint = vec3(1.0, 0.7, 0.45); }
  else if (s == 9) { rot = 0.7854; len = 1.2; fall = 3.0; tint = vec3(1.0, 0.85, 0.65); }
  float aspect = Screen.x / Screen.y; vec3 acc = vec3(0.0);
  for (int k = 0; k < 12; k++) {
    if (k >= arms) break;
    float a = rot + 6.28318 * float(k) / float(arms);
    vec2 d = vec2(cos(a) / aspect, sin(a));
    float L = Rays.y * len * (((k & 1) == 0) ? 1.0 : alt) * 0.3;
    for (int i = 0; i < 32; i++) {
      // quadratic spacing = dense taps near the source; mip level follows the tap spacing so a point source becomes a
      // continuous spike instead of a string of beads
      float u = (float(i) + 0.5) / 32.0, t = u * u;
      float px = 2.0 * u / 32.0 * L * Screen.y;
      float lod = clamp(log2(max(px, 1.0)) - 0.5, 0.0, 3.0);
      float w = (pow(1.0 - t, fall) + 0.12 * (1.0 - t)) * 2.0 * u;
      acc += B(uv + d * t * L, lod) * w * mix(vec3(1.0), spec(t), 0.3) * (1.0 + 0.6 * lod) * 0.62;
    }
  }
  return acc * tint * Rays.z * 0.25;
}

vec2 srcPos(int k){ vec4 t = texture(Src, vec2((float(k) + 0.5) / 5.0, 0.5)); return vec2(t.r + t.g / 255.0, t.b + t.a / 255.0); }

// ------------------------------------------------------------------ lens flare
// Regular polygon "radius" metric: 1.0 on the edge, <1 inside. Blends to a circle with rnd (iris blade curvature).
float polyq(vec2 d, float r, float n, float rnd){
  float l = length(d);
  float an = 2.0 * PI / n;
  float bn = mod(atan(d.y, d.x) + an * 0.5, an) - an * 0.5;
  float q = l * cos(bn) / (r * cos(an * 0.5));
  return mix(q, l / r, rnd);
}

// One internal-reflection ghost: soft edge, brighter rim (defocused), per-channel radius = lateral chromatic dispersion.
vec3 ghost(vec2 d, float r, float n, float rnd, float soft, float inner, float disp){
  float q0 = n > 2.5 ? polyq(d, r, n, rnd) : length(d) / r;
  vec3 q = q0 * vec3(1.0 + disp, 1.0, 1.0 - disp);
  vec3 body = 1.0 - smoothstep(vec3(1.0 - soft), vec3(1.0 + soft * 0.35), q);
  vec3 shade = mix(vec3(inner), vec3(1.0), smoothstep(vec3(0.25), vec3(1.0), q));
  vec3 skirt = 0.06 * exp(-max(q - 1.0, 0.0) * 5.0);   // faint spill outside the rim
  return body * shade + skirt * (1.0 - body);
}

vec3 flareFor(vec2 sp){
  vec3 sc = B(sp);
  float I = smoothstep(0.02, 0.6, dot(sc, vec3(0.3333)));
  float edge = min(min(sp.x, 1.0 - sp.x), min(sp.y, 1.0 - sp.y));
  I *= smoothstep(0.0, 0.07, edge);                      // fade out instead of popping when the source leaves the frame
  if (I < 0.001) return vec3(0.0);
  vec3 col = sc / max(max(sc.r, max(sc.g, sc.b)), 1e-3);
  col = mix(col, vec3(1.0), 0.35);                       // very hot sources clip towards white

  int st = int(Screen.w + 0.5);
  float asp = Screen.x / Screen.y;
  vec2 A = vec2(asp, 1.0);
  vec2 p = uv * A, s = sp * A, c = vec2(0.5) * A;
  vec2 ax = c - s;                                       // flare axis: source -> optical center
  float dist = length(ax);
  vec2 ds = p - s; float d = length(ds);

  // ---- core: tight hot spot + wide glare skirts (bloom inside the optics)
  vec3 acc = col * (exp(-d * 85.0) * 0.9 + exp(-d * 19.0) * 0.22 + exp(-d * 5.5) * 0.055 + 0.0035 / (1.0 + d * d * 25.0));
  acc *= (st == 5) ? 1.25 : 1.0;

  // ---- per-style lens model
  float nb = 0.0, rnd = 0.0, soft = 0.28, inner = 0.45, disp = 0.035, sqx = 1.0, ringAmt = 0.04, size = 0.7 + 0.3 * Rays.y;
  int cnt = 7;
  if (st == 1) { nb = 6.0; rnd = 0.18; soft = 0.2; inner = 0.55; }          // 6-blade aperture ghosts
  else if (st == 2) { inner = 0.04; soft = 0.22; ringAmt = 0.09; }           // hollow ring ghosts
  else if (st == 3) { sqx = 0.32; soft = 0.35; inner = 0.5; ringAmt = 0.02; } // anamorphic oval ghosts
  else if (st == 4) { disp = 0.13; soft = 0.3; ringAmt = 0.07; }            // strong dispersion
  else if (st == 5) { cnt = 2; ringAmt = 0.0; soft = 0.4; }                 // minimal

  if (st == 3) {   // anamorphic blue streak
    acc += exp(-abs(ds.y) * 110.0) * exp(-abs(ds.x) * 1.5) * vec3(0.30, 0.52, 1.0) * 0.9 * (0.3 + 0.7 * smoothstep(0.0, 0.1, d));
  }

  // ghosts sit on the axis: position = source + axis * k (k<0 is behind the source, k>1 beyond the center)
  float K[7] = float[7](-0.38, 0.27, 0.58, 0.92, 1.32, 1.78, 2.4);
  float R[7] = float[7](0.024, 0.052, 0.033, 0.088, 0.047, 0.125, 0.072);
  float G[7] = float[7](0.55, 0.6, 0.8, 0.38, 0.5, 0.22, 0.3);
  vec3 T[7] = vec3[7](vec3(1.0, 0.78, 0.55), vec3(0.62, 0.78, 1.0), vec3(1.0, 0.62, 0.85), vec3(0.62, 1.0, 0.75),
                      vec3(1.0, 0.85, 0.5), vec3(0.6, 0.7, 1.0), vec3(1.0, 0.7, 0.6));
  for (int i = 0; i < 7; i++) {
    if (i >= cnt) break;
    vec2 g = s + ax * K[i];
    vec2 dd = p - g; dd.x *= sqx;
    float vig = 1.0 - smoothstep(0.5, 1.5, length(g - c));  // ghosts die off toward the frame corners
    vec3 gc = mix(vec3(1.0), T[i], 0.55) * col;
    acc += ghost(dd, R[i] * size, nb, rnd, soft, inner, disp) * gc * (G[i] * vig * 0.26);
  }

  // ---- halo ring: centered on the optical axis, passes through the source, rainbow fringed
  if (ringAmt > 0.0) {
    float R0 = clamp(dist, 0.14, 0.95);
    float rr = length(p - c);
    float w = 0.012 + 0.03 * R0;
    vec3 Rc = R0 * vec3(1.04, 1.0, 0.96);
    vec3 x = (vec3(rr) - Rc) / w;
    acc += exp(-x * x) * col * ringAmt * (0.5 + 0.5 * smoothstep(0.1, 0.6, dist));
  }

  // ---- veiling glare over the whole frame, centered on the source
  acc += col * 0.009 * exp(-d * 1.4);

  return acc * I * Screen.z;
}

float hash12(vec2 p){ vec3 p3 = fract(vec3(p.xyx) * 0.1031); p3 += dot(p3, p3.yzx + 33.33); return fract((p3.x + p3.y) * p3.z); }
// every bright object gets its own flare (sun, lit planets, lamps, lava...), up to 4
vec3 flare(){
  vec3 a = vec3(0.0);
  for (int k = 0; k < 4; k++) a += flareFor(srcPos(k)) * (1.0 - 0.18 * float(k));
  return a;
}
// ------------------------------------------------------------------ extra lens mechanics (each one is its own bit in FxGrade.z, all off by default)
// star intensity / colour, same rule as flareFor()
float starLight(vec2 sp, out vec3 col){
  vec3 sc = B(sp);
  float I = smoothstep(0.02, 0.6, dot(sc, vec3(0.3333)));
  float edge = min(min(sp.x, 1.0 - sp.x), min(sp.y, 1.0 - sp.y));
  I *= smoothstep(0.0, 0.07, edge);
  col = sc / max(max(sc.r, max(sc.g, sc.b)), 1e-3);
  col = mix(col, vec3(1.0), 0.35);
  if (sp.x + sp.y < 0.001) I = 0.0;                      // empty star slot
  return I;
}

// 1. anamorphic streak: every bright pixel is smeared sideways into a long blue horizontal line
vec3 xStreak(){
  vec3 acc = vec3(0.0); float ws = 0.0;
  for (int i = 0; i < 32; i++) {
    float u = (float(i) + 0.5) / 16.0 - 1.0;             // -1 .. 1
    float w = exp(-abs(u) * 3.2);
    acc += B(uv + vec2(u * FxB.w, 0.0), 2.0) * w; ws += w;
  }
  return acc / ws * vec3(0.38, 0.62, 1.0) * 7.0 * FxA.x;
}

// 2. spectral halo: refraction through ice crystals (22 degree halo). Red bends least, so the inner edge is red, the outer one blue.
vec3 xHalo(vec2 sp, vec3 col, float I){
  float asp = Screen.x / Screen.y;
  float d = length((uv - sp) * vec2(asp, 1.0));
  vec3 R = FxB.z * vec3(1.0, 1.022, 1.048);
  vec3 x = (vec3(d) - R) / (0.010 + 0.05 * FxB.z);
  return exp(-x * x) * mix(vec3(1.0), col, 0.4) * (I * FxA.y * 0.45);
}

// 3. prism dispersion: the bright pass is split into a spectrum that fans out away from the optical centre
vec3 xPrism(){
  vec2 c = vec2(0.5);
  vec3 acc = vec3(0.0);
  for (int i = 0; i < 12; i++) {
    float t = (float(i) + 0.5) / 12.0;
    acc += B(c + (uv - c) * (1.0 + (t - 0.5) * 0.12 * FxA.z + 0.0), 1.0) * spec(t * 0.8);
  }
  return acc * (2.2 / 12.0) * FxA.z;
}

// 4. water drops on the lens: every drop is a tiny lens that shows a minified, upside-down copy of the bright scene
vec3 xDrops(){
  float asp = Screen.x / Screen.y;
  const float CELL = 0.11;
  vec2 p = vec2(uv.x * asp, uv.y);
  vec2 id = floor(p / CELL);
  float h1 = hash12(id), h2 = hash12(id + 7.3), h3 = hash12(id + 19.1);
  vec3 o = vec3(0.0);
  if (h1 > 0.45) {
    float r = CELL * (0.16 + 0.2 * h2);
    vec2 dc = id * CELL + r + vec2(h3, h2) * (CELL - 2.0 * r);
    vec2 q = (p - dc) / r;
    float m = dot(q, q);
    float life = smoothstep(0.1, 0.5, 0.5 + 0.5 * sin(FxGrade.w * 0.15 + h1 * 40.0));   // drops come and go
    if (m < 1.0) {
      vec2 dcu = vec2(dc.x / asp, dc.y);
      vec2 su = dcu - vec2((p.x - dc.x) / asp, p.y - dc.y) * 10.0;                     // inverted + minified
      o = B(su, 1.0) * (1.0 - 0.6 * m) * 1.6 + vec3(smoothstep(0.6, 1.0, m) * 0.04);   // + faint bright rim
      o *= life * FxA.w;
    }
  }
  return o;
}

// 5. gravitational lens (Einstein ring): the lens equation maps every pixel back to the source plane, so the star itself
//    is painted as a thin ring around its own position and nearby bright objects get bent into arcs
vec3 xRing(vec2 sp, float I){
  float asp = Screen.x / Screen.y;
  vec2 A = vec2(asp, 1.0);
  vec2 th = (uv - sp) * A;
  float d2 = max(dot(th, th), 1e-5);
  const float E = 0.085;
  vec2 beta = th - th * (E * E / d2);
  vec3 s = B(sp + beta / A, 1.0);
  return s * exp(-sqrt(d2) / (E * 4.0)) * (I * FxB.x * 0.9);
}

// 6. soft bloom: wide, dim glow around everything bright
vec3 xBloom(){
  float asp = Screen.x / Screen.y;
  vec3 acc = vec3(0.0);
  for (int i = 0; i < 16; i++) {
    float r = sqrt((float(i) + 0.5) / 16.0);
    float a = float(i) * 2.39996323;
    acc += B(uv + vec2(cos(a) / asp, sin(a)) * (0.12 * r), 3.0) * (1.0 - 0.6 * r);
  }
  return acc * (2.5 / 16.0) * FxB.y;
}

void main(){
  int fl = int(Rays.w + 0.5); vec3 o = vec3(0.0);
  if ((fl & 1) != 0) o += rays();
  if ((fl & 2) != 0) o += flare();
  if ((fl & 4) != 0) o += texture(Spr, uv).rgb;
  int xm = int(FxGrade.z + 0.5);
  if ((fl & 16) != 0 && xm != 0) {
    if ((xm & 1) != 0) o += xStreak();
    if ((xm & 32) != 0) o += xBloom();
    if ((xm & 4) != 0) o += xPrism();
    if ((xm & 8) != 0) o += xDrops();
    if ((xm & 18) != 0) {
      for (int k = 0; k < 4; k++) {
        vec2 sp = srcPos(k);
        vec3 sc;
        float I = starLight(sp, sc);
        if (I < 0.001) continue;
        float f = 1.0 - 0.18 * float(k);
        if ((xm & 2) != 0) o += xHalo(sp, sc, I) * f;
        if ((xm & 16) != 0) o += xRing(sp, I) * f;
      }
    }
  }
  // contrast / saturation of the whole lens layer (rays, flares, ghosts, dirt, extras); 1.0 / 1.0 = unchanged
  if (abs(FxGrade.x - 1.0) > 0.001 || abs(FxGrade.y - 1.0) > 0.001) {
    float l = dot(o, vec3(0.2126, 0.7152, 0.0722));
    o = mix(vec3(l), o, FxGrade.y);
    o *= clamp(pow(max(l, 1e-4) / 0.25, FxGrade.x - 1.0), 0.0, 6.0);
  }
  // sqrt-encoded into an 8-bit target: keeps precision in the dark soft tails of the glow (decoded in camera_grade)
  vec3 e = sqrt(clamp(o * 0.5, 0.0, 1.0));
  e += (vec3(hash12(gl_FragCoord.xy), hash12(gl_FragCoord.xy + 17.0), hash12(gl_FragCoord.xy + 41.0)) - 0.5) / 255.0; // dither before 8-bit quantisation
  fragColor = vec4(e, 1.0);
}
