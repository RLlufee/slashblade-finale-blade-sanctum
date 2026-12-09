// =================================================================================================
// 星穹电影管线 Step 9.6e：
// 《星际穿越》Morris–Thorne 物理球形虫洞 × 360° 斯皮策红外深绯红异宇宙 (Universe-β)
//   - 被 st_cinematic_s2.fsh (Act III 尾段穿喉) 与 st_cinematic_sanctum.fsh (Act IV 赤红异宇宙活吞) 共享；
//   - 必须在 st_cinematic_s2_warp.glsl 之后引入，严禁嵌套 #moj_import；
//   - 64 步精确 2D 共面 RK4 零测地线积分 + 平直无穷远解析尾项 arcsin(b/r_end)；
//   - 异宇宙全面重塑为 NASA/Spitzer 红外银心级深绯红×炽橙金×漆黑暗尘峡谷×百万针尖繁星，
//     与冷峻银蓝本宇宙 (Universe-α) 及极寒冰青真真空泡构成震撼三阶冷暖生死对撞！
// =================================================================================================

// ─────────────────────────── 1. 异宇宙 (Universe-β) 斯皮策红外深绯红 360° 璀璨星海 ───────────────────────────

vec3 stSampleUniverseBetaSky(
    sampler2D panoTex,
    sampler2D bbLut,
    sampler3D noise3dTex,
    vec3 dir,
    float skyAngFoot,
    float starAngFoot,
    float starKeepWeight,
    float timeSec,
    float seed,
    int envVariant,
    float rotPhase,
    out vec3 outBetaEmit
) {
    vec3 d = normalize(dir);
    vec2 rXZ = stRot2(rotPhase) * vec2(d.x, d.z);
    vec3 dRot = vec3(rXZ.x, d.y, rXZ.y);

    // 1. 主斯皮策红外银道（近水平微倾 12°，让磅礴赤红银心大带横贯 2.39:1 宽银幕正前方 -Z！）
    const mat3 betaMainTilt = mat3(
         0.978,  0.206, -0.028,
        -0.204,  0.974,  0.098,
         0.048, -0.090,  0.995
    );
    vec3 gMain = normalize(betaMainTilt * dRot);
    vec2 uvMain = stEquirectUv(gMain);
    uvMain.x = fract(uvMain.x + 0.255);
    float lodMain = stEquirectLod(gMain, skyAngFoot, 3072.0);
    vec3 rawMain = stSrgbToLinear(stSaturate3(stSanitize(textureLod(panoTex, uvMain, lodMain).rgb)));
    rawMain = pow(max(rawMain, vec3(0.0)), vec3(1.06));

    // 2. 斜向副赤红丝状星云带（赋予 360° 立体星云羽翼与非对称红外氢-α 纤维丝）
    const mat3 betaSubTilt = mat3(
         0.720, -0.560,  0.409,
         0.625,  0.772, -0.114,
        -0.302,  0.305,  0.903
    );
    vec3 gSub = normalize(betaSubTilt * dRot);
    vec2 uvSub = stEquirectUv(gSub);
    uvSub.x = fract(uvSub.x + 0.64);
    float lodSub = stEquirectLod(gSub, skyAngFoot * 1.15, 3072.0);
    vec3 rawSub = stSrgbToLinear(stSaturate3(stSanitize(textureLod(panoTex, uvSub, lodSub).rgb)));
    rawSub = pow(max(rawSub, vec3(0.0)), vec3(1.18));

    // 3. 多尺度 3D 球面域扭曲红外星云纤维 + 漆黑暗尘分子云峡谷（Spitzer 银心最具灵魂的遮光黑云团！）
    vec3 nPos = gMain * 2.60 + vec3(seed * 2.7, 0.35, -seed * 1.9);
    vec4 nCoarse = textureLod(noise3dTex, nPos * 0.26, 0.0);
    vec3 warpVec = (nCoarse.xyz - 0.5) * 0.52;
    vec4 nMid  = textureLod(noise3dTex, nPos * 0.85 - warpVec, 0.0);
    vec4 nFine = textureLod(noise3dTex, nPos * 2.15 + warpVec * 0.65, 0.0);

    float lat = abs(gMain.y);
    float mainBeltWide = exp(-lat * lat * 9.5);
    float mainBeltCore = exp(-lat * lat * 28.0);
    float subBelt      = exp(-gSub.y * gSub.y * 12.0);

    // 刀刻级锐利暗尘遮光峡谷（复刻斯皮策银心标志性的漆黑分子云剪影，深邃立体！）
    float dustRidge = nCoarse.g * 0.44 + nMid.r * 0.36 + nFine.b * 0.20;
    float darkLane  = smoothstep(0.46, 0.74, dustRidge) * (0.36 + 0.64 * mainBeltCore) * 0.92;
    float darkKnots = smoothstep(0.58, 0.84, nMid.g * 0.58 + nFine.r * 0.42) * mainBeltWide * 0.86;
    float dustTransmit = clamp((1.0 - darkLane) * (1.0 - darkKnots), 0.025, 1.0);

    // 4. NASA/Spitzer 红外多波段电影光谱重塑（深邃黑蓝四角夜空 × 浓郁暗绯红星河 × 漆黑暗尘峡谷 × 炽金银心！）
    float mLuma = stLuma(rawMain);
    float sLuma = stLuma(rawSub);
    float nebFil = smoothstep(0.22, 0.86, nMid.b * 0.55 + nFine.g * 0.45);

    vec3 deepAbyss  = vec3(0.00055, 0.00110, 0.00360); // 四角高银纬深邃极夜墨蓝黑空（复刻参考图1四角暗夜！）
    vec3 darkWine   = vec3(0.18,    0.010,   0.015);   // 极深沉暗绛红
    vec3 crimsonRed = vec3(0.86,    0.068,   0.036);   // 浓郁斯皮策血绯红
    vec3 emberCoral = vec3(1.48,    0.34,    0.085);   // 炽烈赤橙余烬脊
    vec3 ivoryGold  = vec3(1.95,    1.36,    0.82);    // 银心炽白熔金核

    // 压实高银纬暗部，仅让银道核心区与丝状赤红氢-α 云脊绽放深沉华丽光彩！
    float cloudDrive = mLuma * (0.48 + 1.05 * mainBeltWide) + mainBeltWide * (0.025 + 0.068 * nebFil);
    vec3 mainTint = mix(darkWine, crimsonRed, smoothstep(0.03, 0.26, cloudDrive));
    mainTint = mix(mainTint, emberCoral, smoothstep(0.22, 0.58, cloudDrive));
    mainTint = mix(mainTint, ivoryGold,  smoothstep(0.52, 1.02, cloudDrive));
    vec3 mainRiver = mainTint * (0.05 + 1.18 * cloudDrive) * (0.14 + 0.86 * mainBeltWide) * dustTransmit;

    // 副赤红氢-α 丝状暗烟缕（稀疏优雅点缀暗夜，绝不泛成整片红雾！）
    float filMask = smoothstep(0.38, 0.86, nCoarse.r * 0.52 + nFine.r * 0.48) * smoothstep(0.04, 0.30, sLuma + 0.08 * subBelt);
    vec3 subRiver = mix(darkWine, crimsonRed, smoothstep(0.28, 0.82, nebFil))
                  * (filMask * (0.04 + 0.38 * sLuma) * (0.22 + 0.78 * subBelt) * (0.35 + 0.65 * dustTransmit));

    // 正前方略偏右下斯皮策银心核球（避开前景星环边缘，让红巨星与巨行星剪影极致干净！）
    vec3 gCoreRef = normalize(betaMainTilt * normalize(vec3(0.18, -0.14, -0.974)));
    vec3 gDelta = gMain - gCoreRef;
    float bulgeDist = length(vec2(length(gDelta.xz) * 0.46, gDelta.y * 2.45));
    float bulgeWide = exp(-bulgeDist / 0.19) * 0.28 * (0.65 + 0.35 * nebFil);
    float bulgeCore = exp(-(bulgeDist * bulgeDist) / 0.0042) * 0.92;
    float bulgePin  = exp(-(bulgeDist * bulgeDist) / 0.00050) * 1.15;
    vec3 bulgeCol = (crimsonRed * bulgeWide + emberCoral * bulgeCore + ivoryGold * bulgePin)
                  * mix(dustTransmit, 1.0, smoothstep(0.07, 0.015, bulgeDist) * 0.55);

    vec3 skyBase = deepAbyss + mainRiver + subRiver + bulgeCol;

    if (envVariant == 3) {
        skyBase = mix(skyBase, skyBase * vec3(0.92, 0.94, 1.18), 0.22);
    }

    // 5. 百万级超密斯皮策针尖钻石繁星（高对比锐利星海织毯，参考图1如钻屑倾泻般的密集繁星！）
    vec3 starCol = vec3(0.0);
    vec3 starEmit = vec3(0.0);
    if (starKeepWeight > 0.015) {
        const mat3 bRotA = mat3(0.74, 0.48, -0.47, -0.52, 0.85, 0.08, 0.42, 0.19, 0.88);
        const mat3 bRotB = mat3(0.58, -0.56, 0.59, 0.62, 0.78, 0.06, -0.53, 0.30, 0.79);
        const mat3 bRotC = mat3(0.84, 0.18, 0.51, -0.28, 0.95, 0.12, -0.46, -0.24, 0.85);
        vec3 eA, eB, eC;
        float starDustOcc = mix(0.18, 1.0, dustTransmit);
        float beltBoost   = 1.0 + 1.15 * mainBeltWide;

        vec3 sA = stSampleCrispStarLayer(dRot,         30.0, 0.24, starAngFoot, timeSec, 31.4 + seed * 9.0, bbLut, eA)
                * vec3(1.12, 0.96, 0.90);
        vec3 sB = stSampleCrispStarLayer(bRotA * dRot, 66.0, 0.34, starAngFoot, timeSec * 0.75, 47.2 + seed * 13.0, bbLut, eB)
                * vec3(1.18, 0.94, 0.86);
        vec3 sC = stSampleCrispStarLayer(bRotB * dRot, 136.0, 0.44, starAngFoot, timeSec * 0.45, 63.8 + seed * 17.0, bbLut, eC)
                * vec3(1.20, 0.90, 0.82) * 0.92;

        // 第 4 层高频星屑织毯（锐利针尖，营造百万级银心星海！）
        vec3 microDir = bRotC * dRot;
        vec3 mCell = floor(microDir * 245.0);
        vec3 mLoc  = fract(microDir * 245.0) - 0.5;
        vec3 mRnd  = stHash33(mCell + vec3(11.3, 27.9, 53.1));
        vec3 sMicro = vec3(0.0);
        if (mRnd.x < 0.48) {
            vec3 mOff = (stHash33(mCell * 1.73 + vec3(5.1, 19.7, 3.3)) - 0.5) * 0.56;
            float mDist = length(mLoc - mOff);
            float mRad = min(0.044 + clamp(starAngFoot * 245.0, 0.02, 0.14) * 0.38, 0.165);
            float mCore = exp(-(mDist * mDist) / max(mRad * mRad * 0.30, 1.0e-5));
            float mFade = smoothstep(0.49, 0.28, max(abs(mLoc.x - mOff.x), max(abs(mLoc.y - mOff.y), abs(mLoc.z - mOff.z))));
            vec3 mTint = mix(vec3(1.32, 0.72, 0.54), vec3(0.76, 0.88, 1.25), step(0.62, mRnd.y));
            float mMag = stSafePow(1.0 - mRnd.x / 0.48, 1.65);
            sMicro = mTint * (mCore * mFade * (0.14 + 0.72 * mMag) * beltBoost);
        }

        vec3 deepG = stSampleDeepFieldGalaxies(bRotA * dRot, starAngFoot) * vec3(1.22, 0.76, 0.58) * 1.25;
        starCol  = ((sA + sB + sC) * (0.86 + 0.58 * mainBeltWide) + sMicro + deepG) * starDustOcc * starKeepWeight;
        starEmit = (eA + eB * 0.65 + eC * 0.25) * starDustOcc * starKeepWeight;
    }

    vec3 totalCol = skyBase + starCol;
    vec3 hotCore = (bulgeCol * 0.65 + mainRiver * smoothstep(0.55, 1.45, stLuma(mainRiver)) * 0.32);
    outBetaEmit = max(starEmit + hotCore, vec3(0.0));
    return max(totalCol, vec3(0.0));
}

// 本宇宙 (Universe-α) 专用抗拉伸银河采样器：支持分离 skyAngFoot 与 starAngFoot，杜绝透镜环方形星块与白沙砾！
vec3 stSampleUniverseAlphaLensed(
    sampler2D panoTex,
    sampler2D bbLut,
    vec3 dir,
    float skyAngFoot,
    float starAngFoot,
    float starKeepWeight,
    float timeSec,
    float seed,
    int envVariant,
    out vec3 outAlphaEmit
) {
    vec3 d = normalize(dir);
    const mat3 galTilt = mat3(
         0.858, -0.352,  0.374,
         0.405,  0.902, -0.148,
        -0.285,  0.278,  0.917
    );
    vec3 gd = normalize(galTilt * d);

    vec2 panoUv = stEquirectUv(gd);
    float panoLod = stEquirectLod(gd, skyAngFoot, 3072.0);
    vec3 panoLin = stSrgbToLinear(stSaturate3(stSanitize(textureLod(panoTex, panoUv, panoLod).rgb)));
    panoLin = pow(max(panoLin, vec3(0.0)), vec3(1.18)) * 1.24;

    // 微调本宇宙偏冷银蓝深空，与球内辉煌暖金异宇宙形成戏剧性电影色温反差！
    vec3 abyssFloor = vec3(0.00024, 0.00050, 0.00142);
    if (envVariant == 2) {
        abyssFloor = vec3(0.00050, 0.00035, 0.00080);
        panoLin *= vec3(1.12, 0.90, 0.80);
    } else if (envVariant == 3) {
        abyssFloor = vec3(0.00018, 0.00050, 0.00190);
        panoLin *= vec3(0.80, 0.96, 1.26);
    } else {
        panoLin *= vec3(0.88, 0.96, 1.16);
    }

    vec3 starCol = vec3(0.0);
    vec3 starEmit = vec3(0.0);
    if (starKeepWeight > 0.015) {
        const mat3 rotA = mat3(0.80, -0.44, 0.41, 0.48, 0.87, -0.06, -0.34, 0.25, 0.90);
        const mat3 rotB = mat3(0.62, 0.56, -0.55, -0.48, 0.82, 0.30, 0.62, 0.08, 0.78);
        vec3 eA, eB, eC;
        vec3 sA = stSampleCrispStarLayer(d,        28.0, 0.14, starAngFoot, timeSec, 1.7 + seed * 5.0, bbLut, eA);
        vec3 sB = stSampleCrispStarLayer(rotA * d, 58.0, 0.17, starAngFoot, timeSec * 0.8, 9.3 + seed * 7.0, bbLut, eB);
        vec3 sC = stSampleCrispStarLayer(rotB * d, 118.0, 0.20, starAngFoot, timeSec * 0.5, 23.1 + seed * 11.0, bbLut, eC) * 0.48;
        vec3 deepG = stSampleDeepFieldGalaxies(rotA * d, starAngFoot);
        // 本宇宙外围最亮超巨星略微提锐（1.25×），让冷峻深空呈现 4K 钻石级纵深！
        starCol = (sA * 1.26 + sB * 1.12 + sC + deepG) * starKeepWeight;
        starEmit = (eA * 1.20 + eB * 0.75 + eC * 0.30) * starKeepWeight;
    }

    vec3 total = abyssFloor + panoLin + starCol;
    vec3 panoHot = panoLin * smoothstep(0.52, 1.40, stLuma(panoLin)) * 0.42;
    outAlphaEmit = max(starEmit + panoHot, vec3(0.0));
    return max(total, vec3(0.0));
}

// ─────────────────────────── 2. Kip Thorne / DNEG 平滑延展喉道 Morris–Thorne 虫洞度规 ───────────────────────────
// r(ℓ)² = ρ² + ℓ² * (ℓ² + a) / (ℓ² + c)，ρ = 1.0, a = 0.16, c = 0.68

void stWormholeMetric(float ell, out float outR2, out float outDfDu) {
    float u = ell * ell;
    const float A_COEFF = 0.16;
    const float C_COEFF = 0.68;
    float denom = u + C_COEFF;
    float invDen = 1.0 / denom;
    outR2 = 1.0 + u * (u + A_COEFF) * invDen;
    outDfDu = (u * u + (2.0 * C_COEFF) * u + (A_COEFF * C_COEFF)) * (invDen * invDen);
}

void stWormholeRk4Step(inout float ell, inout float pEll, inout float phi, float b, float b2, float ds) {
    float r2_1, df1;
    stWormholeMetric(ell, r2_1, df1);
    float k1l = pEll;
    float k1p = (b2 * ell * df1) / (r2_1 * r2_1);
    float k1f = b / r2_1;

    float l2 = ell + 0.5 * ds * k1l;
    float p2 = pEll + 0.5 * ds * k1p;
    float r2_2, df2;
    stWormholeMetric(l2, r2_2, df2);
    float k2l = p2;
    float k2p = (b2 * l2 * df2) / (r2_2 * r2_2);
    float k2f = b / r2_2;

    float l3 = ell + 0.5 * ds * k2l;
    float p3 = pEll + 0.5 * ds * k2p;
    float r2_3, df3;
    stWormholeMetric(l3, r2_3, df3);
    float k3l = p3;
    float k3p = (b2 * l3 * df3) / (r2_3 * r2_3);
    float k3f = b / r2_3;

    float l4 = ell + ds * k3l;
    float p4 = pEll + ds * k3p;
    float r2_4, df4;
    stWormholeMetric(l4, r2_4, df4);
    float k4l = p4;
    float k4p = (b2 * l4 * df4) / (r2_4 * r2_4);
    float k4f = b / r2_4;

    float w6 = ds * (1.0 / 6.0);
    ell  += w6 * (k1l + 2.0 * k2l + 2.0 * k3l + k4l);
    pEll += w6 * (k1p + 2.0 * k2p + 2.0 * k3p + k4p);
    phi  += w6 * (k1f + 2.0 * k2f + 2.0 * k3f + k4f);
}

// ─────────────────────────── 3. Act III 尾段《星际穿越》透明引力晶球虫洞显现 → 凝视 → 穿喉 ───────────────────────────

void evalInterstellarWormhole(
    vec3 rd,
    vec3 camRight,
    vec3 camUp,
    vec3 camFwd,
    float angFoot,
    float wormholeProg,
    float beta,
    float timeSec,
    float seed,
    int envVariant,
    sampler2D bbLut,
    sampler2D panoTex,
    sampler3D noise3dTex,
    out vec3 outCol,
    out vec3 outEmit,
    out float outGodRayMask
) {
    float p = stSaturate(wormholeProg);

    // 2.39:1 宽银幕电影黄金比例距离轨迹（确保初现优雅、凝视完整悬停绝不切头切尾、近距窒息压迫、穿喉丝滑！）
    //   0.00..0.35: 17.5 → 5.65（虫洞由远方一颗晶莹星珠稳步推进至占画高 ~45%）
    //   0.35..0.72: 5.65 → 3.15（慢推凝视至占画高 ~78%，整颗透明水晶球与外圈双爱因斯坦环完整呈现！）
    //   0.72..1.00: 3.15 → -1.45（高速扎穿 ℓ=0 喉道，爱因斯坦环轰然掠过画框，璀璨异宇宙铺满全屏！）
    float ellCam;
    float plungePhase = 0.0;
    if (p < 0.35) {
        float u = p / 0.35;
        float eOut = 1.0 - (1.0 - u) * (1.0 - u) * (1.0 - u);
        ellCam = mix(17.5, 5.65, eOut);
    } else if (p < 0.72) {
        float u = (p - 0.35) / 0.37;
        ellCam = mix(5.65, 3.15, u);
    } else {
        float u = (p - 0.72) / 0.28;
        plungePhase = smoothstep(0.0, 1.0, u);
        float dive = u * u * (2.25 - 1.25 * u);
        ellCam = mix(3.15, -1.45, dive);
    }

    // 凝视期略偏右三分黄金位，穿喉时精准归中对齐正前方！
    float offScale = 1.0 - smoothstep(0.60, 0.88, p);
    vec3 whCenterDir = normalize(camFwd + camRight * (0.042 * offScale) - camUp * (0.014 * offScale));
    vec3 e1 = -whCenterDir;

    float cosPsi = clamp(dot(rd, e1), -1.0, 1.0);
    vec3 tangVec = rd - e1 * cosPsi;
    float sinPsi = length(tangVec);
    vec3 e2;
    if (sinPsi > 1.0e-5) {
        e2 = tangVec / sinPsi;
    } else {
        vec3 dummyB;
        stSafeOrthoBasis(e1, e2, dummyB);
    }

    float r0Sq, df0;
    stWormholeMetric(ellCam, r0Sq, df0);
    float r0 = sqrt(r0Sq);
    float b = r0 * sinPsi;
    float b2 = b * b;

    // 64 步自适应 RK4 零测地线追踪 + 解析无穷远尾项
    float ell = ellCam;
    float pEll = cosPsi;
    float phi = 0.0;
    float minAbsEll = abs(ell);
    float escapeR = max(abs(ellCam) + 26.0, 34.0);

    bool needTrace = (ellCam > 0.0 && cosPsi < 0.25) || (abs(ellCam) < 4.8);
    if (sinPsi <= 1.0e-5) {
        if (cosPsi < 0.0) {
            ell = -escapeR;
            pEll = -1.0;
        } else {
            ell = escapeR;
            pEll = 1.0;
        }
    } else if (needTrace) {
        for (int i = 0; i < 64; i++) {
            float r2Cur, dfCur;
            stWormholeMetric(ell, r2Cur, dfCur);
            float rCur = sqrt(r2Cur);
            float absL = abs(ell);
            minAbsEll = min(minAbsEll, absL);

            float nearCrit = clamp(abs(b - 1.0) * 2.1 + absL * 0.45, 0.055, 1.0);
            float ds = clamp((0.105 + 0.16 * rCur) * (0.30 + 0.70 * nearCrit), 0.042, 2.20);
            stWormholeRk4Step(ell, pEll, phi, b, b2, ds);

            if ((ell > escapeR && pEll > 0.0) || (ell < -escapeR && pEll < 0.0)) {
                break;
            }
        }
    }

    float rEndSq, dfEnd;
    stWormholeMetric(ell, rEndSq, dfEnd);
    float rEnd = sqrt(rEndSq);
    if ((ell >= 0.0 && pEll >= 0.0) || (ell < 0.0 && pEll <= 0.0)) {
        phi += asin(clamp(b / max(rEnd, 1.0e-4), 0.0, 0.99999));
    }

    bool inUniverseBeta = (ell < 0.0) || (abs(ell) < 1.0e-4 && pEll < 0.0);

    float cPhi = cos(phi);
    float sPhi = sin(phi);
    vec3 skyDir = inUniverseBeta
        ? normalize(-cPhi * e1 + sPhi * e2)
        : normalize( cPhi * e1 + sPhi * e2);

    // 关键抗锯齿升级：分离“全景星云 LOD 拉伸倍数”与“离散星点能量守恒衰减”，
    // 彻底消灭方形星块与临界环白沙砾，让爱因斯坦环如 IMAX 胶片般奶油丝滑！
    float critDist = abs(b - 1.0);
    float critProx = exp(-(critDist * critDist) / 0.0018);
    float lensStretch = 1.0 + smoothstep(0.32, 3.6, abs(phi)) * 2.4 + critProx * 5.8;
    float skyAngFoot = angFoot * lensStretch;
    float starAngFoot = angFoot * min(lensStretch, 1.45);
    float starKeep = 1.0 / (1.0 + max(lensStretch - 1.0, 0.0) * 1.15);
    starKeep *= (1.0 - critProx * 0.92); // 临界 1~2px 环内全由无锯齿实拍银河拉出纯光丝，零白点噪声！

    // 极细腻广义相对论棱镜色散（仅在临界环 3px 极窄带与穿喉边缘轻柔显现）
    float caWeight = clamp(critProx * 0.58 + plungePhase * smoothstep(0.55, 1.05, sinPsi) * 0.42, 0.0, 0.78);
    vec3 skyDirR = skyDir;
    vec3 skyDirB = skyDir;
    if (caWeight > 0.06) {
        float dPhiCa = 0.009 * caWeight;
        float cR = cos(phi + dPhiCa), sR = sin(phi + dPhiCa);
        float cB = cos(phi - dPhiCa), sB = sin(phi - dPhiCa);
        skyDirR = inUniverseBeta ? normalize(-cR * e1 + sR * e2) : normalize(cR * e1 + sR * e2);
        skyDirB = inUniverseBeta ? normalize(-cB * e1 + sB * e2) : normalize(cB * e1 + sB * e2);
    }

    vec3 mainCol;
    vec3 mainEmit;
    if (inUniverseBeta) {
        float betaRot = timeSec * 0.006;
        mainCol = stSampleUniverseBetaSky(
            panoTex, bbLut, noise3dTex,
            skyDir, skyAngFoot, starAngFoot, starKeep, timeSec, seed, envVariant, betaRot, mainEmit
        );
        if (caWeight > 0.08) {
            vec3 eDumR, eDumB;
            vec3 cR = stSampleUniverseBetaSky(panoTex, bbLut, noise3dTex, skyDirR, skyAngFoot * 1.1, starAngFoot, 0.0, timeSec, seed, envVariant, betaRot, eDumR);
            vec3 cB = stSampleUniverseBetaSky(panoTex, bbLut, noise3dTex, skyDirB, skyAngFoot * 1.1, starAngFoot, 0.0, timeSec, seed, envVariant, betaRot, eDumB);
            mainCol = mix(mainCol, vec3(cR.r, mainCol.g, cB.b), caWeight * 0.34);
        }
        // 水晶球立体光学透射感：球心通透璀璨，贴近球内边缘自然略微加深勾勒真实球体体量
        float innerDepth = mix(1.0, smoothstep(1.02, 0.58, b) * 0.58 + 0.42, 1.0 - plungePhase);
        float winGain = mix(1.14, 1.04, plungePhase) * innerDepth;
        mainCol *= winGain;
        mainEmit *= winGain * 0.84;
    } else {
        mainCol = stSampleUniverseAlphaLensed(
            panoTex, bbLut, skyDir, skyAngFoot, starAngFoot, starKeep, timeSec, seed, envVariant, mainEmit
        );
        if (caWeight > 0.08) {
            vec3 eDumR, eDumB;
            vec3 cR = stSampleUniverseAlphaLensed(panoTex, bbLut, skyDirR, skyAngFoot * 1.1, starAngFoot, 0.0, timeSec, seed, envVariant, eDumR);
            vec3 cB = stSampleUniverseAlphaLensed(panoTex, bbLut, skyDirB, skyAngFoot * 1.1, starAngFoot, 0.0, timeSec, seed, envVariant, eDumB);
            mainCol = mix(mainCol, vec3(cR.r, mainCol.g, cB.b), caWeight * 0.30);
        }
        // 压深远外围深空为丝绒极夜，同时保留近球爱因斯坦环处真实星光引力聚焦增辉！
        float outerDim = mix(0.62, 0.50, smoothstep(0.16, 0.70, p));
        float einsteinFocus = 1.0 + exp(-(critDist * critDist) / 0.022) * 0.85;
        mainCol *= outerDim * einsteinFocus;
        mainEmit *= outerDim * (0.70 + 0.55 * critProx);
    }

    // ─────────────────────────── 4. 亚像素喉道边界抗锯齿融合 × 奈奎斯特焦散微弧 ───────────────────────────
    // 在 b = 1.0 ± 1.8*dbPixel 极窄边界内做双宇宙解析抗锯齿混合，彻底抹平 1px 离散阶跃锯齿！
    float dbPixel = max(r0 * angFoot, 0.0016);
    float edgeBand = 1.85 * dbPixel;
    if (critDist < edgeBand && p < 0.96) {
        // 用互补宇宙方向做单像素级平滑过渡（等价于 8× MSAA 跨越爱因斯坦临界环）
        float betaFrac = smoothstep(1.0 + edgeBand, 1.0 - edgeBand, b);
        vec3 altDir = inUniverseBeta ? normalize(cPhi * e1 + sPhi * e2) : normalize(-cPhi * e1 + sPhi * e2);
        vec3 altEmit;
        vec3 altCol;
        if (inUniverseBeta) {
            float outerDim = mix(0.62, 0.50, smoothstep(0.16, 0.70, p));
            altCol = stSampleUniverseAlphaLensed(panoTex, bbLut, altDir, skyAngFoot * 1.1, starAngFoot, 0.0, timeSec, seed, envVariant, altEmit) * (outerDim * 1.65);
            altEmit *= outerDim;
            mainCol = mix(altCol, mainCol, betaFrac);
            mainEmit = mix(altEmit, mainEmit, betaFrac);
        } else {
            float betaRot = timeSec * 0.006;
            altCol = stSampleUniverseBetaSky(panoTex, bbLut, noise3dTex, altDir, skyAngFoot * 1.1, starAngFoot, 0.0, timeSec, seed, envVariant, betaRot, altEmit) * 0.52;
            altEmit *= 0.45;
            mainCol = mix(mainCol, altCol, betaFrac);
            mainEmit = mix(mainEmit, altEmit, betaFrac);
        }
    }

    float skyLuma = stLuma(mainCol);
    float fineBw = max(dbPixel * 2.35, 0.0065);
    float dRim = (b - 1.0) / fineBw;
    float microRim = exp(-(dRim * dRim)) * smoothstep(0.06, 0.30, p) * (1.0 - smoothstep(0.84, 0.98, p));
    float rimAzim = stSafeAtan(dot(e2, camUp), dot(e2, camRight));
    float naturalRimDrive = smoothstep(0.018, 0.36, skyLuma) * 0.88 + 0.12 * stSaturate(cos(rimAzim * 2.0 - 0.65));
    vec3 iceCyan  = vec3(0.26, 0.84, 1.00);
    vec3 emberRed = vec3(1.18, 0.34, 0.14);
    vec3 starGold = vec3(1.08, 0.72, 0.34);
    vec3 rimCol = mix(iceCyan, mix(emberRed, starGold, 0.45), 0.52 + 0.34 * sin(rimAzim + 0.5))
                * (microRim * naturalRimDrive * (0.34 + 0.28 * plungePhase));

    // 穿喉瞬间极干净外围时空折光流丝（平滑过渡零硬边，并在穿出虫洞 p=0.95 前彻底消隐！）
    vec3 tunnelCol = vec3(0.0);
    float tunnelGate = smoothstep(0.70, 0.86, p) * (1.0 - smoothstep(0.88, 0.95, p));
    if (tunnelGate > 0.005) {
        float throatProx = exp(-(minAbsEll * minAbsEll) * 1.65) * smoothstep(0.58, 0.98, sinPsi);
        float aRing = sin(rimAzim * 6.0 + phi * 1.2 - timeSec * 4.5) * 0.5 + 0.5;
        vec3 nCoord = vec3(cos(rimAzim) * 1.8, sin(rimAzim) * 1.8, phi * 0.55 - timeSec * 2.6);
        float nFine = textureLod(noise3dTex, nCoord * 0.42 + vec3(0.19, 0.47, 0.31), 0.0).r;
        float silk = smoothstep(0.54, 0.92, nFine * 0.70 + aRing * 0.30);
        // 连续平滑色温过渡（从冷蓝本宇宙穿入赤红异宇宙的跨界光学折丝）
        vec3 tCol = mix(iceCyan * 0.88, mix(emberRed, starGold, 0.42) * 1.15, smoothstep(0.42, 0.84, nFine));
        tunnelCol = tCol * (silk * throatProx * tunnelGate * 0.38);
    }

    float appearEnv = smoothstep(0.0, 0.16, p);
    vec3 totalCol = mainCol + (rimCol + tunnelCol) * appearEnv;
    vec3 totalEmit = mainEmit + (rimCol * 0.90 + tunnelCol * 0.75) * appearEnv;

    outCol = max(stSanitize(totalCol), vec3(0.0));
    outEmit = max(stSanitize(totalEmit), vec3(0.0));
    outGodRayMask = stSaturate(microRim * 0.65 + (inUniverseBeta ? 0.22 : 0.08) + tunnelGate * 0.18);
}
