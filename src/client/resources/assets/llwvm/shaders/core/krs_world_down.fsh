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
    vec2 hp = Texel.xy;
    vec4 sum = texture(BlurSource, texCoord) * 4.0;
    sum += texture(BlurSource, texCoord - hp);
    sum += texture(BlurSource, texCoord + hp);
    sum += texture(BlurSource, texCoord + vec2(hp.x, -hp.y));
    sum += texture(BlurSource, texCoord - vec2(hp.x, -hp.y));
    fragColor = vec4((sum * 0.125).rgb * Params.y, 1.0);
}
