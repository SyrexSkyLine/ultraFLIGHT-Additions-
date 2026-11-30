#version 150
in vec3 Position;
in vec4 Color;
uniform mat4 WaterView;
uniform mat4 WaterProj;
uniform vec4 WaterOrigin;
out vec2 waterPos;
out vec4 waterColour;
void main() {
    gl_Position = WaterProj * WaterView * vec4(Position, 1.0);
    waterPos = Position.xz + WaterOrigin.xy;
    waterColour = Color;
}
