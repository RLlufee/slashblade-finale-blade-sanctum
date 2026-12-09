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
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_astro.glsl>
#moj_import <annihilationblade:st_relativity.glsl>

// =================================================================================================
// 星穹电影管线 Step 10.0：Act V 卡冈图雅超级黑洞终极电影重铸版
//   1. 彻底修复正中心黑点 Bug（captured 径向坠落支精确裁剪 [innerR, outerR] 分段积分，前景吸积盘 100% 完整无洞！）；
//   2. 1024×1024 无损 MHD 丝状吸积盘 + 暗尘埃吸收/发射辐射传输 + 强多普勒蓝青/熔金反差 + 独立 Alpha 多普勒光晕金字塔；
//   3. 3072×1536 实拍银河全景引力透镜弯折 + 死去异宇宙 (Universe-β) 暖金星骸潮汐带与真真空相变残光弧 + 高准直马赫激波双极喷流；
//   4. 严格纯线性 HDR 契约：outColor.a = 穿隙体积光遮挡掩码（黑洞视界阴影 a=0），outEmit.a = 多普勒超额光晕。
// =================================================================================================

uniform sampler2D Sampler0;      // 64×64 Void-and-Cluster 蓝噪声
uniform sampler2D Sampler1;      // 256×1 物理黑体 LUT
uniform sampler2D Sampler2;      // 1024×1024 无损开普勒剪切 MHD 吸积盘细节图 (disk_mhd_detail.png)
uniform sampler2D Sampler3;      // 过渡源颜色（Mode 1: Sanctum 输出；Mode 2: 实时世界场景）
uniform sampler2D Sampler4;      // 3072×1536 实拍 360° 银河全景 (milky_way_pano.jpg)
uniform sampler2D Sampler5;      // 哈勃红外观测马头星云 (nebula_horsehead.jpg 深空微妙远景氛围)
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 体积噪声（双极喷流湍流）
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 过渡源自发光累积

uniform vec2 OutSize;
uniform vec4 FrameMeta;      // x=frameIdx, y=bhSteps(80/96/112), z=hasPrevEmit(>0.5), w=diskSubSamples(12/16/20)
uniform vec4 CamRight;       // xyz=虚拟相机右基, w=tanHalfFov
uniform vec4 CamUp;          // xyz=虚拟相机上基, w=aspect
uniform vec4 CamForward;     // xyz=虚拟相机前基, w=totalProgress(0..1)
uniform vec4 CinematicState; // x=opacity(0..1), y=envVariant(0..3), z=seed01, w=timeSec
uniform vec4 CinematicBlend; // x=blendMode(0=独立, 1=Sanctum→S3, 2=S3→实景回场), y=prevBlend(0..1), z=bladePhase, w=handoffFlash
uniform vec4 BhPose;         // xyz=虚拟相机相对黑洞中心位置, w=unused(1.0)
uniform vec4 BhAxis;         // xyz=黑洞吸积盘法向/喷流主轴(归一化), w=ringTiltRad
uniform vec4 BhDiveMeta;     // x=bhAwaken(0..1), y=bhDive(0..1), z=ringUnlock(0..1), w=jetSurge(0..1)
uniform vec4 RingSitesA;     // 星座 0..3 角位(rad)
uniform vec4 RingSitesB;     // xyz=星座 4..6 角位(rad), w=cameraSpeedBeta(0..0.48)

in vec2 texCoord;
flat in float vExposure;

#moj_import <annihilationblade:st_cinematic_s2_warp.glsl>
#moj_import <annihilationblade:st_cinematic_s3_bh.glsl>

void evalCinematicBlackHoleV2(
    vec3 rdRaw,
    float dbPixel,
    float basePixAng,
    vec4 bn,
    float timeSec,
    float seed,
    float bladePhase,
    int envVariant,
    out vec3 outBhCol,
    out vec3 outBhEmit,
    out float outDopplerHalo,
    out float outGodRayMask
) {
    vec3 relCam = BhPose.xyz;
    float camDist = max(length(relCam), 0.35);
    float rs = 0.285;
    float innerR = rs * 2.12;  // 0.604 顺行 Kerr 逼近 ISCO，贴紧光子球零空洞断层
    float outerR = 3.55;       // 宽宏电影级卡冈图雅吸积盘
    float lensR = 9.20;

    vec3 ringNormal = normalize(length(BhAxis.xyz) > 1.0e-4 ? BhAxis.xyz : vec3(-0.22, 0.97, 0.09));
    vec3 ringU;
    vec3 ringV;
    stSafeOrthoBasis(ringNormal, ringU, ringV);

    float bhAwaken = stSaturate(BhDiveMeta.x);
    float bhDive = stSaturate(BhDiveMeta.y);
    float ringUnlock = stSaturate(BhDiveMeta.z);
    float jetSurge = max(BhDiveMeta.w, 0.0);
    float camDiveBeta = clamp(RingSitesB.w, 0.0, 0.48);

    float energy = (0.58 + 0.92 * bhAwaken + 0.36 * bhDive);

    vec3 rayStart = relCam;
    vec3 rayDir = rdRaw;
    float r0 = camDist;
    float insideLensBlend = 0.0;
    float obsDopplerG = 1.0;

    vec2 lensHit = stIntersectSphere(relCam, rdRaw, vec3(0.0), lensR);
    bool enteredLens = (lensHit.y > 0.0);
    bool captured = false;

    vec3 diskMainCol = vec3(0.0);
    vec3 diskBrightEmit = vec3(0.0);
    float diskDoppler = 0.0;
    float diskTrans = 1.0;
    float frontDiskTrans = 1.0;
    float bestHitT = 1.0e6;
    float minRadiusVisited = 1.0e6;
    float totalPhiTurned = 0.0;
    float impactB = length(cross(relCam, rdRaw));
    vec3 exitDir = rdRaw;

    if (enteredLens) {
        if (r0 < lensR) {
            insideLensBlend = smoothstep(lensR, rs * 2.0, r0);
            vec3 radialUnit = rayStart / max(r0, 1.0e-4);
            vec3 coordDir = stStaticToCoordDir(rayDir, radialUnit, r0, rs);
            float metricMix = mix(0.35, 0.54, smoothstep(5.5, 2.2, r0));
            rayDir = normalize(mix(rayDir, coordDir, insideLensBlend * metricMix));

            if (camDiveBeta > 0.005) {
                vec3 diveVelDir = normalize(-relCam);
                float effBeta = camDiveBeta * (0.25 + 0.75 * insideLensBlend);
                rayDir = stAberrationDir(rayDir, diveVelDir, effBeta * 0.46);
                float obsGamma = inversesqrt(max(1.0 - effBeta * effBeta, 0.08));
                obsDopplerG = clamp(obsGamma * (1.0 + effBeta * dot(diveVelDir, rdRaw)), 0.56, 1.85);
            }
        } else if (lensHit.x > 0.0) {
            vec3 entryRel = relCam + rdRaw * lensHit.x;
            rayDir = stFiniteSegmentDeflect(rayStart, rdRaw, rs, r0, lensR, false);
            rayStart = entryRel;
        }

        StBinetOrbit orb = stInitBinetOrbit(rayStart, rayDir, rs);
        impactB = orb.b;
        captured = !orb.valid;

        int cfgSteps = clamp(int(FrameMeta.y + 0.5), 64, 112);
        int diskSubBudget = clamp(int(FrameMeta.w + 0.5), 10, 16);
        float nearRefine = mix(0.74, 1.0, smoothstep(3.2, 7.2, r0));
        float baseDphi = ((cfgSteps >= 104) ? 0.054 : ((cfgSteps >= 88) ? 0.068 : 0.086)) * nearRefine;

        float u = orb.u;
        float du = orb.du;
        float phi = orb.phi;
        float uHorizon = 1.0 / max(rs * 1.006, 1.0e-4);
        float uEscape = 1.0 / max(lensR * 1.04, 1.0);

        if (captured) {
            // ── 根治正中心黑点 Bug：精确截取径向坠落射线在 [innerR, outerR] 内的有效圆盘段并分 4 节高精积分！ ──
            float rPlunge0 = length(rayStart);
            if (rPlunge0 > rs * 1.005) {
                vec3 unitFromBh = rayStart / rPlunge0;
                float rHi = min(rPlunge0, outerR * 1.02);
                float rLo = max(rs * 1.02, innerR * 0.88);
                if (rHi > rLo + 0.01) {
                    const int C_SUBS = 4;
                    vec3 pStep0 = unitFromBh * rHi;
                    for (int cs = 1; cs <= C_SUBS; cs++) {
                        float rNext = mix(rHi, rLo, float(cs) / float(C_SUBS));
                        vec3 pStep1 = unitFromBh * rNext;
                        integrateCineDiskSegmentV2(
                            pStep0, pStep1, rayDir, ringU, ringV, ringNormal,
                            rs, innerR, outerR, energy, timeSec, bladePhase, envVariant, bn.g, diskSubBudget, true,
                            diskMainCol, diskBrightEmit, diskDoppler, diskTrans, frontDiskTrans, bestHitT, relCam
                        );
                        pStep0 = pStep1;
                    }
                }
                vec3 capPos = unitFromBh * (rs * 1.02);
                bestHitT = min(bestHitT, max(0.20, length(capPos - relCam)));
            } else {
                bestHitT = 0.20;
            }
        } else {
            vec3 pPrev = stBinetPos(orb, max(u, 1.0e-5), phi);
            minRadiusVisited = min(minRadiusVisited, length(pPrev));
            float firstJitter = 0.88 + 0.24 * bn.r;
            bool ended = false;
            int stepsDone = 0;

            for (int step = 0; step < 112; step++) {
                if (step >= cfgSteps) {
                    break;
                }
                stepsDone++;
                float duLimit = (0.30 * max(u, 1.0 / lensR) + 0.04 / rs) / max(abs(du), 1.0e-4);
                float dphi = min(stBinetAdaptiveDphi(u, rs, baseDphi), max(0.012, duLimit)) * (step == 0 ? firstJitter : 1.0);
                float uPrev = u;
                float duPrev = du;
                float phiPrev = phi;

                stBinetStep(u, du, rs, dphi);
                phi += dphi;
                totalPhiTurned = phi;

                if (u >= uHorizon) {
                    captured = true;
                    vec3 capPos = stBinetPos(orb, uHorizon, phi);
                    vec3 capSegDir = stBinetDir(orb, max(0.5 * (uPrev + uHorizon), 1.0e-5), 0.5 * (duPrev + du), 0.5 * (phiPrev + phi));
                    integrateCineDiskSegmentV2(
                        pPrev, capPos, capSegDir, ringU, ringV, ringNormal,
                        rs, innerR, outerR, energy, timeSec, bladePhase, envVariant, bn.g, diskSubBudget, true,
                        diskMainCol, diskBrightEmit, diskDoppler, diskTrans, frontDiskTrans, bestHitT, relCam
                    );
                    bestHitT = min(bestHitT, max(0.20, length(capPos - relCam)));
                    ended = true;
                    break;
                }

                vec3 pCur = stBinetPos(orb, max(u, 1.0e-5), phi);
                minRadiusVisited = min(minRadiusVisited, length(pCur));

                vec3 segDir = stBinetDir(orb, max(0.5 * (uPrev + u), 1.0e-5), 0.5 * (duPrev + du), 0.5 * (phiPrev + phi));
                bool inwardLeg = (duPrev > 0.0) || (du > 0.0);
                integrateCineDiskSegmentV2(
                    pPrev, pCur, segDir, ringU, ringV, ringNormal,
                    rs, innerR, outerR, energy, timeSec, bladePhase, envVariant, bn.g, diskSubBudget, inwardLeg,
                    diskMainCol, diskBrightEmit, diskDoppler, diskTrans, frontDiskTrans, bestHitT, relCam
                );

                pPrev = pCur;
                if (u <= uEscape && du < 0.0) {
                    ended = true;
                    break;
                }
                if (phi > ST_TAU * 2.4) {
                    captured = true;
                    bestHitT = min(bestHitT, max(0.25, camDist - rs * 1.15));
                    ended = true;
                    break;
                }
            }

            if (!ended && stepsDone >= cfgSteps && u > 1.0 / (rs * 2.2) && du > 0.0) {
                captured = true;
                bestHitT = min(bestHitT, max(0.25, camDist - rs * 1.15));
            }

            if (!captured) {
                vec3 escRelCenter = stBinetPos(orb, max(u, 1.0e-5), phi);
                vec3 rawExit = stBinetDir(orb, max(u, 1.0e-5), du, phi);
                exitDir = stFiniteSegmentDeflect(escRelCenter, rawExit, rs, 1.0e5, max(length(escRelCenter), lensR), true);
            }
        }
    }

    // ── 1. 4K 实拍银河全景引力透镜弯折（告别 64³ 褐泥斑块！） ──
    vec3 bgCol = vec3(0.0);
    vec3 bgEmit = vec3(0.0);
    float bcShadow = 2.59807621 * rs;
    float shadowMask = 1.0; // 1 = 非视界阴影可透光, 0 = 绝对漆黑视界阴影
    if (!captured) {
        float lensStretch = 1.0 + totalPhiTurned * 0.65;
        vec3 spEmit = vec3(0.0);
        vec3 spCol = stSampleRealMilkyWaySky(Sampler4, Sampler1, exitDir, clamp(basePixAng * lensStretch, basePixAng, 0.10), timeSec, seed, envVariant, spEmit);
        // 远景右侧添一抹极淡哈勃红外马头星云余晖，拉升太空胶片纵深
        float hhDot = dot(exitDir, normalize(vec3(-0.52, 0.24, -0.82)));
        if (hhDot > 0.60) {
            vec3 hR, hU;
            stSafeOrthoBasis(normalize(vec3(-0.52, 0.24, -0.82)), hR, hU);
            vec2 hUv = vec2(dot(exitDir, hR), dot(exitDir, hU)) * 1.35 + 0.5;
            if (hUv.x > 0.01 && hUv.x < 0.99 && hUv.y > 0.01 && hUv.y < 0.99) {
                float hf = (1.0 - smoothstep(0.28, 0.50, length(hUv - 0.5))) * 0.30;
                vec3 hhLin = stSrgbToLinear(stSaturate3(stSanitize(textureLod(Sampler5, hUv, 1.4).rgb)));
                spCol += pow(max(hhLin, vec3(0.0)), vec3(1.22)) * hf;
            }
        }
        if (abs(obsDopplerG - 1.0) > 0.02) {
            spCol = mix(spCol, stRelativisticDopplerRgb(spCol, obsDopplerG), 0.42);
        }
        float aaW = max(1.15 * dbPixel, 0.014 * rs);
        float edgeAA = enteredLens ? (1.0 - smoothstep(bcShadow - 0.15 * aaW, bcShadow + aaW, impactB)) : 0.0;
        float vis = (1.0 - edgeAA * 0.96) * (0.04 + 0.96 * diskTrans) * 0.44;
        bgCol = spCol * vis;
        bgEmit = spEmit * (vis * 0.70);
        shadowMask = 1.0 - edgeAA;
    } else {
        shadowMask = 0.0;
    }

    // ── 2. 通量守恒双层极细光子亚环（n=1 / n=2 锋利边缘，纯白金-冰青物理黑体！） ──
    vec3 photonRingCol = vec3(0.0);
    float prDoppler = 0.0;
    if (enteredLens) {
        float dwellGate = smoothstep(2.38 * rs, 1.54 * rs, minRadiusVisited) + smoothstep(1.42, 2.68, totalPhiTurned) * 0.68;
        vec3 toCenter = -relCam;
        vec3 rOffset = rdRaw * dot(toCenter, rdRaw) - toCenter;
        vec3 sideVec = normalize(cross(ringNormal, normalize(toCenter + vec3(1.0e-4))));
        float asymSign = dot(normalize(rOffset + vec3(1.0e-4)), sideVec);
        float dopplerAsym = mix(0.48, 2.08, stSaturate(0.5 + 0.5 * asymSign));

        float nearBoost = mix(1.0, 1.38, smoothstep(6.2, 2.4, camDist));
        float prGlow = stPhotonRingFluxConserved(impactB, dbPixel, rs, dwellGate, dopplerAsym) * frontDiskTrans * frontDiskTrans * nearBoost;
        if (prGlow > 0.002) {
            vec3 bbRing = stSampleBlackbodyLut(Sampler1, mix(4600.0, 24000.0, stSaturate(0.5 + 0.5 * asymSign)));
            vec3 rimTint = mix(vec3(1.00, 0.80, 0.44), vec3(0.55, 0.92, 1.00), stSaturate(0.5 + 0.5 * asymSign));
            photonRingCol = mix(bbRing, rimTint, 0.25) * (prGlow * energy * 0.85);
            prDoppler = prGlow * max(asymSign, 0.0) * 0.72;
            if (prGlow > 0.08) {
                bestHitT = min(bestHitT, max(0.25, camDist - rs * 1.8));
            }
        }
    }

    // ── 3. 死去异宇宙 (Universe-β) 暖金星骸潮汐带 × 真真空相变切伦科夫残光弧（衔接 Act IV 大挤压，零锯齿！） ──
    vec3 debrisCol, debrisEmit;
    evalUniverseBetaTidalDebris(
        relCam, rayDir, ringNormal, ringU, ringV, BhAxis.w,
        ringUnlock, timeSec, basePixAng, captured, bestHitT, diskTrans, envVariant,
        debrisCol, debrisEmit
    );

    // ── 4. 紧致高准直马赫激波双极 MHD 喷流 ──
    vec3 jetCol, jetEmit;
    evalDiveBipolarJetV2(
        relCam, rayDir, ringNormal, ringU, ringV,
        jetSurge * (0.48 + 0.52 * bhAwaken), bhDive, timeSec, bn.b,
        captured, bestHitT, envVariant,
        jetCol, jetEmit
    );

    // ── 5. 5B 贴光子球高速掠飞最外缘星流（仅画面边缘 sr > 0.50，绝不干扰黑洞本体！） ──
    vec3 diveStreaks = vec3(0.0);
    if (bhDive > 0.42 && !captured) {
        vec2 sc = (texCoord - 0.5) * vec2(max(CamUp.w, 1.0), 1.0);
        if (length(sc) > 0.46) {
            vec3 sCol, sEmit;
            evalCrispWarpField(sc, basePixAng, timeSec * 1.9, bhDive * 0.85, seed + 0.41, Sampler1, sCol, sEmit);
            float edgeGate = smoothstep(0.46, 0.86, length(sc)) * smoothstep(0.42, 0.94, bhDive);
            diveStreaks = sCol * (edgeGate * 0.65);
        }
    }

    outBhCol = bgCol + diskMainCol + photonRingCol + debrisCol + jetCol + diveStreaks;
    outBhEmit = bgEmit + diskBrightEmit + photonRingCol * 0.95 + debrisEmit + jetEmit + diveStreaks * 0.85;
    outDopplerHalo = clamp(diskDoppler + prDoppler, 0.0, 18.0);
    // 严格仅让吸积盘核心与光子环放行温和体积光，彻底禁止外围碎片带拖出角落长条光带！
    float coreRadiant = stLuma(diskMainCol + photonRingCol);
    float diskCoreMask = smoothstep(0.65, 2.40, coreRadiant) * (1.0 - smoothstep(2.2, 4.2, impactB));
    outGodRayMask = stSaturate(diskCoreMask);
}

void main() {
    vec2 uv = texCoord;
    float opacity = stSaturate(CinematicState.x);

    // 一致控制流顶层求导（遵守 OpenGL 3.2 Core 无 UB 红线）
    float tanHalfFov = max(CamRight.w, 0.20);
    float aspect = max(CamUp.w, 0.50);
    vec2 ndc = uv * 2.0 - 1.0;

    vec3 fwd = normalize(CamForward.xyz);
    vec3 right = normalize(CamRight.xyz);
    vec3 up = normalize(CamUp.xyz);
    vec3 rd = normalize(fwd + right * (ndc.x * aspect * tanHalfFov) + up * (ndc.y * tanHalfFov));

    float rawImpactB = length(cross(BhPose.xyz, rd));
    float dbPixel = max(fwidth(rawImpactB), 1.0e-4);
    float basePixAng = clamp(max(length(dFdx(rd)), length(dFdy(rd))), 0.00045, 0.04);

    if (opacity <= 0.002) {
        outColor = stSanitize4(textureLod(Sampler3, uv, 0.0));
        outEmit = (FrameMeta.z > 0.5) ? stSanitize4(textureLod(PrevSceneEmit, uv, 0.0)) : vec4(0.0);
        return;
    }

    int envVariant = int(CinematicState.y + 0.5);
    float seed = CinematicState.z;
    float timeSec = CinematicState.w;
    float bladePhase = stSaturate(CinematicBlend.z);
    vec4 bn = stBlueNoise(Sampler0, gl_FragCoord.xy, FrameMeta.x);

    vec3 bCol, bEmit;
    float dopplerHalo, godRayMask;
    evalCinematicBlackHoleV2(
        rd, dbPixel, basePixAng, bn, timeSec, seed, bladePhase, envVariant,
        bCol, bEmit, dopplerHalo, godRayMask
    );

    vec3 exposedCol = max(stSanitize(bCol), vec3(0.0)) * vExposure;
    vec3 exposedEmit = max(stSanitize(bEmit), vec3(0.0)) * mix(1.0, vExposure, 0.55);

    // Mode 1: Act IV 异宇宙 AdS 大挤压 → Act V 卡冈图雅黑洞同心引力爆发交接
    float prevBlend = stSaturate(CinematicBlend.y);
    if (CinematicBlend.x > 0.5 && CinematicBlend.x < 1.5 && prevBlend > 0.002) {
        vec2 toC = uv - vec2(0.5);
        float pullAmt = (1.0 - prevBlend) * 0.04;
        vec2 sUv = clamp(uv + toC * pullAmt, vec2(0.001), vec2(0.999));
        vec3 pCol = max(stSanitize(textureLod(Sampler3, sUv, 0.0).rgb), vec3(0.0));
        vec3 pEmit = (FrameMeta.z > 0.5) ? max(stSanitize(textureLod(PrevSceneEmit, sUv, 0.0).rgb), vec3(0.0)) : vec3(0.0);
        exposedCol = mix(exposedCol, pCol, prevBlend);
        exposedEmit = mix(exposedEmit, pEmit, prevBlend);
    }

    // Mode 2: 回场实景交叉融合（与标准 st_composite 的 rawWorld + rawEmit 能量守恒对齐，零亮度跳变！）
    if (CinematicBlend.x > 1.5 && opacity < 0.999) {
        vec3 worldCol = max(stSanitize(textureLod(Sampler3, uv, 0.0).rgb), vec3(0.0));
        vec3 worldEmit = (FrameMeta.z > 0.5) ? max(stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb), vec3(0.0)) : vec3(0.0);
        vec3 splitBase = max(exposedCol - exposedEmit * 0.85, vec3(0.0));
        exposedCol = mix(worldCol, splitBase, opacity);
        exposedEmit = mix(worldEmit, exposedEmit, opacity);
        outColor = vec4(max(stSanitize(exposedCol), vec3(0.0)), 1.0);
        outEmit = vec4(max(stSanitize(exposedEmit), vec3(0.0)), 1.0);
        return;
    }

    // 纯线性 HDR 契约：outColor.a = 穿隙体积光掩码，outEmit.a = 迎面侧非对称多普勒光晕！
    outColor = vec4(max(stSanitize(exposedCol), vec3(0.0)), godRayMask);
    outEmit = vec4(max(stSanitize(exposedEmit), vec3(0.0)), dopplerHalo);
}
