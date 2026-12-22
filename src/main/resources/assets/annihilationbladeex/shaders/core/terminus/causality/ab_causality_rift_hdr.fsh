#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_spatial_refraction.glsl>
#moj_import <annihilationbladeex:ab_causality_hyper.glsl>

// 湮灭之刃 SE 3「因果坍缩·时空裂痕」线性 HDR 高维晶格星芒 × 4D超立方体锐棱 × 局部冷锋 × 牵引丝通道
// 严守四阶线性 HDR 纪律：
//   · 极夜星云与暗曜断壁不进 HDR（保持高反差吞光表现）；
//   · 仅深处 4D 超立方体锐棱与星芒节点、破碎晶格交汇十字星、局部被晶格映亮的裂口冷青内锋、
//     3cm 地形截交槽、吞噬刃闪与 3~4 根晶格牵引细丝精准跨过 0.92 Bloom 阈值！
uniform sampler2D Sampler0; // R32F 场景原始深度
uniform sampler3D Noise3D;  // GL_TEXTURE12 64³ 体积噪声

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec3 CamPos;
uniform vec4 CaptureMeta; // x=hasNoise3D, yzw=reserved

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in vec3 vViewNorm;
in float vViewDist;
in vec3 vMeta; // x=seed01, y=open01, z=rimWeight01
flat in int vPartId;
flat in float vRollRad;

out vec4 fragColor;

void main() {
    float alpha = vColor.a;
    if (alpha <= 0.004) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.001), vec2(0.999));
    float rawDepth = textureLod(Sampler0, screenUv, 0.0).r;
    float sceneT = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneT + 0.11) {
        discard;
    }

    float devourOverload = vColor.r;
    float openFlash = vColor.g;
    float bpMix = vColor.b;
    float seed01 = vMeta.x;
    float open01 = vMeta.y;
    float rimW = vMeta.z;
    float seedPhase = seed01 * 6.2831853;
    float hasNoise = CaptureMeta.x;

    vec3 rayInto = normalize(vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    vec3 N = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float flowNoise = (hasNoise > 0.5)
        ? textureLod(Noise3D, (vWorldRel + CamPos) * 0.95 + vec3(0.0, AbTime * 0.30, seed01 * 4.7), 0.0).r
        : 0.5;

    float terrainDist = max(sceneT - vViewDist, 0.0);
    float terrainCut = (rawDepth < 0.9998)
        ? exp(-terrainDist * 42.0) * smoothstep(-0.04, 0.008, sceneT - vViewDist) * (1.0 - smoothstep(0.09, 0.14, terrainDist))
        : 0.0;

    vec3 cRoyal = abPhaseRoyalBlue(devourOverload * 0.65);
    vec3 cIndigo = abPhaseElectricIndigo(devourOverload * 0.72);
    vec3 cCyan = abPhaseCyan(devourOverload * 0.58);
    vec3 cSilver = abPhaseSilver(devourOverload * 0.50);
    vec3 cWhite = abPhaseIceWhite(devourOverload * 0.60);
    vec3 cMag = abPhaseMagenta(devourOverload);

    vec3 emit = vec3(0.0);

    if (vPartId == 0) {
        // Part 0：与 Body 100% 锁步的高维几何锐棱 + 晶格交汇星芒（星云暗底绝不加光！）
        vec3 t0;
        vec3 b0;
        stSafeOrthoBasis(N, t0, b0);
        float cr = cos(vRollRad);
        float sr = sin(vRollRad);
        vec3 acrossAxis = cr * t0 - sr * b0;
        vec3 spineAxis = sr * t0 + cr * b0;

        float rx = dot(rayInto, acrossAxis);
        float ry = dot(rayInto, spineAxis);
        float rz = max(dot(rayInto, -N), 0.28);
        vec2 parallaxSlope = clamp(vec2(rx, ry) / rz, vec2(-1.45), vec2(1.45));
        float cavRatio = (0.132 + 0.123 * min(open01, 1.25)) * 0.72;
        float cavDepthIso = (1.0 - rimW) * cavRatio * pow(max(1.0 - vUv.y * vUv.y, 0.0), 1.02);
        vec2 pFlat = vUv - parallaxSlope * cavDepthIso;

        float sideFlip = (seed01 >= 0.5) ? 1.0 : -1.0;
        float yJit = 0.022 * sin(seedPhase * 1.7);
        vec2 mainCenter  = vec2(-0.022 * sideFlip, -0.02 * sideFlip + yJit);
        vec2 orthoCenter = vec2( 0.056 * sideFlip,  0.43 * sideFlip - yJit * 0.6);
        vec2 sub4DCenter = vec2( 0.064 * sideFlip, -0.42 * sideFlip + yJit * 0.6);
        vec2 icoCenter   = vec2(-0.042 * sideFlip,  0.76 * sideFlip);
        vec2 far4DCenter = vec2(-0.050 * sideFlip, -0.80 * sideFlip);

        // 1) 主 4D 超立方体锐棱与 16 节点星芒（清晰主导第一视觉层，吞噬过载瞬间 W 轴燃起裂界洋红→恒星白爆闪！）
        float tOut, tIn, tW, tStar, tGlow;
        abEvalTesseract4D(
            pFlat, parallaxSlope, mainCenter, 0.56, 0.088,
            AbTime, seedPhase, devourOverload, open01, 0.0026,
            tOut, tIn, tW, tStar, tGlow
        );
        emit += mix(cCyan, cWhite, 0.54) * (tOut * (1.26 + 0.72 * openFlash));
        emit += mix(cIndigo, cCyan, 0.48) * (tIn * (0.80 + 0.50 * openFlash));
        emit += mix(cCyan, cWhite, 0.72) * (tW * (1.32 + 1.25 * devourOverload));
        emit += mix(cSilver, cWhite, 0.82) * (tStar * (1.72 + 1.25 * devourOverload + 0.58 * openFlash));
        emit += cMag * ((tW * 1.85 + tStar * 1.25 + tOut * 0.42) * devourOverload);

        // 2) 上腰大号 4D 对偶十六胞体星钻（中深景约 0.74x 亮度梯度，令裂口上半部星钻形态锐利鲜明！）
        float oEq, oW, oStar, oGlow;
        abEvalOrthoplex4D(
            pFlat, parallaxSlope, orthoCenter, 0.72, 0.145,
            AbTime * 0.90, seedPhase + 0.85, devourOverload * 0.85, open01, 0.0024,
            oEq, oW, oStar, oGlow
        );
        emit += mix(cIndigo, cCyan, 0.68) * (oEq * (0.82 + 0.44 * openFlash));
        emit += mix(cCyan, cWhite, 0.66) * (oW * (0.98 + 0.88 * devourOverload));
        emit += mix(cSilver, cWhite, 0.80) * (oStar * (1.22 + 0.84 * devourOverload));
        emit += cMag * ((oW * 1.28 + oStar * 0.85) * devourOverload);

        // 3) 下腰次级 4D 超立方体（中深景约 0.68x 亮度梯度，与主超立方体形成斜对角双星景深呼应！）
        float sOut, sIn, sW, sStar, sGlow;
        abEvalTesseract4D(
            pFlat, parallaxSlope, sub4DCenter, 0.78, 0.068,
            AbTime * 0.76, seedPhase + 2.15, devourOverload * 0.80, open01, 0.0023,
            sOut, sIn, sW, sStar, sGlow
        );
        emit += mix(cRoyal, cCyan, 0.78) * (sOut * (0.84 + 0.42 * openFlash));
        emit += mix(cIndigo, cRoyal, 0.45) * (sIn * (0.56 + 0.30 * openFlash));
        emit += mix(cCyan, cSilver, 0.66) * (sW * (0.88 + 0.80 * devourOverload));
        emit += mix(cSilver, cWhite, 0.76) * (sStar * (1.14 + 0.76 * devourOverload));
        emit += cMag * ((sW * 1.18 + sStar * 0.74) * devourOverload);

        // 4) 上顶深空正二十面体（远景清冷棱芒）
        float icoEdge, icoStar, icoFacet;
        abEvalIcosahedron3D(
            pFlat, parallaxSlope, icoCenter, 0.96, 0.086,
            AbTime * 0.88, seedPhase + 1.15, open01, 0.0021,
            icoEdge, icoStar, icoFacet
        );
        emit += mix(cRoyal, cCyan, 0.76) * (icoEdge * 0.64);
        emit += mix(cSilver, cWhite, 0.64) * (icoStar * 0.90);
        emit += cMag * (icoEdge * devourOverload * 0.48);

        // 5) 下底深渊迷你 4D 超立方体（远景克制微芒，与上顶正二十面体首尾呼应）
        float fOut, fIn, fW, fStar, fGlow;
        abEvalTesseract4D(
            pFlat, parallaxSlope, far4DCenter, 1.08, 0.050,
            AbTime * 0.62, seedPhase + 3.4, devourOverload * 0.55, open01, 0.0019,
            fOut, fIn, fW, fStar, fGlow
        );
        emit += mix(cRoyal, cCyan, 0.66) * ((fOut + fIn * 0.75 + fW) * 0.44);
        emit += mix(cSilver, cCyan, 0.54) * (fStar * 0.64);
        emit += cMag * (fW * devourOverload * 0.45);

        // 6) 浅层破碎晶格矩阵的交汇节点星芒与极细晶棱反光（围绕三座主圣器柔和让位，绝不抢主星群锋芒！）
        vec2 mainProjNow  = mainCenter  - parallaxSlope * 0.56;
        vec2 orthoProjNow = orthoCenter - parallaxSlope * 0.72;
        vec2 sub4DProjNow = sub4DCenter - parallaxSlope * 0.78;
        float clearMain  = smoothstep(0.08, 0.22, length(pFlat - mainProjNow));
        float clearOrtho = smoothstep(0.08, 0.20, length(pFlat - orthoProjNow));
        float clearSub4D = smoothstep(0.07, 0.19, length(pFlat - sub4DProjNow));
        float organicMod = 0.32 + 0.68 * smoothstep(0.28, 0.82, 0.5 + 0.5 * sin(pFlat.y * 5.2 + seedPhase) * cos(pFlat.x * 7.5 - seedPhase * 0.7));
        float matrixWeight = clearMain * clearOrtho * clearSub4D * clamp(smoothstep(0.18, 0.88, rimW) * 0.76 + organicMod * 0.28, 0.07, 0.88);

        float gNear, subNear, starNear, fAlphaNear;
        vec3 fTintNear;
        abEvalCrystalMatrixLayer(
            pFlat + parallaxSlope * 0.18, 5.4, seedPhase, AbTime, 0.010,
            gNear, subNear, starNear, fTintNear, fAlphaNear
        );
        emit += mix(cCyan, cSilver, 0.38) * (gNear * matrixWeight * (0.38 + 0.42 * openFlash));
        emit += mix(cSilver, cWhite, 0.75) * (starNear * matrixWeight * (1.28 + 0.80 * openFlash + 0.75 * devourOverload));
        emit += cMag * ((starNear * 1.05 + gNear * 0.35) * matrixWeight * devourOverload);

        // 裂口贴边暗影衰减，仅在晶格触边局部渗出一丝极细冷芒（绝不整圈发光！）
        float edgeMask = 1.0 - smoothstep(0.84, 0.99, rimW) * 0.75;
        emit *= edgeMask;
        float localRimCatch = smoothstep(0.93, 1.0, rimW) * clamp(gNear * 0.85 + starNear * 1.1 + openFlash * 0.5 + devourOverload * 0.6, 0.0, 1.0);
        emit += mix(cCyan, cWhite, 0.52) * (localRimCatch * 0.82);
        emit += cMag * (localRimCatch * devourOverload * 0.75);
        emit += mix(cCyan, cWhite, 0.50) * (terrainCut * 0.75);

    } else if (vPartId == 1) {
        // Part 1：极暗黑曜撕裂断壁 —— 彻底关闭整圈霓虹框！仅局部晶格映亮区段 + 3cm 入地截交槽微芒！
        float bevel = stSaturate(vUv.y);
        float razor = exp(-bevel * 38.0);
        float catchWave = 0.5 + 0.5 * sin(vUv.x * 23.0 + seedPhase * 2.1 + flowNoise * 3.8);
        float localCrystalCatch = smoothstep(0.66, 0.96, catchWave);
        float arcRun = smoothstep(0.72, 0.98, sin(vUv.x * 22.0 - AbTime * 4.5 + seedPhase) * 0.5 + 0.5);

        emit += mix(cCyan, cWhite, razor * 0.62) * (razor * (localCrystalCatch * 0.82 + openFlash * 1.05 + devourOverload * 0.85) * (0.65 + 0.35 * arcRun));
        emit += cMag * (razor * (localCrystalCatch * 0.95 + 0.25) * devourOverload);
        emit += mix(cCyan, cWhite, 0.55) * (terrainCut * 1.35);
        emit += cIndigo * (terrainCut * 0.42);

    } else if (vPartId == 2) {
        // Part 2：极暗碎晶微屑 —— 仅单侧迎光极微冷锋
        float innerEdge = exp(-stSaturate(vUv.x) * 42.0);
        float sheen = 0.55 + 0.45 * smoothstep(0.50, 0.94, flowNoise);
        emit += mix(cCyan, cWhite, 0.35) * (innerEdge * sheen * (0.45 + 0.55 * openFlash + 0.45 * devourOverload));
        emit += cMag * (innerEdge * devourOverload * 0.55);
        emit += cCyan * (terrainCut * 0.55);

    } else if (vPartId == 3) {
        // Part 3：闭合后 3.0 秒愈合残疤微颤冷银锋线 & 合缝瞬间冰青封刃针闪
        float crossD = abs(vUv.y);
        float endTaper = pow(max(1.0 - vUv.x * vUv.x, 1.0e-4), 0.72);
        float shimmer = 0.64 + 0.36 * sin(vUv.x * 18.0 - AbTime * 5.6 + seedPhase);
        float needle = exp(-crossD * (14.0 + 16.0 * openFlash));
        vec3 scarTint = mix(mix(cSilver, cCyan, 0.58), cWhite, clamp(openFlash * 0.9 + 0.18, 0.0, 1.0));
        emit += scarTint * (needle * endTaper * shimmer * (0.92 + 2.35 * openFlash));

    } else if (vPartId == 5) {
        // Part 5：吞噬前半拍 3~4 根极细折角晶格牵引丝（锐利冰青→星白，过载微带洋红）
        float crossD = abs(vUv.y);
        float endFade = smoothstep(0.0, 0.08, vUv.x) * (1.0 - smoothstep(0.88, 1.0, vUv.x));
        float pulse = 0.72 + 0.28 * sin(vUv.x * 26.0 - AbTime * 16.0 + seedPhase);
        float coreThread = exp(-crossD * 14.0);
        emit += mix(cCyan, cWhite, coreThread * 0.72) * (coreThread * endFade * pulse * 1.65);
        emit += cMag * (coreThread * endFade * devourOverload * 0.85);

    } else {
        // Part 4：吞噬沿脊十字空间刃闪（锐利不过曝）
        float crossD = abs(vUv.y);
        float endTaper = pow(max(1.0 - vUv.x * vUv.x, 1.0e-4), 0.62);
        float coreBlade = exp(-crossD * 26.0);
        float outerHalo = exp(-crossD * 6.5) * 0.34;
        vec3 slashTint = mix(cCyan, cWhite, coreBlade * 0.76);
        emit += slashTint * ((coreBlade * 1.95 + outerHalo * 0.78) * endTaper * (0.85 + 0.45 * flowNoise));
        emit += cMag * (outerHalo * endTaper * (0.45 + 0.82 * devourOverload));
    }

    if (bpMix > 0.005) {
        float mono = min(stLuma(emit) * 0.26, 0.75);
        emit = mix(emit, vec3(mono * 0.965, mono * 0.982, mono), bpMix);
    }

    emit *= alpha;
    if (max(emit.r, max(emit.g, emit.b)) < 0.004) {
        discard;
    }
    fragColor = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(5.6)), 1.0);
}
