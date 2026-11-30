#version 150
uniform sampler2D Bright; // half-res, mipmapped
uniform sampler2D Depth;  // main depth buffer
in vec2 uv;
out vec4 fragColor;
const float SKY = 0.9995; // depth >= this means "drawn in the sky" (sun/stars/background), not terrain/blocks/lamps
bool sky(vec2 p){ return texture(Depth, p).r >= SKY; }
// 5x1 target. Slots 0..3: the 4 brightest distinct STARS (used for lens flares). Slot 4: the brightest star (the light for shadows).
// Both use the same "is this a star?" test, so planets / lit moons / lamps / lava never produce flares or shadows.
//
// How a star is told from a planet using only the screen: a star is a self-luminous disc that is drawn in the sky AND clipped to
// (nearly) pure white in the scene colour. A planet is only lit by a star: it has a terminator / limb shading, so its pixels almost
// never reach the clipped core. STAR_CORE is the Bright-texture luma where we start counting a pixel as star core (0..1).
// Raise it (0.95) if planets still leak through, lower it (0.7) if small/coloured stars are missed.
const float STAR_CORE = 0.88;
float starL(vec2 p){
  float l = 0.0;
  for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
    vec2 q = p + vec2(dx, dy) * 0.008;
    if (!sky(q)) continue;                                   // terrain / blocks / lamps are never stars
    float v = dot(textureLod(Bright, q, 1.0).rgb, vec3(0.333));
    l += smoothstep(STAR_CORE, 1.0, v);                      // only clipped, flat-white cores count; shaded planet surfaces give ~0
  }
  return l / 9.0;
}
void main(){
  int idx = int(gl_FragCoord.x);
  int kmax = idx == 4 ? 0 : idx;
  vec2 prev[3] = vec2[3](vec2(-9.0), vec2(-9.0), vec2(-9.0));
  vec2 bp = vec2(0.5); float best = -1.0;
  for (int k = 0; k < 4; k++) {
    if (k > kmax) break;
    best = -1.0;
    for (int y = 0; y < 40; y++) for (int x = 0; x < 40; x++) {
      vec2 p = (vec2(x, y) + 0.5) / 40.0;
      bool skip = false;
      for (int j = 0; j < 3; j++) { if (j < k) { vec2 d = (p - prev[j]) * vec2(1.78, 1.0); if (dot(d, d) < 0.0081) skip = true; } }
      if (skip) continue;
      float l = starL(p);
      if (l > best) { best = l; bp = p; }
    }
    if (k < kmax && k < 3) prev[k] = bp;
  }
  if (best < 0.02) { fragColor = vec4(0.0); return; }   // no star found: slot stays empty
  // fine pass around the winner (~2px steps) -> brightness-weighted centroid, only star-core sky pixels count
  vec2 acc = vec2(0.0); float ws = 0.0;
  for (int y = 0; y < 13; y++) for (int x = 0; x < 13; x++) {
    vec2 p = bp + (vec2(x, y) - 6.0) * 0.004;
    float l = sky(p) ? smoothstep(STAR_CORE, 1.0, dot(textureLod(Bright, p, 1.0).rgb, vec3(0.333))) : 0.0;
    float w = l * l * l + 1e-6; acc += p * w; ws += w;
  }
  vec2 c = clamp(acc / ws, 0.0, 0.9999);
  fragColor = vec4(floor(c.x * 255.0) / 255.0, fract(c.x * 255.0), floor(c.y * 255.0) / 255.0, fract(c.y * 255.0));
}
