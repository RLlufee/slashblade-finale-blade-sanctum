#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 blade_luminous 4 子件立体精雕着色器（Step T2.1 精铸版 · 零爆白 × 精密仪器质感）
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
uniform vec4 BladeConfig;    // x=mode(1), y=pomSteps, z=isGui, w=hdrPass
uniform vec4 BladeMeta;      // x=energyScale, y=swingMomentum(0..1), z=hasBlackbodyLut, w=firstPerson(>0.5)
uniform vec4 BladePhase;     // x=liberationPhase(0..1), y=drawWavePos, z=guardHideInFp(>0.5), w=hasNoise3D(>0.5)
uniform vec4 BladeSpin;      // x=环外轨连续相位, y=环反旋刻度连续相位, z=刃脉动相位, w=核球经纬相位
uniform vec4 BladeBlueprint; // x=blueprintPhase(0..1), y=scanWaveProgress, z=sheatheSealFlash, w=unused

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
    // ── 一致控制流导数预求值（严禁放在分支或 discard 之后） ──
    float creaseSignal = length(dFdx(vObjNormal)) + length(dFdy(vObjNormal));
    vec4 rawTex = texture(Sampler0, texCoord0);

    bool isGui = BladeConfig.z > 0.5;
    bool hdrPass = BladeConfig.w > 0.5;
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

    // HDR Pass 深度自遮挡
    if (hdrPass) {
        ivec2 dim = textureSize(Sampler1, 0);
        ivec2 px = clamp(ivec2(gl_FragCoord.xy), ivec2(0), dim - ivec2(1));
        float sceneDepth = texelFetch(Sampler1, px, 0).r;
        if (isFirstPerson) {
            if (gl_FragCoord.z > sceneDepth + 0.00038) {
                discard;
            }
        } else if (sceneDepth < 0.9999) {
            float ndc = sceneDepth * 2.0 - 1.0;
            float sceneLinear = ProjMat[3][2] / (ndc + ProjMat[2][2]);
            if (vViewDist > sceneLinear + 0.14) {
                discard;
            }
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
    float baseLuma = stLuma(baseLin);

    float radialYZ = length(vObjPos.yz);
    bool isOuterRings = !isGui && (radialYZ > 20.0);
    bool isBladeSheathFilm = !isGui && !isOuterRings && (vObjPos.x < -50.0);
    bool isOrbCluster = !isGui && !isOuterRings && (vObjPos.x > -25.0);
    bool isGuardPart = isOuterRings || (!isBladeSheathFilm && !isGui);

    // 第一人称护手 HIDDEN 护眼开关：彻底隐藏巨大双光环、三瓣与核球，保留刃部清透覆膜
    if (isFirstPerson && guardHideInFp && isGuardPart) {
        discard;
    }

    // 第一人称近距动态柔化因子（越贴近镜头越清透纤细，绝不挡刀身与准星）
    float fpSoft = isFirstPerson ? smoothstep(0.18, 0.56, vViewDist) : 1.0;

    vec3 colLin = vec3(0.0);
    vec3 hdrSig = vec3(0.0);
    float outAlpha = cleanAlpha;

    if (isOuterRings) {
        // ── 子件 1：护手双正交立体大光环（深电光蓝紫半透水晶底 + 极锐纤细 72/12 铂银刻度） ──
        float ringAng = stSafeAtan(vObjPos.y, vObjPos.z);
        float spinA = ringAng + BladeSpin.x;
        float spinB = ringAng - BladeSpin.y;
        float axialPos = (vObjPos.x + 38.0) * 0.045;

        vec3 nCoord = vec3(cos(spinA) * 1.4, sin(spinA) * 1.4, axialPos + StTime * 0.06);
        float nVal = (hasNoise3D > 0.5)
            ? textureLod(Noise3D, nCoord * 0.35 + vec3(0.5), 0.0).g
            : stNoise3(nCoord * 2.4);
        float crystalVeins = stSafePow(smoothstep(0.45, 0.92, nVal), 2.2);

        // 极锐精密分度线（避免宽白块糊环）
        float ticks72 = smoothstep(0.92, 0.992, cos(spinB * 72.0));
        float ticks12 = smoothstep(0.975, 0.999, cos(spinB * 12.0));
        float nodes6 = stSafePow(0.5 + 0.5 * cos(spinA * 6.0), 48.0);
        float sweepWave = stSafePow(0.5 + 0.5 * cos(ringAng - StTime * 2.4), 11.0);

        vec3 bodyTint = mix(cRoyal * 0.30, cIndigo * 0.52, crystalVeins) * (0.28 + 0.58 * fresnel);
        vec3 scaleTint = cSilver * (ticks72 * 0.24 + ticks12 * 0.72)
            + cCyan * (fresnel * 0.44 + sweepWave * 0.62)
            + cMagenta * (nodes6 * (0.35 + 1.10 * phase) + sweepWave * phase * 0.55)
            + cWhite * (nodes6 * 0.85);

        float gain = (0.58 + momentum * 0.25) * energyScale * mix(0.32, 0.78, fpSoft);
        colLin = stSoftKneeClamp((bodyTint + scaleTint) * gain, 0.52);
        // 加法渲染严格压低基础 Alpha，仅高光棱边、刻度与极光游标清晰浮现
        outAlpha = stSaturate((0.14 + 0.26 * fresnel + 0.32 * max(ticks12, max(nodes6, sweepWave * 0.75)))
            * (isFirstPerson ? mix(0.18, 0.48, fpSoft) : 0.64));

        hdrSig = (cSilver * (ticks12 * 0.85) + cCyan * (sweepWave * 0.88) + cMagenta * (nodes6 * (0.40 + 1.15 * phase)) + cWhite * (nodes6 * 1.25)) * gain;
    } else if (isBladeSheathFilm) {
        // ── 子件 4：沿刃极清透宝蓝空间薄纱（常态绝不洗白原画斜纹，拔刀波/挥斩瞬间锋锐燃起！） ──
        float along = stSaturate((-50.0 - vObjPos.x) / 244.5);
        float drawBand = (drawWavePos >= 0.0)
            ? exp(-pow((along - drawWavePos) / 0.085, 2.0)) * (1.0 - smoothstep(1.16, 1.35, drawWavePos))
            : 0.0;
        float flowA = stSafePow(0.5 + 0.5 * sin(along * 16.0 - BladeSpin.z), 7.0);
        float flowB = stSafePow(0.5 + 0.5 * sin(along * 32.0 + StTime * 6.8), 9.0);

        vec3 sheathTint = mix(cRoyal * 0.55, cCyan * 0.85, 0.30 + 0.50 * flowA)
            + cMagenta * (flowB * (0.12 + 0.62 * phase))
            + cWhite * (drawBand * 1.15 + flowB * momentum * 0.42);

        float activeDrive = 0.14 + 0.32 * momentum + 0.24 * phase + 0.92 * drawBand;
        colLin = stSoftKneeClamp(sheathTint * activeDrive * energyScale, 0.48);
        // 关键：仅在掠射边、拔刀波与高速挥斩时显形，常态几乎完全透明保护底层刀纹！
        outAlpha = stSaturate(cleanAlpha * (0.04 + 0.14 * fresnel + 0.16 * flowA * momentum + 0.48 * drawBand));
        hdrSig = (cCyan * (flowA * momentum * 0.85 + drawBand * 1.15) + cWhite * (drawBand * 1.25) + cMagenta * (flowB * phase * 0.85)) * energyScale;
    } else if (isOrbCluster) {
        // ── 子件 3：柄侧悬浮微缩深渊奇点核球（核心压黑，仅外缘爱因斯坦环 + 1px 旋转经纬线发光！） ──
        vec3 localDir = normalize(vObjPos - vec3(-10.2, 1.8, 0.0) + vec3(1.0e-5));
        float lon = stSafeAtan(localDir.z, localDir.x) + BladeSpin.w;
        float lat = asin(clamp(localDir.y, -1.0, 1.0));
        float gridLine = max(
            smoothstep(0.972, 0.998, abs(cos(lon * 6.0))),
            smoothstep(0.975, 0.999, abs(cos(lat * 6.0)))
        );
        float einsteinRim = stSafePow(1.0 - ndv, 3.6);
        float eqRing = exp(-pow(abs(lat) / 0.10, 2.0));
        vec3 irid = stThinFilmIridescence6Band(ndv, 410.0 + 70.0 * sin(lon * 2.0), 1.50);

        vec3 orbCol = (cIndigo * 0.38 + irid * 0.22) * einsteinRim
            + cCyan * (einsteinRim * 0.52 + gridLine * 0.30 + eqRing * 0.26)
            + cMagenta * ((einsteinRim + eqRing) * (0.12 + 0.58 * phase))
            + cWhite * (einsteinRim * eqRing * 0.55);

        float gain = (0.42 + momentum * 0.18) * energyScale * mix(0.32, 0.64, fpSoft);
        colLin = stSoftKneeClamp(orbCol * gain, 0.68);
        // 球心透明、仅爱因斯坦光圈与 1px 极细经纬线在加法 Pass 勾勒微缩黑洞奇点球，彻底杜绝爆白
        outAlpha = stSaturate(cleanAlpha * (einsteinRim * 0.44 + gridLine * 0.22 + eqRing * 0.18) * mix(0.24, 0.58, fpSoft));
        hdrSig = (cCyan * (einsteinRim * 0.72 + eqRing * 0.48) + cMagenta * (eqRing * phase * 0.78) + cWhite * (einsteinRim * eqRing * 0.92)) * gain;
    } else {
        // ── 子件 2：护手中心三瓣星渊能翼（压去白团，转为半透深电光靛紫薄晶 + 极锐冰青锋脉） ──
        float petalAng = stSafeAtan(vObjPos.y, vObjPos.z);
        float breath = 0.76 + 0.24 * sin(petalAng * 3.0 - StTime * 3.2);
        float veinRim = stSaturate(fresnel * 1.15 + smoothstep(0.22, 0.56, creaseSignal));
        vec3 wingCol = mix(cIndigo * 0.48, cRoyal * 0.62, 0.5) * (0.40 + 0.35 * breath)
            + cCyan * (veinRim * 0.72)
            + cMagenta * (veinRim * (0.18 + 0.68 * phase))
            + cWhite * (stSafePow(veinRim, 2.5) * (0.45 + 0.35 * momentum));

        float gain = (0.52 + momentum * 0.28) * energyScale * mix(0.30, 0.72, fpSoft);
        colLin = stSoftKneeClamp(wingCol * gain, 0.52);
        outAlpha = stSaturate(cleanAlpha * (0.14 + 0.46 * veinRim) * (isFirstPerson ? mix(0.20, 0.50, fpSoft) : 0.62));
        hdrSig = (cCyan * (veinRim * 0.82) + cMagenta * (veinRim * phase * 0.85) + cWhite * (stSafePow(veinRim, 2.5) * 0.95)) * gain;
    }

    // ── 态 III：虚无权域蓝图抹除态（刀身覆膜自动消隐护纯黑刀体，双环与奇点球切为极锐瓷白测绘线框） ──
    if (blueprint > 0.004) {
        if (isBladeSheathFilm) {
            outAlpha *= (1.0 - blueprint * 0.94);
        }
        float cadEdge = stSaturate(smoothstep(0.18, 0.52, creaseSignal) + stSafePow(1.0 - ndv, 3.8) * 0.92);
        float ringTickCad = isOuterRings ? smoothstep(0.95, 0.996, cos((stSafeAtan(vObjPos.y, vObjPos.z) - BladeSpin.y) * 24.0)) * 0.65 : 0.0;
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
    fragColor = vec4(stLinearToSrgb(stSanitize(displayLin)), outAlpha);
}
