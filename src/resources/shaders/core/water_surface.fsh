#version 150
uniform vec4 WaterParams;
uniform vec4 WaterOrigin;
in vec2 waterPos;
in vec4 waterColour;
out vec4 fragColor;
void main() {
    float t = WaterOrigin.z * WaterParams.x;
    vec2 p = waterPos * WaterParams.y;
    float a = sin(dot(p, vec2(0.86, 0.51)) * 3.2 + t);
    float b = sin(dot(p, vec2(-0.44, 0.90)) * 5.1 - t * 0.73);
    float ripple = pow(max(0.0, a * 0.65 + b * 0.35), 4.0);
    vec3 tint = mix(waterColour.rgb, vec3(0.55, 0.78, 0.92), 0.18 + ripple * 0.45 * WaterParams.z);
    fragColor = vec4(tint, clamp(WaterParams.w * (0.45 + ripple * WaterParams.z), 0.0, 0.8));
}
