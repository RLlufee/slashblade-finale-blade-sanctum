#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_tooltip_lib.glsl>

// =================================================================================================
// 湮灭之刃交互式黑洞碎镜 Tooltip 终端 Pass Z1.6（2.5 七法则跨维度共振全分辨率合成，OpenGL 3.2 Core）
//   - 不采样当前写入目标（读取 Z1.5 后 screenCopy = Sampler0 与 0.90s 冻结过去帧 = Sampler1）；
//   - 四项效果构图说明：
//       1) SA「空间破碎·万象裂隙」：4 条断口的刚体平移与小角旋转板块、倾斜镜面反光差与单侧 3D 断壁，
//          以及高对比视差星点暗区裂谷（蓝图/Ø-01 域内收细为 0.9px 剖面线）与合缝亮线；
//       2) SE 3「因果坍缩·时空裂痕（Ψ-01/02）」：外沿暗色离焦描边、窗内缩放采样 0.90s 过去帧、
//          3 层凹陷镜廊壁、12/60 刻度逆旋钟表纵瞳与低亮度金色剑门法阵；
//       3) SE 6「虚无权域·万象湮灭（Ø-01）」：多尺度降噪主轮廓提取（过滤吸积盘高频纹理，保留黑底图纸线稿）、
//          3D 球面经纬测地弧网、球心 Ø 日蚀准星、72/12 方位刻度与故障偏移边界；
//       4) 隐藏「六律共鸣 · 终焉法典（HARMONIC // 6/6）」：外移至 1.15R..1.25R 暗区的暗金底槽与
//          双轨金色星仪环、72 分度、6 枚双层旋转金色法则星印与六芒弦线（避免高光泛白）。
// =================================================================================================

uniform sampler2D Sampler0; // 当前 screenCopy（Z1 + Z1.2 + Z1.5）
uniform sampler2D Sampler1; // 真实 0.90s 冻结过去帧快照（pastFrozenTex）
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
uniform vec4 PartCutCtrl0;
uniform vec4 PartCutCtrl1;
uniform vec4 PartCutCtrl2;
uniform vec4 PartCutCtrl3;
uniform vec4 PartOffset0;  // xy=sector0, zw=sector1
uniform vec4 PartOffset1;  // xy=sector2, zw=sector3
uniform vec4 PartOffset2;  // xy=sector4, zw=sector5
uniform vec4 PartOffset3;  // xy=sector6, zw=sector7
uniform vec4 PartRot0;     // xyzw = sector 0..3 刚体旋转角 (rad)
uniform vec4 PartRot1;     // xyzw = sector 4..7 刚体旋转角 (rad)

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

float getSectorRot(int sec) {
    if (sec == 0) return PartRot0.x;
    if (sec == 1) return PartRot0.y;
    if (sec == 2) return PartRot0.z;
    if (sec == 3) return PartRot0.w;
    if (sec == 4) return PartRot1.x;
    if (sec == 5) return PartRot1.y;
    if (sec == 6) return PartRot1.z;
    return PartRot1.w;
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

// 与 Java TerminusResonanceField 1:1 同构的 16 段解析测距、侧向、沿线参数 t 及切向估计
vec4 evalPartBezierFullPx(vec2 p, vec2 p0, vec2 pc, vec2 p1) {
    float minD2 = 1.0e12;
    float bestSide = 1.0;
    float bestT = 0.5;
    float bestSignT = 0.0;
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
            bestSignT = stSafeAtan(ba.y, ba.x);
        }
        prev = cur;
    }
    return vec4(sqrt(minD2), bestSide, bestT, bestSignT);
}

// 暗区裂谷：午夜暗底、双层视差细星点与冰青/金黄色星云丝
vec3 evalCrevasseStarfield(vec2 pPx, float guiScale, float timeSec, float harmonicMix) {
    vec2 q = pPx / max(13.0 * guiScale, 9.0);
    vec2 cell = floor(q);
    vec2 f = fract(q) - 0.5;
    float h1 = abHash12(cell + vec2(11.7, 3.3));
    float h2 = abHash12(cell + vec2(27.1, 19.4));
    vec2 starPos = (vec2(h1, h2) - 0.5) * 0.68;
    float dStar = length(f - starPos);
    float twinkle = 0.68 + 0.32 * sin(timeSec * 4.2 + h1 * 41.0);
    float star = exp(-dStar * dStar * 150.0) * smoothstep(0.46, 0.96, h1) * twinkle;

    vec2 q2 = pPx / max(6.8 * guiScale, 5.2) + vec2(3.1, -1.7);
    vec2 c2 = floor(q2);
    vec2 f2 = fract(q2) - 0.5;
    float h3 = abHash12(c2 + vec2(5.2, 41.9));
    float star2 = exp(-dot(f2, f2) * 185.0) * smoothstep(0.62, 0.985, h3);

    float wisp = 0.5 + 0.5 * sin(q.x * 1.15 + sin(q.y * 0.85 + timeSec * 0.40) * 1.6);
    float wisp2 = stSafePow(wisp, 2.4);
    vec3 abyssBg = mix(vec3(0.002, 0.004, 0.015), mix(vec3(0.018, 0.048, 0.125), vec3(0.075, 0.048, 0.014), harmonicMix * 0.65), wisp2 * 0.80);
    vec3 starTint = mix(vec3(0.32, 0.90, 1.00), vec3(1.00, 0.78, 0.28), stSaturate(h2 * 0.30 + harmonicMix * 0.70));
    return abyssBg + starTint * (star * 1.75 + star2 * 1.05) + vec3(0.96, 0.99, 1.00) * (star * 0.85);
}

// 多尺度形态学细线轮廓提取（用于 Ø-01 局部蓝图球壳）：
//   - s2 宽尺度梯度负责屏蔽吸积盘高频横条；
//   - s1 1px 窄尺度梯度将主结构线（视界环、光环、断空痕迹、碎镜边框）限制在窄线宽，避免扩宽成双白线；
vec2 evalBlueprintStructure(vec2 uv, vec2 invOut, float guiScale) {
    const vec3 lumaW = vec3(0.2126, 0.7152, 0.0722);
    vec2 s1 = invOut * max(guiScale * 0.85, 0.9);
    vec2 s2 = invOut * max(guiScale * 2.40, 2.4);

    float c  = dot(textureLod(Sampler0, uv, 0.0).rgb, lumaW);
    float l1 = dot(textureLod(Sampler0, clamp(uv + vec2(-s1.x, 0.0), vec2(0.002), vec2(0.998)), 0.0).rgb, lumaW);
    float r1 = dot(textureLod(Sampler0, clamp(uv + vec2( s1.x, 0.0), vec2(0.002), vec2(0.998)), 0.0).rgb, lumaW);
    float u1 = dot(textureLod(Sampler0, clamp(uv + vec2(0.0,  s1.y), vec2(0.002), vec2(0.998)), 0.0).rgb, lumaW);
    float d1 = dot(textureLod(Sampler0, clamp(uv + vec2(0.0, -s1.y), vec2(0.002), vec2(0.998)), 0.0).rgb, lumaW);

    float l2 = dot(textureLod(Sampler0, clamp(uv + vec2(-s2.x, 0.0), vec2(0.002), vec2(0.998)), 0.0).rgb, lumaW);
    float r2 = dot(textureLod(Sampler0, clamp(uv + vec2( s2.x, 0.0), vec2(0.002), vec2(0.998)), 0.0).rgb, lumaW);
    float u2 = dot(textureLod(Sampler0, clamp(uv + vec2(0.0,  s2.y), vec2(0.002), vec2(0.998)), 0.0).rgb, lumaW);
    float d2 = dot(textureLod(Sampler0, clamp(uv + vec2(0.0, -s2.y), vec2(0.002), vec2(0.998)), 0.0).rgb, lumaW);

    float smoothLuma = (c * 2.0 + l1 + r1 + u1 + d1 + (l2 + r2 + u2 + d2) * 0.5) * 0.125;
    float grad1 = sqrt((r1 - l1) * (r1 - l1) + (u1 - d1) * (u1 - d1));
    float grad2 = sqrt((r2 - l2) * (r2 - l2) + (u2 - d2) * (u2 - d2));
    // 窄尺度定位线宽乘以宽尺度阶跃门控，得到约 1.2px 主轮廓（抑制吸积盘高频毛刺与过宽双白线）
    float fineEdge = smoothstep(0.11, 0.42, grad1);
    float macroGate = smoothstep(0.10, 0.40, grad2);
    float contour = fineEdge * (0.28 + 0.72 * macroGate);
    return vec2(smoothLuma, contour);
}

void main() {
    float rawMaster = stSaturate(ResGlobal.w);
    float fieldVis = stSaturate(ResGlobal.z);
    // 低透明度平滑淡出包络，避免接近退场归零时出现噪声或残影跳变
    float masterAlpha = rawMaster * smoothstep(0.002, 0.025, rawMaster);
    if (masterAlpha <= 0.001 || fieldVis <= 0.002) {
        fragColor = vec4(0.0);
        return;
    }

    vec2 safeSize = max(OutSize, vec2(2.0));
    vec2 invOut = 1.0 / safeSize;
    vec2 pPx = texCoord * safeSize;
    float timeSec = ResStyleMeta.x;
    float guiScale = max(ResStyleMeta.w, 1.0);
    float rPx = max(min(CausalCoordMeta.z, CausalCoordMeta.w), 32.0);

    // 在分支外统一采样蓝噪声，符合 OpenGL 3.2 Core 采样约束
    float bn = textureLod(Sampler2, pPx / 64.0, 0.0).r - 0.5;

    vec2 bpWave = abEvalBlueprintWave(texCoord.x, ResStyleMeta.y, ResStyleMeta.z, timeSec, texCoord.y);
    float globalBp = bpWave.x;
    vec2 vzMask = abEvalVoidZoneMask(pPx, VoidZonePx, guiScale, timeSec);
    float inZone = vzMask.x;
    float zoneRim = vzMask.y;
    float inBp = max(globalBp, inZone);

    vec3 cCyan      = vec3(0.20, 0.90, 1.00);
    vec3 cIceWhite  = vec3(0.95, 0.99, 1.00);
    vec3 cIndigo    = vec3(0.46, 0.24, 1.00);
    // 黑曜暗金基色（压低蓝通道以避免 AgX 过曝泛白）
    vec3 cGoldPure  = vec3(1.00, 0.66, 0.14);
    vec3 cGoldWarm  = vec3(0.98, 0.78, 0.30);
    vec3 cGoldHi    = vec3(1.00, 0.91, 0.58);
    // 瓷白与冷银色板（保持 Ø-01 与全局蓝图域低色差）
    vec3 cPorcelain = vec3(0.96, 0.98, 1.00);
    vec3 cSilver    = vec3(0.84, 0.90, 0.97);

    float edgeMargin = min(min(texCoord.x, 1.0 - texCoord.x), min(texCoord.y, 1.0 - texCoord.y));
    float screenFade = smoothstep(0.004, 0.042, edgeMargin);

    vec3 coverPremult = vec3(0.0);
    float coverAlpha = 0.0;
    vec3 addGlow = vec3(0.0);

    float harmonicMix = stSaturate(PartMeta.w);

    // ===================== 1. SA「空间破碎」2.5：薄切镜面断层、视差裂谷与蓝图域内细剖面线 =====================
    int partCutCount = clamp(int(ResGlobal.x + 0.5), 0, 4);
    float splitMix = stSaturate(PartMeta.x) * fieldVis;
    float seamGlow = stSaturate(PartMeta.y) * fieldVis;
    float snapFlash = stSaturate(PartMeta.z) * fieldVis;

    if (partCutCount > 0 && (splitMix > 0.003 || seamGlow > 0.003 || snapFlash > 0.003)) {
        int sectorIdx = 0;
        float minBoundaryPx = 1.0e5;
        float bestCutT = 0.5;
        float bestSide = 1.0;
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
            vec4 dst = evalPartBezierFullPx(pPx, p0, pc, p1);
            if (dst.y >= 0.0) {
                if (c == 0) sectorIdx += 1;
                else if (c == 1) sectorIdx += 2;
                else if (c == 2) sectorIdx += 4;
                else sectorIdx = (sectorIdx + 5) & 7;
            }
            if (dst.x < minBoundaryPx) {
                minBoundaryPx = dst.x;
                bestSide = dst.y;
                bestCutT = dst.z;
                nearestDir = vec2(cos(dst.w), sin(dst.w));
            }
        }

        float bhDistNorm = length(pPx - CausalCoordMeta.xy) / rPx;
        float plateRegion = (1.0 - smoothstep(1.42, 2.02, bhDistNorm)) * screenFade;
        // 裂口两端收尖
        float endTaper = pow(stSaturate(sin(clamp(bestCutT, 0.0, 1.0) * ST_PI)), 0.72);
        vec2 secOffPx = getSectorOffset(sectorIdx) * CausalCoordMeta.zw * plateRegion;
        float secRot = getSectorRot(sectorIdx) * plateRegion;

        // 裂谷缝宽（域外显示暗区裂谷与单侧薄 3D 玻璃断壁；蓝图/Ø-01 域内收细为 1px 剖面缝）
        float bpNarrow = mix(1.0, 0.36, inBp);
        float gapHalfW = max(0.28, (0.68 + 2.18 * splitMix) * guiScale * endTaper * bpNarrow) * plateRegion;
        float bevelBandW = (1.65 * guiScale) * splitMix * endTaper * plateRegion * (1.0 - inBp * 0.85);
        float inGap = (1.0 - smoothstep(gapHalfW * 0.38, gapHalfW * 1.02, minBoundaryPx)) * max(splitMix, seamGlow * 0.32) * endTaper;
        float onBevelWall = step(0.0, bestSide)
                          * smoothstep(gapHalfW * 0.78, gapHalfW * 1.05, minBoundaryPx)
                          * (1.0 - smoothstep(gapHalfW + bevelBandW * 0.30, gapHalfW + bevelBandW * 1.10, minBoundaryPx))
                          * splitMix * endTaper * plateRegion * (1.0 - inBp);

        if (splitMix > 0.004 && plateRegion > 0.004) {
            vec2 relBh = pPx - CausalCoordMeta.xy - secOffPx;
            vec2 srcPx = CausalCoordMeta.xy + abRot2(-secRot) * relBh;
            vec2 caDir = vec2(-nearestDir.y, nearestDir.x);
            float caPx = (0.35 + 1.35 * exp(-minBoundaryPx / max(10.0 * guiScale, 6.0)) + onBevelWall * 1.8) * guiScale * splitMix * (0.25 + 0.75 * endTaper) * (1.0 - inBp);
            vec2 uvBase = clamp(srcPx * invOut, vec2(0.003), vec2(0.997));
            vec2 uvR = clamp(uvBase + caDir * (caPx * invOut), vec2(0.003), vec2(0.997));
            vec2 uvB = clamp(uvBase - caDir * (caPx * invOut), vec2(0.003), vec2(0.997));
            vec3 shiftedCol = vec3(
                textureLod(Sampler0, uvR, 0.0).r,
                textureLod(Sampler0, uvBase, 0.0).g,
                textureLod(Sampler0, uvB, 0.0).b
            );

            // 各板块小幅倾斜镜面受光反差，增强切片层次
            float secHash = abHash11(float(sectorIdx) * 13.7 + 1.9);
            float tiltShade = mix(0.92, 1.08, secHash);
            float sheenCoord = dot((pPx - CausalCoordMeta.xy) / rPx, vec2(cos(secHash * ST_TAU), sin(secHash * ST_TAU)));
            float mirrorSheen = exp(-pow(sheenCoord - (0.32 * sin(timeSec * 0.7 + float(sectorIdx))), 2.0) * 16.0) * 0.048 * splitMix * (1.0 - inBp);
            shiftedCol = shiftedCol * mix(1.0, tiltShade, splitMix * 0.72) + mix(cCyan, cIndigo, secHash) * mirrorSheen;

            // 单侧薄层 3D 玻璃断壁折射
            if (onBevelWall > 0.01) {
                vec3 wallTint = mix(mix(cCyan, cIndigo, 0.30), cGoldPure, harmonicMix * 0.55);
                vec3 wallCol = mix(shiftedCol * 0.58, wallTint * 0.68 + cIceWhite * 0.24, 0.48);
                shiftedCol = mix(shiftedCol, wallCol, onBevelWall * 0.80);
            }

            float plateLuma = dot(shiftedCol, vec3(0.2126, 0.7152, 0.0722));
            shiftedCol = mix(shiftedCol, vec3(plateLuma * 0.88), inBp * 0.96);

            vec3 crevasseVoid = evalCrevasseStarfield(pPx - secOffPx * 0.48, guiScale, timeSec, harmonicMix);
            vec3 crevasseBp   = vec3(0.002, 0.003, 0.005);
            vec3 crevasseCol  = mix(crevasseVoid, crevasseBp, inBp);

            vec3 plateFinal = mix(shiftedCol, crevasseCol, inGap * 0.97);
            float plateA = stSaturate(max(splitMix * plateRegion * 0.95, inGap * 0.98));
            coverPremult = coverPremult * (1.0 - plateA) + plateFinal * plateA;
            coverAlpha = stSaturate(coverAlpha + plateA * (1.0 - coverAlpha));
        }

        // 窄主切线（沿线带随时间变化的高光起伏；Ø-01/蓝图内切换为 0.85px 剖面线）
        float alongPulse = 0.72 + 0.28 * sin(bestCutT * 14.0 - timeSec * 2.2 + float(sectorIdx));
        float primaryEdge = exp(-abs(minBoundaryPx - gapHalfW * 0.98) / max(0.46 * guiScale, 0.42))
                          * mix(0.32, 1.0, step(0.0, bestSide)) * max(seamGlow, splitMix) * plateRegion * (0.08 + 0.92 * endTaper) * alongPulse;
        float outerBevelEdge = exp(-abs(minBoundaryPx - (gapHalfW + bevelBandW)) / max(0.44 * guiScale, 0.40))
                             * step(0.0, bestSide) * splitMix * plateRegion * endTaper * 0.42 * (1.0 - inBp);
        float snapLine = exp(-minBoundaryPx / max(0.95 * guiScale, 0.75)) * snapFlash * plateRegion * endTaper;
        vec3 seamTint = mix(mix(cCyan, cIndigo, 0.28), cGoldWarm, harmonicMix * 0.62);
        vec3 seamVoid = seamTint * (primaryEdge * 0.74 + outerBevelEdge * 0.56)
                      + cIceWhite * (primaryEdge * 0.42 + snapLine * 1.18);
        // 蓝图/Ø-01 域内仅保留 0.85px 剖面实线与低亮度辅助虚线，避免出现宽白线
        float bpDash = 0.55 + 0.45 * smoothstep(0.0, 0.35, sin(bestCutT * 52.0));
        float bpThinLine = exp(-abs(minBoundaryPx - gapHalfW * 0.98) / max(0.42 * guiScale, 0.38))
                         * max(seamGlow, splitMix) * plateRegion * endTaper * bpDash;
        vec3 seamBp = cPorcelain * (bpThinLine * 0.62 + snapLine * 0.95);
        addGlow += mix(seamVoid, seamBp, inBp);
    }

    // ===================== 2. SE 3「因果坍缩」2.5：暗色离焦描边、过去帧回望、3 层凹陷镜廊与钟表纵瞳 =====================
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
        float halfLenPx = max(wp.z * rPx, 42.0 * guiScale);
        float halfWidPx = max(wt.y * rPx, 20.0 * guiScale);
        float ang = wt.x;
        float portalFlare = stSaturate(wt.z);
        float revClose = stSaturate(wt.w);

        float isWinPrimary = (abs(float(i) - ResExtraMeta.z) < 0.25) ? 1.0 : 0.0;
        float winFocusMul = mix(1.0, (isWinPrimary > 0.5) ? 1.24 : 0.36, focusBlend);

        vec2 lp = abRot2(-ang) * (pPx - wcPx);
        float uX = lp.x / halfLenPx;
        float absUX = abs(uX);
        if (absUX < 1.68 && abs(lp.y) < halfWidPx * 4.2) {
            float openMul = (1.0 + 0.14 * portalFlare) * smoothstep(0.0, 0.85, w);
            float triSaw = (abs(fract(uX * 3.0 + 0.25 + float(i) * 0.37) - 0.5) - 0.25) * 2.0;
            float jag = triSaw * (0.75 * guiScale) * (1.0 - absUX * 0.88);
            float diamondProfile = pow(stSaturate(1.0 - absUX), 1.05);
            float localHalfW = halfWidPx * diamondProfile * openMul;
            float signedSlit = abs(lp.y - jag) - localHalfW;

            // 外沿暗色离焦描边（Dark Rim Separation），用于将时空裂隙与较亮吸积盘背景分离
            float outerDarkRim = (1.0 - smoothstep(0.0, 5.8 * guiScale, max(signedSlit, 0.0)))
                               * smoothstep(-1.0 * guiScale, 0.4 * guiScale, signedSlit)
                               * step(absUX, 1.08) * w * screenFade * 0.72;
            if (outerDarkRim > 0.005) {
                vec3 darkSep = vec3(0.004, 0.004, 0.012);
                coverPremult = coverPremult * (1.0 - outerDarkRim) + darkSep * outerDarkRim;
                coverAlpha = stSaturate(coverAlpha + outerDarkRim * (1.0 - coverAlpha));
            }

            float insideWin = (1.0 - smoothstep(-0.80 * guiScale, 0.80 * guiScale, signedSlit)) * step(absUX, 1.00) * w * screenFade;
            float rimRazor = exp(-abs(signedSlit) / max(0.72 * guiScale, 0.60)) * step(absUX, 1.03) * w * screenFade;
            float rimHalo = exp(-abs(signedSlit) / max(3.6 * guiScale, 2.4)) * step(absUX, 1.14) * w * screenFade;
            float tipNeedle = exp(-abs(lp.y) / max(0.62 * guiScale, 0.50))
                            * smoothstep(0.78, 1.00, absUX)
                            * (1.0 - smoothstep(1.00, 1.44, absUX)) * w * screenFade;

            if (insideWin > 0.002) {
                float innerDepth = stSaturate(-signedSlit / max(localHalfW, 1.0));
                // 回望透视缩放：向黑洞暗核与光子环边界小幅拉远偏移，窗内同时显示过去暗核与金色光子弧
                vec2 bhUv = CausalCoordMeta.xy * invOut;
                vec2 zoomedUv = mix(texCoord, bhUv, 0.34) + vec2(-0.042, 0.028) * (1.0 - innerDepth * 0.30);
                vec2 parallaxShift = vec2(sin(timeSec * 0.85 + float(i)) * 3.0, -2.2) * guiScale * invOut;
                vec2 pastUv = clamp(zoomedUv + parallaxShift, vec2(0.004), vec2(0.996));
                vec3 pastRaw = textureLod(Sampler1, pastUv, 0.0).rgb;
                float pastLuma = dot(pastRaw, vec3(0.2126, 0.7152, 0.0722));
                // 四阶暗底反差：将中间灰压入午夜靛黑 #06091A，仅让过去帧高光丝带转为琥珀金色，避免窗口整体泛黄
                float pastTone = pow(stSaturate(pastLuma * 0.96), 1.48);
                vec3 deepIndigoPast = vec3(0.007, 0.009, 0.032);
                vec3 darkObsGold    = vec3(0.18, 0.10, 0.018);
                vec3 chronoTint = mix(deepIndigoPast, darkObsGold, smoothstep(0.04, 0.32, pastTone));
                chronoTint = mix(chronoTint, cGoldPure * 0.88, smoothstep(0.28, 0.72, pastTone));
                chronoTint = mix(chronoTint, cGoldHi * 0.95, smoothstep(0.70, 0.98, pastTone));
                vec3 pastGraded = mix(chronoTint, pastRaw * vec3(0.72, 0.50, 0.22), 0.22);

                // 3 层窄凹陷时空镜廊阶梯壁，控制亮度避免窗口底色偏浅黄
                float wall1 = exp(-abs(innerDepth - 0.13) * 42.0) * 0.42;
                float wall2 = exp(-abs(innerDepth - 0.31) * 46.0) * 0.25;
                float wall3 = exp(-abs(innerDepth - 0.50) * 52.0) * 0.15;
                float corridorWalls = wall1 + wall2 + wall3;
                float chronoScan = 0.92 + 0.08 * sin(lp.y * (1.8 / guiScale) - timeSec * 4.2);
                // 靠窗壁外沿压暗以区分 3D 凹陷深度，中心区域保持低遮挡
                pastGraded *= chronoScan * mix(0.36, 0.96, smoothstep(0.0, 0.26, innerDepth));
                pastGraded += mix(cGoldPure, cCyan, 0.18 + 0.30 * portalFlare) * corridorWalls;

                // 中心 12/60 刻度逆旋金色钟表刻度仪与垂直金色纵瞳
                vec2 eyeP = vec2(lp.x, lp.y - jag);
                float dialRad = min(halfWidPx * 0.68, halfLenPx * 0.28);
                float eyeR = length(eyeP) / max(dialRad, 4.0);
                float eyeAng = stSafeAtan(eyeP.y, eyeP.x);
                float ticks12 = smoothstep(0.86, 0.988, cos(eyeAng * 12.0 - timeSec * 0.45));
                float ticks60 = smoothstep(0.84, 0.98, cos(eyeAng * 60.0 + timeSec * 0.25));
                float outerDial = exp(-abs(eyeR - 0.94) * 30.0) * (0.42 + 0.58 * ticks12);
                float innerDial = exp(-abs(eyeR - 0.62) * 34.0) * (0.32 + 0.52 * ticks60);
                float pupilSlit = exp(-abs(lp.x) / max(0.88 * guiScale, 0.72))
                                * exp(-abs(lp.y - jag) / max(halfWidPx * 0.62, 5.0));
                float pupilGlow = exp(-eyeR * eyeR * 8.5) * (0.14 + 0.22 * portalFlare);
                pastGraded += cGoldPure * (outerDial * 0.62 + innerDial * 0.44 + pupilGlow * 0.38)
                            + cGoldHi * (pupilSlit * 0.90 + outerDial * 0.18);

                vec3 pastBp = vec3(0.003, 0.005, 0.008)
                            + cPorcelain * stSaturate(pastTone * 0.36 + corridorWalls * 0.78 + outerDial * 0.85 + innerDial * 0.58 + pupilSlit * 0.84);
                vec3 winInterior = mix(pastGraded, pastBp, inBp);
                float winCoverA = stSaturate(insideWin * 0.98 * mix(1.0, (isWinPrimary > 0.5) ? 1.0 : 0.34, focusBlend));
                coverPremult = coverPremult * (1.0 - winCoverA) + winInterior * winCoverA;
                coverAlpha = stSaturate(coverAlpha + winCoverA * (1.0 - coverAlpha));
            }

            // 亮金边框、尖端与低亮度双层金色剑门法阵环（控制亮度避免泛白）
            vec3 rimColVoid = mix(mix(cGoldWarm, cCyan, 0.18 + 0.34 * portalFlare), cGoldHi, revClose * 0.72);
            vec3 winRimVoid = rimColVoid * (rimRazor * (1.05 + 0.36 * portalFlare) + rimHalo * (0.14 + 0.16 * portalFlare) + tipNeedle * 0.95)
                            + cGoldHi * (rimRazor * (0.35 + 0.25 * portalFlare) + tipNeedle * 0.42);
            if (portalFlare > 0.02) {
                float pDist = length(pPx - wcPx);
                float pAng = stSafeAtan(pPx.y - wcPx.y, pPx.x - wcPx.x);
                float gateR1 = halfLenPx * (0.68 + 0.34 * (1.0 - portalFlare));
                float gateR2 = halfLenPx * (0.48 + 0.20 * (1.0 - portalFlare));
                float gateTicks = 0.58 + 0.42 * smoothstep(0.75, 0.97, cos(pAng * 12.0 + timeSec * 1.8));
                float gateRing1 = exp(-abs(pDist - gateR1) / max(0.82 * guiScale, 0.68)) * portalFlare * w * screenFade * gateTicks;
                float gateRing2 = exp(-abs(pDist - gateR2) / max(0.68 * guiScale, 0.55)) * portalFlare * w * screenFade * 0.58;
                winRimVoid += mix(cCyan, cGoldWarm, 0.58) * (gateRing1 * 0.68 + gateRing2 * 0.52);
            }
            vec3 winRimBp = cPorcelain * ((rimRazor * 0.92 + rimHalo * 0.10 + tipNeedle * 0.85 + portalFlare * 0.25 * rimRazor) * winFocusMul);
            addGlow += mix(winRimVoid, winRimBp, inBp);
        }
    }

    // ===================== 3. SE 6「虚无权域」2.5：纯黑墨底、降噪主轮廓、3D 球面经纬网与 Ø 日蚀准星 =====================
    float zMix = stSaturate(VoidZonePx.w) * fieldVis;
    if (zMix > 0.003 && VoidZonePx.z > 2.0) {
        vec2 zRel = pPx - VoidZonePx.xy;
        float zDist = length(zRel);
        float zRad = VoidZonePx.z;
        float zAng = stSafeAtan(zRel.y, zRel.x);
        float zPulse = stSaturate(ResExtraMeta.y);

        if (inZone > 0.004) {
            // 3a. 平滑降噪大结构轮廓（过滤吸积盘高频细白横条，保留黑底与主线稿）
            vec2 stStruct = evalBlueprintStructure(texCoord, invOut, guiScale);
            float bgLuma = stStruct.x;
            float contour = stStruct.y;

            // 3b. 3D 球面投影经纬测地弧网
            vec2 spXY = zRel / max(zRad, 1.0);
            float spR2 = dot(spXY, spXY);
            float spZ = sqrt(max(1.0 - min(spR2, 0.999), 0.001));
            vec3 spN = vec3(spXY.x, spXY.y, spZ);
            float yawS = timeSec * 0.14;
            float pitchS = 0.42;
            vec2 rotXZ = abRot2(yawS) * vec2(spN.x, spN.z);
            vec3 spR1 = vec3(rotXZ.x, spN.y, rotXZ.y);
            vec2 rotYZ = abRot2(pitchS) * vec2(spR1.y, spR1.z);
            vec3 spRot = vec3(spR1.x, rotYZ.x, rotYZ.y);

            float lon = stSafeAtan(spRot.x, spRot.z);
            float lat = asin(clamp(spRot.y, -0.999, 0.999));
            float lonStep = ST_TAU / 12.0;
            float latStep = ST_PI / 8.0;
            float lonDist = abs(fract(lon / lonStep + 0.5) - 0.5) * lonStep * max(cos(lat), 0.18);
            float latDist = abs(fract(lat / latStep + 0.5) - 0.5) * latStep;
            float pxPerRad = zRad * max(spZ, 0.22);
            float geoLon = exp(-(lonDist * pxPerRad) / max(0.58 * guiScale, 0.50));
            float geoLat = exp(-(latDist * pxPerRad) / max(0.58 * guiScale, 0.50));
            // 仅在大纬度、赤道与外缘提高弧网亮度，避免中心区域过于杂乱
            float geodesicNet = stSaturate(max(geoLon, geoLat)) * (0.16 + 0.28 * (1.0 - spZ));

            // 球心细线逆旋 Ø 日蚀准星（半径 0.18R）
            float sealR = zRad * 0.18;
            float sealRing = exp(-abs(zDist - sealR) / max(0.58 * guiScale, 0.50));
            float sealOuterTicks = smoothstep(0.90, 0.99, cos(zAng * 24.0 + timeSec * 0.20))
                                 * exp(-abs(zDist - sealR * 1.24) / max(0.90 * guiScale, 0.70)) * 0.35;
            float slashD = abs(zRel.x * 0.7071 - zRel.y * 0.7071);
            float sealSlash = exp(-slashD / max(0.56 * guiScale, 0.48)) * (1.0 - smoothstep(sealR * 1.18, sealR * 1.38, zDist));
            float centerCross = (exp(-abs(zRel.x) / max(0.48 * guiScale, 0.42)) * smoothstep(sealR * 0.72, 0.0, abs(zRel.y))
                               + exp(-abs(zRel.y) / max(0.48 * guiScale, 0.42)) * smoothstep(sealR * 0.72, 0.0, abs(zRel.x))) * 0.28;
            float phiSeal = stSaturate(sealRing * 0.58 + sealSlash * 0.64 + sealOuterTicks + centerCross);

            // 纯黑图纸底色：75%+ #020306 黑底，主轮廓为高对比亮白，抑制高频白块
            float draftedLuma = pow(stSaturate(bgLuma), 2.15) * 0.16 + contour * 0.54;
            float bpExtraDiag = 0.0;
            if (globalBp > 0.25) {
                float dStep = max(20.0 * guiScale, 16.0);
                float dCoord = abs(fract((zRel.x + zRel.y) / dStep + 0.5) - 0.5) * dStep;
                bpExtraDiag = exp(-dCoord / max(0.48 * guiScale, 0.42)) * 0.11 * globalBp;
                draftedLuma = stSaturate(draftedLuma * 0.86 + contour * 0.22);
            }
            float domeFresnel = pow(stSaturate(1.0 - spZ), 3.2) * 0.20;

            vec3 blueprintDraft = vec3(0.002, 0.003, 0.005)
                                + cPorcelain * stSaturate(draftedLuma + phiSeal * 0.48 + domeFresnel + bpExtraDiag)
                                + cSilver * stSaturate(geodesicNet * 0.88);
            float pA = stSaturate(inZone * 0.96);
            // 球壳覆盖时收敛球内此前累加的多余杂光，保持域内测绘线条清晰
            addGlow *= (1.0 - pA * 0.32);
            coverPremult = coverPremult * (1.0 - pA) + blueprintDraft * pA;
            coverAlpha = stSaturate(coverAlpha + pA * (1.0 - coverAlpha));
        }

        // 3c. 维度降维边界环（72/12 旋转罗盘刻度、1px 瓷白主环、4 方位游标弧与窄反相切口）
        float innerTickBand = smoothstep(zRad - 6.8 * guiScale, zRad - 4.2 * guiScale, zDist)
                            * (1.0 - smoothstep(zRad - 1.2 * guiScale, zRad + 0.4 * guiScale, zDist));
        float tickFine = smoothstep(0.90, 0.992, cos(zAng * 72.0 - timeSec * 0.32));
        float tickMajor = smoothstep(0.95, 0.997, cos(zAng * 12.0 - timeSec * 0.32));
        float ticks = innerTickBand * (tickFine * 0.32 + tickMajor * 0.78) * zMix * screenFade;

        float arcQuad = smoothstep(0.96, 0.996, cos(zAng * 4.0 + timeSec * 0.22));
        float outerCursorArc = exp(-abs(zDist - (zRad + 4.4 * guiScale)) / max(0.66 * guiScale, 0.54))
                             * (0.26 + 0.74 * arcQuad) * zMix * screenFade;
        float notchMask = smoothstep(0.93, 0.996, sin(zAng * 5.0 - timeSec * 0.9)) * exp(-abs(zDist - zRad) / max(1.8 * guiScale, 1.3));
        float rimBoost = 0.88 + 0.32 * zPulse;
        vec3 outerShearTint = mix(cPorcelain, mix(cCyan, cIndigo, 0.36), (1.0 - globalBp) * 0.46);
        addGlow += cPorcelain * (zoneRim * rimBoost + ticks * 0.82 + notchMask * 0.38) * screenFade
                 + outerShearTint * (outerCursorArc * 0.68);
    }

    // ===================== 4. 隐藏联动特效：「六律共鸣 · 终焉法典（HARMONIC // 6/6）」黑曜金色星仪环 =====================
    if (harmonicMix > 0.004) {
        vec2 hRel = pPx - CausalCoordMeta.xy;
        float hR = length(hRel);
        float hAng = stSafeAtan(hRel.y, hRel.x);
        // 外移至 1.15R..1.25R 暗区过渡带，避开光子环亮区泛白，保持暗曜金色对比
        float astR1 = rPx * 1.15;
        float astR2 = rPx * 1.25;
        float astMid = (astR1 + astR2) * 0.5;

        if (hR > rPx * 1.00 && hR < rPx * 1.38) {
            float harmEnv = harmonicMix * fieldVis * screenFade;
            float rot1 = timeSec * 0.12;
            float rot2 = -timeSec * 0.08;

            // 低不透明度暗曜暗金底带，压低局部背后亮吸积盘以保持金色刻度可读
            float bandSoft = smoothstep(astR1 - 2.5 * guiScale, astR1 + 1.5 * guiScale, hR)
                           * (1.0 - smoothstep(astR2 - 1.5 * guiScale, astR2 + 2.5 * guiScale, hR));
            float darkBandA = bandSoft * 0.46 * harmEnv * (1.0 - inBp * 0.35);
            if (darkBandA > 0.004) {
                vec3 obsGoldBase = mix(vec3(0.018, 0.012, 0.004), vec3(0.004, 0.006, 0.009), inBp);
                coverPremult = coverPremult * (1.0 - darkBandA) + obsGoldBase * darkBandA;
                coverAlpha = stSaturate(coverAlpha + darkBandA * (1.0 - coverAlpha));
            }

            float ring1 = exp(-abs(hR - astR1) / max(0.68 * guiScale, 0.55));
            float ring2 = exp(-abs(hR - astR2) / max(0.58 * guiScale, 0.48));
            // 十二分与六分星象弧段周期留白
            float arcGap1 = 0.38 + 0.62 * smoothstep(-0.18, 0.62, cos((hAng - rot1) * 6.0));
            float arcGap2 = 0.28 + 0.72 * smoothstep(-0.15, 0.68, cos((hAng - rot2) * 6.0 + 0.5236));

            // 72 分度天文刻度与 12 主星位粗刻度
            float bandMask = smoothstep(astR1 - 0.5 * guiScale, astR1 + 2.0 * guiScale, hR)
                           * (1.0 - smoothstep(astR2 - 2.0 * guiScale, astR2 + 0.5 * guiScale, hR));
            float fineTicks = smoothstep(0.92, 0.994, cos((hAng - rot1) * 72.0)) * bandMask * 0.46;
            float majorTicks = smoothstep(0.96, 0.997, cos((hAng - rot1) * 12.0)) * bandMask * 0.75;

            // 6 枚等分双层旋转金色法则星印节点
            float sectorAng = mod(hAng - rot1 + ST_PI / 6.0, ST_TAU / 6.0) - ST_PI / 6.0;
            vec2 nodeLocal = vec2(hR - astMid, sectorAng * astMid);
            float nodeOuter = exp(-abs(abs(nodeLocal.x) + abs(nodeLocal.y) - 6.8 * guiScale) / max(0.66 * guiScale, 0.52));
            vec2 nodeRot = abRot2(0.7854) * nodeLocal;
            float nodeInner = exp(-abs(abs(nodeRot.x) + abs(nodeRot.y) - 4.2 * guiScale) / max(0.58 * guiScale, 0.48));
            float nodeCore = exp(-dot(nodeLocal, nodeLocal) / max(3.0 * 3.0 * guiScale * guiScale, 7.0));
            float nodeRay = exp(-abs(nodeLocal.y) / max(0.52 * guiScale, 0.44)) * exp(-abs(nodeLocal.x) / max(13.5 * guiScale, 9.0)) * 0.62;

            // 闭合六边形金色弦线（窄线宽）
            float hexCos = max(cos(sectorAng), 0.2);
            float hexChordR = (astR1 * 0.99) * 0.8660254 / hexCos;
            float hexChord = exp(-abs(hR - hexChordR) / max(0.50 * guiScale, 0.44)) * 0.34;

            vec3 harmVoid = cGoldPure * ((ring1 * arcGap1 * 0.88 + ring2 * arcGap2 * 0.68 + fineTicks + majorTicks * 0.85 + hexChord + nodeOuter * 0.98 + nodeInner * 0.72) * harmEnv)
                          + cGoldHi * ((nodeCore * 0.92 + nodeRay * 0.72 + nodeOuter * 0.24) * harmEnv);
            vec3 harmBp   = cPorcelain * ((ring1 * arcGap1 * 0.65 + ring2 * arcGap2 * 0.48 + fineTicks * 0.85 + majorTicks * 0.75 + hexChord + nodeOuter * 0.88 + nodeInner * 0.65 + nodeCore * 0.82) * harmEnv);
            addGlow += mix(harmVoid, harmBp, inBp);
        }
    }

    vec3 tonedGlow = (addGlow / (vec3(1.0) + addGlow * 0.42)) * masterAlpha;
    vec3 premult = coverPremult * masterAlpha + tonedGlow + vec3(bn * (0.0025 * masterAlpha * masterAlpha));
    float outA = stSaturate(coverAlpha * masterAlpha);

    fragColor = vec4(stSanitize(max(premult, vec3(0.0))), outA);
}
