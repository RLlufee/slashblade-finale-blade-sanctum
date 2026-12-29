#version 150

#moj_import <annihilationblade:st_common.glsl>

// 魔龙夜陨 Tooltip 3.0 碑后三态魔龙翼专用片元着色器（预乘 Alpha 输出）
// Sampler0 = 魔龙翼精绘彩色贴图（RGBA）
// Sampler1 = 四通道语义掩码（R=翼膜, G=翼膜腹心薄透距离, B=骨甲高光棱脊, A=外缘尾边光带）
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

// x=kGold(0..1), y=fPurple(0..1), z=elapsedSec, w=transitionPulse(0..1)
uniform vec4 WingState;
// x=lightDirX, y=lightDirY, z=isSecondaryWing(0/1), w=spreadProgress(0..1)
uniform vec4 WingLight;
// x=invTexW, y=invTexH, z=hasMask(>0.5), w=motionEnergy(0..1)
uniform vec4 WingTexInfo;

in vec4 vMeta; // r=mode, g=mirrorOrStyle, b=depthOrGain, a=localAlpha
in vec2 vUv;

out vec4 fragColor;

float wHash21(vec2 p) {
    p = fract(p * vec2(234.34, 435.345));
    p += dot(p, p + 34.23);
    return fract(p.x * p.y);
}

float wNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = wHash21(i);
    float b = wHash21(i + vec2(1.0, 0.0));
    float c = wHash21(i + vec2(0.0, 1.0));
    float d = wHash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float wFbm(vec2 p) {
    float v = 0.0;
    float amp = 0.52;
    for (int i = 0; i < 3; i++) {
        v += amp * wNoise(p);
        p = p * 2.07 + vec2(5.31, -3.17);
        amp *= 0.50;
    }
    return v;
}

// 纤细枝状裂脉噪声（用于翼膜皮下裂脉、闪电与星渊裂隙）
float evalVeinField(vec2 uv, float t) {
    vec2 p = uv * vec2(5.4, 7.2);
    float warpA = wNoise(p * 0.65 + vec2(t * 0.16, -t * 0.13));
    float warpB = wNoise(p * 0.65 + vec2(-t * 0.12 + 4.1, t * 0.17 + 1.7));
    vec2 q = p + vec2(warpA - 0.5, warpB - 0.5) * 1.55;
    float r1 = 1.0 - abs(wNoise(q) * 2.0 - 1.0);
    float r2 = 1.0 - abs(wNoise(q * 2.25 + vec2(3.7, -2.3) - vec2(t * 0.24, 0.0)) * 2.0 - 1.0);
    float v1 = stSafePow(stSaturate(r1), 8.5);
    float v2 = stSafePow(stSaturate(r2), 10.5) * 0.78;
    return stSaturate(v1 + v2);
}

// 翼膜深处旋转魔法法阵双环与刻度符纹
float evalArcaneRing(vec2 uv, float t) {
    vec2 p = (uv - vec2(0.45, 0.58)) * vec2(1.12, 1.0);
    float r = length(p);
    float ang = stSafeAtan(p.y, p.x);
    float ringA = exp(-pow((r - 0.23) / 0.015, 2.0));
    float ringB = exp(-pow((r - 0.37) / 0.012, 2.0));
    float ringC = exp(-pow((r - 0.30) / 0.008, 2.0));
    float tickA = smoothstep(0.05, 0.68, sin(ang * 12.0 - t * 1.15));
    float tickB = smoothstep(0.12, 0.75, sin(ang * 20.0 + t * 0.85));
    float hexStar = exp(-pow(abs(sin(ang * 3.0 - t * 0.45)) * r - 0.16, 2.0) / 0.00055) * smoothstep(0.39, 0.34, r) * smoothstep(0.10, 0.16, r);
    return stSaturate(ringA * (0.50 + 0.50 * tickA) + ringB * (0.42 + 0.58 * tickB) * 0.82 + ringC * 0.45 + hexStar * 0.55);
}

// 离散闪烁星尘微点
float evalStarDust(vec2 uv, float t) {
    vec2 cell = floor(uv * vec2(30.0, 38.0));
    vec2 f = fract(uv * vec2(30.0, 38.0));
    float h1 = wHash21(cell);
    float h2 = wHash21(cell + vec2(17.3, 9.1));
    vec2 center = vec2(0.20 + 0.60 * h1, 0.20 + 0.60 * h2);
    float d = length(f - center);
    float present = step(0.76, wHash21(cell + vec2(5.2, 13.7)));
    float twinkle = 0.45 + 0.55 * sin(t * (2.6 + 3.8 * h1) + h2 * 6.28318);
    return present * twinkle * exp(-d * d * 36.0);
}

void main() {
    float kGold = stSaturate(WingState.x);
    float fPurple = stSaturate(WingState.y);
    float timeSec = WingState.z;
    float pulse = stSaturate(WingState.w);

    float lx = WingLight.x;
    float ly = WingLight.y;
    float isSecondary = stSaturate(WingLight.z);
    float spreadProg = stSaturate(WingLight.w);

    vec2 invTex = max(WingTexInfo.xy, vec2(1.0e-4));
    float hasMask = WingTexInfo.z;
    float motionEnergy = stSaturate(WingTexInfo.w);

    float modeRaw = vMeta.r;
    float styleArg = vMeta.g;
    float depthMul = vMeta.b;
    float localAlpha = vMeta.a;

    // 顶层一致控制流：采样基图、语义掩码、4-tap 高度邻域与双圈外扩光晕
    vec2 uvClamped = clamp(vUv, vec2(0.001), vec2(0.999));
    vec4 baseSamp = textureLod(Sampler0, uvClamped, 0.0);
    vec4 maskSamp = (hasMask > 0.5)
        ? textureLod(Sampler1, uvClamped, 0.0)
        : vec4(0.35, 0.25, 0.20, 0.10);

    vec4 sL = textureLod(Sampler0, clamp(uvClamped - vec2(invTex.x, 0.0), vec2(0.001), vec2(0.999)), 0.0);
    vec4 sR = textureLod(Sampler0, clamp(uvClamped + vec2(invTex.x, 0.0), vec2(0.001), vec2(0.999)), 0.0);
    vec4 sU = textureLod(Sampler0, clamp(uvClamped - vec2(0.0, invTex.y), vec2(0.001), vec2(0.999)), 0.0);
    vec4 sD = textureLod(Sampler0, clamp(uvClamped + vec2(0.0, invTex.y), vec2(0.001), vec2(0.999)), 0.0);

    // 双圈外扩采样（供贴边近晕、外扩魔焰气场与幻翼残影共用）
    vec2 rIn = invTex * 2.6;
    vec2 rOut = invTex * 6.0;
    float hA1 = 0.25 * (
        textureLod(Sampler0, clamp(uvClamped + vec2( rIn.x,  rIn.y), vec2(0.001), vec2(0.999)), 0.0).a +
        textureLod(Sampler0, clamp(uvClamped + vec2(-rIn.x,  rIn.y), vec2(0.001), vec2(0.999)), 0.0).a +
        textureLod(Sampler0, clamp(uvClamped + vec2( rIn.x, -rIn.y), vec2(0.001), vec2(0.999)), 0.0).a +
        textureLod(Sampler0, clamp(uvClamped + vec2(-rIn.x, -rIn.y), vec2(0.001), vec2(0.999)), 0.0).a
    );
    float hA2 = 0.25 * (
        textureLod(Sampler0, clamp(uvClamped + vec2( rOut.x, 0.0), vec2(0.001), vec2(0.999)), 0.0).a +
        textureLod(Sampler0, clamp(uvClamped + vec2(-rOut.x, 0.0), vec2(0.001), vec2(0.999)), 0.0).a +
        textureLod(Sampler0, clamp(uvClamped + vec2(0.0,  rOut.y), vec2(0.001), vec2(0.999)), 0.0).a +
        textureLod(Sampler0, clamp(uvClamped + vec2(0.0, -rOut.y), vec2(0.001), vec2(0.999)), 0.0).a
    );

    // 火焰气场多阶扭曲采样（强火焰拉扯与羽化，打碎贴图原轮廓硬边）
    vec2 flameFlowUv = uvClamped * vec2(6.5, 8.5) + vec2(timeSec * 1.6, timeSec * 3.1);
    float flameTurb = wFbm(flameFlowUv);
    float flameTurb2 = wFbm(flameFlowUv * 2.15 - vec2(timeSec * 2.9, -timeSec * 2.2));
    vec2 wOffA = vec2((flameTurb - 0.44) * 0.085, (flameTurb2 - 0.36) * 0.095);
    vec2 wOffB = vec2((flameTurb2 - 0.42) * 0.125, (flameTurb - 0.32) * 0.135);
    float flameSrcA = textureLod(Sampler0, clamp(uvClamped + wOffA, vec2(0.002), vec2(0.998)), 0.0).a;
    float flameSrcB = textureLod(Sampler0, clamp(uvClamped + wOffB, vec2(0.002), vec2(0.998)), 0.0).a;

    if (localAlpha <= 0.004) {
        discard;
    }

    // ── 模式 4 (modeRaw >= 0.74)：璀璨旋转八芒十字星芒 & 飞火星烬粒子 ──
    if (modeRaw >= 0.74) {
        vec2 p = vUv * 2.0 - vec2(1.0);
        float d = length(p);
        if (d >= 1.0) {
            discard;
        }
        bool isGrandStar = (styleArg > 0.45);
        vec3 c1 = vec3(0.68, 0.28, 1.00);
        vec3 c2 = vec3(1.00, 0.74, 0.14);
        vec3 c3 = mix(vec3(0.76, 0.24, 1.00), vec3(1.00, 0.80, 0.24), smoothstep(0.28, 0.82, styleArg));
        vec3 tint = mix(mix(c1, c2, kGold), c3, fPurple);

        if (isGrandStar) {
            float ang = timeSec * 1.55 + styleArg * 6.28318;
            float ca = cos(ang);
            float sa = sin(ang);
            vec2 rp = vec2(ca * p.x - sa * p.y, sa * p.x + ca * p.y);
            // 醒目八芒：修长针锋主十字 + 45 度副十字 + 中心聚核 + 柔光环晕
            float rayMain = exp(-abs(rp.x) * 13.5) * exp(-abs(rp.y) * 2.0)
                          + exp(-abs(rp.y) * 13.5) * exp(-abs(rp.x) * 2.0);
            vec2 dp = vec2(rp.x + rp.y, rp.x - rp.y) * 0.70710678;
            float rayDiag = (exp(-abs(dp.x) * 16.5) * exp(-abs(dp.y) * 3.4)
                           + exp(-abs(dp.y) * 16.5) * exp(-abs(dp.x) * 3.4)) * 0.62;
            float core = exp(-d * d * 14.0);
            float halo = stSafePow(1.0 - d, 1.8) * 0.52;
            float shape = stSaturate(rayMain * 0.96 + rayDiag + core * 1.05 + halo);
            float a = shape * localAlpha;
            if (a <= 0.004) {
                discard;
            }
            vec3 col = mix(tint * 1.24, vec3(1.00, 0.97, 0.92), stSaturate(core * 0.78 + rayMain * 0.22)) * depthMul;
            fragColor = vec4(stSanitize(col) * a, a);
        } else {
            float fall = 1.0 - d;
            float glow = stSafePow(fall, 1.7);
            float core = exp(-d * d * 8.5);
            float a = glow * localAlpha;
            if (a <= 0.004) {
                discard;
            }
            vec3 col = mix(tint * 1.18, vec3(1.00, 0.96, 0.88), core * 0.62) * depthMul;
            fragColor = vec4(stSanitize(col) * a, a);
        }
        return;
    }

    // ── 模式 3 (0.50 <= modeRaw < 0.74)：翼尖宏大星渊流焰大拖尾 & 跨指骨跳动龙雷电弧 ──
    if (modeRaw >= 0.50) {
        float u = stSaturate(vUv.x);
        float v = clamp(vUv.y, -1.0, 1.0);
        float absV = abs(v);

        // styleArg > 0.88 切换为高能锯齿闪电弧模式，其余为宽幅星渊流焰大拖尾模式
        if (styleArg > 0.88) {
            float boltSeed = floor(timeSec * 14.0) * 1.73 + depthMul * 19.1;
            float jag = (wNoise(vec2(u * 14.0 - timeSec * 18.0, boltSeed)) - 0.5) * 0.88
                      + (wNoise(vec2(u * 30.0 + timeSec * 24.0, boltSeed + 4.3)) - 0.5) * 0.36;
            float dBolt = abs(v - jag * sin(u * 3.14159265));
            float endFade = smoothstep(0.0, 0.08, u) * (1.0 - smoothstep(0.92, 1.0, u));
            float boltCore = exp(-pow(dBolt / 0.14, 2.0));
            float boltGlow = exp(-pow(dBolt / 0.56, 2.0)) * 0.68;
            float a = stSaturate((boltCore + boltGlow) * endFade * localAlpha);
            if (a <= 0.004) {
                discard;
            }
            vec3 b1 = vec3(0.66, 0.24, 1.00);
            vec3 b2 = vec3(1.00, 0.72, 0.14);
            vec3 b3 = mix(vec3(0.74, 0.22, 1.00), vec3(1.00, 0.82, 0.28), step(0.50, fract(boltSeed * 0.37)));
            vec3 bCol = mix(mix(b1, b2, kGold), b3, fPurple);
            vec3 col = mix(bCol * 1.22, vec3(1.00, 0.97, 0.94), boltCore * 0.76);
            fragColor = vec4(stSanitize(col) * a, a);
            return;
        }

        // 宏大宽幅翻滚星雾流焰拖尾：炽亮电弧主芯 + 翻卷焰气宽翼 + 离散星芒亮点
        float f1 = wFbm(vec2(u * 5.8 - timeSec * 4.8 + styleArg * 6.7, v * 2.2 + timeSec * 1.5));
        float f2 = wNoise(vec2(u * 14.5 - timeSec * 8.2 + styleArg * 3.3, v * 4.0 - timeSec * 2.8));
        float turb = f1 * 0.64 + f2 * 0.36;
        float vWave = v + (turb - 0.5) * (0.46 + 0.68 * u);
        float absVW = abs(vWave);

        float headIn = smoothstep(0.0, 0.055, u);
        float tailOut = stSafePow(1.0 - u, 0.92);
        float taper = mix(1.0, 0.42, u);
        // 双流电芒主芯 + 宽幅翻卷星焰羽雾
        float coreA = exp(-pow(absVW / max(0.16 * mix(1.0, 0.34, u), 0.045), 2.0));
        float coreB = exp(-pow(abs(v - sin(u * 10.0 - timeSec * 6.5 + styleArg * 5.0) * 0.32 * (0.3 + 0.7 * u)) / 0.12, 2.0)) * 0.55;
        float plume = exp(-pow(absVW / max(0.76 * taper, 0.20), 2.0)) * (0.48 + 0.52 * f1) * smoothstep(0.24, 0.78, f1 + 0.36 * (1.0 - absV));
        float sparks = stSafePow(f2, 3.4) * exp(-pow(absV / 0.85, 2.0)) * (1.0 - u * 0.28);

        float a = stSaturate((coreA * 0.95 + coreB * 0.62 + plume * 0.86 + sparks * 0.82) * headIn * tailOut * localAlpha);
        if (a <= 0.004) {
            discard;
        }

        // 三态醒目流焰色板（一态深渊电紫无暖金 / 二态焚天熔金烈焰 / 三态帝王紫焰配古金星芒芯）
        vec3 outer1 = vec3(0.42, 0.08, 0.96);
        vec3 mid1   = vec3(0.68, 0.24, 1.00);
        vec3 core1  = vec3(0.92, 0.74, 1.00);

        vec3 outer2 = vec3(0.94, 0.28, 0.02);
        vec3 mid2   = vec3(1.00, 0.62, 0.08);
        vec3 core2  = vec3(1.00, 0.94, 0.58);

        vec3 outer3 = vec3(0.54, 0.08, 1.00);
        float secGoldMix = mix(1.0, 0.25, isSecondary);
        vec3 mid3   = mix(vec3(0.78, 0.24, 1.00), vec3(1.00, 0.70, 0.16), smoothstep(0.35, 0.85, styleArg) * 0.65 * secGoldMix);
        vec3 core3  = mix(vec3(0.94, 0.62, 1.00), vec3(1.00, 0.88, 0.36), stSaturate(styleArg * 0.90 + coreA * 0.35) * secGoldMix);

        vec3 outerC = mix(mix(outer1, outer2, kGold), outer3, fPurple);
        vec3 midC   = mix(mix(mid1,   mid2,   kGold), mid3,   fPurple);
        vec3 coreC  = mix(mix(core1,  core2,  kGold), core3,  fPurple);

        vec3 col = mix(outerC, midC, stSaturate(plume * 1.15));
        col = mix(col, coreC, stSaturate(coreA * 0.86 + coreB * 0.50 + sparks * 0.65));
        col *= (1.14 + 0.26 * depthMul + 0.28 * pulse);
        fragColor = vec4(stSanitize(col) * a, a);
        return;
    }

    // ── 模式 2 (0.30 <= modeRaw < 0.50)：翼外宽幅翻涌魔焰气场（多阶火舌侵蚀与柔和羽化，无剪纸硬边） ──
    if (modeRaw >= 0.30) {
        float rootSuppress = 1.0 - smoothstep(0.74, 0.92, uvClamped.x);
        float tipFocus = 0.38 + 0.62 * smoothstep(0.18, 0.95, 1.0 - uvClamped.x);
        // 用柔和双阶扭曲距离场 + 高对比火舌侵蚀打碎原图硬边，形成丝缕蒸腾的燃烧火焰
        float softSilhouette = flameSrcA * 0.45 + flameSrcB * 0.35 + hA2 * 0.20;
        float firePattern = flameTurb * 0.56 + flameTurb2 * 0.44;
        float erodedFlame = stSafePow(smoothstep(0.18, 0.92, softSilhouette * (0.28 + 1.25 * firePattern)), 1.55);
        float tongueCore = smoothstep(0.46, 0.88, firePattern) * softSilhouette;
        float wispyOuter = stSafePow(stSaturate(hA2 * 0.50 + flameSrcB * 0.50), 2.0) * smoothstep(0.26, 0.86, flameTurb2);
        // 边缘向贴图外框柔顺消散，防止触碰 UV 边界被截出直线
        float boxGuard = smoothstep(0.0, 0.07, uvClamped.x) * smoothstep(0.0, 0.07, uvClamped.y) * smoothstep(1.0, 0.93, uvClamped.y);

        float auraField = stSaturate(erodedFlame * 0.88 + wispyOuter * 0.52) * boxGuard;
        float a = auraField * rootSuppress * tipFocus * localAlpha;
        if (a <= 0.004) {
            discard;
        }
        vec3 f1 = mix(vec3(0.32, 0.05, 0.86), vec3(0.78, 0.36, 1.00), tongueCore);
        vec3 f2 = mix(vec3(0.86, 0.22, 0.02), vec3(1.00, 0.82, 0.26), tongueCore);
        vec3 f3 = mix(
            vec3(0.44, 0.05, 0.94),
            mix(vec3(0.82, 0.26, 1.00), vec3(1.00, 0.80, 0.26), smoothstep(0.44, 0.92, 1.0 - uvClamped.x) * tongueCore * mix(1.0, 0.30, isSecondary)),
            0.80
        );
        vec3 fCol = mix(mix(f1, f2, kGold), f3, fPurple) * (1.14 * depthMul);
        fragColor = vec4(stSanitize(fCol) * a, a);
        return;
    }

    // ── 模式 1 (0.12 <= modeRaw < 0.30)：大跨度星雾消散幻翼残影（仅留碎散能量边缘与裂脉，无硬边叠板） ──
    if (modeRaw >= 0.12) {
        float rootFade = 1.0 - smoothstep(0.58, 0.84, uvClamped.x);
        float tipFocus = smoothstep(0.28, 0.94, 1.0 - uvClamped.x);
        float edgeBandG = stSaturate(maskSamp.a);
        float boneRidgeG = stSaturate(maskSamp.b);
        float memMaskG = stSaturate(maskSamp.r);
        float veinG = evalVeinField(uvClamped, timeSec - 0.22) * memMaskG;
        // 噪声侵蚀溶解：残影随风化为飘散魔力光丝而非实心复制片
        float dissolve = smoothstep(0.22, 0.82, flameTurb * 0.55 + flameTurb2 * 0.45 + edgeBandG * 0.35);
        float rimG = stSafePow(smoothstep(0.36, 0.95, edgeBandG), 1.45);
        float outerHaloG = stSaturate(hA1 * 0.65 + hA2 * 0.50) * (1.0 - baseSamp.a * 0.72);

        float silhouetteGlow = stSaturate(
            rimG * 0.92 * baseSamp.a
            + outerHaloG * 0.78
            + boneRidgeG * 0.36 * baseSamp.a
            + veinG * 0.64 * baseSamp.a
        ) * dissolve;
        float a = silhouetteGlow * rootFade * (0.22 + 0.78 * tipFocus) * localAlpha;
        if (a <= 0.004) {
            discard;
        }
        vec3 g1 = mix(vec3(0.46, 0.12, 0.96), vec3(0.84, 0.54, 1.00), rimG);
        vec3 g2 = mix(vec3(0.96, 0.36, 0.03), vec3(1.00, 0.84, 0.32), rimG);
        vec3 g3 = mix(vec3(0.62, 0.16, 1.00), vec3(1.00, 0.82, 0.28), rimG * tipFocus * 0.72);
        vec3 gCol = mix(mix(g1, g2, kGold), g3, fPurple) * (1.16 * depthMul);
        fragColor = vec4(stSanitize(gCol) * a, a);
        return;
    }

    // ── 模式 0 (modeRaw < 0.12)：魔龙翼精绘蒙皮本体 + 醒目魔法电弧勾边 + 近身外辉 ──
    float isRight = styleArg;
    float rootEdgeFade = 1.0 - smoothstep(0.955, 0.992, vUv.x);
    float rootHaloSuppress = 1.0 - smoothstep(0.82, 0.94, uvClamped.x);
    float tipReach = stSaturate(1.0 - uvClamped.x);
    float breath = 0.78 + 0.22 * sin(timeSec * 2.3 + isRight * 0.45 + isSecondary * 1.1);

    // 沿外廓高速流动的强电弧脉冲（由翼根经五指骨向尖端奔涌）
    float arcWave = 0.5 + 0.5 * sin(uvClamped.x * 18.0 + uvClamped.y * 11.0 + timeSec * 5.4 - isRight * 1.2);
    float arcNoise = wNoise(vec2(uvClamped.x * 13.0 - timeSec * 2.8, uvClamped.y * 13.0 + timeSec * 1.9));
    float rimArc = stSafePow(1.0 - abs(arcNoise * 2.0 - 1.0), 3.2);
    float rimEnergy = 0.76 + 0.38 * arcWave + 0.56 * rimArc + 0.38 * motionEnergy + 0.42 * pulse;

    // 贴边近晕（与外扩魔焰场过渡衔接）
    float outerHaloField = stSaturate(hA1 * 0.86 + hA2 * 0.62) * (1.0 - baseSamp.a * 0.82) * rootHaloSuppress;
    float haloFormGain = mix(0.72, 1.08, stSaturate(max(kGold, fPurple) + spreadProg * 0.30)) * mix(1.0, 0.72, isSecondary);
    float haloA = stSaturate(outerHaloField * haloFormGain * (0.72 + 0.30 * rimEnergy) * localAlpha);

    vec3 haloCol1 = vec3(0.62, 0.22, 1.00);
    vec3 haloCol2 = mix(vec3(0.98, 0.44, 0.04), vec3(1.00, 0.84, 0.28), hA1);
    vec3 haloCol3 = mix(vec3(0.72, 0.20, 1.00), vec3(1.00, 0.82, 0.28), stSaturate(tipReach * 0.82 * hA1 + rimArc * 0.42));
    vec3 haloRgb = mix(mix(haloCol1, haloCol2, kGold), haloCol3, fPurple) * (1.20 * depthMul);

    float bodyA = baseSamp.a * localAlpha * rootEdgeFade;
    if (bodyA <= 0.005 && haloA <= 0.004) {
        discard;
    }

    // 仅处于本体外侧光晕区时，直接输出预乘外辉
    if (bodyA <= 0.005) {
        fragColor = vec4(stSanitize(haloRgb) * haloA, haloA);
        return;
    }

    float memMask = stSaturate(maskSamp.r);
    float memCenter = stSaturate(maskSamp.g);
    float boneRidge = stSaturate(maskSamp.b);
    float edgeBand = stSaturate(maskSamp.a);
    float boneMask = 1.0 - memMask;

    // 1. 4-tap 实时浮雕法线（右翼翻转 X 梯度，保证左右翼一致受光）
    float lumC = dot(baseSamp.rgb, vec3(0.299, 0.587, 0.114));
    float lumL = dot(sL.rgb, vec3(0.299, 0.587, 0.114)) * sL.a;
    float lumR = dot(sR.rgb, vec3(0.299, 0.587, 0.114)) * sR.a;
    float lumU = dot(sU.rgb, vec3(0.299, 0.587, 0.114)) * sU.a;
    float lumD = dot(sD.rgb, vec3(0.299, 0.587, 0.114)) * sD.a;
    float sideFlip = (isRight > 0.5) ? -1.0 : 1.0;
    float reliefScale = mix(2.85, 1.35, memMask);
    vec3 N = normalize(vec3((lumL - lumR) * reliefScale * sideFlip, (lumU - lumD) * reliefScale, 0.72));

    vec3 lightDir = normalize(vec3(lx * 0.70 + 0.18, -ly * 0.55 + 0.36, 0.80));
    vec3 H = normalize(lightDir + vec3(0.0, 0.0, 1.0));
    float ndl = stSaturate(dot(N, lightDir));
    float specBone = stSafePow(stSaturate(dot(N, H)), 42.0) * boneMask;
    float specMem = stSafePow(stSaturate(dot(N, H)), 14.0) * memMask;

    // 2. 动态能量场（枝状皮下裂脉、旋转魔法双环法阵、星尘、强轮廓勾边与切态冲击波）
    float veinField = evalVeinField(uvClamped, timeSec + isSecondary * 2.7);
    float starDust = evalStarDust(uvClamped, timeSec + isRight * 1.9);
    float arcaneRing = evalArcaneRing(uvClamped, timeSec * (isRight > 0.5 ? -1.0 : 1.0));
    float pulseWave = pulse * exp(-pow((tipReach - (1.0 - pulse)) / 0.18, 2.0));

    float sharpRim = stSafePow(smoothstep(0.56, 0.95, edgeBand), 1.35) * rootHaloSuppress;
    float softRim = smoothstep(0.14, 0.86, edgeBand) * rootHaloSuppress;
    float tipBoost = 0.78 + 0.68 * smoothstep(0.28, 0.96, tipReach);

    // 3. 三态华丽魔法渲染（保持黑曜雕刻主体与高对比醒目能量场）
    // 形态一（封印淬血）：冷黑曜雕骨 + 浓郁暗渊紫膜 + 醒目冷电紫魔力勾边与法阵微光（不含暖金）
    vec3 bone1 = baseSamp.rgb * vec3(0.80, 0.78, 0.98) * (0.60 + 0.62 * ndl);
    bone1 += vec3(0.62, 0.34, 1.00) * (specBone * 0.40 + boneRidge * (0.18 + 0.22 * ndl));
    vec3 mem1 = baseSamp.rgb * vec3(0.66, 0.52, 0.94) * (0.58 + 0.48 * ndl);
    mem1 += vec3(0.48, 0.14, 0.94) * (memCenter * 0.18 * breath + veinField * memCenter * 0.42 * breath);
    mem1 += vec3(0.68, 0.34, 1.00) * (arcaneRing * memCenter * 0.26 * breath);
    mem1 += vec3(0.82, 0.62, 1.00) * (starDust * memCenter * 0.60);
    vec3 col1 = mix(bone1, mem1, memMask);
    col1 += vec3(0.60, 0.20, 1.00) * (softRim * 0.46 * rimEnergy);
    col1 += vec3(0.92, 0.72, 1.00) * (sharpRim * 0.82 * rimEnergy * tipBoost);

    // 形态二（龙魂复苏）：黑曜焦底 + 璀璨金缮骨锋 + 熔金裂脉与灼金法阵 + 炽焰勾边
    vec3 darkObs2 = vec3(lumC) * vec3(0.70, 0.58, 0.64);
    vec3 bone2 = mix(baseSamp.rgb * vec3(0.70, 0.64, 0.70), darkObs2, 0.45) * (0.56 + 0.66 * ndl);
    float kintsugiBevel = stSafePow(boneRidge, 1.24);
    bone2 += vec3(1.00, 0.76, 0.18) * (kintsugiBevel * (0.58 + 0.40 * ndl + 0.20 * breath) + specBone * 0.56);

    vec3 mem2 = vec3(lumC) * vec3(0.46, 0.26, 0.42) * (0.52 + 0.46 * ndl);
    float veinMask2 = stSafePow(veinField, 1.08) * (0.36 + 0.64 * memCenter);
    float sss2 = stSafePow(memCenter, 1.65) * (0.24 + 0.12 * breath);
    mem2 += vec3(0.80, 0.26, 0.04) * sss2;
    mem2 += mix(vec3(0.98, 0.42, 0.04), vec3(1.00, 0.90, 0.36), veinMask2) * (veinMask2 * (1.16 + 0.30 * breath));
    mem2 += vec3(1.00, 0.78, 0.24) * (arcaneRing * memCenter * 0.48 * breath);
    mem2 += vec3(1.00, 0.90, 0.46) * (starDust * (0.25 + 0.75 * memCenter) * 0.95);
    vec3 col2 = mix(bone2, mem2, memMask);
    col2 += vec3(1.00, 0.44, 0.04) * (softRim * 0.58 * rimEnergy);
    col2 += vec3(1.00, 0.92, 0.50) * (sharpRim * 1.06 * rimEnergy * tipBoost);

    // 形态三（神陨夜陨）：深渊黑曜骨甲配古金锋棱 + 帝王紫星渊裂隙、星环法阵、星尘 + 紫金电芒醒目勾边
    float secDamp = mix(1.0, 0.72, isSecondary);
    vec3 bone3 = baseSamp.rgb * vec3(0.70, 0.62, 0.94) * (0.54 + 0.66 * ndl);
    float regalGold = stSafePow(boneRidge, 1.30);
    bone3 += vec3(1.00, 0.80, 0.24) * (regalGold * (0.60 + 0.38 * ndl) * mix(1.0, 0.72, isSecondary) + specBone * 0.38);
    bone3 += vec3(0.72, 0.26, 1.00) * (specBone * 0.34);

    vec3 mem3 = baseSamp.rgb * vec3(0.56, 0.34, 0.92) * (0.50 + 0.46 * ndl);
    float riftMask3 = stSafePow(veinField, 1.24) * (0.28 + 0.72 * memCenter);
    float abyssCore3 = stSafePow(memCenter, 1.55);
    mem3 += vec3(0.48, 0.12, 0.96) * (abyssCore3 * (0.28 + 0.14 * breath) * secDamp);
    mem3 += mix(vec3(0.70, 0.20, 1.00), vec3(1.00, 0.86, 0.40), riftMask3 * 0.52) * (riftMask3 * (0.98 + 0.28 * breath) * secDamp);
    mem3 += mix(vec3(0.78, 0.30, 1.00), vec3(1.00, 0.82, 0.30), 0.44) * (arcaneRing * abyssCore3 * 0.62 * breath * secDamp);
    mem3 += mix(vec3(0.94, 0.76, 1.00), vec3(1.00, 0.88, 0.42), step(0.46, uvClamped.y)) * (starDust * (0.30 + 0.70 * abyssCore3) * 1.48 * secDamp);
    vec3 col3 = mix(bone3, mem3, memMask);
    float goldTipFactor = stSaturate(smoothstep(0.38, 0.90, tipReach) * 0.78 + rimArc * 0.42);
    vec3 rimCore3 = mix(vec3(0.76, 0.26, 1.00), vec3(1.00, 0.80, 0.24), goldTipFactor);
    col3 += vec3(0.66, 0.16, 1.00) * (softRim * 0.56 * rimEnergy * secDamp);
    col3 += rimCore3 * (sharpRim * 0.92 * rimEnergy * tipBoost * mix(1.0, 0.78, isSecondary));

    vec3 col = mix(mix(col1, col2, kGold), col3, fPurple);

    // 皮革高光补光与切态冲击波
    vec3 memSpecTint = mix(mix(vec3(0.66, 0.42, 0.96), vec3(1.00, 0.74, 0.34), kGold), vec3(0.84, 0.52, 1.00), fPurple);
    col += memSpecTint * (specMem * 0.18);
    vec3 pulseCol = mix(mix(vec3(0.68, 0.30, 1.00), vec3(1.00, 0.78, 0.26), kGold), vec3(0.88, 0.52, 1.00), fPurple);
    col += pulseCol * (pulseWave * (0.44 + 0.62 * max(boneRidge, max(sharpRim, veinField * memMask))));

    // 靠近石碑背面的翼根柔和投射阴影
    float steleAo = mix(1.0, 0.44, smoothstep(0.76, 0.96, uvClamped.x));
    col *= steleAo * depthMul;

    // 保留翼膜半透明衰减，并将本体与外扩光晕按预乘 Alpha 合并
    float memAlphaMod = mix(1.0, mix(0.96, 0.90, max(kGold, fPurple) * memCenter), memMask);
    float mainA = stSaturate(bodyA * memAlphaMod);
    vec3 premulRgb = stSanitize(col) * mainA + stSanitize(haloRgb) * haloA * (1.0 - mainA);
    float outA = stSaturate(mainA + haloA * (1.0 - mainA));
    fragColor = vec4(premulRgb, outA);
}
