#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform KrsWorldPost {
    vec4 PostParams;
};

uniform sampler2D SceneBefore;
uniform sampler2D SceneAfter;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    vec3 before = texture(SceneBefore, texCoord).rgb;
    vec3 after = texture(SceneAfter, texCoord).rgb;
    vec3 diff = max(after - before, vec3(0.0));
    float peak = max(diff.r, max(diff.g, diff.b));
    float mask = smoothstep(PostParams.y, PostParams.z, peak);
    fragColor = vec4(diff * mask * PostParams.x, 1.0);
}
