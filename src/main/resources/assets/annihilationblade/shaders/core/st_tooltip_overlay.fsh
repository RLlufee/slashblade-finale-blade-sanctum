#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// 星穹引擎 Step 8.6（方案 B）：Pass 5 顶层瞬间光学叠加层（绘制于顶层文字与 Readout 胶囊之上）
//   - 仅在各法则最核心的 0.12~0.25s 爆发/停拍黄金窗口被激活（其余时间零 DrawCall）；
//   - 内置精确中心正文安全护罩（panelTextShield），严格保护文字阅读清晰度；
//   - 严守 Step 7.5 纯深空蓝青金白色板（0% 粉紫），杜绝大面积雾白糊屏。
// =================================================================================================

uniform sampler2D Sampler0; // 64×64 Void-and-Cluster 蓝噪声

uniform vec2 OutSize;       // 全屏物理像素尺寸 (fbW, fbH)
uniform vec4 OverlayMeta;   // x=lawType(1..5), y=lawProgress(0..1), z=overlayIntensity(0..1), w=guiScale
uniform vec4 LawOrigin;     // xy=法则原点全屏物理像素, zw=GL Y-up 特征方向
uniform vec4 PanelBox;      // xy=主面板中心物理像素, zw=主面板半宽高物理像素
uniform vec4 PodBox;        // xy=黑洞舱中心物理像素, z=黑洞舱半径物理像素, w=hasPod(0..1)
uniform vec4 OverlayExtra;  // x=lawSeed, y=timeSec, z=masterAlpha, w=reserved

in vec2 texCoord;
out vec4 fragColor;

// 圆角矩形距离场（用于精确标定主面板边缘与中心正文护罩）
float sdRoundedBox(vec2 p, vec2 halfExt, float r) {
    vec2 q = abs(p) - max(halfExt - vec2(r), vec2(1.0));
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

// 与 st_tooltip_curvature.fsh 逐字符同步的三虫洞随机外域三角阵坐标求解（保证 Pass 4 与 Pass 5 崩断星芒 0px 错位！）
vec2 computeCurvatureWormholeRaw(int k, float lawSeed, vec2 panelC, vec2 panelH, vec4 podBox, vec2 outSize, float guiScale, float rE) {
    vec3 hk = stHash33(vec3(float(k) * 19.7 + 3.1, lawSeed * 71.3 + 5.7, 11.9));
    float baseAng = lawSeed * ST_TAU + fract(lawSeed * 5.37) * 1.35;
    float angK = baseAng + float(k) * 2.0943951 + (hk.x - 0.5) * 0.52;
    vec2 u = vec2(cos(angK), sin(angK));

    vec2 safeHalf = panelH + vec2(38.0 * guiScale, 32.0 * guiScale);
    float tx = (abs(u.x) > 1.0e-4) ? (safeHalf.x / abs(u.x)) : 1.0e6;
    float ty = (abs(u.y) > 1.0e-4) ? (safeHalf.y / abs(u.y)) : 1.0e6;
    float tBox = min(tx, ty);
    float extraOut = mix(6.0, 46.0, hk.y) * guiScale;

    vec2 pos = panelC + u * (tBox + extraOut);
    vec2 margin = vec2(60.0 * guiScale, 46.0 * guiScale);
    pos = clamp(pos, margin, outSize - margin);

    vec2 relP = pos - panelC;
    if (abs(relP.x) < panelH.x * 0.90 && abs(relP.y) < panelH.y * 0.88) {
        float leftSpace = panelC.x - panelH.x;
        float rightSpace = outSize.x - (panelC.x + panelH.x);
        float side = (relP.x < 0.0 || leftSpace > rightSpace) ? -1.0 : 1.0;
        pos.x = clamp(panelC.x + side * (panelH.x + 36.0 * guiScale), margin.x, outSize.x - margin.x);
    }

    if (podBox.w > 0.5) {
        float minClear = podBox.z + rE * 0.92 + 18.0 * guiScale;
        vec2 dp = pos - podBox.xy;
        float distP = length(dp);
        if (distP < minClear) {
            vec2 pushDir = (distP > 1.0) ? (dp / distP) : vec2(0.25, -0.968);
            vec2 cand = podBox.xy + pushDir * minClear;
            if (cand.x > outSize.x - margin.x - 2.0 || cand.x < margin.x + 2.0
                || cand.y > outSize.y - margin.y - 2.0 || cand.y < margin.y + 2.0) {
                float yDir = (podBox.y > outSize.y * 0.45) ? -1.0 : 1.0;
                float xBias = (podBox.x > outSize.x * 0.55) ? -0.32 : 0.32;
                vec2 tangDir = normalize(vec2(xBias, yDir));
                cand = podBox.xy + tangDir * minClear;
            }
            pos = clamp(cand, margin, outSize - margin);
        }
    }
    return pos;
}

void resolveCurvatureTriad(
    float lawSeed,
    vec2 panelC,
    vec2 panelH,
    vec4 podBox,
    vec2 outSize,
    float guiScale,
    out vec2 wPos[3],
    out float wMaxRe[3],
    out float wSeamTilt[3]
) {
    int perm = int(floor(fract(lawSeed * 7.13) * 3.0));
    float baseRe[3]   = float[3](64.0, 52.0, 44.0);
    float baseTilt[3] = float[3](0.46, -0.58, 0.22);
    for (int k = 0; k < 3; k++) {
        int pk = (k + perm) % 3;
        wMaxRe[k] = baseRe[pk];
        wSeamTilt[k] = baseTilt[pk] + (fract(lawSeed * (5.7 + float(k) * 3.1)) - 0.5) * 0.72;
        wPos[k] = computeCurvatureWormholeRaw(k, lawSeed, panelC, panelH, podBox, outSize, guiScale, wMaxRe[k] * guiScale);
    }
    vec2 margin = vec2(60.0 * guiScale, 46.0 * guiScale);
    float minPair = 175.0 * guiScale;
    for (int iter = 0; iter < 2; iter++) {
        for (int a = 0; a < 3; a++) {
            int b = (a + 1) % 3;
            vec2 dab = wPos[b] - wPos[a];
            float d = length(dab);
            if (d < minPair && d > 1.0) {
                vec2 push = (dab / d) * ((minPair - d) * 0.54);
                wPos[a] = clamp(wPos[a] - push, margin, outSize - margin);
                wPos[b] = clamp(wPos[b] + push, margin, outSize - margin);
            }
        }
        if (podBox.w > 0.5) {
            for (int k = 0; k < 3; k++) {
                float minClear = podBox.z + wMaxRe[k] * guiScale * 0.90 + 16.0 * guiScale;
                vec2 dp = wPos[k] - podBox.xy;
                float distP = length(dp);
                if (distP < minClear && distP > 1.0) {
                    wPos[k] = clamp(podBox.xy + (dp / distP) * minClear, margin, outSize - margin);
                }
            }
        }
    }
}

void main() {
    float ovInten = stSaturate(OverlayMeta.z);
    if (ovInten <= 0.002) {
        fragColor = vec4(0.0);
        return;
    }

    int lawType = clamp(int(OverlayMeta.x + 0.5), 0, 5);
    float lawProg = stSaturate(OverlayMeta.y);
    float guiScale = max(OverlayMeta.w, 1.0);
    float lawSeed = OverlayExtra.x;
    vec2 pPx = texCoord * OutSize;

    vec3 cWhite = vec3(0.96, 0.99, 1.00);
    vec3 cCyan  = vec3(0.14, 0.92, 1.00);
    vec3 cRoyal = vec3(0.14, 0.44, 1.00);
    vec3 cGold  = vec3(1.00, 0.80, 0.36);

    // 精确构建主面板正文区护罩：0 = 中心核心文字区，1 = 边缘倒角与外部空间
    vec2 relPanel = pPx - PanelBox.xy;
    float dPanel = sdRoundedBox(relPanel, max(PanelBox.zw, vec2(24.0 * guiScale)), 16.0 * guiScale);
    float textInterior = 1.0 - smoothstep(-22.0 * guiScale, -4.0 * guiScale, dPanel);
    float edgeBand = exp(-pow(abs(dPanel + 2.0 * guiScale) / max(10.0 * guiScale, 5.0), 2.0));

    // 黑洞观测舱相对位置
    vec2 relPod = pPx - PodBox.xy;
    float rPod = length(relPod);
    float podR = max(PodBox.z, 16.0 * guiScale);

    vec2 relOrigin = pPx - LawOrigin.xy;
    float distOrigin = length(relOrigin);

    vec3 addLight = vec3(0.0);
    float darkVeil = 0.0;
    vec3 darkCol = vec3(0.004, 0.009, 0.026);

    if (lawType == 1) {
        // Ⅰ. 曲率撕裂（1.40~1.64s 三虫洞同步崩断瞬间）：与 Pass 4 共享随机三角阵坐标，在三座崩断点精准掠过刀锋斜十字星芒！
        float tCurv = lawProg * 2.35;
        float snapPeak = exp(-pow((tCurv - 1.435) / 0.068, 2.0)) * ovInten;
        vec2 wPos[3];
        float wMaxRe[3];
        float tilts[3];
        resolveCurvatureTriad(lawSeed, PanelBox.xy, PanelBox.zw, PodBox, OutSize, guiScale, wPos, wMaxRe, tilts);

        float starSum = 0.0;
        float ringSum = 0.0;
        for (int k = 0; k < 3; k++) {
            vec2 rw = pPx - wPos[k];
            float dw = length(rw);
            float angT = tilts[k] + (lawSeed - 0.5) * 0.40;
            float csS = cos(angT);
            float snS = sin(angT);
            vec2 lp = vec2(rw.x * csS + rw.y * snS, -rw.x * snS + rw.y * csS);
            float scaleK = wMaxRe[k] / 64.0;
            float crossK = exp(-abs(lp.y) / max(1.00 * guiScale, 0.82) - abs(lp.x) / max(160.0 * scaleK * guiScale, 60.0))
                         + exp(-abs(lp.x) / max(0.95 * guiScale, 0.80) - abs(lp.y) / max(86.0 * scaleK * guiScale, 34.0)) * 0.74;
            float rRing = (18.0 + max(tCurv - 1.42, 0.0) * 760.0) * guiScale;
            float ringK = exp(-pow(abs(dw - rRing) / max(1.9 * guiScale, 1.15), 2.0)) * 0.42;
            starSum += crossK;
            ringSum += ringK;
        }
        float safeMul = mix(1.0, 0.24, textInterior);
        addLight += (cWhite * (starSum * 0.82) + mix(cCyan, cGold, 0.40) * (starSum * 0.38 + ringSum + edgeBand * 0.38)) * (snapPeak * safeMul);
    } else if (lawType == 3) {
        // Ⅲ. 熵增蚀解（0.66~1.04s 停拍与爆碎窗口）：四角与黑洞外沿晶莹冰棱切光（严格挖空正文）+ 0.84s 极细水平星芒针线
        float tEnt = lawProg * 2.25;
        float freezeHold = smoothstep(0.66, 0.72, tEnt) * (1.0 - smoothstep(0.84, 0.96, tEnt)) * ovInten;
        float shatterPop = exp(-pow((tEnt - 0.845) / 0.048, 2.0)) * ovInten;

        // 面板四角倒角霜棱（仅贴边 0..16px，绝不侵入文字区）
        vec2 normP = abs(relPanel) / max(PanelBox.zw, vec2(24.0 * guiScale));
        float cornerBias = smoothstep(0.55, 0.98, normP.x) * smoothstep(0.50, 0.96, normP.y);
        float rimZone = smoothstep(-18.0 * guiScale, -2.0 * guiScale, dPanel) * (1.0 - smoothstep(0.0, 14.0 * guiScale, dPanel));
        float facetAngle = stSafeAtan(relPanel.y, relPanel.x);
        float crystalFacet = stSafePow(abs(sin(facetAngle * 14.0 + lawSeed * 9.0) * cos(facetAngle * 9.0 - dPanel * 0.12 / guiScale)), 1.6);
        float rimIce = rimZone * (0.35 + 0.65 * cornerBias) * (0.45 + 0.95 * crystalFacet) * (1.0 - textInterior * 0.92);

        // 黑洞观测舱边缘霜棱（当有观测舱时）
        float podRimIce = 0.0;
        if (PodBox.w > 0.5) {
            float dPodEdge = abs(rPod - podR * 0.92);
            float pAng = stSafeAtan(relPod.y, relPod.x);
            float pCrystal = 0.5 + 0.5 * cos(pAng * 12.0 + rPod * 0.10 / guiScale);
            podRimIce = exp(-pow(dPodEdge / max(7.5 * guiScale, 4.0), 2.0)) * (0.45 + 0.55 * pCrystal);
        }

        // 0.84s 爆碎瞬间：极细水平「熵灭视界」针线 + 4 芒晶芯（低占空，护字透读）
        float horizNeedle = exp(-abs(relOrigin.y) / max(1.05 * guiScale, 0.85) - abs(relOrigin.x) / max(240.0 * guiScale, 110.0));
        float vertNeedle  = exp(-abs(relOrigin.x) / max(1.05 * guiScale, 0.85) - abs(relOrigin.y) / max(76.0 * guiScale, 36.0)) * 0.72;
        float needleSafe = mix(1.0, 0.42, textInterior);

        addLight += mix(cCyan, cWhite, 0.62) * ((rimIce * 0.65 + podRimIce * 0.58) * (freezeHold + shatterPop * 0.85));
        addLight += (cWhite * (horizNeedle * 0.95 + vertNeedle * 0.70) + cCyan * (horizNeedle * 0.45)) * (shatterPop * needleSafe);
    } else if (lawType == 4) {
        // Ⅳ. 伽马霆爆（3.40s 星穹龙骸炮阵）：
        //     - 1.97~2.14s 凝时抽光停拍：极夜黑丝绒四边收光边帷 + 爆心冷金水平瞄准细针（严格护字挖空）；
        //     - 2.14s 首爆 & 2.38s 二次过载暴涨：跨全屏宽银幕变形耀斑 + 八芒星锋 + 扩屏金青高能环与玻璃边框过载闪回！
        float tGam = lawProg * 3.40;
        float impAge = max(OverlayExtra.w, 0.0);
        float isFinale = smoothstep(2.10, 2.15, tGam);

        // 1. 凝时抽光停拍边帷（1.97~2.14s）
        float freezeVelvet = smoothstep(1.965, 2.005, tGam) * (1.0 - smoothstep(2.125, 2.155, tGam)) * ovInten;
        if (freezeVelvet > 0.002) {
            float focusClear = smoothstep(36.0 * guiScale, 128.0 * guiScale, distOrigin);
            darkVeil = max(darkVeil, freezeVelvet * mix(0.56, 0.12, textInterior) * focusClear);
            float lockNeedle = exp(-abs(relOrigin.y) / max(0.95 * guiScale, 0.80) - abs(relOrigin.x) / max(OutSize.x * 0.42, 180.0));
            float lockPin = exp(-(distOrigin * distOrigin) / max(20.0 * guiScale * guiScale, 10.0));
            addLight += (cWhite * (lockPin * 1.10 + lockNeedle * 0.85) + cGold * (lockNeedle * 0.56))
                      * (freezeVelvet * mix(1.0, 0.42, textInterior));
        }

        // 2. 各波击发 + 双龙王 2.14s 首爆 & 2.38s 二次过载跨屏变形星芒！
        float strikePeak1 = exp(-pow((impAge - 0.018) / (0.048 + 0.024 * isFinale), 2.0)) * ovInten;
        float strikePeak2 = isFinale * exp(-pow((impAge - 0.258) / 0.052, 2.0)) * ovInten * 0.82;
        float strikePeak = max(strikePeak1, strikePeak2);
        float afterGlow = smoothstep(0.0, 0.025, impAge) * exp(-impAge * mix(6.8, 3.8, isFinale)) * ovInten;
        float blastGate = (tGam >= 1.96 && tGam < 2.13) ? 0.0 : 1.0;

        float hSpan = mix(260.0 * guiScale, max(OutSize.x * 0.68, 320.0 * guiScale), isFinale);
        float vSpan = mix(120.0, 210.0, isFinale) * guiScale;
        float dSpan = mix(92.0, 172.0, isFinale) * guiScale;
        float hBlade = exp(-abs(relOrigin.y) / max(mix(1.20, 1.85, isFinale) * guiScale, 0.92) - abs(relOrigin.x) / max(hSpan, 120.0));
        float vBlade = exp(-abs(relOrigin.x) / max(mix(1.15, 1.50, isFinale) * guiScale, 0.88) - abs(relOrigin.y) / max(vSpan, 55.0));
        vec2 diagP = vec2(relOrigin.x + relOrigin.y, relOrigin.x - relOrigin.y) * 0.70710678;
        float dBlade = (exp(-abs(diagP.x) / max(mix(1.02, 1.38, isFinale) * guiScale, 0.84) - abs(diagP.y) / max(dSpan, 44.0))
                      + exp(-abs(diagP.y) / max(mix(1.02, 1.38, isFinale) * guiScale, 0.84) - abs(diagP.x) / max(dSpan, 44.0))) * 0.88;
        float coreDot = exp(-(distOrigin * distOrigin) / max(mix(28.0, 56.0, isFinale) * guiScale * guiScale, 14.0));

        // 压轴顶层高速扩屏激波细环 + 面板玻璃倒角超锐金属镜面微闪（2px 刀锋线，杜绝 20px 模糊黄边框！）
        float topRingR = (20.0 + impAge * 940.0) * guiScale;
        float topRing = exp(-pow((distOrigin - topRingR) / max(2.8 * guiScale, 1.6), 2.0)) * isFinale * 0.68;
        float crispEdgeRim = exp(-pow(abs(dPanel + 1.0 * guiScale) / max(1.65 * guiScale, 1.0), 2.0));
        float glassEdgeHit = crispEdgeRim * exp(-distOrigin / max(240.0 * guiScale, 100.0)) * (0.36 + 0.34 * isFinale);
        float safeBlade = mix(1.0, 0.38, textInterior);
        addLight += (cWhite * (hBlade * 0.96 + vBlade * 0.80 + coreDot * 0.72 + topRing * 0.52 + glassEdgeHit * 0.45)
                   + cGold  * (hBlade * 0.68 + dBlade * 0.80 + glassEdgeHit * 0.62 + topRing * 0.66)
                   + cCyan  * (vBlade * 0.48 + dBlade * 0.46 + topRing * 0.54))
                  * ((strikePeak * 0.96 + afterGlow * 0.40) * safeBlade * blastGate);
    } else if (lawType == 5) {
        // Ⅴ. 真空衰变·坍缩（0.605~1.02s）：0.62~0.80s 黑丝绒瞬暗边帷+奇点水平针芒 → 0.80s 超新星跨屏宽银幕变形星芒
        float tVac = lawProg * 2.95;
        float silenceEnv = smoothstep(0.605, 0.635, tVac) * (1.0 - smoothstep(0.785, 0.812, tVac)) * ovInten;
        float boomEnv = smoothstep(0.790, 0.812, tVac) * exp(-max(tVac - 0.805, 0.0) * 11.5) * ovInten;

        // 1. 瞬暗抽光边帷：四周压入极深极冷黑丝绒（0.64），正文核心仅轻压 0.16 保证文字清晰、黑洞奇点区挖空放亮！
        float podClear = (PodBox.w > 0.5) ? smoothstep(podR * 0.55, podR * 1.45, rPod) : smoothstep(22.0 * guiScale, 75.0 * guiScale, distOrigin);
        float textGuard = mix(0.64, 0.16, textInterior);
        darkVeil = silenceEnv * textGuard * podClear;

        // 2. 停拍奇点极细冰白水平针芒（0.62~0.80s）
        vec2 singRel = (PodBox.w > 0.5) ? relPod : relOrigin;
        float singD = length(singRel);
        float silNeedle = exp(-abs(singRel.y) / max(0.95 * guiScale, 0.80) - abs(singRel.x) / max(155.0 * guiScale, 75.0));
        float silPin = exp(-(singD * singD) / max(16.0 * guiScale * guiScale, 8.0));
        addLight += (cWhite * (silPin * 1.15 + silNeedle * 0.92) + cCyan * (silNeedle * 0.48)) * (silenceEnv * mix(1.0, 0.45, textInterior));

        // 3. 0.80s 超新星首拍跨屏宽银幕水平耀斑 + 极轴双芒
        float anamH = exp(-abs(singRel.y) / max(1.75 * guiScale, 1.1) - abs(singRel.x) / max(OutSize.x * 0.65, 240.0));
        float anamV = exp(-abs(singRel.x) / max(1.35 * guiScale, 0.95) - abs(singRel.y) / max(165.0 * guiScale, 75.0)) * 0.72;
        float burstRingR = (14.0 + max(tVac - 0.80, 0.0) * 920.0) * guiScale;
        float burstRing = exp(-pow((singD - burstRingR) / max(3.6 * guiScale, 2.0), 2.0)) * 0.72;
        float safeBoom = mix(1.0, 0.46, textInterior);
        addLight += (cWhite * (anamH * 1.05 + anamV * 0.75 + burstRing * 0.55)
                   + cCyan * (anamH * 0.52 + burstRing * 0.62)
                   + cGold * (anamH * 0.34 + anamV * 0.42)) * (boomEnv * safeBoom);
    }

    // 合成黑丝绒暗帷幕与锐利加光（软肩部防过曝洗白 + 蓝噪防色带）
    vec3 calmLight = addLight / (vec3(1.0) + max(addLight - vec3(0.76), vec3(0.0)) * 0.85);
    float lightPeak = max(calmLight.r, max(calmLight.g, calmLight.b));
    float outAlpha = stSaturate(darkVeil + lightPeak * (1.0 - darkVeil * 0.75));
    if (outAlpha <= 0.002) {
        fragColor = vec4(0.0);
        return;
    }
    vec3 outRgb = (darkCol * darkVeil + calmLight) / max(outAlpha, 0.03);
    outRgb = stDither8Blue(stSaturate3(stSanitize(outRgb)), Sampler0, gl_FragCoord.xy, 0.0);
    fragColor = vec4(outRgb, outAlpha);
}
