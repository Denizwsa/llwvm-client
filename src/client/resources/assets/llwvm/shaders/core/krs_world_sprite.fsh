#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform KrsWorld {
    mat4 ViewProj;
    vec4 Params;
};

uniform sampler2D Sampler0;

layout(location = 0) in vec2 vUv;
layout(location = 1) in vec4 vColor;

layout(location = 0) out vec4 fragColor;

void main() {
    vec4 tex = texture(Sampler0, vUv);
    float alpha = tex.a * vColor.a;
    if (alpha <= 0.001) {
        discard;
    }
    float pulse = 1.0 + 0.0 * Params.x;
    fragColor = vec4(tex.rgb * vColor.rgb * pulse, alpha);
}
