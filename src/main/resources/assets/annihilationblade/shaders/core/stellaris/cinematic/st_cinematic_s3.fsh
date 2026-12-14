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
uniform vec4 BhPose;         // xyz=虚拟相机相对黑洞中心位置, w=bhBirthProg(0..1 黑洞物理创生进度)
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
    float birthProg = stSaturate(BhPose.w);

    // ── Step 9.6f：广义相对论准正规模振铃破壳 (Quasinormal Mode Ringdown) ──
    // birthProg = 0 时 rs = 0.034 (b_c ≈ 0.088 像素级对齐 4D 吞光黑核！)，随后 0.18s 轰然胀开微超调再阻尼锁死至 0.285！
    float ringdown = 1.0 - exp(-10.5 * birthProg) * cos(15.5 * birthProg);
    float rs = 0.285 * clamp(0.12 + 0.88 * ringdown, 0.12, 1.10);
    float innerR = rs * 2.12;  // 顺行 Kerr 逼近 ISCO，贴紧动态光子球零断层
    float outerR = 3.55;       // 完整稳态卡冈图雅吸积盘外径（内部由 birthProg 螺旋展开）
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

    // 诞生前 0.25s 施加轻微能量过冲，随后沉稳进入宏伟卡冈图雅基态
    float birthPop = exp(-pow((birthProg - 0.12) / 0.10, 2.0)) * smoothstep(0.0, 0.04, birthProg);
    float energy = (0.68 + 0.82 * bhAwaken + 0.36 * bhDive + 0.38 * birthPop);

    // ── 3D 球形引力波时空激波环 (Transparent Quadrupole Gravitational Wavefront, birthProg: 0.00..0.48) ──
    // Kerr 黑洞 l=2,m=2 准正规模四极椭圆曲率波：90% 透明时空弯折 + 棱镜色散 + 焦散放大，绝无玻璃球硬边或塑料环！
    float gwTime = stSaturate(birthProg / 0.48);
    float gwStrength = smoothstep(0.008, 0.055, birthProg) * (1.0 - smoothstep(0.28, 0.48, birthProg));
    float gwImpactR = mix(0.14, camDist * 1.68, stSafePow(gwTime, 1.08));
    vec3 toCenterDir = -relCam / camDist;
    float cosToCenter = dot(rdRaw, toCenterDir);
    vec3 perpGw = rdRaw - toCenterDir * cosToCenter;
    float sinToCenter = length(perpGw);
    vec3 tangGw = (sinToCenter > 1.0e-5) ? (perpGw / sinToCenter) : vec3(1.0, 0.0, 0.0);
    float rawImpactGw = camDist * sinToCenter;
    float gwAzim = stSafeAtan(dot(tangGw, ringV), dot(tangGw, ringU));
    float gwQuad = 0.72 + 0.28 * cos(gwAzim * 2.0 - 0.65); // 真实引力波 h+ 四极偏振幅度调制
    float gwRadiusLocal = gwImpactR * (1.0 + 0.055 * cos(gwAzim * 2.0 - 0.55) + 0.024 * sin(gwAzim * 3.0 + 0.45));
    float gwBandW = max(mix(0.18, 0.94, gwTime), dbPixel * 4.5);
    float gwSigned = (rawImpactGw - gwRadiusLocal) / gwBandW;
    float gwEnv = (cosToCenter > 0.05 && gwStrength > 0.003)
        ? exp(-(gwSigned * gwSigned) * 1.05) * gwStrength * gwQuad : 0.0;
    // 强双极四极时空偏折（波前外侧向外推弯、尾迹向内凹陷，将背后银河恒星狠狠拉成透明爱因斯坦弧！）
    float gwDeflAngle = (-gwSigned) * gwEnv * mix(0.48, 0.24, gwTime);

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
        int diskSubBudget = clamp(int(FrameMeta.w + 0.5), 12, 20);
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
                    const int C_SUBS = 8;
                    vec3 pStep0 = unitFromBh * rHi;
                    for (int cs = 1; cs <= C_SUBS; cs++) {
                        float rNext = mix(rHi, rLo, float(cs) / float(C_SUBS));
                        vec3 pStep1 = unitFromBh * rNext;
                        integrateCineDiskSegmentV2(
                            pStep0, pStep1, rayDir, ringU, ringV, ringNormal,
                            rs, innerR, outerR, energy, timeSec, birthProg, envVariant, bn.g, diskSubBudget, true,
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
            float firstJitter = 0.94 + 0.12 * bn.r;
            bool ended = false;
            int stepsDone = 0;

            for (int step = 0; step < 112; step++) {
                if (step >= cfgSteps) {
                    break;
                }
                stepsDone++;
                // 吸积盘区内自动加密 Binet 径向步长 ~2.2×，根治前景低掠射沙砾噪点与灯芯绒步进波纹！
                float inDiskZone = smoothstep(1.0 / (outerR * 1.40), 1.0 / (outerR * 1.05), u);
                float duCoeff = mix(0.28, 0.13, inDiskZone);
                float duFloor = mix(0.036, 0.016, inDiskZone) / rs;
                float duLimit = (duCoeff * max(u, 1.0 / lensR) + duFloor) / max(abs(du), 1.0e-4);
                float minDphi = mix(0.012, 0.0028, inDiskZone);
                float dphi = min(stBinetAdaptiveDphi(u, rs, baseDphi), max(minDphi, duLimit)) * (step == 0 ? firstJitter : 1.0);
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
                        rs, innerR, outerR, energy, timeSec, birthProg, envVariant, bn.g, diskSubBudget, true,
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
                    rs, innerR, outerR, energy, timeSec, birthProg, envVariant, bn.g, diskSubBudget, inwardLeg,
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

    // ── 1. 4K 实拍银河全景引力透镜弯折 × 3D 引力波时空激波环剪切 × Universe-β 赤红余晖退火 ──
    vec3 bgCol = vec3(0.0);
    vec3 bgEmit = vec3(0.0);
    float bcShadow = 2.59807621 * rs;
    float shadowMask = 1.0; // 1 = 非视界阴影可透光, 0 = 绝对漆黑视界阴影
    if (!captured) {
        // 对逃逸背景射线施加 3D 引力波四极剪切折射（波前扫过整片银河时将背后恒星狠狠推弯再弹回！）
        vec3 gwExitDir = exitDir;
        if (abs(gwDeflAngle) > 1.0e-4) {
            gwExitDir = normalize(exitDir * cos(gwDeflAngle) + tangGw * sin(gwDeflAngle));
        }
        float lensStretch = 1.0 + totalPhiTurned * 0.65 + gwEnv * 4.8;
        vec3 spEmit = vec3(0.0);
        vec3 spCol = stSampleRealMilkyWaySky(Sampler4, Sampler1, gwExitDir, clamp(basePixAng * lensStretch, basePixAng, 0.12), timeSec, seed, envVariant, spEmit);

        // 引力波激波锋面物理 RGB 棱镜色散 + 焦散星光放大（透明曲率波横扫星空的高级物理视觉！）
        if (gwEnv > 0.04) {
            vec3 dumR, dumB;
            float dispAng = 0.022 * gwEnv;
            vec3 dirR = normalize(gwExitDir + tangGw * dispAng);
            vec3 dirB = normalize(gwExitDir - tangGw * dispAng);
            vec3 cR = stSampleRealMilkyWaySky(Sampler4, Sampler1, dirR, clamp(basePixAng * lensStretch * 1.12, basePixAng, 0.12), timeSec, seed, envVariant, dumR);
            vec3 cB = stSampleRealMilkyWaySky(Sampler4, Sampler1, dirB, clamp(basePixAng * lensStretch * 1.12, basePixAng, 0.12), timeSec, seed, envVariant, dumB);
            spCol = mix(spCol, vec3(cR.r * 1.15, spCol.g, cB.b * 1.18), stSaturate(gwEnv * 0.78));
            float gwCaustic = exp(-pow((gwSigned + 0.15) / 0.48, 2.0)) * gwEnv;
            float bgLumaRaw = stLuma(spCol);
            spCol *= (1.0 + gwCaustic * (0.85 + 1.45 * smoothstep(0.02, 0.35, bgLumaRaw)));
        }

        // 远景右侧添一抹极淡哈勃红外马头星云余晖，拉升太空胶片纵深
        float hhDot = dot(gwExitDir, normalize(vec3(-0.52, 0.24, -0.82)));
        if (hhDot > 0.60) {
            vec3 hR, hU;
            stSafeOrthoBasis(normalize(vec3(-0.52, 0.24, -0.82)), hR, hU);
            vec2 hUv = vec2(dot(gwExitDir, hR), dot(gwExitDir, hU)) * 1.35 + 0.5;
            if (hUv.x > 0.01 && hUv.x < 0.99 && hUv.y > 0.01 && hUv.y < 0.99) {
                float hf = (1.0 - smoothstep(0.28, 0.50, length(hUv - 0.5))) * 0.30;
                vec3 hhLin = stSrgbToLinear(stSaturate3(stSanitize(textureLod(Sampler5, hUv, 1.4).rgb)));
                spCol += pow(max(hhLin, vec3(0.0)), vec3(1.22)) * hf;
            }
        }
        // 死去异宇宙 (Universe-β) 赤红余晖退火：刚诞生前 ~0.9s 背景星河残存血红熔金余烬，随引力波远去沉入极夜冷空！
        float betaAfterglow = (1.0 - smoothstep(0.14, 0.68, birthProg)) * smoothstep(0.012, 0.10, birthProg);
        if (betaAfterglow > 0.005 && envVariant != 3) {
            float mwL = stLuma(spCol);
            vec3 crimsonWash = vec3(1.55, 0.24, 0.06) * (mwL * 1.48 + 0.006);
            spCol = mix(spCol, spCol * vec3(1.40, 0.54, 0.30) + crimsonWash * 0.44, betaAfterglow * 0.74);
        }
        if (abs(obsDopplerG - 1.0) > 0.02) {
            spCol = mix(spCol, stRelativisticDopplerRgb(spCol, obsDopplerG), 0.42);
        }
        // 第 0 帧承接 4D 吞光绝对死寂（0.012）；随后外围深空先以 0.20 幽暗星辰铺底，透明四极引力波所过之处将其推弯点燃至 1.0（绝不显玻璃球硬边！）
        float preWaveCosmos = mix(0.012, 0.22, smoothstep(0.020, 0.095, birthProg));
        float skyAmbientWake = smoothstep(0.14, 0.42, birthProg);
        float gwBehindMask = smoothstep(gwRadiusLocal + gwBandW * 1.45, gwRadiusLocal - gwBandW * 1.15, rawImpactGw);
        float wakeVis = mix(preWaveCosmos, 1.0, max(skyAmbientWake, gwBehindMask * smoothstep(0.010, 0.060, birthProg)));

        float aaW = max(1.15 * dbPixel, 0.014 * rs);
        float edgeAA = enteredLens ? (1.0 - smoothstep(bcShadow - 0.15 * aaW, bcShadow + aaW, impactB)) : 0.0;
        float vis = (1.0 - edgeAA * 0.96) * (0.04 + 0.96 * diskTrans) * 0.44 * wakeVis;
        bgCol = spCol * vis;
        bgEmit = spEmit * (vis * 0.70);
        shadowMask = 1.0 - edgeAA;
    } else {
        shadowMask = 0.0;
    }

    // ── 1B. 引力波锋面极克制异步碎裂电离薄纱（10% 细丝点缀，绝不画粗亮青呼啦圈！） ──
    vec3 gwCol = vec3(0.0);
    vec3 gwEmit = vec3(0.0);
    if (gwEnv > 0.008 && !captured) {
        float nGwA = textureLod(Noise3D, vec3(cos(gwAzim) * 2.2, sin(gwAzim) * 2.2, gwTime * 2.4 - timeSec * 0.35), 0.0).r;
        float nGwB = textureLod(Noise3D, vec3(cos(gwAzim) * 5.2 + 0.37, sin(gwAzim) * 5.2 - 0.19, gwTime * 4.2 + 0.5), 0.0).g;
        float wispBreakup = stSafePow(smoothstep(0.28, 0.88, nGwA * 0.58 + nGwB * 0.42), 1.55);
        float razorW = max(dbPixel * 1.35, gwBandW * 0.075);
        float dGwRazor = (rawImpactGw - gwRadiusLocal) / razorW;
        float razorWave = exp(-(dGwRazor * dGwRazor) * 1.45) * (0.12 + 0.88 * wispBreakup);
        // 激波尾迹极淡赤金余烬微雾（承接死去异宇宙被撕碎的真空尘埃）
        float wakeSmear = exp(-pow((rawImpactGw - (gwRadiusLocal - gwBandW * 0.42)) / max(gwBandW * 0.52, 0.05), 2.0))
                        * smoothstep(0.38, 0.88, nGwA) * (1.0 - gwTime * 0.65);
        vec3 gwIce   = vec3(0.18, 0.78, 1.00);
        vec3 gwEmber = (envVariant == 3) ? vec3(0.24, 0.66, 1.00) : vec3(1.18, 0.34, 0.08);
        vec3 gwTint  = mix(gwIce, gwEmber, stSaturate((1.0 - gwTime) * 0.55 + 0.35 * sin(gwAzim * 2.0 + 0.8)));
        float occGw  = 0.14 + 0.86 * diskTrans;
        gwCol  = (gwTint * (razorWave * 0.32) + gwEmber * (wakeSmear * 0.16)) * (gwEnv * occGw);
        gwEmit = gwCol * 0.48;
    }

    // ── 2. 通量守恒双层极细光子亚环（第 0 帧亚像素级继承 4D 吞光非对称微月牙，随后准正规模轰然点亮！） ──
    vec3 photonRingCol = vec3(0.0);
    float prDoppler = 0.0;
    if (enteredLens) {
        float dwellGate = smoothstep(2.38 * rs, 1.54 * rs, minRadiusVisited) + smoothstep(1.42, 2.68, totalPhiTurned) * 0.68;
        vec3 toCenter = -relCam;
        vec3 rOffset = rdRaw * dot(toCenter, rdRaw) - toCenter;
        vec3 sideVec = normalize(cross(ringNormal, normalize(toCenter + vec3(1.0e-4))));
        float asymSign = dot(normalize(rOffset + vec3(1.0e-4)), sideVec);
        float darkSideMin = mix(0.12, 0.48, smoothstep(0.0, 0.065, birthProg));
        float dopplerAsym = mix(darkSideMin, 2.08, stSaturate(0.5 + 0.5 * asymSign));

        float birthRingScale = mix(0.42, 1.0, smoothstep(0.0, 0.065, birthProg));
        float nearBoost = mix(1.0, 1.38, smoothstep(6.2, 2.4, camDist)) * (1.0 + 0.72 * birthPop) * birthRingScale;
        float prGlow = stPhotonRingFluxConserved(impactB, dbPixel, rs, dwellGate, dopplerAsym) * frontDiskTrans * frontDiskTrans * nearBoost;
        if (prGlow > 0.002) {
            vec3 bbRing = stSampleBlackbodyLut(Sampler1, mix(4600.0, 24000.0, stSaturate(0.5 + 0.5 * asymSign)));
            vec3 rimTint = mix(vec3(1.00, 0.80, 0.44), vec3(0.55, 0.92, 1.00), stSaturate(0.5 + 0.5 * asymSign));
            photonRingCol = mix(bbRing, rimTint, 0.25) * (prGlow * energy * 0.88);
            prDoppler = prGlow * max(asymSign, 0.0) * 0.75;
            if (prGlow > 0.08) {
                bestHitT = min(bestHitT, max(0.25, camDist - rs * 1.8));
            }
        }
    }

    // ── 3. 死去异宇宙 (Universe-β) 暖金星骸潮汐带 × 真真空相变切伦科夫残光弧 ──
    vec3 debrisCol, debrisEmit;
    evalUniverseBetaTidalDebris(
        relCam, rayDir, ringNormal, ringU, ringV, BhAxis.w,
        ringUnlock, timeSec, basePixAng, captured, bestHitT, diskTrans, envVariant,
        debrisCol, debrisEmit
    );

    // ── 4. Blandford–Znajek 双极相对论喷流破极贯通 × 马赫弓形激波头 ──
    vec3 jetCol, jetEmit;
    evalDiveBipolarJetV2(
        relCam, rayDir, ringNormal, ringU, ringV,
        jetSurge * (0.48 + 0.52 * bhAwaken), bhDive, birthProg, timeSec, bn.b,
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

    outBhCol = bgCol + gwCol + diskMainCol + photonRingCol + debrisCol + jetCol + diveStreaks;
    outBhEmit = bgEmit + gwEmit + diskBrightEmit + photonRingCol * 0.95 + debrisEmit + jetEmit + diveStreaks * 0.85;
    outDopplerHalo = clamp(diskDoppler + prDoppler, 0.0, 18.0);
    float coreRadiant = stLuma(diskMainCol + photonRingCol + gwCol * 0.65);
    float diskCoreMask = smoothstep(0.60, 2.35, coreRadiant) * (1.0 - smoothstep(2.2, 4.4, impactB));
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
