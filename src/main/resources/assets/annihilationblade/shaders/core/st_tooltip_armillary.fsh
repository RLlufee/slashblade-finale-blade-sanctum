#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// 星穹引擎 Step 8.3 视觉精雕版：掌中观测终端「星穹外域巨型发光浑天仪」独立 GPU 着色器
//   在 Pass 0 局部拷屏之前绘制于主 FBO，使外域呈现出电影级抗锯齿自发光天文奇观，
//   同时穿过液态玻璃厚倒角的弧段会被 Pass 3 自动 Snell 折射弯折、RGB 色散与水波联动！
//
//   核心六大视觉层次（严守 Step 7.5 纯深空蓝青金白色板，0% 粉紫，0 硬切矩形边）：
//     1. 零硬边纯径向深空星云气场 + 漂浮 4/8 芒呼吸星辰（外缘平滑归零至 0%，绝不糊死箱子格）；
//     2. 三层反旋高精抗锯齿发光浑天仪主环（144 细分游标 × 12 宫星金大针 × 4 极长罗盘针 × 内部双六边形/12 芒光网）；
//     3. 2 条带真实 3D 透视倾角（+28° / -24°）的立体斜椭圆星轨（含前后纵深明暗层次与高速巡游彗星节点）；
//     4. 双体引力环抱连轨（在双体模式下自外主环优雅环抱右侧/左侧黑洞观测舱，形成统一双体星象仪构图）；
//     5. 4 枚沿主外环巡游的双层反旋发光六芒星符（解析双三角 SDF + 菱星核 + 24° 切伦科夫渐隐彗星光尾）；
//     6. 边界视口安全柔淡（确保贴近屏幕边缘或局部视口边界绝不出现一刀切硬截断线）。
// =================================================================================================

uniform sampler2D Sampler0; // 64×64 Void-and-Cluster 蓝噪声（防暗部星云气场 8-bit 阶梯色带）

uniform vec2 OutSize;       // 外域局部视口物理像素尺寸 (armW, armH)
uniform vec4 PanelGeom;     // xy=主面板中心局部像素, zw=主面板半宽高物理像素 (mainHw, mainHh)
uniform vec4 PodGeom;       // xy=黑洞观测舱中心局部像素, z=观测舱外半径物理像素, w=hasDualPod(0..1)
uniform vec4 ArmMeta;       // x=timeSec, y=guiScale, z=armillaryExpand(0=常态,1=锁定舒展), w=baseVis(常态可见度~0.58)
uniform vec4 LawMeta;       // x=lawType(0..6), y=lawProgress(0..1), z=lawIntensity(0..1), w=lawSeed
uniform vec4 LawOrigin;     // xy=法则原点局部像素, zw=GL Y-up 特征方向向量
uniform vec4 ArmExtra;      // x=dragSpinOffsetRad, y=armPinch(-0.08..0.06), z=frostLock(0..1), w=reserved

in vec2 texCoord;
out vec4 fragColor;

// 点到线段的精确欧氏距离（用于六边形骨架与巡游发光六芒星符）
float sdSeg2(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-5), 0.0, 1.0);
    return length(pa - ba * h);
}

// 精确等边三角形边线距离（外接圆半径 R，带旋转）
float sdTriOutline(vec2 p, float r, float rot) {
    float c = cos(rot);
    float s = sin(rot);
    vec2 q = vec2(p.x * c + p.y * s, -p.x * s + p.y * c);
    vec2 v0 = vec2(0.0, r);
    vec2 v1 = vec2(-0.8660254 * r, -0.5 * r);
    vec2 v2 = vec2( 0.8660254 * r, -0.5 * r);
    return min(min(sdSeg2(q, v0, v1), sdSeg2(q, v1, v2)), sdSeg2(q, v2, v0));
}

// 双层反旋发光六芒星符 + 中心菱星核：返回 vec2(coreInk, softGlow)
vec2 evalHexagramSigil(vec2 relPx, float radiusPx, float spin, float linePx) {
    float dOuter = min(sdTriOutline(relPx, radiusPx, spin), sdTriOutline(relPx, radiusPx, spin + 1.04719755));
    float dInner = min(sdTriOutline(relPx, radiusPx * 0.72, -spin * 0.85), sdTriOutline(relPx, radiusPx * 0.72, -spin * 0.85 + 1.04719755));
    float dRing  = abs(length(relPx) - radiusPx * 1.08);
    // 中心四芒微星核
    float rLen = length(relPx);
    float coreStar = exp(-(rLen * rLen) / max(radiusPx * radiusPx * 0.09, 1.0));
    float crossSpark = (exp(-abs(relPx.x) / max(linePx * 0.9, 0.7) - abs(relPx.y) / max(radiusPx * 0.45, 2.0))
                      + exp(-abs(relPx.y) / max(linePx * 0.9, 0.7) - abs(relPx.x) / max(radiusPx * 0.45, 2.0))) * 0.55;

    float dMin = min(dOuter, min(dInner, dRing * 1.15));
    float core = exp(-pow(dMin / max(linePx, 0.75), 2.0)) + coreStar * 0.95 + crossSpark * 0.65;
    float glow = exp(-dOuter / max(linePx * 4.5, 3.0)) * 0.65
               + exp(-dInner / max(linePx * 3.5, 2.4)) * 0.45
               + exp(-rLen / max(radiusPx * 1.15, 4.0)) * 0.35;
    return vec2(core, glow);
}

// 3D 透视斜椭圆星轨（返回 vec4(coreInk, softGlow, depthShade, cometBoost)）
vec4 evalTiltedOrbit(
    vec2 dp,
    float rx,
    float ry,
    float tiltRad,
    float orbitSpin,
    float linePx,
    int cometCount
) {
    float ct = cos(tiltRad);
    float st = sin(tiltRad);
    vec2 q = vec2(dp.x * ct + dp.y * st, -dp.x * st + dp.y * ct);

    // 归一化椭圆近似等距（一阶梯度修正，保证长短轴线宽 100% 均匀！）
    vec2 invR = vec2(1.0 / max(rx, 1.0), 1.0 / max(ry, 1.0));
    vec2 u = q * invR;
    float k0 = length(u);
    float k1 = length(u * invR);
    float dPx = (k1 > 1.0e-6) ? (abs(k0 - 1.0) * k0 / k1) : 1.0e5;

    float ang = stSafeAtan(u.y, u.x);
    // 纵深前后层次：下/前半弧略亮近实，上/后半弧偏深蓝远虚，立出真实 3D 立体空间感
    float depthShade = 0.52 + 0.48 * sin(ang - 0.35);

    // 细密虚线星轨纹理与主线叠合
    float dash = 0.55 + 0.45 * smoothstep(-0.20, 0.35, sin(ang * 16.0 - orbitSpin * 2.2));
    float core = exp(-pow(dPx / max(linePx, 0.75), 2.0)) * (0.48 + 0.52 * dash);
    float glow = exp(-dPx / max(linePx * 4.8, 3.2)) * 0.42;

    // 沿椭圆轨道高速巡游的彗星节点与渐隐弧尾
    float comet = 0.0;
    for (int i = 0; i < 2; i++) {
        if (i >= cometCount) {
            break;
        }
        float cAng = orbitSpin + float(i) * 3.14159265;
        // 顺时针或逆时针拖尾角距离 [0, TAU)
        float lag = fract((cAng - ang) * (1.0 / ST_TAU));
        float tail = exp(-lag * 11.5) * smoothstep(0.0, 0.008, lag) * exp(-pow(dPx / max(linePx * 2.1, 1.6), 2.0));

        vec2 cPos = vec2(cos(cAng) * rx, sin(cAng) * ry);
        float cDist = length(q - cPos);
        float head = exp(-(cDist * cDist) / max(linePx * linePx * 11.0, 6.0))
                   + exp(-cDist / max(linePx * 6.5, 4.5)) * 0.48;
        comet += tail * 1.15 + head * 1.35;
    }

    return vec4(core, glow, depthShade, comet);
}

void main() {
    vec2 pPx = texCoord * OutSize;
    float timeSec = ArmMeta.x;
    float guiScale = max(ArmMeta.y, 1.0);
    // 允许二阶欠阻尼弹簧在 [0, 1.15] 间优雅过冲回弹，ArmMeta.w 携带已合成总淡入淡出可见度 (0..1)
    float expandRaw = clamp(ArmMeta.z, 0.0, 1.15);
    float expandClamp = stSaturate(expandRaw);
    float smoothExp = expandClamp * expandClamp * (3.0 - 2.0 * expandClamp) + max(0.0, expandRaw - 1.0);
    float visMul = stSaturate(ArmMeta.w);
    if (visMul <= 0.002) {
        fragColor = vec4(0.0);
        return;
    }

    vec2 center = PanelGeom.xy;
    vec2 panelHalf = max(PanelGeom.zw, vec2(32.0));
    vec2 dp = pPx - center;
    float r = length(dp);
    float ang = stSafeAtan(dp.y, dp.x);

    // 视口边缘防硬切保护（外域所有辉光与气场严格在局部捕获视口内平滑归零）
    float edgeDist = min(min(pPx.x, OutSize.x - pPx.x), min(pPx.y, OutSize.y - pPx.y));
    float vpFade = smoothstep(0.0, 18.0 * guiScale, edgeDist);
    if (vpFade <= 0.001) {
        fragColor = vec4(0.0);
        return;
    }

    // 主浑天仪基准半径：紧凑环抱主面板四角，锁定态优雅舒展 +6.5%，并支持真空衰变向心收缩/四极曲率弹性呼吸
    int lawType = clamp(int(LawMeta.x + 0.5), 0, 6);
    float lawProg = stSaturate(LawMeta.y);
    float lawInten = stSaturate(LawMeta.z);
    float lawSeed = LawMeta.w;
    float spinOffset = ArmExtra.x;
    float armPinch = clamp(ArmExtra.y, -0.10, 0.10);
    float frostLock = stSaturate(ArmExtra.z);

    float diagHalf = length(panelHalf);
    float baseR = (diagHalf * (0.92 + 0.065 * smoothExp) + 4.0 * guiScale) * (1.0 + armPinch);
    float linePx = max(1.00 * guiScale, 1.00);

    // 曲率撕裂 2.0（lawType==1，2.35s 同步）：第一~三幕对主三环施加 cos(2θ) 四极潮汐弹性拉伸，1.42s 三虫洞齐爆触发强回弹波
    float rRingEval = r;
    if (lawType == 1 && lawInten > 0.005) {
        float tCurv = lawProg * 2.35;
        float snapKick = exp(-pow((tCurv - 1.45) / 0.11, 2.0));
        float tidalWave = (sin(tCurv * 5.4) * 0.78 + snapKick * 1.30) * cos(2.0 * ang - lawSeed * ST_TAU);
        rRingEval = r * (1.0 + 0.034 * tidalWave * lawInten);
    }

    // ── 1. 零硬边纯径向深空星云气场 + 漂浮 4 芒微呼吸星辰（彻底消灭“方框外空空如也”） ──
    // 包容主面板与黑洞观测舱的联合软距，外沿完全径向软渐隐至 0%
    vec2 auraNorm = dp / vec2(baseR * 1.16, baseR * 1.06);
    float auraR2 = dot(auraNorm, auraNorm);
    float auraEnv = exp(-auraR2 * 2.15) * (1.0 - smoothstep(0.68, 1.06, sqrt(auraR2)));

    // 若有双体黑洞观测舱，叠加一团温柔包裹黑洞舱外围的蓝靛星云晕
    float hasPod = stSaturate(PodGeom.w);
    float podOuterR = max(PodGeom.z, 1.0);
    vec2 dpPod = pPx - PodGeom.xy;
    float rPod = length(dpPod);
    if (hasPod > 0.5) {
        float podAuraR = rPod / (podOuterR * 1.95);
        float podAura = exp(-podAuraR * podAuraR * 2.4) * (1.0 - smoothstep(0.75, 1.15, podAuraR));
        auraEnv = max(auraEnv, podAura * 0.92);
    }

    // 柔和极夜星云程序化纹理（纯蓝青深空色板，0% 粉紫，绝不糊死背后箱子格子）
    float swirlA = sin(ang * 3.0 - timeSec * 0.14 + r * 0.008 / guiScale) * 0.5 + 0.5;
    float swirlB = cos(ang * 5.0 + timeSec * 0.10 - r * 0.011 / guiScale) * 0.5 + 0.5;
    float nebCloud = 0.48 + 0.34 * swirlA + 0.18 * swirlB;
    vec3 abyssAuraRgb = mix(vec3(0.012, 0.036, 0.105), vec3(0.040, 0.220, 0.460), nebCloud * 0.55);
    float auraAlpha = auraEnv * (0.26 + 0.16 * smoothExp) * visMul;

    // 漂浮于外域圆环内外的 22 枚 4 芒微呼吸星辰（纯解析零纹理开销）
    vec3 starDustRgb = vec3(0.0);
    float starDustAlpha = 0.0;
    float outerFieldR = baseR * 1.12;
    if (r < outerFieldR * 1.06 && r > min(panelHalf.x, panelHalf.y) * 0.65) {
        vec2 starCellSz = vec2(30.0 * guiScale);
        vec2 sId = floor(dp / starCellSz);
        vec2 sLoc = fract(dp / starCellSz) - 0.5;
        vec3 rnd = stHash33(vec3(sId, 37.2));
        if (rnd.x > 0.62) {
            vec2 off = (rnd.yz - 0.5) * 0.52;
            vec2 sp = (sLoc - off) * starCellSz;
            float sd = length(sp);
            float tw = 0.42 + 0.58 * sin(timeSec * (1.4 + rnd.y * 2.2) + rnd.z * ST_TAU);
            float coreS = exp(-(sd * sd) / max(1.6 * guiScale * guiScale, 1.2));
            float spikeS = (exp(-abs(sp.x) / (0.65 * guiScale) - abs(sp.y) / (4.8 * guiScale))
                          + exp(-abs(sp.y) / (0.65 * guiScale) - abs(sp.x) / (4.8 * guiScale))) * 0.52;
            float radialMaskS = (1.0 - smoothstep(baseR * 0.85, outerFieldR * 1.04, r));
            float sIntensity = (coreS + spikeS * step(0.80, rnd.x)) * tw * radialMaskS * (0.52 + 0.48 * smoothExp);
            vec3 sCol = mix(vec3(0.32, 0.88, 1.00), mix(vec3(0.96, 0.99, 1.00), vec3(1.00, 0.82, 0.40), step(0.88, rnd.z)), smoothstep(0.66, 0.94, rnd.y));
            starDustRgb += sCol * sIntensity;
            starDustAlpha = max(starDustAlpha, stSaturate(sIntensity));
        }
    }

    // ── 2. 三层反旋高精抗锯齿发光浑天仪主环 + 144/12/4 宫精密天文刻度 + 六边形星盘骨架 ──
    float spin = timeSec * 0.15 + spinOffset;
    float counterSpin = -timeSec * 0.11 - spinOffset * 0.78;

    float dR1 = abs(rRingEval - baseR);
    float dR2 = abs(rRingEval - baseR * 0.928);
    float dR3 = abs(rRingEval - baseR * 0.835);
    float dR4 = abs(rRingEval - baseR * 1.045);

    float ring1Core = exp(-pow(dR1 / (linePx * 1.15), 2.0));
    float ring1Glow = exp(-dR1 / (linePx * 6.5)) * 0.42;

    float dash2 = 0.35 + 0.65 * smoothstep(-0.15, 0.40, sin((ang - counterSpin) * 12.0));
    float ring2Core = exp(-pow(dR2 / (linePx * 0.85), 2.0)) * dash2;
    float ring2Glow = exp(-dR2 / (linePx * 4.2)) * 0.28 * dash2;

    float ring3Core = exp(-pow(dR3 / (linePx * 0.90), 2.0));
    float ring3Glow = exp(-dR3 / (linePx * 4.5)) * 0.25;

    // 外围断续天文辅助细弧（打破圆边界拘束感）
    float dash4 = smoothstep(0.15, 0.65, cos((ang + spin * 0.7) * 6.0));
    float ring4Core = exp(-pow(dR4 / (linePx * 0.72), 2.0)) * dash4 * (0.45 + 0.55 * smoothExp);
    float ring4Glow = exp(-dR4 / (linePx * 3.8)) * 0.24 * dash4 * (0.45 + 0.55 * smoothExp);

    // 精确物理像素等宽 144 细分游标 / 24 中刻度 / 12 宫刀锋主刻度 / 4 极收尖星金罗盘星针（彻底告别大半径粗块！）
    float aSpin = ang - spin;

    float cell144 = ST_TAU / 144.0;
    float tang144 = abs(fract(aSpin / cell144 + 0.5) - 0.5) * cell144 * r;
    float bandFine = smoothstep(baseR * 0.942, baseR * 0.950, r) * (1.0 - smoothstep(baseR * 0.988, baseR * 0.996, r));
    float tick144 = exp(-pow(tang144 / (0.72 * guiScale), 2.0)) * bandFine * 0.44;

    float cell24 = ST_TAU / 24.0;
    float tang24 = abs(fract(aSpin / cell24 + 0.5) - 0.5) * cell24 * r;
    float bandMed = smoothstep(baseR * 0.920, baseR * 0.928, r) * (1.0 - smoothstep(baseR * 1.004, baseR * 1.012, r));
    float tick24 = exp(-pow(tang24 / (1.05 * guiScale), 2.0)) * bandMed * 0.68;

    float cell12 = ST_TAU / 12.0;
    float tang12 = abs(fract(aSpin / cell12 + 0.5) - 0.5) * cell12 * r;
    float bandMajor = smoothstep(baseR * 0.878, baseR * 0.890, r) * (1.0 - smoothstep(baseR * 1.028, baseR * 1.040, r));
    float major12 = exp(-pow(tang12 / (1.45 * guiScale), 2.0)) * bandMajor;
    float major12Glow = exp(-tang12 / (4.2 * guiScale)) * bandMajor * 0.28;

    // 4 极星金刀锋菱形罗盘主针：中段宽 2.4px，向内外两端优雅收尖成针尖！
    float cell4 = ST_TAU / 4.0;
    float tang4 = abs(fract(aSpin / cell4 + 0.5) - 0.5) * cell4 * r;
    float cardCenterR = baseR * 0.962;
    float cardHalfLen = baseR * 0.095;
    float cardU = abs(r - cardCenterR) / max(cardHalfLen, 1.0);
    float cardEnv = 1.0 - smoothstep(0.88, 1.0, cardU);
    float cardTaperW = max(0.55 * guiScale, (2.45 * guiScale) * (1.0 - stSaturate(cardU) * 0.78));
    float card4 = exp(-pow(tang4 / cardTaperW, 2.0)) * cardEnv;
    float card4Glow = exp(-tang4 / (cardTaperW * 3.4)) * cardEnv * 0.42;

    // 内切双反旋六边形精密几何骨架（给外域增添结构张力）
    float hexR = baseR * 0.90;
    float dHexA = min(sdTriOutline(dp, hexR, spin + 0.52359878), sdTriOutline(dp, hexR, spin + 1.57079633));
    float hexLine = exp(-pow(dHexA / (linePx * 0.84), 2.0)) * 0.42;
    float hexGlow = exp(-dHexA / (linePx * 4.0)) * 0.18;

    vec3 cyan   = vec3(0.12, 0.90, 1.00);
    vec3 royal  = vec3(0.18, 0.48, 1.00);
    vec3 sWhite = vec3(0.95, 0.99, 1.00);
    vec3 aGold  = vec3(1.00, 0.78, 0.34);

    vec3 mainArmCol = cyan   * (ring1Glow * 0.88 + ring2Core * 0.78 + ring2Glow + tick144 + tick24 * 0.72 + hexLine * 0.72 + hexGlow + ring4Core * 0.76 + ring4Glow + major12Glow)
                    + sWhite * (ring1Core * 0.88 + major12 * 0.98 + tick24 * 0.28 + card4 * 0.38)
                    + royal  * (ring3Core * 0.84 + ring3Glow * 0.92)
                    + aGold  * (card4 * 1.15 + card4Glow + major12 * 0.28);

    // ── 3. 两道 3D 透视斜椭圆星轨（+28° / -24°）+ 高速巡游彗星节点，彻底打破平面圆拘束感！ ──
    float ellRxA = baseR * 1.09;
    float ellRyA = baseR * 0.46;
    vec4 orbA = evalTiltedOrbit(dp, ellRxA, ellRyA, 0.488, timeSec * 0.42 + spinOffset * 1.15, linePx * 0.88, 2);

    float ellRxB = baseR * 1.04;
    float ellRyB = baseR * 0.42;
    vec4 orbB = evalTiltedOrbit(dp, ellRxB, ellRyB, -0.418, -timeSec * 0.36 - spinOffset * 0.95 + 1.1, linePx * 0.84, 2);

    float orbWeight = 0.62 + 0.38 * smoothExp;
    vec3 tiltColA = mix(royal, cyan, orbA.z) * (orbA.x * 0.85 + orbA.y * 0.78)
                  + mix(cyan, sWhite, 0.65) * (orbA.w * 0.95);
    vec3 tiltColB = mix(royal, aGold, orbB.z * 0.48) * (orbB.x * 0.72 + orbB.y * 0.65)
                  + mix(aGold, sWhite, 0.55) * (orbB.w * 0.88);
    vec3 tiltOrbitCol = (tiltColA + tiltColB) * orbWeight;

    // ── 4. 双体引力环抱连轨（绕黑洞观测舱外围的独立天文弧与星标，串联主面板与黑洞舱为一体） ──
    vec3 podOrbitCol = vec3(0.0);
    if (hasPod > 0.5) {
        float podAng = stSafeAtan(dpPod.y, dpPod.x);
        float pR1 = podOuterR * (1.24 + 0.06 * smoothExp);
        float pR2 = podOuterR * (1.42 + 0.08 * smoothExp);
        float dp1 = abs(rPod - pR1);
        float dp2 = abs(rPod - pR2);
        float pDash1 = 0.35 + 0.65 * smoothstep(-0.10, 0.45, sin((podAng - timeSec * 0.28) * 6.0));
        float pDash2 = smoothstep(0.18, 0.72, cos((podAng + timeSec * 0.20) * 4.0));
        float pCore1 = exp(-pow(dp1 / (linePx * 0.88), 2.0)) * pDash1;
        float pGlow1 = exp(-dp1 / (linePx * 4.2)) * 0.35 * pDash1;
        float pCore2 = exp(-pow(dp2 / (linePx * 0.74), 2.0)) * pDash2 * (0.55 + 0.45 * smoothExp);
        float pGlow2 = exp(-dp2 / (linePx * 3.8)) * 0.25 * pDash2 * (0.55 + 0.45 * smoothExp);
        float pTicks = smoothstep(0.94, 0.996, cos((podAng + timeSec * 0.22) * 36.0))
                     * smoothstep(pR1 * 0.96, pR1 * 0.98, rPod) * (1.0 - smoothstep(pR1 * 1.03, pR1 * 1.06, rPod));

        // 绕黑洞舱外圈巡游的 2 枚双星卫星光点
        float sat = 0.0;
        for (int s = 0; s < 2; s++) {
            float sa = timeSec * 0.55 + float(s) * 3.14159265;
            float lag = fract((sa - podAng) * (1.0 / ST_TAU));
            float sTail = exp(-lag * 9.5) * smoothstep(0.0, 0.012, lag) * exp(-pow(dp1 / (linePx * 1.9), 2.0));
            vec2 sPos = vec2(cos(sa), sin(sa)) * pR1;
            float sd = length(dpPod - sPos);
            float sHead = exp(-(sd * sd) / max(linePx * linePx * 9.0, 5.0));
            sat += sTail * 0.95 + sHead * 1.25;
        }
        podOrbitCol = cyan * (pCore1 * 0.78 + pGlow1 + pTicks * 0.58 + sat * 0.72)
                    + aGold * (pCore2 * 0.74 + pGlow2 + sat * 0.38)
                    + sWhite * (sat * 0.42);
    }

    // ── 5. 4 枚沿主外环巡游的双层反旋发光六芒星符 + 24° 切伦科夫彗星光尾（高规格致敬旧版灵魂！） ──
    vec3 sigilCol = vec3(0.0);
    float sigilR = (9.5 + 1.8 * smoothExp) * guiScale;
    float sigilOrbitR = baseR * 0.992;
    for (int i = 0; i < 4; i++) {
        float orbAng = -timeSec * 0.19 - spinOffset * 0.85 + float(i) * 1.57079633 + 0.38;
        // 顺着逆时针巡游方向拖出 24° 渐隐切伦科夫光尾
        float lag = fract((ang - orbAng) * (1.0 / ST_TAU));
        float trailEnv = exp(-lag * 13.5) * smoothstep(0.0, 0.010, lag);
        float trailLine = exp(-pow(abs(rRingEval - sigilOrbitR) / (linePx * 1.8), 2.0)) * trailEnv;
        float trailGlow = exp(-abs(rRingEval - sigilOrbitR) / (linePx * 5.8)) * trailEnv * 0.42;

        vec2 sigCenter = vec2(cos(orbAng), sin(orbAng)) * sigilOrbitR;
        vec2 rel = dp - sigCenter;
        vec2 sig = (length(rel) < sigilR * 2.2)
            ? evalHexagramSigil(rel, sigilR, timeSec * (1.15 + float(i) * 0.11) + float(i) * 0.8, linePx * 0.76)
            : vec2(0.0);

        vec3 accent = (i % 2 == 0) ? cyan : aGold;
        sigilCol += mix(cyan, sWhite, 0.48) * (trailLine * 0.74 + sig.x * 0.78)
                  + accent * (trailGlow * 0.68 + sig.y * 0.62);
    }

    // ── 5.5 锁定态专属「丝绒切伦科夫边缘辉光 × 上/下/左月牙空域微雕星轨与金星锚点」（优雅填补留白，绝不刺眼） ──
    vec3 frameCoronaRgb = vec3(0.0);
    float pinCorona = smoothstep(0.05, 0.88, expandClamp);
    if (pinCorona > 0.005) {
        float cR = 16.0 * guiScale;
        vec2 qBox = abs(dp) - max(panelHalf - vec2(cR), vec2(1.0));
        float dFrame = length(max(qBox, 0.0)) + min(max(qBox.x, qBox.y), 0.0) - cR;
        if (hasPod > 0.5) {
            float dPod = rPod - podOuterR;
            float kSmooth = 22.0 * guiScale;
            float h = max(kSmooth - abs(dFrame - dPod), 0.0) / kSmooth;
            dFrame = min(dFrame, dPod) - h * h * h * kSmooth * (1.0 / 6.0);
        }
        float dPos = max(dFrame, 0.0);
        if (dPos < 76.0 * guiScale) {
            // 丝绒般呼吸流转的深空蓝→冰青外逸光晕（克制能量不爆白、不似硬灯管）
            float waveA = 0.80 + 0.20 * sin(ang * 5.0 - timeSec * 1.10 + dPos * 0.030 / guiScale);
            float waveB = 0.85 + 0.15 * cos(ang * 3.0 + timeSec * 0.68 - dPos * 0.020 / guiScale);
            float coronaWave = waveA * waveB;
            float sheathTight = exp(-dPos / (11.5 * guiScale));
            float sheathMid   = exp(-dPos / (29.0 * guiScale)) * (1.0 - smoothstep(36.0 * guiScale, 74.0 * guiScale, dPos));

            // 精准覆盖上/下/左三处月牙空域，并在靠近四角处平滑收细淡隐，杜绝生硬直角双框感
            float crescentMask = (1.0 - smoothstep(baseR * 0.88, baseR * 0.98, r)) * smoothstep(0.0, 4.5 * guiScale, dPos);
            float tbSpan = 1.0 - smoothstep(panelHalf.x * 0.52, panelHalf.x * 0.92, abs(dp.x));
            float lSpan  = (1.0 - smoothstep(panelHalf.y * 0.48, panelHalf.y * 0.88, abs(dp.y))) * smoothstep(panelHalf.x * 0.80, panelHalf.x * 1.02, -dp.x);
            float edgeTaper = stSaturate(tbSpan * smoothstep(panelHalf.y * 0.85, panelHalf.y * 1.02, abs(dp.y)) + lSpan);

            float echoDist = (13.0 + 2.5 * smoothExp) * guiScale;
            float echoLine = exp(-pow((dPos - echoDist) / (1.05 * guiScale), 2.0)) * crescentMask * edgeTaper;
            float echoGlow = exp(-abs(dPos - echoDist) / (5.5 * guiScale)) * crescentMask * edgeTaper * 0.30;
            float echoDash = 0.52 + 0.48 * smoothstep(-0.20, 0.35, sin(ang * 20.0 - timeSec * 0.90));

            // 上(+Y)、下(-Y)、左(-X)三处月牙中轴极细天文引线 + 悬浮星金四芒微钻锚点
            float sideMask = stSaturate(
                smoothstep(-0.10, 0.50, -dp.x / max(r, 1.0))
              + smoothstep(0.52, 0.90, abs(dp.y) / max(r, 1.0))
            );
            float topBotAxis = exp(-abs(dp.x) / (1.55 * guiScale)) * smoothstep(panelHalf.y * 0.94, panelHalf.y * 1.04, abs(dp.y));
            float leftAxis   = exp(-abs(dp.y) / (1.55 * guiScale)) * smoothstep(panelHalf.x * 0.94, panelHalf.x * 1.04, -dp.x);
            float axisBridge = (topBotAxis + leftAxis) * crescentMask * exp(-dPos / (38.0 * guiScale));

            // 三枚悬浮于上/下/左月牙中心（dPos≈echoDist）的精密星金四芒星标
            vec2 pTop  = dp - vec2(0.0,  panelHalf.y + echoDist);
            vec2 pBot  = dp - vec2(0.0, -panelHalf.y - echoDist);
            vec2 pLeft = dp - vec2(-panelHalf.x - echoDist, 0.0);
            vec2 pNode = (dot(pTop, pTop) < dot(pBot, pBot)) ? pTop : pBot;
            pNode = (dot(pLeft, pLeft) < dot(pNode, pNode)) ? pLeft : pNode;
            float nR = length(pNode);
            float nodeCore = exp(-(nR * nR) / max(5.5 * guiScale * guiScale, 3.0));
            float nodeStar = (exp(-abs(pNode.x) / (0.85 * guiScale) - abs(pNode.y) / (8.5 * guiScale))
                            + exp(-abs(pNode.y) / (0.85 * guiScale) - abs(pNode.x) / (8.5 * guiScale))) * 0.72;
            float nodeTw   = 0.78 + 0.22 * sin(timeSec * 2.4 + ang * 2.0);
            float nodeLum  = (nodeCore * 1.05 + nodeStar) * nodeTw * crescentMask;

            float goldSweep = stSafePow(0.5 + 0.5 * cos(ang * 2.0 + timeSec * 0.52), 5.0);
            float surge = pinCorona * (1.0 + max(0.0, expandRaw - 1.0) * 1.15);

            frameCoronaRgb = (
                  mix(royal, cyan, 0.54) * (sheathMid * 0.36 * coronaWave + echoGlow * echoDash * 0.58)
                + mix(cyan, sWhite, 0.34) * (sheathTight * 0.40 * coronaWave + echoLine * echoDash * 0.34)
                + mix(cyan, aGold, 0.58 + 0.32 * goldSweep) * (axisBridge * 0.42 + echoLine * goldSweep * 0.32)
                + mix(aGold, sWhite, 0.35) * (nodeLum * 0.88)
                + royal * (crescentMask * sheathMid * sideMask * 0.34)
            ) * surge;
        }
    }

    // ── 5.8 Step 8.5：5+1「宇宙法则」外域浑天仪专属联动响应（保持经典色板 0% 粉紫） ──
    vec3 lawArmCol = vec3(0.0);
    if (lawType > 0 && lawInten > 0.004) {
        if (lawType == 1) {
            // 曲率撕裂 2.0（2.35s 同步）：四极蓝金双极光环沿主浑天仪顺势奔涌，1.42s 三虫洞齐爆瞬间爆闪双极潮汐刻度
            float tCurv = lawProg * 2.35;
            float snapSurge = 1.0 + 0.95 * exp(-pow((tCurv - 1.44) / 0.095, 2.0));
            float quadSweep = stSafePow(0.5 + 0.5 * cos(2.0 * (ang - tCurv * 2.6) - lawSeed * ST_TAU), 4.0);
            float quadOpp   = stSafePow(0.5 + 0.5 * cos(2.0 * (ang - tCurv * 2.6) - lawSeed * ST_TAU + 3.14159265), 4.0);
            float ringBand = exp(-pow(dR1 / (linePx * 3.8), 2.0)) + exp(-pow(dR2 / (linePx * 2.8), 2.0)) * 0.65;
            lawArmCol += (cyan * quadSweep * 0.92 + aGold * quadOpp * 0.62) * (ringBand * lawInten * snapSurge);
        } else if (lawType == 2) {
            // 宇宙弦切（1.95s 同步）：第一幕连斩期微亮星环谐振；第二幕 0.62s 主刀劈开与第三幕 1.35s 咔哒闭合于主浑天仪精确交点爆闪十字针芒
            float tStr = lawProg * 1.95;
            float netShimmer = smoothstep(0.02, 0.12, tStr) * (1.0 - smoothstep(0.55, 0.72, tStr))
                             * (0.5 + 0.5 * sin(ang * 6.0 + tStr * 18.0));
            float ringNet = exp(-pow(dR1 / (linePx * 2.6), 2.0));
            lawArmCol += mix(cyan, sWhite, 0.35) * (ringNet * netShimmer * 0.42);

            float glintEnv = exp(-pow((tStr - 0.635) / 0.095, 2.0)) * 1.35
                           + smoothstep(0.62, 0.68, tStr) * (1.0 - smoothstep(1.24, 1.45, tStr)) * 0.55
                           + exp(-pow((tStr - 1.36) / 0.10, 2.0)) * 1.45;
            vec2 sDir = normalize(LawOrigin.zw + vec2(1.0e-5, 0.0));
            vec2 oRel = mix(LawOrigin.xy - center, vec2(0.0), 0.42);
            // 解 |oRel + s * sDir|² = baseR² 得精确两交点
            float proj = dot(oRel, sDir);
            float disc = baseR * baseR - (dot(oRel, oRel) - proj * proj);
            if (disc > 0.0 && glintEnv > 0.01) {
                float sq = sqrt(disc);
                for (int k = 0; k < 2; k++) {
                    float sHit = -proj + ((k == 0) ? sq : -sq);
                    vec2 hitP = oRel + sDir * sHit;
                    vec2 hp = dp - hitP;
                    float hd = length(hp);
                    if (hd < 48.0 * guiScale) {
                        float gCore = exp(-(hd * hd) / max(20.0 * guiScale * guiScale, 8.0));
                        float gCross = (exp(-abs(hp.x) / (1.20 * guiScale) - abs(hp.y) / (28.0 * guiScale))
                                      + exp(-abs(hp.y) / (1.20 * guiScale) - abs(hp.x) / (28.0 * guiScale))) * 0.94;
                        lawArmCol += (sWhite * (gCore * 1.25 + gCross * 0.88) + aGold * (gCross * 0.56)) * glintEnv;
                    }
                }
            }
        } else if (lawType == 3) {
            // 熵增蚀解（2.25s 同步）：0~0.84s 极寒冰白霜芒包裹三环刻度冻结，0.84s 爆碎解冻闪放冰青寒波
            float tEnt = lawProg * 2.25;
            float ringMask = ring1Core + ring2Core * 0.8 + major12 + tick24 * 0.6;
            vec3 frostHue = mix(vec3(0.76, 0.96, 1.00), sWhite, 0.58);
            mainArmCol = mix(mainArmCol, frostHue * (ringMask * 1.10 + ring1Glow * 0.88), frostLock * 0.72);
            if (tEnt >= 0.82) {
                float st = tEnt - 0.84;
                float sEnv = smoothstep(-0.02, 0.04, st) * exp(-max(st, 0.0) * 3.1);
                float rFrostWave = baseR * (0.82 + max(st, 0.0) * 0.48);
                float fRing = exp(-pow((r - rFrostWave) / max(5.5 * guiScale, 3.0), 2.0));
                lawArmCol += mix(cyan, sWhite, 0.65) * (fRing * sEnv * 1.08);
            }
        } else if (lawType == 4) {
            // 伽马霆爆（3.40s 星穹龙骸炮阵同步）：
            //   第一幕 0~1.48s 轮转点亮 12 宫星金扇区；1.98~2.14s 凝时抽光停拍压暗蓄压；
            //   2.14s 首爆 & 2.38s 二次过载暴涨整座大浑天仪星金×冰青双峰满载爆燃！
            float tGam = lawProg * 3.40;
            float sweepAng = 2.35 - tGam * 3.1 + lawSeed * ST_TAU;
            float angDelta = abs(fract((ang - sweepAng) / ST_TAU + 0.5) - 0.5) * ST_TAU;
            float activeSector = exp(-pow(angDelta / 0.78, 2.0));
            float ringWave = smoothstep(1.22, 1.66, tGam) * (1.0 - smoothstep(1.94, 2.08, tGam));
            float freezeDamp = smoothstep(1.96, 2.01, tGam) * (1.0 - smoothstep(2.125, 2.155, tGam));
            mainArmCol *= (1.0 - freezeDamp * 0.52);

            float finalePeak1 = exp(-pow((tGam - 2.18) / 0.16, 2.0));
            float finalePeak2 = exp(-pow((tGam - 2.42) / 0.14, 2.0)) * 0.85;
            float finalePeak = max(finalePeak1, finalePeak2);
            float finaleGlow = smoothstep(2.12, 2.18, tGam) * (1.0 - smoothstep(2.90, 3.34, tGam));
            float envAll = smoothstep(0.0, 0.16, tGam) * (1.0 - smoothstep(2.96, 3.36, tGam));
            float sectorMix = stSaturate(max(activeSector * 0.85, max(ringWave * 0.78, finaleGlow * 1.00))) * (1.0 - freezeDamp * 0.72);
            lawArmCol += (aGold * (0.98 + finalePeak * 1.35) + cyan * (0.38 + ringWave * 0.55 + finalePeak2 * 0.55) + sWhite * (0.30 + finalePeak * 0.82))
                       * ((ring1Core + major12 * 1.45 + card4 * 1.20 + ring4Core) * sectorMix * envAll);
        } else if (lawType == 5) {
            // 真空衰变·坍缩（2.95s 同步）：0~0.62s 三环泛深钴凝压，0.62~0.80s 死寂停拍暗沉屏息，0.80s 超新星爆发金青涌流席卷浑天仪
            float tVac = lawProg * 2.95;
            float inTension = smoothstep(0.0, 0.18, tVac) * (1.0 - smoothstep(0.56, 0.65, tVac));
            float silenceDamp = smoothstep(0.60, 0.64, tVac) * (1.0 - smoothstep(0.785, 0.815, tVac));
            mainArmCol *= (1.0 - silenceDamp * 0.62);
            lawArmCol += royal * ((ring1Glow + ring2Glow + ring3Glow) * inTension * 0.85);
            if (tVac >= 0.79) {
                float st = tVac - 0.80;
                float surgeEnv = smoothstep(-0.01, 0.04, st) * exp(-max(st, 0.0) * 1.75);
                float rSurge = baseR * (0.72 + max(st, 0.0) * 0.52);
                float band = exp(-pow((r - rSurge) / max(12.0 * guiScale, 6.0), 2.0));
                float waveSpin = 0.5 + 0.5 * cos(ang * 3.0 - st * 8.0);
                lawArmCol += mix(cyan, aGold, waveSpin * 0.62) * ((band * 0.92 + (ring1Core + major12) * 0.65) * surgeEnv);
            }
        } else if (lawType == 6) {
            // 外部 SE/SA 通用共鸣：切伦科夫彗星流光环绕外主环
            float headA = lawProg * ST_TAU * 1.2 + lawSeed * ST_TAU;
            float lagG = fract((headA - ang) / ST_TAU);
            float cometG = exp(-lagG * 6.5) * exp(-pow(dR1 / (linePx * 3.2), 2.0));
            lawArmCol += mix(cyan, sWhite, 0.45) * (cometG * lawInten * 1.15);
        }
    }

    // ── 6. 汇总外域全层次光能：保留经典星海丰沛辉光，同时为右侧黑洞观测舱外围做引力软退让消除双轨压线 ──
    float podClearance = (hasPod > 0.5)
        ? smoothstep(podOuterR * 1.16, podOuterR * 1.62, rPod)
        : 1.0;
    float armYield = mix(0.14, 1.0, podClearance);

    vec3 glowRgb = ((mainArmCol + tiltOrbitCol + sigilCol) * armYield + podOrbitCol + lawArmCol * mix(0.35, 1.0, podClearance))
                   * (0.62 + 0.28 * smoothExp) * visMul
                 + frameCoronaRgb * visMul
                 + starDustRgb * visMul;
    float glowPeak = max(glowRgb.r, max(glowRgb.g, glowRgb.b));
    float glowAlpha = stSaturate(glowPeak * 0.92);

    // 将极夜星云气场底与发光浑天仪线光自然合成（避免低透明度边缘外逸辉光发灰衰减）
    float outAlpha = stSaturate((auraAlpha + glowAlpha * (1.0 - auraAlpha * 0.62)) * vpFade);
    vec3 outRgb = (outAlpha > 1.0e-4)
        ? (abyssAuraRgb * auraAlpha + glowRgb) / max(outAlpha, 0.06)
        : vec3(0.0);

    // 软肩部压缩保通透蓝青金白高光，叠加 1/255 蓝噪消除深空暗晕 8-bit 阶梯色带
    outRgb = outRgb / (vec3(1.0) + max(outRgb - vec3(0.85), vec3(0.0)) * 0.72);
    outRgb = stDither8Blue(stSaturate3(outRgb), Sampler0, gl_FragCoord.xy, 0.0);

    fragColor = vec4(outRgb, outAlpha);
}
