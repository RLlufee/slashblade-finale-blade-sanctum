#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_tooltip_lib.glsl>

// =================================================================================================
// 湮灭之刃掌中终焉终端 · Tooltip 5.0 真 3D 厚切黑曜水晶片元着色器（OpenGL 3.2 Core · 物理预乘 Alpha）
//   - 消费 Z1 硬件拷屏 (Sampler0 = 含实时黑洞/双色温吸积盘/Bloom 的原生 1:1 画面)，严格零活动 FBO 自采样！
//   - 光学架构升级：
//       1) 真 3D 厚度侧壁 (isSideWall > 0.5)：强柯西棱镜色散 + 全内反射厚水晶切口 + 双棱高光 + 蓝图 3D CAD 立体线框；
//       2) 去“暗色塑料牌”化：中心文字区柔和暗靛护字，四周棱角高通透释放黑洞折射与万花筒光学；
//       3) 片内晶面折痕 (Internal Facet Crease)：双晶面法线偏折 + 极细内部冷光棱脊，随压按倾斜交替闪耀；
//       4) 3 层内腔深度视差：表层流光 -> 中层内腔微裂纹与星尘 -> 底层黑洞斯涅尔折射；
//       5) 实时采样黑洞双色温环境染色：左翼洋粉紫 / 右翼电光冰青 / 视界边缘日蚀白金实时浸润玻璃棱边！
// =================================================================================================

uniform sampler2D Sampler0; // Z1 合成后原生 1:1 画面快照（screenCopy）
uniform sampler2D Sampler1; // 64x64 蓝噪声

uniform vec2 OutSize;
uniform vec4 BhCenterPx; // xy=黑洞视界中心像素(GL Y-up), z=参考星群半径像素, w=masterAlpha
uniform vec4 CursorPx;     // xy=光标像素(GL Y-up), z=guiScale, w=globalPulse
uniform vec4 ShardState;   // x=timeSec, y=blueprintMix(0..1), z=blueprintScanEdge(0..1), w=isFrontLayer(0/1)
uniform vec4 PoemEtchGeom; // xy=终章诗句碎镜中心像素(GL Y-up), z=半宽像素, w=启用标志(0/1)
uniform vec4 PoemEtchMeta; // x=etchSweepProgress(0..1), y=mutatedMix(0..1), z=etchActive(0/1), w=hushEnvelope(0..1)
uniform vec4 VoidZonePx;   // xy=局部虚无权域球壳中心物理像素(GL Y-up), z=半径像素, w=zoneMix(0..1)

in vec2 vScreenPx;
in vec2 vCenterPx;
in vec2 vEdgeMeta;
in vec4 vShardColor;
in vec3 vNormal3;
in vec4 vExtraMeta;

out vec4 fragColor;

vec3 resolveShardTint(float tintCode) {
    vec3 cCyan   = vec3(0.18, 0.90, 1.00);
    vec3 cIndigo = vec3(0.46, 0.30, 1.00);
    vec3 cMag    = vec3(0.94, 0.26, 0.84);
    vec3 cWhite  = vec3(0.92, 0.97, 1.00);
    if (tintCode < 0.34) {
        return mix(cCyan, cIndigo, tintCode / 0.34);
    }
    if (tintCode < 0.68) {
        return mix(cIndigo, cMag, (tintCode - 0.34) / 0.34);
    }
    return mix(cMag, cWhite, clamp((tintCode - 0.68) / 0.32, 0.0, 1.0));
}

void main() {
    float masterAlpha = stSaturate(BhCenterPx.w);
    float shardAlpha = stSaturate(vShardColor.a) * masterAlpha;
    if (shardAlpha <= 0.002) {
        discard;
    }

    vec2 safeSize = max(OutSize, vec2(2.0));
    vec2 invOut = 1.0 / safeSize;
    vec2 screenUv = vScreenPx * invOut;
    float guiScale = max(CursorPx.z, 1.0);
    float timeSec = ShardState.x;

    float seed = vShardColor.r;
    float highlight = stSaturate(vShardColor.g);
    float tintCode = vShardColor.b;

    float kind = vExtraMeta.x;
    float rotRad = vExtraMeta.y;
    float focusW = stSaturate(vExtraMeta.z);
    float isSideWall = vExtraMeta.w;

    float isCore  = 1.0 - smoothstep(0.10, 0.35, kind);
    float isMicro = smoothstep(0.65, 0.90, kind);
    float isLore  = stSaturate(1.0 - isCore - isMicro);

    // 蓝图扫描波 + T1.6-F 局部虚无权域球壳（碎镜跨边界实现半纯黑白 CAD / 半黑曜彩晶实时切分！）
    vec2 bpWave = abEvalBlueprintWave(screenUv.x, ShardState.y, ShardState.z, timeSec, screenUv.y);
    vec2 vzMask = abEvalVoidZoneMask(vScreenPx, VoidZonePx, guiScale, timeSec);
    float inBp = max(bpWave.x, vzMask.x);
    float scanLine = max(bpWave.y, vzMask.y * 0.65);

    vec2 localPx = vScreenPx - vCenterPx;
    vec3 baseN3 = normalize(vNormal3);
    vec2 bhDir2 = normalize(BhCenterPx.xy - vCenterPx + vec2(1.0e-3));
    vec2 curRel = vScreenPx - CursorPx.xy;
    float curDist = length(curRel);
    float pxUnit = max(guiScale * 0.50, 0.78);

    // 实时采样碎镜所在位置的背后黑洞双色温吸积盘环境辐射（左洋粉紫 / 右电光冰青 / 视界暗核）
    vec2 envOff = vec2(24.0 * guiScale, 0.0) * invOut;
    vec2 centerUv = clamp(vCenterPx * invOut, vec2(0.004), vec2(0.996));
    vec3 envC = textureLod(Sampler0, centerUv, 0.0).rgb;
    vec3 envL = textureLod(Sampler0, clamp(centerUv - envOff, vec2(0.004), vec2(0.996)), 0.0).rgb;
    vec3 envR = textureLod(Sampler0, clamp(centerUv + envOff, vec2(0.004), vec2(0.996)), 0.0).rgb;
    vec3 envDiskCol = (envC * 0.50 + envL * 0.25 + envR * 0.25);
    float envLum = dot(envDiskCol, vec3(0.2126, 0.7152, 0.0722));
    // 提取干净饱和的环境色相并保护低暗度区域不偏灰
    vec3 envChroma = envDiskCol / max(envLum, 0.14);
    vec3 envTint = mix(resolveShardTint(tintCode), clamp(envChroma * 0.92, vec3(0.08), vec3(1.15)), stSaturate(envLum * 1.35) * 0.68);
    vec3 tintCol = mix(resolveShardTint(tintCode), envTint, 0.58);

    // T1.6-C 终章诗句碎镜（「执此刃者」→ 吞噬改写为「无需胜利」）精确识别与因果黑金蚀刻扫线
    float finalShardMatch = step(0.5, PoemEtchGeom.w) * (1.0 - step(3.5, length(vCenterPx - PoemEtchGeom.xy))) * isLore;
    float finalMutated = stSaturate(PoemEtchMeta.y) * finalShardMatch;
    float finalEtchActive = step(0.5, PoemEtchMeta.z) * finalShardMatch;
    float finalEtchSweep = stSaturate(PoemEtchMeta.x);
    vec2 rotLocalCommon = abRot2(-rotRad) * localPx;
    float etchHalfW = max(PoemEtchGeom.z, 24.0 * guiScale);
    float etchU = (rotLocalCommon.x + rotLocalCommon.y * 0.22) / etchHalfW;
    float etchFrontU = mix(-1.28, 1.28, finalEtchSweep);
    float etchDist = etchU - etchFrontU;
    float etchRazor = exp(-abs(etchDist) * 26.0) * finalEtchActive;
    float etchGlow = exp(-abs(etchDist) * 6.5) * finalEtchActive;
    float etchPassed = (1.0 - smoothstep(-0.18, 0.18, etchDist)) * finalEtchActive;
    float goldWeight = max(finalMutated, etchPassed);
    vec3 causalGold = vec3(0.96, 0.78, 0.44);
    vec3 causalGoldBright = vec3(1.00, 0.94, 0.78);
    if (finalShardMatch > 0.5) {
        // 常态「执此刃者」透出一丝极克制暗金呼吸；改字「无需胜利」后镀上清晰因果黑金棱光
        float initHint = 0.24 + 0.12 * sin(timeSec * 1.75);
        tintCol = mix(tintCol, causalGold, mix(initHint, 0.86, goldWeight));
    }

    // 统一纹理蓝噪抖动（所有分支外采样，严守 OpenGL 3.2 Core 纪律）
    float bn = textureLod(Sampler1, vScreenPx / 64.0, 0.0).r - 0.5;

    // ===================== 分支 A：真 3D 玻璃厚度切面侧壁（Extruded Crystal Bevel） =====================
    if (isSideWall > 0.5) {
        float edgeU = stSaturate(vEdgeMeta.x);      // 0=底面棱线 -> 1=顶面锋刃
        float sideFacing = stSaturate(vEdgeMeta.y); // 迎光外露系数

        // 厚玻璃断口强折射 + 高三通道柯西棱镜色散（外露侧壁清晰展现厚水晶切面棱彩！）
        vec2 sideShiftPx = baseN3.xy * (30.0 * guiScale) + bhDir2 * (12.0 * guiScale);
        float sideCaPx = (5.4 + highlight * 2.4) * guiScale;
        vec2 sideCaDir = normalize(baseN3.xy + vec2(0.35, -0.25));
        vec2 sUv = clamp((vScreenPx + sideShiftPx) * invOut, vec2(0.002), vec2(0.998));
        vec2 sUvR = clamp(sUv + sideCaDir * (sideCaPx * invOut), vec2(0.002), vec2(0.998));
        vec2 sUvB = clamp(sUv - sideCaDir * (sideCaPx * invOut), vec2(0.002), vec2(0.998));
        vec3 sideRefract = vec3(
            textureLod(Sampler0, sUvR, 0.0).r,
            textureLod(Sampler0, sUv, 0.0).g,
            textureLod(Sampler0, sUvB, 0.0).b
        );

        // 侧壁抗锯齿包络（消除极薄掠射侧壁的亚像素锯齿噪点）
        float sideAA = smoothstep(0.0, 0.14, edgeU) * smoothstep(1.0, 0.92, edgeU);

        // 厚水晶切口典型全内反射：偏冷冰青深邃内腔 + 斜向切口磨砂纹 + 顶/底两道极锐锋刃棱光
        vec3 viewDir = vec3(0.0, 0.0, 1.0);
        vec3 lightBh = normalize(vec3(bhDir2 * 0.85, 0.52));
        vec3 lightCur = normalize(vec3((CursorPx.xy - vScreenPx) / max(125.0 * guiScale, 60.0), 0.70));
        float specSideBh = stSafePow(max(dot(baseN3, normalize(lightBh + viewDir)), 0.0), 22.0);
        float curProx = exp(-(curDist * curDist) / max(135.0 * 135.0 * guiScale * guiScale, 3600.0));
        float specSideCur = stSafePow(max(dot(baseN3, normalize(lightCur + viewDir)), 0.0), 20.0) * curProx;
        float sideSpec = (specSideBh * 0.65 + specSideCur * 1.10) * sideFacing;
        sideSpec = sideSpec / (1.0 + sideSpec * 0.85);

        float topEdgeLine = exp(-(1.0 - edgeU) * 11.0);
        float botEdgeLine = exp(-edgeU * 9.0) * smoothstep(0.0, 0.08, edgeU);
        // 切面斜向全内反射波纹（赋予厚玻璃断口晶莹层次）
        float bevelWave = 0.5 + 0.5 * sin((vScreenPx.x + vScreenPx.y) * (0.09 / guiScale) + seed * 31.0);
        float midTintGrad = mix(0.58, 1.18, edgeU);

        vec3 crystalInner = mix(vec3(0.025, 0.085, 0.18), tintCol * 0.62 + envDiskCol * 0.48, 0.64);
        vec3 sideBody = mix(sideRefract * 0.88, crystalInner, 0.36) * midTintGrad * (0.86 + 0.28 * bevelWave);
        vec3 sideRimCol = mix(tintCol, vec3(0.96, 0.99, 1.00), stSaturate(0.32 + highlight * 0.36 + focusW * 0.22));
        vec3 sideColVoid = sideBody
                         + sideRimCol * (topEdgeLine * (0.98 + highlight * 0.58) + botEdgeLine * 0.68) * (0.48 + 0.52 * sideFacing)
                         + mix(tintCol, vec3(0.98, 0.99, 1.00), 0.58) * (sideSpec * 1.08)
                         + causalGoldBright * (etchRazor * 1.25) + causalGold * (etchGlow * 0.42)
                         + vec3(bn * 0.003);

        float sideAlphaVoid = stSaturate((0.62 + 0.34 * sideFacing + topEdgeLine * 0.36 + botEdgeLine * 0.28)
                            * max(sideAA, topEdgeLine * 0.85 + botEdgeLine * 0.70) * shardAlpha * mix(1.0, 0.78, isMicro));

        vec3 outRgb = sideColVoid;
        float outA = sideAlphaVoid;
        if (inBp > 0.002) {
            // 蓝图模式：侧壁呈现 3D CAD 爆炸视图的精密双线瓷白厚度棱框
            float bpEdge = stSaturate(topEdgeLine * 1.05 + botEdgeLine * 0.92);
            vec3 bpRgb = vec3(0.008, 0.011, 0.016) + vec3(0.96, 0.99, 1.00) * (bpEdge * (0.72 + 0.36 * sideFacing));
            float bpAlpha = stSaturate(max(0.30 * sideFacing * sideAA, bpEdge * 0.95) * shardAlpha);
            outRgb = mix(outRgb, bpRgb, inBp);
            outA = mix(outA, bpAlpha, inBp);
        }
        if (scanLine > 0.01) {
            outRgb += vec3(0.96, 0.99, 1.00) * (scanLine * 0.78);
            outA = max(outA, stSaturate(scanLine * 0.62 * shardAlpha));
        }
        if (etchRazor > 0.01) {
            vec3 etchBeamCol = mix(causalGoldBright, vec3(0.98, 0.99, 1.00), inBp);
            outRgb += etchBeamCol * (etchRazor * 0.85);
            outA = max(outA, stSaturate(etchRazor * 0.65 * shardAlpha));
        }

        vec3 premult = stSanitize(outRgb * outA + sideRimCol * (sideSpec * 0.52 * shardAlpha * (1.0 - inBp)));
        fragColor = vec4(premult, outA);
        return;
    }

    // ===================== 分支 B：真 3D 厚切水晶顶面（含片内晶面折痕 + 3 层内腔深度视差） =====================
    float edgePx = max(vEdgeMeta.x, 0.0);
    float radialFrac = stSaturate(vEdgeMeta.y);

    // 1. 程序化片内晶面折痕（Internal Facet Crease：一片玻璃内切分两块微偏折法线晶面，压按倾斜时交替闪光！）
    vec2 rotLocal = rotLocalCommon;
    float facetAng = (seed - 0.5) * 1.45 + 0.48;
    vec2 facetDir = vec2(cos(facetAng), sin(facetAng));
    float facetShift = (fract(seed * 23.17) - 0.5) * (28.0 * guiScale);
    float facetSigned = dot(rotLocal, facetDir) - facetShift;
    float facetSide = smoothstep(-3.0 * pxUnit, 3.0 * pxUnit, facetSigned) * 2.0 - 1.0;
    float facetRidge = exp(-abs(facetSigned) / max(1.15 * pxUnit, 0.85)) * (1.0 - isMicro * 0.65);

    // 晶面两侧叠加微弱独立法线偏折，营造真实切割棱镜的反差立体感
    vec2 facetTilt = vec2(-facetDir.y, facetDir.x) * (facetSide * mix(0.11, 0.22, isMicro));
    vec3 n3 = normalize(vec3(baseN3.xy + facetTilt, max(baseN3.z, 0.22)));

    // 2. 万花筒斯涅尔折射采样（含厚度相关三通道柯西色散）
    float mirrorSign = (fract(seed * 17.31) > 0.5) ? -1.0 : 1.0;
    float kaleidoAng = (seed - 0.5) * mix(0.24, 2.55, isMicro) + rotRad * mix(0.16, 0.78, isMicro);
    vec2 kLocal = abRot2(kaleidoAng) * vec2(localPx.x * mirrorSign, localPx.y);
    vec2 bhBias = (BhCenterPx.xy - vCenterPx) * (isMicro * (0.16 + 0.22 * fract(seed * 9.73)));
    vec2 refractShiftPx = n3.xy * (mix(16.0, 32.0, isMicro) * guiScale)
                        + (kLocal - localPx) * mix(0.08, 0.64, isMicro)
                        + bhBias;

    float bevelMask = 1.0 - smoothstep(0.0, max(3.6 * guiScale, 2.6), edgePx);
    float caPx = (mix(1.4, 4.6, isMicro) + bevelMask * 3.8 + highlight * 1.6) * guiScale;
    vec2 caDir = normalize(n3.xy + bhDir2 * 0.62 + vec2(1.0e-4));

    vec2 uvBase = clamp((vScreenPx + refractShiftPx) * invOut, vec2(0.002), vec2(0.998));
    vec2 uvR = clamp(uvBase + caDir * (caPx * invOut), vec2(0.002), vec2(0.998));
    vec2 uvG = uvBase;
    vec2 uvB = clamp(uvBase - caDir * (caPx * invOut), vec2(0.002), vec2(0.998));

    vec3 refractCol = vec3(
        textureLod(Sampler0, uvR, 0.0).r,
        textureLod(Sampler0, uvG, 0.0).g,
        textureLod(Sampler0, uvB, 0.0).b
    );

    // 3. 环境亮度自适应光学护字：背后越亮（压在白炽吸积盘浪尖上）中心越深邃护字，四周棱角始终晶莹高通透！
    float centerGuard = 1.0 - smoothstep(0.42, 0.94, radialFrac);
    float brightBackAdapt = stSaturate(envLum * 1.45);
    vec3 smokeBase = vec3(0.006, 0.012, 0.032) + tintCol * 0.020 + envDiskCol * (0.026 * (1.0 - brightBackAdapt * 0.45));
    float coreCenterSmoke = mix(0.64, 0.84, brightBackAdapt);
    float coreSmoke = mix(0.26, coreCenterSmoke, centerGuard) + focusW * 0.06;
    float loreSmoke = mix(0.18, mix(0.56, 0.78, brightBackAdapt), centerGuard) + focusW * 0.16;
    float smokeWeight = isCore * coreSmoke + isLore * loreSmoke + isMicro * 0.12;
    vec3 glassBody = mix(refractCol * mix(0.76, 1.05, isMicro), smokeBase, stSaturate(smokeWeight));

    // 4. 3 层内腔深度视差（中层内腔微裂纹 + 悬浮星尘随 3D 倾斜产生错层移动）
    vec2 parallaxShift = n3.xy * (22.0 * guiScale);
    vec2 innerUv = (rotLocal + parallaxShift * 0.58) / max(64.0 * guiScale, 28.0);
    vec2 innerCrack = abEvalMicroCrack(innerUv, timeSec * 0.65, seed * 11.3);
    float innerEdgeZone = smoothstep(0.30, 0.92, radialFrac);
    vec3 innerGlow = mix(tintCol, vec3(0.92, 0.97, 1.00), 0.35)
                   * ((innerCrack.x * 0.16 + innerCrack.y * 0.10) * (0.35 + 0.65 * innerEdgeZone) * (1.0 - isMicro * 0.72));

    // 内腔斜向流光扫带 + 菲涅尔广角玻璃反光 + 片内晶面折痕冷光脊
    vec2 sheenLocal = abRot2(-0.55) * (rotLocal - parallaxShift * 0.24);
    float sheenCoord = (sheenLocal.x + sheenLocal.y * 0.45) / max(36.0 * guiScale, 16.0);
    float sheenWave = exp(-pow(fract(sheenCoord * 0.25 - timeSec * 0.14 + seed) - 0.5, 2.0) * 44.0);
    float fresnel = stSafePow(1.0 - stSaturate(n3.z), 2.0) * 0.52 + radialFrac * radialFrac * 0.24;
    float facetDiff = (facetSide > 0.0 ? 0.036 : -0.014) * (0.45 + 0.55 * highlight + 0.45 * abs(baseN3.x) + 0.45 * abs(baseN3.y));
    glassBody += innerGlow
               + mix(tintCol, vec3(0.92, 0.97, 1.00), 0.38) * (sheenWave * mix(0.065, 0.18, isMicro) + fresnel * 0.11 + facetRidge * (0.14 + highlight * 0.18))
               + tintCol * max(facetDiff, 0.0);

    // 5. 软压缩镜面星火反光（随 3D 实体压按倾角与光标滑过实时游走！）
    vec3 lightBh = normalize(vec3(bhDir2 * 0.82, 0.56));
    vec3 lightCur = normalize(vec3((CursorPx.xy - vScreenPx) / max(112.0 * guiScale, 56.0), 0.66));
    vec3 viewDir = vec3(0.0, 0.0, 1.0);
    vec3 halfBh = normalize(lightBh + viewDir);
    vec3 halfCur = normalize(lightCur + viewDir);

    float specBh = stSafePow(max(dot(n3, halfBh), 0.0), mix(22.0, 52.0, isMicro));
    float curProx = exp(-(curDist * curDist) / max(126.0 * 126.0 * guiScale * guiScale, 3600.0));
    float specCur = stSafePow(max(dot(n3, halfCur), 0.0), 30.0) * curProx;
    float rawSpark = (specBh * mix(0.18, 0.62, isMicro) + specCur * mix(0.42, 0.98, isMicro)) * (0.64 + 0.36 * sin(timeSec * 3.1 + seed * 47.0));
    float glintSpark = rawSpark / (1.0 + rawSpark * 1.12);
    vec3 glintCol = mix(tintCol, vec3(0.96, 0.99, 1.00), 0.54) * glintSpark;

    // 6. 极锐 1px 刀锋玻璃棱边 + 背后黑洞双色温实时背光浸润
    float edgeAA = smoothstep(0.0, pxUnit * 0.78, edgePx);
    float rimSharp = exp(-edgePx / max(0.76 * pxUnit, 0.58));
    float bevelGlow = exp(-max(edgePx - 0.6 * pxUnit, 0.0) / max(2.6 * pxUnit, 1.6));

    float sideLight = 0.52 + 0.48 * stSaturate(dot(normalize(localPx + vec2(1.0e-3)), bhDir2));
    vec3 rimCol = mix(tintCol, vec3(0.95, 0.99, 1.00), stSaturate(0.18 + highlight * 0.28 + focusW * 0.22));
    // 吸积盘亮光越强，玻璃棱边背光溢彩越通透
    float rimEnvBoost = 1.0 + stSaturate(envLum * 0.85) * 0.28;
    float rimStr = (rimSharp * (0.66 + highlight * 0.60 + focusW * 0.28) + bevelGlow * (0.16 + highlight * 0.18))
                 * (0.74 + 0.46 * sideLight)
                 * rimEnvBoost
                 * mix(1.0, 0.84, isMicro);

    vec3 colorVoid = glassBody + glintCol + rimCol * rimStr + vec3(bn * 0.004);
    if (finalShardMatch > 0.5) {
        // 终章碎镜蚀刻斩线横扫与暗金细内棱（克制不炸白）
        float innerEtchRim = exp(-abs(edgePx - 2.6 * pxUnit) / max(0.75 * pxUnit, 0.55)) * goldWeight;
        colorVoid += causalGold * (innerEtchRim * 0.44 + etchGlow * 0.36)
                   + causalGoldBright * (etchRazor * 1.32);
    }
    float coreBodyOpac = mix(0.70, 0.88, centerGuard) + focusW * 0.07;
    float loreBodyOpac = mix(0.52, 0.82, centerGuard) + focusW * 0.14;
    float bodyOpac = isCore * coreBodyOpac
                   + isLore * loreBodyOpac
                   + isMicro * (0.36 + 0.34 * bevelMask + 0.18 * glintSpark);
    float alphaVoid = stSaturate(max(bodyOpac, rimSharp * 0.94) * edgeAA * shardAlpha);

    // 7. 极简黑白蓝图域（100% 纯黑底 + 1px 瓷白 CAD 爆炸线框 + 片内剖面线，0% 杂色）
    vec3 outRgb = colorVoid;
    float outA = alphaVoid;
    if (inBp > 0.002) {
        float cadCrease = facetRidge * (1.0 - isMicro) * 0.34;
        float cadDiag = exp(-abs(rotLocal.x - rotLocal.y) / max(0.75 * pxUnit, 0.55)) * (1.0 - isMicro) * 0.14;
        float bpFinalDouble = exp(-abs(edgePx - 2.8 * pxUnit) / max(0.75 * pxUnit, 0.55)) * goldWeight * 0.78;
        float bpLine = stSaturate(rimSharp * (0.98 + highlight * 0.42 + focusW * 0.30) + cadCrease + cadDiag + bpFinalDouble + etchRazor * 1.15);
        vec3 bpBg = vec3(0.008, 0.011, 0.016) * (1.0 - isMicro * 0.72);
        vec3 bpRgb = bpBg + vec3(0.96, 0.99, 1.00) * bpLine;
        float bpAlpha = stSaturate(max(isMicro * 0.22 + (1.0 - isMicro) * (0.76 + focusW * 0.16), bpLine * 0.98) * edgeAA * shardAlpha);
        outRgb = mix(outRgb, bpRgb, inBp);
        outA = mix(outA, bpAlpha, inBp);
    }

    if (scanLine > 0.01) {
        outRgb += vec3(0.96, 0.99, 1.00) * (scanLine * 0.78 * edgeAA);
        outA = max(outA, stSaturate(scanLine * 0.58 * shardAlpha));
    }

    vec3 premult = stSanitize(outRgb * outA + (glintCol * 0.68 + rimCol * (rimSharp * highlight * 0.24)) * (edgeAA * shardAlpha * (1.0 - inBp)));
    fragColor = vec4(premult, outA);
}
