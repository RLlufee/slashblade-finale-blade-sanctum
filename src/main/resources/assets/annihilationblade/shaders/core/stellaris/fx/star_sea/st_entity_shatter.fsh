#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_optics_cosmic.glsl>
#moj_import <annihilationblade:st_avaritia_cosmic.glsl>
#moj_import <annihilationblade:st_string_cosmic.glsl>

// =================================================================================================
// 星穹引擎 3D 活体网格多模碎解片元着色器（Step 4.1 底座 + Step 9.5 实心星海断面与真实贴图刚体升级）
//   Mode 0 (FROST_CRACK)      : SE 1 热寂归零 —— 极夜深冰蓝晶壳 + 3D Voronoi 晶脉 + 冰虹彩
//   Mode 1 (STRING_SLICE_HOLO): SE 2 代理/Boss 全息星渊晶壳（纯深空蓝青金白，0% 脏负片/粉紫）
//   Mode 2 (STRING_SLICE_CAP) : SE 2 精确剖分实心无尽星海横截面（深空星海+旋涡星系+白热熔边）
//   Mode 3 (STRING_SLICE_SKIN): SE 2 真实皮肤贴图 4 瓣刚体（保留原生物纹理 + 激光切口星光烧蚀）
// =================================================================================================
uniform sampler2D Sampler0;      // 线性 HDR 当前场景
uniform sampler2D Sampler1;      // 全分辨率 R32F 共享场景深度
uniform sampler2D Sampler2;      // 256x1 RGBA16F 普朗克黑体 LUT
uniform sampler2D Sampler3;      // 3D 浮雕法阵 RGBA32F ReliefMeta
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 体积噪声
uniform sampler2D EntitySkinTex; // GL_TEXTURE13: 真实生物皮肤主贴图（Mode 3 启用）

uniform mat4 InvProj;
uniform mat4 InvView;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams;  // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 ShatterParams; // x=passMode(0=body, 1=hdr), y=energyScale, z=depthBiasNdc, w=hasEntitySkin(>0.5)
uniform vec4 BladePhase;    // x=phase(0..1), y=relicPulse, z=0, w=0
uniform vec4 CameraFrac;    // xyz=相机 64m 周期小数坐标, w=frameCounter

in vec4 vertexColor;
in vec3 vBodyPos;
in vec2 vSkinUv;
in vec3 vRelPos;
in vec3 vWorldNormal;
in vec3 vViewNormal;
in vec3 vMeta;
flat in int vMode;
flat in int vSubTag;

out vec4 fragColor;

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
    float targetDepth = textureLod(Sampler1, target, 0.0).r;
    float targetT = stSceneDistance(targetDepth, target, InvProj);
    if (targetT < fragDist - 0.08) {
        return max(stSanitize(textureLod(Sampler0, baseUv, 0.0).rgb), vec3(0.0));
    }
    return max(stSanitize(textureLod(Sampler0, target, 0.0).rgb), vec3(0.0));
}

void main() {
    // ── 所有导数严格置于 discard 与动态分支之前（零 GLSL UB） ──
    float fragDist = max(length(vRelPos), 0.04);
    vec3 rayDir = vRelPos / fragDist;
    float angFoot = clamp(max(length(dFdx(rayDir)), length(dFdy(rayDir))), 0.0006, 0.055);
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
        vec4 rMeta = textureLod(Sampler3, rUv, 0.0);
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

    vec3 edgeNorm = vertexColor.rgb / max(baryFw * 1.45, vec3(1.0e-4));
    float minBary = min(edgeNorm.x, min(edgeNorm.y, edgeNorm.z));
    float bevelEdge = 1.0 - smoothstep(0.0, 1.35, minBary);

    bool hdrPass = ShatterParams.x >= 0.5;
    float energyScale = max(ShatterParams.y, 0.25);
    bool hasSkin = ShatterParams.w >= 0.5;
    float phase = stSaturate(BladePhase.x);
    float seed = vMeta.x;
    float progA = vMeta.y;
    float progB = vMeta.z;

    vec3 phAbyss  = stPhaseAbyss(phase);
    vec3 phCyan   = stPhaseNebulaCyan(phase);
    vec3 phViolet = stPhaseNebulaViolet(phase);
    vec3 phGold   = stPhaseAstroGold(phase);
    vec3 phWhite  = stPhaseStarWhite(phase);
    vec3 iceBlue  = mix(vec3(0.03, 0.36, 0.88), phCyan, 0.52);

    vec3 irid = stThinFilmIridescence6Band(ndv, 360.0 + 180.0 * seed + 90.0 * vBodyPos.y, 1.38);
    vec3 worldAbsApprox = CameraFrac.xyz + vRelPos;
    vec3 n3 = textureLod(Noise3D, worldAbsApprox * 0.45 + vec3(seed * 2.3, StTime * 0.04, -seed * 1.7), 0.0).rgb;
    float sparkle = stWorldHashSparkle(worldAbsApprox, rayDir, 18.0);

    // ── Mode 0: SE 1 热寂归零 · 3D Voronoi 冻结晶裂（保持零回归） ──
    if (vMode == 0) {
        vec3 n3Body = textureLod(Noise3D, vBodyPos * 0.65 + vec3(seed * 2.3, StTime * 0.04, -seed * 1.7), 0.0).rgb;
        vec3 vorP = vBodyPos * vec3(2.8, 4.4, 2.8) + (n3Body - 0.5) * 0.42 + vec3(seed * 7.1, 0.0, seed * 3.7);
        vec2 vor = stVoronoi3DEdge(vorP);
        float edgeD = vor.y;
        float crackWidth = mix(0.025, 0.095, progA);
        float veinMask = (1.0 - smoothstep(0.0, crackWidth, edgeD)) * smoothstep(0.04, 0.35, progA);
        float veinCore = (1.0 - smoothstep(0.0, crackWidth * 0.34, edgeD)) * smoothstep(0.08, 0.42, progA);
        float frontFlash = exp(-pow((progA - 0.42) * 4.5, 2.0)) * veinMask;

        if (!hdrPass) {
            vec2 refrOff = Nv.xy * (0.016 + 0.018 * fresnel) * (0.45 + 0.55 * progA);
            vec3 bgR = sampleProtectedBg(screenUv, refrOff * 1.15, fragDist);
            vec3 bgG = sampleProtectedBg(screenUv, refrOff, fragDist);
            vec3 bgB = sampleProtectedBg(screenUv, refrOff * 0.85, fragDist);
            vec3 refrBg = vec3(bgR.r, bgG.g, bgB.b);

            vec3 crystalTint = mix(phAbyss * 2.2 + vec3(0.008, 0.026, 0.075), vec3(0.02, 0.14, 0.34), 0.35 + 0.35 * n3Body.r);
            vec3 refrCol = refrBg * mix(vec3(0.16, 0.32, 0.56), vec3(0.32, 0.58, 0.92), fresnel);
            vec3 bodyCol = mix(crystalTint, refrCol, 0.24 + 0.22 * (1.0 - progA * 0.35));
            bodyCol += irid * (fresnel * 0.14) + iceBlue * (sparkle * 0.24);
            bodyCol *= (1.0 - veinMask * 0.35);

            float outA = stSaturate((0.86 + 0.10 * fresnel) * alpha * depthVis);
            fragColor = vec4(stSanitize(bodyCol * outA), outA);
            return;
        }

        vec3 internalNeb = mix(iceBlue, phViolet, smoothstep(0.28, 0.78, n3Body.g)) * (0.14 + 0.22 * n3Body.r) * (0.45 + 0.55 * progA);
        vec3 veinCol = mix(phCyan, phViolet, smoothstep(0.35, 0.90, progB)) * (veinMask * 1.45);
        vec3 edgeCol = mix(phCyan, irid, 0.42) * (bevelEdge * (0.85 + 0.95 * progB) + fresnel * 0.48);
        vec3 baseFill = stSoftKneeClamp(internalNeb + veinCol + edgeCol, 0.26);

        vec3 heroStars = stWeaponHeroStars3D(rayDir, Nw * 0.35, StTime, angFoot, phase, Sampler2, 1.0) * (0.28 + 0.45 * progB);
        vec3 spikes = phWhite * (veinCore * (2.6 + 2.8 * frontFlash) + sparkle * (1.8 + 1.6 * progB) + bevelEdge * veinCore * 2.2)
            + heroStars * smoothstep(0.15, 0.65, progA);

        vec3 totalEmit = (baseFill + spikes) * energyScale * alpha * depthVis;
        fragColor = vec4(stSanitize(totalEmit), 0.0);
        return;
    }

    // ── Mode 2: SE 2 精确平面剖分「实心无尽星海横截面（Cap Polygon）」 ──
    if (vMode == 2) {
        float rimDist = stSaturate(vSkinUv.y); // 0=断面中心, 1=外轮廓切刃熔边
        float rimBand = smoothstep(0.88, 1.0, rimDist);
        float rimCore = smoothstep(0.95, 1.0, rimDist);
        float flashBeat = exp(-pow((progA - 0.10) * 9.5, 2.0));
        float ksSign = ((vSubTag & 1) == 0) ? 1.0 : -1.0;
        vec3 ksCol = stStringKaiserEdgeColor(ksSign, phase);

        vec3 abyssBody, starHdr;
        stEvalStringCosmicAbyss(rayDir, InvView, StTime, angFoot, phase, Noise3D, Sampler2, 0.85, abyssBody, starHdr);

        if (!hdrPass) {
            // 极夜墨黑蓝深空截面：完全阻断背后世界透底，一眼看清实心被劈开的深空宇宙断面！
            vec3 capBody = mix(abyssBody, vec3(0.0003, 0.0012, 0.0065), 0.32);
            float outA = stSaturate(0.998 * alpha * depthVis);
            fragColor = vec4(stSanitize(capBody * outA), outA);
            return;
        }

        // 截面内部 88% 面积展现漆黑邃密星海钻石繁星 + 最外缘 1.5px 冰青/星金激光熔边
        vec3 rimGlow = ksCol * (rimBand * (1.05 + 0.95 * flashBeat))
                     + phWhite * (rimCore * (2.2 + 1.8 * flashBeat));
        vec3 totalEmit = (starHdr * 1.55 + rimGlow) * energyScale * alpha * depthVis;
        fragColor = vec4(stSanitize(totalEmit), 0.0);
        return;
    }

    // ── Mode 3: SE 2「真实皮肤贴图 4 瓣刚体外壳」（逐像素精确线性距离切口，98% 原皮肤清晰零雾晕！） ──
    if (vMode == 3 && hasSkin) {
        vec4 skinSample = textureLod(EntitySkinTex, clamp(vSkinUv, vec2(0.0005), vec2(0.9995)), 0.0);
        if (skinSample.a <= 0.12) {
            discard;
        }
        // progB 存精确线性物理距离编码：1.0 = 正在切面上 (0.00m)，0.0 = 距切面 >= 0.40m；片元内指数衰减绝无大三角形虚胖！
        float cutDistM = max(0.0, (1.0 - progB) * 0.40);
        float seamSharp = exp(-cutDistM / 0.022);
        float seamCore  = exp(-cutDistM / 0.009);
        float flashBeat = exp(-pow((progA - 0.10) * 10.0, 2.0));
        float dissolveAmt = smoothstep(0.56, 0.98, progA);
        float burnNoise = n3.r * 0.65 + n3.g * 0.35;
        if (dissolveAmt > 0.02 && burnNoise < dissolveAmt * 0.92) {
            discard;
        }
        float burnEdge = (dissolveAmt > 0.02)
            ? smoothstep(dissolveAmt * 0.92 + 0.12, dissolveAmt * 0.92, burnNoise)
            : 0.0;

        float ksSign = ((vSubTag & 1) == 0) ? 1.0 : -1.0;
        vec3 ksCol = stStringKaiserEdgeColor(ksSign, phase);

        if (!hdrPass) {
            float hemi = 0.56 + 0.44 * stSaturate(Nw.y * 0.65 + 0.35);
            float keyLight = 0.78 + 0.28 * stSaturate(dot(Nw, normalize(vec3(0.35, 0.85, 0.40))));
            vec3 skinLin = stSrgbToLinear(stSaturate3(skinSample.rgb)) * (hemi * keyLight);
            // 紧贴切口 1~2cm 处压出一道极锐利黑曜切缝
            skinLin = mix(skinLin, vec3(0.001, 0.004, 0.016), seamSharp * 0.78);
            skinLin = mix(skinLin, vec3(0.001, 0.004, 0.015), burnEdge * 0.78);
            float outA = stSaturate(alpha * depthVis);
            fragColor = vec4(stSanitize(skinLin * outA), outA);
            return;
        }

        // HDR 通道：仅沿激光切口最外缘 1.5cm 燃出冰青×星白锐锋，绝不糊掉生物原皮肤像素！
        vec3 cutEdgeGlow = ksCol * (seamSharp * (1.25 + 1.05 * flashBeat) + burnEdge * 2.0 + fresnel * 0.10)
                         + phWhite * (seamCore * (2.4 + 2.0 * flashBeat) + burnEdge * burnEdge * 3.0 + sparkle * 1.1 * dissolveAmt);
        vec3 totalEmit = cutEdgeGlow * energyScale * alpha * depthVis;
        fragColor = vec4(stSanitize(totalEmit), 0.0);
        return;
    }

    // ── Mode 1: SE 2 全息/晶化代理双斜切 4 瓣刚体（彻底清除旧脏负片，纯深空蓝青金白星海晶壳） ──
    float seamSharp = stSafePow(progB, 2.8);
    float seamCore = stSafePow(progB, 7.2);
    float flashBeat = exp(-pow((progA - 0.09) * 10.5, 2.0));
    float ksSign = ((vSubTag & 1) == 0) ? 1.0 : -1.0;
    vec3 ksCol = stStringKaiserEdgeColor(ksSign, phase);
    vec3 cRoyal = mix(vec3(0.04, 0.26, 0.94), phViolet, 0.35);

    if (!hdrPass) {
        vec2 refrOff = Nv.xy * (0.012 + 0.020 * seamSharp);
        vec3 refrBg = sampleProtectedBg(screenUv, refrOff, fragDist);
        vec3 voidShell = mix(vec3(0.003, 0.008, 0.028), refrBg * vec3(0.16, 0.28, 0.52), 0.22);
        voidShell = mix(voidShell, vec3(0.001, 0.003, 0.012), seamSharp * 0.65);
        voidShell += irid * (fresnel * 0.14);
        float outA = stSaturate((0.86 + 0.10 * fresnel) * alpha * depthVis);
        fragColor = vec4(stSanitize(voidShell * outA), outA);
        return;
    }

    vec3 rimGlow = mix(phCyan, cRoyal, 0.42) * (bevelEdge * (0.95 + 0.65 * seamSharp) + fresnel * 0.34);
    vec3 seamBand = ksCol * (seamSharp * 2.55) + irid * (seamSharp * 0.55);
    vec3 baseFill = stSoftKneeClamp(rimGlow + seamBand, 0.22);

    vec3 spikes = phWhite * (seamCore * (5.8 + 4.6 * flashBeat) + sparkle * 1.9 + bevelEdge * seamSharp * 3.0);
    vec3 totalEmit = (baseFill + spikes) * energyScale * alpha * depthVis;
    fragColor = vec4(stSanitize(totalEmit), 0.0);
}
