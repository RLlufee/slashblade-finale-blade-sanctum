// =================================================================================================
// 星穹电影管线 Step 9.6e (Round 2 电影级精修)：
// 异宇宙 (Universe-β) 3D 真光追恒星系 × 精确前后分离 3D 活吞腰斩 × 3D Voronoi 晶裂星骸瓦解库
//   - 真 2×2×2 3D Voronoi 多边形晶裂（8 格极速解析），将泡内星体瓦解彻底从“大理石花纹完整球”升格为
//     “漆黑晶化碎甲 + 刺目冰青裂缝 + 碎块相继镂空崩解 + 漫天冰青星骸尘丝飘散入深渊”！
//   - 严格分离“泡外前景天体 (front)”与“泡内/泡后瓦解星骸 (back)”，100% 物理遮挡泡壁，零双线、零硬切缝！
//   - 气态巨行星丝滑 Juno 级赤道急流云带 + 半透明晶莹多缝冰环 + 真实环/球互投阴影；
//   - 红巨星熔岩级高对比对流米粒 + 深血红黑体边缘昏暗 + 丝绸体积日冕 + 实时全域光源骤死联动！
//   - 严守 OpenGL 3.2 Core / GLSL 150、零嵌套 #moj_import、全 textureLod、零保留字。
// =================================================================================================

const vec3  ST_BETA_PLANET_POS = vec3(-3.55, -0.32, 3.15);
const float ST_BETA_PLANET_R   = 1.95;
const float ST_BETA_RING_IN    = 2.62;
const float ST_BETA_RING_OUT   = 4.56;

const vec3  ST_BETA_STAR_POS   = vec3(2.85, 0.62, 1.35);
const float ST_BETA_STAR_R     = 1.08;

vec3 stBetaPlanetAxis() {
    return normalize(vec3(-0.22, 0.92, 0.32));
}

void stEvalCrimsonStarAlive(float bubbleR, out float outStarAlive, out float outStarKillFlash) {
    float dStar = length(ST_BETA_STAR_POS);
    float rNear = dStar - ST_BETA_STAR_R * 0.72;
    float rFar  = dStar + ST_BETA_STAR_R * 0.88;
    outStarAlive = 1.0 - smoothstep(rNear, rFar, bubbleR);
    float dMid = (bubbleR - dStar) / max(ST_BETA_STAR_R * 0.60, 0.25);
    outStarKillFlash = exp(-(dMid * dMid)) * smoothstep(0.5, 1.8, bubbleR);
}

// 真 3D Voronoi 多边形刚性晶裂算子（极速 2×2×2 邻域）
// 返回 vec4(极细锋利裂缝 0..1, 离散碎甲块ID 0..1, 碎块轮廓边缘带 0..1, 距碎块中心归一化距离)
vec4 stVoronoiShard3D(vec3 p) {
    vec3 cell = floor(p);
    vec3 f = fract(p);
    float d1 = 8.0;
    float d2 = 8.0;
    float id1 = 0.5;

    vec3 baseOff = step(vec3(0.5), f) - 1.0;
    for (int z = 0; z < 2; z++) {
        for (int y = 0; y < 2; y++) {
            for (int x = 0; x < 2; x++) {
                vec3 g = baseOff + vec3(float(x), float(y), float(z));
                vec3 c = cell + g;
                vec3 rnd = stHash33(c + vec3(17.3, 41.9, 83.1));
                vec3 diff = g + (0.14 + 0.72 * rnd) - f;
                float dist2 = dot(diff, diff);
                if (dist2 < d1) {
                    d2 = d1;
                    d1 = dist2;
                    id1 = stHash13(c * 1.97 + vec3(5.3, 23.1, 11.7));
                } else if (dist2 < d2) {
                    d2 = dist2;
                }
            }
        }
    }
    float edgeDist = sqrt(max(d2, 0.0)) - sqrt(max(d1, 0.0));
    float crackLine = 1.0 - smoothstep(0.008, 0.078, edgeDist);
    float rimBand   = 1.0 - smoothstep(0.020, 0.165, edgeDist);
    return vec4(crackLine, id1, rimBand, clamp(sqrt(max(d1, 0.0)), 0.0, 1.0));
}

// 真 3D 球形高斯针尖星骸微粒（100% 根治体素方块点，还原漫天璀璨星骸碎钻！）
float stShardSparkMote3D(vec3 p, float gridScale, float densityCut) {
    vec3 q = p * gridScale;
    vec3 cell = floor(q);
    vec3 loc = fract(q) - 0.5;
    vec3 rnd = stHash33(cell + vec3(31.7, 13.1, 79.3));
    if (rnd.x > densityCut) {
        return 0.0;
    }
    vec3 off = (stHash33(cell * 1.79 + vec3(7.1, 29.3, 5.9)) - 0.5) * 0.54;
    vec3 d = loc - off;
    float r = mix(0.055, 0.135, stSafePow(1.0 - rnd.x / max(densityCut, 1.0e-4), 1.6));
    float core = exp(-dot(d, d) / max(r * r * 0.35, 1.0e-5));
    float edgeFade = smoothstep(0.48, 0.26, max(abs(d.x), max(abs(d.y), abs(d.z))));
    return core * edgeFade * (0.45 + 0.55 * rnd.z);
}

// ─────────────────────────── 2. 半透明晶莹多缝冰环密度采样（卡西尼主缝 + 恩克细缝 + 细碎冰带） ───────────────────────────

float stEvalRingOpticalDensity(float rRing, float azim, float timeSec, sampler3D noise3dTex, out vec3 outRingAlbedo) {
    float u = (rRing - ST_BETA_RING_IN) / max(ST_BETA_RING_OUT - ST_BETA_RING_IN, 1.0e-3);
    if (u <= 0.0 || u >= 1.0) {
        outRingAlbedo = vec3(0.0);
        return 0.0;
    }

    float edgeFeather = smoothstep(0.0, 0.06, u) * (1.0 - smoothstep(0.92, 1.0, u));
    float cassiniGap  = 1.0 - 0.97 * (smoothstep(0.560, 0.584, u) * (1.0 - smoothstep(0.638, 0.662, u)));
    float enckeGap    = 1.0 - 0.88 * (smoothstep(0.834, 0.843, u) * (1.0 - smoothstep(0.858, 0.867, u)));
    float innerC      = mix(0.18, 1.0, smoothstep(0.04, 0.24, u));

    float fineBands = 0.50
                    + 0.24 * sin(u * 78.0 + 0.4)
                    + 0.16 * cos(u * 165.0 - 1.2)
                    + 0.10 * sin(u * 340.0 + 2.1);
    vec3 rCoord = vec3(cos(azim - timeSec * 0.025) * 1.4, sin(azim - timeSec * 0.025) * 1.4, u * 8.5);
    float nIce = textureLod(noise3dTex, rCoord * 0.62, 0.0).r;
    // 严格控制星环为电影级优雅半透冰晶纱（上限 0.68，让背后的斯皮策深红星海隐约透出！）
    float dens = clamp(edgeFeather * cassiniGap * enckeGap * innerC * (0.34 + 0.66 * fineBands) * (0.70 + 0.42 * nIce), 0.0, 0.68);

    vec3 cDust  = vec3(0.24, 0.14, 0.11);
    vec3 bIce   = vec3(0.88, 0.72, 0.58);
    vec3 aFrost = vec3(0.68, 0.62, 0.60);
    outRingAlbedo = mix(cDust, bIce, smoothstep(0.14, 0.36, u));
    outRingAlbedo = mix(outRingAlbedo, aFrost, smoothstep(0.62, 0.76, u));
    outRingAlbedo *= (0.76 + 0.44 * fineBands);
    return dens;
}

// ─────────────────────────── 3. 气态巨行星大气着色 + 真 3D Voronoi 星体崩碎瓦解骨架 ───────────────────────────

void stShadeGasGiantSurface(
    vec3 hitP,
    vec3 rd,
    vec3 pUp,
    vec3 pU,
    vec3 pV,
    float bubbleR,
    float starAlive,
    float starKillFlash,
    float timeSec,
    bool isBackFace,
    sampler3D noise3dTex,
    out vec3 outCol,
    out vec3 outEmit,
    out float outAlpha,
    out bool outIsOutside
) {
    outCol = vec3(0.0);
    outEmit = vec3(0.0);
    outAlpha = 0.0;

    vec3 nOut = normalize(hitP - ST_BETA_PLANET_POS);
    float mu = stSaturate(abs(dot(nOut, -rd)));

    float rFromBubble = length(hitP);
    float sd = (bubbleR > 0.02) ? (rFromBubble - bubbleR) : 100.0;
    outIsOutside = (sd >= -0.025) && !isBackFace;

    // ── A. 精确 3D 球-泡相交切口火刃（行星球壳被光速壁垒腰斩出的炽烈 3D 椭圆汽化火环！） ──
    float sliceW = 0.082;
    float absSd = abs(sd);
    float sliceCore = (bubbleR > 0.25) ? exp(-(absSd * absSd) / (sliceW * sliceW * 0.36)) : 0.0;
    float sliceHalo = (bubbleR > 0.25) ? exp(-absSd / (sliceW * 2.25)) : 0.0;

    vec3 iceCyan  = vec3(0.12, 0.88, 1.00);
    vec3 deepBlue = vec3(0.02, 0.18, 0.86);
    vec3 starW    = vec3(1.00, 0.99, 0.98);
    vec3 emberHot = vec3(1.52, 0.44, 0.12);
    vec3 redStarL = vec3(1.58, 0.48, 0.18);

    float nAblate = textureLod(noise3dTex, hitP * 2.10 + vec3(timeSec * 0.65, -timeSec * 0.42, 0.17), 0.0).r;
    float nSpark  = textureLod(noise3dTex, hitP * 4.80 - vec3(timeSec * 0.95, timeSec * 0.55, 0.31), 0.0).g;
    float sliceTurb = 0.56 + 0.84 * smoothstep(0.18, 0.88, nAblate * 0.58 + nSpark * 0.42);

    vec3 sliceCol = vec3(0.0);
    vec3 sliceEmit = vec3(0.0);
    if (sliceHalo > 0.004) {
        float sideSign = smoothstep(-sliceW * 1.4, sliceW * 1.4, sd);
        vec3 edgeTint = mix(iceCyan, emberHot, sideSign * 0.84);
        vec3 coreTint = mix(edgeTint, starW, stSaturate(sliceCore * 0.88));
        float backMul = isBackFace ? 0.62 : 1.0;
        sliceCol  = (coreTint * (sliceCore * 4.50) + edgeTint * (sliceHalo * 1.15)) * sliceTurb * backMul;
        sliceEmit = (coreTint * (sliceCore * 3.65) + edgeTint * (sliceHalo * 0.78)) * sliceTurb * backMul;
    }

    // ── B. 泡外完好活体巨行星（NASA Juno 级丝滑高速赤道急流大气条带 + 厚重暗面与晨昏线） ──
    if (sd > -0.025) {
        if (isBackFace) {
            outCol = sliceCol;
            outEmit = sliceEmit;
            outAlpha = stSaturate(sliceCore * 0.85 + sliceHalo * 0.25);
            return;
        }

        float lat = dot(nOut, pUp);
        float px = dot(nOut, pU);
        float py = dot(nOut, pV);
        float lon = stSafeAtan(py, px) + timeSec * 0.032;
        float rLat = sqrt(max(1.0 - lat * lat, 0.0));
        vec3 rotN = pU * (cos(lon) * rLat) + pV * (sin(lon) * rLat) + pUp * lat;

        // 强各向异性赤道拉伸流场（沿经度顺滑流动，彻底消灭斑驳迷彩感，还原真实气态巨行星急流！）
        vec3 flowPos = vec3(cos(lon) * rLat * 1.15, lat * 4.4, sin(lon) * rLat * 1.15);
        vec4 fCoarse = textureLod(noise3dTex, flowPos * 0.62 + vec3(0.11, 0.27, 0.43), 0.0);
        vec3 shear   = vec3((fCoarse.r - 0.5) * 0.34, (fCoarse.g - 0.5) * 0.14, (fCoarse.b - 0.5) * 0.34);
        vec4 fMid    = textureLod(noise3dTex, flowPos * 1.35 + shear, 0.0);
        vec4 fFine   = textureLod(noise3dTex, flowPos * 3.10 - shear * 0.7, 0.0);

        float jetShift = (fCoarse.r - 0.5) * 0.095 + (fMid.g - 0.5) * 0.042 + (fFine.b - 0.5) * 0.016;
        float bLat = lat + jetShift;

        float bandA = 0.5 + 0.5 * sin(bLat * 24.0 + 0.5);
        float bandB = 0.5 + 0.5 * cos(bLat * 52.0 - 1.1 + fMid.r * 1.3);
        float bandC = 0.5 + 0.5 * sin(bLat * 108.0 + fFine.g * 1.8);
        float zoneVal = clamp(bandA * 0.56 + bandB * 0.28 + bandC * 0.16, 0.0, 1.0);

        // 南热带椭圆反气旋红风暴眼
        vec2 stormDelta = vec2(stSafeAtan(sin(lon + 0.62), cos(lon + 0.62)) * 1.55, (lat + 0.22) * 3.35);
        float stormR = length(stormDelta);
        float stormMask = exp(-(stormR * stormR) * 20.0);
        float stormSwirl = 0.5 + 0.5 * sin(stormR * 30.0 - stSafeAtan(stormDelta.y, stormDelta.x) * 2.0 + fMid.b * 2.5);

        vec3 darkBelt  = vec3(0.065, 0.024, 0.018);
        vec3 rustBelt  = vec3(0.34,  0.115, 0.055);
        vec3 amberZone = vec3(0.74,  0.37,  0.17);
        vec3 creamHigh = vec3(0.95,  0.76,  0.58);
        vec3 stormRed  = vec3(0.84,  0.20,  0.085);

        vec3 albedo = mix(darkBelt, rustBelt, smoothstep(0.08, 0.42, zoneVal));
        albedo = mix(albedo, amberZone, smoothstep(0.38, 0.72, zoneVal));
        albedo = mix(albedo, creamHigh, smoothstep(0.70, 0.96, zoneVal));
        albedo = mix(albedo, mix(stormRed, creamHigh, stormSwirl * 0.35), stormMask * 0.85);
        albedo = mix(albedo, vec3(0.11, 0.075, 0.082), smoothstep(0.68, 0.96, abs(lat)) * 0.68);

        // 真实 3D 红巨星光照 + 动态星环投影阴影
        vec3 toStar = ST_BETA_STAR_POS - hitP;
        float starDist = max(length(toStar), 0.5);
        vec3 lightDir = toStar / starDist;
        float NdotL = dot(nOut, lightDir);

        float ringShadow = 1.0;
        float tShRing = stIntersectPlane(hitP + nOut * 0.01, lightDir, ST_BETA_PLANET_POS, pUp);
        if (tShRing > 0.02 && tShRing < starDist) {
            vec3 pSh = hitP + lightDir * tShRing;
            float rSh = length(pSh - ST_BETA_PLANET_POS);
            if (rSh > ST_BETA_RING_IN && rSh < ST_BETA_RING_OUT) {
                float ringStillAlive = (bubbleR > 0.02) ? smoothstep(bubbleR - 0.10, bubbleR + 0.14, length(pSh)) : 1.0;
                float shAz = stSafeAtan(dot(pSh - ST_BETA_PLANET_POS, pV), dot(pSh - ST_BETA_PLANET_POS, pU));
                vec3 dummyAlb;
                float shDens = stEvalRingOpticalDensity(rSh, shAz, timeSec, noise3dTex, dummyAlb);
                ringShadow = 1.0 - shDens * 0.90 * ringStillAlive;
            }
        }

        // 更犀利高级的《星际穿越》级昼夜晨昏线与深沉压迫暗面！
        float diffWrap = smoothstep(-0.10, 0.68, NdotL);
        float termWarm = exp(-pow((NdotL - 0.04) / 0.18, 2.0)) * smoothstep(-0.16, 0.05, NdotL);
        vec3 directCol = albedo * redStarL * (diffWrap * 1.48 * ringShadow * starAlive);
        vec3 termCol   = albedo * vec3(1.52, 0.24, 0.05) * (termWarm * 0.62 * ringShadow * starAlive);

        float fres = stSafePow(1.0 - mu, 4.6);
        float rimLit = smoothstep(-0.18, 0.48, NdotL) * starAlive;
        vec3 atmoRim = mix(vec3(0.24, 0.032, 0.028), vec3(1.52, 0.50, 0.18), rimLit) * (fres * (0.10 + 0.92 * rimLit));
        vec3 nightAmb = albedo * vec3(0.022, 0.006, 0.008) * (0.30 + 0.70 * starAlive);

        // 迫近泡壁强切伦科夫冰青逆光照亮行星云层
        vec3 bubbleLit = vec3(0.0);
        if (bubbleR > 0.35 && sd < 2.2) {
            vec3 toBubble = normalize(-hitP);
            float bFacing = smoothstep(-0.22, 0.85, dot(nOut, toBubble));
            float bFalloff = exp(-max(sd, 0.0) / 0.72);
            float bBurst = 1.0 + 1.40 * starKillFlash;
            bubbleLit = albedo * mix(iceCyan, starW, 0.30) * (bFacing * bFalloff * 1.72 * bBurst)
                      + iceCyan * (fres * bFalloff * 1.05 * bBurst);
        }

        float liveMask = smoothstep(-0.025, 0.025, sd);
        vec3 liveCol = directCol + termCol + atmoRim + nightAmb + bubbleLit;
        outCol = liveCol * liveMask + sliceCol;
        outEmit = (atmoRim * 0.22 + bubbleLit * 0.50) * liveMask + sliceEmit;
        outAlpha = max(liveMask, stSaturate(sliceCore * 0.94 + sliceHalo * 0.32));
        return;
    }

    // ── C. 泡内真 3D Voronoi 晶裂星骸崩碎瓦解（暗黑晶甲内芯 + 极锐边缘烧蚀火线 + 球形高斯针尖星尘，0% 白纸片/方块/硬裁边！） ──
    float pen = max(-sd, 0.0);
    if (pen > 2.85) {
        outCol = sliceCol;
        outEmit = sliceEmit;
        outAlpha = stSaturate(sliceCore * 0.85);
        return;
    }
    float penTailFade = 1.0 - smoothstep(2.10, 2.82, pen);

    vec3 drift = normalize(hitP + vec3(1.0e-4)) * (pen * 0.28) + vec3(0.0, timeSec * 0.16, 0.0);
    vec4 vorCoarse = stVoronoiShard3D(hitP * 2.55 - drift);
    vec4 vorFine   = stVoronoiShard3D(hitP * 6.40 - drift * 1.55);

    float crackMain = vorCoarse.x;
    float shardId   = vorCoarse.y;
    float rimBand   = vorCoarse.z;
    float crackSub  = vorFine.x;
    float subId     = vorFine.y;

    float dissolveThr  = smoothstep(0.06, 1.52, pen);
    float shardSolid   = smoothstep(dissolveThr - 0.07, dissolveThr + 0.04, shardId);
    float shardRemnant = smoothstep(dissolveThr - 0.28, dissolveThr + 0.02, shardId * 0.65 + subId * 0.35);

    // 关键修复：烧蚀炽光严格锁定在濒死碎甲的边缘轮廓带 (rimBand)，碎甲内芯保持深邃暗蓝黑曜，0% 实心白纸片！
    float dyingShard = smoothstep(dissolveThr - 0.14, dissolveThr - 0.01, shardId)
                     * (1.0 - smoothstep(dissolveThr + 0.02, dissolveThr + 0.14, shardId));
    float shatterEdgeBurn = dyingShard * (rimBand * 0.85 + crackMain * 0.65);

    // 真 3D 球形高斯针尖星骸碎钻（两尺度，0% 立方方块！）
    float emberMote = (stShardSparkMote3D(hitP - drift * 1.65, 11.5, 0.24)
                     + stShardSparkMote3D(hitP - drift * 2.30, 21.0, 0.22) * 0.65)
                    * smoothstep(0.08, 0.45, pen) * exp(-pen * 0.78);
    float dustWisp  = smoothstep(0.54, 0.92, textureLod(noise3dTex, (hitP - drift) * 3.4, 0.0).r)
                    * (1.0 - shardSolid * 0.75) * smoothstep(0.08, 0.45, pen) * exp(-pen * 0.95);

    float backDim = isBackFace ? 0.56 : 1.0;
    float rimEdge = stSafePow(1.0 - mu, 2.8);

    // 暗黑黑曜晶化死甲内芯 + 碎块微弱冷青掠射反光
    vec3 obsidianShard = vec3(0.010, 0.032, 0.072) * (0.42 + 0.58 * rimEdge) * shardSolid * exp(-pen * 0.42)
                       + vec3(0.025, 0.11, 0.22) * (dyingShard * (1.0 - rimBand) * 0.35 * exp(-pen * 0.55));
    // 锐利切伦科夫冰青×炽白多边形裂纹骨架
    float mainCrackGlow = crackMain * shardRemnant * exp(-pen * 0.78);
    float subCrackGlow  = crackSub  * shardSolid   * exp(-pen * 0.95) * 0.52;
    vec3 crackCol = mix(deepBlue, iceCyan, 0.52 + 0.48 * crackMain) * ((mainCrackGlow + subCrackGlow) * 1.75)
                  + mix(iceCyan, starW, 0.74) * (shatterEdgeBurn * 3.10 * exp(-pen * 0.48));
    // 崩碎剥离的针尖星骸光钻与幽蓝星尘余烬
    vec3 dustCol = mix(deepBlue, iceCyan, 0.64) * (dustWisp * 0.48)
                 + mix(iceCyan, starW, 0.78) * (emberMote * 2.85);

    vec3 disCol  = (obsidianShard + crackCol + dustCol) * (backDim * penTailFade);
    vec3 disEmit = (crackCol * 0.90 + mix(iceCyan, starW, 0.78) * (emberMote * 2.25)) * (backDim * penTailFade);

    float disAlpha = clamp((shardSolid * (isBackFace ? 0.52 : 0.90) * exp(-pen * 0.36)
                         + shatterEdgeBurn * 0.72 + mainCrackGlow * 0.40 + emberMote * 0.45) * penTailFade, 0.0, 0.96);

    outCol = disCol + sliceCol;
    outEmit = disEmit + sliceEmit;
    outAlpha = max(disAlpha, stSaturate(sliceCore * 0.92));
}

// ─────────────────────────── 4. 半透明冰环着色 + 泡壁电离火刃与泡内晶屑崩解 ───────────────────────────

void stShadeGasGiantRing(
    vec3 ro,
    vec3 rd,
    vec3 pUp,
    vec3 pU,
    vec3 pV,
    float bubbleR,
    float starAlive,
    float starKillFlash,
    float timeSec,
    sampler3D noise3dTex,
    out float outHitT,
    out vec3 outCol,
    out vec3 outEmit,
    out float outAlpha,
    out bool outIsOutside
) {
    outHitT = 1.0e5;
    outCol = vec3(0.0);
    outEmit = vec3(0.0);
    outAlpha = 0.0;
    outIsOutside = true;

    float tRing = stIntersectPlane(ro, rd, ST_BETA_PLANET_POS, pUp);
    if (tRing <= 0.05) {
        return;
    }
    vec3 pRing = ro + rd * tRing;
    vec3 rel = pRing - ST_BETA_PLANET_POS;
    float rRing = length(rel);
    if (rRing <= ST_BETA_RING_IN || rRing >= ST_BETA_RING_OUT) {
        return;
    }

    float azim = stSafeAtan(dot(rel, pV), dot(rel, pU));
    vec3 ringAlbedo;
    float baseDens = stEvalRingOpticalDensity(rRing, azim, timeSec, noise3dTex, ringAlbedo);
    if (baseDens <= 0.004) {
        return;
    }

    outHitT = tRing;
    float sd = (bubbleR > 0.02) ? (length(pRing) - bubbleR) : 100.0;
    outIsOutside = (sd >= -0.02);

    vec3 iceCyan  = vec3(0.12, 0.88, 1.00);
    vec3 deepBlue = vec3(0.02, 0.18, 0.86);
    vec3 starW    = vec3(1.00, 0.99, 0.98);
    vec3 emberHot = vec3(1.52, 0.44, 0.14);
    vec3 redStarL = vec3(1.52, 0.48, 0.22);

    // 真实行星本影切割星环（带真实红巨星角半径物理软半影 Penumbra，绝不切出死硬直线！）
    vec3 toStar = ST_BETA_STAR_POS - pRing;
    float distStar = max(length(toStar), 0.5);
    vec3 lightDir = toStar / distStar;
    float planetShadow = 1.0;
    vec3 ocPl = pRing - ST_BETA_PLANET_POS;
    float projPl = dot(-ocPl, lightDir);
    if (projPl > 0.0) {
        float perpDist = length(ocPl + lightDir * projPl);
        // 半影过渡宽由红巨星真实半径投影决定，平滑如真实太空实拍！
        float penumbraW = max(ST_BETA_STAR_R * (projPl / distStar) * 0.65, 0.24);
        float shMask = 1.0 - smoothstep(ST_BETA_PLANET_R - penumbraW, ST_BETA_PLANET_R + penumbraW, perpDist);
        vec3 pOcc = pRing + lightDir * projPl;
        float occAlive = (bubbleR > 0.02) ? smoothstep(bubbleR - 0.55, bubbleR + 0.14, length(pOcc)) : 1.0;
        planetShadow = 1.0 - 0.92 * shMask * occAlive;
    }

    // 泡壁切开星环的耀眼汽化刀锋火花线
    float sliceW = 0.075;
    float absSd = abs(sd);
    float sliceCore = (bubbleR > 0.25) ? exp(-(absSd * absSd) / (sliceW * sliceW * 0.34)) : 0.0;
    float sliceHalo = (bubbleR > 0.25) ? exp(-absSd / (sliceW * 2.10)) : 0.0;
    float nSpark = textureLod(noise3dTex, pRing * 4.2 + vec3(timeSec * 0.88, -timeSec * 0.52, 0.23), 0.0).r;
    float sparkBoost = 0.55 + 1.05 * smoothstep(0.22, 0.88, nSpark);

    vec3 sliceCol = vec3(0.0);
    vec3 sliceEmit = vec3(0.0);
    if (sliceHalo > 0.004) {
        vec3 sTint = mix(iceCyan, emberHot, smoothstep(-sliceW, sliceW, sd) * 0.72);
        vec3 cTint = mix(sTint, starW, stSaturate(sliceCore * 0.88));
        sliceCol  = (cTint * (sliceCore * 4.8) + sTint * (sliceHalo * 1.25)) * baseDens * sparkBoost;
        sliceEmit = (cTint * (sliceCore * 3.9) + sTint * (sliceHalo * 0.88)) * baseDens * sparkBoost;
    }

    if (sd >= -0.02) {
        float phaseFwd = 0.65 + 0.48 * stSafePow(stSaturate(dot(rd, lightDir)), 3.0);
        vec3 litRing = ringAlbedo * redStarL * (1.12 * phaseFwd * planetShadow * starAlive)
                     + ringAlbedo * vec3(0.022, 0.007, 0.009) * (0.30 + 0.70 * starAlive);
        if (bubbleR > 0.35 && sd < 2.2) {
            float bFall = exp(-max(sd, 0.0) / 0.68);
            litRing += ringAlbedo * mix(iceCyan, starW, 0.28) * (bFall * (1.42 + 1.25 * starKillFlash));
        }
        float liveW = smoothstep(-0.02, 0.025, sd);
        outCol   = litRing * liveW + sliceCol;
        outEmit  = (litRing * 0.14) * liveW + sliceEmit;
        outAlpha = max(baseDens * 0.86 * liveW, stSaturate(sliceCore * baseDens * 1.5));
    } else {
        // 泡内星环迅速崩碎为璀璨稀疏的冰青碎钻与断续星骸丝，绝不做整片青色大理石雾！
        float pen = -sd;
        if (pen > 2.15) {
            outCol = sliceCol;
            outEmit = sliceEmit;
            outAlpha = stSaturate(sliceCore * baseDens);
            return;
        }
        float rTailFade = 1.0 - smoothstep(1.55, 2.12, pen);
        vec4 vor = stVoronoiShard3D(pRing * 3.4 - vec3(0.0, timeSec * 0.20, 0.0));
        float dThr = smoothstep(0.04, 1.25, pen);
        float shardKeep = smoothstep(dThr - 0.08, dThr + 0.05, vor.y);
        float dyingR = smoothstep(dThr - 0.14, dThr - 0.01, vor.y) * (1.0 - smoothstep(dThr + 0.02, dThr + 0.13, vor.y));
        float burnEdge = dyingR * (vor.z * 0.85 + vor.x * 0.65);
        float mote = stShardSparkMote3D(pRing - vec3(0.0, timeSec * 0.35, 0.0), 14.0, 0.26) * exp(-pen * 0.95);
        float fade = exp(-pen * 1.15) * rTailFade;

        vec3 disCol = vec3(0.010, 0.036, 0.078) * (shardKeep * baseDens * fade * 0.85)
                    + mix(deepBlue, iceCyan, 0.65) * (vor.x * shardKeep * baseDens * fade * 1.45)
                    + mix(iceCyan, starW, 0.74) * ((burnEdge * 2.40 + mote * 2.80) * baseDens * fade);
        outCol   = disCol + sliceCol;
        outEmit  = disCol * 0.80 + sliceEmit;
        outAlpha = clamp((shardKeep * 0.48 + burnEdge * 0.60 + mote * 0.45) * baseDens * fade + sliceCore * baseDens, 0.0, 0.88);
    }
}

// ─────────────────────────── 5. 3D 真光追红巨星（熔岩级高对比对流米粒 + 深血红边缘昏暗 + 丝绸体积日冕 + 晶裂熄灭！） ───────────────────────────

void stEvalBetaCrimsonStar(
    vec3 ro,
    vec3 rd,
    float bubbleR,
    float timeSec,
    float angFoot,
    sampler3D noise3dTex,
    out float outHitT,
    out vec3 outCol,
    out vec3 outEmit,
    out float outAlpha,
    out bool outIsOutside
) {
    outHitT = 1.0e5;
    outCol = vec3(0.0);
    outEmit = vec3(0.0);
    outAlpha = 0.0;
    outIsOutside = true;

    vec3 oc = ro - ST_BETA_STAR_POS;
    float bDot = dot(oc, rd);
    vec3 closestP = ro + rd * max(-bDot, 0.0);
    float distCenter = length(closestP - ST_BETA_STAR_POS);

    if (distCenter > ST_BETA_STAR_R * 2.60) {
        return;
    }

    vec3 iceCyan   = vec3(0.12, 0.88, 1.00);
    vec3 deepBlue  = vec3(0.02, 0.18, 0.88);
    vec3 starW     = vec3(1.00, 0.99, 0.98);
    vec3 coronaRed = vec3(1.52, 0.20, 0.038);
    vec3 photHot   = vec3(3.85, 1.58, 0.42);   // 核聚变炽烈白金橙耀斑核心！
    vec3 photMid   = vec3(1.92, 0.22, 0.036);  // 滚烫血红对流胞
    vec3 photDark  = vec3(0.18, 0.010, 0.004); // 深邃磁星斑与黑体边缘昏暗

    vec2 hit = stIntersectSphere(ro, rd, ST_BETA_STAR_POS, ST_BETA_STAR_R);
    float tCorona = max(-bDot, 0.1);
    outHitT = (hit.x > 0.05) ? hit.x : tCorona;

    // 丝绸级顺滑体积赤红日冕（彻底去除硬毛刺刷子感！）
    float rNorm = distCenter / ST_BETA_STAR_R;
    float coronaSoft = exp(-max(rNorm - 0.96, 0.0) * 3.45) * smoothstep(2.60, 0.98, rNorm);
    vec3 cDir = normalize(closestP - ST_BETA_STAR_POS + vec3(1.0e-5));
    float nCorA = textureLod(noise3dTex, cDir * 1.45 + vec3(timeSec * 0.10, -timeSec * 0.07, rNorm * 0.35), 0.0).r;
    float nCorB = textureLod(noise3dTex, cDir * 2.85 - vec3(timeSec * 0.15, timeSec * 0.11, rNorm * 0.65), 0.0).g;
    float plumes = 0.68 + 0.54 * smoothstep(0.22, 0.88, nCorA * 0.62 + nCorB * 0.38);

    float sdCor = (bubbleR > 0.02) ? (length(closestP) - bubbleR) : 100.0;
    float corAlive = smoothstep(-0.08, 0.18, sdCor);
    float corSlice = (bubbleR > 0.25) ? exp(-(sdCor * sdCor) / (0.11 * 0.11)) : 0.0;

    vec3 coronaCol  = coronaRed * (coronaSoft * plumes * 0.72 * corAlive)
                    + mix(iceCyan, starW, 0.50) * (coronaSoft * corSlice * 2.10 * plumes);
    vec3 coronaEmit = coronaRed * (coronaSoft * plumes * 0.55 * corAlive)
                    + mix(iceCyan, starW, 0.60) * (coronaSoft * corSlice * 1.75 * plumes);

    if (hit.y <= 0.05) {
        outCol = coronaCol;
        outEmit = coronaEmit;
        outAlpha = 0.0;
        outIsOutside = (sdCor >= 0.0);
        return;
    }

    vec3 surfCol = vec3(0.0);
    vec3 surfEmit = vec3(0.0);
    float surfAlpha = 0.0;
    bool frontOutside = false;

    for (int passIdx = 0; passIdx < 2; passIdx++) {
        bool isBack = (passIdx == 0);
        float tHit = isBack ? hit.y : hit.x;
        if (tHit <= 0.05) {
            continue;
        }
        vec3 p = ro + rd * tHit;
        vec3 n = normalize(p - ST_BETA_STAR_POS);
        float mu = stSaturate(abs(dot(n, -rd)));
        float sd = (bubbleR > 0.02) ? (length(p) - bubbleR) : 100.0;
        if (!isBack && sd >= -0.025) {
            frontOutside = true;
        }

        float sliceW = 0.082;
        float sCore = (bubbleR > 0.25) ? exp(-(sd * sd) / (sliceW * sliceW * 0.34)) : 0.0;
        float sHalo = (bubbleR > 0.25) ? exp(-abs(sd) / (sliceW * 2.2)) : 0.0;
        float nTur = textureLod(noise3dTex, p * 2.8 + vec3(timeSec * 0.72, -timeSec * 0.45, 0.13), 0.0).r;
        vec3 sTint = mix(iceCyan, photHot, smoothstep(-sliceW, sliceW, sd) * 0.65);
        vec3 sCol  = (mix(sTint, starW, stSaturate(sCore * 0.90)) * (sCore * 5.8) + sTint * (sHalo * 1.45))
                   * (0.65 + 0.65 * nTur) * (isBack ? 0.62 : 1.0);
        vec3 sEmit = sCol * 0.88;

        vec3 pCol = vec3(0.0);
        vec3 pEmit = vec3(0.0);
        float pAlpha = 0.0;

        if (sd > -0.025) {
            if (!isBack) {
                // 熔岩级高对比红巨星光球：深炭红黑子 + 滚烫血红对流胞 + 耀斑白炽裂脉 + 强物理边缘昏暗！
                vec4 gA = textureLod(noise3dTex, n * 2.2 + vec3(timeSec * 0.08, -timeSec * 0.05, 0.17), 0.0);
                vec3 gWarp = (gA.xyz - 0.5) * 0.48;
                vec4 gB = textureLod(noise3dTex, n * 5.0 + gWarp + vec3(0.0, timeSec * 0.12, 0.0), 0.0);
                vec4 gC = textureLod(noise3dTex, n * 10.5 - gWarp * 0.75, 0.0);

                float gran = clamp(gB.r * 0.50 + gC.g * 0.34 + gA.b * 0.16, 0.0, 1.0);
                float hotVeins = stSafePow(smoothstep(0.42, 0.92, gran), 1.45);
                float sunspot  = smoothstep(0.58, 0.84, gA.r * 0.62 + gB.b * 0.38);

                // 强黑体边缘昏暗（中心灼烈炽橘白，外缘深沉血暗红，立体球感直接封神！）
                float limb = 0.12 + 0.88 * stSafePow(mu, 0.82);
                float temp = clamp((0.26 + 0.92 * hotVeins - 0.52 * sunspot) * limb, 0.01, 1.0);

                vec3 photCol = mix(photDark, photMid, smoothstep(0.02, 0.44, temp));
                photCol = mix(photCol, photHot, smoothstep(0.42, 0.92, temp));
                // 边缘极细血红大气红边
                photCol += vec3(1.10, 0.14, 0.025) * (stSafePow(1.0 - mu, 4.2) * 0.48 * (0.45 + 0.55 * hotVeins));

                if (bubbleR > 0.35 && sd < 1.2) {
                    float bProx = exp(-max(sd, 0.0) / 0.42);
                    photCol = mix(photCol, mix(iceCyan, starW, 0.50) * 2.6, bProx * 0.48);
                }

                float liveM = smoothstep(-0.025, 0.025, sd);
                pCol   = photCol * liveM + sCol;
                pEmit  = photCol * (0.68 * liveM) + sEmit;
                pAlpha = max(liveM, stSaturate(sCore * 0.94));
            } else {
                pCol = sCol;
                pEmit = sEmit;
                pAlpha = stSaturate(sCore * 0.82);
            }
        } else {
            // 泡内半颗红巨星迅速 Voronoi 晶裂解体熄灭（仅边缘带燃炽冰青，0% 实心白纸片与方块！）
            float pen = -sd;
            if (pen < 2.15) {
                float sTailFade = 1.0 - smoothstep(1.55, 2.12, pen);
                vec3 drift = normalize(p + vec3(1.0e-4)) * (pen * 0.32) + vec3(timeSec * 0.18, 0.0, 0.0);
                vec4 vor = stVoronoiShard3D(p * 3.1 - drift);
                float dThr = smoothstep(0.04, 1.25, pen);
                float aliveShard = smoothstep(dThr - 0.07, dThr + 0.04, vor.y);
                float dyingS = smoothstep(dThr - 0.14, dThr - 0.01, vor.y) * (1.0 - smoothstep(dThr + 0.02, dThr + 0.13, vor.y));
                float burnEdge = dyingS * (vor.z * 0.88 + vor.x * 0.65);
                float mote = stShardSparkMote3D(p - drift * 1.4, 13.5, 0.28) * exp(-pen * 0.95);
                float fade = exp(-pen * 1.25) * sTailFade;
                float bDim = isBack ? 0.52 : 1.0;

                vec3 ghostShell = vec3(0.009, 0.034, 0.088) * aliveShard * fade;
                vec3 ghostCrack = mix(deepBlue, iceCyan, 0.62) * (vor.x * aliveShard * fade * 1.95)
                                + mix(iceCyan, starW, 0.74) * ((burnEdge * 3.10 + mote * 2.95) * fade);
                pCol   = (ghostShell + ghostCrack) * bDim + sCol;
                pEmit  = (ghostCrack * 0.90) * bDim + sEmit;
                pAlpha = clamp((aliveShard * 0.78 + burnEdge * 0.65 + mote * 0.42) * fade * bDim + sCore * 0.92, 0.0, 0.95);
            } else {
                pCol = sCol;
                pEmit = sEmit;
                pAlpha = stSaturate(sCore * 0.85);
            }
        }

        surfCol   = pCol + surfCol * (1.0 - pAlpha);
        surfEmit  = pEmit + surfEmit * (1.0 - pAlpha);
        surfAlpha = pAlpha + surfAlpha * (1.0 - pAlpha);
    }

    outCol   = surfCol + coronaCol * (1.0 - surfAlpha * 0.78);
    outEmit  = surfEmit + coronaEmit * (1.0 - surfAlpha * 0.78);
    outAlpha = surfAlpha;
    outIsOutside = frontOutside;
}

// ─────────────────────────── 6. 精确前后分离 3D 恒星系渲染总入口（零双线重影、零穿帮！） ───────────────────────────

void stAccumLayer(inout vec3 dstCol, inout vec3 dstEmit, inout float dstA, vec3 srcCol, vec3 srcEmit, float srcA) {
    // src 位于 dst 前方时的标准前向复合
    dstCol  = srcCol  + dstCol  * (1.0 - srcA);
    dstEmit = srcEmit + dstEmit * (1.0 - srcA);
    dstA    = srcA    + dstA    * (1.0 - srcA);
}

void evalBetaStarSystemSplit(
    vec3 ro,
    vec3 rd,
    float bubbleR,
    float wallHitT,
    float timeSec,
    float angFoot,
    sampler3D noise3dTex,
    out vec3 outFrontCol,
    out vec3 outFrontEmit,
    out float outFrontAlpha,
    out vec3 outBackCol,
    out vec3 outBackEmit,
    out float outBackAlpha,
    out float outStarAlive
) {
    outFrontCol = vec3(0.0); outFrontEmit = vec3(0.0); outFrontAlpha = 0.0;
    outBackCol  = vec3(0.0); outBackEmit  = vec3(0.0); outBackAlpha  = 0.0;

    float starKillFlash;
    stEvalCrimsonStarAlive(bubbleR, outStarAlive, starKillFlash);

    vec3 pUp = stBetaPlanetAxis();
    vec3 pU, pV;
    stSafeOrthoBasis(pUp, pU, pV);

    // 1) 气态巨行星双面精确求交
    vec2 plHit = stIntersectSphere(ro, rd, ST_BETA_PLANET_POS, ST_BETA_PLANET_R);
    vec3 plBackCol = vec3(0.0), plBackEmit = vec3(0.0);
    float plBackA = 0.0; bool plBackOut = false;
    vec3 plFrontCol = vec3(0.0), plFrontEmit = vec3(0.0);
    float plFrontA = 0.0; bool plFrontOut = false;
    float tPlFront = 1.0e5;
    float tPlBack  = 1.0e5;

    if (plHit.y > 0.05) {
        tPlBack = plHit.y;
        stShadeGasGiantSurface(
            ro + rd * plHit.y, rd, pUp, pU, pV,
            bubbleR, outStarAlive, starKillFlash, timeSec, true, noise3dTex,
            plBackCol, plBackEmit, plBackA, plBackOut
        );
        if (plHit.x > 0.05) {
            tPlFront = plHit.x;
            stShadeGasGiantSurface(
                ro + rd * plHit.x, rd, pUp, pU, pV,
                bubbleR, outStarAlive, starKillFlash, timeSec, false, noise3dTex,
                plFrontCol, plFrontEmit, plFrontA, plFrontOut
            );
        }
    }

    // 2) 碎冰星环精确求交
    float tRing;
    vec3 ringCol, ringEmit;
    float ringA;
    bool ringOut;
    stShadeGasGiantRing(
        ro, rd, pUp, pU, pV,
        bubbleR, outStarAlive, starKillFlash, timeSec, noise3dTex,
        tRing, ringCol, ringEmit, ringA, ringOut
    );

    // 3) 红巨星精确求交
    float tStar;
    vec3 starCol, starEmit;
    float starA;
    bool starOut;
    stEvalBetaCrimsonStar(
        ro, rd, bubbleR, timeSec, angFoot, noise3dTex,
        tStar, starCol, starEmit, starA, starOut
    );

    // 4) 逐片元按严格 3D 物理深度（先远后近）分桶送入“泡前 (Front)”或“泡内/泡后 (Back)”：
    //    凡处于泡外且距离小于泡壁 wallHitT 的表面点，严格压在泡壁之前物理遮挡，彻底根治双线重影与硬跳变！
    //    为保证 4 件物体（星环/行星背/行星正/红星）顺序绝对严格，按距离做 4 元轻量由远及近插入排序。
    float ts[4];
    ts[0] = tStar;
    ts[1] = tPlBack;
    ts[2] = tRing;
    ts[3] = tPlFront;

    int order[4];
    order[0] = 0; order[1] = 1; order[2] = 2; order[3] = 3;
    // 由远及近冒泡排序（4 个元素仅 6 次比较，零开销！）
    for (int a = 0; a < 3; a++) {
        for (int b = a + 1; b < 4; b++) {
            if (ts[order[a]] < ts[order[b]]) {
                int tmp = order[a];
                order[a] = order[b];
                order[b] = tmp;
            }
        }
    }

    for (int k = 0; k < 4; k++) {
        int id = order[k];
        float curT = ts[id];
        if (curT >= 9.0e4) {
            continue;
        }
        vec3 cCol = vec3(0.0);
        vec3 cEmit = vec3(0.0);
        float cA = 0.0;
        bool isOut = false;

        if (id == 0) {
            cCol = starCol; cEmit = starEmit; cA = starA; isOut = starOut;
        } else if (id == 1) {
            cCol = plBackCol; cEmit = plBackEmit; cA = plBackA; isOut = plBackOut;
        } else if (id == 2) {
            cCol = ringCol; cEmit = ringEmit; cA = ringA; isOut = ringOut;
        } else {
            cCol = plFrontCol; cEmit = plFrontEmit; cA = plFrontA; isOut = plFrontOut;
        }

        if (cA <= 0.001 && stLuma(cCol) <= 0.0004) {
            continue;
        }

        // 只要命中点处于泡外 (isOut) 且位于泡壁正面之前（含未击中泡球时 wallHitT=1e5 的外围区域！），
        // 均严格压在泡壁及泡壁外晕之上，100% 彻底根治未吞噬行星脸上的双线重影！
        bool inFrontOfWall = isOut && (curT < wallHitT + 0.08);
        if (inFrontOfWall) {
            stAccumLayer(outFrontCol, outFrontEmit, outFrontAlpha, cCol, cEmit, cA);
        } else {
            stAccumLayer(outBackCol, outBackEmit, outBackAlpha, cCol, cEmit, cA);
        }
    }
}
