#version 150

#moj_import <annihilationblade:st_common.glsl>

// 魔龙夜陨刀体 3.0 线性 HDR 高能泛光与 3D 轮廓掩码片元着色器
// BladeConfig.w: 1=HandPostPass/hdrGeo 线性 HDR 泛光, 3=3D 世界实时轮廓掩码写入(输出 form, distScale, 0, alpha)
uniform sampler2D Sampler0; // 2048 RGBA Albedo
uniform sampler2D Sampler1; // R32F 手部深度或场景深度
uniform sampler2D Sampler4; // 1024 EMK (R自发光, G燃脉, B龙晶寒锋, A金属)
uniform sampler3D Noise3D;  // GL_TEXTURE12 64^3 体积噪声

uniform mat4 ProjMat;
uniform float StTime;
uniform vec4 BladeConfig; // x=mode, y=pomSteps, z=isGui, w=passMode(1=HDR, 3=3D世界剪影掩码)
uniform vec4 BladeMeta;   // x=energyScale, y=swingMomentum(0..1), z=hasPbrMaps, w=firstPerson(>0.5)
uniform vec4 BladePhase;  // x=formProgress, y=pulseEnergy, z=spineLiftNorm, w=hasNoise3D
uniform vec4 BladeLight;  // w=光影延迟共享深度精确裁剪(>0.5)
uniform vec4 SpineLiftC;  // y=chainBurst01, z=chainHeat01, w=gpuAnimEnable

in vec4 vPartInfo; // x=partCode(0主体/鞘, 1逆鳞, 2锁链), y=segIndex, z=单节逆鳞抬升比或锁链序号, w=chainAlpha
in vec2 texCoord0;
in vec3 vViewPos;
in vec3 vViewNormal;
in vec3 vLight;
in float vViewDist;

out vec4 fragColor;

float nfHdrHash21(vec2 p) {
    p = mod(p, 4096.0);
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec2 nfHdrHash22(vec2 p) {
    return vec2(nfHdrHash21(p), nfHdrHash21(p + vec2(19.31, 43.17)));
}

vec3 nfHdrStarburst(vec2 p, float cellSize, float density, float t, float seed, vec3 colA, vec3 colB) {
    vec2 scaled = p / cellSize;
    vec2 baseCell = floor(scaled);
    vec3 acc = vec3(0.0);
    for (int yy = -1; yy <= 1; yy++) {
        for (int xx = -1; xx <= 1; xx++) {
            vec2 c = baseCell + vec2(float(xx), float(yy));
            float h = nfHdrHash21(c + vec2(seed * 13.7, 9.1));
            if (h > density) {
                continue;
            }
            vec2 rnd = nfHdrHash22(c + vec2(seed * 5.3, 21.7));
            vec2 dv = (scaled - (c + vec2(0.20) + vec2(0.60) * rnd)) * cellSize;
            float sz = cellSize * (0.34 + 0.34 * nfHdrHash21(c + vec2(4.1, 17.3)));
            float ang = t * (0.35 + 0.45 * h) * (h > density * 0.5 ? 1.0 : -1.0) + h * 6.28318;
            float ca = cos(ang);
            float sa = sin(ang);
            vec2 rp = vec2(ca * dv.x - sa * dv.y, sa * dv.x + ca * dv.y);

            float core = exp(-dot(dv, dv) / max(sz * sz * 0.032, 1.0e-5));
            float crossSpike = exp(-abs(rp.x) / max(sz * 0.050, 1.0e-4)) * exp(-abs(rp.y) / max(sz * 0.68, 1.0e-4))
                             + exp(-abs(rp.y) / max(sz * 0.050, 1.0e-4)) * exp(-abs(rp.x) / max(sz * 0.68, 1.0e-4));
            float tw = stSafePow(0.5 + 0.5 * sin(t * (2.6 + 4.0 * h) + h * 53.0), 2.5);
            float hueSel = nfHdrHash21(c + vec2(37.1, seed * 7.9));
            vec3 starTint = mix(colA, colB, step(0.48, hueSel));
            acc += starTint * ((core * 1.15 + crossSpike * 0.72) * tw);
        }
    }
    return acc;
}

void main() {
    // 在动态分支前计算屏幕偏导并采样 2K Albedo 与 EMK，保留 Mipmap 与 2K 符文轮廓锐度
    vec2 uv = clamp(texCoord0, vec2(0.0005), vec2(0.9995));
    vec2 dUvDx = dFdx(uv);
    vec2 dUvDy = dFdy(uv);
    vec4 albTex = textureGrad(Sampler0, uv, dUvDx, dUvDy);
    vec4 emk = (BladeMeta.z > 0.5) ? textureGrad(Sampler4, uv, dUvDx, dUvDy) : vec4(0.0);

    vec3 nSampleP = vec3(uv.x * 5.2 - StTime * 0.34, uv.y * 5.2 + StTime * 0.14, StTime * 0.18);
    vec4 volN = (BladePhase.w > 0.5)
        ? textureLod(Noise3D, nSampleP, 0.0)
        : vec4(stNoise3(nSampleP * 3.0), stNoise3(nSampleP * 5.2 + vec3(2.1)), 0.5, 0.5);

    float chainAlpha = stSaturate(vPartInfo.w);
    if (chainAlpha <= 0.015 || albTex.a < 0.08) {
        discard;
    }

    // 逐像素深度遮挡剔除：半分辨率世界轮廓掩码通道按 2x 映射回全分辨率场景深度
    bool isWorldMaskPass = (BladeConfig.w > 2.5);
    ivec2 depthDim = textureSize(Sampler1, 0);
    vec2 depthCoord = isWorldMaskPass ? (gl_FragCoord.xy * 2.0) : gl_FragCoord.xy;
    ivec2 px = clamp(ivec2(depthCoord), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler1, px, 0).r;
    if (BladeMeta.w > 0.5) {
        if (sceneDepth < 0.99995 && gl_FragCoord.z > sceneDepth + 0.00038) {
            discard;
        }
    } else if (BladeLight.w > 0.5) {
        if (sceneDepth < 0.99995 && gl_FragCoord.z > sceneDepth + 0.000005) {
            discard;
        }
    } else if (sceneDepth < 0.9999) {
        float ndc = sceneDepth * 2.0 - 1.0;
        float sceneLinear = ProjMat[3][2] / (ndc + ProjMat[2][2]);
        if (vViewDist > sceneLinear + 0.045) {
            discard;
        }
    }

    bool isItemIcon = (BladeConfig.x > 2.5);
    if (isWorldMaskPass) {
        // 3D 世界轮廓掩码通道：输出 (形态进度, 按视距平滑衰减至 0 的缩放系数, 物品掉落标记, 剪影覆盖率)
        // 超过 13.5m 自动淡出轮廓外焰，避免远距刀挂台/背刀被半分辨率 SDF 与 6 级 Bloom 糊成白雾团
        float distFade = 1.0 - smoothstep(3.2, 13.5, vViewDist);
        if (distFade <= 0.02) {
            discard;
        }
        float distFactor = clamp(distFade * clamp(3.6 / max(vViewDist, 1.0), 0.18, 1.0), 0.02, 0.96);
        fragColor = vec4(stSaturate(BladePhase.x), distFactor, isItemIcon ? 1.0 : 0.0, chainAlpha);
        return;
    }

    if (isItemIcon && uv.x < 0.505 && uv.y > 0.50) {
        discard;
    }

    float form = stSaturate(BladePhase.x);
    float momentum = stSaturate(BladeMeta.y);
    float pulse = stSaturate(BladePhase.y);
    float partCode = vPartInfo.x;
    bool isSpine = (partCode > 0.5 && partCode < 1.5);
    bool isChain = (partCode > 1.5 && partCode < 2.5);

    float emitBase = emk.r;
    float veinMask = emk.g;
    float crystalMask = emk.b * smoothstep(0.15, 0.55, max(emitBase, veinMask));
    float bladeEdgeMask = emk.b * (1.0 - crystalMask);
    float veinNonCrystal = veinMask * (1.0 - crystalMask);
    float emitNonCrystal = emitBase * (1.0 - crystalMask);

    vec3 albLin = stSrgbToLinear(albTex.rgb);
    float maxLin = max(albLin.r, max(albLin.g, albLin.b));
    float runeSharp = smoothstep(0.05, 0.28, maxLin);
    // HDR 通道仅放行龙晶亮切面与晶冠棱脊，保护暗切面形成 8 切面宝石反差
    float crystalHdrFacet = smoothstep(0.24, 0.72, maxLin);
    float crystalCrown = smoothstep(0.44, 0.76, maxLin);

    float t12Raw = smoothstep(0.10, 0.48, form);
    float t23 = smoothstep(0.54, 0.88, form);
    float f12Wave = smoothstep(0.0, 1.0, t12Raw * 1.44 - (0.30 * volN.r + 0.14 * uv.y));
    float f12Front = f12Wave * (1.0 - f12Wave) * 4.0 * smoothstep(0.02, 0.16, t12Raw) * (1.0 - smoothstep(0.84, 0.98, t12Raw));
    float f2Weight = f12Wave * (1.0 - t23);
    float f3Weight = t23;

    float flowWave = 0.62 + 0.46 * stSafePow(0.5 + 0.5 * sin(StTime * (5.2 + momentum * 5.6) + (uv.x * 16.0 + uv.y * 22.0) + volN.r * 3.2), 2.0);
    float veinSharp = stSafePow(stSaturate(veinNonCrystal), 1.65) * runeSharp;
    float segLiftNorm = isSpine ? stSaturate(vPartInfo.z) : 0.0;
    float spineRoot = 0.0;
    if (isSpine && segLiftNorm > 0.02) {
        float rootBand = smoothstep(0.550, 0.516, uv.x);
        spineRoot = max(smoothstep(0.32, 0.88, veinMask) * 0.90, rootBand * 0.72) * segLiftNorm;
    }
    float f3Arc = stSafePow(1.0 - abs(volN.r * 2.0 - 1.0), 5.0) * f3Weight
                * stSaturate(veinNonCrystal + emitNonCrystal * 0.85) * runeSharp;

    // 31° UV 空间掠光仅在窄刀锋线上触发瞬时微星芒
    float sweepCycle = fract(StTime * 0.62);
    float sweepActive = smoothstep(0.0, 0.08, sweepCycle) * (1.0 - smoothstep(0.62, 0.74, sweepCycle));
    float diagUv = uv.x * 0.857 + uv.y * 0.515;
    float sweepPos = -0.25 + sweepCycle * 1.90;
    float sweepD = (diagUv - sweepPos) / 0.055;
    float edgeFlash = exp(-sweepD * sweepD) * sweepActive * bladeEdgeMask;

    float rawEnergy = crystalMask * crystalHdrFacet * (0.76 + 0.32 * volN.g)
                    + emitNonCrystal * runeSharp * (0.68 + 0.28 * flowWave)
                    + veinSharp * (0.66 * flowWave)
                    + spineRoot * 0.84
                    + f3Arc * 0.96
                    + edgeFlash * 0.78;

    bool isFirstPersonHand = (BladeMeta.w > 0.5);
    float chainHeat = isChain ? stSaturate(SpineLiftC.z) : 0.0;

    // 刀身内部 8 芒棱光星闪 HDR 峰值（驱动 HandPostPass 与 3D hdrGeo 产生真实星闪泛光）
    vec3 starHdr = vec3(0.0);
    if (!isChain && !isItemIcon) {
        float vpLen2 = dot(vViewPos, vViewPos);
        vec3 V = (vpLen2 > 1.0e-8) ? (-vViewPos * inversesqrt(vpLen2)) : vec3(0.0, 0.0, 1.0);
        float vnLen2 = dot(vViewNormal, vViewNormal);
        vec3 N = (vnLen2 > 1.0e-8) ? (vViewNormal * inversesqrt(vnLen2)) : vec3(0.0, 0.0, 1.0);
        vec3 viewRefl = reflect(-V, N);
        vec2 starUv = uv + (viewRefl.xy * 0.16 + vec2(StTime * 0.11, -StTime * 0.08)) * 0.26;
        vec3 sColA = mix(mix(vec3(0.45, 1.65, 2.55), vec3(2.48, 1.12, 0.06), f2Weight), vec3(0.92, 0.22, 2.50), f3Weight);
        vec3 sColB = mix(mix(vec3(1.22, 0.72, 2.60), vec3(2.68, 1.95, 0.45), f2Weight), vec3(2.58, 1.42, 0.08), f3Weight);
        float starMask = stSaturate(crystalMask * 0.95 + veinNonCrystal * 0.70 + bladeEdgeMask * 0.55 + 0.22);
        starHdr = nfHdrStarburst(starUv, 0.072, 0.34, StTime * 2.4, 1.7, sColA, sColB) * (starMask * (0.58 + 0.26 * momentum + 0.30 * pulse));
    }

    float starPeak = max(starHdr.r, max(starHdr.g, starHdr.b));
    float gated = smoothstep(0.28, 0.92, rawEnergy);
    if (!isFirstPersonHand && gated <= 0.004 && chainHeat <= 0.04 && starPeak <= 0.08) {
        discard;
    }

    vec3 hdr = starHdr * max(BladeMeta.x, 0.2);
    if (gated > 0.004 || chainHeat > 0.04) {
        float goldCoreF2 = stSaturate(crystalMask + stSaturate(veinNonCrystal + emitNonCrystal) * runeSharp + spineRoot);
        float goldCoreF3 = stSaturate(crystalMask * crystalCrown + f3Arc * 1.25 + spineRoot * smoothstep(0.545, 0.517, uv.x));
        float goldMix = stSaturate(f2Weight * goldCoreF2 + f3Weight * goldCoreF3);

        vec3 colAbyssPurple = vec3(0.38, 0.025, 1.78);
        vec3 colRoyalPurple = vec3(0.44, 0.032, 1.76);
        vec3 colMoltenGold = vec3(2.42, 0.72, 0.018);
        vec3 colAntiqueGold = vec3(2.36, 0.86, 0.045);
        vec3 colEmberFront = vec3(2.35, 0.20, 0.015);

        vec3 baseCol = mix(mix(colAbyssPurple, colRoyalPurple, f3Weight), mix(colMoltenGold, colAntiqueGold, f3Weight), goldMix);
        baseCol = mix(baseCol, colEmberFront, f12Front * 0.88);

        float gain = (0.68 + 0.16 * f2Weight + 0.14 * f3Weight + 0.26 * momentum + 0.42 * pulse) * max(BladeMeta.x, 0.2);
        hdr += baseCol * ((gated * 0.92 + crystalMask * crystalHdrFacet * 0.42 + f3Arc * 0.46 + edgeFlash * 0.68) * gain);

        if (chainHeat > 0.04) {
            float vnLen2 = dot(vViewNormal, vViewNormal);
            vec3 N = (vnLen2 > 1.0e-8) ? (vViewNormal * inversesqrt(vnLen2)) : vec3(0.0, 0.0, 1.0);
            float vpLen2 = dot(vViewPos, vViewPos);
            vec3 V = (vpLen2 > 1.0e-8) ? (-vViewPos * inversesqrt(vpLen2)) : vec3(0.0, 0.0, 1.0);
            float ndv = max(dot(N, V), 0.0);
            float ironCore = smoothstep(0.24, 0.88, ndv * 0.72 + volN.r * 0.48);
            float forgeCrack = stSafePow(volN.r, 1.75);
            float heatSq = stSafePow(chainHeat, 2.0);
            vec3 moltenIron = mix(vec3(1.85, 0.18, 0.01), vec3(2.45, 0.76, 0.03), forgeCrack * chainHeat);
            hdr += moltenIron * (heatSq * ironCore * (0.45 + 0.95 * forgeCrack));
        }
    }

    hdr = clamp(stSanitize(hdr * chainAlpha), vec3(0.0), vec3(3.0));
    // 第一人称手部通道同步在 Alpha 写入实时 3D 刀体剪影掩码，供 2-Pass 屏幕空间轮廓流焰采样
    fragColor = vec4(hdr, isFirstPersonHand ? chainAlpha : 0.0);
}
