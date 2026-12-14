#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// 星穹引擎 Step 8.6 终极重铸：法则 4「伽马霆爆（Gamma Thunderburst · 3.40s）」星穹龙骸轨道炮阵列 Pass
//   纯深空蓝青星金炽白（0% 粉紫），严守 OpenGL 3.2 Core / GLSL 150 无保留字、无分支隐式导数采样红线：
//     1. 第一幕 (0.00~1.48s)：4 门「星穹机械龙骸追猎炮」自屏幕外域错峰弧线滑入，实时转头追踪玩家光标，
//                             临射前 0.09s 双校准激光合拢瞬锁 → 粒子龙颚撕裂张开 → 脉动光柱爆射 + 后坐弹飞；
//     2. 第二幕前段 (1.22~2.03s)：4 门外域环阵卫炮正/反随机多米诺连射净场；
//     3. 第二幕压轴 (1.66~2.94s)：双翼 1.85× 巨兽级「星穹龙王重炮」降临，1.98~2.14s 触发 0.16s「凝时抽光停拍」
//                                 （极夜黑丝绒 74% 压暗 + 三重星穹法阵光轮 + 12 道抽能光丝涌入龙喉）→
//                                 2.14s 双巨炮轰出多层复合灭星主柱（暗边高对比衬底 + 高速前进马赫音爆环 +
//                                 双股缠绕螺旋电浆丝 + 炮口反冲泄压尾焰）并原地硬抗震颤狂轰 0.36s；
//                                 交叉点炸出 8-tap 蓝噪径向冲击模糊 + 失控伽马等离子核爆球 + 三重超音速冲击波 +
//                                 6 道全屏狂暴 Lichtenberg 雷暴电网，2.38s 二次过载临界暴涨后恐怖反冲掀飞；
//     4. 第三幕 (2.70~3.40s)：双主柱抽成刺眼白热发丝断灭 + 16 裂熔融焦痕冷却为星金余烬 + 24 枚热对流微星尘升腾。
// =================================================================================================

uniform sampler2D Sampler0; // 完整全屏前置合成缓冲（游戏/JEI背景 + Pass -2/-1 + Pass 3 液态玻璃与黑洞）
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

// Java 端 0-GC 物理积分并经 GL20.glUniform4fv 上传的 8 槽星穹龙骸轨道炮阵列
uniform vec4 CannonA[8];    // xy=炮体中心物理像素(GL Y-up), zw=发射方向单位向量(GL Y-up)
uniform vec4 CannonB[8];    // x=物理基准半径R, y=jawOpen(0..1.12), z=charge01(0..1), w=alpha(0..1)
uniform vec4 CannonC[8];    // x=beamWidthScale, y=beamIntensity, z=beamReach01, w=tier(0/1)+seed

in vec2 texCoord;
out vec4 fragColor;

#moj_import <annihilationblade:st_tooltip_gamma_lib.glsl>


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

    // 纯深空蓝青星金炽白色板（0% 粉紫）
    vec3 cWhite   = vec3(0.98, 0.99, 1.00);
    vec3 cHotGold = vec3(1.00, 0.90, 0.56);
    vec3 cGold    = vec3(1.00, 0.77, 0.26);
    vec3 cEmber   = vec3(0.96, 0.54, 0.14);
    vec3 cCyan    = vec3(0.14, 0.93, 1.00);
    vec3 cRoyal   = vec3(0.09, 0.36, 0.98);
    vec3 cAbyss   = vec3(0.003, 0.007, 0.020);

    // 主面板正文保护罩（确保巨炮轰过面板时文字依旧锐利可读，不被死白洗掉！）
    vec2 relPanel = pPx - PanelBox.xy;
    float dPanel = sdRoundedBox(relPanel, max(PanelBox.zw, vec2(24.0 * guiScale)), 16.0 * guiScale);
    float textInterior = 1.0 - smoothstep(-24.0 * guiScale, -4.0 * guiScale, dPanel);

    vec2 totalDispPx = vec2(0.0);
    vec2 chromaVecPx = vec2(0.0);
    float worldDim = 0.0;
    float radialBlurAmp = 0.0;

    // 分层合成缓冲：先叠加光束体，再叠加星穹龙首装甲（令张开的龙颚夹住巨柱根部！）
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
        // 0. 全屏极夜四阶反差压暗（追猎 28% → 环阵 40% → 1.98~2.14s 凝时抽光停拍 74% → 终极核爆狂轰 62%）
        // =========================================================================================
        float dimWave1  = smoothstep(0.00, 0.18, tGam) * (1.0 - smoothstep(1.30, 1.50, tGam)) * 0.28;
        float dimRing   = smoothstep(1.32, 1.56, tGam) * (1.0 - smoothstep(1.94, 2.08, tGam)) * 0.40;
        float dimFreeze = smoothstep(1.96, 2.01, tGam) * (1.0 - smoothstep(2.125, 2.155, tGam)) * 0.74;
        float dimFinale = smoothstep(1.74, 2.12, tGam) * (1.0 - smoothstep(2.88, 3.34, tGam)) * 0.62;
        worldDim = max(max(dimWave1, dimRing), max(dimFreeze, dimFinale)) * mix(1.0, 0.28, textInterior) * intensity;

        // =========================================================================================
        // 1. 逐槽渲染 8 槽「星穹龙骸轨道炮」：瞄准双激光 + 多层复合灭星主柱 + 马赫音爆环 + 龙首 SDF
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

            // ── 1.1 蓄力与凝时锁定：双校准激光高速合拢，锁死瞬间严丝合缝并成一条炽热准星束！ ──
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

            // ── 1.2 光柱渲染：小炮保持利落脉动光柱；终极龙王升格为「多层熔金冰青复合灭星主柱 + 3D 透视马赫音爆环 + 双螺旋电浆丝」 ──
            if (beamInten > 0.004 && beamWidthScale > 0.01 && sAlong > R * 0.34) {
                float dropReach = beamReach01 * screenDiag;
                float muzzleCone = smoothstep(R * 0.38, R * 1.15, sAlong);
                float dropMask = smoothstep(R * 0.38, R * 0.92, sAlong)
                               * (1.0 - smoothstep(dropReach - 18.0 * guiScale, dropReach + 12.0 * guiScale, sAlong));

                float baseCoreW = (isSovereign > 0.5 ? 15.0 : 5.4) * guiScale;
                float baseSheathW = (isSovereign > 0.5 ? 30.0 : 13.5) * guiScale;
                // 炮口根部略微收束出膛，彻底消灭炮口处横向大云团与垂直切缝！
                float muzzlePinch = mix(0.62, 1.0, muzzleCone);
                float coreHalfW = max(baseCoreW * beamWidthScale * muzzlePinch, 1.00 * guiScale);
                float sheathHalfW = max(baseSheathW * beamWidthScale * muzzlePinch, 3.6 * guiScale);

                if (dropMask > 0.002 && absAcross < sheathHalfW * 3.05) {
                    float sheathCut = (1.0 - smoothstep(sheathHalfW * 1.75, sheathHalfW * 3.00, absAcross))
                                    * smoothstep(R * 0.38, R * 1.25, sAlong);

                    // 终极巨炮专属：光柱紧邻外侧压出「黑曜高对比反差沟」（仅在炮口前方展开，无垂直切线）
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

                    // 内部咆哮等离子湍流丝纹 + 高饱和熔金/冰青层次（彻底拒绝平铺惨白！）
                    float flowFast = stNoise2(vec2(sAlong / max(42.0 * guiScale, 20.0) - tGam * 22.0, across / max(13.0 * guiScale, 7.0) + seed * 7.0));
                    float coreStriation = stNoise2(vec2(sAlong / max(68.0 * guiScale, 30.0) - tGam * 32.0, across / max(4.8 * guiScale, 3.0) + seed * 13.0));
                    float flowSpiral = sin(sAlong / max(20.0 * guiScale, 9.5) - tGam * 28.0 + across / max(14.0 * guiScale, 6.5) + flowFast * 2.4 + seed * ST_TAU) * 0.5 + 0.5;
                    float machDiamond = 0.76 + 0.24 * sin(sAlong / max(14.0 * guiScale, 7.0) - tGam * 46.0 + flowFast * 2.6);

                    float solidMask = (1.0 - smoothstep(coreHalfW * 0.54, coreHalfW * 1.06, absAcross)) * dropMask * beamInten;
                    // 仅中心 36% 窄脊冲向炽白，外侧 64% 保留炽烈熔金×星金高饱和等离子流纹！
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

                    // 中心文本保护：面板内略降不透明度，文字透过高饱和金光清晰可见！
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

                    // ── 终极龙王专属复合结构：1) 完整 3D 透视闭合椭圆马赫音爆环；2) 炮口磁约束环；3) 双股缠绕螺旋电浆丝 ──
                    if (isSovereign > 0.5 && beamWidthScale > 0.26) {
                        float sovStructEnv = smoothstep(0.26, 0.56, beamWidthScale) * dropMask * beamInten * muzzleCone;

                        // (A) 完整闭合 3D 透视斜椭圆马赫音爆环（环绕光柱高速前冲，前弧炽亮、背弧略隐，绝无悬浮断括号！）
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

                        // (B) 炮口磁约束闭合椭圆压缩环（紧贴龙颚前方 sAlong ≈ 1.20*R，直观凸显恐怖出膛能量压缩！）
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

                        // (C) 双股缠绕螺旋高压等离子光丝（熔金丝 × 切伦科夫冰青丝交错螺旋绕柱狂飙！）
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

            // ── 1.3 星穹几何龙首 / 机械星骸炮本体 SDF（终极龙王大外接圆 2.98*R，绝不裁切第三重法环与尾焰！） ──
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
        // 2. 多光束交叉相长干涉爆闪（高饱和熔金→星白，克制护字不洗白！）
        // =========================================================================================
        float interBoost = smoothstep(0.95, 1.90, beamOverlap);
        if (interBoost > 0.002) {
            fxLight += mix(vec3(1.00, 0.68, 0.14), cWhite, 0.36) * (interBoost * 0.48 * mix(1.0, 0.30, textInterior));
        }

        // =========================================================================================
        // 3. 狂暴 Lichtenberg 高压雷暴电网：
        //    - 普通追猎/环阵：2 道高压电弧；
        //    - 压轴双龙王交叉狂轰：升级为 6 道全屏分叉雷暴闪电链（双炮互击 + 爆心直劈黑洞 + 面板四角全覆盖！）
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
                    // 压轴终极雷暴电网（6 道星金×切伦科夫分叉闪电链！）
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
        // 4. 压轴精密双环六边形锁定准星 + 「伽马等离子核爆奇点」+ 三重超音速冲击波 + 16 裂焦痕 + 24 升腾火星
        // =========================================================================================
        // 4.1 压轴双龙王蓄力与 0.16s 凝时抽光锁定期（1.68~2.14s）：双层反旋六边形准星紧缩锁死！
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

                // 停拍期把准星正中略微挖亮，成为极夜黑丝绒中的视觉焦点！
                worldDim *= smoothstep(12.0 * guiScale, 68.0 * guiScale, distR);
                fxLight += (cWhite * (hexWire1 * (0.82 + 0.55 * lockFlash) + inRing * 0.65 + pinCenter * 1.25)
                          + mix(cCyan, cGold, 0.50 + 0.50 * lockFlash) * (hexWire1 * 0.58 + hexWire2 * 0.74 + ticks * 0.82)) * retEnv;
            }
        }

        // 4.2 爆心核爆奇点 / 径向冲击模糊 / 三重冲击波 / 二次过载暴涨 / 16 裂熔融焦痕
        if (impAge >= 0.0 && impStr > 0.01) {
            float isSovImp = step(0.85, impStr);
            vec2 radF = (distF > 0.5) ? (relF / distF) : vec2(1.0, 0.0);
            float angF = stSafeAtan(relF.y, relF.x);

            // (A) 终极双龙王专属：8-tap 蓝噪径向缩放冲击模糊驱动量（2.14s 首爆 + 2.38s 二次过载双脉动！）
            if (isSovImp > 0.5) {
                float zoom1 = smoothstep(0.0, 0.022, impAge) * exp(-impAge * 7.4);
                float zoom2 = smoothstep(0.22, 0.252, impAge) * exp(-max(impAge - 0.24, 0.0) * 9.8) * 0.74;
                radialBlurAmp = stSaturate((zoom1 + zoom2) * 0.94) * intensity * mix(1.0, 0.30, textInterior);
            }

            // (B) 终极双龙王专属：「伽马核爆奇点 / 失控等离子涡环核球」（极强色彩层次 + 清晰旋转涡臂，绝不糊成惨白圆饼！）
            if (isSovImp > 0.5 && impAge < 0.80) {
                float odPop = exp(-pow((impAge - 0.24) / 0.055, 2.0));
                float coreEnv = smoothstep(0.0, 0.020, impAge) * (1.0 - smoothstep(0.46, 0.78, impAge)) * intensity;
                float superR = (42.0 + 18.0 * exp(-impAge * 5.8) + 18.0 * odPop) * guiScale;

                // 激波真空暗衬环：核球紧外侧压深背景，核球内部同时压出深邃螺旋对比槽，让 8 翼等离子涡流历历在目！
                float cavityBand = smoothstep(superR * 0.78, superR * 1.15, distF)
                                 * (1.0 - smoothstep(superR * 1.42, superR * 2.30, distF));
                worldDim = max(worldDim, cavityBand * 0.58 * coreEnv * mix(1.0, 0.20, textInterior));

                if (distF < superR * 2.70 && coreEnv > 0.003) {
                    float uCore = distF / max(superR, 1.0);
                    float vortexA = 0.5 + 0.5 * cos(angF * 8.0 - impAge * 18.0 - distF / max(15.0 * guiScale, 8.0) + lawSeed * ST_TAU);
                    float vortexB = 0.5 + 0.5 * sin(angF * 5.0 + impAge * 13.0 + distF / max(20.0 * guiScale, 10.0));
                    float spiralArm = smoothstep(0.28, 0.94, vortexA);
                    float darkTrough = (1.0 - spiralArm) * smoothstep(0.28, 0.65, uCore) * (1.0 - smoothstep(0.95, 1.45, uCore));
                    // 核球外圈旋转涡槽轻压底光，凸显清晰高能结构纹理！
                    worldDim = max(worldDim, darkTrough * 0.42 * coreEnv * mix(1.0, 0.14, textInterior));

                    float pinCore = exp(-(uCore * uCore) * 9.5); // 仅最中心 30% 针芯冲炽白！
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

            // (C) 三重超音速折射冲击波（终极炮更猛更宽 + 0.24s 二次过载追加第四道高速冲击波！）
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

                // 0.24s 二次过载临界暴涨追击冲击波！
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

        // 4.3 光标受光束扫中时的切伦科夫-星金微型护盾偏转环（纯视觉交互彩蛋！）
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

        // 4.4 第三幕 (2.38~3.38s)：自双龙王核爆交叉区升腾的 24 枚热对流星金微星尘余烬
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

    // ── 一致控制流安全采样 + 8-tap 蓝噪径向冲击缩放模糊（textureLod 0.0 100% 遵守 GLSL 150 无分支导数红线！） ──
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

    // 双龙王交叉爆点 8-tap 蓝噪抗条带径向缩放冲击模糊（一帧拉满冲击速度感！）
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

    // 色散洋红毛边硬防护（严守 0% 粉紫铁律）
    float rbMin = min(sceneRgb.r, sceneRgb.b);
    float magExcess = max(rbMin * 0.76 - sceneRgb.g, 0.0) * step(0.0005, length(uvChroma));
    sceneRgb.g += magExcess * 1.05;

    // 1. 全屏极夜反差压暗（含凝时停拍黑丝绒、巨炮暗对比沟与核球激波暗衬环）
    sceneRgb = mix(sceneRgb, cAbyss, stSaturate(worldDim));
    // 2. 实心不透光伽马光柱覆写
    float opaqueBeam = stSaturate(beamBodyOpaque);
    sceneRgb = mix(sceneRgb, beamBodyCol, opaqueBeam);
    // 3. 星穹机械龙首黑曜装甲覆写（严格盖于光柱根部两侧，张开的粒子龙颚清晰利落不被糊白！）
    float opaqueCannon = stSaturate(cannonBodyMask);
    sceneRgb = mix(sceneRgb, cannonBodyCol, opaqueCannon);

    // 4. C1 平滑 AgX 式炽白核芯 + 保色相软肩部压缩：
    //    外层熔金与切伦科夫冰青保持极高饱和层次，仅光柱中心 20% 脊线与核爆奇点正芯炽烈冲白（0.98~1.00），绝不发灰亦绝不糊屏！
    vec3 totalEmit = fxLight + cannonEmit * mix(1.0, 0.90, opaqueBeam);
    float emitMax = max(totalEmit.r, max(totalEmit.g, totalEmit.b));
    float compMax = (emitMax > 0.62) ? (0.62 + 0.56 * (1.0 - exp(-(emitMax - 0.62) / 0.56))) : emitMax;
    vec3 calmFx = (emitMax > 1.0e-4) ? (totalEmit * (compMax / emitMax)) : vec3(0.0);

    vec3 sumRgb = max(stSanitize(sceneRgb + calmFx), vec3(0.0));
    float sumPeak = max(sumRgb.r, max(sumRgb.g, sumRgb.b));
    float safePeak = (sumPeak > 0.76) ? (0.76 + 0.24 * (1.0 - exp(-(sumPeak - 0.76) / 0.24))) : sumPeak;
    vec3 mappedRgb = (sumPeak > 1.0e-4) ? (sumRgb * (safePeak / sumPeak)) : vec3(0.0);
    // 真实 AgX 高能物理白热路径：仅当能量峰 > 1.24（光束最核心与交叉核爆正芯）时自然向炽星白过渡，拉满视觉热感！
    float incand = smoothstep(1.22, 1.95, sumPeak) * mix(0.72, 0.22, textInterior);
    vec3 finalRgb = stSaturate3(mix(mappedRgb, vec3(safePeak), incand));
    finalRgb = stDither8Blue(finalRgb, Sampler1, gl_FragCoord.xy, 0.0);

    float fxPeak = max(calmFx.r, max(calmFx.g, calmFx.b));
    float outAlpha = max(baseG.a, stSaturate(worldDim + opaqueBeam + opaqueCannon + fxPeak));
    fragColor = vec4(finalRgb, outAlpha);
}
