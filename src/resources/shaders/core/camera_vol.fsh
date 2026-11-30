#version 150
// REAL volumetric light shafts: every pixel marches the view ray through the air and, at each step, asks the cascaded shadow maps
// "can the star see this point?". Lit air scatters light toward the camera (Henyey-Greenstein phase), shadowed air does not.
// Output (half-res): sqrt(in-scattered light), decoded in camera_post. Needs the CSM shadow mode (Csm.x = 0 -> pass is skipped on the CPU).
uniform sampler2D Depth;
uniform sampler2D Cas0; uniform sampler2D Cas1; uniform sampler2D Cas2; uniform sampler2D Cas3; uniform sampler2D Cas4; uniform sampler2D Cas5;
uniform mat4 CasM0; uniform mat4 CasM1; uniform mat4 CasM2; uniform mat4 CasM3; uniform mat4 CasM4; uniform mat4 CasM5;   // camera-relative world -> cascade clip
uniform mat4 InvProj;
uniform mat4 View;     // world -> view rotation
uniform vec4 Csm;      // x = cascades in use, y = map resolution, z = shadow distance (blocks)
uniform vec4 CasFarA; uniform vec4 CasFarB; uniform vec4 CasRadA; uniform vec4 CasRadB;
uniform vec4 Star;     // view-space unit direction to the star
uniform vec4 VolR;     // x = density, y = anisotropy g, z = steps, w = intensity
in vec2 uv;
out vec4 fragColor;

const float SKY = 0.9995;
float hash12(vec2 p){ vec3 p3 = fract(vec3(p.xyx) * 0.1031); p3 += dot(p3, p3.yzx + 33.33); return fract((p3.x + p3.y) * p3.z); }
mat4 casM(int i){ return i == 0 ? CasM0 : i == 1 ? CasM1 : i == 2 ? CasM2 : i == 3 ? CasM3 : i == 4 ? CasM4 : CasM5; }
float casFar(int i){ return i < 4 ? CasFarA[i] : CasFarB[i - 4]; }
float casRad(int i){ return i < 4 ? CasRadA[i] : CasRadB[i - 4]; }
float casZr(int i){ mat4 m = casM(i); return 1.0 / max(length(vec3(m[0][2], m[1][2], m[2][2])) * 0.5, 1e-6); }
float casTap(int i, vec2 p){
  if (i == 0) return texture(Cas0, p).r; if (i == 1) return texture(Cas1, p).r; if (i == 2) return texture(Cas2, p).r;
  if (i == 3) return texture(Cas3, p).r; if (i == 4) return texture(Cas4, p).r; return texture(Cas5, p).r;
}
// 1 = the star lights this point (world, camera-relative), 0 = in shadow. vz = view depth of the point (picks the cascade)
float lit(vec3 Pw, float vz){
  int n = int(Csm.x + 0.5), ci = n - 1;
  for (int i = 0; i < 6; i++) { if (i >= n) break; if (vz <= casFar(i)) { ci = i; break; } }
  for (int k = 0; k < 6; k++) {
    int c = ci + k; if (c >= n) break;
    vec3 sc = (casM(c) * vec4(Pw, 1.0)).xyz * 0.5 + 0.5;
    if (sc.x < 0.02 || sc.y < 0.02 || sc.x > 0.98 || sc.y > 0.98 || sc.z > 1.0) continue;   // outside this cascade: try the coarser one
    float texel = 2.0 * casRad(c) / Csm.y;
    float bias = 1.5 * texel / casZr(c);
    return (sc.z - bias > casTap(c, sc.xy)) ? 0.0 : 1.0;
  }
  return 1.0;   // beyond every cascade: assume lit
}
float hg(float c, float g){ float g2 = g * g; return (1.0 - g2) / (12.566371 * pow(max(1.0 + g2 - 2.0 * g * c, 1e-3), 1.5)); }

void main(){
  if (Csm.x < 0.5 || dot(Star.xyz, Star.xyz) < 0.5) { fragColor = vec4(0.0); return; }
  float d = texture(Depth, uv).r;
  vec4 q = InvProj * vec4(uv * 2.0 - 1.0, (d >= SKY ? 1.0 : d * 2.0 - 1.0), 1.0);
  vec3 P = q.xyz / q.w;
  vec3 dirV = normalize(P);
  float maxD = min(Csm.z, 1500.0);
  float T = d >= SKY ? maxD : min(length(P), maxD);
  vec3 dirW = transpose(mat3(View)) * dirV;
  vec3 L = normalize(Star.xyz);
  float phase = hg(dot(dirV, L), clamp(VolR.y, 0.0, 0.95));
  int N = clamp(int(VolR.z + 0.5), 8, 48);
  float jit = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))) + hash12(gl_FragCoord.xy) * 0.37);
  float sigma = VolR.x * 0.004;                       // extinction per block
  float acc = 0.0, trans = 1.0;
  float prevT = 0.0;
  for (int i = 0; i < 48; i++) {
    if (i >= N) break;
    float f = (float(i) + jit) / float(N);
    float t = T * f * f;                              // denser sampling near the camera, where shafts are thickest
    float dt = max(t - prevT, 0.0); prevT = t;
    float vz = -dirV.z * t;
    float v = lit(dirW * t, vz);
    acc += v * trans * sigma * dt;
    trans *= exp(-sigma * dt * 0.5);
  }
  float s = acc * phase * VolR.w * 4.0;
  fragColor = vec4(sqrt(clamp(s, 0.0, 1.0)), 0.0, 0.0, 1.0);
}
