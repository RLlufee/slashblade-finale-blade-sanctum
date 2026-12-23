#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃刀体外观片元着色器（精铸版 · 100% 源自 annihilation_blade.png 冷靛星渊原画）
//   1. 刃部 (vObjPos.x < -42.5)：保留原画漆黑斜带与皇家深空蓝主调，在深邃暗腔内以 64³ Noise3D 呈现
//      切线深度星渊云脉 + POM 刃槽微雕 + 沿原画冰青/洋红交错斜纹的锐利流动脉络 + 极细下缘刃脊；
//   2. 刀镡与刀柄：深冷黑曜拉丝金属基底 + 清晰还原原画深紫青缠柄斜线（绝不泛白成灰塑料）；
//   3. 刀鞘 (mode == 2)：严格守住原画左上深午夜蓝星云底色，细双框与合缝脉冲锐利冷冽、冷银束带明暗扎实；
//   4. 蓝图抹除态 (BladeBlueprint.x -> 1.0)：纯黑墨底占主体，仅留极锐 1.5px 瓷白 CAD 轮廓、折棱与游标刻度。
// =================================================================================================
uniform sampler2D Sampler0; // annihilation_blade.png
uniform sampler2D Sampler1; // 常规 Pass: Overlay | HDR Pass (BladeConfig.w > 0.5): R32F 场景或手部深度
uniform sampler2D Sampler2; // Lightmap
uniform sampler2D Sampler3; // 256x1 Blackbody LUT
uniform sampler2D Sampler4; // 64x64 Blue Noise
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积噪声

uniform mat4 ProjMat;
uniform vec4 ColorModulator;
uniform float StTime;
uniform vec4 BladeConfig;    // x=mode(0=blade, 2=sheath, 3=item_icon), y=pomSteps, z=isGui, w=passMode(0正常/1HDR/2光影延迟本体)
uniform vec4 BladeMeta;      // x=energyScale, y=swingMomentum(0..1), z=hasBlackbodyLut, w=firstPerson(>0.5)
uniform vec4 BladePhase;     // x=liberationPhase(0..1), y=drawWavePos(mode 0)或sheathPulse(mode 2), z=unused, w=hasNoise3D(>0.5)
uniform vec4 BladeSpin;      // x=环相位, y=反旋相位, z=刃脉动连续积分相位, w=刀鞘合缝扫光连续积分相位
uniform vec4 BladeBlueprint; // x=blueprintPhase(0..1), y=scanWaveProgress, z=sheatheSealFlash(0..1), w=unused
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

float evalTerminusFullerDepth(vec2 uv, float along, float isBladeBody, float isSheath) {
    if (isBladeBody > 0.5) {
        float endTaper = smoothstep(0.03, 0.14, along) * (1.0 - smoothstep(0.86, 0.98, along));
        float bladeU = stSaturate((uv.x - 0.815) / 0.155);
        float fullerDist = abs(bladeU - 0.46);
        float outerGroove = (1.0 - smoothstep(0.14, 0.30, fullerDist)) * 0.44;
        float deepAbyss = (1.0 - smoothstep(0.04, 0.16, fullerDist)) * 0.56;
        float notchWave = abs(fract(along * 28.0 + bladeU * 0.8) - 0.5);
        float microNotch = (1.0 - smoothstep(0.04, 0.14, notchWave)) * (1.0 - smoothstep(0.12, 0.32, fullerDist)) * 0.22;
        return stSaturate((outerGroove + deepAbyss + microNotch) * endTaper);
    }
    if (isSheath > 0.5) {
        float sheathU = stSaturate((uv.x - 0.015) / 0.365);
        float center = 1.0 - smoothstep(0.16, 0.44, abs(sheathU - 0.50));
        return stSaturate(center * 0.60);
    }
    return 0.0;
}

vec3 evalTerminusCrystalCavity(
    vec2 baseUv,
    vec3 vTan,
    float pomDepth,
    int sliceCount,
    float jitter,
    float phase,
    float hasNoise3D,
    float time,
    float drawWaveBoost,
    out float outTrans
) {
    vec2 parallaxDir = -(vTan.xy / max(vTan.z, 0.30));
    float invN = 1.0 / float(max(sliceCount, 1));
    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cMagenta = abPhaseMagenta(phase);

    vec3 accum = vec3(0.0);
    float trans = 1.0;

    for (int s = 0; s < 8; s++) {
        if (s >= sliceCount) {
            break;
        }
        float fracDepth = (float(s) + jitter) * invN;
        float depth = mix(0.08, 1.0, fracDepth) * (0.45 + 0.55 * pomDepth);
        vec2 sliceUv = baseUv + parallaxDir * (depth * 0.042);

        vec3 nPos = vec3(
            sliceUv.x * 4.8 + time * 0.025,
            sliceUv.y * 6.2 - time * (0.065 + 0.03 * fracDepth),
            depth * 1.15 + time * 0.022
        );

        vec4 nSample;
        if (hasNoise3D > 0.5) {
            vec4 nA = textureLod(Noise3D, nPos, 0.0);
            vec4 nB = textureLod(Noise3D, nPos * 1.85 + vec3(nA.a * 0.25, -nA.r * 0.20, 0.17), 0.0);
            nSample = vec4(
                nA.r * 0.62 + nB.r * 0.38,
                max(nA.g, nB.g * 0.85),
                nA.b * 0.55 + nB.b * 0.45,
                nA.a * 0.58 + nB.a * 0.42
            );
        } else {
            float f1 = stNoise3(nPos * 5.0);
            float f2 = stNoise3(nPos * 10.5 + vec3(f1 * 1.3, -0.6, 0.5));
            float ridge = stSafePow(1.0 - abs(f2 * 2.0 - 1.0), 2.8);
            nSample = vec4(f1, ridge, f2, abs(f1 - f2) * 1.5);
        }

        // 提高阈值保留 70%+ 深空黑曜暗腔，只在裂脉脊线处透出深蓝/电紫/极细冰青
        float cloud = smoothstep(0.46, 0.88, nSample.r);
        float filament = stSafePow(smoothstep(0.45, 0.96, nSample.g), 2.6);
        float dust = smoothstep(0.42, 0.86, 1.0 - nSample.b) * (0.62 + 0.38 * fracDepth);

        vec3 sliceTint = mix(cRoyal * 0.65, cIndigo * 0.85, smoothstep(0.22, 0.80, fracDepth + nSample.a * 0.22));
        sliceTint = mix(sliceTint, cCyan * 0.85, smoothstep(0.55, 0.94, filament) * 0.48);
        sliceTint += cMagenta * (smoothstep(0.78, 0.97, filament) * (0.10 + 0.52 * phase));

        float layerDensity = (cloud * 0.28 + filament * 0.72) * invN;
        accum += sliceTint * (layerDensity * (0.56 + 0.55 * drawWaveBoost)) * trans;
        trans *= exp(-(dust * 1.05 + cloud * 0.32) * invN * 1.85);
    }

    outTrans = clamp(trans, 0.24, 1.0);
    return max(stSanitize(accum), vec3(0.0));
}

void main() {
    // ── 一致控制流导数预求值（严禁放入动态分支或 discard 之后） ──
    vec3 dPdx = dFdx(vViewPos);
    vec3 dPdy = dFdy(vViewPos);
    vec2 dUvdx = dFdx(texCoord0);
    vec2 dUvdy = dFdy(texCoord0);
    vec3 dNdx = dFdx(vObjNormal);
    vec3 dNdy = dFdy(vObjNormal);
    float creaseSignal = length(dNdx) + length(dNdy);
    float blueJitter = texelFetch(Sampler4, ivec2(gl_FragCoord.xy) & 63, 0).r;
    vec4 rawTex = texture(Sampler0, texCoord0);
    // 用降噪平滑偏移采样计算稳定的结构边（避免把原画布纹噪点放大成蓝图雪花）
    vec3 texR = texture(Sampler0, texCoord0 + vec2(0.0022, 0.0)).rgb;
    vec3 texL = texture(Sampler0, texCoord0 - vec2(0.0022, 0.0)).rgb;
    vec3 texU = texture(Sampler0, texCoord0 + vec2(0.0, 0.0022)).rgb;
    vec3 texD = texture(Sampler0, texCoord0 - vec2(0.0, 0.0022)).rgb;
    float smoothTexEdge = length(texR - texL) + length(texU - texD);

    int mode = int(BladeConfig.x + 0.5);
    int pomSteps = clamp(int(BladeConfig.y + 0.5), 8, 28);
    bool isGui = BladeConfig.z > 0.5;
    bool hdrPass = (BladeConfig.w > 0.5 && BladeConfig.w < 1.5);
    bool deferredBodyPass = (BladeConfig.w > 1.5);
    float energyScale = max(BladeMeta.x, 0.1);
    float momentum = stSaturate(BladeMeta.y);
    bool isFirstPerson = BladeMeta.w > 0.5;

    float phase = stSaturate(BladePhase.x);
    float drawOrSheath = BladePhase.y;
    float hasNoise3D = BladePhase.w;
    float blueprint = stSaturate(BladeBlueprint.x);
    float sealFlash = stSaturate(BladeBlueprint.z);

    float cleanAlpha = smoothstep(0.02, 0.08, rawTex.a) * vertexColor.a * ColorModulator.a;
    if (cleanAlpha <= 0.004) {
        discard;
    }

    // ── HDR 补绘 / 光影延迟本体 Pass 像素级深度遮挡检验 ──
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
            if (vViewDist > sceneLinear + 0.045) {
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
    float fresnel = stSafePow(1.0 - ndv, 3.8);

    // 切线空间正交基
    vec3 dp2perp = cross(dPdy, N);
    vec3 dp1perp = cross(N, dPdx);
    vec3 Traw = dp2perp * dUvdx.x + dp1perp * dUvdy.x;
    vec3 Braw = dp2perp * dUvdx.y + dp1perp * dUvdy.y;
    float invMax = inversesqrt(max(max(dot(Traw, Traw), dot(Braw, Braw)), 1.0e-8));
    vec3 T = Traw * invMax;
    vec3 B = Braw * invMax;
    if (dot(T, T) < 0.25 || dot(B, B) < 0.25) {
        stSafeOrthoBasis(N, T, B);
    }

    vec3 baseLin = stSaturate3(stSrgbToLinear(rawTex.rgb * vertexColor.rgb * ColorModulator.rgb));
    float luma = stLuma(baseLin);

    // ── 原画特征色彩掩码精准提取（高选择性，只抓真正高饱和青/洋红斜脉，绝不误抓灰底） ──
    float cyanRaw = baseLin.g * 0.90 + baseLin.b * 0.42 - baseLin.r * 1.65;
    float cyanTrace = smoothstep(0.08, 0.42, cyanRaw);
    float magRaw = baseLin.r * 1.35 + baseLin.b * 0.34 - baseLin.g * 2.05;
    float magentaTrace = smoothstep(0.08, 0.40, magRaw);
    float darkBandMask = 1.0 - smoothstep(0.012, 0.085, luma);
    float brightSilverBand = smoothstep(0.28, 0.72, luma) * (1.0 - max(cyanTrace, magentaTrace));

    // ── OBJ 局部 3D 坐标精准分区（实测：刃 X<-42.5, 镡 X∈[-42.5,-35], 柄 X>-35） ──
    bool isBladeBody = (mode == 0) && (vObjPos.x < -42.5);
    bool isSheath = (mode == 2);
    bool isItemIcon = (mode == 3);
    float alongBlade = stSaturate((-42.5 - vObjPos.x) / 249.2);
    float alongSheath = stSaturate((-37.0 - vObjPos.x) / 266.4);

    vec3 cAbyss = abPhaseAbyss(phase);
    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cMagenta = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);

    // ── POM 刃槽 / 鞘槽深度步进 ──
    vec3 vTan = normalize(vec3(dot(V, T), dot(V, B), max(abs(dot(V, N)), 0.18)));
    vec2 pomUv = texCoord0;
    float pomDepthReached = 0.0;
    float pomWallHit = 0.0;
    float pomEdgeAO = 1.0;

    if ((isBladeBody || isSheath) && blueprint < 0.98) {
        float pomScale = isGui ? 0.010 : (isSheath ? 0.014 : 0.024);
        vec2 dUv = (vTan.xy / max(vTan.z, 0.24)) * (pomScale / float(pomSteps));
        float curLayer = 0.0;
        float invSteps = 1.0 / float(pomSteps);
        vec2 curUv = texCoord0;
        float bFlag = isBladeBody ? 1.0 : 0.0;
        float sFlag = isSheath ? 1.0 : 0.0;
        float curH = evalTerminusFullerDepth(curUv, alongBlade, bFlag, sFlag);
        bool hitWall = false;
        for (int i = 0; i < 28; i++) {
            if (i >= pomSteps) {
                break;
            }
            if (curLayer >= curH) {
                hitWall = (i > 0);
                break;
            }
            curUv -= dUv;
            curLayer += invSteps;
            curH = evalTerminusFullerDepth(curUv, alongBlade, bFlag, sFlag);
        }
        pomUv = curUv;
        pomDepthReached = stSaturate(hitWall ? curLayer : curH);
        if (hitWall) {
            float hL = evalTerminusFullerDepth(pomUv - vec2(0.002, 0.0), alongBlade, bFlag, sFlag);
            float hR = evalTerminusFullerDepth(pomUv + vec2(0.002, 0.0), alongBlade, bFlag, sFlag);
            float hD = evalTerminusFullerDepth(pomUv - vec2(0.0, 0.002), alongBlade, bFlag, sFlag);
            float hU = evalTerminusFullerDepth(pomUv + vec2(0.0, 0.002), alongBlade, bFlag, sFlag);
            pomWallHit = smoothstep(0.02, 0.20, length(vec2(hR - hL, hU - hD)));
            pomEdgeAO = mix(1.0, 0.62, pomDepthReached * (1.0 - pomWallHit * 0.65));
        }
    }

    // ── Ward 各向异性深蓝黑曜拉丝金属基底（压低泛白漫反射，突出冷峻黑曜金属与锐利拉丝高光） ──
    vec3 thinFilm = stThinFilmIridescence6Band(ndv, 390.0 + 80.0 * sin(vObjPos.x * 0.05 + StTime * 0.6), 1.48);
    vec3 lightDir = normalize(vec3(0.32, 0.78, 0.54));
    vec3 darkMetalAlbedo = mix(cAbyss * 2.4 + cRoyal * 0.14, baseLin * vec3(0.32, 0.36, 0.52), 0.58);
    vec3 metalLin = abAnisoBrushedMetal(N, V, T, lightDir, darkMetalAlbedo, mix(cSilver, thinFilm, 0.45) * 0.52, 0.14, 0.38, 0.68);
    metalLin *= mix(vec3(0.45, 0.50, 0.68), vec3(0.95, 0.97, 1.00), vLight);

    // 拔刀空间切割点亮波（刀根 -> 刀尖）与纳刀合缝冷白脉冲
    float drawWaveBand = (isBladeBody && drawOrSheath >= 0.0)
        ? exp(-pow((alongBlade - drawOrSheath) / 0.075, 2.0)) * (1.0 - smoothstep(1.16, 1.35, drawOrSheath))
        : 0.0;
    float sheathPulse = isSheath ? stSaturate(drawOrSheath) : 0.0;

    vec3 colorLin = metalLin;
    vec3 hdrCandidate = vec3(0.0);

    if (isBladeBody) {
        // 1. 深渊暗腔（暗黑曜石底为主体 + 克制体积星渊裂云，坚决不把原画斜纹洗白！）
        int volSlices = isGui ? 4 : (pomSteps >= 24 ? 6 : 5);
        float volTrans = 1.0;
        vec3 volNebula = evalTerminusCrystalCavity(
            pomUv, vTan, pomDepthReached, volSlices, blueJitter,
            phase, hasNoise3D, StTime, drawWaveBand, volTrans
        );

        // 2. 忠实强化原画青/洋红交错斜脉与漆黑斜带反差：平滑流动不跳闪（避免 6 次方尖峰越过 Bloom 门控频闪）
        float pulseWave = 0.72 + 0.28 * (0.5 + 0.5 * sin(alongBlade * 10.0 - BladeSpin.z));
        float veinZone = 1.0 - darkBandMask * 0.85;
        vec3 cyanVein = cCyan * (cyanTrace * (0.52 + 0.26 * pulseWave + momentum * 0.42 + phase * 0.25));
        vec3 magentaVein = cMagenta * (magentaTrace * (0.42 + 0.22 * (1.0 - pulseWave) + phase * 1.10 + momentum * 0.36));

        // 3. 沿刃下缘极细 1.5px 冰青→恒星白单侧锋脊（常态稳定泛辉，挥斩顺滑增强）
        float bladeU = stSaturate((texCoord0.x - 0.815) / 0.155);
        float razorSpine = exp(-pow((bladeU - 0.92) / 0.028, 2.0)) * smoothstep(0.02, 0.12, alongBlade);
        float tipFocus = smoothstep(0.86, 0.99, alongBlade);
        vec3 spineEmit = mix(cCyan, cWhite, 0.38 + 0.42 * tipFocus) * (razorSpine * (0.72 + 0.18 * pulseWave + momentum * 0.62));

        // 4. 拔刀切割点亮波 + POM 阶梯冷银微倒角
        vec3 drawEmit = mix(cCyan, cWhite, 0.42) * (drawWaveBand * 1.35)
            + cMagenta * (drawWaveBand * phase * 0.65);
        vec3 bevelCol = mix(cSilver, cCyan, 0.45) * (pomWallHit * (0.18 + fresnel * 0.24));

        // 核心配色平衡：暗黑斜带真正沉进极夜黑曜，皇家蓝/电光紫晶体泛幽深宝光，青/洋红细脉清晰锐利
        vec3 origTextureCarry = baseLin * mix(0.46, 0.14, darkBandMask);
        vec3 cavity = (cAbyss + origTextureCarry + volNebula * (0.48 * veinZone) + bevelCol) * pomEdgeAO;
        colorLin = cavity + cyanVein + magentaVein + spineEmit + drawEmit;
        colorLin += mix(cIndigo, cCyan, 0.45) * (fresnel * (0.20 + momentum * 0.28 + phase * 0.22));
        // 解放态赋予刀身中脊一道电光紫/洋红临界微脉（拉开与常态的视觉张力）
        colorLin += cMagenta * (fresnel * phase * 0.38);

        // 仅高能斜脉波峰、极细刃脊与拔刀波进 >0.65 HDR Bloom 队列
        hdrCandidate = cyanVein * 0.85 + magentaVein * (0.75 + 0.55 * phase) + spineEmit * 1.25 + drawEmit * 1.35;
    } else if (isSheath) {
        // 刀鞘：100% 尊重左上极深午夜宝蓝星云柱 + 锐利冰青细双框 + 金属冷银束带（杜绝整根泛白！）
        int volSlices = isGui ? 3 : 5;
        float volTrans = 1.0;
        vec3 sheathNebula = evalTerminusCrystalCavity(
            pomUv, vTan, pomDepthReached, volSlices, blueJitter,
            phase, hasNoise3D, StTime * 0.55, sheathPulse, volTrans
        );
        float isSilverStrap = smoothstep(0.32, 0.68, luma) * (1.0 - smoothstep(0.12, 0.35, cyanTrace));
        float frameMask = smoothstep(0.28, 0.78, cyanTrace + magentaTrace * 0.65);
        float sweepBand = exp(-pow((alongSheath - fract(BladeSpin.w * 0.16)) / 0.11, 2.0));
        float sealWave = exp(-pow((alongSheath - (1.0 - sheathPulse)) / 0.09, 2.0)) * sheathPulse;

        // 深午夜宝蓝星云底（压暗 50% 露出原画深邃宇宙表现）
        vec3 nebulaLayer = (cAbyss * 1.2 + baseLin * vec3(0.42, 0.46, 0.64) + sheathNebula * 0.34) * pomEdgeAO;
        vec3 strapMetal = abAnisoBrushedMetal(N, V, T, lightDir, baseLin * vec3(0.30, 0.36, 0.52), cSilver * 0.72, 0.12, 0.34, 0.82);

        vec3 frameEmit = cCyan * (cyanTrace * (0.48 + 0.55 * sweepBand + 1.05 * sheathPulse))
            + cIndigo * (magentaTrace * (0.38 + 0.55 * phase))
            + cWhite * ((sealWave * 0.95 + sealFlash * 0.65) * (0.28 + 0.92 * frameMask));

        colorLin = mix(nebulaLayer, strapMetal, isSilverStrap) + frameEmit;
        colorLin += mix(cCyan, cSilver, 0.5) * (fresnel * 0.16);

        hdrCandidate = frameEmit * 1.05;
    } else if (isItemIcon) {
        // GUI 菱形破碎星核徽章 + 交叉刀鞘：忠实原画深蓝破碎星球对比度
        float diagSweep = stSafePow(0.5 + 0.5 * sin((texCoord0.x + texCoord0.y) * 9.0 - StTime * 2.4), 6.0);
        vec3 iconBase = baseLin * (0.84 + 0.16 * (1.0 - darkBandMask));
        vec3 iconAccent = cCyan * (cyanTrace * (0.45 + 0.55 * diagSweep))
            + cMagenta * (magentaTrace * (0.38 + 0.62 * phase))
            + cSilver * (diagSweep * luma * 0.18);
        colorLin = iconBase + iconAccent;
        hdrCandidate = iconAccent * 0.85;
    } else {
        // 刀镡与电光靛紫缠柄：冷靛深蓝紫黑曜织带（消除偏粉红感，与刀身冷靛 100% 统一）+ 刀镡拉丝金属
        vec3 deepHiltBase = baseLin * vec3(0.13, 0.18, 0.44) * (0.65 + 0.35 * (1.0 - brightSilverBand * 0.45));
        vec3 hiltMetal = abAnisoBrushedMetal(N, V, T, lightDir, deepHiltBase, mix(cIndigo, cSilver, 0.58) * 0.46, 0.16, 0.42, 0.62);
        vec3 hiltAccent = cCyan * (cyanTrace * (0.52 + 0.45 * momentum))
            + cIndigo * (magentaTrace * (0.48 + 0.35 * phase) + fresnel * 0.24)
            + cMagenta * (magentaTrace * (0.14 + 0.68 * phase));
        colorLin = hiltMetal + hiltAccent + cSilver * (fresnel * 0.14);
        hdrCandidate = hiltAccent * 0.85;
    }

    // ── 态 III：虚无权域蓝图抹除态（100% 纯黑墨底 × 极锐洁净瓷白 CAD 拓扑线稿，零灰底零噪点） ──
    if (blueprint > 0.004) {
        float geoLine = smoothstep(0.22, 0.55, creaseSignal);
        float cleanTexLine = smoothstep(0.52, 0.94, smoothTexEdge) * (isItemIcon ? 0.82 : 0.36);
        float rimLine = stSafePow(1.0 - ndv, 6.2);
        float cadGrid = 0.0;
        if (isBladeBody) {
            float bladeU = stSaturate((texCoord0.x - 0.815) / 0.155);
            float spineCad = exp(-pow((bladeU - 0.92) / 0.022, 2.0));
            float fullerCad = exp(-pow((bladeU - 0.46) / 0.018, 2.0)) * 0.48;
            float tickA = (1.0 - smoothstep(0.012, 0.042, abs(fract(alongBlade * 24.0) - 0.5))) * 0.38;
            cadGrid = max(max(spineCad, fullerCad), tickA);
        } else if (isSheath) {
            float tickS = (1.0 - smoothstep(0.012, 0.042, abs(fract(alongSheath * 18.0) - 0.5))) * 0.35;
            cadGrid = max(tickS, cleanTexLine * 0.65);
        } else if (isItemIcon) {
            float frameOutline = smoothstep(0.38, 0.78, smoothTexEdge);
            cadGrid = frameOutline * 0.85;
        }
        float majorLine = stSaturate(max(geoLine, max(rimLine * 1.15, cadGrid)) + drawWaveBand * 0.85);
        float minorLine = stSaturate(cleanTexLine * 0.26);
        vec3 bpCol = abConvertToBlueprintCad(majorLine * 0.88, minorLine, 0.0);
        vec3 bpHdr = vec3(0.965, 0.982, 1.0) * (majorLine * 0.95 + drawWaveBand * 1.25);
        colorLin = mix(colorLin, bpCol, blueprint);
        hdrCandidate = mix(hdrCandidate, bpHdr, blueprint);
    }

    // ── HDR 泛光输出（3D 世界 hdrGeo / 第一人称 HandPostPass）：严格 >0.65 高能阈值门控 ──
    if (hdrPass) {
        float peak = max(hdrCandidate.r, max(hdrCandidate.g, hdrCandidate.b));
        float gate = smoothstep(0.65, 1.05, peak);
        vec3 hdrOut = stSoftKneeClamp(hdrCandidate * gate * energyScale, 0.22);
        fragColor = vec4(stSanitize(hdrOut * cleanAlpha), 1.0);
        return;
    }

    // ── 主通道输出：精准线性 HDR -> AgX -> sRGB（延迟本体通道直出预乘线性 RGBA16F 至 targets.body，绝不二次 AgX） ──
    vec3 displayLin = stAgxToneMap(stSoftKneeClamp(colorLin * energyScale * (isGui ? 1.02 : 0.96), 0.16));
    if (deferredBodyPass) {
        fragColor = vec4(stSanitize(displayLin * cleanAlpha), cleanAlpha);
        return;
    }
    fragColor = vec4(stLinearToSrgb(stSanitize(displayLin)), cleanAlpha);
}
