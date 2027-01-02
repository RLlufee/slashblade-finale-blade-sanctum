#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:nf_presence_math.glsl>

// D1 三段龙翼与三态常驻黑曜巨翼本体着色器（实体写 D24，弯月暗焰曳尾裙在 depthMask=false 通道绘制）
// 材质：大马士革黑曜玄铁龙骨/爪刃 GGX PBR + 双层视差暗革翼膜 + 三态紫霄雷脉翼膜贴图 + 流动弯月焦锋
uniform sampler2D Sampler0;   // 场景深度图 (R32F)
uniform sampler2D Sampler1;   // nf_vfx_ink_flame.png (水墨飞白魔焰贴图)
uniform sampler2D Sampler2;   // nf_form3_wing_membrane.png (R=鳞革高度, G=紫霄雷脉, B=后缘古金与星尘, A=厚度/边缘微蚀)
uniform sampler3D Noise3D;    // GL_TEXTURE12 64^3 体积噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform float NearVisibility; // F5 近距批次可见度，常规与沙盒绘制为 1.0
uniform vec4 WingMeta;        // x=全局透明度, y=形态覆盖(<0用顶点), z=环境光倍率, w=是否有Noise3D
uniform vec4 WingExtra;       // x=仅写深度PrePass(>0.5), y=环境光亮度(0.42..1.0), z=启用三态翼膜贴图(>0.5), w=战斗增强(0..1)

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

float ggxDistribution(float ndh, float rough) {
    float a = max(rough * rough, 0.032);
    float a2 = a * a;
    float denom = ndh * ndh * (a2 - 1.0) + 1.0;
    return min(a2 / max(ST_PI * denom * denom, 1.0e-5), 5.5);
}

vec3 fresnelSchlick(float cosTheta, vec3 f0) {
    return f0 + (vec3(1.0) - f0) * stSafePow(1.0 - stSaturate(cosTheta), 5.0);
}

vec3 evalObsidianIbl(vec3 reflDir, float rough, float form) {
    float ry = reflDir.y;
    vec3 abyssFloor = vec3(0.0012, 0.0005, 0.0038);
    vec3 horizonGlow = mix(
        vec3(0.020, 0.003, 0.056),
        vec3(0.052, 0.024, 0.008),
        smoothstep(0.30, 0.55, form) * (1.0 - smoothstep(0.65, 0.92, form))
    );
    vec3 nightSky = vec3(0.012, 0.015, 0.034);
    vec3 zenithBand = vec3(0.11, 0.12, 0.21);

    float upMask = smoothstep(-0.20, 0.58, ry);
    float hBand = exp(-pow((ry - 0.04) / max(0.15 + rough * 0.24, 0.15), 2.0));
    float specStreak = exp(-pow((ry - 0.54) / max(0.12 + rough * 0.26, 0.12), 2.0))
                     * (0.55 + 0.45 * sin(reflDir.x * 3.4 + reflDir.z * 2.8));

    return max(
        mix(abyssFloor, nightSky, upMask)
        + horizonGlow * (hBand * (0.48 - rough * 0.24))
        + zenithBand * (specStreak * (0.42 - rough * 0.26)),
        vec3(0.0)
    );
}

vec3 evalWingAccent(float form, float goldSelect) {
    vec3 cPurple = vec3(0.42, 0.03, 1.52);
    vec3 cCrimson = vec3(0.84, 0.06, 0.78);
    vec3 cMoltenGold = vec3(2.15, 1.04, 0.06);
    vec3 cAntiqueGold = vec3(2.14, 1.24, 0.14);

    vec3 f1 = mix(cPurple, cCrimson, smoothstep(0.66, 0.95, goldSelect) * 0.36);
    if (form < 0.22) {
        return f1;
    }
    vec3 f2 = mix(cPurple * 0.78, cMoltenGold, smoothstep(0.22, 0.56, goldSelect));
    vec3 f3 = mix(vec3(0.52, 0.038, 1.92), cAntiqueGold, smoothstep(0.68, 0.90, goldSelect));

    float t12 = smoothstep(0.18, 0.46, form);
    float t23 = smoothstep(0.56, 0.88, form);
    return mix(mix(f1, f2, t12), f3, t23);
}

void main() {
    // 顶层一致控制流求导与显式 Mip 层级计算，避免在动态分支内求屏幕导数
    vec2 duvDx = dFdx(vUv);
    vec2 duvDy = dFdy(vUv);
    vec3 dpDx = dFdx(vWorldRel);
    vec3 dpDy = dFdy(vWorldRel);
    vec2 dUv = abs(duvDx) + abs(duvDy);
    float uvFootprint = max(dUv.x, dUv.y);
    float worldStep = length(abs(dpDx) + abs(dpDy));
    float aaFade = (1.0 - smoothstep(0.045, 0.20, uvFootprint))
                 * (1.0 - smoothstep(0.022, 0.11, worldStep));
    vec2 memTexSize = max(vec2(textureSize(Sampler2, 0)), vec2(64.0));
    float memLod = nfMip(duvDx, duvDy, memTexSize);

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneLinZ = evalLinearDepth(screenUv);
    float hasTex = WingMeta.w;

    vec3 baseP = vWorldRel * 0.82 + vec3(vWingMeta.x * 3.1, 0.0, vWingMeta.x * 1.9);
    vec4 n0 = sampleNoise3(baseP, hasTex);
    vec4 n1 = sampleNoise3(baseP * 2.25 + vec3(n0.g * 0.38, -n0.r * 0.30, 0.45), hasTex);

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

    // F5 两步表层透化 Depth Pre-Pass：裁剪后直接返回，仅向共享 D24 写入前景深度
    if (WingExtra.x > 0.5) {
        fragColor = vec4(0.0);
        return;
    }

    alpha *= guard;

    float form = (WingMeta.y >= 0.0) ? stSaturate(WingMeta.y) : stSaturate(vColor.g);
    float dayMix = smoothstep(0.42, 0.96, clamp(WingExtra.y, 0.40, 1.20));
    float combat = stSaturate(WingExtra.w);
    bool useForm3Tex = (WingExtra.z > 0.5 && form > 0.65);
    vec3 N0 = nfUnit(vWorldNorm, vec3(0.0, 1.0, 0.0));
    if (!gl_FrontFacing) {
        N0 = -N0;
    }
    vec3 V = nfUnit(-vWorldRel, vec3(0.0, 0.0, 1.0));
    float ndv0 = abs(dot(N0, V));

    // 弯月后缘手绘水墨狂舞焰裙（PART_WING_FLAME = 4），在 depthMask=false 通道绘制
    vec2 wingFlameUv = vec2(
        fract(vUv.x * 2.2 - StTime * 0.58 + vWingMeta.x * 1.9 + (nfA.r - 0.5) * 0.08),
        clamp(1.0 - vUv.y + (nfB.g - 0.5) * 0.07, 0.01, 0.99)
    );
    vec4 wingFlameTex = textureLod(Sampler1, wingFlameUv, useForm3Tex ? 1.2 : 0.0);

    if (vPartType == 4) {
        float edgeSide = smoothstep(0.0, 0.10, vUv.x) * (1.0 - smoothstep(0.90, 1.0, vUv.x));
        if (useForm3Tex) {
            // 三态尾裙改为低噪深墨黑焰拖尾，仅贴翼缘留微弱暗靛紫丝
            float tipFade3 = 1.0 - smoothstep(0.12, 0.76, vUv.y);
            float inkBase3 = smoothstep(0.14, 0.68, max(wingFlameTex.a, wingFlameTex.r * 0.95));
            float flameAlpha3 = stSaturate(inkBase3 * (0.42 + 0.58 * edgeSide) * tipFade3 * 0.86 * alpha);
            if (flameAlpha3 <= 0.015) {
                discard;
            }
            float rootSilk = 1.0 - smoothstep(0.02, 0.38, vUv.y);
            vec3 bodySmoke3 = vec3(0.0003, 0.00015, 0.0011) * (0.76 + 0.28 * wingFlameTex.r)
                            + vec3(0.24, 0.010, 1.18) * (stSafePow(wingFlameTex.g, 2.8) * 0.07 * rootSilk);
            fragColor = vec4(stSanitize(bodySmoke3 * flameAlpha3), flameAlpha3);
            return;
        }
        float tipFade = 1.0 - smoothstep(0.22, 0.96, vUv.y);
        float flameAlpha = stSaturate(max(wingFlameTex.a, wingFlameTex.r * 0.95) * (0.45 + 0.55 * edgeSide) * tipFade * 0.92 * alpha);
        if (flameAlpha <= 0.015) {
            discard;
        }
        vec3 rimTint = (form > 0.28) ? evalWingAccent(form, stSaturate(0.32 + 0.58 * wingFlameTex.b) * stSaturate(vColor.b)) : evalWingAccent(0.0, 0.45);
        vec3 bodySmoke = vec3(0.0009, 0.0004, 0.0028) * (0.76 + 0.32 * wingFlameTex.r)
                       + rimTint * (stSafePow(wingFlameTex.g, 1.9) * 0.12);
        fragColor = vec4(stSanitize(bodySmoke * flameAlpha), flameAlpha);
        return;
    }

    vec3 T, B;
    stSafeOrthoBasis(N0, T, B);

    vec3 keyDir = normalize(vec3(0.44, 0.82, 0.36));
    vec3 rimDir = normalize(vec3(-0.66, 0.26, -0.70));
    float surge = smoothstep(0.86, 0.99, vColor.r);
    float flowWave = 0.48 + 0.52 * stSafePow(0.5 + 0.5 * sin(StTime * (2.6 + surge * 2.2) - vUv.y * 6.4 + vWingMeta.y * 2.2), 2.8);

    vec3 color = vec3(0.0);

    if (vPartType == 0) {
        // 墨黑曜翼膜：中段压暗，仅纤细域扭曲紫脉与弯月焦锋提亮
        vec2 viewTan = vec2(dot(V, T), dot(V, B)) / (ndv0 + 0.38);
        vec3 parA = baseP * 1.15 + (T * viewTan.x + B * viewTan.y) * 0.12 + vec3(0.0, -StTime * 0.24, 0.0);
        vec3 parB = baseP * 2.20 + (T * viewTan.x + B * viewTan.y) * 0.26 + vec3(0.31, -StTime * 0.46, 0.19);
        vec4 pCloudA = sampleNoise3(parA, hasTex);
        vec4 pCloudB = sampleNoise3(parB, hasTex);

        vec3 N = normalize(N0 + T * ((n1.r - 0.5) * 0.26 * aaFade) + B * ((n1.g - 0.5) * 0.26 * aaFade));
        float ndv = max(abs(dot(N, V)), 0.02);
        vec3 R = reflect(-V, N);
        float ndlK = stSaturate(dot(N, keyDir));
        float ndlR = stSaturate(dot(N, rimDir));
        vec3 Hk = normalize(keyDir + V);
        float specK = ggxDistribution(stSaturate(dot(N, Hk)), 0.46) * 0.065;
        vec3 F = fresnelSchlick(ndv, vec3(0.035, 0.030, 0.064));
        vec3 ibl = evalObsidianIbl(R, 0.48, form);

        float boneDist = min(vUv.x, 1.0 - vUv.x) * 2.0;
        float boneCreaseAo = mix(0.32, 1.0, smoothstep(0.0, 0.26, boneDist));

        vec2 warpUv = vec2(
            vUv.x * 3.0 + (pCloudA.r - 0.5) * 0.68 + (pCloudB.g - 0.5) * 0.26,
            vUv.y * 2.4 + (pCloudA.g - 0.5) * 0.44
        );
        float ridgeMain = 1.0 - abs(sin(warpUv.x * ST_PI + pCloudA.b * 2.4));
        float veinPrimary = stSafePow(stSaturate(ridgeMain), 15.0) * smoothstep(0.06, 0.88, vUv.y) * aaFade;
        float ridgeBranch = 1.0 - abs((pCloudA.r * 0.55 + pCloudB.r * 0.45) * 2.0 - 1.0);
        float veinWeb = stSafePow(stSaturate(ridgeBranch), 11.5) * smoothstep(0.14, 0.94, vUv.y) * aaFade;
        float veinMask = stSaturate(veinPrimary * 0.82 + veinWeb * 0.52);

        float abyssDepth = smoothstep(0.42, 0.90, pCloudA.g * 0.6 + pCloudB.b * 0.4) * smoothstep(0.14, 0.90, vUv.y);
        float sssWrap = stSafePow(stSaturate(dot(-N, rimDir) * 0.5 + 0.5), 2.8) * smoothstep(0.26, 0.94, vUv.y);

        float edgeWave = (nfA.r - 0.5) * 0.055;
        float edgePos = vUv.y + edgeWave;
        float edgeTrim = smoothstep(0.89, 0.988, edgePos);
        vec3 veinCol = evalWingAccent(form, (0.12 + 0.20 * veinPrimary) * stSaturate(vColor.b));
        vec3 rimCol = (form > 0.28) ? evalWingAccent(form, 0.94 * stSaturate(vColor.b)) : evalWingAccent(0.0, 0.50);

        vec3 darkLeather = vec3(0.0012, 0.0008, 0.0032) * (0.76 + 0.34 * n0.r) * boneCreaseAo;
        if (useForm3Tex) {
            // 三态专属黑曜龙革与紫霄雷脉翼膜（R=鳞革高度, G=分叉紫脉, B=后缘古金/星尘, A=厚度与边缘微蚀）
            vec2 memUv = clamp(vUv, vec2(0.002), vec2(0.998));
            float safeLod = clamp(memLod, 0.0, 4.0);
            vec4 memTex = textureLod(Sampler2, memUv, safeLod);
            vec2 pxStep = vec2(1.0) / memTexSize;
            float hR = textureLod(Sampler2, clamp(memUv + vec2(pxStep.x, 0.0), vec2(0.002), vec2(0.998)), safeLod).r;
            float hU = textureLod(Sampler2, clamp(memUv + vec2(0.0, pxStep.y), vec2(0.002), vec2(0.998)), safeLod).r;
            vec3 memT, memB;
            nfUvBasis(N0, dpDx, dpDy, duvDx, duvDy, memT, memB);
            vec2 hGrad = vec2(memTex.r - hR, memTex.r - hU) * (2.6 * aaFade);
            vec3 Nm = nfUnit(N + memT * hGrad.x + memB * hGrad.y, N);
            float ndvM = max(abs(dot(Nm, V)), 0.02);
            vec3 Rm = reflect(-V, Nm);
            float ndlKm = stSaturate(dot(Nm, keyDir));
            float ndlRm = stSaturate(dot(Nm, rimDir));
            float roughM = mix(0.54, 0.28, smoothstep(0.18, 0.86, memTex.r));
            float specKm = ggxDistribution(stSaturate(dot(Nm, Hk)), roughM) * 0.075;
            vec3 Fm = fresnelSchlick(ndvM, vec3(0.042, 0.036, 0.078));
            vec3 iblM = evalObsidianIbl(Rm, roughM, form) * mix(0.90, 1.32, dayMix);

            float leatherAo = mix(0.36, 1.06, smoothstep(0.16, 0.88, memTex.r)) * boneCreaseAo;
            vec3 obsLeather = vec3(0.0009, 0.0006, 0.0026) * (0.68 + 0.42 * memTex.r) * leatherAo;
            float veinSurge = 0.56 + 0.44 * stSafePow(0.5 + 0.5 * sin(StTime * (2.8 + combat * 2.2) - vUv.y * 7.2 + vWingMeta.y * 2.6 + memTex.r * 2.2), 2.4);
            float texPurple = smoothstep(0.10, 0.80, memTex.g);
            float combinedPurple = stSaturate(texPurple * 1.00 + veinMask * 0.24);
            float goldAccent = smoothstep(0.10, 0.68, memTex.b);
            float hasGoldTint = smoothstep(0.12, 0.24, vColor.b);
            float thinBacklight = (1.0 - smoothstep(0.74, 1.0, memTex.a) * 0.58) * sssWrap;
            float edgeFray = mix(1.0, smoothstep(0.08, 0.65, memTex.a), smoothstep(0.90, 0.99, vUv.y));
            if (edgeFray <= 0.035) {
                discard;
            }

            vec3 violetMain = vec3(0.36, 0.014, 1.66);
            vec3 antiqueGold = vec3(2.14, 1.22, 0.11);
            color = obsLeather * (0.22 + 0.76 * ndlKm + 0.28 * ndlRm)
                  + iblM * Fm * (0.58 * leatherAo)
                  + vec3(0.38, 0.36, 0.64) * Fm * specKm * (0.26 + ndlKm)
                  + vec3(0.038, 0.003, 0.125) * (abyssDepth * 0.28 + thinBacklight * 0.34)
                  + violetMain * (combinedPurple * (0.32 + 0.20 * combat) * veinSurge)
                  + antiqueGold * ((goldAccent * 1.12 + edgeTrim * 0.40) * hasGoldTint * (0.72 + 0.40 * veinSurge));

            float memAlpha = mix(0.97, 0.88, smoothstep(0.40, 0.98, vUv.y)) * edgeFray;
            alpha *= memAlpha;
        } else {
            color = darkLeather * (0.22 + 0.74 * ndlK + 0.26 * ndlR)
                  + ibl * F * (0.72 * boneCreaseAo)
                  + vec3(0.36, 0.34, 0.58) * F * specK * (0.28 + ndlK)
                  + vec3(0.032, 0.003, 0.092) * (abyssDepth * 0.42 + sssWrap * 0.14)
                  + veinCol * (veinMask * 0.24 * flowWave)
                  + rimCol * (edgeTrim * (0.38 + 0.32 * veinMask) * flowWave);

            float memAlpha = mix(0.96, 0.86, smoothstep(0.34, 0.98, vUv.y));
            alpha *= memAlpha;
        }
    } else {
        // 六棱黑曜玄铁龙骨(1)、弯爪(2)与指尖骨刃(3)：大马士革流纹锻钢 GGX PBR
        float damCoord = vUv.y * 14.0 + vUv.x * 5.0 + (n0.r * 2.4 + n1.g * 1.2);
        float damWave = sin(damCoord * 2.6) * 0.5 + 0.5;
        float damStreak = smoothstep(0.30, 0.76, damWave);
        float damGrad = cos(damCoord * 2.6) * aaFade;

        vec3 N = normalize(N0 + T * (damGrad * 0.22 + (n1.r - 0.5) * 0.14 * aaFade) + B * ((n1.g - 0.5) * 0.14 * aaFade));
        float ndv = max(abs(dot(N, V)), 0.02);
        vec3 R = reflect(-V, N);

        float rough = mix(0.46, 0.22, damStreak);
        vec3 obsIron = mix(vec3(0.0014, 0.0011, 0.0032), vec3(0.0042, 0.0038, 0.0086), damStreak);
        vec3 f0 = mix(vec3(0.055, 0.050, 0.088), vec3(0.16, 0.15, 0.24), damStreak);

        vec3 Hk = normalize(keyDir + V);
        vec3 Hr = normalize(rimDir + V);
        float ndlK = stSaturate(dot(N, keyDir));
        float ndlR = stSaturate(dot(N, rimDir));
        float specK = ggxDistribution(stSaturate(dot(N, Hk)), rough) * 0.085;
        float specR = ggxDistribution(stSaturate(dot(N, Hr)), max(rough * 0.88, 0.18)) * 0.075;
        vec3 F = fresnelSchlick(ndv, f0);
        vec3 ibl = evalObsidianIbl(R, rough, form);

        float isClawOrBlade = (vPartType == 2 || vPartType == 3) ? 1.0 : 0.0;
        float slotGlow = smoothstep(0.60, 0.86, vWingMeta.z);
        float tipMask = smoothstep(0.60, 0.99, vUv.x) * isClawOrBlade;
        float rimEdge = stSafePow(1.0 - ndv, 3.8);
        vec3 accent = evalWingAccent(form, stSaturate(tipMask * 0.96 + slotGlow * 0.42 * isClawOrBlade) * stSaturate(vColor.b));
        float boneIblScale = useForm3Tex ? mix(1.05, 1.52, dayMix) : 1.05;
        vec3 boneRimExtra = useForm3Tex ? vec3(0.16, 0.022, 0.48) * (rimEdge * (0.26 + 0.20 * combat)) : vec3(0.0);
        float f3GoldEnable = useForm3Tex ? smoothstep(0.12, 0.24, vColor.b) : 0.0;
        float f3BladeGold = f3GoldEnable * smoothstep(0.42, 0.92, vUv.x) * isClawOrBlade;
        // 三态主龙骨外倒角脊线点缀窄古暗金，强化 60 度俯视骨架层次
        float f3BoneRidgeGold = f3GoldEnable * (1.0 - isClawOrBlade) * smoothstep(0.68, 0.92, ndlK + rimEdge * 0.45) * smoothstep(0.58, 0.88, damStreak) * 0.26;
        float boneSpecBoost = useForm3Tex ? 1.32 : 1.0;

        color = obsIron * (0.26 + 0.92 * ndlK + 0.30 * ndlR)
              + ibl * F * boneIblScale
              + vec3(0.68, 0.72, 0.94) * F * (specK * (0.28 + ndlK) + specR * (0.22 + ndlR)) * boneSpecBoost
              + accent * ((slotGlow * 0.24 + tipMask * 0.34) * flowWave + rimEdge * 0.09)
              + vec3(2.14, 1.22, 0.11) * ((f3BladeGold * (0.64 + 0.32 * flowWave)) + f3BoneRidgeGold)
              + boneRimExtra;
    }

    color *= max(WingMeta.z, 0.25);
    vec3 premul = stSanitize(color) * alpha;
    fragColor = vec4(premul, alpha);
}
