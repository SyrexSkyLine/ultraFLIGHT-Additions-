#version 150
// One quad per (star, sprite). Position.xy = quad corner (-1/+1), Position.z = star * 1024 + sprite index.
// Everything else (star position / colour, sprite parameters) is fetched on the GPU, so the CPU never reads anything back.
// NOTE: no bare "return;" in main(): Veil's GLSL processor crashes on it (NPE in GlslReturnNode) and then skips the shader.
in vec3 Position;
uniform sampler2D Data;    // RGBA32F, 4 texels per sprite (one row per sprite): see SeLens.java
uniform sampler2D Src;     // 5x1: slots 0..3 = the 4 brightest stars (screen position, 16 bit per axis)
uniform sampler2D Bright;  // half-res bright pass
uniform vec4 Lens;         // x = aspect (w/h), y = brightness multiplier, z = size multiplier
out vec2 vloc;
out vec4 vcol;
flat out vec4 vrect;
flat out float vchroma;

void main(){
  vloc = Position.xy; vcol = vec4(0.0); vrect = vec4(0.0); vchroma = 0.0;
  gl_Position = vec4(2.0, 2.0, 2.0, 1.0);                       // off-screen unless proven otherwise

  int code = int(Position.z + 0.5);
  int k = code >> 10, i = code & 1023;
  vec4 s4 = texelFetch(Src, ivec2(k, 0), 0);
  vec2 sp = vec2(s4.r + s4.g / 255.0, s4.b + s4.a / 255.0);

  float I = 0.0;
  vec3 col = vec3(1.0);
  if (sp.x + sp.y >= 0.001) {                                    // empty star slot otherwise
    vec3 sc = textureLod(Bright, sp, 0.0).rgb;
    I = smoothstep(0.02, 0.6, dot(sc, vec3(0.3333)));
    float edge = min(min(sp.x, 1.0 - sp.x), min(sp.y, 1.0 - sp.y));
    I *= smoothstep(0.0, 0.07, edge) * (1.0 - 0.18 * float(k));  // fade out when the star leaves the frame, weaker for fainter stars
    col = sc / max(max(sc.r, max(sc.g, sc.b)), 1e-3);
    col = mix(col, vec3(1.0), 0.35);                             // hot sources clip towards white
  }

  if (I >= 0.001) {
    vec4 d0 = texelFetch(Data, ivec2(0, i), 0);   // rgb colour, chroma
    vec4 d1 = texelFetch(Data, ivec2(1, i), 0);   // bright centre/edge, scale centre/edge (ScaleAll/BrightAll already applied)
    vec4 d2 = texelFetch(Data, ivec2(2, i), 0);   // aspect (h/w), position on the axis, angle centre/edge (deg)
    vec4 d3 = texelFetch(Data, ivec2(3, i), 0);   // atlas rect u0 v0 du dv

    vec2 A = vec2(Lens.x, 1.0);
    float t = clamp(length((sp - 0.5) * A) / (0.5 * length(A)), 0.0, 1.0);   // 0 = star at the screen centre, 1 = at the corner
    float br = max(mix(d1.x, d1.y, t), 0.0);
    float size = mix(d1.z, d1.w, t) * Lens.z;

    if (br > 0.0 && size > 0.0) {
      float ang = radians(mix(d2.z, d2.w, t));
      vec2 pos = sp + (vec2(0.5) - sp) * d2.y;                   // 0 = on the star, 1 = screen centre, 2 = mirrored through it
      vec2 loc = vec2(Position.x * 0.5 * size, Position.y * 0.5 * size * d2.x);   // sprite space, in screen-height units
      float cs = cos(ang), sn = sin(ang);
      loc = vec2(cs * loc.x - sn * loc.y, sn * loc.x + cs * loc.y);
      gl_Position = vec4((pos + loc / A) * 2.0 - 1.0, 0.0, 1.0);
      vcol = vec4(d0.rgb * col * (br * I * Lens.y), 1.0);
      vrect = d3;
      vchroma = d0.w;
    }
  }
}
