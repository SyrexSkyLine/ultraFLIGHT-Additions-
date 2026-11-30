#version 150
// CoD-style (Advanced Warfare) bloom: a chain of 13-tap downsamples and 3x3 tent upsamples (Jimenez, SIGGRAPH 2014).
// BloomP: x = mode (0 = prefilter + first downsample, 1 = downsample, 2 = upsample), y = threshold, z = soft knee, w = scatter (0..1, how wide the glow spreads)
uniform sampler2D Src;   // the texture being sampled (full-res frame for mode 0, the previous smaller/bigger level otherwise)
uniform sampler2D Hi;    // mode 2 only: the downsampled level of the SAME size as the output
uniform vec4 BloomP;
uniform vec4 Texel;      // xy = 1 / size of Src
in vec2 uv;
out vec4 fragColor;

float luma(vec3 c){ return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
vec3 S(vec2 o){ return texture(Src, uv + o * Texel.xy).rgb; }
// soft-knee threshold: below the threshold nothing glows, around it the glow fades in smoothly
vec3 pre(vec3 c){
  float br = max(c.r, max(c.g, c.b));
  float knee = max(BloomP.z, 1e-4);
  float rq = clamp(br - BloomP.y + knee, 0.0, 2.0 * knee);
  rq = rq * rq / (4.0 * knee);
  return c * (max(rq, br - BloomP.y) / max(br, 1e-4));
}
vec3 P(vec2 o){ return pre(S(o)); }
vec3 karis(vec3 c){ return c / (1.0 + luma(c)); }   // firefly killer: bright single pixels do not dominate the first level

void main(){
  if (BloomP.x < 0.5) {
    vec3 a = P(vec2(-2.0,-2.0)), b = P(vec2(0.0,-2.0)), c = P(vec2(2.0,-2.0));
    vec3 d = P(vec2(-2.0, 0.0)), e = P(vec2(0.0, 0.0)), f = P(vec2(2.0, 0.0));
    vec3 g = P(vec2(-2.0, 2.0)), h = P(vec2(0.0, 2.0)), i = P(vec2(2.0, 2.0));
    vec3 j = P(vec2(-1.0,-1.0)), k = P(vec2(1.0,-1.0)), l = P(vec2(-1.0, 1.0)), m = P(vec2(1.0, 1.0));
    vec3 g0 = (j + k + l + m) * 0.25, g1 = (a + b + d + e) * 0.25, g2 = (b + c + e + f) * 0.25, g3 = (d + e + g + h) * 0.25, g4 = (e + f + h + i) * 0.25;
    float w0 = 0.5 / (1.0 + luma(g0)), w1 = 0.125 / (1.0 + luma(g1)), w2 = 0.125 / (1.0 + luma(g2)), w3 = 0.125 / (1.0 + luma(g3)), w4 = 0.125 / (1.0 + luma(g4));
    fragColor = vec4((g0 * w0 + g1 * w1 + g2 * w2 + g3 * w3 + g4 * w4) / (w0 + w1 + w2 + w3 + w4), 1.0);
  } else if (BloomP.x < 1.5) {
    vec3 a = S(vec2(-2.0,-2.0)), b = S(vec2(0.0,-2.0)), c = S(vec2(2.0,-2.0));
    vec3 d = S(vec2(-2.0, 0.0)), e = S(vec2(0.0, 0.0)), f = S(vec2(2.0, 0.0));
    vec3 g = S(vec2(-2.0, 2.0)), h = S(vec2(0.0, 2.0)), i = S(vec2(2.0, 2.0));
    vec3 j = S(vec2(-1.0,-1.0)), k = S(vec2(1.0,-1.0)), l = S(vec2(-1.0, 1.0)), m = S(vec2(1.0, 1.0));
    vec3 o = (j + k + l + m) * 0.125 + (a + b + d + e) * 0.03125 + (b + c + e + f) * 0.03125 + (d + e + g + h) * 0.03125 + (e + f + h + i) * 0.03125;
    fragColor = vec4(o, 1.0);
  } else {
    vec3 t = (S(vec2(-1.0,-1.0)) + 2.0 * S(vec2(0.0,-1.0)) + S(vec2(1.0,-1.0))
            + 2.0 * S(vec2(-1.0, 0.0)) + 4.0 * S(vec2(0.0, 0.0)) + 2.0 * S(vec2(1.0, 0.0))
            + S(vec2(-1.0, 1.0)) + 2.0 * S(vec2(0.0, 1.0)) + S(vec2(1.0, 1.0))) * (1.0 / 16.0);
    fragColor = vec4(mix(texture(Hi, uv).rgb, t, BloomP.w), 1.0);   // energy-preserving blend, not an add: the result never explodes
  }
}
