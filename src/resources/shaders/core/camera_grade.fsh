#version 150
uniform sampler2D DiffuseSampler;
uniform sampler2D Lum;
uniform sampler2D Fx;
uniform sampler2D Depth;
uniform sampler2D Light;
uniform mat4 View;     // world -> view rotation
uniform mat4 Proj;
uniform mat4 InvProj;
uniform vec4 Shadow;  // x=mode (0 off, 1 screen-space RT, 2 soft, 3 hybrid contact+long, 4 area-light penumbra, 5 CSM = hidden from the menu), y=strength, z=range (blocks)
uniform vec4 Star;    // xyz = view-space unit direction to the star (0,0,0 = unknown), w = star angular radius (rad)
uniform vec4 ShadowEx;// x = ray steps (quality), y = planet shadows on, z = number of occluders in use
uniform vec4 Occ0;    // planets/moons that currently overlap the star in the sky: xyz = view-space unit dir, w = angular radius (rad)
uniform vec4 Occ1;
uniform vec4 Occ2;
uniform vec4 Occ3;
uniform vec4 Occ4;
uniform vec4 Occ5;
uniform sampler2D Cas0; uniform sampler2D Cas1; uniform sampler2D Cas2; uniform sampler2D Cas3; uniform sampler2D Cas4; uniform sampler2D Cas5;
uniform mat4 CasM0; uniform mat4 CasM1; uniform mat4 CasM2; uniform mat4 CasM3; uniform mat4 CasM4; uniform mat4 CasM5; // camera-relative world -> cascade clip
uniform vec4 Ao;       // x = mode (0 off, 1 SSAO, 2 GTAO), y = strength, z = radius (blocks), w = quality (1..4)
uniform vec4 Csm;      // x = cascades in use (0 = CSM unavailable), y = map resolution, z = shadow distance (blocks)
uniform vec4 CasFarA;  // view depth where cascades 0..3 end
uniform vec4 CasFarB;  // cascades 4..5
uniform vec4 CasRadA;  // half-size (blocks) of cascades 0..3
uniform vec4 CasRadB;
uniform vec4 Grade;   // x=exposure EV, y=contrast, z=saturation, w=mode (0 off,1 hdr,2 custom)
uniform vec4 Extra;   // x=black level, y=auto min EV, z=auto max EV, w=background glow
uniform vec4 Balance; // x=temp, y=tint, z=auto exposure, w=tonemap id
uniform vec4 Rays;    // x=style, y=size, z=brightness, w=flags (1 rays, 2 flare)
uniform vec4 Screen;  // x=w, y=h, z=flare brightness
in vec2 uv;
out vec4 fragColor;

float luma(vec3 c){ return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
const mat3 AIN = mat3(0.59719,0.07600,0.02840, 0.35458,0.90834,0.13383, 0.04823,0.01566,0.83777);
const mat3 AOUT = mat3(1.60475,-0.10208,-0.00327, -0.53108,1.10813,-0.07276, -0.07367,-0.00605,1.07602);
const mat3 GIN = mat3(0.842479062253094,0.0423282422610123,0.0423756549057051, 0.0784335999999992,0.878468636469772,0.0784336, 0.0792237451477643,0.0791661274605434,0.879142973793104);
const mat3 GOUT = mat3(1.19687900512017,-0.0528968517574562,-0.0529716355144438, -0.0980208811401368,1.15190312990417,-0.0980434501171241, -0.0990297440797205,-0.0989611768448433,1.15107367264116);
vec3 agx(vec3 v, bool punchy){
  v = GIN * v; v = clamp(log2(max(v, vec3(1e-10))), -12.47393, 4.026069);
  v = (v + 12.47393) / 16.499999;
  vec3 x2 = v*v, x4 = x2*x2;
  v = 15.5*x4*x2 - 40.14*x4*v + 31.96*x4 - 6.868*x2*v + 0.4298*x2 + 0.1191*v - 0.00232;
  if (punchy) { float l = luma(v); v = pow(max(v, vec3(0.0)), vec3(1.35)); v = l + 1.4 * (v - l); }
  return clamp(GOUT * v, 0.0, 1.0);
}
vec3 hable(vec3 x){ return ((x*(0.15*x+0.05)+0.004)/(x*(0.15*x+0.5)+0.06)) - 0.0667; }
vec3 oetf709(vec3 l){ l = clamp(l,0.0,1.0); return mix(1.099*pow(l,vec3(0.45))-0.099, 4.5*l, vec3(lessThan(l, vec3(0.018)))); }
vec3 oetfSrgb(vec3 l){ l = clamp(l,0.0,1.0); return mix(1.055*pow(l,vec3(1.0/2.4))-0.055, 12.92*l, vec3(lessThan(l, vec3(0.0031308)))); }
vec3 gam(vec3 l){ return pow(clamp(l,0.0,1.0), vec3(1.0/2.2)); }
vec3 lottes(vec3 x){
  vec3 a = vec3(1.6), d = vec3(0.977), hm = vec3(8.0), mi = vec3(0.18), mo = vec3(0.267);
  vec3 b = (-pow(mi,a) + pow(hm,a)*mo) / ((pow(hm,a*d) - pow(mi,a*d)) * mo);
  vec3 c = (pow(hm,a*d)*pow(mi,a) - pow(hm,a)*pow(mi,a*d)*mo) / ((pow(hm,a*d) - pow(mi,a*d)) * mo);
  return pow(x,a) / (pow(x,a*d)*b + c);
}
vec3 uchimura(vec3 x){
  float P = 1.0, a = 1.0, m = 0.22, l = 0.4, c = 1.33, b = 0.0;
  float l0 = ((P-m)*l)/a, S0 = m+l0, S1 = m+a*l0, C2 = (a*P)/(P-S1), CP = -C2/P;
  vec3 w0 = 1.0 - smoothstep(vec3(0.0), vec3(m), x), w2 = step(vec3(m+l0), x), w1 = 1.0 - w0 - w2;
  vec3 T = m*pow(x/m, vec3(c)) + b, S = P - (P-S1)*exp(CP*(x-S0)), L = m + a*(x-m);
  return T*w0 + L*w1 + S*w2;
}
vec3 neutral(vec3 c){
  float sc = 0.76, desat = 0.15, x = min(c.r, min(c.g, c.b));
  c -= (x < 0.08 ? x - 6.25*x*x : 0.04);
  float peak = max(c.r, max(c.g, c.b));
  if (peak < sc) return c;
  float d = 1.0 - sc, np = 1.0 - d*d/(peak + d - sc);
  c *= np / peak;
  return mix(c, vec3(np), 1.0 - 1.0/(desat*(peak - np) + 1.0));
}
vec3 bedrock(vec3 color){
  color = max(color, vec3(0.0)) * 1.4;
  float l = max(luma(color), 1e-6);
  vec3 a = color * (color + 0.0245786) - 0.000090537, b = color * (0.983729 * color + 0.4329510) + 0.238081;
  vec3 perChan = max(a / b, vec3(0.0)) * 1.0165;
  vec3 la = vec3(l) * (vec3(l) + 0.0245786) - 0.000090537, lb = vec3(l) * (0.983729 * vec3(l) + 0.4329510) + 0.238081;
  float lt = max(la.x / lb.x, 0.0) * 1.0165;
  vec3 r = mix(color * (lt / l), perChan, 0.30);
  r = mix(r, vec3(luma(r)), smoothstep(0.65, 1.15, luma(r)) * 0.35);
  float sat = (max(r.r, max(r.g, r.b)) - min(r.r, min(r.g, r.b))) / max(max(r.r, max(r.g, r.b)), 1e-4);
  r = mix(vec3(luma(r)), r, 1.0 + 0.12 * (1.0 - sat));
  return oetfSrgb(clamp(r * 0.985 + 0.004, 0.0, 1.0));
}
vec3 bliss(vec3 c){
  c *= 1.15; c = c * mat3(1.0,0.05,0.01, 0.02,1.0,0.02, 0.0,0.03,1.0);
  float a = 1.6, d = 0.977, hm = 8.0, mi = 0.18, mo = 0.22;
  float b = (-pow(mi,a) + pow(hm,a)*mo) / ((pow(hm,a*d) - pow(mi,a*d)) * mo);
  float k = (pow(hm,a*d)*pow(mi,a) - pow(hm,a)*pow(mi,a*d)*mo) / ((pow(hm,a*d) - pow(mi,a*d)) * mo);
  vec3 z = pow(max(c, vec3(0.0)), vec3(a));
  return oetfSrgb(clamp(z / (pow(z, vec3(d)) * b + k), 0.0, 1.0));
}
vec3 itAgx(vec3 v){
  v = GIN * v * 9.5; v = clamp(log2(max(v, vec3(1e-10))), -8.0, 6.0); v = (v + 8.0) / 14.0;
  vec3 x2 = v*v, x4 = x2*x2;
  v = -17.86*x4*x2*v + 78.01*x4*x2 - 126.7*x4*v + 92.06*x4 - 28.72*x2*v + 4.361*x2 - 0.1718*v + 0.002857;
  float l = luma(v); v = pow(max(v, vec3(0.0)), vec3(1.35)); v = l + 1.35 * (v - l);
  return clamp(GOUT * v, 0.0, 1.0);
}
vec3 drago(vec3 c){
  float l = luma(c), wl = l / 1.0223, lb = log(0.85) / log(0.5);
  float dl = log(1.0 + wl) / log(2.0 + 8.0 * pow(wl, lb)) / log(1.0 + 1.0223);
  return oetfSrgb(clamp(c * (max(dl, 1e-6) / max(l, 1e-6)), 0.0, 1.0));
}
vec3 jodie(vec3 c){
  float l = luma(c); vec3 pc = c / (1.0 + c); float ml = l / (1.0 + l);
  vec3 r = mix(c * (ml / max(l, 1e-6)), pc, pc * pc);
  return oetfSrgb(clamp(pow(max(r, vec3(0.0)), vec3(0.96)), 0.0, 1.0));
}
vec3 seus(vec3 c){
  c *= 1.25; vec3 W = vec3(11.2);
  vec3 t = ((c*(0.15*c+0.05)+0.004)/(c*(0.15*c+0.5)+0.06)) - 0.02/0.3;
  vec3 w = ((W*(0.15*W+0.05)+0.004)/(W*(0.15*W+0.5)+0.06)) - 0.02/0.3;
  return oetfSrgb(clamp(t / w, 0.0, 1.0));
}
vec3 tonemap(vec3 c, int id){
  if (id == 0) { c *= 0.6; return gam((c*(2.51*c+0.03))/(c*(2.43*c+0.59)+0.14)); }
  if (id == 1) { c = AIN * (c / 0.6); vec3 a = c*(c+0.0245786)-0.000090537; vec3 b = c*(0.983729*c+0.4329510)+0.238081; return gam(AOUT * (a/b)); }
  if (id == 2) return agx(c, false);
  if (id == 3) return agx(c, true);
  if (id == 4) return gam(1.0 - exp(-c * 1.25 / max(1.0, luma(c) * 0.15 + 0.85)));
  if (id == 5) return gam(1.0 - exp(-c));
  if (id == 6) { vec3 x = max(vec3(0.0), c - 0.004); return clamp((x*(6.2*x+0.5))/(x*(6.2*x+1.7)+0.06), 0.0, 1.0); }
  if (id == 7) return gam(hable(c * 2.0) / hable(vec3(11.2)));
  if (id == 8) return oetf709(c);
  if (id == 9) return gam(c / (1.0 + c));
  if (id == 10) return gam(c * (1.0 + c / 16.0) / (1.0 + c));
  if (id == 16) return bedrock(c);
  if (id == 17) return bliss(c);
  if (id == 18) { c *= 1.25; return oetfSrgb(clamp((c*(0.22*c+0.03))/(c*(0.22*c+0.3)+0.06), 0.0, 1.0)); }
  if (id == 19) return itAgx(c);
  if (id == 20) return drago(c);
  if (id == 21) { float l = luma(c); float sl = 0.2 * 1.0; float ml = sl / (1.0 + sl); return oetfSrgb(clamp(c * (ml / max(l, 1e-6)), 0.0, 1.0)); }
  if (id == 22) return jodie(c);
  if (id == 23) return seus(c);
  if (id == 24) { c *= 1.15; vec3 x = max(vec3(0.0), c - 0.004); return clamp((x*(6.2*x+0.5))/(x*(6.2*x+1.7)+0.06), 0.0, 1.0); }
  if (id == 12) return gam(lottes(c));
  if (id == 13) return gam(uchimura(c));
  if (id == 14) return gam(neutral(c));
  if (id == 15) return gam(c);
  return oetfSrgb(c);
}
vec3 vpos(vec2 u, float d){ vec4 c = InvProj * vec4(u * 2.0 - 1.0, d * 2.0 - 1.0, 1.0); return c.xyz / c.w; }
float unpack16(vec2 p){ return ((p.x * 255.0 * 256.0 + p.y * 255.0) / 65535.0) * 2.0 - 1.0; }
// One ray march from P toward the star. Returns occlusion 0..1.
// penK scales the constant part of the penumbra, penT is how fast it widens with ray distance t.
float march(vec3 P, vec3 L, float dist, float ndl, float range, int steps, bool soft, float penK, float penT, float jit){
  float hit = 0.0;
  float nearScale = max(1.0, dist * 0.015);
  for (int i = 0; i < steps; i++) {
    float f = (float(i) + jit) / float(steps);
    float t = range * f * f + 0.05 * nearScale;              // denser near the surface, reaches far asteroids/terrain
    vec3 Pi = P + L * t;
    vec4 q = Proj * vec4(Pi, 1.0);
    if (q.w <= 0.0) break;
    vec2 u2 = q.xy / q.w * 0.5 + 0.5;
    if (u2.x < 0.0 || u2.y < 0.0 || u2.x > 1.0 || u2.y > 1.0) break;
    float sd = texture(Depth, u2).r;
    if (sd >= 0.99999) continue;
    float dz = vpos(u2, sd).z - Pi.z;                        // >0: scene surface is in front of the ray point
    float bias = (0.04 + t * 0.012 + dist * 0.004 * (1.0 - clamp(ndl, 0.0, 1.0))) * nearScale;
    float thick = 0.6 + t * 0.28 + dist * 0.08;
    if (!soft) { if (dz > bias && dz < thick) { hit = 1.0; break; } }
    else {                                                   // contact-hardening penumbra widens with ray distance
      float pen = (0.22 + dist * 0.02) * penK + t * penT;
      float oc = smoothstep(bias, bias + pen, dz) * (1.0 - smoothstep(thick, thick * 2.2, dz));
      hit = max(hit, oc * (1.0 - 0.35 * f));
    }
  }
  return hit;
}
// Upgraded N-step Screen-Space Ray-Traced shadow engine for planets, asteroids, ships, and terrain.
// Marches from every pixel toward the remembered star direction (camera_light pass) with distance-adaptive
// bias/thickness and contact-hardening penumbra.
float shadowTrace(vec2 u, float d){
  if (d >= 0.99999) return 1.0;
  vec3 L;
  if (dot(Star.xyz, Star.xyz) > 0.5) {
    L = normalize(Star.xyz);                                 // exact star direction from the sky renderer (view space)
  } else {                                                   // fallback: direction remembered from the screen-space star finder
    vec4 l0 = texture(Light, vec2(0.25, 0.5)), l1 = texture(Light, vec2(0.75, 0.5));
    if (l1.b < 0.5) return 1.0;                              // no star seen yet
    vec3 Lw = vec3(unpack16(l0.rg), unpack16(l0.ba), unpack16(l1.rg));
    L = normalize((View * vec4(Lw, 0.0)).xyz);
  }
  vec3 P = vpos(u, d);
  // facing term from depth derivatives: surfaces turned away from the star are in their own shadow
  vec3 dx = dFdx(P), dy = dFdy(P);
  vec3 N = normalize(cross(dx, dy));
  if (dot(N, -P) < 0.0) N = -N;                              // make the normal face the camera
  float dist = abs(P.z);
  float jump = max(length(dx), length(dy)) / max(dist, 0.1);
  float ndl = dot(N, L);
  float face = jump > 0.12 ? 1.0 : mix(1.0, smoothstep(-0.08, 0.25, ndl), 0.78);
  float range = max(Shadow.z, 1.0);
  float jit = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
  int steps = clamp(int(ShadowEx.x + 0.5), 8, 128);          // shadow quality slider
  int mode = int(Shadow.x + 0.5);
  float hit;
  if (mode == 3) {                                           // HYBRID: tight hard contact shadow + long soft march, combined
    float cr = min(clamp(4.0 + dist * 0.04, 4.0, 24.0), range);
    float hc = march(P, L, dist, ndl, cr, max(steps / 2, 8), false, 1.0, 0.35, jit);
    float hl = march(P, L, dist, ndl, range, max(steps / 2, 8), true, 1.0, 0.35, fract(jit * 7.31 + 0.5));
    hit = max(hc, hl * 0.9);
  } else if (mode == 4) {                                    // AREA LIGHT: penumbra grows with ray length and with the star's apparent size
    hit = march(P, L, dist, ndl, range, steps, true, 1.0, clamp(Star.w * 14.0, 0.2, 1.0), jit);
  } else {                                                   // 1 = hard, 2 = soft (original behaviour)
    hit = march(P, L, dist, ndl, range, steps, mode == 2 || mode == 5, 1.0, 0.35, jit);
  }
  return (1.0 - hit * Shadow.y) * mix(1.0, face, Shadow.y);
}
// ---- planet shadows: the star is a disc in the sky, a planet/moon in front of it is another disc.
// For anything near the camera the rays to the star are parallel, so the shadow is the fraction of the star disc
// that the occluders cover (exact circle-circle overlap, so umbra / penumbra / annular come out right).
float discCover(float R, float r, float d){      // fraction of disc R (star) covered by disc r (planet), centres d apart
  if (d >= R + r) return 0.0;
  if (d <= abs(r - R)) return r >= R ? 1.0 : (r * r) / (R * R);
  float a = acos(clamp((d * d + R * R - r * r) / (2.0 * d * R), -1.0, 1.0));
  float b = acos(clamp((d * d + r * r - R * R) / (2.0 * d * r), -1.0, 1.0));
  float A = R * R * (a - 0.5 * sin(2.0 * a)) + r * r * (b - 0.5 * sin(2.0 * b));
  return clamp(A / (3.14159265 * R * R), 0.0, 1.0);
}
vec4 occ(int i){ return i == 0 ? Occ0 : i == 1 ? Occ1 : i == 2 ? Occ2 : i == 3 ? Occ3 : i == 4 ? Occ4 : Occ5; }
float planetShadow(){
  if (ShadowEx.y < 0.5 || Star.w <= 0.0 || dot(Star.xyz, Star.xyz) < 0.5) return 1.0;
  vec3 s = normalize(Star.xyz);
  float cov = 0.0;
  for (int i = 0; i < 6; i++) {
    if (float(i) >= ShadowEx.z) break;
    vec4 o = occ(i);
    vec3 od = normalize(o.xyz);
    float d = atan(length(cross(s, od)), dot(s, od)); // stable for tiny angles (acos is not)
    cov += discCover(Star.w, o.w, d);
  }
  return 1.0 - clamp(cov, 0.0, 1.0);
}
float hash12(vec2 p){ vec3 p3 = fract(vec3(p.xyx) * 0.1031); p3 += dot(p3, p3.yzx + 33.33); return fract((p3.x + p3.y) * p3.z); }
// ---- CSM: cascaded shadow maps rendered from the star (see Csm.java)
mat4 casM(int i){ return i == 0 ? CasM0 : i == 1 ? CasM1 : i == 2 ? CasM2 : i == 3 ? CasM3 : i == 4 ? CasM4 : CasM5; }
float casZr(int i){ mat4 m = casM(i); return 1.0 / max(length(vec3(m[0][2], m[1][2], m[2][2])) * 0.5, 1e-6); }   // blocks per 0..1 depth unit of cascade i
float casFar(int i){ return i < 4 ? CasFarA[i] : CasFarB[i - 4]; }
float casRad(int i){ return i < 4 ? CasRadA[i] : CasRadB[i - 4]; }
float casTap(int i, vec2 p){
  if (i == 0) return texture(Cas0, p).r; if (i == 1) return texture(Cas1, p).r; if (i == 2) return texture(Cas2, p).r;
  if (i == 3) return texture(Cas3, p).r; if (i == 4) return texture(Cas4, p).r; return texture(Cas5, p).r;
}
const vec2 PK[8] = vec2[8](vec2(-0.613,0.617), vec2(0.170,-0.040), vec2(-0.299,0.791), vec2(0.645,0.493), vec2(-0.651,0.717), vec2(0.421,0.027), vec2(-0.817,-0.271), vec2(-0.705,-0.668));
float csmShadow(vec2 u, float d){
  vec3 P = vpos(u, d);
  vec3 dx = dFdx(P), dy = dFdy(P);                           // derivatives before any early return
  if (d >= 0.99999 || Csm.x < 0.5 || dot(Star.xyz, Star.xyz) < 0.5) return 1.0;
  vec3 L = normalize(Star.xyz);
  float vz = -P.z;
  if (vz > Csm.z) return 1.0;
  vec3 N = normalize(cross(dx, dy));
  if (dot(N, -P) < 0.0) N = -N;
  float jump = max(length(dx), length(dy)) / max(vz, 0.1);
  float ndl = dot(N, L);
  float face = jump > 0.12 ? 1.0 : mix(1.0, smoothstep(-0.08, 0.25, ndl), 0.78);
  int n = int(Csm.x + 0.5), ci = n - 1;
  for (int i = 0; i < 6; i++) { if (i >= n) break; if (vz <= casFar(i)) { ci = i; break; } }
  mat3 iv = transpose(mat3(View));                           // view -> camera-relative world
  vec3 Pw = iv * P, Nw = iv * N;
  float lit = 1.0;
  float ang = hash12(gl_FragCoord.xy) * 6.2831853;
  mat2 rot = mat2(cos(ang), sin(ang), -sin(ang), cos(ang));
  float ndc = clamp(ndl, 0.0, 1.0);
  float sinT = sqrt(max(0.0, 1.0 - ndc * ndc));
  float tanT = clamp(sinT / max(ndc, 0.05), 0.0, 8.0);
  for (int k = 0; k < 6; k++) {
    int c = ci + k; if (c >= n) break;
    float texel = 2.0 * casRad(c) / Csm.y;
    vec3 sc = (casM(c) * vec4(Pw + Nw * texel * (1.5 + 1.5 * sinT), 1.0)).xyz * 0.5 + 0.5;   // normal-offset bias grows at grazing angles
    if (sc.x < 0.02 || sc.y < 0.02 || sc.x > 0.98 || sc.y > 0.98 || sc.z > 1.0) continue;   // outside this cascade: try the next, coarser one
    float zr = casZr(c);                        // blocks per 0..1 depth unit
    float bias = (0.6 * texel + 0.9 * texel * tanT) / zr;                         // bias in blocks (texels + slope), then to depth units
    float sum = 0.0;
    for (int j = 0; j < 8; j++) sum += (sc.z - bias > casTap(c, sc.xy + rot * PK[j] * (2.0 / Csm.y))) ? 0.0 : 1.0;
    lit = sum / 8.0;
    float e = max(abs(sc.x - 0.5), abs(sc.y - 0.5)) * 2.0;                       // blend into the next cascade near the edge: no visible seam
    if (e > 0.85 && c + 1 < n) {
      vec3 s2 = (casM(c + 1) * vec4(Pw + Nw * texel * 2.0, 1.0)).xyz * 0.5 + 0.5;
      if (s2.x > 0.02 && s2.y > 0.02 && s2.x < 0.98 && s2.y < 0.98 && s2.z <= 1.0) {
        float t2 = 2.0 * casRad(c + 1) / Csm.y;
        float z2 = casZr(c + 1);
        float b2 = (0.6 * t2 + 0.9 * t2 * tanT) / z2;
        float sum2 = 0.0;
        for (int j = 0; j < 8; j++) sum2 += (s2.z - b2 > casTap(c + 1, s2.xy + rot * PK[j] * (2.0 / Csm.y))) ? 0.0 : 1.0;
        lit = mix(lit, sum2 / 8.0, smoothstep(0.85, 1.0, e));
      }
    }
    break;
  }
  float s = mix(1.0, lit, 1.0 - smoothstep(0.85, 1.0, vz / Csm.z));         // fade out at the end of the shadow distance
  return (1.0 - (1.0 - s) * Shadow.y) * mix(1.0, face, Shadow.y);
}
// ---- CSM + screen-space contact shadows: the cascades give the long, stable shadow, a short hard ray march adds the small details they miss
float contactTrace(vec2 u, float d){
  vec3 P = vpos(u, d);
  vec3 dx = dFdx(P), dy = dFdy(P);                           // derivatives before any early return
  if (d >= 0.99999 || dot(Star.xyz, Star.xyz) < 0.5) return 1.0;
  vec3 L = normalize(Star.xyz);
  vec3 N = normalize(cross(dx, dy));
  if (dot(N, -P) < 0.0) N = -N;
  float dist = abs(P.z);
  float ndl = dot(N, L);
  float jit = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
  float cr = min(clamp(3.0 + dist * 0.03, 3.0, 20.0), max(Shadow.z, 1.0));
  int steps = clamp(int(ShadowEx.x + 0.5) / 2, 10, 64);
  float hit = march(P, L, dist, ndl, cr, steps, false, 1.0, 0.35, jit);
  return 1.0 - hit * Shadow.y;
}
// ---- ambient occlusion: SSAO (hemisphere samples) and GTAO (horizon based, Jimenez 2016), both in view space from the depth buffer
vec3 aoPos(vec2 u){ return vpos(u, texture(Depth, u).r); }
vec3 aoNormal(vec2 u, vec3 P, vec2 px){
  vec3 pl = aoPos(u - vec2(px.x, 0.0)), pr = aoPos(u + vec2(px.x, 0.0)), pd = aoPos(u - vec2(0.0, px.y)), pu = aoPos(u + vec2(0.0, px.y));
  vec3 ddx = abs(pl.z - P.z) < abs(pr.z - P.z) ? P - pl : pr - P;     // the neighbour on the same surface (smaller depth jump)
  vec3 ddy = abs(pd.z - P.z) < abs(pu.z - P.z) ? P - pd : pu - P;
  vec3 N = normalize(cross(ddx, ddy));
  return dot(N, -P) < 0.0 ? -N : N;
}
float ssaoTerm(vec2 u, vec3 P, vec3 N, float n1, float n2){
  float rad = Ao.z;
  int n = int(clamp(Ao.w, 1.0, 4.0)) * 6;
  vec3 T = normalize(abs(N.y) < 0.9 ? cross(N, vec3(0.0, 1.0, 0.0)) : cross(N, vec3(1.0, 0.0, 0.0)));
  float a0 = n1 * 6.2831853;
  vec3 T2 = T * cos(a0) + cross(N, T) * sin(a0), B2 = cross(N, T2);
  float occ = 0.0, cnt = 0.0;
  for (int i = 0; i < 24; i++) {
    if (i >= n) break;
    float f = (float(i) + n2) / float(n);
    float phi = float(i) * 2.39996323;
    float xy = sqrt(max(1.0 - f * f, 0.0));
    vec3 dir = T2 * cos(phi) * xy + B2 * sin(phi) * xy + N * f;
    vec3 S = P + dir * rad * (0.2 + 0.8 * fract(float(i) * 0.618 + n2));
    vec4 q = Proj * vec4(S, 1.0);
    if (q.w <= 0.0) continue;
    vec2 us = q.xy / q.w * 0.5 + 0.5;
    cnt += 1.0;
    if (us.x < 0.0 || us.y < 0.0 || us.x > 1.0 || us.y > 1.0) continue;
    float sd = texture(Depth, us).r;
    if (sd >= 0.99999) continue;
    float Z = vpos(us, sd).z;
    float bias = 0.02 + 0.004 * (-P.z);
    float range = smoothstep(0.0, 1.0, rad / max(abs(P.z - Z), 1e-3));
    occ += (Z > S.z + bias ? 1.0 : 0.0) * range;
  }
  return 1.0 - occ / max(cnt, 1.0);
}
float gtaoTerm(vec2 u, vec3 P, vec3 N, float n1, float n2, vec2 ts){
  float rad = Ao.z;
  float scr = min(rad * Proj[1][1] * 0.5 / max(-P.z, 0.05), 0.25);   // radius on screen, in uv-y units
  float scrPx = scr * ts.y;
  if (scrPx < 3.0) return 1.0;                                       // too small to see: skip
  vec2 px = 1.0 / ts;
  vec3 V = normalize(-P);
  int slices = int(clamp(Ao.w, 1.0, 4.0));
  const int STEPS = 8;
  float vis = 0.0;
  for (int i = 0; i < 4; i++) {
    if (i >= slices) break;
    float phi = (float(i) + n1) * 3.14159265 / float(slices);
    vec2 om = vec2(cos(phi), sin(phi));
    vec3 dirV = vec3(om, 0.0);
    vec3 ortho = dirV - dot(dirV, V) * V;
    vec3 axis = normalize(cross(ortho, V));
    vec3 pn = N - axis * dot(N, axis);
    float pl = max(length(pn), 1e-4);
    float sgn = sign(dot(ortho, pn));
    float cosN = clamp(dot(pn, V) / pl, 0.0, 1.0);
    float nn = sgn * acos(cosN);
    float hc0 = -1.0, hc1 = -1.0;
    for (int s = 0; s < STEPS; s++) {
      float t = (float(s) + n2) / float(STEPS);
      t = t * t;                                                     // denser near the pixel
      float dpx = max(1.0, t * scrPx);
      vec2 o = om * dpx * px;
      vec3 d0 = aoPos(u + o) - P, d1 = aoPos(u - o) - P;
      float l0 = max(length(d0), 1e-4), l1 = max(length(d1), 1e-4);
      float w0 = clamp((rad - l0) * 2.5 / rad, 0.0, 1.0), w1 = clamp((rad - l1) * 2.5 / rad, 0.0, 1.0);
      hc0 = max(hc0, mix(-1.0, dot(d0 / l0, V), w0));
      hc1 = max(hc1, mix(-1.0, dot(d1 / l1, V), w1));
    }
    float h0 = -acos(clamp(hc1, -1.0, 1.0)), h1 = acos(clamp(hc0, -1.0, 1.0));
    h0 = nn + clamp(h0 - nn, -1.5707963, 1.5707963);
    h1 = nn + clamp(h1 - nn, -1.5707963, 1.5707963);
    float sn = sin(nn);
    float arc0 = (cosN + 2.0 * h0 * sn - cos(2.0 * h0 - nn)) * 0.25;
    float arc1 = (cosN + 2.0 * h1 * sn - cos(2.0 * h1 - nn)) * 0.25;
    vis += pl * (arc0 + arc1);
  }
  return clamp(vis / float(slices), 0.0, 1.0);
}
float aoTerm(vec2 u, float d){
  vec2 ts = vec2(textureSize(Depth, 0));
  vec2 px = 1.0 / ts;
  vec3 P = vpos(u, d);
  vec3 N = aoNormal(u, P, px);
  float n1 = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
  float n2 = hash12(gl_FragCoord.xy + 17.0);
  return Ao.x > 1.5 ? gtaoTerm(u, P, N, n1, n2, ts) : ssaoTerm(u, P, N, n1, n2);
}
void main(){
  vec3 raw = texture(DiffuseSampler, uv).rgb;
  if (Grade.w < 0.5 && Shadow.x < 0.5 && Ao.x < 0.5) { fragColor = vec4(raw, 1.0); return; }
  float sh = 1.0;
  if (Shadow.x > 0.5) {
    float dp = texture(Depth, uv).r;
    float s = Shadow.x > 5.5 ? csmShadow(uv, dp) : shadowTrace(uv, dp);   // mode 6 = CSM (world-space cascades), 7 = CSM + screen-space contact
    if (Shadow.x > 6.5) s = min(s, contactTrace(uv, dp));
    if (dp < 0.9995) s *= mix(1.0, max(planetShadow(), 0.03), Shadow.y);   // terrain/ships only, never the sky discs themselves
    sh = mix(s, 1.0, smoothstep(0.85, 1.0, max(raw.r, max(raw.g, raw.b))));
  }
  if (Ao.x > 0.5) {                                       // ambient occlusion (SSAO / GTAO), skipped for the sky and for bright light sources
    float da = texture(Depth, uv).r;
    if (da < 0.9995) {
      float a = mix(1.0, aoTerm(uv, da), Ao.y);
      sh *= mix(a, 1.0, smoothstep(0.85, 1.0, max(raw.r, max(raw.g, raw.b))));
    }
  }
  if (Grade.w > 2.5) {                                    // Custom 2: the Default picture (no exposure / tonemap / grade) with all effects on top
    vec3 c2 = pow(raw, vec3(2.2)) * sh;
    if (Rays.w > 0.5) { vec3 f = texture(Fx, uv).rgb; c2 += f * f * 2.0; }
    c2 = pow(clamp(c2, 0.0, 1.0), vec3(1.0 / 2.2));
    c2 += (hash12(gl_FragCoord.xy) - 0.5) / 255.0;
    fragColor = vec4(clamp(c2, 0.0, 1.0), 1.0);
    return;
  }
  if (Grade.w < 0.5) { fragColor = vec4(raw * sh, 1.0); return; }
  vec3 c = pow(raw, vec3(2.2)) * sh;
  float ev = Grade.x;
  if (Balance.z > 0.5) { vec4 t = texture(Lum, vec2(0.5)); ev += clamp((t.r + t.g / 255.0) * 8.0 - 4.0, Extra.y, Extra.z); }
  c *= exp2(ev);
  if (Grade.w > 1.5) c *= vec3(1.0 + Balance.x*0.3, 1.0 - Balance.y*0.3, 1.0 - Balance.x*0.3);
  float bp = Extra.x * 0.1; c = c * c / (c + bp + 1e-6); // black point: dark sides stay black, only bright things show
  c += Extra.w * 0.01 * vec3(0.55, 0.68, 1.0);           // "background glow": faint ambient floor so dark sides are not pure black
  if (Rays.w > 0.5) { vec3 f = texture(Fx, uv).rgb; c += f * f * 2.0; } // Fx is sqrt-encoded, range 0..2
  c = tonemap(max(c, vec3(0.0)), int(Balance.w + 0.5));
  c = (c - 0.5) * Grade.y + 0.5;
  c = mix(vec3(luma(c)), c, Grade.z);
  c += (hash12(gl_FragCoord.xy) - 0.5) / 255.0;          // dither: no banding in the soft glow gradients
  fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
