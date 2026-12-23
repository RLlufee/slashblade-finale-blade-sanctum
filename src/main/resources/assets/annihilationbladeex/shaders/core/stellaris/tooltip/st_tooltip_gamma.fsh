#version 150

#moj_import <annihilationbladeex:st_common.glsl>

// =================================================================================================
// 法则 4「伽马霆爆（Gamma Thunderburst，3.40s）」轨道炮阵列 Pass
// 色板为深空蓝青、星金与白色（不含粉紫）；避开 GLSL 150 保留字及动态分支内隐式导数采样
// 1. 第一幕 (0.00~1.48s)：4 门追猎炮自屏幕外侧错峰沿弧线进入并转向追踪光标，
//    击发前 0.09s 双校准激光合拢锁定，龙颚张开并射出脉动光柱，随后后坐退出；
// 2. 第二幕前段 (1.22~2.03s)：4 门外侧环阵卫炮按正序或逆序依次射击；
// 3. 第二幕终段 (1.66~2.94s)：双翼 1.85× 大型主炮入场，1.98~2.14s 进入 0.16s 停拍蓄力
//    （背景暗化 74% + 三重法阵光环 + 12 道向炮口汇聚的能量线）；
//    2.14s 双主炮发射多层复合光柱（暗边衬底 + 前进马赫环 +
//    双螺旋电浆线 + 炮口反冲尾焰）并持续震颤射击 0.36s；
//    交叉点渲染 8-tap 蓝噪径向模糊、等离子核球、三重冲击波与
//    6 道分叉电弧，2.38s 二次过载增强后反冲退出；
// 4. 第三幕 (2.70~3.40s)：双主柱收细为白热线并熄灭，16 道裂纹冷却为星金余烬，24 枚微粒上浮。
// =================================================================================================

uniform sampler2D Sampler0; // 全屏前置合成缓冲（游戏/JEI背景 + Pass -2/-1 + Pass 3 液态玻璃与黑洞）
uniform sampler2D Sampler1; // 64×64 Void-and-Cluster 蓝噪声
uniform sampler3D Noise3D;  // 64³ 程序化可平铺 3D 噪声（Unit 12 静态绑定）

uniform vec2 OutSize;       // 全屏物理像素尺寸 (fbW, fbH)
uniform vec4 LawMeta;       // x=effectiveIntensity(0..1), y=lawProgress(0..1), z=guiScale, w=lawSeed
uniform vec4 LawOrigin;     // xy=最新击发目标物理像素, zw=GL Y-up 特征方向
uniform vec4 PanelBox;      // xy=主面板中心物理像素, zw=主面板半宽高物理像素
uniform vec4 PodBox;        // xy=黑洞舱中心物理像素, z=黑洞舱外半径物理像素, w=hasPod(0..1)
uniform vec4 LawExtra;      // x=hasNoise3D(0/1), y=timeSec, z=frameIdx, w=bladePhase
uniform vec4 GammaMeta;     // x=activeCannonCount(0..8), y=cursorPx.x, z=cursorPx.y, w=cursorHitFlash(0..1)
uniform vec4 GammaFocus;    // xy=主爆心/双龙王交叉点物理像素, z=impactAgeSec(<0无), w=impactStrength(0..1)

// 由 Java 端复用缓冲积分并经 GL20.glUniform4fv 上传的 8 槽轨道炮阵列
uniform vec4 CannonA[8];    // xy=炮体中心物理像素(GL Y-up), zw=发射方向单位向量(GL Y-up)
uniform vec4 CannonB[8];    // x=物理基准半径R, y=jawOpen(0..1.12), z=charge01(0..1), w=alpha(0..1)
uniform vec4 CannonC[8];    // x=beamWidthScale, y=beamIntensity, z=beamReach01, w=tier(0/1)+seed

in vec2 texCoord;
out vec4 fragColor;

#moj_import <annihilationbladeex:st_tooltip_gamma_lib.glsl>


void main() {
    float intensity = stSaturate(LawMeta.x);
    float lawProg = stSaturate(LawMeta.y);
    float guiScale = max(LawMeta.z, 1.0);
    float lawSeed = LawMeta.w;

    vec2 pPx = texCoord * OutSize;
    float tGam = lawProg * 3.40;
    int cannonCount = clamp(int(GammaMeta.x + 0.5), 0, 8);
    vec2 cursorPx = GammaMeta.yz;
    float cursorHitFlash = stSaturate(GammaMeta.w);

    // 一致控制流预采样 64×64 蓝噪声（供 8-tap 径向冲击模糊抖动与 8-bit 抗色带）
    float blueN = texture(Sampler1, gl_FragCoord.xy / 64.0).r;

    // 深空蓝青、星金与白色色板（不含粉紫）
    vec3 cWhite   = vec3(0.98, 0.99, 1.00);
    vec3 cHotGold = vec3(1.00, 0.90, 0.56);
    vec3 cGold    = vec3(1.00, 0.77, 0.26);
    vec3 cEmber   = vec3(0.96, 0.54, 0.14);
    vec3 cCyan    = vec3(0.14, 0.93, 1.00);
    vec3 cRoyal   = vec3(0.09, 0.36, 0.98);
    vec3 cAbyss   = vec3(0.003, 0.007, 0.020);

    // 主面板正文保护区，降低光柱覆写面板文字时的亮度遮盖
    vec2 relPanel = pPx - PanelBox.xy;
    float dPanel = sdRoundedBox(relPanel, max(PanelBox.zw, vec2(24.0 * guiScale)), 16.0 * guiScale);
    float textInterior = 1.0 - smoothstep(-24.0 * guiScale, -4.0 * guiScale, dPanel);

    vec2 totalDispPx = vec2(0.0);
    vec2 chromaVecPx = vec2(0.0);
    float worldDim = 0.0;
    float radialBlurAmp = 0.0;

    // 分层合成缓冲：先叠加光束体，再叠加龙首装甲，使张开的龙颚夹住光柱根部
    float beamBodyOpaque = 0.0;
    vec3 beamBodyCol = vec3(0.0);
    float beamOverlap = 0.0;

    float cannonBodyMask = 0.0;
    vec3 cannonBodyCol = vec3(0.0);
    vec3 cannonEmit = vec3(0.0);
    vec3 fxLight = vec3(0.0);

    float screenDiag = length(OutSize) * 1.20;
    vec2 focusPx = GammaFocus.xy;
    float impAge = GammaFocus.z;
    float impStr = stSaturate(GammaFocus.w);
    vec2 relF = pPx - focusPx;
    float distF = length(relF);

    int activeFireIdx0 = -1;
    int activeFireIdx1 = -1;

    if (intensity > 0.002) {
        // =========================================================================================
        // 0. 全屏四阶暗化（追猎 28%、环阵 40%、1.98~2.14s 停拍蓄力 74%、终段连续射击 62%）
        // =========================================================================================
        float dimWave1  = smoothstep(0.00, 0.18, tGam) * (1.0 - smoothstep(1.30, 1.50, tGam)) * 0.28;
        float dimRing   = smoothstep(1.32, 1.56, tGam) * (1.0 - smoothstep(1.94, 2.08, tGam)) * 0.40;
        float dimFreeze = smoothstep(1.96, 2.01, tGam) * (1.0 - smoothstep(2.125, 2.155, tGam)) * 0.74;
        float dimFinale = smoothstep(1.74, 2.12, tGam) * (1.0 - smoothstep(2.88, 3.34, tGam)) * 0.62;
        worldDim = max(max(dimWave1, dimRing), max(dimFreeze, dimFinale)) * mix(1.0, 0.28, textInterior) * intensity;

        // =========================================================================================
        // 1. 逐槽渲染 8 槽轨道炮：双瞄准激光、多层复合光柱、马赫环与龙首 SDF
        // =========================================================================================
        for (int i = 0; i < 8; i++) {
            if (i >= cannonCount) {
                break;
            }
            vec4 cA = CannonA[i];
            vec4 cB = CannonB[i];
            vec4 cC = CannonC[i];

            float alpha = stSaturate(cB.w) * intensity;
            if (alpha <= 0.003) {
                continue;
            }

            vec2 posPx = cA.xy;
            vec2 dir = cA.zw;
            float dirLen = length(dir);
            dir = (dirLen > 0.01) ? (dir / dirLen) : vec2(1.0, 0.0);
            vec2 perp = vec2(-dir.y, dir.x);

            float R = max(cB.x, 10.0);
            float jawOpen = max(cB.y, 0.0);
            float charge01 = stSaturate(cB.z);

            float beamWidthScale = max(cC.x, 0.0);
            float beamInten = stSaturate(cC.y) * intensity;
            float beamReach01 = stSaturate(cC.z);
            float isSovereign = step(0.5, floor(cC.w + 0.02));
            float seed = fract(cC.w);

            if (beamInten > 0.25 && beamWidthScale > 0.22) {
                if (activeFireIdx0 < 0) {
                    activeFireIdx0 = i;
                } else if (activeFireIdx1 < 0) {
                    activeFireIdx1 = i;
                }
            }

            vec2 rel = pPx - posPx;
            float sAlong = dot(rel, dir);
            float across = dot(rel, perp);
            float absAcross = abs(across);

            // 1.1 蓄力与停拍锁定：双校准激光向中线合拢，锁定时并成单束
            if (charge01 > 0.03 && beamInten < 0.08 && sAlong > R * 0.22) {
                float lockedBoost = smoothstep(0.84, 0.94, charge01);
                float convergeU = smoothstep(0.0, 0.86, charge01);
                float splitPx = mix((isSovereign > 0.5 ? 28.0 : 14.0), 0.0, convergeU * convergeU) * guiScale;
                if (absAcross < splitPx + 18.0 * guiScale && sAlong < screenDiag) {
                    float alongMask = smoothstep(R * 0.25, R * 0.85, sAlong);
                    float pulseAlong = 0.72 + 0.28 * sin(sAlong * (0.048 / guiScale) - tGam * 48.0 + seed * ST_TAU);
                    float dL1 = abs(across - splitPx);
                    float dL2 = abs(across + splitPx);
                    float wL = mix(0.95, (isSovereign > 0.5 ? 1.85 : 1.30), lockedBoost) * guiScale;
                    float lCore = (exp(-pow(dL1 / max(wL, 0.75), 2.0)) + exp(-pow(dL2 / max(wL, 0.75), 2.0))) * alongMask * pulseAlong * mix(1.0, 0.58, lockedBoost);
                    float lHalo = (exp(-dL1 / max((isSovereign > 0.5 ? 6.8 : 4.5) * guiScale, 2.4))
                                 + exp(-dL2 / max((isSovereign > 0.5 ? 6.8 : 4.5) * guiScale, 2.4))) * alongMask * 0.24 * mix(1.0, 0.62, lockedBoost);
                    vec3 lTint = mix(cCyan, cGold, isSovereign * 0.78 + lockedBoost * 0.55);
                    float lSafe = mix(1.0, 0.52, textInterior);
                    fxLight += (cWhite * (lCore * (0.68 + 0.56 * lockedBoost)) + lTint * (lCore * 0.54 + lHalo))
                             * (charge01 * alpha * lSafe * (0.74 + 0.36 * isSovereign));
                }
            }

            // 1.2 光柱渲染：小炮使用脉动光柱；主炮使用多层复合光柱、3D 透视马赫环与双螺旋电浆线
            if (beamInten > 0.004 && beamWidthScale > 0.01 && sAlong > R * 0.34) {
                float dropReach = beamReach01 * screenDiag;
                float muzzleCone = smoothstep(R * 0.38, R * 1.15, sAlong);
                float dropMask = smoothstep(R * 0.38, R * 0.92, sAlong)
                               * (1.0 - smoothstep(dropReach - 18.0 * guiScale, dropReach + 12.0 * guiScale, sAlong));

                float baseCoreW = (isSovereign > 0.5 ? 15.0 : 5.4) * guiScale;
                float baseSheathW = (isSovereign > 0.5 ? 30.0 : 13.5) * guiScale;
                // 炮口根部略微收束出膛，减少炮口处的横向扩散与垂直切缝
                float muzzlePinch = mix(0.62, 1.0, muzzleCone);
                float coreHalfW = max(baseCoreW * beamWidthScale * muzzlePinch, 1.00 * guiScale);
                float sheathHalfW = max(baseSheathW * beamWidthScale * muzzlePinch, 3.6 * guiScale);

                if (dropMask > 0.002 && absAcross < sheathHalfW * 3.05) {
                    float sheathCut = (1.0 - smoothstep(sheathHalfW * 1.75, sheathHalfW * 3.00, absAcross))
                                    * smoothstep(R * 0.38, R * 1.25, sAlong);

                    // 主炮光柱外侧增加暗色对比槽（仅在炮口前方展开，无垂直切线）
                    if (isSovereign > 0.5 && beamWidthScale > 0.26) {
                        float moatBand = smoothstep(coreHalfW * 0.88, coreHalfW * 1.32, absAcross)
                                       * (1.0 - smoothstep(coreHalfW * 1.60, sheathHalfW * 1.75, absAcross))
                                       * sheathCut;
                        worldDim = max(worldDim, moatBand * 0.46 * dropMask * beamInten * mix(1.0, 0.16, textInterior));
                    }

                    // 高温空气热浪折射与色散（柱侧）
                    float shimmerBand = exp(-absAcross / max(sheathHalfW * 1.20, 10.0)) * sheathCut
                                      * smoothstep(coreHalfW * 0.68, coreHalfW * 1.70, absAcross) * dropMask * beamInten;
                    if (shimmerBand > 0.006) {
                        float hw1 = sin(sAlong * (0.092 / guiScale) - tGam * 42.0 + across * (0.045 / guiScale) + seed * 9.0);
                        float hw2 = cos(sAlong * (0.180 / guiScale) - tGam * 58.0 - across * (0.065 / guiScale));
                        float hAmt = (hw1 * 0.64 + hw2 * 0.36) * shimmerBand;
                        totalDispPx += perp * (hAmt * (isSovereign > 0.5 ? 7.8 : 3.8) * guiScale);
                        chromaVecPx += perp * (shimmerBand * (isSovereign > 0.5 ? 2.20 : 1.05) * guiScale);
                    }

                    // 内部等离子湍流纹与高饱和熔金、冰青分层
                    float flowFast = stNoise2(vec2(sAlong / max(42.0 * guiScale, 20.0) - tGam * 22.0, across / max(13.0 * guiScale, 7.0) + seed * 7.0));
                    float coreStriation = stNoise2(vec2(sAlong / max(68.0 * guiScale, 30.0) - tGam * 32.0, across / max(4.8 * guiScale, 3.0) + seed * 13.0));
                    float flowSpiral = sin(sAlong / max(20.0 * guiScale, 9.5) - tGam * 28.0 + across / max(14.0 * guiScale, 6.5) + flowFast * 2.4 + seed * ST_TAU) * 0.5 + 0.5;
                    float machDiamond = 0.76 + 0.24 * sin(sAlong / max(14.0 * guiScale, 7.0) - tGam * 46.0 + flowFast * 2.6);

                    float solidMask = (1.0 - smoothstep(coreHalfW * 0.54, coreHalfW * 1.06, absAcross)) * dropMask * beamInten;
                    // 仅中心 36% 窄脊过渡为白色，外侧 64% 保留熔金与星金流纹
                    float axialRidge = exp(-pow(absAcross / max(coreHalfW * (isSovereign > 0.5 ? 0.36 : 0.50), 0.85), 2.0)) * machDiamond;
                    float edgeRim = exp(-pow((absAcross - coreHalfW * 0.94) / max(coreHalfW * 0.30, 1.1), 2.0));
                    float sheathEnv = exp(-pow(absAcross / max(sheathHalfW, 4.0), 1.32)) * sheathCut * dropMask * beamInten;
                    float pinchFlash = smoothstep(0.28, 0.08, beamWidthScale) * 0.48;

                    vec3 moltenGold = vec3(1.00, 0.68, 0.14);
                    vec3 primaryHue = (isSovereign > 0.5)
                        ? mix(moltenGold, cCyan, stSaturate(0.16 + 0.44 * flowSpiral))
                        : mix(cCyan, cGold, stSaturate(0.32 + 0.44 * flowSpiral));
                    vec3 coreHot = mix(cHotGold, cWhite, stSaturate(axialRidge * mix(0.92, 0.38, textInterior) + 0.04));
                    vec3 richMid = mix(moltenGold, cGold, 0.40 + 0.60 * coreStriation);
                    vec3 solidCol = mix(mix(richMid, primaryHue, 0.28), coreHot, stSaturate(axialRidge * 0.90 + 0.06 * coreStriation))
                                  * (0.84 + 0.22 * pinchFlash + 0.08 * isSovereign);

                    // 面板中心区域降低光柱不透明度，保留文字可读性
                    float effOpaque = solidMask * mix(0.92, 0.52, textInterior);
                    if (effOpaque > beamBodyOpaque) {
                        beamBodyCol = mix(beamBodyCol, solidCol, stSaturate(effOpaque / max(beamBodyOpaque + effOpaque, 0.001) + 0.48));
                        beamBodyOpaque = effOpaque;
                    }
                    beamOverlap += solidMask * (0.72 + 0.32 * isSovereign);

                    float sheathSafe = mix(1.0, 0.28, textInterior);
                    vec3 sheathLight = cWhite * (axialRidge * (0.14 + 0.34 * pinchFlash + 0.06 * isSovereign) * dropMask * beamInten * mix(1.0, 0.22, textInterior))
                                     + mix(moltenGold, cHotGold, flowFast) * (edgeRim * (0.58 + 0.16 * isSovereign) * dropMask * beamInten * mix(1.0, 0.38, textInterior))
                                     + primaryHue * (sheathEnv * (0.32 + 0.26 * flowSpiral) * sheathSafe);

                    // 主炮复合结构：1) 3D 透视闭合椭圆马赫环；2) 炮口磁约束环；3) 双螺旋电浆线
                    if (isSovereign > 0.5 && beamWidthScale > 0.26) {
                        float sovStructEnv = smoothstep(0.26, 0.56, beamWidthScale) * dropMask * beamInten * muzzleCone;

                        // (A) 闭合 3D 透视斜椭圆马赫环，环绕光柱向前移动（前弧亮度较高，背弧较弱）
                        float machSpace = 94.0 * guiScale;
                        float machPhase = fract(sAlong / machSpace - tGam * 5.0 + seed);
                        float dsMach = (machPhase - 0.5) * machSpace;
                        float rAx = max(coreHalfW * 0.48, 5.5 * guiScale);
                        float rPerp = max(coreHalfW * 1.92, 16.0 * guiScale);
                        float ellD = length(vec2(dsMach / rAx, across / rPerp));
                        float dEllRing = abs(ellD - 1.0);
                        float frontShade = mix(0.38, 1.00, smoothstep(-0.35, 0.30, dsMach / rAx));
                        float ringStroke = exp(-pow(dEllRing / 0.125, 2.0)) * frontShade;
                        float ringAura = exp(-dEllRing / 0.36) * frontShade * 0.26;
                        float machSafe = mix(1.0, 0.40, textInterior);
                        sheathLight += (cWhite * (ringStroke * 0.72) + mix(cCyan, cGold, smoothstep(-0.3, 0.6, dsMach / rAx)) * (ringStroke * 0.74 + ringAura))
                                     * (sovStructEnv * machSafe);

                        // (B) 炮口磁约束闭合椭圆环（位于龙颚前方 sAlong ≈ 1.20*R，表现能量收束）
                        float dsMuz = sAlong - R * 1.20;
                        float mAx = max(coreHalfW * 0.52, 6.0 * guiScale);
                        float mPerp = max(coreHalfW * 2.18, 18.0 * guiScale);
                        float mEllD = length(vec2(dsMuz / mAx, across / mPerp));
                        float dMuzRing = abs(mEllD - 1.0);
                        float muzFront = mix(0.45, 1.00, smoothstep(-0.30, 0.30, dsMuz / mAx));
                        float muzStroke = exp(-pow(dMuzRing / 0.13, 2.0)) * muzFront;
                        float muzAura = exp(-dMuzRing / 0.38) * muzFront * 0.30;
                        sheathLight += (cWhite * (muzStroke * 0.82) + cGold * (muzStroke * 0.85 + muzAura))
                                     * (sovStructEnv * mix(1.0, 0.46, textInterior));

                        // (C) 双股螺旋电浆线（熔金线与切伦科夫冰青线交错绕柱推进）
                        float hPhase = sAlong / max(28.0 * guiScale, 13.0) - tGam * 32.0 + seed * ST_TAU;
                        float hAmp = coreHalfW * 1.28;
                        float yH1 = sin(hPhase) * hAmp;
                        float zH1 = 0.45 + 0.55 * cos(hPhase);
                        float yH2 = -yH1;
                        float zH2 = 0.90 - (zH1 - 0.45);
                        float dH1 = abs(across - yH1);
                        float dH2 = abs(across - yH2);
                        float wH = max(2.1 * guiScale, 1.3);
                        float rib1 = exp(-pow(dH1 / wH, 2.0)) * zH1 + exp(-dH1 / (wH * 3.0)) * zH1 * 0.22;
                        float rib2 = exp(-pow(dH2 / wH, 2.0)) * zH2 + exp(-dH2 / (wH * 3.0)) * zH2 * 0.22;
                        float helSafe = mix(1.0, 0.38, textInterior);
                        sheathLight += (mix(moltenGold, cHotGold, 0.55) * (rib1 * 0.78)
                                      + mix(cCyan, cWhite, 0.30) * (rib2 * 0.76))
                                     * (sovStructEnv * helSafe * sheathCut);
                    }

                    fxLight += sheathLight;
                }
            }

            // 1.3 几何龙首与炮体 SDF（主炮外接圆 2.98*R，避免裁切第三重法环与尾焰）
            float maxCannonR = R * (isSovereign > 0.5 ? 2.98 : 2.35);
            if (dot(rel, rel) < maxCannonR * maxCannonR) {
                vec2 q = vec2(sAlong, across) / R;
                float bMask;
                vec3 bRgb;
                vec3 bEmit;
                evalAstralDragonCannon(q, R, jawOpen, charge01, beamInten, isSovereign, tGam, seed, guiScale, bMask, bRgb, bEmit);
                float mA = bMask * alpha;
                if (mA > 0.002) {
                    cannonBodyCol = mix(cannonBodyCol, bRgb, stSaturate(mA / max(cannonBodyMask + mA, 0.001) + 0.55));
                    cannonBodyMask = max(cannonBodyMask, mA);
                }
                cannonEmit += bEmit * alpha;
            }
        }

        // =========================================================================================
        // 2. 多光束交叉干涉亮斑（熔金过渡至星白，限制亮度以保留文字）
        // =========================================================================================
        float interBoost = smoothstep(0.95, 1.90, beamOverlap);
        if (interBoost > 0.002) {
            fxLight += mix(vec3(1.00, 0.68, 0.14), cWhite, 0.36) * (interBoost * 0.48 * mix(1.0, 0.30, textInterior));
        }

        // =========================================================================================
        // 3. Lichtenberg 分叉电弧网络：
        //    - 追猎与环阵阶段：2 道电弧；
        //    - 终段双主炮交叉射击：6 道分叉电弧（连接双炮、爆心、黑洞与面板四角）
        // =========================================================================================
        if (activeFireIdx0 >= 0) {
            vec2 fPos0 = CannonA[activeFireIdx0].xy;
            vec2 fDir0 = CannonA[activeFireIdx0].zw;
            float fW0 = CannonC[activeFireIdx0].x;
            float fSov0 = step(0.5, floor(CannonC[activeFireIdx0].w + 0.02));
            float fInt0 = stSaturate(CannonC[activeFireIdx0].y) * smoothstep(0.24, 0.54, fW0) * intensity;

            if (fInt0 > 0.005) {
                vec2 arcOrig0 = mix(fPos0 + fDir0 * (CannonB[activeFireIdx0].x * 1.45), focusPx, 0.38);
                vec2 targetPod = (PodBox.w > 0.5)
                    ? (PodBox.xy + vec2(-PodBox.z * 0.82, -PodBox.z * 0.14))
                    : (PanelBox.xy + vec2(PanelBox.zw.x, PanelBox.zw.y * 0.45));
                float arcSafe = mix(1.0, 0.56, textInterior);

                if (fSov0 > 0.5 && activeFireIdx1 >= 0) {
                    // 终段 6 道星金与切伦科夫蓝青分叉电弧
                    vec2 fPos1 = CannonA[activeFireIdx1].xy;
                    vec2 fDir1 = CannonA[activeFireIdx1].zw;
                    float fW1 = CannonC[activeFireIdx1].x;
                    float w1Fade = smoothstep(0.24, 0.54, fW1);
                    vec2 arcOrig1 = mix(fPos1 + fDir1 * (CannonB[activeFireIdx1].x * 1.45), focusPx, 0.38);

                    vec2 pTL = PanelBox.xy + vec2(-PanelBox.zw.x * 1.05,  PanelBox.zw.y * 0.92);
                    vec2 pBL = PanelBox.xy + vec2(-PanelBox.zw.x * 1.02, -PanelBox.zw.y * 0.88);
                    vec2 pTR = PanelBox.xy + vec2( PanelBox.zw.x * 0.92,  PanelBox.zw.y * 0.96);
                    vec2 pBR = PanelBox.xy + vec2( PanelBox.zw.x * 1.04, -PanelBox.zw.y * 0.92);

                    vec2 a1 = evalLichtenbergArc(pPx, arcOrig0, arcOrig1, tGam * 1.15, guiScale, lawSeed + 0.11, 1.25) * w1Fade;
                    vec2 a2 = evalLichtenbergArc(pPx, focusPx, targetPod, tGam * 1.08, guiScale, lawSeed + 0.27, 1.18);
                    vec2 a3 = evalLichtenbergArc(pPx, focusPx, pTL,       tGam * 1.22, guiScale, lawSeed + 0.43, 1.10);
                    vec2 a4 = evalLichtenbergArc(pPx, focusPx, pBL,       tGam * 1.04, guiScale, lawSeed + 0.59, 1.06);
                    vec2 a5 = evalLichtenbergArc(pPx, focusPx, pTR,       tGam * 1.18, guiScale, lawSeed + 0.73, 1.05);
                    vec2 a6 = evalLichtenbergArc(pPx, focusPx, pBR,       tGam * 0.96, guiScale, lawSeed + 0.89, 1.12);

                    float goldCore = max(a1.x, max(a3.x * 0.88, a5.x * 0.84));
                    float goldHalo = max(a1.y, max(a3.y * 0.84, a5.y * 0.80));
                    float cyanCore = max(a2.x, max(a4.x * 0.88, a6.x * 0.86));
                    float cyanHalo = max(a2.y, max(a4.y * 0.84, a6.y * 0.82));

                    fxLight += (cWhite * ((goldCore + cyanCore) * 0.92)
                              + cGold  * (goldHalo * 0.96 + goldCore * 0.52)
                              + cCyan  * (cyanHalo * 0.94 + cyanCore * 0.48)) * (fInt0 * arcSafe);
                } else {
                    vec2 arc1 = evalLichtenbergArc(pPx, arcOrig0, targetPod, tGam, guiScale, lawSeed + 0.13, 1.0);
                    vec2 arc2 = vec2(0.0);
                    if (activeFireIdx1 >= 0) {
                        vec2 fPos1 = CannonA[activeFireIdx1].xy;
                        vec2 fDir1 = CannonA[activeFireIdx1].zw;
                        float fW1 = CannonC[activeFireIdx1].x;
                        vec2 arcOrig1 = mix(fPos1 + fDir1 * (CannonB[activeFireIdx1].x * 1.45), focusPx, 0.38);
                        arc2 = evalLichtenbergArc(pPx, arcOrig0, arcOrig1, tGam * 1.12, guiScale, lawSeed + 0.57, 1.0) * smoothstep(0.24, 0.54, fW1);
                    } else {
                        vec2 targetCorner = PanelBox.xy + vec2(-PanelBox.zw.x * 0.92, PanelBox.zw.y * 0.72);
                        arc2 = evalLichtenbergArc(pPx, focusPx, targetCorner, tGam * 1.05, guiScale, lawSeed + 0.49, 1.0);
                    }
                    float aCore = max(arc1.x, arc2.x * 0.92);
                    float aHalo = max(arc1.y, arc2.y * 0.86);
                    fxLight += (cWhite * (aCore * 1.02) + mix(cCyan, cHotGold, 0.36) * (aHalo * 0.86 + aCore * 0.44)) * (fInt0 * arcSafe);
                }
            }
        }

        // =========================================================================================
        // 4. 终段双环六边形锁定准星、等离子核球、三重冲击波、16 道裂纹与 24 枚上浮微粒
        // =========================================================================================
        // 4.1 终段双主炮蓄力与 0.16s 停拍锁定期（1.68~2.14s）：双层反旋六边形准星收缩
        if (tGam >= 1.68 && tGam <= 2.155) {
            float retEnv = smoothstep(1.68, 1.78, tGam) * (1.0 - smoothstep(2.125, 2.155, tGam)) * intensity;
            float lockU = stSaturate((tGam - 1.68) / 0.30);
            vec2 retPos = (tGam < 1.98) ? cursorPx : focusPx;
            vec2 relR = pPx - retPos;
            float distR = length(relR);
            if (distR < 96.0 * guiScale && retEnv > 0.002) {
                float lockFlash = smoothstep(1.97, 2.01, tGam);
                float retR = mix(54.0, 15.5, lockU * lockU) * guiScale;
                float rotA = tGam * 4.6;
                float csR = cos(rotA);
                float snR = sin(rotA);
                vec2 rp1 = vec2(relR.x * csR - relR.y * snR, relR.x * snR + relR.y * csR);
                vec2 rp2 = vec2(relR.x * csR + relR.y * snR, -relR.x * snR + relR.y * csR);

                float dHex1 = sdHexOutline(rp1, retR);
                float dHex2 = sdHexOutline(rp2, retR * 1.48);
                float hexWire1 = exp(-pow(dHex1 / max(1.30 * guiScale, 0.90), 2.0));
                float hexWire2 = exp(-pow(dHex2 / max(1.05 * guiScale, 0.80), 2.0)) * (0.45 + 0.55 * lockFlash);
                float inRing = exp(-pow((distR - retR * 0.52) / max(1.05 * guiScale, 0.80), 2.0)) * 0.80;
                float ticks = (exp(-abs(relR.x) / max(1.00 * guiScale, 0.78) - abs(relR.y) / max(retR * 1.85, 22.0))
                             + exp(-abs(relR.y) / max(1.00 * guiScale, 0.78) - abs(relR.x) / max(retR * 1.85, 22.0)))
                            * smoothstep(retR * 0.32, retR * 0.74, distR);
                float pinCenter = exp(-(distR * distR) / max(24.0 * guiScale * guiScale, 10.0)) * lockFlash;

                // 停拍期提高准星中心亮度，与暗色背景区分
                worldDim *= smoothstep(12.0 * guiScale, 68.0 * guiScale, distR);
                fxLight += (cWhite * (hexWire1 * (0.82 + 0.55 * lockFlash) + inRing * 0.65 + pinCenter * 1.25)
                          + mix(cCyan, cGold, 0.50 + 0.50 * lockFlash) * (hexWire1 * 0.58 + hexWire2 * 0.74 + ticks * 0.82)) * retEnv;
            }
        }

        // 4.2 爆心核球、径向模糊、三重冲击波、二次过载与 16 道熔融裂纹
        if (impAge >= 0.0 && impStr > 0.01) {
            float isSovImp = step(0.85, impStr);
            vec2 radF = (distF > 0.5) ? (relF / distF) : vec2(1.0, 0.0);
            float angF = stSafeAtan(relF.y, relF.x);

            // (A) 终段双主炮 8-tap 蓝噪径向缩放模糊驱动量（2.14s 首爆与 2.38s 二次过载）
            if (isSovImp > 0.5) {
                float zoom1 = smoothstep(0.0, 0.022, impAge) * exp(-impAge * 7.4);
                float zoom2 = smoothstep(0.22, 0.252, impAge) * exp(-max(impAge - 0.24, 0.0) * 9.8) * 0.74;
                radialBlurAmp = stSaturate((zoom1 + zoom2) * 0.94) * intensity * mix(1.0, 0.30, textInterior);
            }

            // (B) 终段双主炮等离子涡环核球（分层配色与旋转涡臂，避免中心大面积过曝为白色）
            if (isSovImp > 0.5 && impAge < 0.80) {
                float odPop = exp(-pow((impAge - 0.24) / 0.055, 2.0));
                float coreEnv = smoothstep(0.0, 0.020, impAge) * (1.0 - smoothstep(0.46, 0.78, impAge)) * intensity;
                float superR = (42.0 + 18.0 * exp(-impAge * 5.8) + 18.0 * odPop) * guiScale;

                // 核球外侧暗环压低背景亮度，内部添加螺旋暗槽以区分 8 翼涡流
                float cavityBand = smoothstep(superR * 0.78, superR * 1.15, distF)
                                 * (1.0 - smoothstep(superR * 1.42, superR * 2.30, distF));
                worldDim = max(worldDim, cavityBand * 0.58 * coreEnv * mix(1.0, 0.20, textInterior));

                if (distF < superR * 2.70 && coreEnv > 0.003) {
                    float uCore = distF / max(superR, 1.0);
                    float vortexA = 0.5 + 0.5 * cos(angF * 8.0 - impAge * 18.0 - distF / max(15.0 * guiScale, 8.0) + lawSeed * ST_TAU);
                    float vortexB = 0.5 + 0.5 * sin(angF * 5.0 + impAge * 13.0 + distF / max(20.0 * guiScale, 10.0));
                    float spiralArm = smoothstep(0.28, 0.94, vortexA);
                    float darkTrough = (1.0 - spiralArm) * smoothstep(0.28, 0.65, uCore) * (1.0 - smoothstep(0.95, 1.45, uCore));
                    // 核球外圈旋转涡槽降低底光，增强结构层次
                    worldDim = max(worldDim, darkTrough * 0.42 * coreEnv * mix(1.0, 0.14, textInterior));

                    float pinCore = exp(-(uCore * uCore) * 9.5); // 仅中心 30% 区域过渡为白色
                    float midGoldRing = exp(-pow((uCore - 0.56) / 0.28, 2.0)) * (0.45 + 0.55 * spiralArm);
                    float swirlPetal = exp(-uCore * 1.25) * spiralArm * (1.0 - smoothstep(1.30, 2.45, uCore));
                    float shellRing = exp(-pow((distF - superR * 0.96) / max(3.2 * guiScale, 1.7), 2.0)) * (0.68 + 0.32 * vortexB);
                    float outerCorona = exp(-pow((distF - superR * 1.38) / max(2.2 * guiScale, 1.2), 2.0)) * (0.50 + 0.50 * vortexA);

                    float coreSafe = mix(1.0, 0.38, textInterior);
                    vec3 moltenGold = vec3(1.00, 0.66, 0.12);
                    vec3 nuclearRgb = cWhite     * (pinCore * (0.95 + 0.25 * odPop) + shellRing * 0.52)
                                    + moltenGold * (midGoldRing * 0.92 + swirlPetal * 0.96 + shellRing * 0.88)
                                    + cCyan      * (swirlPetal * 0.72 * vortexB + outerCorona * 1.05);
                    fxLight += nuclearRgb * (coreEnv * coreSafe);
                }
            }

            // (C) 三重折射冲击波（主炮幅度较大，0.24s 二次过载追加第四道）
            if (impAge < 1.05) {
                float wEnv = smoothstep(0.0, 0.018, impAge) * exp(-impAge * (isSovImp > 0.5 ? 2.15 : 2.65)) * intensity * impStr;
                float v1 = (isSovImp > 0.5) ? 940.0 : 760.0;
                float v2 = (isSovImp > 0.5) ? 590.0 : 490.0;
                float v3 = 385.0;
                float rW1 = (18.0 + impAge * v1) * guiScale;
                float rW2 = (10.0 + impAge * v2) * guiScale;
                float rW3 = (6.0 + impAge * v3) * guiScale;
                float dr1 = distF - rW1;
                float dr2 = distF - rW2;
                float dr3 = distF - rW3;

                float sig1 = (isSovImp > 0.5 ? 22.0 : 15.0) * guiScale;
                float envR1 = exp(-(dr1 * dr1) / max(2.0 * sig1 * sig1, 1.0)) * wEnv;
                totalDispPx += radF * (-sin(clamp(dr1 / max(sig1 * 0.52, 4.5), -ST_PI, ST_PI)) * envR1 * (isSovImp > 0.5 ? 18.5 : 12.0) * guiScale);
                chromaVecPx += radF * (envR1 * (isSovImp > 0.5 ? 2.85 : 1.85) * guiScale);

                float ring1Core = exp(-pow(dr1 / max((isSovImp > 0.5 ? 2.6 : 1.95) * guiScale, 1.2), 2.0)) * wEnv;
                float ring1Halo = exp(-abs(dr1) / max((isSovImp > 0.5 ? 16.0 : 10.5) * guiScale, 5.0)) * wEnv * 0.40;
                float ring2Core = exp(-pow(dr2 / max((isSovImp > 0.5 ? 2.4 : 1.50) * guiScale, 1.0), 2.0)) * wEnv * (isSovImp > 0.5 ? 0.85 : 0.62);
                float ring2Halo = exp(-abs(dr2) / max(12.0 * guiScale, 5.0)) * wEnv * 0.34 * isSovImp;
                float ring3Core = exp(-pow(dr3 / max(1.85 * guiScale, 1.0), 2.0)) * wEnv * 0.68 * isSovImp;

                float shockSafe = mix(1.0, 0.44, textInterior);
                fxLight += (cWhite * (ring1Core * 0.90 + ring2Core * 0.62)
                          + cGold  * (ring1Halo * 0.98 + ring1Core * 0.56 + ring2Halo * 0.85 + ring2Core * 0.50)
                          + cCyan  * (ring2Core * 0.58 + ring1Halo * 0.38 + ring3Core * 0.95)) * shockSafe;

                // 0.24s 二次过载追加的冲击波
                if (isSovImp > 0.5 && impAge >= 0.23) {
                    float odAge = impAge - 0.24;
                    float odEnv = smoothstep(-0.01, 0.02, odAge) * exp(-max(odAge, 0.0) * 3.1) * intensity;
                    float rOd = (16.0 + max(odAge, 0.0) * 860.0) * guiScale;
                    float drOd = distF - rOd;
                    float sigOd = 18.0 * guiScale;
                    float envOd = exp(-(drOd * drOd) / max(2.0 * sigOd * sigOd, 1.0)) * odEnv;
                    totalDispPx += radF * (-sin(clamp(drOd / max(sigOd * 0.52, 4.5), -ST_PI, ST_PI)) * envOd * 14.0 * guiScale);
                    chromaVecPx += radF * (envOd * 2.20 * guiScale);

                    float odCore = exp(-pow(drOd / max(2.3 * guiScale, 1.2), 2.0)) * odEnv;
                    float odHalo = exp(-abs(drOd) / max(13.0 * guiScale, 5.0)) * odEnv * 0.38;
                    fxLight += (cWhite * (odCore * 0.86) + cGold * (odCore * 0.58 + odHalo * 0.92) + cCyan * (odHalo * 0.44)) * shockSafe;
                }
            }

            // (D) 16 条黑体熔融辐射裂纹冷却 + 爆心跨屏水平耀斑
            float fisMaxAge = (isSovImp > 0.5) ? 1.24 : 0.96;
            float fisAlpha = smoothstep(0.0, 0.025, impAge) * (1.0 - smoothstep(fisMaxAge * 0.62, fisMaxAge, impAge)) * intensity * impStr;
            if (fisAlpha > 0.002) {
                float coolU = stSaturate(impAge / fisMaxAge);
                float fissureReach = mix(28.0, (isSovImp > 0.5 ? 136.0 : 58.0), smoothstep(0.0, 0.16, impAge)) * guiScale;
                vec2 fis = evalMoltenFissures(relF, distF, fissureReach, guiScale, lawSeed);
                float temp = stSaturate(fis.y * (1.18 - coolU * 0.86));
                vec3 fisCol = (temp > 0.55)
                    ? mix(cGold, cWhite, (temp - 0.55) / 0.45)
                    : mix(cEmber, cGold, temp / 0.55);

                float popSpike = (exp(-pow(impAge / 0.095, 2.0)) + isSovImp * exp(-pow((impAge - 0.24) / 0.070, 2.0)) * 0.72) * intensity * impStr;
                float hImp = exp(-abs(relF.y) / max((isSovImp > 0.5 ? 1.65 : 1.25) * guiScale, 0.90)
                               - abs(relF.x) / max((isSovImp > 0.5 ? 420.0 : 260.0) * guiScale, 120.0)) * popSpike;
                float seatCore = exp(-(distF * distF) / max((isSovImp > 0.5 ? 280.0 : 145.0) * guiScale * guiScale, 60.0)) * popSpike;

                fxLight += fisCol * (fis.x * (isSovImp > 0.5 ? 1.02 : 0.88) * fisAlpha * mix(1.0, 0.58, textInterior));
                fxLight += (cWhite * (seatCore * 0.86 + hImp * 0.84) + cGold * (seatCore * 0.50 + hImp * 0.58)) * mix(1.0, 0.46, textInterior);
            }
        }

        // 4.3 光标受光束扫中时的切伦科夫蓝青与星金偏转环
        if (cursorHitFlash > 0.01) {
            vec2 relC = pPx - cursorPx;
            float distC = length(relC);
            if (distC < 44.0 * guiScale) {
                float shR = mix(22.0, 11.0, cursorHitFlash) * guiScale;
                float dHexC = sdHexOutline(relC, shR);
                float cHex = exp(-pow(dHexC / max(1.2 * guiScale, 0.85), 2.0));
                float cRing = exp(-pow((distC - shR * 1.18) / max(1.4 * guiScale, 0.9), 2.0)) * 0.72;
                float cSpk = (exp(-abs(relC.x) / max(0.85 * guiScale, 0.7) - abs(relC.y) / max(24.0 * guiScale, 12.0))
                            + exp(-abs(relC.y) / max(0.85 * guiScale, 0.7) - abs(relC.x) / max(24.0 * guiScale, 12.0))) * 0.78;
                fxLight += (cWhite * (cHex * 0.90 + cSpk * 0.85) + cCyan * (cHex * 0.65 + cRing * 0.85) + cGold * (cSpk * 0.52)) * cursorHitFlash;
            }
        }

        // 4.4 第三幕 (2.38~3.38s)：自双主炮交叉区上浮的 24 枚星金微粒
        if (tGam > 2.38) {
            float emberEnv = smoothstep(2.38, 2.58, tGam) * (1.0 - smoothstep(3.04, 3.38, tGam)) * intensity;
            if (emberEnv > 0.005) {
                float ageE = tGam - 2.38;
                for (int e = 0; e < 24; e++) {
                    vec3 eh = stHash33(vec3(float(e) * 13.1, lawSeed * 37.9 + 5.1, 23.7));
                    vec2 baseP = focusPx + vec2((eh.x - 0.5) * 380.0, (eh.y - 0.5) * 200.0) * guiScale;
                    vec2 driftP = baseP + vec2(sin(ageE * 3.8 + eh.z * ST_TAU) * 13.0, ageE * mix(34.0, 82.0, eh.z)) * guiScale;
                    vec2 de = pPx - driftP;
                    float d2 = dot(de, de);
                    if (d2 < 420.0 * guiScale * guiScale) {
                        float gs = guiScale * mix(0.68, 1.32, eh.z);
                        float eCore = exp(-d2 / max(3.8 * gs * gs, 2.0));
                        float eSpk = (exp(-abs(de.x) / (0.68 * gs) - abs(de.y) / (8.4 * gs))
                                    + exp(-abs(de.y) / (0.68 * gs) - abs(de.x) / (8.4 * gs))) * 0.66;
                        float tw = 0.68 + 0.32 * sin(tGam * 15.0 + eh.y * ST_TAU);
                        vec3 eCol = (eh.x > 0.78)
                            ? mix(cCyan, cWhite, 0.45)
                            : mix(cGold, cWhite, smoothstep(0.45, 0.90, eh.z));
                        fxLight += eCol * ((eCore + eSpk) * tw * emberEnv * mix(1.0, 0.48, textInterior));
                    }
                }
            }
        }
    }

    // 一致控制流安全采样与 8-tap 蓝噪径向缩放模糊（使用 textureLod 0.0 避免分支导数问题）
    float dispLen = length(totalDispPx);
    float maxDispPx = 28.0 * guiScale;
    if (dispLen > maxDispPx) {
        totalDispPx *= (maxDispPx / dispLen);
    }
    float chromaLen = length(chromaVecPx);
    float maxChromaPx = 5.4 * guiScale;
    if (chromaLen > maxChromaPx) {
        chromaVecPx *= (maxChromaPx / chromaLen);
    }

    float edgePx = min(min(pPx.x, OutSize.x - pPx.x), min(pPx.y, OutSize.y - pPx.y));
    float borderTaper = smoothstep(0.0, 14.0 * guiScale, edgePx);
    vec2 invSize = 1.0 / max(OutSize, vec2(1.0));
    vec2 uvDisp = totalDispPx * invSize * borderTaper;
    vec2 uvChroma = chromaVecPx * invSize * borderTaper;

    vec2 uvR = clamp(texCoord + uvDisp - uvChroma * 0.72, vec2(0.001), vec2(0.999));
    vec2 uvG = clamp(texCoord + uvDisp, vec2(0.001), vec2(0.999));
    vec2 uvB = clamp(texCoord + uvDisp + uvChroma * 1.04, vec2(0.001), vec2(0.999));

    vec4 baseG = texture(Sampler0, uvG);
    vec3 sceneRgb = vec3(
        texture(Sampler0, uvR).r,
        baseG.g,
        texture(Sampler0, uvB).b
    );
    sceneRgb = max(stSanitize(sceneRgb), vec3(0.0));

    // 双主炮交叉爆点 8-tap 蓝噪抗条带径向缩放模糊
    if (radialBlurAmp > 0.004) {
        vec2 toFocusUv = (focusPx - pPx) * invSize;
        float blurSpan = min(length(toFocusUv), 0.52) * 0.18 * radialBlurAmp * borderTaper;
        vec2 radDirF = (distF > 1.0) ? (relF / distF) : vec2(1.0, 0.0);
        vec2 stepDir = -radDirF * invSize * (blurSpan * max(OutSize.x, OutSize.y));
        vec3 accum = vec3(0.0);
        float wSum = 0.0;
        for (int s = 0; s < 8; s++) {
            float fracS = (float(s) + blueN) / 8.0;
            float w = 1.0 - fracS * 0.52;
            vec2 sUv = clamp(uvG + stepDir * fracS, vec2(0.001), vec2(0.999));
            accum += max(stSanitize(textureLod(Sampler0, sUv, 0.0).rgb), vec3(0.0)) * w;
            wSum += w;
        }
        vec3 blurred = accum / max(wSum, 1.0e-4);
        sceneRgb = mix(sceneRgb, blurred, stSaturate(radialBlurAmp * 0.86));
    }

    // 抑制色散洋红边缘（不含粉紫）
    float rbMin = min(sceneRgb.r, sceneRgb.b);
    float magExcess = max(rbMin * 0.76 - sceneRgb.g, 0.0) * step(0.0005, length(uvChroma));
    sceneRgb.g += magExcess * 1.05;

    // 1. 全屏背景暗化（含停拍压暗、主炮暗对比槽与核球外侧暗环）
    sceneRgb = mix(sceneRgb, cAbyss, stSaturate(worldDim));
    // 2. 实心不透光伽马光柱覆写
    float opaqueBeam = stSaturate(beamBodyOpaque);
    sceneRgb = mix(sceneRgb, beamBodyCol, opaqueBeam);
    // 3. 龙首装甲覆写（绘制于光柱根部两侧，保持龙颚轮廓可辨）
    float opaqueCannon = stSaturate(cannonBodyMask);
    sceneRgb = mix(sceneRgb, cannonBodyCol, opaqueCannon);

    // 4. C1 平滑 AgX 风格白色核心与保色相肩部压缩：
    //    外层熔金与切伦科夫冰青保持较高饱和度，仅光柱中心 20% 脊线与核球中心达到 0.98~1.00 亮度
    vec3 totalEmit = fxLight + cannonEmit * mix(1.0, 0.90, opaqueBeam);
    float emitMax = max(totalEmit.r, max(totalEmit.g, totalEmit.b));
    float compMax = (emitMax > 0.62) ? (0.62 + 0.56 * (1.0 - exp(-(emitMax - 0.62) / 0.56))) : emitMax;
    vec3 calmFx = (emitMax > 1.0e-4) ? (totalEmit * (compMax / emitMax)) : vec3(0.0);

    vec3 sumRgb = max(stSanitize(sceneRgb + calmFx), vec3(0.0));
    float sumPeak = max(sumRgb.r, max(sumRgb.g, sumRgb.b));
    float safePeak = (sumPeak > 0.76) ? (0.76 + 0.24 * (1.0 - exp(-(sumPeak - 0.76) / 0.24))) : sumPeak;
    vec3 mappedRgb = (sumPeak > 1.0e-4) ? (sumRgb * (safePeak / sumPeak)) : vec3(0.0);
    // AgX 高能量白热过渡：仅当能量值 > 1.24（光束核心与交叉核球中心）时向白色偏移
    float incand = smoothstep(1.22, 1.95, sumPeak) * mix(0.72, 0.22, textInterior);
    vec3 finalRgb = stSaturate3(mix(mappedRgb, vec3(safePeak), incand));
    finalRgb = stDither8Blue(finalRgb, Sampler1, gl_FragCoord.xy, 0.0);

    float fxPeak = max(calmFx.r, max(calmFx.g, calmFx.b));
    float outAlpha = max(baseG.a, stSaturate(worldDim + opaqueBeam + opaqueCannon + fxPeak));
    fragColor = vec4(finalRgb, outAlpha);
}
