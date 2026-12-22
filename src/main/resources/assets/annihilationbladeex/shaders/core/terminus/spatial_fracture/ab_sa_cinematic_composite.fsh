#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:st_optics.glsl>
#moj_import <annihilationbladeex:ab_sa_common.glsl>

// =================================================================================================
// 湮灭之刃 SA 专属电影终极合成器（Stage C4 · 0% 暖金污染）
//   1. 纯正 Troy Sobotka AgX Punchy 色调映射，守住极夜黑位与冷靛高饱和宝石色；
//   2. 6 级物理双频 Bloom + 变形水平星芒（蓝图与 CRT 态自动纯白零色散）；
//   3. 100% 原画冷靛/铂银对称镜头鬼影（彻底剔除无尽星空合成器里的暖金色鬼影！）；
//   4. 4 模式 12fps 日式作画级高反差冲击帧（Mode 1=纯黑白墨线网点居合斜切,
//      Mode 2=冷靛×冰青×裂界洋红反挑负片, Mode 3=四拍递增角度锯齿破屏斩, Mode 4=冷靛水墨拉丝破镜回场）。
// =================================================================================================

uniform sampler2D Sampler0; // 线性 HDR 主电影画面
uniform sampler2D Sampler1; // 6 级物理双频 Bloom
uniform sampler2D Sampler2; // 1/4 分辨率变形水平星芒
uniform sampler2D Sampler3; // 64×64 蓝噪声

uniform vec2 OutSize;
uniform vec4 FrameMeta;     // x=frameIdx, y=timeSec, z=filmGrain, w=exposure
uniform vec4 OpticsWeights; // x=bloomW, y=streakW, z=lensGhostW, w=vignetteW
uniform vec4 StreakTint;    // rgb=星芒染色, a=monochromeFlag(0/1)
uniform vec4 PostParams;    // x=zoomBlur, y=aberration, z=desaturate, w=punchyContrast
uniform vec2 Center;        // 径向中心 UV
uniform vec4 Flash;         // rgb=爆闪色, a=强度
uniform vec4 ImpactMeta;    // x=冲击强度(0..1), y=模式(1..4), z=进度/拍号, w=水墨覆盖度(0..1)
uniform vec4 ImpactAccent;  // rgb=冲击强调色, a=水平故障撕裂偏移

in vec2 texCoord;
out vec4 fragColor;

vec3 abCinemaAgxPunchySrgb(vec3 hdrLin, float punch) {
    vec3 val = max(stSanitize(hdrLin), vec3(0.0));
    const mat3 agxMat = mat3(
        0.842479062253094,  0.0423282422610123, 0.0423756549057051,
        0.0784335999999992, 0.878468636469772,  0.0784336,
        0.0792237451477643, 0.0791661274605434, 0.879142973793104
    );
    const mat3 agxMatInv = mat3(
         1.19687900512017,   -0.0528968517574562, -0.0529716355144438,
        -0.0980208811401368,  1.15190312990417,   -0.0980434501171241,
        -0.0990297440797205, -0.0989611768448433,  1.15107367264116
    );
    const float minEv = -12.47393;
    const float maxEv =   4.026069;

    val = agxMat * val;
    val = clamp(log2(max(val, vec3(1.0e-6))), vec3(minEv), vec3(maxEv));
    val = (val - minEv) / (maxEv - minEv);
    val = stAgxContrastApprox(val);
    val = stSaturate3(agxMatInv * val);

    float p = clamp(punch, 0.0, 0.35);
    vec3 lin = stSrgbToLinear(val);
    lin = pow(max(lin, vec3(0.0)), vec3(1.0 + p * 0.55));
    float l = stLuma(lin);
    lin = max(mix(vec3(l), lin, 1.0 + p * 0.65), vec3(0.0));
    return stLinearToSrgb(stSaturate3(lin));
}

// 100% 冷靛/铂银对称镜头眩光鬼影（0% 暖金，蓝图单色态自动转为纯白）
vec3 sampleColdLensGhosts(vec2 uv, float strength, float monoFlag) {
    if (strength <= 0.002) {
        return vec3(0.0);
    }
    vec2 mirrorUv = vec2(1.0) - uv;
    vec2 ghostVec = (vec2(0.5) - uv) * 0.42;
    vec3 acc = vec3(0.0);
    const float scales[4] = float[4](0.55, 1.15, 1.85, 2.55);
    const vec3 coldTints[4] = vec3[4](
        vec3(0.22, 0.78, 1.00),
        vec3(0.54, 0.36, 1.00),
        vec3(0.18, 0.88, 1.00),
        vec3(0.76, 0.88, 1.00)
    );
    for (int i = 0; i < 4; i++) {
        vec2 suv = mirrorUv + ghostVec * scales[i];
        if (suv.x > 0.01 && suv.x < 0.99 && suv.y > 0.01 && suv.y < 0.99) {
            float dCenter = length(suv - vec2(0.5));
            float w = pow(stSaturate(1.0 - dCenter * 1.45), 2.2);
            vec3 g = max(stSanitize(textureLod(Sampler1, suv, 0.0).rgb) - vec3(0.35), vec3(0.0));
            vec3 tint = mix(coldTints[i], vec3(0.95, 0.97, 1.00), monoFlag);
            acc += g * tint * w;
        }
    }
    return acc * (strength * 0.22);
}

float samplePerceptual0(vec2 uv) {
    vec2 suv = clamp(uv, vec2(0.001), vec2(0.999));
    vec3 c = max(stSanitize(textureLod(Sampler0, suv, 0.0).rgb), vec3(0.0));
    vec3 mapped = c / (1.0 + c);
    return stLuma(pow(mapped, vec3(1.0 / 2.2)));
}

// 12fps 冷靛水墨拉丝速写破镜回场（无缝周期圆周采样）
vec3 evalColdInkReturn(vec2 screenP, float t12, vec3 accentCol, out float outGrain) {
    float r = length(screenP);
    float ang = stSafeAtan(screenP.y, screenP.x);
    vec2 dirU = vec2(cos(ang), sin(ang));
    float along = r * 2.1 - t12 * 11.0;
    float strokes = stFbm2(dirU * 4.8 + vec2(along * 0.24, 3.7)) * 0.60
                  + stFbm2(dirU * 9.6 + vec2(-along * 0.32, 11.9)) * 0.40;
    float fine = stFbm2(dirU * 19.0 + vec2(along * 0.35, 19.1));
    outGrain = stFbm2(dirU * 4.2 + vec2(along * 0.28, 5.1));

    float v = (strokes + (fine - 0.48) * 0.42) * smoothstep(0.04, 0.26, r);
    vec3 paper   = vec3(0.96, 0.985, 1.00);
    vec3 wash    = mix(vec3(0.24, 0.86, 1.00), accentCol, 0.55);
    vec3 inkMid  = vec3(0.015, 0.042, 0.180);
    vec3 inkDeep = vec3(0.004, 0.006, 0.018);

    vec3 col = mix(paper, wash, smoothstep(0.22, 0.42, v) * 0.84);
    col = mix(col, inkMid, smoothstep(0.42, 0.60, v));
    col = mix(col, inkDeep, smoothstep(0.64, 0.85, v) * 0.96);

    float coreGlow = exp(-r * r * 15.0);
    float spike = exp(-abs(screenP.y) * 90.0 - abs(screenP.x) * 2.2);
    col = mix(col, accentCol, stSaturate(spike));
    col = mix(col, vec3(1.0), stSaturate(coreGlow * 1.55 + spike * 0.52));
    return col;
}

void main() {
    vec2 uv = texCoord;
    float aspect = OutSize.x / max(OutSize.y, 1.0);
    vec2 safeCenter = clamp(Center, vec2(0.05), vec2(0.95));
    vec2 fromCenter = uv - safeCenter;
    vec2 screenP = (uv - 0.5) * vec2(aspect, 1.0);
    vec4 bn = stBlueNoise(Sampler3, gl_FragCoord.xy, FrameMeta.x);
    float monoFlag = clamp(StreakTint.a, 0.0, 1.0);

    // 1. 径向缩放模糊
    float zoomAmt = clamp(PostParams.x, 0.0, 0.65);
    vec3 hdrCol;
    if (zoomAmt > 0.002) {
        float jitter = (bn.r - 0.5) * 0.48;
        vec3 sum = vec3(0.0);
        float wSum = 0.0;
        for (int i = 0; i < 10; i++) {
            float k = clamp((float(i) + jitter) / 9.0, 0.0, 1.0);
            float w = 1.0 - k * 0.55;
            vec2 suv = clamp(uv - fromCenter * (zoomAmt * 0.115 * k), vec2(0.001), vec2(0.999));
            sum += max(stSanitize(textureLod(Sampler0, suv, 0.0).rgb), vec3(0.0)) * w;
            wSum += w;
        }
        hdrCol = sum / max(wSum, 1.0e-4);
    } else {
        hdrCol = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
    }

    // 2. 光学边缘色散（蓝图单色态强制归零，绝不引入一丝彩虹杂边！）
    float caAmt = clamp(PostParams.y, 0.0, 0.65) * (1.0 - monoFlag);
    if (caAmt > 0.002) {
        float r2 = dot(screenP, screenP);
        vec2 shift = fromCenter * (caAmt * 0.011 * (0.35 + 1.15 * r2));
        vec2 uvR = clamp(uv + shift * 1.12, vec2(0.001), vec2(0.999));
        vec2 uvB = clamp(uv - shift * 0.92, vec2(0.001), vec2(0.999));
        vec3 caCol = vec3(
            max(stSanitize(textureLod(Sampler0, uvR, 0.0).rgb).r, 0.0),
            hdrCol.g,
            max(stSanitize(textureLod(Sampler0, uvB, 0.0).rgb).b, 0.0)
        );
        hdrCol = mix(hdrCol, caCol, stSaturate(caAmt * 1.4));
    }

    // 3. 6 级物理双频 Bloom + 变形水平星芒 + 冷靛对称镜头鬼影
    float bloomW = max(OpticsWeights.x, 0.0);
    if (bloomW > 0.001) {
        vec4 bSample = stSanitize4(textureLod(Sampler1, uv, 0.0));
        vec3 bRgb = max(bSample.rgb, vec3(0.0));
        if (monoFlag > 0.5) {
            bRgb = vec3(stLuma(bRgb)) * vec3(0.96, 0.98, 1.00);
        }
        hdrCol += bRgb * (bloomW * 0.36);
    }

    float streakW = max(OpticsWeights.y, 0.0);
    if (streakW > 0.001) {
        vec3 streak = max(stSanitize(textureLod(Sampler2, uv, 0.0).rgb), vec3(0.0));
        vec3 sTint = mix(StreakTint.rgb, vec3(0.97, 0.985, 1.00), monoFlag);
        hdrCol += streak * sTint * (streakW * 0.46);
    }

    hdrCol += sampleColdLensGhosts(uv, OpticsWeights.z, monoFlag);

    // 4. AgX Punchy 电影色调映射
    float exposure = clamp(FrameMeta.w, 0.25, 2.20);
    vec3 color = abCinemaAgxPunchySrgb(hdrCol * exposure, PostParams.w);

    // 5. 去饱和与暗角
    if (PostParams.z > 0.001) {
        float l = stLuma(color);
        color = mix(color, vec3(l) * vec3(0.94, 0.97, 1.00), stSaturate(PostParams.z));
    }
    float vigW = clamp(OpticsWeights.w, 0.0, 1.0);
    if (vigW > 0.001) {
        float rEdge = length(screenP * vec2(0.86, 1.0));
        float vMask = smoothstep(0.38, 1.25, rEdge);
        color *= (1.0 - vMask * vigW * 0.56);
    }

    // 6. 瞬态爆闪（软压顶）
    if (Flash.a > 0.001) {
        float radialD = length((uv - safeCenter) * vec2(aspect, 1.0));
        float core = exp(-radialD * radialD * 2.5);
        float fAmp = Flash.a * (0.52 + 0.64 * core);
        color = color + Flash.rgb * (fAmp * 0.58);
        color = mix(color, Flash.rgb, clamp((fAmp - 0.48) * 0.72, 0.0, 0.90));
    }

    // 7. 12fps 日式手绘高反差居合冲击帧 & 冷靛水墨拉丝破镜回场
    float impStrength = stSaturate(ImpactMeta.x);
    if (impStrength > 0.002) {
        int impMode = int(ImpactMeta.y + 0.5);
        float beat12 = floor(FrameMeta.y * 12.0);
        float t12 = beat12 / 12.0;
        vec3 accent = max(ImpactAccent.rgb, vec3(0.05));

        if (impMode == 4) {
            vec2 shake2s = (vec2(stHash11(t12 * 7.13), stHash11(t12 * 3.31)) - 0.5) * 0.015;
            float smearGrain;
            vec3 flatInk = evalColdInkReturn(screenP + shake2s, t12, accent, smearGrain);
            float take = smoothstep(smearGrain - 0.12, smearGrain + 0.12, stSaturate(ImpactMeta.w) * 1.28 - 0.10);
            float centerSeal = exp(-dot(screenP, screenP) * 7.5) * stSaturate(ImpactMeta.w * 2.2);
            color = mix(color, flatInk, stSaturate(max(take, centerSeal) * impStrength));
        } else {
            // 零块状台阶错位：直接保真采样弯曲月牙刀弧与画面结构，彻底杜绝锯齿条纹激光感！
            vec2 iUv = clamp(uv, vec2(0.001), vec2(0.999));

            vec2 px = 1.4 / max(OutSize, vec2(1.0));
            float tl = samplePerceptual0(iUv + vec2(-px.x,  px.y));
            float tc = samplePerceptual0(iUv + vec2(  0.0,  px.y));
            float tr = samplePerceptual0(iUv + vec2( px.x,  px.y));
            float ml = samplePerceptual0(iUv + vec2(-px.x,   0.0));
            float mc = samplePerceptual0(iUv);
            float mr = samplePerceptual0(iUv + vec2( px.x,   0.0));
            float bl = samplePerceptual0(iUv + vec2(-px.x, -px.y));
            float bc = samplePerceptual0(iUv + vec2(  0.0, -px.y));
            float br = samplePerceptual0(iUv + vec2( px.x, -px.y));

            float gx = -tl - 2.0 * ml - bl + tr + 2.0 * mr + br;
            float gy = -tl - 2.0 * tc - tr + bl + 2.0 * bc + br;
            float inkEdge = smoothstep(0.14, 0.42, sqrt(gx * gx + gy * gy));

            float localAvg = 0.0;
            for (int k = 0; k < 8; k++) {
                float a = float(k) * 0.78539816;
                localAvg += samplePerceptual0(iUv + vec2(cos(a) / aspect, sin(a)) * 0.036);
            }
            localAvg *= 0.125;

            float subjectGate = smoothstep(0.08, 0.24, mc);
            float twoTone = step(max(localAvg + 0.015, 0.16), mc) * subjectGate;
            float hotCore = step(max(localAvg + 0.18, 0.42), mc);

            vec2 dotCoord = stRot2(0.78539816) * (gl_FragCoord.xy / 5.2);
            float toneVal = stSaturate((mc - localAvg) * 4.5 + 0.5);
            float dots = 1.0 - smoothstep(sqrt(stSaturate(1.0 - toneVal)) * 0.56 - 0.05,
                                          sqrt(stSaturate(1.0 - toneVal)) * 0.56 + 0.05,
                                          length(fract(dotCoord) - 0.5));

            vec3 deepInk = vec3(0.004, 0.006, 0.014);
            vec3 hotWhite = vec3(0.98, 0.99, 1.00);
            vec3 impCol;

            if (impMode == 3) {
                // Mode 3：ufotable 级克制黑白作画强化——完整保留弯曲月牙刀弧与冷靛层次，仅强化高反差白炽刃锋与四角锐利集中线！
                vec2 rel = (uv - safeCenter) * vec2(aspect, 1.0);
                float rRel = length(rel);
                float radAng = stSafeAtan(rel.y, rel.x);
                float cornerMask = smoothstep(0.38, 0.88, rRel);
                float gengaRays = smoothstep(0.86, 0.985, stNoise2(vec2(radAng * 56.0 + beat12 * 5.7, rRel * 3.0))) * cornerMask;

                vec3 punchCol = mix(deepInk, color * 1.18, smoothstep(0.03, 0.22, mc));
                impCol = mix(punchCol, mix(hotWhite, accent, 0.35), gengaRays * 0.58);
                impCol = mix(impCol, accent, inkEdge * 0.38 * subjectGate);
                impCol = mix(impCol, hotWhite, hotCore * 0.88);
            } else if (impMode == 2) {
                // Mode 2：冷靛×冰青高反差作画冲击帧
                impCol = mix(deepInk, mix(hotWhite, accent, 0.50), twoTone * 0.82);
                impCol = mix(impCol, accent * 0.72, inkEdge * 0.75);
                impCol = mix(impCol, hotWhite, hotCore * 0.94);
            } else {
                // Mode 1：纯黑白手绘墨线与旋转漫画网点
                impCol = mix(deepInk, hotWhite, twoTone * 0.88);
                impCol = mix(impCol, mix(deepInk, hotWhite, dots), subjectGate * 0.45);
                impCol = mix(impCol, hotWhite, hotCore);
                impCol *= (1.0 - inkEdge * 0.82);
            }
            color = mix(color, impCol, impStrength);
        }
    }

    // 8. 35mm 电影胶片微粒
    float grainAmt = clamp(FrameMeta.z, 0.0, 0.045);
    if (grainAmt > 0.0005 && impStrength < 0.85) {
        float gNoise = (bn.b + bn.a - 1.0);
        float lumaCur = stLuma(color);
        float midMask = smoothstep(0.015, 0.14, lumaCur) * (1.0 - smoothstep(0.75, 0.98, lumaCur));
        color += vec3(gNoise * grainAmt * (0.28 + 0.72 * midMask));
    }

    vec3 finalSrgb = stDither8Blue(stSanitize(stSaturate3(color)), Sampler3, gl_FragCoord.xy, FrameMeta.x);
    fragColor = vec4(finalSrgb, 1.0);
}
