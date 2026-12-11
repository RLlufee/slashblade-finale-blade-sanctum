#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// 湮灭之刃掌中终焉终端 · 电影级线性 HDR 光学后处理（RGBA16F）
//   - Mode 0：柔和膝部高能阈值提取（仅光子环、蓝移炽锋与高能星尘进入泛光）
//   - Mode 1：9-tap 可分离宽半径高斯模糊（1/2 精细泛光 + 1/4 宽柔光学 Halation）
//   - Mode 2：电影变形镜头水平星芒拉伸（Anamorphic Lens Flare，微染空间冰青色温）
//   - Mode 3：AgX 电影色调映射 + 轻微光学暗角 + 蓝噪声防色带微粒（支持 Z1 背层与 Z3 前景透明叠合）
// =================================================================================================

uniform sampler2D Sampler0; // 主 HDR 输入 / 模糊源
uniform sampler2D Sampler1; // 多级高斯宽柔 Bloom
uniform sampler2D Sampler2; // 水平变形电影星芒
uniform sampler2D Sampler3; // 64x64 蓝噪声

uniform vec2 OutSize;       // 目标物理像素尺寸
uniform vec2 TexelSize;     // 1.0 / 源纹理尺寸
uniform vec4 PostMeta;      // x=mode(0..3), y=dirX, z=dirY, w=strength/threshold
uniform vec4 CompMeta;      // x=bloomGain, y=flareGain, z=isForeground(0/1), w=exposure

in vec2 texCoord;
out vec4 fragColor;

vec3 agxToneMapTerminus(vec3 x) {
    x = max(x, vec3(0.0));
    const mat3 agxIn = mat3(
        0.842479062253094, 0.0423282422610123, 0.0423756549057051,
        0.0784335999999992, 0.878468636469772, 0.0784336,
        0.0792237451477643, 0.0791661274605434, 0.879142973793104
    );
    const mat3 agxOut = mat3(
        1.19687900512017, -0.0528968517574562, -0.0529716355144438,
        -0.0980208811401368, 1.15190312990417, -0.0980434501171241,
        -0.0990297440797205, -0.0989611768448433, 1.15107367264116
    );
    vec3 v = agxIn * x;
    v = clamp((log2(max(v, vec3(1.0e-5))) + 12.47393) / 16.5, 0.0, 1.0);
    vec3 v2 = v * v;
    vec3 v4 = v2 * v2;
    vec3 poly = 15.5 * v4 * v2 - 40.14 * v4 * v + 31.96 * v4 - 6.868 * v2 * v + 0.4298 * v2 + 0.1191 * v - 0.00232;
    vec3 mapped = stSaturate3(agxOut * poly);
    float luma = dot(mapped, vec3(0.2126, 0.7152, 0.0722));
    return stSaturate3(mix(vec3(luma), mapped, 1.16));
}

vec3 linearToSrgb(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(1.0 / 2.2));
}

void main() {
    int mode = clamp(int(PostMeta.x + 0.5), 0, 3);

    if (mode == 0) {
        vec4 src = textureLod(Sampler0, texCoord, 0.0);
        vec3 c = src.rgb * src.a;
        float lum = max(max(c.r, c.g), c.b);
        float thresh = max(PostMeta.w, 0.05);
        float knee = thresh * 0.55;
        float soft = clamp(lum - thresh + knee, 0.0, 2.0 * knee);
        soft = (soft * soft) / max(4.0 * knee, 1.0e-4);
        float contrib = max(soft, lum - thresh) / max(lum, 1.0e-4);
        fragColor = vec4(stSanitize(c * stSaturate(contrib)), 1.0);
        return;
    }

    if (mode == 1) {
        vec2 dir = PostMeta.yz * TexelSize * PostMeta.w;
        const float w0 = 0.227027;
        const float w1 = 0.1945946;
        const float w2 = 0.1216216;
        const float w3 = 0.054054;
        const float w4 = 0.016216;
        vec3 sum = textureLod(Sampler0, texCoord, 0.0).rgb * w0;
        sum += (textureLod(Sampler0, clamp(texCoord + dir * 1.0, vec2(0.001), vec2(0.999)), 0.0).rgb
              + textureLod(Sampler0, clamp(texCoord - dir * 1.0, vec2(0.001), vec2(0.999)), 0.0).rgb) * w1;
        sum += (textureLod(Sampler0, clamp(texCoord + dir * 2.0, vec2(0.001), vec2(0.999)), 0.0).rgb
              + textureLod(Sampler0, clamp(texCoord - dir * 2.0, vec2(0.001), vec2(0.999)), 0.0).rgb) * w2;
        sum += (textureLod(Sampler0, clamp(texCoord + dir * 3.0, vec2(0.001), vec2(0.999)), 0.0).rgb
              + textureLod(Sampler0, clamp(texCoord - dir * 3.0, vec2(0.001), vec2(0.999)), 0.0).rgb) * w3;
        sum += (textureLod(Sampler0, clamp(texCoord + dir * 4.0, vec2(0.001), vec2(0.999)), 0.0).rgb
              + textureLod(Sampler0, clamp(texCoord - dir * 4.0, vec2(0.001), vec2(0.999)), 0.0).rgb) * w4;
        fragColor = vec4(stSanitize(sum), 1.0);
        return;
    }

    if (mode == 2) {
        vec2 stepX = vec2(TexelSize.x * PostMeta.w, 0.0);
        vec3 sum = vec3(0.0);
        float wSum = 0.0;
        for (int i = -12; i <= 12; i++) {
            float fi = float(i);
            float wt = exp(-abs(fi) * 0.24);
            vec3 s = textureLod(Sampler0, clamp(texCoord + stepX * fi, vec2(0.001), vec2(0.999)), 0.0).rgb;
            sum += s * wt;
            wSum += wt;
        }
        vec3 flare = (sum / max(wSum, 1.0e-4)) * vec3(0.55, 0.90, 1.15);
        fragColor = vec4(stSanitize(flare), 1.0);
        return;
    }

    // Mode 3：AgX 电影合成
    vec4 base = textureLod(Sampler0, texCoord, 0.0);
    vec3 bloom = textureLod(Sampler1, texCoord, 0.0).rgb * CompMeta.x;
    vec3 flare = textureLod(Sampler2, texCoord, 0.0).rgb * CompMeta.y;
    float isFg = CompMeta.z;
    float exposure = max(CompMeta.w, 0.1);

    if (isFg < 0.5) {
        vec3 hdr = (base.rgb + bloom + flare) * exposure;
        vec2 v = (texCoord - 0.5) * vec2(1.15, 1.05);
        float vig = 1.0 - smoothstep(0.45, 1.15, length(v)) * 0.14;
        hdr *= vig;

        vec3 mapped = agxToneMapTerminus(hdr);
        float bn = textureLod(Sampler3, (texCoord * OutSize) / 64.0, 0.0).r - 0.5;
        vec3 srgb = stSaturate3(linearToSrgb(mapped) + vec3(bn * 0.008));
        fragColor = vec4(stSanitize(srgb), 1.0);
    } else {
        vec3 glowOnly = (bloom + flare * 0.65) * exposure;
        float glowLuma = dot(glowOnly, vec3(0.2126, 0.7152, 0.0722));
        vec3 hdr = base.rgb * exposure + glowOnly;
        vec3 mapped = linearToSrgb(agxToneMapTerminus(hdr));
        float outAlpha = stSaturate(max(base.a, stSaturate(glowLuma * 0.52)));
        fragColor = vec4(stSanitize(mapped), outAlpha);
    }
}
