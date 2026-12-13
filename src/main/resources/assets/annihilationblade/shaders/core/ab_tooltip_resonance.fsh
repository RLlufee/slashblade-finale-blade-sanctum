#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_tooltip_lib.glsl>

// =================================================================================================
// 湮灭之刃掌中终焉终端 · Pass Z1.6（T1.6-F 七法则跨维度共振全分辨率合成 · OpenGL 3.2 Core · 预乘 Alpha）
//   - 位于 Pass Z1.5（断空/裂界/归墟日晷）与 screenCopy 刷新之后、Z2A/Z2B 万花筒碎镜之前；
//   - 严格零活动 FBO 自采样（读取 Z1.5 后 screenCopy = Sampler0 与冻结过去帧 texPastSnapshot = Sampler1）；
//   - 统一承载三大真空间共振奇观（严守四阶 HDR 暗底压阵、零廉价方格贴纸、双色域分治）：
//       1) SA「空间破碎·万象裂隙」真实拓扑分区：沿场上真实 16 段断口弧将画面切分为互异刚体板块平移错位，
//          在真实裂界边界露出漆黑深渊切缝与三通道柯西棱镜折边，收束时精确归零无残留错层；
//       2) SE 3「因果坍缩·时空裂痕（Ψ-01/02）」局部过去时窗：锯齿菱形时空狭缝内透出真实过去帧快照，
//          施加冷峻琥珀黑金×星靛时序色温、深渊镜廊微纵深与喉心金色纵瞳；幻影审判破门时燃起金色剑门脉冲环；
//       3) SE 6「虚无权域·万象湮灭（∅-01）」局部球壳测绘环与域内建筑图纸细格：
//          1px 瓷白 72 刻度罗盘环 + 反相色散剪切缘 + 域内超清 CAD 工程细格，域外 100% 保持原彩！
// =================================================================================================

uniform sampler2D Sampler0; // 当前 screenCopy（Z1 + Z1.2 + Z1.5）
uniform sampler2D Sampler1; // 冻结过去帧快照（texPastSnapshot，无时窗时回退至 screenCopy）
uniform sampler2D Sampler2; // 64x64 蓝噪声

uniform vec2 OutSize;
uniform vec4 CausalCoordMeta; // xy=黑洞中心物理像素(GL Y-up), zw=clusterRadius 物理像素 (rx, ry)
uniform vec4 ResStyleMeta;    // x=timeSec, y=bpMix(0..1), z=bpScanEdge(0..1), w=guiScale
uniform vec4 ResGlobal;       // x=partCutCount(0..4), y=timeWinCount(0..2), z=fieldVisAlpha, w=masterAlpha
uniform vec4 PartMeta;        // x=plateSplitMix(0..1), y=seamGlow(0..1), z=snapFlash(0..1), w=harmonicMix(0..1)
uniform vec4 VoidZonePx;      // xy=球壳中心物理像素(GL Y-up), z=球壳半径物理像素, w=zoneMix(0..1)
uniform vec4 ResExtraMeta;    // x=hasPastSnapshot(0/1), y=zonePulse(0..1), z=focusedWinSlot(-1..1), w=focusBlend(0..1)

uniform vec4 PartCutEnd0;
uniform vec4 PartCutEnd1;
uniform vec4 PartCutEnd2;
uniform vec4 PartCutEnd3;
uniform vec4 PartCutCtrl0; // xy=ctrlNorm, z=0, w=1
uniform vec4 PartCutCtrl1;
uniform vec4 PartCutCtrl2;
uniform vec4 PartCutCtrl3;
uniform vec4 PartOffset0;  // xy=sector0 normOff, zw=sector1 normOff
uniform vec4 PartOffset1;  // xy=sector2 normOff, zw=sector3 normOff
uniform vec4 PartOffset2;  // xy=sector4 normOff, zw=sector5 normOff
uniform vec4 PartOffset3;  // xy=sector6 normOff, zw=sector7 normOff

uniform vec4 TimeWinPos0;  // xy=centerNorm, z=halfLenNorm, w=weight(0..1)
uniform vec4 TimeWinPos1;
uniform vec4 TimeWinTag0;  // x=angleRad, y=halfWidthNorm, z=portalFlare(0..1), w=revClose(0..1)
uniform vec4 TimeWinTag1;

in vec2 texCoord;
out vec4 fragColor;

vec4 getPartEnd(int idx) {
    if (idx == 0) return PartCutEnd0;
    if (idx == 1) return PartCutEnd1;
    if (idx == 2) return PartCutEnd2;
    return PartCutEnd3;
}

vec4 getPartCtrl(int idx) {
    if (idx == 0) return PartCutCtrl0;
    if (idx == 1) return PartCutCtrl1;
    if (idx == 2) return PartCutCtrl2;
    return PartCutCtrl3;
}

vec2 getSectorOffset(int sec) {
    if (sec == 0) return PartOffset0.xy;
    if (sec == 1) return PartOffset0.zw;
    if (sec == 2) return PartOffset1.xy;
    if (sec == 3) return PartOffset1.zw;
    if (sec == 4) return PartOffset2.xy;
    if (sec == 5) return PartOffset2.zw;
    if (sec == 6) return PartOffset3.xy;
    return PartOffset3.zw;
}

vec4 getWinPos(int idx) {
    return (idx == 0) ? TimeWinPos0 : TimeWinPos1;
}

vec4 getWinTag(int idx) {
    return (idx == 0) ? TimeWinTag0 : TimeWinTag1;
}

vec2 normToPx(vec2 n) {
    return CausalCoordMeta.xy + n * CausalCoordMeta.zw;
}

vec2 evalQuadPt(vec2 p0, vec2 pc, vec2 p1, float t) {
    float omt = 1.0 - t;
    return (omt * omt) * p0 + (2.0 * omt * t) * pc + (t * t) * p1;
}

// 与 Java TerminusResonanceField.evalBezierSignedSide 1:1 同构的 16 段解析测距、侧向与沿线参数 t 判定
vec3 evalPartBezierDistSideTPx(vec2 p, vec2 p0, vec2 pc, vec2 p1) {
    float minD2 = 1.0e12;
    float bestSide = 1.0;
    float bestT = 0.5;
    vec2 prev = p0;
    for (int s = 1; s <= 16; s++) {
        float u0 = float(s - 1) * 0.0625;
        float u1 = float(s) * 0.0625;
        vec2 cur = evalQuadPt(p0, pc, p1, u1);
        vec2 ba = cur - prev;
        vec2 pa = p - prev;
        float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-4), 0.0, 1.0);
        vec2 diff = pa - ba * h;
        float d2 = dot(diff, diff);
        if (d2 < minD2) {
            minD2 = d2;
            bestSide = (ba.x * pa.y - ba.y * pa.x) >= 0.0 ? 1.0 : -1.0;
            bestT = mix(u0, u1, h);
        }
        prev = cur;
    }
    return vec3(sqrt(minD2), bestSide, bestT);
}

void main() {
    float masterAlpha = stSaturate(ResGlobal.w);
    float fieldVis = stSaturate(ResGlobal.z);
    if (masterAlpha <= 0.002 || fieldVis <= 0.002) {
        fragColor = vec4(0.0);
        return;
    }

    vec2 safeSize = max(OutSize, vec2(2.0));
    vec2 invOut = 1.0 / safeSize;
    vec2 pPx = texCoord * safeSize;
    float timeSec = ResStyleMeta.x;
    float guiScale = max(ResStyleMeta.w, 1.0);
    float rPx = max(min(CausalCoordMeta.z, CausalCoordMeta.w), 32.0);

    // 统一在分支外采样蓝噪声，严守 OpenGL 3.2 Core 纪律
    float bn = textureLod(Sampler2, pPx / 64.0, 0.0).r - 0.5;
    vec3 currentBg = textureLod(Sampler0, texCoord, 0.0).rgb;

    vec2 bpWave = abEvalBlueprintWave(texCoord.x, ResStyleMeta.y, ResStyleMeta.z, timeSec, texCoord.y);
    float globalBp = bpWave.x;
    vec2 vzMask = abEvalVoidZoneMask(pPx, VoidZonePx, guiScale, timeSec);
    float inZone = vzMask.x;
    float zoneRim = vzMask.y;
    float inBp = max(globalBp, inZone);

    vec3 cCyan      = vec3(0.20, 0.90, 1.00);
    vec3 cIceWhite  = vec3(0.95, 0.99, 1.00);
    vec3 cIndigo    = vec3(0.46, 0.24, 1.00);
    vec3 cMag       = vec3(0.94, 0.24, 0.82);
    vec3 cGold      = vec3(0.96, 0.74, 0.34);
    vec3 cGoldHi    = vec3(1.00, 0.93, 0.74);
    vec3 cPorcelain = vec3(0.96, 0.99, 1.00);

    float edgeMargin = min(min(texCoord.x, 1.0 - texCoord.x), min(texCoord.y, 1.0 - texCoord.y));
    float screenFade = smoothstep(0.004, 0.042, edgeMargin);

    vec3 coverPremult = vec3(0.0);
    float coverAlpha = 0.0;
    vec3 addGlow = vec3(0.0);

    // ===================== 1. SA「空间破碎」沿真实断口弧拓扑板块分区错位 =====================
    int partCutCount = clamp(int(ResGlobal.x + 0.5), 0, 4);
    float splitMix = stSaturate(PartMeta.x) * fieldVis;
    float seamGlow = stSaturate(PartMeta.y) * fieldVis;
    float snapFlash = stSaturate(PartMeta.z) * fieldVis;
    float harmonicMix = stSaturate(PartMeta.w);

    if (partCutCount > 0 && (splitMix > 0.003 || seamGlow > 0.003 || snapFlash > 0.003)) {
        int sectorIdx = 0;
        float minBoundaryPx = 1.0e5;
        float bestCutT = 0.5;
        vec2 nearestDir = vec2(1.0, 0.0);
        for (int c = 0; c < 4; c++) {
            if (c >= partCutCount) {
                break;
            }
            vec4 e = getPartEnd(c);
            vec4 ct = getPartCtrl(c);
            vec2 p0 = normToPx(e.xy);
            vec2 p1 = normToPx(e.zw);
            vec2 pc = normToPx(ct.xy);
            vec3 dst = evalPartBezierDistSideTPx(pPx, p0, pc, p1);
            if (c < 3 && dst.y >= 0.0) {
                sectorIdx += (c == 0 ? 1 : (c == 1 ? 2 : 4));
            }
            if (dst.x < minBoundaryPx) {
                minBoundaryPx = dst.x;
                bestCutT = dst.z;
                nearestDir = normalize(p1 - p0 + vec2(1.0e-4, 0.0));
            }
        }

        // 限制在合理星群视口圈内平滑衰减，且令割缝两端沿刀痕自然收尖归零（彻底杜绝胶囊圆钝头！）
        float bhDistNorm = length(pPx - CausalCoordMeta.xy) / rPx;
        float plateRegion = (1.0 - smoothstep(1.38, 1.98, bhDistNorm)) * screenFade;
        float endTaper = pow(stSaturate(sin(clamp(bestCutT, 0.0, 1.0) * ST_PI)), 0.72);
        vec2 secOffPx = getSectorOffset(sectorIdx) * CausalCoordMeta.zw * plateRegion;

        // 锐利刀锋级晶体割缝：中心最宽约 3~5px、两端尖锐收针，露出漆黑深渊切面与克制棱镜冷锋
        float gapHalfW = max(0.35, (0.85 + 2.15 * splitMix) * guiScale * endTaper) * plateRegion;
        float inGap = (1.0 - smoothstep(gapHalfW * 0.35, gapHalfW * 1.08, minBoundaryPx)) * max(splitMix, seamGlow * 0.42) * endTaper;

        if (splitMix > 0.004 && plateRegion > 0.004) {
            vec2 caDir = vec2(-nearestDir.y, nearestDir.x);
            float caPx = (0.55 + 1.35 * exp(-minBoundaryPx / max(12.0 * guiScale, 8.0))) * guiScale * splitMix * (0.35 + 0.65 * endTaper);
            vec2 uvBase = clamp((pPx - secOffPx) * invOut, vec2(0.003), vec2(0.997));
            vec2 uvR = clamp(uvBase + caDir * (caPx * invOut), vec2(0.003), vec2(0.997));
            vec2 uvB = clamp(uvBase - caDir * (caPx * invOut), vec2(0.003), vec2(0.997));
            vec3 shiftedCol = vec3(
                textureLod(Sampler0, uvR, 0.0).r,
                textureLod(Sampler0, uvBase, 0.0).g,
                textureLod(Sampler0, uvB, 0.0).b
            );
            // 蓝图/局部球壳内板块画面自动剥色为高反差黑白建筑图纸切片
            float plateLuma = dot(shiftedCol, vec3(0.2126, 0.7152, 0.0722));
            shiftedCol = mix(shiftedCol, vec3(plateLuma * 0.94), inBp * 0.92);
            // 板块间裂隙压入墨黑深渊
            vec3 plateFinal = mix(shiftedCol, vec3(0.003, 0.003, 0.010), inGap * 0.94);
            float plateA = stSaturate(max(splitMix * plateRegion * 0.94, inGap * 0.96));
            coverPremult = coverPremult * (1.0 - plateA) + plateFinal * plateA;
            coverAlpha = stSaturate(coverAlpha + plateA * (1.0 - coverAlpha));
        }

        // 沿真实断口边界绘出极锐双晶锋边与重组瞬间的炽白合缝闪光（严格受 endTaper 约束，两端化针尖！）
        float bevelRidge = exp(-abs(minBoundaryPx - gapHalfW * 0.96) / max(0.62 * guiScale, 0.55)) * max(seamGlow, splitMix) * plateRegion * (0.20 + 0.80 * endTaper);
        float snapLine = exp(-minBoundaryPx / max(1.3 * guiScale, 0.95)) * snapFlash * plateRegion * endTaper;
        vec3 seamTint = mix(mix(cCyan, cIndigo, 0.30), cGoldHi, harmonicMix * 0.45);
        vec3 seamVoid = seamTint * (bevelRidge * 0.84) + cIceWhite * (bevelRidge * 0.42 + snapLine * 1.15);
        vec3 seamBp = cPorcelain * (bevelRidge * 0.94 + snapLine * 1.12);
        addGlow += mix(seamVoid, seamBp, inBp);
    }

    // ===================== 2. SE 3「因果坍缩」局部过去时窗（Ψ-01 / Ψ-02 · 真过去帧 + 喉心金色纵瞳 + 剑门脉冲） =====================
    int winCount = clamp(int(ResGlobal.y + 0.5), 0, 2);
    float focusBlend = stSaturate(ResExtraMeta.w) * globalBp;
    for (int i = 0; i < 2; i++) {
        if (i >= winCount) {
            break;
        }
        vec4 wp = getWinPos(i);
        vec4 wt = getWinTag(i);
        float w = stSaturate(wp.w) * fieldVis;
        if (w <= 0.003) {
            continue;
        }
        vec2 wcPx = normToPx(wp.xy);
        float halfLenPx = max(wp.z * rPx, 28.0 * guiScale);
        float halfWidPx = max(wt.y * rPx, 12.0 * guiScale);
        float ang = wt.x;
        float portalFlare = stSaturate(wt.z);
        float revClose = stSaturate(wt.w);

        float isWinPrimary = (abs(float(i) - ResExtraMeta.z) < 0.25) ? 1.0 : 0.0;
        float winFocusMul = mix(1.0, (isWinPrimary > 0.5) ? 1.24 : 0.36, focusBlend);

        // 局部旋转坐标：lp.x 沿狭缝长轴，lp.y 沿狭缝短轴
        vec2 lp = abRot2(-ang) * (pPx - wcPx);
        float uX = lp.x / halfLenPx;
        float absUX = abs(uX);
        if (absUX < 1.55 && abs(lp.y) < halfWidPx * 3.8) {
            // 锐利棱晶时空裂口（折线晶面微错 + 锋利上下端尖刺，彻底摒弃圆润波浪树叶感！）
            float openMul = (1.0 + 0.16 * portalFlare) * smoothstep(0.0, 0.85, w);
            float triSaw = (abs(fract(uX * 3.5 + 0.25 + float(i) * 0.37) - 0.5) - 0.25) * 2.0;
            float jag = triSaw * (0.95 * guiScale) * (1.0 - absUX * 0.82);
            float diamondProfile = pow(stSaturate(1.0 - absUX), 1.18);
            float localHalfW = halfWidPx * diamondProfile * openMul;
            float signedSlit = abs(lp.y - jag) - localHalfW;

            float insideWin = (1.0 - smoothstep(-0.95 * guiScale, 0.95 * guiScale, signedSlit)) * step(absUX, 1.00) * w * screenFade;
            float rimRazor = exp(-abs(signedSlit) / max(0.76 * guiScale, 0.65)) * step(absUX, 1.03) * w * screenFade;
            float rimHalo = exp(-abs(signedSlit) / max(4.2 * guiScale, 2.6)) * step(absUX, 1.12) * w * screenFade;
            // 上下两极极细针尖延长锋芒（强化刀劈次元裂口锐度）
            float tipNeedle = exp(-abs(lp.y) / max(0.75 * guiScale, 0.60))
                            * smoothstep(0.84, 1.00, absUX)
                            * (1.0 - smoothstep(1.00, 1.38, absUX)) * w * screenFade;

            if (insideWin > 0.002) {
                // 窗内直接透视真实冻结过去帧（Sampler1）并施加高对比深渊靛×琥珀黑金时序色温
                vec2 pastUv = clamp((pPx + vec2(sin(lp.y * 0.035 + timeSec) * 1.1, -2.0) * guiScale) * invOut, vec2(0.003), vec2(0.997));
                vec3 pastRaw = textureLod(Sampler1, pastUv, 0.0).rgb;
                float pastLuma = dot(pastRaw, vec3(0.2126, 0.7152, 0.0722));
                float pastContrast = smoothstep(0.08, 0.74, pastLuma);
                float chronoScan = 0.92 + 0.08 * sin(lp.y * (1.35 / guiScale) - timeSec * 4.2);
                float edgeVignette = smoothstep(-localHalfW, 0.0, signedSlit);
                vec3 pastGraded = mix(vec3(0.012, 0.009, 0.036), mix(cGold * 0.96, cGoldHi, 0.28), pastContrast) * chronoScan;
                pastGraded = mix(pastGraded, pastRaw * vec3(1.16, 0.88, 0.56), 0.30);
                pastGraded *= mix(1.0, 0.24, edgeVignette * 0.86);

                // 狭缝喉心精密时计刻度微环 + 锐利金色纵瞳（深邃高级，绝不糊成亮团）
                float slitDepth = length(vec2(lp.x / max(halfLenPx * 0.32, 8.0), (lp.y - jag) / max(halfWidPx * 0.70, 5.0)));
                float eyeAng = stSafeAtan(lp.y - jag, lp.x);
                float dialTicks = 0.72 + 0.28 * smoothstep(0.75, 0.95, cos(eyeAng * 12.0));
                float irisRing = exp(-abs(slitDepth - 0.54) * 18.0) * 0.58 * dialTicks;
                float pupilSlit = exp(-abs(lp.x) / max(0.88 * guiScale, 0.72)) * exp(-abs(lp.y - jag) / max(halfWidPx * 0.52, 4.0));
                pastGraded += cGoldHi * (pupilSlit * 0.62 + irisRing * 0.46);

                // 处于 Ø-01 局部球壳或全局蓝图内时，窗内转为纯粹黑白时计剖面图（0% 杂色）
                vec3 pastBp = vec3(0.006, 0.009, 0.014) + cPorcelain * stSaturate(pastContrast * 0.62 + irisRing * 0.80 + pupilSlit * 0.72);
                vec3 winInterior = mix(pastGraded, pastBp, inBp);
                float winCoverA = stSaturate(insideWin * 0.96 * mix(1.0, (isWinPrimary > 0.5) ? 1.0 : 0.34, focusBlend));
                coverPremult = coverPremult * (1.0 - winCoverA) + winInterior * winCoverA;
                coverAlpha = stSaturate(coverAlpha + winCoverA * (1.0 - coverAlpha));
            }

            // 时窗裂缘锐金冷锋 + 两端针尖 + 幻影破门剑门脉冲环
            vec3 rimColVoid = mix(mix(cGold, cCyan, 0.28 + 0.42 * portalFlare), cGoldHi, revClose * 0.75);
            vec3 winRimVoid = rimColVoid * (rimRazor * (0.96 + 0.42 * portalFlare) + rimHalo * (0.14 + 0.20 * portalFlare) + tipNeedle * 0.92)
                            + cIceWhite * (rimRazor * (0.36 + 0.40 * portalFlare) + tipNeedle * 0.45);
            if (portalFlare > 0.02) {
                float pDist = length(pPx - wcPx);
                float gateR = halfLenPx * (0.72 + 0.38 * (1.0 - portalFlare));
                float gateRing = exp(-abs(pDist - gateR) / max(1.4 * guiScale, 0.95)) * portalFlare * w * screenFade;
                winRimVoid += mix(cCyan, cGoldHi, 0.50) * (gateRing * 0.90);
            }
            vec3 winRimBp = cPorcelain * ((rimRazor * 0.96 + rimHalo * 0.14 + tipNeedle * 0.88 + portalFlare * 0.32 * rimRazor) * winFocusMul);
            addGlow += mix(winRimVoid, winRimBp, inBp);
        }
    }

    // ===================== 3. SE 6「虚无权域」局部球壳 ∅-01 精密测绘环、域内建筑细格与反相边界 =====================
    float zMix = stSaturate(VoidZonePx.w) * fieldVis;
    if (zMix > 0.003 && VoidZonePx.z > 2.0) {
        vec2 zRel = pPx - VoidZonePx.xy;
        float zDist = length(zRel);
        float zRad = VoidZonePx.z;
        float zAng = stSafeAtan(zRel.y, zRel.x);
        float zPulse = stSaturate(ResExtraMeta.y);

        // 域内极精细建筑测绘坐标网 + 极克制暗墨降噪护框（若已开启全局蓝图则转为高精度反相坐标标尺域）
        if (inZone > 0.004) {
            float gridStep = max(22.0 * guiScale, 16.0);
            vec2 gPos = abs(fract(zRel / gridStep + 0.5) - 0.5) * gridStep;
            float fineGrid = exp(-min(gPos.x, gPos.y) / max(0.58 * guiScale, 0.50));
            float majorStep = gridStep * 4.0;
            vec2 mPos = abs(fract(zRel / majorStep + 0.5) - 0.5) * majorStep;
            float majorGrid = exp(-min(mPos.x, mPos.y) / max(0.75 * guiScale, 0.62));
            // 球心极轻十字准星（绝不糊心）
            float crossHair = (exp(-abs(zRel.x) / max(0.60 * guiScale, 0.50)) * smoothstep(14.0 * guiScale, 0.0, abs(zRel.y))
                             + exp(-abs(zRel.y) / max(0.60 * guiScale, 0.50)) * smoothstep(14.0 * guiScale, 0.0, abs(zRel.x))) * 0.45;
            // 在全局蓝图下额外加密一道 45° 对角测绘斜纹以鲜明区分 ∅-01 域内外
            float diagGrid = 0.0;
            if (globalBp > 0.25) {
                float dCoord = abs(fract((zRel.x + zRel.y) / (gridStep * 1.4142) + 0.5) - 0.5) * (gridStep * 1.4142);
                diagGrid = exp(-dCoord / max(0.55 * guiScale, 0.48)) * 0.11 * globalBp;
            }
            float gridIntensity = (fineGrid * 0.075 + majorGrid * 0.14 + crossHair + diagGrid) * inZone * screenFade;
            // 域内微压暗底衬使原本发亮的黑洞残余彩晕彻底净白沉静
            float bgLuma = dot(currentBg, vec3(0.2126, 0.7152, 0.0722));
            float bgChroma = max(max(currentBg.r, currentBg.g), currentBg.b) - min(min(currentBg.r, currentBg.g), currentBg.b);
            if (bgChroma > 0.02) {
                vec3 purified = vec3(bgLuma * 0.96);
                float pA = stSaturate(inZone * 0.88);
                coverPremult = coverPremult * (1.0 - pA) + purified * pA;
                coverAlpha = stSaturate(coverAlpha + pA * (1.0 - coverAlpha));
            }
            addGlow += cPorcelain * gridIntensity;
        }

        // 球壳边界：1px 极锐瓷白主环 + 内侧 72 精密天文罗盘刻度 + 外侧极克制反相微色散剪切线
        float innerTickBand = smoothstep(zRad - 6.5 * guiScale, zRad - 4.2 * guiScale, zDist)
                            * (1.0 - smoothstep(zRad - 1.2 * guiScale, zRad + 0.4 * guiScale, zDist));
        float tickFine = smoothstep(0.91, 0.992, cos(zAng * 72.0 - timeSec * 0.35));
        float tickMajor = smoothstep(0.95, 0.996, cos(zAng * 12.0 - timeSec * 0.35));
        float ticks = innerTickBand * (tickFine * 0.30 + tickMajor * 0.68) * zMix * screenFade;

        float outerEchoRing = exp(-abs(zDist - (zRad + 3.8 * guiScale)) / max(0.65 * guiScale, 0.55)) * 0.36 * zMix * screenFade;
        float rimBoost = 0.86 + 0.34 * zPulse;
        vec3 outerShearTint = mix(cPorcelain, mix(cCyan, cIndigo, 0.45), (1.0 - globalBp) * 0.42);
        addGlow += cPorcelain * (zoneRim * rimBoost + ticks * 0.78) * screenFade
                 + outerShearTint * outerEchoRing;
    }

    vec3 tonedGlow = (addGlow / (vec3(1.0) + addGlow * 0.45)) * masterAlpha;
    vec3 premult = coverPremult * masterAlpha + tonedGlow + vec3(bn * (0.003 * masterAlpha));
    float outA = stSaturate(coverAlpha * masterAlpha);

    fragColor = vec4(stSanitize(max(premult, vec3(0.0))), outA);
}
