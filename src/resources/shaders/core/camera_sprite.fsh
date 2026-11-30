#version 150
uniform sampler2D Atlas;
in vec2 vloc;
in vec4 vcol;
flat in vec4 vrect;
flat in float vchroma;
out vec4 fragColor;

vec3 tx(vec2 l){
  if (abs(l.x) > 1.0 || abs(l.y) > 1.0) return vec3(0.0);
  return textureLod(Atlas, vrect.xy + vec2(l.x * 0.5 + 0.5, 0.5 - l.y * 0.5) * vrect.zw, 0.0).rgb;
}
void main(){
  vec3 t;
  if (abs(vchroma) < 1e-5) t = tx(vloc);
  else t = vec3(tx(vloc * (1.0 - vchroma)).r, tx(vloc).g, tx(vloc * (1.0 + vchroma)).b);   // lateral chromatic dispersion
  fragColor = vec4(t * vcol.rgb, 1.0);
}
