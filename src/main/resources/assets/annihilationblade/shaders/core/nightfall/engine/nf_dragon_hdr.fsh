#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:nf_presence_math.glsl>

// D1 龙躯线性 HDR 自发光层
// 输出龙瞳、咽喉、背棘/龙爪锋尖、31 度掠光锋线、常驻熔金鳞脊微芒、鳞缝熔脉及外廓暗焰边 HDR
uniform sampler2D Sampler0;   // 场景深度图 (R32F)
uniform sampler2D Sampler1;   // nf_vfx_ink_flame.png (水墨飞白魔焰贴图)
uniform sampler2D Sampler2;   // nf_dragon_scale.png (R=高度浮雕, G=法线nx, B=法线ny, A=凹缝掩码)
uniform sampler3D Noise3D;    // GL_TEXTURE12 64^3 体积噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float NearVisibility; // 常驻近距批次的可见度，常规绘制为 1
uniform float StTime;
uniform vec4 DragonMeta;      // x=全局强度, y=形态覆盖(<0使用顶点值), z=HDR增益, w=是否有Noise3D
uniform vec4 HeadState;       // x=爆发强度01, y=实例种子01, z=古金掩码01, w=预留

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in vec3 vMeta;                // x=seed01/matClassNorm, y=pulse01/emissive01, z=partAccent01/tip01
flat in int vPartType;
flat in int vMatClass;

out vec4 fragColor;

float evalLinearDepth(vec2 screenUv) {
    float rawDepth = textureLod(Sampler0, clamp(screenUv, vec2(0.001), vec2(0.999)), 0.0).r;
    if (!(rawDepth >= 0.0 && rawDepth < 0.99995)) {
        return 1.0e5;
    }
    vec4 ndc = vec4(screenUv * 2.0 - 1.0, rawDepth * 2.0 - 1.0, 1.0);
    vec4 viewP = InvProj * ndc;
    return max(-viewP.z / max(abs(viewP.w), 1.0e-5), 0.01);
}

vec4 sampleNoise3(vec3 p, float hasTex) {
    if (hasTex > 0.5) {
        return textureLod(Noise3D, p, 0.0);
    }
    float n1 = stNoise3(p * 2.6);
    float n2 = stNoise3(p * 5.2 + vec3(1.7, 3.1, 2.3));
    return vec4(n1, n2, fract(n1 * 2.17 + n2), n1 * 0.6 + n2 * 0.4);
}

// 王室紫 + 帝王真金三态 HDR 色板（一态不含暖金，真金线性 G/R 约 0.58 防止偏红褐）
vec3 evalDragonHdrColor(float form, float goldSelect) {
    vec3 cPurple = vec3(0.46, 0.024, 2.08);
    vec3 cCrimson = vec3(0.98, 0.038, 0.96);
    vec3 f1 = mix(cPurple, cCrimson, smoothstep(0.64, 0.94, goldSelect) * 0.36);
    if (form < 0.22) {
        return f1;
    }
    vec3 cMoltenGold = vec3(2.55, 1.50, 0.15);
    vec3 cAntiqueGold = vec3(2.26, 1.32, 0.15);
    vec3 f2 = mix(cPurple * 0.82, cMoltenGold, smoothstep(0.18, 0.52, goldSelect));
    vec3 f3 = mix(cPurple, cAntiqueGold, smoothstep(0.38, 0.68, goldSelect));

    float t12 = smoothstep(0.22, 0.46, form);
    float t23 = smoothstep(0.58, 0.88, form);
    return mix(mix(f1, f2, t12), f3, t23);
}

// 31 度掠光窄锋 HDR 色板（一态冷银幽紫不含金，二态真金，三态紫金混合）
vec3 evalSweepHdrColor(float form, float ridgeBias, float goldMask) {
    vec3 cF1 = mix(vec3(0.62, 0.05, 2.28), vec3(1.24, 0.68, 2.68), smoothstep(0.55, 0.95, ridgeBias));
    if (form < 0.22) {
        return cF1;
    }
    vec3 cF2 = mix(vec3(2.30, 1.34, 0.14), vec3(2.92, 1.96, 0.40), smoothstep(0.55, 0.95, ridgeBias));
    vec3 cF3 = mix(vec3(0.60, 0.035, 2.18), vec3(2.42, 1.42, 0.16), smoothstep(0.42, 0.84, ridgeBias) * goldMask);

    float t12 = smoothstep(0.22, 0.46, form);
    float t23 = smoothstep(0.58, 0.88, form);
    return mix(mix(cF1, cF2, t12), cF3, t23);
}

// 与 Body Pass 同频同步的 31 度对称斜向掠光波（x=宽幅尾迹, y=细窄脊棱锋线）
vec2 evalDragonSweep31(float uAxis, float vAround, float seed01) {
    float sweepCoord = uAxis + abs(vAround - 0.5) * 0.60;
    float cyc = fract(StTime * 0.37 + seed01 * 0.618);
    float headPos = cyc * 2.08 - 0.32;
    float dist = sweepCoord - headPos;
    float broadSatin = exp(-dist * dist * 20.0);
    float razorEdge = exp(-dist * dist * 135.0);
    float activeWin = smoothstep(0.0, 0.08, cyc) * (1.0 - smoothstep(0.68, 0.82, cyc));
    return vec2(broadSatin, razorEdge) * activeWin;
}

void main() {
    // 在动态分支前完成全部屏幕导数与贴图采样
    vec2 dUv = fwidth(vUv);
    float uvFootprint = max(dUv.x, dUv.y);
    float worldStep = length(fwidth(vWorldRel));
    float aaFade = (1.0 - smoothstep(0.024, 0.115, uvFootprint))
                 * (1.0 - smoothstep(0.026, 0.125, worldStep));

    bool orbit = DragonMeta.y < -0.5;
    float preForm = (DragonMeta.y >= 0.0) ? stSaturate(DragonMeta.y) : stSaturate(vColor.g);
    float f3OrbitScale = orbit ? smoothstep(0.65, 0.92, preForm) : 0.0;
    vec2 scaleUv = vec2(
        vUv.y * (orbit ? mix(3.2, 2.6, f3OrbitScale) : 2.5),
        vUv.x * (orbit ? mix(22.0, 14.5, f3OrbitScale) : 13.5)
    );
    vec2 dScale1 = dFdx(scaleUv);
    vec2 dScale2 = dFdy(scaleUv);

    float plateFootprint = fwidth(vUv.x * (orbit ? 40.0 : 26.0) + nfSquare(vUv.y - 0.5) * 18.0);
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneLinZ = evalLinearDepth(screenUv);
    bool backFin = orbit && !gl_FrontFacing && (vPartType == 8 || vPartType == 2);
    if (backFin || vViewDist > sceneLinZ + 0.08) {
        discard;
    }

    float alpha = stSaturate(stSanitize1(vColor.a * DragonMeta.x));
    float guard = nfReticleVisibility(gl_FragCoord.xy, OutSize, vViewDist, NearVisibility);
    if (guard == 0.0 || alpha <= 0.004) {
        discard;
    }

    float form = (DragonMeta.y >= 0.0) ? stSaturate(DragonMeta.y) : stSaturate(vColor.g);
    float scaleLod = nfMip(dScale1, dScale2, vec2(textureSize(Sampler2, 0)));
    vec4 scaleTex = textureLod(Sampler2, scaleUv, scaleLod);
    float hasTex = DragonMeta.w;

    vec3 baseP = vWorldRel * 0.90 + vec3(vMeta.x * 3.7, -StTime * 0.20, vMeta.x * 2.1);
    vec4 n0 = sampleNoise3(baseP, hasTex);
    vec4 n1 = sampleNoise3(baseP * 2.15 + vec3(n0.g * 0.38, -n0.r * 0.30, 0.37), hasTex);

    vec3 flameP = vec3(vUv.x * 4.6 + StTime * 0.65 + vMeta.x * 2.3, vUv.y * 2.1 - StTime * 1.45, vMeta.x * 4.1);
    vec4 nfA = sampleNoise3(flameP * 0.55, hasTex);
    vec4 nfB = sampleNoise3(flameP * 1.30 + vec3(nfA.r * 0.45, -nfA.g * 0.35, 0.31), hasTex);

    vec2 inkFlameUv = vec2(
        fract(vUv.x * 3.8 - StTime * 0.62 + vMeta.x * 1.7 + (nfA.r - 0.5) * 0.08),
        clamp(1.0 - vUv.y + (nfB.g - 0.5) * 0.07, 0.01, 0.99)
    );
    vec4 inkFlameTex = textureLod(Sampler1, inkFlameUv, 0.0);

    vec3 n = nfUnit(vWorldNorm, vec3(0.0, 1.0, 0.0));
    if (!gl_FrontFacing) {
        n = -n;
    }
    vec3 viewDir = nfUnit(-vWorldRel, vec3(0.0, 0.0, 1.0));
    float ndv = abs(dot(n, viewDir));
    float fresnel = stSafePow(1.0 - ndv, 3.6);

    float surge = smoothstep(0.45, 0.95, vMeta.y);
    float goldMask = (form < 0.22) ? 0.0 : stSaturate(vColor.b);
    float isForm2 = smoothstep(0.24, 0.46, form) * (1.0 - smoothstep(0.62, 0.86, form));
    float isForm3 = smoothstep(0.65, 0.92, form);
    float goldDragon = (orbit ? 1.0 : 0.0) * isForm2 * smoothstep(0.45, 0.85, goldMask);
    float steadyGoldWave = 0.58 + 0.42 * sin(vUv.x * 6.5 - StTime * 1.95 + vMeta.x * 6.28318);

    float flowSin = 0.5 + 0.5 * sin(vUv.x * 7.5 - (orbit ? StTime * 2.85 + surge * 0.48 : StTime * (2.6 + surge * 2.0)) + vMeta.x * 6.28318);
    float waveBand = stSafePow(flowSin, 8.5);
    float wave = 0.48 + 0.78 * waveBand;
    float pulseBoost = mix(1.0, 1.36, surge);

    vec3 hdr = vec3(0.0);

    if (vPartType == 7) {
        // V4 静态雕塑龙首线性 HDR 层
        float headSurge = stSaturate(HeadState.x);
        float headGold = (form < 0.22) ? 0.0 : stSaturate(HeadState.z);
        float goldHead = isForm2 * smoothstep(0.45, 0.85, headGold);
        float axialU = stSaturate(vUv.x);
        float phaseOff = HeadState.y * 6.28318;
        float globalBreath = 0.5 + 0.5 * sin(StTime * 2.10 + phaseOff);
        float headWaveBand = stSafePow(0.5 + 0.5 * sin(axialU * 4.8 - StTime * 2.75 + phaseOff), 3.2);
        float breathLevel = mix(0.22 + 0.78 * stSafePow(globalBreath, 1.25), 0.58 + 0.42 * globalBreath, headSurge * 0.72);
        float headWave = mix(0.32, 1.44, clamp(breathLevel * 0.62 + headWaveBand * 0.58, 0.0, 1.0));
        float headBoost = mix(1.0, 1.30, headSurge);
        float em = stSaturate(vMeta.y);

        if (vMatClass == 5) {
            float eyeGoldMix = max(isForm2 * headGold, isForm3 * smoothstep(0.16, 0.30, headGold) * 0.92);
            vec3 eyeOuter = mix(vec3(1.12, 0.065, 3.20), vec3(2.65, 1.56, 0.16), eyeGoldMix);
            vec3 eyeCore = mix(vec3(2.28, 0.64, 4.10), vec3(3.85, 2.72, 0.58), eyeGoldMix);
            float coreMix = smoothstep(0.36, 0.92, em);
            hdr = mix(eyeOuter, eyeCore, coreMix) * (0.52 + 0.82 * em) * (0.66 + 0.64 * breathLevel) * headBoost;
        } else if (vMatClass == 6) {
            vec3 trailCol = evalDragonHdrColor(form, mix(0.34, 0.86, goldHead) * headGold);
            hdr = trailCol * (0.52 + 1.38 * headWave) * headBoost;
        } else if (vMatClass == 7) {
            float boil = 0.74 + 0.40 * stSafePow(nfA.g * 0.5 + nfB.r * 0.5, 2.0);
            vec3 throatHdr = mix(vec3(0.64, 0.024, 2.35), vec3(2.38, 1.38, 0.14), isForm2 * headGold);
            hdr = throatHdr * (smoothstep(0.04, 0.32, em) * 1.20 * boil * (0.42 + 0.96 * breathLevel)) * headBoost;
        } else if (vMatClass == 2) {
            float tip = smoothstep(0.40, 0.96, vMeta.z);
            float tipCore = smoothstep(0.68, 0.99, vMeta.z);
            float f3HornSel = smoothstep(0.65, 0.92, form) * tip * smoothstep(0.16, 0.30, headGold) * 0.74;
            vec3 tipCol = evalDragonHdrColor(form, max(stSaturate(mix(0.24, 0.85, goldHead) + 0.72 * tipCore) * headGold, f3HornSel));
            float baseGlow = (tip * tip * (1.28 + 0.30 * goldHead) + tipCore * tipCore * 1.55) * headWave;
            float rimPart = fresnel * (0.18 + 0.28 * headSurge) * (0.30 + 0.70 * tip) * (0.42 + 0.78 * breathLevel);
            hdr = tipCol * (baseGlow + rimPart) * headBoost;
        } else if (vMatClass == 3) {
            float isForm3Head = smoothstep(0.65, 0.92, form);
            float goldActive = mix(smoothstep(0.24, 0.46, form) * headGold, clamp(headGold * 2.25, 0.0, 0.84), isForm3Head);
            vec3 goldRich = mix(vec3(0.52, 0.025, 2.05), vec3(2.48, 1.46, 0.16), goldActive);
            float ridgeTone = 0.58 + 0.42 * vMeta.z;
            float breathPulse = 0.26 + 0.92 * clamp(breathLevel * 0.55 + headWaveBand * 0.55, 0.0, 1.0);
            hdr = goldRich * (ridgeTone * breathPulse * mix(0.58, 0.96, goldActive) + fresnel * 0.24 * breathLevel) * headBoost;
        } else if (vMatClass == 1) {
            float ridgeW = smoothstep(0.46, 0.84, vMeta.z);
            float veinPhase = sin(axialU * 14.0 + vWorldRel.x * 2.8 + n0.r * 5.8 + n1.g * 2.4);
            float skullVein = smoothstep(0.945, 0.995, 1.0 - abs(veinPhase)) * smoothstep(0.38, 0.76, n0.b);
            vec3 ridgeCol = evalDragonHdrColor(form, stSaturate(mix(0.20, 0.85, goldHead) + 0.52 * headWaveBand) * headGold);
            float ridgeBreath = ridgeW * (0.04 + 0.24 * goldHead + 0.18 * headWaveBand) * (0.45 + 0.55 * breathLevel);
            float veinGlow = skullVein * (0.20 + 1.18 * headWaveBand * (0.38 + 0.62 * breathLevel)) * aaFade;
            float rimGlow = fresnel * (0.18 + 0.28 * headSurge + 0.18 * goldHead) * (0.36 + 0.84 * breathLevel);
            hdr = ridgeCol * (ridgeBreath + veinGlow + rimGlow) * headBoost;
        }
    } else if (vPartType == 5) {
        float endFade = smoothstep(0.02, 0.12, vUv.x) * (1.0 - smoothstep(0.86, 0.99, vUv.x));
        float tipZone = smoothstep(0.14, 0.52, vUv.y) * (1.0 - smoothstep(0.46, 0.97, vUv.y));
        float viewGrazing = smoothstep(0.08, 0.32, ndv);
        float mask = inkFlameTex.a * endFade * tipZone * viewGrazing;
        if (mask <= 0.015) {
            discard;
        }
        float crest = stSafePow(stSaturate(inkFlameTex.g), 2.15) * endFade * tipZone * viewGrazing;
        float sparks = stSafePow(stSaturate(inkFlameTex.b), 2.55) * endFade * smoothstep(0.22, 0.80, vUv.y) * viewGrazing;
        vec3 flameCol = evalDragonHdrColor(form, (0.24 + 0.58 * waveBand) * goldMask);
        vec3 sparkCol = evalDragonHdrColor(form, 0.94 * goldMask);
        hdr = (flameCol * (crest * (0.58 + 0.32 * waveBand)) + sparkCol * (sparks * 0.95)) * pulseBoost;
    } else if (vPartType == 4) {
        if (vMeta.z > 0.90) {
            vec2 eyeP = (vUv - vec2(0.5)) * vec2(1.0, 1.55);
            float eyeR = stSaturate(length(eyeP) * 2.0);
            float slitCore = exp(-nfSquare((vUv.x - 0.5) * 3.0) - nfSquare((vUv.y - 0.5) * 5.2));
            float lidMask = 1.0 - smoothstep(0.45, 0.92, eyeR);
            vec3 eyeOuter = (form > 0.24 && goldMask > 0.35) ? vec3(2.55, 1.50, 0.16) : vec3(1.05, 0.07, 3.00);
            vec3 eyeCore = (form > 0.24 && goldMask > 0.35) ? vec3(3.85, 2.75, 0.55) : vec3(2.05, 0.45, 4.10);
            hdr = mix(eyeOuter, eyeCore, stSaturate(slitCore * 1.15)) * (lidMask * (0.38 + 0.82 * slitCore)) * (0.96 + 0.22 * waveBand) * pulseBoost;
        } else if (vMeta.z > 0.70) {
            float throatGrad = smoothstep(0.20, 0.92, vUv.y);
            float boil = 0.70 + 0.42 * stSafePow(nfA.g * 0.5 + nfB.r * 0.5, 2.0);
            vec3 deepHdr = (form > 0.24 && form < 0.72 && goldMask > 0.35)
                ? vec3(2.25, 1.30, 0.14)
                : vec3(0.52, 0.020, 1.92);
            hdr = deepHdr * (0.92 * boil * throatGrad) * pulseBoost;
        } else {
            float tip = smoothstep(0.30, 0.98, vUv.y);
            vec3 whiskCol = evalDragonHdrColor(form, stSaturate(mix(0.52 + 0.45 * tip, 0.95, goldDragon)) * goldMask);
            hdr = whiskCol * (0.18 + 1.28 * tip * tip) * wave * pulseBoost;
        }
    } else if (vPartType == 9) {
        float lip = smoothstep(0.56, 0.68, vMeta.z) * (1.0 - smoothstep(0.25, 0.38, vUv.y));
        hdr = mix(vec3(0.24, 0.032, 0.78), vec3(1.18, 0.68, 0.085), goldDragon)
            * lip * (0.10 + 0.18 * waveBand + 0.14 * goldDragon) * pulseBoost;
    } else if (vPartType == 6) {
        float isArmor = smoothstep(0.22, 0.34, vMeta.z) * (1.0 - smoothstep(0.74, 0.84, vMeta.z));
        vec2 sw = evalDragonSweep31(vUv.x, 0.5 + (1.0 - vUv.y) * 0.42, vMeta.x);
        vec3 rimCol = evalDragonHdrColor(form, stSaturate(mix(0.24 + 0.46 * max(waveBand, sw.x), 0.88, goldDragon)) * goldMask);
        vec3 swCol = evalSweepHdrColor(form, 0.62, goldMask);
        float edgeSheen = sw.y * (0.24 + 0.76 * stSafePow(1.0 - ndv, 2.2)) * isArmor;
        float steadyGoldArmor = goldDragon * (0.04 + 0.14 * fresnel) * isArmor * steadyGoldWave;
        hdr = (rimCol * (fresnel * (0.26 + 0.28 * surge) * isArmor + steadyGoldArmor) + swCol * (edgeSheen * 0.74)) * pulseBoost;
    } else if (vPartType == 1 || vPartType == 2 || vPartType == 3 || vPartType == 8) {
        float tip = smoothstep(0.52, 0.99, vUv.y) * smoothstep(0.42, 0.84, vMeta.z);
        float tipCore = smoothstep(0.72, 0.99, vUv.y) * smoothstep(0.50, 0.86, vMeta.z);
        vec2 sw = evalDragonSweep31(vUv.x, 0.5 + (1.0 - vUv.y) * 0.45, vMeta.x);
        float isForm3Tip = smoothstep(0.65, 0.92, form) * tip * smoothstep(0.16, 0.30, goldMask) * 0.72;
        vec3 tipCol = evalDragonHdrColor(form, max(stSaturate(mix(0.36 + 0.64 * tipCore, 0.95, goldDragon)) * goldMask, isForm3Tip));
        vec3 swCol = evalSweepHdrColor(form, vUv.y, goldMask);
        float bladeFlash = sw.y * (0.30 + 0.70 * vUv.y) * (0.42 + 0.58 * fresnel);
        float steadyBlade = goldDragon * (0.06 + 0.16 * vUv.y * vUv.y) * tip * steadyGoldWave;
        hdr = (tipCol * (tip * tip * 1.36 * wave + tipCore * tipCore * 1.62 + steadyBlade + fresnel * (0.26 + 0.30 * surge) * (0.38 + 0.62 * tip))
             + swCol * (bladeFlash * 0.94)) * pulseBoost;
    } else {
        // 主龙躯 HDR：紫龙输出掠光窄锋与鳞缝电脉，常驻熔金龙附加克制的常驻鳞脊真金辉光。
        float bellyDist = abs(vUv.y - 0.5);
        float bellyMask = 1.0 - smoothstep(0.08, 0.17, bellyDist);
        float dorsalLine = smoothstep(0.28, 0.49, bellyDist);

        float scHeight = scaleTex.r;
        float scTrough = scaleTex.a * aaFade;
        float scFineSeam = stSafePow(scaleTex.a, 4.6) * aaFade;
        float scBevel = smoothstep(0.42, 0.88, scHeight) * (1.0 - scTrough * 0.90);

        float plateCoord = vUv.x * (orbit ? 40.0 : 64.0) + (bellyDist * bellyDist) * 18.0;
        float plateFrac = fract(plateCoord);
        float plateAA = orbit ? 1.0 - smoothstep(0.18, 0.65, plateFootprint) : 1.0;
        float plateTrough = plateAA * stSaturate((1.0 - smoothstep(0.0, 0.11, plateFrac)) + smoothstep(0.93, 1.0, plateFrac)) * aaFade;
        float plateFineSeam = stSafePow(plateTrough, 3.2) * 0.14;
        float plateLip = plateAA * smoothstep(0.09, 0.17, plateFrac) * (1.0 - smoothstep(0.19, 0.34, plateFrac));

        float finalTrough = mix(scTrough, plateTrough, bellyMask);
        float finalFineSeam = mix(scFineSeam, plateFineSeam, bellyMask);
        float finalBevel = mix(scBevel, plateLip * (1.0 - plateTrough), bellyMask);
        float finalHeight = mix(scHeight, mix(0.35, 0.82, plateLip), bellyMask);

        vec2 sw = evalDragonSweep31(vUv.x, vUv.y, vMeta.x);
        float fresnelSoft = stSafePow(1.0 - ndv, 2.3);

        float razorBevel = sw.y * finalBevel * (0.50 + 0.72 * fresnelSoft) * (1.0 - finalTrough * 0.94) * mix(1.0, 0.54, bellyMask) * aaFade;
        float macroBurn = smoothstep(0.32, 0.82, n0.b * 0.60 + n1.r * 0.40);
        float sweepSeamWake = finalFineSeam * sw.x * (0.58 + 0.34 * dorsalLine);
        float waveSeam = finalFineSeam * waveBand * (0.38 + 0.36 * dorsalLine) * (0.45 + 0.55 * macroBurn);

        float veinPhase = sin(vWorldRel.x * 3.6 + vWorldRel.z * 3.0 + n0.r * 7.2 + n1.g * 2.6);
        float branchMagma = smoothstep(0.958, 0.996, 1.0 - abs(veinPhase)) * smoothstep(0.44, 0.82, n0.b);
        float secondaryWave = stSafePow(0.5 + 0.5 * sin(vUv.x * 4.2 - StTime * 1.9 + n0.b * 3.0), 4.0);
        float riftMagma = branchMagma * (0.44 + 0.62 * dorsalLine + 0.35 * secondaryWave) * aaFade;

        float seamGlow = max(max(sweepSeamWake, waveSeam), riftMagma);
        // 沿巨龙背脊奔涌的细锐雷鳞电脉，强化 6m 巨龙带电张力。
        float thunderScale = orbit
            ? stSafePow(0.5 + 0.5 * sin(vUv.x * 16.0 - StTime * 5.8 + n0.r * 4.2), 6.0) * dorsalLine * finalBevel * (1.0 - finalTrough * 0.94)
            : 0.0;
        float surgeEdge = fresnel * (0.24 + 0.34 * surge + 0.18 * goldDragon) * (0.46 + 0.54 * max(waveBand, max(sw.x, goldDragon * steadyGoldWave))) * aaFade;
        // 常驻熔金龙仅在凸起鳞脊高点保留克制金芒；三态小龙皇取消满身均匀紫光，保留冷暗黑曜主躯反差
        float crestOnly = smoothstep(0.54, 0.92, finalBevel) * (1.0 - finalTrough * 0.94);
        float steadyRidgeGold = goldDragon * crestOnly * (0.06 + 0.15 * fresnelSoft) * steadyGoldWave * mix(1.0, 0.38, bellyMask);
        float steadyRidgePurple = (orbit ? (1.0 - goldDragon) : 0.0) * (1.0 - isForm3 * 0.85) * crestOnly * (0.10 + 0.18 * fresnelSoft) * dorsalLine;

        vec3 seamCol = evalDragonHdrColor(form, stSaturate(max(isForm2 * mix(0.52, 0.92, goldDragon), max(waveBand, sw.x) * 0.80 + branchMagma * 0.72)) * goldMask);
        vec3 edgeCol = evalDragonHdrColor(form, mix(0.24, 0.88, goldDragon) * goldMask);
        vec3 sweepHdrCol = evalSweepHdrColor(form, finalHeight, goldMask);

        float f3BodyCalm = mix(1.0, 0.44, isForm3);
        hdr = (seamCol * (seamGlow * 0.86 * f3BodyCalm + thunderScale * 0.95 * mix(1.0, 0.55, isForm3))
             + sweepHdrCol * (razorBevel * 1.22 * mix(1.0, 0.65, isForm3))
             + vec3(2.18, 1.26, 0.13) * steadyRidgeGold
             + vec3(0.46, 0.028, 2.08) * steadyRidgePurple
             + edgeCol * (surgeEdge * 0.52 * mix(1.0, 0.42, isForm3))) * pulseBoost;
    }

    if (orbit) {
        float detail = vPartType == 4 ? 1.14 : (vPartType == 0 ? 0.94 : 1.12);
        hdr *= mix(1.16, 1.22, goldDragon) * detail;
    }
    alpha *= guard;
    float vis2 = alpha * alpha;
    float energyGain = (vPartType == 7) ? 1.0 : (0.44 + 0.62 * vColor.r);
    hdr *= energyGain * max(DragonMeta.z, 0.0) * vis2;
    float maxCap = orbit ? 3.8 : 5.2;
    hdr = clamp(stSanitize(hdr), vec3(0.0), vec3(maxCap));
    fragColor = vec4(hdr, 0.0);
}
