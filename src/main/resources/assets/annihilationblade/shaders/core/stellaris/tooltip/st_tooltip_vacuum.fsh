#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_avaritia_cosmic.glsl>

// =================================================================================================
// 星穹引擎 Step 8.6 压轴终章：法则 5「真空衰变·坍缩（Vacuum Decay · Collapse · 2.95s）」全屏空间后处理 Pass
//   四幕宇宙史诗叙事（全屏空间覆盖背包/JEI/浑天仪/液态玻璃与黑洞观测舱，纯深空蓝青金白 0% 粉紫）：
//     1. 第一幕 (0.00~0.62s)：全屏史瓦西径向引力吸入 + 轻微涡旋拉长 + 双重深钴/冰青向心引力环急速收缩
//     2. 第二幕 (0.62~0.80s)：招牌 0.18s「瞬暗抽光死寂停拍」——外域压入 76% 极夜黑丝绒（文字核心清透护读）、
//                             全屏引力拉伸定格、黑洞奇点针尖白热与极细水平冰白变形针芒蓄满势能
//     3. 第三幕 (0.80~1.48s)：抹除超新星爆发——8-tap 蓝噪径向缩放冲击模糊 + 双重超新星激波
//                             + 撕开「无尽星空本源宇宙裂窗」（调用 stEvalAvaritiaCosmic 16 层星海与螺旋星系）与 8 道星海裂隙
//     4. 第四幕 (0.86~2.95s)：全屏「6 波长纯深空棱镜玻璃现实重绘波」（深钴→皇家蓝→切伦科夫青→冰绿青→星白→星金），
//                             波前外侧维持真空暗场拉伸，波前本身棱镜折射，波前内侧重绘为清晰璀璨新现实！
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

// 纯深空 6 波长棱镜色谱（0.0=深钴 -> 0.2=皇家蓝 -> 0.4=切伦科夫青 -> 0.6=冰绿青 -> 0.8=炽星白 -> 1.0=天文星金，0% 粉紫）
vec3 evalDeepSpacePrism6(float u) {
    float t = stSaturate(u) * 5.0;
    vec3 c0 = vec3(0.05, 0.18, 0.92); // 深钴蓝
    vec3 c1 = vec3(0.10, 0.44, 1.00); // 皇家蓝
    vec3 c2 = vec3(0.12, 0.90, 1.00); // 切伦科夫冰青
    vec3 c3 = vec3(0.36, 0.98, 0.92); // 冰绿青
    vec3 c4 = vec3(0.96, 0.99, 1.00); // 炽星白
    vec3 c5 = vec3(1.00, 0.80, 0.34); // 天文星金
    if (t < 1.0) return mix(c0, c1, t);
    if (t < 2.0) return mix(c1, c2, t - 1.0);
    if (t < 3.0) return mix(c2, c3, t - 2.0);
    if (t < 4.0) return mix(c3, c4, t - 3.0);
    return mix(c4, c5, t - 4.0);
}

void main() {
    float intensity = stSaturate(LawMeta.x);
    float lawProg = stSaturate(LawMeta.y);
    float guiScale = max(LawMeta.z, 1.0);
    float lawSeed = LawMeta.w;
    float timeSec = LawExtra.y;
    float bladePhase = stSaturate(LawExtra.w);

    vec2 pPx = texCoord * OutSize;
    float tVac = lawProg * 2.95;

    // 纯深空色板（0% 粉紫）
    vec3 cWhite = vec3(0.96, 0.99, 1.00);
    vec3 cCyan  = vec3(0.14, 0.92, 1.00);
    vec3 cRoyal = vec3(0.09, 0.36, 0.98);
    vec3 cGold  = vec3(1.00, 0.80, 0.34);
    vec3 cVelvet = vec3(0.002, 0.005, 0.016);

    // 真空衰变引力坍缩中心：优先锁定右侧黑洞观测舱中心，无双体舱时退化至法则原点
    vec2 centerPx = (PodBox.w > 0.5) ? PodBox.xy : LawOrigin.xy;
    float podR = (PodBox.w > 0.5) ? max(PodBox.z, 20.0 * guiScale) : (26.0 * guiScale);

    vec2 relC = pPx - centerPx;
    float distC = length(relC);
    vec2 radDir = (distC > 0.5) ? (relC / distC) : vec2(1.0, 0.0);
    vec2 tanDir = vec2(-radDir.y, radDir.x);
    float angC = stSafeAtan(relC.y, relC.x);
    float seedPhase = lawSeed * ST_TAU;
    float maxDiag = length(OutSize);

    // 主面板文字安全护罩（确保哪怕在 0.18s 瞬暗停拍与超新星爆发中，文字依然清澈通读！）
    vec2 relPanel = pPx - PanelBox.xy;
    float dPanel = sdRoundedBox(relPanel, max(PanelBox.zw, vec2(24.0 * guiScale)), 16.0 * guiScale);
    float textInterior = 1.0 - smoothstep(-24.0 * guiScale, -4.0 * guiScale, dPanel);

    // 预采样 64×64 蓝噪声（一致控制流，供 8-tap 径向冲击模糊抖动与最终 8-bit 抗色带）
    float blueN = texture(Sampler1, gl_FragCoord.xy / 64.0).r;

    vec2 totalDispPx = vec2(0.0);
    vec2 chromaVecPx = vec2(0.0);
    float dimVeil = 0.0;
    float radialBlurAmp = 0.0;
    float cosmicRiftMask = 0.0;
    float desatOldReality = 0.0;
    vec3 fxLight = vec3(0.0);

    if (intensity > 0.002) {
        // ── 全局重绘波前进度（0.86s 起步，与 st_liquid_glass / st_tooltip_theater 严格同速 440*guiScale） ──
        float stBoom = tVac - 0.80;
        float stRedraw = tVac - 0.86;
        float rRedraw = (stRedraw > 0.0) ? (stRedraw * 440.0 * guiScale + 14.0 * guiScale) : -120.0;
        // outsideRedraw: 1 = 尚未被 6 波长棱镜波重绘的“真空旧现实”；0 = 已被重绘恢复清晰的“新现实”
        float outsideRedraw = (stRedraw > 0.0)
            ? smoothstep(rRedraw - 16.0 * guiScale, rRedraw + 18.0 * guiScale, distC)
            : 1.0;

        // =========================================================================================
        // 第一幕 (0.00~0.62s) & 第二幕 (0.62~0.80s)：史瓦西向心引力吸入 → 招牌 0.18s 瞬暗抽光死寂停拍
        // =========================================================================================
        float inhaleBuild = smoothstep(0.0, 0.58, tVac);
        float holdBeforeRedraw = outsideRedraw * (1.0 - smoothstep(2.45, 2.92, tVac));

        // 1.1 全屏史瓦西向心引力拉扯 + 涡旋弯曲（外侧旧现实在被重绘波扫过前持续保持轻微绷紧，扫过即瞬间复原！）
        float pullStrength = inhaleBuild * mix(1.0, 0.36, smoothstep(0.80, 1.12, tVac)) * holdBeforeRedraw * intensity;
        if (pullStrength > 0.002) {
            float softCore = smoothstep(podR * 0.25, podR * 1.35, distC);
            float radialProfile = exp(-distC / max(maxDiag * 0.56, 220.0)) * softCore;
            // 正向采样偏移 radDir 会把远景内容向中心拉扯收缩！
            float pullPx = (24.0 * pullStrength) * guiScale * radialProfile * mix(1.0, 0.52, textInterior);
            float swirlPx = (10.5 * pullStrength) * guiScale * radialProfile * exp(-distC / max(podR * 4.2, 120.0));
            totalDispPx += radDir * pullPx + tanDir * swirlPx;
            chromaVecPx += radDir * (pullStrength * radialProfile * 2.4 * guiScale);
        }

        // 1.2 第一幕 (0.00~0.64s)：双重深钴→切伦科夫向心收缩引力环 + 向心引力吸流丝
        if (tVac < 0.66) {
            float inU = stSaturate(tVac / 0.61);
            float inEnv = smoothstep(0.0, 0.08, tVac) * (1.0 - smoothstep(0.56, 0.65, tVac)) * intensity;
            float rIn1 = mix(maxDiag * 0.62, podR * 0.55, inU * inU);
            float rIn2 = mix(maxDiag * 0.85, podR * 1.05, stSafePow(inU, 1.35));
            float dIn1 = abs(distC - rIn1);
            float dIn2 = abs(distC - rIn2);
            float ring1 = exp(-pow(dIn1 / max(2.2 * guiScale, 1.3), 2.0)) * 0.90 + exp(-dIn1 / max(12.0 * guiScale, 5.5)) * 0.34;
            float ring2 = exp(-pow(dIn2 / max(1.8 * guiScale, 1.1), 2.0)) * 0.65 + exp(-dIn2 / max(10.0 * guiScale, 4.8)) * 0.24;

            // 沿着 18 条径向引力通道高速汇入黑洞的纤细吸能流丝
            float streamPhase = abs(fract(angC * (18.0 / ST_TAU) + 0.5) - 0.5) * (ST_TAU / 18.0) * distC;
            float streamLine = exp(-pow(streamPhase / max(0.85 * guiScale, 0.7), 2.0));
            float streamPulse = smoothstep(0.25, 0.92, sin(distC / max(28.0 * guiScale, 14.0) + tVac * 15.0 + angC * 3.0) * 0.5 + 0.5);
            float streamBand = smoothstep(podR * 0.65, podR * 1.45, distC) * (1.0 - smoothstep(rIn1 * 0.85, rIn1 * 1.15, distC));
            float safeIn = mix(1.0, 0.45, textInterior);

            fxLight += (mix(cRoyal, cCyan, 0.35 + 0.50 * inU) * ((ring1 + ring2 * 0.85) * 0.68 + streamLine * streamPulse * streamBand * 0.45)
                      + cWhite * (exp(-pow(dIn1 / max(1.5 * guiScale, 1.0), 2.0)) * 0.58)) * (inEnv * safeIn);
        }

        // 1.3 全屏压暗弧线：0~0.62s 逐渐抽光 → 0.62~0.80s 极深黑丝绒 78% 死寂停拍 → 0.86s 后仅波前外侧旧现实保持暗场待重绘！
        float preDim = smoothstep(0.10, 0.60, tVac) * (1.0 - smoothstep(0.61, 0.64, tVac)) * 0.44;
        float deadSilence = smoothstep(0.60, 0.635, tVac) * (1.0 - smoothstep(0.785, 0.812, tVac));
        float oldRealityDim = smoothstep(0.79, 0.84, tVac) * outsideRedraw * (1.0 - smoothstep(2.25, 2.88, tVac)) * 0.52;

        // 黑洞奇点区挖空暗幕，让坍缩的白热针尖奇点在极夜丝绒幕布上宛如宇宙孤星！
        float podSpotlight = smoothstep(podR * 0.42, podR * 1.55, distC);
        float textDimScale = mix(1.0, 0.28, textInterior);
        dimVeil = max(preDim, max(deadSilence * 0.78, oldRealityDim)) * podSpotlight * textDimScale * intensity;
        desatOldReality = max(deadSilence * 0.55, oldRealityDim * 0.95) * podSpotlight * mix(1.0, 0.30, textInterior) * intensity;

        // 1.4 第二幕 (0.62~0.80s) 死寂停拍奇点视觉焦点：紧缩白青光子极限环 + 贯屏极细冷白水平针芒
        if (deadSilence > 0.002) {
            float pinR = podR * mix(0.46, 0.24, smoothstep(0.62, 0.79, tVac));
            float dPinRing = abs(distC - pinR);
            float pinRing = exp(-pow(dPinRing / max(1.35 * guiScale, 0.95), 2.0));
            float pinHalo = exp(-dPinRing / max(6.5 * guiScale, 3.2)) * 0.36;
            float pinCore = exp(-(distC * distC) / max(24.0 * guiScale * guiScale, 10.0));
            // 极细刀锋水平/垂直星针，在全屏死寂黑幕中拉出强烈视觉张力
            float hNeedle = exp(-abs(relC.y) / max(1.05 * guiScale, 0.82) - abs(relC.x) / max(OutSize.x * 0.52, 220.0));
            float vNeedle = exp(-abs(relC.x) / max(0.95 * guiScale, 0.80) - abs(relC.y) / max(125.0 * guiScale, 55.0)) * 0.72;
            float safeSil = mix(1.0, 0.48, textInterior);

            fxLight += (cWhite * (pinCore * 1.45 + pinRing * 1.15 + hNeedle * 0.95 + vNeedle * 0.65)
                      + cCyan  * (pinHalo + hNeedle * 0.48 + vNeedle * 0.36)) * (deadSilence * intensity * safeSil);
        }

        // =========================================================================================
        // 第三幕 (0.79~1.62s)：抹除超新星爆发 × 8-tap 蓝噪径向冲击模糊 × 「无尽星空本源宇宙裂窗」× 8 道星裂
        // =========================================================================================
        if (stBoom > -0.015) {
            // 3.1 0.80~1.08s 8-tap 蓝噪径向缩放冲击模糊强度（主面板正文中心适度克制防字晕，外域狂暴冲刺！）
            float zoomBurst = smoothstep(-0.008, 0.016, stBoom) * exp(-max(stBoom, 0.0) * 9.5) * intensity;
            radialBlurAmp = zoomBurst * smoothstep(podR * 0.25, podR * 1.45, distC) * mix(1.0, 0.34, textInterior);

            // 3.2 超新星破晓主爆光 + 双重冲击激波 + 宽银幕跨屏变形星芒（0.80~1.35s）
            float boomFlash = smoothstep(-0.008, 0.014, stBoom) * exp(-max(stBoom, 0.0) * 6.8) * intensity;
            if (boomFlash > 0.002) {
                float hBoom = exp(-abs(relC.y) / max(2.1 * guiScale, 1.2) - abs(relC.x) / max(OutSize.x * 0.78, 300.0));
                float vBoom = exp(-abs(relC.x) / max(1.5 * guiScale, 1.0) - abs(relC.y) / max(210.0 * guiScale, 90.0)) * 0.76;
                vec2 dp45 = vec2(relC.x + relC.y, relC.x - relC.y) * 0.70710678;
                float dBoom = (exp(-abs(dp45.x) / max(1.1 * guiScale, 0.85) - abs(dp45.y) / max(125.0 * guiScale, 55.0))
                             + exp(-abs(dp45.y) / max(1.1 * guiScale, 0.85) - abs(dp45.x) / max(125.0 * guiScale, 55.0))) * 0.62;
                float cFlash = exp(-(distC * distC) / max(podR * podR * 0.95, 220.0));

                float rShockA = (16.0 + max(stBoom, 0.0) * 980.0) * guiScale;
                float dShockA = abs(distC - rShockA);
                float shockA = exp(-pow(dShockA / max(3.0 * guiScale, 1.6), 2.0)) * 0.95
                             + exp(-dShockA / max(16.0 * guiScale, 7.0)) * 0.42;

                float safeBoom = mix(1.0, 0.52, textInterior);
                fxLight += (cWhite * (cFlash * 1.15 + hBoom * 1.05 + vBoom * 0.76 + dBoom * 0.58 + shockA * 0.72)
                          + cCyan  * (hBoom * 0.52 + shockA * 0.65 + dBoom * 0.42)
                          + cGold  * (hBoom * 0.38 + vBoom * 0.44 + cFlash * 0.35)) * (boomFlash * safeBoom);
            }

            // 3.3 「无尽星空本源宇宙裂窗」+ 7 道刀锋折角深空星海裂隙（0.80~1.34s 围绕黑洞盛开，1.38s 优雅愈合把 C 位让给 6 波长重绘波！）
            float riftEnv = smoothstep(0.0, 0.052, stBoom) * (1.0 - smoothstep(0.28, 0.56, stBoom)) * intensity;
            if (riftEnv > 0.002) {
                float riftReach = mix(podR * 1.15, podR * 2.95, smoothstep(0.0, 0.20, stBoom));
                // 轻微有机不规则边界的深空宇宙窗（替代死板正圆环，彻底打破圆框感）
                float polyWarp = 1.0 + 0.14 * cos(angC * 3.0 + seedPhase) + 0.08 * sin(angC * 5.0 - seedPhase * 1.7);
                float winR = riftReach * 0.64 * polyWarp;
                float ringWindow = smoothstep(podR * 0.84, podR * 1.04, distC)
                                 * (1.0 - smoothstep(winR * 0.78, winR * 1.06, distC));

                // 7 条长短错落、刚性刀锋折角的空间星海裂缝（零正弦软波浪，纯锐利时空撕裂几何！）
                float crackFill = 0.0;
                float crackRim = 0.0;
                if (distC < riftReach * 1.28 && distC > podR * 0.72) {
                    for (int k = 0; k < 7; k++) {
                        vec3 ch = stHash33(vec3(float(k) * 15.1, lawSeed * 31.7 + 4.3, 12.9));
                        float bAng = float(k) * (ST_TAU / 7.0) + (ch.x - 0.5) * 0.48 + seedPhase * 0.35;
                        // 刻意拉开长短层次（3 条长主裂 + 4 条中短副裂），构图极富张力
                        float kLen = riftReach * ((k % 2 == 0) ? mix(0.95, 1.22, ch.y) : mix(0.56, 0.82, ch.y));
                        if (distC > kLen) {
                            continue;
                        }
                        float uK = stSaturate((distC - podR * 0.72) / max(kLen - podR * 0.72, 1.0));
                        // 仅 1 处刚性微小折角（三角折线），保持刀锋级凌厉直线裂口而非波浪触须！
                        float kink = (abs(fract(uK * 0.85 + ch.z * 0.5) * 2.0 - 1.0) - 0.5) * 7.5 * guiScale * uK;
                        float dA = fract((angC - bAng) / ST_TAU + 0.5) - 0.5;
                        float arcD = abs(dA * ST_TAU * distC - kink);
                        // 锐利棱形刀口：根部宽 6.5px（隐约露出星海），迅速收尖成 0.35px 极锋裂尖
                        float crackHalfW = mix(6.5, 0.35, stSafePow(uK, 0.72)) * guiScale * smoothstep(0.0, 0.10, uK);
                        float fill = (1.0 - smoothstep(crackHalfW * 0.45, crackHalfW * 1.02, arcD)) * (1.0 - smoothstep(0.76, 1.0, uK));
                        float rim  = exp(-pow(abs(arcD - crackHalfW * 0.96) / max(0.88 * guiScale, 0.72), 2.0)) * (1.0 - smoothstep(0.82, 1.0, uK));
                        crackFill = max(crackFill, fill);
                        crackRim  = max(crackRim, rim);
                    }
                }

                // 严格避开主面板文字正文
                float riftClear = (1.0 - textInterior * 0.96);
                cosmicRiftMask = stSaturate(max(ringWindow * 0.84, crackFill) * riftEnv * riftClear);

                // 有机裂窗边缘的微细冰青/星白切口锋光（替代僵硬外圈圆线）
                float winRim = exp(-pow((distC - winR) / max(1.65 * guiScale, 1.05), 2.0)) * 0.52;
                fxLight += (cWhite * (crackRim * 0.88 + winRim * 0.48)
                          + mix(cCyan, cGold, 0.32) * (crackRim * 0.46 + winRim * 0.56)) * (riftEnv * riftClear);
            }
        }

        // =========================================================================================
        // 第四幕 (0.85~2.95s)：史诗全屏「6 波长纯深空棱镜玻璃现实重绘波（6-Band Prism Redraw Wave）」
        // =========================================================================================
        if (stRedraw > -0.015) {
            float waveEnv = smoothstep(-0.015, 0.045, stRedraw) * (1.0 - smoothstep(1.65, 2.09, stRedraw)) * intensity;
            if (waveEnv > 0.002) {
                // 4.1 棱镜波前凸透镜全屏物理折射位移（把扭曲旧世界平滑“熨平”重绘成清晰新现实！）
                float drMain = distC - rRedraw;
                float lensSig = (22.0 + min(max(stRedraw, 0.0), 1.2) * 10.0) * guiScale;
                float lensEnv = exp(-(drMain * drMain) / max(2.0 * lensSig * lensSig, 1.0)) * waveEnv;
                float lensWave = -sin(clamp(drMain / max(lensSig * 0.52, 5.0), -ST_PI, ST_PI));
                // 外域强棱镜折射（±16.5 GUI px），主面板正文内柔和护字（±7.5 GUI px）
                totalDispPx += radDir * (lensWave * 16.5 * guiScale * lensEnv * mix(1.0, 0.45, textInterior));
                chromaVecPx += radDir * (lensEnv * 3.8 * guiScale * mix(1.0, 0.42, textInterior));

                // 4.2 6 波长独立展开的纯深空天文棱镜光带（深钴 -> 皇家蓝 -> 切伦科夫青 -> 冰绿青 -> 星白 -> 天文星金）
                float prismSpread = (28.0 + min(max(stRedraw, 0.0), 1.0) * 14.0) * guiScale;
                vec3 prismSum = vec3(0.0);
                for (int b = 0; b < 6; b++) {
                    float bf = float(b) / 5.0; // 0=外前沿深钴蓝, 1=内尾沿天文星金
                    float rb = rRedraw + (0.5 - bf) * prismSpread;
                    float db = distC - rb;
                    float bandCore = exp(-pow(db / max((2.6 + bf * 0.5) * guiScale, 1.5), 2.0));
                    float bandGlow = exp(-abs(db) / max(7.2 * guiScale, 3.6)) * 0.28;
                    vec3 bCol = evalDeepSpacePrism6(bf);
                    prismSum += bCol * (bandCore * 0.46 + bandGlow);
                }

                // 棱镜中心锋利白热焦散主脊 + 沿环缓缓旋进的星金/冰青折射闪烁纹
                float causticRipple = 0.72 + 0.28 * cos(angC * 6.0 - stRedraw * 5.2 + seedPhase);
                float razorSpine = exp(-pow(drMain / max(1.85 * guiScale, 1.15), 2.0)) * causticRipple;
                // 波后新生现实内侧漂浮的细腻再生星金×冰青微尘（仅在波前内侧 0~75px 窄带闪耀，迅速还画面清净）
                float wakeBand = smoothstep(rRedraw - 78.0 * guiScale, rRedraw - 12.0 * guiScale, distC)
                               * (1.0 - smoothstep(rRedraw - 8.0 * guiScale, rRedraw + 6.0 * guiScale, distC));
                float wakeDust = stSafePow(stNoise2(pPx / max(16.0 * guiScale, 9.0) + vec2(stRedraw * 1.4, -stRedraw * 1.1)), 5.0) * wakeBand;

                float prismSafe = mix(1.0, 0.44, textInterior);
                fxLight += (prismSum * 0.86 + cWhite * (razorSpine * 0.66) + mix(cCyan, cGold, 0.5 + 0.5 * sin(angC * 4.0)) * (wakeDust * 1.15))
                         * (waveEnv * prismSafe);
            }
        }
    }

    // ── 一致控制流安全采样（含 0.80~1.08s 8-tap 蓝噪径向缩放冲击模糊，全部基于 textureLod 100% 零分支导数 UB） ──
    float edgePx = min(min(pPx.x, OutSize.x - pPx.x), min(pPx.y, OutSize.y - pPx.y));
    float borderTaper = smoothstep(0.0, 14.0 * guiScale, edgePx);
    vec2 invSize = 1.0 / max(OutSize, vec2(1.0));
    vec2 uvDisp = totalDispPx * invSize * borderTaper;
    vec2 uvChroma = chromaVecPx * invSize * borderTaper;

    vec2 uvR = clamp(texCoord + uvDisp - uvChroma * 0.72, vec2(0.001), vec2(0.999));
    vec2 uvG = clamp(texCoord + uvDisp, vec2(0.001), vec2(0.999));
    vec2 uvB = clamp(texCoord + uvDisp + uvChroma * 1.08, vec2(0.001), vec2(0.999));

    vec4 baseG = texture(Sampler0, uvG);
    vec3 sceneRgb = vec3(
        texture(Sampler0, uvR).r,
        baseG.g,
        texture(Sampler0, uvB).b
    );
    sceneRgb = max(stSanitize(sceneRgb), vec3(0.0));

    // 超新星首拍 8-tap 蓝噪抗条带径向缩放冲击模糊（使用 textureLod(..., 0.0) 绝对合规零性能浪费）
    if (radialBlurAmp > 0.004) {
        vec2 toCenterUv = (centerPx - pPx) * invSize;
        float blurSpan = min(length(toCenterUv), 0.45) * 0.20 * radialBlurAmp * borderTaper;
        vec2 stepDir = (distC > 1.0) ? (-radDir * invSize * (blurSpan * max(OutSize.x, OutSize.y))) : vec2(0.0);
        vec3 accum = vec3(0.0);
        float wSum = 0.0;
        for (int s = 0; s < 8; s++) {
            float fracS = (float(s) + blueN) / 8.0;
            float w = 1.0 - fracS * 0.55;
            vec2 sUv = clamp(uvG + stepDir * fracS, vec2(0.001), vec2(0.999));
            accum += max(stSanitize(textureLod(Sampler0, sUv, 0.0).rgb), vec3(0.0)) * w;
            wSum += w;
        }
        vec3 blurred = accum / max(wSum, 1.0e-4);
        sceneRgb = mix(sceneRgb, blurred, stSaturate(radialBlurAmp * 0.88));
    }

    // 色散洋红硬防护（严守 0% 粉紫铁律）
    float rbMin = min(sceneRgb.r, sceneRgb.b);
    float magExcess = max(rbMin * 0.76 - sceneRgb.g, 0.0) * step(0.0005, length(uvChroma));
    sceneRgb.g += magExcess * 1.05;

    // 真空旧现实冷调抽色 + 瞬暗丝绒暗幕
    float desatClamped = stSaturate(desatOldReality);
    if (desatClamped > 0.002) {
        float lum = stLuma(sceneRgb);
        vec3 vacCold = mix(vec3(lum), sceneRgb, 0.42) * vec3(0.76, 0.88, 1.12);
        sceneRgb = mix(sceneRgb, vacCold, desatClamped);
    }
    sceneRgb = mix(sceneRgb, cVelvet, stSaturate(dimVeil));

    // 无尽星空本源宇宙裂窗叠加（真实调用 stEvalAvaritiaCosmic 16 层随机轴旋转星海！）
    float riftClamped = stSaturate(cosmicRiftMask);
    if (riftClamped > 0.004) {
        vec2 cUv = (pPx - centerPx) / max(min(OutSize.x, OutSize.y) * 0.55, 120.0);
        vec3 cosmicDir = normalize(vec3(cUv.x, cUv.y, -1.05));
        vec3 cBgLin, cStarsLin;
        stEvalAvaritiaCosmic(cosmicDir, timeSec * 1.35 + lawSeed * 5.0, 1.15, bladePhase, 1.45, cBgLin, cStarsLin);
        vec3 cosmicSrgb = stLinearToSrgb(stSaturate3(cBgLin * 0.90 + cStarsLin * 1.25));
        // 再次确保宇宙裂窗内纯正蓝青金白（0% 粉紫）
        float cRbMin = min(cosmicSrgb.r, cosmicSrgb.b);
        cosmicSrgb.g += max(cRbMin * 0.76 - cosmicSrgb.g, 0.0);
        sceneRgb = mix(sceneRgb, cosmicSrgb, riftClamped * 0.92);
    }

    // 软肩部压缩加光 + 蓝噪抗色带
    vec3 calmFx = fxLight / (vec3(1.0) + max(fxLight - vec3(0.72), vec3(0.0)) * 0.90);
    vec3 finalRgb = stSaturate3(stSanitize(sceneRgb + calmFx));
    finalRgb = stDither8Blue(finalRgb, Sampler1, gl_FragCoord.xy, 0.0);

    float fxPeak = max(calmFx.r, max(calmFx.g, calmFx.b));
    float outAlpha = max(baseG.a, stSaturate(dimVeil + riftClamped + fxPeak));
    fragColor = vec4(finalRgb, outAlpha);
}
