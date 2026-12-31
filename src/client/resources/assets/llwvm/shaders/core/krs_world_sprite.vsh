#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform KrsWorld {
    mat4 ViewProj;
    vec4 Params;
};

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;

layout(location = 0) out vec2 vUv;
layout(location = 1) out vec4 vColor;

void main() {
    gl_Position = ViewProj * vec4(Position, 1.0);
    vUv = UV0;
    vColor = Color;
}
