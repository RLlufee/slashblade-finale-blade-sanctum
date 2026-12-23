#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 blade_luminous 4 子件立体精雕着色器（精铸版 · 零爆白 × 精密仪器表现）
//   1. 护手双正交立体大光环 (R > 20.0)：克服退化 UV，以深电光蓝紫半透晶环为底 + 极纤细 72/12 铂银刻度
//      + 沿环流动的一道锐利冰青/洋红极光，双面加法叠加严格控能绝不泛白；
//   2. 护手中心三瓣星渊能翼 (X ∈ [-52, -25], R <= 20.0)：半透电光紫薄晶 + 极锐冰青外脉（去死白团）；
//   3. 柄侧悬浮引力奇点球   (X > -25.0, R <= 20.0)：球心压暗呈微缩深渊奇点，仅外缘极细冰青/洋红爱因斯坦环
//      与 1px 旋转经纬星轨发光，彻底根治白球过曝！
//   4. 沿刃半透宝蓝光刃覆膜 (X < -50.0, R <= 20.0)：常态极清透绝不洗白原画斜纹，拔刀波与高速挥斩骤然点亮！
// =================================================================================================
uniform sampler2D Sampler0; // annihilation_blade.png
uniform sampler2D Sampler1; // 常规 Pass: Overlay | HDR Pass: R32F 场景或手部深度
uniform sampler2D Sampler2; // Lightmap
uniform sampler2D Sampler3; // 256x1 Blackbody LUT
uniform sampler2D Sampler4; // 64x64 Blue Noise
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积噪声

uniform mat4 ProjMat;
uniform vec4 ColorModulator;
uniform float StTime;
uniform vec4 BladeConfig;    // x=mode(1), y=pomSteps, z=isGui, w=passMode(0正常/1HDR/2光影延迟本体)
uniform vec4 BladeMeta;      // x=energyScale, y=swingMomentum(0..1), z=hasBlackbodyLut, w=firstPerson(>0.5)
uniform vec4 BladePhase;     // x=liberationPhase(0..1), y=drawWavePos, z=guardHideInFp(>0.5), w=hasNoise3D(>0.5)
uniform vec4 BladeSpin;      // x=环外轨连续相位, y=环反旋刻度连续相位, z=刃脉动相位, w=核球经纬相位
uniform vec4 BladeBlueprint; // x=blueprintPhase(0..1), y=scanWaveProgress, z=sheatheSealFlash, w=unused
uniform vec4 BladeLight;     // xy=延迟光照UV, z=启用自定义光照, w=HDR通道采用世界精确深度裁剪(>0.5)

in vec4 vertexColor;
in vec2 texCoord0;
in vec3 vObjPos;
in vec3 vObjNormal;
in vec3 vViewPos;
in vec3 vViewNormal;
in vec3 vWorldViewDir;
in vec3 vLight;
in float vViewDist;

out vec4 fragColor;

void main() {
    // ── 一致控制流导数预求值（严禁放在分支或 discard 之后；使用单位向量导数彻底杜绝 ±π 缝线跳变） ──
    float creaseSignal = length(dFdx(vObjNormal)) + length(dFdy(vObjNormal));
    vec2 ringUnitYZ = normalize(vObjPos.yz + vec2(1.0e-5, 0.0));
    float ringAngFw = length(fwidth(ringUnitYZ));
    vec3 orbUnitDir = normalize(vObjPos - vec3(-10.2, 1.8, 0.0) + vec3(1.0e-5));
    float orbDirFw = length(fwidth(orbUnitDir));
    vec4 rawTex = texture(Sampler0, texCoord0);

    bool isGui = BladeConfig.z > 0.5;
    bool hdrPass = (BladeConfig.w > 0.5 && BladeConfig.w < 1.5);
    bool deferredBodyPass = (BladeConfig.w > 1.5);
    float energyScale = max(BladeMeta.x, 0.1);
    float momentum = stSaturate(BladeMeta.y);
    bool isFirstPerson = BladeMeta.w > 0.5;

    float phase = stSaturate(BladePhase.x);
    float drawWavePos = BladePhase.y;
    bool guardHideInFp = BladePhase.z > 0.5;
    float hasNoise3D = BladePhase.w;
    float blueprint = stSaturate(BladeBlueprint.x);

    float cleanAlpha = smoothstep(0.02, 0.08, rawTex.a) * vertexColor.a * ColorModulator.a;
    if (cleanAlpha <= 0.004) {
        discard;
    }

    // HDR 补绘 / 光影延迟本体 Pass 深度自遮挡（收紧 3D 世界容差至 0.05m，杜绝归鞘后刀身/护手透穿刀鞘闪光）
    if (hdrPass) {
        ivec2 dim = textureSize(Sampler1, 0);
        ivec2 px = clamp(ivec2(gl_FragCoord.xy), ivec2(0), dim - ivec2(1));
        float sceneDepth = texelFetch(Sampler1, px, 0).r;
        if (isFirstPerson) {
            if (gl_FragCoord.z > sceneDepth + 0.00038) {
                discard;
            }
        } else if (BladeLight.w > 0.5) {
            if (gl_FragCoord.z > sceneDepth + 0.000002) {
                discard;
            }
        } else if (sceneDepth < 0.9999) {
            float ndc = sceneDepth * 2.0 - 1.0;
            float sceneLinear = ProjMat[3][2] / (ndc + ProjMat[2][2]);
            if (vViewDist > sceneLinear + 0.05) {
                discard;
            }
        }
    } else if (deferredBodyPass) {
        ivec2 dim = textureSize(Sampler1, 0);
        ivec2 px = clamp(ivec2(gl_FragCoord.xy), ivec2(0), dim - ivec2(1));
        float sceneDepth = texelFetch(Sampler1, px, 0).r;
        if (gl_FragCoord.z > sceneDepth + 0.000002) {
            discard;
        }
    }

    vec3 N = normalize(vViewNormal);
    vec3 V = isGui ? vec3(0.0, 0.0, 1.0) : normalize(-vViewPos);
    float ndv = abs(dot(N, V));
    float fresnel = stSafePow(1.0 - ndv, 3.2);

    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cMagenta = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);
    vec3 baseLin = stSaturate3(stSrgbToLinear(rawTex.rgb * vertexColor.rgb * ColorModulator.rgb));

    // ── 100% 无重叠精确子件判定（依据 annihilation_blade.obj 实测 44 连通分量 UV + X 坐标） ──
    //   1. 沿刃透明光膜 (248 面): texCoord0.y ∈ [0.064, 0.084], X ∈ [-294.5, -37.1]（含弯曲刀尖 R_yz=23.3，绝不再误判为护手环！）
    //   2. 护手双正交大环 (640 面): 退化 UV 塌缩至 (0.506, 0.456), R_yz ∈ [25.4, 45.4], X ∈ [-77.7, -10.4]
    //   3. 柄侧悬浮奇点球 (76 面): texCoord0.y ∈ [0.512, 0.573], X ∈ [-11.5, -5.1]
    //   4. 护手三瓣能翼与环内星饰 (72 面): 其余全部护手构件
    float radialYZ = length(vObjPos.yz);
    bool isBladeSheathFilm = !isGui && (texCoord0.y < 0.20 || vObjPos.x < -82.0);
    bool isOuterRings = !isGui && !isBladeSheathFilm && (radialYZ > 24.5)
        && (abs(texCoord0.x - 0.506) < 0.015) && (abs(texCoord0.y - 0.456) < 0.015);
    bool isOrbCluster = !isGui && !isBladeSheathFilm && !isOuterRings
        && (texCoord0.y > 0.510) && (vObjPos.x > -14.0);
    bool isGuardPart = isOuterRings || (!isBladeSheathFilm && !isGui);

    // 第一人称护手 HIDDEN 护眼开关：彻底隐藏巨大双光环、三瓣与核球，完整保留沿刃与刀尖清透光膜
    if (isFirstPerson && guardHideInFp && isGuardPart) {
        discard;
    }

    // 第一人称近距动态柔化因子（越贴近镜头越清透纤细，绝不挡刀身与准星）
    float fpSoft = isFirstPerson ? smoothstep(0.18, 0.56, vViewDist) : 1.0;

    vec3 colLin = vec3(0.0);
    vec3 hdrSig = vec3(0.0);
    float outAlpha = cleanAlpha;

    if (isOuterRings) {
        // ── 子件 1：护手双正交立体大光环（Nyquist 抗锯齿平滑刻度 + 恒稳深电光蓝紫极光，彻底杜绝亚像素频闪与开关式爆闪） ──
        float ringAng = stSafeAtan(vObjPos.y, vObjPos.z);
        float spinA = ringAng + BladeSpin.x;
        float spinB = ringAng - BladeSpin.y;
        float axialPos = (vObjPos.x + 38.0) * 0.045;

        vec3 nCoord = vec3(cos(spinA) * 1.25, sin(spinA) * 1.25, axialPos + StTime * 0.035);
        float nVal = (hasNoise3D > 0.5)
            ? textureLod(Noise3D, nCoord * 0.35 + vec3(0.5), 0.0).g
            : stNoise3(nCoord * 2.2);
        float crystalVeins = smoothstep(0.40, 0.90, nVal);

        // 基于屏幕空间角导数的 Nyquist 带宽滤波：远距/斜视自动平滑淡出超细刻度，零频闪零跳格
        float aa72 = 1.0 - smoothstep(0.010, 0.026, ringAngFw);
        float aa12 = 1.0 - smoothstep(0.055, 0.150, ringAngFw);
        float ticks72 = smoothstep(0.52, 0.94, cos(spinB * 72.0)) * aa72;
        float ticks12 = stSafePow(0.5 + 0.5 * cos(spinB * 12.0), 6.0) * aa12;
        float nodes6 = stSafePow(0.5 + 0.5 * cos(spinA * 6.0), 8.0);
        // 柔和连贯的环绕极光（0.70..1.00 平滑过渡，不再出现 11 次方周期强闪）
        float sweepWave = 0.70 + 0.30 * (0.5 + 0.5 * cos(ringAng - BladeSpin.x * 0.85));

        vec3 bodyTint = mix(cRoyal * 0.34, cIndigo * 0.62, crystalVeins) * (0.34 + 0.54 * fresnel);
        vec3 scaleTint = cSilver * (ticks72 * 0.16 + ticks12 * 0.40)
            + cCyan * (fresnel * 0.44 + sweepWave * 0.32)
            + cMagenta * (nodes6 * (0.22 + 0.85 * phase) + sweepWave * phase * 0.38)
            + cWhite * (nodes6 * 0.36);

        float gain = (0.56 + momentum * 0.20) * energyScale * mix(0.32, 0.72, fpSoft);
        colLin = stSoftKneeClamp((bodyTint + scaleTint) * gain, 0.56);
        outAlpha = stSaturate((0.12 + 0.22 * fresnel + 0.14 * max(ticks12, nodes6))
            * (isFirstPerson ? mix(0.18, 0.44, fpSoft) : 0.56));

        // 稳定平滑的 HDR 信号（不加高底噪、不在 0.65 Bloom 阈值边缘剧烈反复跳进跳出）
        hdrSig = (cCyan * (0.30 + 0.32 * fresnel + 0.20 * sweepWave)
            + cSilver * (ticks12 * 0.34)
            + cMagenta * (nodes6 * (0.22 + 0.85 * phase))
            + cWhite * (nodes6 * 0.42)) * gain;
    } else if (isBladeSheathFilm) {
        // ── 子件 4：沿刃及刀尖清透宝蓝空间光膜（彻底去除 7/9 次方高频闪烁，常态沉静流光，拔刀波与挥斩顺滑增强） ──
        float along = stSaturate((-37.1 - vObjPos.x) / 257.4);
        float drawBand = (drawWavePos >= 0.0)
            ? exp(-pow((along - drawWavePos) / 0.085, 2.0)) * (1.0 - smoothstep(1.16, 1.35, drawWavePos))
            : 0.0;
        // 柔和连贯的沿刃深蓝冷靛平滑流光（波动幅度仅 ±10%，绝不明暗频闪）
        float calmFlow = 0.90 + 0.10 * sin(along * 6.5 - BladeSpin.z * 0.65);
        float tipSheen = smoothstep(0.76, 0.98, along) * 0.18;

        vec3 sheathTint = mix(cRoyal * 0.55, cCyan * 0.78, 0.24 + 0.28 * fresnel + tipSheen)
            + cIndigo * (0.22 * calmFlow)
            + cMagenta * ((0.06 + 0.42 * phase) * calmFlow)
            + cWhite * (drawBand * 0.85 + momentum * tipSheen * 0.32);

        float activeDrive = (0.14 + 0.22 * momentum + 0.16 * phase + 0.62 * drawBand) * calmFlow;
        colLin = stSoftKneeClamp(sheathTint * activeDrive * energyScale, 0.52);
        // 保持高通透度护住底层原画斜纹与暗腔对比，绝不在解放态/拔刀波洗白刀身
        outAlpha = stSaturate(cleanAlpha * (0.035 + 0.12 * fresnel + 0.08 * momentum + 0.30 * drawBand));
        hdrSig = (cCyan * (momentum * 0.48 + drawBand * 0.88)
            + cWhite * (drawBand * 0.92)
            + cMagenta * (phase * 0.52)) * energyScale;
    } else if (isOrbCluster) {
        // ── 子件 3：柄侧悬浮微缩深渊奇点核球（球心 0 基础透明防 24 层叠面爆白，仅爱因斯坦环 + 抗锯齿柔化经纬发光） ──
        float lon = stSafeAtan(orbUnitDir.z, orbUnitDir.x) + BladeSpin.w * 0.55;
        float lat = asin(clamp(orbUnitDir.y, -1.0, 1.0));
        float orbAa = 1.0 - smoothstep(0.08, 0.24, orbDirFw);
        float gridLine = max(
            stSafePow(abs(cos(lon * 4.0)), 8.0),
            stSafePow(abs(cos(lat * 4.0)), 8.0)
        ) * orbAa;
        float einsteinRim = stSafePow(1.0 - ndv, 3.6);
        float eqRing = exp(-pow(abs(lat) / 0.12, 2.0));
        vec3 irid = stThinFilmIridescence6Band(ndv, 415.0 + 45.0 * sin(lon * 2.0), 1.48);

        vec3 orbCol = (cIndigo * 0.38 + irid * 0.18) * einsteinRim
            + cCyan * (einsteinRim * 0.46 + gridLine * 0.18 + eqRing * 0.20)
            + cMagenta * ((einsteinRim + eqRing) * (0.10 + 0.48 * phase))
            + cWhite * (einsteinRim * eqRing * 0.38);

        float gain = (0.38 + momentum * 0.14) * energyScale * mix(0.28, 0.56, fpSoft);
        colLin = stSoftKneeClamp(orbCol * gain, 0.72);
        // 严禁加常底 Alpha：球心保持 0 透明，彻底根治 24 层交叉球壳加法叠白
        outAlpha = stSaturate(cleanAlpha * (einsteinRim * 0.36 + gridLine * 0.12 + eqRing * 0.14) * mix(0.22, 0.50, fpSoft));
        hdrSig = (cCyan * (einsteinRim * 0.55 + eqRing * 0.36) + cMagenta * (eqRing * phase * 0.62) + cWhite * (einsteinRim * eqRing * 0.68)) * gain;
    } else {
        // ── 子件 2：护手中心三瓣星渊能翼（沉稳深电光靛紫薄晶 + 恒定冰青锋脉，去除急促呼吸闪） ──
        float petalAng = stSafeAtan(vObjPos.y, vObjPos.z);
        float breath = 0.92 + 0.08 * sin(petalAng * 3.0 - BladeSpin.x * 1.15);
        float veinRim = stSaturate(fresnel * 1.05 + smoothstep(0.24, 0.58, creaseSignal) * 0.68);
        vec3 wingCol = mix(cIndigo * 0.46, cRoyal * 0.60, 0.5) * (0.42 + 0.22 * breath)
            + cCyan * (veinRim * 0.58)
            + cMagenta * (veinRim * (0.14 + 0.58 * phase))
            + cWhite * (stSafePow(veinRim, 2.5) * (0.28 + 0.24 * momentum));

        float gain = (0.46 + momentum * 0.22) * energyScale * mix(0.28, 0.64, fpSoft);
        colLin = stSoftKneeClamp(wingCol * gain, 0.56);
        outAlpha = stSaturate(cleanAlpha * (0.11 + 0.38 * veinRim) * (isFirstPerson ? mix(0.18, 0.44, fpSoft) : 0.52));
        hdrSig = (cCyan * (veinRim * 0.62) + cMagenta * (veinRim * phase * 0.72) + cWhite * (stSafePow(veinRim, 2.5) * 0.68)) * gain;
    }

    // ── 态 III：虚无权域蓝图抹除态（刀身覆膜自动消隐护纯黑刀体，双环与奇点球切为极锐瓷白测绘线框） ──
    if (blueprint > 0.004) {
        if (isBladeSheathFilm) {
            outAlpha *= (1.0 - blueprint * 0.94);
        }
        float cadEdge = stSaturate(smoothstep(0.18, 0.52, creaseSignal) + stSafePow(1.0 - ndv, 3.8) * 0.92);
        float cadAa24 = 1.0 - smoothstep(0.030, 0.090, ringAngFw);
        float ringTickCad = isOuterRings ? stSafePow(0.5 + 0.5 * cos((stSafeAtan(vObjPos.y, vObjPos.z) - BladeSpin.y) * 24.0), 8.0) * cadAa24 * 0.65 : 0.0;
        float wire = stSaturate(max(cadEdge, ringTickCad));
        vec3 bpCol = vec3(0.965, 0.982, 1.0) * (wire * 0.78);
        vec3 bpHdr = vec3(0.965, 0.982, 1.0) * (wire * 0.85);
        colLin = mix(colLin, bpCol, blueprint);
        hdrSig = mix(hdrSig, bpHdr, blueprint);
        outAlpha = mix(outAlpha, stSaturate(wire * (isBladeSheathFilm ? 0.05 : 0.62)), blueprint);
    }

    if (hdrPass) {
        float peak = max(hdrSig.r, max(hdrSig.g, hdrSig.b));
        float gate = smoothstep(0.65, 1.05, peak);
        vec3 hdrOut = stSoftKneeClamp(hdrSig * gate * (isFirstPerson ? 0.75 : 0.90), 0.30);
        fragColor = vec4(stSanitize(hdrOut * outAlpha), 1.0);
        return;
    }

    vec3 displayLin = stAgxToneMap(colLin * (isGui ? 0.90 : 0.92));
    if (deferredBodyPass) {
        // 叠加写入 EngineTargets.body（配合 blendFuncSeparate(ONE, ONE, ZERO, ONE) 保住背后 alpha）
        fragColor = vec4(stSanitize(displayLin * outAlpha), 0.0);
        return;
    }
    fragColor = vec4(stLinearToSrgb(stSanitize(displayLin)), outAlpha);
}
