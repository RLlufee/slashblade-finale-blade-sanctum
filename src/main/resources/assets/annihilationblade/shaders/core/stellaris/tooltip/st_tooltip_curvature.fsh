#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// 星穹引擎 Step 8.6 升格 2.0：法则 1「曲率撕裂（Curvature Rupture · 2.35s）」全屏三虫洞撕裂阵 Pass
//   彻底解放全屏空间尺度（纯深空蓝青金白 0% 粉紫，三虫洞精准布阵外域护字不挡正文）：
//     1. 第一幕 (0.00~0.54s)：全屏实时弯曲相对论时空经纬网格显影 + 阿库别瑞双极度规波推弯整屏网格与背景
//     2. 第二幕 (0.44~1.12s)：错时连开「三虫洞三角撕裂阵」（左外缘大虫洞 #0 / 右下 JEI 吞噬虫洞 #1 / 顶缘天穹虫洞 #2）
//                             每座皆具解析点质量引力透镜（θ_src = θ - θ_E²/θ 引力弧与倒立二次虚像）+ 64³ 螺旋吞光深渊
//                             + 通量守恒三重爱因斯坦环 + 双交叉 3D 倾斜约束光环，并以弯曲引力潮汐流桥串联芯片与右侧黑洞
//     3. 第三幕 (1.10~1.42s)：三奇点同步满弓高压捏缩 + 全屏边缘凝压与三道贯屏白热针芒蓄满势能
//     4. 第四幕 (1.42~2.35s)：三座虫洞同步崩断黑曜时空针裂缝合 + 3×2=6 道 GR 四极（cos 2θ）引力波全屏交错干涉折射！
// =================================================================================================

uniform sampler2D Sampler0; // 完整全屏前置合成缓冲（游戏/JEI背景 + Pass -2/-1 + Pass 3 液态玻璃与黑洞）
uniform sampler2D Sampler1; // 64×64 Void-and-Cluster 蓝噪声
uniform sampler3D Noise3D;  // 64³ 程序化可平铺 3D 噪声（Unit 12 静态绑定）

uniform vec2 OutSize;       // 全屏物理像素尺寸 (fbW, fbH)
uniform vec4 LawMeta;       // x=effectiveIntensity(0..1), y=lawProgress(0..1), z=guiScale, w=lawSeed
uniform vec4 LawOrigin;     // xy=法则原点全屏物理像素, zw=GL Y-up 特征方向
uniform vec4 PanelBox;      // xy=主面板中心物理像素, zw=主面板半宽高物理像素
uniform vec4 PodBox;        // xy=黑洞舱中心物理像素, z=黑洞舱外半径物理像素, w=hasPod(0..1)
uniform vec4 LawExtra;      // x=hasNoise3D(0/1), y=timeSec, z=frameIdx, w=bladePhase

in vec2 texCoord;
out vec4 fragColor;

float sdRoundedBox(vec2 p, vec2 halfExt, float r) {
    vec2 q = abs(p) - max(halfExt - vec2(r), vec2(1.0));
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

// 二次贝塞尔曲线近似最短距离与曲线进度 u ∈ [0,1]（用于弯曲引力潮汐流桥）
vec2 evalCurvedBridge(vec2 p, vec2 a, vec2 b, float bowPx, float guiScale) {
    vec2 ab = b - a;
    float len = max(length(ab), 1.0);
    vec2 dir = ab / len;
    vec2 perp = vec2(-dir.y, dir.x);
    vec2 rel = p - a;
    float u = clamp(dot(rel, dir) / len, 0.0, 1.0);
    float across = dot(rel, perp);
    // 优雅的弓形引力弯曲轨迹
    float curveOff = sin(u * ST_PI) * bowPx * guiScale;
    float d = abs(across - curveOff);
    // 两端平滑收束避免越过起终点露头
    float endDist = max(-dot(rel, dir), dot(rel, dir) - len);
    float totalD = (endDist > 0.0) ? length(vec2(d, endDist)) : d;
    return vec2(totalD, u);
}

// 与 st_tooltip_overlay.fsh 逐字符同步：按 lawSeed 沿主面板外域安全环带自由旋转部署三虫洞三角阵，
// 自动避让主面板中心正文、切向绕开卡冈图雅黑洞观测舱，并保障三座虫洞互不粘连、永不裁出屏幕！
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

    // 极端窄屏复检：若 clamp 将虫洞挤回正文内部，沿左右较空旷一侧推出
    vec2 relP = pos - panelC;
    if (abs(relP.x) < panelH.x * 0.90 && abs(relP.y) < panelH.y * 0.88) {
        float leftSpace = panelC.x - panelH.x;
        float rightSpace = outSize.x - (panelC.x + panelH.x);
        float side = (relP.x < 0.0 || leftSpace > rightSpace) ? -1.0 : 1.0;
        pos.x = clamp(panelC.x + side * (panelH.x + 36.0 * guiScale), margin.x, outSize.x - margin.x);
    }

    // 黑洞观测舱切向净空排斥（GL Y-up：黑洞靠上半屏时向下绕至空旷 JEI/外域，杜绝被右边框压回黑洞！）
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
    out float wOpenTime[3],
    out float wSeamTilt[3]
) {
    int perm = int(floor(fract(lawSeed * 7.13) * 3.0));
    float baseRe[3]   = float[3](64.0, 52.0, 44.0);
    float baseOpen[3] = float[3](0.44, 0.56, 0.68);
    float baseTilt[3] = float[3](0.46, -0.58, 0.22);
    for (int k = 0; k < 3; k++) {
        int pk = (k + perm) % 3;
        wMaxRe[k] = baseRe[pk];
        wOpenTime[k] = baseOpen[pk];
        wSeamTilt[k] = baseTilt[pk] + (fract(lawSeed * (5.7 + float(k) * 3.1)) - 0.5) * 0.72;
        wPos[k] = computeCurvatureWormholeRaw(k, lawSeed, panelC, panelH, podBox, outSize, guiScale, wMaxRe[k] * guiScale);
    }
    // 两轮成对分离 + 黑洞二次净空复检：确保任意种子下三座虫洞始终拉开宏阔跨屏大三角，绝不并排挤堆！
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

// 单座 3D 倾斜约束光环求值（致敬 Step 6.2 CurvatureCage 双交叉约束环）
float evalTiltedRing(vec2 rel, float rx, float ry, float tiltAng, float spinPhase, float guiScale) {
    float cs = cos(tiltAng);
    float sn = sin(tiltAng);
    vec2 lp = vec2(rel.x * cs + rel.y * sn, -rel.x * sn + rel.y * cs);
    float ell = length(vec2(lp.x / max(rx, 2.0), lp.y / max(ry, 2.0)));
    float dPx = abs(ell - 1.0) * min(rx, ry);
    float a = stSafeAtan(lp.y / max(ry, 1.0), lp.x / max(rx, 1.0));
    float dash = 0.42 + 0.58 * smoothstep(-0.15, 0.45, cos(a * 8.0 + spinPhase));
    float core = exp(-pow(dPx / max(1.15 * guiScale, 0.85), 2.0)) * dash;
    float glow = exp(-dPx / max(5.2 * guiScale, 2.5)) * dash * 0.28;
    return core + glow;
}

void main() {
    float intensity = stSaturate(LawMeta.x);
    float lawProg = stSaturate(LawMeta.y);
    float guiScale = max(LawMeta.z, 1.0);
    float lawSeed = LawMeta.w;
    float hasNoise3D = LawExtra.x;

    vec2 pPx = texCoord * OutSize;
    float tCurv = lawProg * 2.35;

    // 严格遵守纯深空蓝青金白色板（0% 粉紫）
    vec3 cWhite = vec3(0.96, 0.99, 1.00);
    vec3 cCyan  = vec3(0.12, 0.92, 1.00);
    vec3 cAqua  = vec3(0.30, 0.96, 0.96);
    vec3 cRoyal = vec3(0.08, 0.36, 0.98);
    vec3 cGold  = vec3(1.00, 0.80, 0.34);
    vec3 cAbyss = vec3(0.002, 0.006, 0.020);

    // 主面板正文保护区（三座虫洞均部署在外域与面板边缘，正文内部保持超低雾晕、文字 100% 锐利）
    vec2 relPanel = pPx - PanelBox.xy;
    float dPanel = sdRoundedBox(relPanel, max(PanelBox.zw, vec2(24.0 * guiScale)), 16.0 * guiScale);
    float textInterior = 1.0 - smoothstep(-24.0 * guiScale, -4.0 * guiScale, dPanel);
    float haloGuard = mix(1.0, 0.42, textInterior);
    float wireGuard = mix(1.0, 0.72, textInterior);

    vec2 relO = pPx - LawOrigin.xy;
    float distO = length(relO);
    vec2 radO = (distO > 0.5) ? (relO / distO) : vec2(1.0, 0.0);
    float angO = stSafeAtan(relO.y, relO.x);
    float seedPhase = lawSeed * ST_TAU;

    // ── 自适应计算全屏「三虫洞自由旋转外域三角撕裂阵」（每次触发角度、主次、顺序与景深均鲜活变化，护字避黑洞零裁边！） ──
    vec2 wPos[3];
    float wOpenTime[3];
    float wMaxRe[3];
    float wSeamTilt[3];
    resolveCurvatureTriad(lawSeed, PanelBox.xy, PanelBox.zw, PodBox, OutSize, guiScale, wPos, wMaxRe, wOpenTime, wSeamTilt);

    // 找出距离右侧黑洞观测舱最近的一座虫洞，供四体引力共振流桥自动连接
    int nearestPodK = 0;
    if (PodBox.w > 0.5) {
        float bestPodD = 1.0e9;
        for (int k = 0; k < 3; k++) {
            float dpk = length(wPos[k] - PodBox.xy);
            if (dpk < bestPodD) {
                bestPodD = dpk;
                nearestPodK = k;
            }
        }
    }
    float globalSpinFlip = (fract(lawSeed * 11.73) > 0.5) ? 1.0 : -1.0;

    vec2 totalDispPx = vec2(0.0);
    vec2 gridExtraDispPx = vec2(0.0);
    vec2 chromaVecPx = vec2(0.0);
    float abyssMask = 0.0;
    float outerDim = 0.0;
    float innerBlueShift = 0.0;
    vec3 fxLight = vec3(0.0);

    if (intensity > 0.002) {
        // =========================================================================================
        // 第一幕 (0.00~0.76s)：阿库别瑞双极度规推进波扫屏 + 芯片重力井起手漏斗
        // =========================================================================================
        if (tCurv < 0.84) {
            float waveR = (16.0 + tCurv * 640.0) * guiScale;
            float waveSig = (18.0 + tCurv * 18.0) * guiScale;
            float drW = distO - waveR;
            float quadW = 0.68 + 0.32 * cos(2.0 * angO - seedPhase);
            float waveEnv = exp(-(drW * drW) / max(2.0 * waveSig * waveSig, 1.0))
                          * smoothstep(0.0, 0.05, tCurv) * (1.0 - smoothstep(0.54, 0.82, tCurv)) * intensity;

            float dipolePush = -sin(clamp(drW / max(waveSig * 0.56, 5.0), -ST_PI, ST_PI)) * waveEnv * quadW;
            totalDispPx += radO * (dipolePush * 19.0 * guiScale * mix(1.0, 0.62, textInterior));
            chromaVecPx += radO * (waveEnv * quadW * 2.2 * guiScale);

            float crest = exp(-pow(drW / max(1.65 * guiScale, 1.1), 2.0)) * waveEnv * quadW;
            float blueLead = exp(-pow((drW - 5.5 * guiScale) / max(5.5 * guiScale, 2.8), 2.0)) * waveEnv;
            float goldTrail = exp(-pow((drW + 9.0 * guiScale) / max(8.5 * guiScale, 4.2), 2.0)) * waveEnv;
            fxLight += cWhite * (crest * 0.72 * wireGuard)
                     + cCyan  * (blueLead * 0.68 * haloGuard)
                     + cGold  * (goldTrail * 0.40 * haloGuard);

            // 芯片原点起手 6 瓣旋转重力漏斗（0.00~0.58s 蓄势激发三虫洞阵）
            float fEnv = smoothstep(0.02, 0.14, tCurv) * (1.0 - smoothstep(0.46, 0.66, tCurv)) * intensity;
            if (fEnv > 0.002 && distO < 120.0 * guiScale) {
                float funR = mix(14.0, 44.0, smoothstep(0.02, 0.44, tCurv)) * guiScale;
                float lobes = 0.40 + 0.60 * cos(6.0 * angO - tCurv * 6.5);
                float dF = abs(distO - funR * (1.0 + 0.08 * cos(3.0 * angO - tCurv * 5.0)));
                float fWire = exp(-pow(dF / max(1.4 * guiScale, 0.95), 2.0));
                fxLight += (cWhite * (fWire * 0.62 * lobes) + mix(cCyan, cGold, 1.0 - lobes) * (fWire * 0.52)) * (fEnv * wireGuard);
            }
        }

        // =========================================================================================
        // 第二幕 & 第三幕 (0.42~1.44s)：三虫洞三角撕裂阵 × 弯曲潮汐流桥 × 双交叉约束环 → 满弓同步捏缩
        // =========================================================================================
        if (tCurv >= 0.40 && tCurv <= 1.46) {
            float pinch = smoothstep(1.08, 1.415, tCurv);
            float pinchEase = pinch * pinch;
            float closeGate = 1.0 - smoothstep(1.412, 1.442, tCurv);

            // 全屏平滑满弓凝压暗角（置于所有局部半径剪枝之外，彻底零硬边！）
            float globalPinchDim = smoothstep(0.18, 0.96, length((texCoord - 0.5) * vec2(1.5, 1.25)))
                                 * (0.14 * smoothstep(0.55, 1.05, tCurv) + 0.24 * pinch) * closeGate
                                 * (1.0 - textInterior * 0.62) * intensity;
            outerDim = max(outerDim, globalPinchDim);

            // 2.1 芯片原点「相对论时空主撕裂口」+ 3 条弯曲引力潮汐流桥（串联芯片、三虫洞与右侧黑洞！）
            float bridgeEnv = smoothstep(0.40, 0.54, tCurv) * closeGate * intensity;
            if (bridgeEnv > 0.002) {
                // 芯片倾斜时空主切口（精致小裂纹作为能量源头，绝不遮字）
                vec2 lpO = vec2(relO.x * 0.86 + relO.y * 0.51, -relO.x * 0.51 + relO.y * 0.86);
                float uO = clamp(abs(lpO.x) / max(28.0 * guiScale, 14.0), 0.0, 1.0);
                float oSlit = exp(-pow(abs(lpO.y) / max(mix(1.3, 0.5, uO) * guiScale, 0.75), 2.0)) * (1.0 - smoothstep(0.75, 1.0, uO));
                fxLight += (cWhite * (oSlit * 0.85) + cCyan * (oSlit * 0.52)) * (bridgeEnv * wireGuard);

                // 3 条弯曲引力潮汐流丝自芯片奔涌向 3 座外域虫洞（带高速流光脉冲，弧向随种子变化！）
                float bows[3] = float[3](-24.0 * globalSpinFlip, 26.0 * globalSpinFlip, 22.0 * globalSpinFlip);
                for (int k = 0; k < 3; k++) {
                    float bOpen = smoothstep(wOpenTime[k] - 0.08, wOpenTime[k] + 0.08, tCurv);
                    if (bOpen <= 0.002) {
                        continue;
                    }
                    vec2 br = evalCurvedBridge(pPx, LawOrigin.xy, wPos[k], bows[k], guiScale);
                    float dB = br.x;
                    float uB = br.y;
                    if (dB < 22.0 * guiScale) {
                        float flow = 0.58 + 0.42 * sin(uB * 18.0 - tCurv * 14.0 + float(k) * 2.1);
                        float midEnv = smoothstep(0.0, 0.14, uB) * (1.0 - smoothstep(0.84, 1.0, uB));
                        float bWire = exp(-pow(dB / max(1.15 * guiScale, 0.85), 2.0)) * midEnv * flow;
                        float bHalo = exp(-dB / max(6.5 * guiScale, 3.0)) * midEnv * 0.28;
                        vec3 bCol = mix(cCyan, cGold, stSaturate(uB * 0.65 + pinch * 0.45));
                        fxLight += (cWhite * (bWire * 0.62) + bCol * (bWire * 0.56 + bHalo))
                                 * (bridgeEnv * bOpen * mix(1.0, 0.42, textInterior));
                    }
                }

                // 若存在黑洞观测舱，在距离黑洞最近的那座虫洞与黑洞观测舱之间拉一道弯曲潮汐共振弧！
                if (PodBox.w > 0.5) {
                    float podLinkOpen = smoothstep(wOpenTime[nearestPodK], wOpenTime[nearestPodK] + 0.14, tCurv);
                    vec2 pbr = evalCurvedBridge(pPx, wPos[nearestPodK], PodBox.xy, 18.0 * globalSpinFlip, guiScale);
                    if (pbr.x < 24.0 * guiScale && podLinkOpen > 0.002) {
                        float pFlow = 0.55 + 0.45 * sin(pbr.y * 16.0 - tCurv * 16.0);
                        float pMask = smoothstep(0.14, 0.30, pbr.y) * (1.0 - smoothstep(0.72, 0.90, pbr.y));
                        float pWire = exp(-pow(pbr.x / max(1.25 * guiScale, 0.9), 2.0)) * pMask * pFlow;
                        float pHalo = exp(-pbr.x / max(7.0 * guiScale, 3.2)) * pMask * 0.32;
                        fxLight += (cWhite * (pWire * 0.72) + mix(cCyan, cGold, 0.52) * (pWire * 0.54 + pHalo)) * (bridgeEnv * podLinkOpen);
                    }
                }
            }

            // 2.2 三座解析点质量虫洞循环计算（每座均含真实倒像、黑渊螺旋流丝、三重爱因斯坦环与双交叉倾斜约束环！）
            for (int k = 0; k < 3; k++) {
                float openU = smoothstep(wOpenTime[k], wOpenTime[k] + 0.14, tCurv);
                float wAlpha = openU * closeGate * intensity;
                if (wAlpha <= 0.002) {
                    continue;
                }

                vec2 wc = wPos[k];
                vec2 relW = pPx - wc;
                float distW = length(relW);
                float rE = mix(14.0, wMaxRe[k], openU) * mix(1.0, 0.22, pinchEase) * guiScale;
                // 广域长程引力透镜影响域（覆盖整座浑天仪与成排 JEI 物品方格！）
                float rOuter = max(rE * 3.85, (195.0 - float(k) * 20.0) * guiScale);

                if (distW < rOuter * 1.15) {
                    vec2 radW = (distW > 0.5) ? (relW / distW) : vec2(1.0, 0.0);
                    float angW = stSafeAtan(relW.y, relW.x);
                    float outerFall = 1.0 - smoothstep(rOuter * 0.25, rOuter * 1.10, distW);
                    float smoothFall = outerFall * outerFall;

                    // 解析点质量引力透镜：θ_src = θ - θ_E² / θ（θ < rE 折射出清晰倒立二次虚像！）
                    float safeR = max(distW, rE * 0.22);
                    float rSrc = distW - (rE * rE) / safeR;
                    float blendedR = mix(distW, rSrc, outerFall);
                    // 捏缩期额外长程向心绷紧拉扯
                    float pinchPullR = blendedR + pinch * (18.0 * guiScale) * smoothFall * smoothstep(rE * 0.55, rE * 2.0, distW);

                    // Kerr 帧拖曳旋转（三座虫洞正反交错旋转，整体旋向随种子翻转！）
                    float spinSign = ((k == 1) ? -1.0 : 1.0) * globalSpinFlip;
                    float swirlAng = spinSign * (0.30 + 0.54 * pinch) * exp(-distW / max(rE * 1.38, 14.0 * guiScale)) * outerFall;
                    float cs = cos(swirlAng);
                    float sn = sin(swirlAng);
                    vec2 twisted = vec2(radW.x * cs - radW.y * sn, radW.x * sn + radW.y * cs);
                    vec2 wDisp = (twisted * pinchPullR - relW) * wAlpha;
                    // 单虫洞偏移保护
                    float dLen = length(wDisp);
                    float maxD = max(OutSize.x, OutSize.y) * 0.24;
                    if (dLen > maxD) {
                        wDisp *= (maxD / dLen);
                    }
                    totalDispPx += wDisp;

                    // 环近域晶莹零洋红微色散
                    float ringProx = exp(-pow((distW - rE) / max(rE * 0.36, 5.5 * guiScale), 2.0));
                    chromaVecPx += radW * ((rE * (0.028 + 0.068 * ringProx) * smoothFall) * wAlpha);

                    // 爱因斯坦环内倒像微幅深空蓝移
                    innerBlueShift = max(innerBlueShift, (1.0 - smoothstep(rE * 0.82, rE * 1.06, distW)) * wAlpha);
                    // 虫洞外沿吞光对比暗晕（乘 outerFall 确保零硬边）
                    outerDim = max(outerDim, exp(-distW / max(rE * 2.0, 24.0 * guiScale)) * outerFall * 0.28 * wAlpha * (1.0 - textInterior * 0.55));

                    // 深渊事件视界吞光喉口 + 64³ Noise3D 螺旋吸入时空丝带
                    float throatR = rE * mix(0.45, 0.19, pinchEase);
                    float coreAbyss = (1.0 - smoothstep(throatR * 0.54, throatR * 1.14, distW)) * wAlpha;
                    abyssMask = max(abyssMask, coreAbyss * 0.97);

                    float swirlStreak = 0.0;
                    if (hasNoise3D > 0.5) {
                        float tA = angW * 2.0 + spinSign * (log(max(distW / max(throatR, 2.0), 0.3)) * 2.5 + tCurv * 4.6) + seedPhase + float(k) * 2.1;
                        vec3 nCoord = vec3(cos(tA) * 0.42 + 0.5, sin(tA) * 0.42 + 0.5, distW / max(rE, 8.0) * 1.85 - tCurv * 1.75 + lawSeed + float(k) * 0.31);
                        float vn = textureLod(Noise3D, fract(nCoord), 0.0).r;
                        float vn2 = textureLod(Noise3D, fract(nCoord * 1.85 + vec3(0.27, 0.63, -tCurv * 1.1)), 0.0).g;
                        float radBand = smoothstep(throatR * 0.26, throatR * 0.92, distW) * (1.0 - smoothstep(throatR * 0.98, rE * 1.12, distW));
                        swirlStreak = smoothstep(0.36, 0.80, vn * 0.62 + vn2 * 0.38) * radBand;
                    }

                    // 通量守恒三重爱因斯坦环（冷白主芯 + 双峰旋进切伦科夫青/天文星金外弧 + 二阶内光子亚环）
                    float wCore0 = max(rE * 0.032, 0.90 * guiScale);
                    float wCore = max(wCore0, 1.38 * guiScale);
                    float fluxCore = wCore0 / max(wCore, 1.0);
                    float ringCore = exp(-pow((distW - rE) / max(wCore, 1.0), 2.0)) * fluxCore;
                    float ringHalo = exp(-pow((distW - rE * 1.03) / max(rE * 0.14, 3.8 * guiScale), 2.0));
                    float subRing  = exp(-pow((distW - throatR * 1.07) / max(rE * 0.030, 1.15 * guiScale), 2.0)) * (0.72 + 1.25 * pinch);

                    // 致敬 Step 6.2：绕每座虫洞倾斜 ±34° 反向旋转的双交叉天文约束光环（让每座虫洞极具精密科幻感！）
                    float cageScale = rE * mix(1.48, 1.85, pinch);
                    float cageA = evalTiltedRing(relW, cageScale, cageScale * 0.42, 0.56 + float(k) * 0.72,  tCurv * 3.8 * spinSign + float(k), guiScale);
                    float cageB = evalTiltedRing(relW, cageScale * 0.92, cageScale * 0.38, -0.62 + float(k) * 0.72, -tCurv * 3.2 * spinSign + float(k) * 2.0, guiScale);

                    float azimPulse = 0.68 + 0.32 * cos(2.0 * angW - spinSign * tCurv * (5.6 + 8.0 * pinch) + seedPhase + float(k) * 1.9);
                    vec3 ringTint = mix(cCyan, cGold, pinchEase * 0.68);
                    vec3 wormLight = (
                        cWhite * (ringCore * (1.38 + 0.95 * pinch))
                        + ringTint * (ringHalo * (0.48 + 0.42 * pinch) * haloGuard + subRing * 0.88)
                        + cRoyal * (swirlStreak * (0.88 + 0.60 * pinch))
                        + cAqua  * (swirlStreak * 0.58 + cageA * 0.54)
                        + cGold  * (cageB * (0.58 + 0.42 * pinch))
                    ) * azimPulse * wAlpha;

                    // 第三幕 (1.10~1.42s)：三奇点同步满弓白热针尖 + 贯屏交叉星针 + 向心坍缩压缩环！
                    float pinchClimax = smoothstep(1.08, 1.405, tCurv) * closeGate * intensity;
                    if (pinchClimax > 0.002) {
                        float pinDot = exp(-(distW * distW) / max(18.0 * guiScale * guiScale, 8.0));
                        float hN = exp(-abs(relW.y) / max(1.05 * guiScale, 0.82) - abs(relW.x) / max(175.0 * guiScale, 70.0));
                        float vN = exp(-abs(relW.x) / max(1.00 * guiScale, 0.80) - abs(relW.y) / max(85.0 * guiScale, 36.0)) * 0.74;
                        float impR = mix(98.0, 13.0, smoothstep(1.08, 1.41, tCurv)) * guiScale;
                        float impRing = exp(-pow((distW - impR) / max(1.9 * guiScale, 1.15), 2.0)) * 0.75;
                        wormLight += (cWhite * (pinDot * 1.42 + hN * 0.92 + vN * 0.68 + impRing * 0.52)
                                    + mix(cCyan, cGold, 0.46) * ((hN + vN) * 0.44 + impRing * 0.68)) * pinchClimax;
                    }

                    fxLight += wormLight * mix(1.0, 0.78, textInterior);
                }
            }

            // 右侧黑洞观测舱在三虫洞共振期间额外向弯曲时空经纬网注入第 4 口引力井凹陷（四体引力井共振！）
            if (PodBox.w > 0.5) {
                vec2 relP = pPx - PodBox.xy;
                float dP = length(relP);
                float pReach = PodBox.z * 3.8;
                if (dP < pReach && dP > PodBox.z * 0.72) {
                    float pFall = 1.0 - smoothstep(PodBox.z * 0.95, pReach, dP);
                    gridExtraDispPx += (relP / max(dP, 1.0)) * (26.0 * guiScale * pFall * pFall * bridgeEnv);
                }
            }
        }

        // =========================================================================================
        // 第四幕 (1.40~2.35s)：三座虫洞同步崩断黑曜针裂缝合 × 全屏「三源 6 道 GR 四极引力波干涉」！
        // =========================================================================================
        if (tCurv >= 1.395) {
            float st = tCurv - 1.42;
            float snapFade = smoothstep(-0.025, 0.018, st) * (1.0 - smoothstep(0.72, 0.93, st)) * intensity;
            float interferenceSum = 0.0;

            for (int k = 0; k < 3; k++) {
                vec2 wc = wPos[k];
                vec2 relW = pPx - wc;
                float distW = length(relW);
                vec2 radW = (distW > 0.5) ? (relW / distW) : vec2(1.0, 0.0);
                vec2 tanW = vec2(-radW.y, radW.x);
                float angW = stSafeAtan(relW.y, relW.x);
                float kScale = wMaxRe[k] / 64.0;

                // 4.1 三处同步倾斜黑曜时空针裂缝合 + 首拍刀锋十字衍射星芒
                float seamLife = smoothstep(-0.015, 0.018, st) * (1.0 - smoothstep(0.22, 0.60, st)) * intensity;
                if (seamLife > 0.002 && distW < 190.0 * guiScale) {
                    float sTilt = wSeamTilt[k] + (lawSeed - 0.5) * 0.40;
                    float csS = cos(sTilt);
                    float snS = sin(sTilt);
                    vec2 lp = vec2(relW.x * csS + relW.y * snS, -relW.x * snS + relW.y * csS);
                    float uClose = stSaturate(max(st, 0.0) / 0.56);
                    float halfLen = mix(78.0, 10.0, uClose) * kScale * guiScale;
                    float halfThick = mix(2.7, 0.72, uClose) * guiScale;
                    float uAlong = clamp(abs(lp.x) / max(halfLen, 4.0), 0.0, 1.0);
                    float tThick = max(halfThick * (1.0 - uAlong * 0.88), 0.70 * guiScale);

                    float slitVoid = (1.0 - smoothstep(tThick * 0.42, tThick * 1.05, abs(lp.y)))
                                   * (1.0 - smoothstep(0.75, 0.98, uAlong)) * (1.0 - uClose * 0.85) * seamLife;
                    abyssMask = max(abyssMask, slitVoid * 0.88);

                    float wallDist = abs(abs(lp.y) - tThick * 0.72);
                    float seamCore = exp(-pow(wallDist / max(0.95 * guiScale, 0.80), 2.0)) * (1.0 - smoothstep(0.80, 1.0, uAlong));
                    float seamHalo = exp(-wallDist / max(4.2 * guiScale, 2.4)) * (1.0 - smoothstep(0.76, 1.0, uAlong)) * 0.34;
                    vec3 seamSide = (lp.y >= 0.0) ? cCyan : cGold;

                    float popFlash = exp(-pow(max(st, 0.0) / 0.072, 2.0));
                    float crossA = exp(-abs(lp.y) / max(1.05 * guiScale, 0.82) - abs(lp.x) / max(165.0 * kScale * guiScale, 65.0));
                    float crossB = exp(-abs(lp.x) / max(1.00 * guiScale, 0.80) - abs(lp.y) / max(86.0 * kScale * guiScale, 36.0)) * 0.74;
                    float pinCore = exp(-(distW * distW) / max(18.0 * guiScale * guiScale, 8.0)) * popFlash;

                    fxLight += (cWhite * (seamCore * 1.08 + (crossA + crossB) * popFlash * 0.92 + pinCore * 0.82)
                              + seamSide * (seamHalo * 0.85 + (crossA + crossB) * popFlash * 0.42))
                             * seamLife * wireGuard;
                }

                // 4.2 三源 × 2 道 = 6 道 GR 四极（cos 2θ）椭圆引力波在全屏交错穿透与波峰相长干涉！
                if (snapFade > 0.002 && st > -0.01) {
                    float delays[2] = float[2](0.00, 0.145);
                    float speeds[2] = float[2](790.0, 580.0);
                    float amps[2]   = float[2](1.00, 0.56);
                    float sigmas[2] = float[2](15.0, 19.0);

                    for (int w = 0; w < 2; w++) {
                        float age = st - delays[w];
                        if (age <= 0.0) {
                            continue;
                        }
                        float wDecay = smoothstep(0.0, 0.028, age) * exp(-age * (2.05 + float(w) * 0.35)) * snapFade * amps[w] * kScale;
                        if (wDecay <= 0.002) {
                            continue;
                        }
                        float quadCos = cos(2.0 * angW - seedPhase + float(k) * 1.05 + float(w) * 0.75);
                        float quadSin = sin(2.0 * angW - seedPhase + float(k) * 1.05 + float(w) * 0.75);
                        float rBase = (20.0 + age * speeds[w]) * guiScale;
                        float rQuad = rBase * (1.0 + 0.092 * quadCos);
                        float dr = distW - rQuad;
                        float sig = sigmas[w] * guiScale;
                        float env = exp(-(dr * dr) / max(2.0 * sig * sig, 1.0)) * wDecay;

                        float waveSlope = -sin(clamp(dr / max(sig * 0.54, 4.5), -ST_PI, ST_PI));
                        float dispAmp = (13.5 * amps[w]) * guiScale * env * mix(1.0, 0.62, textInterior);
                        totalDispPx += (radW * (waveSlope * (0.76 + 0.24 * quadCos)) + tanW * (0.28 * quadSin * waveSlope)) * dispAmp;
                        chromaVecPx += radW * (env * (1.75 * amps[w]) * guiScale);

                        float crest = exp(-pow(dr / max((1.65 + float(w) * 0.40) * guiScale, 1.15), 2.0)) * wDecay;
                        float glow  = exp(-abs(dr) / max((8.0 + float(w) * 2.0) * guiScale, 4.0)) * wDecay;
                        interferenceSum += crest;
                        vec3 quadHue = mix(cGold, cCyan, 0.5 + 0.5 * quadCos);
                        fxLight += cWhite * (crest * 0.56 * wireGuard)
                                 + quadHue * (glow * 0.28 * haloGuard + crest * 0.38 * wireGuard);
                    }
                }
            }

            // 波峰相长干涉节点（当多座虫洞的引力波在全屏交汇叠加时，交点激发出璀璨的蓝白星金干涉节点！）
            float interBoost = smoothstep(0.65, 1.55, interferenceSum);
            fxLight += mix(cWhite, cGold, 0.35) * (interBoost * 0.68 * wireGuard);

            // 4.3 右侧黑洞观测舱同步激发双环潮汐回波
            if (PodBox.w > 0.5 && st >= 0.0 && st < 0.72) {
                float pEnv = smoothstep(0.0, 0.035, st) * exp(-st * 3.6) * intensity;
                float dPod = length(pPx - PodBox.xy);
                float rE1 = PodBox.z * (1.02 + st * 1.65);
                float rE2 = PodBox.z * (0.96 + max(st - 0.10, 0.0) * 1.25);
                float e1 = exp(-pow((dPod - rE1) / max(1.9 * guiScale, 1.2), 2.0));
                float e2 = exp(-pow((dPod - rE2) / max(1.6 * guiScale, 1.1), 2.0)) * smoothstep(0.09, 0.14, st) * 0.72;
                float eGlow = exp(-abs(dPod - rE1) / max(9.0 * guiScale, 4.5)) * 0.34;
                fxLight += (cWhite * ((e1 + e2) * 0.68) + mix(cCyan, cGold, 0.38) * (eGlow + (e1 + e2) * 0.42)) * pEnv;
            }
        }

        // =========================================================================================
        // 5. 全屏实时弯曲相对论时空经纬网格（直接采样被阿库别瑞波 + 三虫洞 + 黑洞 + 6道四极波实时扭曲的坐标！）
        // =========================================================================================
        float gridLife = smoothstep(0.0, 0.16, tCurv) * (1.0 - smoothstep(1.88, 2.30, tCurv)) * intensity;
        if (gridLife > 0.002) {
            // 叠加放大 1.38× 后的真实物理偏移，让经纬网格清晰呈现深邃的“时空漏斗凹陷”与“波浪起伏”！
            vec2 gridDisp = totalDispPx * 1.38 + gridExtraDispPx;
            float gLen = length(gridDisp);
            float maxGridDisp = max(OutSize.x, OutSize.y) * 0.32;
            if (gLen > maxGridDisp) {
                gridDisp *= (maxGridDisp / gLen);
            }
            vec2 warpedP = (pPx + gridDisp) - PanelBox.xy;
            float cellPx = 38.0 * guiScale;
            vec2 gCoord = warpedP / cellPx;
            vec2 gFrac = abs(fract(gCoord + 0.5) - 0.5) * cellPx;

            // 经纬线宽随局部曲率应变略微收紧抗混叠，绝不糊成粗线条
            float strain = stSaturate(gLen / max(32.0 * guiScale, 18.0));
            float lineW = mix(0.85, 1.22, strain) * guiScale;
            float gx = exp(-pow(gFrac.x / max(lineW, 0.70), 2.0));
            float gy = exp(-pow(gFrac.y / max(lineW, 0.70), 2.0));
            float gridLine = max(gx, gy);
            // 经纬交汇点极细微星十字刻度（+）
            float crossNode = exp(-pow(gFrac.x / max(0.85 * guiScale, 0.7), 2.0) - pow(gFrac.y / max(5.5 * guiScale, 3.0), 2.0))
                            + exp(-pow(gFrac.y / max(0.85 * guiScale, 0.7), 2.0) - pow(gFrac.x / max(5.5 * guiScale, 3.0), 2.0));

            // 视野边缘温和渐隐，主面板文字中心压低至 12% 隐约可见以 100% 护字，黑洞/虫洞吞光喉口处自然被吞没
            float scrEdgeFade = 1.0 - smoothstep(0.84, 1.06, max(abs(texCoord.x * 2.0 - 1.0), abs(texCoord.y * 2.0 - 1.0)));
            float gridMask = gridLife * scrEdgeFade * mix(1.0, 0.13, textInterior) * (1.0 - stSaturate(abyssMask * 1.15));
            // 静止远域呈静谧深皇家蓝（0.24），被虫洞或引力波剧烈压弯的时空漏斗处点亮至切伦科夫冰青×星金（0.82）！
            float gridEnergy = mix(0.22, 0.76, strain);
            vec3 gridCol = mix(cRoyal, mix(cCyan, cGold, stSaturate(strain * 0.75 - 0.15)), strain);
            fxLight += (gridCol * (gridLine * gridEnergy) + mix(cCyan, cWhite, 0.45) * (crossNode * (0.20 + 0.48 * strain))) * gridMask;
        }
    }

    // ── 一致控制流安全采样（100% 遵守 GLSL 150 无分支采样 + 屏幕四边柔化防护） ──
    float edgePx = min(min(pPx.x, OutSize.x - pPx.x), min(pPx.y, OutSize.y - pPx.y));
    float borderTaper = smoothstep(0.0, 14.0 * guiScale, edgePx);
    vec2 invSize = 1.0 / max(OutSize, vec2(1.0));
    vec2 uvDisp = totalDispPx * invSize * borderTaper;
    vec2 uvChroma = chromaVecPx * invSize * borderTaper;

    vec2 uvR = clamp(texCoord + uvDisp - uvChroma * 0.70, vec2(0.001), vec2(0.999));
    vec2 uvG = clamp(texCoord + uvDisp, vec2(0.001), vec2(0.999));
    vec2 uvB = clamp(texCoord + uvDisp + uvChroma * 1.04, vec2(0.001), vec2(0.999));

    vec4 baseG = texture(Sampler0, uvG);
    vec3 sceneRgb = vec3(
        texture(Sampler0, uvR).r,
        baseG.g,
        texture(Sampler0, uvB).b
    );
    sceneRgb = max(stSanitize(sceneRgb), vec3(0.0));

    // 色散洋红毛边硬防护（严守 0% 粉紫铁律，同时中和被透镜折射放大的背景杂色洋红毛边）
    float rbMin = min(sceneRgb.r, sceneRgb.b);
    float magExcess = max(rbMin * 0.90 - sceneRgb.g, 0.0) * step(0.0002, length(uvChroma) + innerBlueShift);
    sceneRgb.g += magExcess * 1.15;

    // 爱因斯坦环内倒像微幅深空蓝移（纯蓝青，0% 粉紫）
    if (innerBlueShift > 0.002) {
        vec3 blueShiftTint = vec3(0.74, 0.93, 1.18);
        sceneRgb = mix(sceneRgb, sceneRgb * blueShiftTint, stSaturate(innerBlueShift) * 0.36);
    }

    // 外围对比压暗 + 深渊事件视界吞光黑核
    sceneRgb *= (1.0 - stSaturate(outerDim) * 0.85);
    float abyssClamped = stSaturate(abyssMask);
    sceneRgb = mix(sceneRgb, cAbyss, abyssClamped);

    // 软膝盖护目色调压缩 + 蓝噪抗色带
    vec3 calmFx = fxLight / (vec3(1.0) + max(fxLight - vec3(0.70), vec3(0.0)) * 0.90);
    vec3 finalRgb = stSaturate3(stSanitize(sceneRgb + calmFx));
    finalRgb = stDither8Blue(finalRgb, Sampler1, gl_FragCoord.xy, 0.0);

    float fxPeak = max(calmFx.r, max(calmFx.g, calmFx.b));
    float outAlpha = max(baseG.a, stSaturate(abyssClamped + fxPeak));
    fragColor = vec4(finalRgb, outAlpha);
}
