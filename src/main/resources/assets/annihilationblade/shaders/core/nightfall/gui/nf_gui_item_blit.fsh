#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// 魔龙夜陨 GUI/ItemZoom 离屏 FBO 最终合成贴回片元着色器（预乘 Alpha 输出）
// Sampler0=iconCapture(3D本体), Sampler1=iconRim(线性HDR液态流焰+暗渊托底Alpha),
// Sampler2=bloomTight(贴身紧泛光), Sampler3=bloomWide(远距柔泛光)
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;

uniform vec4 BlitParams; // x=formProgress(0/0.5/1), y=energyScale, z=tightBloomGain, w=wideBloomGain

in vec2 texCoord0;

out vec4 fragColor;

void main() {
    // 屏幕 GUI 坐标系 Y 向下递增，翻转 V 轴使 (-1,-1) 顶部左角映射 OpenGL FBO 顶部 (0,1)
    vec2 uv = vec2(texCoord0.x, 1.0 - texCoord0.y);
    float edgeFade = 1.0 - smoothstep(0.45, 0.495, max(abs(uv.x - 0.5), abs(uv.y - 0.5)));

    vec4 cap = textureLod(Sampler0, uv, 0.0);
    // 4 点帐篷滤波升采样半分辨率流焰图，平滑高倍预览边缘
    vec2 rimTexel = vec2(1.0) / max(vec2(textureSize(Sampler1, 0)), vec2(1.0));
    vec2 ro = rimTexel * 0.45;
    vec4 rim = 0.25 * (
          textureLod(Sampler1, clamp(uv + vec2(-ro.x, -ro.y), vec2(0.001), vec2(0.999)), 0.0)
        + textureLod(Sampler1, clamp(uv + vec2( ro.x, -ro.y), vec2(0.001), vec2(0.999)), 0.0)
        + textureLod(Sampler1, clamp(uv + vec2(-ro.x,  ro.y), vec2(0.001), vec2(0.999)), 0.0)
        + textureLod(Sampler1, clamp(uv + vec2( ro.x,  ro.y), vec2(0.001), vec2(0.999)), 0.0)
    );
    vec3 bloomTight = max(stSanitize(textureLod(Sampler2, uv, 0.0).rgb), vec3(0.0));
    vec3 bloomWide  = max(stSanitize(textureLod(Sampler3, uv, 0.0).rgb), vec3(0.0));

    float capA = stSaturate(cap.a);
    float darkA = stSaturate(rim.a) * (1.0 - capA) * edgeFade;

    float form = stSaturate(BlitParams.x);
    float energy = max(BlitParams.y, 0.25);
    float tightGain = max(BlitParams.z, 0.0);
    float wideGain = max(BlitParams.w, 0.0);

    float t12 = smoothstep(0.14, 0.46, form);
    float t23 = smoothstep(0.54, 0.86, form);
    vec3 darkInk = mix(mix(vec3(0.010, 0.004, 0.028), vec3(0.026, 0.005, 0.002), t12), vec3(0.014, 0.003, 0.028), t23);

    vec3 outerHdr = (max(rim.rgb, vec3(0.0)) * (1.0 - capA)
                  + bloomTight * (tightGain * (1.0 - capA * 0.88))
                  + bloomWide  * (wideGain  * (1.0 - capA * 0.94))) * edgeFade;
    vec3 outerGlow = stLinearToSrgb(stAgxToneMap(outerHdr * energy));

    // 本体仅叠加来自 rim 廓内灼光（不叠加外围模糊光晕），保留黑曜刀腹与磨砂封印龙首暗面对比
    vec3 innerSear = stLinearToSrgb(stAgxToneMap(max(rim.rgb, vec3(0.0)) * (energy * capA * edgeFade)));
    vec3 bodyCol = cap.rgb;
    vec3 bodyLit = bodyCol + innerSear * (vec3(1.0) - bodyCol * 0.65) * 0.56;

    // 外焰按发光亮度同步提高吸收 Alpha，在浅灰 MC 背包槽位下先压暗底色再叠加高饱和流焰
    float outerLuma = max(outerGlow.r, max(outerGlow.g, outerGlow.b));
    float outerAlpha = stSaturate(max(darkA, stSafePow(outerLuma, 0.82) * 0.88)) * (1.0 - capA) * edgeFade;

    vec3 outerCol = darkInk * outerAlpha + outerGlow;
    vec3 outRgb = bodyLit + outerCol;
    float outAlpha = stSaturate(max(capA, outerAlpha));
    if (outAlpha <= 0.004 && max(outRgb.r, max(outRgb.g, outRgb.b)) <= 0.004) {
        discard;
    }

    fragColor = vec4(stSanitize(outRgb), outAlpha);
}
