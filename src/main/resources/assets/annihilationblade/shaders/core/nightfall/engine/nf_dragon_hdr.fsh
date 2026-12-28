#version 150

#moj_import <annihilationblade:st_common.glsl>

// D1 龙躯线性 HDR 自发光层
// 鳞甲主体保持暗黑，仅在龙瞳、咽喉、背棘/龙爪锋尖、31 度物理门控掠光锋线、鳞缝熔脉及外廓暗焰边输出 HDR
uniform sampler2D Sampler0;   // 场景深度图 (R32F)
uniform sampler2D Sampler1;   // nf_vfx_ink_flame.png (水墨飞白魔焰贴图)
uniform sampler2D Sampler2;   // nf_dragon_scale.png (R=高度浮雕, G=法线nx, B=法线ny, A=凹缝掩码)
uniform sampler3D Noise3D;    // GL_TEXTURE12 64^3 体积噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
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
    if (rawDepth >= 0.99995) {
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

// 深王室紫 + 古铜金三态 HDR 色板（控制绿通道防止 AgX 高亮向浅粉偏移）
vec3 evalDragonHdrColor(float form, float goldSelect) {
    vec3 cPurple = vec3(0.36, 0.012, 1.85);
    vec3 cCrimson = vec3(0.84, 0.032, 0.88);
    vec3 cMoltenGold = vec3(2.45, 0.98, 0.03);
    vec3 cAntiqueGold = vec3(2.22, 0.88, 0.04);

    vec3 f1 = mix(cPurple, cCrimson, smoothstep(0.64, 0.94, goldSelect) * 0.36);
    vec3 f2 = mix(cPurple * 0.78, cMoltenGold, smoothstep(0.20, 0.54, goldSelect));
    vec3 f3 = mix(cPurple, cAntiqueGold, smoothstep(0.52, 0.76, goldSelect));

    float t12 = smoothstep(0.18, 0.46, form);
    float t23 = smoothstep(0.56, 0.88, form);
    return mix(mix(f1, f2, t12), f3, t23);
}

// 31 度掠光窄锋 HDR 色板（与 Body Pass 同源三态分离：一态冷银幽紫不含金，二态熔金，三态深紫+古金）
vec3 evalSweepHdrColor(float form, float ridgeBias, float goldMask) {
    vec3 cF1 = mix(vec3(0.54, 0.04, 2.15), vec3(1.15, 0.58, 2.55), smoothstep(0.55, 0.95, ridgeBias));
    vec3 cF2 = mix(vec3(2.15, 0.78, 0.04), vec3(2.85, 1.48, 0.16), smoothstep(0.55, 0.95, ridgeBias));
    vec3 cF3 = mix(vec3(0.56, 0.025, 2.10), vec3(2.55, 1.08, 0.06), smoothstep(0.42, 0.84, ridgeBias) * goldMask);

    float t12 = smoothstep(0.18, 0.46, form);
    float t23 = smoothstep(0.56, 0.88, form);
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

    vec2 scaleUv = vec2(vUv.y * 2.5, vUv.x * 13.5);
    vec2 dScaleFoot = max(abs(dFdx(scaleUv)), abs(dFdy(scaleUv)));
    float scaleLod = clamp(log2(max(max(dScaleFoot.x, dScaleFoot.y) * 512.0, 1.0)) * 0.85, 0.0, 3.0);
    vec4 scaleTex = textureLod(Sampler2, scaleUv, scaleLod);

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneLinZ = evalLinearDepth(screenUv);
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

    if (vViewDist > sceneLinZ + 0.08) {
        discard;
    }

    float alpha = stSaturate(vColor.a * DragonMeta.x);
    if (alpha <= 0.004) {
        discard;
    }

    float form = (DragonMeta.y >= 0.0) ? stSaturate(DragonMeta.y) : stSaturate(vColor.g);
    vec3 n = normalize(vWorldNorm);
    if (!gl_FrontFacing) {
        n = -n;
    }
    vec3 viewDir = normalize(-vWorldRel);
    float ndv = abs(dot(n, viewDir));
    float fresnel = stSafePow(1.0 - ndv, 4.0);

    float surge = smoothstep(0.45, 0.95, vMeta.y);
    float goldMask = stSaturate(vColor.b);
    float flowSin = 0.5 + 0.5 * sin(vUv.x * 7.5 - StTime * (2.6 + surge * 2.0) + vMeta.x * 6.28318);
    float waveBand = stSafePow(flowSin, 8.5);
    float wave = 0.48 + 0.78 * waveBand;
    float pulseBoost = mix(1.0, 1.36, surge);

    vec3 hdr = vec3(0.0);

    if (vPartType == 7) {
        // V4 静态雕塑龙首线性 HDR 层：固定频率呼吸相位 + 局部轴向行波 + 全套冠刃角锋 + 古金王冠纹 + 炽瞳与咽喉鼻息
        float headSurge = stSaturate(HeadState.x);
        float headGold = stSaturate(HeadState.z);
        float axialU = stSaturate(vUv.x);
        float phaseOff = HeadState.y * 6.28318;
        float globalBreath = 0.5 + 0.5 * sin(StTime * 2.10 + phaseOff);
        float headWaveBand = stSafePow(0.5 + 0.5 * sin(axialU * 4.8 - StTime * 2.75 + phaseOff), 3.2);
        float breathLevel = mix(0.22 + 0.78 * stSafePow(globalBreath, 1.25), 0.58 + 0.42 * globalBreath, headSurge * 0.72);
        float headWave = mix(0.28, 1.48, clamp(breathLevel * 0.62 + headWaveBand * 0.58, 0.0, 1.0));
        float headBoost = mix(1.0, 1.30, headSurge);
        float em = stSaturate(vMeta.y);
        float isForm2 = smoothstep(0.24, 0.46, form) * (1.0 - smoothstep(0.58, 0.82, form));

        if (vMatClass == 5) {
            vec3 eyeOuter = mix(vec3(1.05, 0.055, 3.10), vec3(2.65, 0.96, 0.04), isForm2);
            vec3 eyeCore = mix(vec3(2.25, 0.56, 4.45), vec3(4.35, 2.45, 0.26), isForm2);
            float coreMix = smoothstep(0.36, 0.92, em);
            hdr = mix(eyeOuter, eyeCore, coreMix) * (0.50 + 0.86 * em) * (0.64 + 0.68 * breathLevel) * headBoost;
        } else if (vMatClass == 6) {
            vec3 trailCol = evalDragonHdrColor(form, 0.34 * headGold);
            hdr = trailCol * (0.48 + 1.45 * headWave) * headBoost;
        } else if (vMatClass == 7) {
            float boil = 0.72 + 0.44 * stSafePow(nfA.g * 0.5 + nfB.r * 0.5, 2.0);
            vec3 throatHdr = mix(vec3(0.56, 0.016, 2.20), vec3(2.25, 0.78, 0.03), isForm2);
            hdr = throatHdr * (smoothstep(0.04, 0.32, em) * 1.25 * boil * (0.38 + 1.05 * breathLevel)) * headBoost;
        } else if (vMatClass == 2) {
            float tip = smoothstep(0.44, 0.97, vMeta.z);
            float tipCore = smoothstep(0.70, 0.99, vMeta.z);
            vec3 tipCol = evalDragonHdrColor(form, (0.24 + 0.72 * tipCore) * headGold);
            float baseGlow = (tip * tip * 1.28 + tipCore * tipCore * 1.65) * headWave;
            float rimPart = fresnel * (0.14 + 0.28 * headSurge) * (0.26 + 0.74 * tip) * (0.35 + 0.85 * breathLevel);
            hdr = tipCol * (baseGlow + rimPart) * headBoost;
        } else if (vMatClass == 3) {
            float goldActive = smoothstep(0.24, 0.46, form) * headGold;
            vec3 goldRich = mix(vec3(0.44, 0.015, 1.88), vec3(2.40, 0.84, 0.02), goldActive);
            float ridgeTone = 0.56 + 0.44 * vMeta.z;
            float breathPulse = 0.20 + 0.95 * clamp(breathLevel * 0.55 + headWaveBand * 0.55, 0.0, 1.0);
            hdr = goldRich * (ridgeTone * breathPulse * mix(0.56, 0.88, goldActive) + fresnel * 0.18 * breathLevel) * headBoost;
        } else if (vMatClass == 1) {
            float ridgeW = smoothstep(0.48, 0.84, vMeta.z);
            float veinPhase = sin(axialU * 14.0 + vWorldRel.x * 2.8 + n0.r * 5.8 + n1.g * 2.4);
            float skullVein = smoothstep(0.950, 0.996, 1.0 - abs(veinPhase)) * smoothstep(0.38, 0.76, n0.b);
            vec3 ridgeCol = evalDragonHdrColor(form, (0.18 + 0.54 * headWaveBand) * headGold);
            float ridgeBreath = ridgeW * (0.02 + 0.16 * headWaveBand) * breathLevel;
            float veinGlow = skullVein * (0.18 + 1.25 * headWaveBand * (0.35 + 0.65 * breathLevel)) * aaFade;
            float rimGlow = fresnel * (0.16 + 0.30 * headSurge) * (0.30 + 0.92 * breathLevel);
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
            float slitCore = exp(-pow((vUv.x - 0.5) * 3.0, 2.0) - pow((vUv.y - 0.5) * 5.2, 2.0));
            float lidMask = 1.0 - smoothstep(0.45, 0.92, eyeR);
            vec3 eyeOuter = (form > 0.28) ? vec3(2.45, 0.88, 0.04) : vec3(0.95, 0.06, 2.85);
            vec3 eyeCore = (form > 0.28) ? vec3(4.10, 2.25, 0.20) : vec3(1.95, 0.36, 4.05);
            hdr = mix(eyeOuter, eyeCore, stSaturate(slitCore * 1.15)) * (lidMask * (0.35 + 0.85 * slitCore)) * (0.96 + 0.22 * waveBand) * pulseBoost;
        } else if (vMeta.z > 0.70) {
            float throatGrad = smoothstep(0.20, 0.92, vUv.y);
            float boil = 0.70 + 0.42 * stSafePow(nfA.g * 0.5 + nfB.r * 0.5, 2.0);
            vec3 deepHdr = (form > 0.30 && form < 0.70)
                ? vec3(1.95, 0.66, 0.03)
                : vec3(0.44, 0.014, 1.75);
            hdr = deepHdr * (0.90 * boil * throatGrad) * pulseBoost;
        } else {
            float tip = smoothstep(0.34, 0.98, vUv.y);
            vec3 whiskCol = evalDragonHdrColor(form, (0.52 + 0.45 * tip) * goldMask);
            hdr = whiskCol * (0.12 + 1.32 * tip * tip) * wave * pulseBoost;
        }
    } else if (vPartType == 6) {
        // 3D 龙爪臂甲与护肩甲：保留深黑轮廓，仅掠射边光与 31 度同步掠光锋线亮起
        float isArmor = smoothstep(0.22, 0.34, vMeta.z) * (1.0 - smoothstep(0.74, 0.84, vMeta.z));
        vec2 sw = evalDragonSweep31(vUv.x, 0.5 + (1.0 - vUv.y) * 0.42, vMeta.x);
        vec3 rimCol = evalDragonHdrColor(form, (0.24 + 0.46 * max(waveBand, sw.x)) * goldMask);
        vec3 swCol = evalSweepHdrColor(form, 0.62, goldMask);
        float edgeSheen = sw.y * (0.22 + 0.78 * stSafePow(1.0 - ndv, 2.2)) * isArmor;
        hdr = (rimCol * (fresnel * (0.24 + 0.30 * surge) * isArmor) + swCol * (edgeSheen * 0.72)) * pulseBoost;
    } else if (vPartType == 1 || vPartType == 2 || vPartType == 3) {
        // 背棘、五刃尾鳍、肘棘刃与五指弯勾龙爪：根部黑曜，锋尖炽烈紫金并随 31 度掠光同步流刃
        float tip = smoothstep(0.52, 0.99, vUv.y) * smoothstep(0.42, 0.84, vMeta.z);
        float tipCore = smoothstep(0.70, 0.99, vUv.y) * smoothstep(0.50, 0.86, vMeta.z);
        vec2 sw = evalDragonSweep31(vUv.x, 0.5 + (1.0 - vUv.y) * 0.45, vMeta.x);
        vec3 tipCol = evalDragonHdrColor(form, (0.34 + 0.66 * tipCore) * goldMask);
        vec3 swCol = evalSweepHdrColor(form, vUv.y, goldMask);
        float bladeFlash = sw.y * (0.26 + 0.74 * vUv.y) * (0.40 + 0.60 * fresnel);
        hdr = (tipCol * (tip * tip * 1.38 * wave + tipCore * tipCore * 1.65 + fresnel * (0.20 + 0.30 * surge) * (0.35 + 0.65 * tip))
             + swCol * (bladeFlash * 0.88)) * pulseBoost;
    } else {
        // 主龙躯：主体保持深黑曜鳞甲与暗铁腹甲，仅 31 度窄脊棱金属掠光、细窄核心鳞缝微脉与有机龙血裂纹输出 HDR
        float bellyDist = abs(vUv.y - 0.5);
        float bellyMask = 1.0 - smoothstep(0.08, 0.17, bellyDist);
        float dorsalLine = smoothstep(0.28, 0.49, bellyDist);

        float scHeight = scaleTex.r;
        float scTrough = scaleTex.a * aaFade;
        float scFineSeam = stSafePow(scaleTex.a, 4.6) * aaFade;
        float scBevel = smoothstep(0.46, 0.88, scHeight) * (1.0 - scTrough * 0.92);

        float plateCoord = vUv.x * 64.0 + (bellyDist * bellyDist) * 18.0;
        float plateFrac = fract(plateCoord);
        float plateTrough = stSaturate((1.0 - smoothstep(0.0, 0.11, plateFrac)) + smoothstep(0.93, 1.0, plateFrac)) * aaFade;
        float plateFineSeam = stSafePow(plateTrough, 3.2) * 0.14;
        float plateLip = smoothstep(0.09, 0.17, plateFrac) * (1.0 - smoothstep(0.19, 0.34, plateFrac));

        float finalTrough = mix(scTrough, plateTrough, bellyMask);
        float finalFineSeam = mix(scFineSeam, plateFineSeam, bellyMask);
        float finalBevel = mix(scBevel, plateLip * (1.0 - plateTrough), bellyMask);
        float finalHeight = mix(scHeight, mix(0.35, 0.82, plateLip), bellyMask);

        vec2 sw = evalDragonSweep31(vUv.x, vUv.y, vMeta.x);
        float fresnelSoft = stSafePow(1.0 - ndv, 2.4);

        // 1. 窄脊棱金属掠光锋线（仅亮在凸起鳞棱与腹甲窄前唇，凹槽压黑）
        float razorBevel = sw.y * finalBevel * (0.48 + 0.72 * fresnelSoft) * (1.0 - finalTrough * 0.95) * mix(1.0, 0.52, bellyMask) * aaFade;
        // 2. 掠光尾迹与轴向呼吸波唤醒的细窄核心鳞缝微脉
        float macroBurn = smoothstep(0.32, 0.82, n0.b * 0.60 + n1.r * 0.40);
        float sweepSeamWake = finalFineSeam * sw.x * (0.58 + 0.34 * dorsalLine);
        float waveSeam = finalFineSeam * waveBand * (0.36 + 0.36 * dorsalLine) * (0.45 + 0.55 * macroBurn);
        // 3. 克制的有机分叉龙血裂纹
        float veinPhase = sin(vWorldRel.x * 3.6 + vWorldRel.z * 3.0 + n0.r * 7.2 + n1.g * 2.6);
        float branchMagma = smoothstep(0.962, 0.996, 1.0 - abs(veinPhase)) * smoothstep(0.46, 0.82, n0.b);
        float secondaryWave = stSafePow(0.5 + 0.5 * sin(vUv.x * 4.2 - StTime * 1.9 + n0.b * 3.0), 4.0);
        float riftMagma = branchMagma * (0.42 + 0.62 * dorsalLine + 0.35 * secondaryWave) * aaFade;

        float seamGlow = max(max(sweepSeamWake, waveSeam), riftMagma);
        float surgeEdge = fresnel * (0.18 + 0.32 * surge) * (0.42 + 0.58 * max(waveBand, sw.x)) * aaFade;

        vec3 seamCol = evalDragonHdrColor(form, stSaturate(max(waveBand, sw.x) * 0.80 + branchMagma * 0.72) * goldMask);
        vec3 edgeCol = evalDragonHdrColor(form, 0.24 * goldMask);
        vec3 sweepHdrCol = evalSweepHdrColor(form, finalHeight, goldMask);

        hdr = (seamCol * (seamGlow * 0.78)
             + sweepHdrCol * (razorBevel * 1.18)
             + edgeCol * (surgeEdge * 0.54)) * pulseBoost;
    }

    float vis2 = alpha * alpha;
    float energyGain = (vPartType == 7) ? 1.0 : (0.42 + 0.64 * vColor.r);
    hdr *= energyGain * max(DragonMeta.z, 0.0) * vis2;
    hdr = clamp(stSanitize(hdr), vec3(0.0), vec3(5.6));
    fragColor = vec4(hdr, 0.0);
}
