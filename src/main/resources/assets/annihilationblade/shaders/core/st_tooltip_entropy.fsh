#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// 星穹引擎 Step 8.6：法则 3「熵增蚀解（Entropy Dissolution · 2.25s）」全屏冰封与晶面爆碎 Pass（Round 2 精雕版）
//   彻底摒弃均匀蜂窝网格，采用电影级真实冰光学材质（纯深空极夜冰蓝青白，0% 粉紫）：
//     1. 第一幕 (0.00~0.68s)：0.00 K 绝对零度热寂泡冷虹薄膜折射扫屏 + 全屏抽色极夜深靛冰蓝
//                             + 屏幕四角/面板倒角/黑洞表框 60° 雪花结晶枝霜羽化蔓延（中间大面积通透留白）
//     2. 第二幕 (0.68~0.84s)：0.16s 绝对零度死寂停拍（黑洞熄光定格）+ 钢化冰湖级「径向放射折裂主脉与分叉细裂」针尖白热蓄势
//     3. 第三幕 (0.84~2.25s)：冲击波前沿窄带 Voronoi 冰片微错位 + 单侧受光 1px 钻石冰棱切光（利落退场零网感）
//                             + 冷暖解冻分界线 + 「熵灭视界」8 芒雪晶衍射星 + 20 枚漂浮四芒霜钻 & Starlink 星座连线 + 黑洞破冰重燃
// =================================================================================================

uniform sampler2D Sampler0; // 完整全屏前置合成缓冲
uniform sampler2D Sampler1; // 64×64 Void-and-Cluster 蓝噪声
uniform sampler3D Noise3D;  // 64³ 程序化可平铺 3D 噪声（Unit 12）

uniform vec2 OutSize;       // 全屏物理像素尺寸 (fbW, fbH)
uniform vec4 LawMeta;       // x=effectiveIntensity(0..1), y=lawProgress(0..1), z=guiScale, w=lawSeed
uniform vec4 LawOrigin;     // xy=法则原点全屏物理像素, zw=特征方向
uniform vec4 PanelBox;      // xy=主面板中心物理像素, zw=主面板半宽高物理像素
uniform vec4 PodBox;        // xy=黑洞舱中心物理像素, z=黑洞舱外半径物理像素, w=hasPod(0..1)
uniform vec4 LawExtra;      // x=hasNoise3D(0/1), y=timeSec, z=frameIdx, w=bladePhase

in vec2 texCoord;
out vec4 fragColor;

float sdRoundedBox(vec2 p, vec2 halfExt, float r) {
    vec2 q = abs(p) - max(halfExt - vec2(r), vec2(1.0));
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float sdSegment2(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-4), 0.0, 1.0);
    return length(pa - ba * h);
}

// 仅用于冲击波瞬时冰片错位与单侧镜面棱线的低频多面体冰片求值
// 返回：xy = 晶界法向(单侧受光判断), z = 晶界距离, w = 晶片唯一哈希
vec4 evalShatterFacet(vec2 uv, float seed) {
    vec2 p = uv + vec2(sin(uv.y * 1.4 + seed * 6.2), cos(uv.x * 1.5 - seed * 4.8)) * 0.16;
    vec2 n = floor(p);
    vec2 f = fract(p);

    vec2 bestDiff = vec2(0.0);
    float bestD2 = 8.0;
    vec2 bestCell = vec2(0.0);
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec2 g = vec2(float(i), float(j));
            vec2 cell = n + g;
            vec3 h = stHash33(vec3(cell, seed * 37.3 + 11.7));
            vec2 r = g + (0.14 + 0.72 * h.xy) - f;
            float d2 = dot(r, r);
            if (d2 < bestD2) {
                bestD2 = d2;
                bestDiff = r;
                bestCell = cell;
            }
        }
    }

    float minEdge = 8.0;
    vec2 edgeNormal = vec2(0.0, 1.0);
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec2 g = vec2(float(i), float(j));
            vec2 cell = n + g;
            if (length(cell - bestCell) < 0.1) {
                continue;
            }
            vec3 h = stHash33(vec3(cell, seed * 37.3 + 11.7));
            vec2 r = g + (0.14 + 0.72 * h.xy) - f;
            vec2 mid = 0.5 * (bestDiff + r);
            vec2 dir = normalize(r - bestDiff + vec2(1.0e-5));
            float edge = dot(mid, dir);
            if (edge < minEdge) {
                minEdge = edge;
                edgeNormal = dir;
            }
        }
    }

    float cellHash = stHash33(vec3(bestCell, seed * 53.1 + 3.7)).x;
    return vec4(edgeNormal.x, edgeNormal.y, max(minEdge, 0.0), cellHash);
}

// 光滑 3 层解析 FBM 与脊状冰霜枝晶（零像素块/零马赛克，丝滑如真实玻璃窗结霜）
float evalSmoothIceFern(vec2 pPx, float guiScale, float seed) {
    vec2 u = pPx / max(58.0 * guiScale, 32.0);
    // 60° 结晶轴向旋转，让霜羽自带六方冰晶自然生长纹路
    vec2 uRot = vec2(u.x * 0.5 - u.y * 0.866025, u.x * 0.866025 + u.y * 0.5);
    float n1 = stNoise2(u + vec2(seed * 11.3, -seed * 7.1));
    float n2 = stNoise2(uRot * 2.15 + vec2(n1 * 1.35, -n1 * 1.15) + vec2(3.7, 9.2));
    float n3 = stNoise2(u * 4.40 - vec2(n2 * 1.1, n1 * 0.9) + vec2(seed * 5.1, 1.9));
    // 丝滑冰霜雾基 + 锐利冰晶脊线
    float ridge = stSafePow(1.0 - abs(n2 * 2.0 - 1.0), 2.8) * 0.65
                + stSafePow(1.0 - abs(n3 * 2.0 - 1.0), 3.2) * 0.45;
    return stSaturate(n1 * 0.36 + ridge * 0.82);
}

// 钢化冰湖级「刚性凌厉径向冰裂 + 微小折角分叉」（笔直凌厉如真冰劈裂，绝不呈锯齿闪电状！）
vec2 evalRadialIceCracks(vec2 pPx, vec2 centerPx, float reachPx, float guiScale, float seed) {
    vec2 rel = pPx - centerPx;
    float r = length(rel);
    if (r > reachPx * 1.08 || r < 4.0 * guiScale) {
        return vec2(0.0);
    }
    float ang = stSafeAtan(rel.y, rel.x);
    float coreAccum = 0.0;
    float haloAccum = 0.0;

    // 9 条笔直凌厉的钢化冰面径向主裂纹（每段仅微偏 4~8px 刚性折角，清脆高级）
    for (int k = 0; k < 9; k++) {
        vec3 h = stHash33(vec3(float(k) * 13.7, seed * 29.3 + 4.1, 7.9));
        float baseAng = float(k) * (ST_TAU / 9.0) + (h.x - 0.5) * 0.40 + seed * ST_TAU;
        float maxLen = reachPx * mix(0.58, 1.02, h.y);
        if (r > maxLen) {
            continue;
        }
        // 在切向像素空间施加极克制的刚性微折（振幅 4~8 GUI px，与距离无关，杜绝远端放大成大锯齿！）
        float segU = r / max(88.0 * guiScale, 44.0);
        float kinkPx = ((abs(fract(segU * 0.65 + h.z) * 2.0 - 1.0) - 0.5) * 9.0
                      + (abs(fract(segU * 1.55 - h.x * 2.3) * 2.0 - 1.0) - 0.5) * 3.5) * guiScale;
        float dAng = fract((ang - baseAng) / ST_TAU + 0.5) - 0.5;
        float arcPx = abs(dAng * ST_TAU * r - kinkPx);

        float uLen = stSaturate(r / max(maxLen, 1.0));
        // 裂纹自原点 1.05px 优雅收尖至 0.38px 针尖
        float widthPx = mix(1.05, 0.36, uLen) * guiScale;
        float tipFade = smoothstep(5.0 * guiScale, 20.0 * guiScale, r) * (1.0 - smoothstep(0.72, 1.0, uLen));

        float cLine = exp(-pow(arcPx / max(widthPx, 0.58), 2.0)) * tipFade;
        float hLine = exp(-arcPx / max(widthPx * 3.6, 2.2)) * tipFade * 0.24;
        coreAccum = max(coreAccum, cLine);
        haloAccum = max(haloAccum, hLine);

        // 在半径 28%~50% 处切出一条笔直锐利 28° 冰面斜岔支裂
        float branchR = maxLen * mix(0.28, 0.50, h.z);
        if (r > branchR) {
            float brSide = (mod(float(k), 2.0) < 0.5) ? 1.0 : -1.0;
            float brLen = max(r - branchR, 0.0);
            float brOffPx = kinkPx + brSide * brLen * mix(0.32, 0.48, h.y);
            float arcPxB = abs(dAng * ST_TAU * r - brOffPx);
            float bEnv = smoothstep(branchR, branchR + 12.0 * guiScale, r) * (1.0 - smoothstep(maxLen * 0.64, maxLen * 0.90, r));
            float bLine = exp(-pow(arcPxB / max(0.62 * guiScale, 0.50), 2.0)) * bEnv * 0.72;
            coreAccum = max(coreAccum, bLine);
            haloAccum = max(haloAccum, exp(-arcPxB / max(2.6 * guiScale, 1.8)) * bEnv * 0.14);
        }
    }

    // 3 道钢化冰面同心弧裂（断续分布，强化“真冰玻璃被压裂”的物理辨识度！）
    for (int c = 0; c < 3; c++) {
        float cr = (c == 0 ? 48.0 : (c == 1 ? 108.0 : 185.0)) * guiScale;
        if (reachPx > cr * 1.12) {
            float arcMask = smoothstep(0.10, 0.58, sin(ang * (3.0 + float(c) * 2.0) + seed * 12.0 + float(c) * 2.3));
            float crJit = cr + sin(ang * 5.0 + float(c) * 3.7) * 4.5 * guiScale;
            float dCr = abs(r - crJit);
            float cArc = exp(-pow(dCr / max(0.75 * guiScale, 0.58), 2.0)) * arcMask
                       * (1.0 - smoothstep(reachPx * 0.58, reachPx, cr)) * 0.72;
            coreAccum = max(coreAccum, cArc);
            haloAccum = max(haloAccum, exp(-dCr / max(3.2 * guiScale, 2.0)) * arcMask * 0.14);
        }
    }

    return vec2(coreAccum, haloAccum);
}

// 20 枚漂浮冰晶四芒霜钻轨迹
vec2 evalCryoDiamondPos(int idx, float st, vec2 originPx, vec2 podPx, float hasPod, float guiScale, float seed, out vec3 rndOut) {
    vec3 r1 = stHash33(vec3(float(idx) * 11.73, seed * 41.9 + 2.3, 19.1));
    vec3 r2 = stHash33(vec3(float(idx) * 5.41 + 9.2, seed * 17.3 + 7.1, 31.7));
    rndOut = r1;

    bool fromPod = (hasPod > 0.5) && (idx >= 16);
    vec2 startPos = fromPod ? podPx : originPx;
    float baseAng = fromPod
        ? (float(idx - 16) * (ST_TAU / 4.0) + 0.42 + (r1.x - 0.5) * 0.45)
        : (float(idx) * (ST_TAU / 16.0) + (r1.x - 0.5) * 0.24);

    float speed = (fromPod ? mix(145.0, 260.0, r1.y) : mix(165.0, 440.0, r1.y)) * guiScale;
    float drag = mix(2.1, 3.0, r2.x);
    float travel = (1.0 - exp(-max(st, 0.0) * drag)) / drag;
    float driftAng = baseAng + (r2.y - 0.5) * 0.20 * st;
    float radius = (fromPod ? 38.0 : 18.0) * guiScale + speed * travel;
    vec2 sway = vec2(sin(st * 2.5 + r2.z * ST_TAU), cos(st * 2.0 + r1.z * ST_TAU)) * (4.5 * guiScale * stSaturate(st * 1.4));
    return startPos + vec2(cos(driftAng), sin(driftAng)) * radius + sway;
}

void main() {
    float intensity = stSaturate(LawMeta.x);
    float lawProg = stSaturate(LawMeta.y);
    float guiScale = max(LawMeta.z, 1.0);
    float lawSeed = LawMeta.w;
    float hasNoise3D = LawExtra.x;

    vec2 pPx = texCoord * OutSize;
    float tEnt = lawProg * 2.25;

    // 纯深空极夜冰蓝青白色板（0% 粉紫）
    vec3 cWhite    = vec3(0.96, 0.99, 1.00);
    vec3 cIceWhite = vec3(0.82, 0.96, 1.00);
    vec3 cCyan     = vec3(0.14, 0.90, 1.00);
    vec3 cDeepIce  = vec3(0.012, 0.042, 0.142);
    vec3 cRoyal    = vec3(0.08, 0.34, 0.96);

    vec2 relO = pPx - LawOrigin.xy;
    float distO = length(relO);
    vec2 radDir = (distO > 0.5) ? (relO / distO) : vec2(1.0, 0.0);
    float angO = stSafeAtan(relO.y, relO.x);

    // 面板正文安全护罩与倒角边缘区
    vec2 relPanel = pPx - PanelBox.xy;
    float dPanel = sdRoundedBox(relPanel, max(PanelBox.zw, vec2(24.0 * guiScale)), 16.0 * guiScale);
    float textInterior = 1.0 - smoothstep(-24.0 * guiScale, -4.0 * guiScale, dPanel);
    float panelRimZone = smoothstep(-16.0 * guiScale, -2.0 * guiScale, dPanel) * (1.0 - smoothstep(1.0 * guiScale, 15.0 * guiScale, dPanel));

    // 黑洞观测舱相对位置（中心 68% 视界透亮清晰，外沿表框允许凝霜与破冰光环）
    vec2 relPod = pPx - PodBox.xy;
    float rPod = length(relPod);
    float podR = max(PodBox.z, 16.0 * guiScale);
    float podCoreClear = (PodBox.w > 0.5) ? (1.0 - smoothstep(podR * 0.62, podR * 0.85, rPod)) : 0.0;
    float podRimZone = (PodBox.w > 0.5) ? exp(-pow((rPod - podR * 0.94) / max(8.5 * guiScale, 4.0), 2.0)) : 0.0;

    // 屏幕四角羽化结霜权重（仅贴合屏幕最外 18% 边角，绝不蔓延成满屏干扰物）
    vec2 scrUvC = abs(texCoord * 2.0 - 1.0);
    float cornerField = smoothstep(0.66, 1.00, max(scrUvC.x, scrUvC.y)) * 0.55
                      + smoothstep(0.32, 0.96, scrUvC.x * scrUvC.y) * 0.72;
    float frostEdgeMask = stSaturate(max(max(cornerField, panelRimZone * 0.85), podRimZone * 0.82))
                        * (1.0 - textInterior * 0.94) * (1.0 - podCoreClear * 0.94);

    vec2 totalDispPx = vec2(0.0);
    vec2 chromaVecPx = vec2(0.0);
    float coldDesat = 0.0;
    float iceFog = 0.0;
    vec3 fxLight = vec3(0.0);

    if (intensity > 0.002) {
        float maxDiag = length(OutSize);

        // 光滑解析冰霜枝晶与丝绒冰雾场（彻底杜绝任何马赛克颗粒感）
        float iceFern = evalSmoothIceFern(pPx, guiScale, lawSeed);
        float softMist = stNoise2(pPx / max(135.0 * guiScale, 68.0) + vec2(lawSeed * 4.1, -lawSeed * 2.7));
        float fineGlint = stNoise2(pPx / max(14.0 * guiScale, 8.0) + vec2(lawSeed * 19.3, 5.1));

        // =========================================================================================
        // 第一幕 & 第二幕 (0.00~0.88s)：0.00 K 绝对零度热寂泡 + 通透抽色 + 边角雪花霜羽 + 径向放射折裂
        // =========================================================================================
        float bubbleR = smoothstep(0.0, 0.62, tEnt) * maxDiag * 1.18;
        float insideBubble = 1.0 - smoothstep(bubbleR - 24.0 * guiScale, bubbleR + 10.0 * guiScale, distO);

        float st = tEnt - 0.84;
        float shatterFrontR = (st > 0.0) ? (st * 1240.0 * guiScale + 22.0 * guiScale) : -100.0;
        float shatteredMask = (st > 0.0) ? (1.0 - smoothstep(shatterFrontR - 34.0 * guiScale, shatterFrontR + 14.0 * guiScale, distO)) : 0.0;
        float frozenShell = insideBubble * (1.0 - shatteredMask) * smoothstep(0.0, 0.06, tEnt) * (1.0 - smoothstep(1.22, 1.55, tEnt)) * intensity;

        // 1.1 热寂泡冷虹薄膜折射泡壁（清澈透明冰膜，零杂乱网线！）
        float wallActive = smoothstep(0.0, 0.045, tEnt) * (1.0 - smoothstep(0.55, 0.70, tEnt)) * intensity;
        if (wallActive > 0.002) {
            float drWall = distO - bubbleR;
            float wallSig = 15.0 * guiScale;
            float wallEnv = exp(-(drWall * drWall) / max(2.0 * wallSig * wallSig, 1.0)) * wallActive;
            float wallPush = -sin(clamp(drWall / max(wallSig * 0.56, 4.5), -ST_PI, ST_PI)) * wallEnv;
            totalDispPx += radDir * (wallPush * 13.5 * guiScale);
            chromaVecPx += radDir * (wallEnv * 2.0 * guiScale);

            float wallCore = exp(-pow(drWall / max(1.75 * guiScale, 1.15), 2.0)) * wallActive;
            float wallHalo = exp(-abs(drWall) / max(10.5 * guiScale, 5.0)) * wallActive;
            float irid = 0.5 + 0.5 * sin(angO * 6.0 + softMist * 5.0 - tEnt * 5.2);
            vec3 wallCol = mix(cCyan, cIceWhite, irid * 0.65);
            fxLight += (cWhite * (wallCore * 0.88) + wallCol * (wallHalo * 0.44)) * mix(1.0, 0.56, textInterior);
        }

        // 1.2 泡内绝对零度全屏抽色 + 丝滑玻璃窗结晶霜羽（零像素块、中心大面积通透！）
        if (frozenShell > 0.002) {
            coldDesat = max(coldDesat, frozenShell * mix(0.86, 0.34, textInterior) * (1.0 - podCoreClear * 0.74));
            float smoothEdgeFrost = frostEdgeMask * smoothstep(0.18, 0.85, iceFern * 0.72 + softMist * 0.42);
            iceFog = max(iceFog, frozenShell * (0.08 + 0.34 * smoothEdgeFrost));

            // 丝滑 60° 雪花结晶霜羽 + 细碎冰晶微闪（贴合屏幕四角与面板/黑洞表框，零马赛克！）
            float crystalRidge = smoothstep(0.46, 0.90, iceFern);
            float crystalTip   = stSafePow(stSaturate(fineGlint * crystalRidge * 1.35), 4.2);
            float edgeFrost = frostEdgeMask * frozenShell;
            // 温和连续光滑边角结霜微折射（使用平滑低频渐变杜绝颗粒锯齿）
            vec2 smoothFrostGrad = vec2(cos(softMist * ST_TAU), sin(softMist * ST_TAU));
            totalDispPx += smoothFrostGrad * (edgeFrost * crystalRidge * 3.2 * guiScale);
            fxLight += (cIceWhite * (crystalRidge * 0.36 + crystalTip * 0.78) + cCyan * (smoothEdgeFrost * 0.24 + crystalRidge * 0.22))
                     * edgeFrost;

            // 第二幕 (0.60~0.86s) 死寂停拍：自芯片与黑洞舱分别劈出钢化冰湖级「径向放射折裂」针尖裂纹！
            float crackGrow = smoothstep(0.56, 0.835, tEnt) * (1.0 - smoothstep(0.84, 0.92, tEnt)) * intensity;
            if (crackGrow > 0.002) {
                float crackReach = mix(42.0 * guiScale, maxDiag * 0.78, smoothstep(0.56, 0.83, tEnt));
                vec2 mainCrack = evalRadialIceCracks(pPx, LawOrigin.xy, crackReach, guiScale, lawSeed);
                // 同步在右侧黑洞表框向外裂出 2 条短促应力裂纹（呼应黑洞即将破冰）
                vec2 podCrack = vec2(0.0);
                if (PodBox.w > 0.5) {
                    podCrack = evalRadialIceCracks(pPx, PodBox.xy, podR * 2.55 * smoothstep(0.62, 0.83, tEnt), guiScale, lawSeed + 0.53)
                             * smoothstep(podR * 0.78, podR * 1.02, rPod) * 0.72;
                }
                float cCore = max(mainCrack.x, podCrack.x);
                float cHalo = max(mainCrack.y, podCrack.y);
                float cSafe = mix(1.0, 0.54, textInterior) * (1.0 - podCoreClear * 0.88);
                // 裂纹两侧微小冰面阶跃位移，让背景格子沿裂痕真的出现“劈缝错位”！
                totalDispPx += radDir * (cCore * 3.2 * guiScale * crackGrow * cSafe);

                // 原点极冷白针凝核 + 细微六芒霜花蓄势
                float preCore = exp(-(distO * distO) / max(24.0 * guiScale * guiScale, 10.0)) * crackGrow * 0.82;
                float hexSeed = stSafePow(abs(cos(angO * 3.0)), 14.0) * exp(-distO / max(36.0 * guiScale, 16.0)) * crackGrow * 0.65;

                fxLight += (cWhite * (cCore * 1.18 + preCore + hexSeed * 0.75)
                          + cCyan  * (cHalo * 0.92 + cCore * 0.42 + hexSeed * 0.45)) * (crackGrow * cSafe);
            }
        }

        // =========================================================================================
        // 第三幕 (0.83~2.25s)：冲击波窄带冰片爆碎错位 + 单侧镜面冰棱 + 8 芒雪晶星 + 20 霜钻星链星座 + 黑洞重燃
        // =========================================================================================
        if (st > -0.015) {
            float shatterGlobal = smoothstep(-0.015, 0.018, st) * (1.0 - smoothstep(1.12, 1.41, st)) * intensity;

            // 3.1 冲击波前沿窄带 Voronoi 冰片爆碎错位（只闪过单侧受光 1px 钻石冰棱，0.36s 内彻底利落消退，绝不留任何网感！）
            float arriveTime = max(distO - 22.0 * guiScale, 0.0) / max(1240.0 * guiScale, 1.0);
            float localAge = st - arriveTime;
            if (localAge > 0.0 && localAge < 0.46) {
                float kick = smoothstep(0.0, 0.022, localAge) * exp(-localAge * 7.2) * intensity;
                vec2 vorUv = (pPx - LawOrigin.xy) / max(96.0 * guiScale, 52.0);
                vec4 fac = evalShatterFacet(vorUv, lawSeed);
                float fEdge = fac.z;
                float fHash = fac.w;

                // 真实碎冰片独立径向错位（外域 8~13 GUI px 清晰撕开 JEI/箱子/浑天仪；正文区严格限幅 2px 保清晰）
                float shardAng = angO + (fHash - 0.5) * 0.85;
                vec2 shardDir = vec2(cos(shardAng), sin(shardAng));
                float shardMag = mix(8.5, 13.0, fract(fHash * 7.13)) * mix(1.0, 0.22, textInterior) * (1.0 - podCoreClear * 0.75);
                totalDispPx += shardDir * (shardMag * guiScale * kick);
                chromaVecPx += shardDir * (kick * mix(2.1, 0.6, textInterior) * guiScale);

                // 单侧受光 1px 钻石冰棱切光（仅点亮朝向光源的局部碎裂棱，彻底消除闭合渔网感！）
                float specSide = smoothstep(0.18, 0.88, dot(fac.xy, normalize(vec2(-0.62, 0.78))));
                float sharpBevel = exp(-pow(fEdge / 0.013, 2.0)) * specSide * kick;
                float shardFlash = smoothstep(0.72, 0.98, sin(fHash * 43.7 + localAge * 18.0) * 0.5 + 0.5)
                                 * smoothstep(0.02, 0.16, fEdge) * kick * 0.18 * (1.0 - textInterior * 0.78);
                fxLight += (cWhite * (sharpBevel * 0.92) + cCyan * (sharpBevel * 0.42 + shardFlash))
                         * mix(1.0, 0.42, textInterior) * (1.0 - podCoreClear * 0.82);
            }

            // 3.2 破冰解冻主冲击波（清晰划分内侧彩色解冻现实 vs 外侧 0.00K 冰封深空）
            if (st >= 0.0 && st < 0.88) {
                float dShock = abs(distO - shatterFrontR);
                float shockEnv = smoothstep(0.0, 0.022, st) * exp(-st * 2.55) * intensity;
                float shockCore = exp(-pow(dShock / max(2.0 * guiScale, 1.25), 2.0));
                float shockHalo = exp(-dShock / max(13.0 * guiScale, 6.0)) * 0.38;

                float rSub = st * 720.0 * guiScale + 12.0 * guiScale;
                float dSub = abs(distO - rSub);
                float subCore = exp(-pow(dSub / max(1.45 * guiScale, 1.0), 2.0)) * 0.56;
                fxLight += (cWhite * (shockCore * 0.94 + subCore * 0.54)
                          + cCyan  * (shockHalo + subCore * 0.48)) * shockEnv * mix(1.0, 0.56, textInterior);
            }

            // 3.3 「熵灭视界」8 芒解析雪晶衍射星 + 贯屏水平熵灭细针（0.84~1.38s，刀锋低占空绝不糊字）
            float starEnv = smoothstep(-0.01, 0.020, st) * exp(-max(st, 0.0) * 4.2) * intensity;
            if (starEnv > 0.002) {
                float hBlade = exp(-abs(relO.y) / max(1.15 * guiScale, 0.85) - abs(relO.x) / max(360.0 * guiScale, 155.0));
                float vBlade = exp(-abs(relO.x) / max(1.10 * guiScale, 0.85) - abs(relO.y) / max(145.0 * guiScale, 62.0)) * 0.84;
                vec2 dp45 = vec2(relO.x + relO.y, relO.x - relO.y) * 0.70710678;
                float dBlade = (exp(-abs(dp45.x) / max(0.92 * guiScale, 0.78) - abs(dp45.y) / max(96.0 * guiScale, 42.0))
                              + exp(-abs(dp45.y) / max(0.92 * guiScale, 0.78) - abs(dp45.x) / max(96.0 * guiScale, 42.0))) * 0.74;
                // 中心精致 60° 雪晶几何小环
                float crystalRing = exp(-pow((distO - (18.0 + max(st, 0.0) * 65.0) * guiScale) / max(1.3 * guiScale, 0.9), 2.0))
                                  * (0.55 + 0.45 * cos(angO * 6.0)) * 0.78;
                float sCore = exp(-(distO * distO) / max(26.0 * guiScale * guiScale, 12.0));
                float safeStar = mix(1.0, 0.66, textInterior);
                fxLight += (cWhite * (hBlade * 1.02 + vBlade * 0.85 + dBlade * 0.68 + crystalRing * 0.65 + sCore * 0.96)
                          + cCyan  * (hBlade * 0.56 + vBlade * 0.44 + dBlade * 0.52 + crystalRing * 0.55)) * (starEnv * safeStar);
            }

            // 3.4 右侧黑洞观测舱破冰重燃爆闪（与黑洞加速苏醒同步）
            if (PodBox.w > 0.5 && st >= 0.0 && st < 0.72) {
                float pEnv = smoothstep(0.0, 0.028, st) * exp(-st * 3.8) * intensity;
                float rRelight = podR * (0.94 + st * 2.05);
                float dRel = abs(rPod - rRelight);
                float relCore = exp(-pow(dRel / max(2.1 * guiScale, 1.3), 2.0));
                float relHalo = exp(-dRel / max(10.5 * guiScale, 4.8)) * 0.36;
                float pSpoke = exp(-abs(relPod.y) / max(1.05 * guiScale, 0.85) - abs(relPod.x) / max(podR * 2.25, 76.0)) * exp(-st * 6.2);
                fxLight += (cWhite * (relCore * 0.86 + pSpoke * 0.88) + cCyan * (relHalo + relCore * 0.45 + pSpoke * 0.48)) * pEnv;
            }

            // 3.5 20 枚漂浮四芒霜钻 + 解析最近邻「Starlink 星座几何连线」
            if (shatterGlobal > 0.002 && st > 0.002) {
                vec2 pts[20];
                vec3 rnds[20];
                float starAlpha = smoothstep(0.0, 0.042, st) * (1.0 - smoothstep(0.90, 1.40, st)) * intensity;
                float linkFade = smoothstep(0.05, 0.20, st) * (1.0 - smoothstep(0.84, 1.32, st)) * intensity;

                for (int i = 0; i < 20; i++) {
                    pts[i] = evalCryoDiamondPos(i, st, LawOrigin.xy, PodBox.xy, PodBox.w, guiScale, lawSeed, rnds[i]);
                    vec2 dp = pPx - pts[i];
                    float d2 = dot(dp, dp);
                    float maxBox = 48.0 * guiScale;
                    if (d2 < maxBox * maxBox) {
                        float gs = guiScale * mix(0.72, 1.32, rnds[i].z);
                        float rot = st * mix(-2.2, 2.2, rnds[i].x) + rnds[i].y * ST_TAU;
                        float csR = cos(rot);
                        float snR = sin(rot);
                        vec2 rp = vec2(dp.x * csR - dp.y * snR, dp.x * snR + dp.y * csR);

                        float diamD = abs(rp.x) + abs(rp.y);
                        float diamBody = exp(-pow(diamD / max(2.9 * gs, 1.7), 2.0));
                        float cross4 = exp(-abs(rp.x) / max(0.82 * gs, 0.70) - abs(rp.y) / max(16.5 * gs, 7.5))
                                     + exp(-abs(rp.y) / max(0.82 * gs, 0.70) - abs(rp.x) / max(16.5 * gs, 7.5));
                        float haloS = exp(-sqrt(d2) / max(9.0 * gs, 4.2)) * 0.26;
                        float tw = 0.74 + 0.26 * sin(st * 11.5 + rnds[i].z * ST_TAU);

                        float dSafe = mix(1.0, 0.64, textInterior);
                        vec3 dCol = mix(cCyan, cWhite, smoothstep(0.24, 0.86, rnds[i].z));
                        fxLight += (cWhite * (diamBody * 1.18 + cross4 * 0.76) + dCol * (cross4 * 0.44 + haloS))
                                 * (tw * starAlpha * dSafe);
                    }
                }

                // Starlink 星座连线：纤细精准的切伦科夫几何星图
                if (linkFade > 0.005) {
                    float minLinkD = 32.0 * guiScale;
                    float maxLinkD = 160.0 * guiScale;
                    vec3 linkAccum = vec3(0.0);
                    for (int i = 0; i < 20; i++) {
                        int j1 = (i + 1) % 20;
                        int j2 = (i + 3) % 20;
                        int j3 = (i + 5) % 20;

                        for (int k = 0; k < 3; k++) {
                            int j = (k == 0) ? j1 : ((k == 1) ? j2 : j3);
                            if (j <= i) {
                                continue;
                            }
                            vec2 a = pts[i];
                            vec2 b = pts[j];
                            float segLen = length(b - a);
                            if (segLen < minLinkD || segLen > maxLinkD) {
                                continue;
                            }
                            vec2 bMin = min(a, b) - vec2(8.0 * guiScale);
                            vec2 bMax = max(a, b) + vec2(8.0 * guiScale);
                            if (pPx.x < bMin.x || pPx.x > bMax.x || pPx.y < bMin.y || pPx.y > bMax.y) {
                                continue;
                            }
                            float dSeg = sdSegment2(pPx, a, b);
                            float distWeight = smoothstep(maxLinkD, minLinkD * 1.35, segLen);
                            float lineCore = exp(-pow(dSeg / max(0.80 * guiScale, 0.68), 2.0));
                            float lineGlow = exp(-dSeg / max(3.5 * guiScale, 1.9)) * 0.24;
                            linkAccum += mix(cCyan, cIceWhite, 0.48) * ((lineCore * 0.52 + lineGlow) * distWeight);
                        }
                    }
                    fxLight += linkAccum * (linkFade * mix(1.0, 0.46, textInterior));
                }
            }
        }
    }

    // ── 一致控制流安全采样（无分支导数安全 + 四边防护） ──
    float edgePx = min(min(pPx.x, OutSize.x - pPx.x), min(pPx.y, OutSize.y - pPx.y));
    float borderTaper = smoothstep(0.0, 14.0 * guiScale, edgePx);
    vec2 invSize = 1.0 / max(OutSize, vec2(1.0));
    vec2 uvDisp = totalDispPx * invSize * borderTaper;
    vec2 uvChroma = chromaVecPx * invSize * borderTaper;

    vec2 uvR = clamp(texCoord + uvDisp - uvChroma * 0.70, vec2(0.001), vec2(0.999));
    vec2 uvG = clamp(texCoord + uvDisp, vec2(0.001), vec2(0.999));
    vec2 uvB = clamp(texCoord + uvDisp + uvChroma * 1.05, vec2(0.001), vec2(0.999));

    vec4 baseG = texture(Sampler0, uvG);
    vec3 sceneRgb = vec3(
        texture(Sampler0, uvR).r,
        baseG.g,
        texture(Sampler0, uvB).b
    );
    sceneRgb = max(stSanitize(sceneRgb), vec3(0.0));

    // 色散洋红硬防护（严守 0% 粉紫铁律）
    float rbMin = min(sceneRgb.r, sceneRgb.b);
    float magExcess = max(rbMin * 0.76 - sceneRgb.g, 0.0) * step(0.0005, length(uvChroma));
    sceneRgb.g += magExcess * 1.05;

    // 绝对零度全屏抽色改写（抽离暖色热量，压入深邃极夜深靛冰蓝）
    float desatClamped = stSaturate(coldDesat);
    if (desatClamped > 0.002) {
        float lum = stLuma(sceneRgb);
        vec3 cryoTint = mix(vec3(lum), sceneRgb, 0.14) * vec3(0.46, 0.78, 1.16);
        cryoTint = mix(cryoTint, cDeepIce + cCyan * (lum * 0.28), 0.26);
        sceneRgb = mix(sceneRgb, cryoTint, desatClamped);
    }

    float fogClamped = stSaturate(iceFog);
    if (fogClamped > 0.002) {
        sceneRgb = mix(sceneRgb, mix(cDeepIce * 1.5, cRoyal * 0.36, 0.45), fogClamped * 0.30);
    }

    // 软肩部色调保护 + 蓝噪防色带
    vec3 calmFx = fxLight / (vec3(1.0) + max(fxLight - vec3(0.72), vec3(0.0)) * 0.90);
    vec3 finalRgb = stSaturate3(stSanitize(sceneRgb + calmFx));
    finalRgb = stDither8Blue(finalRgb, Sampler1, gl_FragCoord.xy, 0.0);

    float fxPeak = max(calmFx.r, max(calmFx.g, calmFx.b));
    float outAlpha = max(baseG.a, stSaturate(desatClamped * 0.35 + fxPeak));
    fragColor = vec4(finalRgb, outAlpha);
}
