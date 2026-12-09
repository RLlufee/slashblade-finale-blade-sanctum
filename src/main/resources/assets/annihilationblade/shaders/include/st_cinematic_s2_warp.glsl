// =================================================================================================
// 星穹电影管线 Step 10.0：实拍天文全景深空库 & Act III 相对论 3D 星云/螺旋星系掠飞核心库
//   - 被 st_cinematic_s2 / st_cinematic_sanctum / st_cinematic_s3 共同复用，严禁嵌套 #moj_import；
//   - 全程使用显式解析 LOD + textureLod，零动态分支导数、零球面经度接缝、零 2D 塑料噪声团；
//   - 严格遵守纯线性 HDR 契约：outColor = 完整线性 HDR（含 alpha 透光掩码），outEmit = 仅超高能核心。
// =================================================================================================

// ─────────────────────────── 1. 球面实拍全景解析 UV 与无接缝解析 LOD ───────────────────────────

vec2 stEquirectUv(vec3 d) {
    float u = fract(stSafeAtan(d.z, d.x) * (1.0 / ST_TAU) + 0.5);
    float v = clamp(acos(clamp(d.y, -1.0, 1.0)) * (1.0 / ST_PI), 0.0015, 0.9985);
    return vec2(u, v);
}

float stEquirectLod(vec3 d, float angFoot, float panoWidth) {
    float cosLat = max(sqrt(max(1.0 - d.y * d.y, 0.0)), 0.14);
    float texels = (angFoot * (1.0 / ST_TAU)) * panoWidth / cosLat;
    return clamp(log2(max(texels, 1.0)), 0.0, 6.0);
}

// 物理多普勒光色偏移（蓝移推向炽白/冰青，红移推向熔金/深琥珀赤，保留纯净黑体光谱）
vec3 stRelativisticDopplerRgb(vec3 col, float gShift) {
    float g = clamp(gShift, 0.35, 2.85);
    float bShift = smoothstep(1.02, 2.25, g);
    float rShift = smoothstep(0.98, 0.42, g);
    vec3 blueTint = mix(vec3(1.0), vec3(0.68, 0.90, 1.38), bShift * 0.72);
    vec3 redTint  = mix(vec3(1.0), vec3(1.42, 0.76, 0.34), rShift * 0.80);
    // 高蓝移区核心平滑趋向星白，避免通道单边过饱和
    float l = stLuma(col);
    vec3 shifted = col * blueTint * redTint;
    shifted = mix(shifted, vec3(l) * vec3(0.84, 0.94, 1.06), bShift * 0.24);
    return max(shifted, vec3(0.0));
}

// ─────────────────────────── 2. 精密 3 层亚像素黑体星场 + 哈勃极深场微星系 ───────────────────────────

vec3 stSampleCrispStarLayer(vec3 d, float gridScale, float densityCut, float angFoot, float timeSec, float seedShift, sampler2D bbLut, out vec3 outSuperEmit) {
    outSuperEmit = vec3(0.0);
    vec3 cellF = d * gridScale;
    vec3 cell = floor(cellF);
    vec3 loc = fract(cellF) - 0.5;
    vec3 rnd = stHash33(cell + vec3(seedShift, seedShift * 1.37, seedShift * 0.73));
    if (rnd.x > densityCut) {
        return vec3(0.0);
    }
    vec3 jitter = (stHash33(cell * 1.91 + vec3(13.7, 5.3, 29.1)) - 0.5) * 0.58;
    vec3 delta = loc - jitter;
    float dist = length(delta);

    // 真实视角度直径：每颗恒星在屏幕上保持亚像素刀锋锐度，彻底消除白斑颗粒！
    float pixCell = max(angFoot * gridScale, 0.012);
    float mag = stSafePow(1.0 - rnd.x / max(densityCut, 1.0e-4), 2.4);
    float radius = mix(0.018, 0.068, mag) + pixCell * 0.42;
    float core = exp(-(dist * dist) / max(radius * radius * 0.28, 1.0e-5));
    float halo = exp(-dist / max(radius * 1.15, 1.0e-4)) * 0.16;

    // 黑体色温分布：蓝白 O/B 星、纯白 A 星、暖金 G/K 星与极少数赤橙 M 星
    float tempU = clamp(0.16 + 0.80 * stSafePow(rnd.y, 0.82), 0.04, 0.98);
    vec3 bb = max(stSanitize(textureLod(bbLut, vec2(tempU, 0.5), 0.0).rgb), vec3(0.05));
    bb = mix(bb, vec3(1.0), 0.18);

    float twinkle = 0.84 + 0.16 * sin(timeSec * (1.4 + rnd.z * 2.6) + rnd.y * ST_TAU);
    float brightness = (0.16 + 2.85 * mag * mag) * twinkle;

    // 仅最亮的极少数超巨星呈现微毫 4 芒衍射星芒
    vec3 spikeCol = vec3(0.0);
    if (mag > 0.74 && dist < 0.42) {
        vec3 tAxis;
        vec3 bAxis;
        stSafeOrthoBasis(d, tAxis, bAxis);
        vec2 p = vec2(dot(delta, tAxis), dot(delta, bAxis));
        float sp = (exp(-abs(p.y) / max(pixCell * 0.38, 0.004) - abs(p.x) * 8.5)
                  + exp(-abs(p.x) / max(pixCell * 0.38, 0.004) - abs(p.y) * 8.5))
                  * smoothstep(0.74, 0.98, mag) * max(1.0 - dist * 2.4, 0.0);
        spikeCol = bb * (sp * 1.45 * twinkle);
    }

    vec3 total = bb * ((core + halo) * brightness) + spikeCol;
    if (mag > 0.58) {
        outSuperEmit = total * smoothstep(0.58, 0.92, mag) * 0.85;
    }
    return total;
}

// 极远处哈勃深场微尘星系（0.2°~0.6° 极细微倾斜椭圆光斑，增加宇宙深空无垠层次）
vec3 stSampleDeepFieldGalaxies(vec3 d, float angFoot) {
    vec3 cell = floor(d * 14.0);
    vec3 loc = fract(d * 14.0) - 0.5;
    vec3 rnd = stHash33(cell * 2.31 + vec3(71.3, 19.7, 43.1));
    if (rnd.x > 0.11) {
        return vec3(0.0);
    }
    vec3 tAxis;
    vec3 bAxis;
    stSafeOrthoBasis(normalize(cell + 0.5), tAxis, bAxis);
    vec3 off = (rnd - 0.5) * 0.46;
    vec3 delta = loc - off;
    vec2 p = vec2(dot(delta, tAxis), dot(delta, bAxis));
    p = stRot2(rnd.y * ST_PI) * p;
    float aspect = mix(1.8, 3.8, rnd.z);
    p.y *= aspect;
    float r = length(p) / max(0.055 + angFoot * 3.0, 0.055);
    if (r > 2.2) {
        return vec3(0.0);
    }
    float bulge = exp(-r * r * 6.5) * 0.42 + exp(-r * 2.4) * 0.18;
    vec3 tint = mix(vec3(0.95, 0.76, 0.48), vec3(0.62, 0.84, 1.00), step(0.58, rnd.z));
    return tint * (bulge * smoothstep(2.2, 0.4, r) * 0.52);
}

// 统一实拍 360° 银河深空采样器（NASA/Hubble/Spitzer 全景底图 + 3 层精锐黑体星场 + 极深场微星系）
vec3 stSampleRealMilkyWaySky(
    sampler2D panoTex,
    sampler2D bbLut,
    vec3 dir,
    float angFoot,
    float timeSec,
    float seed,
    int envVariant,
    out vec3 outBrightEmit
) {
    vec3 d = normalize(dir);
    // 将银道面斜置 34° 斜贯 2.39:1 宽银幕，增强空间纵深与张力
    const mat3 galTilt = mat3(
         0.858, -0.352,  0.374,
         0.405,  0.902, -0.148,
        -0.285,  0.278,  0.917
    );
    vec3 gd = normalize(galTilt * d);

    // 1. 3072×1536 无接缝 NASA/Hubble/Spitzer 实拍银河全景（解析 LOD 彻底消灭接缝与极点闪烁）
    vec2 panoUv = stEquirectUv(gd);
    float panoLod = stEquirectLod(gd, angFoot, 3072.0);
    vec3 panoSrgb = stSanitize(textureLod(panoTex, panoUv, panoLod).rgb);
    vec3 panoLin = stSrgbToLinear(stSaturate3(panoSrgb));

    // 深空影院动态范围精调：压深纯黑幕底（守住天鹅绒黑位），保留金暖银核与蓝白星云暗尘裂谷对比！
    panoLin = pow(max(panoLin, vec3(0.0)), vec3(1.16)) * 1.18;

    // 四维度氛围精微区分（不破坏真实摄影底片质感）
    vec3 abyssFloor = vec3(0.00028, 0.00052, 0.00145);
    if (envVariant == 2) {
        abyssFloor = vec3(0.00055, 0.00038, 0.00085);
        panoLin *= vec3(1.16, 0.90, 0.78);
    } else if (envVariant == 3) {
        abyssFloor = vec3(0.00018, 0.00052, 0.00195);
        panoLin *= vec3(0.84, 0.96, 1.24);
    }

    // 2. 3 层亚像素黑体真星叠加（不同尺度的疏密层次 + 无重复旋转基底）
    const mat3 rotA = mat3(0.80, -0.44, 0.41, 0.48, 0.87, -0.06, -0.34, 0.25, 0.90);
    const mat3 rotB = mat3(0.62, 0.56, -0.55, -0.48, 0.82, 0.30, 0.62, 0.08, 0.78);
    vec3 emitA, emitB, emitC;
    vec3 starsA = stSampleCrispStarLayer(d,        28.0, 0.14, angFoot, timeSec, 1.7 + seed * 5.0, bbLut, emitA);
    vec3 starsB = stSampleCrispStarLayer(rotA * d, 58.0, 0.17, angFoot, timeSec * 0.8, 9.3 + seed * 7.0, bbLut, emitB);
    vec3 starsC = stSampleCrispStarLayer(rotB * d, 118.0, 0.21, angFoot, timeSec * 0.5, 23.1 + seed * 11.0, bbLut, emitC) * 0.52;

    vec3 deepGal = stSampleDeepFieldGalaxies(rotA * d, angFoot);

    vec3 totalSpace = abyssFloor + panoLin + starsA + starsB + starsC + deepGal;

    // 仅极亮银核高光点与超巨星写入 BrightEmit（普通星云暗部绝不溢出到 Bloom 糊灰！）
    float panoLuma = stLuma(panoLin);
    vec3 panoHot = panoLin * smoothstep(0.55, 1.45, panoLuma) * 0.45;
    outBrightEmit = max(emitA + emitB * 0.75 + emitC * 0.35 + panoHot, vec3(0.0));
    return max(totalSpace, vec3(0.0));
}

// ─────────────────────────── 3. Act III 真 3D 视差星云/哈勃螺旋星系平面卡片求交器 ───────────────────────────

// 在 3D 空间中放置一张真实天文摄影斜板（带近远平滑淡出、宽幅/圆形自适应柔边、高速擦肩动态模糊与多普勒色移）
void evalReal3DPhotoCard(
    sampler2D photoTex,
    vec3 ro,
    vec3 rd,
    vec3 center,
    vec3 planeNormal,
    vec3 planeUpHint,
    vec2 halfExtent,
    float brightness,
    float contrastPow,
    float beta,
    float focusBoost,
    float boxShapeMix,
    vec3 camFwd,
    out vec3 outCardCol,
    out vec3 outCardEmit,
    out float outHitT
) {
    outCardCol = vec3(0.0);
    outCardEmit = vec3(0.0);
    outHitT = 1.0e5;

    vec3 n = normalize(planeNormal);
    float denom = dot(rd, n);
    if (abs(denom) < 0.04) {
        return;
    }
    float t = dot(center - ro, n) / denom;
    if (t <= 0.45 || t > 12.4) {
        return;
    }
    vec3 hitP = ro + rd * t;
    vec3 rel = hitP - center;

    vec3 uAxis = normalize(cross(planeUpHint, n));
    vec3 vAxis = normalize(cross(n, uAxis));
    vec2 local = vec2(dot(rel, uAxis), dot(rel, vAxis)) / max(halfExtent, vec2(1.0e-3));
    if (abs(local.x) > 1.02 || abs(local.y) > 1.02) {
        return;
    }

    // STB 未翻转上传：v=0 位于图像顶部、v=1 位于图像底部，故须垂直翻转使山崖与尘柱正立！
    vec2 uv = vec2(local.x * 0.5 + 0.5, 0.5 - local.y * 0.5);
    // 自适应丝滑羽化：兼顾宽幅星云完整轮廓与彻底消除矩形边线
    float edgeR = length(local);
    float radialFade = 1.0 - smoothstep(0.64, 1.00, edgeR);
    float softRect = smoothstep(0.0, 0.25, uv.x) * smoothstep(1.0, 0.75, uv.x)
                   * smoothstep(0.0, 0.22, uv.y) * smoothstep(1.0, 0.78, uv.y);
    float wideEllip = 1.0 - smoothstep(0.76, 1.12, length(local * vec2(0.88, 0.96)));
    float mask = mix(radialFade * softRect, softRect * wideEllip, boxShapeMix);
    if (mask <= 0.002) {
        return;
    }

    // 距离解析 LOD（特写定焦区零降采，保留纤毫毕现的 4K 哈勃/JWST 恒星与星尘细节！）
    float baseLod = clamp(log2(max(t * 0.22, 1.0)), 0.0, 3.6);
    // 仅在高速冲刺掠过（beta > 0.18）时启用 3-tap 擦肩动态模糊，定焦特写严格零拖影！
    float speedBlur = smoothstep(0.18, 0.82, beta);
    float blurAmt = smoothstep(5.4, 1.1, t) * speedBlur * 0.026;
    vec2 smearDir = normalize(local + vec2(1.0e-4)) * blurAmt;
    vec3 s0 = stSrgbToLinear(stSaturate3(stSanitize(textureLod(photoTex, uv, baseLod).rgb)));
    vec3 photoLin = s0;
    if (blurAmt > 0.0008) {
        vec3 s1 = stSrgbToLinear(stSaturate3(stSanitize(textureLod(photoTex, clamp(uv - smearDir, vec2(0.002), vec2(0.998)), baseLod + 0.45).rgb)));
        vec3 s2 = stSrgbToLinear(stSaturate3(stSanitize(textureLod(photoTex, clamp(uv + smearDir * 0.55, vec2(0.002), vec2(0.998)), baseLod + 0.45).rgb)));
        photoLin = s0 * 0.56 + s1 * 0.28 + s2 * 0.16;
    }

    // 暗部自然透明（仅星云/星系光体显现，零黑盒遮挡背景实拍银河！）
    photoLin = pow(max(photoLin, vec3(0.0)), vec3(contrastPow));
    float luma = stLuma(photoLin);
    float lumGate = smoothstep(0.0028, 0.042, luma);

    // 独占深空舞台淡入淡出：定焦特写期（t ≈ 4.7..6.0）满血通透，下一站（t ≥ 13.7）100% 隐藏零叠穿！
    float nearFade = smoothstep(0.65, 2.20, t);
    float farFade = 1.0 - smoothstep(8.2, 11.8, t);
    float cosView = dot(rd, camFwd);
    float dopplerG = clamp(mix(1.0, 0.68 + 0.88 * cosView, speedBlur * 0.62), 0.55, 1.72);
    float gain = brightness * (1.0 + 0.14 * focusBoost);
    vec3 lit = stRelativisticDopplerRgb(photoLin, dopplerG) * (gain * mask * lumGate * nearFade * farFade);

    outCardCol = max(lit, vec3(0.0));
    // 仅明亮星系核/星云脊线进入 Bloom，特写期适度克制防过曝洗白细微星点
    outCardEmit = lit * smoothstep(0.38, 1.35, stLuma(lit)) * mix(0.54, 0.34, focusBoost);
    outHitT = t;
}

// ─────────────────────────── 4. 超锐稀疏相对论星流（对标 star_space.fsh warpField） ───────────────────────────

void evalCrispWarpField(
    vec2 pScreen,
    float angFoot,
    float travelPhase,
    float beta,
    float seed,
    sampler2D bbLut,
    out vec3 outStreakCol,
    out vec3 outStreakEmit
) {
    outStreakCol = vec3(0.0);
    outStreakEmit = vec3(0.0);

    float r = length(pScreen);
    if (r < 0.032) {
        return;
    }
    float ang = stSafeAtan(pScreen.y, pScreen.x);
    float normAng = fract(ang * (1.0 / ST_TAU));
    float zLog = log(max(r, 0.015));

    float speedGate = smoothstep(0.12, 0.55, beta);
    float centerGate = smoothstep(0.055, 0.24, r);
    // 外翼相对论星虹红移系数（中央蓝白头灯 → 外翼炽金琥珀）
    float wingRed = smoothstep(0.46, 1.08, r);

    for (int layer = 0; layer < 3; layer++) {
        float fl = float(layer);
        float sectors = (layer == 0) ? 96.0 : ((layer == 1) ? 156.0 : 220.0);
        float zFreq   = (layer == 0) ? 1.45 : ((layer == 1) ? 2.35 : 3.40);
        float speedM  = (layer == 0) ? 1.15 : ((layer == 1) ? 1.85 : 2.75);
        float sparse  = (layer == 0) ? 0.85 : ((layer == 1) ? 0.88 : 0.91); // 85%~91% 格子留空！守住深空纯净！

        float sF = normAng * sectors;
        float sIdx = mod(floor(sF), sectors);
        float sLoc = fract(sF) - 0.5;

        float zCoord = (zLog - travelPhase * speedM) * zFreq;
        float zIdx = floor(zCoord);
        float zLoc = fract(zCoord);

        vec3 rnd = stHash33(vec3(sIdx, zIdx, 17.3 + fl * 31.7 + seed * 13.0));
        if (rnd.x < sparse) {
            continue;
        }

        // 角向亚像素刀锋宽度（恒定 ~0.85px 线宽，绝不粗成圆锥块！）
        float angOff = (rnd.y - 0.5) * 0.58;
        float dAng = abs(sLoc - angOff);
        float cellArc = (ST_TAU * r) / sectors;
        float pxWidth = clamp(angFoot * 1.15 / max(cellArc, 1.0e-4), 0.014, 0.24);
        float thinLine = exp(-(dAng * dAng) / max(pxWidth * pxWidth * 0.42, 1.0e-5));

        float headPos = 0.22 + rnd.z * 0.56;
        float dZ = zLoc - headPos;
        float tailLen = mix(0.10, 0.46, beta) * (0.65 + 0.55 * rnd.y);
        float tail = smoothstep(-tailLen, 0.0, dZ) * (1.0 - smoothstep(0.0, 0.036, dZ));
        float head = exp(-(dZ * dZ) / max(0.00055 * (1.0 + beta * 1.4), 1.0e-5));

        // 黑体基底 + 物理相对论星虹色偏
        vec3 baseTint = max(stSanitize(textureLod(bbLut, vec2(clamp(0.32 + rnd.z * 0.64, 0.08, 0.98), 0.5), 0.0).rgb), vec3(0.2));
        vec3 starbow = mix(mix(vec3(0.62, 0.90, 1.00), vec3(1.00, 0.99, 0.98), 0.55), vec3(1.00, 0.68, 0.28), wingRed * 0.84);
        vec3 col = mix(baseTint, starbow, 0.62);

        float layerGain = (layer == 0) ? 1.00 : ((layer == 1) ? 0.68 : 0.42);
        float lum = (tail * 0.72 + head * 2.40) * thinLine * layerGain * centerGate * speedGate;
        outStreakCol += col * lum;
        outStreakEmit += col * (head * 1.95 + tail * 0.28) * thinLine * layerGain * centerGate * speedGate;
    }
}

// ─────────────────────────── 5. Act III 完整相对论星际掠飞主入口 ───────────────────────────

void evalRelativisticWarpV2(
    vec2 uv,
    vec3 rd,
    vec3 camRight,
    vec3 camUp,
    vec3 camFwd,
    float angFoot,
    float focusBoost,
    float beta,
    float travelPhase,
    float capturePull,
    float timeSec,
    float seed,
    int envVariant,
    sampler2D bbLut,
    sampler2D panoTex,
    sampler2D nebCliffsTex,
    sampler2D nebPillarTex,
    sampler2D galM51Tex,
    sampler2D galNgc300Tex,
    sampler2D galBarredTex,
    out vec3 outWarpCol,
    out vec3 outWarpEmit,
    out float outGodRayMask
) {
    vec3 warpAxis = camFwd;
    vec3 rawPerp = vec3(dot(rd, camRight), dot(rd, camUp), 0.0);
    float rawCos = max(dot(rd, warpAxis), 0.06);
    vec2 pScreen = rawPerp.xy / rawCos;

    float safeBeta = clamp(beta, 0.03, 0.94);
    float warpDrive = smoothstep(0.10, 0.65, safeBeta);

    // 1. 相对论光行差折射 + 真实 3072×1536 银河全景与 3 层精锐星场（定焦特写期 beta≈0.04 零变形、纯黑高对比衬托主角！）
    vec3 rdAber = stAberrationDir(rd, warpAxis, safeBeta * 0.72 * warpDrive);
    float cosTheta = dot(rd, warpAxis);
    float gamma = inversesqrt(max(1.0 - safeBeta * safeBeta, 0.06));
    float gShift = clamp(gamma * (1.0 + safeBeta * (cosTheta - 0.56) * 1.65), 0.42, 2.35);

    vec3 skyEmit = vec3(0.0);
    vec3 skyCol = stSampleRealMilkyWaySky(panoTex, bbLut, rdAber, angFoot * (0.85 + 0.32 * warpDrive), timeSec, seed, envVariant, skyEmit);
    skyCol = stRelativisticDopplerRgb(skyCol, mix(1.0, gShift, 0.44 * warpDrive));
    // 定焦特写期压深背景银河尘带（~0.44× 丝绒暗夜），令 4K 主角星云/星系立体悬浮且留白区中文科普卡极度清晰！
    float skyDim = mix(1.0, 0.44, stSaturate(focusBoost));
    float headlight = clamp(mix(1.0, 0.78 + 0.46 * smoothstep(-0.2, 0.98, cosTheta), warpDrive * 0.68), 0.65, 1.35);
    skyCol *= headlight * skyDim;
    skyEmit *= mix(1.0, 0.68, stSaturate(focusBoost));

    // 2. 沿真实 3D 宇宙航道巡礼 5 大 NASA/JWST/Hubble 真实深空奇观（宽裕 9.0 单位纵深间距，每站独立黄金分割特写！）
    //    自由 3D 相机视线直接使用 rd（Java 端平滑转向锁定目标并推近特写），camRo 与 Java 端严格同源！
    vec3 camRo = vec3(
        sin(travelPhase * 0.16 + seed * 4.0) * 0.24,
        cos(travelPhase * 0.13 + seed * 2.5) * 0.14,
        -travelPhase
    );

    vec3 cardsCol = vec3(0.0);
    vec3 cardsEmit = vec3(0.0);
    vec3 cCol, cEmit;
    float cHit;

    // 地标 1：JWST 船底座·宇宙悬崖 NGC 3324（1.714:1 宽幅，画面偏左、右侧留白展示中文科普档案卡）
    evalReal3DPhotoCard(
        nebCliffsTex, camRo, rd,
        vec3(-1.10, -0.10, -8.50),
        normalize(vec3(0.22, 0.05, 0.97)), vec3(0.0, 1.0, 0.0),
        vec2(3.60, 2.10), 1.48, 1.15, safeBeta, focusBoost, 0.56, camFwd,
        cCol, cEmit, cHit
    );
    cardsCol += cCol;
    cardsEmit += cEmit;

    // 地标 2：哈勃 船底座·神秘山星云尘柱 HH 901/902（1.429:1，画面偏右、左侧留白展示中文科普档案卡）
    evalReal3DPhotoCard(
        nebPillarTex, camRo, rd,
        vec3(1.15, 0.08, -17.50),
        normalize(vec3(-0.22, -0.05, 0.97)), vec3(0.04, 0.99, 0.0),
        vec2(3.00, 2.10), 1.46, 1.14, safeBeta, focusBoost, 0.52, camFwd,
        cCol, cEmit, cHit
    );
    cardsCol += cCol;
    cardsEmit += cEmit;

    // 地标 3：哈勃 涡状星系 M51 / NGC 5194（1:1 宏伟双臂旋涡，画面偏左、右侧留白展示中文科普档案卡）
    evalReal3DPhotoCard(
        galM51Tex, camRo, rd,
        vec3(-1.05, 0.06, -26.50),
        normalize(vec3(0.20, 0.24, 0.95)), vec3(0.10, 0.98, -0.14),
        vec2(2.75, 2.75), 1.66, 1.18, safeBeta, focusBoost, 0.0, camFwd,
        cCol, cEmit, cHit
    );
    cardsCol += cCol;
    cardsEmit += cEmit;

    // 地标 4：哈勃 猎犬座星系 NGC 4242（1:1 千万颗可分辨星团旋涡，画面偏右、左侧留白展示中文科普档案卡）
    evalReal3DPhotoCard(
        galNgc300Tex, camRo, rd,
        vec3(1.05, -0.05, -35.50),
        normalize(vec3(-0.20, -0.16, 0.96)), vec3(-0.08, 0.99, 0.08),
        vec2(2.85, 2.85), 1.78, 1.13, safeBeta, focusBoost, 0.0, camFwd,
        cCol, cEmit, cHit
    );
    cardsCol += cCol;
    cardsEmit += cEmit;

    // 地标 5：哈勃 天鹤座棒旋星系 IC 5201（1:1 斜倾星棒银河镜像，画面偏左、右侧留白展示中文科普档案卡）
    evalReal3DPhotoCard(
        galBarredTex, camRo, rd,
        vec3(-1.05, 0.05, -44.50),
        normalize(vec3(0.18, 0.18, 0.96)), vec3(0.06, 0.99, -0.10),
        vec2(3.15, 3.15), 1.84, 1.12, safeBeta, focusBoost, 0.0, camFwd,
        cCol, cEmit, cHit
    );
    cardsCol += cCol;
    cardsEmit += cEmit;

    // 3. 超锐稀疏相对论星流（仅冲刺段 beta > 0.12 时爆发，特写凝视期自动归零还画面绝对清澈！）
    vec3 streakCol, streakEmit;
    evalCrispWarpField(pScreen, angFoot, travelPhase * 0.42, safeBeta, seed, bbLut, streakCol, streakEmit);

    // 4. 尾段脱离跃迁（capturePull > 0.25）：前方黑暗宇宙浮现冷冽神秘的浑天大圣殿背光暗剪影 + 刀锋变形横芒！
    float godRayMask = 1.0;
    vec3 totalCol = skyCol + cardsCol + streakCol;
    vec3 totalEmit = skyEmit + cardsEmit + streakEmit;

    if (capturePull > 0.22) {
        float cPull = smoothstep(0.22, 1.0, capturePull);
        vec2 sCenter = vec2(0.05, -0.02);
        vec2 q = pScreen - sCenter;
        float qr = length(q);
        float ringR = mix(0.10, 0.32, stSafePow(cPull, 1.35));
        float ringThick = ringR * 0.12;
        vec2 qTilt = stRot2(-0.34) * q;
        float ellR = length(vec2(qTilt.x, qTilt.y * 2.25));
        float ringSil = 1.0 - smoothstep(ringThick * 0.55, ringThick * 1.15, abs(ellR - ringR));
        float innerRing = 1.0 - smoothstep(ringThick * 0.40, ringThick * 0.85, abs(length(vec2(qTilt.x * 1.45, qTilt.y)) - ringR * 0.58));
        float silhouette = max(ringSil, innerRing) * smoothstep(0.12, 0.72, cPull);

        // 巨构暗剪影沉稳遮黑背后星空，极细冷银蓝边缘微光（彻底告别粗黄卡通椭圆！）
        totalCol *= (1.0 - silhouette * 0.94);
        totalEmit *= (1.0 - silhouette * 0.96);
        godRayMask *= (1.0 - silhouette * 0.95);

        float dRim = (abs(ellR - ringR) - ringThick * 0.92) / max(ringR * 0.018, 0.0025);
        float rimGlow = exp(-(dRim * dRim)) * smoothstep(0.24, 0.90, cPull) * (0.45 + 0.55 * smoothstep(-0.3, 0.6, qTilt.x));
        float pinCore = exp(-(qr * qr) / max(ringR * ringR * 0.012, 1.0e-5)) * cPull * cPull;
        float horizGlint = exp(-abs(q.y) / max(0.0035 + 0.0022 * cPull, 0.0025) - abs(q.x) * (3.6 - 1.8 * cPull)) * stSafePow(cPull, 1.5);

        vec3 glintCol = mix(vec3(0.26, 0.86, 1.00), vec3(0.98, 0.99, 1.00), 0.72) * (pinCore * 4.2 + horizGlint * 1.85)
                      + vec3(0.42, 0.74, 0.98) * (rimGlow * 0.36);
        totalCol += glintCol;
        totalEmit += glintCol * 0.85;
    }

    // 5. S1 → S2 极速径向切入拉伸融合（仅在 3~5 帧交叠窗内激活）
    float s1Blend = stSaturate(CinematicBlend.y);
    if (CinematicBlend.x > 0.5 && CinematicBlend.x < 1.5 && s1Blend > 0.002) {
        vec2 toCenter = uv - vec2(0.5);
        float stretchAmp = (1.0 - s1Blend) * 0.085;
        vec3 s1ColSum = vec3(0.0);
        vec3 s1EmitSum = vec3(0.0);
        float wAcc = 0.0;
        for (int k = 0; k < 6; k++) {
            float fk = float(k) / 5.0;
            float w = 1.0 - fk * 0.55;
            vec2 sUv = clamp(uv - toCenter * stretchAmp * fk, vec2(0.001), vec2(0.999));
            s1ColSum += max(stSanitize(textureLod(Sampler3, sUv, 0.0).rgb), vec3(0.0)) * w;
            if (FrameMeta.z > 0.5) {
                s1EmitSum += max(stSanitize(textureLod(PrevSceneEmit, sUv, 0.0).rgb), vec3(0.0)) * w;
            }
            wAcc += w;
        }
        vec3 s1Col = s1ColSum / max(wAcc, 1.0e-4);
        vec3 s1Emit = s1EmitSum / max(wAcc, 1.0e-4);
        totalCol = mix(totalCol, s1Col, s1Blend);
        totalEmit = mix(totalEmit, s1Emit, s1Blend);
    }

    outWarpCol = max(stSanitize(totalCol), vec3(0.0));
    outWarpEmit = max(stSanitize(totalEmit), vec3(0.0));
    outGodRayMask = stSaturate(godRayMask);
}
