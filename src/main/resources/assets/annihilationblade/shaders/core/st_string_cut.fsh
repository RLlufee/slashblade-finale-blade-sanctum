#version 150

#ifdef GL_ARB_explicit_attrib_location
#extension GL_ARB_explicit_attrib_location : enable
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outEmit;
#else
out vec4 outColor;
out vec4 outEmit;
#endif

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_optics_cosmic.glsl>
#moj_import <annihilationblade:st_avaritia_cosmic.glsl>
#moj_import <annihilationblade:st_string_cosmic.glsl>

// =================================================================================================
// SE 2「宇宙弦切 2.0 · 次元裁界」全分辨率双输出 SCENE Pass（Step 9.5 跨代重铸）
//   Uniform 严格精简至 ~480 / 1024 floats（6 个 3D 切割平面 + 24 条 Gott 双像扭结弦段）：
//     1. 真·3D 世界空间多板块劈裂滑移：1 道贯天主切面 + 最多 5 道交错连斩副切面，沿切面切向
//        将山川、建筑、树冠、天空整体劈开错位定格，再三次缓入加速“咔哒”回弹过冲闭合；
//     2. 极夜双层无尽星海虚空裂腔（100% 淘汰旧脏洋红反色负片！）：宽阔错缝内显露 3D 现实断壁厚度 +
//        #01030B 极夜墨黑宇宙 + 100% 原生分辨率高密钻石星海/哈勃旋涡星系/16 层视角跟随无尽星空；
//     3. 纯深空 Kaiser–Stebbins 双侧冷青×天文星金刃锋 + 仅限切壁 ±24px 的 6 波段棱镜色散（0% 粉紫）；
//     4. 全分辨率 3D 地形/建筑/实体切面交线（abs(dot(worldRel - P0, N))）：切面穿过山坡、台阶、墙面与
//        屋顶处自动蜿蜒燃出零 Z-fighting 炽白星渊交界灼线；
//     5. 裂天银河余韵隙（Sky Tear）与保留的 Gott (1985) 景深比例无畸变锥形双像（三重深度防前景鬼影）。
// =================================================================================================
uniform sampler2D Sampler0;      // 线性 HDR 当前场景
uniform sampler2D Sampler1;      // 全分辨率 R32F 纯净不透明场景深度
uniform sampler2D Sampler2;      // 256×1 RGBA16F 黑体 LUT
uniform sampler2D Sampler3;      // 64×64 蓝噪声
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 体积噪声
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 上一场景 Pass 自发光累积
uniform sampler2D ReliefMetaTex; // GL_TEXTURE14: 3D 浮雕法阵 ReliefMeta

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 CameraFrac;   // xyz = 相机 64m 周期小数坐标, w = frameCounter
uniform vec4 BladePhase;   // x = phase(0..1), y = relicPulse, z = 0, w = 0
uniform vec4 ReliefParams; // xy = reliefUvMax, z = hasRelief(>0.5), w = 0
uniform vec4 StringMeta;   // x = planeCount(0..6), y = segCount(0..24), z = qualityTier(0..3), w = snapClosureFlash(0..1)
uniform vec4 ScreenBounds; // xy = minUv, zw = maxUv

// 6 个真实 3D 世界切割平面（6×5 = 30 vec4 = 120 floats）
uniform vec4 PlaneOriginLen[6];   // xyz = 平面锚点相对相机(m), w = 3D 有效半长(m)
uniform vec4 PlaneNormalGap[6];   // xyz = 单位 3D 法线 N, w = 屏幕裂口半宽 gapHalfPx(px)
uniform vec4 PlaneTangentSlip[6]; // xyz = 单位 3D 滑移切向 T, w = 屏幕滑移错位 slipPx(带符号 px)
uniform vec4 PlaneScrLine[6];     // xy = 投影锚点屏幕 UV, zw = 屏幕单位切向方向(像素空间归一化)
uniform vec4 PlaneState[6];       // x = alpha(0..1), y = sweepReach(0..1.2), z = seamGlow(0..1.5), w = floor(isMaster)+fract(seed01)

// 24 条局部 Gott 景深无畸变双像与 Kaiser-Stebbins 弦段（24×3 = 72 vec4 = 288 floats）
uniform vec4 SegA[24];    // xy = 裁剪端点 A UV, z = 1/viewZ_A, w = 无穷远亏角像素 deficitPx
uniform vec4 SegB[24];    // xy = 裁剪端点 B UV, z = 1/viewZ_B, w = alpha(0..1)
uniform vec4 SegMeta[24]; // x = tension(0..1), y = snapFlash(0..1), z = ksSign, w = floor(kind)+fract(seed01)

in vec2 texCoord;

vec3 sampleProtectedScene(
    vec2 baseUv,
    vec2 uvOffset,
    float refT,
    vec2 reliefMax,
    bool hasRelief
) {
    vec2 safeUv = stSafeRefractUvRelief(
        baseUv, uvOffset, refT,
        Sampler1, ReliefMetaTex, reliefMax, hasRelief, InvProj
    );
    return max(stSanitize(textureLod(Sampler0, safeUv, 0.0).rgb), vec3(0.0));
}

float reliefVisibility(vec2 uv, float targetDist, vec2 reliefMax, bool hasRelief) {
    if (!hasRelief) {
        return 1.0;
    }
    vec2 rUv = clamp(uv * reliefMax, vec2(0.0005), max(vec2(0.0005), reliefMax - vec2(0.0005)));
    vec4 rMeta = textureLod(ReliefMetaTex, rUv, 0.0);
    if (rMeta.r < 5.0e5) {
        float behind = smoothstep(rMeta.r - 0.08, rMeta.r + 0.12, targetDist);
        return mix(1.0, stSaturate(rMeta.g), behind);
    }
    return 1.0;
}

void main() {
    vec2 uv = texCoord;
    // ── 一致控制流最顶部求视线、角足迹与原画面（严格零 GLSL UB） ──
    vec4 viewCorner = InvProj * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    vec3 viewRay = normalize(viewCorner.xyz / (max(abs(viewCorner.w), 1.0e-5) * (viewCorner.w < 0.0 ? -1.0 : 1.0)));
    float cosView = max(-viewRay.z, 0.12);
    vec3 rd = normalize((InvView * vec4(viewRay, 0.0)).xyz);
    float angFoot = clamp(max(length(dFdx(rd)), length(dFdy(rd))), 0.00025, 0.035);

    vec3 origCol  = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
    vec3 prevEmit = max(stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb), vec3(0.0));

    int planeCount = clamp(int(StringMeta.x + 0.5), 0, 6);
    int segCount   = clamp(int(StringMeta.y + 0.5), 0, 24);
    if (planeCount <= 0 && segCount <= 0) {
        outColor = vec4(origCol, 1.0);
        outEmit  = vec4(prevEmit, 1.0);
        return;
    }

    if (uv.x < ScreenBounds.x || uv.x > ScreenBounds.z || uv.y < ScreenBounds.y || uv.y > ScreenBounds.w) {
        outColor = vec4(origCol, 1.0);
        outEmit  = vec4(prevEmit, 1.0);
        return;
    }

    vec2 safeSize = max(OutSize, vec2(1.0));
    vec2 invSize  = 1.0 / safeSize;
    vec2 px       = uv * safeSize;
    float pxScale = max(safeSize.y / 1080.0, 0.55);
    bool highQual = StringMeta.z >= 1.5;
    float snapClosureFlash = stSaturate(StringMeta.w);

    float rawDepth = textureLod(Sampler1, uv, 0.0).r;
    float sceneT   = stSceneDistance(rawDepth, uv, InvProj);
    bool isSky     = (rawDepth >= 0.9999);
    vec3 worldRel  = rd * sceneT;
    bool hasRelief = ReliefParams.z > 0.5;
    vec2 reliefMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));

    float phase    = stSaturate(BladePhase.x);
    vec3 cWhite    = stPhaseStarWhite(phase);
    vec3 cCyan     = mix(vec3(0.09, 0.94, 1.00), stPhaseNebulaCyan(phase), 0.45);
    vec3 cRoyal    = mix(vec3(0.04, 0.24, 0.94), stPhaseNebulaViolet(phase), 0.25);
    vec3 cGold     = stPhaseAstroGold(phase);

    // ────────────────────────── 状态聚合器 ──────────────────────────
    vec2 tectonicOffsetPx  = vec2(0.0);
    float prismMask        = 0.0;
    float voidChasmMask    = 0.0;
    float crustWallMask    = 0.0;
    float obsidianLipMask  = 0.0;
    float skyTearMask      = 0.0;
    float ksStepAccum      = 0.0;
    float razorSnapMask    = 0.0;
    vec3 planeEmitAccum    = vec3(0.0);
    vec3 contourEmitAccum  = vec3(0.0);
    float contourDarkMask  = 0.0;
    float minPlaneRefT     = 1.0e6;

    // 屏幕四边安全柔化（防 UV 贴边拉伸）
    float edgePx = min(min(px.x, safeSize.x - px.x), min(px.y, safeSize.y - px.y));
    float borderTaper = smoothstep(0.0, 16.0 * pxScale, edgePx);
    // 第一人称贴脸超近保护（避免 0.9m 内持刀手部边缘误撕裂）
    float nearCamGuard = isSky ? 1.0 : smoothstep(0.95, 2.25, sceneT);

    // ════════════════════ 阶段 A：真·3D 世界空间多板块切割平面（最多 6 面） ════════════════════
    float screenDiag = length(safeSize);
    for (int p = 0; p < 6; p++) {
        if (p >= planeCount) {
            break;
        }
        vec4 stP = PlaneState[p];
        float pAlpha = stSaturate(stP.x);
        if (pAlpha <= 0.004) {
            continue;
        }
        bool isMaster = stP.w >= 0.95;
        float pSeed = fract(stP.w);
        float sweepReach = stP.y;
        float seamGlow = stP.z;

        vec4 origLen = PlaneOriginLen[p];
        vec4 normGap = PlaneNormalGap[p];
        vec4 tanSlip = PlaneTangentSlip[p];
        vec4 scrLine = PlaneScrLine[p];

        vec3 P0 = origLen.xyz;
        float halfLen3D = max(origLen.w, 6.0);
        vec3 N3 = normalize(normGap.xyz);
        // normGap.w < 0 表示地面板块已闭合、仅天空保留裂天银河余韵隙（避免 Act 4b 地面残留 2D 裂隙）
        bool skyOnlyGap = normGap.w < -0.01;
        float rawGapPx = abs(normGap.w) * pxScale;
        float gapHalfPx = skyOnlyGap ? 0.0 : rawGapPx;
        float skyGapPx  = skyOnlyGap ? rawGapPx : rawGapPx;
        float slipPx = tanSlip.w * pxScale;

        vec2 anchorPx = scrLine.xy * safeSize;
        vec2 dir2 = normalize(scrLine.zw + vec2(1.0e-5, 0.0));
        vec2 nor2 = vec2(-dir2.y, dir2.x);

        vec2 relPx = px - anchorPx;
        float alongPx  = dot(relPx, dir2);
        float acrossPx = dot(relPx, nor2);
        float absAcross = abs(acrossPx);
        float side2 = (acrossPx >= 0.0) ? 1.0 : -1.0;

        // 切刀沿切面高速扫掠包络：主切面横贯全屏对角线，副切面呈宽幅凌厉长刃
        float maxSpanPx = isMaster ? (screenDiag * 1.15) : (screenDiag * 0.62);
        float reachPx = smoothstep(0.0, 1.0, sweepReach) * maxSpanPx;
        float sweepMask;
        if (isMaster) {
            sweepMask = 1.0 - smoothstep(reachPx - 42.0 * pxScale, reachPx + 10.0 * pxScale, abs(alongPx));
        } else {
            float startEnv = smoothstep(-maxSpanPx * 1.02, -maxSpanPx * 0.62, alongPx);
            float tipPos = mix(-maxSpanPx, maxSpanPx, stSaturate(sweepReach));
            float tipEnv = 1.0 - smoothstep(tipPos - 32.0 * pxScale, tipPos + 8.0 * pxScale, alongPx);
            sweepMask = startEnv * tipEnv;
        }

        // 计算射线与 3D 切面交距（用于精确保护前景与深度视差）
        float anchorDist = max(length(P0), 1.5);
        float denom = dot(rd, N3);
        float tPlane = (abs(denom) > 0.025) ? (dot(P0, N3) / denom) : anchorDist;
        float refPlaneT = (tPlane > 0.5 && tPlane < 180.0) ? tPlane : anchorDist;

        if (sweepMask > 0.004) {
            // 1. 整块空间板块滑移错位（主切面推开整个半屏，副切面推开宽阔多面体板块！）
            float depthMod = isSky ? 1.0 : mix(0.76, 1.0, smoothstep(2.0, 28.0, sceneT));
            float bandFalloff = isMaster
                ? 1.0
                : exp(-absAcross / max(155.0 * pxScale, 72.0));
            float slipWeight = sweepMask * bandFalloff * pAlpha * nearCamGuard * depthMod;
            if (abs(slipPx) > 0.05 && slipWeight > 0.004) {
                tectonicOffsetPx += dir2 * (side2 * slipPx * slipWeight);
                minPlaneRefT = min(minPlaneRefT, isMaster ? 1.2 : min(refPlaneT, anchorDist));
            }

            // 局部切壁棱镜色散（严格局限于切口 ±26px，远离切口像素级锐利零彩边！）
            float dispDecay = isMaster ? (28.0 * pxScale) : (18.0 * pxScale);
            float localDisp = exp(-absAcross / max(dispDecay, 8.0)) * sweepMask * pAlpha * stSaturate(abs(slipPx) / (10.0 * pxScale));
            prismMask = max(prismMask, localDisp);

            // Kaiser–Stebbins 相对论冷青 vs 暖星金空间阶跃（即使在纯白昼蓝天前也劈出泾渭分明的两界！）
            float ksWidth = isMaster ? (96.0 * pxScale) : (40.0 * pxScale);
            float ksBand = exp(-pow(absAcross / max(ksWidth, 18.0), 1.35)) * sweepMask * pAlpha;
            ksStepAccum += tanh(acrossPx / max(4.0 * pxScale, 2.5)) * (isMaster ? 0.92 : 0.42) * ksBand;

            // 2. 宽阔错位裂缝（极夜星海虚空裂腔 + 3D 现实断层厚壁 + 冰青/星金双侧燃锋）
            // 引入极克制的晶体断裂微锯齿（沿切线长度方向高频抖动，绝不糊成波浪线）
            float jagSeed = alongPx * (0.014 / pxScale) + pSeed * 37.1;
            float jag = (sin(jagSeed * 2.7) * 0.5 + sin(jagSeed * 6.3 + 1.4) * 0.35 + sin(jagSeed * 13.1) * 0.15);
            float effGap = gapHalfPx * (1.0 + jag * 0.14) * sweepMask;
            float effSkyGap = skyGapPx * (1.0 + jag * 0.14) * sweepMask;
            if (isSky && isMaster && effSkyGap > 0.4) {
                // 天空裂天银河隙：随两端柔和收敛成壮丽的锐利天裂
                float skyAlongTaper = 1.0 - smoothstep(maxSpanPx * 0.38, maxSpanPx * 0.92, abs(alongPx));
                float skyGap = effSkyGap * (0.45 + 0.55 * skyAlongTaper);
                skyTearMask = max(skyTearMask, (1.0 - smoothstep(max(0.5, skyGap * 0.55), max(1.0, skyGap), absAcross)) * pAlpha * sweepMask);
            }

            if (effGap > 0.65) {
                float gapInner = 1.0 - smoothstep(max(0.4, effGap - 1.6 * pxScale), max(1.0, effGap), absAcross);
                // 3D 现实断层厚壁（紧贴裂口内缘 2.2~4.2px 的极深邃黑曜琉璃斜面切壁）
                float crustThickness = clamp(effGap * 0.16, 1.6 * pxScale, 4.0 * pxScale);
                float crustRing = (1.0 - smoothstep(0.0, crustThickness, abs(absAcross - (effGap - crustThickness * 0.35))))
                                * smoothstep(effGap * 0.45, effGap * 0.82, absAcross);
                voidChasmMask = max(voidChasmMask, gapInner * pAlpha * nearCamGuard);
                crustWallMask = max(crustWallMask, crustRing * pAlpha * nearCamGuard);
            }

            // 双侧切壁极锋利刀刃光 + 黑曜外唇（严格阻挡光晕向极夜星海裂口内部渗白！）
            float activeWallGap = (isSky && skyOnlyGap) ? effSkyGap : effGap;
            float activeWallVis = (skyOnlyGap && !isSky) ? 0.0 : 1.0;
            float wallDist = abs(absAcross - activeWallGap * 0.98);
            float obsBand = exp(-pow((absAcross - (activeWallGap + 2.1 * pxScale)) / max(1.85 * pxScale, 1.2), 2.0))
                          * smoothstep(0.02, 0.25, seamGlow + activeWallGap * 0.1) * sweepMask * pAlpha * nearCamGuard * activeWallVis;
            obsidianLipMask = max(obsidianLipMask, obsBand * 0.96);

            if (seamGlow > 0.008 && activeWallVis > 0.01 && wallDist < 18.0 * pxScale) {
                float flicker = 0.90 + 0.10 * sin(alongPx * (0.045 / pxScale) - StTime * 34.0 + pSeed * ST_TAU);
                float coreW = (isMaster ? 1.15 : 0.85) * pxScale;
                float haloW = (isMaster ? 4.8 : 3.2) * pxScale;
                // 当裂口宽阔张开时，外溢晕光仅允许向裂口外侧漫射，裂口内部压至 5% 绝对守护极夜深空黑底！
                float outsideGuard = (activeWallGap > 2.2 * pxScale)
                    ? mix(0.05, 1.0, smoothstep(activeWallGap * 0.80, activeWallGap * 1.02, absAcross))
                    : 1.0;
                float wCore = exp(-pow(wallDist / max(coreW, 0.70), 2.0)) * flicker;
                float wHalo = exp(-wallDist / max(haloW, 2.2)) * outsideGuard;
                vec3 ksEdge = stStringKaiserEdgeColor(side2, phase);

                // 咔哒闭合瞬间 1~2 帧：仅沿主切缝核心闪现极细冷白/黑曜极性硬切（0% 洋红！）
                if (isMaster && snapClosureFlash > 0.05 && absAcross < 4.0 * pxScale) {
                    razorSnapMask = max(razorSnapMask, (1.0 - smoothstep(1.0 * pxScale, 3.2 * pxScale, absAcross)) * snapClosureFlash * sweepMask);
                }

                float mMul = isMaster ? 1.12 : 0.72;
                planeEmitAccum += (
                    cWhite * (wCore * (1.75 + 1.85 * snapClosureFlash) * mMul)
                    + ksEdge * (wHalo * (0.72 + 0.65 * snapClosureFlash) * mMul)
                ) * (seamGlow * sweepMask * pAlpha * nearCamGuard);
            }
        }

        // 3. 精确 3D 世界地形/建筑/实体切面交线（激光焦黑刻痕 + 极细冷青/星白切锋，严防浅角掠射拉宽！）
        if (!isSky && !skyOnlyGap && sceneT < 82.0) {
            vec3 dW = worldRel - P0;
            float dist3D = dot(dW, N3);
            float absD3 = abs(dist3D);
            if (absD3 < 0.16) {
                vec3 onPlane = dW - N3 * dist3D;
                float rOnPlane = length(onPlane);
                if (rOnPlane < halfLen3D) {
                    float lenFade = 1.0 - smoothstep(halfLen3D * 0.72, halfLen3D, rOnPlane);
                    float rVis = reliefVisibility(uv, sceneT, reliefMax, hasRelief);
                    // 仅保留锐利狭窄的激光刻缝（0.022m 黑槽 + 0.014m 炽白芯 + 0.048m 冰青/星金微晕）
                    float darkCut = exp(-pow(absD3 / 0.028, 2.0)) * lenFade * pAlpha * rVis;
                    float coreCut = exp(-pow(absD3 / 0.014, 2.0)) * lenFade * pAlpha * rVis;
                    float glowCut = exp(-absD3 / 0.052) * lenFade * pAlpha * rVis;

                    vec3 wAbs = CameraFrac.xyz + worldRel;
                    ivec3 cell = ivec3(floor(wAbs * 5.5));
                    uint ch = uint(cell.x) * 73856093u ^ uint(cell.y) * 19349663u ^ uint(cell.z) * 83492791u;
                    float facet = 0.62 + 0.58 * step(0.45, stHashU32Float(ch));
                    vec3 sideCol = stStringKaiserEdgeColor(dist3D >= 0.0 ? 1.0 : -1.0, phase);

                    contourDarkMask = max(contourDarkMask, darkCut * 0.94);
                    contourEmitAccum += (
                        cWhite * (coreCut * (1.75 + 1.45 * snapClosureFlash) * facet)
                        + sideCol * (glowCut * (0.58 + 0.45 * snapClosureFlash))
                    ) * (0.45 + 0.55 * stSaturate(seamGlow));
                }
            }
        }
    }

    // ════════════════════ 阶段 B：保留硬核天体物理 Gott (1985) 景深比例无畸变双像（最多 24 段） ════════════════════
    float domLensWeight = 0.0;
    vec2 domCutOffsetUv = vec2(0.0);
    vec2 domGhostOffsetUv = vec2(0.0);
    vec2 domDispOffsetUv = vec2(0.0);
    float domLensStringT = 1.0e6;
    float domSeamProx = 0.0;
    vec2 secLensOffsetUv = vec2(0.0);

    for (int i = 0; i < 24; i++) {
        if (i >= segCount) {
            break;
        }
        vec4 sA = SegA[i];
        vec4 sB = SegB[i];
        float segAlpha = stSaturate(sB.w);
        if (segAlpha <= 0.004) {
            continue;
        }
        vec2 aPx = sA.xy * safeSize;
        vec2 bPx = sB.xy * safeSize;
        float deficitPx = max(sA.w, 6.0) * pxScale;
        float maxBandPx = deficitPx * 1.45 + 16.0 * pxScale;

        if (px.x < min(aPx.x, bPx.x) - maxBandPx || px.x > max(aPx.x, bPx.x) + maxBandPx
            || px.y < min(aPx.y, bPx.y) - maxBandPx || px.y > max(aPx.y, bPx.y) + maxBandPx) {
            continue;
        }

        vec2 ab = bPx - aPx;
        float abLen2 = max(dot(ab, ab), 1.0e-4);
        float invAbLen = inversesqrt(abLen2);
        float segT = clamp(dot(px - aPx, ab) * (invAbLen * invAbLen), 0.0, 1.0);
        vec2 diff = px - (aPx + ab * segT);
        float distPx = length(diff);
        if (distPx > maxBandPx) {
            continue;
        }

        float invZ = mix(sA.z, sB.z, segT);
        float stringT = 1.0 / max(invZ * cosView, 1.0e-4);
        float rVis = reliefVisibility(uv, stringT, reliefMax, hasRelief);
        float behindGate = smoothstep(-0.08, 0.26, sceneT - stringT) * rVis;
        if (behindGate <= 0.005) {
            continue;
        }

        vec2 tan2 = ab * invAbLen;
        vec2 nor2 = vec2(-tan2.y, tan2.x);
        float signedPx = dot(diff, nor2);
        float sideSign = (signedPx >= 0.0) ? 1.0 : -1.0;

        vec4 meta = SegMeta[i];
        float tension = stSaturate(meta.x);
        float ksDir   = meta.z;

        float rawRatio = isSky ? 1.0 : stSaturate((sceneT - stringT) / max(sceneT, 0.25));
        float depthParallax = mix(0.36, 1.0, sqrt(rawRatio)) * behindGate;
        float effDeficitPx = deficitPx * (0.90 + 0.40 * tension) * depthParallax;
        float coneSigma = max(effDeficitPx * 0.85, 6.0);

        if (distPx < coneSigma * 2.15 + 12.0) {
            float coneFalloff = exp(-pow(distPx / coneSigma, 1.65));
            float lensW = coneFalloff * segAlpha * depthParallax;
            vec2 norUv = nor2 * invSize;

            vec2 cutOff = -sideSign * norUv * (effDeficitPx * 0.72 * coneFalloff);
            float ghostEnv = exp(-pow(distPx / max(effDeficitPx * 0.58 + 4.0, 5.0), 1.85));
            vec2 ghostOff = sideSign * norUv * (effDeficitPx * 0.46 * ghostEnv);
            float seamProx = exp(-distPx / max(effDeficitPx * 0.24 + 3.5, 4.5)) * lensW;
            vec2 dispOff = norUv * ((1.50 + 1.35 * tension) * seamProx);

            if (lensW > domLensWeight) {
                secLensOffsetUv += domCutOffsetUv * (domLensWeight * 0.28);
                domLensWeight = lensW;
                domCutOffsetUv = cutOff;
                domGhostOffsetUv = ghostOff;
                domDispOffsetUv = dispOff;
                domLensStringT = stringT;
                domSeamProx = ghostEnv * segAlpha * depthParallax;
            } else {
                secLensOffsetUv += cutOff * (lensW * 0.26);
            }

            float ksW = effDeficitPx * 0.45 + 14.0;
            ksStepAccum += tanh(signedPx * 0.40) * ksDir * exp(-pow(distPx / ksW, 1.35)) * depthParallax * segAlpha * 0.42;
        }
    }

    // ════════════════════ 阶段 C：合成 3D 板块错位世界 + 双像 + 极夜双层无尽星海虚空裂腔 ════════════════════
    vec2 tectonicUv = (tectonicOffsetPx * invSize) * borderTaper;
    vec2 totalShiftUv = tectonicUv + domCutOffsetUv + secLensOffsetUv;
    vec3 composedCol = origCol;

    float totalMove = dot(totalShiftUv, totalShiftUv) + domLensWeight;
    if (totalMove > 1.0e-8) {
        float refT = min(minPlaneRefT, domLensStringT);
        vec3 shiftedCol = sampleProtectedScene(uv, totalShiftUv, refT, reliefMax, hasRelief);

        // 局部 6 波段棱镜色散（仅切壁附近强色散，远离切口像素锐利零紫边！）
        vec2 dispUv = domDispOffsetUv + tectonicUv * (0.11 * stSaturate(prismMask));
        if (highQual && dot(dispUv, dispUv) > 1.0e-10) {
            vec3 cR = sampleProtectedScene(uv, totalShiftUv + dispUv, refT, reliefMax, hasRelief);
            vec3 cB = sampleProtectedScene(uv, totalShiftUv - dispUv, refT, reliefMax, hasRelief);
            shiftedCol = vec3(cR.r, shiftedCol.g, cB.b);
        }

        // 方解石式 Gott 双折射重影（压制纯蓝天空盖暗树冠发灰）
        if (domLensWeight > 0.005 && domSeamProx > 0.004) {
            vec2 ghostUv = stSafeRefractUvRelief(
                uv, tectonicUv + domGhostOffsetUv, domLensStringT,
                Sampler1, ReliefMetaTex, reliefMax, hasRelief, InvProj
            );
            vec3 ghostCol = max(stSanitize(textureLod(Sampler0, ghostUv, 0.0).rgb), vec3(0.0));
            float ghostDepth = textureLod(Sampler1, ghostUv, 0.0).r;
            float skyGuard = (!isSky && ghostDepth >= 0.9999) ? 0.24 : 1.0;
            composedCol = mix(shiftedCol, ghostCol, stSaturate(domSeamProx * 0.40 * skyGuard));
        } else {
            composedCol = shiftedCol;
        }
    }

    // Kaiser–Stebbins 纯深空冷冰青 vs 暖星金阶跃断层（0% 粉紫！）
    if (abs(ksStepAccum) > 0.004) {
        float ks = clamp(ksStepAccum, -0.90, 0.90);
        vec3 ksMul = (ks >= 0.0)
            ? mix(vec3(1.0), vec3(0.88, 1.02, 1.14), ks) * (1.0 + 0.06 * ks)
            : mix(vec3(1.0), vec3(1.08, 0.97, 0.86), -ks) * (1.0 - 0.07 * (-ks));
        composedCol *= ksMul;
    }

    // 3D 地形切面交线黑曜压槽 + 裂口外壁黑曜隔离边
    float darkEdge = max(obsidianLipMask, contourDarkMask);
    if (darkEdge > 0.005) {
        composedCol = mix(composedCol, vec3(0.0012, 0.0028, 0.0110), stSaturate(darkEdge));
    }

    // 极夜双层无尽星海虚空裂腔（板块劈开缝隙 + 裂天银河隙，彻底取代旧脏负片！）
    float abyssCover = stSaturate(max(voidChasmMask, skyTearMask));
    vec3 abyssEmit = vec3(0.0);
    if (abyssCover > 0.004 || crustWallMask > 0.004) {
        vec3 abyssBody, abyssStars;
        stEvalStringCosmicAbyss(rd, InvView, StTime, angFoot, phase, Noise3D, Sampler2, 0.90, abyssBody, abyssStars);

        // 3D 现实断层厚壁（将邻近现实色彩压成极暗黑曜琉璃切面并染皇家蓝折射边）
        if (crustWallMask > 0.004) {
            vec3 crustCol = composedCol * vec3(0.14, 0.22, 0.42) + cRoyal * 0.08;
            composedCol = mix(composedCol, crustCol, stSaturate(crustWallMask * 0.92));
        }

        if (abyssCover > 0.004) {
            composedCol = mix(composedCol, abyssBody, abyssCover * 0.996);
            abyssEmit = abyssStars * (abyssCover * 1.25);
            // 极夜虚空裂腔内部绝对抑制之前通道遗留的灰白杂光，守护如漆宇宙背景！
            planeEmitAccum *= mix(1.0, 0.22, abyssCover);
            prevEmit *= mix(1.0, 0.25, abyssCover);
        }
    }

    // 咔哒闭合瞬间 1~2 帧：极细冷白/黑曜硬切线（0% 洋红杂色）
    if (razorSnapMask > 0.01) {
        float lum = dot(composedCol, vec3(0.2126, 0.7152, 0.0722));
        vec3 crispSnap = (lum > 0.16) ? vec3(0.002, 0.005, 0.016) : (cWhite * 1.25);
        composedCol = mix(composedCol, crispSnap, stSaturate(razorSnapMask * 0.85));
        planeEmitAccum += cWhite * (razorSnapMask * 3.8);
    }

    vec3 totalEmit = prevEmit + abyssEmit + planeEmitAccum + contourEmitAccum;
    outColor = vec4(max(stSanitize(composedCol), vec3(0.0)), 1.0);
    outEmit  = vec4(max(stSanitize(totalEmit), vec3(0.0)), 1.0);
}
