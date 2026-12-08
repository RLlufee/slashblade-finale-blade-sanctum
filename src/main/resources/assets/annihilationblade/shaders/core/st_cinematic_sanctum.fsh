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
// 星穹引擎 Step 9.6：Act IV 行星级深空浑天星穹大圣殿（独立全屏着色器）
//   - 三层行星级正交浑天仪立体金属环（外黄道星银双轨 / 中赤道黑曜切伦科夫 / 内子午星金圣环）；
//   - 7 枚 SevenStarPattern 蓝宝石八面体星穹棱镜依次激活，向圣殿中心射出 7 道准直聚焦激光；
//   - 中央空间撕裂为爱因斯坦双环史瓦西奇点胚胎核，同心无缝交棒给 Act V 卡冈图雅超级黑洞；
//   - 严格纯深空蓝青星白星金色板（0% 粉紫），4 维度显著视觉变体。
// =================================================================================================

uniform sampler2D Sampler0;      // 64×64 Void-and-Cluster 蓝噪声
uniform sampler2D Sampler1;      // 256×1 物理黑体 LUT
uniform sampler2D Sampler3;      // 过渡源颜色（S2→Sanctum 阶段为 S2 输出）
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 体积噪声
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 过渡源自发光累积

uniform vec2 OutSize;
uniform vec4 FrameMeta;      // x=frameIdx, y=unused, z=hasPrevEmit(>0.5), w=unused
uniform vec4 CamRight;       // xyz=虚拟相机右基, w=tanHalfFov
uniform vec4 CamUp;          // xyz=虚拟相机上基, w=aspect
uniform vec4 CamForward;     // xyz=虚拟相机前基, w=totalProgress(0..1)
uniform vec4 CinematicState; // x=opacity(0..1), y=envVariant(0..3), z=seed01, w=timeSec
uniform vec4 CinematicBlend; // x=blendMode(0=独立, 1=S2→Sanctum溶解), y=prevBlend(0..1), z=unused, w=handoffFlash(0..1)
uniform vec4 SanctumPose;    // xyz=虚拟相机相对圣殿中心坐标, w=scale(1.0)
uniform vec4 SanctumAxis;    // xyz=圣殿主轴(归一化), w=baseRollRad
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

    // ── 一致控制流顶层求导（遵守 OpenGL 3.2 Core 无 UB 红线） ──
    float tanHalfFov = max(CamRight.w, 0.22);
    float aspect = max(CamUp.w, 0.50);
    vec2 ndc = uv * 2.0 - 1.0;

    vec3 fwd = normalize(CamForward.xyz);
    vec3 right = normalize(CamRight.xyz);
    vec3 up = normalize(CamUp.xyz);
    vec3 rd = normalize(fwd + right * (ndc.x * aspect * tanHalfFov) + up * (ndc.y * tanHalfFov));

    float angFoot = max(length(dFdx(rd)) + length(dFdy(rd)), 0.00075);

    if (opacity <= 0.002) {
        outColor = stSanitize4(textureLod(Sampler3, uv, 0.0));
        outEmit = (FrameMeta.z > 0.5) ? stSanitize4(textureLod(PrevSceneEmit, uv, 0.0)) : vec4(0.0);
        return;
    }

    int envVariant = int(CinematicState.y + 0.5);
    float seed = CinematicState.z;
    float timeSec = CinematicState.w;

    float lockProg = stSaturate(SanctumMeta.x);
    float tearProg = stSaturate(SanctumMeta.y);
    float lockPulse = stSaturate(SanctumMeta.z);
    float laserPower = stSaturate(SanctumMeta.w);
    float tiltSpread = stSaturate(SanctumAngles.w);

    vec3 relCam = SanctumPose.xyz;
    vec3 bN = normalize(length(SanctumAxis.xyz) > 1.0e-4 ? SanctumAxis.xyz : vec3(0.16, 0.96, 0.22));
    vec3 bU;
    vec3 bV;
    stSafeOrthoBasis(bN, bU, bV);

    // ── 1. 构造三层正交行星级浑天仪基底并精确解析求交（按最近命中深度严格排序！） ──
    vec3 rU0, rV0, rN0;
    vec3 rU1, rV1, rN1;
    vec3 rU2, rV2, rN2;
    // 外环稳如磐石（仅极微倾斜呼吸）；中环由高动态大倾角摆动精准锁入 52°；内环反向精准锁入 -48° 正交位
    buildArmillaryBasis(bU, bV, bN, 0.04 * tiltSpread, -0.03 * tiltSpread, SanctumAngles.x, rU0, rV0, rN0);
    buildArmillaryBasis(bU, bV, bN, 0.907 + 0.58 * tiltSpread, 0.14 + 0.42 * tiltSpread, SanctumAngles.y, rU1, rV1, rN1);
    buildArmillaryBasis(bU, bV, bN, -0.838 - 0.62 * tiltSpread, 0.72 - 0.46 * tiltSpread, SanctumAngles.z, rU2, rV2, rN2);

    float solidT = 1.0e5;
    int hitRingId = -1;
    vec3 hitWorldN = vec3(0.0, 1.0, 0.0);
    vec3 hitLocalP = vec3(0.0);
    int hitFace = 0;
    vec3 hitRU = rU0;
    vec3 hitRV = rV0;
    float hitRIn = 4.18;
    float hitROut = 4.78;
    float hitHalfH = 0.115;

    float candT;
    vec3 candN;
    vec3 candLP;
    int candFace;

    // 外黄道双轨星银仪环 (R = 4.18 .. 4.78)
    if (intersectArmillaryRing(relCam, rd, rU0, rV0, rN0, 4.18, 4.78, 0.115, 0, solidT, candT, candN, candLP, candFace)) {
        solidT = candT; hitRingId = 0; hitWorldN = candN; hitLocalP = candLP; hitFace = candFace;
        hitRU = rU0; hitRV = rV0; hitRIn = 4.18; hitROut = 4.78; hitHalfH = 0.115;
    }
    // 中倾斜赤道切伦科夫环 (R = 3.05 .. 3.52)
    if (intersectArmillaryRing(relCam, rd, rU1, rV1, rN1, 3.05, 3.52, 0.095, 1, solidT, candT, candN, candLP, candFace)) {
        solidT = candT; hitRingId = 1; hitWorldN = candN; hitLocalP = candLP; hitFace = candFace;
        hitRU = rU1; hitRV = rV1; hitRIn = 3.05; hitROut = 3.52; hitHalfH = 0.095;
    }
    // 内子午星金圣环 (R = 1.98 .. 2.34)
    if (intersectArmillaryRing(relCam, rd, rU2, rV2, rN2, 1.98, 2.34, 0.085, 2, solidT, candT, candN, candLP, candFace)) {
        solidT = candT; hitRingId = 2; hitWorldN = candN; hitLocalP = candLP; hitFace = candFace;
        hitRU = rU2; hitRV = rV2; hitRIn = 1.98; hitROut = 2.34; hitHalfH = 0.085;
    }

    // ── 2. 中央史瓦西奇点胚胎核与爱因斯坦双环引力透镜（与前方金属环真实前后遮挡！） ──
    float camDist = max(length(relCam), 1.0);
    vec3 toCenterDir = -relCam / camDist;
    vec3 cRight, cUp;
    stSafeOrthoBasis(toCenterDir, cRight, cUp);
    float cosToCenter = max(dot(rd, toCenterDir), 0.12);
    vec2 pCenter = vec2(dot(rd, cRight), dot(rd, cUp)) / cosToCenter;
    float centerAngR = length(pCenter);
    float coreShadowWorldR = mix(0.0, 0.80, stSafePow(tearProg, 1.12));

    vec2 coreHit = (coreShadowWorldR > 0.02) ? stIntersectSphere(relCam, rd, vec3(0.0), coreShadowWorldR) : vec2(-1.0);
    bool hitCoreInFront = (coreHit.x > 0.1 && coreHit.x < solidT);
    bool behindCore = (coreHit.x > 0.1 && hitRingId >= 0 && solidT > coreHit.x);
    float effectiveSolidT = hitCoreInFront ? coreHit.x : solidT;

    // 爱因斯坦双环引力透镜偏折背景银河方向
    float thetaE = mix(0.0, 0.145, stSafePow(tearProg, 1.05));
    vec3 bgRd = rd;
    if (thetaE > 0.004) {
        vec2 pLensed = stPointMassLens(pCenter, thetaE);
        bgRd = normalize(toCenterDir + cRight * pLensed.x + cUp * pLensed.y);
    }

    vec3 baseCol = vec3(0.0);
    vec3 baseEmit = vec3(0.0);

    if (hitRingId >= 0 && !behindCore) {
        // 前景实体浑天仪金属环
        vec3 hitW = relCam + rd * solidT;
        shadeArmillaryRing(
            hitRingId, hitW, hitWorldN, hitLocalP, hitFace, rd,
            hitRU, hitRV, hitRIn, hitROut, hitHalfH, solidT, angFoot,
            lockProg, tearProg, lockPulse, laserPower, timeSec, envVariant,
            baseCol, baseEmit
        );
    } else if (!hitCoreInFront && !behindCore) {
        // 深邃极夜暗尘埃银河 + 爱因斯坦引力透镜弯折背景星海
        vec3 spEmit = vec3(0.0);
        baseCol = evalPureDeepSpaceS23(bgRd, timeSec, angFoot * (1.0 + 0.65 * tearProg), seed, envVariant, spEmit);
        baseEmit = spEmit * 0.82;
    }

    // ── 3. 中央汇聚引燃星核、双层刀锋爱因斯坦光子环与初生吸积丝环 ──
    float frontRingOcclude = (hitRingId >= 0 && !behindCore && solidT < camDist) ? 0.0 : 1.0;
    vec3 cyanCore = (envVariant == 3) ? vec3(0.30, 0.94, 1.00) : vec3(0.10, 0.90, 1.00);
    vec3 goldCore = (envVariant == 3) ? vec3(0.76, 0.94, 1.00) : ((envVariant == 2) ? vec3(1.00, 0.64, 0.22) : vec3(1.00, 0.80, 0.36));
    vec3 starWhite = vec3(0.97, 0.99, 1.00);

    if (frontRingOcclude > 0.5) {
        float impactR = length(cross(relCam, rd));
        // 汇聚引燃初期星白尖核（激光刚合拢、奇点尚未完全张黑洞口时绽放）
        float sparkLife = smoothstep(0.05, 0.45, laserPower) * (1.0 - smoothstep(0.18, 0.72, tearProg));
        if (sparkLife > 0.004) {
            float sparkCore = exp(-impactR * impactR * 22.0);
            float anamorphicBar = exp(-abs(pCenter.y) * 92.0 - abs(pCenter.x) * 3.8);
            vec3 sRgb = mix(cyanCore, starWhite, 0.72) * ((sparkCore * 2.25 + anamorphicBar * 1.10) * sparkLife);
            baseCol += sRgb * 0.80;
            baseEmit += sRgb * 1.32;
        }

        // 奇点撕裂期：双层刀锋级爱因斯坦光子环 + 初生旋转吸积磁丝
        if (tearProg > 0.02) {
            float shadowR = max(coreShadowWorldR, 0.04);
            float dRing1 = (impactR - shadowR * 1.04) / max(0.024, angFoot * camDist * 1.35);
            float ring1 = exp(-(dRing1 * dRing1)) * smoothstep(0.02, 0.35, tearProg);

            float dRing2 = (impactR - shadowR * 1.34) / max(0.055, angFoot * camDist * 2.2);
            float ring2 = exp(-(dRing2 * dRing2)) * smoothstep(0.15, 0.75, tearProg);

            float pAng = stSafeAtan(pCenter.y, pCenter.x);
            float swirl = 0.55 + 0.45 * sin(pAng * 3.0 - timeSec * 5.2 + impactR * 4.0);
            float asym = mix(0.62, 1.58, 0.5 + 0.5 * cos(pAng + 0.35));

            vec3 rCol = mix(cyanCore, starWhite, 0.72) * (ring1 * 2.15 * asym)
                      + mix(cyanCore, goldCore, 0.36 + 0.25 * (1.0 - asym * 0.5)) * (ring2 * 0.85 * swirl);
            baseCol += rCol * 0.82;
            baseEmit += rCol * 1.28;
        }
    }

    // ── 4. 锁定瞬间正交空间校准冲击波环（沿圣殿主赤道面高速外扩） ──
    if (lockPulse > 0.005) {
        float denomPl = dot(rd, bN);
        if (abs(denomPl) > 1.0e-4) {
            float tPl = -dot(relCam, bN) / denomPl;
            if (tPl > 0.2 && tPl < effectiveSolidT) {
                vec3 pPl = relCam + rd * tPl;
                float rPl = length(pPl);
                float waveR = mix(2.10, 5.35, 1.0 - lockPulse);
                float dW = (rPl - waveR) / 0.095;
                float wGlow = exp(-(dW * dW)) * lockPulse;
                vec3 wCol = mix(cyanCore, starWhite, 0.68) * (wGlow * 1.35);
                baseCol += wCol * 0.75;
                baseEmit += wCol * 1.22;
            }
        }
    }

    // ── 5. 7 枚蓝宝石八面体星穹棱镜 + 7 道 3D 深度遮挡准直聚焦激光（严格止于漆黑视界外缘） ──
    vec3 fxCol;
    vec3 fxEmit;
    evalSanctumPrismsAndLasers(
        relCam, rd, bU, bV, bN, effectiveSolidT, coreShadowWorldR,
        lockProg, laserPower, tearProg, timeSec, envVariant,
        fxCol, fxEmit
    );
    baseCol += fxCol;
    baseEmit += fxEmit;

    // ── 6. S2 → Act IV 极短星闪径向溶解过渡（CinematicBlend.x == 1.0） ──
    float prevBlend = stSaturate(CinematicBlend.y);
    if (CinematicBlend.x > 0.5 && CinematicBlend.x < 1.5 && prevBlend > 0.002) {
        vec2 toC = uv - vec2(0.5);
        vec2 sUv = clamp(uv - toC * (1.0 - prevBlend) * 0.04, vec2(0.001), vec2(0.999));
        vec3 pCol = max(stSanitize(textureLod(Sampler3, sUv, 0.0).rgb), vec3(0.0));
        vec3 pEmit = (FrameMeta.z > 0.5) ? max(stSanitize(textureLod(PrevSceneEmit, sUv, 0.0).rgb), vec3(0.0)) : vec3(0.0);
        float flashEnv = sin(prevBlend * ST_PI);
        float dRing = (length(toC) - 0.22) / 0.022;
        vec3 flashCol = mix(cyanCore, starWhite, 0.78) * (exp(-(dRing * dRing)) * flashEnv * 0.58);
        baseCol = mix(baseCol, pCol, prevBlend) + flashCol;
        baseEmit = mix(baseEmit, pEmit, prevBlend) + flashCol * 1.15;
    }

    vec3 exposedCol = max(stSanitize(baseCol), vec3(0.0)) * vExposure;
    vec3 exposedEmit = max(stSanitize(baseEmit), vec3(0.0)) * mix(1.0, vExposure, 0.62);

    vec2 vigP = uv - 0.5;
    float vig = 1.0 - smoothstep(0.36, 0.94, dot(vigP, vigP) * 1.28) * 0.20;
    exposedCol *= vig;

    float handoffFlash = stSaturate(CinematicBlend.w);
    if (handoffFlash > 0.002) {
        float cGlow = exp(-dot(vigP, vigP) * 6.0);
        vec3 fCol = mix(cyanCore, starWhite, cGlow) * (handoffFlash * (0.20 + 0.62 * cGlow));
        exposedCol += fCol;
        exposedEmit += fCol * 1.12;
    }

    outColor = vec4(max(stSanitize(exposedCol), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(exposedEmit), vec3(0.0)), 1.0);
}
