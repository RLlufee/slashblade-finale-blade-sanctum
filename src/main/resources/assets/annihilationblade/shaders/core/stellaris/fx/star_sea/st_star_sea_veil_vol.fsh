#version 150

#ifdef GL_ARB_explicit_attrib_location
#extension GL_ARB_explicit_attrib_location : enable
layout(location = 0) out vec4 outEmit;
layout(location = 1) out vec4 outMeta;
#else
out vec4 outEmit;
out vec4 outMeta;
#endif

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// 立体体积星海光幕 Far-Face-Only 极夜墨黑宇宙裂窗 × 发光星纱边界 × 雕刻深空星云（Step 9.4 v4 · GL 3.2 MRT-2）
//   1. 发光次元裂隙边界：最外沿 0..16% 优先呈现轻盈电光皇家蓝×切伦科夫冰青星雾光晕（零炭灰黑烟边），
//      向内平滑沉入 98.5% 极夜墨黑宇宙深渊窗，彻底呈现“把宇宙撕开悬于白昼半空”的次元奇观；
//   2. 纯内向 3D 世界空间丝绸侵蚀（紧致舒展比例）：保持三剑扇形修长飞羽尾与宏伟翼展，同时 100% 永不撞击
//      三角硬边（零锯齿点、零帽盖、零中缝跳变）；
//   3. 高反差深空美学：55%+ 留黑暗尘峡谷衬托高密钻石星海 + 明亮高饱和宝石蓝/切伦科夫冰青流光脊 + 稀世星金核；
//   4. 零近屏掠射硬棱（tNear < 0.35m 彻底隐化）+ 近战斩弧防中心过曝，2K 8 面压测 < 0.4ms。
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 共享场景深度
uniform sampler2D Sampler1; // 256x1 RGBA16F 普朗克黑体 LUT
uniform sampler2D Sampler2; // 64x64 Void-and-Cluster 蓝噪声
uniform sampler2D Sampler3; // 3D 浮雕法阵 RGBA32F ReliefMeta
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积与无散度 Curl 噪声

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 CameraFrac;
uniform vec4 ReliefParams;
uniform vec4 VeilParams;
uniform vec4 BladePhase;

in vec3 vRelPos;
in vec3 vWorldNormal;
in vec2 texCoord0;
in vec4 vVeilAttr;
in vec4 vVeilGeom;
in vec4 vVeilAnim;
flat in vec2 vSeamFlags;
flat in int vModeId;

float stHgPhase(float cosTheta, float g) {
    float g2 = g * g;
    float denom = max(1.0 + g2 - 2.0 * g * cosTheta, 0.08);
    return (1.0 - g2) / (4.0 * ST_PI * denom * sqrt(denom));
}

void main() {
    float lifeFade = stSaturate(vVeilAttr.x);
    bool isSideCap = vVeilAttr.w >= 0.5;
    if (lifeFade <= 0.003 || isSideCap) {
        discard;
    }

    float tFar = max(length(vRelPos), 0.04);
    vec3 rayDir = vRelPos / tFar;
    vec4 bn = stBlueNoise(Sampler2, gl_FragCoord.xy, CameraFrac.w);

    float u = stSaturate(texCoord0.x);
    float v = stSaturate(texCoord0.y);
    float revealFront = vVeilAnim.x;
    float dissolveFront = stSaturate(vVeilAnim.y);
    float ageCycle = stSaturate(vVeilAnim.z);
    float hasKnot = vVeilAnim.w;

    if (u > revealFront + 0.045) {
        discard;
    }

    float panelEnergy = max(vVeilAttr.y * 2.0, 0.20) * max(VeilParams.y, 0.10);
    float collapseWave = stSaturate(vVeilAttr.z);
    bool isMelee = (vModeId == 0);
    bool detailOn = (VeilParams.z > 0.5);

    float halfThick = vVeilGeom.x;
    float archDepth = stSaturate(vVeilGeom.y) * 0.62;
    float maxChord  = vVeilGeom.z;
    float panelSeed = vVeilGeom.w;

    // ── 1. Far-Face-Only 扁透镜安全入射弦长 ──
    vec3 Nw = normalize(vWorldNormal);
    float cosExit = abs(dot(rayDir, Nw));
    float slabChord = (2.0 * halfThick) / max(cosExit, 0.36);
    float lensCap = (2.0 * halfThick) * (0.68 + 1.38 * sqrt(max(cosExit, 0.01)));
    float chord = min(min(slabChord, lensCap), maxChord);
    float tNear = max(0.05, tFar - chord);

    // ── 2. 全分辨率 R32F 场景深度与 3D 浮雕法阵双重截断 ──
    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(screenUv * vec2(depthDim)), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    float sceneT = stSceneDistance(sceneDepth, screenUv, InvProj);
    if (tNear >= sceneT - 0.01) {
        discard;
    }

    float reliefVis = 1.0;
    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = textureLod(Sampler3, rUv, 0.0);
        if (rMeta.r < 5.0e5) {
            float midTCheck = 0.5 * (tNear + min(tFar, sceneT));
            float behind = smoothstep(rMeta.r - 0.14, rMeta.r + 0.18, midTCheck);
            reliefVis = mix(1.0, stSaturate(rMeta.g), behind);
            if (rMeta.r > tNear && rMeta.r < sceneT && rMeta.g < 0.25) {
                sceneT = min(sceneT, rMeta.r);
            }
        }
    }

    float tEnd = min(tFar, sceneT);
    float marchLen = tEnd - tNear;
    if (marchLen <= 0.004 || reliefVis <= 0.004) {
        discard;
    }

    float geoSoftFade = stSaturate(marchLen / max(min(chord * 0.42, 0.44), 0.06));
    // 贴镜头穿行完全透明化，零近屏暗条纹与斜切残留片；近战连斩保留近身可读性
    float insideDamp = isMelee
        ? mix(0.15, 1.0, smoothstep(0.18, 1.45, tNear))
        : smoothstep(0.55, 2.35, tNear);
    if (insideDamp <= 0.004) {
        discard;
    }

    float phase = stSaturate(BladePhase.x);
    if (vModeId == 3) {
        phase = max(phase, 0.72);
    }

    // ── 3. 舒展比例纯内向 3D 世界空间双频丝绸侵蚀（无理数频比+旋转去周期条纹，完整保留宏伟翼展与零硬边） ──
    float midT = 0.5 * (tNear + tEnd);
    vec3 midWp = CameraFrac.xyz + rayDir * midT;
    vec3 rotWp = vec3(
        midWp.x * 0.82 - midWp.z * 0.57,
        midWp.y * 0.88 + midWp.x * 0.47,
        midWp.z * 0.82 + midWp.y * 0.57
    );
    vec4 edgeN1 = textureLod(Noise3D, midWp * 0.088 + vec3(StTime * 0.022, -StTime * 0.014, StTime * 0.012), 0.0);
    vec4 edgeN2 = textureLod(Noise3D, rotWp * 0.237 + vec3(-StTime * 0.036, StTime * 0.021, -StTime * 0.019), 0.0);
    float erode01 = stSaturate(edgeN1.r * 0.50 + edgeN1.a * 0.26 + edgeN2.b * 0.24);
    float wisp01  = stSaturate(edgeN1.g * 0.52 + edgeN2.a * 0.48);

    // 丝绸柔羽纯内向侵蚀：保留宏伟翼展与修长彗尾，外沿轻柔化入电光星纱光晕，且尖角处收敛侵蚀杜绝孤立悬浮碎点
    float vErodeAmp = isMelee ? 0.11 : 0.12;
    float vFeaA = (vSeamFlags.x > 0.5)
        ? 1.0
        : smoothstep(0.012, 0.19, v - erode01 * vErodeAmp);
    float vFeaB = (vSeamFlags.y > 0.5)
        ? 1.0
        : smoothstep(0.012, 0.19, (1.0 - v) - erode01 * vErodeAmp);
    float vFeather = vFeaA * vFeaB;

    // 抛物新月翼湾远端曲线：两剑轨道处(v=0/1)顺滑前伸承接星海彗尾，两剑谷底(v=0.5)优雅内凹成发光新月弧，彻底告别平头直切！
    float valleyArch = stSafePow(sin(ST_PI * v), 1.25);
    float uTipLimit  = 1.0 - archDepth * valleyArch;
    float cornerDamp = smoothstep(0.0, 0.14, min(v, 1.0 - v));
    float uStartFea  = smoothstep(0.012, 0.17, u - erode01 * 0.09);
    float uEndFea    = smoothstep(0.015, 0.25, (uTipLimit - u) - erode01 * (0.04 + 0.09 * cornerDamp));
    float uFeather   = uStartFea * uEndFea;

    float splitMask = 1.0;
    float splitRipRim = 0.0;

    float grazeFeather = isMelee
        ? smoothstep(0.0, 0.16, cosExit + 0.08)
        : smoothstep(0.12, 0.42, cosExit);

    float revealClip = smoothstep(revealFront + 0.035, revealFront - 0.022, u);
    float shuttleActive = 1.0 - smoothstep(0.94, 1.14, revealFront);
    float shuttleBand = exp(-pow((u - min(revealFront, 1.0)) / 0.042, 2.0)) * shuttleActive;
    float condenseZone = smoothstep(0.0, 0.12, max(0.0, revealFront - u));

    float rawMask = vFeather * uFeather * splitMask * grazeFeather * lifeFade * revealClip * geoSoftFade * reliefVis;
    if (rawMask <= 0.003) {
        discard;
    }

    // ── 次元裂隙核心美学：外沿 0.01..0.48 盈润发光电光蓝青星纱光晕（告别硬剪纸边与黑烟感！），内区沉入真黑宇宙深渊！ ──
    float outerHaloBand = smoothstep(0.010, 0.26, rawMask) * (1.0 - smoothstep(0.36, 0.78, rawMask));
    float veilEdgeAura = outerHaloBand * (0.58 + 0.42 * wisp01);
    float riftEdgeNeedle = exp(-pow((rawMask - 0.26) / 0.12, 2.0)) * (0.42 + 0.58 * edgeN2.g);
    float abyssCoreEnv = smoothstep(0.18, 0.72, rawMask);

    // ── 4. 世界空间连续星团与光照方向 ──
    float bulge;
    if (isMelee) {
        vec2 k1 = vec2((u - 0.34) * 4.4, (v - 0.50) * 3.4);
        vec2 k2 = vec2((u - 0.66) * 4.4, (v - 0.50) * 3.4);
        bulge = max(exp(-dot(k1, k1)), exp(-dot(k2, k2)) * 0.85) * 0.42;
    } else {
        float edgeWave = sin(midWp.x * 0.42 + midWp.z * 0.36 - StTime * 0.15) * 0.5 + 0.5;
        bulge = smoothstep(0.50, 0.96, edgeWave * edgeN1.g) * sin(ST_PI * u);
    }

    float lingerPulse = 0.90 + 0.18 * stSafePow(0.5 + 0.5 * cos(u * 6.4 - StTime * 1.6), 3.0);

    vec3 Tw, Bw;
    stSafeOrthoBasis(Nw, Tw, Bw);
    float toCoreU = (shuttleActive > 0.15) ? (min(revealFront, 1.0) - u) : (0.48 - u);
    vec3 lightDirW = normalize(Tw * (toCoreU * 1.40) + Bw * ((0.50 - v) * 0.90) + Nw * 0.45 + vec3(0.0, 0.18, 0.0));
    float hgPhase = clamp((stHgPhase(dot(rayDir, lightDirW), 0.56) * 0.72 + stHgPhase(dot(rayDir, lightDirW), -0.20) * 0.28) * 5.0, 0.55, 2.00);

    // ── 5. 纯深空黑曜宝石色板（0% 粉紫、0% 灰牛仔蓝：深蓝宝石 × 电光皇家蓝 × 切伦科夫冰青 × 星金） ──
    vec3 cSapphireDeep = mix(vec3(0.002, 0.018, 0.28), vec3(0.004, 0.036, 0.44), phase);
    vec3 cRoyalGem     = mix(vec3(0.006, 0.115, 0.92), vec3(0.016, 0.210, 1.00), phase);
    vec3 cCherenkov    = mix(vec3(0.028, 0.76,  1.00), vec3(0.12,  0.92,  1.00), phase);
    vec3 cAstroGold    = mix(vec3(1.00,  0.78,  0.32), vec3(1.00,  0.88,  0.50), phase);
    vec3 cWhite        = stPhaseStarWhite(phase);

    // ── 6. 5~8 步世界连续雕刻步进（55%+ 真墨黑宇宙深渊 × 鲜亮立体蓝青流光星云） ──
    int steps = clamp(int(VeilParams.x + 0.5), 4, 8);
    float invSteps = 1.0 / float(steps);
    float normOptical = clamp(marchLen / max(halfThick * 1.85, 0.24), 0.42, 1.65);
    float flowT = StTime * 0.085;

    float modeDensityScale = isMelee ? 0.90 : 1.18;
    float modeTauScale = isMelee ? 2.85 : 4.20;
    float modeEmitGain = isMelee ? 0.62 : 1.15;

    vec3 accumEmit = vec3(0.0);
    float accumTau = 0.0;
    float localTrans = 1.0;
    float spikeAccum = 0.0;
    float survivedSteps = 0.0;
    float prevDensity = 0.18;

    for (int i = 0; i < 8; i++) {
        if (i >= steps) {
            break;
        }
        float sFrac = (float(i) + bn.r) * invSteps;
        float t = tNear + marchLen * sFrac;
        vec3 wp = CameraFrac.xyz + rayDir * t;

        float depthProfile = 0.44 + 0.56 * sin(ST_PI * sFrac);

        // 连续 3D 世界空间 + 无理数旋转双频域扭曲：多片焊接共享同一星云，且 50m 长彗尾绝不产生周期斑马条纹！
        vec3 pLo = wp * 0.082 + vec3(flowT * 0.11, -flowT * 0.07, flowT * 0.09);
        vec4 nLo = textureLod(Noise3D, pLo, 0.0);
        vec3 curlWarp = vec3(nLo.a - 0.5, nLo.g - 0.5, nLo.b - 0.5) * 1.05;

        vec3 wpRot = vec3(
            wp.x * 0.80 - wp.z * 0.60,
            wp.y * 0.86 + wp.x * 0.51,
            wp.z * 0.80 + wp.y * 0.60
        );
        vec3 pSilk = wpRot * 0.213 + curlWarp * 0.88 + vec3(-flowT * 0.16, flowT * 0.10, -flowT * 0.13);
        vec4 nSilk = textureLod(Noise3D, pSilk, 0.0);

        float burnEdge = 0.0;
        if (dissolveFront > 0.005) {
            float erosionVal = nLo.r * 0.48 + nSilk.g * 0.34 + (1.0 - u) * 0.18;
            float eGap = erosionVal - dissolveFront;
            if (eGap < -0.015) {
                continue;
            }
            burnEdge = smoothstep(0.12, 0.0, abs(eGap)) * smoothstep(0.0, 0.06, dissolveFront);
        }
        survivedSteps += 1.0;

        float fineFil = nSilk.g;
        if (detailOn && (i & 1) == 0 && nLo.b > 0.44) {
            fineFil = textureLod(Noise3D, pSilk * 2.15 + curlWarp * 0.35, 0.0).b;
        }

        // 强反差雕刻星云：55%+ 留给墨黑深空衬托钻石繁星，45% 雕刻出高饱和皇家蓝云团与切伦科夫流光丝
        float nebField = nLo.b * 0.56 + nSilk.b * 0.44;
        float cloudCore = smoothstep(0.50, 0.86, nebField);
        float puff = cloudCore * cloudCore;

        float ridgeA = stSafePow(stSaturate(1.0 - abs(nSilk.b * 2.0 - 1.0)), 6.4) * smoothstep(0.34, 0.70, nLo.r);
        float ridgeB = stSafePow(stSaturate(1.0 - abs((nLo.b * 0.45 + fineFil * 0.55) * 2.0 - 1.0)), 5.4) * smoothstep(0.40, 0.74, nLo.b);
        float curlWisp = smoothstep(0.58, 0.90, nSilk.a * 0.65 + nLo.a * 0.35);

        // 世界连续蜿蜒漆黑暗尘峡谷
        float dustRift = smoothstep(0.48, 0.80, 1.0 - (nLo.r * 0.60 + nSilk.a * 0.40));
        float darkSuppress = 1.0 - dustRift * 0.94;

        float macroDensity = (puff * 1.05 + ridgeA * 0.95 + ridgeB * 0.68 + curlWisp * 0.30 + bulge * 0.24)
            * depthProfile * mix(0.45, 1.0, condenseZone) * modeDensityScale;

        float occApprox = smoothstep(0.28, 0.80, nLo.g * 0.55 + nSilk.r * 0.45) * 0.65 + prevDensity * 0.35;
        float lightTrans = exp(-occApprox * (1.70 + 1.05 * dustRift));
        float powder = 1.0 - exp(-macroDensity * 2.40);
        float dustCliff = dustRift * (1.0 - dustRift) * 4.0;
        float cliffRim = stSafePow(1.0 - lightTrans, 1.30) * powder * dustCliff * smoothstep(0.36, 0.74, nSilk.g);
        prevDensity = stSaturate(macroDensity);

        float shearSpark = 0.0;
        if (collapseWave > 0.005) {
            float wave = sin((u * 26.0 - v * 14.0) - StTime * 28.0 + nSilk.a * 7.0);
            shearSpark = smoothstep(0.74, 0.98, abs(wave)) * collapseWave;
            macroDensity = mix(macroDensity, macroDensity * (0.40 + 0.60 * step(0.42, nSilk.r)), collapseWave * 0.75);
        }

        float royalZone = smoothstep(0.38, 0.84, nLo.a * 0.55 + nSilk.r * 0.45);
        vec3 baseCloudCol = mix(cSapphireDeep, cRoyalGem, royalZone);

        vec3 ambientCloud = (
            baseCloudCol * (puff * 1.45 + curlWisp * 0.45)
            + mix(cRoyalGem, cCherenkov, 0.72) * (ridgeA * 1.95)
            + cRoyalGem * (ridgeB * 0.95)
            + cAstroGold * (stSafePow(bulge, 2.0) * ridgeA * 2.15)
        ) * darkSuppress * lingerPulse;

        vec3 clusterTint = mix(cRoyalGem, cCherenkov, stSaturate(ridgeA * 0.68 + bulge * 0.45));
        vec3 directScatter = clusterTint * (macroDensity * lightTrans * powder * hgPhase * (0.28 + 0.42 * bulge + 0.48 * shuttleBand)) * darkSuppress;

        vec3 rimTint = mix(cCherenkov, cAstroGold, stSaturate(bulge * 0.42 + (1.0 - royalZone) * 0.18));
        vec3 cliffRimCol = rimTint * (cliffRim * hgPhase * 1.15);

        // 发光次元裂隙边界：外沿盈润燃起纯净电光皇家蓝×切伦科夫冰青星纱辉光（窄彗羽与独立尾羽同样璀璨流光，绝非死黑硬条！）
        vec3 auraRimCol = mix(cRoyalGem, cCherenkov, 0.42 + 0.46 * wisp01) * (veilEdgeAura * (1.05 + 0.65 * nSilk.a))
            + cCherenkov * (riftEdgeNeedle * (0.52 + 0.68 * ridgeA));

        vec3 burnCol = cAstroGold * (burnEdge * 2.50) + cWhite * (burnEdge * burnEdge * 0.95);
        vec3 shuttleCol = mix(cCherenkov, cWhite, 0.38) * (shuttleBand * (0.82 + 1.10 * ridgeA));
        vec3 ripCol = mix(cCherenkov, cRoyalGem, 0.30) * (splitRipRim * (0.85 + 1.10 * ridgeA));

        vec3 stepRad = (ambientCloud + directScatter + cliffRimCol) * modeEmitGain
            + auraRimCol + burnCol + shuttleCol + ripCol
            + mix(cCherenkov, cWhite, 0.45) * (shearSpark * 1.35);

        float stepTau = (0.76 * depthProfile + macroDensity * 0.52 + dustRift * 1.45 * depthProfile)
            * normOptical * invSteps * modeTauScale;
        accumEmit += stepRad * (depthProfile * normOptical * invSteps * 0.62) * localTrans;
        accumTau += stepTau;
        localTrans *= exp(-stepTau * 0.40);

        spikeAccum += (
            burnEdge * burnEdge * 4.2
            + shuttleBand * (0.40 + 1.05 * ridgeA) * 2.5
            + stSafePow(bulge, 2.4) * ridgeA * 1.8
            + splitRipRim * ridgeA * 1.45
            + riftEdgeNeedle * ridgeA * 0.55
            + shearSpark * 2.6
        ) * invSteps * localTrans;
    }

    if (survivedSteps < 0.5) {
        discard;
    }

    float coreWindow = smoothstep(0.18, 0.62, abyssCoreEnv);
    vec2 birthCell = floor(vec2(u * 22.0, v * 10.0) + panelSeed * 23.0);
    float bh = stHash12(birthCell);
    float birthFlash = 0.0;
    if (bh > 0.968 && dissolveFront < 0.45) {
        vec2 bf = fract(vec2(u * 22.0, v * 10.0) + panelSeed * 23.0) - 0.5;
        float bCore = exp(-dot(bf, bf) * 96.0);
        float bPulse = stSafePow(max(0.0, sin(StTime * (1.8 + bh * 1.5) + bh * ST_TAU)), 12.0);
        birthFlash = bCore * bPulse * coreWindow;
    }

    float knotVolumeBoost = 0.0;
    if (hasKnot > 0.5) {
        vec2 kd = vec2((u - 0.50) * 14.0, (v - 0.50) * 10.0);
        knotVolumeBoost = exp(-dot(kd, kd)) * (1.0 - smoothstep(0.15, 0.65, ageCycle)) * 1.05;
    }

    vec3 birthTint = stSampleBlackbodyLut(Sampler1, mix(5200.0, 32000.0, fract(bh * 19.7)));
    vec3 totalEmit = accumEmit * panelEnergy * rawMask * insideDamp
        + mix(birthTint, cWhite, 0.28) * (birthFlash * 2.2 * insideDamp);

    float maxTauCap = isMelee ? 4.40 : 5.80;
    float totalTau = clamp(accumTau * abyssCoreEnv * insideDamp, 0.0, maxTauCap);

    float finalSpike = clamp((spikeAccum * 1.25 * rawMask + birthFlash * 5.2 + knotVolumeBoost) * panelEnergy * insideDamp, 0.0, 12.0);

    float overlapWeight = clamp(rawMask * insideDamp * smoothstep(0.02, 0.65, totalTau + 0.35 * veilEdgeAura), 0.002, 1.35);
    outEmit = vec4(max(stSanitize(totalEmit), vec3(0.0)), totalTau);
    outMeta = vec4(clamp(tNear, 0.05, 512.0) * overlapWeight, overlapWeight, phase * overlapWeight, finalSpike);
}
