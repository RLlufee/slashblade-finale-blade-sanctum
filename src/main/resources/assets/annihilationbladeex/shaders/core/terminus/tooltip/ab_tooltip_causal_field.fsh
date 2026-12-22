#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_tooltip_lib.glsl>

// =================================================================================================
// 湮灭之刃交互式黑洞碎镜 Tooltip终端 · Pass Z1.5（全分辨率持久化空间因果干涉场 · 精修版 · 预乘 Alpha）
//   - 位于 Z1 黑洞合成 + 3D 刀体之后、Z2A/Z2B 万花筒碎镜与文字之前（绝不糊字、绝不压字）；
//   - 严格零活动 FBO 自采样（读取 Z1 合成后 screenCopy，绘后立即刷新供 280+ 水晶碎镜真实折射）；
//   - 四大核心视觉奇观（严守四阶 HDR 暗底压阵与双色域宪法：冷靛虚空域 vs 100% 纯黑瓷白蓝图 CAD）：
//       1) 持久断空断口（16 段丝滑二次贝塞尔）：手术刀级极锐漆黑深渊切缝 + 纤细不对称冰青锋刃 + 起止锚点；
//       2) 裂界 → 断空（弯折弧刃）：16 段丝滑引力偏折主弧 + 弯峰四芒切伦科夫剪切锋芒 + 蓝图原直轨虚线对照；
//       3) 断空 → 裂界（吸附涡眼）：吞光黑核真实吸没旧断口 + 4 臂神威暗流 + 贴合旧断口收拢汇入涡心的纤细导流丝；
//       4) 归墟回响（黑金日晷偏折镜）：环抱光子环外缘护心的精密逆旋因果黑金双六芒刻度盘 + 拉链逆向合缝金锋。
// =================================================================================================

uniform sampler2D Sampler0; // Z1 合成后原生 1:1 画面快照（screenCopy）
uniform sampler2D Sampler1; // 64x64 蓝噪声

uniform vec2 OutSize;
uniform vec4 CausalCoordMeta; // xy=黑洞视界中心物理像素(GL Y-up), zw=clusterRadius 在物理像素下的 (rx, ry)
uniform vec4 CausalStyleMeta; // x=timeSec, y=bpMix(0..1), z=bpScanEdge(0..1), w=guiScale
uniform vec4 CausalGlobal;    // x=activeCutCount, y=activeVortexCount, z=fieldVisAlpha(0..1), w=masterAlpha(0..1)
uniform vec4 EchoMeta;        // x=echoFieldMix(0..1), y=echoProgress(0..1), zw=echoOriginNorm(nx, ny)
uniform vec4 FocusCausalMeta; // x=focusedCutSlot(-1..3), y=focusedVortexSlot(-1..2), z=focusBlend(0..1), w=linkedMaskBits

uniform vec4 CutEnd0;
uniform vec4 CutEnd1;
uniform vec4 CutEnd2;
uniform vec4 CutEnd3;
uniform vec4 CutCtrl0; // xy=ctrlNorm, z=bendStrength(0..1), w=weight(0..1)
uniform vec4 CutCtrl1;
uniform vec4 CutCtrl2;
uniform vec4 CutCtrl3;
uniform vec4 CutTag0;  // x=capturedSmooth(0..1), y=orderNorm(0.45..1), z=reverseCloseMix(0..1), w=bendT(0.2..0.8)
uniform vec4 CutTag1;
uniform vec4 CutTag2;
uniform vec4 CutTag3;

uniform vec4 VortexPos0; // xy=centerNorm, z=radiusNorm, w=weight(0..1)
uniform vec4 VortexPos1;
uniform vec4 VortexPos2;
uniform vec4 VortexTag0; // xy=guideDirNorm, z=anchoredSmooth(0..1), w=spinSign*(1.0 + slicePulse)
uniform vec4 VortexTag1;
uniform vec4 VortexTag2;
uniform vec4 VoidZonePx; // xy=局部虚无权域球壳中心物理像素(GL Y-up), z=半径像素, w=zoneMix(0..1)

in vec2 texCoord;
out vec4 fragColor;

vec4 getCutEnd(int idx) {
    if (idx == 0) return CutEnd0;
    if (idx == 1) return CutEnd1;
    if (idx == 2) return CutEnd2;
    return CutEnd3;
}

vec4 getCutCtrl(int idx) {
    if (idx == 0) return CutCtrl0;
    if (idx == 1) return CutCtrl1;
    if (idx == 2) return CutCtrl2;
    return CutCtrl3;
}

vec4 getCutTag(int idx) {
    if (idx == 0) return CutTag0;
    if (idx == 1) return CutTag1;
    if (idx == 2) return CutTag2;
    return CutTag3;
}

vec4 getVortexPos(int idx) {
    if (idx == 0) return VortexPos0;
    if (idx == 1) return VortexPos1;
    return VortexPos2;
}

vec4 getVortexTag(int idx) {
    if (idx == 0) return VortexTag0;
    if (idx == 1) return VortexTag1;
    return VortexTag2;
}

vec2 normToPx(vec2 n) {
    return CausalCoordMeta.xy + n * CausalCoordMeta.zw;
}

vec2 evalQuadPt(vec2 p0, vec2 pc, vec2 p1, float t) {
    float omt = 1.0 - t;
    return (omt * omt) * p0 + (2.0 * omt * t) * pc + (t * t) * p1;
}

vec2 evalQuadTan(vec2 p0, vec2 pc, vec2 p1, float t) {
    vec2 v = 2.0 * (1.0 - t) * (pc - p0) + 2.0 * t * (p1 - pc);
    return normalize(v + vec2(1.0e-5, 0.0));
}

// 与 Java TerminusCausalField.CutScar.projectPoint 严格同构的 16 段二次贝塞尔解析测距（零多边形折角！）
vec3 evalQuadBezierDistPx(vec2 p, vec2 p0, vec2 pc, vec2 p1) {
    float minD2 = 1.0e12;
    float bestT = 0.5;
    float bestSide = 1.0;
    vec2 prev = p0;
    for (int s = 1; s <= 16; s++) {
        float u1 = float(s) * 0.0625;
        vec2 cur = evalQuadPt(p0, pc, p1, u1);
        vec2 ba = cur - prev;
        vec2 pa = p - prev;
        float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-4), 0.0, 1.0);
        vec2 diff = pa - ba * h;
        float d2 = dot(diff, diff);
        if (d2 < minD2) {
            minD2 = d2;
            float u0 = float(s - 1) * 0.0625;
            bestT = u0 + (u1 - u0) * h;
            bestSide = (ba.x * pa.y - ba.y * pa.x) >= 0.0 ? 1.0 : -1.0;
        }
        prev = cur;
    }
    return vec3(sqrt(minD2), bestT, bestSide);
}

// 100% GLSL 150 安全的位掩码检查（无整数位运算跨驱动兼容隐患）
float testLinkedBit(float maskVal, int bitIndex) {
    float p2 = exp2(float(bitIndex));
    return step(0.5, mod(floor((maskVal + 0.25) / p2), 2.0));
}

void main() {
    float masterAlpha = stSaturate(CausalGlobal.w);
    float fieldVis = stSaturate(CausalGlobal.z);
    float echoMix = stSaturate(EchoMeta.x) * fieldVis;
    if (masterAlpha <= 0.002 || fieldVis <= 0.002) {
        fragColor = vec4(0.0);
        return;
    }

    vec2 safeSize = max(OutSize, vec2(2.0));
    vec2 invOut = 1.0 / safeSize;
    vec2 pPx = texCoord * safeSize;
    float timeSec = CausalStyleMeta.x;
    float guiScale = max(CausalStyleMeta.w, 1.0);
    float rPx = max(min(CausalCoordMeta.z, CausalCoordMeta.w), 32.0);

    // 统一在分支外采样蓝噪声，严守 OpenGL 3.2 Core 纪律
    float bn = textureLod(Sampler1, pPx / 64.0, 0.0).r - 0.5;

    // 蓝图扫描波 + 局部虚无权域球壳覆写（球壳内断口/涡眼转纯黑白 CAD，域外保留全彩！）
    vec2 bpWave = abEvalBlueprintWave(texCoord.x, CausalStyleMeta.y, CausalStyleMeta.z, timeSec, texCoord.y);
    vec2 vzMask = abEvalVoidZoneMask(pPx, VoidZonePx, guiScale, timeSec);
    float inBp = max(bpWave.x, vzMask.x);

    // 冷冽主战色板 & 因果黑金 & 极简蓝图瓷白
    vec3 cCyan      = vec3(0.18, 0.90, 1.00);
    vec3 cIceWhite  = vec3(0.95, 0.99, 1.00);
    vec3 cStarBlue  = vec3(0.16, 0.48, 1.00);
    vec3 cIndigo    = vec3(0.46, 0.22, 1.00);
    vec3 cMag       = vec3(0.94, 0.24, 0.82);
    vec3 cGold      = vec3(0.96, 0.74, 0.34);
    vec3 cGoldHi    = vec3(1.00, 0.93, 0.74);
    vec3 cPorcelain = vec3(0.96, 0.99, 1.00);
    vec3 cVoidCore  = mix(vec3(0.004, 0.003, 0.014), vec3(0.002, 0.003, 0.005), inBp);

    float edgeMargin = min(min(texCoord.x, 1.0 - texCoord.x), min(texCoord.y, 1.0 - texCoord.y));
    float screenFade = smoothstep(0.004, 0.036, edgeMargin);

    // 预先计算全部活跃涡眼对旧断口的吞没遮罩（让“断空 → 裂界”的旧断口真实沉入涡眼漆黑奇点核，而非直压在黑核上！）
    int vortexCount = clamp(int(CausalGlobal.y + 0.5), 0, 3);
    float vortexSwallowCutMask = 1.0;
    for (int vi = 0; vi < 3; vi++) {
        if (vi >= vortexCount) {
            break;
        }
        vec4 vp = getVortexPos(vi);
        vec4 vt = getVortexTag(vi);
        float vw = stSaturate(vp.w) * fieldVis;
        float anch = stSaturate(vt.z);
        if (vw > 0.005 && anch > 0.05) {
            vec2 vc = normToPx(vp.xy);
            float rad = max(vp.z * rPx, 24.0 * guiScale);
            float rn = length(pPx - vc) / rad;
            // 在吸附涡眼核心内部平滑压暗吞没旧断口（仅保留外侧断口与卷入导流丝）
            float hole = smoothstep(0.18, 0.46, rn);
            vortexSwallowCutMask *= mix(1.0, hole, vw * anch);
        }
    }

    vec3 coverPremult = vec3(0.0);
    float coverAlpha = 0.0;
    vec3 addGlow = vec3(0.0);

    // ===================== 1. 持久断空断口（手术刀级极锐切缝 + 16 段丝滑弯弧 + 起止锚点 + 弯峰四芒剪切锋） =====================
    int cutCount = clamp(int(CausalGlobal.x + 0.5), 0, 4);
    float focusBlend = stSaturate(FocusCausalMeta.z) * bpWave.x;
    float cutCrossAccum = 0.0;
    for (int i = 0; i < 4; i++) {
        if (i >= cutCount) {
            break;
        }
        vec4 cEnd = getCutEnd(i);
        vec4 cCtrl = getCutCtrl(i);
        vec4 cTag = getCutTag(i);
        float w = stSaturate(cCtrl.w) * fieldVis;
        if (w <= 0.003) {
            continue;
        }
        float isCutPrimary = (abs(float(i) - FocusCausalMeta.x) < 0.25) ? 1.0 : 0.0;
        float isCutLinked = testLinkedBit(FocusCausalMeta.w, i);
        float cutFocusMul = mix(1.0, (isCutLinked > 0.5) ? (1.16 + 0.22 * isCutPrimary) : 0.24, focusBlend);
        float bendStr = stSaturate(cCtrl.z);
        float capturedW = stSaturate(cTag.x);
        float orderNorm = clamp(cTag.y, 0.42, 1.0);
        float revClose = stSaturate(cTag.z);
        float bendT = clamp(cTag.w, 0.18, 0.82);

        vec2 p0 = normToPx(cEnd.xy);
        vec2 p1 = normToPx(cEnd.zw);
        vec2 pc = normToPx(cCtrl.xy);

        vec3 proj = evalQuadBezierDistPx(pPx, p0, pc, p1);
        float distPx = proj.x;
        float t = proj.y;
        float side = proj.z;

        // 合缝/展开时两端向中央锋利拉链收拢
        float spanHalf = mix(0.05, 0.50, smoothstep(0.0, 0.88, w));
        float distFromCenterT = abs(t - 0.5);
        float spanMask = 1.0 - smoothstep(spanHalf - 0.05, spanHalf + 0.02, distFromCenterT);
        float tipTaper = smoothstep(0.0, 0.12, t) * (1.0 - smoothstep(0.88, 1.0, t));
        // 若该断口已被涡眼吸附，其穿越吸附涡核的区段被涡眼吞没收暗
        float localSwallow = mix(1.0, vortexSwallowCutMask, capturedW);
        float cutEnv = spanMask * w * screenFade * localSwallow;

        // 手术刀级收细宽度：告别粗白荧光棒，还原凌厉空间刀锋！
        float razorW = max(0.54, (0.58 + 0.16 * orderNorm) * guiScale);
        float seamCoreW = max(0.95, (1.22 + 0.24 * bendStr) * guiScale) * mix(0.45, 1.0, tipTaper);
        float haloW = max(2.8, (4.0 + 1.6 * bendStr) * guiScale);

        // 事件视界黑心内部进一步收敛辉光，保留漆黑深渊的高级留白负空间
        float bhDistNorm = length(pPx - CausalCoordMeta.xy) / rPx;
        float bhCoreCalm = mix(0.56, 1.0, smoothstep(0.28, 0.62, bhDistNorm));

        float abyssMask = (1.0 - smoothstep(seamCoreW * 0.40, seamCoreW * 1.15, distPx)) * cutEnv * tipTaper;
        float cutCoverFocusMul = mix(1.0, (isCutLinked > 0.5) ? 1.0 : 0.22, focusBlend);
        float localCoverA = stSaturate(abyssMask * mix(0.84, 0.92, orderNorm) * cutCoverFocusMul);
        coverPremult = coverPremult * (1.0 - localCoverA) + cVoidCore * localCoverA;
        coverAlpha = stSaturate(coverAlpha + localCoverA * (1.0 - coverAlpha));

        float ridgePx = abs(distPx - seamCoreW * 0.74);
        float primaryEdge = exp(-(ridgePx * ridgePx) / max(2.0 * razorW * razorW, 0.30)) * cutEnv;
        float outerHalo = exp(-distPx / haloW) * cutEnv * (0.16 + 0.12 * orderNorm) * bhCoreCalm;
        float centerKnife = exp(-distPx / max(0.55 * guiScale, 0.50)) * cutEnv * tipTaper * 0.42;

        float zipSpark = 0.0;
        if (w < 0.96) {
            float zipDist = abs(distFromCenterT - spanHalf);
            zipSpark = exp(-zipDist * 30.0) * exp(-distPx / max(2.8 * guiScale, 1.8)) * (1.0 - w) * smoothstep(0.02, 0.25, w);
        }

        float flowWave = 0.5 + 0.5 * sin(t * 26.0 - timeSec * 5.0);
        float flowBoost = capturedW * flowWave * 0.30;

        vec3 sideTint = (side > 0.0) ? mix(cCyan, cIceWhite, 0.34) : mix(cStarBlue, cCyan, 0.46);
        vec3 baseEdgeCol = mix(sideTint, mix(cIndigo, cCyan, 0.52), capturedW * 0.55);
        baseEdgeCol = mix(baseEdgeCol, mix(cGold, cGoldHi, 0.42), revClose * 0.90);
        vec3 haloTint = mix(mix(cStarBlue, cCyan, 0.52), cIndigo, capturedW * 0.60);
        haloTint = mix(haloTint, cGold, revClose * 0.86);

        float brightRank = mix(0.54, 0.96, orderNorm) * mix(0.86, 1.0, bhCoreCalm);
        vec3 cutVoidGlow = baseEdgeCol * (primaryEdge * (0.76 + flowBoost) * brightRank)
                         + mix(cIceWhite, cGoldHi, revClose) * (centerKnife * brightRank + zipSpark * 1.15)
                         + haloTint * (outerHalo * (0.58 + flowBoost * 0.40) * brightRank);

        // 1a. 起刀端（t=0）与收锋端（t=1）极精致方向锚点（锐利不臃肿）
        vec2 tanStart = evalQuadTan(p0, pc, p1, 0.02);
        vec2 normStart = vec2(-tanStart.y, tanStart.x);
        vec2 relS = pPx - p0;
        float diamondStart = (abs(dot(relS, tanStart)) * 0.68 + abs(dot(relS, normStart)) * 1.55) / max(4.2 * guiScale, 2.5);
        float startAnchor = exp(-diamondStart * 4.4) * smoothstep(0.35, 0.95, w) * fieldVis * screenFade;
        vec2 tanEnd = evalQuadTan(p0, pc, p1, 0.98);
        vec2 normEnd = vec2(-tanEnd.y, tanEnd.x);
        vec2 relE = pPx - p1;
        float endNeedle = exp(-abs(dot(relE, normEnd)) / max(0.75 * guiScale, 0.65))
                        * exp(-abs(dot(relE, tanEnd)) / max(7.0 * guiScale, 4.2))
                        * smoothstep(0.35, 0.95, w) * fieldVis * screenFade;
        cutVoidGlow += mix(cIceWhite, cGoldHi, revClose) * (startAnchor * 0.58 * brightRank + endNeedle * 0.42 * brightRank);

        // 1b. 「裂界 → 断空」弯折峰点（t ≈ bendT）：废除呆板圆圈，升级为凌厉四芒切伦科夫剪切裂锋！
        if (bendStr > 0.08) {
            vec2 bendPt = evalQuadPt(p0, pc, p1, bendT);
            vec2 bendTan = evalQuadTan(p0, pc, p1, bendT);
            vec2 bendNorm = vec2(-bendTan.y, bendTan.x);
            vec2 relB = pPx - bendPt;
            float alongB = dot(relB, bendTan);
            float acrossB = dot(relB, bendNorm);
            float pulse = 0.84 + 0.16 * sin(timeSec * 4.6 + float(i) * 1.9);

            // 主切向炽白冰青针尖闪锋 + 垂直法向品红×电光蓝剪切撕裂刺芒 + 极锐中心钻石星核
            float tanSpike = exp(-abs(acrossB) / max(0.85 * guiScale, 0.70))
                           * exp(-abs(alongB) / max(32.0 * guiScale, 18.0)) * bendStr * w * screenFade;
            float normSpike = exp(-abs(alongB) / max(0.95 * guiScale, 0.75))
                            * exp(-abs(acrossB) / max(22.0 * guiScale, 12.0)) * bendStr * w * screenFade;
            float diag1 = exp(-abs(alongB * 0.707 + acrossB * 0.707) / max(0.75 * guiScale, 0.65))
                        * exp(-length(relB) / max(15.0 * guiScale, 9.0)) * bendStr * w * screenFade;
            float diag2 = exp(-abs(alongB * 0.707 - acrossB * 0.707) / max(0.75 * guiScale, 0.65))
                        * exp(-length(relB) / max(15.0 * guiScale, 9.0)) * bendStr * w * screenFade;
            float diamondCore = exp(-length(relB) / max(3.6 * guiScale, 2.2)) * bendStr * w * screenFade;

            cutVoidGlow += cIceWhite * ((diamondCore * 0.92 + tanSpike * 0.78) * pulse)
                         + mix(cMag, cCyan, 0.38) * ((normSpike * 0.82 + (diag1 + diag2) * 0.42) * pulse);
        }

        // 1c. 蓝图域 100% 纯黑白 CAD 测绘剖面线 + 起止十字准星 + 弯折原直轨虚线对照 + 聚焦分度游标
        if (inBp > 0.002) {
            float bpMain = stSaturate(primaryEdge * 0.96 + centerKnife * 0.55 + zipSpark * 0.95);
            float crossS = (exp(-abs(relS.x) / max(0.72 * guiScale, 0.65)) * smoothstep(6.0 * guiScale, 0.0, abs(relS.y))
                          + exp(-abs(relS.y) / max(0.72 * guiScale, 0.65)) * smoothstep(6.0 * guiScale, 0.0, abs(relS.x))) * w * screenFade;
            float bpRefDash = 0.0;
            if (bendStr > 0.08) {
                float dStraight = abSdSeg(pPx, p0, p1);
                float alongS = dot(pPx - p0, normalize(p1 - p0 + vec2(1.0e-4)));
                float dash = smoothstep(0.18, 0.56, sin(alongS / max(4.2 * guiScale, 2.5)));
                float dashGain = mix(0.46, 0.84, isCutLinked * focusBlend);
                bpRefDash = exp(-dStraight / max(0.68 * guiScale, 0.60)) * dash * dashGain * w * screenFade;
            }
            // 聚焦该断口时沿曲线点亮精密工程分度刻度与端标微环，无关断口平滑退暗
            float bpTicks = 0.0;
            if (isCutLinked > 0.5 && focusBlend > 0.02) {
                float tickPhase = abs(fract(t * 10.0) - 0.5);
                float tickLine = exp(-tickPhase * 34.0) * smoothstep(5.5 * guiScale, 1.0 * guiScale, distPx) * cutEnv;
                bpTicks = tickLine * (0.48 + 0.30 * isCutPrimary) * focusBlend;
            }
            vec3 cutBpGlow = cPorcelain * ((bpMain * 0.88 + crossS * 0.52 + bpRefDash + bpTicks) * cutFocusMul);
            cutVoidGlow = mix(cutVoidGlow, cutBpGlow, inBp);
        }

        addGlow += cutVoidGlow;
        cutCrossAccum += exp(-distPx / max(2.2 * guiScale, 1.4)) * cutEnv;
    }

    if (cutCrossAccum > 1.35) {
        float crossSpot = stSaturate((cutCrossAccum - 1.35) * 0.52);
        addGlow += mix(cIceWhite, cPorcelain, inBp) * (crossSpot * 0.28);
    }

    // ===================== 2. 持久裂界涡眼（最多 3 座：神威旋涡折射 + 吞光黑核 + 切伦科夫缘 + 贴身收拢导流丝） =====================
    for (int i = 0; i < 3; i++) {
        if (i >= vortexCount) {
            break;
        }
        vec4 vPos = getVortexPos(i);
        vec4 vTag = getVortexTag(i);
        float w = stSaturate(vPos.w) * fieldVis;
        if (w <= 0.003) {
            continue;
        }
        float isVortexPrimary = (abs(float(i) - FocusCausalMeta.y) < 0.25) ? 1.0 : 0.0;
        float isVortexLinked = testLinkedBit(FocusCausalMeta.w, 4 + i);
        float vortexFocusMul = mix(1.0, (isVortexLinked > 0.5) ? (1.18 + 0.24 * isVortexPrimary) : 0.24, focusBlend);

        vec2 vcPx = normToPx(vPos.xy);
        float radPx = max(vPos.z * rPx, 24.0 * guiScale);
        vec2 guideDir = normalize(vTag.xy + vec2(1.0e-4, 0.0));
        float anchoredW = stSaturate(vTag.z);
        float spinSign = vTag.w >= 0.0 ? 1.0 : -1.0;
        float slicePulse = stSaturate(abs(vTag.w) - 1.0);

        vec2 rel = pPx - vcPx;
        float r = length(rel);
        float rn = r / radPx;

        // 2a. 涡眼内部全分辨率对数螺旋微距折射 + 吞光奇点黑核
        if (rn < 1.55) {
            float warpEnv = exp(-(rn * rn) * 1.50) * w * screenFade;
            float swirlAng = spinSign * (3.15 * warpEnv) / (0.28 + rn);
            vec2 twisted = abRot2(swirlAng) * rel * mix(1.0, 0.66, warpEnv * 0.75);
            vec2 sampleUv = clamp((vcPx + twisted) * invOut, vec2(0.002), vec2(0.998));
            vec3 warpedBg = textureLod(Sampler0, sampleUv, 0.0).rgb;

            float coreDark = exp(-(rn * rn) * 15.0) * w * screenFade;
            float ang = stSafeAtan(rel.y, rel.x);
            float logSpiralPhase = ang * 4.0 * spinSign + log(max(rn, 0.04)) * 5.8 - timeSec * 3.6;
            float spiralArms = stSafePow(0.5 + 0.5 * sin(logSpiralPhase), 3.8) * smoothstep(0.16, 0.38, rn) * (1.0 - smoothstep(0.66, 1.35, rn)) * w * screenFade;
            float fineThreads = stSafePow(0.5 + 0.5 * sin(logSpiralPhase * 2.0 + 1.3), 5.2) * smoothstep(0.18, 0.42, rn) * (1.0 - smoothstep(0.52, 1.12, rn)) * w * screenFade;

            vec3 vortexBg = mix(warpedBg * (1.0 - coreDark * 0.95), cVoidCore, stSaturate(coreDark * 0.94 + inBp * warpEnv * 0.85));
            float vortexCoverFocusMul = mix(1.0, (isVortexLinked > 0.5) ? 1.0 : 0.24, focusBlend);
            float vCoverA = stSaturate((warpEnv * 0.70 + coreDark * 0.96) * (1.0 - inBp * 0.10) * vortexCoverFocusMul);
            coverPremult = coverPremult * (1.0 - vCoverA) + vortexBg * vCoverA;
            coverAlpha = stSaturate(coverAlpha + vCoverA * (1.0 - coverAlpha));

            float rimR = radPx * 0.30;
            float rimLine = exp(-abs(r - rimR) / max(1.10 * guiScale, 0.85)) * w * screenFade;
            float outerRim = exp(-abs(r - radPx * 0.70) / max(1.8 * guiScale, 1.1)) * (0.20 + 0.34 * slicePulse) * w * screenFade;
            float colorSweep = 0.5 + 0.5 * sin(ang * 2.0 - timeSec * 2.2 * spinSign);
            vec3 rimCol = mix(cMag, cCyan, colorSweep);

            vec3 vortexVoidGlow = cIndigo * (spiralArms * 0.56)
                                + mix(cCyan, cMag, 0.38) * (fineThreads * 0.48)
                                + rimCol * (rimLine * 0.88)
                                + cIceWhite * (rimLine * (0.28 + slicePulse * 0.78) + outerRim * slicePulse * 0.72)
                                + cCyan * (outerRim * 0.28);

            if (inBp > 0.002) {
                float bpSpiral = exp(-abs(sin(logSpiralPhase * 0.5)) * 20.0) * smoothstep(0.22, 0.34, rn) * (1.0 - smoothstep(0.70, 1.22, rn)) * w * screenFade;
                float bpRing1 = exp(-abs(r - rimR) / max(0.78 * guiScale, 0.65)) * w * screenFade;
                float bpRing2 = exp(-abs(r - radPx * 0.84) / max(0.70 * guiScale, 0.60)) * (0.42 + 0.34 * isVortexPrimary * focusBlend) * w * screenFade;
                float bpTicks = 0.0;
                if (isVortexLinked > 0.5 && focusBlend > 0.02) {
                    float tickRing = exp(-abs(r - radPx * 0.72) / max(3.2 * guiScale, 2.0));
                    float tickAng = smoothstep(0.92, 0.995, cos(ang * 24.0 - timeSec * 0.6));
                    bpTicks = tickRing * tickAng * 0.68 * focusBlend * w * screenFade;
                }
                vec3 vortexBpGlow = cPorcelain * ((bpSpiral * 0.56 + bpRing1 * 0.94 + bpRing2 + bpTicks) * vortexFocusMul);
                vortexVoidGlow = mix(vortexVoidGlow, vortexBpGlow, inBp);
            }
            addGlow += vortexVoidGlow;
        }

        // 2b. 「断空 → 裂界」吸附导流丝：严格收束在旧断口跨度内（1.55*radPx），由外侧极细冰青丝向涡心螺旋绞拧变紫品红吸入！
        if (anchoredW > 0.02 && rn < 1.85) {
            vec2 guideNorm = vec2(-guideDir.y, guideDir.x);
            float along = dot(rel, guideDir);
            float across = dot(rel, guideNorm);
            float absAlong = abs(along);
            float guideSpan = radPx * 1.52;
            if (absAlong < guideSpan && absAlong > radPx * 0.22) {
                float uAlong = clamp((absAlong - radPx * 0.22) / max(guideSpan - radPx * 0.22, 1.0), 0.0, 1.0);
                // 两端极细贴合旧断口，进入涡眼引力半径后被旋向狠狠拧弯并收紧进涡缘！
                float spiralBend = spinSign * pow(1.0 - uAlong, 2.2) * (15.5 * guiScale);
                float halfSep = (5.8 * guiScale) * sin(uAlong * ST_PI) * 0.88 + (1.2 * guiScale) * (1.0 - uAlong);
                float wave1 = sin(uAlong * 15.0 - timeSec * 5.6) * (1.1 * guiScale) * (1.0 - uAlong * 0.5);
                float dStrandA = abs(across - ( halfSep + spiralBend + wave1));
                float dStrandB = abs(across - (-halfSep + spiralBend - wave1));
                float dStrand = min(dStrandA, dStrandB);

                float endFade = smoothstep(0.0, 0.14, uAlong) * (1.0 - smoothstep(0.55, 1.0, uAlong));
                float pulseBead = 0.62 + 0.38 * stSafePow(0.5 + 0.5 * sin(uAlong * 20.0 + timeSec * 7.0), 3.0);
                float strandCore = exp(-dStrand / max(0.72 * guiScale, 0.62)) * endFade * anchoredW * w * screenFade;
                float strandHalo = exp(-dStrand / max(2.8 * guiScale, 1.8)) * endFade * anchoredW * w * screenFade;

                vec3 gradCol = mix(mix(cMag, cIndigo, 0.42), cCyan, smoothstep(0.06, 0.72, uAlong));
                vec3 guideVoidGlow = gradCol * (strandCore * 0.84 * pulseBead + strandHalo * 0.26)
                                   + cIceWhite * (strandCore * 0.28 * pulseBead);
                if (inBp > 0.002) {
                    float bpArrow = exp(-dStrand / max(0.68 * guiScale, 0.58)) * endFade * anchoredW * w * screenFade;
                    guideVoidGlow = mix(guideVoidGlow, cPorcelain * (bpArrow * 0.78 * vortexFocusMul), inBp);
                }
                addGlow += guideVoidGlow;
            }
        }
    }

    // ===================== 3. 「归墟回响」因果黑金日晷偏折镜（外扩至 0.84R 环抱光子环外缘，完美守住黑心负空间！） =====================
    if (echoMix > 0.004) {
        float echoProg = stSaturate(EchoMeta.y);
        vec2 echoCenter = normToPx(EchoMeta.zw);
        vec2 eRel = pPx - echoCenter;
        float eR = length(eRel);

        float sealRad = rPx * (0.84 + 0.04 * sin(echoProg * ST_PI));
        vec3 seal = abEvalCausalSeal(eRel, sealRad, -timeSec * 1.15 - echoProg * 4.0, 0.76 * guiScale);
        // 严格镂空中央黑心区（eR < 0.56*sealRad 柔和隐退），仅在光子环外缘展开精密腕表级逆旋黑金双六芒刻度环！
        float ringWindow = smoothstep(sealRad * 0.56, sealRad * 0.72, eR) * (1.0 - smoothstep(sealRad * 1.04, sealRad * 1.18, eR));
        float waveR = mix(rPx * 1.32, rPx * 0.50, echoProg);
        float timeWave = exp(-abs(eR - waveR) / max(1.8 * guiScale, 1.2)) * sin(echoProg * ST_PI);

        vec3 echoVoid = cGoldHi * (seal.x * 0.58 * ringWindow + timeWave * 0.62)
                      + cGold * (seal.y * 0.46 * ringWindow + seal.z * 0.26 * ringWindow + timeWave * 0.34);
        vec3 echoBp = cPorcelain * ((seal.x * 0.66 + seal.y * 0.42) * ringWindow + timeWave * 0.66);
        addGlow += mix(echoVoid, echoBp, inBp) * (echoMix * screenFade);
    }

    // 温和光学软压缩防止满载或叠亮区爆白，严守四阶 HDR 克制美学
    vec3 tonedGlow = (addGlow / (vec3(1.0) + addGlow * 0.48)) * masterAlpha;
    vec3 premult = coverPremult * masterAlpha + tonedGlow + vec3(bn * (0.003 * masterAlpha));
    float outA = stSaturate(coverAlpha * masterAlpha);

    fragColor = vec4(stSanitize(max(premult, vec3(0.0))), outA);
}
