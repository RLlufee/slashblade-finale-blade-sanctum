#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_tooltip_lib.glsl>

// =================================================================================================
// 湮灭之刃掌中终焉终端核心着色器：3D RK4 零测地线实时史瓦西黑洞 × 弯曲银河星空 × 360° 外环抱星渊环
//   - 输出线性 HDR（供 ab_tooltip_hdr_post 执行 RGBA16F 多级高斯 Bloom + 水平变形电影星芒 + AgX）
//   - PassMode = 0（Z1 背层）：无框超大包围史瓦西黑洞 + 精确 RK4 弯曲银河/恒星爱因斯坦星弧
//                   + 背后真实 MC 物品栏无缝引力透镜折射 + 360° 外环抱星渊裂隙环后半圈
//   - PassMode = 1（Z3 前景穿插层）：吸积盘前半弧 + 360° 外环抱星渊裂隙环前半圈大胆掠过面板前方
//   - 100% 忠于 model/annihilation_blade.png 刀身灵魂色板：
//     炽星银白 -> 空间冰青 -> 电光湛蓝 -> 皇家电光靛紫 -> 深渊暗紫 + 极克制洋红高能丝脊
// =================================================================================================

uniform sampler2D Sampler0; // screenCopy（背后真实 MC 物品栏截图，sRGB 输入转线性）
uniform sampler2D Sampler1; // disk_mhd_detail.png（电影级 MHD 磁流体拉丝细节）
uniform sampler2D Sampler2; // 64x64 蓝噪声
uniform sampler2D Sampler3; // milky_way_pano.jpg（高清球面银河全景）

uniform vec2 OutSize;       // 当前渲染目标物理像素尺寸（用于 HDR 缩放适配）
uniform vec4 BhCenterScale; // xy=黑洞圆心像素(GL Y-up), z=视场基准缩放像素, w=passMode(0=Z1背层,1=Z3前层)
uniform vec4 PanelRect;     // xy=透明文字板中心像素, zw=透明文字板半宽高像素
uniform vec4 OrbitCam;      // x=orbitYawRad(360°拖拽), y=orbitPitchRad(俯仰), z=camDist(滚轮缩放), w=rollRad(构图斜角)
uniform vec4 StateMeta;     // x=timeSec, y=blueprintMix(0..1), z=panelOpacity(0..1), w=ringAlphaScale(0..1)
uniform vec4 QualityMeta;   // x=maxSteps(68..128), y=masterAlpha(0..1), z=bpScanEdge(0..1), w=pinFlash(0..1)
uniform vec4 LawMeta;       // x=lawType(0..7), y=lawProg(0..1), z=lawInten(0..1), w=lawSeed
uniform vec4 LawOrigin;     // xy=触发原点像素(GL Y-up), zw=主方向

in vec2 texCoord;
out vec4 fragColor;

float hash13(vec3 p3) {
    p3 = fract(p3 * 0.1031);
    p3 += dot(p3, p3.zyx + 31.32);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 srgbToLinear(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

// 史瓦西精确零测地线加速度：d²r/dλ² = -1.5 * rs * h² / r^5 * r（h² = |r × v|² 为精确守恒量）
vec3 geodesicAccel(vec3 p, float h2, float rs) {
    float r2 = max(dot(p, p), 1.0e-5);
    float invR5 = inversesqrt(r2) / (r2 * r2);
    return (-1.5 * rs * h2 * invR5) * p;
}

// 浩瀚弯曲银河星空背景（深邃墨黑宇宙底 + 真实银道星云 + 3 层高锐度恒星，绕黑洞拉出惊艳爱因斯坦星弧）
vec3 evalLensedCosmosHdr(vec3 dir, float timeSec, float inBp) {
    vec3 d = normalize(dir);
    vec2 gxy = abRot2(0.62) * d.xy;
    vec3 gd = normalize(vec3(gxy.x, gxy.y, d.z));

    float phi = stSafeAtan(gd.z, gd.x);
    float theta = asin(clamp(gd.y, -1.0, 1.0));
    vec2 panoUv = vec2(fract(phi / ST_TAU + 0.28 + timeSec * 0.0018), stSaturate(theta / ST_PI + 0.5));

    vec3 rawMilky = srgbToLinear(textureLod(Sampler3, panoUv, 0.0).rgb);
    float mwLum = dot(rawMilky, vec3(0.2126, 0.7152, 0.0722));
    // 严格深邃极夜墨黑宇宙基底（#010208），仅银道主带显露幽蓝靛紫星云，拉开顶级 IMAX 明暗反差
    float mwBand = stSafePow(stSaturate((mwLum - 0.045) * 1.65), 2.35);
    float warmRatio = stSaturate(rawMilky.r / max(mwLum, 0.03) - 0.88);
    vec3 cosmos = vec3(0.0008, 0.0016, 0.0055)
                + mix(vec3(0.025, 0.11, 0.62), vec3(0.22, 0.055, 0.64), warmRatio) * (mwBand * 0.30)
                + vec3(0.14, 0.70, 1.00) * (stSafePow(mwBand, 2.3) * 0.24);

    // 3 层 3D 球面多色温针尖恒星场（经零测地线弯曲后在爱因斯坦环周边形成清晰双像与星弧）
    vec3 stars = vec3(0.0);
    for (int layer = 0; layer < 3; layer++) {
        float scale = (layer == 0) ? 64.0 : ((layer == 1) ? 132.0 : 240.0);
        vec3 p = gd * scale;
        vec3 cell = floor(p);
        vec3 f = fract(p) - 0.5;
        float rnd = hash13(cell + float(layer) * 43.1);
        float thresh = (layer == 0) ? 0.968 : ((layer == 1) ? 0.958 : 0.946);
        if (rnd > thresh) {
            vec3 jitter = vec3(
                hash13(cell + 11.3) - 0.5,
                hash13(cell + 27.9) - 0.5,
                hash13(cell + 53.1) - 0.5
            ) * 0.58;
            float dist = length(f - jitter);
            float sharp = (layer == 0) ? 16.0 : ((layer == 1) ? 20.0 : 24.0);
            float core = exp(-dist * sharp);
            float bright = stSafePow((rnd - thresh) / (1.0 - thresh), 1.45);
            float twinkle = 0.82 + 0.18 * sin(timeSec * (1.6 + rnd * 2.8) + rnd * 80.0);
            vec3 sCol = (fract(rnd * 17.3) > 0.70) ? vec3(0.42, 0.88, 1.00)
                      : ((fract(rnd * 9.1) > 0.35) ? vec3(0.95, 0.98, 1.00) : vec3(0.74, 0.50, 1.00));
            float gain = (layer == 0) ? 4.4 : ((layer == 1) ? 2.5 : 1.2);
            stars += sCol * (core * bright * twinkle * gain);
        }
    }

    vec3 outVoid = cosmos + stars;
    if (inBp > 0.002) {
        float lum = dot(outVoid, vec3(0.2126, 0.7152, 0.0722));
        float latLine = exp(-abs(fract(theta / ST_PI * 12.0) - 0.5) * 54.0);
        float lonLine = exp(-abs(fract(phi / ST_TAU * 24.0) - 0.5) * 54.0);
        vec3 bpSky = vec3(0.001, 0.0015, 0.0025)
                   + vec3(0.76, 0.85, 0.96) * ((latLine + lonLine) * 0.048)
                   + vec3(0.96, 0.99, 1.00) * (lum * 0.92);
        return mix(outVoid, bpSky, inBp);
    }
    return outVoid;
}

// 电影级 MHD 磁流体发光吸积盘（真实相对论多普勒增亮 + 引力红移 + 100% 忠于 annihilation_blade.png 主材质色板）
vec4 evalDiskLinearHdr(
    vec3 hitPos,
    vec3 rayDir,
    float rs,
    float rIn,
    float rOut,
    float timeSec,
    float inBp,
    int crossOrder,
    float energyPulse
) {
    float r = length(hitPos.xz);
    if (r < rIn * 0.94 || r > rOut) {
        return vec4(0.0);
    }

    float uNorm = stSaturate((r - rIn) / max(rOut - rIn, 0.01));
    float ang = stSafeAtan(hitPos.z, hitPos.x);

    // 双倍频对数螺旋开普勒差分旋转（无缝零接缝）
    float logR = log(max(r / rIn, 1.0)) * 2.45;
    float band0 = floor(logR);
    float band1 = band0 + 1.0;
    float bBlend = smoothstep(0.12, 0.88, fract(logR));

    float w0 = 0.64 * stSafePow(rIn / max(rIn * exp((band0 + 0.5) / 2.45), rIn), 1.5);
    float w1 = 0.64 * stSafePow(rIn / max(rIn * exp((band1 + 0.5) / 2.45), rIn), 1.5);
    float spiral = log(max(r / rIn, 1.0)) * 2.25;

    vec2 uv0 = vec2(fract((ang - timeSec * w0) / ST_TAU + spiral), fract(logR * 0.48 + band0 * 0.29));
    vec2 uv1 = vec2(fract((ang - timeSec * w1) / ST_TAU + spiral), fract(logR * 0.48 + band1 * 0.29));
    vec2 uvFine = vec2(fract((ang - timeSec * 0.28) / ST_TAU * 2.0 + spiral * 1.60), fract(logR * 1.25 + 0.19));

    vec4 m0 = textureLod(Sampler1, uv0, 0.0);
    vec4 m1 = textureLod(Sampler1, uv1, 0.0);
    vec4 mhd = mix(m0, m1, bBlend);
    vec4 mFine = textureLod(Sampler1, uvFine, 0.0);

    // 高反差暗尘带与亮丝纤维（彻底杜绝塑料平滑色块）
    float filaments = stSafePow(mhd.b * 0.62 + mFine.b * 0.46, 1.85);
    float hotKnots  = stSafePow(mhd.a * filaments, 1.15);
    float dustLanes = smoothstep(0.24, 0.86, mhd.g * 0.54 + mFine.r * 0.46);
    float fineRings = 0.30 + 0.70 * stSafePow(0.5 + 0.5 * sin(logR * 29.0 + mhd.r * 5.0 + mFine.g * 2.8), 1.35);

    float innerRamp = smoothstep(rIn * 0.94, rIn * 1.14, r);
    float iscoFlare = exp(-max(r - rIn * 1.04, 0.0) * 1.65) * (1.65 + energyPulse * 0.95);
    float outerFade = stSafePow(1.0 - uNorm, 1.78);
    float radialEnv = innerRamp * outerFade;

    float structure = (0.10 + 0.90 * dustLanes) * (0.28 + 0.72 * fineRings)
                    * (0.12 + 0.95 * filaments + 1.10 * hotKnots);

    // 相对论多普勒聚束增亮 + 引力红移
    float beta = clamp(sqrt(0.55 * rs / max(r - rs * 0.70, rs * 0.45)), 0.14, 0.68);
    vec3 velDir = normalize(vec3(-sin(ang), 0.0, cos(ang)));
    float cosTheta = dot(velDir, -normalize(rayDir));
    float gamma = inversesqrt(max(1.0 - beta * beta, 0.12));
    float doppler = clamp(1.0 / max(gamma * (1.0 - beta * cosTheta), 0.22), 0.32, 2.75);
    float gravRedshift = sqrt(max(1.0 - rs / max(r, rs * 1.06), 0.22));
    float gFactor = clamp(doppler * gravRedshift, 0.28, 2.65);
    float beaming = stSafePow(gFactor, 2.55);

    // 100% 刀身主材质高纯度线性色板
    vec3 cWhite  = vec3(0.95, 0.99, 1.00);
    vec3 cCyan   = vec3(0.03, 0.84, 1.00);
    vec3 cBlue   = vec3(0.015, 0.18, 0.98);
    vec3 cIndigo = vec3(0.24, 0.04, 0.96);
    vec3 cAbyss  = vec3(0.03, 0.005, 0.16);
    vec3 cMag    = vec3(0.92, 0.08, 0.72);

    float temp = stSaturate(stSafePow(1.0 - uNorm * 0.85, 1.25) * 0.76 + iscoFlare * 0.28 + hotKnots * 0.35);
    float blueW = smoothstep(0.84, 1.55, doppler);
    float redW  = smoothstep(1.06, 0.50, doppler);

    vec3 col = mix(cBlue, cCyan, stSaturate(temp * 0.68 + filaments * 0.48));
    col = mix(col, cWhite, smoothstep(1.38, 2.18, gFactor) * (0.42 + 0.58 * filaments) + iscoFlare * 0.22 * blueW);

    vec3 redCol = mix(cAbyss, cIndigo, stSaturate(temp * 0.62 + filaments * 0.68));
    float magRidge = smoothstep(0.55, 0.90, filaments) * redW * (0.45 + 0.55 * (1.0 - uNorm));
    redCol = mix(redCol, cMag, magRidge * 0.72);
    col = mix(col, redCol, redW * 0.88);

    float orderGain = (crossOrder == 0) ? 1.18 : ((crossOrder == 1) ? 0.96 : 1.55);
    float hdrEnergy = radialEnv * structure * beaming * (1.28 + iscoFlare * 1.48) * orderGain * (1.0 + energyPulse * 0.35);
    vec3 emitHdr = col * hdrEnergy;
    float opacity = stSaturate(radialEnv * (0.38 + 0.62 * structure) * 0.95);

    // 极简黑白蓝图降维态（100% 纯黑瓷白测绘等高线，0% 杂色）
    if (inBp > 0.002) {
        float ringIso = exp(-abs(fract(r * 1.75) - 0.5) * 38.0);
        float radTick = exp(-abs(fract(ang / ST_PI * 8.0) - 0.5) * 34.0) * 0.42;
        float fineIso = smoothstep(0.54, 0.92, filaments) * 0.48;
        float bpVal = stSaturate((ringIso * 0.96 + radTick + fineIso) * radialEnv);
        vec3 bpEmit = vec3(0.95, 0.98, 1.00) * bpVal * (1.58 + iscoFlare * 0.85) * orderGain;
        emitHdr = mix(emitHdr, bpEmit, inBp);
        opacity = mix(opacity, stSaturate(bpVal * 0.92), inBp);
    }

    return vec4(emitHdr, opacity);
}

// 360° 巨幅外环抱「深空星渊裂隙环」（锚定面板中心，左右拐点严格落在面板外部空气中，彻底框住面板！）
vec4 evalEmbracingCosmosRingHdr(vec2 pPx, vec4 panelRect, float timeSec, float orbitYaw, float orbitPitch, float inBp, int wantFront) {
    vec2 relPx = pPx - panelRect.xy;
    float panelDiag = length(panelRect.zw);
    if (panelDiag < 8.0) {
        return vec4(0.0);
    }

    float roll = 0.55 + sin(orbitYaw) * 0.14;
    vec2 q = abRot2(-roll) * relPx;

    float rx = panelDiag * 1.44;
    float ry = panelRect.w * (0.60 + 0.14 * abs(sin(orbitPitch)));

    vec2 en = vec2(q.x / max(rx, 1.0), q.y / max(ry, 1.0));
    float er = length(en);
    vec2 gradE = vec2(q.x / (rx * rx), q.y / (ry * ry));
    float distPx = abs(er - 1.0) / max(length(gradE), 1.0e-5);

    float frontFactor = smoothstep(0.06, -0.06, en.y);
    float layerMask = (wantFront == 1) ? frontFactor : (1.0 - frontFactor);
    if (layerMask <= 0.002) {
        return vec4(0.0);
    }

    // 随屏幕缩放按面板尺寸等比例自适应宽度，保证 1080p / 2K / 4K 观感一致
    float pxScale = clamp(panelDiag / 356.0, 0.55, 2.20);
    float halfWidthPx = mix(7.5, 13.0, stSaturate(-en.y * 0.5 + 0.5)) * pxScale;
    if (distPx > halfWidthPx * 4.0) {
        return vec4(0.0);
    }

    float ang = stSafeAtan(en.y, en.x);
    float core = 1.0 - smoothstep(halfWidthPx * 0.56, halfWidthPx * 1.02, distPx);
    float rimLine = exp(-abs(distPx - halfWidthPx * 0.88) / max(halfWidthPx * 0.14, 1.0));
    float outerHalo = exp(-(distPx * distPx) / max(halfWidthPx * halfWidthPx * 2.6, 4.0));

    vec2 rUv = vec2(fract(ang / ST_TAU * 5.0 - timeSec * 0.032), fract((er - 1.0) * 6.5 + 0.5));
    vec4 mhd = textureLod(Sampler1, rUv, 0.1);
    float nebula = smoothstep(0.22, 0.88, mhd.b * 0.72 + mhd.r * 0.30);

    vec2 cSmall = floor(rUv * vec2(280.0, 14.0));
    float rs1 = abHash12(cSmall);
    float star1 = 0.0;
    if (rs1 > 0.86) {
        vec2 sl = fract(rUv * vec2(280.0, 14.0)) - 0.5;
        star1 = exp(-length(sl) * 11.0) * (0.55 + 0.45 * sin(timeSec * 3.2 + rs1 * 70.0));
    }
    vec2 cBig = floor(rUv * vec2(74.0, 4.0));
    float rs2 = abHash12(cBig + 29.1);
    float star2 = 0.0;
    if (rs2 > 0.935) {
        vec2 sl = fract(rUv * vec2(74.0, 4.0)) - 0.5;
        star2 = exp(-length(sl) * 13.0) * 2.2
              + exp(-abs(sl.x) * 32.0) * exp(-abs(sl.y) * 5.0) * 1.1
              + exp(-abs(sl.y) * 32.0) * exp(-abs(sl.x) * 5.0) * 1.1;
    }

    vec3 starTint = (fract(rs1 * 13.7) > 0.78) ? vec3(0.95, 0.22, 0.84)
                  : ((fract(rs1 * 5.3) > 0.40) ? vec3(0.14, 0.92, 1.00) : vec3(0.98, 0.99, 1.00));
    vec3 bodyCol = vec3(0.002, 0.004, 0.015)
                 + mix(vec3(0.03, 0.22, 0.90), vec3(0.32, 0.06, 0.94), 0.5 + 0.5 * sin(ang * 3.0 + mhd.g * 2.8)) * (nebula * 0.28)
                 + starTint * (star1 * 2.6 + star2 * 2.4);

    float edgeSign = sign(er - 1.0);
    vec3 edgeCol = mix(vec3(0.08, 0.88, 1.00), vec3(0.90, 0.14, 0.80), smoothstep(-0.3, 0.7, sin(ang * 2.0 + edgeSign * 0.9)) * 0.44);
    vec3 hdrCol = bodyCol * core + edgeCol * (rimLine * 1.35 + outerHalo * 0.08);

    if (inBp > 0.002) {
        vec3 bpCol = vec3(0.002, 0.003, 0.004) * core + vec3(0.96, 0.99, 1.00) * (rimLine * 1.45 + star1 * 1.8 + star2 * 1.6);
        hdrCol = mix(hdrCol, bpCol, inBp);
    }

    float depthGain = mix(0.72, 1.0, frontFactor);
    float alpha = stSaturate((core * 0.92 + rimLine * 0.84 + outerHalo * 0.10) * layerMask * depthGain);
    return vec4(hdrCol, alpha);
}

void main() {
    float masterAlpha = stSaturate(QualityMeta.y);
    if (masterAlpha <= 0.002) {
        fragColor = vec4(0.0);
        return;
    }

    vec2 pPx = texCoord * OutSize;
    vec2 bhCenter = BhCenterScale.xy;
    float fovScalePx = max(BhCenterScale.z, 64.0);
    int passMode = int(BhCenterScale.w + 0.5);

    float orbitYaw   = OrbitCam.x;
    float orbitPitch = clamp(OrbitCam.y, -1.36, 1.36);
    float camDist    = clamp(OrbitCam.z, 6.2, 24.0);
    float rollRad    = OrbitCam.w;

    float timeSec      = StateMeta.x;
    float bpRaw        = stSaturate(StateMeta.y);
    float panelOpacity = stSaturate(StateMeta.z);
    float ringScale    = stSaturate(StateMeta.w);
    int maxSteps       = clamp(int(QualityMeta.x + 0.5), 56, 128);
    float bpScanEdge   = stSaturate(QualityMeta.z);
    float pinFlash     = stSaturate(QualityMeta.w);

    int lawType    = clamp(int(LawMeta.x + 0.5), 0, 7);
    float lawProg  = stSaturate(LawMeta.y);
    float lawInten = stSaturate(LawMeta.z);

    // 蓝图降维扫描波（支持右键 / Shift 手动切换以及虚无权域法则自动联动）
    float bpEffective = bpRaw;
    float scanEffective = bpScanEdge;
    if (lawInten > 0.005 && lawType == 7) {
        float env = sin(lawProg * ST_PI) * lawInten;
        bpEffective = max(bpEffective, env);
        scanEffective = max(scanEffective, smoothstep(0.0, 0.25, env) * (1.0 - smoothstep(0.75, 1.0, env)));
    }
    vec2 bpWave = abEvalBlueprintWave(texCoord.x, bpEffective, scanEffective, timeSec, texCoord.y);
    float inBp = bpWave.x;
    float scanLine = bpWave.y;

    // 实时法则直接作用于黑洞光线空间（断空斜斩错位 / 神威对数螺旋扭曲 / 引力超亮脉冲）
    vec2 workPx = pPx;
    float slashSeam = 0.0;
    float energyPulse = pinFlash * 0.45;
    if (lawInten > 0.005) {
        if (lawType == 2) {
            // 断空：沿斜斩线将整颗史瓦西黑洞与外环抱星渊环实时错位斩开！
            float splitEnv = smoothstep(0.14, 0.34, lawProg) * (1.0 - smoothstep(0.72, 0.94, lawProg)) * lawInten;
            vec2 slashN = normalize(vec2(-0.54, 0.84));
            vec2 slashT = vec2(slashN.y, -slashN.x);
            float sd = dot(workPx - bhCenter, slashN);
            workPx += slashT * (sign(sd) * (fovScalePx * 0.082) * splitEnv);
            slashSeam = exp(-abs(sd) / max(fovScalePx * 0.007, 1.8)) * splitEnv * 2.6;
            energyPulse += exp(-abs(lawProg - 0.76) * 20.0) * lawInten * 0.85;
        } else if (lawType == 3) {
            // 裂界·神威：引力涡旋对数绞拧弯曲黑洞光线
            float env = sin(lawProg * ST_PI) * lawInten;
            vec2 d = workPx - bhCenter;
            float rn = length(d) / fovScalePx;
            float angTwist = (1.15 * env) / (rn + 0.45);
            workPx = bhCenter + abRot2(angTwist) * d * mix(1.0, 0.86, env * exp(-rn * 0.85));
            energyPulse += env * 0.65;
        } else if (lawType == 1 || lawType == 4 || lawType == 5 || lawType == 6) {
            energyPulse += sin(lawProg * ST_PI) * lawInten * 0.75;
        }
    }

    vec2 pNorm = (workPx - bhCenter) / fovScalePx;
    float screenR = length(pNorm);

    // 360° 球面轨道相机（支持左键自由拖拽环绕 + 滚轮无级推拉缩放）
    float cp = cos(orbitPitch);
    float sp = sin(orbitPitch);
    float cy = cos(orbitYaw);
    float sy = sin(orbitYaw);
    vec3 camPos = vec3(camDist * cp * sy, camDist * sp, camDist * cp * cy);

    vec3 camFwd = normalize(-camPos);
    vec3 worldUp = vec3(0.0, 1.0, 0.0);
    vec3 camRight0 = normalize(cross(camFwd, worldUp));
    vec3 camUp0 = normalize(cross(camRight0, camFwd));
    vec3 camRight = camRight0 * cos(rollRad) + camUp0 * sin(rollRad);
    vec3 camUp    = -camRight0 * sin(rollRad) + camUp0 * cos(rollRad);

    vec3 rayDir = normalize(camFwd * 2.25 + camRight * pNorm.x + camUp * pNorm.y);

    const float RS    = 1.0;
    const float R_IN  = 1.95;
    const float R_OUT = 7.80;

    float jitter = textureLod(Sampler2, pPx / 64.0, 0.0).r;
    vec3 pos = camPos + rayDir * (jitter * 0.04);
    vec3 vel = rayDir;

    vec3 Lvec = cross(pos, vel);
    float h2 = dot(Lvec, Lvec);
    vec3 camDirNorm = normalize(camPos);

    vec3 accumBackHdr = vec3(0.0);
    float accumBackTrans = 1.0;
    vec3 accumFrontHdr = vec3(0.0);
    float accumFrontTrans = 1.0;

    bool hitHorizon = false;
    int diskCrossings = 0;
    bool splitFrontForPanel = (panelOpacity > 0.01);

    // 4 阶龙格-库塔（RK4）零测地线光线追踪主循环
    for (int i = 0; i < 128; i++) {
        if (i >= maxSteps) {
            break;
        }
        float r = length(pos);
        if (r <= RS * 1.012) {
            hitHorizon = true;
            break;
        }
        if (r > max(camDist * 1.85, 24.0) && dot(pos, vel) > 0.0) {
            break;
        }

        float stepSz = clamp((r - RS * 0.84) * 0.115, 0.022, 0.52);
        if (r < R_OUT * 1.08 && abs(pos.y) < 0.55) {
            stepSz = min(stepSz, max(0.026, abs(pos.y) * 0.32 + 0.022));
        }

        vec3 k1r = vel;
        vec3 k1v = geodesicAccel(pos, h2, RS);
        vec3 p2 = pos + 0.5 * stepSz * k1r;
        vec3 v2 = vel + 0.5 * stepSz * k1v;
        vec3 k2r = v2;
        vec3 k2v = geodesicAccel(p2, h2, RS);
        vec3 p3 = pos + 0.5 * stepSz * k2r;
        vec3 v3 = vel + 0.5 * stepSz * k2v;
        vec3 k3r = v3;
        vec3 k3v = geodesicAccel(p3, h2, RS);
        vec3 p4 = pos + stepSz * k3r;
        vec3 v4 = vel + stepSz * k3v;
        vec3 k4r = v4;
        vec3 k4v = geodesicAccel(p4, h2, RS);

        vec3 nextPos = pos + (stepSz / 6.0) * (k1r + 2.0 * k2r + 2.0 * k3r + k4r);
        vec3 nextVel = normalize(vel + (stepSz / 6.0) * (k1v + 2.0 * k2v + 2.0 * k3v + k4v));

        // 精确赤道面穿越求交（捕获 n=0 主盘、n=1 引力拱环、n=2 高阶弯曲环）
        if (pos.y * nextPos.y <= 0.0) {
            float frac = clamp(abs(pos.y) / max(abs(pos.y) + abs(nextPos.y), 1.0e-5), 0.0, 1.0);
            vec3 hitP = mix(pos, nextPos, frac);
            vec3 hitV = normalize(mix(vel, nextVel, frac));
            vec4 dHit = evalDiskLinearHdr(hitP, hitV, RS, R_IN, R_OUT, timeSec, inBp, diskCrossings, energyPulse);
            if (dHit.a > 0.002) {
                float alongCam = dot(hitP, camDirNorm);
                float frontW = (splitFrontForPanel && diskCrossings == 0)
                             ? smoothstep(-0.35, 1.15, alongCam)
                             : 0.0;
                float backW = 1.0 - frontW;

                if (frontW > 0.001) {
                    accumFrontHdr += accumFrontTrans * (dHit.rgb * frontW);
                    accumFrontTrans *= (1.0 - dHit.a * frontW * 0.90);
                }
                if (backW > 0.001) {
                    accumBackHdr += accumBackTrans * (dHit.rgb * backW);
                    accumBackTrans *= (1.0 - dHit.a * backW * 0.90);
                }
            }
            diskCrossings++;
        }

        // 3D 体积厚电晕气体层（支持任意 360° 俯仰拖拽零纸片感）
        float rCyl = length(pos.xz);
        if (rCyl > R_IN * 0.94 && rCyl < R_OUT * 0.90 && abs(pos.y) < 0.52) {
            float thick = mix(0.065, 0.22, stSaturate((rCyl - R_IN) / (R_OUT - R_IN)));
            float halo = exp(-(pos.y * pos.y) / max(thick * thick, 0.003))
                       * stSafePow(stSaturate(1.0 - (rCyl - R_IN) / (R_OUT - R_IN)), 1.8)
                       * smoothstep(R_IN * 0.94, R_IN * 1.32, rCyl);
            if (halo > 0.01) {
                float ang = stSafeAtan(pos.z, pos.x);
                vec3 vDir = normalize(vec3(-sin(ang), 0.0, cos(ang)));
                float doppHint = dot(vDir, -vel);
                vec3 coronaCol = mix(vec3(0.20, 0.03, 0.78), vec3(0.04, 0.68, 1.00), smoothstep(-0.6, 0.85, doppHint));
                if (inBp > 0.002) {
                    coronaCol = mix(coronaCol, vec3(0.85, 0.92, 1.00), inBp);
                }
                vec3 cEmit = coronaCol * (halo * stepSz * (0.12 + 0.16 * stSaturate(doppHint + 0.3)));
                float frontW = (splitFrontForPanel && diskCrossings == 0)
                             ? smoothstep(-0.25, 1.25, dot(pos, camDirNorm))
                             : 0.0;
                accumFrontHdr += accumFrontTrans * (cEmit * frontW);
                accumBackHdr  += accumBackTrans  * (cEmit * (1.0 - frontW));
            }
        }

        pos = nextPos;
        vel = nextVel;
        if (accumBackTrans < 0.015 && accumFrontTrans < 0.015) {
            break;
        }
    }

    // 基于史瓦西精确守恒临界碰撞参数 b_c = 3*sqrt(3)/2 * rs 的数学级零锯齿光子环高亮
    vec3 photonHdr = vec3(0.0);
    if (!hitHorizon) {
        float bParam = sqrt(max(h2, 0.0));
        const float B_CRIT = 2.59807621;
        float db = max(bParam - B_CRIT, 0.0);
        float razor = (exp(-db * 42.0) * 5.8 + exp(-db * 11.5) * 1.2) * (1.0 + energyPulse * 0.65);
        float sideBias = smoothstep(-0.6, 0.8, dot(normalize(pNorm + vec2(1.0e-4)), vec2(1.0, 0.0)));
        vec3 prCol = mix(vec3(0.26, 0.32, 1.00), vec3(0.68, 0.97, 1.00), sideBias * 0.80 + 0.20);
        if (inBp > 0.002) {
            prCol = mix(prCol, vec3(0.96, 0.99, 1.00), inBp);
        }
        photonHdr = prCol * (razor * accumBackTrans * accumFrontTrans);
    }

    // ===================== PassMode = 0：Z1 背层 HDR =====================
    if (passMode == 0) {
        vec3 lensedCosmosHdr = evalLensedCosmosHdr(vel, timeSec, inBp);

        // 背后真实 MC 物品栏画面沿零测地线弯曲折射（外围平滑衰减至 0，0 矩形边框！）
        vec3 bendVec = vel - rayDir;
        vec2 bendScreen = vec2(dot(bendVec, camRight), dot(bendVec, camUp));
        float lensFade = 1.0 - smoothstep(1.3, 3.6, screenR);
        vec2 lensedUv = texCoord + bendScreen * (0.12 * lensFade);
        vec3 bgMcRaw = srgbToLinear(textureLod(Sampler0, texCoord, 0.0).rgb);
        vec3 bgMcLensed = srgbToLinear(textureLod(Sampler0, clamp(lensedUv, vec2(0.001), vec2(0.999)), 0.0).rgb);

        // 黑洞强引力区自然过渡为深邃弯曲银河星空；拖拽隐板纯享观星时展开 100% 浩瀚深空银河！
        float cosmosHalo = exp(-max(screenR - 0.65, 0.0) * 0.68) * (1.0 - smoothstep(1.85, 3.35, screenR));
        float cosmosMix = stSaturate(mix(1.0, cosmosHalo * 0.96, panelOpacity));

        vec3 bgHdr = hitHorizon
            ? vec3(0.0)
            : mix(bgMcLensed, lensedCosmosHdr, cosmosMix);

        if (ringScale > 0.01 && !hitHorizon) {
            vec4 backRing = evalEmbracingCosmosRingHdr(workPx, PanelRect, timeSec, orbitYaw, orbitPitch, inBp, 0);
            float ra = backRing.a * ringScale;
            bgHdr = bgHdr * (1.0 - ra * 0.92) + backRing.rgb * ra;
        }

        float backOcc = stSaturate(1.0 - accumBackTrans);
        vec3 totalHdr = bgHdr * (1.0 - backOcc * 0.94) + accumBackHdr + photonHdr;

        // 断空斩裂切锋 + 蓝图扫描波白锋
        totalHdr += mix(vec3(0.24, 0.94, 1.00), vec3(0.98, 0.99, 1.00), inBp) * slashSeam;
        totalHdr += vec3(0.96, 0.99, 1.00) * (scanLine * 1.45);

        // 整体淡入淡出丝滑融合回原始屏幕
        vec3 finalHdr = mix(bgMcRaw, totalHdr, masterAlpha);
        fragColor = vec4(stSanitize(finalHdr), 1.0);
        return;
    }

    // ===================== PassMode = 1：Z3 前景穿插层 HDR =====================
    vec3 fgDiskHdr = accumFrontHdr;
    float fgDiskA = stSaturate((1.0 - accumFrontTrans) * 0.96);

    vec4 frontRing = (ringScale > 0.01)
        ? evalEmbracingCosmosRingHdr(workPx, PanelRect, timeSec, orbitYaw, orbitPitch, inBp, 1)
        : vec4(0.0);
    float ringA = frontRing.a * ringScale;

    vec3 fgHdr = mix(fgDiskHdr, frontRing.rgb, ringA * 0.90) + fgDiskHdr * (1.0 - ringA * 0.78) * 0.18;
    float fgAlpha = stSaturate(fgDiskA + ringA * (1.0 - fgDiskA * 0.65));

    // 智能护字柔化：面板可见时柔化内部暗底遮挡，保住炽亮流光与微星锋芒，确保文字如刀刻般清晰
    if (panelOpacity > 0.01) {
        vec2 relPanel = abs(pPx - PanelRect.xy) - PanelRect.zw;
        float dPanel = length(max(relPanel, vec2(0.0))) + min(max(relPanel.x, relPanel.y), 0.0);
        float insidePanel = (1.0 - smoothstep(-14.0, 10.0, dPanel)) * panelOpacity;
        float luma = dot(fgHdr, vec3(0.2126, 0.7152, 0.0722));
        float safeMul = mix(1.0, mix(0.28, 0.76, stSaturate(luma * 0.55)), insidePanel);
        fgAlpha *= safeMul;
        fgHdr *= mix(1.0, 0.84, insidePanel);
    }

    if (slashSeam > 0.01) {
        fgHdr += mix(vec3(0.28, 0.96, 1.00), vec3(0.98, 0.99, 1.00), inBp) * slashSeam;
        fgAlpha = max(fgAlpha, stSaturate(slashSeam * 0.55));
    }

    fragColor = vec4(stSanitize(fgHdr), stSaturate(fgAlpha * masterAlpha));
}
