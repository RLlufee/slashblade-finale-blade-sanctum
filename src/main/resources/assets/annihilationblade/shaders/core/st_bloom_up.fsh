#version 150

#moj_import <annihilationblade:st_common.glsl>

// 6 级 HDR 泛光帐篷升采样（Step 2 升级：RGB 常规双频泛光 + Alpha 独立 1.65× 更宽 DOPPLER_SIGMA 非对称多普勒泛光）
uniform sampler2D Sampler0; // 更低分辨率一级
uniform sampler2D Sampler1; // 当前级降采样
uniform vec2 TexelSize;
uniform vec2 BlendParams;   // x = 滤波半径, y = 扩散混合权重

in vec2 texCoord;

out vec4 fragColor;

void main() {
    // 1. RGB 常规能量守恒双频 9-tap Tent 升采样
    vec2 d = TexelSize * BlendParams.x;
    vec3 upRgb =
        texture(Sampler0, texCoord + vec2(-d.x,  d.y)).rgb +
        texture(Sampler0, texCoord + vec2( 0.0,  d.y)).rgb * 2.0 +
        texture(Sampler0, texCoord + vec2( d.x,  d.y)).rgb +
        texture(Sampler0, texCoord + vec2(-d.x,  0.0)).rgb * 2.0 +
        texture(Sampler0, texCoord).rgb * 4.0 +
        texture(Sampler0, texCoord + vec2( d.x,  0.0)).rgb * 2.0 +
        texture(Sampler0, texCoord + vec2(-d.x, -d.y)).rgb +
        texture(Sampler0, texCoord + vec2( 0.0, -d.y)).rgb * 2.0 +
        texture(Sampler0, texCoord + vec2( d.x, -d.y)).rgb;
    upRgb = stSanitize(upRgb * (1.0 / 16.0));

    // 2. Alpha 独立更宽半径 DOPPLER_SIGMA（1.65× 广域非对称多普勒镜头光晕，零额外显存）
    vec2 dd = d * 1.65;
    float upDoppler =
        texture(Sampler0, clamp(texCoord + vec2(-dd.x,  dd.y), vec2(0.0005), vec2(0.9995))).a +
        texture(Sampler0, clamp(texCoord + vec2(  0.0,  dd.y), vec2(0.0005), vec2(0.9995))).a * 2.0 +
        texture(Sampler0, clamp(texCoord + vec2( dd.x,  dd.y), vec2(0.0005), vec2(0.9995))).a +
        texture(Sampler0, clamp(texCoord + vec2(-dd.x,   0.0), vec2(0.0005), vec2(0.9995))).a * 2.0 +
        texture(Sampler0, texCoord).a * 4.0 +
        texture(Sampler0, clamp(texCoord + vec2( dd.x,   0.0), vec2(0.0005), vec2(0.9995))).a * 2.0 +
        texture(Sampler0, clamp(texCoord + vec2(-dd.x, -dd.y), vec2(0.0005), vec2(0.9995))).a +
        texture(Sampler0, clamp(texCoord + vec2(  0.0, -dd.y), vec2(0.0005), vec2(0.9995))).a * 2.0 +
        texture(Sampler0, clamp(texCoord + vec2( dd.x, -dd.y), vec2(0.0005), vec2(0.9995))).a;
    upDoppler = max(isnan(upDoppler) || isinf(upDoppler) ? 0.0 : upDoppler * (1.0 / 16.0), 0.0);

    vec4 current = stSanitize4(texture(Sampler1, texCoord));
    float scatterRgb = clamp(BlendParams.y, 0.05, 0.92);
    float scatterDoppler = clamp(scatterRgb * 1.28 + 0.10, 0.30, 0.95);
    vec3 outRgb = mix(max(current.rgb, vec3(0.0)), upRgb, scatterRgb);
    float outAlpha = mix(max(current.a, 0.0), upDoppler, scatterDoppler);
    fragColor = vec4(stSanitize(outRgb), max(outAlpha, 0.0));
}
