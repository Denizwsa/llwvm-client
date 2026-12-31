#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform KrsWorldPostBlur {
    vec4 Texel;
    vec4 Params;
};
uniform sampler2D BlurSource;
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;
void main() {
    vec2 hp = Texel.xy * Params.x;
    vec4 sum = texture(BlurSource, texCoord + vec2(-hp.x * 2.0, 0.0));
    sum += texture(BlurSource, texCoord + vec2(-hp.x, hp.y)) * 2.0;
    sum += texture(BlurSource, texCoord + vec2(0.0, hp.y * 2.0));
    sum += texture(BlurSource, texCoord + vec2(hp.x, hp.y)) * 2.0;
    sum += texture(BlurSource, texCoord + vec2(hp.x * 2.0, 0.0));
    sum += texture(BlurSource, texCoord + vec2(hp.x, -hp.y)) * 2.0;
    sum += texture(BlurSource, texCoord + vec2(0.0, -hp.y * 2.0));
    sum += texture(BlurSource, texCoord + vec2(-hp.x, -hp.y)) * 2.0;
    fragColor = vec4((sum * 0.083333336).rgb, 1.0);
}
