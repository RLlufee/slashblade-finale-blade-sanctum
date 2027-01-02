#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:nf_presence_math.glsl>

// D1 三段龙翼与三态常驻黑曜巨翼线性 HDR 自发光层
// 翼膜中段压深，在紫霄雷脉、弯月焦锋、暗焰曳尾侵蚀边、腕爪与指尖骨刃锋尖输出 HDR
uniform sampler2D Sampler0;   // 场景深度图 (R32F)
uniform sampler2D Sampler1;   // nf_vfx_ink_flame.png (水墨飞白魔焰贴图)
uniform sampler2D Sampler2;   // nf_form3_wing_membrane.png (R=鳞革高度, G=紫霄雷脉, B=后缘古金与星尘, A=厚度/边缘微蚀)
uniform sampler3D Noise3D;    // GL_TEXTURE12 64^3 体积噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform float NearVisibility; // F5 近距批次可见度，常规与沙盒绘制为 1.0
uniform vec4 WingMeta;        // x=全局透明度, y=形态覆盖(<0用顶点), z=HDR增益, w=是否有Noise3D
uniform vec4 WingExtra;       // x=保留, y=环境光亮度(0.42..1.0), z=启用三态翼膜贴图(>0.5), w=战斗增强(0..1)

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in vec3 vWingMeta;            // x=seed01, y=flapPulse01, z=auxSlot/sssWeight
flat in int vPartType;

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
    float n1 = stNoise3(p * 2.6);
    float n2 = stNoise3(p * 5.2 + vec3(2.1, 1.3, 3.7));
    return vec4(n1, n2, fract(n1 * 1.93 + n2), n1 * 0.58 + n2 * 0.42);
}

vec3 evalWingHdrColor(float form, float goldSelect) {
    vec3 cPurple = vec3(0.36, 0.012, 1.85);
    vec3 cCrimson = vec3(0.84, 0.032, 0.88);
    vec3 cMoltenGold = vec3(2.45, 0.98, 0.03);
    vec3 cAntiqueGold = vec3(2.28, 1.32, 0.15);

    vec3 f1 = mix(cPurple, cCrimson, smoothstep(0.64, 0.94, goldSelect) * 0.36);
    if (form < 0.22) {
        return f1;
    }
    vec3 f2 = mix(cPurple * 0.78, cMoltenGold, smoothstep(0.20, 0.54, goldSelect));
    vec3 f3 = mix(vec3(0.56, 0.036, 2.24), cAntiqueGold, smoothstep(0.66, 0.88, goldSelect));

    float t12 = smoothstep(0.18, 0.46, form);
    float t23 = smoothstep(0.56, 0.88, form);
    return mix(mix(f1, f2, t12), f3, t23);
}

void main() {
    // 顶层一致控制流求导与显式 Mip 层级计算
    vec2 duvDx = dFdx(vUv);
    vec2 duvDy = dFdy(vUv);
    vec2 dUv = abs(duvDx) + abs(duvDy);
    float uvFootprint = max(dUv.x, dUv.y);
    float worldStep = length(fwidth(vWorldRel));
    float aaFade = (1.0 - smoothstep(0.045, 0.20, uvFootprint))
                 * (1.0 - smoothstep(0.022, 0.11, worldStep));
    vec2 memTexSize = max(vec2(textureSize(Sampler2, 0)), vec2(64.0));
    float memLod = nfMip(duvDx, duvDy, memTexSize);

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneLinZ = evalLinearDepth(screenUv);
    float hasTex = WingMeta.w;

    vec3 baseP = vWorldRel * 0.88 + vec3(vWingMeta.x * 3.1, -StTime * 0.20, vWingMeta.x * 1.9);
    vec4 n0 = sampleNoise3(baseP, hasTex);
    vec4 n1 = sampleNoise3(baseP * 2.15 + vec3(n0.g * 0.38, -n0.r * 0.30, 0.41), hasTex);

    vec3 skirtP = vec3(vUv.x * 4.6 + vWingMeta.x * 3.7, vUv.y * 2.2 - StTime * 1.65, StTime * 0.28 + vWingMeta.x * 2.1);
    vec4 nfA = sampleNoise3(skirtP * 0.62, hasTex);
    vec4 nfB = sampleNoise3(skirtP * 1.40 + vec3(nfA.r * 0.42, -nfA.g * 0.36, 0.29), hasTex);

    if (vViewDist > sceneLinZ + 0.08) {
        discard;
    }

    float alpha = stSaturate(stSanitize1(vColor.a * WingMeta.x));
    float guard = nfReticleVisibility(gl_FragCoord.xy, OutSize, vViewDist, NearVisibility);
    if (guard == 0.0 || alpha <= 0.004) {
        discard;
    }
    alpha *= guard;

    float form = (WingMeta.y >= 0.0) ? stSaturate(WingMeta.y) : stSaturate(vColor.g);
    float combat = stSaturate(WingExtra.w);
    bool useForm3Tex = (WingExtra.z > 0.5 && form > 0.65);
    vec3 n = nfUnit(vWorldNorm, vec3(0.0, 1.0, 0.0));
    if (!gl_FrontFacing) {
        n = -n;
    }
    vec3 viewDir = nfUnit(-vWorldRel, vec3(0.0, 0.0, 1.0));
    float fresnel = stSafePow(1.0 - abs(dot(n, viewDir)), 3.8);

    float surge = max(smoothstep(0.86, 0.99, vColor.r), combat * 0.85);
    float goldMask = stSaturate(vColor.b);
    float waveSin = 0.5 + 0.5 * sin(StTime * (2.8 + surge * 2.4) - vUv.y * 6.4 + vWingMeta.y * 2.4);
    float waveBand = stSafePow(waveSin, 3.2);
    float pulse = 0.56 + 0.60 * waveBand;
    float surgeGain = mix(1.0, 1.36, surge);

    vec2 wingFlameUv = vec2(
        fract(vUv.x * 2.2 - StTime * 0.58 + vWingMeta.x * 1.9 + (nfA.r - 0.5) * 0.08),
        clamp(1.0 - vUv.y + (nfB.g - 0.5) * 0.07, 0.01, 0.99)
    );
    vec4 wingFlameTex = textureLod(Sampler1, wingFlameUv, useForm3Tex ? 1.2 : 0.0);

    vec3 hdr = vec3(0.0);

    if (vPartType == 4) {
        // 弯月后缘水墨拖焰裙：三态大幅压低 HDR 防粉紫碎噪，仅贴翼缘保留微弱深靛紫丝
        float edgeSide = smoothstep(0.0, 0.10, vUv.x) * (1.0 - smoothstep(0.90, 1.0, vUv.x));
        if (useForm3Tex) {
            float rootZone = smoothstep(0.02, 0.14, vUv.y) * (1.0 - smoothstep(0.18, 0.58, vUv.y));
            float mask3 = wingFlameTex.a * (0.42 + 0.58 * edgeSide) * rootZone;
            if (mask3 <= 0.018) {
                discard;
            }
            float crest3 = stSafePow(stSaturate(wingFlameTex.g), 2.85) * (0.42 + 0.58 * edgeSide) * rootZone;
            float sparks3 = stSafePow(stSaturate(wingFlameTex.b), 3.60) * (0.42 + 0.58 * edgeSide) * rootZone;
            float hasGold = smoothstep(0.12, 0.24, goldMask);
            hdr = (vec3(0.30, 0.010, 1.52) * (crest3 * 0.22) + vec3(2.14, 1.22, 0.11) * (sparks3 * 0.24 * hasGold)) * pulse;
        } else {
            float tipZone = smoothstep(0.12, 0.48, vUv.y) * (1.0 - smoothstep(0.45, 0.96, vUv.y));
            float mask = wingFlameTex.a * (0.45 + 0.55 * edgeSide) * tipZone;
            if (mask <= 0.015) {
                discard;
            }
            float crest = stSafePow(stSaturate(wingFlameTex.g), 2.10) * (0.45 + 0.55 * edgeSide) * tipZone;
            float sparks = stSafePow(stSaturate(wingFlameTex.b), 2.60) * (0.45 + 0.55 * edgeSide) * smoothstep(0.24, 0.85, vUv.y);
            vec3 flameCol = evalWingHdrColor(form, (0.28 + 0.54 * waveBand) * goldMask);
            vec3 sparkCol = evalWingHdrColor(form, 0.92 * goldMask);
            hdr = (flameCol * (crest * 0.62) + sparkCol * (sparks * 0.88)) * pulse * surgeGain;
        }
    } else if (vPartType == 0) {
        // 纤细高饱和王室紫分叉龙脉 + 弯月外缘古金细线收锋
        vec2 warpUv = vec2(
            vUv.x * 3.0 + (n0.r - 0.5) * 0.68 + (n1.g - 0.5) * 0.26,
            vUv.y * 2.4 + (n0.g - 0.5) * 0.44
        );
        float ridgeMain = 1.0 - abs(sin(warpUv.x * ST_PI + n0.b * 2.4));
        float veinPrimary = stSafePow(stSaturate(ridgeMain), 15.0) * smoothstep(0.06, 0.90, vUv.y) * aaFade;
        float ridgeBranch = 1.0 - abs((n0.r * 0.55 + n1.r * 0.45) * 2.0 - 1.0);
        float veinWeb = stSafePow(stSaturate(ridgeBranch), 11.5) * smoothstep(0.14, 0.95, vUv.y) * aaFade;
        float veinMask = stSaturate(veinPrimary * 0.82 + veinWeb * 0.52);

        float edgeWave = (nfA.r - 0.5) * 0.052;
        float edgeTrim = smoothstep(0.895, 0.982, vUv.y + edgeWave);
        float edgeCore = smoothstep(0.940, 0.995, vUv.y + edgeWave);

        vec3 veinCol = evalWingHdrColor(form, (0.12 + 0.20 * waveBand) * goldMask);
        vec3 trimPurple = evalWingHdrColor(form, 0.26 * goldMask);
        vec3 coreGold = (form > 0.28)
            ? evalWingHdrColor(form, 0.96 * goldMask)
            : evalWingHdrColor(0.0, 0.85);

        if (useForm3Tex) {
            // 三态紫霄分叉雷脉主导（G 通道）+ 后缘克制古金焦锋/星尘点睛（B 通道）
            vec2 memUv = clamp(vUv, vec2(0.002), vec2(0.998));
            vec4 memTex = textureLod(Sampler2, memUv, clamp(memLod, 0.0, 4.0));
            float edgeFray = mix(1.0, smoothstep(0.08, 0.65, memTex.a), smoothstep(0.90, 0.99, vUv.y));
            if (edgeFray <= 0.035) {
                discard;
            }
            float texVein = smoothstep(0.12, 0.80, memTex.g);
            float texGold = smoothstep(0.10, 0.68, memTex.b);
            float hasGoldTint = smoothstep(0.12, 0.24, goldMask);
            float veinFlow = 0.62 + 0.56 * stSafePow(0.5 + 0.5 * sin(StTime * (3.0 + combat * 2.4) - vUv.y * 7.2 + vWingMeta.y * 2.6 + memTex.r * 2.4), 2.8);
            vec3 violetCore = vec3(0.34, 0.012, 1.82);
            vec3 violetElectric = vec3(0.58, 0.044, 2.28);
            vec3 antiqueGoldHdr = vec3(2.26, 1.30, 0.12);
            float combinedVein = stSaturate(texVein * 1.02 + veinMask * 0.24);
            hdr = (mix(violetCore, violetElectric, smoothstep(0.45, 0.95, texVein) * waveBand)
                   * (combinedVein * veinFlow * 0.78 + edgeTrim * 0.50)
                 + antiqueGoldHdr * ((texGold * 1.48 + edgeCore * 0.92) * hasGoldTint))
                * pulse * surgeGain * edgeFray;
        } else {
            hdr = veinCol * (veinMask * (0.62 + 0.48 * waveBand)) * pulse
                + (trimPurple * (edgeTrim * 0.84 + edgeTrim * veinMask * 0.48) + coreGold * (edgeCore * 1.62)) * pulse * surgeGain;
        }
    } else if (vPartType == 2 || vPartType == 3) {
        // 腕部弯勾巨爪与 5 根指尖黑曜逆鳞骨刃：刀尖古金点睛
        float edgeSlot = smoothstep(0.60, 0.86, vWingMeta.z);
        float tip = smoothstep(0.58, 0.99, vUv.x);
        float tipSharp = tip * tip;
        vec3 bladeCol = evalWingHdrColor(form, (0.55 + 0.45 * tip) * goldMask);
        float f3BladeGold = useForm3Tex ? smoothstep(0.44, 0.92, vUv.x) * smoothstep(0.12, 0.24, goldMask) : 0.0;
        hdr = (bladeCol * (edgeSlot * 0.95 + tipSharp * 1.52 + fresnel * (0.14 + 0.24 * surge))
             + vec3(2.28, 1.32, 0.13) * (f3BladeGold * 1.38)) * pulse * surgeGain;
    } else {
        // 六棱黑曜龙骨：主面不自发光，仅底槽与背棘细微能量脉
        float seamSlot = smoothstep(0.64, 0.86, vWingMeta.z);
        vec3 boneCol = evalWingHdrColor(form, (0.18 + 0.28 * waveBand) * goldMask);
        hdr = boneCol * (seamSlot * (0.76 + 0.44 * waveBand) + fresnel * 0.08 * (0.5 + surge)) * pulse * surgeGain;
    }

    float vis2 = alpha * alpha;
    hdr *= (0.40 + 0.64 * vColor.r) * max(WingMeta.z, 0.0) * vis2;
    hdr = clamp(stSanitize(hdr), vec3(0.0), vec3(5.4));
    fragColor = vec4(hdr, 0.0);
}
