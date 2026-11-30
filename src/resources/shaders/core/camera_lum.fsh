#version 150
uniform sampler2D DiffuseSampler;
uniform sampler2D PrevLum;
uniform vec4 Adapt; // x=decay when darkening, y=first frame, z=decay when brightening, w=metering type
in vec2 uv;
out vec4 fragColor;
// metering types: 0 average (centre-biased), 1 centre-weighted, 2 spot, 3 highlight-protect, 4 matrix (3x3 zones), 5 shadow-priority
void main(){
  int type = int(Adapt.w + 0.5);
  float sl = 0.0, sw = 0.0;
  float zs[9], zc[9];
  for (int i = 0; i < 9; i++) { zs[i] = 0.0; zc[i] = 0.0; }
  for (int y = 0; y < 12; y++) for (int x = 0; x < 12; x++) {
    vec2 q = (vec2(x, y) + 0.5) / 12.0;
    vec3 c = pow(textureLod(DiffuseSampler, q, 0.0).rgb, vec3(2.2));
    float lum = dot(c, vec3(0.2126, 0.7152, 0.0722));
    float ll = max(log(lum), -18.0);
    float rc = length(q * 2.0 - 1.0);
    float w;
    if (type == 1) w = exp(-rc * rc * 3.2) + 0.02;
    else if (type == 2) w = rc < 0.21 ? 1.0 : 0.0005;
    else if (type == 3) { float b = 1.0 - clamp((rc - 0.25) / 0.7, 0.0, 1.0); w = (0.25 + b) * exp(0.55 * clamp(ll, -10.0, 4.0)); }
    else if (type == 5) { float b = 1.0 - clamp((rc - 0.25) / 0.7, 0.0, 1.0); w = (0.25 + b) * exp(-0.5 * clamp(ll, -8.0, 4.0)); }
    else { w = 1.0 - clamp((rc - 0.25) / 0.5, 0.0, 1.0); w = w * w * (3.0 - 2.0 * w) * 0.9 + 0.1; }
    if (type == 4) { int zi = min(y / 4, 2) * 3 + min(x / 4, 2); zs[zi] += ll; zc[zi] += 1.0; }
    sl += ll * w; sw += w;
  }
  if (type == 4) {
    float avg = 0.0;
    for (int i = 0; i < 9; i++) avg += zs[i] / zc[i];
    avg /= 9.0;
    sl = 0.0; sw = 0.0;
    for (int i = 0; i < 9; i++) {
      float m = zs[i] / zc[i];
      float wz = i == 4 ? 3.0 : (i % 2 == 1 ? 1.5 : 1.0);     // centre, edges, corners
      if (m > avg + 2.2) wz *= 0.25;                           // a zone with the sun / a lamp should not dim the whole picture
      else if (m < avg - 3.0) wz *= 0.5;
      sl += m * wz; sw += wz;
    }
  }
  float L = exp(sl / max(sw, 1e-4) * 0.75);
  const float K = 0.19, a = 3.42, b = 3.4124;
  float target = K / (a - b * exp(-L / b));
  vec4 t = texture(PrevLum, vec2(0.5));
  float prev = exp2((t.r + t.g / 255.0) * 8.0 - 4.0);
  float k = target < prev ? Adapt.x : Adapt.z;
  float cur = Adapt.y > 0.5 ? target : mix(target, prev, k);
  float v = clamp((log2(max(cur, 1e-4)) + 4.0) / 8.0, 0.0, 0.9999);
  fragColor = vec4(floor(v * 255.0) / 255.0, fract(v * 255.0), 0.0, 1.0);
}
