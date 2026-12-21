#version 150

#moj_import <annihilationbladeex:st_common.glsl>

// =================================================================================================
// 湮灭之刃交互式黑洞碎镜 Tooltip终端 · 电影级零频闪三尺度光学后处理（RGBA16F）
//   - Mode 0：柔和膝部高能阈值提取（直接提取纯黑洞/外环辐射，绝不混入 MC 背包白底格子）
//   - Mode 1：9-tap 可分离宽半径高斯模糊（1/2 紧致核晕 + 1/4 中距泛光 + 1/8 宽柔大气 Halation）
//   - Mode 2：电影变形镜头水平星芒拉伸（Anamorphic Lens Flare）
//   - Mode 3：零频闪原生 sRGB + AgX 电影合成：
//       * Z1 背层（isFg=0）：原生 1:1 MC 背包绝不送进 AgX/降采样，仅施加随 masterAlpha² 平滑归零的解析引力折射
//                            与克制光学暗角，纯黑洞 + 三尺度 Bloom/Halation + 星芒经 AgX 与 C∞ 柔光无痕融合！
//       * Z3 前层（isFg=1）：配合 GL_ONE / GL_ONE_MINUS_SRC_ALPHA 物理预乘混合，实心遮挡精确覆盖、纯辉光零压暗叠字！
// =================================================================================================

uniform sampler2D Sampler0; // 主 HDR 输入 / 模糊源
uniform sampler2D Sampler1; // 1/4 中距高斯 Bloom
uniform sampler2D Sampler2; // 水平变形电影星芒
uniform sampler2D Sampler3; // 64x64 蓝噪声
uniform sampler2D Sampler4; // 原生 1:1 未降采样、未经 AgX 的 MC 原始屏幕快照 (screenCopy)
uniform sampler2D Sampler5; // 1/2 紧致核晕 (Tight Core Glow)
uniform sampler2D Sampler6; // 1/8 宽柔电影大气光雾 (Wide Atmospheric Halation)

uniform vec2 OutSize;       // 目标物理像素尺寸
uniform vec2 TexelSize;     // 1.0 / 源纹理尺寸
uniform vec4 PostMeta;      // x=mode(0..3), y=dirX, z=dirY, w=strength/threshold
uniform vec4 CompMeta;      // x=bloomGain, y=flareGain, z=isForeground(0/1), w=exposure
uniform vec4 FadeLensMeta;     // x=masterAlpha(0..1), y=lockExpand(0..1), z=panelOpacity(0..1), w=poemHushEnvelope(0..1)
uniform vec4 BhLensMeta;       // xy=全分辨率黑洞中心像素(GL Y-up), z=全分辨率视场基准缩放像素, w=closingBhOpacity(0..1)
uniform vec4 DismissVeilMeta;  // x=darkVeilAlpha(0..1), y=pinpointIntensity(0..1.45), z=bladeExtent(0..1), w=bladeSweepPos(-0.25..1.35)
uniform vec4 DismissStyleMeta; // x=goldEchoWeight(0..1), y=blueprintMix(0..1), z=guiScale, w=dismissActive(0/1)

in vec2 texCoord;
out vec4 fragColor;

vec3 agxToneMapTerminus(vec3 x) {
    x = max(x, vec3(0.0));
    const mat3 agxIn = mat3(
        0.842479062253094, 0.0423282422610123, 0.0423756549057051,
        0.0784335999999992, 0.878468636469772, 0.0784336,
        0.0792237451477643, 0.0791661274605434, 0.879142973793104
    );
    const mat3 agxOut = mat3(
        1.19687900512017, -0.0528968517574562, -0.0529716355144438,
        -0.0980208811401368, 1.15190312990417, -0.0980434501171241,
        -0.0990297440797205, -0.0989611768448433, 1.15107367264116
    );
    vec3 v = agxIn * x;
    v = clamp((log2(max(v, vec3(1.0e-5))) + 12.47393) / 16.5, 0.0, 1.0);
    vec3 v2 = v * v;
    vec3 v4 = v2 * v2;
    vec3 poly = 15.5 * v4 * v2 - 40.14 * v4 * v + 31.96 * v4 - 6.868 * v2 * v + 0.4298 * v2 + 0.1191 * v - 0.00232;
    vec3 mapped = stSaturate3(agxOut * poly);
    // 电影感 Punchy 微调：暗部紧实深邃、中调青紫通透、超高亮自然烧白
    float luma = dot(mapped, vec3(0.2126, 0.7152, 0.0722));
    float satBoost = mix(1.18, 1.0, smoothstep(0.62, 0.96, luma));
    return stSaturate3(mix(vec3(luma), mapped, satBoost));
}

vec3 linearToSrgb(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(1.0 / 2.2));
}

void main() {
    int mode = clamp(int(PostMeta.x + 0.5), 0, 3);

    if (mode == 0) {
        // 柔和膝部高能提取（纯黑洞/日蚀光环自然泛出柔光，远离黑洞处严格为 0，绝不混入 MC 亮格）
        vec3 c = max(textureLod(Sampler0, texCoord, 0.0).rgb, vec3(0.0));
        float lum = max(max(c.r, c.g), c.b);
        float thresh = max(PostMeta.w, 0.05);
        float knee = thresh * 0.65;
        float soft = clamp(lum - thresh + knee, 0.0, 2.0 * knee);
        soft = (soft * soft) / max(4.0 * knee, 1.0e-4);
        float contrib = max(soft, lum - thresh) / max(lum, 1.0e-4);
        // 温和上限钳位防止极亮点把宽 Bloom 炸成过曝大白块
        vec3 extracted = c * stSaturate(contrib);
        float ePeak = max(max(extracted.r, extracted.g), extracted.b);
        if (ePeak > 4.2) {
            extracted *= (4.2 / ePeak);
        }
        fragColor = vec4(stSanitize(extracted), 1.0);
        return;
    }

    if (mode == 1) {
        vec2 dir = PostMeta.yz * TexelSize * PostMeta.w;
        const float w0 = 0.227027;
        const float w1 = 0.1945946;
        const float w2 = 0.1216216;
        const float w3 = 0.054054;
        const float w4 = 0.016216;
        vec3 sum = textureLod(Sampler0, texCoord, 0.0).rgb * w0;
        sum += (textureLod(Sampler0, clamp(texCoord + dir * 1.0, vec2(0.001), vec2(0.999)), 0.0).rgb
              + textureLod(Sampler0, clamp(texCoord - dir * 1.0, vec2(0.001), vec2(0.999)), 0.0).rgb) * w1;
        sum += (textureLod(Sampler0, clamp(texCoord + dir * 2.0, vec2(0.001), vec2(0.999)), 0.0).rgb
              + textureLod(Sampler0, clamp(texCoord - dir * 2.0, vec2(0.001), vec2(0.999)), 0.0).rgb) * w2;
        sum += (textureLod(Sampler0, clamp(texCoord + dir * 3.0, vec2(0.001), vec2(0.999)), 0.0).rgb
              + textureLod(Sampler0, clamp(texCoord - dir * 3.0, vec2(0.001), vec2(0.999)), 0.0).rgb) * w3;
        sum += (textureLod(Sampler0, clamp(texCoord + dir * 4.0, vec2(0.001), vec2(0.999)), 0.0).rgb
              + textureLod(Sampler0, clamp(texCoord - dir * 4.0, vec2(0.001), vec2(0.999)), 0.0).rgb) * w4;
        fragColor = vec4(stSanitize(sum), 1.0);
        return;
    }

    if (mode == 2) {
        vec2 stepX = vec2(TexelSize.x * PostMeta.w, 0.0);
        vec3 sum = vec3(0.0);
        float wSum = 0.0;
        for (int i = -12; i <= 12; i++) {
            float fi = float(i);
            float wt = exp(-abs(fi) * 0.30);
            vec3 s = textureLod(Sampler0, clamp(texCoord + stepX * fi, vec2(0.001), vec2(0.999)), 0.0).rgb;
            sum += s * wt;
            wSum += wt;
        }
        // 保留原青/紫双色温星芒特征，仅轻微倾向冷空镜色温并克制水平横条，守护黑洞上下圆弧纯净度
        vec3 flare = (sum / max(wSum, 1.0e-4)) * vec3(0.68, 0.80, 1.00);
        fragColor = vec4(stSanitize(flare), 1.0);
        return;
    }

    // Mode 3：零频闪原生 sRGB + 三尺度电影级 Bloom/Halation + AgX 合成
    float masterAlpha = stSaturate(FadeLensMeta.x);
    float lockExpand  = stSaturate(FadeLensMeta.y);
    float panelOp     = stSaturate(FadeLensMeta.z);
    float poemHush    = stSaturate(FadeLensMeta.w);
    float isFg        = CompMeta.z;
    float exposure    = max(CompMeta.w, 0.1) * mix(1.0, 0.80, poemHush);
    float bhOpacity   = (DismissStyleMeta.w > 0.5) ? stSaturate(BhLensMeta.w) : 1.0;
    // 常规面板态下保留满血黑洞与清晰读字；进入纯享观星时光学柔光再丝滑抬升 18%，电影感拉满！
    float gazeGlowBoost = mix(1.18, 1.0, panelOp);
    float glowTier = mix(0.78, 1.0, lockExpand) * gazeGlowBoost * mix(1.0, 0.72, poemHush);

    vec4 base = textureLod(Sampler0, texCoord, 0.0);
    vec3 bloomTight = textureLod(Sampler5, texCoord, 0.0).rgb;
    vec3 bloomMid   = textureLod(Sampler1, texCoord, 0.0).rgb;
    vec3 bloomWide  = textureLod(Sampler6, texCoord, 0.0).rgb;

    if (isFg < 0.5) {
        // 1. 原生 1:1 未处理 MC 屏幕 + 视界外围解析史瓦西引力折射（masterAlpha² 归零，零抖动）
        vec2 pPx = texCoord * OutSize;
        vec2 bhRel = (pPx - BhLensMeta.xy) / max(BhLensMeta.z, 12.0);
        float screenR = length(bhRel);
        float innerSuppress = smoothstep(0.48, 0.96, screenR);
        float lensMag = (1.0 / (screenR * screenR + 0.55)) * innerSuppress * (1.0 - smoothstep(0.95, 2.45, screenR));
        vec2 lensDir = (screenR > 1.0e-4) ? (bhRel / screenR) : vec2(0.0);
        vec2 lensOff = -lensDir * (lensMag * 0.028 * masterAlpha * masterAlpha * (0.72 + 0.28 * lockExpand));
        vec3 mcSrgb = textureLod(Sampler4, clamp(texCoord + lensOff, vec2(0.001), vec2(0.999)), 0.0).rgb;

        // 严格守护事件视界漆黑圆心不被泛光洗灰：仅在紧贴日蚀环边缘允许极精致的光学内溢！
        float tightKeep = mix(0.24, 1.0, smoothstep(0.36, 0.56, screenR));
        float wideKeep  = mix(0.04, 1.0, smoothstep(0.42, 0.66, screenR));
        vec3 bloom = (bloomTight * (0.48 * tightKeep) + (bloomMid * 0.24 + bloomWide * 0.11) * wideKeep) * (CompMeta.x * glowTier);
        vec3 flare = textureLod(Sampler2, texCoord, 0.0).rgb * (CompMeta.y * glowTier * mix(0.20, 1.0, wideKeep));

        // 2. 光学暗角严格随 masterAlpha 归 1.0（吞噬「执此刃者」屏息期略加深静谧感）
        vec2 v = (texCoord - 0.5) * vec2(1.15, 1.05);
        float vigDepth = (mix(0.04, 0.14, lockExpand) + poemHush * 0.14) * masterAlpha;
        float vig = 1.0 - smoothstep(0.45, 1.15, length(v)) * vigDepth;
        mcSrgb *= vig;

        // 3. 分离实体黑洞 AgX 与外部微弱 Bloom/Halation 溢光（零硬边光斑、零背景发灰、严格零频闪！）
        float rawA = stSaturate(base.a) * bhOpacity;
        float coverA = rawA * masterAlpha;
        vec3 mcAttenuated = mcSrgb * (1.0 - coverA);

        vec3 glowHdr = (bloom + flare) * exposure * bhOpacity;
        vec3 coreHdr = (base.rgb * bhOpacity + glowHdr * rawA) * exposure * mix(1.0, vig, rawA);
        float corePeak = max(coreHdr.r, max(coreHdr.g, coreHdr.b));
        vec3 coreSrgb = linearToSrgb(agxToneMapTerminus(coreHdr)) * smoothstep(0.0004, 0.010, corePeak) * masterAlpha;

        vec3 spillHdr = glowHdr * (1.0 - rawA);
        vec3 spillSrgb = (spillHdr / (vec3(1.0) + spillHdr * 0.92)) * (0.76 * masterAlpha);

        vec3 composed = mcAttenuated + coreSrgb * (vec3(1.0) - mcAttenuated * 0.55);
        composed = composed + spillSrgb * (vec3(1.0) - composed * 0.68);

        // 4. E 键闭幕电影极夜暗幕 × 炽白奇点白核 × 极锐太刀细刃寒芒（零新增 FBO、全分辨率抗锯齿）
        if (DismissStyleMeta.w > 0.5) {
            float veilA = stSaturate(DismissVeilMeta.x);
            float pinInten = max(DismissVeilMeta.y, 0.0);
            float bladeExt = stSaturate(DismissVeilMeta.z);
            float sweepPos = DismissVeilMeta.w;
            float goldEcho = stSaturate(DismissStyleMeta.x);
            float inBp = stSaturate(DismissStyleMeta.y);
            float guiScale = max(DismissStyleMeta.z, 1.0);

            // 4a. 极夜黑丝绒暗幕（中心深邃纯粹、外缘柔和留影，白昼背包下亦保证落句与细刃极高反差）
            if (veilA > 0.001) {
                float radial = stSaturate(length(pPx - BhLensMeta.xy) / max(length(OutSize * 0.5), 1.0));
                float localVeil = stSaturate(veilA * mix(1.04, 0.88, radial * radial));
                vec3 nightVelvet = mix(vec3(0.004, 0.006, 0.014), vec3(0.002, 0.003, 0.005), inBp);
                composed = mix(composed, nightVelvet, localVeil);
            }

            vec2 dPx = pPx - BhLensMeta.xy;
            float rPx = length(dPx);
            vec3 bladeCold = mix(vec3(0.76, 0.94, 1.00), vec3(0.95, 0.97, 1.00), inBp);
            vec3 bladeGold = vec3(0.98, 0.82, 0.48);
            vec3 accentTint = mix(bladeCold, bladeGold, goldEcho * 0.62 * (1.0 - inBp));

            vec3 closingAdd = vec3(0.0);

            // 4b. 极锐太刀细刃寒芒（略带微弧刃脊、双端针尖收细、带随落句同步掠过的寒光扫锋）
            if (bladeExt > 0.002) {
                float baseHalfLen = min(OutSize.x * 0.34, max(BhLensMeta.z * 0.86, 132.0 * guiScale));
                float halfLen = max(8.0 * guiScale, baseHalfLen * bladeExt);
                float uBlade = dPx.x / halfLen;
                float absU = abs(uBlade);
                if (absU < 1.18) {
                    float tipEnv = smoothstep(1.04, 0.42, absU) * sqrt(max(1.0 - min(absU, 1.0) * min(absU, 1.0), 0.0));
                    // 极克制的太刀反曲微弧（中心微拱、两翼轻沉，赋予锋刃生命感而非死板水平线）
                    float normX = dPx.x / max(baseHalfLen, 1.0);
                    float katanaArcY = -normX * normX * (2.6 * guiScale);
                    float dBladeY = abs(dPx.y - katanaArcY);

                    float coreWidth = max(0.55, (0.64 * guiScale) * mix(0.28, 1.0, tipEnv));
                    float haloWidth = max(1.6, (3.2 * guiScale) * mix(0.35, 1.0, tipEnv));
                    float razorCore = exp(-(dBladeY * dBladeY) / (2.0 * coreWidth * coreWidth)) * tipEnv;
                    float razorHalo = exp(-dBladeY / haloWidth) * tipEnv;

                    // 1.55 -> 2.02s 随落句揭幕由左至右掠过细刃的寒芒高光锋点
                    float sweepU = mix(-0.96, 0.96, sweepPos);
                    float sweepActive = smoothstep(-0.22, 0.02, sweepPos) * (1.0 - smoothstep(1.02, 1.28, sweepPos));
                    float sweepSpot = exp(-pow((uBlade - sweepU) / 0.13, 2.0)) * sweepActive * tipEnv;
                    float sweepHalo = exp(-dBladeY / max(2.2, 6.2 * guiScale)) * sweepSpot;

                    // 细刃中心暗金余辉（本轮完成「执此刃者 → 无需胜利」补完后的宿命呼应）
                    float centerGold = exp(-absU * 2.4) * goldEcho * (1.0 - inBp);
                    vec3 razorCol = mix(vec3(0.95, 0.99, 1.00), vec3(1.00, 0.95, 0.84), centerGold * 0.55);
                    vec3 haloCol = mix(bladeCold, bladeGold, stSaturate(centerGold * 0.78 + sweepSpot * goldEcho * 0.55 * (1.0 - inBp)));

                    closingAdd += razorCol * (razorCore * (1.08 + sweepSpot * 0.75))
                                + haloCol * (razorHalo * 0.34 + sweepHalo * 0.42);
                }
            }

            // 4c. 中心极净炽白奇点白核（三尺度物理微晕 + 收尖十字衍射微芒）
            if (pinInten > 0.002) {
                float coreSigma = max(1.2, 1.65 * guiScale);
                float pinCore = exp(-(rPx * rPx) / (2.0 * coreSigma * coreSigma));
                float pinInner = exp(-rPx / max(4.5, 7.2 * guiScale));
                float pinWide = exp(-rPx / max(18.0, 28.0 * guiScale));

                float starH = exp(-abs(dPx.y) / max(0.75, 0.92 * guiScale)) * exp(-abs(dPx.x) / max(12.0, 22.0 * guiScale));
                float starV = exp(-abs(dPx.x) / max(0.70, 0.85 * guiScale)) * exp(-abs(dPx.y) / max(8.0, 14.0 * guiScale));

                closingAdd += vec3(1.00, 1.00, 1.00) * (pinCore * 1.18 + (starH * 0.52 + starV * 0.36) * pinInten) * pinInten
                            + accentTint * (pinInner * 0.46 + pinWide * 0.14) * pinInten;
            }

            // 柔和屏幕融合（保持高亮锐度而不硬裁色）
            vec3 closingTone = closingAdd / (vec3(1.0) + closingAdd * 0.45);
            composed = composed + closingTone * (vec3(1.0) - composed * 0.32);
        }

        float bn = textureLod(Sampler3, (texCoord * OutSize) / 64.0, 0.0).r - 0.5;
        composed = stSaturate3(composed + vec3(bn * (0.005 * masterAlpha)));
        fragColor = vec4(stSanitize(composed), 1.0);
    } else {
        // Z3 前景穿插层：物理预乘输出（ONE, ONE_MINUS_SRC_ALPHA）
        vec3 bloom = (bloomTight * 0.44 + bloomMid * 0.24 + bloomWide * 0.10) * (CompMeta.x * glowTier);
        vec3 flare = textureLod(Sampler2, texCoord, 0.0).rgb * (CompMeta.y * glowTier);
        vec3 coreHdr = base.rgb * exposure;
        float corePeak = max(coreHdr.r, max(coreHdr.g, coreHdr.b));
        vec3 coreSrgb = linearToSrgb(agxToneMapTerminus(coreHdr)) * smoothstep(0.0005, 0.015, corePeak);

        vec3 glowHdr = (bloom + flare * 0.60) * exposure;
        vec3 glowSrgb = (glowHdr / (vec3(1.0) + glowHdr * 0.85)) * 0.68;

        vec3 fgSrgb = (coreSrgb + glowSrgb * (vec3(1.0) - coreSrgb * 0.55)) * masterAlpha;
        float outAlpha = stSaturate(base.a * masterAlpha);
        fragColor = vec4(stSanitize(fgSrgb), outAlpha);
    }
}
