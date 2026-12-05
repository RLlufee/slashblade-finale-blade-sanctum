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

    // Step 8.5：宇宙法则全屏剧场层前期调制（真空衰变内吸加深极夜张力、宇宙弦切黑曜衬沟、曲率星野轻偏折）
    vec2 starWarpPx = vec2(0.0);
    float stringObsidian = 0.0;
    if (lawType == 5 && lawInten > 0.005) {
        float tVac = lawProg * 2.60;
        float vacTension = smoothstep(0.0, 0.16, tVac) * (1.0 - smoothstep(0.55, 0.74, tVac));
        vig = stSaturate(vig + 0.18 * vacTension);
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
            // Ⅰ. 曲率撕裂：双层四极引力波弧扫过全屏星野（前缘冰青蓝移 × 后缘星金红移）
            float quadMod = 0.62 + 0.38 * cos(2.0 * angL - lawSeed * ST_TAU);
            float rW1 = (24.0 + lawProg * 540.0) * guiScale;
            float rW2 = max(0.0, lawProg - 0.14) * 510.0 * guiScale;
            float d1 = distL - rW1;
            float lead1 = exp(-pow((d1 - 4.0 * guiScale) / max(7.5 * guiScale, 4.0), 2.0));
            float trail1 = exp(-pow((d1 + 8.0 * guiScale) / max(15.0 * guiScale, 7.0), 2.0));
            float w2 = exp(-pow((distL - rW2) / max(11.0 * guiScale, 5.0), 2.0)) * smoothstep(0.14, 0.24, lawProg);
            float farFade = 1.0 - smoothstep(420.0 * guiScale, 640.0 * guiScale, distL);
            lawTheaterRgb += (cCyan * (lead1 * 0.72) + cGold * (trail1 * 0.40) + cRoyal * (w2 * 0.48)) * quadMod * farFade * lawInten;
        } else if (lawType == 2) {
            // Ⅱ. 宇宙弦切：三拍居合黑曜镶边白热光刃 + 2 枚达朗贝尔扭结 + 0.38s < O > 拓扑崩断闭合弦环
            float tStr = lawProg * 1.65;
            vec2 dir = normalize(LawOrigin.zw + vec2(1.0e-5, 0.0));
            vec2 perp = vec2(-dir.y, dir.x);
            float along = dot(relL, dir);
            float across = dot(relL, perp);
            float absAcross = abs(across);
            float maxSpan = length(OutSize) * 0.85;
            float drawReach = smoothstep(0.0, 0.15, tStr) * maxSpan;
            float snapped = smoothstep(0.375, 0.41, tStr);
            float recoilGap = max(0.0, tStr - 0.38) * 540.0 * guiScale;
            float slashFade = 1.0 - smoothstep(0.38, 0.86, tStr);

            // 弦身掩码（崩断前贯通全屏，崩断后自中心撕开并向两端高速回弹）
            float spanMask = (1.0 - smoothstep(drawReach - 24.0 * guiScale, drawReach + 6.0 * guiScale, abs(along)))
                           * mix(1.0, smoothstep(recoilGap - 14.0 * guiScale, recoilGap + 8.0 * guiScale, abs(along)), snapped);

            // 黑曜镶边反差槽：令白热弦芯像划破夜空的真实奇点裂隙
            stringObsidian = exp(-absAcross / max(8.5 * guiScale, 4.0)) * spanMask * slashFade * 0.52;
            float stringCore = exp(-pow(absAcross / max(1.45 * guiScale, 1.0), 2.0)) * spanMask * slashFade;
            float stringGlow = exp(-absAcross / max(9.0 * guiScale, 4.5)) * spanMask * slashFade;
            vec3 ksCol = (across >= 0.0) ? cCyan : cGold;
            lawTheaterRgb += cWhite * (stringCore * 1.45) + ksCol * (stringGlow * 0.56);

            // 2 枚沿弦双向疾驰的达朗贝尔尖锐扭结（0~0.38s）
            if (tStr < 0.48) {
                float kDist = (26.0 + tStr * 560.0) * guiScale;
                float kFade = (1.0 - smoothstep(0.34, 0.46, tStr)) * smoothstep(0.0, 0.04, tStr);
                for (int k = 0; k < 2; k++) {
                    float ks = (k == 0) ? 1.0 : -1.0;
                    vec2 kp = vec2(along - ks * kDist, across);
                    float kd = length(kp);
                    float kCore = exp(-(kd * kd) / max(18.0 * guiScale * guiScale, 8.0));
                    float kFlare = (exp(-abs(kp.x) / (1.4 * guiScale) - abs(kp.y) / (22.0 * guiScale))
                                  + exp(-abs(kp.y) / (1.4 * guiScale) - abs(kp.x) / (22.0 * guiScale))) * 0.85;
                    lawTheaterRgb += mix(cWhite, cCyan, 0.35) * ((kCore * 1.25 + kFlare) * kFade);
                }
            }

            // 0.38s 拓扑崩断：< O > 闭合弦环 + 四极扩散涟漪 + 中心瞬闪
            if (tStr >= 0.37) {
                float st = tStr - 0.375;
                float snapEnv = smoothstep(0.0, 0.035, st) * exp(-st * 2.45);
                float rLoop = (14.0 + st * 310.0) * guiScale;
                float ellAng = stSafeAtan(across, along);
                float loopMod = rLoop * (1.0 + 0.14 * cos(2.0 * ellAng));
                float dLoop = abs(distL - loopMod);
                float loopCore = exp(-pow(dLoop / max(2.0 * guiScale, 1.3), 2.0));
                float loopGlow = exp(-dLoop / max(12.0 * guiScale, 6.0)) * 0.48;
                float centerFlash = exp(-distL / max(34.0 * guiScale, 16.0)) * exp(-st * 9.5);
                lawTheaterRgb += (cWhite * (loopCore * 1.15 + centerFlash * 1.25)
                                + mix(cCyan, cGold, 0.5 + 0.5 * sin(2.0 * ellAng)) * (loopGlow * 0.90)) * snapEnv;
            }
        } else if (lawType == 3) {
            // Ⅲ. 熵增蚀解：0~0.55s 极寒微雾，0.55s 寒霜晶尘爆散 + 12 枚四芒霜钻飞溅
            float tEnt = lawProg * 2.10;
            if (tEnt >= 0.52) {
                float st = tEnt - 0.55;
                float burstEnv = smoothstep(-0.03, 0.04, st) * exp(-max(st, 0.0) * 1.85);
                float rCryo = max(0.0, st) * 380.0 * guiScale + 18.0 * guiScale;
                float dCryo = abs(distL - rCryo);
                float cryoRing = exp(-pow(dCryo / max(8.5 * guiScale, 4.5), 2.0)) * 0.55;
                lawTheaterRgb += mix(cCyan, cWhite, 0.55) * (cryoRing * burstEnv);

                // 12 枚自芯片爆散飞向全屏深空的切伦科夫四芒霜钻
                for (int s = 0; s < 12; s++) {
                    vec3 rnd = stHash33(vec3(float(s) * 9.7, lawSeed * 43.1, 17.3));
                    float sAng = float(s) * (ST_TAU / 12.0) + (rnd.x - 0.5) * 0.28;
                    float spd = mix(140.0, 340.0, rnd.y) * guiScale;
                    float rad = (12.0 + max(st, 0.0) * spd * (1.0 - 0.16 * max(st, 0.0)));
                    vec2 sp = relL - vec2(cos(sAng), sin(sAng)) * rad;
                    float d2 = dot(sp, sp);
                    if (d2 < 900.0 * guiScale * guiScale) {
                        float gs = guiScale * mix(0.75, 1.25, rnd.z);
                        float core = exp(-d2 / max(6.5 * gs * gs, 3.0));
                        float cross4 = (exp(-abs(sp.x) / (0.85 * gs) - abs(sp.y) / (11.5 * gs))
                                      + exp(-abs(sp.y) / (0.85 * gs) - abs(sp.x) / (11.5 * gs))) * 0.78;
                        vec3 sCol = mix(cCyan, cWhite, smoothstep(0.25, 0.85, rnd.z));
                        lawTheaterRgb += sCol * ((core + cross4) * burstEnv * 0.95);
                    }
                }
            }
        } else if (lawType == 4) {
            // Ⅳ. 伽马霆爆：右上天顶轨道炮校准激光丝 → 0.24s 各向异性星金×星白耀斑与斜贯伽马光柱
            float tGam = lawProg * 1.95;
            vec2 zenithPx = OutSize * vec2(0.86, 0.90);
            vec2 zRel = pPx - zenithPx;
            float zDist = length(zRel);

            // 校准激光（0~0.34s）与高能伽马柱（0.22~1.05s）连接天顶与芯片原点
            vec2 segDt = distToSegWithT(pPx, zenithPx, LawOrigin.xy);
            float lockEnv = smoothstep(0.0, 0.06, tGam) * (1.0 - smoothstep(0.24, 0.34, tGam));
            float beamEnv = smoothstep(0.22, 0.26, tGam) * exp(-max(tGam - 0.24, 0.0) * 3.15);

            float aimLaser = exp(-pow(segDt.x / max(1.0 * guiScale, 0.8), 2.0)) * lockEnv;
            float beamCore = exp(-pow(segDt.x / max(3.0 * guiScale, 2.0), 2.0)) * beamEnv;
            float beamSheath = exp(-segDt.x / max(18.0 * guiScale, 9.0)) * beamEnv;
            lawTheaterRgb += mix(cGold, cWhite, 0.55) * (aimLaser * 0.75 + beamCore * 1.35)
                           + mix(cCyan, cGold, 0.62) * (beamSheath * 0.52);

            // 右上天顶星金×星白超级各向异性耀斑（水平电影拉伸星芒 + 柔和十字星光）
            float flareEnv = lockEnv * 0.42 + beamEnv * 1.25;
            float zCore = exp(-(zDist * zDist) / max(320.0 * guiScale * guiScale, 96.0));
            float zHalo = exp(-zDist / max(95.0 * guiScale, 42.0)) * 0.42;
            float anamorphic = exp(-abs(zRel.y) / max(2.2 * guiScale, 1.4) - abs(zRel.x) / max(220.0 * guiScale, 90.0)) * 0.95
                             + exp(-abs(zRel.x) / max(2.0 * guiScale, 1.2) - abs(zRel.y) / max(78.0 * guiScale, 36.0)) * 0.65;
            lawTheaterRgb += (cWhite * (zCore * 1.20 + anamorphic * 0.75) + cGold * (zHalo + anamorphic * 0.58)) * flareEnv;
        } else if (lawType == 5) {
            // Ⅴ. 真空衰变·坍缩：0~0.58s 向心收缩引力环，0.58s 全屏 6 波长深空棱镜现实重绘波
            float tVac = lawProg * 2.60;
            if (tVac < 0.60) {
                float inU = stSaturate(tVac / 0.56);
                float inEnv = smoothstep(0.0, 0.10, tVac) * (1.0 - smoothstep(0.46, 0.59, tVac));
                float rIn1 = mix(340.0, 22.0, inU * inU) * guiScale;
                float rIn2 = mix(460.0, 48.0, inU) * guiScale;
                float ringIn = exp(-pow((distL - rIn1) / max(9.0 * guiScale, 4.5), 2.0)) * 0.72
                             + exp(-pow((distL - rIn2) / max(15.0 * guiScale, 7.0), 2.0)) * 0.36;
                lawTheaterRgb += mix(cRoyal, cCyan, 0.45 + 0.40 * inU) * (ringIn * inEnv);
            }
            if (tVac >= 0.56) {
                float st = tVac - 0.58;
                float waveEnv = smoothstep(-0.02, 0.04, st) * exp(-max(st, 0.0) * 1.15);
                // 与 st_liquid_glass 严格统一波速 430*guiScale，使整道 6 波长棱镜环自外域无缝贯入液态玻璃！
                float rBase = max(st, 0.0) * 430.0 * guiScale;
                // 6 波长纯深空天文棱镜波前（深钴→皇家蓝→切伦科夫青→冰绿青→星白→天文星金，0% 粉紫）
                vec3 pSum = vec3(0.0);
                for (int b = 0; b < 6; b++) {
                    float bf = float(b) / 5.0;
                    float rb = rBase - (bf - 0.5) * (24.0 * guiScale);
                    float band = exp(-pow((distL - rb) / max(5.8 * guiScale, 3.2), 2.0));
                    vec3 bCol = (bf < 0.35) ? mix(vec3(0.06, 0.24, 0.94), cCyan, bf / 0.35)
                              : ((bf < 0.70) ? mix(cCyan, cWhite, (bf - 0.35) / 0.35)
                                             : mix(cWhite, cGold, (bf - 0.70) / 0.30));
                    pSum += bCol * (band * 0.42);
                }
                float shockHalo = exp(-abs(distL - rBase) / max(28.0 * guiScale, 14.0)) * 0.22;
                lawTheaterRgb += (pSum + mix(cCyan, cGold, 0.42) * shockHalo) * waveEnv;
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
    float baseAlpha = stSaturate((vig + stringObsidian) * theaterAlpha);
    float outAlpha = stSaturate(baseAlpha + brightPeak * 0.85 * (1.0 - baseAlpha));
    vec3 outRgb = (outAlpha > 1.0e-4)
        ? (theaterBg * (vig * theaterAlpha) + brightLayer) / max(outAlpha, 0.02)
        : vec3(0.0);

    outRgb = outRgb / (vec3(1.0) + max(outRgb - vec3(0.86), vec3(0.0)) * 0.65);
    outRgb = stDither8Blue(stSaturate3(outRgb), Sampler0, gl_FragCoord.xy, 0.0);
    fragColor = vec4(outRgb, outAlpha);
}
