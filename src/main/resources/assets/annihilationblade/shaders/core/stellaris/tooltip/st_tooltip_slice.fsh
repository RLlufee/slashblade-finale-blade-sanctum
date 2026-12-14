#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// 星穹引擎 Step 8.5：宇宙弦切（方案 A）全屏空间斩裂 Pass（RTX 4060 实图精修版）
//   复用「幻影审判」fx_slice_scene 空间切裂错位物理，翻译为纯深空蓝青金白（0% 粉紫）：
//     1. 第一幕 (0.00~0.62s)：5 道快闪连斩织网（局部疾闪滑移后迅速绷紧成纤细弦丝，绝不糊屏）
//     2. 第二幕 (0.62~1.24s)：主刀横贯全屏（连带外部背包/JEI 与玻璃/黑洞统一半平面锐利错位定格 + 黑曜虚空裂隙）
//     3. 第三幕 (1.24~1.95s)：咔哒收刀闭合（高速回弹微过冲锁回 0px + 锐利 < O > 拓扑弦环收尾）
// =================================================================================================

uniform sampler2D Sampler0; // 完整全屏前置合成缓冲（游戏/JEI背景 + Pass -2/-1 + Pass 3 液态玻璃与黑洞）

uniform vec2 OutSize;       // 全屏物理像素尺寸 (fbW, fbH)
uniform vec4 SliceMeta;     // x=effectiveIntensity(0..1), y=lawProgress(0..1), z=guiScale, w=lawSeed
uniform vec4 SliceOrigin;   // xy=法则触发原点全屏物理像素, zw=主刀单位方向 (GL Y-up)
uniform vec4 PanelBox;      // xy=主面板中心物理像素, zw=主面板半宽高物理像素
uniform vec4 PodBox;        // xy=黑洞舱中心物理像素, z=黑洞舱外半径物理像素, w=hasPod(0..1)

in vec2 texCoord;
out vec4 fragColor;

void evalWebCut(
    vec2 pPx,
    vec2 anchorPx,
    vec2 dir,
    float halfLenPx,
    float tipReachNorm,
    float slipPx,
    float gapHalfPx,
    float seamAmp,
    float guiScale,
    inout vec2 totalOffsetPx,
    inout float localDispMask,
    inout float voidGap,
    inout vec3 bladeGlow
) {
    vec2 perp = vec2(-dir.y, dir.x);
    vec2 rel = pPx - anchorPx;
    float along = dot(rel, dir);
    float across = dot(rel, perp);
    float absAcross = abs(across);

    // 剑尖高速扫掠与两端尖锐收笔
    float tipLimit = mix(-halfLenPx, halfLenPx, stSaturate(tipReachNorm));
    float startEnv = smoothstep(-halfLenPx * 1.12, -halfLenPx * 0.65, along);
    float tipEnv = 1.0 - smoothstep(tipLimit - 22.0 * guiScale, tipLimit + 6.0 * guiScale, along);
    float alongMask = startEnv * tipEnv;
    if (alongMask <= 0.002) {
        return;
    }

    float band = exp(-absAcross / max(26.0 * guiScale, 12.0));
    float side = (across >= 0.0) ? 1.0 : -1.0;
    totalOffsetPx += dir * (side * slipPx * alongMask * band);
    localDispMask = max(localDispMask, alongMask * exp(-absAcross / max(18.0 * guiScale, 8.0)) * step(0.5, abs(slipPx)));

    if (gapHalfPx > 0.25) {
        voidGap = max(voidGap, alongMask * (1.0 - smoothstep(gapHalfPx * 0.42, gapHalfPx, absAcross)));
    }

    float wallDist = abs(absAcross - gapHalfPx * 0.72 * alongMask);
    float core = exp(-pow(wallDist / max(1.10 * guiScale, 0.85), 2.0)) * alongMask * seamAmp;
    float halo = exp(-wallDist / max(5.2 * guiScale, 2.8)) * alongMask * seamAmp;
    vec3 ksCol = (across >= 0.0) ? vec3(0.14, 0.92, 1.00) : vec3(1.00, 0.80, 0.36);
    bladeGlow += vec3(0.96, 0.99, 1.00) * (core * 1.05) + ksCol * (halo * 0.42);
}

void main() {
    float intensity = stSaturate(SliceMeta.x);
    float lawProg = stSaturate(SliceMeta.y);
    float guiScale = max(SliceMeta.z, 1.0);
    float lawSeed = SliceMeta.w;

    vec2 pPx = texCoord * OutSize;
    float tStr = lawProg * 1.95;

    vec2 totalOffsetPx = vec2(0.0);
    float localDispMask = 0.0;
    float voidGap = 0.0;
    vec3 bladeGlow = vec3(0.0);

    vec3 cWhite = vec3(0.96, 0.99, 1.00);
    vec3 cCyan  = vec3(0.14, 0.92, 1.00);
    vec3 cGold  = vec3(1.00, 0.80, 0.36);

    vec2 masterDir = normalize(SliceOrigin.zw + vec2(1.0e-5, 0.0));
    float masterAng = stSafeAtan(masterDir.y, masterDir.x);
    vec2 masterOrigin = mix(SliceOrigin.xy, PanelBox.xy, 0.42);
    float diagHalf = length(max(PanelBox.zw, vec2(48.0 * guiScale)));

    if (intensity > 0.002) {
        // ── 第一幕 (0.00~0.84s)：5 道快闪连斩织网（劈出瞬时局部错位后立刻收束成纤细绷紧弦丝） ──
        float webEndMask = 1.0 - smoothstep(0.64, 0.84, tStr);
        float masterShockPulse = exp(-pow((tStr - 0.635) / 0.048, 2.0));
        if (webEndMask > 0.002) {
            float angleOffsets[5] = float[5](0.64, -0.88, 1.38, -0.36, 2.06);
            for (int k = 0; k < 5; k++) {
                float tStart = 0.015 + float(k) * 0.088;
                float age = tStr - tStart;
                if (age <= 0.0) {
                    continue;
                }
                vec3 rnd = stHash33(vec3(float(k) * 7.31, lawSeed * 31.7 + 1.9, 13.7));
                float ang = masterAng + angleOffsets[k] + (rnd.x - 0.5) * 0.22;
                vec2 kDir = vec2(cos(ang), sin(ang));

                vec2 anchor;
                if (k == 0) {
                    anchor = SliceOrigin.xy;
                } else if (k == 2 && PodBox.w > 0.5) {
                    anchor = mix(PanelBox.xy, PodBox.xy, 0.62) + (rnd.yz - 0.5) * vec2(26.0, 42.0) * guiScale;
                } else {
                    anchor = PanelBox.xy + (rnd.yz - 0.5) * PanelBox.zw * 1.05;
                }

                float tipReach = smoothstep(0.0, 0.062, age);
                // 瞬时错位：出刀 0.04~0.16s 爆发滑移与裂隙，随后迅速收束回 ~2px 绷紧细弦等待主刀
                float strikeBurst = smoothstep(0.01, 0.045, age) * exp(-max(age - 0.045, 0.0) * 6.5);
                float slipSign = (mod(float(k), 2.0) < 0.5) ? 1.0 : -1.0;
                float slipMag = ((9.5 + 3.0 * rnd.z) * strikeBurst + 2.0 * smoothstep(0.01, 0.05, age)) * guiScale * webEndMask * intensity;
                float gapHalf = (3.4 * strikeBurst + 0.55) * guiScale * webEndMask * intensity;
                float flashSpike = exp(-pow((age - 0.038) / 0.040, 2.0)) * 0.95;
                float tautThread = (0.20 + 0.52 * masterShockPulse) * smoothstep(0.02, 0.06, age);
                float seamAmp = (flashSpike + tautThread) * webEndMask * intensity;
                float halfLen = diagHalf * (0.72 + 0.24 * rnd.y) + 34.0 * guiScale;

                evalWebCut(
                    pPx, anchor, kDir, halfLen, tipReach,
                    slipSign * slipMag, gapHalf, seamAmp, guiScale,
                    totalOffsetPx, localDispMask, voidGap, bladeGlow
                );
            }
        }

        // ── 第二幕 & 第三幕 (0.62~1.95s)：主刀横贯全屏劈开错位定格 → 咔哒收刀闭合 ──
        if (tStr >= 0.615) {
            float tm = tStr - 0.62;
            vec2 mPerp = vec2(-masterDir.y, masterDir.x);
            vec2 mRel = pPx - masterOrigin;
            float along = dot(mRel, masterDir);
            float across = dot(mRel, mPerp);
            float absAcross = abs(across);

            // 主刀 0.042s 横扫全屏
            float maxSpan = length(OutSize) * 1.15;
            float drawReach = smoothstep(0.0, 0.042, tm) * maxSpan;
            float sweepMask = 1.0 - smoothstep(drawReach - 32.0 * guiScale, drawReach + 8.0 * guiScale, abs(along));

            // 错位曲线：0.62->0.675s 劈开；0.675->1.24s 定格；1.24->1.365s 咔哒高速闭合；1.365->1.44s 微弹锁稳
            float openCurve = 1.0 - pow(1.0 - stSaturate((tStr - 0.62) / 0.055), 3.0);
            float holdDrift = 1.0 - 0.05 * stSaturate((tStr - 0.68) / 0.56);
            float closeU = stSaturate((tStr - 1.24) / 0.125);
            float closeCurve = 1.0 - closeU * closeU * closeU;
            float snapRebound = (tStr >= 1.365 && tStr <= 1.445)
                ? (-0.070 * sin(((tStr - 1.365) / 0.08) * ST_PI))
                : 0.0;
            float activeShear = (tStr < 1.365) ? (openCurve * holdDrift * closeCurve) : snapRebound;

            float masterSlipPx = 19.0 * guiScale * activeShear * intensity;
            float side = (across >= 0.0) ? 1.0 : -1.0;
            totalOffsetPx += masterDir * (side * masterSlipPx * sweepMask);

            // 局部切壁棱镜色散遮罩（仅在主切口 ±26px 附近触发强烈 RGB 棱镜色散，远端双半屏保持像素级锐利零紫边！）
            float shearActive = stSaturate(abs(activeShear) * 1.25) * sweepMask * intensity;
            localDispMask = max(localDispMask, exp(-absAcross / max(22.0 * guiScale, 10.0)) * shearActive);

            // 黑曜虚空裂隙（随主错位量张开，闭合瞬间严格归零）
            float masterGapHalf = abs(masterSlipPx) * 0.34;
            if (masterGapHalf > 0.3) {
                float gapProfile = 1.0 - smoothstep(masterGapHalf * 0.42, masterGapHalf, absAcross);
                voidGap = max(voidGap, gapProfile * sweepMask);
            }

            // 沿裂隙双侧刀壁燃烧的 Kaiser-Stebbins 冷暖斩锋 + 咔哒收刀瞬闪
            float strikeFlash = exp(-pow((tStr - 0.642) / 0.048, 2.0)) * 1.15;
            float holdGlow = 0.56 * openCurve * (1.0 - smoothstep(1.24, 1.39, tStr));
            float snapFlash = exp(-pow((tStr - 1.365) / 0.038, 2.0)) * 1.25;
            float residueGlow = 0.18 * exp(-max(tStr - 1.365, 0.0) * 4.2) * step(1.365, tStr);
            float wallEnv = (strikeFlash + holdGlow + snapFlash + residueGlow) * sweepMask * intensity;

            float wallDist = abs(absAcross - masterGapHalf * 0.85 * sweepMask);
            float flicker = 0.90 + 0.10 * sin(tStr * 42.0 + along * 0.06 / guiScale);
            float wallCore = exp(-pow(wallDist / max(1.35 * guiScale, 0.95), 2.0)) * wallEnv * flicker;
            float wallHalo = exp(-wallDist / max(9.5 * guiScale, 4.5)) * wallEnv;
            vec3 ksMaster = (across >= 0.0) ? cCyan : cGold;
            bladeGlow += cWhite * (wallCore * 1.15) + ksMaster * (wallHalo * 0.52);

            // 主刀劈开瞬间双向疾驰的 2 枚达朗贝尔尖锐扭结（0.62~0.98s）
            if (tStr < 1.00) {
                float kDist = (24.0 + tm * 740.0) * guiScale;
                float kFade = smoothstep(0.0, 0.03, tm) * (1.0 - smoothstep(0.22, 0.36, tm)) * intensity;
                for (int j = 0; j < 2; j++) {
                    float ks = (j == 0) ? 1.0 : -1.0;
                    vec2 kp = vec2(along - ks * kDist, across);
                    float kd = length(kp);
                    float kCore = exp(-(kd * kd) / max(16.0 * guiScale * guiScale, 8.0));
                    float kFlare = (exp(-abs(kp.x) / (1.3 * guiScale) - abs(kp.y) / (22.0 * guiScale))
                                  + exp(-abs(kp.y) / (1.3 * guiScale) - abs(kp.x) / (22.0 * guiScale))) * 0.78;
                    bladeGlow += mix(cWhite, cCyan, 0.35) * ((kCore * 1.05 + kFlare) * kFade);
                }
            }

            // 1.355s 咔哒收刀闭合瞬间爆裂锐利 < O > 拓扑闭合弦环（空心环带护字不糊白）
            if (tStr >= 1.34) {
                float st = tStr - 1.355;
                float snapEnv = smoothstep(-0.015, 0.025, st) * exp(-max(st, 0.0) * 3.10) * intensity;
                float rLoop = (18.0 + max(st, 0.0) * 360.0) * guiScale;
                float distO = length(mRel);
                float ellAng = stSafeAtan(across, along);
                float loopMod = rLoop * (1.0 + 0.14 * cos(2.0 * ellAng));
                float dLoop = abs(distO - loopMod);
                float loopCore = exp(-pow(dLoop / max(1.65 * guiScale, 1.1), 2.0));
                float loopGlow = exp(-dLoop / max(8.5 * guiScale, 4.2)) * 0.42;
                float centerFlash = exp(-distO / max(18.0 * guiScale, 10.0)) * exp(-max(st, 0.0) * 14.0) * 0.58;
                bladeGlow += (cWhite * (loopCore * 0.98 + centerFlash)
                            + mix(cCyan, cGold, 0.5 + 0.5 * sin(2.0 * ellAng)) * (loopGlow * 0.85)) * snapEnv;
            }
        }
    }

    // 屏幕四边柔化防护（防止贴边 1px 纹理拉伸撕裂）
    float edgePx = min(min(pPx.x, OutSize.x - pPx.x), min(pPx.y, OutSize.y - pPx.y));
    float borderTaper = smoothstep(0.0, 14.0 * guiScale, edgePx);
    vec2 uvOffset = (totalOffsetPx / max(OutSize, vec2(1.0))) * borderTaper;

    // 棱镜色散严格局限于切缝边缘带（远端错位半屏保持 0.015 微散，背包格与浑天仪刻度锐利零紫边！）
    float prismAmt = mix(0.012, 0.115, stSaturate(localDispMask));
    vec2 uvR = clamp(texCoord + uvOffset * (1.0 + prismAmt), vec2(0.001), vec2(0.999));
    vec2 uvG = clamp(texCoord + uvOffset, vec2(0.001), vec2(0.999));
    vec2 uvB = clamp(texCoord + uvOffset * (1.0 - prismAmt), vec2(0.001), vec2(0.999));

    vec4 baseSample = texture(Sampler0, uvG);
    vec3 slicedRgb = vec3(
        texture(Sampler0, uvR).r,
        baseSample.g,
        texture(Sampler0, uvB).b
    );

    // 切缝虚空深靛黑曜暗隙 + 冷暖斩锋刀光（软膝盖护目防过曝洗白）
    vec3 voidCol = vec3(0.006, 0.012, 0.032);
    float gapClamped = stSaturate(voidGap);
    slicedRgb = mix(slicedRgb, voidCol, gapClamped * 0.94);

    vec3 calmBlade = bladeGlow / (vec3(1.0) + max(bladeGlow - vec3(0.68), vec3(0.0)) * 0.85);
    vec3 finalRgb = stSaturate3(stSanitize(slicedRgb + calmBlade));
    float outAlpha = max(baseSample.a, stSaturate(gapClamped + max(calmBlade.r, max(calmBlade.g, calmBlade.b))));
    fragColor = vec4(finalRgb, outAlpha);
}
