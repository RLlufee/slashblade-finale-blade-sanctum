#version 150

// 魔龙夜陨 Tooltip 3.0 立体石碑片元着色器（预乘 Alpha 输出）
// 职责：碎裂黑曜底片视差与三态裂纹实光重映射、凹龛四壁视差阴影、外框 5-tap 软投影、
//       精雕金属框 3x3 Sobel 实时浮雕法线、鼠标定向折棱高光、31 度跨碑掠光与绕框双弧符文流转

uniform sampler2D Sampler0; // 底片贴图 (512x688)
uniform sampler2D Sampler1; // 精雕金属外框贴图 (512x730 RGBA)

// x=boxX, y=boxY(顶边, Y 向下), z=boxW, w=boxH
uniform vec4 SteleBox;
// x=isMain(>0.5 主碑 / 否则副碑), y=alphaMul, z=layoutScale, w=timeSec
uniform vec4 SteleMeta;
// x=kGold(二态金缮), y=fPurple(三态终焉), z=transitionPulse, w=reserve
uniform vec4 FormBlend;
// x=lightX, y=lightY(向上为正), z=paraX(向右为正), w=paraY(向下为正)
uniform vec4 LightPara;
// x=shimmerOn(>0.5), y=shimmerSpeed, z=shimmerSpan, w=anchorTLX
uniform vec4 ShimmerCfg;
// x=anchorTLY(Y 向下), y=detailAlpha, z=bgReady(>0.5), w=frameReady(>0.5)
uniform vec4 ShimmerMeta;
// x=bgW, y=bgH, z=frameW, w=frameH
uniform vec4 TexDims;

in vec2 guiPos;
out vec4 fragColor;

// 精雕金属框 UV 配准（原母版 976x1392，顶条外沿 y=64，框体高 1296，底条外沿 y=1360）
vec2 toFrameUv(vec2 px) {
    float sc = max(SteleMeta.z, 0.20);
    float fw = SteleBox.z + 10.0 * sc;
    float fh = SteleBox.w * (1392.0 / 1296.0);
    float fx = SteleBox.x - 5.0 * sc;
    float fyTop = SteleBox.y - SteleBox.w * (64.0 / 1296.0);
    return vec2((px.x - fx) / max(fw, 1.0), (px.y - fyTop) / max(fh, 1.0));
}

vec4 sampleFrameTex(vec2 uv) {
    if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {
        return vec4(0.0);
    }
    return textureLod(Sampler1, uv, 0.0);
}

float frameHeight(vec4 s) {
    float l = dot(s.rgb, vec3(0.299, 0.587, 0.114));
    return s.a * (0.34 + 0.66 * l);
}

// 5-tap 精雕外框剪影软阴影（向右下偏移投影，Y 向下坐标系反偏移为负值）
float computeFrameShadow(vec2 px) {
    float sc = max(SteleMeta.z, 0.20);
    vec2 shOff = vec2(-3.2 * sc, -5.2 * sc);
    float stepPx = 2.4 * sc;
    float s = 0.0;
    s += sampleFrameTex(toFrameUv(px + shOff)).a * 0.36;
    s += sampleFrameTex(toFrameUv(px + shOff + vec2( stepPx, 0.0))).a * 0.16;
    s += sampleFrameTex(toFrameUv(px + shOff + vec2(-stepPx, 0.0))).a * 0.16;
    s += sampleFrameTex(toFrameUv(px + shOff + vec2(0.0,  stepPx))).a * 0.16;
    s += sampleFrameTex(toFrameUv(px + shOff + vec2(0.0, -stepPx))).a * 0.16;
    return clamp(s, 0.0, 1.0);
}

// 采样碎裂黑曜底片（深层视差 + 微浮雕法线 + 三态裂纹实光重映射）
vec3 samplePaintedObsidianBg(vec2 rel, vec3 lVec, vec3 halfVec) {
    float kGold = FormBlend.x;
    float fPurple = FormBlend.y;
    float pulse = FormBlend.z;
    float timeSec = SteleMeta.w;

    vec2 bgUv = (rel - 0.5) * 0.89 + 0.5 - vec2(LightPara.z * 0.045, LightPara.w * 0.036);
    bgUv = clamp(bgUv, vec2(0.004), vec2(0.996));

    vec3 raw = textureLod(Sampler0, bgUv, 0.0).rgb;
    vec2 stepUv = vec2(1.45) / max(TexDims.xy, vec2(64.0));
    vec3 rawR = textureLod(Sampler0, clamp(bgUv + vec2(stepUv.x, 0.0), vec2(0.004), vec2(0.996)), 0.0).rgb;
    vec3 rawD = textureLod(Sampler0, clamp(bgUv + vec2(0.0, stepUv.y), vec2(0.004), vec2(0.996)), 0.0).rgb;

    float lum = dot(raw, vec3(0.299, 0.587, 0.114));
    float lumR = dot(rawR, vec3(0.299, 0.587, 0.114));
    float lumD = dot(rawD, vec3(0.299, 0.587, 0.114));

    // Y 向下纹理：lumD - lum 为向下斜率，对应向上法线分量
    vec3 bgNorm = normalize(vec3((lum - lumR) * 2.2, (lumD - lum) * 2.2, 1.0));
    float bNdl = max(dot(bgNorm, lVec), 0.0);
    float bNdh = max(dot(bgNorm, halfVec), 0.0);

    float purpEnergy = max(0.0, (raw.r * 0.58 + raw.b * 0.72) - raw.g * 1.12);
    float crackMask = smoothstep(0.16, 0.56, lum + purpEnergy * 0.45);
    float hotCore = smoothstep(0.42, 0.85, lum);
    float flowPulse = 0.80 + 0.20 * sin(timeSec * 1.85 - (rel.x * 4.5 + (1.0 - rel.y) * 5.2) + lum * 4.0);

    // 一态：冷渊暗紫碎裂黑曜（不含暖金通道）
    vec3 colSealed = raw * (0.76 + 0.34 * bNdl) + raw * crackMask * (0.28 * flowPulse + pulse * 0.55);

    // 二态：高亮裂痕转为熔金金缮，保留深渊黑曜暗紫底韵
    vec3 darkBase = raw * vec3(0.84, 0.78, 0.86) * (0.78 + 0.34 * bNdl);
    vec3 goldCrack = mix(vec3(0.96, 0.48, 0.08), vec3(1.0, 0.90, 0.52), hotCore) * (lum * 1.55 + 0.12);
    vec3 colAwaken = mix(darkBase, goldCrack, clamp(crackMask * 0.92 + hotCore * 0.45, 0.0, 1.0))
                   + vec3(1.0, 0.78, 0.30) * hotCore * (0.34 * flowPulse + pulse * 0.65);

    // 三态：深黑曜高对比魔紫底韵，最尖锐裂芯点亮克制古金星芒
    vec3 deepPurp = pow(max(raw, vec3(0.0001)), vec3(1.08)) * vec3(1.06, 0.92, 1.16) * (0.78 + 0.34 * bNdl);
    vec3 colFinal = deepPurp + vec3(0.76, 0.28, 1.0) * crackMask * 0.26 * flowPulse
                  + vec3(1.0, 0.84, 0.44) * hotCore * (0.58 * flowPulse + pulse * 0.60);

    vec3 col = mix(mix(colSealed, colAwaken, kGold), colFinal, fPurple);
    vec3 specTint = mix(vec3(0.44, 0.28, 0.68), vec3(0.76, 0.56, 0.24), kGold);
    specTint = mix(specTint, vec3(0.56, 0.34, 0.78), fPurple);
    col += specTint * pow(max(bNdh, 0.0001), 22.0) * 0.16;
    return col;
}

// 精雕金属框实时 PBR 浮雕着色（3x3 Sobel 微法线 + 鼠标折棱高光 + 31 度跨碑掠光 + 双弧绕框符文）
vec3 shadeCarvedFrame(vec2 px, vec2 fUv, vec4 centerSample) {
    bool isMain = SteleMeta.x > 0.5;
    float sc = max(SteleMeta.z, 0.20);
    float timeSec = SteleMeta.w;
    float kGold = FormBlend.x;
    float fPurple = FormBlend.y;
    float pulse = FormBlend.z;

    vec3 raw = centerSample.rgb;
    float lum = dot(raw, vec3(0.299, 0.587, 0.114));

    // 分离四面古龙符文槽、高饱和紫晶宝石与雕花金属凸脊
    float maxC = max(raw.r, max(raw.g, raw.b));
    float minC = min(raw.r, min(raw.g, raw.b));
    float sat = (maxC - minC) / max(maxC, 0.001);
    float pDom = max(0.0, (raw.b - raw.g) * 0.90 + (raw.r - raw.g) * 0.50);

    float runeMask = smoothstep(0.13, 0.25, pDom) * smoothstep(0.20, 0.36, sat) * smoothstep(0.14, 0.34, maxC);
    float gemMask = smoothstep(0.28, 0.46, pDom) * smoothstep(0.45, 0.70, sat);
    float metalMask = clamp(1.0 - runeMask * 0.86, 0.0, 1.0);
    float ridgeMask = smoothstep(0.16, 0.56, lum) * metalMask;

    // 3x3 Sobel 浮雕法线（步长按 512x730 生产贴图等比折算以保留浮雕折面斜率）
    vec2 tx = vec2(1.42) / max(TexDims.zw, vec2(64.0));
    float hTL = frameHeight(sampleFrameTex(fUv + vec2(-tx.x, -tx.y)));
    float hT  = frameHeight(sampleFrameTex(fUv + vec2(  0.0, -tx.y)));
    float hTR = frameHeight(sampleFrameTex(fUv + vec2( tx.x, -tx.y)));
    float hL  = frameHeight(sampleFrameTex(fUv + vec2(-tx.x,   0.0)));
    float hR  = frameHeight(sampleFrameTex(fUv + vec2( tx.x,   0.0)));
    float hBL = frameHeight(sampleFrameTex(fUv + vec2(-tx.x,  tx.y)));
    float hB  = frameHeight(sampleFrameTex(fUv + vec2(  0.0,  tx.y)));
    float hBR = frameHeight(sampleFrameTex(fUv + vec2( tx.x,  tx.y)));

    float dx = (hTR + 2.0 * hR + hBR) - (hTL + 2.0 * hL + hBL);
    float dy = (hBL + 2.0 * hB + hBR) - (hTL + 2.0 * hT + hTR);
    vec3 norm = normalize(vec3(-dx * 2.5, dy * 2.5, 1.0));
    float edgeCrest = clamp(length(vec2(dx, dy)) * 2.1, 0.0, 1.0);

    // 随鼠标游动的定向金属受光 + 宽缎面/窄棱锋双重高光
    vec3 lVec = normalize(vec3(-0.36 + LightPara.x * 0.72, 0.54 + LightPara.y * 0.60, 0.76));
    vec3 halfVec = normalize(lVec + vec3(0.0, 0.0, 1.0));
    float ndl = max(dot(norm, lVec), 0.0);
    float ndh = max(dot(norm, halfVec), 0.0);
    float satinSpec = pow(max(ndh, 0.0001), 10.0);
    float sharpSpec = pow(max(ndh, 0.0001), 36.0);

    // 三态金属材质基色（一态冷暗钢 0% 金 / 二态旧古铜鎏金 / 三态黑曜深钢配古金锋棱）
    vec3 baseSealed = raw * vec3(0.84, 0.82, 0.94);
    vec3 baseAwaken = raw * vec3(1.04, 0.93, 0.74) + vec3(0.24, 0.14, 0.02) * ridgeMask;
    vec3 baseFinal = pow(max(raw, vec3(0.0001)), vec3(1.06)) * vec3(0.96, 0.90, 1.05);
    vec3 metalBase = mix(mix(baseSealed, baseAwaken, kGold), baseFinal, fPurple);

    vec3 specSatinCol = mix(mix(vec3(0.68, 0.56, 0.94), vec3(1.0, 0.78, 0.34), kGold), vec3(0.76, 0.54, 0.98), fPurple);
    vec3 specSharpCol = mix(mix(vec3(0.88, 0.78, 1.0), vec3(1.0, 0.92, 0.62), kGold), vec3(1.0, 0.84, 0.42), fPurple);

    vec3 col = metalBase * (0.58 + 0.68 * ndl)
             + specSatinCol * satinSpec * (0.18 + 0.36 * ridgeMask) * metalMask
             + specSharpCol * sharpSpec * (0.28 * ridgeMask + 0.52 * edgeCrest) * metalMask;

    // 31 度斜向金属掠光（归一化到 1x 基准坐标，与文字扫光角同源）
    float sweepWide = 0.0;
    float sweepRazor = 0.0;
    if (ShimmerCfg.x > 0.5) {
        float sxLoc = (px.x - ShimmerCfg.w) / sc;
        float syLoc = (px.y - ShimmerMeta.x) / sc;
        float diagCoord = sxLoc + syLoc * 0.60;
        float frameSpd = ShimmerCfg.y * 1.48;
        float frameSpan = max(ShimmerCfg.z, 200.0);
        float sCenter = mod(timeSec * frameSpd + 36.0, frameSpan) - 65.0;
        float distS = abs(diagCoord - sCenter);

        float wBand = 1.0 - smoothstep(0.0, 48.0, distS);
        sweepWide = wBand * wBand;
        float rBand = 1.0 - smoothstep(0.0, 13.0, distS);
        sweepRazor = rBand * rBand;

        vec3 shWideCol = mix(mix(vec3(0.76, 0.58, 1.0), vec3(1.0, 0.76, 0.26), kGold), vec3(0.74, 0.36, 1.0), fPurple);
        vec3 shCoreCol = mix(mix(vec3(0.95, 0.88, 1.0), vec3(1.0, 0.96, 0.78), kGold), vec3(1.0, 0.86, 0.44), fPurple);

        float sheenMask = (0.24 + 0.76 * ridgeMask) * (0.46 + 0.54 * ndl) * metalMask;
        float razorMask = (0.34 * ridgeMask + 0.66 * edgeCrest) * metalMask;
        col += shWideCol * sweepWide * sheenMask * 0.64
             + shCoreCol * sweepRazor * razorMask * 0.92;
    }

    // 绕框双弧古龙符文能量流转 + 四角/顶冠紫晶折射星芒
    float perim = (atan(fUv.y - 0.5, fUv.x - 0.5 + 0.0001) + 3.14159265) / 6.2831853;
    float flowSpd = mix(mix(0.12, 0.21, kGold), 0.27, fPurple);
    float phaseOff = isMain ? 0.0 : 0.5;
    float flowAng = (perim - timeSec * flowSpd + phaseOff) * 6.2831853;
    float arcWave = 0.5 + 0.5 * cos(flowAng * 2.0);
    float arcPeak = pow(max(arcWave, 0.0001), 2.8);
    float glyphFlicker = 0.84 + 0.16 * sin(perim * 44.0 - timeSec * 3.8);
    float runeEnergy = 0.30 + 0.82 * arcPeak * glyphFlicker + 0.74 * sweepWide + pulse * 1.15;

    vec3 rSealed = mix(vec3(0.66, 0.22, 1.0), vec3(0.90, 0.66, 1.0), arcPeak * 0.55);
    vec3 rAwaken = mix(vec3(0.96, 0.44, 0.08), vec3(1.0, 0.88, 0.44), clamp(arcPeak * 0.75 + sweepWide * 0.55, 0.0, 1.0));
    float goldCrest = smoothstep(0.62, 0.96, max(arcPeak, sweepRazor));
    vec3 rFinal = mix(vec3(0.76, 0.22, 1.0), vec3(1.0, 0.84, 0.40), goldCrest * 0.78);
    vec3 runeCol = mix(mix(rSealed, rAwaken, kGold), rFinal, fPurple);

    vec3 runeBase = mix(col, metalBase * vec3(1.12, 0.78, 0.42), kGold * runeMask * 0.65);
    col = mix(col, runeBase, runeMask);
    col += runeCol * runeMask * (0.28 + 0.72 * lum + 0.45 * gemMask) * runeEnergy * 0.86;

    vec3 gemSparkCol = mix(mix(vec3(0.92, 0.74, 1.0), vec3(1.0, 0.92, 0.60), kGold), vec3(1.0, 0.86, 0.48), fPurple);
    col += gemSparkCol * gemMask * (pow(max(ndh, 0.0001), 24.0) * 0.78 + sweepRazor * 0.95);

    // 顶冠中央棱晶微焦点内辉（主碑 0.50,0.052 / 副碑 0.50,0.048）
    vec2 crownUv = isMain ? vec2(0.50, 0.052) : vec2(0.50, 0.048);
    vec2 dCr = (fUv - crownUv) * vec2(1.0, 1.42);
    float crownDist = length(dCr);
    float crownGlow = 1.0 - smoothstep(0.0, isMain ? 0.030 : 0.022, crownDist);
    crownGlow = crownGlow * crownGlow;
    float crownBreath = 0.68 + 0.32 * sin(timeSec * 2.1 + (isMain ? 0.0 : 1.4));
    vec3 crownCol = mix(mix(vec3(0.78, 0.34, 1.0), vec3(1.0, 0.80, 0.34), kGold), vec3(0.98, 0.80, 0.42), fPurple);
    col += crownCol * crownGlow * (0.48 * crownBreath + 0.55 * sweepWide + pulse * 0.65) * (0.45 + 0.55 * runeMask);

    return col;
}

float chamberRectMask(vec2 px) {
    float sc = max(SteleMeta.z, 0.20);
    vec2 p = px - SteleBox.xy;
    float inset = 5.0 * sc;
    float feather = 1.0 * sc;
    float mx = smoothstep(inset - feather, inset + feather, p.x)
             * (1.0 - smoothstep(SteleBox.z - inset - feather, SteleBox.z - inset + feather, p.x));
    float my = smoothstep(inset - feather, inset + feather, p.y)
             * (1.0 - smoothstep(SteleBox.w - inset - feather, SteleBox.w - inset + feather, p.y));
    return mx * my;
}

float outerSoftShadow(vec2 px) {
    float sc = max(SteleMeta.z, 0.20);
    vec2 center = SteleBox.xy + SteleBox.zw * 0.5 + vec2(3.5 * sc, 5.5 * sc);
    vec2 halfSz = SteleBox.zw * 0.5 + vec2(2.0 * sc);
    vec2 q = abs(px - center) - halfSz;
    float dist = length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0);
    return 1.0 - smoothstep(-2.0 * sc, 15.0 * sc, dist);
}

vec3 shadeChamberOnly(vec2 px) {
    vec2 rel = clamp((px - SteleBox.xy) / max(SteleBox.zw, vec2(1.0)), vec2(0.0), vec2(1.0));
    vec3 lVec = normalize(vec3(-0.38 + LightPara.x * 0.65, 0.55 + LightPara.y * 0.55, 0.78));
    vec3 halfVec = normalize(lVec + vec3(0.0, 0.0, 1.0));
    vec3 col = (ShimmerMeta.z > 0.5)
        ? samplePaintedObsidianBg(rel, lVec, halfVec)
        : vec3(0.025, 0.018, 0.042);

    // 凹龛四壁视差阴影（rel.y=0 为顶边，rel.y=1 为底边）
    float wallL = 1.0 - smoothstep(0.04, 0.16 + max(0.0, LightPara.z) * 0.05, rel.x);
    float wallR = 1.0 - smoothstep(0.04, 0.16 + max(0.0, -LightPara.z) * 0.05, 1.0 - rel.x);
    float wallT = 1.0 - smoothstep(0.03, 0.14 + max(0.0, LightPara.w) * 0.05, rel.y);
    float wallB = 1.0 - smoothstep(0.03, 0.13 + max(0.0, -LightPara.w) * 0.04, 1.0 - rel.y);
    float recessShadow = clamp(max(max(wallL, wallR), max(wallT, wallB)), 0.0, 1.0);
    col *= (1.0 - recessShadow * 0.54);
    // 副碑全幅加一层轻微暗渊压底，防止亮星座连线与悬浮文字争抢对比度
    if (SteleMeta.x < 0.5) {
        col *= 0.80;
    }
    return col;
}

void main() {
    float alphaMul = clamp(SteleMeta.y, 0.0, 1.0);
    if (alphaMul <= 0.002) {
        discard;
    }
    bool isMain = SteleMeta.x > 0.5;
    vec2 px = guiPos;

    float chMask = chamberRectMask(px) * alphaMul;
    float shBox = outerSoftShadow(px) * (isMain ? 0.56 : 0.46) * alphaMul;

    vec2 fUv = toFrameUv(px);
    vec4 fRaw = (ShimmerMeta.w > 0.5) ? sampleFrameTex(fUv) : vec4(0.0);
    float fA = fRaw.a * alphaMul;
    float shFrm = (ShimmerMeta.w > 0.5) ? computeFrameShadow(px) * 0.52 * alphaMul : 0.0;

    vec3 chCol = vec3(0.0);
    if (chMask > 0.004) {
        chCol = shadeChamberOnly(px);
        chCol *= (1.0 - shFrm * 0.58);
    }
    float underA = max(chMask, max(shBox, shFrm));
    vec3 underPremul = chCol * chMask;

    vec3 frmCol = vec3(0.0);
    if (fA > 0.004) {
        frmCol = shadeCarvedFrame(px, fUv, fRaw);
    }
    vec3 outPremul = frmCol * fA + underPremul * (1.0 - fA);
    float outAlpha = fA + underA * (1.0 - fA);

    if (outAlpha <= 0.002) {
        discard;
    }
    vec3 straight = outPremul / max(outAlpha, 0.002);
    vec3 mapped = straight / (1.0 + straight * 0.14);
    fragColor = vec4(clamp(mapped, 0.0, 1.0) * outAlpha, outAlpha);
}
