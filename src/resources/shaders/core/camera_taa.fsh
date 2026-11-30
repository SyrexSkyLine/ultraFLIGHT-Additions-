#version 150
// Temporal anti-aliasing resolve. Runs on the main colour target right after the level is drawn (before bright pass / grade).
// The projection is jittered by a Halton sequence (GameRendererJitterMixin); here the history is reprojected from depth + camera motion,
// clamped to the colour box of the current 3x3 neighbourhood (YCoCg) and blended in.
uniform sampler2D Cur;    // jittered frame (main target colour)
uniform sampler2D Hist;   // previous resolved frame (linear filtering)
uniform sampler2D Depth;  // main depth
uniform mat4 InvProj;     // this frame's (jittered) projection, inverted
uniform mat4 Proj0;       // this frame's projection WITHOUT jitter
uniform mat4 InvView;     // view -> camera-relative world (rotation only)
uniform mat4 PrevView;    // previous frame: camera-relative world -> view (rotation only)
uniform mat4 PrevProj0;   // previous frame's projection WITHOUT jitter
uniform vec4 CamDelta;    // xyz = camera position now minus previous frame (blocks), w = 1 when the history is usable
uniform vec4 TaaP;        // x = history weight (still), y = history weight (moving), z = sharpen, w = pixels of motion that count as "moving"
uniform vec4 Screen;      // x = width, y = height
in vec2 uv;
out vec4 fragColor;

const float SKY = 0.9995;
vec3 toY(vec3 c){ return vec3(0.25 * c.r + 0.5 * c.g + 0.25 * c.b, 0.5 * c.r - 0.5 * c.b, -0.25 * c.r + 0.5 * c.g - 0.25 * c.b); }
vec3 fromY(vec3 y){ return vec3(y.x + y.y - y.z, y.x + y.z, y.x - y.y - y.z); }

void main(){
  vec2 px = 1.0 / Screen.xy;
  vec3 cc = texture(Cur, uv).rgb;
  vec3 m1 = vec3(0.0), m2 = vec3(0.0), sum = vec3(0.0);
  float dn = 1.0;
  vec2 dnUv = uv;
  for (int y = -1; y <= 1; y++) {
    for (int x = -1; x <= 1; x++) {
      vec2 o = vec2(float(x), float(y)) * px;
      vec3 c = texture(Cur, uv + o).rgb;
      vec3 yc = toY(c);
      m1 += yc; m2 += yc * yc; sum += c;
      float d = texture(Depth, uv + o).r;
      if (d < dn) { dn = d; dnUv = uv + o; }               // closest depth of the 3x3: edges follow the foreground object
    }
  }
  m1 /= 9.0; m2 /= 9.0; sum /= 9.0;
  vec3 sigma = sqrt(max(m2 - m1 * m1, vec3(0.0)));
  vec3 lo = m1 - 1.25 * sigma, hi = m1 + 1.25 * sigma;

  // reproject: current pixel -> view -> camera-relative world -> (+ camera motion) -> previous view -> previous screen
  vec4 v = InvProj * vec4(dnUv * 2.0 - 1.0, dn * 2.0 - 1.0, 1.0);
  vec3 vp = v.xyz / v.w;
  vec3 rel = (InvView * vec4(vp, 0.0)).xyz;
  bool isSky = dn >= SKY;                                   // sky / stars: only the camera rotation matters
  vec3 pv = (PrevView * vec4(rel + (isSky ? vec3(0.0) : CamDelta.xyz), 0.0)).xyz;
  vec4 pc = PrevProj0 * vec4(pv, 1.0);
  vec4 cp = Proj0 * vec4(vp, 1.0);
  vec2 puv = pc.xy / pc.w * 0.5 + 0.5;
  vec2 cuv = cp.xy / cp.w * 0.5 + 0.5;
  vec2 hUv = uv + (puv - cuv);
  bool ok = CamDelta.w > 0.5 && pc.w > 0.0 && cp.w > 0.0 && hUv.x > 0.0 && hUv.y > 0.0 && hUv.x < 1.0 && hUv.y < 1.0;

  vec3 res = cc;
  if (ok) {
    vec3 hy = clamp(toY(texture(Hist, hUv).rgb), lo, hi);  // history clamped into the neighbourhood colour box (kills ghosting)
    float vel = length((hUv - uv) * Screen.xy);
    float w = mix(TaaP.x, TaaP.y, clamp(vel / max(TaaP.w, 0.01), 0.0, 1.0));
    res = fromY(mix(toY(cc), hy, w));
  }
  res += (res - sum) * TaaP.z;                              // sharpen: TAA softens the picture a little
  fragColor = vec4(clamp(res, 0.0, 1.0), 1.0);
}
