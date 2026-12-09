#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// 星穹电影管线 Step 10.0：纯净线性 HDR 电影终极合成 Pass
//   1. 彻底移除双重能量叠加与白昼 monotonicFloor 抬灰，采用纯正 Troy Sobotka AgX Punchy 电影色调映射；
//   2. 6 级物理双频 Bloom + 1/4 分辨率变形水平星芒 + 物理对称镜头眩光鬼影（Lens Ghosting）；
//   3. 10-tap 蓝噪声抖动径向缩放模糊 + 物理光学边缘色散 + 35mm 电影胶片微颗粒（Film Grain）；
//   4. 12fps 日式作画级多模式高反差冲击帧（Mode 1=黑蓝白墨线网点, Mode 2=黑金白热反相,
//      Mode 3=锯齿白炽刀锋斜斩裂, Mode 4=12fps 放射水墨拉丝速写冲云转场！）。
// =================================================================================================

uniform sampler2D Sampler0; // 线性 HDR 主电影画面（已含穿隙体积光）
uniform sampler2D Sampler1; // 6 级双频物理 Bloom（仅来自超高能 BrightEmit）
uniform sampler2D Sampler2; // 1/4 分辨率变形水平星芒（Anamorphic Streak）
uniform sampler2D Sampler3; // 64×64 Void-and-Cluster 蓝噪声

uniform vec2 OutSize;
uniform vec4 FrameMeta;     // x=frameIdx, y=timeSec, z=filmGrain(默认0.016), w=exposure(默认1.0)
uniform vec4 OpticsWeights; // x=bloomW, y=streakW, z=lensGhostW, w=vignetteW
uniform vec4 StreakTint;    // rgb=变形星芒染色, a=1.0
uniform vec4 PostParams;    // x=zoomBlur(0..0.6), y=aberration(0..0.6), z=desaturate(0..1), w=punchyContrast(0..0.3)
uniform vec2 Center;        // 径向效果/冲击中心 UV
uniform vec4 Flash;         // rgb=爆闪色, a=强度(0..1.5)
uniform vec4 ImpactMeta;    // x=冲击强度(0..1), y=模式(1..4), z=12fps拍次/进度, w=墨迹拉丝覆盖度(0..1)
uniform vec4 ImpactAccent;  // rgb=冲击强调色, a=水平撕裂偏移

in vec2 texCoord;
out vec4 fragColor;

// 纯正 AgX Punchy 电影级色调映射（输入纯净线性 HDR，输出 sRGB 显示空间 [0, 1]）
vec3 cinemaAgxPunchySrgb(vec3 hdrLin, float punch) {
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

    // 电影 Punchy Look：略压暗部守护深空黑曜黑位，同时微抬中段饱和度消除发灰
    float p = clamp(punch, 0.0, 0.35);
    vec3 lin = stSrgbToLinear(val);
    lin = pow(max(lin, vec3(0.0)), vec3(1.0 + p * 0.55));
    float l = stLuma(lin);
    lin = max(mix(vec3(l), lin, 1.0 + p * 0.65), vec3(0.0));
    return stLinearToSrgb(stSaturate3(lin));
}

// 物理光轴对称多环镜头鬼影眩光（从 Bloom 采样，零额外开销！）
vec3 sampleLensGhosts(vec2 uv, float strength) {
    if (strength <= 0.002) {
        return vec3(0.0);
    }
    vec2 mirrorUv = vec2(1.0) - uv;
    vec2 ghostVec = (vec2(0.5) - uv) * 0.42;
    vec3 acc = vec3(0.0);
    const float scales[4] = float[4](0.55, 1.15, 1.85, 2.55);
    const vec3 tints[4] = vec3[4](
        vec3(0.28, 0.72, 1.00),
        vec3(1.00, 0.78, 0.44),
        vec3(0.18, 0.88, 1.00),
        vec3(0.75, 0.88, 1.00)
    );
    for (int i = 0; i < 4; i++) {
        vec2 suv = mirrorUv + ghostVec * scales[i];
        if (suv.x > 0.01 && suv.x < 0.99 && suv.y > 0.01 && suv.y < 0.99) {
            float dCenter = length(suv - vec2(0.5));
            float w = pow(stSaturate(1.0 - dCenter * 1.45), 2.2);
            vec3 g = max(stSanitize(textureLod(Sampler1, suv, 0.0).rgb) - vec3(0.32), vec3(0.0));
            acc += g * tints[i] * w;
        }
    }
    // 边缘极淡色散镜头晕环
    float edgeR = length(uv - vec2(0.5));
    float dHalo = (edgeR - 0.44) / 0.065;
    float haloRing = exp(-(dHalo * dHalo));
    vec2 haloUv = clamp(vec2(0.5) - normalize(uv - vec2(0.5) + vec2(1.0e-5)) * 0.38, vec2(0.01), vec2(0.99));
    vec3 haloSample = max(stSanitize(textureLod(Sampler1, haloUv, 0.0).rgb) - vec3(0.45), vec3(0.0));
    acc += haloSample * vec3(0.32, 0.78, 1.00) * (haloRing * 0.35);
    return acc * (strength * 0.24);
}

// 采样主场景线性亮度（用于 12fps 动漫冲击帧 Sobel 勾边与局部自适应阈值）
float sampleScenePerceptual(vec2 uv) {
    vec2 suv = clamp(uv, vec2(0.001), vec2(0.999));
    vec3 c = max(stSanitize(textureLod(Sampler0, suv, 0.0).rgb), vec3(0.0));
    vec3 mapped = c / (1.0 + c);
    return stLuma(pow(mapped, vec3(1.0 / 2.2)));
}

// 12fps 日式手绘放射水墨拉丝速写（无缝周期极角采样，零 -X 接缝！）
vec3 evalInkSmear2D(vec2 screenP, float t12, float seedVal, vec3 accentCol, out float outGrain) {
    float r = length(screenP);
    float ang = stSafeAtan(screenP.y, screenP.x);
    ang += 0.032 * sin(r * 2.6 + t12 * 5.2);
    float along = r * 1.95 - t12 * 10.5;
    // 用无缝周期圆周谐波叠加替代非周期 ang*11，100% 根除 -X 轴接缝与极点黑线！
    vec2 dirU = vec2(cos(ang), sin(ang));
    float strokes = stFbm2(dirU * 4.6 + vec2(along * 0.22, seedVal * 17.0)) * 0.58
                  + stFbm2(dirU * 9.2 + vec2(-along * 0.30, seedVal * 9.0 + 11.3)) * 0.42;
    float blots   = stFbm2(dirU * 3.2 + vec2(along * 1.45, 41.3 + seedVal * 7.0));
    float fine    = stFbm2(dirU * 18.0 + vec2(along * 0.34, 19.7));
    outGrain      = stFbm2(dirU * 4.2 + vec2(along * 0.28, 5.1));

    float v = strokes + (blots - 0.48) * 0.54 + (fine - 0.48) * 0.36;
    v *= smoothstep(0.05, 0.28, r);

    vec3 paper   = vec3(0.96, 0.985, 1.00);
    vec3 wash    = mix(vec3(0.46, 0.84, 1.00), accentCol, 0.56);
    vec3 inkMid  = vec3(0.018, 0.068, 0.220);
    vec3 inkDeep = vec3(0.004, 0.008, 0.020);

    vec3 col = mix(paper, wash, smoothstep(0.22, 0.40, v) * 0.84);
    col = mix(col, inkMid, smoothstep(0.40, 0.58, v));
    col = mix(col, inkDeep, smoothstep(0.64, 0.84, v) * 0.94);

    // 贯穿中心的一道锐利白热×强调色破空光束刻痕（完全覆盖中心防止底图圆环透出）
    float coreGlow = exp(-r * r * 14.0);
    float spike = exp(-abs(screenP.y) * 85.0 - abs(screenP.x) * 2.0)
                + exp(-abs(screenP.x) * 95.0 - abs(screenP.y) * 3.0) * 0.52;
    col = mix(col, accentCol, stSaturate(spike * 1.05));
    col = mix(col, vec3(1.0), stSaturate(coreGlow * 1.65 + spike * 0.48));
    return col;
}

void main() {
    vec2 uv = texCoord;
    float aspect = OutSize.x / max(OutSize.y, 1.0);
    vec2 safeCenter = clamp(Center, vec2(0.05), vec2(0.95));
    vec2 fromCenter = uv - safeCenter;
    vec2 screenP = (uv - 0.5) * vec2(aspect, 1.0);
    vec4 bn = stBlueNoise(Sampler3, gl_FragCoord.xy, FrameMeta.x);

    // 1. 线性 HDR 主画面采样 + 10-tap 蓝噪声抖动径向缩放模糊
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

    // 2. 光学边缘非对称 RGB 色散（镜片边缘物理色差，中心保持刀锋锐利）
    float caAmt = clamp(PostParams.y, 0.0, 0.65);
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

    // 3. 物理双频 Bloom + 变形水平星芒 + 对称镜头鬼影（绝不重复叠加原图 BrightEmit！）
    float bloomW = max(OpticsWeights.x, 0.0);
    if (bloomW > 0.001) {
        vec4 bSample = stSanitize4(textureLod(Sampler1, uv, 0.0));
        hdrCol += max(bSample.rgb, vec3(0.0)) * (bloomW * 0.36);
        float dopplerHalo = max(bSample.a, 0.0);
        if (dopplerHalo > 1.0e-4) {
            vec3 dTint = mix(vec3(0.32, 0.86, 1.00), vec3(0.98, 0.99, 1.00), stSaturate(dopplerHalo * 0.25));
            hdrCol += dTint * (dopplerHalo * bloomW * 0.26);
        }
    }

    float streakW = max(OpticsWeights.y, 0.0);
    if (streakW > 0.001) {
        vec3 streak = max(stSanitize(textureLod(Sampler2, uv, 0.0).rgb), vec3(0.0));
        hdrCol += streak * StreakTint.rgb * (streakW * 0.44);
    }

    hdrCol += sampleLensGhosts(uv, OpticsWeights.z);

    // 4. 电影曝光与纯正 AgX Punchy 色调映射（彻底守住深空极夜黑位与宝石高饱和色度！）
    float exposure = clamp(FrameMeta.w, 0.25, 2.20);
    vec3 color = cinemaAgxPunchySrgb(hdrCol * exposure, PostParams.w);

    // 5. 克制去饱和与电影级光学暗角
    if (PostParams.z > 0.001) {
        float l = stLuma(color);
        color = mix(color, vec3(l) * vec3(0.92, 0.96, 1.02), stSaturate(PostParams.z));
    }
    float vigW = clamp(OpticsWeights.w, 0.0, 1.0);
    if (vigW > 0.001) {
        float rEdge = length(screenP * vec2(0.86, 1.0));
        float vMask = smoothstep(0.36, 1.24, rEdge);
        color *= (1.0 - vMask * vigW * 0.58);
    }

    // 6. 瞬态爆闪（软压顶，保留丝滑滚落）
    if (Flash.a > 0.001) {
        float radialD = length((uv - safeCenter) * vec2(aspect, 1.0));
        float core = exp(-radialD * radialD * 2.4);
        float fAmp = Flash.a * (0.55 + 0.65 * core);
        color = color + Flash.rgb * (fAmp * 0.62);
        color = mix(color, Flash.rgb, clamp((fAmp - 0.45) * 0.75, 0.0, 0.92));
    }

    // 7. 12fps 日式作画级高反差冲击帧 & 水墨拉丝速写（关键拍点燃爆表现力！）
    float impStrength = stSaturate(ImpactMeta.x);
    if (impStrength > 0.002) {
        int impMode = int(ImpactMeta.y + 0.5);
        float beat12 = floor(FrameMeta.y * 12.0);
        float t12 = beat12 / 12.0;
        vec3 accent = max(ImpactAccent.rgb, vec3(0.05));

        if (impMode == 4) {
            // Mode 4：12fps 放射水墨拉丝速写（冲破大气回场！）
            vec2 shake2s = (vec2(stHash11(t12 * 7.13), stHash11(t12 * 3.31)) - 0.5) * 0.016;
            float smearGrain;
            vec3 flatInk = evalInkSmear2D(screenP + shake2s, t12, 0.37, accent, smearGrain);
            float take = smoothstep(smearGrain - 0.12, smearGrain + 0.12, stSaturate(ImpactMeta.w) * 1.28 - 0.10);
            float centerSeal = exp(-dot(screenP, screenP) * 7.5) * stSaturate(ImpactMeta.w * 2.2);
            color = mix(color, flatInk, stSaturate(max(take, centerSeal) * impStrength));
        } else {
            // Mode 1/2/3：局部自适应阈值 + Sobel 手绘墨线 + 旋转漫画网点 + 刀锋斜斩裂
            float bandHash = stHash11(floor(uv.y * 16.0) + beat12 * 19.37);
            float tearX = (bandHash - 0.5) * 2.0 * ImpactAccent.a * step(0.66, bandHash);
            vec2 iUv = clamp(vec2(uv.x + tearX, uv.y), vec2(0.001), vec2(0.999));

            vec2 px = 1.5 / max(OutSize, vec2(1.0));
            float tl = sampleScenePerceptual(iUv + vec2(-px.x,  px.y));
            float tc = sampleScenePerceptual(iUv + vec2(  0.0,  px.y));
            float tr = sampleScenePerceptual(iUv + vec2( px.x,  px.y));
            float ml = sampleScenePerceptual(iUv + vec2(-px.x,   0.0));
            float mc = sampleScenePerceptual(iUv);
            float mr = sampleScenePerceptual(iUv + vec2( px.x,   0.0));
            float bl = sampleScenePerceptual(iUv + vec2(-px.x, -px.y));
            float bc = sampleScenePerceptual(iUv + vec2(  0.0, -px.y));
            float br = sampleScenePerceptual(iUv + vec2( px.x, -px.y));

            float gx = -tl - 2.0 * ml - bl + tr + 2.0 * mr + br;
            float gy = -tl - 2.0 * tc - tr + bl + 2.0 * bc + br;
            float inkEdge = smoothstep(0.14, 0.42, sqrt(gx * gx + gy * gy));

            // 8 方向大半径局部均值，保证爆闪高光期主体轮廓依然如刀刻般锐利！
            float localAvg = 0.0;
            for (int k = 0; k < 8; k++) {
                float a = float(k) * 0.78539816;
                localAvg += sampleScenePerceptual(iUv + vec2(cos(a) / aspect, sin(a)) * 0.042);
            }
            localAvg *= 0.125;

            // 暗底星点防噪门控：深空背景保持绝对纯粹墨黑，仅巨构主体与能量流炸出高反差漫画像素！
            float subjectGate = smoothstep(0.14, 0.26, mc);
            float twoTone = step(max(localAvg + 0.015, 0.17), mc) * subjectGate;
            float hotCore = step(max(localAvg + 0.18, 0.42), mc);
            float midZone = smoothstep(0.18, 0.36, stSaturate((mc - localAvg) * 4.8 + 0.5))
                          * (1.0 - smoothstep(0.64, 0.84, stSaturate((mc - localAvg) * 4.8 + 0.5)))
                          * subjectGate;

            // 45° 旋转抗锯齿漫画网点
            vec2 dotCoord = stRot2(0.78539816) * (gl_FragCoord.xy / 5.2);
            float toneVal = stSaturate((mc - localAvg) * 4.5 + 0.5);
            float dots = 1.0 - smoothstep(sqrt(stSaturate(1.0 - toneVal)) * 0.56 - 0.05,
                                          sqrt(stSaturate(1.0 - toneVal)) * 0.56 + 0.05,
                                          length(fract(dotCoord) - 0.5));

            vec3 deepInk = vec3(0.008, 0.010, 0.020);
            vec3 hotWhite = vec3(0.98, 0.99, 1.00);
            vec3 impCol;
            if (impMode == 3) {
                // Mode 3：锯齿白炽刀锋斜斩裂（每 12fps 变换斩击角度！）
                float slashAng = stHash11(beat12 * 5.71 + 3.0) * ST_PI;
                vec2 sNrm = vec2(cos(slashAng), sin(slashAng));
                vec2 rel = (uv - safeCenter) * vec2(aspect, 1.0);
                float alongS = dot(rel, vec2(-sNrm.y, sNrm.x));
                float sideS = dot(rel, sNrm) + (stNoise2(vec2(alongS * 34.0, beat12 * 1.9)) - 0.5) * 0.022;
                float sideBit = step(0.0, sideS);
                float litFlip = mix(twoTone, 1.0 - twoTone, sideBit);
                impCol = mix(deepInk, accent, litFlip);
                impCol = mix(impCol, sideBit > 0.5 ? deepInk : accent, inkEdge * litFlip);
                impCol = mix(impCol, hotWhite, stSaturate(exp(-abs(sideS) / 0.0042) * 1.65 + hotCore * 0.85));
            } else if (impMode == 2) {
                // Mode 2：极反相暗金/冷白反转（单帧负片冲击！）
                impCol = mix(accent, deepInk, twoTone);
                impCol = mix(impCol, mix(accent, deepInk, dots), midZone * 0.65);
                impCol = mix(impCol, hotWhite, hotCore * 0.92);
                impCol = mix(impCol, deepInk, inkEdge * 0.85);
            } else {
                // Mode 1：高反差墨黑 × 强调色 × 炽白核心 × 漫画网点与墨线
                impCol = mix(deepInk, accent, twoTone);
                impCol = mix(impCol, mix(deepInk, accent, dots), midZone * 0.72);
                impCol = mix(impCol, hotWhite, hotCore);
                impCol *= (1.0 - inkEdge * 0.88);
            }
            color = mix(color, impCol, impStrength);
        }
    }

    // 8. 极其克制的 35mm 电影胶片微颗粒（在暗中灰阶增添真实摄影底片微粒质感，消灭光滑塑料感！）
    float grainAmt = clamp(FrameMeta.z, 0.0, 0.045);
    if (grainAmt > 0.0005 && impStrength < 0.85) {
        float gNoise = (bn.b + bn.a - 1.0); // 三角分布零偏均质蓝噪胶片微粒
        float lumaCur = stLuma(color);
        float midMask = smoothstep(0.015, 0.14, lumaCur) * (1.0 - smoothstep(0.75, 0.98, lumaCur));
        color += vec3(gNoise * grainAmt * (0.28 + 0.72 * midMask));
    }

    vec3 finalSrgb = stDither8Blue(stSanitize(stSaturate3(color)), Sampler3, gl_FragCoord.xy, FrameMeta.x);
    fragColor = vec4(finalSrgb, 1.0);
}
