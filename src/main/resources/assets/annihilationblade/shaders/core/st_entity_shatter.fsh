#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_optics_cosmic.glsl>

// =================================================================================================
// 星穹引擎 3D 活体网格双模碎解片元着色器（Step 4.1 公共底座）
//   Mode 0 (FROST_CRACK) : SE 1 热寂归零 —— 极夜深冰蓝折射晶壳 + 3D 体表锁死 Voronoi 晶脉蔓延 +
//                          6 波长薄膜冰虹彩 + fwidth 钻石晶棱 + 稀疏 4/8 芒针尖冰星
//   Mode 1 (STRING_SLICE): SE 2 宇宙弦切 —— 双斜切 4 块刚体错位滑移 + 炽白/电紫弦切断面燃边 +
//                          全息弦丝扫纹 + 棱镜微色散
// =================================================================================================
uniform sampler2D Sampler0; // 线性 HDR 当前场景（供冰晶/空间折射）
uniform sampler2D Sampler1; // 全分辨率 R32F 共享场景深度
uniform sampler2D Sampler2; // 256x1 RGBA16F 普朗克黑体 LUT
uniform sampler2D Sampler3; // 3D 浮雕法阵 RGBA32F ReliefMeta
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积噪声

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams;  // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 ShatterParams; // x=passMode(0=body, 1=hdr), y=energyScale, z=depthBiasNdc, w=0
uniform vec4 BladePhase;    // x=phase(0..1), y=relicPulse, z=0, w=0
uniform vec4 CameraFrac;    // xyz=相机 64m 周期小数坐标, w=frameCounter

in vec4 vertexColor;
in vec3 vBodyPos;
in vec3 vRelPos;
in vec3 vWorldNormal;
in vec3 vViewNormal;
in vec3 vMeta;
flat in int vMode;
flat in int vSubTag;

out vec4 fragColor;

// 2×2×2 3D 抖动 Voronoi 距离场：返回 vec2(最近晶胞距 F1, 晶界距 F2 - F1)
vec2 stVoronoi3DEdge(vec3 p) {
    vec3 n = floor(p);
    vec3 f = fract(p);
    float f1 = 8.0;
    float f2 = 8.0;
    for (int iz = 0; iz <= 1; iz++) {
        for (int iy = 0; iy <= 1; iy++) {
            for (int ix = 0; ix <= 1; ix++) {
                vec3 g = vec3(float(ix), float(iy), float(iz)) - 0.5;
                vec3 cell = n + g;
                vec3 o = 0.16 + 0.68 * stHash33(cell);
                vec3 r = g + o - f;
                float d = dot(r, r);
                if (d < f1) {
                    f2 = f1;
                    f1 = d;
                } else if (d < f2) {
                    f2 = d;
                }
            }
        }
    }
    float s1 = sqrt(max(f1, 0.0));
    float s2 = sqrt(max(f2, 0.0));
    return vec2(s1, max(s2 - s1, 0.0));
}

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
    // ── 所有导数严格置于 discard 与动态分支之前（零 GLSL UB） ──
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
    float depthVis = stSaturate((sceneDist - fragDist) / 0.09);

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
    float fresnel = stSafePow(1.0 - ndv, 2.8);

    // 刀锋晶体棱线（重心坐标 fwidth 抗锯齿）
    vec3 edgeNorm = vertexColor.rgb / max(baryFw * 1.45, vec3(1.0e-4));
    float minBary = min(edgeNorm.x, min(edgeNorm.y, edgeNorm.z));
    float bevelEdge = 1.0 - smoothstep(0.0, 1.35, minBary);

    bool hdrPass = ShatterParams.x >= 0.5;
    float energyScale = max(ShatterParams.y, 0.25);
    float phase = stSaturate(BladePhase.x);
    float seed = vMeta.x;
    float progA = vMeta.y; // FROST_CRACK: 晶脉蔓延; STRING_SLICE: 总进度
    float progB = vMeta.z; // FROST_CRACK: 剥离程度; STRING_SLICE: 切面贴近度

    vec3 phAbyss  = stPhaseAbyss(phase);
    vec3 phCyan   = stPhaseNebulaCyan(phase);
    vec3 phViolet = stPhaseNebulaViolet(phase);
    vec3 phGold   = stPhaseAstroGold(phase);
    vec3 phWhite  = stPhaseStarWhite(phase);
    vec3 iceBlue  = mix(vec3(0.03, 0.36, 0.88), phCyan, 0.52);

    vec3 irid = stThinFilmIridescence6Band(ndv, 360.0 + 180.0 * seed + 90.0 * vBodyPos.y, 1.38);
    vec3 n3 = texture(Noise3D, vBodyPos * 0.65 + vec3(seed * 2.3, StTime * 0.04, -seed * 1.7)).rgb;
    vec3 worldAbsApprox = CameraFrac.xyz + vRelPos;
    float sparkle = stWorldHashSparkle(worldAbsApprox, rayDir, 18.0);

    // ── Mode 0: SE 1 热寂归零 · 3D Voronoi 冻结晶裂 ──
    if (vMode == 0) {
        vec3 vorP = vBodyPos * vec3(2.8, 4.4, 2.8) + (n3 - 0.5) * 0.42 + vec3(seed * 7.1, 0.0, seed * 3.7);
        vec2 vor = stVoronoi3DEdge(vorP);
        float edgeD = vor.y;
        // 裂纹由粗到细：前沿白热燃脉 + 晶界主脉 + 晶胞内部霜纹
        float crackWidth = mix(0.025, 0.095, progA);
        float veinMask = (1.0 - smoothstep(0.0, crackWidth, edgeD)) * smoothstep(0.04, 0.35, progA);
        float veinCore = (1.0 - smoothstep(0.0, crackWidth * 0.34, edgeD)) * smoothstep(0.08, 0.42, progA);
        float frontFlash = exp(-pow((progA - 0.42) * 4.5, 2.0)) * veinMask;

        if (!hdrPass) {
            // 极夜深冰蓝折射晶壳（Tier 0~1：守住深邃对比，白昼草地前不发灰）
            vec2 refrOff = Nv.xy * (0.016 + 0.018 * fresnel) * (0.45 + 0.55 * progA);
            vec3 bgR = sampleProtectedBg(screenUv, refrOff * 1.15, fragDist);
            vec3 bgG = sampleProtectedBg(screenUv, refrOff, fragDist);
            vec3 bgB = sampleProtectedBg(screenUv, refrOff * 0.85, fragDist);
            vec3 refrBg = vec3(bgR.r, bgG.g, bgB.b);

            vec3 crystalTint = mix(phAbyss * 2.2 + vec3(0.008, 0.026, 0.075), vec3(0.02, 0.14, 0.34), 0.35 + 0.35 * n3.r);
            vec3 refrCol = refrBg * mix(vec3(0.16, 0.32, 0.56), vec3(0.32, 0.58, 0.92), fresnel);
            vec3 bodyCol = mix(crystalTint, refrCol, 0.24 + 0.22 * (1.0 - progA * 0.35));
            bodyCol += irid * (fresnel * 0.14) + iceBlue * (sparkle * 0.24);
            // 裂纹深处压出一丝暗隙增强立体晶面感
            bodyCol *= (1.0 - veinMask * 0.35);

            float outA = stSaturate((0.86 + 0.10 * fresnel) * alpha * depthVis);
            fragColor = vec4(stSanitize(bodyCol * outA), outA);
            return;
        }

        // HDR 自发光层：第 1 阶内部寒雾星海 + 第 2 阶冰青/电紫晶脉与刀锋棱线 + <3% 第 3 阶白热裂纹交叉与星芒
        vec3 internalNeb = mix(iceBlue, phViolet, smoothstep(0.28, 0.78, n3.g)) * (0.14 + 0.22 * n3.r) * (0.45 + 0.55 * progA);
        vec3 veinCol = mix(phCyan, phViolet, smoothstep(0.35, 0.90, progB)) * (veinMask * 1.45);
        vec3 edgeCol = mix(phCyan, irid, 0.42) * (bevelEdge * (0.85 + 0.95 * progB) + fresnel * 0.48);
        vec3 baseFill = stSoftKneeClamp(internalNeb + veinCol + edgeCol, 0.26);

        // 稀疏高能尖峰（绕过软膝盖激发精准 Bloom）：裂纹炽白中芯 + 碎裂微星 + 前沿脉冲
        vec3 heroStars = stWeaponHeroStars3D(rayDir, Nw * 0.35, StTime, angFoot, phase, Sampler2, 1.0) * (0.28 + 0.45 * progB);
        vec3 spikes = phWhite * (veinCore * (2.6 + 2.8 * frontFlash) + sparkle * (1.8 + 1.6 * progB) + bevelEdge * veinCore * 2.2)
            + heroStars * smoothstep(0.15, 0.65, progA);

        vec3 totalEmit = (baseFill + spikes) * energyScale * alpha * depthVis;
        fragColor = vec4(stSanitize(totalEmit), 0.0);
        return;
    }

    // ── Mode 1: SE 2 真·物理宇宙弦切 · 双斜切 4 块刚体滑移崩解（与尺度 2 强反色伪真空裂缝 100% 统一） ──
    float seamSharp = stSafePow(progB, 3.0);
    float seamCore = stSafePow(progB, 7.5);
    float flashBeat = exp(-pow((progA - 0.08) * 11.0, 2.0));
    vec3 cCherenkov = mix(vec3(0.08, 0.94, 1.00), phCyan, 0.45);
    vec3 cUvEdge = mix(vec3(0.18, 0.34, 0.98), vec3(0.30, 0.46, 1.00), phase * 0.50);

    if (!hdrPass) {
        vec2 refrOff = Nv.xy * (0.012 + 0.022 * seamSharp);
        vec3 refrBg = sampleProtectedBg(screenUv, refrOff, fragDist);
        // 断口贴缝引入尺度 2 感知负片伪真空反色隔离带，与宇宙弦本体撕裂质感浑然一体
        vec3 negSeam = stSrgbToLinear(stSaturate3(vec3(1.0) - stLinearToSrgb(stSaturate3(refrBg))));
        vec3 voidShell = mix(phAbyss * 1.45 + vec3(0.006, 0.008, 0.024), refrBg * vec3(0.18, 0.22, 0.42), 0.22);
        voidShell = mix(voidShell, negSeam * vec3(0.86, 0.90, 1.15), seamSharp * 0.68);
        voidShell += irid * (fresnel * 0.14);
        float outA = stSaturate((0.84 + 0.12 * fresnel) * alpha * depthVis);
        fragColor = vec4(stSanitize(voidShell * outA), outA);
        return;
    }

    // 极克制暗冷晶壳轮廓 + 刀锋级白热奇点切缝与窄紫外/电青色散锋边
    vec3 rimGlow = mix(cCherenkov, cUvEdge, 0.45) * (bevelEdge * (0.95 + 0.65 * seamSharp) + fresnel * 0.32);
    vec3 seamBand = mix(cUvEdge, cCherenkov, 0.52) * (seamSharp * 2.40) + irid * (seamSharp * 0.65);
    vec3 baseFill = stSoftKneeClamp(rimGlow + seamBand, 0.20);

    vec3 spikes = phWhite * (seamCore * (5.6 + 4.4 * flashBeat) + sparkle * 1.85 + bevelEdge * seamSharp * 3.0);
    vec3 totalEmit = (baseFill + spikes) * energyScale * alpha * depthVis;
    fragColor = vec4(stSanitize(totalEmit), 0.0);
}
