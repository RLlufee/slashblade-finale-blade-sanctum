#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_optics_cosmic.glsl>

// =================================================================================================
// 立体体积星海光幕全分辨率双边升采样 × 极夜墨黑深空窗 × 璀璨钻石 3D 视差星海（Step 9.4 v4）
//   - Mode 0 (Body): 极速极夜纯墨黑蓝深空吸光窗（#01030B，上限 0.988），白昼撕开真黑深空；
//   - Mode 1 (HDR):
//       1) 切平面高密 3D 视差星海全面提亮：上百颗锐利钻石星尘 + 中景蓝白金繁星 + 稀世细芒钻石主星 +
//          微光银河星带底辉，令每一寸黑曜窗都化作一眼惊艳的璀璨无尽星海（绝非黑烟）；
//       2) 精致哈勃比例 6 座遥远倾斜旋涡星系；
//       3) 重叠防洗白归一化 + 宝石保色相软膝盖，2K 8 面压测全通 < 1.5ms。
// =================================================================================================
uniform sampler2D Sampler0; // StellarisVeilTarget Attachment 0: (emit.rgb, sumTau)
uniform sampler2D Sampler1; // StellarisVeilTarget Attachment 1: (sum(tNear*w), sum(w), sum(phase*w), highEnergySpike)
uniform sampler2D Sampler2; // 全分辨率 R32F 共享场景深度
uniform sampler2D Sampler3; // 256x1 RGBA16F 普朗克黑体 LUT

uniform mat4 InvProj;
uniform mat4 InvView;
uniform float StTime;
uniform vec2 OutSize;
uniform vec2 VeilActiveSize;
uniform vec2 VeilUvMax;
uniform vec4 CameraFrac;
uniform vec4 ResolveParams; // x=mode(0=body吸光, 1=hdr发光), y=strength(0..1)

in vec2 texCoord;

out vec4 fragColor;

float decodeWeightedDepth(vec4 meta) {
    if (meta.g <= 1.0e-4) {
        return 1.0e6;
    }
    return clamp(meta.r / meta.g, 0.05, 512.0);
}

void sampleVeilBilateral(vec2 uv, float fullSceneT, float depthSlope, out vec4 outEmitTau, out vec4 outMeta) {
    vec2 safeActive = max(VeilActiveSize, vec2(2.0));
    vec2 safeUvMax = clamp(VeilUvMax, vec2(0.05), vec2(1.0));
    float pixelScale = max(OutSize.x / safeActive.x, OutSize.y / safeActive.y);
    float tolerance = max(0.35, max(fullSceneT * 0.008, min(depthSlope * pixelScale * 2.2, fullSceneT * 0.045)));

    if (abs(safeActive.x - OutSize.x) < 1.5 && abs(safeActive.y - OutSize.y) < 1.5) {
        ivec2 dim = textureSize(Sampler0, 0);
        ivec2 p = clamp(ivec2(stSaturate2(uv) * safeActive), ivec2(0), dim - ivec2(1));
        vec4 m = stSanitize4(texelFetch(Sampler1, p, 0));
        float vt = decodeWeightedDepth(m);
        if (m.g <= 1.0e-4 || (vt < 5.0e5 && (vt - fullSceneT) > tolerance * 2.0)) {
            outEmitTau = vec4(0.0);
            outMeta = vec4(0.0);
            return;
        }
        outEmitTau = max(stSanitize4(texelFetch(Sampler0, p, 0)), vec4(0.0));
        outMeta = max(m, vec4(0.0));
        return;
    }

    vec2 invTex = safeUvMax / safeActive;
    vec2 minUv = invTex * 0.5;
    vec2 maxUv = max(minUv, safeUvMax - invTex * 0.5);

    vec2 fCoord = stSaturate2(uv) * safeActive - 0.5;
    vec2 base = floor(fCoord);
    vec2 f = stSaturate2(fCoord - base);

    vec2 uv00 = clamp((base + vec2(0.5, 0.5)) * invTex, minUv, maxUv);
    vec2 uv10 = clamp((base + vec2(1.5, 0.5)) * invTex, minUv, maxUv);
    vec2 uv01 = clamp((base + vec2(0.5, 1.5)) * invTex, minUv, maxUv);
    vec2 uv11 = clamp((base + vec2(1.5, 1.5)) * invTex, minUv, maxUv);

    vec4 m00 = max(stSanitize4(texture(Sampler1, uv00)), vec4(0.0));
    vec4 m10 = max(stSanitize4(texture(Sampler1, uv10)), vec4(0.0));
    vec4 m01 = max(stSanitize4(texture(Sampler1, uv01)), vec4(0.0));
    vec4 m11 = max(stSanitize4(texture(Sampler1, uv11)), vec4(0.0));

    float t00 = decodeWeightedDepth(m00);
    float t10 = decodeWeightedDepth(m10);
    float t01 = decodeWeightedDepth(m01);
    float t11 = decodeWeightedDepth(m11);

    float d00 = t00 - fullSceneT;
    float d10 = t10 - fullSceneT;
    float d01 = t01 - fullSceneT;
    float d11 = t11 - fullSceneT;

    float v00 = (m00.g <= 1.0e-4) ? 1.0 : ((d00 > tolerance * 2.0) ? 0.0 : exp(-max(d00, 0.0) / tolerance));
    float v10 = (m10.g <= 1.0e-4) ? 1.0 : ((d10 > tolerance * 2.0) ? 0.0 : exp(-max(d10, 0.0) / tolerance));
    float v01 = (m01.g <= 1.0e-4) ? 1.0 : ((d01 > tolerance * 2.0) ? 0.0 : exp(-max(d01, 0.0) / tolerance));
    float v11 = (m11.g <= 1.0e-4) ? 1.0 : ((d11 > tolerance * 2.0) ? 0.0 : exp(-max(d11, 0.0) / tolerance));

    float w00 = (1.0 - f.x) * (1.0 - f.y) * v00;
    float w10 = f.x * (1.0 - f.y) * v10;
    float w01 = (1.0 - f.x) * f.y * v01;
    float w11 = f.x * f.y * v11;
    float wSum = w00 + w10 + w01 + w11;

    if (wSum < 1.0e-4) {
        outEmitTau = vec4(0.0);
        outMeta = vec4(0.0);
        return;
    }

    vec4 e00 = max(stSanitize4(texture(Sampler0, uv00)), vec4(0.0));
    vec4 e10 = max(stSanitize4(texture(Sampler0, uv10)), vec4(0.0));
    vec4 e01 = max(stSanitize4(texture(Sampler0, uv01)), vec4(0.0));
    vec4 e11 = max(stSanitize4(texture(Sampler0, uv11)), vec4(0.0));

    float invW = 1.0 / wSum;
    float edgeSoft = smoothstep(0.04, 0.30, wSum);
    outEmitTau = ((e00 * w00 + e10 * w10 + e01 * w01 + e11 * w11) * invW) * edgeSoft;
    outMeta = ((m00 * w00 + m10 * w10 + m01 * w01 + m11 * w11) * invW) * edgeSoft;
}

// 切平面角距投影璀璨 3D 球面星海层（零体素跳变 + 10× 可见钻石星海 + 针锋星芒）
vec3 evalVeilStarLayer8Tap(
    vec3 dir,
    float scale,
    float density,
    float brightScale,
    bool allowHeroCross,
    float time,
    float angFoot,
    float phase,
    inout float pinSpikeAcc
) {
    vec3 d = normalize(dir);
    vec3 p = d * scale;
    vec3 cellBase = floor(p - 0.5);
    vec3 cellFrac = p - cellBase;

    float foot = clamp(angFoot * scale * 0.96, 0.010, 0.28);
    float nyquist = 1.0 - smoothstep(0.20, 0.32, foot);
    if (nyquist <= 0.002) {
        return vec3(0.0);
    }

    // 自然倾斜银河星带密度聚集
    float galLat = dot(d, vec3(0.296, 0.788, -0.539));
    float mwBoost = 0.62 + 0.38 * exp(-galLat * galLat * 4.5);
    float effDensity = min(0.96, density * mwBoost);

    vec3 bT, bB;
    stSafeOrthoBasis(d, bT, bB);
    vec3 cCyan  = stPhaseNebulaCyan(phase);
    vec3 cGold  = stPhaseAstroGold(phase);
    vec3 cWhite = stPhaseStarWhite(phase);

    vec3 total = vec3(0.0);
    for (int ix = 0; ix <= 1; ix++) {
        for (int iy = 0; iy <= 1; iy++) {
            for (int iz = 0; iz <= 1; iz++) {
                vec3 off = vec3(float(ix), float(iy), float(iz));
                vec3 cell = cellBase + off;
                vec3 rnd = stHash33(cell);
                if (rnd.x > effDensity) {
                    continue;
                }
                vec3 localPos = off + 0.18 + 0.64 * fract(rnd * 7.31 + vec3(0.17, 0.43, 0.79));
                vec3 delta = cellFrac - localPos;

                float radComp = dot(delta, d);
                float radDist = abs(radComp);
                if (radDist > 0.50) {
                    continue;
                }
                vec3 perp = delta - d * radComp;
                float dist2 = dot(perp, perp);
                if (dist2 > 0.18) {
                    continue;
                }

                float radFade = smoothstep(0.50, 0.16, radDist);
                float r0 = allowHeroCross
                    ? mix(0.024, 0.056, rnd.y * rnd.y)
                    : mix(0.022, 0.048, rnd.y * rnd.y);
                float rDraw = max(r0, foot);
                // 温和能量守恒（0.82 次幂），让远近各层级细星在 1080p/2K 屏幕上都清晰闪耀如钻！
                float conserve = stSafePow(r0 / max(rDraw, 1.0e-4), 0.82);
                float core = exp(-dist2 / max(rDraw * rDraw * 0.28, 1.0e-5));
                float softDot = exp(-dist2 / max(rDraw * rDraw * 1.45, 1.0e-5)) * 0.22;

                float spark = 0.0;
                if (allowHeroCross && rnd.z > 0.56) {
                    vec2 q = vec2(dot(perp, bT), dot(perp, bB));
                    float rayLen = mix(10.5, 4.8, smoothstep(0.56, 0.99, rnd.z));
                    float sx = exp(-abs(q.y) * 86.0 - abs(q.x) * rayLen);
                    float sy = exp(-abs(q.x) * 86.0 - abs(q.y) * rayLen);
                    float diag = 0.0;
                    if (rnd.z > 0.82) {
                        vec2 qd = vec2(q.x + q.y, q.y - q.x) * 0.70710678;
                        diag = (exp(-abs(qd.y) * 102.0 - abs(qd.x) * 10.5) + exp(-abs(qd.x) * 102.0 - abs(qd.y) * 10.5)) * 0.55;
                    }
                    spark = (sx + sy + diag) * 0.95 * max(1.0 - sqrt(dist2) * 2.2, 0.0);
                }

                float signal = (core + softDot + spark) * radFade;
                if (signal <= 0.001) {
                    continue;
                }
                float twinkle = 0.78 + 0.22 * sin(time * (2.2 + rnd.y * 4.8) + rnd.x * ST_TAU);
                float mag = (stSafePow(rnd.z, 2.5) * 6.8 + 0.68) * brightScale * twinkle;
                float kelvin = mix(4600.0, 36000.0, stSafePow(fract(rnd.y * 13.7 + rnd.z * 5.3), 0.54));
                vec3 col = stSampleBlackbodyLut(Sampler3, kelvin);
                col = mix(col, cCyan, (rnd.z > 0.64) ? 0.34 : 0.16);
                if (rnd.y > 0.82) {
                    col = mix(col, cGold, 0.66);
                }
                col = mix(col, cWhite, core * 0.65);

                total += col * (signal * mag * conserve);
                if (allowHeroCross && rnd.z > 0.80) {
                    pinSpikeAcc += (core * 2.4 + spark * 0.72) * radFade * twinkle * conserve * nyquist;
                }
            }
        }
    }
    return max(stSanitize(total * nyquist), vec3(0.0));
}

// 精致深空比例 6 座遥远微缩旋涡星系（哈勃深空尺度，柔美暖金核球 × 蓝青螺旋尘臂）
vec3 evalMicroSpiralGalaxies(vec3 dir, float time, float phase) {
    const vec3 dirs[6] = vec3[6](
        vec3( 0.440,  0.330,  0.835),
        vec3(-0.520,  0.260,  0.814),
        vec3( 0.210, -0.560,  0.801),
        vec3(-0.340, -0.580,  0.740),
        vec3( 0.620, -0.340, -0.707),
        vec3(-0.420,  0.500, -0.757)
    );
    const vec3 tilts[6] = vec3[6](
        vec3( 0.46, 0.44, 0.050),
        vec3(-0.72, 0.40, 0.046),
        vec3( 1.05, 0.42, 0.048),
        vec3(-1.25, 0.46, 0.044),
        vec3( 0.62, 0.38, 0.047),
        vec3(-0.38, 0.44, 0.049)
    );

    vec3 cRoyal = mix(vec3(0.015, 0.20, 0.94), vec3(0.06, 0.34, 1.00), phase);
    vec3 cCyan  = stPhaseNebulaCyan(phase);
    vec3 cGold  = stPhaseAstroGold(phase);
    vec3 cWhite = stPhaseStarWhite(phase);

    vec3 acc = vec3(0.0);
    for (int i = 0; i < 6; i++) {
        vec3 gDir = normalize(dirs[i]);
        float cosA = dot(dir, gDir);
        if (cosA < 0.985) {
            continue;
        }
        vec3 gT, gB;
        stSafeOrthoBasis(gDir, gT, gB);
        vec2 local = vec2(dot(dir - gDir * cosA, gT), dot(dir - gDir * cosA, gB)) / tilts[i].z;
        float ca = cos(tilts[i].x);
        float sa = sin(tilts[i].x);
        vec2 p = vec2(local.x * ca - local.y * sa, (local.x * sa + local.y * ca) / tilts[i].y);
        float r = length(p);
        if (r > 1.35) {
            continue;
        }
        float ang = stSafeAtan(p.y, p.x);
        float spiral = 0.5 + 0.5 * cos(2.0 * ang - 5.4 * log(r + 0.08) - time * 0.04);
        float arms = stSafePow(spiral, 3.0) * smoothstep(1.30, 0.16, r) * smoothstep(0.05, 0.24, r);
        float dust = stSafePow(0.5 + 0.5 * cos(2.0 * ang - 5.4 * log(r + 0.08) + 1.45), 4.0) * smoothstep(1.10, 0.18, r);
        float core = exp(-r * r * 28.0);
        float halo = exp(-r * r * 4.2) * 0.22;

        vec3 galCol = mix(cRoyal, cCyan, smoothstep(0.18, 0.92, r)) * (arms * (1.0 - dust * 0.72) * 0.64 + halo)
            + mix(cGold, cWhite, 0.48) * (core * 1.55);
        acc += galCol;
    }
    return max(stSanitize(acc), vec3(0.0));
}

void main() {
    vec2 suv = clamp(texCoord, vec2(0.0005), vec2(0.9995));
    float fullDepth = texture(Sampler2, suv).r;
    float fullSceneT = stSceneDistance(fullDepth, suv, InvProj);
    float depthSlope = abs(dFdx(fullSceneT)) + abs(dFdy(fullSceneT));

    float strength = stSaturate(ResolveParams.y);
    if (strength <= 0.002) {
        discard;
    }

    // ── Mode 0 → body FBO（极速纯墨黑蓝深空吸光窗，白昼撕开真黑深空） ──
    if (ResolveParams.x < 0.5) {
        vec4 emitTauB;
        vec4 metaB;
        sampleVeilBilateral(suv, fullSceneT, depthSlope, emitTauB, metaB);
        float sumTauB = emitTauB.a;
        if (sumTauB <= 1.0e-4) {
            discard;
        }
        float absorb = clamp((1.0 - exp(-sumTauB * 1.75)) * 0.988 * strength, 0.0, 0.988);
        if (absorb <= 0.003) {
            discard;
        }
        float avgPhaseB = (metaB.g > 1.0e-4) ? stSaturate(metaB.b / metaB.g) : 0.0;
        float deepDustCore = smoothstep(1.10, 3.00, sumTauB);
        vec3 deepVoidIndigo = mix(vec3(0.00018, 0.00058, 0.0036), vec3(0.00038, 0.00125, 0.0068), avgPhaseB);
        vec3 abyssCol = mix(deepVoidIndigo, vec3(0.00006, 0.00020, 0.0014), deepDustCore);
        fragColor = vec4(stSanitize(abyssCol * absorb), absorb);
        return;
    }

    // ── Mode 1 → hdrGeo FBO ──
    vec3 rayDir = stViewRay(suv, InvProj, InvView);
    float angFoot = clamp(max(length(dFdx(rayDir)), length(dFdy(rayDir))), 0.0004, 0.040);

    vec4 emitTau;
    vec4 meta;
    sampleVeilBilateral(suv, fullSceneT, depthSlope, emitTau, meta);
    float sumTau = emitTau.a;
    vec3 rawEmit = emitTau.rgb;
    float rawSpike = max(meta.a, 0.0);
    if (sumTau <= 1.0e-4 && max(rawEmit.r, max(rawEmit.g, rawEmit.b)) <= 1.0e-4 && rawSpike <= 1.0e-4) {
        discard;
    }

    float avgPhase = (meta.g > 1.0e-4) ? stSaturate(meta.b / meta.g) : 0.0;

    // 1) 重叠防洗白归一化 + 宝石保色相软膝盖
    float overlapNorm = 1.0 / (1.0 + max(meta.g - 1.05, 0.0) * 0.72);
    vec3 clampedCloud = stSoftKneeClamp(rawEmit * overlapNorm, 0.66);

    // 2) 100% 原生全分辨率 24-tap 璀璨三层 3D 视差星海 + 6 座哈勃微缩旋涡星系
    float starWindow = smoothstep(0.10, 0.78, sumTau);
    vec3 fullResStars = vec3(0.0);
    float starPinSpike = 0.0;
    if (starWindow > 0.01) {
        float veilT = decodeWeightedDepth(meta);
        float rotA = StTime * 0.016;
        float ca = cos(rotA);
        float sa = sin(rotA);
        vec3 dRot = vec3(rayDir.x * ca - rayDir.z * sa, rayDir.y, rayDir.x * sa + rayDir.z * ca);
        vec3 parallax3D = CameraFrac.xyz * 0.026 + vec3(clamp(veilT, 0.5, 48.0) * 0.0085, 0.0, -StTime * 0.012);

        vec3 dDust = normalize(dRot + parallax3D * 0.05);
        vec3 dMid  = normalize(dRot + parallax3D * 0.14);
        vec3 dHero = normalize(dRot + parallax3D * 0.25);

        float dummySpike = 0.0;
        vec3 starsDust = evalVeilStarLayer8Tap(dDust, 58.0, 0.78, 1.55, false, StTime, angFoot, avgPhase, dummySpike);
        vec3 starsMid  = evalVeilStarLayer8Tap(dMid,  27.0, 0.54, 1.95, false, StTime, angFoot, avgPhase, dummySpike);
        vec3 starsHero = evalVeilStarLayer8Tap(dHero, 13.0, 0.28, 2.15, true,  StTime, angFoot, avgPhase, starPinSpike);
        vec3 galaxies  = evalMicroSpiralGalaxies(dDust, StTime, avgPhase);

        float dustVeil = 1.0 - smoothstep(3.00, 5.40, sumTau) * 0.36;
        fullResStars = (starsDust * 1.05 * dustVeil + galaxies * 1.00 * (0.60 + 0.40 * dustVeil) + starsMid * 1.15 + starsHero * 1.25) * starWindow;
        starPinSpike *= starWindow;
    }

    // 3) 稀疏高能尖峰通道
    float rawPeak = max(rawEmit.r, max(rawEmit.g, rawEmit.b));
    vec3 emitHue = (rawPeak > 0.04)
        ? (rawEmit / rawPeak)
        : stPhaseNebulaCyan(avgPhase);
    vec3 spikeTint = mix(emitHue, stPhaseStarWhite(avgPhase), 0.24);
    vec3 highEnergy = stSoftKneeClamp(spikeTint * ((rawSpike * overlapNorm + starPinSpike) * 1.20), 0.10);

    vec3 finalHdr = (clampedCloud + fullResStars + highEnergy) * strength;
    if (max(finalHdr.r, max(finalHdr.g, finalHdr.b)) <= 1.0e-4) {
        discard;
    }
    fragColor = vec4(max(stSanitize(finalHdr), vec3(0.0)), 1.0);
}
