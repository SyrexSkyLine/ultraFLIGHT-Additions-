#version 150
uniform sampler2D Depth;      // main depth buffer
uniform sampler2D PrevFocus;  // 1x1, last frame's focus distance (log-encoded in r + g/255, same scheme as camera_lum)
uniform mat4 InvProj;
uniform vec4 Focus;           // x = smoothing kept from the previous frame (exp(-speed*dt), 0 = instant), y = first frame (1 = snap), z = metering radius (uv)
in vec2 uv;
out vec4 fragColor;
// Auto focus: measures the distance in a small spot at the screen centre (geometric mean, centre-weighted, sky pixels ignored),
// then eases the focus toward it in log space so it racks smoothly. All sky in the spot = focus at infinity.
const float SKY = 0.9995, ZMIN = 0.1, ZMAX = 6000.0;
void main(){
  float sl = 0.0, sw = 0.0;
  for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) {
    vec2 o = vec2(float(x), float(y)) * 0.5;      // -1..1
    float r2 = dot(o, o);
    if (r2 > 1.0) continue;
    vec2 p = vec2(0.5) + o * Focus.z;
    float d = texture(Depth, p).r;
    if (d >= SKY) continue;
    vec4 c = InvProj * vec4(p * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);
    float z = clamp(-c.z / c.w, ZMIN, ZMAX);
    float w = 1.0 - 0.6 * r2;
    sl += w * log(z); sw += w;
  }
  float zt = sw > 0.0 ? exp(sl / sw) : ZMAX;
  float v = clamp(log(zt / ZMIN) / log(ZMAX / ZMIN), 0.0, 0.9999);
  vec4 t = texture(PrevFocus, vec2(0.5));
  float pv = t.r + t.g / 255.0;
  float cur = Focus.y > 0.5 ? v : mix(v, pv, Focus.x);
  fragColor = vec4(floor(cur * 255.0) / 255.0, fract(cur * 255.0), 0.0, 1.0);
}
