// 星穹渲染引擎公共宇宙星场、深渊星海、星座窗与各向异性拉丝金属库（Step 9.2 自 st_optics.glsl 拆出）
// 需位于 st_common.glsl 与 st_optics.glsl 之后引入（零嵌套 #moj_import）

// 2×2×2（8-tap）无网格裁切能量守恒 3D 球面星场：
// 利用调用方预求的像素角足迹 angFootprint 自动衰减亚像素频率并按 (r0 / rDraw)² 守恒总亮度，彻底零闪烁
vec3 stStarfield8TapConserved(vec3 dir, float scale, float time, float angFootprint) {
    vec3 d = normalize(dir);
    vec3 p = d * scale;
    vec3 base = floor(p - 0.5);
    vec3 frac = p - base;

    float foot = clamp(angFootprint * scale * 1.10, 0.012, 0.34);
    // 当像素角足迹覆盖大半个网格单元时平滑衰减，防止极端远距出现高频噪海
    float nyquistAtten = 1.0 - smoothstep(0.18, 0.34, foot);
    if (nyquistAtten <= 0.002) {
        return vec3(0.0);
    }

    vec3 total = vec3(0.0);
    for (int ix = 0; ix <= 1; ix++) {
        for (int iy = 0; iy <= 1; iy++) {
            for (int iz = 0; iz <= 1; iz++) {
                vec3 off = vec3(float(ix), float(iy), float(iz));
                vec3 cell = base + off;
                vec3 rnd = stHash33(cell);
                if (rnd.x > 0.30) {
                    continue;
                }
                vec3 starLocal = off + 0.16 + 0.68 * fract(rnd * 7.31 + vec3(0.13, 0.47, 0.81));
                vec3 delta = frac - starLocal;
                float dist2 = dot(delta, delta);
                float r0 = mix(0.022, 0.062, rnd.y * rnd.y);
                float rDraw = max(r0, foot);
                float areaConserve = (r0 * r0) / max(rDraw * rDraw, 1.0e-5);
                float core = exp(-dist2 / max(rDraw * rDraw * 0.24, 1.0e-5));
                if (core <= 0.001) {
                    continue;
                }
                float mag = stSafePow(rnd.z, 5.2) * 8.5 + 0.18;
                float twinkle = 0.84 + 0.16 * sin(time * (1.7 + rnd.y * 4.5) + rnd.x * ST_TAU);
                float kelvin = mix(4200.0, 30000.0, stSafePow(fract(rnd.y * 13.7 + rnd.z * 5.3), 0.68));
                vec3 col = stBlackbodyApprox(kelvin);
                total += col * (core * mag * twinkle * areaConserve);
            }
        }
    }
    return max(stSanitize(total * nyquistAtten), vec3(0.0));
}

// 距离自适应屏幕空间线宽 AA（总光通量守恒）：
// 金属环与浑天仪细刻度线在远距强制钳位最小屏幕半宽 wDraw = max(w0, dist * aaK)，亮度乘 w0 / wDraw 彻底告别虚线断裂与爆闪
float stDistanceAdaptiveLineAA(float signedDist, float halfWidthWorld, float camDist, float aaK, out float fluxScale) {
    float w0 = max(halfWidthWorld, 1.0e-5);
    float minPixelW = max(camDist * aaK, 1.0e-5);
    float wDraw = max(w0, minPixelW);
    fluxScale = clamp(w0 / wDraw, 0.04, 1.0);
    float aa = max(minPixelW * 0.85, 1.0e-5);
    return 1.0 - smoothstep(wDraw - aa, wDraw + aa, abs(signedDist));
}

// ─────────────────────────── Step 3.5 终极视觉光学库（无极点 3D 深空 / 星座星图 / 各向异性拉丝金属） ───────────────────────────

// 精确点到 2D 线段欧氏距离（零动态分支，用于星窗精密星座连线与天文刻度）
float stSegmentDist2D(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = stSaturate(dot(pa, ba) / max(dot(ba, ba), 1.0e-6));
    return length(pa - ba * h);
}

// 带 4 芒微型衍射十字星芒的 2×2×2（8-tap）无极点 3D 球面星场（支持外接物理黑体 LUT 与面积能量守恒）
vec3 stStarLayer3DConserved(
    vec3 dir,
    float scale,
    float time,
    float angFoot,
    float densityThreshold,
    float brightScale,
    bool withCrossSpark,
    sampler2D blackbodyLut,
    float useLut
) {
    vec3 d = normalize(dir);
    vec3 p = d * scale;
    vec3 base = floor(p - 0.5);
    vec3 frac = p - base;

    float foot = clamp(angFoot * scale * 1.12, 0.010, 0.34);
    float nyquist = 1.0 - smoothstep(0.18, 0.34, foot);
    if (nyquist <= 0.002) {
        return vec3(0.0);
    }

    // 构造稳定切向正交基，使 4 芒微型衍射星芒严格垂直于视线球面
    vec3 bT, bB;
    stSafeOrthoBasis(d, bT, bB);

    vec3 total = vec3(0.0);
    for (int ix = 0; ix <= 1; ix++) {
        for (int iy = 0; iy <= 1; iy++) {
            for (int iz = 0; iz <= 1; iz++) {
                vec3 off = vec3(float(ix), float(iy), float(iz));
                vec3 cell = base + off;
                vec3 rnd = stHash33(cell);
                if (rnd.x > densityThreshold) {
                    continue;
                }
                vec3 starLocal = off + 0.16 + 0.68 * fract(rnd * 7.31 + vec3(0.13, 0.47, 0.81));
                vec3 delta = frac - starLocal;
                float dist2 = dot(delta, delta);
                float r0 = mix(0.020, 0.056, rnd.y * rnd.y);
                float rDraw = max(r0, foot);
                float conserve = (r0 * r0) / max(rDraw * rDraw, 1.0e-5);
                float core = exp(-dist2 / max(rDraw * rDraw * 0.22, 1.0e-5));

                float spark = 0.0;
                if (withCrossSpark && rnd.z > 0.70 && dist2 < 0.18) {
                    vec2 proj = vec2(dot(delta, bT), dot(delta, bB));
                    float sx = exp(-abs(proj.y) * 44.0 - abs(proj.x) * 8.5);
                    float sy = exp(-abs(proj.x) * 44.0 - abs(proj.y) * 8.5);
                    spark = (sx + sy) * 0.62 * max(1.0 - sqrt(dist2) * 2.5, 0.0);
                }

                float signal = core + spark;
                if (signal <= 0.001) {
                    continue;
                }
                float mag = (stSafePow(rnd.z, 4.6) * 7.8 + 0.20) * brightScale;
                float twinkle = 0.82 + 0.18 * sin(time * (1.8 + rnd.y * 4.8) + rnd.x * ST_TAU);
                float kelvin = mix(4800.0, 34000.0, stSafePow(fract(rnd.y * 13.7 + rnd.z * 5.3), 0.62));
                vec3 col = (useLut > 0.5) ? stSampleBlackbodyLut(blackbodyLut, kelvin) : stBlackbodyApprox(kelvin);
                // 极亮主星微微偏向无尽星空切伦科夫冰青×恒星白母题
                col = mix(col, vec3(0.36, 0.94, 1.00), (rnd.z > 0.72) ? 0.24 : 0.10);
                total += col * (signal * mag * twinkle * conserve);
            }
        }
    }
    return max(stSanitize(total * nyquist), vec3(0.0));
}

// 完全无极点、无 ±π 接缝的 3D 球面极夜深空星渊（刀身内芯 / 刀光切片 / 观测翼星窗统一底层美学）
// 严格遵循设计总纲：深蓝黑极夜暗部 + 真实暗尘埃裂谷 + 切伦科夫冰青/伽马电紫旋度星云丝 + 3 深度层 3D 能量守恒星海
vec3 stCosmicAbyss3D(
    vec3 worldDir,
    vec3 parallaxShift3D,
    float time,
    float angFoot,
    sampler2D blackbodyLut,
    float useLut,
    float nebulaBoost
) {
    vec3 d = normalize(worldDir);
    // 缓慢宇宙天球进动（绝不引起晕眩，赋予星渊活体生命感）
    float rotA = time * 0.018;
    float ca = cos(rotA);
    float sa = sin(rotA);
    vec3 dRot = vec3(d.x * ca - d.z * sa, d.y, d.x * sa + d.z * ca);

    // 倾斜银道带与双尺度 3D 域扭曲星云（无极点奇异性）
    vec3 galAxis = normalize(vec3(0.34, 0.84, -0.42));
    float galLat = dot(dRot, galAxis);
    float galBand = exp(-galLat * galLat * 11.5);

    vec3 nebP = dRot * 2.65 + parallaxShift3D * 0.45 + vec3(time * 0.014, -time * 0.009, time * 0.011);
    float fA = stFbm3(nebP);
    float fB = stFbm3(nebP * 2.15 + vec3(fA * 1.45 - 0.35, -fA * 1.10, fA * 0.95));
    // 高阶锐利电离星际纤维丝缕
    float filament = stSafePow(1.0 - abs(fB * 2.0 - 1.0), 4.0);
    // 真实暗尘埃吸收裂谷（践行“一半画面是暗的”，造出深不见底的立体反差）
    float dustRift = smoothstep(0.42, 0.74, stFbm3(dRot * 4.2 - vec3(fA * 0.9, 0.25, -fB * 0.7))) * (0.45 + 0.55 * galBand);
    float dustTrans = 1.0 - dustRift * 0.76;

    vec3 deepVoid = vec3(0.0009, 0.0024, 0.0115);
    vec3 cyanNeb = vec3(0.022, 0.44, 0.78) * smoothstep(0.28, 0.82, fA) * (0.38 + 0.85 * galBand);
    vec3 violetNeb = vec3(0.20, 0.06, 0.62) * smoothstep(0.36, 0.86, fB) * (0.32 + 0.72 * galBand);
    vec3 hotFilament = vec3(0.18, 0.90, 1.00) * filament * (0.55 + 0.75 * galBand);

    vec3 bg = deepVoid + ((cyanNeb + violetNeb) * 0.44 + hotFilament * 0.52) * nebulaBoost * dustTrans;

    // 3 层深度递进 3D 球面能量守恒星场（各自施加递进视差偏移，转视角呈现真正立体视差纵深）
    vec3 dNear = normalize(dRot + parallaxShift3D * 0.22);
    vec3 dMid  = normalize(dRot + parallaxShift3D * 0.11);
    vec3 dFar  = normalize(dRot + parallaxShift3D * 0.04);

    vec3 starsNear = stStarLayer3DConserved(dNear, 13.5, time, angFoot, 0.24, 1.38, true,  blackbodyLut, useLut);
    vec3 starsMid  = stStarLayer3DConserved(dMid,  26.0, time, angFoot, 0.30, 0.76, false, blackbodyLut, useLut);
    vec3 starsFar  = stStarLayer3DConserved(dFar,  48.0, time, angFoot, 0.35, 0.42, false, blackbodyLut, useLut);

    // 暗尘埃只部分遮蔽中/深层星辰，前景亮导航星完整穿透，形成强烈的层次纵深
    vec3 accum = bg + starsNear + starsMid * (0.45 + 0.55 * dustTrans) + starsFar * dustTrans;
    return max(stSanitize(accum), vec3(0.0));
}

// 观测翼内嵌动态精密星座连线与天文极坐标星图（每片羽翼独立 seed，全部采用距离自适应线宽 AA 零闪烁）
vec3 stConstellationWindow(vec2 uv, float seed, float time, float camDist, float aaK) {
    // 1. 精密极坐标测绘弧网与辐射经线
    vec2 origin = vec2(0.06, 0.50);
    vec2 p = (uv - origin) * vec2(1.0, 0.56);
    float r = length(p);
    float a = stSafeAtan(p.y, p.x);

    float fluxR, fluxA;
    float arcRings = stDistanceAdaptiveLineAA(fract(r * 8.0) - 0.5, 0.016, camDist, aaK * 3.4, fluxR);
    float radSpokes = stDistanceAdaptiveLineAA(fract(a * (10.0 / ST_PI)) - 0.5, 0.015, camDist, aaK * 3.4, fluxA);
    // 沿外弧微游标刻度短线
    float subTick = stDistanceAdaptiveLineAA(fract(a * (40.0 / ST_PI)) - 0.5, 0.012, camDist, aaK * 3.8, fluxA)
        * smoothstep(0.06, 0.0, abs(fract(r * 8.0) - 0.5));

    // 2. 6 节点动态星座连线（随每片翼独立 seed 排布独一无二的星座图谱）
    vec2 nodes[6];
    for (int i = 0; i < 6; i++) {
        float fi = float(i);
        vec3 h = stHash33(vec3(fi * 3.17 + seed * 37.0, seed * 19.3 + 1.7, fi * 7.13));
        float nx = mix(0.14, 0.88, (fi + 0.22 + 0.56 * h.x) / 6.0);
        float ny = mix(0.20, 0.80, h.y);
        nodes[i] = vec2(nx, ny);
    }

    float lineMask = 0.0;
    float pulseMask = 0.0;
    float nodeGlow = 0.0;
    for (int i = 0; i < 6; i++) {
        vec2 dn = uv - nodes[i];
        float d2 = dot(dn * vec2(1.0, 0.42), dn * vec2(1.0, 0.42));
        float twinkle = 0.72 + 0.28 * sin(time * 3.1 + float(i) * 1.9 + seed * ST_TAU);
        // 导航节点自带精致 4 芒微型十字星标
        float core = exp(-d2 * 1800.0);
        float crossS = (exp(-abs(dn.y) * 95.0 - abs(dn.x) * 18.0) + exp(-abs(dn.x) * 65.0 - abs(dn.y) * 32.0)) * 0.45 * exp(-d2 * 90.0);
        nodeGlow += (core * 1.45 + crossS) * twinkle;

        if (i < 5) {
            float segD = stSegmentDist2D(uv, nodes[i], nodes[i + 1]);
            float fluxSeg;
            float segL = stDistanceAdaptiveLineAA(segD, 0.0032, camDist, aaK * 1.25, fluxSeg);
            lineMask = max(lineMask, segL * fluxSeg);

            // 沿星座连线流动的遥测光粒脉冲
            vec2 ab = nodes[i + 1] - nodes[i];
            float tSeg = stSaturate(dot(uv - nodes[i], ab) / max(dot(ab, ab), 1.0e-5));
            float pWave = exp(-pow((fract(tSeg - time * 0.42 + float(i) * 0.23 + seed) - 0.5) * 9.0, 2.0));
            pulseMask = max(pulseMask, segL * fluxSeg * pWave);
        }
    }

    vec3 gridCol = vec3(0.10, 0.76, 0.96) * ((arcRings * fluxR * 0.34 + radSpokes * fluxA * 0.26 + subTick * 0.28));
    vec3 constCol = vec3(0.26, 0.92, 1.00) * (lineMask * 0.78) + vec3(0.95, 0.99, 1.00) * (pulseMask * 1.35 + nodeGlow * 1.15);
    return max(stSanitize(gridCol + constCol), vec3(0.0));
}

// 各向异性拉丝航天金属着色（结合 6 波长氧化薄膜珠光，供浑天仪环、立体翼骨外框与刀身护手统一使用）
vec3 stAnisoBrushedMetal(
    vec3 N,
    vec3 V,
    vec3 T,
    vec3 L,
    vec3 baseAlbedo,
    vec3 irid,
    float roughT,
    float roughB,
    float filmWeight
) {
    vec3 B = normalize(cross(N, T));
    vec3 H = normalize(L + V);
    float ndl = stSaturate(dot(N, L));
    float ndv = max(abs(dot(N, V)), 0.02);
    float ndh = stSaturate(dot(N, H));
    float tdh = dot(T, H);
    float bdh = dot(B, H);

    // Ward 各向异性微面元分布近似（沿拉丝方向拖长冷银金属高光带）
    float aT = max(roughT, 0.06);
    float aB = max(roughB, 0.06);
    float expo = -((tdh * tdh) / (aT * aT) + (bdh * bdh) / (aB * aB)) / max(ndh * ndh + 0.08, 0.08);
    float specAniso = exp(clamp(expo, -20.0, 0.0)) * (0.28 / (aT * aB)) * (0.35 + 0.65 * ndl);
    float specBroad = stSafePow(ndh, 12.0) * 0.28;

    float fres = stSafePow(1.0 - ndv, 3.4);
    // 上下双半球环境天光反射（暗蓝深空顶光 + 冷灰地反，彻底消除金属塑料感）
    vec3 hemiEnv = mix(vec3(0.05, 0.09, 0.16), vec3(0.24, 0.42, 0.64), N.y * 0.5 + 0.5);
    vec3 specTint = mix(vec3(0.76, 0.90, 1.00), irid, filmWeight);

    vec3 diffuse = baseAlbedo * (hemiEnv * 0.65 + vec3(0.88, 0.95, 1.00) * (ndl * 0.82));
    vec3 specular = specTint * (specAniso * 0.52 + specBroad * 0.35 + fres * 0.68);
    return max(stSanitize(diffuse + specular), vec3(0.0));
}

// ─────────────────────────── Step 3.6 四阶线性 HDR 动态范围纪律 / 动态相变色域 / 武器与翼窗 4/8 芒呼吸主星 ───────────────────────────


// 武器刃面 / 观测星翼 / 圣物图标专用：高辨识度无极点 3D 4 芒 / 8 芒呼吸主星（原创 2×2×2 球面单元算法）
// 相比远景天穹星场放宽窄刃 Nyquist 下限并采用缓和面积补偿，确保窄刀身与翼窗中星辰颗颗璀璨，仅 <3% 针尖核入第 3 阶激发精准星芒
vec3 stWeaponHeroStars3D(
    vec3 worldDir,
    vec3 parallax3D,
    float time,
    float angFoot,
    float phase,
    sampler2D blackbodyLut,
    float useLut
) {
    vec3 total = vec3(0.0);
    vec3 cyanTint = stPhaseNebulaCyan(phase);
    vec3 violetTint = stPhaseNebulaViolet(phase);
    vec3 whiteTint = stPhaseStarWhite(phase);

    // 双尺度层：Layer 0 稀疏 8 芒宝石主星（scale=10.5），Layer 1 中密 4 芒闪烁碎钻星（scale=20.5）
    for (int layer = 0; layer < 2; layer++) {
        float scale = (layer == 0) ? 10.5 : 20.5;
        float density = (layer == 0) ? 0.22 : 0.28;
        float rotRate = (layer == 0) ? 0.022 : -0.015;
        float ca = cos(time * rotRate + float(layer) * 1.1);
        float sa = sin(time * rotRate + float(layer) * 1.1);
        vec3 baseDir = normalize(worldDir + parallax3D * ((layer == 0) ? 0.26 : 0.14));
        vec3 d = normalize(vec3(baseDir.x * ca - baseDir.z * sa, baseDir.y, baseDir.x * sa + baseDir.z * ca));

        vec3 p = d * scale;
        vec3 cellBase = floor(p - 0.5);
        vec3 cellFrac = p - cellBase;

        float foot = clamp(angFoot * scale * 0.95, 0.012, 0.30);
        // 放宽窄刃 Nyquist 下限至 0.34，杜绝细刀刃上星芒被过度衰减至不可见
        float nyquist = max(1.0 - smoothstep(0.22, 0.42, foot), 0.34);

        vec3 bT, bB;
        stSafeOrthoBasis(d, bT, bB);

        vec3 layerSum = vec3(0.0);
        for (int ix = 0; ix <= 1; ix++) {
            for (int iy = 0; iy <= 1; iy++) {
                for (int iz = 0; iz <= 1; iz++) {
                    vec3 off = vec3(float(ix), float(iy), float(iz));
                    vec3 cell = cellBase + off;
                    vec3 rnd = stHash33(cell + vec3(float(layer) * 17.3));
                    if (rnd.x > density) {
                        continue;
                    }
                    vec3 starLocal = off + 0.18 + 0.64 * fract(rnd * 8.13 + vec3(0.21, 0.53, 0.77));
                    vec3 delta = cellFrac - starLocal;
                    float dist2 = dot(delta, delta);
                    if (dist2 > 0.24) {
                        continue;
                    }

                    float r0 = (layer == 0) ? mix(0.026, 0.062, rnd.y * rnd.y) : mix(0.020, 0.044, rnd.y * rnd.y);
                    float rDraw = max(r0, foot * 0.72);
                    float softConserve = stSafePow((r0 * r0) / max(rDraw * rDraw, 1.0e-5), 0.42);
                    float core = exp(-dist2 / max(rDraw * rDraw * 0.20, 1.0e-5));

                    // 4 芒主十字衍射 + 顶档宝石主星（layer 0 且 rnd.z > 0.68）叠加 45° 8 芒星辉
                    float spike = 0.0;
                    if ((layer == 0 && rnd.z > 0.44) || (layer == 1 && rnd.z > 0.76)) {
                        vec2 proj = vec2(dot(delta, bT), dot(delta, bB));
                        float env = max(1.0 - sqrt(dist2) * 2.15, 0.0);
                        float sx = exp(-abs(proj.y) * 52.0 - abs(proj.x) * 8.5);
                        float sy = exp(-abs(proj.x) * 52.0 - abs(proj.y) * 8.5);
                        spike = (sx + sy) * 0.85 * env;
                        if (layer == 0 && rnd.z > 0.68) {
                            vec2 diag = vec2(proj.x + proj.y, proj.x - proj.y) * 0.70710678;
                            float dx = exp(-abs(diag.y) * 58.0 - abs(diag.x) * 12.5);
                            float dy = exp(-abs(diag.x) * 58.0 - abs(diag.y) * 12.5);
                            spike += (dx + dy) * 0.52 * env;
                        }
                    }

                    float sig = core + spike;
                    if (sig <= 0.001) {
                        continue;
                    }

                    // 平滑宝石呼吸脉动（零高频刺眼频闪）
                    float breathPhase = 0.5 + 0.5 * sin(time * (1.4 + rnd.y * 3.1) + rnd.x * ST_TAU);
                    float breath = 0.52 + 0.48 * breathPhase * breathPhase;
                    float mag = (layer == 0)
                        ? (stSafePow(rnd.z, 3.6) * 4.6 + 0.36)
                        : (stSafePow(rnd.z, 4.2) * 2.6 + 0.18);

                    float kelvin = mix(5400.0, 36000.0, stSafePow(fract(rnd.y * 11.9 + rnd.z * 7.1), 0.58));
                    vec3 bbCol = (useLut > 0.5) ? stSampleBlackbodyLut(blackbodyLut, kelvin) : stBlackbodyApprox(kelvin);
                    vec3 accent = mix(cyanTint, violetTint, smoothstep(0.35, 0.85, fract(rnd.x * 19.7)));
                    vec3 starCol = mix(bbCol, accent, 0.34);
                    // 仅针尖核心向恒星白热聚拢，星芒外沿保持高饱和蓝青/电紫/相变绯红
                    starCol = mix(starCol, whiteTint, stSaturate(core * 0.72));

                    layerSum += starCol * (sig * mag * breath * softConserve);
                }
            }
        }
        total += layerSum * nyquist;
    }
    return max(stSanitize(total), vec3(0.0));
}

// 四阶 HDR 能量校准版 3D 无极点极夜星渊（支持 BladePhase 动态双色域相变）
// 严格守住第 0 阶极夜底幕 + 第 1 阶（0.10~0.52）高饱和星云与暗尘埃裂谷，绝不洗白
vec3 stCosmicAbyss3DPhase(
    vec3 worldDir,
    vec3 parallaxShift3D,
    float time,
    float angFoot,
    float phase,
    sampler2D blackbodyLut,
    float useLut,
    float nebulaBoost
) {
    vec3 d = normalize(worldDir);
    float rotA = time * 0.018;
    float ca = cos(rotA);
    float sa = sin(rotA);
    vec3 dRot = vec3(d.x * ca - d.z * sa, d.y, d.x * sa + d.z * ca);

    vec3 galAxis = normalize(vec3(0.34, 0.84, -0.42));
    float galLat = dot(dRot, galAxis);
    float galBand = exp(-galLat * galLat * 10.5);

    vec3 nebP = dRot * 2.55 + parallaxShift3D * 0.42 + vec3(time * 0.014, -time * 0.009, time * 0.011);
    float fA = stFbm3(nebP);
    float fB = stFbm3(nebP * 2.10 + vec3(fA * 1.40 - 0.35, -fA * 1.05, fA * 0.90));
    float fC = stFbm3(nebP * 3.10 - vec3(fB * 0.95, fA * 0.85, -0.4));
    float filament = stSafePow(1.0 - abs(fB * 2.0 - 1.0), 4.2);

    // 真实深邃暗尘埃吸收裂谷（保证约一半底幕保持暗邃，白昼下对比度极强）
    float dustRift = smoothstep(0.38, 0.72, stFbm3(dRot * 4.0 - vec3(fA * 0.95, 0.25, -fB * 0.75))) * (0.50 + 0.50 * galBand);
    float dustTrans = 1.0 - dustRift * 0.82;

    vec3 deepVoid = stPhaseAbyss(phase);
    vec3 cCyan = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cRose = stPhaseNebulaRose(phase);

    // 严控星云主体位于 Linear 0.08~0.50（第 1 阶），饱含钴青/紫罗兰/樱紫层次而零泄白
    vec3 nebBody = cCyan * (smoothstep(0.32, 0.82, fA) * (0.20 + 0.42 * galBand))
        + cViolet * (smoothstep(0.34, 0.84, fB) * (0.24 + 0.46 * galBand))
        + cRose * (smoothstep(0.50, 0.90, fC) * (0.14 + 0.26 * galBand));
    vec3 hotFil = mix(cCyan, cRose, 0.30 + 0.25 * phase) * (filament * (0.22 + 0.32 * galBand));

    vec3 bg = deepVoid + (nebBody * 0.42 + hotFil * 0.45) * nebulaBoost * dustTrans;

    // 中远层微星海（压实宇宙纵深，不与表层 stWeaponHeroStars3D 抢戏）
    vec3 dMid = normalize(dRot + parallaxShift3D * 0.11);
    vec3 dFar = normalize(dRot + parallaxShift3D * 0.04);
    vec3 starsMid = stStarLayer3DConserved(dMid, 26.0, time, angFoot, 0.28, 0.54, false, blackbodyLut, useLut);
    vec3 starsFar = stStarLayer3DConserved(dFar, 48.0, time, angFoot, 0.34, 0.30, false, blackbodyLut, useLut);

    vec3 accum = bg + starsMid * (0.42 + 0.58 * dustTrans) + starsFar * dustTrans;
    return max(stSanitize(accum), vec3(0.0));
}

// 观测翼内嵌天文星金 × 切伦科夫冰青精密星座星图（Step 3.6：三色分频、克制线宽不抢体积星云主体）
vec3 stConstellationWindowGold(vec2 uv, float seed, float time, float camDist, float aaK, float phase) {
    vec2 origin = vec2(0.06, 0.50);
    vec2 p = (uv - origin) * vec2(1.0, 0.56);
    float r = length(p);
    float a = stSafeAtan(p.y, p.x);

    float fluxR, fluxA;
    float arcRings = stDistanceAdaptiveLineAA(fract(r * 8.0) - 0.5, 0.011, camDist, aaK * 3.2, fluxR);
    float radSpokes = stDistanceAdaptiveLineAA(fract(a * (10.0 / ST_PI)) - 0.5, 0.010, camDist, aaK * 3.2, fluxA);
    float subTick = stDistanceAdaptiveLineAA(fract(a * (40.0 / ST_PI)) - 0.5, 0.009, camDist, aaK * 3.6, fluxA)
        * smoothstep(0.05, 0.0, abs(fract(r * 8.0) - 0.5));

    vec2 nodes[6];
    for (int i = 0; i < 6; i++) {
        float fi = float(i);
        vec3 h = stHash33(vec3(fi * 3.17 + seed * 37.0, seed * 19.3 + 1.7, fi * 7.13));
        float nx = mix(0.14, 0.88, (fi + 0.22 + 0.56 * h.x) / 6.0);
        float ny = mix(0.20, 0.80, h.y);
        nodes[i] = vec2(nx, ny);
    }

    float lineMask = 0.0;
    float pulseMask = 0.0;
    float nodeCore = 0.0;
    float nodeSpark = 0.0;
    for (int i = 0; i < 6; i++) {
        vec2 dn = uv - nodes[i];
        float d2 = dot(dn * vec2(1.0, 0.42), dn * vec2(1.0, 0.42));
        float twinkle = 0.66 + 0.34 * sin(time * 2.8 + float(i) * 1.9 + seed * ST_TAU);
        float core = exp(-d2 * 2200.0);
        float crossS = (exp(-abs(dn.y) * 105.0 - abs(dn.x) * 20.0) + exp(-abs(dn.x) * 72.0 - abs(dn.y) * 36.0)) * 0.42 * exp(-d2 * 105.0);
        nodeCore += core * twinkle;
        nodeSpark += crossS * twinkle;

        if (i < 5) {
            float segD = stSegmentDist2D(uv, nodes[i], nodes[i + 1]);
            float fluxSeg;
            float segL = stDistanceAdaptiveLineAA(segD, 0.0024, camDist, aaK * 1.20, fluxSeg);
            lineMask = max(lineMask, segL * fluxSeg);

            vec2 ab = nodes[i + 1] - nodes[i];
            float tSeg = stSaturate(dot(uv - nodes[i], ab) / max(dot(ab, ab), 1.0e-5));
            float pWave = exp(-pow((fract(tSeg - time * 0.38 + float(i) * 0.23 + seed) - 0.5) * 10.0, 2.0));
            pulseMask = max(pulseMask, segL * fluxSeg * pWave);
        }
    }

    vec3 cyanLine = stPhaseNebulaCyan(phase);
    vec3 goldTint = stPhaseAstroGold(phase);
    vec3 whiteCore = stPhaseStarWhite(phase);

    vec3 gridCol = cyanLine * (arcRings * fluxR * 0.16 + radSpokes * fluxA * 0.12)
        + goldTint * (subTick * 0.22);
    vec3 constCol = mix(cyanLine, goldTint, 0.42) * (lineMask * 0.48)
        + goldTint * (pulseMask * 0.92 + nodeSpark * 0.85)
        + whiteCore * (nodeCore * 1.45);
    return max(stSanitize(gridCol + constCol), vec3(0.0));
}
