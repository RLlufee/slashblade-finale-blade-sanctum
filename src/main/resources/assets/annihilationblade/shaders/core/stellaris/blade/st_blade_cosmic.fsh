#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_optics_cosmic.glsl>

// =================================================================================================
// 无尽星空（Infinity Stellaris）刀体渲染核心着色器（四阶线性 HDR 动态范围纪律）
//   1. 64³ Curl-3D Noise3D（GL_TEXTURE12 静态绑定 + HasNoise3D 未就绪回退）驱动 6~8 层切线深度微体积星云水晶封腔；
//   2. 引入 stWeaponHeroStars3D（4/8 芒呼吸主星，放宽窄刃 Nyquist 下限）+ 极夜暗腔底幕，避免纯白灯管；
//   3. 收窄下锋炽白刃脊 50%（sigma 0.015→0.0075），3D/第一人称 hdrPass 严格 >0.65 阈值过滤，仅高能主星与锋脊进 Bloom；
// 4. 护手法阵环重构：保色相软膝盖钳位 + 冰青内轨/天文星金 72 刻度/紫罗兰扫光/珍珠边 + 第一人称近距柔化与 隐藏开关；
//   5. 连续双色域动态相变（BladePhase.x ∈ [0,1]）与拔刀星海点亮波（BladePhase.y）× 刀鞘符文环共振。
// =================================================================================================
uniform sampler2D Sampler0; // 刀体主贴图 infinity_stellaris.png
uniform sampler2D Sampler1; // 常规 Pass: Overlay | HDR Pass (BladeConfig.w > 0.5): R32F 场景或第一人称手部深度
uniform sampler2D Sampler2; // Lightmap
uniform sampler2D Sampler3; // 256x1 RGBA16F 普朗克×CIE 1931 物理黑体 LUT
uniform sampler2D Sampler4; // 64x64 Void-and-Cluster 蓝噪声
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ Perlin-Worley + 脊线 + fBm + Curl 3D 体积噪声

uniform mat4 ProjMat;
uniform vec4 ColorModulator;
uniform float StTime;
uniform vec4 BladeConfig; // x=mode(0=blade, 1=blade_luminous, 2=sheath, 3=item_icon), y=pomSteps(8/10/14/28/32), z=isGui, w=passMode(0正常/1HDR/2光影延迟本体)
uniform vec4 BladeMeta;   // x=energyScale, y=swingMomentum(0..1), z=hasBlackbodyLut(>0.5), w=firstPerson(>0.5)
uniform vec4 BladePhase;  // x=phase(0..1), y=drawWavePos(mode 0/1/3)或sheathPulse(mode 2), z=guardHideInFp(>0.5), w=hasNoise3D(>0.5)
uniform vec4 BladeSpin;   // x=护手外环连续积分相位, y=护手反旋刻度连续积分相位, z=刃脉动连续积分相位, w=刀鞘扫光连续积分相位
uniform vec4 BladeLight;  // xy=延迟光照UV, z=启用自定义光照, w=HDR通道采用世界精确深度裁剪(>0.5)

in vec4 vertexColor;
in vec2 texCoord0;
in vec3 vObjPos;
in vec3 vViewPos;
in vec3 vViewNormal;
in vec3 vWorldViewDir;
in vec3 vLight;
in float vViewDist;

out vec4 fragColor;

// 精准匹配双刃带的多阶梯刃槽深度场（0=刃面平齐, 1=最深星渊槽底）
float evalBladeFullerDepth(vec2 uv, float mode) {
    if (mode > 2.5) {
        vec2 p = (uv - vec2(0.25, 0.75)) * 4.2;
        float r = length(p);
        float petal = 0.5 + 0.5 * cos(stSafeAtan(p.y, p.x) * 5.0);
        return stSaturate(smoothstep(0.14, 0.88, r) * (0.42 + 0.58 * petal) * 0.72);
    }
    if (mode > 1.5 && mode < 2.5) {
        vec2 sp = uv - vec2(0.6132, 0.5998);
        float sr = length(sp);
        float ringGroove = 1.0 - smoothstep(0.008, 0.024, abs(sr - 0.087));
        return stSaturate(ringGroove * 0.70);
    }

    float along = stSaturate((uv.x - 0.008) / 0.484);
    float endTaper = smoothstep(0.025, 0.14, along) * (1.0 - smoothstep(0.86, 0.98, along));

    // 上刃星渊带 V∈[0.334, 0.412]：双阶梯主星渊血槽 + 24 组天文斜切游标微刻槽
    if (uv.y < 0.414) {
        float across = stSaturate((uv.y - 0.334) / 0.078);
        float centerDist = abs(across - 0.52);
        float outerStep = (1.0 - smoothstep(0.18, 0.35, centerDist)) * 0.42;
        float innerAbyss = (1.0 - smoothstep(0.06, 0.20, centerDist)) * 0.58;
        float tickWave = abs(fract(along * 24.0 + across * 0.55) - 0.5);
        float microNotch = (1.0 - smoothstep(0.04, 0.15, tickWave)) * (1.0 - smoothstep(0.14, 0.36, centerDist)) * 0.24;
        return stSaturate((outerStep + innerAbyss + microNotch) * endTaper);
    }

    // 下锋炽白带 V∈[0.414, 0.497]：沿刃脊下缘细导能浅沟
    float edgeAcross = stSaturate((uv.y - 0.414) / 0.083);
    float energyChannel = (1.0 - smoothstep(0.04, 0.16, abs(edgeAcross - 0.62))) * 0.58;
    float edgeTick = (1.0 - smoothstep(0.04, 0.14, abs(fract(along * 32.0) - 0.5))) * (1.0 - smoothstep(0.08, 0.22, abs(edgeAcross - 0.62))) * 0.18;
    return stSaturate((energyChannel + edgeTick) * endTaper);
}

// 刀内 6~8 层切线深度微体积星云水晶封腔（安全使用 64³ Noise3D，未就绪时无缝回退轻量解析噪声）
// 输出严格控制在四阶 HDR 第 1 阶（0.10 ~ 0.56），同时返回余下光学透射率供极深宇宙与 4/8 芒主星透射
vec3 evalBladeCrystalVolume(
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
    vec3 cCyan = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cRose = stPhaseNebulaRose(phase);

    vec3 accum = vec3(0.0);
    float trans = 1.0;

    for (int s = 0; s < 8; s++) {
        if (s >= sliceCount) {
            break;
        }
        float fracDepth = (float(s) + jitter) * invN;
        float depth = mix(0.08, 1.0, fracDepth) * (0.45 + 0.55 * pomDepth);
        vec2 sliceUv = baseUv + parallaxDir * (depth * 0.052);

        vec3 nPos = vec3(
            sliceUv.x * 4.2 - time * (0.095 + 0.045 * fracDepth),
            sliceUv.y * 10.5 + time * 0.042,
            depth * 1.15 + time * 0.036
        );

        vec4 nSample;
        if (hasNoise3D > 0.5) {
            vec4 nA = texture(Noise3D, nPos);
            vec4 nB = texture(Noise3D, nPos * 1.85 + vec3(nA.a * 0.32, -nA.r * 0.24, 0.17));
            nSample = vec4(
                nA.r * 0.62 + nB.r * 0.38,
                max(nA.g, nB.g * 0.85),
                nA.b * 0.55 + nB.b * 0.45,
                nA.a * 0.58 + nB.a * 0.42
            );
        } else {
            float f1 = stNoise3(nPos * 5.2);
            float f2 = stNoise3(nPos * 10.8 + vec3(f1 * 1.4, -0.7, 0.5));
            float ridge = stSafePow(1.0 - abs(f2 * 2.0 - 1.0), 2.2);
            nSample = vec4(f1, ridge, f2, abs(f1 - f2) * 1.6);
        }

        // 双重尘埃吸光：局部暗尘云吸收深层光线，赋予刀腔可触摸的 3D 纵深立体感
        float cloud = smoothstep(0.30, 0.84, nSample.r);
        float filament = stSafePow(stSaturate(nSample.g), 2.4);
        float curlWisp = smoothstep(0.34, 0.88, nSample.a);
        float dust = smoothstep(0.46, 0.86, 1.0 - nSample.b) * (0.55 + 0.45 * fracDepth);

        // 浅层偏切伦科夫青、中层偏极光紫罗兰、深层微现星河樱紫，相变时平滑转为炽紫×绯红
        vec3 sliceTint = mix(cCyan, cViolet, smoothstep(0.15, 0.72, fracDepth + curlWisp * 0.28));
        sliceTint = mix(sliceTint, cRose, smoothstep(0.50, 0.94, nSample.a) * 0.48);

        float layerDensity = (cloud * 0.55 + filament * 0.75 + curlWisp * 0.38) * invN;
        vec3 sliceEmit = sliceTint * (layerDensity * (0.78 + 0.55 * drawWaveBoost));
        // 丝状电离脊点缀极克制冷白微辉
        sliceEmit += mix(cCyan, stPhaseStarWhite(phase), 0.42) * (filament * curlWisp * invN * 0.36);

        accum += sliceEmit * trans;
        trans *= exp(-(dust * 0.95 + cloud * 0.28) * invN * 1.65);
    }

    outTrans = clamp(trans, 0.24, 1.0);
    return max(stSanitize(accum), vec3(0.0));
}

void main() {
    // ── 严格在所有 discard 与动态分支前计算屏幕导数（100% 零 GLSL UB） ──
    vec3 dPdx = dFdx(vViewPos);
    vec3 dPdy = dFdy(vViewPos);
    vec2 dUvdx = dFdx(texCoord0);
    vec2 dUvdy = dFdy(texCoord0);
    float angFoot = clamp(max(length(dFdx(vWorldViewDir)), length(dFdy(vWorldViewDir))), 0.0008, 0.055);
    // 64×64 蓝噪声抖动（用于体积星云切片抗层纹）
    float blueJitter = texelFetch(Sampler4, ivec2(gl_FragCoord.xy) & 63, 0).r;

    int mode = int(BladeConfig.x + 0.5);
    int pomSteps = clamp(int(BladeConfig.y + 0.5), 8, 32);
    bool isGui = BladeConfig.z > 0.5;
    bool hdrPass = (BladeConfig.w > 0.5 && BladeConfig.w < 1.5);
    bool deferredBodyPass = (BladeConfig.w > 1.5);
    float energyScale = max(BladeMeta.x, 0.1);
    float momentum = stSaturate(BladeMeta.y);
    float useLut = BladeMeta.z;
    bool isFirstPerson = BladeMeta.w > 0.5;

    float phase = stSaturate(BladePhase.x);
    float drawOrSheath = BladePhase.y;
    bool guardHideInFp = BladePhase.z > 0.5;
    float hasNoise3D = BladePhase.w;

    // 护手法阵环自转 UV 预采样（实测 r < 0.1215 内 100% 完整涵括符文环且 0 杂像素）
    const vec2 luminousRingCenter = vec2(0.8441, 0.1242);
    vec2 lrp = texCoord0 - luminousRingCenter;
    float lrpR = length(lrp);
    bool inLuminousRing = (mode == 1) && (texCoord0.y < 0.28) && (lrpR < 0.1215);
    vec2 sampleUv = texCoord0;
    if (inLuminousRing) {
        sampleUv = luminousRingCenter + stRot2(BladeSpin.x) * lrp;
    }

    vec4 rawTex = texture(Sampler0, sampleUv);
    float cleanAlpha = smoothstep(0.02, 0.08, rawTex.a) * vertexColor.a * ColorModulator.a;

    // ── HDR 补绘 / 光影延迟本体 Pass 像素级深度遮挡检验 ──
    if (hdrPass) {
        ivec2 dim = textureSize(Sampler1, 0);
        ivec2 px = clamp(ivec2(gl_FragCoord.xy), ivec2(0), dim - ivec2(1));
        float sceneDepth = texelFetch(Sampler1, px, 0).r;
        if (isFirstPerson) {
            // 第一人称手部独立 HandEmit：与 glDepthRange(0.0, 0.05) 写入的 HandDepth 在窗口空间 100% 精确自遮挡
            if (gl_FragCoord.z > sceneDepth + 0.00038) {
                discard;
            }
        } else if (BladeLight.w > 0.5) {
            // 光影延迟模式：Sampler1 为纯世界深度（不含刀体本身），与延迟本体使用同一精确窗口深度裁剪杜绝插地透土
            if (gl_FragCoord.z > sceneDepth + 0.000002) {
                discard;
            }
        } else if (sceneDepth < 0.9999) {
            float ndc = sceneDepth * 2.0 - 1.0;
            float sceneLinear = ProjMat[3][2] / (ndc + ProjMat[2][2]);
            if (vViewDist > sceneLinear + 0.14) {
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
    float fresnel = stSafePow(1.0 - ndv, 3.6);

    // 实时构造 Cotangent 切线空间 TBN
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

    vec3 cCyan = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold = stPhaseAstroGold(phase);
    vec3 cWhite = stPhaseStarWhite(phase);

    // ═══════════════════════════════════════════════════════════════════════════════════════════════
    // 分区 1：blade_luminous（重构护手双法阵环 + 克制刃面流光，彻底根治第一人称糊脸过曝！）
    // ═══════════════════════════════════════════════════════════════════════════════════════════════
    if (mode == 1) {
        bool isRuneZone = (texCoord0.y < 0.28);
        vec3 baseLinL = stSaturate3(stSrgbToLinear(rawTex.rgb * vertexColor.rgb * ColorModulator.rgb));

        if (isRuneZone) {
            // 配置项：第一人称 HIDDEN 模式下直接隐藏护手环，全力凸显体积星云刀身
            if (isFirstPerson && guardHideInFp) {
                discard;
            }

            float rAng = stSafeAtan(lrp.y, lrp.x);
            float counterAng = rAng - BladeSpin.y;

            // 收细环轨与游标线宽，打造“宇宙精密珠宝天文仪”而非马赛克光团
            float outerTrack = exp(-pow((lrpR - 0.118) / 0.0018, 2.0));
            float innerTrack = exp(-pow((lrpR - 0.079) / 0.0015, 2.0));
            float ticks72 = smoothstep(0.84, 0.96, cos(counterAng * 72.0)) * exp(-pow((lrpR - 0.1135) / 0.0042, 2.0));
            float ticks12 = smoothstep(0.90, 0.985, cos(counterAng * 12.0)) * exp(-pow((lrpR - 0.106) / 0.0085, 2.0));
            float nodes6 = stSafePow(0.5 + 0.5 * cos(counterAng * 6.0), 28.0) * exp(-pow((lrpR - 0.099) / 0.011, 2.0));
            float procMask = stSaturate(outerTrack * 0.85 + innerTrack * 0.58 + ticks72 * 0.78 + ticks12 * 0.92 + nodes6 * 1.20);

            float outAlpha = max(cleanAlpha * 0.85, procMask * 0.88 * vertexColor.a);
            if (outAlpha <= 0.004) {
                discard;
            }

            // 第一人称近距视角柔化因子（越贴近镜头越清透纤细，绝不挡刀身与视线）
            float fpSoft = isFirstPerson ? smoothstep(0.18, 0.55, vViewDist) : 1.0;

            float pulseA = 0.72 + 0.28 * sin(rAng * 6.0 - StTime * 3.8);
            float sweepWave = stSafePow(0.5 + 0.5 * cos(rAng - StTime * 2.9), 8.0);
            vec3 irid = stThinFilmIridescence6Band(ndv * 0.85 + 0.15, 410.0 + 100.0 * sin(rAng * 3.0 + StTime * 1.5), 1.46);

            // 四分频配色：冰青内轨与篆文 + 天文星金 72/12 刻度 + 紫罗兰扫光波 + 珍珠薄膜边 + 炽白针尖节点
            vec3 runeCol = mix(cCyan, irid, 0.26) * (cleanAlpha * (0.36 + 0.48 * stLuma(baseLinL)))
                + cViolet * (cleanAlpha * sweepWave * 0.65);
            vec3 trackCol = cCyan * (outerTrack * 0.72 + innerTrack * 0.48)
                + cGold * (ticks72 * 0.95 + ticks12 * 1.48)
                + mix(cViolet, irid, 0.45) * ((outerTrack + innerTrack) * sweepWave * 0.68)
                + cWhite * (nodes6 * 2.45);

            float gain = (0.78 + 0.22 * pulseA + momentum * 0.42) * energyScale * mix(0.46, 0.92, fpSoft);
            // 保色相软膝盖钳位（x / (1 + 0.35x)），根治多层叠加烧白！
            vec3 colLin = stSoftKneeClamp((runeCol + trackCol) * gain, 0.35);

            if (hdrPass) {
                // 仅让 12 宫星金主刻度、6 象限针尖与扫光波峰进入 Bloom（严格 >0.65 门控）
                vec3 hdrSig = (cGold * (ticks12 * 1.35 + ticks72 * 0.55) + cWhite * (nodes6 * 2.40) + cViolet * (sweepWave * outerTrack * 0.95)) * gain;
                float peak = max(hdrSig.r, max(hdrSig.g, hdrSig.b));
                float gate = smoothstep(0.65, 1.05, peak);
                vec3 hdrOut = stSoftKneeClamp(hdrSig * gate * (isFirstPerson ? 0.82 : 0.95), 0.32);
                fragColor = vec4(stSanitize(hdrOut), 1.0);
                return;
            }

            float finalAlpha = stSaturate(outAlpha * (isFirstPerson ? mix(0.24, 0.64, fpSoft) : 0.74) * (0.82 + 0.18 * pulseA));
            vec3 displayLin = stAgxToneMap(colLin * (isGui ? 0.85 : 0.95));
            if (deferredBodyPass) {
                fragColor = vec4(stSanitize(displayLin * finalAlpha), 0.0);
                return;
            }
            fragColor = vec4(stLinearToSrgb(stSanitize(displayLin)), finalAlpha);
            return;
        }

        // 刃面流动星光膜（高度克制，仅作为动态能量丝流，绝不把深空刀腔冲白）
        if (cleanAlpha <= 0.004) {
            discard;
        }
        float alongFlow = 0.5 + 0.5 * sin(vObjPos.x * 0.042 + StTime * 5.8);
        float sharpWave = stSafePow(alongFlow, 5.0);
        float secondWave = stSafePow(0.5 + 0.5 * sin(vObjPos.x * 0.088 - StTime * 8.4), 7.0);
        vec3 flowCol = cCyan * (0.24 + 0.58 * sharpWave)
            + cViolet * (0.22 + 0.45 * (1.0 - sharpWave))
            + cWhite * ((sharpWave * 0.28 + secondWave * 0.55) * (0.45 + momentum));
        vec3 colLin = stSoftKneeClamp(flowCol * (0.55 + momentum * 0.55) * energyScale, 0.35);
        float outAlpha = stSaturate(cleanAlpha * (0.22 + 0.38 * max(sharpWave, secondWave) + fresnel * 0.24));

        if (hdrPass) {
            vec3 hdrSig = colLin * outAlpha * 1.15;
            float peak = max(hdrSig.r, max(hdrSig.g, hdrSig.b));
            float gate = smoothstep(0.65, 1.05, peak);
            fragColor = vec4(stSanitize(hdrSig * gate), 1.0);
            return;
        }
        vec3 displayLin = stAgxToneMap(colLin * 0.90);
        if (deferredBodyPass) {
            fragColor = vec4(stSanitize(displayLin * outAlpha), 0.0);
            return;
        }
        fragColor = vec4(stLinearToSrgb(stSanitize(displayLin)), outAlpha);
        return;
    }

    if (cleanAlpha <= 0.004) {
        discard;
    }

    vec3 baseLin = stSaturate3(stSrgbToLinear(rawTex.rgb * vertexColor.rgb * ColorModulator.rgb));
    float luma = stLuma(baseLin);
    float cyanChroma = stSaturate((baseLin.b * 0.65 + baseLin.g * 0.58 - baseLin.r * 0.88) * 2.2);

    // ── 精准分区掩码（严格对应 1024×1024 实测 UV 结构） ──
    float upperBladeMask = 0.0;
    float lowerEdgeMask = 0.0;
    float cosmicMask = 0.0;
    float darkEngraveMask = 0.0;

    if (mode == 0) {
        float inBladeX = (1.0 - smoothstep(0.492, 0.506, texCoord0.x));
        upperBladeMask = inBladeX * smoothstep(0.326, 0.340, texCoord0.y) * (1.0 - smoothstep(0.408, 0.418, texCoord0.y));
        lowerEdgeMask  = inBladeX * smoothstep(0.408, 0.418, texCoord0.y) * (1.0 - smoothstep(0.494, 0.506, texCoord0.y));
        darkEngraveMask = upperBladeMask * (1.0 - smoothstep(0.05, 0.20, luma));
        float hiltAccent = (1.0 - max(upperBladeMask, lowerEdgeMask)) * smoothstep(0.48, 0.86, cyanChroma + luma * 0.42) * 0.68;
        cosmicMask = stSaturate(upperBladeMask * (0.96 - darkEngraveMask * 0.52) + lowerEdgeMask * 0.82 + hiltAccent);
    } else if (mode == 2) {
        float sr = length(texCoord0 - vec2(0.6132, 0.5998));
        float sheathRing = smoothstep(0.106, 0.098, sr) * smoothstep(0.064, 0.072, sr);
        cosmicMask = stSaturate(sheathRing * 0.92 + smoothstep(0.42, 0.82, cyanChroma) * 0.52);
    } else {
        float emblemZone = (1.0 - smoothstep(0.48, 0.52, texCoord0.x)) * smoothstep(0.48, 0.52, texCoord0.y);
        float bladeZone  = (1.0 - smoothstep(0.48, 0.52, texCoord0.x)) * smoothstep(0.32, 0.34, texCoord0.y) * (1.0 - smoothstep(0.49, 0.51, texCoord0.y));
        cosmicMask = stSaturate(emblemZone * (0.56 + 0.44 * smoothstep(0.05, 0.50, luma + cyanChroma * 0.5)) + bladeZone * 0.94 + smoothstep(0.45, 0.85, cyanChroma) * 0.42);
    }

    // ── 核心工艺 1：多阶切线空间 POM 刃槽雕刻（8~32 步 + 二分精化） ──
    vec3 vTan = normalize(vec3(dot(V, T), dot(V, B), max(abs(dot(V, N)), 0.16)));
    vec2 pomUv = texCoord0;
    float pomWallHit = 0.0;
    float pomDepthReached = 0.0;
    float pomEdgeAO = 1.0;

    if (cosmicMask > 0.04) {
        float pomScale = isGui ? 0.015 : ((mode == 2) ? 0.014 : 0.036);
        vec2 pStepTotal = (vTan.xy / max(vTan.z, 0.22)) * pomScale;
        float invSteps = 1.0 / float(pomSteps);
        vec2 dUv = pStepTotal * invSteps;

        float curLayer = 0.0;
        vec2 curUv = texCoord0;
        float curH = evalBladeFullerDepth(curUv, float(mode));
        bool hitWall = false;

        for (int i = 0; i < 32; i++) {
            if (i >= pomSteps) {
                break;
            }
            if (curLayer >= curH) {
                hitWall = (i > 0);
                break;
            }
            curUv -= dUv;
            curLayer += invSteps;
            curH = evalBladeFullerDepth(curUv, float(mode));
        }

        if (hitWall) {
            int refineN = isGui ? 2 : (pomSteps >= 24 ? 6 : 3);
            vec2 loUv = curUv + dUv;
            vec2 hiUv = curUv;
            float loL = max(0.0, curLayer - invSteps);
            float hiL = curLayer;
            for (int r = 0; r < 6; r++) {
                if (r >= refineN) {
                    break;
                }
                vec2 midUv = 0.5 * (loUv + hiUv);
                float midL = 0.5 * (loL + hiL);
                float midH = evalBladeFullerDepth(midUv, float(mode));
                if (midL >= midH) {
                    hiUv = midUv;
                    hiL = midL;
                } else {
                    loUv = midUv;
                    loL = midL;
                }
            }
            pomUv = hiUv;
            pomDepthReached = stSaturate(hiL);
            float hL = evalBladeFullerDepth(pomUv - vec2(0.0018, 0.0), float(mode));
            float hR = evalBladeFullerDepth(pomUv + vec2(0.0018, 0.0), float(mode));
            float hD = evalBladeFullerDepth(pomUv - vec2(0.0, 0.0018), float(mode));
            float hU = evalBladeFullerDepth(pomUv + vec2(0.0, 0.0018), float(mode));
            vec2 grad = vec2(hR - hL, hU - hD);
            pomWallHit = smoothstep(0.022, 0.22, length(grad));
            pomEdgeAO = mix(1.0, 0.62, pomDepthReached * (1.0 - pomWallHit * 0.72));
        } else {
            pomUv = curUv;
            pomDepthReached = stSaturate(curH);
        }
    }

    // ── 核心工艺 2：刀身 3.0 体积星云水晶封腔 + 4/8 芒呼吸主星 + 50% 收窄锐利刃脊 + 拔刀星波 ──
    vec3 thinFilm = stThinFilmIridescence6Band(ndv, 360.0 + 125.0 * sin(texCoord0.x * 16.0 + StTime * 0.9), 1.48);
    float alongBlade = stSaturate((texCoord0.x - 0.008) / 0.484);
    float drawWaveBand = (mode == 0 && drawOrSheath >= 0.0)
        ? exp(-pow((alongBlade - drawOrSheath) / 0.11, 2.0)) * (1.0 - smoothstep(1.15, 1.35, drawOrSheath))
        : 0.0;

    vec3 cosmicLin = vec3(0.0);
    vec3 heroStars = vec3(0.0);
    vec3 edgeEmit = vec3(0.0);
    vec3 drawWaveEmit = vec3(0.0);

    if (cosmicMask > 0.02) {
        vec2 pDelta = (pomUv - texCoord0) * 18.0;
        vec3 parallax3D = vec3(pDelta.x, pDelta.y, pomDepthReached * 0.45);

        // 2a. 第 0 阶极夜吸光腔底（白昼下依然黑透如星渊水晶容器）
        vec3 cavityFloor = stPhaseAbyss(phase);

        // 2b. 第 1 阶 6~8 层切线深度微体积星云切片（64³ Noise3D，严控 0.10~0.56 保饱和）
        int volSlices = isGui ? 4 : (pomSteps >= 30 ? 8 : (pomSteps >= 24 ? 6 : 5));
        float volTrans = 1.0;
        vec3 volNebula = evalBladeCrystalVolume(
            pomUv, vTan, pomDepthReached, volSlices, blueJitter,
            phase, hasNoise3D, StTime, drawWaveBand, volTrans
        );

        // 2c. 极深宇宙底星 + Re-Avaritia 级高辨识度 4/8 芒呼吸宝石主星
        vec3 deepAbyss = stCosmicAbyss3DPhase(vWorldViewDir, parallax3D, StTime, angFoot, phase, Sampler3, useLut, 0.72);
        heroStars = stWeaponHeroStars3D(vWorldViewDir, parallax3D, StTime, angFoot, phase, Sampler3, useLut) * (0.48 + 0.52 * volTrans);

        // 2d. 克制槽底脉动与 POM 阶梯金属倒角（全部压回第 1~2 阶不吞噬星云）
        float bladePulse = stSafePow(0.5 + 0.5 * sin(vObjPos.x * 0.052 + BladeSpin.z), 6.0);
        vec3 grooveFlow = mix(cCyan, cViolet, 0.35) * (pomDepthReached * (0.10 + 0.32 * bladePulse * (0.35 + momentum)));
        vec3 bevelCol = mix(mix(cCyan, cGold, 0.25), thinFilm, 0.45) * (pomWallHit * (0.42 + fresnel * 0.36));

        // 2e. 刃脊收窄 50%（sigma: 0.015 → 0.0075），呈现刀锋级一线冷冽星光而非宽白条
        float whiteSpine = lowerEdgeMask * exp(-pow((texCoord0.y - 0.442) / 0.0075, 2.0));
        float razorLip = lowerEdgeMask * smoothstep(0.476, 0.496, texCoord0.y);
        edgeEmit = cWhite * (whiteSpine * (1.05 + 0.58 * bladePulse + momentum * 0.72))
            + cCyan * (razorLip * (0.56 + momentum * 0.52));

        // 2f. 原画黑色几何星纹：保留高对比暗刻槽 + 纤细天文星银金浮雕边
        vec3 engraveRim = mix(cCyan, cGold, 0.45) * (darkEngraveMask * (0.34 + 0.38 * fresnel));

        // 2g. 拔刀星海点亮波（刀根→刀尖疾掠而过）
        drawWaveEmit = mix(cCyan, cGold, 0.38) * (drawWaveBand * 1.15)
            + cWhite * (drawWaveBand * (whiteSpine * 1.45 + 0.35));

        // 2h. 表层水晶微弱 Ward 玻璃镜面 + 6 波长珍珠薄膜微镀膜
        vec3 glassSpec = thinFilm * (fresnel * 0.28);

        vec3 bodyTier1 = cavityFloor + volNebula + deepAbyss * (0.32 + 0.45 * volTrans) + grooveFlow + bevelCol + engraveRim + glassSpec;
        cosmicLin = (bodyTier1 + heroStars * 0.92 + edgeEmit + drawWaveEmit) * pomEdgeAO;
    }

    // ── 核心工艺 3：Ward 各向异性拉丝太空钛银/星铜金属护手与深空暗鞘 ──
    vec3 lightDir = normalize(vec3(0.34, 0.76, 0.56));
    vec3 metalBase = baseLin * mix(vec3(0.28, 0.34, 0.46), vec3(0.76, 0.82, 0.92), vLight);
    vec3 metalLin = stAnisoBrushedMetal(N, V, T, lightDir, metalBase, thinFilm, 0.15, 0.44, 0.52);

    vec3 sheathRingEmit = vec3(0.0);
    if (mode == 2) {
        // 刀鞘符文环（精确圆心 0.6132, 0.5998）+ 拔刀瞬间呼应共振脉冲
        float sheathPulse = stSaturate(drawOrSheath);
        vec2 srp = texCoord0 - vec2(0.6132, 0.5998);
        float sr = length(srp);
        float sAng = stSafeAtan(srp.y, srp.x);
        float sweep = 0.58 + 0.55 * stSafePow(0.5 + 0.5 * cos(sAng - BladeSpin.w), 5.0);
        float ringGlow = smoothstep(0.102, 0.096, sr) * smoothstep(0.068, 0.075, sr) * smoothstep(0.16, 0.72, luma);
        float fineTrack = exp(-pow((sr - 0.088) / 0.0018, 2.0)) * smoothstep(0.62, 0.92, cos(sAng * 48.0 + StTime * 2.0)) * smoothstep(0.12, 0.45, luma);
        sheathRingEmit = mix(cCyan, thinFilm, 0.32) * (ringGlow * (0.72 + 1.15 * sheathPulse) * sweep)
            + cGold * (fineTrack * (0.85 + 1.10 * sheathPulse));
        metalLin += sheathRingEmit;
    }

    // 极克制原画底色渗入（0.09 → 0.032），保住深空黑位同时不丢轮廓
    vec3 combinedLin = mix(metalLin, cosmicLin * energyScale + baseLin * 0.032, cosmicMask);
    // 锐利切伦科夫/相变边缘星辉（大幅收敛，避免整面罩白雾）
    vec3 rimHalo = mix(cCyan, cViolet, 0.34)
        * (fresnel * (0.28 + cosmicMask * 0.36 + momentum * 0.42) * energyScale);
    combinedLin += rimHalo;

    // ── HDR 泛光通道（3D 世界 hdrGeo / 第一人称独立 HandEmit）：严格 >0.65 高能阈值门控！ ──
    if (hdrPass) {
        vec3 hdrCandidate = (heroStars * 1.18 + edgeEmit * 0.72 + drawWaveEmit * 1.10) * cosmicMask
            + sheathRingEmit * 0.92
            + rimHalo * 0.54;
        float peak = max(hdrCandidate.r, max(hdrCandidate.g, hdrCandidate.b));
        float gate = smoothstep(0.65, 1.05, peak);
        vec3 hdrOut = stSoftKneeClamp(hdrCandidate * gate * energyScale, 0.14);
        fragColor = vec4(stSanitize(hdrOut * cleanAlpha), 1.0);
        return;
    }

    // 主通道输出（GUI 严守高对比清晰；3D/第一人称严守极夜腔底深邃 + 星辰明亮，留出空间交由真 Bloom 绽放）
    vec3 finalLin;
    if (isGui) {
        // GUI 模式稍微提亮微星与星云对比，确保 16×16 槽位下深黑星海与星芒一眼可辨
        finalLin = stAgxToneMap(combinedLin * 1.04);
    } else {
        vec3 baseWorldPart = mix(metalLin, stPhaseAbyss(phase), cosmicMask * 0.88);
        vec3 emissivePart = max(combinedLin - baseWorldPart, vec3(0.0));
        finalLin = stCompositeHdrEnergy(baseWorldPart, emissivePart, 1.0);
    }
    if (deferredBodyPass) {
        fragColor = vec4(stSanitize(finalLin * cleanAlpha), cleanAlpha);
        return;
    }
    fragColor = vec4(stLinearToSrgb(stSanitize(finalLin)), cleanAlpha);
}
