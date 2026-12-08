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
// 星穹引擎 Step 9.6：Act V 卡冈图雅超级黑洞双镜史诗（独立全屏着色器）
//   - 5A 广角低仰角双拱凝视：80~112 步 2D 共面 Binet RK4 + 强多普勒蓝金反差吸积盘 + 瑞士天文外环；
//   - 5B 贴光子球掠飞 & 极轴双极喷流俯冲：距离收紧至 3.35 r_s，强化静观者度规畸变与双层光子亚环锋芒，
//     最终沿双股螺旋 MHD 相对论喷流高速俯冲回实景天穹黑洞；
//   - 支持 CinematicBlend.x == 1.0（Act IV 浑天圣殿同心引力拉拽交接）与 == 2.0（S3→实景回场天鹅绒交接）。
// =================================================================================================

uniform sampler2D Sampler0;      // 64×64 Void-and-Cluster 蓝噪声
uniform sampler2D Sampler1;      // 256×1 普朗克×CIE 物理黑体 LUT
uniform sampler2D Sampler2;      // 256² 带硬件 Mipmap 4 通道吸积盘脊噪声 (DiskNoiseTex)
uniform sampler2D Sampler3;      // 过渡源颜色（Mode 1: Act IV 圣殿输出；Mode 2: 实时世界场景）
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 体积 Curl 噪声
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 过渡源纯自发光累积

uniform vec2 OutSize;
uniform vec4 FrameMeta;      // x=frameIdx, y=bhSteps(80/96/112), z=hasPrevEmit(>0.5), w=diskSubSamples(12/16/20)
uniform vec4 CamRight;       // xyz=虚拟相机右基, w=tanHalfFov
uniform vec4 CamUp;          // xyz=虚拟相机上基, w=aspect
uniform vec4 CamForward;     // xyz=虚拟相机前基, w=totalProgress(0..1)
uniform vec4 CinematicState; // x=opacity(0..1), y=envVariant(0..3), z=seed01, w=timeSec
uniform vec4 CinematicBlend; // x=blendMode(0=独立, 1=Sanctum→S3交接, 2=S3→实景回场), y=prevBlend(0..1), z=bladePhase(0..1), w=handoffFlash(0..1)
uniform vec4 BhPose;         // xyz=虚拟相机相对黑洞中心位置(以基准半径 R=1 计), w=unused(1.0)
uniform vec4 BhAxis;         // xyz=黑洞吸积盘法向/喷流主轴(归一化), w=ringTiltRad
uniform vec4 BhDiveMeta;     // x=bhAwaken(0..1), y=bhDive(0..1), z=ringUnlock(0..1), w=jetSurge(0..1)
uniform vec4 RingSitesA;     // 星座 0..3 在天文刻度环上的角位(rad)
uniform vec4 RingSitesB;     // xyz=星座 4..6 角位(rad), w=cameraSpeedBeta(0..0.48 俯冲相对论谱移)

in vec2 texCoord;
flat in float vExposure;

#moj_import <annihilationblade:st_cinematic_s2_warp.glsl>
#moj_import <annihilationblade:st_cinematic_s3_bh.glsl>

void evalCinematicBlackHole(
    vec3 rdRaw,
    float dbPixel,
    float basePixAng,
    vec4 bn,
    float timeSec,
    float seed,
    float bladePhase,
    int envVariant,
    out vec3 outBhCol,
    out vec3 outBhEmit
) {
    vec3 relCam = BhPose.xyz;
    float camDist = max(length(relCam), 0.35);
    float rs = 0.285;
    float innerR = rs * 2.15;  // 0.613（自旋黑洞顺行 ISCO，紧贴视界边缘无空洞断层，呈现经典卡冈图雅上下双拱！）
    float outerR = 3.45;       // 宽阔宏伟卡冈图雅电影吸积盘
    float lensR = 9.00;        // 超大透镜球零外边界折痕

    vec3 ringNormal = normalize(length(BhAxis.xyz) > 1.0e-4 ? BhAxis.xyz : vec3(0.22, 0.95, 0.18));
    vec3 ringU;
    vec3 ringV;
    stSafeOrthoBasis(ringNormal, ringU, ringV);

    float bhAwaken = stSaturate(BhDiveMeta.x);
    float bhDive = stSaturate(BhDiveMeta.y);
    float ringUnlock = stSaturate(BhDiveMeta.z);
    float jetSurge = max(BhDiveMeta.w, 0.0);
    float camDiveBeta = clamp(RingSitesB.w, 0.0, 0.48);

    float energy = (0.54 + 0.94 * bhAwaken + 0.38 * bhDive);

    vec3 rayStart = relCam;
    vec3 rayDir = rdRaw;
    float r0 = camDist;
    float insideLensBlend = 0.0;
    float obsDopplerG = 1.0;

    vec2 lensHit = stIntersectSphere(relCam, rdRaw, vec3(0.0), lensR);
    bool enteredLens = (lensHit.y > 0.0);
    bool captured = false;

    vec3 diskMainCol = vec3(0.0);
    vec3 diskSymEmit = vec3(0.0);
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
            // 5B 贴光子球近场掠飞时强化史瓦西度规空间穹顶畸变
            float metricMix = mix(0.35, 0.52, smoothstep(5.5, 2.2, r0));
            rayDir = normalize(mix(rayDir, coordDir, insideLensBlend * metricMix));

            if (camDiveBeta > 0.005) {
                vec3 diveVelDir = normalize(-relCam);
                float effBeta = camDiveBeta * (0.25 + 0.75 * insideLensBlend);
                rayDir = stAberrationDir(rayDir, diveVelDir, effBeta * 0.48);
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
        int diskSubBudget = clamp(int(FrameMeta.w + 0.5), 10, 20);
        // 5B 贴光子球近场掠飞时自适应收细轨道步长，令前景吸积盘与双拱交界丝滑零颗粒！
        float nearRefine = mix(0.76, 1.0, smoothstep(3.2, 7.2, r0));
        float baseDphi = ((cfgSteps >= 104) ? 0.056 : ((cfgSteps >= 88) ? 0.070 : 0.088)) * nearRefine;

        float u = orb.u;
        float du = orb.du;
        float phi = orb.phi;
        float uHorizon = 1.0 / max(rs * 1.006, 1.0e-4);
        float uEscape = 1.0 / max(lensR * 1.04, 1.0);

        if (captured) {
            float rPlunge0 = length(rayStart);
            if (rPlunge0 > rs * 1.001) {
                vec3 capPos = (rayStart / rPlunge0) * (rs * 1.02);
                integrateCineDiskSegment(
                    rayStart, capPos, rayDir, ringU, ringV, ringNormal,
                    rs, innerR, outerR, energy, timeSec, bladePhase, envVariant, bn.g, diskSubBudget, true,
                    diskMainCol, diskSymEmit, diskTrans, frontDiskTrans, bestHitT, relCam
                );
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
                    integrateCineDiskSegment(
                        pPrev, capPos, capSegDir, ringU, ringV, ringNormal,
                        rs, innerR, outerR, energy, timeSec, bladePhase, envVariant, bn.g, diskSubBudget, true,
                        diskMainCol, diskSymEmit, diskTrans, frontDiskTrans, bestHitT, relCam
                    );
                    bestHitT = min(bestHitT, max(0.20, length(capPos - relCam)));
                    ended = true;
                    break;
                }

                vec3 pCur = stBinetPos(orb, max(u, 1.0e-5), phi);
                minRadiusVisited = min(minRadiusVisited, length(pCur));

                vec3 segDir = stBinetDir(orb, max(0.5 * (uPrev + u), 1.0e-5), 0.5 * (duPrev + du), 0.5 * (phiPrev + phi));
                bool inwardLeg = (duPrev > 0.0) || (du > 0.0);
                integrateCineDiskSegment(
                    pPrev, pCur, segDir, ringU, ringV, ringNormal,
                    rs, innerR, outerR, energy, timeSec, bladePhase, envVariant, bn.g, diskSubBudget, inwardLeg,
                    diskMainCol, diskSymEmit, diskTrans, frontDiskTrans, bestHitT, relCam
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

    // 背景深空银河 + 爱因斯坦透镜展宽星弧（视界核心绝对纯粹漆黑，光子环与视界严格同心对齐！）
    vec3 bgCol = vec3(0.0);
    vec3 bgEmit = vec3(0.0);
    float bcShadow = 2.59807621 * rs;
    if (!captured) {
        float lensStretch = 1.0 + totalPhiTurned * 0.68;
        vec3 spEmit = vec3(0.0);
        vec3 spCol = evalPureDeepSpaceS23(exitDir, timeSec, clamp(basePixAng * lensStretch, basePixAng, 0.12), seed, envVariant, spEmit);
        if (abs(obsDopplerG - 1.0) > 0.02) {
            spCol = mix(spCol, stDopplerSpectralShift3Band(spCol, obsDopplerG), 0.42);
        }
        float aaW = max(1.15 * dbPixel, 0.014 * rs);
        float edgeAA = enteredLens ? (1.0 - smoothstep(bcShadow - 0.15 * aaW, bcShadow + aaW, impactB)) : 0.0;
        float vis = (1.0 - edgeAA * 0.96) * (0.12 + 0.88 * diskTrans);
        bgCol = spCol * vis;
        bgEmit = spEmit * vis;
    }

    // fwidth(b) 通量守恒双层极细光子亚环（5B 贴光子球掠飞时增强锋芒清晰度，严格无紫偏！）
    vec3 photonRingEmit = vec3(0.0);
    if (enteredLens) {
        float dwellGate = smoothstep(2.35 * rs, 1.54 * rs, minRadiusVisited) + smoothstep(1.45, 2.70, totalPhiTurned) * 0.65;
        vec3 toCenter = -relCam;
        vec3 rOffset = rdRaw * dot(toCenter, rdRaw) - toCenter;
        vec3 sideVec = normalize(cross(ringNormal, normalize(toCenter + vec3(1.0e-4))));
        float asymSign = dot(normalize(rOffset + vec3(1.0e-4)), sideVec);
        float dopplerAsym = mix(0.56, 1.94, stSaturate(0.5 + 0.5 * asymSign));

        float nearBoost = mix(1.0, 1.32, smoothstep(6.2, 2.4, camDist));
        float prGlow = stPhotonRingFluxConserved(impactB, dbPixel, rs, dwellGate, dopplerAsym) * frontDiskTrans * frontDiskTrans * nearBoost;
        if (prGlow > 0.002) {
            vec3 bbRing = stSampleBlackbodyLut(Sampler1, mix(8200.0, 26000.0, stSaturate(0.5 + 0.5 * asymSign)));
            vec3 pureCyanRim = mix(vec3(0.14, 0.88, 1.00), vec3(0.96, 0.99, 1.00), stSaturate(0.5 + 0.5 * asymSign));
            photonRingEmit = mix(bbRing, pureCyanRim, 0.22) * (prGlow * energy * 0.66);
            if (prGlow > 0.08) {
                bestHitT = min(bestHitT, max(0.25, camDist - rs * 1.8));
            }
        }
    }

    // 外置瑞士天文星盘级双层超细刻度环（延续 Act IV 浑天圣殿视觉血脉，近距离俯冲零错位）
    vec3 astroRingCol;
    vec3 astroRingEmit;
    evalAstroScaleRings(
        relCam, rayDir, ringNormal, ringU, ringV, BhAxis.w,
        ringUnlock, timeSec, basePixAng, captured, bestHitT, diskTrans, envVariant,
        astroRingCol, astroRingEmit
    );

    // 紧致圆柱 24 步双股螺旋 MHD 相对论双极喷流（丝滑零颗粒、严保事件视界中心绝对纯粹！）
    vec3 jetCol;
    vec3 jetEmit;
    evalDiveBipolarJet(
        relCam, rayDir, ringNormal, ringU, ringV,
        jetSurge * (0.45 + 0.55 * bhAwaken), bhDive, timeSec, bn.b,
        captured, bestHitT, envVariant,
        jetCol, jetEmit
    );

    // 5B 俯冲高速掠过感：严格限制在画面最外缘（sr > 0.44），绝对不污染中心事件视界与吸积盘！
    vec3 diveStreaks = vec3(0.0);
    if (bhDive > 0.36 && !captured) {
        vec2 sc = (texCoord - 0.5) * vec2(max(CamUp.w, 1.0), 1.0);
        float sr = length(sc);
        float sang = stSafeAtan(sc.y, sc.x);
        float dCore, dTail, dHash;
        evalStarStreakLayer(sang, sr, log(max(sr, 0.08)), timeSec * 4.4, 112.0, 2.25, 57.1 + seed * 19.0, 270.0, 1.42, dCore, dTail, dHash);
        float diveMask = smoothstep(0.36, 0.94, bhDive) * smoothstep(0.42, 0.82, sr);
        vec3 sTint = mix(vec3(0.16, 0.90, 1.00), vec3(0.96, 0.99, 1.00), dHash);
        diveStreaks = sTint * ((dTail * 0.48 + dCore * 2.15) * diveMask);
    }

    outBhCol = bgCol + diskMainCol + photonRingEmit * 0.60 + astroRingCol + jetCol + diveStreaks * 0.70;
    outBhEmit = bgEmit + diskSymEmit + photonRingEmit * 1.05 + astroRingEmit + jetEmit + diveStreaks * 1.05;
}

void main() {
    vec2 uv = texCoord;
    float opacity = stSaturate(CinematicState.x);

    // ── 一致控制流顶层求取全部屏幕导数（100% 遵守 OpenGL 3.2 / GLSL 150 无 UB 红线） ──
    float tanHalfFov = max(CamRight.w, 0.22);
    float aspect = max(CamUp.w, 0.50);
    vec2 ndc = uv * 2.0 - 1.0;

    vec3 fwd = normalize(CamForward.xyz);
    vec3 right = normalize(CamRight.xyz);
    vec3 up = normalize(CamUp.xyz);
    vec3 rd = normalize(fwd + right * (ndc.x * aspect * tanHalfFov) + up * (ndc.y * tanHalfFov));

    float rawImpactB = length(cross(BhPose.xyz, rd));
    float dbPixel = max(fwidth(rawImpactB), 1.0e-4);
    float basePixAng = clamp(max(length(dFdx(rd)), length(dFdy(rd))), 0.0005, 0.04);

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

    vec3 bCol;
    vec3 bEmit;
    evalCinematicBlackHole(
        rd, dbPixel, basePixAng, bn, timeSec, seed, bladePhase, envVariant,
        bCol, bEmit
    );

    vec3 exposedCol = max(stSanitize(bCol), vec3(0.0)) * vExposure;
    vec3 exposedEmit = max(stSanitize(bEmit), vec3(0.0)) * mix(1.0, vExposure, 0.60);

    vec2 vigP = uv - 0.5;
    float vig = 1.0 - smoothstep(0.32, 0.90, dot(vigP, vigP) * 1.32) * 0.24;
    exposedCol *= vig;

    // Mode 1: Act IV 浑天圣殿 → Act V 卡冈图雅黑洞同心引力向心拉拽溶解
    float prevBlend = stSaturate(CinematicBlend.y);
    if (CinematicBlend.x > 0.5 && CinematicBlend.x < 1.5 && prevBlend > 0.002) {
        vec2 toC = uv - vec2(0.5);
        float pullAmt = (1.0 - prevBlend) * 0.045;
        vec2 sUv = clamp(uv + toC * pullAmt, vec2(0.001), vec2(0.999));
        vec3 pCol = max(stSanitize(textureLod(Sampler3, sUv, 0.0).rgb), vec3(0.0));
        vec3 pEmit = (FrameMeta.z > 0.5) ? max(stSanitize(textureLod(PrevSceneEmit, sUv, 0.0).rgb), vec3(0.0)) : vec3(0.0);
        float transDip = sin(prevBlend * ST_PI);
        float dRing = (length(toC) - 0.16) / 0.018;
        vec3 seamGlow = mix(vec3(0.14, 0.88, 1.00), vec3(0.97, 0.99, 1.00), 0.72) * (exp(-(dRing * dRing)) * transDip * 0.52);
        exposedCol = mix(exposedCol, pCol, prevBlend) + seamGlow;
        exposedEmit = mix(exposedEmit, pEmit, prevBlend) + seamGlow * 1.15;
    }

    float handoffFlash = stSaturate(CinematicBlend.w);
    if (handoffFlash > 0.002) {
        float cGlow = exp(-dot(vigP, vigP) * 5.2);
        vec3 fCol = mix(vec3(0.24, 0.88, 1.00), vec3(0.96, 0.99, 1.00), cGlow) * (handoffFlash * (0.28 + 0.65 * cGlow));
        exposedCol += fCol;
        exposedEmit += fCol * 1.15;
    }

    // Mode 2: Act V 黑洞喷流俯冲 → 实时 Minecraft 天穹黑洞回场天鹅绒平滑交接
    if (CinematicBlend.x > 1.5 && opacity < 0.999) {
        vec3 worldCol = max(stSanitize(textureLod(Sampler3, uv, 0.0).rgb), vec3(0.0));
        vec3 worldEmit = (FrameMeta.z > 0.5) ? max(stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb), vec3(0.0)) : vec3(0.0);
        float velvetDip = sin(opacity * ST_PI) * 0.44;
        float wLuma = stLuma(worldCol);
        float hiProtect = smoothstep(0.38, 1.35, wLuma);
        vec3 blendedWorld = worldCol * mix(1.0 - velvetDip, 1.0 - velvetDip * 0.18, hiProtect);
        exposedCol = mix(blendedWorld, exposedCol, opacity);
        exposedEmit = mix(worldEmit * (1.0 - velvetDip * 0.25), exposedEmit, opacity);
    }

    outColor = vec4(max(stSanitize(exposedCol), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(exposedEmit), vec3(0.0)), 1.0);
}
