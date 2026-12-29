#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// 魔龙夜陨 GUI/ItemZoom 离屏 FBO 实时多 Pass 轮廓 SDF 透明丝缕流焰与高斯 Bloom 着色器
// FxCfg.x: 0=横向 1D SDF 扫描 (Sampler0=iconCapture -> sdfH)
//          1=纵向 1D SDF 合并 + 紧贴轮廓的连续透明丝缕流焰/内沿灼光/星尘/三态微晶 (Sampler0=sdfH -> iconRim)
//          2=高能辉光阈值提取 (Sampler0=iconCapture, Sampler1=iconRim -> bloomA)
//          3=9 点可分离高斯模糊 (Sampler0=src, RimParams.xy=blurDir -> dst)
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

uniform float StTime;
uniform vec2 TexelSize;
uniform vec4 FxCfg;     // x=mode(0..3), y=formProgress(0/0.5/1), z=energyScale, w=hoverBoost(0..1)
uniform vec4 RimParams; // mode0/1: x=outReachPx, y=inReachPx, z=refScale, w=searScale | mode3: xy=blurDir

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

// 每阶带固定旋转矩阵的 3 阶平滑 FBM，频率控制在奈奎斯特极限内以消除放大预览中的噪声颗粒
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

float sampleSilhouetteCov(vec2 uv) {
    vec2 h = TexelSize * 0.25;
    float a0 = textureLod(Sampler0, clamp(uv + vec2(-h.x, -h.y), vec2(0.001), vec2(0.999)), 0.0).a;
    float a1 = textureLod(Sampler0, clamp(uv + vec2( h.x, -h.y), vec2(0.001), vec2(0.999)), 0.0).a;
    float a2 = textureLod(Sampler0, clamp(uv + vec2(-h.x,  h.y), vec2(0.001), vec2(0.999)), 0.0).a;
    float a3 = textureLod(Sampler0, clamp(uv + vec2( h.x,  h.y), vec2(0.001), vec2(0.999)), 0.0).a;
    return stSaturate(0.25 * (a0 + a1 + a2 + a3));
}

float starGlint6(vec2 dv, float sz) {
    float r = length(dv);
    float core = smoothstep(sz * 0.26, 0.0, r);
    float mainC = smoothstep(sz * 0.08, 0.0, abs(dv.x)) * smoothstep(sz, 0.0, abs(dv.y))
                + smoothstep(sz * 0.08, 0.0, abs(dv.y)) * smoothstep(sz, 0.0, abs(dv.x));
    vec2 dp = vec2(dv.x + dv.y, dv.x - dv.y) * 0.70710678;
    float diagC = (smoothstep(sz * 0.09, 0.0, abs(dp.x)) * smoothstep(sz * 0.58, 0.0, abs(dp.y))
                +  smoothstep(sz * 0.09, 0.0, abs(dp.y)) * smoothstep(sz * 0.58, 0.0, abs(dp.x))) * 0.52;
    return core * 1.15 + mainC * 0.78 + diagC;
}

void main() {
    float mode = FxCfg.x;
    float form = stSaturate(FxCfg.y);
    float energy = max(FxCfg.z, 0.25);
    float hoverBoost = stSaturate(FxCfg.w);

    // ─── Mode 0：横向 1D 轮廓距离扫描 (Sampler0=iconCapture -> sdfH) ───
    if (mode < 0.5) {
        float R = clamp(RimParams.x, 4.0, 40.0);
        float Rin = clamp(RimParams.y, 2.0, 16.0);
        float c0 = sampleSilhouetteCov(texCoord);
        bool inside = c0 > 0.5;
        float lim = inside ? Rin : R;
        float best = 1.0e4;
        float side = 0.5;
        for (int i = 1; i <= 40; i++) {
            float fi = float(i);
            if (fi > lim) {
                break;
            }
            float aR = sampleSilhouetteCov(texCoord + vec2(TexelSize.x * fi, 0.0));
            float aL = sampleSilhouetteCov(texCoord - vec2(TexelSize.x * fi, 0.0));
            if (inside) {
                float am = min(aR, aL);
                if (am < 0.5) {
                    best = fi - (0.5 - am);
                    side = (aR <= aL) ? 1.0 : 0.0;
                    break;
                }
            } else {
                float am = max(aR, aL);
                if (am > 0.5) {
                    best = fi - (am - 0.5);
                    side = (aR >= aL) ? 1.0 : 0.0;
                    break;
                }
            }
        }
        float gOut = inside ? (1.0 - (1.0 - c0) / (R + 1.0)) : ((best > R) ? 0.0 : (1.0 - best / (R + 1.0)));
        float gIn  = inside ? ((best > Rin) ? 1.0 : (best / (Rin + 1.0))) : (c0 / (Rin + 1.0));
        fragColor = vec4(c0, gOut, gIn, side);
        return;
    }

    // ─── Mode 1：纵向 1D 距离合并 + 紧凑连续透明丝缕流焰 + 廓内三态灼光 + 星尘/微晶 ───
    if (mode < 1.5) {
        float R = clamp(RimParams.x, 4.0, 40.0);
        float Rin = clamp(RimParams.y, 2.0, 16.0);
        float refScale = max(RimParams.z, 0.35);
        float searScale = max(RimParams.w, 0.0);

        vec4 cen = textureLod(Sampler0, texCoord, 0.0);
        float own = cen.r;
        // 轻度向上牵引（0.68），保持自然跃焰方向并限制左上柄端过度伸长
        float ayUp = 0.68;
        float ayDn = 1.24;
        float Ry = min(R / ayUp, 44.0);
        float dO = 0.0;
        float dA = 0.0;
        float dI = 0.0;

        if (own <= 0.5) {
            float bestI2 = 1.0e8;
            float bestA2 = 1.0e8;
            for (int j = 0; j <= 44; j++) {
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

        // 归一化至 128px 基准画布尺标
        vec2 P = (texCoord - vec2(0.5)) * 128.0;
        float dOn = dO / refScale;
        float dAn = dA / refScale;
        float dIn = dI / refScale;
        float Rn = (R / refScale) * (1.0 + hoverBoost * 0.08);

        float boxFade = 1.0 - smoothstep(55.0, 62.5, max(abs(P.x), abs(P.y)));
        if (boxFade <= 0.004) {
            fragColor = vec4(0.0);
            return;
        }

        // 抗混叠平滑域扭曲流焰丝缕场（受控波长 P/6.2 + 旋转 3 阶 FBM，无高倍放大颗粒点斑）
        float T = StTime * (2.65 + hoverBoost * 0.60);
        vec2 q = P / 6.2;
        vec2 radDir = (dot(P, P) > 1.0) ? normalize(P) : vec2(0.0, 1.0);
        vec2 flowVel = vec2(sin(T * 1.25 + q.y * 0.85) * 0.34, T * 1.65) + radDir * (T * 0.62);
        float w1 = fbm3(vec2(q.x * 0.90, q.y * 0.56) - flowVel * 0.58);
        float w2 = fbm3(vec2(q.x * 0.90 + 4.3, q.y * 0.56 + 2.7) - flowVel * 0.52 + vec2(T * 0.30, -T * 0.24));
        vec2 dq = q + vec2((w1 - 0.5) * 1.68, (w2 - 0.5) * 1.15) - flowVel;

        float nBase = fbm3(vec2(dq.x * 1.18, dq.y * 0.58));
        float nFine = fbm3(vec2(dq.x * 1.85, dq.y * 1.05) + vec2(3.1 + sin(T * 1.5) * 0.3, -T * 1.25));
        float ridgeA = stSafePow(1.0 - abs(nBase * 2.0 - 1.0), 1.85);
        float ridgeB = stSafePow(1.0 - abs(nFine * 2.0 - 1.0), 2.15);
        float wispTex = smoothstep(0.16, 0.86, nBase * 0.68 + nFine * 0.32);
        float filament = stSaturate(ridgeA * 0.72 + ridgeB * 0.38);
        // 绕轮廓奔涌的能量脉冲波（使四个菱角与刀尖外焰交替腾跃）
        float contourAng = stSafeAtan(P.y, P.x);
        float surgeWave = 0.84 + 0.24 * sin(contourAng * 3.0 - StTime * 5.2 + w1 * 3.2);

        float t12 = smoothstep(0.14, 0.46, form);
        float t23 = smoothstep(0.54, 0.86, form);

        // 三态统一对齐刀体色板：贴边高饱和核 -> 中段主焰 -> 外梢深暗尾焰（压在 AgX 饱和甜区防发浅粉白）
        vec3 f1Core  = vec3(0.56, 0.075, 1.96);// 贴边冷电靛紫核
        vec3 f1MidA  = vec3(0.26, 0.012, 1.58);// 中段深渊冷靛紫
        vec3 f1MidB  = vec3(0.46, 0.048, 1.95);// 丝缕亮脊冷紫电芒（不含暖金与冰青）
        vec3 f1Outer = vec3(0.13, 0.005, 0.88);// 外梢黑曜暗紫尾

        vec3 f2Core  = vec3(2.08, 0.70, 0.028);// 贴边炽锻金核（控制 G/R 防奶油淡黄）
        vec3 f2MidA  = vec3(1.76, 0.28, 0.006);// 中段炽燃赤橙熔金
        vec3 f2MidB  = vec3(2.08, 0.52, 0.012);// 亮脊熔岩锻金
        vec3 f2Outer = vec3(0.98, 0.055, 0.002);// 外梢深赤火山暗火尾

        vec3 f3Core  = vec3(0.84, 0.040, 2.02);// 三态贴边深艳帝王紫核（不泛粉白）
        vec3 f3MidA  = vec3(0.54, 0.014, 1.78);// 中段王室深帝紫主体
        vec3 f3MidB  = vec3(2.36, 0.84, 0.015);// 陡峭切分的尖锐古金丝缕亮脊
        vec3 f3Outer = vec3(0.25, 0.006, 1.02);// 外梢永夜暗帝紫尾

        vec3 cCore  = mix(mix(f1Core,  f2Core,  t12), f3Core,  t23);
        vec3 cMidA  = mix(mix(f1MidA,  f2MidA,  t12), f3MidA,  t23);
        vec3 cMidB  = mix(mix(f1MidB,  f2MidB,  t12), f3MidB,  t23);
        vec3 cOuter = mix(mix(f1Outer, f2Outer, t12), f3Outer, t23);

        vec3 hdr = vec3(0.0);
        float darkBackdrop = 0.0;

        if (own <= 0.5) {
            // 仅用平滑低频焰波调制火舌伸展半径，形成连贯卷曲尖焰而非细碎斑点
            float reachWave = stSaturate((nBase * 0.64 + ridgeA * 0.48) * surgeWave);
            float reachMod = 0.28 + 1.04 * stSafePow(reachWave, 1.38);
            float u = dAn / max(Rn * reachMod, 0.85);
            float tightJacket = exp(-dOn / 1.20) * (0.60 + 0.48 * wispTex) * surgeWave;
            float tongueFall = stSafePow(max(1.0 - u, 0.0), 1.48);
            float lickMask = smoothstep(0.24 + u * 0.42, 0.80, wispTex * 0.62 + filament * 0.52);
            float wispBody = tongueFall * lickMask * (0.72 + 0.72 * filament);

            float outerFade = 1.0 - smoothstep(Rn * 0.96, Rn * 1.32, dOn);
            float heat = stSaturate(tightJacket * 0.80 + wispBody * 1.10) * outerFade;

            // 一态为纯黑曜冷靛紫渐变；二态暗赤到炽橙锻金；三态深帝王紫主体配陡峭切分古金丝缕亮脊
            float sharpRidge = smoothstep(0.62, 0.78, ridgeB * 0.72 + ridgeA * 0.46);
            float f3GoldBand = sharpRidge * smoothstep(0.10, 0.36, heat) * (1.0 - smoothstep(0.78, 0.96, heat));
            float secondaryMix = (1.0 - t12) * smoothstep(0.36, 0.84, filament * 0.80 + wispTex * 0.30) * smoothstep(0.12, 0.72, heat)
                               + t12 * (1.0 - t23) * smoothstep(0.38, 0.84, heat)
                               + t23 * f3GoldBand;
            vec3 midFlame = mix(cMidA, cMidB, stSaturate(secondaryMix));
            vec3 flameCol = mix(cOuter, midFlame, smoothstep(0.06, 0.50, heat));
            flameCol = mix(flameCol, cCore, smoothstep(0.70, 0.97, heat) * (1.0 - t23 * f3GoldBand * 0.90));

            // 极薄贴边底辉，保持火舌之间清晰空隙
            float nearGlow = exp(-dOn / 1.65) * (0.10 + 0.14 * wispTex) * outerFade;
            hdr += flameCol * (stSafePow(heat, 1.06) * (1.02 + t23 * f3GoldBand * 0.24)) + cMidA * nearGlow;

            // 暗底衬贴合火舌形状，压住浅灰背包底色避免发白
            darkBackdrop = stSaturate(stSafePow(heat, 1.02) * 0.88 + nearGlow * 0.36);

            // 贴近火焰外缘快速飞升闪烁的 6 芒微星
            float starBand = smoothstep(0.8, 3.0, dOn) * (1.0 - smoothstep(Rn * 0.80, Rn * 1.38, dOn));
            if (starBand > 0.01) {
                float G = 9.0;
                vec2 spPos = P - vec2(sin(StTime * 1.6) * 1.8, StTime * 16.5);
                vec2 cell = floor(spPos / G);
                float h = hash21(cell + vec2(31.7, 11.3));
                float density = mix(0.38, 0.48, t23);
                if (h < density) {
                    vec2 ctr = (cell + vec2(0.24) + vec2(0.52) * hash22(cell + vec2(7.1, 19.3))) * G;
                    float tw = stSafePow(0.5 + 0.5 * sin(StTime * (6.2 + 7.5 * h) + h * 41.0), 2.0);
                    float g = starGlint6(spPos - ctr, 2.2 + 1.9 * h) * tw * starBand;
                    float hSel = hash21(cell + vec2(59.1, 3.7));
                    vec3 spF1 = mix(vec3(0.36, 0.028, 1.92), vec3(0.76, 0.16, 2.28), step(0.48, hSel));
                    vec3 spF2 = mix(vec3(2.05, 0.48, 0.015), vec3(2.38, 0.94, 0.055), step(0.48, hSel));
                    vec3 spF3 = mix(vec3(0.76, 0.036, 2.18), vec3(2.45, 0.94, 0.022), step(0.32, hSel));
                    hdr += mix(mix(spF1, spF2, t12), spF3, t23) * (g * (0.94 + t23 * 0.22));
                }
            }

            // 三态专属外缘高速翻滚上升的虚空碎晶微片（古金与帝王紫双色棱光）
            if (t23 > 0.05) {
                float shardBand = smoothstep(1.2, 3.8, dOn) * (1.0 - smoothstep(Rn * 0.85, Rn * 1.44, dOn)) * t23;
                if (shardBand > 0.01) {
                    float SG = 9.2;
                    vec2 dp = P - vec2(0.0, StTime * 13.5);
                    vec2 sc = floor(dp / SG);
                    float sh = hash21(sc + vec2(43.1, 21.7));
                    if (sh < 0.46) {
                        vec2 sCtr = (sc + vec2(0.24) + vec2(0.52) * hash22(sc + vec2(9.3, 27.1))) * SG;
                        float sz = 1.3 + 1.4 * hash21(sc + vec2(2.7, 15.9));
                        vec2 lp = rot2d(StTime * (2.4 + sh * 4.2) * (sh > 0.22 ? 1.0 : -1.0) + sh * 6.283) * (dp - sCtr);
                        float dm = (abs(lp.x) / (sz * 0.30) + abs(lp.y) / sz) - 1.0;
                        float body = (1.0 - smoothstep(-0.18, 0.08, dm)) * shardBand;
                        float rim = (1.0 - smoothstep(0.0, 0.32, abs(dm + 0.04))) * shardBand;
                        darkBackdrop = max(darkBackdrop, body * 0.82);
                        vec3 shCol = mix(vec3(0.70, 0.032, 2.15), vec3(2.45, 0.94, 0.022), step(0.30, hash21(sc + vec2(61.3, 5.1))));
                        hdr += shCol * (rim * 1.15);
                    }
                }
            }
        } else {
            // 廓内沿三态边缘灼光（温和渗入内侧并随轮廓脉动波流动）
            float inSear = exp(-dIn / 1.45) * (0.45 + 0.55 * wispTex) * surgeWave * searScale;
            vec3 searF1 = mix(vec3(0.24, 0.012, 1.42), vec3(0.46, 0.052, 1.78), filament);
            vec3 searF2 = vec3(1.52, 0.32, 0.008);
            vec3 searF3 = mix(vec3(0.50, 0.014, 1.66), vec3(2.05, 0.72, 0.016), smoothstep(0.64, 0.84, filament) * 0.44);
            vec3 searCol = mix(mix(searF1, searF2, t12), searF3, t23);
            hdr += searCol * (inSear * 0.34);
        }

        // 紧贴 0 距离的纤细高能轮廓线（随绕廓电涌波动，收敛增益保护柄首与外框轮廓）
        float sdist = (own > 0.5) ? -dIn : dOn;
        float contour = exp(-pow(sdist / 0.68, 2.0)) * (0.76 + 0.28 * wispTex) * surgeWave;
        hdr += cCore * (contour * 0.52);
        darkBackdrop = max(darkBackdrop, contour * 0.55 * (1.0 - own));

        hdr = clamp(stSanitize(hdr * energy * boxFade), vec3(0.0), vec3(2.4));
        fragColor = vec4(hdr, stSaturate(darkBackdrop * boxFade));
        return;
    }

    // ─── Mode 2：高能辉光提取 (Sampler0=iconCapture sRGB, Sampler1=iconRim linear HDR -> bloom) ───
    if (mode < 2.5) {
        vec4 cap = textureLod(Sampler0, texCoord, 0.0);
        vec4 rim = textureLod(Sampler1, texCoord, 0.0);
        vec3 capLin = stSrgbToLinear(cap.rgb) * cap.a;
        float peakCap = max(capLin.r, max(capLin.g, capLin.b));
        float capGate = smoothstep(0.60, 0.95, peakCap);
        vec3 emit = capLin * (capGate * 0.16) + max(rim.rgb, vec3(0.0)) * 0.56;
        fragColor = vec4(clamp(stSanitize(emit), vec3(0.0), vec3(2.2)), 1.0);
        return;
    }

    // ─── Mode 3：9 点可分离高斯模糊 (Sampler0=src, RimParams.xy=blurDir -> dst) ───
    const float W[5] = float[5](0.227027, 0.1945946, 0.1216216, 0.054054, 0.016216);
    vec2 stepUv = RimParams.xy * TexelSize;
    vec3 acc = textureLod(Sampler0, texCoord, 0.0).rgb * W[0];
    for (int i = 1; i <= 4; i++) {
        vec2 off = stepUv * (float(i) * 1.15);
        acc += textureLod(Sampler0, clamp(texCoord + off, vec2(0.001), vec2(0.999)), 0.0).rgb * W[i];
        acc += textureLod(Sampler0, clamp(texCoord - off, vec2(0.001), vec2(0.999)), 0.0).rgb * W[i];
    }
    fragColor = vec4(max(stSanitize(acc), vec3(0.0)), 1.0);
}
