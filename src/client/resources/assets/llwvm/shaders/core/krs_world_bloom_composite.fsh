#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform KrsWorldPost {
    vec4 PostParams;
};

uniform sampler2D BloomSource;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    vec3 bloom = texture(BloomSource, texCoord).rgb;
    vec3 color = bloom * PostParams.x * PostParams.w;
    fragColor = vec4(color, 1.0);
}
