#version 150

#moj_import <annihilationblade:st_common.glsl>

// 魔龙夜陨 3D 持刀环绕特效与掉落物双龙阵/焰柱片元着色器（线性 HDR 加法输出，汇流 4/6 级 Bloom）
// Sampler0=nf_vfx_ink_flame, Sampler1=nf_vfx_lightning_arc, Sampler2=nf_vfx_dragon_rune_ring, Sampler3=R32F 深度缓冲
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;

uniform mat4 ProjMat;
uniform float StTime;
uniform vec4 VfxParams; // x=formProgress(0/0.5/1), y=energyScale, z=swingMomentum(0..1), w=depthMode(0无/1第一人称/2世界线性深度)

in vec4 vColor; // r=mode(<0.25雷弧, 0.25..0.50八芒星闪, 0.50..0.75空间碎晶, >=0.75掉落物阵/焰柱), g=seed/aux, b=power, a=alpha
in vec2 vUv;
in float vViewDist;

out vec4 fragColor;

mat2 rot2d(float a) {
    float c = cos(a);
    float s = sin(a);
    return mat2(c, -s, s, c);
}

void main() {
    float mode = vColor.r;
    float aux = vColor.g;
    float power = max(vColor.b, 0.05);
    float alphaIn = stSaturate(vColor.a);
    if (alphaIn <= 0.004) {
        discard;
    }

    float depthMode = VfxParams.w;
    if (depthMode > 0.5) {
        ivec2 dim = textureSize(Sampler3, 0);
        ivec2 px = clamp(ivec2(gl_FragCoord.xy), ivec2(0), dim - ivec2(1));
        float sceneDepth = texelFetch(Sampler3, px, 0).r;
        if (depthMode < 1.5) {
            if (sceneDepth < 0.99995 && gl_FragCoord.z > sceneDepth + 0.0018) {
                discard;
            }
        } else if (sceneDepth < 0.9999) {
            float ndc = sceneDepth * 2.0 - 1.0;
            float sceneLinear = ProjMat[3][2] / (ndc + ProjMat[2][2]);
            if (vViewDist > sceneLinear + 0.08) {
                discard;
            }
        }
    }

    float form = stSaturate(VfxParams.x);
    float energy = max(VfxParams.y, 0.0);
    float momentum = stSaturate(VfxParams.z);
    if (energy <= 0.004) {
        discard;
    }
    float t12 = smoothstep(0.14, 0.46, form);
    float t23 = smoothstep(0.54, 0.86, form);

    // 三态统一对齐刀体色板：一态深渊冷紫罗兰 / 二态炽橙熔金 / 三态帝王紫主体配炽古金点缀
    vec3 cF1A = vec3(0.34, 0.020, 1.85);
    vec3 cF1B = vec3(0.76, 0.16, 2.38);
    vec3 cF2A = vec3(1.88, 0.32, 0.008);
    vec3 cF2B = vec3(2.38, 0.86, 0.042);
    vec3 cF3A = vec3(0.70, 0.020, 2.06);
    vec3 cF3B = vec3(2.26, 0.82, 0.022);

    vec3 colA = mix(mix(cF1A, cF2A, t12), cF3A, t23);
    vec3 colB = mix(mix(cF1B, cF2B, t12), cF3B, t23);
    vec3 hdr = vec3(0.0);

    // ─── Mode 0 (<0.25)：3D 绕刃分叉龙雷电弧 ───
    if (mode < 0.25) {
        float row = floor(fract(StTime * (6.2 + momentum * 4.5) + aux * 7.3) * 4.0);
        float uShift = fract(vUv.x * 1.35 - StTime * (2.85 + momentum * 2.6) + aux * 3.1);
        vec2 boltUv = vec2(clamp(uShift, 0.008, 0.992), row * 0.25 + 0.015 + clamp(vUv.y, 0.0, 1.0) * 0.22);
        vec4 bolt = textureLod(Sampler1, boltUv, 0.0);
        float endFade = smoothstep(0.0, 0.14, vUv.x) * (1.0 - smoothstep(0.84, 1.0, vUv.x));
        float pulse = 0.62 + 0.44 * stSafePow(0.5 + 0.5 * sin(StTime * 18.0 + vUv.x * 10.0 + aux * 13.0), 2.0);
        float mask = bolt.a * endFade * alphaIn * pulse;
        if (mask <= 0.012) {
            discard;
        }
        float coreV = stSafePow(stSaturate(bolt.r), 1.4);
        hdr = (colB * (coreV * 1.15) + colA * (bolt.g * 1.05 + bolt.b * 0.45)) * (mask * power * energy * (0.95 + momentum * 0.55));
    }
    // ─── Mode 1 (0.25..0.50)：3D 悬浮 8 芒棱光星闪 ───
    else if (mode < 0.50) {
        vec2 p = vUv * 2.0 - vec2(1.0);
        float r = length(p);
        if (r >= 1.0) {
            discard;
        }
        vec2 rp = rot2d(aux * 6.28318 + StTime * (1.35 + 0.95 * aux)) * p;
        float mainC = exp(-abs(rp.x) * 24.0) * exp(-abs(rp.y) * 3.4)
                    + exp(-abs(rp.y) * 24.0) * exp(-abs(rp.x) * 3.4);
        vec2 dp = vec2(rp.x + rp.y, rp.x - rp.y) * 0.70710678;
        float diagC = (exp(-abs(dp.x) * 26.0) * exp(-abs(dp.y) * 5.2)
                    +  exp(-abs(dp.y) * 26.0) * exp(-abs(dp.x) * 5.2)) * 0.58;
        float core = exp(-r * r * 36.0);
        float tw = 0.54 + 0.52 * stSafePow(0.5 + 0.5 * sin(StTime * (6.8 + 5.2 * aux) + aux * 29.0), 2.0);
        float sig = (core * 1.15 + mainC * 0.92 + diagC) * (1.0 - smoothstep(0.68, 1.0, r)) * tw * alphaIn;
        if (sig <= 0.010) {
            discard;
        }
        vec3 starCol = mix(colA, colB, step(0.45, fract(aux * 3.71)));
        vec3 coreHi = mix(starCol, mix(mix(vec3(1.25, 0.62, 2.48), vec3(2.48, 1.25, 0.14), t12), vec3(2.42, 1.15, 0.12), t23), 0.36);
        hdr = (starCol * (mainC * 0.92 + diagC) + coreHi * (core * 1.15)) * ((1.0 - smoothstep(0.68, 1.0, r)) * tw * alphaIn * power * energy);
    }
    // ─── Mode 2 (0.50..0.75)：3D 绕刃翻滚修长尖锐能量碎晶/火花裂片 ───
    else if (mode < 0.75) {
        vec2 p = vUv * 2.0 - vec2(1.0);
        vec2 lp = rot2d(StTime * (2.8 + aux * 3.8) * (aux > 0.5 ? 1.0 : -1.0) + aux * 6.28318) * p;
        // 修长尖锐不对称能量裂片（长宽比 1 : 0.24），附带中心高光脊线与柔光晕
        float halfW = mix(0.24, 0.14, smoothstep(-0.3, 0.8, lp.y));
        float dm = (abs(lp.x) / halfW + abs(lp.y) / 0.92) - 1.0;
        float core = exp(-pow(lp.x / 0.08, 2.0)) * exp(-pow(lp.y / 0.55, 2.0));
        float body = (1.0 - smoothstep(-0.18, 0.12, dm)) * (0.45 + 0.55 * stSaturate(0.65 - lp.y * 0.5));
        float halo = exp(-max(dm, 0.0) * 4.5) * 0.42;
        float pulseS = 0.62 + 0.44 * sin(StTime * (7.8 + aux * 5.5) + aux * 23.0);
        float vis = (body * 0.65 + core * 1.25 + halo) * pulseS * alphaIn;
        if (vis <= 0.015) {
            discard;
        }
        vec3 shCol = mix(colA, colB, step(0.44, fract(aux * 5.13)));
        vec3 hiCol = mix(shCol, mix(mix(vec3(1.25, 0.58, 2.45), vec3(2.48, 1.18, 0.12), t12), vec3(2.40, 1.10, 0.10), t23), 0.36);
        hdr = (shCol * (body * 0.65 + halo) + hiCol * (core * 1.15)) * (pulseS * alphaIn * power * energy);
    }
    // ─── Mode 3 (>=0.75)：掉落物水平双龙古阵 (aux<0.5) 与升腾流焰光柱 (aux>=0.5) ───
    else if (aux < 0.5) {
        vec2 p = vUv * 2.0 - vec2(1.0);
        float r = length(p);
        if (r >= 1.0) {
            discard;
        }
        vec2 rp = rot2d(StTime * 1.65) * p;
        vec4 ring = textureLod(Sampler2, clamp(rp * 0.5 + vec2(0.5), vec2(0.006), vec2(0.994)), 0.0);
        float edgeFade = 1.0 - smoothstep(0.84, 1.0, r);
        float sig = max(stSafePow(stSaturate(ring.g), 1.25), stSafePow(stSaturate(ring.b), 1.35)) * edgeFade;
        float outerRing = exp(-pow((r - 0.90) / 0.032, 2.0)) * edgeFade;
        float total = (sig * 1.05 + outerRing * 0.55) * alphaIn;
        if (total <= 0.012) {
            discard;
        }
        vec3 rCol = mix(colA, colB, smoothstep(0.42, 0.78, r));
        hdr = rCol * (total * power * energy);
    } else {
        float yFade = smoothstep(0.0, 0.14, vUv.y) * (1.0 - smoothstep(0.55, 1.0, vUv.y));
        float xFade = 1.0 - smoothstep(0.32, 1.0, abs(vUv.x * 2.0 - 1.0));
        vec2 fUvA = vec2(fract(vUv.x * 1.4 + aux * 2.3), fract(vUv.y * 1.35 - StTime * 2.35));
        vec2 fUvB = vec2(fract(vUv.x * 2.1 - aux * 1.7 + 0.37), fract(vUv.y * 2.0 - StTime * 3.40));
        float fA = textureLod(Sampler0, fUvA, 0.0).g;
        float fB = textureLod(Sampler0, fUvB, 0.0).r;
        float fl = smoothstep(0.18, 0.86, fA * 0.62 + fB * 0.38) * yFade * xFade;
        float coreBeam = exp(-pow((vUv.x - 0.5) / 0.12, 2.0)) * (1.0 - smoothstep(0.45, 1.0, vUv.y)) * 0.42;
        float sig = (fl * 0.95 + coreBeam) * alphaIn;
        if (sig <= 0.012) {
            discard;
        }
        // 掉落物焰柱：三态以帝王紫为主体，仅在极尖核心脊线点缀炽古金
        float pillarMix = mix(smoothstep(0.15, 0.78, fl + coreBeam), smoothstep(0.62, 0.92, fl * 0.7 + coreBeam * 1.15), t23);
        vec3 pCol = mix(colA, colB, pillarMix);
        hdr = pCol * (sig * power * energy);
    }

    float maxHdr = (depthMode > 1.5) ? 1.65 : 3.0;
    hdr = clamp(stSanitize(hdr), vec3(0.0), vec3(maxHdr));
    fragColor = vec4(hdr, 0.0);
}
