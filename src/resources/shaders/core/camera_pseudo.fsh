#version 150
// SpaceEngine "pseudo" lens: screen-space ghosts + halo (with chromaticism and an optional lens-colour ramp),
// lens dirt lit by the star, and a rays texture drawn around each star. Added on top of the sprite layer.
uniform sampler2D Bright;    // half-res bright pass, mipmapped
uniform sampler2D Depth;     // main depth: only sky pixels (sun / stars) feed the lens, never lamps or terrain
uniform sampler2D Src;       // 5x1 star positions
uniform sampler2D LensColor; // 256x1 colour ramp
uniform sampler2D Dirt;
uniform sampler2D RaysTex;
uniform vec4 Ps0;    // x = ghost count, y = dispersal, z = brightness, w = blur (mip level)
uniform vec4 Ps1;    // x = halo radius, y = brightness, z = blur (mip level), w = chromaticism (pixels)
uniform vec4 Ps2;    // x = dirt brightness, y = dirt dispersal, z = rays brightness, w = flags (1 colour ramp, 2 dirt, 4 rays)
uniform vec4 Screen; // x = w, y = h, z = ghost/halo brightness, w = rays size multiplier
in vec2 uv;
out vec4 fragColor;

const float SKY = 0.9995;
const float HD = 0.70710678;   // half diagonal of the unit square
const float RAYS_SIZE = 1.5;   // rays texture size, in screen heights (times Screen.w)

vec3 B(vec2 p, float lod){
  if (p.x <= 0.0 || p.y <= 0.0 || p.x >= 1.0 || p.y >= 1.0) return vec3(0.0);
  if (texture(Depth, p).r < SKY) return vec3(0.0);
  return textureLod(Bright, p, lod).rgb;
}
// chromatic split along the ghost direction (R and B pushed apart)
vec3 BD(vec2 p, vec2 dir, float ch, float lod){
  vec2 o = dir * ch / Screen.xy;
  return vec3(B(p - o, lod).r, B(p, lod).g, B(p + o, lod).b);
}
vec2 srcPos(int k){ vec4 t = texelFetch(Src, ivec2(k, 0), 0); return vec2(t.r + t.g / 255.0, t.b + t.a / 255.0); }

void main(){
  int fl = int(Ps2.w + 0.5);
  vec2 A = vec2(Screen.x / Screen.y, 1.0);
  vec2 tc = vec2(1.0) - uv;
  vec2 toC = vec2(0.5) - tc;
  vec2 dir = toC / max(length(toC), 1e-5);
  vec2 gv = toC * Ps0.y;
  float rd = clamp(length(toC) / HD, 0.0, 1.0);
  vec3 lc = (fl & 1) != 0 ? texture(LensColor, vec2(rd, 0.5)).rgb : vec3(1.0);

  // ---- ghosts: the bright pass mirrored through the screen centre, repeated with a growing offset
  vec3 res = vec3(0.0);
  int n = int(Ps0.x + 0.5);
  for (int i = 0; i < 8; i++) {
    if (i >= n) break;
    vec2 off = fract(tc + gv * float(i));
    float w = pow(max(1.0 - length(vec2(0.5) - off) / HD, 0.0), 10.0);
    res += BD(off, dir, Ps1.w, Ps0.w) * w;
  }
  res *= lc * Ps0.z;

  // ---- halo: ring around the screen centre
  vec2 hp = tc + dir * Ps1.x;
  float hw = pow(max(1.0 - length(vec2(0.5) - hp) / HD, 0.0), 5.0);
  res += BD(hp, dir, Ps1.w, Ps1.z) * hw * lc * Ps1.y;

  // ---- per-star light: dirt lighting + rays texture
  float light = 0.0;
  vec3 rays = vec3(0.0);
  for (int k = 0; k < 4; k++) {
    vec2 sp = srcPos(k);
    if (sp.x + sp.y < 0.001) continue;
    vec3 sc = textureLod(Bright, sp, 0.0).rgb;
    float I = smoothstep(0.02, 0.6, dot(sc, vec3(0.3333)));
    float edge = min(min(sp.x, 1.0 - sp.x), min(sp.y, 1.0 - sp.y));
    I *= smoothstep(0.0, 0.07, edge) * (1.0 - 0.18 * float(k));
    if (I < 0.001) continue;
    vec2 d = (uv - sp) * A;
    light += I * (0.25 + 0.75 * exp(-length(d) / (0.12 * max(Ps2.y, 0.1))));   // dirt is lit mostly near the star, a little everywhere
    if ((fl & 4) != 0) {
      float a = (sp.x - 0.5) * 2.0;                                              // the pattern turns as the star crosses the frame
      float cs = cos(a), sn = sin(a);
      vec2 q = vec2(cs * d.x - sn * d.y, sn * d.x + cs * d.y) / (RAYS_SIZE * max(Screen.w, 0.1)) + 0.5;
      if (q.x > 0.0 && q.y > 0.0 && q.x < 1.0 && q.y < 1.0) rays += textureLod(RaysTex, q, 0.0).rgb * I;
    }
  }
  vec3 dirt = (fl & 2) != 0 ? texture(Dirt, uv).rgb * (Ps2.x * 14.0) * light : vec3(0.0);

  fragColor = vec4(res * Screen.z + dirt + rays * Ps2.z, 1.0);
}
