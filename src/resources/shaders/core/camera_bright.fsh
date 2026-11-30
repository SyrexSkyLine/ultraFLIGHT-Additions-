#version 150
uniform sampler2D DiffuseSampler;
uniform vec4 Screen; // full-res w, h
in vec2 uv;
out vec4 fragColor;
float luma(vec3 c){ return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
// erosion kills thin lines and shrinks the saturated disc to its core, so spikes start from a small point
vec3 src(vec2 p){
  vec2 px = 1.0 / Screen.xy;
  float er = max(1.5, Screen.y / 360.0);   // erosion radius in px: 2px @720p, 3px @1080p (was a fixed 6px that erased small/distant suns)
  vec3 c = textureLod(DiffuseSampler, p, 0.0).rgb;
  float e = luma(c);
  e = min(e, luma(textureLod(DiffuseSampler, p + vec2( er, 0.0) * px, 0.0).rgb));
  e = min(e, luma(textureLod(DiffuseSampler, p + vec2(-er, 0.0) * px, 0.0).rgb));
  e = min(e, luma(textureLod(DiffuseSampler, p + vec2(0.0,  er) * px, 0.0).rgb));
  e = min(e, luma(textureLod(DiffuseSampler, p + vec2(0.0, -er) * px, 0.0).rgb));
  return c * clamp((e - 0.85) * 6.6, 0.0, 1.0);
}
void main(){
  vec2 o = 1.0 / Screen.xy;
  vec3 a = src(uv + o * vec2(-1.0, -1.0)) + src(uv + o * vec2(1.0, -1.0)) + src(uv + o * vec2(-1.0, 1.0)) + src(uv + o * vec2(1.0, 1.0));
  fragColor = vec4(a * 0.25, 1.0);
}
