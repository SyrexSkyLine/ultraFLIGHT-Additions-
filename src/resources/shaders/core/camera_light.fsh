#version 150
uniform sampler2D Src;    // 5x1: slot 4 = star
uniform sampler2D PrevL;  // 2x1: previous world-space direction (16 bit per component)
uniform mat4 InvProj;
uniform mat4 InvView;     // view -> world rotation
in vec2 uv;
out vec4 fragColor;
vec2 pack16(float v){ float f = floor(clamp(v * 0.5 + 0.5, 0.0, 1.0) * 65535.0 + 0.5); float hi = floor(f / 256.0); return vec2(hi, f - hi * 256.0) / 255.0; }
void main(){
  int idx = int(gl_FragCoord.x);
  vec4 s = texelFetch(Src, ivec2(4, 0), 0);
  vec2 sp = vec2(s.r + s.g / 255.0, s.b + s.a / 255.0);
  vec4 p0 = texelFetch(PrevL, ivec2(0, 0), 0), p1 = texelFetch(PrevL, ivec2(1, 0), 0);
  if (sp.x + sp.y < 0.001) { fragColor = idx == 0 ? p0 : p1; return; }   // star not on screen: keep the remembered direction bit-exactly
  vec4 lf = InvProj * vec4(sp * 2.0 - 1.0, 1.0, 1.0);
  vec3 Lw = normalize((InvView * vec4(normalize(lf.xyz / lf.w), 0.0)).xyz);
  fragColor = idx == 0 ? vec4(pack16(Lw.x), pack16(Lw.y)) : vec4(pack16(Lw.z), 1.0, 1.0);
}
