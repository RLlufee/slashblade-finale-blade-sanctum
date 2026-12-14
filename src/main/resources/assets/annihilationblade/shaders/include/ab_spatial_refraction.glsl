// 湮灭之刃 3.0（Annihilation Blade）星渊冷靛断界色板、B1 多平面实景空间折射与蓝图 CAD 公共库
// 零嵌套 #moj_import（须在 st_common.glsl 之后引入，OpenGL 3.2 Core / GLSL 150）
//
// 色彩宪法（100% 源自 annihilation_blade.png 原画实测，0% 暖黄/鎏金）：
//   态 I  深渊冷靛态 (phase = 0.0)：极夜渊蓝 #03081C × 皇家深空蓝 #123EA8 × 电光靛紫 #5C2EE8
//                                   × 空间冰青 #32E6FF × 铂银冷星白 #C8E2FF × 极克制洋红细线 #E83CD8
//   态 II 裂界终焉态 (phase = 1.0)：深渊黑靛压暗 × 超频电光靛紫 × 切伦科夫冰白青 × 燃起裂界洋红锋线
//   态 III 蓝图抹除态 (bp   = 1.0)：100% 纯黑墨底 #000000 × 极锐瓷白 CAD 线稿 #F5FAFF × 苍银刻线 #B8CBE8

// ── 1. 三态连续色板基元（全部线性 HDR 空间） ──

vec3 abPhaseAbyss(float phase) {
    vec3 cold = vec3(0.0022, 0.0055, 0.0185);
    vec3 awak = vec3(0.0045, 0.0018, 0.0155);
    return mix(cold, awak, stSaturate(phase));
}

vec3 abPhaseRoyalBlue(float phase) {
    vec3 cold = vec3(0.022, 0.098, 0.420);
    vec3 awak = vec3(0.048, 0.118, 0.520);
    return mix(cold, awak, stSaturate(phase));
}

vec3 abPhaseElectricIndigo(float phase) {
    vec3 cold = vec3(0.135, 0.042, 0.680);
    vec3 awak = vec3(0.245, 0.058, 0.880);
    return mix(cold, awak, stSaturate(phase));
}

vec3 abPhaseCyan(float phase) {
    vec3 cold = vec3(0.055, 0.720, 0.960);
    vec3 awak = vec3(0.185, 0.860, 1.000);
    return mix(cold, awak, stSaturate(phase));
}

vec3 abPhaseSilver(float phase) {
    vec3 cold = vec3(0.580, 0.720, 0.920);
    vec3 awak = vec3(0.760, 0.840, 1.000);
    return mix(cold, awak, stSaturate(phase));
}

vec3 abPhaseMagenta(float phase) {
    vec3 cold = vec3(0.680, 0.055, 0.560);
    vec3 awak = vec3(0.950, 0.075, 0.720);
    return mix(cold, awak, stSaturate(phase));
}

vec3 abPhaseIceWhite(float phase) {
    vec3 cold = vec3(0.860, 0.945, 1.000);
    vec3 awak = vec3(0.985, 0.920, 1.000);
    return mix(cold, awak, stSaturate(phase));
}

// ── 2. B1 跨平台 3×2 世界捕获图集安全采样（textureLod 零动态分支导数 UB，严格半纹素防渗） ──

vec4 abSampleWorldCubeAtlas(sampler2D atlasTex, vec3 dir, float faceSize) {
    vec3 d = normalize(dir + vec3(0.0, 0.0, 1.0e-7));
    vec3 ad = abs(d);
    vec2 tile;
    vec2 uv;
    if (ad.x >= ad.y && ad.x >= ad.z) {
        float inv = 1.0 / max(ad.x, 1.0e-5);
        if (d.x >= 0.0) {
            tile = vec2(0.0, 0.0); // 0: +X
            uv = vec2(d.z * inv, d.y * inv) * 0.5 + 0.5;
        } else {
            tile = vec2(1.0, 0.0); // 1: -X
            uv = vec2(-d.z * inv, d.y * inv) * 0.5 + 0.5;
        }
    } else if (ad.y >= ad.x && ad.y >= ad.z) {
        float inv = 1.0 / max(ad.y, 1.0e-5);
        if (d.y >= 0.0) {
            tile = vec2(2.0, 0.0); // 2: +Y
            uv = vec2(d.x * inv, d.z * inv) * 0.5 + 0.5;
        } else {
            tile = vec2(0.0, 1.0); // 3: -Y
            uv = vec2(d.x * inv, -d.z * inv) * 0.5 + 0.5;
        }
    } else {
        float inv = 1.0 / max(ad.z, 1.0e-5);
        if (d.z >= 0.0) {
            tile = vec2(1.0, 1.0); // 4: +Z
            uv = vec2(-d.x * inv, d.y * inv) * 0.5 + 0.5;
        } else {
            tile = vec2(2.0, 1.0); // 5: -Z
            uv = vec2(d.x * inv, d.y * inv) * 0.5 + 0.5;
        }
    }
    float halfTexel = 0.5 / max(faceSize, 64.0);
    vec2 safeLocal = clamp(uv, vec2(halfTexel), vec2(1.0 - halfTexel));
    vec2 atlasUv = (tile + safeLocal) / vec2(3.0, 2.0);
    return stSanitize4(textureLod(atlasTex, atlasUv, 0.0));
}

// ── 3. 深渊星裂多层切线视差（64³ Noise3D 驱动，冷靛宝蓝×电光紫×极微冰青星针） ──

vec3 abEvalAbyssRiftParallax(
    vec3 rayDir,
    vec2 localUv,
    float shardSeed,
    float phase,
    float time,
    sampler3D noiseTex,
    float hasNoise3D
) {
    vec3 cAbyss = abPhaseAbyss(phase);
    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cMagenta = abPhaseMagenta(phase);

    vec3 accum = cAbyss;
    vec3 rd = normalize(rayDir + vec3(0.0, 0.0, 1.0e-6));

    // 三层深度错位星渊裂云（保证深空暗腔占比 >= 65%，不洗白）
    for (int i = 0; i < 3; i++) {
        float fi = float(i);
        float depth = 0.35 + fi * 0.58;
        vec3 p = rd * (1.85 + fi * 1.15)
            + vec3(localUv * (0.9 + fi * 0.45), depth)
            + vec3(shardSeed * 1.37 - time * (0.04 + 0.02 * fi), shardSeed * 0.73 + time * 0.025, fi * 0.41);

        float cloud;
        float ridge;
        float curlVal;
        if (hasNoise3D > 0.5) {
            vec4 s = textureLod(noiseTex, p * 0.28, 0.0);
            cloud = smoothstep(0.36, 0.86, s.r);
            ridge = stSafePow(stSaturate(s.g), 2.8);
            curlVal = s.a;
        } else {
            float n1 = stNoise3(p * 1.65);
            float n2 = stNoise3(p * 3.45 + vec3(n1 * 1.2, -0.6, 0.4));
            cloud = smoothstep(0.38, 0.86, n1);
            ridge = stSafePow(1.0 - abs(n2 * 2.0 - 1.0), 3.0);
            curlVal = n2;
        }

        vec3 tint = mix(cRoyal, cIndigo, smoothstep(0.25, 0.85, curlVal + fi * 0.16));
        tint = mix(tint, cCyan, ridge * (0.35 + 0.25 * (1.0 - fi * 0.3)));
        tint += cMagenta * (smoothstep(0.76, 0.96, ridge) * (0.14 + 0.42 * phase));

        float w = (0.34 - fi * 0.07);
        accum += tint * (cloud * 0.22 + ridge * 0.52) * w;
    }

    // 深空微缩针尖碎星（仅稀疏极亮点，杜绝麻点噪屏）
    vec3 starCell = floor(rd * 42.0 + vec3(shardSeed * 7.1));
    vec3 starLocal = fract(rd * 42.0 + vec3(shardSeed * 7.1)) - 0.5;
    float starHash = stHash13(starCell);
    float starMask = smoothstep(0.935, 0.992, starHash);
    float starDist = length(starLocal);
    float starCore = exp(-starDist * starDist * 42.0) * starMask;
    vec3 starCol = mix(abPhaseSilver(phase), cCyan, fract(starHash * 17.3));
    accum += starCol * (starCore * 1.45);

    return max(stSanitize(accum), vec3(0.0));
}

// ── 4. B1 破碎空间镜面多平面实景折射 + 三通道柯西色散（立方图集 + SSR 自动平滑衔接） ──

vec3 abEvalMirrorFacetRefraction(
    vec2 screenUv,
    vec3 viewDirWorld,
    vec3 facetNormalWorld,
    vec2 localUv,
    float shardSeed,
    float phase,
    float time,
    sampler2D sceneTex,
    sampler2D cubeAtlasTex,
    float hasCubeAtlas,
    float cubeFaceSize,
    sampler3D noiseTex,
    float hasNoise3D
) {
    vec3 V = normalize(viewDirWorld + vec3(0.0, 0.0, 1.0e-6));
    vec3 N = normalize(facetNormalWorld + vec3(0.0, 1.0e-6, 0.0));
    float ndv = abs(dot(N, V));

    // 为每块镜片赋予独立的异向歪斜空间旋转，制造“透过碎镜窥见错位现实”的强烈非欧感
    float twistAng = (fract(shardSeed * 3.17) - 0.5) * 1.45 + sin(time * 0.35 + shardSeed * 6.28) * 0.06;
    vec3 rDir = reflect(-V, N);
    vec2 rotXZ = stRot2(twistAng) * rDir.xz;
    vec3 skewedDir = normalize(vec3(rotXZ.x, rDir.y * 0.92 + (fract(shardSeed * 5.71) - 0.5) * 0.42, rotXZ.y));

    // 三通道柯西色散微偏角（红/绿/蓝分别沿切向轻微分光，保留清晰可辨的现实地形轮廓）
    vec3 tAxis;
    vec3 bAxis;
    stSafeOrthoBasis(skewedDir, tAxis, bAxis);
    float dispScale = 0.018 + (1.0 - ndv) * 0.026;

    vec3 worldRefract = vec3(0.0);
    float worldHitWeight = 0.0;

    if (hasCubeAtlas > 0.5) {
        vec4 sR = abSampleWorldCubeAtlas(cubeAtlasTex, skewedDir + tAxis * dispScale, cubeFaceSize);
        vec4 sG = abSampleWorldCubeAtlas(cubeAtlasTex, skewedDir, cubeFaceSize);
        vec4 sB = abSampleWorldCubeAtlas(cubeAtlasTex, skewedDir - tAxis * dispScale, cubeFaceSize);
        worldRefract = vec3(sR.r, sG.g, sB.b);
        // 实景命中地形时提亮折射辨识度，纯天空区域让位给更深邃的冷靛星渊裂谷
        float isTerrain = 1.0 - smoothstep(18000.0, 50000.0, sG.a);
        worldHitWeight = mix(0.36, 0.72, isTerrain);
    } else {
        // 回落路径：基于屏幕空间的错位旋转折射（SSR），保证关闭/让权 WorldCapture 时依然具玻璃折射感
        vec2 perpShift = (stRot2(twistAng) * (localUv - 0.5)) * 0.085 + N.xy * 0.042;
        vec2 uvG = clamp(screenUv + perpShift, vec2(0.004), vec2(0.996));
        vec2 uvR = clamp(uvG + vec2(dispScale * 0.32, -dispScale * 0.14), vec2(0.004), vec2(0.996));
        vec2 uvB = clamp(uvG - vec2(dispScale * 0.32, -dispScale * 0.14), vec2(0.004), vec2(0.996));
        worldRefract = vec3(
            textureLod(sceneTex, uvR, 0.0).r,
            textureLod(sceneTex, uvG, 0.0).g,
            textureLod(sceneTex, uvB, 0.0).b
        );
        worldHitWeight = 0.54;
    }

    // 压暗并赋予暗曜冷靛玻璃镀膜，但清晰保留歪斜世界地形/建筑/天际线的明暗对比与玻璃斜反光
    float refLuma = stLuma(worldRefract);
    vec3 tintedWorld = mix(worldRefract, worldRefract * vec3(0.68, 0.88, 1.24), 0.36);
    tintedWorld = (tintedWorld / (1.0 + refLuma * 0.38)) * 0.78;
    // 镜片玻璃表面一道极柔和的对角冷银斜反光带（一眼识别为抛光水晶玻璃而非平面贴图）
    float glassSheen = exp(-pow(((localUv.x * 0.72 + localUv.y * 0.69) - (0.72 + 0.16 * sin(shardSeed * 9.0 + time * 0.5))) / 0.14, 2.0));

    vec3 abyssRift = abEvalAbyssRiftParallax(skewedDir, localUv, shardSeed, phase, time, noiseTex, hasNoise3D);
    // 中心清晰透出歪斜实景 + 深渊星裂并存；掠射角菲涅尔提升星渊与冷银玻璃反光
    float fresnel = stSafePow(1.0 - ndv, 3.0);
    vec3 bodyCol = mix(abyssRift * 0.95, tintedWorld + abyssRift * 0.42, clamp(worldHitWeight * 1.12, 0.0, 0.88) * (1.0 - fresnel * 0.38));
    bodyCol += mix(abPhaseCyan(phase), abPhaseSilver(phase), 0.52) * (fresnel * 0.36 + glassSheen * 0.16);

    return max(stSanitize(bodyCol), vec3(0.0));
}

// ── 5. 蓝图抹除态 100% 纯黑瓷白 CAD 转换（严格 0% 蓝紫青红杂色） ──

vec3 abConvertToBlueprintCad(float lineMask, float minorTickMask, float baseLuma) {
    float inkFill = clamp(baseLuma * 0.018, 0.0, 0.025);
    float cadSilver = stSaturate(minorTickMask) * 0.58;
    float cadWhite = stSaturate(lineMask) * 1.15;
    float mono = inkFill + cadSilver + cadWhite;
    // 严格中性瓷白苍银（纯灰阶仅允许微不可察的冷瓷白 0.96:0.98:1.00，0 杂色）
    return vec3(mono * 0.965, mono * 0.982, mono);
}

// ── 6. Ward 各向异性冷黑曜拉丝金属着色器（物理双光主辅反射 + 菲涅尔掠射银光） ──

vec3 abAnisoBrushedMetal(
    vec3 N,
    vec3 V,
    vec3 T,
    vec3 L,
    vec3 baseCol,
    vec3 specTint,
    float roughT,
    float roughB,
    float metallic
) {
    vec3 n = normalize(N + vec3(0.0, 1.0e-6, 0.0));
    vec3 v = normalize(V + vec3(0.0, 0.0, 1.0e-6));
    vec3 t = normalize(T - n * dot(T, n) + vec3(1.0e-5, 0.0, 0.0));
    vec3 b = normalize(cross(n, t));
    vec3 l = normalize(L + vec3(0.0, 1.0e-6, 0.0));

    float ndv = max(abs(dot(n, v)), 0.04);
    float ndl = stSaturate(dot(n, l));
    float wrapDiff = 0.28 + 0.72 * ndl;

    // 主光 Ward 各向异性拉丝高光
    vec3 halfVec = normalize(v + l);
    float ndh = max(abs(dot(n, halfVec)), 0.02);
    float hdt = dot(halfVec, t);
    float hdb = dot(halfVec, b);
    float rt = max(roughT, 0.06);
    float rb = max(roughB, 0.06);
    float expo = -((hdt * hdt) / (rt * rt) + (hdb * hdb) / (rb * rb)) / max(ndh * ndh, 0.04);
    float wardMain = exp(clamp(expo, -24.0, 0.0)) / max(4.0 * ST_PI * rt * rb * sqrt(max(ndl * ndv, 0.02)), 0.12);
    wardMain = min(wardMain, 2.2) * (0.25 + 0.75 * ndl);

    // 辅光（来自冷深空背侧的暗蓝青掠射轮廓高光，让立体切面轮廓时刻清晰）
    vec3 lRim = normalize(vec3(-l.x * 0.85, 0.35, -l.z * 0.85));
    vec3 hRim = normalize(v + lRim);
    float rimSpec = stSafePow(max(abs(dot(n, hRim)), 0.0), 18.0) * 0.32;

    float fresnel = stSafePow(1.0 - ndv, 3.6);
    vec3 diff = baseCol * wrapDiff * (1.0 - metallic * 0.42);
    vec3 spec = mix(vec3(0.65, 0.80, 1.00), specTint, 0.65) * (wardMain * (0.42 + 0.48 * metallic) + rimSpec + fresnel * 0.28);
    return max(stSanitize(diff + spec), vec3(0.0));
}
