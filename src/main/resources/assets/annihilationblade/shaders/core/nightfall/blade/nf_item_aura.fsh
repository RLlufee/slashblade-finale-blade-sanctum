#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// 魔龙夜陨物品图标贴身特效片元着色器（单批次预乘混合：主刀外焰/雷弧/星芒 + 刀鞘束带微旋封印环与暗芯空间裂纹）
// Sampler0=nf_vfx_ink_flame, Sampler1=nf_vfx_lightning_arc, Sampler2=nf_vfx_dragon_rune_ring, Sampler3=nf_vfx_void_claw_rift, Noise3D=GL_TEXTURE12
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
uniform sampler3D Noise3D;

uniform vec4 ColorModulator;
uniform float StTime;
uniform vec4 AuraPhase; // x=formProgress(0一态, 0.5二态, 1三态), y=isGui(>0.5), z=energyScale, w=hasNoise3D(>0.5)

in vec4 vColor;
in vec2 vUv;

out vec4 fragColor;

vec4 sampleAuraNoise(vec3 p, float hasTex) {
    if (hasTex > 0.5) {
        return textureLod(Noise3D, p, 0.0);
    }
    float n1 = stNoise3(p * 2.5);
    float n2 = stNoise3(p * 5.0 + vec3(2.3, 1.7, 3.1));
    return vec4(n1, n2, fract(n1 * 1.93 + n2), n1 * 0.55 + n2 * 0.45);
}

// 4 点轻度盒式过滤手绘焰图，保留火焰舌状剪影并抑制细散飞白噪点翻白
vec4 sampleSmoothFlame(vec2 uv) {
    vec2 o = vec2(0.0045, 0.0055);
    vec4 s0 = textureLod(Sampler0, vec2(fract(uv.x - o.x), clamp(uv.y - o.y, 0.02, 0.98)), 0.0);
    vec4 s1 = textureLod(Sampler0, vec2(fract(uv.x + o.x), clamp(uv.y - o.y, 0.02, 0.98)), 0.0);
    vec4 s2 = textureLod(Sampler0, vec2(fract(uv.x - o.x), clamp(uv.y + o.y, 0.02, 0.98)), 0.0);
    vec4 s3 = textureLod(Sampler0, vec2(fract(uv.x + o.x), clamp(uv.y + o.y, 0.02, 0.98)), 0.0);
    return 0.25 * (s0 + s1 + s2 + s3);
}

void main() {
    float mode = vColor.r;
    float seed = vColor.g;
    float power = max(vColor.b, 0.05);
    float alphaIn = stSaturate(vColor.a);
    if (alphaIn <= 0.004) {
        discard;
    }

    float form = stSaturate(AuraPhase.x);
    float energy = max(AuraPhase.z, 0.2);
    float hasNoise = AuraPhase.w;
    float t12 = smoothstep(0.14, 0.46, form);
    float t23 = smoothstep(0.54, 0.86, form);

    // 三态高饱和主色（压低次要通道防止 AgX 去饱和翻白）：
    // 一态=冷渊靛蓝->电王室紫(不含暖金) / 二态=火山深赤->炽燃熔金 / 三态=深帝王紫焰+古金锋芒
    vec3 f1Outer = vec3(0.08, 0.03, 1.35);
    vec3 f1Mid   = vec3(0.32, 0.03, 1.92);
    vec3 f1Core  = vec3(0.72, 0.34, 2.25);

    vec3 f2Outer = vec3(1.15, 0.06, 0.005);
    vec3 f2Mid   = vec3(2.05, 0.46, 0.012);
    vec3 f2Core  = vec3(2.45, 1.24, 0.08);

    vec3 f3Outer = vec3(0.28, 0.015, 1.55);
    vec3 f3Mid   = vec3(0.62, 0.035, 2.08);
    vec3 f3Core  = vec3(2.25, 0.92, 0.035);

    vec3 colOuter = mix(mix(f1Outer, f2Outer, t12), f3Outer, t23);
    vec3 colMid   = mix(mix(f1Mid, f2Mid, t12), f3Mid, t23);
    vec3 colCore  = mix(mix(f1Core, f2Core, t12), f3Core, t23);

    // ─── Mode 0 (<0.22)：前景主刀贴身水墨龙炎（vUv.x 沿柄->尖，vUv.y=0 贴刀边 -> 1 焰梢） ───
    if (mode < 0.22) {
        vec4 n0 = sampleAuraNoise(vec3(vUv.x * 2.2 - StTime * 0.28, vUv.y * 1.6, seed * 3.7), hasNoise);
        float hiltMask = mix(0.22, 1.0, smoothstep(0.06, 0.26, vUv.x));
        float tipTaper = smoothstep(0.0, 0.07, vUv.x) * (1.0 - smoothstep(0.90, 1.0, vUv.x)) * hiltMask;
        float outFade = 1.0 - smoothstep(0.26, 0.98, vUv.y);

        float warpU = (n0.r - 0.5) * 0.08 * vUv.y;
        float uA = fract(vUv.x * 2.35 - StTime * 0.62 + seed * 1.73 + warpU);
        float vA = clamp(1.0 - vUv.y * (0.90 + 0.14 * n0.g), 0.02, 0.98);
        vec4 texA = sampleSmoothFlame(vec2(uA, vA));

        float uB = fract(vUv.x * 3.85 - StTime * 1.02 + seed * 3.17 - warpU * 1.2);
        float vB = clamp(1.0 - vUv.y * (1.06 + 0.12 * n0.b), 0.02, 0.98);
        vec4 texB = sampleSmoothFlame(vec2(uB, vB));

        float rawFlame = max(texA.g, texB.g * 0.86);
        float flameShape = smoothstep(0.20, 0.82, rawFlame);
        float innerRibbon = exp(-vUv.y * 6.8) * (0.58 + 0.42 * flameShape);
        float outerTongue = stSafePow(flameShape, 1.35) * outFade;
        float sparkTip = stSafePow(smoothstep(0.30, 0.88, max(texA.b, texB.b)), 1.9) * (1.0 - smoothstep(0.18, 0.84, vUv.y));
        float inkBody = max(texA.r * 0.85, texB.r * 0.55) * (1.0 - smoothstep(0.22, 0.86, vUv.y));

        float env = tipTaper * alphaIn;
        float inkAlpha = stSaturate(inkBody * 0.62 * env);
        float energyMask = (innerRibbon * 0.82 + outerTongue * 0.95 + sparkTip * 0.72) * env * power * energy;
        if (inkAlpha <= 0.008 && energyMask <= 0.008) {
            discard;
        }

        vec3 sparkTint = mix(mix(f1Core, f2Core, t12), vec3(2.45, 1.12, 0.04), t23);
        vec3 flameLin = colOuter * (outerTongue * 0.85)
                      + colMid * (outerTongue * 0.65 * (1.0 - vUv.y * 0.55) + innerRibbon * 0.72)
                      + colCore * (innerRibbon * exp(-vUv.y * 5.0) * 0.52)
                      + sparkTint * (sparkTip * 0.68);
        flameLin *= (env * power * energy * 0.78);

        vec3 inkBase = vec3(0.010, 0.004, 0.022) * inkAlpha;
        vec3 glowSrgb = stLinearToSrgb(stAgxToneMap(flameLin));
        vec3 outRgb = inkBase + glowSrgb * stSaturate(energyMask * 0.88);
        fragColor = vec4(stSanitize(outRgb), inkAlpha * 0.74) * ColorModulator;
        return;
    }

    // ─── Mode 1 (0.22..0.42)：前景主刀高频分叉龙雷弧（Sampler1 4 行雷弧切换，纯加法） ───
    if (mode < 0.42) {
        float row = floor(fract(StTime * 3.4 + seed * 5.7) * 4.0);
        float rowV0 = row * 0.25 + 0.015;
        float uShift = fract(vUv.x * 1.15 - StTime * 0.92 + seed * 2.3);
        vec2 boltUv = vec2(clamp(uShift, 0.008, 0.992), rowV0 + clamp(vUv.y, 0.0, 1.0) * 0.22);
        vec4 bolt = textureLod(Sampler1, boltUv, 0.0);
        float endFade = smoothstep(0.0, 0.14, vUv.x) * (1.0 - smoothstep(0.84, 1.0, vUv.x));
        float pulse = 0.76 + 0.28 * stSafePow(0.5 + 0.5 * sin(StTime * 9.5 + vUv.x * 8.0 + seed * 11.0), 2.0);
        float mask = bolt.a * endFade * alphaIn * pulse;
        if (mask <= 0.015) {
            discard;
        }

        vec3 sheathCol = mix(mix(vec3(0.32, 0.06, 2.15), vec3(2.05, 0.48, 0.015), t12), vec3(2.15, 0.82, 0.02), t23);
        vec3 coreCol   = mix(mix(vec3(1.18, 1.05, 2.55), vec3(2.65, 1.72, 0.26), t12), vec3(2.75, 1.88, 0.30), t23);
        float coreVal = stSafePow(stSaturate(bolt.r), 1.45);
        vec3 boltLin = (coreCol * (coreVal * 1.05) + sheathCol * (bolt.g * 1.08 + bolt.b * 0.45)) * (mask * power * energy);
        vec3 boltSrgb = stLinearToSrgb(stAgxToneMap(boltLin));
        fragColor = vec4(stSanitize(boltSrgb), 0.0) * ColorModulator;
        return;
    }

    // ─── Mode 2 (0.42..0.62)：前景护手龙晶 / 刃锋四芒星闪（纯加法） ───
    if (mode < 0.62) {
        vec2 p = vUv * 2.0 - vec2(1.0);
        float r = length(p);
        if (r >= 1.0) {
            discard;
        }
        float ang = seed * 6.28318 + StTime * 0.22;
        float cs = cos(ang);
        float sn = sin(ang);
        vec2 rp = vec2(p.x * cs - p.y * sn, p.x * sn + p.y * cs);
        float crossRay = exp(-abs(rp.x) * 30.0) * exp(-abs(rp.y) * 4.5)
                       + exp(-abs(rp.y) * 30.0) * exp(-abs(rp.x) * 4.5);
        float diagRay = (exp(-abs(rp.x + rp.y) * 26.0) * exp(-abs(rp.x - rp.y) * 7.0)
                       + exp(-abs(rp.x - rp.y) * 26.0) * exp(-abs(rp.x + rp.y) * 7.0)) * 0.32;
        float coreDot = exp(-r * r * 42.0);
        float breathe = 0.72 + 0.30 * sin(StTime * 3.1 + seed * 9.0);
        float glint = (coreDot * 0.78 + crossRay * 1.05 + diagRay) * (1.0 - smoothstep(0.62, 1.0, r)) * breathe * alphaIn;
        if (glint <= 0.010) {
            discard;
        }

        vec3 glintMid = mix(mix(vec3(0.45, 0.14, 2.25), vec3(2.25, 0.72, 0.02), t12), vec3(2.35, 1.08, 0.04), t23);
        vec3 glintHi  = mix(mix(vec3(1.25, 1.12, 2.55), vec3(2.65, 1.85, 0.36), t12), vec3(2.75, 2.00, 0.42), t23);
        vec3 glintCol = mix(glintMid, glintHi, stSaturate(coreDot + crossRay * 0.48));
        vec3 glintSrgb = stLinearToSrgb(stAgxToneMap(glintCol * (glint * power * energy * 0.85)));
        fragColor = vec4(stSanitize(glintSrgb), 0.0) * ColorModulator;
        return;
    }

    // ─── Mode 3 (0.62..0.82)：刀鞘束带 3D 透视斜套微旋古龙封印环（Sampler2 = nf_vfx_dragon_rune_ring.png） ───
    if (mode < 0.82) {
        vec2 p = vUv * 2.0 - vec2(1.0);
        float rad = length(p);
        if (rad >= 1.0) {
            discard;
        }
        // 环面绕刀鞘中轴缓慢自转，前景弧与后景弧在接缝处连续衔接
        float spin = StTime * 0.62 + seed * 6.28318;
        float cs = cos(spin);
        float sn = sin(spin);
        vec2 rp = vec2(p.x * cs - p.y * sn, p.x * sn + p.y * cs);
        vec2 ringUv = clamp(rp * 0.5 + vec2(0.5), vec2(0.008), vec2(0.992));
        vec4 ring = textureLod(Sampler2, ringUv, 0.0);

        // 按真实径向分区隔离内圈古龙篆纹 (r < 0.54) 与外圈飞旋气弧 (r > 0.56)，避免三态紫金同像素相加泛桃粉
        float edgeFade = 1.0 - smoothstep(0.86, 1.0, rad);
        float breathe = 0.84 + 0.18 * sin(StTime * 2.3 - rad * 4.5 + seed * 7.0);
        float innerZone = 1.0 - smoothstep(0.50, 0.58, rad);
        float ringSignal = max(stSafePow(stSaturate(ring.g), 1.35), stSafePow(stSaturate(ring.b), 1.45)) * edgeFade;
        float inkMask = max(ring.r * 0.72, ring.a * 0.45) * edgeFade * alphaIn;
        if (inkMask <= 0.012 && ringSignal * alphaIn <= 0.012) {
            discard;
        }

        // 一态冷电紫(无金) / 二态暗曜赤金熔环 / 三态内圈纯古金古龙篆纹 + 外圈纯深帝紫旋弧（避免紫金同像素相加发粉）
        vec3 innerCol = mix(mix(vec3(0.50, 0.12, 2.25), vec3(2.35, 0.92, 0.025), t12), vec3(2.40, 0.98, 0.025), t23);
        vec3 outerCol = mix(mix(vec3(0.24, 0.04, 1.75), vec3(1.58, 0.28, 0.010), t12), vec3(0.46, 0.03, 2.22), t23);
        vec3 ringCol = mix(outerCol, innerCol, innerZone);
        float ringGain = mix(0.82, 1.18, innerZone);
        vec3 ringLin = ringCol * (ringSignal * ringGain * breathe * alphaIn * power * energy * 0.82);

        float outAlpha = stSaturate(inkMask * 0.58);
        vec3 inkBase = vec3(0.009, 0.004, 0.020) * outAlpha;
        vec3 glowSrgb = stLinearToSrgb(stAgxToneMap(ringLin));
        fragColor = vec4(stSanitize(inkBase + glowSrgb * stSaturate(ringSignal * alphaIn * 1.20)), outAlpha) * ColorModulator;
        return;
    }

    // ─── Mode 4 (>=0.82)：刀鞘侧翼与鞘口暗芯空间撕裂细纹（Sampler3 = 2x2 nf_vfx_void_claw_rift.png） ───
    vec2 cellBase = floor(clamp(vUv, vec2(0.001), vec2(0.999)) * 2.0) * 0.5;
    vec4 nRift = sampleAuraNoise(vec3(vUv * 3.6 - StTime * 0.18, seed * 5.1), hasNoise);
    vec2 riftUv = clamp(vUv + (nRift.rg - vec2(0.5)) * 0.006, cellBase + vec2(0.008), cellBase + vec2(0.492));
    vec4 rift = textureLod(Sampler3, riftUv, 0.0);
    if (rift.a <= 0.015) {
        discard;
    }

    // 保留漆黑虚空裂口内腔（R 通道压暗背景），外唇用色相切换分离深紫与古金裂纹，避免互补混粉
    float voidHole = smoothstep(0.42, 0.88, rift.r);
    float voidSuppress = 1.0 - smoothstep(0.68, 0.94, rift.r) * (1.0 - smoothstep(0.18, 0.45, max(rift.g, rift.b)));
    float crackle = 0.84 + 0.18 * sin(StTime * 5.2 + seed * 13.0 + nRift.b * 4.0);
    float lipOuter = stSafePow(stSaturate(rift.g), 1.45) * voidSuppress;
    float lipInner = stSafePow(stSaturate(rift.b), 1.40) * voidSuppress;
    float lipEnergy = max(lipOuter, lipInner * 1.12);
    float innerSplit = smoothstep(0.26, 0.66, rift.b);

    vec3 lipA = mix(mix(vec3(0.28, 0.04, 1.88), vec3(1.52, 0.24, 0.01), t12), vec3(0.48, 0.03, 2.15), t23);
    vec3 lipB = mix(mix(vec3(0.68, 0.34, 2.35), vec3(2.35, 0.92, 0.025), t12), vec3(2.40, 1.02, 0.025), t23);
    vec3 riftLin = mix(lipA, lipB, innerSplit) * (lipEnergy * crackle * alphaIn * power * energy * 0.88);

    float voidAlpha = stSaturate(max(voidHole * 0.88, rift.a * 0.42) * alphaIn);
    vec3 voidCore = vec3(0.004, 0.002, 0.010) * voidAlpha;
    vec3 lipSrgb = stLinearToSrgb(stAgxToneMap(riftLin));
    fragColor = vec4(stSanitize(voidCore + lipSrgb * stSaturate(lipEnergy * alphaIn * 1.25)), voidAlpha) * ColorModulator;
}
