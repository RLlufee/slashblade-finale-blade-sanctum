#version 150

#moj_import <annihilationblade:st_common.glsl>

// 永夜引擎 Body 层国风水墨翻卷魔气片元着色器（采样 2x2 水墨烟团图集，预乘 Alpha 压暗背景）
uniform sampler2D Sampler0; // R32F 场景硬件深度
uniform sampler2D Sampler1; // nf_vfx_ink_smoke.png (2x2 水墨烟团：r=浓墨体, g=卷曲笔触脊, b=溶解图, a=轮廓)
uniform sampler3D Noise3D;  // GL_TEXTURE12 64^3 体积噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 SmokeMeta;     // x=软深度宽度(米), y=hasNoise3D(>0.5), z=全局浓度倍率, w=形态form01

in vec4 vColor;             // r=紫金滚边权重, g=剩余生命life01, b=随机种子seed01, a=峰值不透明度
in vec2 vUv;                // [-1, 1] 公告板局部坐标
in vec3 vWorldRel;
in float vViewDist;

out vec4 fragColor;

float evalLinearDepth(vec2 screenUv) {
    float rawDepth = textureLod(Sampler0, clamp(screenUv, vec2(0.001), vec2(0.999)), 0.0).r;
    if (rawDepth >= 0.99995) {
        return 1.0e5;
    }
    vec4 ndc = vec4(screenUv * 2.0 - 1.0, rawDepth * 2.0 - 1.0, 1.0);
    vec4 viewP = InvProj * ndc;
    return max(-viewP.z / max(abs(viewP.w), 1.0e-5), 0.01);
}

vec4 sampleNoise3(vec3 p, float hasTex) {
    if (hasTex > 0.5) {
        return textureLod(Noise3D, p, 0.0);
    }
    float n1 = stNoise3(p * 2.4);
    float n2 = stNoise3(p * 4.8 + vec3(2.3, 1.1, 3.7));
    return vec4(n1, n2, fract(n1 * 2.13 + n2), n1 * 0.55 + n2 * 0.45);
}

void main() {
    float r = length(vUv);
    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    float sceneLinZ = evalLinearDepth(screenUv);
    float hasTex = SmokeMeta.y;

    float seed = vColor.b;
    vec3 pFlow = vec3(vUv * 0.78, seed * 4.3) + vec3(seed * 2.7, -StTime * 0.36, StTime * 0.16);
    vec4 nFlow = sampleNoise3(pFlow, hasTex);

    // 2x2 格随机抽取手绘水墨烟团，并在格内施加柔和 3D 流动扭曲使墨卷自然呼吸翻涌
    float tileId = floor(clamp(seed * 3.999, 0.0, 3.0));
    vec2 tileBase = vec2(mod(tileId, 2.0), floor(tileId * 0.5)) * 0.5;
    vec2 localUv = vUv * 0.5 + 0.5;
    vec2 warpedLocal = clamp(localUv + (nFlow.rg - 0.5) * 0.075, vec2(0.015), vec2(0.985));
    vec2 atlasUv = tileBase + warpedLocal * 0.5;
    vec4 ink = textureLod(Sampler1, atlasUv, 0.0);

    if (r >= 1.02 || ink.a <= 0.015) {
        discard;
    }

    float softDist = max(SmokeMeta.x, 0.10);
    float depthFade = stSaturate((sceneLinZ - vViewDist) / softDist);
    if (depthFade <= 0.004) {
        discard;
    }

    // 随粒子寿命沿水墨溶解图由外围飞白向浓墨核心自然消散
    float life01 = stSaturate(vColor.g);
    float dissolveCut = (1.0 - life01) * 0.88;
    float dissolve = smoothstep(dissolveCut - 0.14, dissolveCut + 0.24, ink.b * 0.78 + nFlow.b * 0.26);
    float mask = ink.a * dissolve;
    float outAlpha = stSaturate(mask * vColor.a * max(SmokeMeta.z, 0.0) * depthFade);
    if (outAlpha <= 0.010) {
        discard;
    }

    // 浓黑玄墨主体 + 手绘卷曲笔锋暗紫/微金滚边（无纯白雾核，在白昼草地上形成强暗场衬托）
    float tint = stSaturate(vColor.r);
    float form = stSaturate(SmokeMeta.w);
    vec3 inkCore = mix(vec3(0.0012, 0.0007, 0.0032), vec3(0.0048, 0.0012, 0.0145), tint);
    vec3 rimPurple = vec3(0.095, 0.014, 0.268);
    vec3 rimGold = vec3(0.265, 0.160, 0.020);
    float goldMix = step(0.22, form) * smoothstep(0.28, 0.58, form) * (1.0 - smoothstep(0.70, 0.94, form) * 0.72);
    vec3 rimCol = mix(rimPurple, rimGold, goldMix * smoothstep(0.45, 0.95, ink.g));

    // 亮脊笔触保留鲜明手绘卷纹层次，同时外缘溶解线泛出微弱暗紫余烬
    float edgeEmber = smoothstep(0.06, 0.34, dissolve) * (1.0 - smoothstep(0.42, 0.78, dissolve));
    float curlHighlight = stSafePow(stSaturate(ink.g), 1.45) * (0.42 + 0.58 * tint);
    vec3 smokeLin = inkCore * (0.78 + 0.35 * ink.r)
                  + rimCol * (curlHighlight * 0.36 + edgeEmber * 0.28);

    fragColor = vec4(stSanitize(smokeLin) * outAlpha, outAlpha);
}
