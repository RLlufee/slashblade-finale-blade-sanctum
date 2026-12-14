#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// Step 6.3 / 7.6：真 3D 球形时空压波壳 × 真空坍缩抹除式大爆炸多波次扁球着色器
// BladePhase.z 模式分支（100% 向下兼容 SE 4 经典模式 0）：
//   0 = SE 4 经典时空压波薄壳（Fresnel + 6 谱薄膜 + 切地光环）
//   1 = 抹除沸腾核心巨球（借鉴 DE CoreEffect：高不透明度深空暗核吞噬 + 5 八度 3D 体积沸腾等离子 + 炽白切地熔融环）
//   2 = 超高速先导水平切割刃波（借鉴 DE LeadingWave：极扁平切伦科夫冰青电离刀片 + 高能径向锋刃 + 地形切割焚烧环）
//   3 = 多层错峰毁灭沸腾波穹（借鉴 DE BlastWave：赤道压缩翻涌浪潮 + 暗靛烟沟实体衬底 + 炽白/冰青撕裂边缘）
//   4 = 苍白抹除压迫光雾穹壳（借鉴 DE FOG_TYPE：爆炸瞬间吞噬天际的高能冰白雾墙，迅速退潮显露冲天巨柱）

uniform sampler2D Sampler0; // SceneDepth (R32F)
uniform sampler2D Sampler1; // ReliefMetaTex
uniform sampler3D Noise3D;

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams;
uniform vec4 WaveOrigin; // xyz = centerRel, w = radius
uniform vec4 WaveStyle;  // x = passMode (0=body, 1=hdr), y = alpha, z = progress01, w = seed01
uniform vec4 BladePhase; // x = bladePhase, y = verticalScale, z = mode, w = intensityBoost

in vec3 vRelPos;
in vec3 vUnitNormal;
in vec2 vUv;
in float vFragDist;

out vec4 fragColor;

// 4 八度 64³ 3D 体积湍流噪声（零极点接缝，复现 DE explosion.fsh 高对比多八度沸腾等离子质感）
float sampleAnnihilationFbm(vec3 p, float t, float seed) {
    vec3 drift = vec3(seed * 3.7, -t * 0.42, seed * 5.3 + t * 0.16);
    float n1 = texture(Noise3D, fract(p * 1.15 + drift)).r;
    float n2 = texture(Noise3D, fract(p * 2.35 - drift * 1.45 + vec3(0.19, 0.41, 0.73))).g;
    float n3 = texture(Noise3D, fract(p * 4.70 + drift * 2.15 + vec3(0.63, 0.17, 0.29))).r;
    float n4 = texture(Noise3D, fract(p * 9.20 - drift * 3.10 + vec3(0.37, 0.83, 0.51))).a;
    return n1 * 0.48 + n2 * 0.28 + n3 * 0.15 + n4 * 0.09;
}

void main() {
    float alpha = WaveStyle.y;
    if (alpha <= 0.002) {
        discard;
    }

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = texture(Sampler0, screenUv).r;
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);

    int mode = int(floor(BladePhase.z + 0.5));
    float seamPad = (mode == 0) ? 0.16 : 0.42;

    // 被实心方块/实体严密遮挡则丢弃（保留切面宽度用于绘制球壳切地/切墙炽亮切割交线环）
    if (vFragDist > sceneDist + seamPad) {
        discard;
    }

    if (ReliefParams.z > 0.5) {
        vec4 rMeta = texture(Sampler1, screenUv * ReliefParams.xy);
        if (rMeta.a > 0.12 && vFragDist > rMeta.r + 0.08) {
            discard;
        }
    }

    vec3 viewDir = normalize(-vRelPos);
    vec3 n = normalize(vUnitNormal);
    float ndv = abs(dot(n, viewDir));
    float fresnel = stSafePow(max(1.0 - ndv, 0.0), 2.85);
    float rimCore = stSafePow(max(1.0 - ndv, 0.0), 6.2);

    float prog = clamp(WaveStyle.z, 0.0, 1.0);
    float seed = WaveStyle.w;
    float phase = clamp(BladePhase.x, 0.0, 1.0);
    float boost = (BladePhase.w > 0.001) ? BladePhase.w : 1.0;

    // 统一星穹纯正深空色板（绝无粉紫/土黄漂染）
    vec3 colAbyss    = vec3(0.006, 0.014, 0.048);
    vec3 colSapphire = mix(vec3(0.08, 0.34, 1.00), vec3(0.14, 0.44, 1.00), phase * 0.40);
    vec3 colCyan     = mix(vec3(0.14, 0.92, 1.00), vec3(0.44, 0.96, 1.00), phase * 0.45);
    vec3 colGold     = vec3(0.98, 0.84, 0.48);
    vec3 colWhite    = vec3(0.95, 0.99, 1.00);

    // ═══════════════════════════════════════════════════════════════════════════════════
    // Mode 0：经典 SE 4 虫洞崩断真 3D 球形时空压波薄壳（100% 保持原样零回归）
    // ═══════════════════════════════════════════════════════════════════════════════════
    if (mode == 0) {
        float seamGap = abs(sceneDist - vFragDist);
        float groundSeam = exp(-seamGap * 5.2) * (1.0 - smoothstep(0.0, 1.0, prog * 0.92));

        float rippleN = texture(Noise3D, fract(n * 1.45 + vec3(StTime * 0.25, -prog * 1.6, seed))).r;
        float latBands = stSafePow(0.5 + 0.5 * cos(n.y * 22.0 - prog * 18.0 + rippleN * 3.5), 4.0);
        vec3 irid = stThinFilmIridescence6Band(ndv, 360.0 + 260.0 * rippleN + 180.0 * prog, 1.42);

        vec3 colViolet = mix(vec3(0.16, 0.34, 0.98), vec3(0.28, 0.36, 0.96), phase * 0.55);
        float burstEarly = 1.0 - smoothstep(0.0, 0.35, prog);
        vec3 shellTint = mix(colCyan, colGold, burstEarly * 0.55) * 0.72 + irid * 0.42;

        if (WaveStyle.x < 0.5) {
            float bodyA = clamp((fresnel * 0.24 + groundSeam * 0.32) * alpha, 0.0, 0.36);
            if (bodyA <= 0.003) {
                discard;
            }
            vec3 bodyCol = mix(vec3(0.015, 0.032, 0.085), vec3(0.04, 0.14, 0.24), groundSeam);
            fragColor = vec4(bodyCol * bodyA, bodyA);
        } else {
            vec3 hdr = shellTint * (fresnel * (1.65 + 1.15 * latBands) + rimCore * 2.8)
                     + colViolet * (latBands * fresnel * 0.95)
                     + mix(colCyan, colGold, 0.42 + 0.45 * burstEarly) * (groundSeam * (4.2 + 2.4 * burstEarly));
            hdr *= alpha * boost;
            if (dot(hdr, vec3(1.0)) <= 0.002) {
                discard;
            }
            fragColor = vec4(max(stSanitize(hdr), vec3(0.0)), 1.0);
        }
        return;
    }

    // 球面连续 3D 方向（抗极点拉伸）+ 原始赤道纬度坐标 yLat ∈ [0, 1]（0=赤道，1=两极）
    vec3 dirFromCenter = normalize(vRelPos - WaveOrigin.xyz + vec3(0.0, 1.0e-5, 0.0));
    float yLat = abs(vUv.y * 2.0 - 1.0);
    float seamGap = abs(sceneDist - vFragDist);

    // ═══════════════════════════════════════════════════════════════════════════════════
    // Mode 1：抹除式沸腾核心巨球（DE CoreEffect 精神升华 · 深空黑体核爆球）
    //   - 初期几乎全不透光压迫暗核/白热芯，吞噬抹除后方世界；
    //   - 4 八度 3D 湍流驱动暗黑曜裂沟 × 切伦科夫冰青沸腾火浪 × 38000K 炽白核心；
    //   - 后期沿噪声阈值向外撕裂瓦解，暴露内部冲天巨柱与深渊陨坑！
    // ═══════════════════════════════════════════════════════════════════════════════════
    if (mode == 1) {
        float turb = sampleAnnihilationFbm(dirFromCenter * 1.15 + vec3(0.0, prog * 0.85, 0.0), StTime * 1.45, seed);
        float fineRidge = stSafePow(1.0 - abs(turb * 2.0 - 1.0), 2.4);

        // DE explosion.fsh 式纬度压缩 + 随生命周期撕裂溶解（前期紧实吞噬，后期赤道沸腾外散）
        float dissolveThresh = smoothstep(0.36, 0.98, prog);
        float shellMetric = (1.0 - yLat * (0.42 + 0.85 * prog)) + (turb - 0.38) * 1.25;
        float aliveMask = smoothstep(dissolveThresh * 0.95 - 0.14, dissolveThresh * 0.95 + 0.18, shellMetric);
        if (aliveMask <= 0.004) {
            discard;
        }

        // 切地/切墙炽白熔融切割环
        float groundSeam = exp(-seamGap * 2.6) * (1.0 - smoothstep(0.65, 1.0, prog));
        float earlyBlaze = 1.0 - smoothstep(0.0, 0.34, prog);
        // 越靠近中心核心（ndv 大）越炽白；裂沟深处压暗建立极致核爆体积对比度
        float coreHeat = stSaturate(ndv * 0.72 + earlyBlaze * 0.62 + turb * 0.55 - yLat * 0.25);
        float darkGroove = smoothstep(0.18, 0.52, 1.0 - turb) * (1.0 - earlyBlaze * 0.75);
        float rimGlow = stSafePow(1.0 - ndv, 2.2) * (0.65 + 0.85 * fineRidge);
        // 撕裂前沿白热烧蚀边
        float tearEdge = smoothstep(dissolveThresh * 0.95 - 0.05, dissolveThresh * 0.95 + 0.08, shellMetric)
                       * (1.0 - smoothstep(dissolveThresh * 0.95 + 0.08, dissolveThresh * 0.95 + 0.28, shellMetric))
                       * smoothstep(0.28, 0.55, prog);

        if (WaveStyle.x < 0.5) {
            // Body 通道：极高遮挡度极夜蓝黑实心暗核，彻底把后方天空/地形切开吞噬（绝不发灰！）
            float bodyA = stSaturate(aliveMask * (0.72 + 0.26 * (1.0 - prog * 0.65) + darkGroove * 0.18) * alpha);
            if (bodyA <= 0.005) {
                discard;
            }
            vec3 bodyCol = mix(colAbyss, colSapphire * 0.28, stSaturate(coreHeat * 0.45 + groundSeam * 0.35));
            fragColor = vec4(bodyCol * bodyA, bodyA);
        } else {
            // HDR 通道：类普朗克冷宇宙非线性能量映射（深蓝沟 -> 冰青浪 -> 绝对炽白核）
            vec3 plasma = mix(colSapphire, colCyan, smoothstep(0.20, 0.68, coreHeat));
            plasma = mix(plasma, colWhite, stSafePow(smoothstep(0.45, 0.98, coreHeat), 1.4));
            plasma = mix(plasma, colGold, earlyBlaze * fineRidge * 0.16);

            float hdrPower = (1.65 + 4.8 * earlyBlaze + 2.8 * fineRidge + 3.2 * tearEdge) * (1.0 - darkGroove * 0.58);
            vec3 hdr = plasma * (hdrPower * aliveMask)
                     + mix(colCyan, colWhite, 0.65) * (rimGlow * 2.8 * aliveMask)
                     + mix(colCyan, colWhite, 0.78) * (groundSeam * (7.5 + 4.5 * earlyBlaze));
            hdr *= alpha * boost;
            if (dot(hdr, vec3(1.0)) <= 0.002) {
                discard;
            }
            fragColor = vec4(max(stSanitize(hdr), vec3(0.0)), 1.0);
        }
        return;
    }

    // ═══════════════════════════════════════════════════════════════════════════════════
    // Mode 2：超高速先导水平切割刃波（DE LeadingWave 精神升华 · 横扫地平线的空间抹除刀片）
    // ═══════════════════════════════════════════════════════════════════════════════════
    if (mode == 2) {
        float ang = stSafeAtan(dirFromCenter.z, dirFromCenter.x);
        vec3 sampleP = vec3(cos(ang) * 1.6, yLat * 0.6, sin(ang) * 1.6);
        float turb = sampleAnnihilationFbm(sampleP, StTime * 2.2, seed);
        float bladeSharp = stSafePow(1.0 - yLat, 1.35 + prog * 1.8);
        float streak = smoothstep(0.32, 0.92, turb + bladeSharp * 0.35);
        float frontRim = stSafePow(1.0 - ndv, 1.8) + stSafePow(1.0 - ndv, 4.5) * 1.4;
        float groundSeam = exp(-seamGap * 2.2) * (1.0 - prog * 0.65);

        if (WaveStyle.x < 0.5) {
            float bodyA = stSaturate((bladeSharp * 0.38 * streak + groundSeam * 0.42) * alpha);
            if (bodyA <= 0.004) {
                discard;
            }
            vec3 bodyCol = mix(colAbyss, colSapphire * 0.22, streak * 0.5 + groundSeam * 0.5);
            fragColor = vec4(bodyCol * bodyA, bodyA);
        } else {
            vec3 bladeCol = mix(colSapphire, colCyan, stSaturate(0.35 + 0.65 * streak));
            bladeCol = mix(bladeCol, colWhite, stSaturate(bladeSharp * 0.55 + frontRim * 0.32));
            vec3 hdr = bladeCol * ((bladeSharp * (1.8 + 2.6 * streak) + frontRim * 1.65) * (1.0 - prog * 0.45))
                     + mix(colCyan, colWhite, 0.80) * (groundSeam * 9.2);
            hdr *= alpha * boost;
            if (dot(hdr, vec3(1.0)) <= 0.002) {
                discard;
            }
            fragColor = vec4(max(stSanitize(hdr), vec3(0.0)), 1.0);
        }
        return;
    }

    // ═══════════════════════════════════════════════════════════════════════════════════
    // Mode 3：多层错峰毁灭沸腾波穹（DE BlastWave 5 层交错翻涌波墙 · 极致核爆层次与厚重感）
    // ═══════════════════════════════════════════════════════════════════════════════════
    if (mode == 3) {
        float turb = sampleAnnihilationFbm(dirFromCenter * 1.55 + vec3(0.0, -prog * 1.1, 0.0), StTime * 1.65, seed);
        float ridge = stSafePow(1.0 - abs(turb * 2.0 - 1.0), 2.2);

        // 忠实转化 DE explosion.fsh Type 1 赤道压缩带：赤道翻涌厚重、顶部随扩张逐渐被噪声撕裂消散
        float yBand = yLat * (3.4 - prog * 1.8);
        float waveField = (1.15 - yBand * 0.58) + (turb - 0.44) * 1.45;
        float waveMask = smoothstep(0.05 + prog * 0.42, 0.58 + prog * 0.38, waveField);
        if (waveMask <= 0.004) {
            discard;
        }

        float groundSeam = exp(-seamGap * 2.4) * (1.0 - smoothstep(0.60, 1.0, prog));
        float darkGroove = smoothstep(0.22, 0.60, 1.0 - turb);
        float crest = smoothstep(0.48, 0.92, turb + fresnel * 0.35);

        if (WaveStyle.x < 0.5) {
            // 每层波穹用暗靛烟沟托底，5 层叠加出极具压迫力的厚重宇宙核爆浪墙而非透明雾气！
            float bodyA = stSaturate(waveMask * (0.40 + 0.36 * darkGroove + fresnel * 0.24) * alpha);
            if (bodyA <= 0.004) {
                discard;
            }
            vec3 bodyCol = mix(colAbyss, colSapphire * 0.20, crest * 0.55);
            fragColor = vec4(bodyCol * bodyA, bodyA);
        } else {
            vec3 tint = mix(colSapphire, colCyan, stSaturate(crest * 0.85 + ridge * 0.35));
            tint = mix(tint, colWhite, stSafePow(crest, 2.2) * 0.82);
            vec3 hdr = tint * (waveMask * (1.25 + 2.85 * crest + 1.95 * ridge) * (1.0 - darkGroove * 0.45))
                     + mix(colCyan, colWhite, 0.55) * (fresnel * waveMask * 2.4)
                     + mix(colCyan, colWhite, 0.72) * (groundSeam * 6.8);
            hdr *= alpha * boost;
            if (dot(hdr, vec3(1.0)) <= 0.002) {
                discard;
            }
            fragColor = vec4(max(stSanitize(hdr), vec3(0.0)), 1.0);
        }
        return;
    }

    // ═══════════════════════════════════════════════════════════════════════════════════
    // Mode 4：苍白抹除压迫光雾穹壳（DE FOG_TYPE 精神升华 · 瞬间淹没天际的纯净冷白抹除压迫感）
    // ═══════════════════════════════════════════════════════════════════════════════════
    float softDepth = stSoftDepthFade(sceneDist, vFragDist, 2.2);
    float volumeProfile = (0.42 + 0.58 * stSafePow(1.0 - ndv, 1.25)) * softDepth;
    if (WaveStyle.x < 0.5) {
        // 轻微压住底层色彩饱和度，制造空间被强能白光“洗白抹除”的厚重雾障
        float bodyA = stSaturate(volumeProfile * 0.22 * alpha);
        if (bodyA <= 0.003) {
            discard;
        }
        fragColor = vec4(vec3(0.18, 0.32, 0.48) * bodyA, bodyA);
    } else {
        vec3 veilCol = mix(colCyan, colWhite, 0.74 + 0.22 * (1.0 - prog));
        vec3 hdr = veilCol * (volumeProfile * (1.45 + 1.15 * (1.0 - prog)) * alpha * boost);
        if (dot(hdr, vec3(1.0)) <= 0.002) {
            discard;
        }
        fragColor = vec4(max(stSanitize(hdr), vec3(0.0)), 1.0);
    }
}
