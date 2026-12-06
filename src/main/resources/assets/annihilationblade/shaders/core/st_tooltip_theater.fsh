#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// 星穹引擎 Step 8.3 终极剧场版：锁定态全屏「极夜观测剧场 × 视差深空星尘 × 引力弯折切伦科夫流星群」
//   作为 Pass -2 严格在 Pass -1（外域大浑天仪）与 Pass 0（局部拷屏）之前绘制于全屏主 FBO：
//     1. 中心通透极夜观测剧场暗角：面板周围保留高通透度保护液态玻璃对箱子格子的折射，四周优雅压暗
//        把嘈杂白桦树与草坪推入远景景深；
//     2. 双层鼠标 3D 视差远景星尘与 4 芒呼吸星粒（极克制点缀四周深空，绝不杂乱）；
//     3. 8 槽真实物理弯曲轨迹流星群（Java 端经弱场史瓦西引力积分生成 head/ctrl/tail 二次贝塞尔曲线）：
//        - 整体由屏幕左上角斜贯右下角打破原地画圈封闭感；
//        - 掠过液态玻璃面板背后时经 Pass 0 截屏，穿过玻璃厚倒角自动真实折断并泛起 RGB 微色散；
//        - 轨道擦近右上角黑洞观测舱的流星受真实黑洞引力弯折成优雅弧线，并在近星点潮汐增亮！
// =================================================================================================

uniform sampler2D Sampler0; // 64×64 Void-and-Cluster 蓝噪声（防全屏暗角 8-bit 阶梯色带）

uniform vec2 OutSize;        // 全屏物理像素尺寸 (fbW, fbH)
uniform vec4 TheaterMeta;    // x=theaterAlpha(0..1), y=guiScale, z=timeSec, w=meteorCount(0..8)
uniform vec4 FocusGeom;      // xy=主面板中心物理像素, zw=主面板半宽高物理像素
uniform vec4 CursorParallax; // xy=光标归一化偏移(-1..1), z=podCaptureFlash(0..1), w=reserved
uniform vec4 PodAttractor;   // xy=黑洞观测舱中心物理像素, z=观测舱外半径物理像素, w=hasPod(0..1)
uniform vec4 LawMeta;        // x=lawType(0..6), y=lawProgress(0..1), z=lawIntensity(0..1), w=lawSeed
uniform vec4 LawOrigin;      // xy=法则原点全屏物理像素, zw=GL Y-up 特征方向向量

// 由 Java 端 GL20.glUniform4fv 上传的 16 槽二次贝塞尔弯曲流星轨迹（原点全屏左下 Y-up 物理像素）
uniform vec4 MeteorA[16];    // xy=headPx, zw=tailPx
uniform vec4 MeteorB[16];    // xy=ctrlPx（弯曲中点）, z=intensity(<=0禁用), w=colorTint(0=星白,0.5=冰青,1.0=星金)

in vec2 texCoord;
out vec4 fragColor;

// 二次贝塞尔曲线求值：t=0 为流星头，t=1 为流星尾
vec2 evalQuadBezier(vec2 p0, vec2 p1, vec2 p2, float t) {
    float omt = 1.0 - t;
    return p0 * (omt * omt) + p1 * (2.0 * omt * t) + p2 * (t * t);
}

// 点到线段的精确距离及局部参数 [0,1]
vec2 distToSegWithT(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-4), 0.0, 1.0);
    return vec2(length(pa - ba * h), h);
}

// 评估单颗弯曲轨迹切伦科夫流星（6 段平滑拟合二次贝塞尔曲线）：返回 vec3(headSpark, tailCore, tailGlow)
vec3 evalCurvedMeteor(vec2 pPx, vec2 headPx, vec2 ctrlPx, vec2 tailPx, float guiScale, float sizeScale) {
    // 快速外接包围盒剔除（95%+ 像素零曲线迭代！）
    float pad = 28.0 * guiScale * sizeScale;
    vec2 bMin = min(headPx, min(ctrlPx, tailPx)) - vec2(pad);
    vec2 bMax = max(headPx, max(ctrlPx, tailPx)) + vec2(pad);
    if (pPx.x < bMin.x || pPx.x > bMax.x || pPx.y < bMin.y || pPx.y > bMax.y) {
        return vec3(0.0);
    }

    float minD = 1.0e6;
    float bestT = 1.0;
    vec2 prev = headPx;
    const int SEGS = 6;
    const float INV_S = 1.0 / float(SEGS);
    for (int s = 1; s <= SEGS; s++) {
        float t1 = float(s) * INV_S;
        vec2 cur = evalQuadBezier(headPx, ctrlPx, tailPx, t1);
        vec2 dt = distToSegWithT(pPx, prev, cur);
        if (dt.x < minD) {
            minD = dt.x;
            bestT = (float(s - 1) + dt.y) * INV_S;
        }
        prev = cur;
    }

    // 沿尾迹由头向尾自然收细与指数暗淡衰减（近景主流星饱满亮丽，远景细流星纤细丝绸，拉出纵深层次）
    float taper = mix(1.48, 0.28, bestT) * guiScale * sizeScale;
    float alongFade = exp(-bestT * 1.95) * (1.0 - smoothstep(0.82, 1.0, bestT));
    float core = exp(-pow(minD / max(taper, 0.60), 2.0)) * alongFade;
    float glow = exp(-minD / max(taper * 4.6, 2.8)) * alongFade * 0.78;

    // 流星前端针尖恒星白热核 + 微小斜向四芒星闪
    vec2 hd = pPx - headPx;
    float hLen = length(hd);
    float gs = guiScale * sizeScale;
    float headCore = exp(-(hLen * hLen) / max(5.2 * gs * gs, 2.6));
    float headHalo = exp(-hLen / max(11.5 * gs, 5.5)) * 0.56;
    float flare = (exp(-abs(hd.x) / max(0.82 * gs, 0.6) - abs(hd.y) / max(9.5 * gs, 4.5))
                 + exp(-abs(hd.y) / max(0.82 * gs, 0.6) - abs(hd.x) / max(9.5 * gs, 4.5))) * 0.72;
    float headSpark = headCore * 1.45 + headHalo + flare;

    return vec3(headSpark, core, glow);
}

// 评估一层视差远景微星尘
vec3 evalParallaxStars(vec2 pPx, vec2 shiftPx, float cellGuiPx, float guiScale, float timeSec, float seedZ, float densityGate) {
    float cellPx = max(cellGuiPx * guiScale, 24.0);
    vec2 q = pPx + shiftPx;
    vec2 id = floor(q / cellPx);
    vec2 loc = fract(q / cellPx) - 0.5;
    vec3 rnd = stHash33(vec3(id, seedZ));
    if (rnd.x < densityGate) {
        return vec3(0.0);
    }
    vec2 sp = (loc - (rnd.yz - 0.5) * 0.56) * cellPx;
    float d = length(sp);
    float tw = 0.40 + 0.60 * sin(timeSec * (1.2 + rnd.y * 2.1) + rnd.z * ST_TAU);
    float core = exp(-(d * d) / max(1.35 * guiScale * guiScale, 1.0));
    float crossS = (exp(-abs(sp.x) / (0.55 * guiScale) - abs(sp.y) / (4.2 * guiScale))
                  + exp(-abs(sp.y) / (0.55 * guiScale) - abs(sp.x) / (4.2 * guiScale))) * 0.42 * step(0.92, rnd.x);
    vec3 col = mix(vec3(0.24, 0.84, 1.00), mix(vec3(0.96, 0.99, 1.00), vec3(1.00, 0.82, 0.42), step(0.86, rnd.z)), smoothstep(densityGate, 0.99, rnd.y));
    return col * ((core + crossS) * tw);
}

void main() {
    float theaterAlpha = stSaturate(TheaterMeta.x);
    if (theaterAlpha <= 0.002) {
        fragColor = vec4(0.0);
        return;
    }

    vec2 pPx = texCoord * OutSize;
    float guiScale = max(TheaterMeta.y, 1.0);
    float timeSec = TheaterMeta.z;
    int meteorCount = clamp(int(TheaterMeta.w + 0.5), 0, 16);
    int lawType = clamp(int(LawMeta.x + 0.5), 0, 6);
    float lawProg = stSaturate(LawMeta.y);
    float lawInten = stSaturate(LawMeta.z);
    float lawSeed = LawMeta.w;

    // ── 1. 中心通透、四周深邃的极夜观测剧场暗角（将白桦树与嘈杂环境优雅推入景深远方） ──
    vec2 relFocus = (pPx - FocusGeom.xy) / max(OutSize * 0.52, vec2(128.0));
    float rFocus = length(relFocus);
    // 面板正背后仅极轻压暗 14%（完整保留箱子格子给液态玻璃折射！），四周渐沉至 56% 极夜深空
    float vigCurve = smoothstep(0.22, 1.28, rFocus);
    float screenEdge = length((texCoord - 0.5) * vec2(1.15, 1.05));
    float vig = mix(0.14, 0.56, stSaturate(vigCurve * 0.72 + smoothstep(0.32, 0.98, screenEdge) * 0.42));

    // Step 8.5：宇宙法则全屏剧场层前期调制（真空衰变内吸加深极夜张力、宇宙弦切全屏对决压暗、曲率星野轻偏折）
    vec2 starWarpPx = vec2(0.0);
    if (lawType == 5 && lawInten > 0.005) {
        float tVac = lawProg * 2.60;
        float vacTension = smoothstep(0.0, 0.16, tVac) * (1.0 - smoothstep(0.55, 0.74, tVac));
        vig = stSaturate(vig + 0.18 * vacTension);
    } else if (lawType == 2 && lawInten > 0.005) {
        // 宇宙弦切（1.95s 同步）：连斩织网蓄势至主刀劈开定格期间适当压深极夜对比度，令后续全屏切裂光刃与黑曜暗隙更锋利
        float tStr = lawProg * 1.95;
        float cutTension = smoothstep(0.05, 0.35, tStr) * (1.0 - smoothstep(1.24, 1.65, tStr));
        vig = stSaturate(vig + 0.15 * cutTension * lawInten);
    } else if (lawType == 1 && lawInten > 0.005) {
        vec2 relL = pPx - LawOrigin.xy;
        float distL = length(relL);
        float angL = stSafeAtan(relL.y, relL.x);
        float rWave = lawProg * 560.0 * guiScale;
        float shell = exp(-pow((distL - rWave) / max(36.0 * guiScale, 18.0), 2.0)) * lawInten;
        float quad = cos(2.0 * angL - lawSeed * ST_TAU);
        vec2 radDir = (distL > 1.0) ? (relL / distL) : vec2(1.0, 0.0);
        starWarpPx = radDir * (shell * quad * 14.0 * guiScale);
    }

    // 左上角流星群起源方向泛起一抹极其克制的切伦科夫深蓝极光雾气（点题左上天幕来源）
    vec2 tlDelta = texCoord - vec2(0.06, 0.94);
    float tlGlow = exp(-dot(tlDelta, tlDelta) * 4.2) * 0.14;
    vec3 theaterBg = mix(vec3(0.005, 0.012, 0.036), vec3(0.014, 0.044, 0.112), vigCurve * 0.55)
                   + vec3(0.06, 0.34, 0.68) * tlGlow;

    // ── 2. 双层鼠标 3D 视差远景星尘（四周深空轻微呼吸闪烁，避开中心高密文字区过度抢眼） ──
    float starRegion = 0.25 + 0.75 * smoothstep(0.26, 0.85, rFocus);
    vec2 parA = -CursorParallax.xy * (10.0 * guiScale) + starWarpPx * 0.65;
    vec2 parB = -CursorParallax.xy * (22.0 * guiScale) + starWarpPx;
    vec3 stars = evalParallaxStars(pPx, parA, 58.0, guiScale, timeSec, 19.3, 0.76) * 0.42
               + evalParallaxStars(pPx, parB, 84.0, guiScale, timeSec * 1.15, 61.7, 0.84) * 0.58;
    stars *= starRegion;

    // ── 3. 16 槽真实物理弯曲轨迹「切伦科夫流星群」（支持穿透液态玻璃折射 + 右上黑洞引力弯折 + 远近景粗细分级） ──
    vec3 meteorRgb = vec3(0.0);
    vec3 cWhite = vec3(0.96, 0.99, 1.00);
    vec3 cCyan  = vec3(0.14, 0.90, 1.00);
    vec3 cRoyal = vec3(0.18, 0.48, 1.00);
    vec3 cGold  = vec3(1.00, 0.80, 0.36);

    for (int i = 0; i < 16; i++) {
        if (i >= meteorCount) {
            break;
        }
        vec4 ma = MeteorA[i];
        vec4 mb = MeteorB[i];
        float inten = mb.z;
        if (inten <= 0.005) {
            continue;
        }
        float sizeScale = clamp(0.66 + inten * 0.38, 0.70, 1.22);
        vec3 m = evalCurvedMeteor(pPx, ma.xy, mb.xy, ma.zw, guiScale, sizeScale);
        if (m.x + m.y + m.z <= 0.001) {
            continue;
        }
        float tint = stSaturate(mb.w);
        vec3 tailHue = (tint < 0.5)
            ? mix(cWhite, cCyan, tint * 2.0)
            : mix(cCyan, cGold, (tint - 0.5) * 2.0);
        meteorRgb += (cWhite * m.x + mix(tailHue, cWhite, 0.42) * m.y + tailHue * m.z) * inten;
    }

    // 黑洞捕获流星时在观测舱外圈爆出一圈极细的切伦科夫吸积微闪
    float capFlash = stSaturate(CursorParallax.z);
    if (capFlash > 0.005 && PodAttractor.w > 0.5) {
        float dPod = length(pPx - PodAttractor.xy);
        float ringR = PodAttractor.z * (1.06 + (1.0 - capFlash) * 0.38);
        float flashRing = exp(-pow((dPod - ringR) / max(5.5 * guiScale, 3.5), 2.0)) * capFlash;
        meteorRgb += mix(cCyan, cGold, 0.45) * (flashRing * 0.95);
    }

    // ── 3.5 Step 8.5：5+1「宇宙法则」全屏剧场微缩奇观（纯深空蓝青金白，0% 粉紫） ──
    vec3 lawTheaterRgb = vec3(0.0);
    if (lawType > 0 && lawInten > 0.004) {
        vec2 relL = pPx - LawOrigin.xy;
        float distL = length(relL);
        float angL = stSafeAtan(relL.y, relL.x);

        if (lawType == 1) {
            // Ⅰ. 曲率撕裂 2.0（2.35s 同步）：由 Pass 4 st_tooltip_curvature 主导全屏弯曲时空网格、三虫洞撕裂阵与三源干涉，
            //    剧场底景层在第一幕波涌与第四幕 1.42s 三点齐爆时铺设克制深空双极余辉
            float tCurv = lawProg * 2.35;
            float quadMod = 0.62 + 0.38 * cos(2.0 * angL - lawSeed * ST_TAU);
            float farFade = 1.0 - smoothstep(460.0 * guiScale, 760.0 * guiScale, distL);
            if (tCurv < 0.80) {
                float rW1 = (24.0 + tCurv * 640.0) * guiScale;
                float d1 = distL - rW1;
                float env1 = smoothstep(0.0, 0.06, tCurv) * (1.0 - smoothstep(0.52, 0.80, tCurv));
                float lead1 = exp(-pow((d1 - 5.0 * guiScale) / max(9.0 * guiScale, 4.5), 2.0));
                float trail1 = exp(-pow((d1 + 9.0 * guiScale) / max(16.0 * guiScale, 8.0), 2.0));
                lawTheaterRgb += (cCyan * (lead1 * 0.34) + cGold * (trail1 * 0.20)) * quadMod * farFade * env1 * lawInten;
            }
            if (tCurv >= 1.40) {
                float st = tCurv - 1.42;
                float env3 = smoothstep(-0.02, 0.04, st) * exp(-max(st, 0.0) * 2.05);
                float rW3 = (22.0 + max(st, 0.0) * 680.0) * guiScale * (1.0 + 0.08 * cos(2.0 * angL - lawSeed * ST_TAU));
                float d3 = abs(distL - rW3);
                float g3 = exp(-pow(d3 / max(12.0 * guiScale, 6.0), 2.0)) * 0.32;
                lawTheaterRgb += mix(cGold, cCyan, 0.5 + 0.5 * cos(2.0 * angL - lawSeed * ST_TAU)) * (g3 * farFade * env3 * lawInten);
            }
        } else if (lawType == 2) {
            // Ⅱ. 宇宙弦切（1.95s 同步）：由 Pass 4 st_tooltip_slice 主导全屏多刀空间斩裂与主刀定格，
            //    剧场底景层负责主刀落点引力微光晕 + 1.35s 咔哒收刀后贯穿星野的 < O > 深空余波
            float tStr = lawProg * 1.95;
            vec2 mDir = normalize(LawOrigin.zw + vec2(1.0e-5, 0.0));
            vec2 mPerp = vec2(-mDir.y, mDir.x);
            vec2 mOrigin = mix(LawOrigin.xy, FocusGeom.xy, 0.42);
            vec2 mRel = pPx - mOrigin;
            float along = dot(mRel, mDir);
            float across = dot(mRel, mPerp);
            float mDist = length(mRel);

            float auraEnv = smoothstep(0.58, 0.68, tStr) * (1.0 - smoothstep(1.25, 1.58, tStr));
            float corridorGlow = exp(-abs(across) / max(46.0 * guiScale, 20.0)) * auraEnv * 0.22;
            lawTheaterRgb += mix(cRoyal, cCyan, 0.45) * corridorGlow;

            if (tStr >= 1.34) {
                float st = tStr - 1.355;
                float snapEnv = smoothstep(-0.02, 0.04, st) * exp(-max(st, 0.0) * 2.35);
                float rWave = (28.0 + max(st, 0.0) * 420.0) * guiScale;
                float ellAng = stSafeAtan(across, along);
                float dWave = abs(mDist - rWave * (1.0 + 0.10 * cos(2.0 * ellAng)));
                float ringG = exp(-pow(dWave / max(9.0 * guiScale, 4.5), 2.0)) * 0.48;
                lawTheaterRgb += mix(cCyan, cGold, 0.35 + 0.35 * sin(2.0 * ellAng)) * (ringG * snapEnv);
            }
        } else if (lawType == 3) {
            // Ⅲ. 熵增蚀解（2.25s 同步）：由 Pass 4 st_tooltip_entropy 主导全屏 0.00K 热寂泡、Voronoi 冰晶爆碎与 20 霜钻星链；
            //    剧场底景层在 0.84s 破冰瞬间于星野深处同步荡出一圈清冽寒潮余波，避免双份霜钻重叠杂乱
            float tEnt = lawProg * 2.25;
            if (tEnt >= 0.82) {
                float st = tEnt - 0.84;
                float burstEnv = smoothstep(-0.02, 0.04, st) * exp(-max(st, 0.0) * 2.05);
                float rCryo = max(0.0, st) * 520.0 * guiScale + 24.0 * guiScale;
                float dCryo = abs(distL - rCryo);
                float cryoRing = exp(-pow(dCryo / max(11.0 * guiScale, 5.5), 2.0)) * 0.38;
                lawTheaterRgb += mix(cCyan, cWhite, 0.58) * (cryoRing * burstEnv * lawInten);
            }
        } else if (lawType == 4) {
            // Ⅳ. 伽马霆爆（3.40s 星穹龙骸炮阵同步）：由 Pass 4 st_tooltip_gamma 主导全屏 8 槽星穹龙首炮与核爆交叉奇点；
            //    剧场底景层在 2.14s 首爆与 2.38s 二次过载瞬间于远空同步荡出星金×冰青双外扩余波，1.98~2.14s 停拍期静默让位
            float tGam = lawProg * 3.40;
            float freezeQuiet = smoothstep(1.96, 2.01, tGam) * (1.0 - smoothstep(2.125, 2.155, tGam));
            float preAura = smoothstep(0.0, 0.20, tGam) * (1.0 - smoothstep(2.92, 3.36, tGam)) * (1.0 - freezeQuiet * 0.85);
            float edgeGlow = smoothstep(0.32, 0.96, length((texCoord - 0.5) * vec2(1.4, 1.2))) * 0.16 * preAura;
            float impRing = 0.0;
            if (tGam >= 2.12) {
                float st1 = tGam - 2.14;
                float rImp1 = (20.0 + max(st1, 0.0) * 760.0) * guiScale;
                impRing += exp(-pow((distL - rImp1) / max(15.0 * guiScale, 6.5), 2.0)) * exp(-max(st1, 0.0) * 2.05) * 0.42;
            }
            if (tGam >= 2.36) {
                float st2 = tGam - 2.38;
                float rImp2 = (18.0 + max(st2, 0.0) * 720.0) * guiScale;
                impRing += exp(-pow((distL - rImp2) / max(13.0 * guiScale, 6.0), 2.0)) * exp(-max(st2, 0.0) * 2.40) * 0.34;
            }
            lawTheaterRgb += (cGold * (edgeGlow * 0.65 + impRing * 0.84) + cCyan * (edgeGlow * 0.45 + impRing * 0.50)) * lawInten;
        } else if (lawType == 5) {
            // Ⅴ. 真空衰变·坍缩（2.95s 同步）：由 Pass 4 st_tooltip_vacuum 主导全屏向心拉伸、0.62~0.80s 瞬暗停拍、
            //    0.80s 超新星宇宙裂窗与 0.86s 全屏 6 波长棱镜重绘波；剧场底景层仅做极克制的远星呼应避免双波叠加洗白
            float tVac = lawProg * 2.95;
            if (tVac < 0.64) {
                float inU = stSaturate(tVac / 0.61);
                float inEnv = smoothstep(0.0, 0.10, tVac) * (1.0 - smoothstep(0.54, 0.64, tVac));
                float rIn = mix(420.0, 32.0, inU * inU) * guiScale;
                float ringIn = exp(-pow((distL - rIn) / max(14.0 * guiScale, 6.5), 2.0)) * 0.32;
                lawTheaterRgb += mix(cRoyal, cCyan, 0.45 + 0.35 * inU) * (ringIn * inEnv * lawInten);
            } else if (tVac >= 0.85) {
                float st = tVac - 0.86;
                float waveEnv = smoothstep(-0.01, 0.05, st) * exp(-max(st, 0.0) * 1.25);
                float rBase = max(st, 0.0) * 440.0 * guiScale + 14.0 * guiScale;
                float shockHalo = exp(-abs(distL - rBase) / max(26.0 * guiScale, 12.0)) * 0.24;
                lawTheaterRgb += mix(cCyan, cGold, 0.42) * (shockHalo * waveEnv * lawInten);
            }
        } else if (lawType == 6) {
            // 外部 SE/SA 通用共鸣：优雅双环切伦科夫涟漪
            float rG1 = (18.0 + lawProg * 360.0) * guiScale;
            float rG2 = (6.0 + lawProg * 280.0) * guiScale;
            float gRing = exp(-pow((distL - rG1) / max(7.0 * guiScale, 4.0), 2.0)) * 0.65
                        + exp(-pow((distL - rG2) / max(11.0 * guiScale, 5.0), 2.0)) * 0.35;
            lawTheaterRgb += mix(cCyan, cWhite, 0.35) * (gRing * lawInten);
        }
    }

    // ── 4. 合并极夜剧场压暗层、远景视差星尘、流星与宇宙法则全屏奇观，蓝噪防暗部阶梯色带 ──
    vec3 brightLayer = (stars + meteorRgb + lawTheaterRgb) * theaterAlpha;
    float brightPeak = max(brightLayer.r, max(brightLayer.g, brightLayer.b));
    float baseAlpha = stSaturate(vig * theaterAlpha);
    float outAlpha = stSaturate(baseAlpha + brightPeak * 0.85 * (1.0 - baseAlpha));
    vec3 outRgb = (outAlpha > 1.0e-4)
        ? (theaterBg * (vig * theaterAlpha) + brightLayer) / max(outAlpha, 0.02)
        : vec3(0.0);

    outRgb = outRgb / (vec3(1.0) + max(outRgb - vec3(0.86), vec3(0.0)) * 0.65);
    outRgb = stDither8Blue(stSaturate3(outRgb), Sampler0, gl_FragCoord.xy, 0.0);
    fragColor = vec4(outRgb, outAlpha);
}
