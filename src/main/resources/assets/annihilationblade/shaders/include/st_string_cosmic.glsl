// =================================================================================================
// SE 2「宇宙弦切 2.0 · 次元裁界」纯深空无尽星海断面公共库（Step 9.5 · GLSL 150 · 零嵌套引入）
//   前置依赖（由调用方 .fsh 平铺 #moj_import）：
//     st_common.glsl / st_optics.glsl / st_optics_cosmic.glsl / st_avaritia_cosmic.glsl
//   设计红线：
//     - 严格纯深空蓝青金白色板（0% 粉紫 / 0% 洋红 / 0% 脏负片）；
//     - 统一服务 3D 空间板块裂隙、3D 立体弦刃裂幕、3D 视差星海地裂斩痕与 3D 实体实心断面封口；
//     - 全部分支内 3D 噪声强制使用 textureLod(..., 0.0)，零 GLSL 导数 UB。
// =================================================================================================

// 切平面角距投影高密钻石星海层（继承 Step 9.4 突破：零径向脱靶、倾斜银河密集带、4/8 芒针锋主星）
vec3 stStringStarLayer8Tap(
    vec3 dir,
    float scale,
    float density,
    float brightScale,
    bool allowHeroCross,
    float time,
    float angFoot,
    float phase,
    sampler2D blackbodyLut,
    inout float pinSpikeAcc
) {
    vec3 d = normalize(dir);
    vec3 p = d * scale;
    vec3 cellBase = floor(p - 0.5);
    vec3 cellFrac = p - cellBase;

    float foot = clamp(angFoot * scale * 0.96, 0.010, 0.28);
    float nyquist = 1.0 - smoothstep(0.20, 0.32, foot);
    if (nyquist <= 0.002) {
        return vec3(0.0);
    }

    float galLat = dot(d, vec3(0.296, 0.788, -0.539));
    float mwBoost = 0.64 + 0.36 * exp(-galLat * galLat * 4.2);
    float effDensity = min(0.96, density * mwBoost);

    vec3 bT, bB;
    stSafeOrthoBasis(d, bT, bB);
    vec3 cCyan  = stPhaseNebulaCyan(phase);
    vec3 cGold  = stPhaseAstroGold(phase);
    vec3 cWhite = stPhaseStarWhite(phase);

    vec3 total = vec3(0.0);
    for (int ix = 0; ix <= 1; ix++) {
        for (int iy = 0; iy <= 1; iy++) {
            for (int iz = 0; iz <= 1; iz++) {
                vec3 off = vec3(float(ix), float(iy), float(iz));
                vec3 cell = cellBase + off;
                vec3 rnd = stHash33(cell);
                if (rnd.x > effDensity) {
                    continue;
                }
                vec3 localPos = off + 0.18 + 0.64 * fract(rnd * 7.31 + vec3(0.17, 0.43, 0.79));
                vec3 delta = cellFrac - localPos;

                float radComp = dot(delta, d);
                float radDist = abs(radComp);
                if (radDist > 0.50) {
                    continue;
                }
                vec3 perp = delta - d * radComp;
                float dist2 = dot(perp, perp);
                if (dist2 > 0.18) {
                    continue;
                }

                float radFade = smoothstep(0.50, 0.16, radDist);
                float r0 = allowHeroCross
                    ? mix(0.024, 0.055, rnd.y * rnd.y)
                    : mix(0.020, 0.044, rnd.y * rnd.y);
                float rDraw = max(r0, foot);
                float conserve = stSafePow(r0 / max(rDraw, 1.0e-4), 0.80);
                float core = exp(-dist2 / max(rDraw * rDraw * 0.28, 1.0e-5));
                float softDot = exp(-dist2 / max(rDraw * rDraw * 1.45, 1.0e-5)) * 0.22;

                float spark = 0.0;
                if (allowHeroCross && rnd.z > 0.54) {
                    vec2 q = vec2(dot(perp, bT), dot(perp, bB));
                    float rayLen = mix(10.0, 4.6, smoothstep(0.54, 0.99, rnd.z));
                    float sx = exp(-abs(q.y) * 84.0 - abs(q.x) * rayLen);
                    float sy = exp(-abs(q.x) * 84.0 - abs(q.y) * rayLen);
                    float diag = 0.0;
                    if (rnd.z > 0.80) {
                        vec2 qd = vec2(q.x + q.y, q.y - q.x) * 0.70710678;
                        diag = (exp(-abs(qd.y) * 98.0 - abs(qd.x) * 10.2) + exp(-abs(qd.x) * 98.0 - abs(qd.y) * 10.2)) * 0.55;
                    }
                    spark = (sx + sy + diag) * 0.95 * max(1.0 - sqrt(dist2) * 2.15, 0.0);
                }

                float signal = (core + softDot + spark) * radFade;
                if (signal <= 0.001) {
                    continue;
                }
                float twinkle = 0.78 + 0.22 * sin(time * (2.4 + rnd.y * 5.2) + rnd.x * ST_TAU);
                float mag = (stSafePow(rnd.z, 2.4) * 6.5 + 0.72) * brightScale * twinkle;
                float kelvin = mix(4800.0, 36000.0, stSafePow(fract(rnd.y * 13.7 + rnd.z * 5.3), 0.54));
                vec3 col = stSampleBlackbodyLut(blackbodyLut, kelvin);
                col = mix(col, cCyan, (rnd.z > 0.62) ? 0.36 : 0.18);
                if (rnd.y > 0.82) {
                    col = mix(col, cGold, 0.65);
                }
                col = mix(col, cWhite, core * 0.68);

                total += col * (signal * mag * conserve);
                if (allowHeroCross && rnd.z > 0.78) {
                    pinSpikeAcc += (core * 2.5 + spark * 0.75) * radFade * twinkle * conserve * nyquist;
                }
            }
        }
    }
    return max(stSanitize(total * nyquist), vec3(0.0));
}

// 12 座全天球覆盖的遥远倾斜哈勃微缩旋涡星系（暖金核球 × 皇家蓝/切伦科夫冰青旋臂）
vec3 stStringMicroGalaxies(vec3 dir, float phase) {
    const vec3 dirs[12] = vec3[12](
        vec3( 0.440,  0.330,  0.835),
        vec3(-0.520,  0.260,  0.814),
        vec3( 0.210, -0.560,  0.801),
        vec3(-0.340, -0.580,  0.740),
        vec3( 0.620, -0.340, -0.707),
        vec3(-0.420,  0.500, -0.757),
        vec3( 0.160,  0.140, -0.977),
        vec3(-0.280, -0.180, -0.943),
        vec3( 0.360,  0.380, -0.852),
        vec3(-0.480, -0.360, -0.800),
        vec3( 0.780,  0.220,  0.585),
        vec3(-0.760, -0.240,  0.604)
    );
    const vec3 tilts[12] = vec3[12](
        vec3( 0.46, 0.44, 0.056),
        vec3(-0.72, 0.40, 0.052),
        vec3( 1.05, 0.42, 0.054),
        vec3(-1.25, 0.46, 0.050),
        vec3( 0.62, 0.38, 0.052),
        vec3(-0.38, 0.44, 0.055),
        vec3( 0.85, 0.42, 0.050),
        vec3(-0.54, 0.40, 0.048),
        vec3( 1.18, 0.44, 0.052),
        vec3(-0.92, 0.42, 0.050),
        vec3( 0.34, 0.44, 0.054),
        vec3(-1.08, 0.40, 0.052)
    );

    vec3 cRoyal = mix(vec3(0.02, 0.28, 1.00), vec3(0.08, 0.44, 1.00), phase);
    vec3 cCyan  = stPhaseNebulaCyan(phase);
    vec3 cGold  = stPhaseAstroGold(phase);
    vec3 cWhite = stPhaseStarWhite(phase);

    vec3 acc = vec3(0.0);
    for (int i = 0; i < 12; i++) {
        vec3 gDir = normalize(dirs[i]);
        float cosA = dot(dir, gDir);
        if (cosA < 0.980) {
            continue;
        }
        vec3 gT, gB;
        stSafeOrthoBasis(gDir, gT, gB);
        vec2 local = vec2(dot(dir - gDir * cosA, gT), dot(dir - gDir * cosA, gB)) / tilts[i].z;
        float ca = cos(tilts[i].x);
        float sa = sin(tilts[i].x);
        vec2 p = vec2(local.x * ca - local.y * sa, (local.x * sa + local.y * ca) / tilts[i].y);
        float r = length(p);
        if (r > 1.35) {
            continue;
        }
        float theta = stSafeAtan(p.y, p.x);
        float logR = log(max(r, 0.035));
        float arm = 0.5 + 0.5 * cos(2.0 * theta - 4.4 * logR + float(i) * 1.7);
        float armRidge = stSafePow(arm, 2.2) * exp(-r * 2.10) * smoothstep(0.04, 0.22, r);
        float core = exp(-r * r * 14.5);
        float halo = exp(-r * 2.8) * 0.24;
        vec3 gCol = mix(cRoyal, cCyan, smoothstep(0.15, 0.85, arm)) * (armRidge * 1.45 + halo)
                  + mix(cGold, cWhite, core * 0.65) * (core * 2.4);
        acc += gCol * smoothstep(0.980, 0.992, cosA);
    }
    return max(stSanitize(acc), vec3(0.0));
}

// 宇宙弦切统一双层深空断面求值：
//   outBodyAbyss = 极夜墨黑蓝深空吸光底幕 + 克制第 1 阶 64³ 体积星云（绝不泄白）
//   outStarHdr   = 高密 16-tap 钻石繁星 + 微缩旋涡星系 + 视角跟随 16 层无尽星空 + 稀疏针锋尖峰
void stEvalStringCosmicAbyss(
    vec3 rayDir,
    mat4 invView,
    float time,
    float angFoot,
    float phase,
    sampler3D noise3D,
    sampler2D blackbodyLut,
    float avaritiaMix,
    out vec3 outBodyAbyss,
    out vec3 outStarHdr
) {
    vec3 d = normalize(rayDir);
    vec3 cRoyal = mix(vec3(0.018, 0.18, 0.88), vec3(0.055, 0.32, 0.98), phase);
    vec3 cCyan  = stPhaseNebulaCyan(phase);
    vec3 cWhite = stPhaseStarWhite(phase);

    // 1. 极夜深靛虚空基座 + 双层 64³ 雕刻体积星云与暗尘埃峡谷（保持 55%+ 真黑高反差！）
    vec3 nebP1 = d * 1.45 + vec3(time * 0.012, -time * 0.009, time * 0.007);
    vec4 n1 = textureLod(noise3D, nebP1, 0.0);
    vec3 nebP2 = d * 3.10 + (n1.rgb - 0.5) * 0.58 - vec3(0.0, time * 0.016, time * 0.011);
    vec4 n2 = textureLod(noise3D, nebP2, 0.0);

    float galPlane = exp(-pow(dot(d, vec3(0.28, 0.78, -0.56)) * 2.1, 2.0));
    float dustCanyon = smoothstep(0.36, 0.66, n1.g * 0.65 + n2.r * 0.35);
    float nebCloud = smoothstep(0.42, 0.84, n1.r * 0.55 + n2.b * 0.45) * (0.45 + 0.55 * galPlane);
    float silkFilament = stSafePow(1.0 - abs(n2.a * 2.0 - 1.0), 4.2) * (0.35 + 0.65 * galPlane);

    vec3 abyssBase = vec3(0.0004, 0.0014, 0.0078);
    // 深邃高饱和皇家蓝/切伦科夫暗星云仅留在吸光底幕中（饱和蓝青宇宙纵深，绝不进入 HDR 泛光引发白雾！）
    vec3 nebCol = mix(cRoyal * 1.35, cCyan * 0.78, smoothstep(0.32, 0.84, n2.g)) * (nebCloud * 0.22 + silkFilament * 0.20) * (1.0 - dustCanyon * 0.76);
    outBodyAbyss = max(stSanitize(abyssBase + nebCol * 0.65), vec3(0.0));

    // 2. 100% 全分辨率切平面双层钻石星海 + 哈勃微缩旋涡星系（极黑背景 + 颗颗如碎钻针尖！）
    float pinSpike = 0.0;
    vec3 dustStars = stStringStarLayer8Tap(d, 62.0, 0.78, 0.72, false, time, angFoot, phase, blackbodyLut, pinSpike);
    vec3 heroStars = stStringStarLayer8Tap(d, 24.0, 0.58, 1.42, true,  time, angFoot, phase, blackbodyLut, pinSpike);
    vec3 galaxies  = stStringMicroGalaxies(d, phase);

    // 3. 可选叠加 16 层视角跟随无尽星空视差（仅保留高反差纯净星点，抑制灰蓝底雾！）
    vec3 avStars = vec3(0.0);
    if (avaritiaMix > 0.01) {
        vec3 avRay = stAvaritiaViewRay(d, invView, 0.78, vec3(0.0));
        vec3 avBgLin, avStLin;
        stEvalAvaritiaCosmic(avRay, time, 1.75, phase, 1.15, avBgLin, avStLin);
        outBodyAbyss += avBgLin * (0.10 * avaritiaMix);
        float avLum = max(avStLin.r, max(avStLin.g, avStLin.b));
        float crispGate = smoothstep(0.14, 0.55, avLum);
        avStars = avStLin * (0.72 * crispGate * avaritiaMix);
    }

    vec3 starBody = stSoftKneeClamp(dustStars + heroStars * 0.88 + galaxies * 1.15 + avStars, 0.65);
    vec3 spikes = cWhite * min(pinSpike * 1.15, 5.2);
    outStarHdr = max(stSanitize(starBody + spikes), vec3(0.0));
}

// 纯深空 Kaiser–Stebbins 双侧切锋色（+1 = 切伦科夫冰青，-1 = 克制天文星金，0% 粉紫）
vec3 stStringKaiserEdgeColor(float sideSign, float phase) {
    vec3 cCyan = mix(vec3(0.10, 0.94, 1.00), stPhaseNebulaCyan(phase), 0.45);
    vec3 cGold = mix(vec3(1.00, 0.81, 0.40), stPhaseAstroGold(phase), 0.50);
    return (sideSign >= 0.0) ? cCyan : cGold;
}

// 纯深空 6 波段棱镜色散（深钴 → 皇家蓝 → 切伦科夫青 → 冰绿青 → 炽星白 → 天文星金）
vec3 stStringPrismTint(float u) {
    float t = stSaturate(u);
    vec3 c0 = vec3(0.06, 0.22, 0.92);
    vec3 c1 = vec3(0.12, 0.88, 1.00);
    vec3 c2 = vec3(0.92, 0.98, 1.00);
    vec3 c3 = vec3(1.00, 0.82, 0.42);
    if (t < 0.35) {
        return mix(c0, c1, t / 0.35);
    }
    if (t < 0.72) {
        return mix(c1, c2, (t - 0.35) / 0.37);
    }
    return mix(c2, c3, (t - 0.72) / 0.28);
}
