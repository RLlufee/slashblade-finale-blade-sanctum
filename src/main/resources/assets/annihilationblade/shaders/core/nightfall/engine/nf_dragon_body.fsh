#version 150

#moj_import <annihilationblade:st_common.glsl>

// D1 龙躯本体着色器（实体写入共享 D24，外廓暗焰在 depthMask=false 通道绘制）
// 材质：黑曜龙鳞 PBR 浮雕与切线法线贴图 + 腹甲横叠片 + 31 度物理门控掠光 + 能量守恒 GGX
uniform sampler2D Sampler0;   // 场景深度图 (R32F)
uniform sampler2D Sampler1;   // nf_vfx_ink_flame.png (水墨飞白魔焰贴图)
uniform sampler2D Sampler2;   // nf_dragon_scale.png (R=高度浮雕, G=法线nx, B=法线ny, A=凹缝掩码)
uniform sampler3D Noise3D;    // GL_TEXTURE12 64^3 体积噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 DragonMeta;      // x=全局不透明度, y=形态覆盖(<0使用顶点值), z=环境光倍率, w=是否有Noise3D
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

float ggxDistribution(float ndh, float rough) {
    float a = max(rough * rough, 0.032);
    float a2 = a * a;
    float denom = ndh * ndh * (a2 - 1.0) + 1.0;
    return min(a2 / max(ST_PI * denom * denom, 1.0e-5), 5.5);
}

vec3 fresnelSchlick(float cosTheta, vec3 f0) {
    return f0 + (vec3(1.0) - f0) * stSafePow(1.0 - stSaturate(cosTheta), 5.0);
}

// 暗夜冷穹顶与深渊底反光解析环境反射
vec3 evalObsidianIbl(vec3 reflDir, float rough, float form) {
    float ry = reflDir.y;
    vec3 abyssFloor = vec3(0.0014, 0.0006, 0.0044);
    vec3 horizonGlow = mix(
        vec3(0.024, 0.004, 0.068),
        vec3(0.058, 0.026, 0.008),
        smoothstep(0.30, 0.55, form) * (1.0 - smoothstep(0.65, 0.92, form))
    );
    vec3 nightSky = vec3(0.015, 0.018, 0.042);
    vec3 zenithBand = vec3(0.13, 0.14, 0.25);

    float upMask = smoothstep(-0.20, 0.58, ry);
    float hBand = exp(-pow((ry - 0.04) / max(0.15 + rough * 0.24, 0.15), 2.0));
    float specStreak = exp(-pow((ry - 0.54) / max(0.12 + rough * 0.26, 0.12), 2.0))
                     * (0.55 + 0.45 * sin(reflDir.x * 3.4 + reflDir.z * 2.8));

    vec3 env = mix(abyssFloor, nightSky, upMask)
             + horizonGlow * (hBand * (0.48 - rough * 0.24))
             + zenithBand * (specStreak * (0.42 - rough * 0.26));
    return max(env, vec3(0.0));
}

// 三态分离色板：一态不含金色，二态熔金主锋，三态深王室紫为主辅以古铜金点缀
vec3 evalDragonAccent(float form, float goldSelect) {
    vec3 cRoyalPurple = vec3(0.34, 0.014, 1.62);
    vec3 cCrimsonViolet = vec3(0.76, 0.035, 0.82);
    vec3 cMoltenGold = vec3(2.25, 0.96, 0.03);
    vec3 cAntiqueGold = vec3(2.05, 0.86, 0.04);

    vec3 f1 = mix(cRoyalPurple, cCrimsonViolet, smoothstep(0.66, 0.95, goldSelect) * 0.36);
    vec3 f2 = mix(cRoyalPurple * 0.78, cMoltenGold, smoothstep(0.22, 0.56, goldSelect));
    vec3 f3 = mix(cRoyalPurple, cAntiqueGold, smoothstep(0.54, 0.78, goldSelect));

    float t12 = smoothstep(0.18, 0.46, form);
    float t23 = smoothstep(0.56, 0.88, form);
    return mix(mix(f1, f2, t12), f3, t23);
}

// 31 度掠光金属光泽三态色板（一态冷银幽紫不含金，二态炽金，三态紫银混古金）
vec3 evalSweepSatinColor(float form, float ridgeBias, float goldMask) {
    vec3 cCoolSilverViolet = vec3(0.54, 0.40, 0.98);
    vec3 cMoltenSheen = vec3(1.24, 0.72, 0.14);
    vec3 cRoyalGoldMix = mix(vec3(0.60, 0.36, 1.06), vec3(1.18, 0.68, 0.16), smoothstep(0.45, 0.88, ridgeBias) * goldMask);

    float t12 = smoothstep(0.18, 0.46, form);
    float t23 = smoothstep(0.56, 0.88, form);
    return mix(mix(cCoolSilverViolet, cMoltenSheen, t12), cRoyalGoldMix, t23);
}

// 31 度对称斜向掠光波（固定周期约 2.7 秒，留出休止期，不随爆发切频）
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

// 由屏幕空间偏导构造与纹理 UV 对应对齐的切线空间基向量
void evalUvTangentBasis(vec3 N, vec3 dp1, vec3 dp2, vec2 duv1, vec2 duv2, out vec3 outT, out vec3 outB) {
    float det = duv1.x * duv2.y - duv1.y * duv2.x;
    if (abs(det) > 1.0e-9) {
        float sDet = (det >= 0.0) ? 1.0 : -1.0;
        vec3 tRaw = (dp1 * duv2.y - dp2 * duv1.y) * sDet;
        vec3 bRaw = (dp2 * duv1.x - dp1 * duv2.x) * sDet;
        tRaw -= N * dot(tRaw, N);
        bRaw -= N * dot(bRaw, N);
        float lt2 = dot(tRaw, tRaw);
        float lb2 = dot(bRaw, bRaw);
        if (lt2 > 1.0e-10 && lb2 > 1.0e-10) {
            outT = tRaw * inversesqrt(lt2);
            outB = bRaw * inversesqrt(lb2);
            return;
        }
    }
    stSafeOrthoBasis(N, outT, outB);
}

void main() {
    // 在动态分支前完成全部屏幕导数与纹理采样，满足 OpenGL 3.2 Core 一致控制流要求
    vec2 dUv = fwidth(vUv);
    float uvFootprint = max(dUv.x, dUv.y);
    float worldStep = length(fwidth(vWorldRel));
    float aaFade = (1.0 - smoothstep(0.024, 0.115, uvFootprint))
                 * (1.0 - smoothstep(0.026, 0.125, worldStep));

    vec2 scaleUv = vec2(vUv.y * 2.5, vUv.x * 13.5);
    vec3 dp1 = dFdx(vWorldRel);
    vec3 dp2 = dFdy(vWorldRel);
    vec2 dScale1 = dFdx(scaleUv);
    vec2 dScale2 = dFdy(scaleUv);
    vec2 dScaleFoot = max(abs(dScale1), abs(dScale2));
    float scaleLod = clamp(log2(max(max(dScaleFoot.x, dScaleFoot.y) * 512.0, 1.0)) * 0.85, 0.0, 3.0);
    vec4 scaleTex = textureLod(Sampler2, scaleUv, scaleLod);

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneLinZ = evalLinearDepth(screenUv);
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

    if (vViewDist > sceneLinZ + 0.08) {
        discard;
    }

    float form = (DragonMeta.y >= 0.0) ? stSaturate(DragonMeta.y) : stSaturate(vColor.g);
    float alpha = stSaturate(vColor.a * DragonMeta.x);
    if (alpha <= 0.004) {
        discard;
    }

    vec3 N0 = normalize(vWorldNorm);
    if (!gl_FrontFacing) {
        N0 = -N0;
    }
    vec3 V = normalize(-vWorldRel);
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
    float goldMask = stSaturate(vColor.b);
    float wavePhase = vUv.x * 7.5 - StTime * (2.6 + surge * 2.0) + vMeta.x * 6.28318;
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
        // V4 静态雕塑龙首：固定频率呼吸相位避免爆发切换时闪烁，配合轴向行波与三态色板联动
        float headSurge = stSaturate(HeadState.x);
        float headGold = stSaturate(HeadState.z);
        float axialU = stSaturate(vUv.x);
        float phaseOff = HeadState.y * 6.28318;
        float globalBreath = 0.5 + 0.5 * sin(StTime * 2.10 + phaseOff);
        float axialPulse = stSafePow(0.5 + 0.5 * sin(axialU * 4.8 - StTime * 2.75 + phaseOff), 3.2);
        float breathLevel = mix(0.22 + 0.78 * stSafePow(globalBreath, 1.25), 0.58 + 0.42 * globalBreath, headSurge * 0.72);
        float headWave = mix(0.24, 1.18, clamp(breathLevel * 0.65 + axialPulse * 0.55, 0.0, 1.0));
        float headBoost = mix(1.0, 1.28, headSurge);

        vec3 matLinear = pow(max(vColor.rgb, vec3(1.0e-5)), vec3(2.2));
        float roughBase = clamp(vUv.y, 0.16, 0.80);
        float stoneVar = mix(0.82, 1.22, n0.r * 0.62 + n1.g * 0.38);
        float bumpAmp = (vMatClass == 0 || vMatClass >= 5) ? 0.02 : 0.072;
        vec3 N = normalize(N0 + T * ((n1.r - 0.5) * bumpAmp * aaFade) + B * ((n1.g - 0.5) * bumpAmp * aaFade));
        float ndv = max(abs(dot(N, V)), 0.02);
        vec3 R = reflect(-V, N);

        vec3 Hk = normalize(keyDir + V);
        vec3 Hf = normalize(fillDir + V);
        vec3 Hr = normalize(rimDir + V);
        float ndlK = stSaturate(dot(N, keyDir));
        float ndlF = stSaturate(dot(N, fillDir));
        float ndlT = stSaturate(dot(N, topFillDir));
        float ndlR = stSaturate(dot(N, rimDir));
        float ndlU = stSaturate(dot(N, underDir));
        float ridgeLine = stSafePow(1.0 - ndv, 3.2);
        float isForm2 = smoothstep(0.24, 0.46, form) * (1.0 - smoothstep(0.58, 0.82, form));

        if (vMatClass == 5) {
            float em = stSaturate(vMeta.y);
            vec3 eyePurple = mix(vec3(0.54, 0.035, 1.75), vec3(1.75, 0.98, 2.55), smoothstep(0.30, 0.94, em));
            vec3 eyeGold = mix(vec3(1.65, 0.56, 0.03), vec3(2.70, 1.92, 0.40), smoothstep(0.30, 0.94, em));
            vec3 eyeCol = mix(eyePurple, eyeGold, isForm2);
            color = eyeCol * (0.64 + 0.52 * breathLevel) * headBoost;
        } else if (vMatClass == 6) {
            vec3 trailCol = evalDragonAccent(form, 0.34 * headGold);
            color = mix(matLinear * 0.62, trailCol * 1.02, 0.86) * (0.52 + 0.72 * headWave) * headBoost;
        } else if (vMatClass == 7) {
            float em = stSaturate(vMeta.y);
            float boil = 0.72 + 0.38 * (nfA.g * 0.5 + nfB.r * 0.5);
            vec3 throatCol = mix(vec3(0.46, 0.025, 1.52), vec3(1.58, 0.52, 0.028), isForm2);
            color = mix(matLinear * 0.38, throatCol * (0.86 * boil * (0.45 + 0.78 * breathLevel)), smoothstep(0.06, 0.34, em)) * headBoost;
        } else {
            float isCavity = (vMatClass == 0) ? 1.0 : 0.0;
            float isHorn = (vMatClass == 2) ? 1.0 : 0.0;
            float isGold = (vMatClass == 3) ? 1.0 : 0.0;
            float isTooth = (vMatClass == 4) ? 1.0 : 0.0;
            float goldActive = smoothstep(0.24, 0.46, form) * headGold;

            float ridgeWeight = stSaturate(vMeta.z);
            vec3 royalTint = vec3(0.90, 0.78, 1.16);
            vec3 albedo = matLinear * royalTint * stoneVar * mix(0.36, 0.14, isCavity);
            vec3 f0 = mix(vec3(0.115, 0.092, 0.220), vec3(0.018, 0.016, 0.030), isCavity);
            float rough = roughBase * mix(0.76, 1.0, isCavity);

            if (isGold > 0.5) {
                vec3 sealedIron = vec3(0.014, 0.010, 0.034) * stoneVar;
                vec3 warmGold = matLinear * vec3(1.30, 0.88, 0.38) * stoneVar * 0.68;
                albedo = mix(sealedIron, warmGold, goldActive);
                f0 = mix(vec3(0.14, 0.11, 0.25), vec3(0.66, 0.45, 0.14), goldActive);
                rough = mix(0.32, 0.24, goldActive);
            } else if (isTooth > 0.5) {
                albedo = matLinear * stoneVar * 0.56;
                f0 = vec3(0.30, 0.29, 0.38);
                rough = 0.22;
            } else if (isHorn > 0.5) {
                albedo = matLinear * royalTint * stoneVar * 0.38;
                f0 = vec3(0.15, 0.10, 0.26);
                rough = 0.29;
            }

            float specK = ggxDistribution(stSaturate(dot(N, Hk)), rough) * 0.14;
            float specF = ggxDistribution(stSaturate(dot(N, Hf)), max(rough * 0.90, 0.17)) * 0.068;
            float specR = ggxDistribution(stSaturate(dot(N, Hr)), max(rough * 0.84, 0.15)) * 0.115;
            vec3 F = fresnelSchlick(ndv, f0);
            vec3 ibl = evalObsidianIbl(R, rough, form);

            float veinPhase = sin(axialU * 14.0 + vWorldRel.x * 2.8 + n0.r * 5.8 + n1.g * 2.4);
            float skullVein = smoothstep(0.950, 0.996, 1.0 - abs(veinPhase)) * smoothstep(0.38, 0.76, n0.b) * (1.0 - isCavity) * (1.0 - isTooth);
            float armorBreath = ((1.0 - isHorn) * (1.0 - isGold) * (1.0 - isCavity) * (1.0 - isTooth))
                              * (smoothstep(0.46, 0.84, ridgeWeight) * axialPulse * breathLevel * 0.10
                                 + skullVein * (0.14 + 0.68 * axialPulse * (0.35 + 0.65 * breathLevel)));
            float hornTip = smoothstep(0.44, 0.97, ridgeWeight) * isHorn;
            float goldBreath = isGold * (0.06 + 0.28 * headWave);

            vec3 accent = evalDragonAccent(form, stSaturate(0.18 + 0.76 * hornTip + 0.60 * isGold) * headGold);
            vec3 throatBounce = evalDragonAccent(form, 0.32 * headGold) * (ndlU * mix(0.018, 0.090, isTooth) * (1.0 - isCavity));

            color = albedo * (0.34 + 1.18 * ndlK + 0.48 * ndlF + 0.28 * ndlT + 0.40 * ndlR)
                  + ibl * F * mix(1.52, 0.32, isCavity)
                  + vec3(0.74, 0.72, 0.98) * F * (specK * (0.36 + ndlK) + specF * (0.22 + ndlF) + specR * (0.28 + ndlR))
                  + throatBounce
                  + accent * ((hornTip * 0.44 * headWave + goldBreath + armorBreath) * headBoost
                              + ridgeLine * mix(0.125, 0.028, isTooth) * (1.0 - isCavity) * (0.38 + 0.82 * breathLevel));
        }
    } else if (vPartType == 4) {
        if (vMeta.z > 0.90) {
            vec2 eyeP = (vUv - vec2(0.5)) * vec2(1.0, 1.55);
            float eyeR = stSaturate(length(eyeP) * 2.0);
            float slitCore = exp(-pow((vUv.x - 0.5) * 3.0, 2.0) - pow((vUv.y - 0.5) * 5.2, 2.0));
            float irisMask = 1.0 - smoothstep(0.32, 0.88, eyeR);
            float lidRim = 1.0 - smoothstep(0.66, 0.96, eyeR);
            vec3 eyeDark = vec3(0.008, 0.004, 0.018);
            vec3 eyeOuter = (form > 0.28) ? vec3(1.42, 0.44, 0.02) : vec3(0.48, 0.03, 1.50);
            vec3 eyeCore = (form > 0.28) ? vec3(2.45, 1.58, 0.28) : vec3(1.38, 0.42, 2.35);
            float glint = stSafePow(stSaturate(dot(N0, normalize(keyDir + V))), 56.0);
            vec3 irisCol = mix(eyeOuter, eyeCore, stSaturate(slitCore * 1.15));
            color = mix(eyeDark, irisCol * (0.92 + 0.18 * energyWave), irisMask * lidRim)
                  + vec3(1.0, 0.92, 0.78) * (glint * 0.48 * lidRim);
        } else if (vMeta.z > 0.70) {
            float throatGrad = smoothstep(0.18, 0.92, vUv.y);
            vec3 deepCol = (form > 0.30 && form < 0.70)
                ? vec3(1.25, 0.38, 0.02)
                : vec3(0.32, 0.015, 1.18);
            vec3 darkOral = vec3(0.0012, 0.0006, 0.0028);
            color = mix(darkOral, deepCol * (0.42 + 0.32 * nfB.g) * pulseBoost, throatGrad);
        } else {
            float tipMask = smoothstep(0.32, 0.98, vUv.y);
            vec3 whiskCol = evalDragonAccent(form, tipMask * 0.88 * goldMask);
            color = mix(vec3(0.0022, 0.0016, 0.0055), whiskCol * 0.56, tipMask * 0.80) * (0.80 + 0.25 * energyWave);
        }
    } else if (vPartType == 6) {
        // 3D 龙爪臂甲与护肩甲：复用黑曜龙鳞石纹浮雕与深王室黑曜锻甲色调，避免条纹伪影
        float isCavity = 1.0 - smoothstep(0.18, 0.28, vMeta.z);
        float isFang = smoothstep(0.76, 0.86, vMeta.z);
        float scH = scaleTex.r;
        float scS = scaleTex.a * aaFade;
        vec2 scN = (scaleTex.gb * 2.0 - 1.0) * aaFade;
        vec3 surfT, surfB;
        evalUvTangentBasis(N0, dp1, dp2, dScale1, dScale2, surfT, surfB);

        float stoneGrain = mix(0.76, 1.18, scH * 0.65 + n0.r * 0.35);
        float scAo = mix(mix(0.45, 1.10, smoothstep(0.16, 0.84, scH)), 0.16, scS);
        float perturb = mix(0.42, 0.06, max(isCavity, isFang));
        vec3 N = normalize(N0 + surfT * (scN.x * perturb) + surfB * (scN.y * perturb));
        float ndv = max(abs(dot(N, V)), 0.02);
        vec3 R = reflect(-V, N);

        float armorRough = mix(0.36, 0.18, smoothstep(0.28, 0.85, scH));
        float rough = mix(mix(armorRough, 0.72, isCavity), 0.19, isFang);
        vec3 armorAlbedo = mix(vec3(0.0040, 0.0028, 0.0110), vec3(0.0115, 0.0082, 0.0285), smoothstep(0.20, 0.86, scH)) * stoneGrain * scAo;
        vec3 fangAlbedo = vec3(0.044, 0.040, 0.060);
        vec3 cavityAlbedo = vec3(0.0010, 0.0007, 0.0024);
        vec3 baseMetal = mix(mix(armorAlbedo, cavityAlbedo, isCavity), fangAlbedo, isFang);

        vec3 armorF0 = mix(vec3(0.105, 0.088, 0.215), vec3(0.22, 0.18, 0.36), smoothstep(0.42, 0.86, scH));
        vec3 f0 = mix(mix(armorF0, vec3(0.018, 0.016, 0.030), isCavity), vec3(0.34, 0.33, 0.42), isFang);

        vec3 Hk = normalize(keyDir + V);
        vec3 Hf = normalize(fillDir + V);
        vec3 Hr = normalize(rimDir + V);
        float ndlK = stSaturate(dot(N, keyDir));
        float ndlF = stSaturate(dot(N, fillDir));
        float ndlT = stSaturate(dot(N, topFillDir));
        float ndlR = stSaturate(dot(N, rimDir));
        float ndlU = stSaturate(dot(N, underDir));
        float specK = ggxDistribution(stSaturate(dot(N, Hk)), rough) * 0.14;
        float specF = ggxDistribution(stSaturate(dot(N, Hf)), max(rough * 0.90, 0.16)) * 0.065;
        float specR = ggxDistribution(stSaturate(dot(N, Hr)), max(rough * 0.86, 0.16)) * 0.105;
        vec3 F = fresnelSchlick(ndv, f0);
        vec3 ibl = evalObsidianIbl(R, rough, form);

        vec2 sw = evalDragonSweep31(vUv.x, 0.5 + (1.0 - vUv.y) * 0.42, vMeta.x);
        float fresnelSheen = stSafePow(1.0 - ndv, 2.5);
        float sweepMask = (0.45 * smoothstep(0.42, 0.86, scH) + 0.55 * fresnelSheen) * (1.0 - scS * 0.85) * (1.0 - isCavity) * (1.0 - isFang);
        vec3 sweepCol = evalSweepSatinColor(form, scH, goldMask);

        float ridgeLine = stSafePow(1.0 - ndv, 3.4) * (1.0 - isCavity);
        vec3 accent = evalDragonAccent(form, 0.22 * goldMask);
        vec3 throatBounce = evalDragonAccent(form, 0.35 * goldMask) * (ndlU * mix(0.018, 0.075, isFang) * (1.0 - isCavity));

        color = baseMetal * (0.32 + 1.12 * ndlK + 0.42 * ndlF + 0.26 * ndlT + 0.40 * ndlR)
              + ibl * F * mix(1.42 * scAo, 0.35, isCavity)
              + vec3(0.74, 0.74, 0.98) * F * (specK * (0.34 + ndlK) + specF * (0.22 + ndlF) + specR * (0.26 + ndlR)) * scAo
              + sweepCol * (sw.x * sweepMask * 0.32)
              + throatBounce
              + accent * (ridgeLine * mix(0.075, 0.025, isFang));
    } else if (vPartType == 1 || vPartType == 2 || vPartType == 3) {
        // 倒掠背棘(1)、五刃尾鳍(2)、肘棘刃与五指弯勾镰刃龙爪(3)：3D 噪声锻钢石纹 + 同步 31 度掠光
        float damCoord = (vUv.y * 6.5 + vUv.x * 4.0) + (n0.r * 1.8 + n1.g * 0.8);
        float damWave = sin(damCoord * 2.2) * 0.5 + 0.5;
        float damStreak = smoothstep(0.32, 0.74, damWave);
        float damGrad = cos(damCoord * 2.2) * aaFade;
        float stoneH = n0.r * 0.62 + n1.g * 0.38;

        vec3 N = normalize(
            N0
            + T * (damGrad * 0.12 + (n1.r - 0.5) * 0.14 * aaFade)
            + B * ((n1.g - 0.5) * 0.14 * aaFade)
        );
        float ndv = max(abs(dot(N, V)), 0.02);
        vec3 R = reflect(-V, N);

        float rootDark = mix(0.68, 1.12, smoothstep(0.05, 0.75, vUv.y));
        float rough = mix(0.38, 0.19, damStreak * 0.5 + stoneH * 0.5);
        vec3 baseMetal = mix(vec3(0.0032, 0.0022, 0.0092), vec3(0.0096, 0.0068, 0.0240), damStreak * 0.45 + stoneH * 0.55) * rootDark;
        vec3 f0 = mix(vec3(0.095, 0.080, 0.190), vec3(0.22, 0.18, 0.36), damStreak * 0.5 + stoneH * 0.5);

        vec3 Hk = normalize(keyDir + V);
        vec3 Hf = normalize(fillDir + V);
        vec3 Hr = normalize(rimDir + V);
        float ndlK = stSaturate(dot(N, keyDir));
        float ndlF = stSaturate(dot(N, fillDir));
        float ndlT = stSaturate(dot(N, topFillDir));
        float ndlR = stSaturate(dot(N, rimDir));
        float specK = ggxDistribution(stSaturate(dot(N, Hk)), rough) * 0.13;
        float specF = ggxDistribution(stSaturate(dot(N, Hf)), max(rough * 0.90, 0.16)) * 0.062;
        float specR = ggxDistribution(stSaturate(dot(N, Hr)), max(rough * 0.86, 0.16)) * 0.10;
        vec3 F = fresnelSchlick(ndv, f0);
        vec3 ibl = evalObsidianIbl(R, rough, form);

        vec2 sw = evalDragonSweep31(vUv.x, 0.5 + (1.0 - vUv.y) * 0.45, vMeta.x);
        float tipMask = smoothstep(0.62, 0.99, vUv.y) * smoothstep(0.46, 0.86, vMeta.z);
        float ridgeLine = stSafePow(1.0 - ndv, 3.4);
        float bladeSheen = (0.25 + 0.75 * vUv.y) * (0.35 + 0.65 * stSafePow(1.0 - ndv, 2.4));
        vec3 sweepCol = evalSweepSatinColor(form, vUv.y, goldMask);
        vec3 accent = evalDragonAccent(form, stSaturate(tipMask * 0.96) * goldMask);

        color = baseMetal * (0.30 + 1.08 * ndlK + 0.40 * ndlF + 0.24 * ndlT + 0.36 * ndlR)
              + ibl * F * 1.34
              + vec3(0.74, 0.74, 0.98) * F * (specK * (0.32 + ndlK) + specF * (0.20 + ndlF) + specR * (0.24 + ndlR))
              + sweepCol * (sw.x * bladeSheen * 0.30)
              + accent * (tipMask * 0.32 * energyWave * pulseBoost + ridgeLine * 0.09);
    } else {
        // 主龙躯（PART_SCALE_BODY = 0）：手绘黑曜鳞片 PBR 浮雕与切线法线 + 深铁横叠腹甲 + 31 度物理门控掠光
        float bellyDist = abs(vUv.y - 0.5);
        float bellyMask = 1.0 - smoothstep(0.08, 0.17, bellyDist);
        float dorsalMask = smoothstep(0.28, 0.49, bellyDist);

        // 切线空间正交基对齐 scaleUv（u=环向, v=沿脊头向尾）
        vec3 surfT, surfB;
        evalUvTangentBasis(N0, dp1, dp2, dScale1, dScale2, surfT, surfB);

        // 1. 贴图黑曜龙鳞通道解码（宽凹槽保持深黑曜AO，仅细窄核心缝隙参与微脉发光）
        float scHeight = scaleTex.r;
        vec2 scNormXy = (scaleTex.gb * 2.0 - 1.0) * aaFade;
        float scTrough = scaleTex.a * aaFade;
        float scFineSeam = stSafePow(scaleTex.a, 4.5) * aaFade;
        float scSlope = stSaturate(length(scNormXy) * 1.55);
        float scBevel = smoothstep(0.42, 0.88, scHeight) * (1.0 - scTrough * 0.90);
        float scAo = mix(mix(0.28, 1.16, smoothstep(0.14, 0.84, scHeight)), 0.07, scTrough);

        // 2. 腹面深黑曜锻铁横叠坚甲（64 节紧密阶梯腹甲，仅前缘窄唇面反光，不泛灰泛白）
        float plateCoord = vUv.x * 64.0 + (bellyDist * bellyDist) * 18.0;
        float plateFrac = fract(plateCoord);
        float plateTrough = stSaturate((1.0 - smoothstep(0.0, 0.11, plateFrac)) + smoothstep(0.93, 1.0, plateFrac)) * aaFade;
        float plateFineSeam = stSafePow(plateTrough, 3.2) * 0.18;
        float plateLip = smoothstep(0.09, 0.17, plateFrac) * (1.0 - smoothstep(0.19, 0.34, plateFrac));
        float plateSlopeV = mix(0.66, -0.36, smoothstep(0.08, 0.92, plateFrac)) * (1.0 - plateTrough) * aaFade;
        float plateSlopeU = clamp((vUv.y - 0.5) * 4.2, -0.50, 0.50) * (1.0 - plateTrough) * aaFade;
        float plateAo = mix(mix(0.44, 1.02, smoothstep(0.12, 0.70, plateFrac)), 0.08, plateTrough);

        // 融合背侧黑曜鳞甲与腹面深铁横叠腹甲
        vec2 finalNormXy = mix(scNormXy * 0.92, vec2(plateSlopeU + scNormXy.x * 0.24, plateSlopeV + scNormXy.y * 0.20), bellyMask);
        float finalTrough = mix(scTrough, plateTrough, bellyMask);
        float finalFineSeam = mix(scFineSeam, plateFineSeam, bellyMask);
        float finalBevel = mix(scBevel, plateLip * (1.0 - plateTrough), bellyMask);
        float finalAo = mix(scAo, plateAo, bellyMask);
        float finalHeight = mix(scHeight, mix(0.30, 0.78, plateLip) + (scHeight - 0.5) * 0.14, bellyMask);

        float macroChar = smoothstep(0.20, 0.80, n0.r * 0.62 + n1.b * 0.38);
        float scaleTone = mix(0.80, 1.24, macroChar);

        vec3 N = normalize(
            N0
            + surfT * (finalNormXy.x + (n0.r - 0.5) * 0.07 * aaFade)
            + surfB * (finalNormXy.y + (n0.g - 0.5) * 0.07 * aaFade)
        );
        float ndv = max(abs(dot(N, V)), 0.02);
        vec3 R = reflect(-V, N);

        float veinPhase = sin(vWorldRel.x * 3.6 + vWorldRel.z * 3.0 + n0.r * 7.2 + n1.g * 2.6);
        float branchVein = smoothstep(0.962, 0.996, 1.0 - abs(veinPhase)) * smoothstep(0.46, 0.82, n0.b);
        float secondaryWave = stSafePow(0.5 + 0.5 * sin(vUv.x * 4.2 - StTime * 1.9 + n0.b * 3.0), 4.0);

        // 背侧与腹甲均保持暗紫黑曜基底，腹甲在二/三态仅保留暗古铜铁质微泽
        float roughScale = mix(0.36, 0.16, smoothstep(0.28, 0.86, finalHeight)) + (1.0 - macroChar) * 0.10;
        float rough = mix(mix(roughScale, 0.34, bellyMask), 0.72, finalTrough);

        vec3 dorsalObs = mix(vec3(0.0038, 0.0026, 0.0108), vec3(0.0132, 0.0092, 0.0315), smoothstep(0.18, 0.88, scHeight));
        float bellyGoldAmt = smoothstep(0.26, 0.52, form) * goldMask * 0.28;
        vec3 bellyIron = mix(vec3(0.0032, 0.0024, 0.0086), vec3(0.0068, 0.0044, 0.0052), bellyGoldAmt)
                       * (0.76 + 0.44 * plateLip + (scHeight - 0.5) * 0.16);
        vec3 obsAlbedo = mix(dorsalObs, bellyIron, bellyMask) * scaleTone * finalAo;

        vec3 dorsalF0 = mix(vec3(0.11, 0.09, 0.22), vec3(0.24, 0.20, 0.40), scBevel * macroChar);
        vec3 bellyF0 = mix(vec3(0.068, 0.056, 0.135), vec3(0.13, 0.088, 0.048), bellyGoldAmt)
                     + vec3(0.06, 0.05, 0.10) * plateLip;
        vec3 f0 = mix(mix(dorsalF0, bellyF0, bellyMask), vec3(0.016, 0.012, 0.028), finalTrough);

        vec3 Hk = normalize(keyDir + V);
        vec3 Hf = normalize(fillDir + V);
        vec3 Hr = normalize(rimDir + V);
        float ndlK = stSaturate(dot(N, keyDir));
        float ndlF = stSaturate(dot(N, fillDir));
        float ndlT = stSaturate(dot(N, topFillDir));
        float ndlR = stSaturate(dot(N, rimDir));
        float ndlU = stSaturate(dot(N, underDir));
        float specK = ggxDistribution(stSaturate(dot(N, Hk)), rough) * 0.15;
        float specF = ggxDistribution(stSaturate(dot(N, Hf)), max(rough * 0.90, 0.16)) * 0.068;
        float specR = ggxDistribution(stSaturate(dot(N, Hr)), max(rough * 0.84, 0.15)) * 0.115;
        vec3 F = fresnelSchlick(ndv, f0);
        vec3 ibl = evalObsidianIbl(R, rough, form);

        // 31 度双层物理门控掠光：聚焦凸起黑曜鳞棱与腹甲窄唇缘，凹槽保持漆黑，腹甲衰减避免整片泛亮
        vec2 sw = evalDragonSweep31(vUv.x, vUv.y, vMeta.x);
        vec3 sweepLightDir = normalize(vec3(0.55, 0.72, 0.42));
        float sweepSpec = ggxDistribution(stSaturate(dot(N, normalize(sweepLightDir + V))), 0.22) * 0.24;
        float fresnelSheen = stSafePow(1.0 - ndv, 2.5);
        float physicalGate = stSaturate(finalBevel * 0.72 + scSlope * (1.0 - bellyMask) * 0.45 + fresnelSheen * 0.42)
                           * (1.0 - finalTrough * 0.95) * mix(1.0, 0.45, bellyMask);
        vec3 sweepCol = evalSweepSatinColor(form, finalHeight, goldMask);
        float satinSweep = sw.x * physicalGate * (0.28 + 0.56 * ndlK + 0.24 * ndlT + sweepSpec);

        float bevelCatch = finalBevel * (0.24 + 0.74 * ndlK + 0.36 * ndlT + 0.32 * ndlR) * (1.0 - finalTrough) * mix(1.0, 0.32, bellyMask);
        float activeFissure = max(
            finalFineSeam * max(wavePulse * (0.42 + 0.48 * dorsalMask), sw.x * 0.65),
            branchVein * (0.35 + 0.65 * secondaryWave)
        ) * aaFade;
        float rimGlow = stSafePow(1.0 - ndv, 3.6);
        vec3 accent = evalDragonAccent(form, stSaturate(max(wavePulse, sw.x) * 0.76 + branchVein * 0.62) * goldMask);

        color = obsAlbedo * (0.30 + 1.12 * ndlK + 0.44 * ndlF + 0.28 * ndlT + 0.38 * ndlR)
              + ibl * F * (1.38 * finalAo)
              + vec3(0.76, 0.76, 1.00) * F * (specK * (0.36 + ndlK) + specF * (0.22 + ndlF) + specR * (0.26 + ndlR)) * finalAo
              + vec3(0.044, 0.038, 0.086) * bevelCatch
              + sweepCol * (satinSweep * 0.44)
              + evalDragonAccent(form, 0.14 * goldMask) * (ndlU * 0.018)
              + accent * (activeFissure * 0.16 * pulseBoost + rimGlow * 0.105);
    }

    color *= max(DragonMeta.z, 0.25);
    vec3 premul = stSanitize(color) * alpha;
    fragColor = vec4(premul, alpha);
}
