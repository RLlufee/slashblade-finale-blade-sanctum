#version 150

#moj_import <annihilationblade:st_common.glsl>

// 魔龙夜陨 3D 全视角实时 2-Pass 屏幕空间轮廓 SDF 透明丝缕流焰着色器（线性 HDR 输出，汇流 4/6 级 Bloom）
// 纯解析双线性 Hermite 域扭曲 FBM 丝缕流焰，不依赖 3D 噪声图采样
// PassCfg.x: 0 = Pass H 横向 1D 轮廓距离扫描 (Sampler0=剪影缓冲 -> sdfHoriz)
//            1 = Pass V 纵向 1D 距离合并 + 三态透明丝缕流焰/廓内灼光/微星/三态碎晶 (Sampler0=sdfHoriz -> sdfRim)
//            2 = 4 点帐篷平滑升采样加法回写目标 RGB (Sampler0=sdfRim -> handEmit/hdrGeo)
// PassCfg.w: 0 = 第一人称手部模式 (handEmit.a 剪影), 1 = 3D 世界模式 (worldSilMask: R=形态, G=视距缩放, A=剪影)
uniform sampler2D Sampler0;

uniform float StTime;
uniform vec2 TexelSize;
uniform vec4 PassCfg;   // x=passMode(0/1/2), y=defaultForm(0/0.5/1), z=swingMomentum(0..1), w=worldMaskMode(>0.5)
uniform vec4 RimParams; // x=outReachHalfPx, y=inReachHalfPx, z=energyScale, w=pulseEnergy(0..1)

in vec2 texCoord;

out vec4 fragColor;

float hash21(vec2 p) {
    p = mod(p, 4096.0);
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec2 hash22(vec2 p) {
    return vec2(hash21(p), hash21(p + vec2(17.31, 41.19)));
}

mat2 rot2d(float a) {
    float c = cos(a);
    float s = sin(a);
    return mat2(c, -s, s, c);
}

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

// 每阶带固定旋转矩阵的 3 阶平滑 FBM，消除网格对齐点斑与高频混叠颗粒
float fbm3(vec2 p) {
    const mat2 R = mat2(0.80, -0.60, 0.60, 0.80);
    float v = 0.0;
    float amp = 0.54;
    for (int i = 0; i < 3; i++) {
        v += amp * vnoise(p);
        p = R * (p * 1.94) + vec2(7.31, 3.17);
        amp *= 0.48;
    }
    return v;
}

vec4 sampleMaskTap(vec2 uv) {
    return textureLod(Sampler0, clamp(uv, vec2(0.0005), vec2(0.9995)), 0.0);
}

float sampleSilhouetteCov(vec2 uv, bool worldMode, out float outForm, out float outDist) {
    if (worldMode) {
        vec4 s = sampleMaskTap(uv);
        outForm = stSaturate(s.r);
        outDist = clamp(s.g, 0.02, 0.96);
        return stSaturate(s.a);
    }
    vec2 h = TexelSize * 0.25;
    float a0 = sampleMaskTap(uv + vec2(-h.x, -h.y)).a;
    float a1 = sampleMaskTap(uv + vec2( h.x, -h.y)).a;
    float a2 = sampleMaskTap(uv + vec2(-h.x,  h.y)).a;
    float a3 = sampleMaskTap(uv + vec2( h.x,  h.y)).a;
    outForm = PassCfg.y;
    outDist = 0.96;
    return stSaturate(0.25 * (a0 + a1 + a2 + a3));
}

float packFormDist(float form01, float dist01) {
    // RGBA16F 在 [0, 15) 区间步长 <= 1/128：整数部分存 15 档形态，小数部分存每把刀独立视距因子
    return floor(stSaturate(form01) * 14.0 + 0.5) + clamp(dist01, 0.02, 0.96);
}

void unpackFormDist(float packedVal, out float outForm, out float outDist) {
    float q = floor(max(packedVal, 0.0));
    outForm = stSaturate(q / 14.0);
    outDist = clamp(packedVal - q, 0.02, 0.96);
}

float starGlint6(vec2 dv, float sz) {
    float r = length(dv);
    float core = smoothstep(sz * 0.28, 0.0, r);
    float mainC = smoothstep(sz * 0.085, 0.0, abs(dv.x)) * smoothstep(sz, 0.0, abs(dv.y))
                + smoothstep(sz * 0.085, 0.0, abs(dv.y)) * smoothstep(sz, 0.0, abs(dv.x));
    vec2 dp = vec2(dv.x + dv.y, dv.x - dv.y) * 0.70710678;
    float diagC = (smoothstep(sz * 0.095, 0.0, abs(dp.x)) * smoothstep(sz * 0.60, 0.0, abs(dp.y))
                +  smoothstep(sz * 0.095, 0.0, abs(dp.y)) * smoothstep(sz * 0.60, 0.0, abs(dp.x))) * 0.55;
    return core * 1.15 + mainC * 0.78 + diagC;
}

void main() {
    float passMode = PassCfg.x;
    float defaultForm = stSaturate(PassCfg.y);
    float momentum = stSaturate(PassCfg.z);
    bool worldMode = (PassCfg.w > 0.5);
    float R = clamp(RimParams.x, 4.0, 48.0);
    float Rin = clamp(RimParams.y, 2.0, 16.0);
    float energy = max(RimParams.z, 0.0);
    float pulse = stSaturate(RimParams.w);

    // ─── Pass 2：4 点帐篷滤波平滑升采样回写 handEmit.rgb / hdrGeo.rgb ───
    if (passMode > 1.5) {
        vec2 o = TexelSize * 0.5;
        vec3 s0 = max(stSanitize(sampleMaskTap(texCoord + vec2(-o.x, -o.y)).rgb), vec3(0.0));
        vec3 s1 = max(stSanitize(sampleMaskTap(texCoord + vec2( o.x, -o.y)).rgb), vec3(0.0));
        vec3 s2 = max(stSanitize(sampleMaskTap(texCoord + vec2(-o.x,  o.y)).rgb), vec3(0.0));
        vec3 s3 = max(stSanitize(sampleMaskTap(texCoord + vec2( o.x,  o.y)).rgb), vec3(0.0));
        vec3 up = 0.25 * (s0 + s1 + s2 + s3);
        fragColor = vec4(stSanitize(up), 0.0);
        return;
    }

    // ─── Pass 0：横向 1D 轮廓距离扫描（输出 own, gOut, gIn, packedFormDist） ───
    if (passMode < 0.5) {
        float cForm = defaultForm;
        float cDist = 0.96;
        float c0 = sampleSilhouetteCov(texCoord, worldMode, cForm, cDist);
        bool inside = c0 > 0.5;
        float lim = inside ? Rin : R;
        float best = 1.0e4;
        float carryForm = cForm;
        float carryDist = cDist;

        for (int i = 1; i <= 48; i++) {
            float fi = float(i);
            if (fi > lim) {
                break;
            }
            float fR = defaultForm;
            float fL = defaultForm;
            float dR = 0.96;
            float dL = 0.96;
            float aR = sampleSilhouetteCov(texCoord + vec2(TexelSize.x * fi, 0.0), worldMode, fR, dR);
            float aL = sampleSilhouetteCov(texCoord - vec2(TexelSize.x * fi, 0.0), worldMode, fL, dL);
            if (inside) {
                float am = min(aR, aL);
                if (am < 0.5) {
                    best = fi - (0.5 - am);
                    break;
                }
            } else {
                float am = max(aR, aL);
                if (am > 0.5) {
                    best = fi - (am - 0.5);
                    if (aR >= aL) {
                        carryForm = fR;
                        carryDist = dR;
                    } else {
                        carryForm = fL;
                        carryDist = dL;
                    }
                    break;
                }
            }
        }
        float gOut = inside ? (1.0 - (1.0 - c0) / (R + 1.0)) : ((best > R) ? 0.0 : (1.0 - best / (R + 1.0)));
        float gIn  = inside ? ((best > Rin) ? 1.0 : (best / (Rin + 1.0))) : (c0 / (Rin + 1.0));
        float packedVal = worldMode ? packFormDist(carryForm, carryDist) : defaultForm;
        fragColor = vec4(c0, gOut, gIn, packedVal);
        return;
    }

    // ─── Pass 1：纵向 1D 距离合并 + 连续域扭曲丝缕流焰 + 廓内灼光 + 星尘/碎晶 ───
    vec4 cen = textureLod(Sampler0, texCoord, 0.0);
    float own = cen.r;
    float localForm = defaultForm;
    float localDist = 1.0;
    if (worldMode) {
        unpackFormDist(cen.a, localForm, localDist);
    }
    float ayUp = 0.56;
    float ayDn = 1.34;
    float Ry = min(R / ayUp, 56.0);
    float dO = 0.0;
    float dA = 0.0;
    float dI = 0.0;

    if (own <= 0.5) {
        float bestI2 = 1.0e8;
        float bestA2 = 1.0e8;
        for (int j = 0; j <= 56; j++) {
            float fj0 = float(j);
            if (fj0 > Ry) {
                break;
            }
            float mBound = fj0 * ayUp;
            if (mBound * mBound >= max(bestI2, bestA2)) {
                break;
            }
            for (int sg = 0; sg < 2; sg++) {
                if (j == 0 && sg == 1) {
                    continue;
                }
                // OpenGL UV 向上递增，fj < 0 采样下方轮廓点以形成自然向上的火焰牵引
                float fj = (sg == 0) ? fj0 : -fj0;
                vec2 suv = texCoord + vec2(0.0, TexelSize.y * fj);
                if (suv.y < 0.0 || suv.y > 1.0) {
                    continue;
                }
                vec4 s = textureLod(Sampler0, suv, 0.0);
                if (s.g <= 0.0005) {
                    continue;
                }
                float dx = (1.0 - s.g) * (R + 1.0);
                float i2 = dx * dx + fj * fj;
                float dy = fj * ((fj < 0.0) ? ayUp : ayDn);
                float a2 = dx * dx + dy * dy;
                if (i2 < bestI2) {
                    bestI2 = i2;
                    if (worldMode) {
                        unpackFormDist(s.a, localForm, localDist);
                    }
                }
                if (a2 < bestA2) {
                    bestA2 = a2;
                }
            }
        }
        if (bestI2 >= 1.0e7 && bestA2 >= 1.0e7) {
            fragColor = vec4(0.0);
            return;
        }
        dO = sqrt(bestI2);
        dA = sqrt(bestA2);
    } else {
        float bestIn2 = 1.0e8;
        for (int j = 0; j <= 18; j++) {
            float fj0 = float(j);
            if (fj0 > Rin || fj0 * fj0 >= bestIn2) {
                break;
            }
            for (int sg = 0; sg < 2; sg++) {
                if (j == 0 && sg == 1) {
                    continue;
                }
                float fj = (sg == 0) ? fj0 : -fj0;
                vec2 suv = texCoord + vec2(0.0, TexelSize.y * fj);
                if (suv.y < 0.0 || suv.y > 1.0) {
                    continue;
                }
                vec4 s = textureLod(Sampler0, suv, 0.0);
                if (s.b > 0.998) {
                    continue;
                }
                float dx = s.b * (Rin + 1.0);
                float i2 = dx * dx + fj * fj;
                if (i2 < bestIn2) {
                    bestIn2 = i2;
                }
            }
        }
        dI = (bestIn2 < 1.0e7) ? sqrt(bestIn2) : (Rin + 1.0);
    }

    // 统一归一化到 540p 半分辨率逻辑像素尺标；3D 世界模式按每把刀独立视距同步收缩外焰半径与强度
    float refScale = max(1.0 / max(TexelSize.y, 1.0e-5), 1.0) / 540.0;
    vec2 sp = (texCoord / max(TexelSize, vec2(1.0e-5))) / max(refScale, 0.35);
    float dOn = dO / max(refScale, 0.35);
    float dAn = dA / max(refScale, 0.35);
    float dIn = dI / max(refScale, 0.35);
    float worldDistScale = worldMode ? stSaturate(localDist) : 1.0;
    float Rn = (R / max(refScale, 0.35)) * (1.0 + momentum * 0.28 + pulse * 0.22) * mix(1.0, max(worldDistScale, 0.12), worldMode ? 1.0 : 0.0);
    if (worldMode && (worldDistScale <= 0.04 || (own <= 0.5 && dOn > Rn * 1.35))) {
        fragColor = vec4(0.0);
        return;
    }

    float t12 = smoothstep(0.14, 0.46, localForm);
    float t23 = smoothstep(0.54, 0.86, localForm);

    // 抗混叠高速双层域扭曲透明丝缕焰场（贴边灼亮、火舌动态抽动跃升）
    float T = StTime * (2.55 + momentum * 1.45);
    vec2 q = sp / 21.0;
    vec2 fl = vec2(sin(T * 1.15 + q.y * 0.60) * 0.35, T * 2.05);
    float w1 = fbm3(vec2(q.x * 0.90, q.y * 0.56) - fl * 0.58);
    float w2 = fbm3(vec2(q.x * 0.90 + 4.7, q.y * 0.56 + 2.3) - fl * 0.52 + vec2(T * 0.32, -T * 0.26));
    vec2 dq = q + vec2((w1 - 0.5) * 1.62, (w2 - 0.5) * 1.10) - fl;
    float nBase = fbm3(vec2(dq.x * 1.18, dq.y * 0.58));
    float nFine = fbm3(vec2(dq.x * 1.85, dq.y * 1.05) + vec2(3.1 + sin(T * 1.5) * 0.3, -T * 1.35));
    float ridgeA = stSafePow(1.0 - abs(nBase * 2.0 - 1.0), 1.9);
    float ridgeB = stSafePow(1.0 - abs(nFine * 2.0 - 1.0), 2.2);
    float wispTex = smoothstep(0.16, 0.86, nBase * 0.66 + nFine * 0.34);
    float filament = stSaturate(ridgeA * 0.70 + ridgeB * 0.40);

    float sdist = (own > 0.5) ? -dIn : dOn;
    float contourW = worldMode ? max(Rn * 0.06, 0.48) : 1.20;
    float contourCore = exp(-pow(sdist / contourW, 2.0)) * (0.76 + 0.28 * wispTex);

    // 三态统一对齐刀体色板：一态冷渊暗靛紫 / 二态暗赤炽橙熔金 / 三态浓郁帝王紫主体配陡峭切分古金丝缕脊线
    vec3 f1Core  = worldMode ? vec3(0.56, 0.08, 1.88) : vec3(0.74, 0.13, 2.22);
    vec3 f1MidA  = vec3(0.28, 0.014, 1.72);
    vec3 f1MidB  = vec3(0.48, 0.052, 2.08);
    vec3 f1Outer = vec3(0.14, 0.006, 0.96);

    vec3 f2Core  = worldMode ? vec3(1.94, 0.62, 0.020) : vec3(2.36, 0.84, 0.044);
    vec3 f2MidA  = vec3(1.88, 0.32, 0.007);
    vec3 f2MidB  = vec3(2.22, 0.58, 0.014);
    vec3 f2Outer = vec3(1.06, 0.062, 0.003);

    vec3 f3Core  = worldMode ? vec3(0.86, 0.042, 2.02) : vec3(1.06, 0.065, 2.34);
    vec3 f3MidA  = vec3(0.58, 0.014, 1.92);
    vec3 f3MidB  = vec3(2.35, 0.84, 0.016); // 三态尖锐丝缕脊线炽古金
    vec3 f3Outer = vec3(0.28, 0.006, 1.12);

    vec3 cCore  = mix(mix(f1Core,  f2Core,  t12), f3Core,  t23);
    vec3 cMidA  = mix(mix(f1MidA,  f2MidA,  t12), f3MidA,  t23);
    vec3 cMidB  = mix(mix(f1MidB,  f2MidB,  t12), f3MidB,  t23);
    vec3 cOuter = mix(mix(f1Outer, f2Outer, t12), f3Outer, t23);

    vec3 hdr = vec3(0.0);
    if (own <= 0.5) {
        float reachWave = stSaturate(nBase * 0.64 + ridgeA * 0.48);
        float reachMod = 0.30 + 1.02 * stSafePow(reachWave, 1.36);
        float u = dAn / max(Rn * reachMod, 0.75);
        float jacketW = worldMode ? max(Rn * 0.16, 0.70) : 4.0;
        float tightJacket = exp(-dOn / jacketW) * (0.64 + 0.46 * wispTex);
        float tongueFall = stSafePow(max(1.0 - u, 0.0), 1.65);
        float lickMask = smoothstep(0.24 + u * 0.44, 0.84, wispTex * 0.60 + filament * 0.56);
        float wispBody = tongueFall * lickMask * (0.68 + 0.82 * filament);
        float outerFade = 1.0 - smoothstep(Rn * 0.92, Rn * 1.28, dOn);
        float heat = stSaturate(tightJacket * 0.84 + wispBody * 1.05) * outerFade;

        // 一态沿脊线提亮至冷电紫；二态由暗赤过渡到炽橙锻金；三态主体为深帝王紫，用陡峭脊线阈值切出清晰古金细丝
        float sharpRidge = smoothstep(0.56, 0.72, ridgeB * 0.76 + ridgeA * 0.48);
        float f3GoldBand = sharpRidge * smoothstep(0.08, 0.34, heat) * (1.0 - smoothstep(0.80, 0.96, heat));
        float secondaryMix = (1.0 - t12) * smoothstep(0.32, 0.82, filament * 0.78 + wispTex * 0.32) * smoothstep(0.12, 0.72, heat)
                           + t12 * (1.0 - t23) * smoothstep(0.38, 0.84, heat)
                           + t23 * f3GoldBand;
        vec3 midFlame = mix(cMidA, cMidB, stSaturate(secondaryMix));
        vec3 fCol = mix(cOuter, midFlame, smoothstep(0.08, 0.52, heat));
        fCol = mix(fCol, cCore, smoothstep(0.72, 0.98, heat) * (1.0 - t23 * f3GoldBand * 0.92));

        float haloScale = worldMode ? 0.10 : 0.30;
        float softHalo = exp(-dOn / max(Rn * 0.28, 0.8)) * (0.18 + 0.20 * wispTex) * outerFade;
        hdr += fCol * (stSafePow(heat, 1.12) * (1.12 + t23 * f3GoldBand * 0.42)) + cMidA * (softHalo * haloScale);

        // 高速上升闪烁的 6 芒微星
        float starZone = smoothstep(1.6, 6.0, dOn) * (1.0 - smoothstep(Rn * 0.72, Rn * 1.24, dOn));
        if (starZone > 0.01) {
            float G = 19.0;
            vec2 spPos = sp - vec2(sin(StTime * 1.8) * 6.0, StTime * 46.0);
            vec2 cell = floor(spPos / G);
            float h = hash21(cell + vec2(37.1, 13.7));
            float density = mix(0.42, 0.52, t23);
            if (h < density) {
                vec2 ctr = (cell + vec2(0.22) + vec2(0.56) * hash22(cell + vec2(6.3, 19.1))) * G;
                float tw = stSafePow(0.5 + 0.5 * sin(StTime * (6.2 + 8.0 * h) + h * 41.0), 2.0);
                float g = starGlint6(spPos - ctr, 4.8 + 4.4 * h) * tw * starZone;
                float hSel = hash21(cell + vec2(61.7, 4.3));
                vec3 spF1 = mix(vec3(0.36, 0.028, 1.98), vec3(0.76, 0.18, 2.36), step(0.48, hSel));
                vec3 spF2 = mix(vec3(2.15, 0.52, 0.015), vec3(2.55, 1.05, 0.065), step(0.48, hSel));
                vec3 spF3 = mix(vec3(0.78, 0.038, 2.28), vec3(2.58, 1.02, 0.026), step(0.32, hSel));
                hdr += mix(mix(spF1, spF2, t12), spF3, t23) * (g * (1.18 + t23 * 0.24));
            }
        }

        // 三态外缘高速上升翻滚的虚空碎晶微片（古金占比略高以呼应刀晶棱芒）
        if (t23 > 0.05 && starZone > 0.01) {
            float SG = 18.5;
            vec2 dp = sp - vec2(0.0, StTime * 34.0);
            vec2 sc = floor(dp / SG);
            float sh = hash21(sc + vec2(51.3, 17.9));
            if (sh < 0.46) {
                vec2 sCtr = (sc + vec2(0.24) + vec2(0.52) * hash22(sc + vec2(8.7, 23.1))) * SG;
                float sz = 2.4 + 2.6 * hash21(sc + vec2(3.1, 11.7));
                vec2 lp = rot2d(StTime * (2.6 + sh * 4.5) * (sh > 0.22 ? 1.0 : -1.0) + sh * 6.283) * (dp - sCtr);
                float dm = (abs(lp.x) / (sz * 0.34) + abs(lp.y) / sz) - 1.0;
                float rim = (1.0 - smoothstep(0.0, 0.30, abs(dm + 0.04))) * starZone * t23;
                vec3 shCol = mix(vec3(0.72, 0.035, 2.26), vec3(2.55, 0.98, 0.024), step(0.30, hash21(sc + vec2(67.1, 2.9))));
                hdr += shCol * (rim * 1.48);
            }
        }
    } else {
        // 廓内沿三态边缘灼光（收敛内渗厚度与强度，保护黑曜暗钢刀身反差不发灰白）
        float inSear = exp(-dIn / 2.2) * (0.42 + 0.48 * wispTex);
        vec3 searF1 = mix(vec3(0.24, 0.012, 1.48), vec3(0.46, 0.048, 1.86), filament);
        vec3 searF2 = vec3(1.78, 0.36, 0.008);
        vec3 searF3 = mix(vec3(0.54, 0.014, 1.82), vec3(2.15, 0.76, 0.018), smoothstep(0.62, 0.82, filament) * 0.45);
        vec3 searCol = mix(mix(searF1, searF2, t12), searF3, t23);
        hdr += searCol * (inSear * 0.36);
    }

    hdr += cCore * (contourCore * (worldMode ? 0.62 : 0.96));
    // 3D 世界模式随每把刀独立视距同步压低 HDR 增益，避免叠加 6 级全局 Bloom 在白昼发白成雾
    float distEnergyFade = worldMode ? smoothstep(0.04, 0.85, worldDistScale) : 1.0;
    float gain = (0.76 + momentum * 0.34 + pulse * 0.38) * energy * distEnergyFade;
    hdr = clamp(stSanitize(hdr * gain), vec3(0.0), vec3(worldMode ? 1.85 : 3.2));
    fragColor = vec4(hdr, 0.0);
}
