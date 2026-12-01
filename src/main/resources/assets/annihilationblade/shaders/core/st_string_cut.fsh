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

// =================================================================================================
// SE 2「真·物理宇宙弦切（Cosmic String Cut）」全分辨率双输出 SCENE Pass（Step 4.3 + 4.4 合并定案）
//   严格控制在 OpenGL 3.2 Core 1024-float Uniform 预算内（195 vec4 = 780 floats）：
//     1. 景深比例 Gott (1985) 无畸变锥形双像：弦前 0 偏移、弦后紧邻目标裂出锐利错位双像、
//        远景山川/树冠/太阳拉开 24~44px 1:1 清晰重影 + 交界微弱红蓝色散 + stSafeRefractUvRelief 零鬼影；
//     2. Kaiser–Stebbins 效应：弦两侧背景呈现玻璃切面般的冷蓝增亮 vs 暗红压低阶跃断层，纯天空前亦立现割裂；
//     3. 尺度 2 强反色伪真空裂缝 + 1.5px 纯白奇点针芯：3~4px 感知负片反色裂缝 + 1px 黑曜隔离边 +
//        1.5px 绝对白热针芯与 2px 高频紫外/切伦科夫青色散（绝不糊成粗灯管）；
//     4. 全分辨率深度 |sceneT - stringT| 自动捕捉 3D 方块/实体贯穿交点：自然燃出微裂灼痕与白炽刺芒；
//     5. 解析 3D 闭合宇宙弦环（精确 C⁰ 尖锐 Cusp 折叠与高频针芒爆发）+ 真·广义相对论四极（+ / ×）透明引力波涟漪；
//     6. 拓扑重连瞬间法向空间剪切错位回弹 + 世界锁定 stHashU32 刻面斩痕。
// =================================================================================================
uniform sampler2D Sampler0;      // 线性 HDR 当前场景
uniform sampler2D Sampler1;      // 全分辨率 R32F 纯净不透明场景深度
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 3D 体积噪声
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
uniform vec4 StringMeta;   // x = segCount(0..48), y = loopCount(0..8), z = qualityTier(0..3), w = globalSnapShear(0..1)
uniform vec4 ScreenBounds; // xy = minUv, zw = maxUv（所有活跃弦与引力波的并集屏幕框，相机背向 0 耗早退）

// Java 端通过 GL20.glUniform4fv 批量上传（48×3 + 8×4 = 176 vec4，含公共项总计 195 vec4 = 780 floats < 1024）
uniform vec4 SegA[48];    // xy = 裁剪后屏幕端点 A UV, z = 1/viewZ_A, w = 无穷远双像亏角宽度 deficitPx
uniform vec4 SegB[48];    // xy = 裁剪后屏幕端点 B UV, z = 1/viewZ_B, w = alpha(0..1)
uniform vec4 SegMeta[48]; // x = tension(0..1), y = snapFlash(0..1), z = Kaiser-Stebbins 速度符号与幅值, w = floor(kind)+fract(seed01)

uniform vec4 LoopCenterRad[8]; // xyz = 闭合环心相对相机坐标, w = 当前收缩半径 R (m)
uniform vec4 LoopBasisU[8];    // xyz = 环平面正交单位轴 U, w = 四极引力波波前半径 R_gw (m)
uniform vec4 LoopBasisV[8];    // xyz = 环平面正交单位轴 V, w = 扭曲与 Cusp 旋转相位 phi
uniform vec4 LoopState[8];     // x = loopAlpha(0..1), y = cuspBurstFlash(0..1), z = gwStrength(0..1), w = seed01

in vec2 texCoord;

// 尺度 2 强超现实负片伪真空反色计算（高对比纯粹感知负片，绝不被柔和混色冲淡！）
vec3 stPseudoVacuumNegative(vec3 linearScene, vec3 uvTint, float tension) {
    vec3 srgb = stLinearToSrgb(stSaturate3(linearScene));
    // 纯粹高反差感知负片：白昼绿草撕裂为锐利暗洋红/深紫异质缝隙，蓝天撕裂为玄褐/炭蓝负片，漆黑地窟反为冰白裂纹
    vec3 neg = vec3(1.0) - srgb;
    neg = stSaturate3((neg - 0.5) * 1.48 + 0.5);
    // 仅轻咬 14% 高能伪真空紫外冷度，完整保留一眼可辨的强烈现实反转冲击
    vec3 stylized = mix(neg, neg * vec3(0.86, 0.88, 1.18) + uvTint * 0.10, 0.14);
    return stSrgbToLinear(stSaturate3(stylized)) * (0.95 + 0.28 * tension);
}

// 采样经 SceneDepth + ReliefMeta 双重防前景鬼影校验的线性 HDR 背景
vec3 sampleProtectedScene(
    vec2 baseUv,
    vec2 uvOffset,
    float refT,
    vec2 reliefMax,
    bool hasRelief
) {
    vec2 safeUv = stSafeRefractUvRelief(
        baseUv,
        uvOffset,
        refT,
        Sampler1,
        ReliefMetaTex,
        reliefMax,
        hasRelief,
        InvProj
    );
    return max(stSanitize(texture(Sampler0, safeUv).rgb), vec3(0.0));
}

// 判定某 3D 距离是否被 3D 浮雕法阵前景管壁遮挡
float reliefVisibility(vec2 uv, float targetDist, vec2 reliefMax, bool hasRelief) {
    if (!hasRelief) {
        return 1.0;
    }
    vec2 rUv = clamp(uv * reliefMax, vec2(0.0005), max(vec2(0.0005), reliefMax - vec2(0.0005)));
    vec4 rMeta = texture(ReliefMetaTex, rUv);
    if (rMeta.r < 5.0e5) {
        float behind = smoothstep(rMeta.r - 0.08, rMeta.r + 0.12, targetDist);
        return mix(1.0, stSaturate(rMeta.g), behind);
    }
    return 1.0;
}

void main() {
    vec2 uv = texCoord;
    // ── 一致控制流最顶部计算视线、视角角足迹与原画面（严格 0 GLSL UB） ──
    vec4 viewCorner = InvProj * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    vec3 viewRay = normalize(viewCorner.xyz / (max(abs(viewCorner.w), 1.0e-5) * (viewCorner.w < 0.0 ? -1.0 : 1.0)));
    float cosView = max(-viewRay.z, 0.12);
    vec3 rd = normalize((InvView * vec4(viewRay, 0.0)).xyz);
    // 每像素对应的立体角弧度（用于 3D 解析闭合环在任意距离/FOV 下精确换算屏幕像素宽度）
    float angFoot = clamp(max(length(dFdx(rd)), length(dFdy(rd))), 0.00025, 0.035);

    vec3 origCol = max(stSanitize(texture(Sampler0, uv).rgb), vec3(0.0));
    vec3 prevEmit = max(stSanitize(texture(PrevSceneEmit, uv).rgb), vec3(0.0));

    int segCount = clamp(int(StringMeta.x + 0.5), 0, 48);
    int loopCount = clamp(int(StringMeta.y + 0.5), 0, 8);
    if (segCount <= 0 && loopCount <= 0) {
        outColor = vec4(origCol, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    // 全局总包围盒早退：玩家转头背离所有宇宙弦与引力波时 0 开销直出
    if (uv.x < ScreenBounds.x || uv.x > ScreenBounds.z || uv.y < ScreenBounds.y || uv.y > ScreenBounds.w) {
        outColor = vec4(origCol, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    vec2 safeSize = max(OutSize, vec2(1.0));
    vec2 invSize = 1.0 / safeSize;
    vec2 px = uv * safeSize;
    float aspect = safeSize.x * invSize.y;
    bool highQual = StringMeta.z >= 1.5;
    float globalSnapShear = stSaturate(StringMeta.w);

    float rawDepth = texture(Sampler1, uv).r;
    float sceneT = stSceneDistance(rawDepth, uv, InvProj);
    bool isSky = (rawDepth >= 0.9999);
    bool hasRelief = ReliefParams.z > 0.5;
    vec2 reliefMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));

    float phase = stSaturate(BladePhase.x);
    vec3 cStarWhite = stPhaseStarWhite(phase);
    vec3 cCherenkov = mix(vec3(0.08, 0.92, 1.00), vec3(0.75, 0.32, 1.00), phase * 0.45);
    vec3 cUltraviolet = mix(vec3(0.56, 0.14, 1.00), vec3(1.00, 0.18, 0.62), phase * 0.55);

    // ────────────────────────── 状态聚合器 ──────────────────────────
    // 1. 景深比例无畸变双像与 Kaiser-Stebbins 断层（主支配弦 + 辅弦微叠加，避免交叉点矢量抵消变糊）
    float domLensWeight = 0.0;
    vec2 domCutOffsetUv = vec2(0.0);
    vec2 domGhostOffsetUv = vec2(0.0);
    vec2 domDispOffsetUv = vec2(0.0);
    float domLensStringT = 1.0e6;
    float domSeamProx = 0.0;
    vec2 secLensOffsetUv = vec2(0.0);
    float ksStepAccum = 0.0;
    vec2 snapShearAccumUv = vec2(0.0);

    // 2. 统一最近可见伪真空裂缝距离（防止 X 交叉点二次反色互相抵消！）
    float minRiftPx = 1.0e5;
    float secondRiftPx = 1.0e5;
    float minRiftAlpha = 0.0;
    float minRiftTension = 0.0;
    float minRiftSnap = 0.0;
    float minRiftSeed = 0.0;
    float minRiftStringT = 1.0e6;
    float minRiftKind = 0.0;

    // 3. 纯高能奇点针芯、3D 贯穿交点刺芒与世界锁定刻面斩痕累加
    vec3 stringEmitAccum = vec3(0.0);
    float pierceScorchAccum = 0.0;

    // ════════════════════ 阶段 A：贯穿天地达朗贝尔扭结宇宙弦段（最多 48 段） ════════════════════
    for (int i = 0; i < 48; i++) {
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
        float deficitPx = max(sA.w, 6.0);
        float maxBandPx = deficitPx * 1.48 + 20.0;

        // 4 条廉价标量比较剔除 >94% 无关线段
        if (px.x < min(aPx.x, bPx.x) - maxBandPx || px.x > max(aPx.x, bPx.x) + maxBandPx
            || px.y < min(aPx.y, bPx.y) - maxBandPx || px.y > max(aPx.y, bPx.y) + maxBandPx) {
            continue;
        }

        vec2 ab = bPx - aPx;
        float abLen2 = max(dot(ab, ab), 1.0e-4);
        float invAbLen = inversesqrt(abLen2);
        float segT = clamp(dot(px - aPx, ab) * (invAbLen * invAbLen), 0.0, 1.0);
        vec2 closest = aPx + ab * segT;
        vec2 diff = px - closest;
        float distPx = length(diff);
        if (distPx > maxBandPx) {
            continue;
        }

        // 严格透视正确的 3D 弦深度重建（百格长弦零仿射深度漂移！）
        float invZ = mix(sA.z, sB.z, segT);
        float stringT = 1.0 / max(invZ * cosView, 1.0e-4);

        vec2 tan2 = ab * invAbLen;
        vec2 nor2 = vec2(-tan2.y, tan2.x);
        float signedPx = dot(diff, nor2);
        float sideSign = (signedPx >= 0.0) ? 1.0 : -1.0;

        vec4 meta = SegMeta[i];
        float tension = stSaturate(meta.x);
        float snapFlash = stSaturate(meta.y);
        float ksDir = meta.z;
        float kind = floor(meta.w + 1.0e-4);
        float seed01 = fract(meta.w);

        float rVis = reliefVisibility(uv, stringT, reliefMax, hasRelief);

        // ── A1. Gott (1985) 景深比例无畸变锥形双像 + Kaiser-Stebbins 阶跃 + 崩断剪切回弹（仅对弦后背景生效！） ──
        float behindGate = smoothstep(-0.08, 0.26, sceneT - stringT) * rVis;
        if (behindGate > 0.005) {
            float rawRatio = isSky ? 1.0 : stSaturate((sceneT - stringT) / max(sceneT, 0.25));
            // 紧贴弦后目标裂出 34%~58% 锋利双像，远景山川/太阳全幅拉开 100% 无畸变重影
            float depthParallax = mix(0.34, 1.0, sqrt(rawRatio)) * behindGate;
            float effDeficitPx = deficitPx * (0.90 + 0.42 * tension) * depthParallax;
            float coneSigma = max(effDeficitPx * 0.88, 6.0);

            if (distPx < coneSigma * 2.25 + 14.0) {
                // 中心 signedPx = 0 处保持刀割般锐利阶跃，外缘改用无硬边平滑高阶衰减，彻底消灭蓝天/树冠平行胶带硬框！
                float coneFalloff = exp(-pow(distPx / coneSigma, 1.65));
                float lensW = coneFalloff * segAlpha * depthParallax;
                vec2 norUv = nor2 * invSize;

                // 主像沿 -sign(d)*n 平移拉取弦对侧画面（真实切去亏角后的清晰无畸变双像）
                vec2 cutOff = -sideSign * norUv * (effDeficitPx * 0.78 * coneFalloff);
                // 次级方解石双折射幽影集中在弦轴核心重叠带内
                float ghostEnv = exp(-pow(distPx / max(effDeficitPx * 0.62 + 4.0, 5.0), 1.85));
                vec2 ghostOff = sideSign * norUv * (effDeficitPx * 0.50 * ghostEnv);
                // 缝合交界 1.5~2.8px 红蓝微色散
                float seamProx = exp(-distPx / max(effDeficitPx * 0.24 + 3.5, 4.5)) * lensW;
                vec2 dispOff = norUv * ((1.55 + 1.45 * tension) * seamProx);

                if (lensW > domLensWeight) {
                    secLensOffsetUv += domCutOffsetUv * (domLensWeight * 0.30);
                    domLensWeight = lensW;
                    domCutOffsetUv = cutOff;
                    domGhostOffsetUv = ghostOff;
                    domDispOffsetUv = dispOff;
                    domLensStringT = stringT;
                    domSeamProx = ghostEnv * segAlpha * depthParallax;
                } else {
                    secLensOffsetUv += cutOff * (lensW * 0.28);
                }

                // Kaiser-Stebbins 相对论横向运动阶跃：收窄至紧贴弦轴 ~28px 衰减，避免在蓝天叠出宽灰条带！
                float ksWidth = effDeficitPx * 0.46 + 13.0;
                float ksBand = exp(-pow(distPx / ksWidth, 1.35)) * depthParallax * segAlpha;
                float ksStep = tanh(signedPx * 0.42) * ksDir;
                ksStepAccum += ksStep * ksBand;

                // 崩断瞬间法向空间剪切错位回弹（t = bindTicks 后 0~0.24s 干脆弹回）
                if (snapFlash > 0.01 && kind < 1.5) {
                    float shearEnv = exp(-distPx / 38.0) * snapFlash * segAlpha * behindGate;
                    snapShearAccumUv += sideSign * norUv * (22.0 * shearEnv * (0.6 + 0.4 * globalSnapShear));
                }
            }
        }

        // ── A2. 弦本体可见性判定（精确 3D 遮挡 + 自动 3D 地形/实体贯穿交点检测） ──
        float stringVis = smoothstep(-0.22, 0.14, sceneT - stringT) * rVis;
        if (stringVis <= 0.005) {
            continue;
        }

        // 全分辨率深度自动检测弦与任意方块/山坡/活体躯干的 3D 物理贯穿交点（|sceneT - stringT| < 0.48m）
        if (!isSky && distPx < 16.0) {
            float depthGap = abs(sceneT - stringT);
            if (depthGap < 0.52) {
                float pierceHit = exp(-pow(depthGap / 0.20, 2.0)) * rVis * segAlpha;
                float pierceSpot = exp(-distPx * distPx * 0.055) * pierceHit;
                // 沿弦轴与法向十字微型切伦科夫针芒
                float crossSpark = (exp(-abs(signedPx) * 1.45 - distPx * 0.18) + exp(-distPx * 0.55)) * pierceHit;
                pierceScorchAccum = max(pierceScorchAccum, exp(-distPx * 0.24) * pierceHit);
                stringEmitAccum += (cStarWhite * (pierceSpot * 6.8 + crossSpark * 2.8) + cCherenkov * (crossSpark * 2.4))
                    * (0.85 + 0.65 * tension);
            }
        }

        // 记录最近与次近两条可见宇宙弦的距离（避免交叉点二次反色抵消，同时点亮 X 交叉拓扑奇点）
        float effDistPx = distPx + (1.0 - stringVis) * 12.0;
        if (effDistPx < minRiftPx) {
            secondRiftPx = minRiftPx;
            minRiftPx = effDistPx;
            minRiftAlpha = segAlpha * stringVis;
            minRiftTension = tension;
            minRiftSnap = snapFlash;
            minRiftSeed = seed01;
            minRiftStringT = stringT;
            minRiftKind = kind;
        } else if (effDistPx < secondRiftPx) {
            secondRiftPx = effDistPx;
        }

        // ── A3. 发丝级 1.2px 白热奇点针芯 + 外沿独立电紫/紫外色散锋（克制白芯 Bloom 防止漂白覆盖负片裂缝！） ──
        if (distPx < 8.5) {
            float alongCoord = dot(closest - aPx, tan2) * 0.045;
            float microFlicker = 0.90 + 0.14 * sin(alongCoord * 11.0 - StTime * 30.0 + seed01 * ST_TAU);

            // 半径 0.56~0.66px（总宽 ~1.25px 极致发丝白芯），并压稳蓄弦期 HDR 强度防 6 级 Bloom 糊白吞没外侧负片带！
            float coreRadius = (kind > 0.5 && kind < 1.5) ? 0.55 : 0.66;
            float needleCore = (1.0 - smoothstep(coreRadius * 0.25, coreRadius, distPx)) * microFlicker;
            // 把高频电紫/紫外×切伦科夫青色散锋线精准放在负片反色带外缘（d ≈ 3.45px），与白芯被暗负片隔开、色度 100% 饱满不发白！
            float widthScaleSeg = (kind > 0.5 && kind < 1.5) ? 0.84 : 1.0;
            float uvRim = exp(-pow((distPx / widthScaleSeg - 3.45) / 0.60, 2.0)) * (0.78 + 0.22 * cos(alongCoord * 14.0 + StTime * 22.0));
            float outerMicroAura = exp(-distPx * 1.15) * 0.05;

            float coreGain = (kind > 0.5 && kind < 1.5)
                ? (1.85 + 1.15 * tension + 3.6 * snapFlash)
                : (2.35 + 1.45 * tension + 6.8 * snapFlash);

            vec3 segEmit = cStarWhite * (needleCore * coreGain)
                + mix(cUltraviolet, cCherenkov, 0.35 + 0.45 * sin(alongCoord * 5.0 + seed01 * ST_TAU))
                    * (uvRim * (2.05 + 1.35 * tension + 2.4 * snapFlash) + outerMicroAura * (0.8 + 0.6 * tension));

            // 崩断瞬间世界锁定刻面斩痕（锚定真实世界坐标，转视角零滑动！）
            if (snapFlash > 0.04 && distPx < 6.5 && kind < 1.5) {
                vec3 hitWorldApprox = CameraFrac.xyz + rd * min(stringT, sceneT);
                ivec3 cell = ivec3(floor(hitWorldApprox * 6.5));
                uint h = uint(cell.x) * 73856093u ^ uint(cell.y) * 19349663u ^ uint(cell.z) * 83492791u;
                float facet = step(0.42, stHashU32Float(h));
                float scarBand = exp(-pow(distPx / 2.6, 2.0)) * snapFlash * (0.45 + 0.95 * facet);
                segEmit += mix(cCherenkov, cStarWhite, facet) * (scarBand * 4.2);
            }

            stringEmitAccum += segEmit * (segAlpha * stringVis);
        }
    }

    // ════════════════════ 阶段 B：解析 3D 闭合宇宙弦环（Cusp 尖点）+ 真·四极（+ / ×）透明引力波涟漪 ════════════════════
    vec2 gwTotalOffsetUv = vec2(0.0);
    float gwCrestDisp = 0.0;
    float gwMinRefT = 1.0e6;
    vec3 camRight = normalize(InvView[0].xyz);
    vec3 camUp = normalize(InvView[1].xyz);

    for (int k = 0; k < 8; k++) {
        if (k >= loopCount) {
            break;
        }
        vec4 cRad = LoopCenterRad[k];
        vec4 bU = LoopBasisU[k];
        vec4 bV = LoopBasisV[k];
        vec4 lState = LoopState[k];

        float loopAlpha = stSaturate(lState.x);
        float cuspFlash = stSaturate(lState.y);
        float gwStrength = stSaturate(lState.z);
        float lSeed = lState.w;
        if (loopAlpha <= 0.003 && gwStrength <= 0.003 && cuspFlash <= 0.003) {
            continue;
        }

        vec3 C = cRad.xyz;
        float R = max(cRad.w, 0.0);
        float gwR = max(bU.w, 0.0);
        float maxBoundR = max(R * 1.65, gwR * 1.24) + 0.65;

        // 3 指令球面射线包络早退
        float tClose = dot(C, rd);
        if (tClose <= -maxBoundR) {
            continue;
        }
        float tClamped = max(0.08, tClose);
        vec3 pPerp = rd * tClamped - C;
        float rPerp = length(pPerp);
        if (rPerp > maxBoundR) {
            continue;
        }

        // ── B1. 真·线性化广义相对论四极偏振（+ / × 模式）纯透明引力波空间涟漪 ──
        if (gwStrength > 0.004 && gwR > 0.15 && tClose > 0.08 && sceneT > tClamped - 0.12) {
            float rVisGw = reliefVisibility(uv, tClamped, reliefMax, hasRelief);
            float behindGw = smoothstep(-0.08, 0.35, sceneT - tClamped) * rVisGw;
            if (behindGw > 0.005) {
                float waveThick1 = clamp(gwR * 0.12 + 0.24, 0.28, 0.95);
                float waveThick2 = waveThick1 * 0.72;
                float gwR2 = gwR * 0.66;

                float env1 = exp(-pow((rPerp - gwR) / waveThick1, 2.0));
                float env2 = exp(-pow((rPerp - gwR2) / waveThick2, 2.0)) * 0.62;
                // 波前过冲双相振荡（拉伸 → 压缩，纯空间折射无发光雾）
                float osc1 = sin((rPerp - gwR) / max(waveThick1 * 0.55, 0.12) * 2.2);
                float osc2 = sin((rPerp - gwR2) / max(waveThick2 * 0.55, 0.12) * 2.2);
                float waveEnv = (env1 * (0.65 + 0.35 * osc1) + env2 * (0.65 + 0.35 * osc2)) * gwStrength * behindGw;

                if (waveEnv > 0.005) {
                    vec2 q2 = vec2(dot(pPerp, camRight), dot(pPerp, camUp));
                    float qLen = max(length(q2), 1.0e-4);
                    vec2 eR = q2 / qLen;
                    vec2 eT = vec2(-eR.y, eR.x);
                    float theta = stSafeAtan(q2.y, q2.x);
                    // h_+ / h_× 四极潮汐张量：cos(2θ) e_r - sin(2θ) e_θ（互成 90° 的正交拉伸与压缩！）
                    float quadPhase = 2.0 * theta - (StTime * 4.8 + lSeed * ST_TAU);
                    vec2 quadVec = eR * cos(quadPhase) - eT * sin(quadPhase);

                    float distScale = clamp(11.0 / max(tClamped, 2.0), 0.45, 2.15);
                    // 强化四极引力波纯透明拉伸畸变振幅（30px 峰值），让草地与树冠呈现肉眼震撼的 + / × 正交潮汐变形！
                    float dispPx = (30.0 * waveEnv) * distScale;
                    gwTotalOffsetUv += quadVec * (dispPx * invSize);
                    gwCrestDisp = max(gwCrestDisp, (env1 + env2 * 0.78) * gwStrength * behindGw);
                    gwMinRefT = min(gwMinRefT, tClamped);
                }
            }
        }

        // ── B2. 解析 3D 闭合宇宙弦环（精确 C⁰ 尖锐 Cusp 折叠 + 尖点爆发针芒） ──
        if ((loopAlpha > 0.004 || cuspFlash > 0.004) && R > 0.04) {
            vec3 U = normalize(bU.xyz);
            vec3 V = normalize(bV.xyz);
            vec3 N = normalize(cross(U, V));
            float denom = dot(rd, N);
            if (abs(denom) > 0.035) {
                float tHit = dot(C, N) / denom;
                if (tHit > 0.08 && tHit < sceneT + 0.24) {
                    float rVisL = reliefVisibility(uv, tHit, reliefMax, hasRelief);
                    float loopVis = smoothstep(-0.18, 0.14, sceneT - tHit) * rVisL;
                    if (loopVis > 0.005) {
                        vec3 hitRel = rd * tHit - C;
                        vec2 q = vec2(dot(hitRel, U), dot(hitRel, V));
                        float r = length(q);
                        if (r < R * 1.95 + 0.45) {
                            float ang = stSafeAtan(q.y, q.x);
                            float phi = bV.w;

                            // 精确非可微 C⁰ 尖点折叠轮廓（cos(2θ) 四极扭动 - |sin(θ - φ_cusp)| 折叠尖角！）
                            float cuspPhase = ang - phi * 1.45;
                            float cuspAbs = abs(sin(cuspPhase));
                            float rLoop = R * (0.94 + 0.24 * cos(2.0 * ang + phi * 2.2) - 0.24 * (1.0 - cuspAbs));

                            // 透视倾斜校正后的精确屏幕像素距离（任意俯仰角均保持 1.5px 刀锋细度！）
                            vec3 radWorld = normalize(U * cos(ang) + V * sin(ang));
                            float foreshorten = max(length(cross(radWorld, rd)), 0.24);
                            float worldPerPx = max(tHit * angFoot, 1.0e-4);
                            float loopDistPx = (abs(r - rLoop) * foreshorten) / worldPerPx;

                            // 闭合环自身也触发极细局部双像与尺度 2 强反色裂缝
                            if (loopDistPx < 16.0 && loopAlpha > 0.004) {
                                float effLoopPx = loopDistPx + (1.0 - loopVis) * 10.0;
                                if (effLoopPx < minRiftPx) {
                                    secondRiftPx = minRiftPx;
                                    minRiftPx = effLoopPx;
                                    minRiftAlpha = loopAlpha * loopVis;
                                    minRiftTension = 0.95;
                                    minRiftSnap = cuspFlash;
                                    minRiftSeed = lSeed;
                                    minRiftStringT = tHit;
                                    minRiftKind = 0.0;
                                }

                                // 局部环壁双像（让透过闭合环看方块也呈现锐利错位）
                                if (sceneT > tHit + 0.04 && loopDistPx < 12.0) {
                                    float lCone = (1.0 - smoothstep(4.5, 11.5, loopDistPx)) * loopAlpha * loopVis;
                                    vec2 radScr = vec2(dot(radWorld, camRight), dot(radWorld, camUp));
                                    float radScrLen = max(length(radScr), 1.0e-4);
                                    vec2 lNorUv = (radScr / radScrLen) * invSize;
                                    float lSign = (r >= rLoop) ? 1.0 : -1.0;
                                    secLensOffsetUv += -lSign * lNorUv * (12.0 * lCone);
                                }

                                // 发丝级 1.3px 闭合环纯白奇点针芯 + 独立外沿电紫/切伦科夫高频锋边（保住环壁强负片反色裂缝！）
                                float lCore = 1.0 - smoothstep(0.22, 0.70, loopDistPx);
                                float lUvEdge = exp(-pow((loopDistPx - 3.35) / 0.62, 2.0));
                                float cuspLocalBoost = exp(-cuspAbs * 10.0) * (1.8 + 2.8 * cuspFlash);
                                stringEmitAccum += (
                                    cStarWhite * (lCore * (3.2 + 4.8 * cuspFlash + cuspLocalBoost * 3.4))
                                    + mix(cUltraviolet, cCherenkov, cuspAbs) * (lUvEdge * (2.4 + 2.2 * cuspFlash))
                                ) * (loopAlpha * loopVis);
                            }

                            // ── B3. Cusp 尖点爆发（Collimated Relativistic Cusp Jet Needle） ──
                            // 在折叠尖角 ang = phi * 1.45 与 +PI 处沿切线迸射极细短促蓝白准直针芒！
                            if (cuspFlash > 0.04) {
                                float cAng0 = phi * 1.45;
                                float rCusp = R * (0.94 + 0.24 * cos(2.0 * cAng0 + phi * 2.2) - 0.24);
                                vec2 cDir = vec2(cos(cAng0), sin(cAng0));
                                vec2 cTan = vec2(-cDir.y, cDir.x);
                                for (int sgn = -1; sgn <= 1; sgn += 2) {
                                    vec2 cuspPt = cDir * (float(sgn) * rCusp);
                                    vec2 relC = q - cuspPt;
                                    float along = dot(relC, cTan * float(sgn));
                                    float perpW = abs(dot(relC, cDir));
                                    float perpPx = (perpW * foreshorten) / worldPerPx;
                                    float jetLen = max(R * 1.85, 0.75) * (0.65 + 0.75 * cuspFlash);
                                    if (perpPx < 6.5 && abs(along) < jetLen) {
                                        float jetCore = (1.0 - smoothstep(0.45, 1.75, perpPx)) * exp(-abs(along) / (jetLen * 0.42));
                                        float cuspPin = exp(-dot(relC, relC) / max(worldPerPx * worldPerPx * 18.0, 1.0e-4));
                                        stringEmitAccum += (
                                            cStarWhite * (jetCore * 11.5 + cuspPin * 14.0)
                                            + cCherenkov * (jetCore * 4.5 + exp(-perpPx * 0.75) * exp(-abs(along) / (jetLen * 0.55)) * 2.6)
                                        ) * (cuspFlash * loopVis);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ════════════════════ 阶段 C：合成无畸变双像、四极引力波折射、Kaiser-Stebbins 阶跃与尺度 2 强反色裂缝 ════════════════════
    vec3 composedCol = origCol;
    float totalRefrActivity = domLensWeight + length(secLensOffsetUv) * 20.0 + length(gwTotalOffsetUv) * 20.0 + length(snapShearAccumUv) * 20.0;

    if (totalRefrActivity > 0.002) {
        float refDist = min(domLensStringT, gwMinRefT);
        vec2 combinedBaseShift = domCutOffsetUv + secLensOffsetUv + gwTotalOffsetUv + snapShearAccumUv;

        // 1. 刚体无畸变主切分像 + 四极引力波透明折射 + 崩断剪切回弹（全部走三重防鬼影校验）
        vec3 shiftedCol = sampleProtectedScene(uv, combinedBaseShift, refDist, reliefMax, hasRelief);

        // 2. 交界微弱红蓝色散（锥形缝合线 + 四极引力波波峰细微色散，令透明涟漪在纯天空前亦可辨识）
        vec2 totalDispUv = domDispOffsetUv + gwTotalOffsetUv * (0.20 * gwCrestDisp);
        if (highQual && dot(totalDispUv, totalDispUv) > 1.0e-10) {
            vec3 colR = sampleProtectedScene(uv, combinedBaseShift + totalDispUv, refDist, reliefMax, hasRelief);
            vec3 colB = sampleProtectedScene(uv, combinedBaseShift - totalDispUv, refDist, reliefMax, hasRelief);
            shiftedCol = vec3(colR.r, shiftedCol.g, colB.b);
        }

        // 3. 方解石双折射重影叠加（压制蓝天重影盖到暗绿树冠上造成的发灰，保树冠/实体 1:1 清晰重影！）
        if (domLensWeight > 0.005 && domSeamProx > 0.004) {
            vec2 ghostSafeUv = stSafeRefractUvRelief(
                uv,
                domGhostOffsetUv + gwTotalOffsetUv + snapShearAccumUv,
                domLensStringT,
                Sampler1,
                ReliefMetaTex,
                reliefMax,
                hasRelief,
                InvProj
            );
            vec3 ghostCol = max(stSanitize(texture(Sampler0, ghostSafeUv).rgb), vec3(0.0));
            float ghostDepth = texture(Sampler1, ghostSafeUv).r;
            // 若当前是实体/树冠而重影采到了纯蓝天空，压低混入比防止暗树冠被天空刷灰
            float skyOverSolidGuard = (!isSky && ghostDepth >= 0.9999) ? 0.24 : 1.0;
            float ghostMix = stSaturate(domSeamProx * 0.44 * skyOverSolidGuard);
            composedCol = mix(shiftedCol, ghostCol, ghostMix);
        } else {
            composedCol = shiftedCol;
        }

        // 4. 引力波波峰极细腻空间微光（仅压在波峰 1~2px，保持纯透明空气热浪质感）
        if (gwCrestDisp > 0.02) {
            composedCol *= (1.0 + gwCrestDisp * 0.08);
        }
    }

    // 5. Kaiser-Stebbins 弦两侧相对论冷暖/亮暗阶跃断层（收窄并钳制上限，既劈开天空又绝不叠出宽灰条！）
    if (abs(ksStepAccum) > 0.004) {
        float ks = clamp(ksStepAccum, -0.85, 0.85);
        vec3 ksMul = (ks >= 0.0)
            ? mix(vec3(1.0), vec3(0.95, 1.01, 1.11), ks) * (1.0 + 0.065 * ks)
            : mix(vec3(1.0), vec3(1.06, 0.95, 0.92), -ks) * (1.0 - 0.075 * (-ks));
        composedCol *= ksMul;
    }

    // 6. 尺度 2 强超现实负片伪真空裂缝（总宽 ~7.7px 清晰可辨负片裂口 + 1px 黑曜隔离边，与 1.25px 细白芯彻底分离不被 Bloom 吞没！）
    if (minRiftPx < 6.2 && minRiftAlpha > 0.004) {
        float widthScale = (minRiftKind > 0.5 && minRiftKind < 1.5) ? 0.84 : 1.0;
        float d = minRiftPx / widthScale;

        // 外缘 1px 深黑曜光学隔离缝（半径 ~4.35px，像黑色手术刀切口般锐利切割草地与蓝天！）
        float obsidianEdge = exp(-pow((d - 4.35) / 0.55, 2.0)) * 0.90 * minRiftAlpha;
        composedCol = mix(composedCol, vec3(0.002, 0.003, 0.010), obsidianEdge);

        // 半径 3.85px（总直径 ~7.7px：扣除 1.25px 发丝白芯后，两侧各留出 ~3.1px 100% 清晰可见的强烈感知负片伪真空裂缝！）
        float riftBand = (1.0 - smoothstep(3.25, 4.10, d)) * minRiftAlpha;
        if (riftBand > 0.004) {
            vec3 negVacuum = stPseudoVacuumNegative(composedCol, cUltraviolet, minRiftTension);
            composedCol = mix(composedCol, negVacuum, riftBand * (0.92 + 0.06 * minRiftTension));
        }

        // X 交叉拓扑节点针尖奇点闪光（当两条弦在屏幕上相交时于交点处激发极锐高频星芒！）
        if (secondRiftPx < 3.4) {
            float knotPin = exp(-(minRiftPx * minRiftPx + secondRiftPx * secondRiftPx) * 0.52) * minRiftAlpha;
            stringEmitAccum += (cStarWhite * 7.8 + cCherenkov * 3.6) * knotPin * (0.85 + 0.70 * minRiftTension + 1.2 * minRiftSnap);
        }
    }

    // 7. 3D 地形/实体贯穿交点处叠加极克制的负片微灼裂纹
    if (pierceScorchAccum > 0.02) {
        vec3 scorchNeg = stPseudoVacuumNegative(composedCol, cCherenkov, 1.0);
        composedCol = mix(composedCol, scorchNeg * 0.65, stSaturate(pierceScorchAccum * 0.72));
    }

    outColor = vec4(max(stSanitize(composedCol), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(prevEmit + stringEmitAccum), vec3(0.0)), 1.0);
}
