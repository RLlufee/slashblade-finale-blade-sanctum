#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_spatial_refraction.glsl>
#moj_import <annihilationbladeex:ab_causality_hyper.glsl>

// 湮灭之刃 SE 3「因果坍缩·时空裂痕」极暗黑曜撕裂断口 × 预烘焙冷靛星云 × 破碎高维晶格 × 深渊错落4D超立方体 Body 通道
// 写入共享 D24 硬件深度（ONE, ONE_MINUS_SRC_ALPHA）：
//   · 0% 龙眼/生物感 · 0% 暖金 · 彻底取消整圈粗亮霓虹贴纸描边；
//   · Part 0：z=0 光学平坦视窗门缝深渊 —— 1024² 预烘焙冷靛哈勃星云 + 双层深空视差针尖星海 + 两层破碎空间水晶晶格矩阵
//             + 错落悬浮于裂口深处的主 4D 旋转超立方体 / 远景正二十面体 / 极深微缩 4D 线框（吞噬时加速塌缩 + 洋红 W 轴过载）；
//   · Part 1：极暗深黑曜撕裂现实断层（85% 暗曜质感无缝融入环境，仅局部被内部晶格光照亮极细一丝冷青 + 3cm 入地截交槽）；
//   · Part 2：纤锋黑曜碎晶微屑；
//   · Part 3：闭合后 3.0 秒透明空间愈合发丝残疤；
//   · Part 5：吞噬前半拍从裂口深处射出的 3~4 根极细折角晶格牵引丝；
//   · 蓝图 CAD 态：100% 纯黑墨底 #000000 × 极锐瓷白 4D 超立方体与晶格线框工程图。
uniform sampler2D Sampler0; // R32F 场景原始深度
uniform sampler2D Sampler1; // 线性 HDR 当前场景图（局部微弱折射）
uniform sampler2D Sampler2; // WorldCapture 3x2 实时环境立方图集（暗曜碎面掠射微映）
uniform sampler2D Sampler3; // 1024² 预烘焙无缝冷靛哈勃深空星云图（terminus_causality_nebula.png）
uniform sampler3D Noise3D;  // GL_TEXTURE12 64³ 体积噪声

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec3 CamPos;
uniform vec4 CaptureMeta; // x=hasWorldCapture, y=faceSize, z=hasNoise3D, w=hasNebulaTex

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

// 单层程序化冷白/冰青针尖深空星海（与预烘焙星云叠加构成双层 3D 视差宇宙）
vec3 abEvalDeepStarfield(vec2 uv, float freq, float seedOffset, float timeVal, vec3 cSilver, vec3 cCyan) {
    vec2 sp = uv * freq + vec2(seedOffset * 17.3, seedOffset * 11.7);
    vec2 cell = floor(sp);
    vec2 f = fract(sp) - 0.5;
    vec2 h = abHash22(cell);
    vec2 off = (h - 0.5) * 0.68;
    float d = length(f - off);
    float exists = step(0.82, h.x);
    float twinkle = 0.55 + 0.45 * sin(timeVal * (1.8 + h.y * 2.4) + h.x * 37.0);
    float pin = smoothstep(0.105, 0.012, d) * exists * twinkle;
    float crossHint = exp(-abs(f.x - off.x) * 38.0) * exp(-abs(f.y - off.y) * 9.0)
        + exp(-abs(f.y - off.y) * 38.0) * exp(-abs(f.x - off.x) * 9.0);
    float brightStar = step(0.965, h.x) * crossHint * 0.28 * twinkle;
    return mix(cSilver, cCyan, h.y * 0.65) * (pin * 0.72 + brightStar);
}

void main() {
    float alpha = vColor.a;
    if (alpha <= 0.004) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.001), vec2(0.999));
    float rawDepth = textureLod(Sampler0, screenUv, 0.0).r;
    float sceneT = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneT + 0.09) {
        discard;
    }

    float devourOverload = vColor.r;
    float openFlash = vColor.g;
    float bpMix = vColor.b;
    float seed01 = vMeta.x;
    float open01 = vMeta.y;
    float rimW = vMeta.z;
    float seedPhase = seed01 * 6.2831853;
    float hasWorldCap = CaptureMeta.x;
    float faceSize = CaptureMeta.y;
    float hasNoise = CaptureMeta.z;
    float hasNebulaTex = CaptureMeta.w;

    vec3 rayInto = normalize(vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    vec3 V = -rayInto;
    vec3 N = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float ndv = abs(dot(N, V));
    float fresnel = stSafePow(1.0 - ndv, 3.2);

    // 3D 地形/墙体精确截交槽线（仅真实接触的 2.5~3.5cm 窄带触发，杜绝贴近平行墙体泛白）
    float terrainDist = max(sceneT - vViewDist, 0.0);
    float terrainCut = (rawDepth < 0.9998)
        ? exp(-terrainDist * 42.0) * smoothstep(-0.04, 0.008, sceneT - vViewDist) * (1.0 - smoothstep(0.09, 0.14, terrainDist))
        : 0.0;
    float terrainDarkGroove = (rawDepth < 0.9998)
        ? exp(-terrainDist * 18.0) * smoothstep(-0.04, 0.012, sceneT - vViewDist) * (1.0 - smoothstep(0.14, 0.22, terrainDist))
        : 0.0;

    vec3 cAbyss = abPhaseAbyss(devourOverload * 0.65);
    vec3 cRoyal = abPhaseRoyalBlue(devourOverload * 0.65);
    vec3 cIndigo = abPhaseElectricIndigo(devourOverload * 0.72);
    vec3 cCyan = abPhaseCyan(devourOverload * 0.55);
    vec3 cSilver = abPhaseSilver(devourOverload * 0.50);
    vec3 cWhite = abPhaseIceWhite(devourOverload * 0.55);
    vec3 cMag = abPhaseMagenta(devourOverload);

    vec3 col = cAbyss;
    float outA = alpha;
    float cadLine = 0.0;
    float cadMinor = 0.0;

    if (vPartId == 0) {
        // ── Part 0：透过撕裂门缝窥见的高维深渊（预烘焙冷靛星云 + 破碎水晶晶格 + 深处错落4D超立方体与二十面体） ──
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

        // 光学平坦视窗反投影（z=0），与 Java 侧 cavityDepth = maxHalfW * 0.72 精确锁步，彻底消除斜视中脊折角！
        float cavRatio = (0.132 + 0.123 * min(open01, 1.25)) * 0.72;
        float cavDepthIso = (1.0 - rimW) * cavRatio * pow(max(1.0 - vUv.y * vUv.y, 0.0), 1.02);
        vec2 pFlat = vUv - parallaxSlope * cavDepthIso;

        // 1) 极深背景层：1024² 预烘焙无缝冷靛哈勃星云（双八度 3D 流体域扭曲 + 错速反向缓缓流淌 + 丝绒电离流波）+ 缓漂双层星海
        float flowTime = AbTime * (1.0 + 0.45 * devourOverload);
        vec2 flowCoord = pFlat * 0.85 + parallaxSlope * 0.55;
        vec2 flowWarp = vec2(0.0);
        float nebPulseWave = 1.0;
        float fluidWisp = 0.0;
        if (hasNoise > 0.5) {
            // 低频星际气团缓慢翻涌 + 中频细涡卷流（textureLod 严格合规，绝不产生块状拼接）
            vec3 nF1 = textureLod(Noise3D, vec3(flowCoord * 0.42 + vec2(seed01 * 2.31, -flowTime * 0.030), flowTime * 0.044 + seed01 * 3.17), 0.0).rgb;
            vec3 nF2 = textureLod(Noise3D, vec3(flowCoord * 0.86 + (nF1.rg - 0.5) * 0.34 + vec2(flowTime * 0.020, flowTime * 0.034), -flowTime * 0.056 + seed01 * 5.73), 0.0).rgb;
            flowWarp = ((nF1.rg - 0.5) * 0.078 + (nF2.gb - 0.5) * 0.034) * (1.0 + 0.35 * devourOverload);
            nebPulseWave = 0.84 + 0.34 * smoothstep(0.20, 0.84, nF1.b * 0.62 + nF2.r * 0.38);
            // 极细腻的电离暗流丝缕（随云气缓缓滑过，赋予真实流动纵深而不喧宾夺主）
            float ridgeA = stSafePow(1.0 - abs(nF2.r * 2.0 - 1.0), 5.2);
            float ridgeB = stSafePow(1.0 - abs(nF1.g * 2.0 - 1.0), 4.0);
            fluidWisp = ridgeA * ridgeB * 0.42;
        }
        // 双层星云错速反向缓缓流淌（肉眼 1~2 秒即可清晰感知舒缓流光，绝不生硬平移或眩晕）
        vec2 nebUv1 = (pFlat + parallaxSlope * 0.78) * 0.46 + flowWarp
            + vec2(seed01 * 0.73, seed01 * 0.41) + vec2(flowTime * 0.015, flowTime * 0.026);
        vec2 nebUv2 = (pFlat + parallaxSlope * 1.24) * 0.32 - flowWarp * 0.62
            + vec2(0.37 - seed01 * 0.51, 0.62 + seed01 * 0.29) + vec2(-flowTime * 0.012, flowTime * 0.014);
        vec3 nebulaCol;
        if (hasNebulaTex > 0.5) {
            vec3 nTex1 = pow(max(textureLod(Sampler3, nebUv1, 0.0).rgb, vec3(0.0)), vec3(1.48));
            vec3 nTex2 = pow(max(textureLod(Sampler3, nebUv2, 0.0).rgb, vec3(0.0)), vec3(1.72));
            vec3 cloudMix = (nTex1 * 0.78 + nTex2 * 0.38) * nebPulseWave;
            float cloudMask = clamp(stLuma(nTex1) * 2.4 + 0.18, 0.0, 1.0);
            vec3 wispCol = mix(cIndigo, cCyan, 0.58) * (fluidWisp * cloudMask * 0.36);
            nebulaCol = vec3(0.0003, 0.0009, 0.0034) + cloudMix + wispCol;
        } else {
            vec3 abyssRay = normalize(rayInto - N * 0.38);
            vec3 fallbackNeb = abEvalAbyssRiftParallax(abyssRay, pFlat * 0.72 + flowWarp, seed01 * 9.7 + 0.31, devourOverload * 0.5, flowTime * 0.75, Noise3D, hasNoise);
            nebulaCol = vec3(0.0004, 0.0011, 0.0042) + fallbackNeb * 0.42;
        }
        // 双层视差动态针尖星海（近景细星 + 极深微星，伴随星云极轻缓漂流）
        vec3 starsNear = abEvalDeepStarfield(pFlat + parallaxSlope * 0.68 + vec2(flowTime * 0.005, flowTime * 0.008), 22.0, seed01, AbTime, cSilver, cCyan);
        vec3 starsFar = abEvalDeepStarfield(pFlat + parallaxSlope * 1.18 + vec2(-flowTime * 0.003, flowTime * 0.004), 36.0, seed01 + 0.47, AbTime * 0.7, cSilver, cIndigo);
        col = nebulaCol + starsNear * 0.68 + starsFar * 0.45;

        // 2) 中深层极克制疏朗深渊经纬（d = 0.44，极低透明度仅作空间骨架底纹，绝不铺渔网！）
        float gDeep, subDeep, starDeep, fAlphaDeep;
        vec3 fTintDeep;
        abEvalCrystalMatrixLayer(
            pFlat + parallaxSlope * 0.44, 3.4, seedPhase + 1.9, AbTime * 0.60, 0.009,
            gDeep, subDeep, starDeep, fTintDeep, fAlphaDeep
        );
        col += fTintDeep * (fAlphaDeep * 0.09);
        col += mix(cRoyal, cIndigo, 0.58) * (gDeep * 0.14);
        col += mix(cCyan, cSilver, 0.5) * (starDeep * 0.20);
        cadMinor = max(cadMinor, gDeep * 0.20);

        // 3) 极深层 5 体 S 形错落高维几何星群（上顶·上腰·中腹·下腰·下底五段全覆盖 + 五层纵深，零糖葫芦零叠罗汉！）
        float sideFlip = (seed01 >= 0.5) ? 1.0 : -1.0;
        float yJit = 0.022 * sin(seedPhase * 1.7);
        vec2 mainCenter  = vec2(-0.022 * sideFlip, -0.02 * sideFlip + yJit);        // ① 中腹主角：主 4D 超立方体 (d=0.56)
        vec2 orthoCenter = vec2( 0.056 * sideFlip,  0.43 * sideFlip - yJit * 0.6);  // ② 上腰星钻：大号 4D 对偶十六胞体 (d=0.72)
        vec2 sub4DCenter = vec2( 0.064 * sideFlip, -0.42 * sideFlip + yJit * 0.6);  // ③ 下腰双星：次级 4D 超立方体 (d=0.78)
        vec2 icoCenter   = vec2(-0.042 * sideFlip,  0.76 * sideFlip);               // ④ 上顶深空：高维正二十面体晶球 (d=0.96)
        vec2 far4DCenter = vec2(-0.050 * sideFlip, -0.80 * sideFlip);               // ⑤ 下底深渊：远景迷你 4D 超立方体 (d=1.08)

        // 3a) ⑤ 极深远渊迷你 4D 超立方体（d = 1.08，沉入底部深空星海，拉出辽阔宇宙尺度）
        float fOut, fIn, fW, fStar, fGlow;
        abEvalTesseract4D(
            pFlat, parallaxSlope, far4DCenter, 1.08, 0.050,
            AbTime * 0.62, seedPhase + 3.4, devourOverload * 0.55, open01, 0.0020,
            fOut, fIn, fW, fStar, fGlow
        );
        col += mix(cRoyal, cIndigo, 0.58) * (fGlow * 0.32 + (fOut + fIn) * 0.48);
        col += mix(cCyan, cSilver, 0.52) * (fW * 0.46 + fStar * 0.56);
        col += cMag * (fW * devourOverload * 0.35);
        cadMinor = max(cadMinor, (fOut + fIn + fW) * 0.48);

        // 3b) ④ 上顶深空正二十面体（d = 0.96，清冷蓝青多面体晶球，点亮裂口尖端深空）
        float icoEdge, icoStar, icoFacet;
        abEvalIcosahedron3D(
            pFlat, parallaxSlope, icoCenter, 0.96, 0.086,
            AbTime * 0.88, seedPhase + 1.15, open01, 0.0023,
            icoEdge, icoStar, icoFacet
        );
        col += mix(cIndigo, cRoyal, 0.52) * (icoFacet * 0.40);
        col += mix(cRoyal, cCyan, 0.76) * (icoEdge * 0.72);
        col += mix(cSilver, cWhite, 0.62) * (icoStar * 0.86);
        col += cMag * (icoEdge * devourOverload * 0.42);
        cadLine = max(cadLine, icoEdge * 0.76);

        // 3c) ③ 下腰中深次级 4D 超立方体（d = 0.78，偏皇家蓝→冰青异相四维翻转，与主立方体斜对角双星呼应！）
        float sOut, sIn, sW, sStar, sGlow;
        abEvalTesseract4D(
            pFlat, parallaxSlope, sub4DCenter, 0.78, 0.068,
            AbTime * 0.76, seedPhase + 2.15, devourOverload * 0.80, open01, 0.0025,
            sOut, sIn, sW, sStar, sGlow
        );
        col += mix(cRoyal * 0.55, cIndigo * 0.65, 0.48) * (sGlow * 0.44);
        col += mix(cRoyal, cCyan, 0.78) * (sOut * (0.88 + 0.32 * openFlash));
        col += mix(cIndigo, cRoyal, 0.45) * (sIn * (0.72 + 0.25 * openFlash));
        col += mix(cCyan, cSilver, 0.64) * (sW * (0.86 + 0.52 * devourOverload));
        col += cMag * ((sW * 1.05 + sStar * 0.68) * devourOverload);
        col += mix(cSilver, cWhite, 0.74) * (sStar * (0.94 + 0.45 * devourOverload));
        cadLine = max(cadLine, clamp(max(sOut, max(sIn * 0.85, sW)) * 0.96, 0.0, 1.0));

        // 3d) ② 上腰中深大号 4D 对偶十六胞体星钻（d = 0.72，8 顶点 24 棱修长晶钻，体量与次级超立方体分庭抗礼！）
        float oEq, oW, oStar, oGlow;
        abEvalOrthoplex4D(
            pFlat, parallaxSlope, orthoCenter, 0.72, 0.145,
            AbTime * 0.90, seedPhase + 0.85, devourOverload * 0.85, open01, 0.0026,
            oEq, oW, oStar, oGlow
        );
        col += mix(cIndigo * 0.58, cCyan * 0.55, 0.42) * (oGlow * 0.46);
        col += mix(cIndigo, cCyan, 0.66) * (oEq * (0.90 + 0.36 * openFlash));
        col += mix(cCyan, cWhite, 0.66) * (oW * (0.98 + 0.58 * devourOverload));
        col += cMag * ((oW * 1.20 + oStar * 0.75) * devourOverload);
        col += mix(cSilver, cWhite, 0.80) * (oStar * (1.02 + 0.52 * devourOverload));
        cadLine = max(cadLine, clamp(max(oEq * 0.95, oW * 1.08) + oStar * 0.42, 0.0, 1.0));

        // 3e) ① 中近景核心主角：真 4D 旋转超立方体 Tesseract（d = 0.56，精致锋锐，统领整片高维星群！）
        float tOut, tIn, tW, tStar, tGlow;
        abEvalTesseract4D(
            pFlat, parallaxSlope, mainCenter, 0.56, 0.088,
            AbTime, seedPhase, devourOverload, open01, 0.0028,
            tOut, tIn, tW, tStar, tGlow
        );
        col += mix(cRoyal * 0.48, cCyan * 0.62, 0.45) * (tGlow * 0.48);
        col += mix(cCyan, cWhite, 0.54) * (tOut * (1.10 + 0.42 * openFlash));
        col += mix(cIndigo, cCyan, 0.48) * (tIn * (0.90 + 0.35 * openFlash));
        col += mix(cCyan, cWhite, 0.70) * (tW * (1.04 + 0.65 * devourOverload));
        col += cMag * ((tW * 1.40 + tStar * 0.88 + tOut * 0.32) * devourOverload);
        col += mix(cSilver, cWhite, 0.80) * (tStar * (1.18 + 0.60 * devourOverload));
        cadLine = max(cadLine, clamp(max(tOut, max(tIn * 0.88, tW)) * 1.25 + tStar * 0.55, 0.0, 1.0));

        // 4) 浅中层疏密有致的破碎高维水晶晶格（d = 0.18，围绕三座核心圣器柔和让位，兼顾破碎晶格质感与流动星云呼吸！）
        vec2 mainProjNow  = mainCenter  - parallaxSlope * 0.56;
        vec2 orthoProjNow = orthoCenter - parallaxSlope * 0.72;
        vec2 sub4DProjNow = sub4DCenter - parallaxSlope * 0.78;
        float clearMain  = smoothstep(0.08, 0.22, length(pFlat - mainProjNow));
        float clearOrtho = smoothstep(0.08, 0.20, length(pFlat - orthoProjNow));
        float clearSub4D = smoothstep(0.07, 0.19, length(pFlat - sub4DProjNow));
        float organicMod = 0.32 + 0.68 * smoothstep(0.28, 0.82, 0.5 + 0.5 * sin(pFlat.y * 5.2 + seedPhase) * cos(pFlat.x * 7.5 - seedPhase * 0.7));
        float rimBias = smoothstep(0.18, 0.88, rimW);
        float matrixWeight = clearMain * clearOrtho * clearSub4D * clamp(rimBias * 0.76 + organicMod * 0.28, 0.07, 0.88);

        float gNear, subNear, starNear, fAlphaNear;
        vec3 fTintNear;
        abEvalCrystalMatrixLayer(
            pFlat + parallaxSlope * 0.18, 5.4, seedPhase, AbTime, 0.010,
            gNear, subNear, starNear, fTintNear, fAlphaNear
        );
        vec3 envHint = abEvalMirrorFacetRefraction(
            screenUv, -rayInto, N, pFlat * 0.5 + 0.5,
            seed01 * 5.3, devourOverload * 0.4, AbTime,
            Sampler1, Sampler2, hasWorldCap, faceSize, Noise3D, hasNoise
        );
        vec3 crystalGlass = mix(fTintNear, envHint * vec3(0.10, 0.26, 0.56), 0.22);
        col += crystalGlass * (fAlphaNear * matrixWeight * 0.38);
        col += mix(cCyan, cSilver, 0.38) * (gNear * matrixWeight * (0.44 + 0.28 * openFlash));
        col += mix(cIndigo, cCyan, 0.55) * (subNear * matrixWeight * 0.22);
        col += mix(cSilver, cWhite, 0.72) * (starNear * matrixWeight * (0.78 + 0.42 * openFlash));
        col += cMag * ((gNear * 0.38 + starNear * 0.82) * matrixWeight * devourOverload);
        cadLine = max(cadLine, (gNear * 0.72 + subNear * 0.24) * matrixWeight);

        // 5) 裂口内沿极暗深影自然过渡（绝不画整圈高亮霓虹描边！仅在被内部晶格碰到的局部点位渗出极细一丝冷青！）
        float edgeZone = smoothstep(0.76, 1.0, rimW);
        // 压深紧贴断壁的阴影凹槽，强化真实空间撕裂深度
        col *= (1.0 - edgeZone * 0.62);
        // 仅当浅层晶格棱线或节点刚好贴到边缘时，照亮极细一丝局部冷青微芒
        float localRimCatch = smoothstep(0.91, 1.0, rimW) * clamp(gNear * 0.95 + starNear * 1.2 + openFlash * 0.55 + devourOverload * 0.65, 0.0, 1.0);
        col += mix(cCyan, cSilver, 0.35) * (localRimCatch * 0.52);
        col += cMag * (localRimCatch * devourOverload * 0.55);

        // 3D 地形/墙体真实截交暗槽 + 极细冷青接触线
        col = mix(col, vec3(0.0005, 0.0014, 0.006), terrainDarkGroove * 0.68);
        col += mix(cCyan, cWhite, 0.45) * (terrainCut * 0.55);
        cadLine = max(cadLine, max(smoothstep(0.94, 1.0, rimW) * 0.95, terrainCut * 0.85));
        outA = alpha * (0.985 + 0.015 * edgeZone);

    } else if (vPartId == 1) {
        // ── Part 1：极暗深黑曜撕裂断层（85% 暗色破碎现实断口，绝不整圈发光！仅局部被内部晶格微弱映亮！） ──
        float bevel = stSaturate(vUv.y);
        float innerPin = exp(-bevel * 34.0);
        vec4 n3 = (hasNoise > 0.5)
            ? textureLod(Noise3D, (vWorldRel + CamPos) * 1.35 + vec3(seed01 * 3.1, 0.0, AbTime * 0.025), 0.0)
            : vec4(0.5);
        float rockFracture = smoothstep(0.32, 0.78, n3.r);
        float microCrack = stSafePow(1.0 - abs(n3.g * 2.0 - 1.0), 10.0);

        // 局部晶格透光遮罩：仅 ~28% 的内唇转折区段被裂口内晶格照亮一丝冰青，其余 72% 保持深黑曜冷硬断口！
        float catchWave = 0.5 + 0.5 * sin(vUv.x * 23.0 + seedPhase * 2.1 + n3.b * 4.2);
        float localCrystalCatch = smoothstep(0.62, 0.95, catchWave) * (0.65 + 0.35 * rockFracture);
        float rimEnergy = clamp(localCrystalCatch * 0.72 + openFlash * 0.55 + devourOverload * 0.65, 0.0, 1.25);

        vec3 T;
        vec3 B;
        stSafeOrthoBasis(N, T, B);
        vec3 lightDir = normalize(vec3(0.35, 0.84, 0.42));
        // 深沉哑光黑曜石 × 冷蓝钢碎裂断层（类似裂缝.jpg 的暗黑撕裂岩层）
        vec3 obsidianBase = mix(vec3(0.0010, 0.0022, 0.0075), cRoyal * 0.14, rockFracture * 0.42 + fresnel * 0.20);
        vec3 specTint = mix(cRoyal, cSilver, 0.35);
        col = abAnisoBrushedMetal(N, V, T, lightDir, obsidianBase, specTint, 0.24, 0.52, 0.48) * 0.55;
        col += cIndigo * (microCrack * 0.10 + fresnel * 0.08);
        // 仅局部内锋被内部晶格映亮极细 1px 冰青冷芒
        col += mix(cCyan, cWhite, innerPin * 0.45) * (innerPin * rimEnergy * 0.62);
        col += cMag * (innerPin * localCrystalCatch * devourOverload * 0.75);

        // 3D 地形/墙体真实截交槽
        col = mix(col, vec3(0.0008, 0.002, 0.009), terrainDarkGroove * 0.55);
        col += mix(cCyan, cWhite, 0.48) * (terrainCut * 0.95);
        col += cIndigo * (terrainCut * 0.38);

        cadLine = clamp(innerPin * 0.95 + exp(-pow((bevel - 0.92) / 0.05, 2.0)) * 0.55 + terrainCut * 0.90, 0.0, 1.0);
        cadMinor = microCrack * 0.15;
        outA = alpha * mix(0.985, 0.84, bevel);

    } else if (vPartId == 2) {
        // ── Part 2：纤锋黑曜碎晶微屑（极暗剪影 + 仅迎光内锋极克制一丝冷芒） ──
        float innerEdge = exp(-stSaturate(vUv.x) * 38.0);
        float tipGlint = exp(-abs(vUv.y - 0.5) * 5.0) * innerEdge;
        col = mix(vec3(0.0012, 0.0028, 0.011), cRoyal * 0.18, fresnel * 0.45);
        col += cIndigo * (fresnel * 0.12);
        col += mix(cCyan, cSilver, 0.45) * (innerEdge * 0.34 + tipGlint * 0.28);
        col += cMag * (tipGlint * devourOverload * 0.55);
        col += cCyan * (terrainCut * 0.55);

        cadLine = clamp(innerEdge * 1.05 + fresnel * 0.20, 0.0, 1.0);
        cadMinor = 0.04;
        outA = alpha * (0.90 + 0.08 * innerEdge);

    } else if (vPartId == 3) {
        // ── Part 3：闭合后 3.0 秒透明空间愈合残疤（高反差极夜发丝裂纹 + 玻璃银芒） ──
        float crossD = abs(vUv.y);
        float hairDark = exp(-crossD * 14.0);
        float hairSpec = exp(-abs(crossD - 0.14) * 36.0);
        float endTaper = pow(max(1.0 - vUv.x * vUv.x, 1.0e-4), 0.72);
        col = mix(vec3(0.003, 0.009, 0.032), mix(cSilver, cCyan, 0.52), hairSpec * 0.85);
        cadLine = max(hairDark, hairSpec) * endTaper * 0.95;
        outA = alpha * (hairDark * 0.68 + hairSpec * 0.45) * endTaper;

    } else if (vPartId == 5) {
        // ── Part 5：吞噬前半拍从裂口深处射出的极细折角晶格牵引丝（克制、锋利、不花哨） ──
        float crossD = abs(vUv.y);
        float coreThread = exp(-crossD * 12.0);
        float endFade = smoothstep(0.0, 0.10, vUv.x) * (1.0 - smoothstep(0.88, 1.0, vUv.x));
        col = mix(cIndigo * 0.55, mix(cCyan, cWhite, coreThread * 0.72), coreThread);
        col += cMag * (coreThread * devourOverload * 0.45);
        cadLine = coreThread * endFade * 1.1;
        outA = alpha * coreThread * endFade * 0.88;

    } else {
        // Part 4 吞噬刃闪仅走 HDR Pass，Body 丢弃
        discard;
    }

    if (bpMix > 0.005) {
        col = mix(col, abConvertToBlueprintCad(cadLine, cadMinor, 0.0), bpMix);
    }

    outA = stSaturate(outA);
    fragColor = vec4(max(stSanitize(col), vec3(0.0)) * outA, outA);
}
