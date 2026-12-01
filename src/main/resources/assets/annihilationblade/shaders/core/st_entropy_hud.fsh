#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_hud.glsl>

// =================================================================================================
// SE 1「熵增蚀解」叠层全息标尺片元着色器（Step 4.1 · 极繁精密天体观测仪）
//   - 四阶线性 HDR 动态范围纪律 + BladePhase 动态双色域相变：
//       Part 0: 内倾 3D 陀螺仪 72 刻度收缩环 + 极夜暗核托底 + 12 宫星金主刻度 + 熵值填充弧 + 读头
//       Part 1: 外倾反旋 3D 轨道游标环 + 极夜暗核托底 + 4 向菱形星标 + 虚线外轨
//       Part 2: 面向相机斜切六边形全息观测面板（暗核磨砂背板 + 括弧 + 科学计数法滚动开尔文读数 + 晶体格条）
//       Part 3: 脚底低温测距微环（软深度贴地零穿模 + 命中向心脉冲）
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 共享场景深度
uniform sampler2D Sampler1; // 3D 浮雕法阵 RGBA32F ReliefMeta

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams; // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 HudParams;    // x=passMode(0=body, 1=hdr), y=energyScale, z=depthBiasNdc, w=0
uniform vec4 BladePhase;   // x=phase(0..1), y=relicPulse, z=0, w=0

in vec4 vertexColor;
in vec2 texCoord0;
in vec3 vRelPos;
in vec3 vWorldNormal;
in vec3 vMeta;
flat in int vPartType;
flat in int vZeroLocked;
flat in int vMarks;
flat in int vMaxMarks;

out vec4 fragColor;

// 随熵值比例平滑演进的热力学色板（冰青 → 电紫 → 超冷临界白热，同时共振 BladePhase）
void entropyPalette(
    float ratio,
    float phase,
    float crit,
    out vec3 primaryCol,
    out vec3 accentCol,
    out vec3 goldCol,
    out vec3 whiteCol
) {
    vec3 phCyan   = stPhaseNebulaCyan(phase);
    vec3 phViolet = stPhaseNebulaViolet(phase);
    vec3 phRose   = stPhaseNebulaRose(phase);
    goldCol       = stPhaseAstroGold(phase);
    whiteCol      = stPhaseStarWhite(phase);

    vec3 iceCyan = mix(vec3(0.06, 0.86, 1.00), phCyan, 0.55);
    vec3 midCol  = mix(iceCyan, phViolet, smoothstep(0.22, 0.78, ratio));
    primaryCol   = mix(midCol, mix(whiteCol, phCyan, 0.28), smoothstep(0.76, 1.0, ratio) * 0.65);
    accentCol    = mix(phViolet, mix(phRose, whiteCol, 0.45), max(smoothstep(0.60, 1.0, ratio), crit * 0.55));
}

void main() {
    // ── 全部导数严格前置于 discard 与动态分支（零 GLSL UB） ──
    float fragDist = max(length(vRelPos), 0.05);
    vec3 rayDir = vRelPos / fragDist;
    float absNdotV = max(abs(dot(normalize(vWorldNormal), rayDir)), 0.16);
    float uvPx = clamp(max(length(dFdx(texCoord0)), length(dFdy(texCoord0))) * (1.85 / sqrt(absNdotV)), 0.0012, 0.11);

    float entryAlpha = stSaturate(vertexColor.a);
    if (entryAlpha <= 0.004) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(screenUv * vec2(depthDim)), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    float sceneDist = stSceneDistance(sceneDepth, screenUv, InvProj);
    float softMargin = (vPartType == 3) ? 0.22 : 0.12;
    float depthVis = stSaturate((sceneDist - fragDist + ((vPartType == 2) ? 0.14 : 0.02)) / softMargin);

    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = texture(Sampler1, rUv);
        if (rMeta.r < 5.0e5) {
            float behind = smoothstep(rMeta.r - 0.08, rMeta.r + 0.12, fragDist);
            depthVis *= mix(1.0, stSaturate(rMeta.g), behind);
        }
    }
    if (depthVis <= 0.004) {
        discard;
    }

    bool hdrPass = HudParams.x >= 0.5;
    float energyScale = max(HudParams.y, 0.25);
    float phase = stSaturate(BladePhase.x);
    float ratio = stSaturate(vertexColor.r);
    float hitPulse = stSaturate(vertexColor.g);
    float isCrit = stSaturate(vertexColor.b);
    float log10K = vMeta.x;
    float spinAng = vMeta.y;
    float seed01 = vMeta.z;

    vec3 phAbyss = stPhaseAbyss(phase);
    vec3 primaryCol, accentCol, goldCol, whiteCol;
    entropyPalette(ratio, phase, isCrit, primaryCol, accentCol, goldCol, whiteCol);

    // Step 4.2 满层热寂 0.00 K 锁死态：全标尺转入极冷星白高压态，陀螺刻度锐利锁定
    float lockBoost = (vZeroLocked == 1) ? 1.0 : 0.0;
    if (lockBoost > 0.5) {
        primaryCol = mix(primaryCol, whiteCol, 0.58);
        accentCol = mix(accentCol, whiteCol, 0.45);
    }

    // 临界倒数第一层叠加冷静高频警示脉动（不闪烁刺眼）
    float critPulse = (lockBoost > 0.5)
        ? (1.06 + 0.16 * sin(StTime * 38.0 + seed01 * ST_TAU))
        : ((isCrit > 0.5) ? (0.78 + 0.28 * sin(StTime * 15.0 + seed01 * ST_TAU)) : 1.0);
    vec2 p = texCoord0 * 2.0 - 1.0;

    // ═══════════════════════════════ Part 0：内倾 3D 陀螺仪 72 刻度收缩环 ═══════════════════════════════
    if (vPartType == 0) {
        float r = length(p);
        if (r > 1.0 || r < 0.42) {
            discard;
        }
        float bandR = 0.78;
        float bandW = 0.115;

        if (!hdrPass) {
            // 极夜深空缩聚暗核底环：牢牢托住 72 刻度与金标，正午雪地/草地对比度极强
            float coreBand = 1.0 - smoothstep(bandW * 0.85, bandW * 1.48, abs(r - bandR));
            float outerHalo = exp(-pow((r - bandR) / 0.16, 2.0)) * 0.42;
            float darkMask = max(coreBand * 0.88, outerHalo);
            float outA = stSaturate(darkMask * entryAlpha * depthVis);
            if (outA <= 0.004) {
                discard;
            }
            vec3 abyssCol = phAbyss * 1.6 + primaryCol * (0.015 + 0.025 * hitPulse);
            fragColor = vec4(stSanitize(abyssCol * outA), outA);
            return;
        }

        vec4 gauge = stEntropyArcGaugeFp(p, bandR, 0.056, ratio, spinAng, uvPx);
        float innerHair = stAaStrokeFp(abs(r - (bandR - 0.095)), 0.0055, uvPx);
        float outerHair = stDashedRingFp(p, bandR + 0.098, 0.0050, 24.0, -spinAng * 0.5, uvPx);
        // 受击瞬间由内向外扫过的锐利脉冲圈
        float hitRingR = mix(0.55, 0.96, 1.0 - hitPulse);
        float hitWave = stAaStrokeFp(abs(r - hitRingR), 0.012, uvPx) * hitPulse * 1.55;

        vec3 baseFill = primaryCol * (gauge.x * 0.78 + gauge.z * 1.38 + innerHair * 0.46 + outerHair * 0.42)
            + goldCol * (gauge.y * 1.45)
            + accentCol * (hitWave * 1.20);
        baseFill = stSoftKneeClamp(baseFill * critPulse, 0.28);

        // <3% 稀疏针尖高能读头直入 Bloom
        vec3 spikes = whiteCol * (gauge.w * (3.6 + 2.2 * hitPulse) + gauge.y * hitPulse * 1.2);
        vec3 emit = (baseFill + spikes) * energyScale * entryAlpha * depthVis;
        fragColor = vec4(stSanitize(emit), 0.0);
        return;
    }

    // ═══════════════════════════════ Part 1：外倾反旋 3D 轨道游标环 ═══════════════════════════════
    if (vPartType == 1) {
        float r = length(p);
        if (r > 1.0 || r < 0.52) {
            discard;
        }
        float bandR = 0.84;

        if (!hdrPass) {
            float coreBand = 1.0 - smoothstep(0.045, 0.115, abs(r - bandR));
            float outA = stSaturate(coreBand * 0.72 * entryAlpha * depthVis);
            if (outA <= 0.004) {
                discard;
            }
            vec3 abyssCol = phAbyss * 1.5 + accentCol * 0.014;
            fragColor = vec4(stSanitize(abyssCol * outA), outA);
            return;
        }

        float dashOuter = stDashedRingFp(p, bandR + 0.045, 0.0065, 16.0, spinAng, uvPx);
        float dashInner = stDashedRingFp(p, bandR - 0.042, 0.0052, 48.0, -spinAng * 1.3, uvPx);
        float thinArc = stAaStrokeFp(abs(r - bandR), 0.0042, uvPx);

        // 4 个正交方位菱形星标（随旋转精准对齐环轨）
        vec2 pr = stRot2(spinAng) * p;
        float cardinal = 0.0;
        for (int i = 0; i < 4; i++) {
            float ang = float(i) * (ST_PI * 0.5);
            vec2 dir = vec2(cos(ang), sin(ang));
            vec2 dp = pr - dir * bandR;
            float diam = abs(dp.x) + abs(dp.y);
            cardinal = max(cardinal, 1.0 - smoothstep(0.032, 0.032 + uvPx * 1.2, diam));
        }

        vec3 baseFill = accentCol * (dashOuter * 0.92 + thinArc * 0.45)
            + primaryCol * (dashInner * 0.68)
            + goldCol * (cardinal * 1.35);
        baseFill = stSoftKneeClamp(baseFill * critPulse, 0.28);

        vec3 spikes = whiteCol * (cardinal * (2.6 + 1.8 * hitPulse));
        vec3 emit = (baseFill + spikes) * energyScale * entryAlpha * depthVis;
        fragColor = vec4(stSanitize(emit), 0.0);
        return;
    }

    // ═══════════════════════════════ Part 2：全息六边形括弧 + 科学计数法滚动开尔文观测面板 ═══════════════════════════════
    if (vPartType == 2) {
        // 面板宽高比 2.5 : 1，映射到逻辑坐标 q ∈ [-2.5, 2.5] × [-1.0, 1.0]
        vec2 q = vec2(p.x * 2.50, p.y);
        float qFoot = uvPx * 1.85;
        vec2 panelHalf = vec2(2.14, 0.78);
        float chamfer = 0.30;
        float panelSdf = stChamferBoxSdf(q, panelHalf, chamfer);

        if (!hdrPass) {
            if (panelSdf > 0.14) {
                discard;
            }
            float inside = 1.0 - smoothstep(-0.02, 0.025, panelSdf);
            float softHalo = (1.0 - smoothstep(0.0, 0.14, panelSdf)) * 0.28;
            // 极夜六边形磨砂观测屏底幕 + 隐约六边形度规微格纹
            vec4 hex = stHexGrid(q * 3.6 + vec2(StTime * 0.08, 0.0));
            float hexLine = 1.0 - smoothstep(0.02, 0.07, hex.z);
            float outA = stSaturate((inside * 0.76 + softHalo) * entryAlpha * depthVis);
            if (outA <= 0.004) {
                discard;
            }
            vec3 glassBg = phAbyss * 2.1 + primaryCol * (0.018 + 0.020 * hexLine * inside + 0.028 * hitPulse * inside);
            fragColor = vec4(stSanitize(glassBg * outA), outA);
            return;
        }

        // 受击瞬间左右六边形括弧向外弹性微张（0.12 单位）再迅速扣回
        vec2 bracketHalf = panelHalf + vec2(0.05 + 0.13 * hitPulse, 0.03 + 0.05 * hitPulse);
        float brackets = stHexBracketFp(q, bracketHalf, chamfer + 0.02, 0.026, qFoot);

        // 内部微细顶/底装饰标尺线与条码刻度
        float topRule = stAaStrokeFp(stSegDist(q, vec2(-1.62, 0.56), vec2(1.62, 0.56)), 0.009, qFoot);
        float topTicks = step(abs(q.y - 0.62), 0.032) * step(abs(q.x), 1.56)
            * step(0.55, stHash11(floor((q.x + 2.0) * 14.0) + float(vMaxMarks) * 3.1));

        // 核心主视觉：科学计数法开尔文温度读数（微上移留出下方熵层晶体格条）
        vec2 readoutP = (q - vec2(0.0, 0.08)) / 0.44;
        float readout = stKelvinSciReadoutFp(readoutP, log10K, float(vZeroLocked), qFoot / 0.44);
        // 命中滚字期间叠一层极精致的微扫描线增强电子仪器质感
        float scanShimmer = 0.88 + 0.12 * sin(q.y * 95.0 - StTime * 28.0);
        readout *= mix(1.0, scanShimmer, 0.25 + 0.55 * hitPulse);

        // 下方离散熵层晶体进度格条（精确显示 marks / maxMarks）
        float pipLit = 0.0;
        float pipFrame = 0.0;
        float pipAreaX = 1.52;
        if (abs(q.y + 0.46) < 0.10 && abs(q.x) < pipAreaX + 0.05) {
            int count = clamp(vMaxMarks, 1, 16);
            float normX = (q.x + pipAreaX) / (pipAreaX * 2.0);
            float cellF = normX * float(count);
            int idx = int(floor(cellF));
            float localX = fract(cellF) - 0.5;
            float localY = (q.y + 0.46) / 0.075;
            if (idx >= 0 && idx < count) {
                float cellD = max(abs(localX) - 0.34, abs(localY) - 0.72);
                float cellFill = 1.0 - smoothstep(-0.04, 0.04, cellD);
                float cellEdge = stAaStrokeFp(abs(cellD), 0.055, qFoot * 1.8);
                if (idx < vMarks || vZeroLocked == 1) {
                    pipLit = cellFill;
                } else {
                    pipFrame = cellEdge * 0.45;
                }
            }
        }

        // 左右角落极小 4 芒精密校准星点（<3% 面积，轻唤 Bloom）
        float cornerGlint = stGlint(q - vec2(-panelHalf.x + 0.16, panelHalf.y - 0.16), 0.13)
            + stGlint(q - vec2(panelHalf.x - 0.16, -panelHalf.y + 0.16), 0.13);

        vec3 bracketCol = (vZeroLocked == 1)
            ? mix(whiteCol, primaryCol, 0.22)
            : mix(primaryCol, goldCol, 0.26 + 0.20 * isCrit);
        vec3 digitCol = (vZeroLocked == 1)
            ? whiteCol
            : mix(primaryCol, whiteCol, 0.42 + 0.38 * hitPulse + 0.20 * isCrit);
        vec3 pipCol = (vZeroLocked == 1)
            ? mix(whiteCol, primaryCol, 0.18)
            : mix(primaryCol, accentCol, 0.35 + 0.45 * ratio);

        vec3 baseFill = bracketCol * (brackets * (1.28 + 0.65 * hitPulse + 0.35 * lockBoost))
            + goldCol * (topRule * 0.48 + topTicks * 0.58)
            + pipCol * (pipLit * (1.15 + 0.45 * lockBoost) + pipFrame * 0.55)
            + digitCol * (readout * (1.75 + 0.45 * lockBoost));
        baseFill = stSoftKneeClamp(baseFill * critPulse, 0.24);

        vec3 spikes = whiteCol * (readout * (0.85 + 1.45 * hitPulse + lockBoost * 2.45)
            + cornerGlint * (1.25 + 1.10 * hitPulse + lockBoost * 1.40)
            + pipLit * (hitPulse * 0.75 + lockBoost * 0.95));

        vec3 emit = (baseFill + spikes) * energyScale * entryAlpha * depthVis;
        fragColor = vec4(stSanitize(emit), 0.0);
        return;
    }

    // ═══════════════════════════════ Part 3：脚底低温测距微环 ═══════════════════════════════
    float r = length(p);
    if (r > 1.0 || r < 0.30) {
        discard;
    }

    if (!hdrPass) {
        float ringShadow = exp(-pow((r - 0.80) / 0.16, 2.0)) * 0.52;
        float outA = stSaturate(ringShadow * entryAlpha * depthVis);
        if (outA <= 0.004) {
            discard;
        }
        vec3 frostShadow = phAbyss * 1.4 + primaryCol * 0.012;
        fragColor = vec4(stSanitize(frostShadow * outA), outA);
        return;
    }

    float gDash = stDashedRingFp(p, 0.82, 0.010, 24.0, spinAng, uvPx);
    float gInner = stDashedRingFp(p, 0.64, 0.007, 12.0, -spinAng * 0.7, uvPx);
    float pulseR = mix(0.92, 0.38, 1.0 - hitPulse);
    float converge = stAaStrokeFp(abs(r - pulseR), 0.014, uvPx) * hitPulse;

    vec3 baseFill = primaryCol * (gDash * 0.92 + converge * 1.35) + goldCol * (gInner * 0.78);
    baseFill = stSoftKneeClamp(baseFill * critPulse, 0.28);
    vec3 spikes = whiteCol * (converge * 1.45);
    vec3 emit = (baseFill + spikes) * energyScale * entryAlpha * depthVis;
    fragColor = vec4(stSanitize(emit), 0.0);
}
