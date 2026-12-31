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
const float CORE_WHITE = 0.55;
const float GLOW_GAIN = 1.6;
void main() {
    vec4 tex = texture(Sampler0, vUv);
    float light = max(tex.r, max(tex.g, tex.b)) * tex.a;
    if (light <= 0.0) {
        discard;
    }
    vec3 tint = mix(vColor.rgb, vec3(1.0), CORE_WHITE * pow(light, 4.0));
    float alpha = clamp(light * vColor.a * GLOW_GAIN, 0.0, 1.0);
    fragColor = vec4(tint, alpha);
}
