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
#moj_import <annihilationblade:st_astro.glsl>
#moj_import <annihilationblade:st_relativity.glsl>

// =================================================================================================
// 星穹电影管线 Step 9.6e：
// Act IV 斯皮策赤红异宇宙 (Universe-β) × 3D 真光追巨行星与红巨星活吞腰斩 × 相机穿壁 × 非欧黑曜深渊
//   - 100% 复用 st_cinematic_wormhole.glsl 的 stSampleUniverseBetaSky，实现虫洞透视 → 4A 无缝血红星海衔接；
//   - 4A 初临赤红星海与巨行星/碎冰环/红巨星宏景 → 4B 极黑猩红警报与破核日食钻戒 →
//     4C 泡壁斜劈腰斩巨行星与星环、泡内星体 3D 晶裂瓦解骨架、红星熄灭全域光热骤死、泡壁正面撞穿相机机身 →
//     4D 硬切宇宙级宏观尺度，漫天赤红银河 AdS 大挤压漩涡 → 0.26s 绝对吸光针尖 → 12fps 冲击帧！
//   - 严格纯线性 HDR 契约与 OpenGL 3.2 Core / GLSL 150 规范。
// =================================================================================================

uniform sampler2D Sampler0;      // 64×64 Void-and-Cluster 蓝噪声
uniform sampler2D Sampler1;      // 256×1 物理黑体 LUT
uniform sampler2D Sampler2;      // 3072×1536 实拍 360° 银河全景 (milky_way_pano.jpg)
uniform sampler2D Sampler3;      // 过渡源颜色（S2→Act IV 极短硬切溶解窗）
uniform sampler2D Sampler4;      // 保留槽位（兼容 JSON 定义）
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 体积噪声（流体大气/裂纹/湍流/日冕）
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 过渡源自发光累积

uniform vec2 OutSize;
uniform vec4 FrameMeta;      // x=frameIdx, y=warningAlpha(0..1), z=hasPrevEmit(>0.5), w=wallBreachPulse(0..1)
uniform vec4 CamRight;       // xyz=虚拟相机右基, w=tanHalfFov
uniform vec4 CamUp;          // xyz=虚拟相机上基, w=aspect
uniform vec4 CamForward;     // xyz=虚拟相机前基, w=totalProgress(0..1)
uniform vec4 CinematicState; // x=opacity(0..1), y=envVariant(0..3), z=seed01, w=timeSec
uniform vec4 CinematicBlend; // x=blendMode(0=独立, 1=S2→ActIV溶解), y=prevBlend(0..1), z=unused, w=handoffFlash(0..1)
uniform vec4 SanctumPose;    // xyz=虚拟相机相对中心坐标, w=vacuumBubbleRadius(世界空间真真空泡物理半径)
uniform vec4 SanctumAxis;    // xyz=参考主轴(归一化), w=bigCrunchImplosion(0..1 终段吸光内爆张力)
uniform vec4 SanctumMeta;    // x=nucleationProg, y=bubbleExpandProg, z=breachPulse, w=newLawMix
uniform vec4 SanctumAngles;  // x=bigCrunchProg, y=universePhase, z=highDimPhase, w=decayShotFloat(0..3)
uniform vec4 RingSitesA;     // 预留星座角位 0..3
uniform vec4 RingSitesB;     // xyz=预留星座角位 4..6, w=wormholeExitFlash

in vec2 texCoord;
flat in float vExposure;

#moj_import <annihilationblade:st_cinematic_s2_warp.glsl>
#moj_import <annihilationblade:st_cinematic_wormhole.glsl>
#moj_import <annihilationblade:st_cinematic_beta_cosmos.glsl>
#moj_import <annihilationblade:st_cinematic_sanctum_lib.glsl>
#moj_import <annihilationblade:st_cinematic_vacuum_law.glsl>
#moj_import <annihilationblade:st_cinematic_big_crunch.glsl>

void main() {
    vec2 uv = texCoord;
    float opacity = stSaturate(CinematicState.x);

    // 顶层一致控制流求导（严格遵守 OpenGL 3.2 Core 红线）
    float tanHalfFov = max(CamRight.w, 0.20);
    float aspect = max(CamUp.w, 0.50);
    vec2 ndc = uv * 2.0 - 1.0;

    vec3 fwd = normalize(CamForward.xyz);
    vec3 right = normalize(CamRight.xyz);
    vec3 up = normalize(CamUp.xyz);
    vec3 rd = normalize(fwd + right * (ndc.x * aspect * tanHalfFov) + up * (ndc.y * tanHalfFov));

    float angFoot = max(length(dFdx(rd)) + length(dFdy(rd)), 0.00055);

    if (opacity <= 0.002) {
        outColor = stSanitize4(textureLod(Sampler3, uv, 0.0));
        outEmit = (FrameMeta.z > 0.5) ? stSanitize4(textureLod(PrevSceneEmit, uv, 0.0)) : vec4(0.0);
        return;
    }

    int envVariant = int(CinematicState.y + 0.5);
    float seed = CinematicState.z;
    float timeSec = CinematicState.w;

    vec3 relCam = SanctumPose.xyz;
    float bubbleR = max(SanctumPose.w, 0.0);
    float implosion = stSaturate(SanctumAxis.w);

    float nucleationProg  = stSaturate(SanctumMeta.x);
    float expandProg      = stSaturate(SanctumMeta.y);
    float breachPulse     = stSaturate(SanctumMeta.z);
    float newLawMix       = stSaturate(SanctumMeta.w);

    float bigCrunchProg   = stSaturate(SanctumAngles.x);
    float universePhase   = SanctumAngles.y;
    float highDimPhase    = SanctumAngles.z;
    float decayShotFloat  = SanctumAngles.w;

    float warningAlpha    = stSaturate(FrameMeta.y);
    float wallBreachPulse = stSaturate(FrameMeta.w);

    // ── Shot 4D (Step 9.6f): 独立宇宙级宏观 3D 赤红星系漏斗大挤压 × 吞光绝对死寂管线（保证 4A~4C 100% 零退化！） ──
    if (decayShotFloat >= 2.5) {
        vec4 bn = stBlueNoise(Sampler0, gl_FragCoord.xy, FrameMeta.x);
        vec3 crunchCol, crunchEmit;
        float crunchRayMask;
        evalCosmicBigCrunchShot4D(
            relCam, rd, right, up, fwd, angFoot,
            bubbleR, bigCrunchProg, breachPulse, universePhase, highDimPhase, timeSec, seed, envVariant, bn,
            Sampler2, Sampler4, Sampler1, Noise3D,
            crunchCol, crunchEmit, crunchRayMask
        );
        vec3 exposedCol = max(stSanitize(crunchCol), vec3(0.0)) * vExposure;
        vec3 exposedEmit = max(stSanitize(crunchEmit), vec3(0.0)) * mix(1.0, vExposure, 0.55);
        outColor = vec4(exposedCol, stSaturate(crunchRayMask));
        outEmit = vec4(exposedEmit, 0.0);
        return;
    }

    // 统一唯一真真空球壳半径：4B 胚胎无缝接管 4C 狂暴膨胀！
    float seedEmbryoR = mix(0.0, 0.28, stSafePow(nucleationProg, 1.55)) * smoothstep(0.05, 0.20, nucleationProg)
                      * (1.0 - smoothstep(0.05, 0.35, bigCrunchProg));
    float unifiedBubbleR = max(bubbleR, seedEmbryoR);

    // ── 1. 泡壁外侧广义相对论折射与时空弯曲（相机被泡壁正面吞入后自动平滑退让！） ──
    vec3 lensedDir;
    float lensStretch, shellProx, caWeight;
    vec3 tangAxis;
    evalVacuumOuterLensing(
        relCam, rd, bubbleR, nucleationProg, breachPulse, bigCrunchProg, timeSec, Noise3D,
        lensedDir, lensStretch, shellProx, caWeight, tangAxis
    );

    float skyAngFoot = angFoot * lensStretch;
    float starAngFoot = angFoot * min(lensStretch, 1.40);
    float starKeep = 1.0 / (1.0 + max(lensStretch - 1.0, 0.0) * 1.05);
    starKeep *= (1.0 - shellProx * 0.85);

    // ── 2. 采样与 Act III 虫洞出口 100% 同源的斯皮策红外深绯红异宇宙 (Universe-β) ──
    float betaRot = timeSec * 0.004 + universePhase * 0.12;
    vec3 outerEmit = vec3(0.0);
    vec3 outerCol = stSampleUniverseBetaSky(
        Sampler2, Sampler1, Noise3D,
        lensedDir, skyAngFoot, starAngFoot, starKeep, timeSec, seed, envVariant, betaRot, outerEmit
    );

    // 紧贴泡壁极窄带内的物理色散分光
    if (caWeight > 0.08 && unifiedBubbleR > 0.08) {
        vec3 eDumR, eDumB;
        vec3 dirR = normalize(lensedDir + tangAxis * (0.0085 * caWeight));
        vec3 dirB = normalize(lensedDir - tangAxis * (0.0085 * caWeight));
        vec3 cR = stSampleUniverseBetaSky(Sampler2, Sampler1, Noise3D, dirR, skyAngFoot * 1.15, starAngFoot, 0.0, timeSec, seed, envVariant, betaRot, eDumR);
        vec3 cB = stSampleUniverseBetaSky(Sampler2, Sampler1, Noise3D, dirB, skyAngFoot * 1.15, starAngFoot, 0.0, timeSec, seed, envVariant, betaRot, eDumB);
        vec3 caCol = vec3(cR.r, max(outerCol.g, min(cR.r, cB.b) * 0.85), cB.b);
        outerCol = mix(outerCol, caCol, caWeight * 0.36);
    }

    // 泡壁外缘引力聚束增辉 + 4D 终末 0.26s 绝对吸光静默暗化
    float hushDim = 1.0 - 0.985 * stSafePow(implosion, 0.82);
    float edgeFocus = 1.0 + shellProx * 0.72 * smoothstep(0.05, 0.60, unifiedBubbleR);
    outerCol *= edgeFocus * hushDim;
    outerEmit *= (0.85 + 0.45 * shellProx) * hushDim;

    // ── 3. 双态真 3D 球形真真空泡壁（泡外黑曜巨墙 × 相机正面穿壁光学横扫 × 泡内远壁微光！） ──
    vec3 innerCol, innerEmit, wallCol, wallEmit;
    float wallHitT, insideMask, bubbleRayMask;
    evalTrueVacuumBubbleShell(
        relCam, rd, ndc, unifiedBubbleR, expandProg, newLawMix, bigCrunchProg, wallBreachPulse,
        timeSec, angFoot, envVariant, outerCol, Noise3D,
        innerCol, innerEmit, wallCol, wallEmit, wallHitT, insideMask, bubbleRayMask
    );

    // ── 3B. 泡内「极夜非欧黑曜时空折面深渊」（85%+ 极夜黑曜 + 针锋级空间断层棱丝！） ──
    if (insideMask > 0.002 && newLawMix > 0.005) {
        vec3 lawCol, lawEmit;
        evalNewPhysicalLawSpace(
            relCam, rd, unifiedBubbleR, newLawMix, bigCrunchProg, highDimPhase, timeSec, angFoot, envVariant,
            outerCol, Noise3D,
            lawCol, lawEmit
        );
        innerCol += lawCol * hushDim;
        innerEmit += lawEmit * hushDim;
    }

    vec3 skyBehind  = mix(outerCol, innerCol, insideMask);
    vec3 emitBehind = mix(outerEmit, innerEmit, insideMask);

    // ── 3C. 恒星系近景（Shot 4A / 4B / 4C）：严格前后分离 3D 物理遮挡合成（零双线重影、零穿帮！） ──
    vec3 baseCol;
    vec3 baseEmit;
    if (decayShotFloat < 2.5) {
        vec3 frontCol, frontEmit, backCol, backEmit;
        float frontAlpha, backAlpha, starAlive;
        evalBetaStarSystemSplit(
            relCam, rd, unifiedBubbleR, wallHitT, timeSec, angFoot, Noise3D,
            frontCol, frontEmit, frontAlpha, backCol, backEmit, backAlpha, starAlive
        );

        // 严格物理层序（由远及近）：
        //   1) 远景星空 / 泡内极夜深渊 (skyBehind)
        //   2) 泡内晶裂瓦解星骸与泡后天体 (backCol)
        //   3) 真真空泡壁外膜、切向激波与相机正面穿壁横扫光幕 (wallCol)
        //   4) 泡外前景完好巨行星、半透冰环与红巨星 (frontCol，100% 物理遮挡泡壁！)
        vec3 afterBackCol  = backCol * hushDim + skyBehind * (1.0 - backAlpha);
        vec3 afterBackEmit = backEmit * hushDim + emitBehind * (1.0 - backAlpha);

        vec3 afterWallCol  = afterBackCol + wallCol * hushDim;
        vec3 afterWallEmit = afterBackEmit + wallEmit * hushDim;

        baseCol  = frontCol * hushDim + afterWallCol * (1.0 - frontAlpha);
        baseEmit = frontEmit * hushDim + afterWallEmit * (1.0 - frontAlpha);
    } else {
        // Shot 4D 宇宙级宏观尺度：已硬切跃升至星系团宏景，近景恒星系彻底归尘
        baseCol  = skyBehind + wallCol * hushDim;
        baseEmit = emitBehind + wallEmit * hushDim;
    }

    float godRayMask = bubbleRayMask;

    // ── 4. 4A 尾段 → 4B 量子隧穿成核与日食钻戒破核（严格复用 unifiedBubbleR，绝无双环！） ──
    vec3 nucCol, nucEmit;
    float coreDarken;
    evalQuantumNucleationFx(
        relCam, rd, right, up, fwd, angFoot,
        nucleationProg, breachPulse, unifiedBubbleR, timeSec, envVariant, outerCol, Noise3D,
        nucCol, nucEmit, coreDarken
    );
    baseCol = baseCol * (1.0 - coreDarken * 0.98) + nucCol;
    baseEmit = baseEmit * (1.0 - coreDarken * 0.98) + nucEmit;

    // ── 5. 保留扩展钩子（Shot 4D 已在顶层走独立 st_cinematic_big_crunch.glsl 管线） ──

    // ── 5B. 中央深红高危警报期智能背景柔暗聚焦（仅在 4A 尾 → 4B 破核前激活，确保血红星海背景上警报字刀锋锐利！） ──
    if (warningAlpha > 0.01) {
        vec2 wDelta = (uv - vec2(0.5)) * vec2(1.45, 3.40);
        float wBand = exp(-dot(wDelta, wDelta) * 1.15);
        float dimFactor = 1.0 - warningAlpha * wBand * 0.56;
        baseCol *= dimFactor;
        baseEmit *= mix(1.0, dimFactor, 0.85);
    }

    // ── 6. S2 虫洞出口 → Act IV 极短丝滑交叠过渡 ──
    float prevBlend = stSaturate(CinematicBlend.y);
    if (CinematicBlend.x > 0.5 && CinematicBlend.x < 1.5 && prevBlend > 0.002) {
        vec3 pCol = max(stSanitize(textureLod(Sampler3, uv, 0.0).rgb), vec3(0.0));
        vec3 pEmit = (FrameMeta.z > 0.5) ? max(stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb), vec3(0.0)) : vec4(0.0).rgb;
        baseCol = mix(baseCol, pCol, prevBlend);
        baseEmit = mix(baseEmit, pEmit, prevBlend);
    }

    vec3 exposedCol = max(stSanitize(baseCol), vec3(0.0)) * vExposure;
    vec3 exposedEmit = max(stSanitize(baseEmit), vec3(0.0)) * mix(1.0, vExposure, 0.55);

    outColor = vec4(exposedCol, stSaturate(godRayMask));
    outEmit = vec4(exposedEmit, 0.0);
}
