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
// 星穹电影管线 Step 10.0：Act IV 行星级浑天星穹大圣殿（超高精 SDF Raymarching 终极重铸版）
//   - 彻底告别扁平解析圆柱与塑料漫反射：三层倒角镂空巨构 + 48 组 3D 桁架 + 12 卡钳 + 36 散热百叶 + 6 聚焦电磁爪；
//   - 32 步银河主光软自阴影 + 20 步奇点点光阴影 + 5 步 SDF AO + 1-Bounce 金属自反射 + 3072×1536 实拍银河 IBL；
//   - 7 座 3D 八面体星穹蓝宝石棱镜 + 24fps 阶梯高压电弧 + 穿隙体积光遮挡掩码 (outColor.a)；
//   - 严格纯线性 HDR 契约：outColor = 完整线性 HDR + 透光掩码，outEmit = 超高能核心。
// =================================================================================================

uniform sampler2D Sampler0;      // 64×64 Void-and-Cluster 蓝噪声
uniform sampler2D Sampler1;      // 256×1 物理黑体 LUT
uniform sampler2D Sampler2;      // 3072×1536 实拍 360° 银河全景 (milky_way_pano.jpg)
uniform sampler2D Sampler3;      // 过渡源颜色（S2→Sanctum 阶段）
uniform sampler2D Sampler4;      // JWST 船底座宇宙悬崖（远景极淡宇宙光幕氛围层）
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 体积噪声（金属拉丝微法线与装甲质感）
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 过渡源自发光累积

uniform vec2 OutSize;
uniform vec4 FrameMeta;      // x=frameIdx, y=unused, z=hasPrevEmit(>0.5), w=unused
uniform vec4 CamRight;       // xyz=虚拟相机右基, w=tanHalfFov
uniform vec4 CamUp;          // xyz=虚拟相机上基, w=aspect
uniform vec4 CamForward;     // xyz=虚拟相机前基, w=totalProgress(0..1)
uniform vec4 CinematicState; // x=opacity(0..1), y=envVariant(0..3), z=seed01, w=timeSec
uniform vec4 CinematicBlend; // x=blendMode(0=独立, 1=S2→Sanctum溶解), y=prevBlend(0..1), z=unused, w=handoffFlash(0..1)
uniform vec4 SanctumPose;    // xyz=虚拟相机相对圣殿中心坐标, w=scale(1.0)
uniform vec4 SanctumAxis;    // xyz=圣殿主轴(归一化), w=sanctumImplosion(0..1 内爆吸光张力)
uniform vec4 SanctumMeta;    // x=lockProg(0..1), y=tearProg(0..1), z=lockPulse(0..1), w=laserPower(0..1)
uniform vec4 SanctumAngles;  // x=spinOuter, y=spinMid, z=spinInner, w=tiltSpread(1..0)
uniform vec4 RingSitesA;     // 星座 0..3 角位(rad)
uniform vec4 RingSitesB;     // xyz=星座 4..6 角位(rad), w=anchorOrbitSpin

in vec2 texCoord;
flat in float vExposure;

#moj_import <annihilationblade:st_cinematic_s2_warp.glsl>
#moj_import <annihilationblade:st_cinematic_sanctum_lib.glsl>

void main() {
    vec2 uv = texCoord;
    float opacity = stSaturate(CinematicState.x);

    // 一致控制流顶层求导（遵守 OpenGL 3.2 Core 红线）
    float tanHalfFov = max(CamRight.w, 0.20);
    float aspect = max(CamUp.w, 0.50);
    vec2 ndc = uv * 2.0 - 1.0;

    vec3 fwd = normalize(CamForward.xyz);
    vec3 right = normalize(CamRight.xyz);
    vec3 up = normalize(CamUp.xyz);
    vec3 rd = normalize(fwd + right * (ndc.x * aspect * tanHalfFov) + up * (ndc.y * tanHalfFov));

    float angFoot = max(length(dFdx(rd)) + length(dFdy(rd)), 0.00055);

    if (opacity <= 0.002) {
        outColor = stSanitize4(textureLod(Sampler3, uv, 0.0));
        outEmit = (FrameMeta.z > 0.5) ? stSanitize4(textureLod(PrevSceneEmit, uv, 0.0)) : vec4(0.0);
        return;
    }

    int envVariant = int(CinematicState.y + 0.5);
    float seed = CinematicState.z;
    gTimeSec = CinematicState.w;
    gLockProg = stSaturate(SanctumMeta.x);
    gTearProg = stSaturate(SanctumMeta.y);
    gLockPulse = stSaturate(SanctumMeta.z);
    gLaserPower = stSaturate(SanctumMeta.w);
    gImplosion = stSaturate(SanctumAxis.w);
    float tiltSpread = stSaturate(SanctumAngles.w);

    gPrismAngles[0] = RingSitesA.x;
    gPrismAngles[1] = RingSitesA.y;
    gPrismAngles[2] = RingSitesA.z;
    gPrismAngles[3] = RingSitesA.w;
    gPrismAngles[4] = RingSitesB.x;
    gPrismAngles[5] = RingSitesB.y;
    gPrismAngles[6] = RingSitesB.z;
    gAnchorSpin = RingSitesB.w;
    gLiteMode = false;

    vec3 relCam = SanctumPose.xyz;
    gSanN = normalize(length(SanctumAxis.xyz) > 1.0e-4 ? SanctumAxis.xyz : vec3(-0.18, 0.965, 0.19));
    stSafeOrthoBasis(gSanN, gSanU, gSanV);

    // 预计算三层巨构环的局部旋转矩阵
    gRingMat0 = stBuildArmillaryMat(gSanU, gSanV, gSanN, 0.04 * tiltSpread, -0.03 * tiltSpread, SanctumAngles.x);
    gRingMat1 = stBuildArmillaryMat(gSanU, gSanV, gSanN, 0.907 + 0.58 * tiltSpread, 0.14 + 0.42 * tiltSpread, SanctumAngles.y);
    gRingMat2 = stBuildArmillaryMat(gSanU, gSanV, gSanN, -0.838 - 0.62 * tiltSpread, 0.72 - 0.46 * tiltSpread, SanctumAngles.z);

    // ── 1. 包围球剔除 + 稳健球体追踪（最高 112 步，安全因子 0.94 彻底根除布尔倒角掠射黑斑！） ──
    float solidT = 1.0e5;
    float hitMat = 0.0;
    vec2 boundHit = stIntersectSphere(relCam, rd, vec3(0.0), 5.45);
    if (boundHit.y > 0.02) {
        float t = max(boundHit.x, 0.05);
        float tEnd = min(boundHit.y, 26.0);

        for (int i = 0; i < 112; i++) {
            vec3 p = relCam + rd * t;
            vec2 h = mapSanctum(p);
            float d = h.x;
            float eps = 0.00045 + t * 0.00038;
            if (d < eps) {
                solidT = t;
                hitMat = h.y;
                break;
            }
            t += max(d * 0.94, 0.0012);
            if (t > tEnd) {
                break;
            }
        }
    }

    // ── 2. 中央史瓦西奇点胚胎核与爱因斯坦引力透镜 ──
    float camDist = max(length(relCam), 1.0);
    vec3 toCenterDir = -relCam / camDist;
    vec3 cRight, cUp;
    stSafeOrthoBasis(toCenterDir, cRight, cUp);
    float cosToCenter = max(dot(rd, toCenterDir), 0.12);
    vec2 pCenter = vec2(dot(rd, cRight), dot(rd, cUp)) / cosToCenter;
    float coreShadowWorldR = mix(0.0, 0.78, stSafePow(gTearProg, 1.15));

    vec2 coreHit = (coreShadowWorldR > 0.02) ? stIntersectSphere(relCam, rd, vec3(0.0), coreShadowWorldR) : vec2(-1.0);
    bool hitCoreInFront = (coreHit.x > 0.08 && coreHit.x < solidT);
    bool behindCore = (coreHit.x > 0.08 && hitMat > 0.5 && solidT > coreHit.x);
    float effectiveSolidT = hitCoreInFront ? coreHit.x : solidT;

    // 引力透镜偏折背景 3072×1536 实拍银河
    float thetaE = mix(0.0, 0.155, stSafePow(gTearProg, 1.02));
    vec3 bgRd = rd;
    if (thetaE > 0.004) {
        vec2 pLensed = stPointMassLens(pCenter, thetaE);
        bgRd = normalize(toCenterDir + cRight * pLensed.x + cUp * pLensed.y);
    }

    vec3 baseCol = vec3(0.0);
    vec3 baseEmit = vec3(0.0);
    float godRayMask = 1.0;

    if (hitMat > 0.5 && !behindCore) {
        // 实体超高精硬表面金属环 / 3D 棱镜塔着色
        vec3 hitP = relCam + rd * solidT;
        vec3 n = calcSanctumNormal(hitP, solidT);
        shadeSanctumHit(hitP, n, rd, hitMat, solidT, envVariant, Sampler2, baseCol, baseEmit, godRayMask);
    } else if (!hitCoreInFront && !behindCore) {
        // 3072×1536 NASA/Hubble/Spitzer 实拍深空银河 + 3 层精锐黑体星场
        vec3 skyEmit = vec3(0.0);
        baseCol = stSampleRealMilkyWaySky(Sampler2, Sampler1, bgRd, angFoot * (1.0 + 0.55 * gTearProg), gTimeSec, seed, envVariant, skyEmit);
        // 远景右侧低空叠加一层极隐约的 JWST 船底座暖金光幕余晖，衬托金属剪影与纵深层次
        float nebDot = dot(bgRd, normalize(vec3(0.55, -0.18, -0.82)));
        if (nebDot > 0.55) {
            vec3 nR, nU;
            stSafeOrthoBasis(normalize(vec3(0.55, -0.18, -0.82)), nR, nU);
            vec2 nUv = vec2(dot(bgRd, nR), dot(bgRd, nU)) * 1.15 + 0.5;
            if (nUv.x > 0.01 && nUv.x < 0.99 && nUv.y > 0.01 && nUv.y < 0.99) {
                float eFade = (1.0 - smoothstep(0.32, 0.50, length(nUv - 0.5))) * 0.34;
                vec3 nebLin = stSrgbToLinear(stSaturate3(stSanitize(textureLod(Sampler4, nUv, 1.5).rgb)));
                baseCol += pow(max(nebLin, vec3(0.0)), vec3(1.22)) * eFade;
            }
        }
        // 适度压深背景天幕亮度（0.56×），令金属圣殿高光、自阴影与穿隙体积光成为绝对主角！
        float bgHush = (1.0 - 0.58 * gImplosion) * 0.56;
        baseCol *= bgHush;
        baseEmit = skyEmit * (0.62 * bgHush);
        // 仅中心奇点周边放行强穿隙体积光，避免外围背景星云与激光条纹产生生硬放射条带
        godRayMask = smoothstep(0.68, 0.06, length(pCenter)) * 0.92 + 0.08;
    } else {
        // 纯黑视界胚胎阴影核心：完全遮蔽穿隙光束
        godRayMask = 0.0;
    }

    // ── 3. 中央汇聚引燃星核、内爆白炽针尖、双层刀锋爱因斯坦环 ──
    float frontOcclude = (hitMat > 0.5 && !behindCore && solidT < camDist) ? 0.0 : 1.0;
    vec3 cyanCore = (envVariant == 3) ? vec3(0.32, 0.94, 1.00) : vec3(0.12, 0.90, 1.00);
    vec3 goldCore = (envVariant == 3) ? vec3(0.76, 0.94, 1.00) : ((envVariant == 2) ? vec3(1.00, 0.62, 0.20) : vec3(1.00, 0.80, 0.36));
    vec3 starWhite = vec3(0.98, 0.99, 1.00);

    if (frontOcclude > 0.5) {
        float impactR = length(cross(relCam, rd));

        // 引燃聚能尖核 + 内爆压缩至针尖（越临近奇点诞生的那一拍越锋利炽烈！）
        float sparkLife = smoothstep(0.04, 0.42, gLaserPower + gImplosion) * (1.0 - smoothstep(0.28, 0.82, gTearProg));
        if (sparkLife > 0.004) {
            float pinch = mix(22.0, 95.0, gImplosion);
            float sparkCore = exp(-impactR * impactR * pinch);
            float sparkHalo = exp(-impactR * mix(3.4, 7.5, gImplosion)) * 0.42;
            float anamorphicBar = exp(-abs(pCenter.y) * mix(90.0, 155.0, gImplosion) - abs(pCenter.x) * mix(3.8, 1.4, gImplosion));
            vec3 sRgb = mix(cyanCore, starWhite, stSaturate(0.62 + 0.34 * gImplosion))
                      * ((sparkCore * (3.2 + 5.5 * gImplosion) + sparkHalo + anamorphicBar * (1.45 + 2.8 * gImplosion)) * sparkLife);
            baseCol += sRgb;
            baseEmit += sRgb * 0.95;
            godRayMask = max(godRayMask, stSaturate(sparkCore + sparkHalo));
        }

        // 奇点撕裂期：刀锋级爱因斯坦双环 + 初生不对称吸积漩涡
        if (gTearProg > 0.02) {
            float shadowR = max(coreShadowWorldR, 0.04);
            float dRing1 = (impactR - shadowR * 1.04) / max(0.022, angFoot * camDist * 1.25);
            float ring1 = exp(-(dRing1 * dRing1)) * smoothstep(0.02, 0.35, gTearProg);
            float dRing2 = (impactR - shadowR * 1.32) / max(0.052, angFoot * camDist * 2.1);
            float ring2 = exp(-(dRing2 * dRing2)) * smoothstep(0.16, 0.78, gTearProg);

            float pAng = stSafeAtan(pCenter.y, pCenter.x);
            float swirl = 0.55 + 0.45 * sin(pAng * 3.0 - gTimeSec * 5.8 + impactR * 4.5);
            float asym = mix(0.58, 1.65, 0.5 + 0.5 * cos(pAng + 0.35));

            vec3 rCol = mix(cyanCore, starWhite, 0.72) * (ring1 * 2.85 * asym)
                      + mix(cyanCore, goldCore, 0.38 + 0.28 * (1.0 - asym * 0.5)) * (ring2 * 1.05 * swirl);
            baseCol += rCol;
            baseEmit += rCol * 0.95;
            godRayMask = max(godRayMask, stSaturate(ring1 + ring2 * 0.6));
        }
    }

    // ── 4. 锁定瞬间正交校准冲击波环 ──
    if (gLockPulse > 0.005) {
        float denomPl = dot(rd, gSanN);
        if (abs(denomPl) > 1.0e-4) {
            float tPl = -dot(relCam, gSanN) / denomPl;
            if (tPl > 0.15 && tPl < effectiveSolidT) {
                vec3 pPl = relCam + rd * tPl;
                float rPl = length(pPl);
                float waveR = mix(2.05, 5.40, 1.0 - gLockPulse);
                float dW = (rPl - waveR) / 0.082;
                float wGlow = exp(-(dW * dW)) * gLockPulse;
                vec3 wCol = mix(cyanCore, starWhite, 0.70) * (wGlow * 1.85);
                baseCol += wCol;
                baseEmit += wCol * 0.92;
            }
        }
    }

    // ── 5. 7 道准直激光 + 6 组 24fps 跳跃电弧（严格被实体金属环深度遮挡！） ──
    vec3 fxCol, fxEmit;
    evalSanctumBeamsAndArcs(relCam, rd, effectiveSolidT, coreShadowWorldR, envVariant, fxCol, fxEmit);
    baseCol += fxCol;
    baseEmit += fxEmit;

    // ── 6. S2 → Act IV 短暂溶解过渡（仅在极短交叠窗内激活） ──
    float prevBlend = stSaturate(CinematicBlend.y);
    if (CinematicBlend.x > 0.5 && CinematicBlend.x < 1.5 && prevBlend > 0.002) {
        vec2 toC = uv - vec2(0.5);
        vec2 sUv = clamp(uv - toC * (1.0 - prevBlend) * 0.035, vec2(0.001), vec2(0.999));
        vec3 pCol = max(stSanitize(textureLod(Sampler3, sUv, 0.0).rgb), vec3(0.0));
        vec3 pEmit = (FrameMeta.z > 0.5) ? max(stSanitize(textureLod(PrevSceneEmit, sUv, 0.0).rgb), vec3(0.0)) : vec3(0.0);
        baseCol = mix(baseCol, pCol, prevBlend);
        baseEmit = mix(baseEmit, pEmit, prevBlend);
    }

    vec3 exposedCol = max(stSanitize(baseCol), vec3(0.0)) * vExposure;
    vec3 exposedEmit = max(stSanitize(baseEmit), vec3(0.0)) * mix(1.0, vExposure, 0.55);

    // 纯线性 HDR 契约：outColor.a = 穿隙体积光透光掩码（0=巨构遮挡, 1=天空/光源），outEmit.a = 0
    outColor = vec4(exposedCol, stSaturate(godRayMask));
    outEmit = vec4(exposedEmit, 0.0);
}
