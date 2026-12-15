#version 150

#ifdef GL_ARB_explicit_attrib_location
#extension GL_ARB_explicit_attrib_location : enable
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outEmit;
#else
out vec4 outColor;
out vec4 outEmit;
#endif

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// 湮灭之刃能力 B2：双轨真实世界 3D 空间切片 + 第一人称强视口斜切撕裂 Stage 4 双输出主合成着色器（v4）
// 核心规范：
//   1. Sampler1 为引擎 R32F 硬件非线性深度 [0, 1]（rawDepth >= 0.9999 判天空），严格走 stSceneDistance() 反投影；
//   2. 融合第一人称强视口切击（ScreenCutsA/B/C，最多 6 条）：
//      - 瞬闪连斩期：局部高速斜劈错位 + 极夜深渊星海暗隙 + 手术刀冰青刃锋 + RGB 冷色色散（第一人称 100% 强反馈）；
//      - 纳刀齐斩期：无限长横贯全屏（含天空与远景）裂天斜切，与 Track A 真区块 / Track B 3D 重建切片同轴共振；
//   3. 虚无权域蓝图球壳 100% 纯黑瓷白零杂色 CAD 测绘线稿。
uniform sampler2D Sampler0;      // 线性 HDR 场景图
uniform sampler2D Sampler1;      // R32F 硬件深度 [0..1]（rawDepth >= 0.9999 为天空）
uniform sampler2D Sampler2;      // 黑体 LUT
uniform sampler2D Sampler3;      // 64x64 蓝噪声
uniform sampler3D Noise3D;       // GL_TEXTURE12 64^3 体积噪声
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13 前序 Stage 4 纯自发光传递

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 CameraFrac;
uniform vec4 BladePhase;

uniform vec4 SliceAnchorRad;   // xyz=相机相对切面锚点, w=有效半径
uniform vec4 SlicePlane0;      // xyz=主切面法线, w=截距
uniform vec4 SlicePlane1;      // xyz=副切面法线, w=截距
uniform vec4 SliceDisp0;       // xyz=板块0刚体位移, w=planeCount (1或2)
uniform vec4 SliceDisp1;       // xyz=板块1刚体位移, w=sliceProgress [0..1]
uniform vec4 SliceDisp2;       // xyz=板块2刚体位移, w=freezeWeight [0..1]
uniform vec4 SliceDisp3;       // xyz=板块3刚体位移, w=edgeGlow [0..3]
uniform vec4 SliceVisualMeta;  // x=trackA_active(>0.5), y=magentaPulse, z=blueprintMix, w=sheatheFlash

// 最多 8 条源自真实生物切口的视口空间切线（col0/2 = (ax, ay, bx, by) UV，col1/3 = (slipAmt, edgeWidth, infiniteMode01, glow)）
uniform mat4 ScreenCutsA;
uniform mat4 ScreenCutsB;
uniform mat4 ScreenCutsC;
uniform mat4 ScreenCutsD;
uniform vec4 ScreenSliceMeta;  // x=cutCount(0..8), y=abyssGapStrength, z=edgeGlowMult, w=reserved

in vec2 texCoord;

vec3 reconstructRayDir(vec2 uv) {
    vec4 ndc = vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    vec4 viewP = InvProj * ndc;
    vec3 viewDir = normalize(viewP.xyz / max(abs(viewP.w), 1.0e-5));
    return normalize((InvView * vec4(viewDir, 0.0)).xyz);
}

vec2 projectRelToUv(vec3 relWorld) {
    vec4 clip = ViewProj * vec4(relWorld, 1.0);
    if (clip.w <= 1.0e-4) {
        return vec2(-1.0);
    }
    return (clip.xy / clip.w) * 0.5 + 0.5;
}

vec3 selectSectorDisp(int sector) {
    if (sector == 0) return SliceDisp0.xyz;
    if (sector == 1) return SliceDisp1.xyz;
    if (sector == 2) return SliceDisp2.xyz;
    return SliceDisp3.xyz;
}

float sampleRawDepthClamped(vec2 uv) {
    return textureLod(Sampler1, clamp(uv, vec2(0.0015), vec2(0.9985)), 0.0).r;
}

void evalScreenCut(
    vec4 seg, vec4 prm, vec2 p, float aspect,
    inout vec2 offsetAccum, inout float seamAccum, inout float gapAccum
) {
    vec2 a = vec2(seg.x * aspect, seg.y);
    vec2 b = vec2(seg.z * aspect, seg.w);
    vec2 ab = b - a;
    float len = length(ab);
    if (len < 1.0e-4) {
        return;
    }
    vec2 dir = ab / len;
    vec2 n = vec2(-dir.y, dir.x);
    vec2 q = p - a;
    float d = dot(q, n);
    float absD = abs(d);
    float t = dot(q, dir) / len;

    float infMode = stSaturate(prm.z);
    float finiteAlong = smoothstep(-0.22, 0.0, t) * (1.0 - smoothstep(1.0, 1.22, t));
    float along = mix(finiteAlong, 1.0, infMode);
    // 有限模式紧贴生物本体（0.072 强化单刀空间撕裂带宽）；无限模式（纳刀齐斩）推动整个半平面完成多面爆裂切屏！
    float band = mix(exp(-absD / 0.072), 1.0, infMode);
    float side = (d >= 0.0) ? 1.0 : -1.0;

    vec2 o = dir * (side * prm.x * along * band);
    offsetAccum += vec2(o.x / max(aspect, 0.5), o.y);

    float width = max(prm.y, 0.0010);
    float flicker = 0.88 + 0.12 * sin(StTime * 53.0 + t * 37.0);
    // 爆裂重居合空间裂隙：宽厚深邃极夜深渊黑缝（~16px，绝不发白）× 手术刀级 1.8~2.4px 冰青双唇锋芒
    float gapHalf = min(abs(prm.x) * 0.44, 0.0165);
    float razorW = clamp(width * 0.24, 0.00095, 0.0020);
    if (gapHalf > 1.0e-4) {
        gapAccum = max(gapAccum, along * (1.0 - smoothstep(gapHalf * 0.48, gapHalf, absD)));
        float lipDist = abs(absD - gapHalf * 0.92);
        float lipCore = exp(-lipDist / razorW);
        float lipAura = exp(-lipDist / (razorW * 2.0)) * 0.12;
        seamAccum += prm.w * along * (lipCore + lipAura) * flicker;
    } else {
        float lineCore = exp(-absD / max(razorW * 0.88, 0.0009));
        seamAccum += prm.w * along * lineCore * flicker;
    }
}

void main() {
    vec2 uv = clamp(texCoord, vec2(0.0005), vec2(0.9995));
    vec2 safeSize = max(OutSize, vec2(1.0));
    vec2 invSize = vec2(1.0) / safeSize;
    float aspect = safeSize.x / safeSize.y;

    vec3 baseScene = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
    vec3 prevEmit = max(stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb), vec3(0.0));
    float rawDepth = textureLod(Sampler1, uv, 0.0).r;
    bool hitWorld = (rawDepth < 0.9999);
    float sceneT = stSceneDistance(rawDepth, uv, InvProj);

    float planeCount = SliceDisp0.w;
    float slideProg = stSaturate(SliceDisp1.w);
    float freezeW = stSaturate(SliceDisp2.w);
    float glowAmt = max(SliceDisp3.w, 0.0);
    bool isTrackA = SliceVisualMeta.x > 0.5;
    float magPulse = stSaturate(SliceVisualMeta.y);
    float bpMix = stSaturate(SliceVisualMeta.z);
    float flashAmt = stSaturate(SliceVisualMeta.w);

    vec3 rayDir = reconstructRayDir(uv);
    float maxR = max(SliceAnchorRad.w, 10.0);

    vec3 cAbyss = abPhaseAbyss(magPulse);
    vec3 cCyan = abPhaseCyan(magPulse);
    vec3 cWhite = abPhaseIceWhite(magPulse);
    vec3 cMagenta = abPhaseMagenta(magPulse);

    // ──────────────────── 阶段 1：最多 8 条真实生物锚定切屏求值（瞬闪生物局部微裂 + 纳刀齐斩全屏多面切开） ────────────────────
    int scrCount = clamp(int(ScreenSliceMeta.x + 0.5), 0, 8);
    vec2 scrOffset = vec2(0.0);
    float scrSeam = 0.0;
    float scrGap = 0.0;
    if (scrCount > 0) {
        vec2 p = vec2(uv.x * aspect, uv.y);
        if (scrCount > 0) evalScreenCut(ScreenCutsA[0], ScreenCutsA[1], p, aspect, scrOffset, scrSeam, scrGap);
        if (scrCount > 1) evalScreenCut(ScreenCutsA[2], ScreenCutsA[3], p, aspect, scrOffset, scrSeam, scrGap);
        if (scrCount > 2) evalScreenCut(ScreenCutsB[0], ScreenCutsB[1], p, aspect, scrOffset, scrSeam, scrGap);
        if (scrCount > 3) evalScreenCut(ScreenCutsB[2], ScreenCutsB[3], p, aspect, scrOffset, scrSeam, scrGap);
        if (scrCount > 4) evalScreenCut(ScreenCutsC[0], ScreenCutsC[1], p, aspect, scrOffset, scrSeam, scrGap);
        if (scrCount > 5) evalScreenCut(ScreenCutsC[2], ScreenCutsC[3], p, aspect, scrOffset, scrSeam, scrGap);
        if (scrCount > 6) evalScreenCut(ScreenCutsD[0], ScreenCutsD[1], p, aspect, scrOffset, scrSeam, scrGap);
        if (scrCount > 7) evalScreenCut(ScreenCutsD[2], ScreenCutsD[3], p, aspect, scrOffset, scrSeam, scrGap);
    }
    // 8 线叠加总量软限幅（0.128 爆裂玻璃多面错位魄力，防极端同向拉扯失控）
    float scrOffLen = length(scrOffset);
    if (scrOffLen > 1.0e-5) {
        scrOffset *= (0.128 * tanh(scrOffLen / 0.128)) / scrOffLen;
    }

    vec3 finalRgb = baseScene;
    vec3 addEmit = vec3(0.0);
    vec2 worldDeltaUv = vec2(0.0);

    // ──────────────────── 阶段 2：真 3D 世界空间多板块切片（Track A 补缝 / Track B 重建） ────────────────────
    float seamSurfaceDist = 999.0;
    float seamEnv = 0.0;
    float crackWallMask = 0.0;
    float crackRimMask = 0.0;
    vec3 crackWallPoint = vec3(0.0);

    vec3 worldP = hitWorld ? (rayDir * sceneT) : (rayDir * min(maxR * 0.85, 32.0));
    vec3 toAnchor = worldP - SliceAnchorRad.xyz;
    float pDist = length(toAnchor);
    float envP = 1.0 - smoothstep(maxR * 0.65, maxR, pDist);

    float sd0 = dot(toAnchor, SlicePlane0.xyz) - SlicePlane0.w;
    float sd1 = (planeCount > 1.5) ? (dot(toAnchor, SlicePlane1.xyz) - SlicePlane1.w) : 999.0;
    if (hitWorld) {
        seamSurfaceDist = min(abs(sd0), abs(sd1));
        seamEnv = envP;
    }

    if (isTrackA && !hitWorld && slideProg > 0.02) {
        vec2 s1 = vec2(22.0) * invSize;
        vec2 s2 = vec2(76.0) * invSize;
        vec2 s3 = vec2(185.0) * invSize;
        float dL1 = sampleRawDepthClamped(uv - vec2(s1.x, 0.0));
        float dR1 = sampleRawDepthClamped(uv + vec2(s1.x, 0.0));
        float dL2 = sampleRawDepthClamped(uv - vec2(s2.x, 0.0));
        float dR2 = sampleRawDepthClamped(uv + vec2(s2.x, 0.0));
        float dL3 = sampleRawDepthClamped(uv - vec2(s3.x, 0.0));
        float dR3 = sampleRawDepthClamped(uv + vec2(s3.x, 0.0));

        float dU1 = sampleRawDepthClamped(uv + vec2(0.0, s1.y));
        float dD1 = sampleRawDepthClamped(uv - vec2(0.0, s1.y));
        float dU2 = sampleRawDepthClamped(uv + vec2(0.0, s2.y));
        float dD2 = sampleRawDepthClamped(uv - vec2(0.0, s2.y));
        float dU3 = sampleRawDepthClamped(uv + vec2(0.0, s3.y));
        float dD3 = sampleRawDepthClamped(uv - vec2(0.0, s3.y));

        bool hasL = (dL1 < 0.9999 || dL2 < 0.9999 || dL3 < 0.9999);
        bool hasR = (dR1 < 0.9999 || dR2 < 0.9999 || dR3 < 0.9999);
        bool hasU = (dU1 < 0.9999 || dU2 < 0.9999 || dU3 < 0.9999);
        bool hasD = (dD1 < 0.9999 || dD2 < 0.9999 || dD3 < 0.9999);
        bool bracketed = (hasL && hasR) || (hasU && hasD);

        if (bracketed) {
            float nearRaw = 1.0;
            vec2 nearUv = uv;
            if (dL1 < nearRaw) { nearRaw = dL1; nearUv = uv - vec2(s1.x, 0.0); }
            if (dR1 < nearRaw) { nearRaw = dR1; nearUv = uv + vec2(s1.x, 0.0); }
            if (dU1 < nearRaw) { nearRaw = dU1; nearUv = uv + vec2(0.0, s1.y); }
            if (dD1 < nearRaw) { nearRaw = dD1; nearUv = uv - vec2(0.0, s1.y); }
            if (nearRaw >= 0.9999) {
                if (dL2 < nearRaw) { nearRaw = dL2; nearUv = uv - vec2(s2.x, 0.0); }
                if (dR2 < nearRaw) { nearRaw = dR2; nearUv = uv + vec2(s2.x, 0.0); }
                if (dU2 < nearRaw) { nearRaw = dU2; nearUv = uv + vec2(0.0, s2.y); }
                if (dD2 < nearRaw) { nearRaw = dD2; nearUv = uv - vec2(0.0, s2.y); }
            }
            if (nearRaw >= 0.9999) {
                if (dL3 < nearRaw) { nearRaw = dL3; nearUv = uv - vec2(s3.x, 0.0); }
                if (dR3 < nearRaw) { nearRaw = dR3; nearUv = uv + vec2(s3.x, 0.0); }
                if (dU3 < nearRaw) { nearRaw = dU3; nearUv = uv + vec2(0.0, s3.y); }
                if (dD3 < nearRaw) { nearRaw = dD3; nearUv = uv - vec2(0.0, s3.y); }
            }
            nearUv = clamp(nearUv, vec2(0.0015), vec2(0.9985));
            float nearT = stSceneDistance(nearRaw, nearUv, InvProj);
            vec3 nearRel = reconstructRayDir(nearUv) * min(nearT, maxR);
            vec3 nearToAnc = nearRel - SliceAnchorRad.xyz;
            float nearSd0 = abs(dot(nearToAnc, SlicePlane0.xyz) - SlicePlane0.w);
            float nearSd1 = (planeCount > 1.5) ? abs(dot(nearToAnc, SlicePlane1.xyz) - SlicePlane1.w) : 999.0;
            float maxDisp = max(length(SliceDisp1.xyz), max(length(SliceDisp2.xyz), length(SliceDisp3.xyz)));
            float corridorLimit = max(1.15, maxDisp * 1.45);
            bool inCorridor = (nearSd0 < corridorLimit) || (nearSd1 < corridorLimit);

            if (inCorridor) {
                vec3 wallP = rayDir * clamp(nearT, 1.0, maxR) - SliceAnchorRad.xyz;
                float gapEnv = 1.0 - smoothstep(maxR * 0.65, maxR, length(wallP));
                if (gapEnv > 0.02) {
                    crackWallMask = max(crackWallMask, 0.99 * gapEnv * slideProg);
                    crackWallPoint = wallP;
                    vec2 rimStep = vec2(2.0) * invSize;
                    bool touchGeo = (sampleRawDepthClamped(uv - vec2(rimStep.x, 0.0)) < 0.9999)
                                 || (sampleRawDepthClamped(uv + vec2(rimStep.x, 0.0)) < 0.9999)
                                 || (sampleRawDepthClamped(uv + vec2(0.0, rimStep.y)) < 0.9999)
                                 || (sampleRawDepthClamped(uv - vec2(0.0, rimStep.y)) < 0.9999);
                    if (touchGeo) {
                        crackRimMask = max(crackRimMask, gapEnv);
                    }
                }
            }
        }
    }

    if (!isTrackA && slideProg > 0.008 && hitWorld && envP > 0.005) {
        int bit0 = (sd0 >= 0.0) ? 1 : 0;
        int bit1 = (planeCount > 1.5 && sd1 >= 0.0) ? 1 : 0;
        int sector = bit0 | (bit1 << 1);
        vec3 disp = selectSectorDisp(sector) * envP;
        if (length(disp) > 0.008) {
            vec3 shiftedRel = worldP - disp;
            vec2 srcUv = projectRelToUv(shiftedRel);
            if (srcUv.x > 0.002 && srcUv.x < 0.998 && srcUv.y > 0.002 && srcUv.y < 0.998) {
                float srcRaw = textureLod(Sampler1, srcUv, 0.0).r;
                float srcT = stSceneDistance(srcRaw, srcUv, InvProj);
                float expectedSrcT = length(shiftedRel);
                vec3 srcP = reconstructRayDir(srcUv) * srcT;
                vec3 srcToAnc = srcP - SliceAnchorRad.xyz;
                float srcSd0 = dot(srcToAnc, SlicePlane0.xyz) - SlicePlane0.w;
                float srcSd1 = (planeCount > 1.5) ? (dot(srcToAnc, SlicePlane1.xyz) - SlicePlane1.w) : 1.0;
                int srcSec = ((srcSd0 >= 0.0) ? 1 : 0) | ((planeCount > 1.5 && srcSd1 >= 0.0) ? 2 : 0);
                bool crossedCut = (srcRaw >= 0.9999) || (srcSec != sector) || (abs(srcT - expectedSrcT) > max(1.15, expectedSrcT * 0.14));
                if (crossedCut) {
                    crackWallMask = max(crackWallMask, 0.97 * envP * slideProg);
                    crackWallPoint = toAnchor;
                } else {
                    // 关键修复：将 Track B 3D 板块增量偏移与阶段 1 的 8 线切屏位移协同融合，绝不直接覆写吃掉全屏切屏！
                    worldDeltaUv = (srcUv - uv) * 0.85;
                }
            }
        }
    }

    // 统一单次冷色 RGB 强色散重采样：天空、建筑、地形 100% 同步响应 8 线多面爆裂切屏与 3D 世界板块滑移！
    vec2 totalOffset = scrOffset + worldDeltaUv;
    if (dot(totalOffset, totalOffset) > 1.0e-8) {
        vec2 uvR = clamp(uv + totalOffset * 1.18, vec2(0.0015), vec2(0.9985));
        vec2 uvG = clamp(uv + totalOffset, vec2(0.0015), vec2(0.9985));
        vec2 uvB = clamp(uv + totalOffset * 0.82, vec2(0.0015), vec2(0.9985));
        vec3 shifted = vec3(
            textureLod(Sampler0, uvR, 0.0).r,
            textureLod(Sampler0, uvG, 0.0).g,
            textureLod(Sampler0, uvB, 0.0).b
        );
        finalRgb = max(stSanitize(shifted), vec3(0.0));
    }

    // 合并 3D 断壁与视口裂天深渊星海（极夜深黑渊蓝底 × 立体星海视差 × 厚重冰青双唇刃锋）
    float scrGapW = stSaturate(scrGap * max(ScreenSliceMeta.y, 0.0));
    float totalAbyssMask = stSaturate(max(crackWallMask, scrGapW));
    if (totalAbyssMask > 0.01) {
        vec2 pUv = (crackWallMask > scrGapW) ? crackWallPoint.xy * 0.28 : (uv - 0.5) * 2.2;
        vec3 abyssWall = abEvalAbyssRiftParallax(
            rayDir, pUv, 3.19, magPulse, StTime * 1.15, Noise3D, 1.0
        );
        vec3 wallRgb = mix(cAbyss * 0.65, abyssWall * 1.04, 0.88);
        wallRgb += mix(cCyan, cWhite, 0.68) * (crackRimMask * 0.72 * glowAmt);
        finalRgb = mix(finalRgb, wallRgb, totalAbyssMask);
        addEmit += mix(cCyan, cWhite, 0.80) * (crackRimMask * 1.52 * glowAmt);
        addEmit += cMagenta * (crackRimMask * magPulse * 1.05 * glowAmt);
    }

    // 视口空间切屏手术刀双唇锋芒（主色高饱和电冰青，仅最锐刃脊渗入冷白，彻底根绝 8 线交汇糊成白灯管！）
    if (scrSeam > 0.004) {
        float seamClamped = min(scrSeam * max(ScreenSliceMeta.z, 0.0), 2.35);
        vec3 scrEdgeCol = mix(cCyan, cWhite, clamp((seamClamped - 0.55) * 0.42, 0.0, 0.72));
        finalRgb += scrEdgeCol * (seamClamped * 0.58);
        addEmit += scrEdgeCol * (seamClamped * 0.42);
        addEmit += cMagenta * (seamClamped * magPulse * 0.55);
    }

    // 沿真实 3D 切面与世界交线烧出厚重黑唇 × 冰青锐利世界切锋（钳位防近景地板过曝成白管）
    if (seamEnv > 0.005 && glowAmt > 0.01) {
        float distAdaptive = max(0.018, sceneT * 0.0020);
        float razorLine = exp(-pow(seamSurfaceDist / distAdaptive, 2.0)) * seamEnv;
        float darkLip = exp(-seamSurfaceDist / (distAdaptive * 3.8)) * seamEnv;
        float cutIntensity = min(glowAmt * (0.45 + 0.65 * slideProg + 0.55 * freezeW + 0.58 * flashAmt), 2.5);
        finalRgb = mix(finalRgb, cAbyss * 0.78, darkLip * 0.72 * stSaturate(cutIntensity));
        vec3 seamColor = mix(cCyan, cWhite, razorLine * 0.65);
        finalRgb += seamColor * (razorLine * 0.42 * cutIntensity);
        addEmit += seamColor * (razorLine * 0.96 * cutIntensity);
        addEmit += cMagenta * (razorLine * magPulse * 0.85 * cutIntensity);
    }

    // 纳刀死寂拍保高光极冷黑丝绒深压暗（压深世界衬托刀锋爆裂反差）
    if (freezeW > 0.005) {
        float luma = stLuma(finalRgb);
        float dimProtect = smoothstep(0.92, 2.3, luma);
        vec3 desat = mix(finalRgb, vec3(luma) * vec3(0.62, 0.82, 1.16), freezeW * 0.80 * (1.0 - dimProtect));
        finalRgb = mix(finalRgb, desat * (1.0 - 0.64 * freezeW * (1.0 - dimProtect)), freezeW);
    }

    // 齐斩爆点强冷色径向撕裂色差
    if (flashAmt > 0.005 && bpMix < 0.5) {
        vec2 radialCa = (uv - vec2(0.5)) * (0.0072 * flashAmt);
        float rS = textureLod(Sampler0, clamp(uv + radialCa, vec2(0.002), vec2(0.998)), 0.0).r;
        float bS = textureLod(Sampler0, clamp(uv - radialCa, vec2(0.002), vec2(0.998)), 0.0).b;
        finalRgb.r = mix(finalRgb.r, max(stSanitize(vec3(rS)).x, 0.0), flashAmt * 0.62);
        finalRgb.b = mix(finalRgb.b, max(stSanitize(vec3(bS)).x, 0.0), flashAmt * 0.62);
    }

    // 虚无权域蓝图球壳联动（天空、实心建筑与断层全屏 100% 纯黑瓷白零杂色 CAD 测绘线稿！）
    if (bpMix > 0.005) {
        float monoScene = stLuma(finalRgb);
        float lineSig = stSaturate(crackRimMask * 0.95 + scrSeam * 0.65 + stLuma(addEmit) * 0.48);
        vec3 bpSkyOrWall = abConvertToBlueprintCad(lineSig, totalAbyssMask * 0.14, 0.0);
        vec3 bpSolid = vec3(monoScene * 0.975, monoScene * 0.988, monoScene);
        vec3 bpFinal = mix(bpSolid, bpSkyOrWall, clamp(totalAbyssMask + (hitWorld ? 0.0 : 1.0), 0.0, 1.0));
        finalRgb = mix(finalRgb, bpFinal, bpMix);
        float monoE = min(stLuma(addEmit) * 0.86, 2.1);
        addEmit = mix(addEmit, vec3(monoE * 0.975, monoE * 0.988, monoE), bpMix);
    }

    outColor = vec4(max(stSanitize(finalRgb), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(prevEmit + addEmit), vec3(0.0)), vec3(10.0)), 1.0);
}
