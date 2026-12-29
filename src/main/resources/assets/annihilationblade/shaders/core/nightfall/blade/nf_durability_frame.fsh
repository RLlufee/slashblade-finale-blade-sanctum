#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// 魔龙夜陨 45° 菱形耐久外框三态重构片元着色器
// 替换拔刀剑原生纯青外框为黑曜锻铁底框 + 三态流动能量内框，保留 durability.obj Z 轴位移耐久缩进与破损变红机制
uniform vec4 ColorModulator;
uniform float StTime;
uniform vec4 FrameParams; // x=formProgress(0/0.5/1), y=partKind(0=base黑曜外框, 1=color三态能量耐久条, 2=color_r破损红框), z=damageRatio(0..1), w=energyScale

in vec3 vLocalPos;
in vec3 vViewNormal;
in vec4 vColor;

out vec4 fragColor;

float dfHash21(vec2 p) {
    p = mod(p, 4096.0);
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float dfVnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = dfHash21(i);
    float b = dfHash21(i + vec2(1.0, 0.0));
    float c = dfHash21(i + vec2(0.0, 1.0));
    float d = dfHash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float dfFbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * dfVnoise(p);
        p = p * 2.02 + vec2(5.17, 2.83);
        a *= 0.5;
    }
    return v;
}

void main() {
    float form = stSaturate(FrameParams.x);
    float partKind = FrameParams.y;
    float dmg = stSaturate(FrameParams.z);
    float energy = max(FrameParams.w, 0.25);

    float t12 = smoothstep(0.14, 0.46, form);
    float t23 = smoothstep(0.54, 0.86, form);

    // durability.obj 菱形几何位于 R_L1 = |x| + |y| in [55.7, 70.7]，内色条位于 [59.6, 66.8]
    float rL1 = abs(vLocalPos.x) + abs(vLocalPos.y);
    float ang = stSafeAtan(vLocalPos.y, vLocalPos.x);
    vec2 pNorm = vLocalPos.xy * 0.036;

    // 高速域扭曲流体能量场（沿菱形周界循环疾驰）
    float wA = dfFbm(pNorm * 1.45 + vec2(StTime * 1.35, -StTime * 1.15));
    float wB = dfFbm(pNorm * 2.25 - vec2(StTime * 1.65, StTime * 1.05) + vec2(wA * 1.25));
    float flow = smoothstep(0.18, 0.84, wA * 0.55 + wB * 0.45);
    float vein = stSafePow(1.0 - abs(wB * 2.0 - 1.0), 3.6);

    // 菱形四角尖锋位置高亮 + 双道高速绕框奔涌电光波
    float cornerPeak = stSafePow(max(abs(vLocalPos.x), abs(vLocalPos.y)) / max(rL1, 1.0), 5.0);
    float travelWave = stSafePow(0.5 + 0.5 * sin(ang * 2.0 - StTime * 6.2 + flow * 2.0), 3.2);
    float cornerPulse = cornerPeak * (0.72 + 0.48 * stSafePow(0.5 + 0.5 * sin(StTime * 5.4 - ang * 2.0), 2.0));

    vec3 N = normalize(vViewNormal);
    vec3 keyDir = normalize(vec3(-0.48, 0.65, 0.58));
    vec3 halfVec = normalize(keyDir + vec3(0.0, 0.0, 1.0));
    float ndl = stSaturate(dot(N, keyDir));
    float spec = stSafePow(stSaturate(dot(N, halfVec)), 28.0);

    vec3 lin = vec3(0.0);

    // ─── base：深黑曜锻铁外框 + 内外折棱三态微灼 + 损耗赤红裂纹 ───
    if (partKind < 0.5) {
        float edgeBevel = max(
            exp(-pow((rL1 - 56.2) / 1.05, 2.0)),
            exp(-pow((rL1 - 70.1) / 1.05, 2.0))
        );
        vec3 baseObsidian = mix(mix(vec3(0.005, 0.003, 0.015), vec3(0.012, 0.004, 0.003), t12), vec3(0.008, 0.003, 0.016), t23);
        vec3 steelHi = mix(mix(vec3(0.18, 0.14, 0.44), vec3(0.42, 0.18, 0.03), t12), vec3(0.32, 0.14, 0.48), t23);

        // 随受损比例浮现暗赤锻铁焦裂提示剩余耐久
        vec3 dmgCrack = vec3(1.45, 0.09, 0.015) * (dmg * (0.30 + 0.85 * vein));

        // 框边三态暗芒（与三态刀体色板一致，收低亮度避免抢主刀焦点）
        vec3 rimF1 = mix(vec3(0.24, 0.018, 1.15), vec3(0.46, 0.065, 1.48), cornerPeak);
        vec3 rimF2 = vec3(1.38, 0.28, 0.008);
        vec3 rimF3 = mix(vec3(0.42, 0.016, 1.32), vec3(1.48, 0.52, 0.015), stSaturate(cornerPeak * 0.82));
        vec3 rimTint = mix(mix(rimF1, rimF2, t12), rimF3, t23);

        lin = baseObsidian * (0.42 + 0.60 * ndl)
            + steelHi * (spec * 0.28)
            + rimTint * (edgeBevel * (0.18 + 0.24 * flow) + cornerPeak * 0.16)
            + dmgCrack;
    } else if (partKind > 1.5) {
        // ─── color_r：断刀态暗赤熔岩裂框（保持破损辨识度） ───
        float flicker = 0.76 + 0.24 * sin(StTime * 7.5 + flow * 5.0);
        vec3 brokenDark = vec3(0.16, 0.008, 0.006);
        vec3 brokenGlow = vec3(1.65, 0.10, 0.018);
        lin = mix(brokenDark, brokenGlow, smoothstep(0.22, 0.84, flow * 0.7 + vein * 0.6)) * flicker
            + vec3(1.95, 0.30, 0.04) * (vein * 0.45 + spec * 0.24);
    } else {
        // ─── color：健康态 3D 耐久能量条（深饱和三态色板，与刀体对齐且不发白） ───
        float bandU = stSaturate((rL1 - 59.6) / 7.2);
        float centerRidge = exp(-pow((bandU - 0.50) / 0.22, 2.0));
        float trimLine = max(
            exp(-pow(bandU / 0.14, 2.0)),
            exp(-pow((1.0 - bandU) / 0.14, 2.0))
        );

        // 一态（封龙·沉渊）：黑曜深渊紫主腹 + 亮电光紫罗兰中脊与细边线（不含暖金与冰青）
        vec3 f1Body = mix(vec3(0.14, 0.008, 0.82), vec3(0.32, 0.022, 1.32), smoothstep(0.24, 0.84, flow * 0.68 + centerRidge * 0.36));
        vec3 f1Hi   = vec3(0.56, 0.085, 1.72);
        vec3 cF1 = f1Body * (0.50 + 0.42 * travelWave) + f1Hi * (vein * 0.34 + trimLine * (0.20 + 0.22 * travelWave) + cornerPulse * 0.34);

        // 二态（燃金·破封）：火山暗赤底 + 炽燃赤橙熔金主脉 + 炽锻金脊线（压低绿通道防发淡黄）
        vec3 f2Body = mix(vec3(0.68, 0.035, 0.002), vec3(1.48, 0.28, 0.006), smoothstep(0.26, 0.86, flow * 0.65 + centerRidge * 0.42));
        vec3 f2Hi   = vec3(1.88, 0.58, 0.015);
        vec3 cF2 = f2Body * (0.52 + 0.40 * travelWave) + f2Hi * (vein * 0.40 + trimLine * (0.20 + 0.22 * travelWave) + cornerPulse * 0.32);

        // 三态（万界永夜·终焉）：浓郁帝王紫流体主腹为主，仅在细尖脊与四角微芒点缀古金
        vec3 f3Purple = mix(vec3(0.22, 0.008, 0.92), vec3(0.52, 0.020, 1.56), smoothstep(0.24, 0.84, flow * 0.65 + centerRidge * 0.35));
        vec3 f3Gold   = vec3(1.62, 0.56, 0.015);
        float goldTrimMask = stSaturate(trimLine * (0.36 + 0.22 * travelWave) + cornerPulse * 0.62 + vein * travelWave * 0.48);
        vec3 cF3 = mix(f3Purple * (0.58 + 0.36 * centerRidge), f3Gold * (0.68 + 0.32 * travelWave + 0.20 * spec), goldTrimMask);

        lin = mix(mix(cF1, cF2, t12), cF3, t23) * (0.76 + 0.22 * ndl)
            + vec3(0.24, 0.20, 0.42) * (spec * 0.14);

        // 受损接近破损时在内框边沿微微渗透警告赤芒
        if (dmg > 0.55) {
            float warn = smoothstep(0.55, 0.98, dmg) * (0.45 + 0.55 * sin(StTime * 6.5));
            lin = mix(lin, vec3(1.95, 0.14, 0.025), warn * 0.42);
        }
    }

    vec3 srgb = stLinearToSrgb(stAgxToneMap(lin * energy));
    fragColor = vec4(stSanitize(srgb), 1.0) * ColorModulator;
}
