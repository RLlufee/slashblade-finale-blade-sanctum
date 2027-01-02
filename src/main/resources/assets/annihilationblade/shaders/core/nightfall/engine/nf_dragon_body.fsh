#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:nf_presence_math.glsl>

// D1 龙躯本体着色器（实体写入共享 D24，外廓暗焰在 depthMask=false 通道绘制）
// 材质：黑曜/赤金龙鳞 PBR 浮雕与切线法线贴图 + 腹甲横叠片 + 31 度物理门控掠光 + 能量守恒 GGX
uniform sampler2D Sampler0;   // 场景深度图 (R32F)
uniform sampler2D Sampler1;   // nf_vfx_ink_flame.png (水墨飞白魔焰贴图)
uniform sampler2D Sampler2;   // nf_dragon_scale.png (R=高度浮雕, G=法线nx, B=法线ny, A=凹缝掩码)
uniform sampler3D Noise3D;    // GL_TEXTURE12 64^3 体积噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float NearVisibility; // 常驻近距批次的可见度，常规绘制为 1
uniform float StTime;
uniform vec4 DragonMeta;      // x=全局不透明度, y=形态覆盖(<0使用顶点值), z=环境光倍率, w=是否有Noise3D
uniform vec4 HeadState;       // x=爆发强度01, y=实例种子01, z=古金掩码01, w=仅写深度PrePass(>0.5)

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

float ggxDistribution(float ndh, float rough) {
    float a = max(rough * rough, 0.026);
    float a2 = a * a;
    float denom = ndh * ndh * (a2 - 1.0) + 1.0;
    return min(a2 / max(ST_PI * denom * denom, 1.0e-5), 6.2);
}

vec3 fresnelSchlick(float cosTheta, vec3 f0) {
    return f0 + (vec3(1.0) - f0) * stSafePow(1.0 - stSaturate(cosTheta), 5.0);
}

// 暗夜冷穹顶与地平反光解析环境反射
vec3 evalObsidianIbl(vec3 reflDir, float rough, float form) {
    float ry = reflDir.y;
    vec3 abyssFloor = vec3(0.0018, 0.0009, 0.0058);
    vec3 horizonCold = vec3(0.042, 0.009, 0.125);
    vec3 horizonGold = vec3(0.18, 0.105, 0.016);
    vec3 horizonGlow = (form < 0.22)
        ? horizonCold
        : mix(horizonCold, horizonGold, smoothstep(0.24, 0.48, form) * (1.0 - smoothstep(0.65, 0.92, form)));
    vec3 skyDome = vec3(0.036, 0.046, 0.105);
    vec3 zenithBand = vec3(0.24, 0.28, 0.48);

    float upMask = smoothstep(-0.20, 0.56, ry);
    float hBand = exp(-nfSquare((ry - 0.04) / max(0.15 + rough * 0.24, 0.15)));
    float specStreak = exp(-nfSquare((ry - 0.50) / max(0.11 + rough * 0.25, 0.11)))
                     * (0.56 + 0.44 * sin(reflDir.x * 3.4 + reflDir.z * 2.8));

    vec3 env = mix(abyssFloor, skyDome, upMask)
             + horizonGlow * (hBand * (0.54 - rough * 0.22))
             + zenithBand * (specStreak * (0.56 - rough * 0.26));
    return max(env, vec3(0.0));
}

// 熔金龙鳞专用金属环境反射（压暗低角环境保留重甲对比，仅在高角掠射带反射真金高光）
vec3 evalGoldDragonIbl(vec3 reflDir, float rough) {
    float ry = reflDir.y;
    vec3 lowGlow = vec3(0.008, 0.004, 0.001);
    vec3 midGold = vec3(0.115, 0.065, 0.010);
    vec3 zenithGold = vec3(0.76, 0.50, 0.11);
    float upMask = smoothstep(-0.18, 0.58, ry);
    float hBand = exp(-nfSquare((ry - 0.06) / max(0.14 + rough * 0.22, 0.14)));
    float streak = exp(-nfSquare((ry - 0.48) / max(0.09 + rough * 0.20, 0.09)))
                 * (0.56 + 0.44 * sin(reflDir.x * 3.0 - reflDir.z * 2.4));
    vec3 env = mix(lowGlow, midGold, upMask)
             + vec3(0.14, 0.082, 0.012) * (hBand * (0.48 - rough * 0.20))
             + zenithGold * (streak * (0.72 - rough * 0.28));
    return max(env, vec3(0.0));
}

// 三态分离色板：一态不含暖金，二态真金主锋，三态王室紫为主辅以古金点缀
vec3 evalDragonAccent(float form, float goldSelect) {
    vec3 cRoyalPurple = vec3(0.42, 0.025, 1.82);
    vec3 cCrimsonViolet = vec3(0.92, 0.042, 0.88);
    vec3 f1 = mix(cRoyalPurple, cCrimsonViolet, smoothstep(0.66, 0.95, goldSelect) * 0.36);
    if (form < 0.22) {
        return f1;
    }
    vec3 cMoltenGold = vec3(2.35, 1.38, 0.14);
    vec3 cAntiqueGold = vec3(2.14, 1.24, 0.14);
    vec3 f2 = mix(cRoyalPurple * 0.82, cMoltenGold, smoothstep(0.18, 0.52, goldSelect));
    vec3 f3 = mix(cRoyalPurple, cAntiqueGold, smoothstep(0.38, 0.68, goldSelect));

    float t12 = smoothstep(0.22, 0.46, form);
    float t23 = smoothstep(0.58, 0.88, form);
    return mix(mix(f1, f2, t12), f3, t23);
}

// 31 度掠光金属光泽三态色板（一态冷银幽紫不含金，二态亮金，三态紫银混金）
vec3 evalSweepSatinColor(float form, float ridgeBias, float goldMask) {
    vec3 cCoolSilverViolet = vec3(0.68, 0.56, 1.24);
    if (form < 0.22) {
        return cCoolSilverViolet;
    }
    vec3 cMoltenSheen = vec3(1.56, 1.02, 0.22);
    vec3 cRoyalGoldMix = mix(vec3(0.68, 0.42, 1.22), vec3(1.42, 0.90, 0.20), smoothstep(0.45, 0.88, ridgeBias) * goldMask);

    float t12 = smoothstep(0.22, 0.46, form);
    float t23 = smoothstep(0.58, 0.88, form);
    return mix(mix(cCoolSilverViolet, cMoltenSheen, t12), cRoyalGoldMix, t23);
}

// 31 度对称斜向掠光波（固定周期约 2.7 秒，不随爆发切频）
// 返回：x=宽幅丝缎掠光包络, y=窄锋棱线包络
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
    // 裁剪前统一计算屏幕导数，显式层级采样留在可见片元路径。
    vec2 dUv = fwidth(vUv);
    float uvFootprint = max(dUv.x, dUv.y);
    float worldStep = length(fwidth(vWorldRel));
    float aaFade = (1.0 - smoothstep(0.024, 0.115, uvFootprint))
                 * (1.0 - smoothstep(0.026, 0.125, worldStep));

    // 常驻巨龙沿脊平铺龙鳞密度；三态小龙皇适度放宽至 14.5 消除白昼高频马赛克噪点，一/二态保持 22.0 不变
    bool orbit = DragonMeta.y < -0.5;
    float preForm = (DragonMeta.y >= 0.0) ? stSaturate(DragonMeta.y) : stSaturate(vColor.g);
    float f3OrbitScale = orbit ? smoothstep(0.65, 0.92, preForm) : 0.0;
    vec2 scaleUv = vec2(
        vUv.y * (orbit ? mix(3.2, 2.6, f3OrbitScale) : 2.5),
        vUv.x * (orbit ? mix(22.0, 14.5, f3OrbitScale) : 13.5)
    );
    vec3 dp1 = dFdx(vWorldRel);
    vec3 dp2 = dFdy(vWorldRel);
    vec2 dScale1 = dFdx(scaleUv);
    vec2 dScale2 = dFdy(scaleUv);

    float plateFootprint = fwidth(vUv.x * (orbit ? 40.0 : 26.0) + nfSquare(vUv.y - 0.5) * 18.0);
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneLinZ = evalLinearDepth(screenUv);
    // 侧鳍和尾鳍的闭合截面有一致外法线，其余开放式鳞甲保留双面。
    bool backFin = orbit && !gl_FrontFacing && (vPartType == 8 || vPartType == 2);
    if (backFin || vViewDist > sceneLinZ + 0.08) {
        discard;
    }

    float form = (DragonMeta.y >= 0.0) ? stSaturate(DragonMeta.y) : stSaturate(vColor.g);
    float alpha = stSaturate(stSanitize1(vColor.a * DragonMeta.x));
    float guard = nfReticleVisibility(gl_FragCoord.xy, OutSize, vViewDist, NearVisibility);
    if (guard == 0.0 || alpha <= 0.004) {
        discard;
    }

    // F5 近距两步表层透化 Depth Pre-Pass：裁剪后直接返回，仅写入前景共享 D24 深度
    if (HeadState.w > 0.5) {
        fragColor = vec4(0.0);
        return;
    }

    alpha *= guard;
    float scaleLod = nfMip(dScale1, dScale2, vec2(textureSize(Sampler2, 0)));
    vec4 scaleTex = textureLod(Sampler2, scaleUv, scaleLod);
    float hasTex = DragonMeta.w;

    vec3 baseP = vWorldRel * 0.85 + vec3(vMeta.x * 3.7, -StTime * 0.08, vMeta.x * 2.1);
    vec4 n0 = sampleNoise3(baseP, hasTex);
    vec4 n1 = sampleNoise3(baseP * 2.35 + vec3(n0.g * 0.35, -n0.r * 0.28, 0.42), hasTex);

    vec3 flameP = vec3(vUv.x * 4.6 + StTime * 0.65 + vMeta.x * 2.3, vUv.y * 2.1 - StTime * 1.45, vMeta.x * 4.1);
    vec4 nfA = sampleNoise3(flameP * 0.55, hasTex);
    vec4 nfB = sampleNoise3(flameP * 1.30 + vec3(nfA.r * 0.45, -nfA.g * 0.35, 0.31), hasTex);

    vec2 inkFlameUv = vec2(
        fract(vUv.x * 3.8 - StTime * 0.62 + vMeta.x * 1.7 + (nfA.r - 0.5) * 0.08),
        clamp(1.0 - vUv.y + (nfB.g - 0.5) * 0.07, 0.01, 0.99)
    );
    vec4 inkFlameTex = textureLod(Sampler1, inkFlameUv, 0.0);

    vec3 N0 = nfUnit(vWorldNorm, vec3(0.0, 1.0, 0.0));
    if (!gl_FrontFacing) {
        N0 = -N0;
    }
    vec3 V = nfUnit(-vWorldRel, vec3(0.0, 0.0, 1.0));
    float ndv0 = abs(dot(N0, V));

    // 外廓手绘水墨狂舞魔焰幕（PART_AURA_FLAME = 5），在 depthMask=false 通道绘制
    if (vPartType == 5) {
        float endFade = smoothstep(0.02, 0.12, vUv.x) * (1.0 - smoothstep(0.86, 0.99, vUv.x));
        float rootFade = smoothstep(0.0, 0.08, vUv.y);
        float tipFade = 1.0 - smoothstep(0.26, 0.95, vUv.y);
        float viewGrazing = smoothstep(0.08, 0.32, ndv0);
        float surgeBoost = 0.86 + 0.28 * vMeta.y;
        float bodyMask = max(inkFlameTex.a, inkFlameTex.r * 0.95) * endFade * rootFade * tipFade * viewGrazing;
        float flameAlpha = stSaturate(bodyMask * 0.88 * alpha * surgeBoost);
        if (flameAlpha <= 0.015) {
            discard;
        }
        vec3 rimCol = evalDragonAccent(form, stSaturate(0.24 + 0.64 * inkFlameTex.b) * stSaturate(vColor.b));
        vec3 inkCol = vec3(0.0009, 0.0004, 0.0028) * (0.75 + 0.32 * inkFlameTex.r)
                    + rimCol * (stSafePow(inkFlameTex.g, 1.8) * 0.14);
        fragColor = vec4(stSanitize(inkCol * flameAlpha), flameAlpha);
        return;
    }

    vec3 T, B;
    stSafeOrthoBasis(N0, T, B);

    float surge = smoothstep(0.45, 0.95, vMeta.y);
    float goldMask = (form < 0.22) ? 0.0 : stSaturate(vColor.b);
    float isForm2 = smoothstep(0.24, 0.46, form) * (1.0 - smoothstep(0.62, 0.86, form));
    float isForm3 = smoothstep(0.65, 0.92, form);
    // 常驻二态右侧熔金龙开关（左紫龙与一态/三态为 0）
    float goldDragon = (orbit ? 1.0 : 0.0) * isForm2 * smoothstep(0.45, 0.85, goldMask);
    float steadyGoldWave = 0.60 + 0.40 * sin(vUv.x * 6.5 - StTime * 1.95 + vMeta.x * 6.28318);

    float wavePhase = vUv.x * 7.5 - (orbit ? StTime * 2.85 + surge * 0.48 : StTime * (2.6 + surge * 2.0)) + vMeta.x * 6.28318;
    float wavePulse = stSafePow(0.5 + 0.5 * sin(wavePhase), 8.0);
    float energyWave = 0.28 + 0.72 * wavePulse;
    float pulseBoost = mix(1.0, 1.32, surge);

    vec3 keyDir = normalize(vec3(0.44, 0.82, 0.36));
    vec3 fillDir = normalize(vec3(0.68, 0.32, -0.34));
    vec3 topFillDir = normalize(vec3(-0.22, 0.94, 0.24));
    vec3 rimDir = normalize(vec3(-0.66, 0.26, -0.70));
    vec3 underDir = normalize(vec3(0.0, -1.0, 0.15));

    vec3 color = vec3(0.0);

    if (vPartType == 7) {
        // V4 静态雕塑龙首：固定频率呼吸相位，二态熔金龙首切换为赤金锻甲与真金冠角
        float headSurge = stSaturate(HeadState.x);
        float headGold = (form < 0.22) ? 0.0 : stSaturate(HeadState.z);
        float goldHead = isForm2 * smoothstep(0.45, 0.85, headGold);
        float axialU = stSaturate(vUv.x);
        float phaseOff = HeadState.y * 6.28318;
        float globalBreath = 0.5 + 0.5 * sin(StTime * 2.10 + phaseOff);
        float axialPulse = stSafePow(0.5 + 0.5 * sin(axialU * 4.8 - StTime * 2.75 + phaseOff), 3.2);
        float breathLevel = mix(0.22 + 0.78 * stSafePow(globalBreath, 1.25), 0.58 + 0.42 * globalBreath, headSurge * 0.72);
        float headWave = mix(0.28, 1.20, clamp(breathLevel * 0.65 + axialPulse * 0.55, 0.0, 1.0));
        float headBoost = mix(1.0, 1.28, headSurge);

        vec3 matLinear = pow(max(vColor.rgb, vec3(1.0e-5)), vec3(2.2));
        float roughBase = clamp(vUv.y, 0.14, 0.78);
        float stoneVar = mix(0.84, 1.20, n0.r * 0.62 + n1.g * 0.38);
        float bumpAmp = (vMatClass == 0 || vMatClass >= 5) ? 0.02 : 0.062;
        vec3 N = nfUnit(N0 + T * ((n1.r - 0.5) * bumpAmp * aaFade) + B * ((n1.g - 0.5) * bumpAmp * aaFade), N0);
        float ndv = max(abs(dot(N, V)), 0.02);
        vec3 R = reflect(-V, N);

        vec3 Hk = nfUnit(keyDir + V, keyDir);
        vec3 Hf = nfUnit(fillDir + V, fillDir);
        vec3 Hr = nfUnit(rimDir + V, rimDir);
        float ndlK = stSaturate(dot(N, keyDir));
        float ndlF = stSaturate(dot(N, fillDir));
        float ndlT = stSaturate(dot(N, topFillDir));
        float ndlR = stSaturate(dot(N, rimDir));
        float ndlU = stSaturate(dot(N, underDir));
        float ridgeLine = stSafePow(1.0 - ndv, 3.0);

        if (vMatClass == 5) {
            float em = stSaturate(vMeta.y);
            vec3 eyePurple = mix(vec3(0.62, 0.045, 1.98), vec3(1.88, 1.08, 2.72), smoothstep(0.30, 0.94, em));
            vec3 eyeGold = mix(vec3(1.96, 1.14, 0.12), vec3(2.85, 2.18, 0.56), smoothstep(0.30, 0.94, em));
            float eyeGoldMix = max(isForm2 * headGold, isForm3 * smoothstep(0.16, 0.30, headGold) * 0.92);
            vec3 eyeCol = mix(eyePurple, eyeGold, eyeGoldMix);
            color = eyeCol * (0.68 + 0.52 * breathLevel) * headBoost;
        } else if (vMatClass == 6) {
            vec3 trailCol = evalDragonAccent(form, mix(0.34, 0.85, goldHead) * headGold);
            color = mix(matLinear * 0.62, trailCol * 1.08, 0.86) * (0.55 + 0.72 * headWave) * headBoost;
        } else if (vMatClass == 7) {
            float em = stSaturate(vMeta.y);
            float boil = 0.74 + 0.36 * (nfA.g * 0.5 + nfB.r * 0.5);
            vec3 throatCol = mix(vec3(0.52, 0.032, 1.72), vec3(1.88, 1.08, 0.12), isForm2 * headGold);
            color = mix(matLinear * 0.38, throatCol * (0.90 * boil * (0.48 + 0.76 * breathLevel)), smoothstep(0.06, 0.34, em)) * headBoost;
        } else {
            float isCavity = (vMatClass == 0) ? 1.0 : 0.0;
            float isHorn = (vMatClass == 2) ? 1.0 : 0.0;
            float isGold = (vMatClass == 3) ? 1.0 : 0.0;
            float isTooth = (vMatClass == 4) ? 1.0 : 0.0;
            float isForm3Head = smoothstep(0.65, 0.92, form);
            float goldActive = mix(smoothstep(0.24, 0.46, form) * headGold, clamp(headGold * 2.25, 0.0, 0.84), isForm3Head);

            float ridgeWeight = stSaturate(vMeta.z);
            vec3 royalTint = mix(vec3(0.92, 0.80, 1.24), vec3(1.18, 0.96, 0.68), goldHead * 0.78);
            vec3 darkSkullAlbedo = matLinear * royalTint * stoneVar * mix(0.42, 0.14, isCavity);
            // 熔金龙首颅骨主甲采用黑曜墨金底色，依靠眉脊与金冠高光建立体积反差。
            vec3 goldSkullAlbedo = mix(vec3(0.024, 0.012, 0.003), vec3(0.165, 0.095, 0.014), smoothstep(0.24, 0.88, ridgeWeight * 0.68 + n0.r * 0.32))
                                 * stoneVar * mix(1.0, 0.16, isCavity);
            vec3 albedo = mix(darkSkullAlbedo, goldSkullAlbedo, goldHead * (1.0 - isCavity) * (1.0 - isTooth));
            vec3 f0 = mix(
                mix(vec3(0.15, 0.12, 0.28), vec3(0.018, 0.016, 0.030), isCavity),
                mix(vec3(0.46, 0.28, 0.06), vec3(0.88, 0.60, 0.14), smoothstep(0.35, 0.85, ridgeWeight)),
                goldHead * (1.0 - isCavity) * (1.0 - isTooth)
            );
            float rough = mix(roughBase * mix(0.68, 1.0, isCavity), 0.21, goldHead * (1.0 - isCavity) * (1.0 - isTooth));

            if (isGold > 0.5) {
                vec3 sealedIron = vec3(0.020, 0.016, 0.044) * stoneVar;
                vec3 warmGold = vec3(0.58, 0.34, 0.044) * stoneVar;
                albedo = mix(sealedIron, warmGold, goldActive);
                f0 = mix(vec3(0.24, 0.22, 0.38), vec3(0.96, 0.70, 0.18), goldActive);
                rough = mix(0.22, 0.16, goldActive);
            } else if (isTooth > 0.5) {
                albedo = matLinear * stoneVar * 0.62;
                f0 = vec3(0.36, 0.36, 0.46);
                rough = 0.20;
            } else if (isHorn > 0.5) {
                vec3 darkHorn = matLinear * royalTint * stoneVar * 0.42;
                vec3 goldHorn = mix(vec3(0.048, 0.024, 0.004), vec3(0.62, 0.36, 0.048), smoothstep(0.32, 0.96, ridgeWeight)) * stoneVar;
                albedo = mix(darkHorn, goldHorn, goldHead);
                f0 = mix(vec3(0.18, 0.13, 0.32), vec3(0.90, 0.64, 0.16), goldHead);
                rough = mix(0.25, 0.17, goldHead);
            }

            float specK = ggxDistribution(stSaturate(dot(N, Hk)), rough) * 0.17;
            float specF = ggxDistribution(stSaturate(dot(N, Hf)), max(rough * 0.90, 0.15)) * 0.085;
            float specR = ggxDistribution(stSaturate(dot(N, Hr)), max(rough * 0.84, 0.14)) * 0.135;
            vec3 F = fresnelSchlick(ndv, f0);
            vec3 ibl = mix(evalObsidianIbl(R, rough, form), evalGoldDragonIbl(R, rough), max(goldHead * (1.0 - isCavity), isGold * goldActive));
            vec3 specTint = mix(vec3(0.84, 0.84, 1.12), vec3(1.54, 1.12, 0.38), max(goldHead, isGold * goldActive));

            float veinPhase = sin(axialU * 14.0 + vWorldRel.x * 2.8 + n0.r * 5.8 + n1.g * 2.4);
            float skullVein = smoothstep(0.942, 0.994, 1.0 - abs(veinPhase)) * smoothstep(0.36, 0.76, n0.b) * (1.0 - isCavity) * (1.0 - isTooth);
            float armorBreath = ((1.0 - isHorn) * (1.0 - isGold) * (1.0 - isCavity) * (1.0 - isTooth))
                              * (smoothstep(0.42, 0.84, ridgeWeight) * (0.14 * goldHead + axialPulse * breathLevel * 0.14)
                                 + skullVein * (0.16 + 0.68 * axialPulse * (0.35 + 0.65 * breathLevel)));
            float hornTip = smoothstep(0.40, 0.96, ridgeWeight) * isHorn;
            float goldBreath = isGold * (0.12 + 0.34 * headWave);

            float headGoldBase = mix(0.20, 0.78, goldHead);
            float f3HornBoost = isForm3Head * max(hornTip * 0.74, isGold * 0.82) * smoothstep(0.16, 0.30, headGold);
            vec3 accent = evalDragonAccent(form, max(stSaturate(headGoldBase + 0.76 * hornTip + 0.60 * isGold) * headGold, f3HornBoost));
            vec3 throatBounce = evalDragonAccent(form, mix(0.34, 0.82, goldHead) * headGold) * (ndlU * mix(0.022, 0.095, isTooth) * (1.0 - isCavity));

            color = albedo * (0.42 + 1.18 * ndlK + 0.48 * ndlF + 0.30 * ndlT + 0.42 * ndlR)
                  + ibl * F * mix(1.48, 0.32, isCavity)
                  + specTint * F * (specK * (0.36 + ndlK) + specF * (0.24 + ndlF) + specR * (0.30 + ndlR))
                  + throatBounce
                  + accent * ((hornTip * 0.48 * headWave + goldBreath + armorBreath) * headBoost
                              + ridgeLine * mix(0.16, 0.032, isTooth) * (1.0 - isCavity) * (0.45 + 0.75 * breathLevel));
        }
    } else if (vPartType == 4) {
        if (vMeta.z > 0.90) {
            vec2 eyeP = (vUv - vec2(0.5)) * vec2(1.0, 1.55);
            float eyeR = stSaturate(length(eyeP) * 2.0);
            float slitCore = exp(-nfSquare((vUv.x - 0.5) * 3.0) - nfSquare((vUv.y - 0.5) * 5.2));
            float irisMask = 1.0 - smoothstep(0.32, 0.88, eyeR);
            float lidRim = 1.0 - smoothstep(0.66, 0.96, eyeR);
            vec3 eyeDark = vec3(0.008, 0.004, 0.018);
            vec3 eyeOuter = (form > 0.24 && goldMask > 0.35) ? vec3(1.88, 1.08, 0.12) : vec3(0.56, 0.04, 1.76);
            vec3 eyeCore = (form > 0.24 && goldMask > 0.35) ? vec3(2.85, 2.15, 0.52) : vec3(1.52, 0.54, 2.55);
            float glint = stSafePow(stSaturate(dot(N0, nfUnit(keyDir + V, keyDir))), 56.0);
            vec3 irisCol = mix(eyeOuter, eyeCore, stSaturate(slitCore * 1.15));
            color = mix(eyeDark, irisCol * (0.94 + 0.18 * energyWave), irisMask * lidRim)
                  + vec3(1.0, 0.94, 0.82) * (glint * 0.52 * lidRim);
        } else if (vMeta.z > 0.70) {
            float throatGrad = smoothstep(0.18, 0.92, vUv.y);
            vec3 deepCol = (form > 0.24 && form < 0.72 && goldMask > 0.35)
                ? vec3(1.68, 0.96, 0.10)
                : vec3(0.38, 0.022, 1.38);
            vec3 darkOral = vec3(0.0012, 0.0006, 0.0028);
            color = mix(darkOral, deepCol * (0.46 + 0.34 * nfB.g) * pulseBoost, throatGrad);
        } else {
            float tipMask = smoothstep(0.28, 0.98, vUv.y);
            vec3 whiskCol = evalDragonAccent(form, stSaturate(mix(tipMask * 0.88, 0.95, goldDragon)) * goldMask);
            vec3 whiskRoot = mix(vec3(0.003, 0.002, 0.008), vec3(0.26, 0.15, 0.020), goldDragon);
            color = mix(whiskRoot, whiskCol * 0.72, tipMask * 0.84) * (0.82 + 0.25 * energyWave);
        }
    } else if (vPartType == 9) {
        // 立体腹甲片：熔金龙保持深黑曜古金底片，仅前缘唇脊露出亮金金属光泽。
        float lip = smoothstep(0.56, 0.68, vMeta.z) * (1.0 - smoothstep(0.25, 0.38, vUv.y));
        float light = 0.34 + 0.54 * abs(dot(N0, keyDir)) + 0.34 * abs(dot(N0, fillDir));
        vec3 iron = mix(vec3(0.020, 0.014, 0.048), vec3(0.068, 0.036, 0.005), goldDragon);
        vec3 rimMetal = mix(vec3(0.22, 0.085, 0.52), vec3(0.72, 0.42, 0.056), goldDragon);
        color = iron * light + rimMetal * (0.06 + 0.46 * lip + 0.22 * stSafePow(1.0 - ndv0, 2.6));
    } else if (vPartType == 6) {
        // 3D 龙爪臂甲与护肩甲
        float isCavity = 1.0 - smoothstep(0.18, 0.28, vMeta.z);
        float isFang = smoothstep(0.76, 0.86, vMeta.z);
        float scH = scaleTex.r;
        float scS = scaleTex.a * aaFade;
        vec2 scN = (scaleTex.gb * 2.0 - 1.0) * aaFade;
        vec3 surfT, surfB;
        nfUvBasis(N0, dp1, dp2, dScale1, dScale2, surfT, surfB);

        float stoneGrain = mix(0.78, 1.18, scH * 0.65 + n0.r * 0.35);
        float scAo = mix(mix(0.42, 1.12, smoothstep(0.16, 0.84, scH)), 0.12, scS);
        float perturb = mix(0.36, 0.06, max(isCavity, isFang));
        vec3 N = nfUnit(N0 + surfT * (scN.x * perturb) + surfB * (scN.y * perturb), N0);
        float ndv = max(abs(dot(N, V)), 0.02);
        vec3 R = reflect(-V, N);

        float armorRough = mix(0.32, 0.15, smoothstep(0.28, 0.85, scH)) - 0.03 * goldDragon;
        float rough = mix(mix(max(armorRough, 0.13), 0.70, isCavity), 0.17, isFang);
        vec3 obsArmor = mix(vec3(0.005, 0.0035, 0.015), vec3(0.016, 0.011, 0.038), smoothstep(0.20, 0.86, scH));
        vec3 goldArmor = mix(vec3(0.016, 0.008, 0.002), vec3(0.135, 0.076, 0.011), smoothstep(0.24, 0.88, scH));
        vec3 armorAlbedo = mix(obsArmor, goldArmor, goldDragon) * stoneGrain * scAo;
        vec3 fangAlbedo = mix(vec3(0.062, 0.056, 0.086), vec3(0.46, 0.27, 0.038), goldDragon);
        vec3 cavityAlbedo = vec3(0.0012, 0.0008, 0.0028);
        vec3 baseMetal = mix(mix(armorAlbedo, cavityAlbedo, isCavity), fangAlbedo, isFang);

        vec3 obsF0 = mix(vec3(0.14, 0.12, 0.28), vec3(0.28, 0.24, 0.46), smoothstep(0.42, 0.86, scH));
        vec3 goldF0 = mix(vec3(0.44, 0.27, 0.06), vec3(0.92, 0.65, 0.16), smoothstep(0.42, 0.88, scH));
        vec3 f0 = mix(mix(mix(obsF0, goldF0, goldDragon), vec3(0.018, 0.016, 0.030), isCavity), mix(vec3(0.42, 0.42, 0.54), vec3(0.90, 0.64, 0.18), goldDragon), isFang);

        vec3 Hk = nfUnit(keyDir + V, keyDir);
        vec3 Hf = nfUnit(fillDir + V, fillDir);
        vec3 Hr = nfUnit(rimDir + V, rimDir);
        float ndlK = stSaturate(dot(N, keyDir));
        float ndlF = stSaturate(dot(N, fillDir));
        float ndlT = stSaturate(dot(N, topFillDir));
        float ndlR = stSaturate(dot(N, rimDir));
        float ndlU = stSaturate(dot(N, underDir));
        float specK = ggxDistribution(stSaturate(dot(N, Hk)), rough) * 0.16;
        float specF = ggxDistribution(stSaturate(dot(N, Hf)), max(rough * 0.90, 0.15)) * 0.078;
        float specR = ggxDistribution(stSaturate(dot(N, Hr)), max(rough * 0.86, 0.15)) * 0.12;
        vec3 F = fresnelSchlick(ndv, f0);
        vec3 ibl = mix(evalObsidianIbl(R, rough, form), evalGoldDragonIbl(R, rough), goldDragon * (1.0 - isCavity));
        vec3 specTint = mix(vec3(0.84, 0.86, 1.14), vec3(1.52, 1.10, 0.36), goldDragon);

        vec2 sw = evalDragonSweep31(vUv.x, 0.5 + (1.0 - vUv.y) * 0.42, vMeta.x);
        float fresnelSheen = stSafePow(1.0 - ndv, 2.4);
        float sweepMask = (0.45 * smoothstep(0.42, 0.86, scH) + 0.55 * fresnelSheen) * (1.0 - scS * 0.85) * (1.0 - isCavity) * (1.0 - isFang);
        vec3 sweepCol = evalSweepSatinColor(form, scH, goldMask);

        float ridgeLine = stSafePow(1.0 - ndv, 3.0) * (1.0 - isCavity);
        vec3 accent = evalDragonAccent(form, mix(0.24, 0.86, goldDragon) * goldMask);
        vec3 throatBounce = evalDragonAccent(form, mix(0.36, 0.84, goldDragon) * goldMask) * (ndlU * mix(0.020, 0.080, isFang) * (1.0 - isCavity));

        color = baseMetal * (0.38 + 1.14 * ndlK + 0.44 * ndlF + 0.28 * ndlT + 0.42 * ndlR)
              + ibl * F * mix(1.44 * scAo, 0.35, isCavity)
              + specTint * F * (specK * (0.36 + ndlK) + specF * (0.24 + ndlF) + specR * (0.28 + ndlR)) * scAo
              + sweepCol * (sw.x * sweepMask * 0.36)
              + throatBounce
              + accent * (ridgeLine * mix(0.11, 0.032, isFang));
    } else if (vPartType == 1 || vPartType == 2 || vPartType == 3 || vPartType == 8) {
        // 倒掠背棘(1)、五刃尾鳍(2)、肘棘刃与龙爪(3)、侧鳍(8)
        float damCoord = (vUv.y * 6.5 + vUv.x * 4.0) + (n0.r * 1.8 + n1.g * 0.8);
        float damWave = sin(damCoord * 2.2) * 0.5 + 0.5;
        float damStreak = smoothstep(0.32, 0.74, damWave);
        float damGrad = cos(damCoord * 2.2) * aaFade;
        float stoneH = n0.r * 0.62 + n1.g * 0.38;

        vec3 N = nfUnit(
            N0
            + T * (damGrad * 0.10 + (n1.r - 0.5) * 0.12 * aaFade)
            + B * ((n1.g - 0.5) * 0.12 * aaFade), N0);
        float ndv = max(abs(dot(N, V)), 0.02);
        vec3 R = reflect(-V, N);

        float rootDark = mix(0.62, 1.16, smoothstep(0.08, 0.80, vUv.y));
        float rough = mix(0.32, 0.15, damStreak * 0.5 + stoneH * 0.5) - 0.03 * goldDragon;
        rough = max(rough, 0.13);
        vec3 obsBlade = mix(vec3(0.0045, 0.0030, 0.014), vec3(0.014, 0.010, 0.036), damStreak * 0.45 + stoneH * 0.55);
        // 熔金龙背棘与龙爪根部压成深黑曜墨金，中上段渐变至真金锋刃。
        vec3 goldBlade = mix(vec3(0.022, 0.011, 0.003), vec3(0.34, 0.195, 0.026), smoothstep(0.24, 0.92, vUv.y * 0.76 + damStreak * 0.24));
        vec3 baseMetal = mix(obsBlade, goldBlade, goldDragon) * rootDark;
        vec3 f0 = mix(
            mix(vec3(0.13, 0.11, 0.26), vec3(0.28, 0.24, 0.46), damStreak * 0.5 + stoneH * 0.5),
            mix(vec3(0.42, 0.25, 0.05), vec3(0.92, 0.65, 0.16), smoothstep(0.22, 0.88, vUv.y)),
            goldDragon
        );

        vec3 Hk = nfUnit(keyDir + V, keyDir);
        vec3 Hf = nfUnit(fillDir + V, fillDir);
        vec3 Hr = nfUnit(rimDir + V, rimDir);
        float ndlK = stSaturate(dot(N, keyDir));
        float ndlF = stSaturate(dot(N, fillDir));
        float ndlT = stSaturate(dot(N, topFillDir));
        float ndlR = stSaturate(dot(N, rimDir));
        float specK = ggxDistribution(stSaturate(dot(N, Hk)), rough) * 0.16;
        float specF = ggxDistribution(stSaturate(dot(N, Hf)), max(rough * 0.90, 0.15)) * 0.076;
        float specR = ggxDistribution(stSaturate(dot(N, Hr)), max(rough * 0.86, 0.15)) * 0.12;
        vec3 F = fresnelSchlick(ndv, f0);
        vec3 ibl = mix(evalObsidianIbl(R, rough, form), evalGoldDragonIbl(R, rough), goldDragon);
        vec3 specTint = mix(vec3(0.84, 0.86, 1.16), vec3(1.54, 1.12, 0.38), goldDragon);

        vec2 sw = evalDragonSweep31(vUv.x, 0.5 + (1.0 - vUv.y) * 0.45, vMeta.x);
        float tipMask = smoothstep(0.54, 0.98, vUv.y) * smoothstep(0.42, 0.86, vMeta.z);
        float ridgeLine = stSafePow(1.0 - ndv, 3.0);
        float bladeSheen = (0.28 + 0.72 * vUv.y) * (0.35 + 0.65 * stSafePow(1.0 - ndv, 2.3));
        vec3 sweepCol = evalSweepSatinColor(form, vUv.y, goldMask);
        float isForm3Tip = smoothstep(0.65, 0.92, form) * tipMask * smoothstep(0.16, 0.30, goldMask) * 0.72;
        vec3 accent = evalDragonAccent(form, max(stSaturate(mix(tipMask * 0.96, 0.95, goldDragon)) * goldMask, isForm3Tip));

        color = baseMetal * (0.36 + 1.10 * ndlK + 0.42 * ndlF + 0.26 * ndlT + 0.38 * ndlR)
              + ibl * F * 1.38
              + specTint * F * (specK * (0.34 + ndlK) + specF * (0.22 + ndlF) + specR * (0.26 + ndlR))
              + sweepCol * (sw.x * bladeSheen * 0.36)
              + accent * (tipMask * (0.38 + 0.18 * goldDragon) * (0.65 + 0.35 * energyWave) * pulseBoost + ridgeLine * (0.12 + 0.08 * goldDragon));
    } else {
        // 主龙躯（PART_SCALE_BODY = 0）：黑曜/赤金鳞片 PBR 浮雕与切线法线 + 横叠腹甲 + 31 度掠光
        float bellyDist = abs(vUv.y - 0.5);
        float bellyMask = 1.0 - smoothstep(0.08, 0.17, bellyDist);
        float dorsalMask = smoothstep(0.28, 0.49, bellyDist);

        vec3 surfT, surfB;
        nfUvBasis(N0, dp1, dp2, dScale1, dScale2, surfT, surfB);

        float scHeight = scaleTex.r;
        vec2 scNormXy = (scaleTex.gb * 2.0 - 1.0) * aaFade;
        float scTrough = scaleTex.a * aaFade;
        float scFineSeam = stSafePow(scaleTex.a, 4.5) * aaFade;
        float scSlope = stSaturate(length(scNormXy) * 1.55);
        float scBevel = smoothstep(0.38, 0.86, scHeight) * (1.0 - scTrough * 0.88);
        float scAo = mix(mix(0.32, 1.16, smoothstep(0.14, 0.84, scHeight)), 0.08, scTrough);

        float plateCoord = vUv.x * (orbit ? 40.0 : 64.0) + (bellyDist * bellyDist) * 18.0;
        float plateFrac = fract(plateCoord);
        float plateAA = orbit ? 1.0 - smoothstep(0.18, 0.65, plateFootprint) : 1.0;
        float plateTrough = plateAA * stSaturate((1.0 - smoothstep(0.0, 0.11, plateFrac)) + smoothstep(0.93, 1.0, plateFrac)) * aaFade;
        float plateFineSeam = stSafePow(plateTrough, 3.2) * 0.18;
        float plateLip = plateAA * smoothstep(0.09, 0.17, plateFrac) * (1.0 - smoothstep(0.19, 0.34, plateFrac));
        float plateSlopeV = plateAA * mix(0.66, -0.36, smoothstep(0.08, 0.92, plateFrac)) * (1.0 - plateTrough) * aaFade;
        float plateSlopeU = clamp((vUv.y - 0.5) * 4.2, -0.50, 0.50) * (1.0 - plateTrough) * aaFade;
        float plateAo = mix(0.74, mix(mix(0.46, 1.04, smoothstep(0.12, 0.70, plateFrac)), 0.10, plateTrough), plateAA);

        vec2 finalNormXy = mix(scNormXy * 0.90, vec2(plateSlopeU + scNormXy.x * 0.24, plateSlopeV + scNormXy.y * 0.20), bellyMask);
        float finalTrough = mix(scTrough, plateTrough, bellyMask);
        float finalFineSeam = mix(scFineSeam, plateFineSeam, bellyMask);
        float finalBevel = mix(scBevel, plateLip * (1.0 - plateTrough), bellyMask);
        float finalAo = mix(scAo, plateAo, bellyMask);
        float finalHeight = mix(scHeight, mix(0.32, 0.80, plateLip) + (scHeight - 0.5) * 0.14, bellyMask);

        float macroChar = smoothstep(0.20, 0.80, n0.r * 0.62 + n1.b * 0.38);
        float scaleTone = mix(0.82, 1.24, macroChar);

        vec3 N = nfUnit(
            N0
            + surfT * (finalNormXy.x + (n0.r - 0.5) * 0.06 * aaFade)
            + surfB * (finalNormXy.y + (n0.g - 0.5) * 0.06 * aaFade), N0);
        float ndv = max(abs(dot(N, V)), 0.02);
        vec3 R = reflect(-V, N);

        float veinPhase = sin(vWorldRel.x * 3.6 + vWorldRel.z * 3.0 + n0.r * 7.2 + n1.g * 2.6);
        float branchVein = smoothstep(0.958, 0.996, 1.0 - abs(veinPhase)) * smoothstep(0.44, 0.82, n0.b);
        float secondaryWave = stSafePow(0.5 + 0.5 * sin(vUv.x * 4.2 - StTime * 1.9 + n0.b * 3.0), 4.0);

        float roughScale = mix(0.30, 0.14, smoothstep(0.28, 0.86, finalHeight)) + (1.0 - macroChar) * 0.08 - 0.04 * goldDragon;
        float rough = mix(mix(max(roughScale, 0.12), mix(0.30, 0.22, goldDragon), bellyMask), 0.70, finalTrough);

        // 紫渊龙保持黑曜紫鳞，常驻熔金龙采用黑曜墨金底甲配高对比鳞缝 AO，高光聚焦凸起鳞棱。
        vec3 dorsalObs = mix(vec3(0.0046, 0.0032, 0.0145), vec3(0.017, 0.012, 0.044), smoothstep(0.18, 0.88, scHeight));
        vec3 dorsalGold = mix(vec3(0.012, 0.006, 0.002), vec3(0.118, 0.066, 0.010), smoothstep(0.24, 0.88, scHeight));
        vec3 dorsalBase = mix(dorsalObs, dorsalGold, goldDragon);

        float bellyGoldAmt = smoothstep(0.26, 0.52, form) * goldMask * 0.30;
        vec3 bellyObs = mix(vec3(0.0038, 0.0028, 0.0110), vec3(0.012, 0.007, 0.006), bellyGoldAmt)
                      * (0.76 + 0.44 * plateLip + (scHeight - 0.5) * 0.16);
        vec3 bellyGold = vec3(0.064, 0.036, 0.005) * (0.66 + 0.78 * plateLip + (scHeight - 0.5) * 0.14);
        vec3 bellyBase = mix(bellyObs, bellyGold, goldDragon);
        vec3 obsAlbedo = mix(dorsalBase, bellyBase, bellyMask) * scaleTone * finalAo;

        vec3 dorsalF0Obs = mix(vec3(0.14, 0.12, 0.28), vec3(0.30, 0.26, 0.52), scBevel * macroChar);
        vec3 dorsalF0Gold = mix(vec3(0.36, 0.21, 0.045), vec3(0.94, 0.66, 0.16), scBevel * (0.42 + 0.58 * macroChar));
        vec3 dorsalF0 = mix(dorsalF0Obs, dorsalF0Gold, goldDragon);
        vec3 bellyF0Obs = mix(vec3(0.08, 0.066, 0.16), vec3(0.18, 0.12, 0.05), bellyGoldAmt) + vec3(0.07, 0.06, 0.12) * plateLip;
        vec3 bellyF0Gold = vec3(0.32, 0.185, 0.038) + vec3(0.54, 0.36, 0.09) * plateLip;
        vec3 bellyF0 = mix(bellyF0Obs, bellyF0Gold, goldDragon);
        vec3 f0 = mix(mix(dorsalF0, bellyF0, bellyMask), vec3(0.014, 0.010, 0.024), finalTrough);

        vec3 Hk = nfUnit(keyDir + V, keyDir);
        vec3 Hf = nfUnit(fillDir + V, fillDir);
        vec3 Hr = nfUnit(rimDir + V, rimDir);
        float ndlK = stSaturate(dot(N, keyDir));
        float ndlF = stSaturate(dot(N, fillDir));
        float ndlT = stSaturate(dot(N, topFillDir));
        float ndlR = stSaturate(dot(N, rimDir));
        float ndlU = stSaturate(dot(N, underDir));
        float specK = ggxDistribution(stSaturate(dot(N, Hk)), rough) * 0.17;
        float specF = ggxDistribution(stSaturate(dot(N, Hf)), max(rough * 0.90, 0.15)) * 0.080;
        float specR = ggxDistribution(stSaturate(dot(N, Hr)), max(rough * 0.84, 0.14)) * 0.130;
        vec3 F = fresnelSchlick(ndv, f0);
        vec3 ibl = mix(evalObsidianIbl(R, rough, form), evalGoldDragonIbl(R, rough), goldDragon);
        vec3 specTint = mix(vec3(0.84, 0.86, 1.16), vec3(1.56, 1.14, 0.38), goldDragon);

        vec2 sw = evalDragonSweep31(vUv.x, vUv.y, vMeta.x);
        vec3 sweepLightDir = normalize(vec3(0.55, 0.72, 0.42));
        float sweepSpec = ggxDistribution(stSaturate(dot(N, nfUnit(sweepLightDir + V, sweepLightDir))), 0.20) * 0.26;
        float fresnelSheen = stSafePow(1.0 - ndv, 2.4);
        float physicalGate = stSaturate(finalBevel * 0.74 + scSlope * (1.0 - bellyMask) * 0.45 + fresnelSheen * 0.44)
                           * (1.0 - finalTrough * 0.94) * mix(1.0, 0.48, bellyMask);
        vec3 sweepCol = evalSweepSatinColor(form, finalHeight, goldMask);
        float satinSweep = sw.x * physicalGate * (0.30 + 0.56 * ndlK + 0.26 * ndlT + sweepSpec);

        float bevelCatch = finalBevel * (0.24 + 0.76 * ndlK + 0.36 * ndlT + 0.32 * ndlR) * (1.0 - finalTrough) * mix(1.0, 0.36, bellyMask);
        vec3 bevelCol = mix(
            orbit ? mix(vec3(0.086, 0.078, 0.175), vec3(0.118, 0.124, 0.215), isForm3) : vec3(0.048, 0.042, 0.095),
            vec3(0.30, 0.178, 0.024) * (0.55 + 0.45 * steadyGoldWave),
            goldDragon
        );

        float activeFissure = max(
            finalFineSeam * max(wavePulse * (0.45 + 0.48 * dorsalMask), max(sw.x * 0.65, goldDragon * 0.26 * steadyGoldWave)),
            branchVein * (0.36 + 0.64 * secondaryWave)
        ) * aaFade;
        float rimGlow = stSafePow(1.0 - ndv, 3.4);
        float bodyGoldSel = max(isForm2 * mix(0.46, 0.88, goldDragon), max(wavePulse, sw.x) * 0.78 + branchVein * 0.62);
        vec3 accent = evalDragonAccent(form, stSaturate(bodyGoldSel) * goldMask);
        float f3DarkSide = mix(1.0, mix(0.54, 1.15, ndlK), isForm3);

        color = obsAlbedo * (0.30 + 1.18 * ndlK + 0.42 * ndlF + 0.26 * ndlT + 0.38 * ndlR) * f3DarkSide
              + ibl * F * (mix(1.36, 1.56, isForm3) * finalAo)
              + specTint * F * (specK * (0.34 + ndlK) + specF * (0.22 + ndlF) + specR * (0.26 + ndlR)) * finalAo * mix(1.0, 1.24, isForm3)
              + bevelCol * bevelCatch
              + sweepCol * (satinSweep * mix(0.50, 0.36, isForm3))
              + evalDragonAccent(form, mix(0.14, 0.75, goldDragon) * goldMask) * (ndlU * 0.022)
              + accent * (activeFissure * mix(0.24, 0.14, isForm3) * pulseBoost + rimGlow * (mix(0.11, 0.055, isForm3) + 0.06 * goldDragon));
    }

    if (orbit && vPartType != 4 && vPartType != 9) {
        float bevel = stSafePow(1.0 - ndv0, 2.8);
        float lightFacing = 0.28 + 0.72 * max(dot(N0, keyDir), 0.0);
        // 三态小龙皇取消均匀紫雾提亮，改用窄冷钢背脊受光轮廓以突出黑曜雕塑体积（一/二态保持不变）
        vec3 rimLift = mix(vec3(0.048, 0.032, 0.125), vec3(0.165, 0.096, 0.014), goldDragon);
        vec3 f3SteelRim = vec3(0.088, 0.096, 0.168) * (stSafePow(1.0 - ndv0, 3.8) * max(dot(N0, keyDir), 0.0) * 1.15);
        color += mix(rimLift * (0.18 + 1.18 * bevel) * lightFacing, f3SteelRim, isForm3);
    }
    color *= max(DragonMeta.z, 0.25);
    vec3 premul = clamp(stSanitize(color), vec3(0.0), vec3(4.2)) * alpha;
    fragColor = vec4(premul, alpha);
}
