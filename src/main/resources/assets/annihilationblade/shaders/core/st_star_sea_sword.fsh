#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_optics_cosmic.glsl>

// =================================================================================================
// 3D 星渊蓝宝石棱晶幻影剑着色器（Step 3.7 · 全族 EntityAbstractSummonedSword 星穹升格）
//   - 与背后 22 枚蓝宝石星晶、浑天仪金属和刀身 3.0 同源四阶 HDR 美学：
//       0 = 8 面钻石切割星渊蓝宝石棱晶剑身（深皇家蓝宝石/紫水晶吸收 + 内部 3D 星渊 + 6 波长薄膜 + 刀锋棱线）；
//       1 = 天文星金×太空钛银双叉护手与旋转微星环（Ward 各向异性拉丝金属 + 精细星金发光边）；
//       2 = 剑尖与剑格炽白能源星核（高能针尖触发精准 Bloom）。
// =================================================================================================
uniform sampler2D Sampler0; // 线性 HDR 当前场景（供棱晶折射）
uniform sampler2D Sampler1; // 全分辨率 R32F 共享场景深度
uniform sampler2D Sampler2; // 256x1 RGBA16F 普朗克黑体 LUT
uniform sampler2D Sampler3; // 3D 浮雕法阵 RGBA32F ReliefMeta
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积噪声

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams; // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 SwordParams;  // x=passMode(0=body, 1=hdr), y=energyScale, z=depthBiasNdc, w=0
uniform vec4 BladePhase;   // x=phase(0..1), y=relicPulse, z=0, w=0

in vec4 vertexColor;
in vec2 texCoord0;
in vec3 vRelPos;
in vec3 vWorldNormal;
in vec3 vViewNormal;
in vec3 vMeta;
flat in int vPartType;

out vec4 fragColor;

vec3 sampleProtectedBg(vec2 baseUv, vec2 offset, float fragDist) {
    vec2 target = clamp(baseUv + offset, vec2(0.001), vec2(0.999));
    float targetDepth = texture(Sampler1, target).r;
    float targetT = stSceneDistance(targetDepth, target, InvProj);
    if (targetT < fragDist - 0.08) {
        return max(stSanitize(texture(Sampler0, baseUv).rgb), vec3(0.0));
    }
    return max(stSanitize(texture(Sampler0, target).rgb), vec3(0.0));
}

void main() {
    // ── 导数严格前置于所有 discard 与分支（零 GLSL UB） ──
    float fragDist = max(length(vRelPos), 0.04);
    vec3 rayDir = vRelPos / fragDist;
    float angFoot = clamp(max(length(dFdx(rayDir)), length(dFdy(rayDir))), 0.0008, 0.055);
    vec3 baryFw = max(fwidth(vertexColor.rgb), vec3(1.0e-4));

    float alpha = stSaturate(vertexColor.a);
    if (alpha <= 0.004) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    ivec2 depthDim = textureSize(Sampler1, 0);
    ivec2 depthPx = clamp(ivec2(screenUv * vec2(depthDim)), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler1, depthPx, 0).r;
    float sceneDist = stSceneDistance(sceneDepth, screenUv, InvProj);
    float depthVis = stSaturate((sceneDist - fragDist) / 0.08);

    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = texture(Sampler3, rUv);
        if (rMeta.r < 5.0e5) {
            float behind = smoothstep(rMeta.r - 0.08, rMeta.r + 0.12, fragDist);
            depthVis *= mix(1.0, stSaturate(rMeta.g), behind);
        }
    }
    if (depthVis <= 0.004) {
        discard;
    }

    vec3 Nw = normalize(vWorldNormal);
    if (dot(Nw, -rayDir) < 0.0) {
        Nw = -Nw;
    }
    vec3 Nv = normalize(vViewNormal);
    if (Nv.z < 0.0) {
        Nv = -Nv;
    }
    vec3 viewDir = -rayDir;
    float ndv = stSaturate(dot(Nw, viewDir));
    float fresnel = stSafePow(1.0 - ndv, 3.0);
    vec3 lightDir = normalize(vec3(0.32, 0.85, 0.42));

    bool hdrPass = SwordParams.x >= 0.5;
    float energyScale = max(SwordParams.y, 0.10) * max(vMeta.z * 2.0, 0.40);
    float seed = vMeta.x;
    float stateVal = vMeta.y; // 0=待机, 0.5=飞行, 1.0=钉入高频共振
    float phase = stSaturate(BladePhase.x);

    vec3 phAbyss  = stPhaseAbyss(phase);
    vec3 phCyan   = stPhaseNebulaCyan(phase);
    vec3 phViolet = stPhaseNebulaViolet(phase);
    vec3 phGold   = stPhaseAstroGold(phase);
    vec3 phWhite  = stPhaseStarWhite(phase);

    // 钉入共振态附加高频能源脉冲
    float hitResonance = (stateVal > 0.78) ? (0.75 + 0.45 * sin(StTime * 26.0 + seed * ST_TAU)) : 1.0;

    // ── 部件 1：天文星金×太空钛银双叉护手与旋转微环 ──
    if (vPartType == 1) {
        vec3 Tw, Bw;
        stSafeOrthoBasis(Nw, Tw, Bw);
        vec3 irid = stThinFilmIridescence6Band(ndv, 380.0 + 110.0 * seed, 1.48);
        vec3 metalBase = mix(vec3(0.06, 0.09, 0.16), vec3(0.24, 0.17, 0.08), 0.62);
        if (!hdrPass) {
            vec3 metalCol = stAnisoBrushedMetal(Nw, viewDir, Tw, lightDir, metalBase, irid, 0.14, 0.40, 0.45) * 0.90;
            float outA = stSaturate(0.98 * alpha * depthVis);
            fragColor = vec4(stSanitize(metalCol * outA), outA);
            return;
        }
        float pulse = 0.70 + 0.30 * sin(texCoord0.x * 12.0 - StTime * 7.5 + seed * ST_TAU);
        vec3 emit = (phGold * (0.85 + 0.45 * pulse) + phCyan * (fresnel * 0.65) + irid * (fresnel * 0.35))
            * energyScale * hitResonance * alpha * depthVis;
        fragColor = vec4(stSanitize(stSoftKneeClamp(emit, 0.38)), 1.0);
        return;
    }

    // ── 部件 2：剑芯能源星核 ──
    if (vPartType == 2) {
        if (!hdrPass) {
            vec3 coreBody = mix(phAbyss, phCyan * 0.35, 0.65);
            float outA = stSaturate(0.90 * alpha * depthVis);
            fragColor = vec4(stSanitize(coreBody * outA), outA);
            return;
        }
        vec3 emit = (phWhite * 1.65 + phCyan * 1.15 + phGold * 0.45) * energyScale * hitResonance * alpha * depthVis;
        fragColor = vec4(stSanitize(stSoftKneeClamp(emit, 0.26)), 1.0);
        return;
    }

    // ── 部件 0：8 面钻石切割星渊蓝宝石棱晶剑身 ──
    const float ior = 1.66;
    const float invIor = 1.0 / ior;
    vec3 bary = stSaturate3(vertexColor.rgb);
    vec3 edgePx = bary / baryFw;
    float minEdgePx = min(min(edgePx.x, edgePx.y), edgePx.z);
    float crispEdge = 1.0 - smoothstep(0.26, 1.25, minEdgePx);

    float sinThetaI = sqrt(max(0.0, 1.0 - ndv * ndv));
    float tirFactor = smoothstep(invIor * 0.72, invIor * 1.05, sinThetaI);
    vec3 prismIrid = stThinFilmIridescence6Band(ndv, 455.0 + 135.0 * sin(StTime * 2.2 + seed * ST_TAU), ior);

    // Step 9.4 净化：纯深空皇家蓝宝石×切伦科夫深靛体吸收（彻底移除紫/洋红残留）
    vec3 gemAbsorb = mix(vec3(0.006, 0.026, 0.165), vec3(0.016, 0.068, 0.210), smoothstep(0.2, 0.85, seed));
    gemAbsorb = mix(gemAbsorb, vec3(0.022, 0.115, 0.265), phase * 0.85);

    vec3 reflDir = reflect(rayDir, Nw);
    vec4 n3 = textureLod(Noise3D, vec3(texCoord0.x * 2.6 - StTime * 0.55, texCoord0.y * 2.2, seed * 4.0 + StTime * 0.18), 0.0);

    if (!hdrPass) {
        vec2 dispDir = Nv.xy * (0.024 * (1.0 - ndv * 0.35));
        vec3 bgR = sampleProtectedBg(screenUv, dispDir * 1.22, fragDist);
        vec3 bgG = sampleProtectedBg(screenUv, dispDir, fragDist);
        vec3 bgB = sampleProtectedBg(screenUv, dispDir * 0.78, fragDist);
        vec3 refracted = vec3(bgR.r, bgG.g, bgB.b);

        vec3 innerAbyss = stCosmicAbyss3DPhase(reflDir, vec3(seed * 0.4, texCoord0.x * 0.3, 0.0), StTime, angFoot, phase, Sampler2, 1.0, 0.95);
        vec3 halfV = normalize(lightDir + viewDir);
        float spec = stSafePow(stSaturate(dot(Nw, halfV)), 84.0) * 0.95;

        vec3 refractFilter = mix(vec3(0.06, 0.20, 0.46), vec3(0.10, 0.34, 0.56), phase * 0.82);
        vec3 bodyCol = refracted * refractFilter * 0.34
            + gemAbsorb * (0.72 + 0.28 * ndv)
            + innerAbyss * (0.42 + 0.55 * tirFactor)
            + mix(phCyan, prismIrid, 0.48) * (spec + fresnel * 0.42)
            + mix(phCyan, phGold, 0.30) * (crispEdge * 0.46);
        float outA = stSaturate((0.88 + 0.10 * fresnel + 0.08 * crispEdge) * alpha * depthVis);
        fragColor = vec4(stSanitize(bodyCol * outA), outA);
        return;
    }

    // HDR Pass：锐利刀锋棱线 + 沿剑脊奔涌的星云脉动 + 内部 TIR 针尖主星
    float spineFlow = smoothstep(0.35, 0.92, n3.g) * (0.55 + 0.45 * sin(texCoord0.x * 16.0 - StTime * 9.5 + seed * ST_TAU));
    float tipBoost = smoothstep(0.62, 1.0, texCoord0.x);
    vec3 tirStars = stWeaponHeroStars3D(reflDir, vec3(seed * 0.35, texCoord0.x * 0.22, 0.0), StTime, angFoot, phase, Sampler2, 1.0)
        * (0.52 + 0.88 * tirFactor);

    vec3 edgeCol = mix(phCyan, phWhite, 0.45 + 0.30 * tipBoost) * (crispEdge * (1.35 + 0.65 * tipBoost))
        + prismIrid * (tirFactor * 0.56 + fresnel * 0.36)
        + mix(phCyan, phViolet, 0.45) * (spineFlow * 0.48)
        + phWhite * (tipBoost * fresnel * 0.72);

    vec3 finalHdr = (stSoftKneeClamp(edgeCol * energyScale * hitResonance, 0.34) + tirStars * (0.50 * energyScale)) * alpha * depthVis;
    fragColor = vec4(max(stSanitize(finalHdr), vec3(0.0)), 1.0);
}
