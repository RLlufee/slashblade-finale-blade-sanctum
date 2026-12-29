#version 150

// 魔龙夜陨 Tooltip 3.0 立体石碑片元着色器（预乘 Alpha 输出）
// 职责：碎裂黑曜底片视差与三态裂纹实光重映射、凹龛四壁视差阴影、外框 5-tap 软投影、
//       框体外侧宽幅翻涌火舌魔焰气场、轮廓流动电弧勾边、精雕金属框 3x3 Sobel 浮雕法线、
//       鼠标定向折棱高光、31 度跨碑掠光与对称奔涌古龙符文能量槽

uniform sampler2D Sampler0; // 底片贴图 (512x688)
uniform sampler2D Sampler1; // 精雕金属外框贴图 (512x730 RGBA)

// x=boxX, y=boxY(顶边, Y 向下), z=boxW, w=boxH
uniform vec4 SteleBox;
// x=isMain(>0.5 主碑 / 否则副碑), y=alphaMul, z=layoutScale, w=timeSec
uniform vec4 SteleMeta;
// x=kGold(二态金缮), y=fPurple(三态终焉), z=transitionPulse, w=seamCode(>0.5 左内缝, <-0.5 右内缝)
uniform vec4 FormBlend;
// x=lightX, y=lightY(向上为正), z=paraX(向右为正), w=paraY(向下为正)
uniform vec4 LightPara;
// x=shimmerOn(>0.5), y=shimmerSpeed, z=shimmerSpan, w=anchorTLX
uniform vec4 ShimmerCfg;
// x=anchorTLY(Y 向下), y=passMode(<0.5 全绘 / 0.5..1.5 仅外扩魔焰与软影 / >=1.5 仅石碑实体与金属框), z=bgReady(>0.5), w=frameReady(>0.5)
uniform vec4 ShimmerMeta;
// x=bgW, y=bgH, z=frameW, w=frameH
uniform vec4 TexDims;

in vec2 guiPos;
out vec4 fragColor;

float fHash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
}

float fNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = fHash(i);
    float b = fHash(i + vec2(1.0, 0.0));
    float c = fHash(i + vec2(0.0, 1.0));
    float d = fHash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fFbm(vec2 p) {
    float v = 0.0;
    float amp = 0.54;
    for (int i = 0; i < 3; i++) {
        v += amp * fNoise(p);
        p = p * 2.12 + vec2(13.4, -7.8);
        amp *= 0.48;
    }
    return v;
}

vec3 sanitizeRgb(vec3 c) {
    return clamp(max(c, vec3(0.0)), vec3(0.0), vec3(5.5));
}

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
    return s.a * (0.30 + 0.70 * l);
}

// 当前像素相对石碑矩形的有向距离（碑内为负，框外为正）
float steleBoxSdf(vec2 px) {
    vec2 center = SteleBox.xy + SteleBox.zw * 0.5;
    vec2 halfSz = SteleBox.zw * 0.5;
    vec2 q = abs(px - center) - halfSz;
    return length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0);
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

// 计算框体外侧宽幅翻涌烈焰气场（仅向框外发散，不侵入碑内文字区，展开双碑时抑制中缝互叠）
vec4 computeOuterFrameFlame(vec2 px, float boxSdf, float frameA) {
    bool isMain = SteleMeta.x > 0.5;
    float sc = max(SteleMeta.z, 0.20);
    float timeSec = SteleMeta.w;
    float kGold = FormBlend.x;
    float fPurple = FormBlend.y;
    float pulse = FormBlend.z;
    float seamMode = FormBlend.w;

    float maxReach = (isMain ? 48.0 : 32.0) * sc;
    if (boxSdf < -4.0 * sc || boxSdf > maxReach || frameA > 0.96) {
        return vec4(0.0);
    }
    float outsideMask = smoothstep(-2.2 * sc, 2.0 * sc, boxSdf);
    if (outsideMask <= 0.002) {
        return vec4(0.0);
    }

    vec2 rel = (px - SteleBox.xy) / max(SteleBox.zw, vec2(1.0));
    float seamSuppress = 1.0;
    if (seamMode < -0.5) {
        seamSuppress = 1.0 - smoothstep(0.78, 1.02, rel.x) * 0.94;
    } else if (seamMode > 0.5) {
        seamSuppress = 1.0 - smoothstep(0.22, -0.02, rel.x) * 0.94;
    }

    // 沿外法向向外喷吐并叠加向上升腾的双阶火舌拉丝噪波
    vec2 center = SteleBox.xy + SteleBox.zw * 0.5;
    vec2 outDir = normalize(px - center + vec2(0.0001));
    vec2 locPx = (px - SteleBox.xy) / sc;
    vec2 swirlUv1 = locPx * vec2(0.068, 0.042) - outDir * (timeSec * 1.25) + vec2(0.0, timeSec * 2.15);
    vec2 swirlUv2 = locPx * vec2(0.155, 0.092) - outDir * (timeSec * 2.35) + vec2(sin(timeSec * 1.2) * 0.55, timeSec * 3.55);

    float n1 = fFbm(swirlUv1);
    float n2 = fFbm(swirlUv2 + vec2(n1 * 2.25, -n1 * 1.75));
    float wisp = pow(clamp(1.0 - abs(n2 * 2.0 - 1.0), 0.0, 1.0), 1.75);
    vec2 warpPx = (outDir * (-(n1 * 15.0 + 3.5)) + vec2((n1 - 0.5) * 16.0, (n2 - 0.25) * 16.0 + 5.5)) * sc * (isMain ? 1.0 : 0.72);

    float rNear = (isMain ? 4.8 : 3.4) * sc;
    float rMid  = (isMain ? 13.5 : 9.2) * sc;
    float rFar  = (isMain ? 25.0 : 16.5) * sc;

    vec2 pW1 = px + warpPx * 0.48;
    vec2 pW2 = px + warpPx * 1.05;

    float aNear = 0.25 * (
        sampleFrameTex(toFrameUv(pW1 + vec2( rNear, 0.0))).a +
        sampleFrameTex(toFrameUv(pW1 + vec2(-rNear, 0.0))).a +
        sampleFrameTex(toFrameUv(pW1 + vec2(0.0,  rNear))).a +
        sampleFrameTex(toFrameUv(pW1 + vec2(0.0, -rNear))).a
    );
    float aMid = 0.125 * (
        sampleFrameTex(toFrameUv(pW2 + vec2( rMid,  0.0))).a +
        sampleFrameTex(toFrameUv(pW2 + vec2(-rMid,  0.0))).a +
        sampleFrameTex(toFrameUv(pW2 + vec2( 0.0,  rMid))).a +
        sampleFrameTex(toFrameUv(pW2 + vec2( 0.0, -rMid))).a +
        sampleFrameTex(toFrameUv(pW2 + vec2( rMid * 0.72,  rMid * 0.72))).a +
        sampleFrameTex(toFrameUv(pW2 + vec2(-rMid * 0.72,  rMid * 0.72))).a +
        sampleFrameTex(toFrameUv(pW2 + vec2( rMid * 0.72, -rMid * 0.72))).a +
        sampleFrameTex(toFrameUv(pW2 + vec2(-rMid * 0.72, -rMid * 0.72))).a
    );
    float aFar = 0.25 * (
        sampleFrameTex(toFrameUv(pW2 + vec2( rFar,  0.0))).a +
        sampleFrameTex(toFrameUv(pW2 + vec2(-rFar,  0.0))).a +
        sampleFrameTex(toFrameUv(pW2 + vec2( 0.0,  rFar))).a +
        sampleFrameTex(toFrameUv(pW2 + vec2( 0.0, -rFar))).a
    );

    float coreHalo = smoothstep(0.08, 0.66, aNear);
    float midField = smoothstep(0.06, 0.58, aMid);
    float farField = smoothstep(0.06, 0.54, aFar);

    float cornerBoost = smoothstep(0.46, 0.94, max(abs(rel.x - 0.5) * 2.0, abs(rel.y - 0.5) * 2.0));
    float crownBoost = exp(-dot((rel - vec2(0.5, 0.0)) * vec2(2.4, 3.8), (rel - vec2(0.5, 0.0)) * vec2(2.4, 3.8)));
    float clawBoost  = exp(-dot((rel - vec2(0.5, 1.0)) * vec2(2.4, 3.8), (rel - vec2(0.5, 1.0)) * vec2(2.4, 3.8)));
    float wingRootL  = exp(-dot((rel - vec2(0.0, 0.35)) * vec2(4.6, 3.4), (rel - vec2(0.0, 0.35)) * vec2(4.6, 3.4)));
    float wingRootR  = exp(-dot((rel - vec2(1.0, 0.35)) * vec2(4.6, 3.4), (rel - vec2(1.0, 0.35)) * vec2(4.6, 3.4)));
    float anchorBoost = clamp(cornerBoost * 0.55 + (crownBoost + clawBoost) * 0.78 + (wingRootL + wingRootR) * 0.58, 0.0, 1.35);

    float badgeAvoid = 1.0;
    if (isMain) {
        float dBadge = length(px - (SteleBox.xy + vec2(5.0, 10.0) * sc)) / max(48.0 * sc, 1.0);
        badgeAvoid = smoothstep(0.52, 1.15, dBadge);
    }

    // 沿边有机起伏外径调制，消除平行矩形直边带
    float edgeWave = fFbm(locPx * vec2(0.032, 0.028) + vec2(-timeSec * 0.4, timeSec * 1.15));
    float localReach = maxReach * clamp(0.42 + 0.56 * edgeWave + 0.24 * anchorBoost, 0.36, 1.0);
    float outerFade = 1.0 - smoothstep(localReach * 0.28, localReach, boxSdf);

    float tongue = pow(clamp(n2 * 0.56 + wisp * 0.68, 0.0, 1.0), 1.82);
    float formScale = mix(mix(0.96, 1.08, kGold), 1.18, fPurple) * (isMain ? 1.0 : 0.64);
    float breath = 0.86 + 0.14 * sin(timeSec * 2.9 + (rel.x * 6.0 - rel.y * 5.2));

    float innerRimA = coreHalo * (0.28 + 0.72 * tongue) * (1.0 - frameA * 0.90);
    float outerPlumeA = (midField * 0.74 + farField * 0.62) * tongue * (0.64 + 0.58 * anchorBoost) * outerFade;
    float totalA = clamp((innerRimA * 0.78 + outerPlumeA * 0.96) * outsideMask * seamSuppress * formScale * breath * badgeAvoid * (1.0 + pulse * 0.45), 0.0, 0.90);
    if (totalA <= 0.003) {
        return vec4(0.0);
    }

    float hot = clamp(coreHalo * 0.62 + wisp * 0.52 + anchorBoost * 0.22 - boxSdf / max(localReach, 1.0) * 0.58, 0.0, 1.0);

    // 一态：暗紫/电紫魔焰（不含暖金）
    vec3 fCol1 = mix(vec3(0.24, 0.02, 0.64), vec3(0.76, 0.28, 1.00), hot);
    fCol1 += vec3(0.92, 0.74, 1.00) * smoothstep(0.74, 0.98, hot) * 0.42;

    // 二态：炽烈熔金赤焰（贴边琥珀橙金、外焰深赤橙，避免亮区偏柠檬黄）
    vec3 fCol2 = mix(vec3(0.58, 0.08, 0.01), vec3(0.98, 0.46, 0.03), hot);
    fCol2 += vec3(1.00, 0.72, 0.18) * smoothstep(0.70, 0.98, hot) * 0.36;

    // 三态：浓郁帝王深紫魔焰为主体，仅最尖锐的火舌丝缕亮脊点缀古金
    vec3 fCol3 = mix(vec3(0.30, 0.02, 0.74), vec3(0.84, 0.22, 1.00), hot);
    fCol3 += vec3(0.95, 0.62, 1.00) * smoothstep(0.68, 0.96, hot) * 0.26;
    float goldThread = smoothstep(0.74, 0.96, wisp * 0.68 + hot * 0.52) * smoothstep(0.32, 0.80, coreHalo + anchorBoost * 0.45);
    fCol3 = mix(fCol3, vec3(1.00, 0.78, 0.20), goldThread * 0.68);

    vec3 rgb = mix(mix(fCol1, fCol2, kGold), fCol3, fPurple) * (1.18 + pulse * 0.45);
    return vec4(sanitizeRgb(rgb) * totalA, totalA);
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

    vec3 bgNorm = normalize(vec3((lum - lumR) * 2.2, (lumD - lum) * 2.2, 1.0));
    float bNdl = max(dot(bgNorm, lVec), 0.0);
    float bNdh = max(dot(bgNorm, halfVec), 0.0);

    float purpEnergy = max(0.0, (raw.r * 0.58 + raw.b * 0.72) - raw.g * 1.12);
    float crackMask = smoothstep(0.16, 0.56, lum + purpEnergy * 0.45);
    float hotCore = smoothstep(0.42, 0.85, lum);
    float flowPulse = 0.80 + 0.20 * sin(timeSec * 1.85 - (rel.x * 4.5 + (1.0 - rel.y) * 5.2) + lum * 4.0);

    vec3 colSealed = raw * (0.76 + 0.34 * bNdl) + raw * crackMask * (0.28 * flowPulse + pulse * 0.55);

    vec3 darkBase = raw * vec3(0.84, 0.78, 0.86) * (0.78 + 0.34 * bNdl);
    vec3 goldCrack = mix(vec3(0.96, 0.48, 0.08), vec3(1.0, 0.90, 0.52), hotCore) * (lum * 1.55 + 0.12);
    vec3 colAwaken = mix(darkBase, goldCrack, clamp(crackMask * 0.92 + hotCore * 0.45, 0.0, 1.0))
                   + vec3(1.0, 0.78, 0.30) * hotCore * (0.34 * flowPulse + pulse * 0.65);

    vec3 deepPurp = pow(max(raw, vec3(0.0001)), vec3(1.08)) * vec3(1.06, 0.92, 1.16) * (0.78 + 0.34 * bNdl);
    vec3 colFinal = deepPurp + vec3(0.76, 0.28, 1.0) * crackMask * 0.26 * flowPulse
                  + vec3(1.0, 0.84, 0.44) * hotCore * (0.58 * flowPulse + pulse * 0.60);

    vec3 col = mix(mix(colSealed, colAwaken, kGold), colFinal, fPurple);
    vec3 specTint = mix(vec3(0.44, 0.28, 0.68), vec3(0.76, 0.56, 0.24), kGold);
    specTint = mix(specTint, vec3(0.56, 0.34, 0.78), fPurple);
    col += specTint * pow(max(bNdh, 0.0001), 22.0) * 0.16;
    return col;
}

// 精雕金属框实时 PBR 浮雕着色（3x3 Sobel 微法线 + 轮廓电弧勾边 + 双向奔涌符文槽 + 8 节点晶辉）
vec3 shadeCarvedFrame(vec2 px, vec2 fUv, vec4 centerSample, float boxSdf) {
    bool isMain = SteleMeta.x > 0.5;
    float sc = max(SteleMeta.z, 0.20);
    float timeSec = SteleMeta.w;
    float kGold = FormBlend.x;
    float fPurple = FormBlend.y;
    float pulse = FormBlend.z;

    vec3 raw = centerSample.rgb;
    float lum = dot(raw, vec3(0.299, 0.587, 0.114));

    float maxC = max(raw.r, max(raw.g, raw.b));
    float minC = min(raw.r, min(raw.g, raw.b));
    float sat = (maxC - minC) / max(maxC, 0.001);
    float pDom = max(0.0, (raw.b - raw.g) * 0.92 + (raw.r - raw.g) * 0.52);

    float runeMask = smoothstep(0.085, 0.225, pDom) * smoothstep(0.18, 0.34, sat) * smoothstep(0.10, 0.30, maxC);
    float gemMask = smoothstep(0.24, 0.42, pDom) * smoothstep(0.38, 0.64, sat);
    float metalMask = clamp(1.0 - runeMask * 0.80, 0.0, 1.0);
    float ridgeMask = smoothstep(0.15, 0.54, lum) * metalMask;
    float grooveDark = 1.0 - smoothstep(0.04, 0.22, lum);

    vec2 tx = vec2(1.42) / max(TexDims.zw, vec2(64.0));
    vec4 sTL = sampleFrameTex(fUv + vec2(-tx.x, -tx.y));
    vec4 sT  = sampleFrameTex(fUv + vec2(  0.0, -tx.y));
    vec4 sTR = sampleFrameTex(fUv + vec2( tx.x, -tx.y));
    vec4 sL  = sampleFrameTex(fUv + vec2(-tx.x,   0.0));
    vec4 sR  = sampleFrameTex(fUv + vec2( tx.x,   0.0));
    vec4 sBL = sampleFrameTex(fUv + vec2(-tx.x,  tx.y));
    vec4 sB  = sampleFrameTex(fUv + vec2(  0.0,  tx.y));
    vec4 sBR = sampleFrameTex(fUv + vec2( tx.x,  tx.y));

    float hTL = frameHeight(sTL);
    float hT  = frameHeight(sT);
    float hTR = frameHeight(sTR);
    float hL  = frameHeight(sL);
    float hR  = frameHeight(sR);
    float hBL = frameHeight(sBL);
    float hB  = frameHeight(sB);
    float hBR = frameHeight(sBR);

    float dx = (hTR + 2.0 * hR + hBR) - (hTL + 2.0 * hL + hBL);
    float dy = (hBL + 2.0 * hB + hBR) - (hTL + 2.0 * hT + hTR);
    vec3 norm = normalize(vec3(-dx * 3.2, dy * 3.2, 1.0));
    float edgeCrest = clamp(length(vec2(dx, dy)) * 2.55, 0.0, 1.0);

    float minA = min(min(min(sT.a, sB.a), min(sL.a, sR.a)), min(min(sTL.a, sTR.a), min(sBL.a, sBR.a)));
    vec2 tx2 = tx * 2.05;
    float minA2 = min(
        min(sampleFrameTex(fUv + vec2( tx2.x, 0.0)).a, sampleFrameTex(fUv + vec2(-tx2.x, 0.0)).a),
        min(sampleFrameTex(fUv + vec2(0.0,  tx2.y)).a, sampleFrameTex(fUv + vec2(0.0, -tx2.y)).a)
    );
    float rimThin = clamp((centerSample.a - minA) * 1.40, 0.0, 1.0);
    float rimMid  = clamp((centerSample.a - minA2) * 1.05, 0.0, 1.0);
    float isOuterEdge = smoothstep(-3.6 * sc, 1.4 * sc, boxSdf);
    float isInnerEdge = 1.0 - isOuterEdge;

    vec3 lVec = normalize(vec3(-0.36 + LightPara.x * 0.78, 0.54 + LightPara.y * 0.64, 0.72));
    vec3 halfVec = normalize(lVec + vec3(0.0, 0.0, 1.0));
    float ndl = max(dot(norm, lVec), 0.0);
    float ndh = max(dot(norm, halfVec), 0.0);
    float satinSpec = pow(max(ndh, 0.0001), 9.5);
    float sharpSpec = pow(max(ndh, 0.0001), 34.0);

    vec3 contrastRaw = pow(max(raw, vec3(0.0001)), vec3(1.22)) * 1.12;
    vec3 baseSealed = contrastRaw * vec3(0.80, 0.76, 0.96);
    vec3 baseAwaken = contrastRaw * vec3(1.08, 0.88, 0.62) + vec3(0.28, 0.15, 0.02) * ridgeMask;
    vec3 baseFinal  = contrastRaw * vec3(0.92, 0.82, 1.06) + vec3(0.24, 0.15, 0.02) * ridgeMask * edgeCrest;
    vec3 metalBase = mix(mix(baseSealed, baseAwaken, kGold), baseFinal, fPurple);

    vec3 specSatinCol = mix(mix(vec3(0.70, 0.44, 1.00), vec3(1.00, 0.74, 0.24), kGold), vec3(0.82, 0.42, 1.00), fPurple);
    vec3 specSharpCol = mix(mix(vec3(0.92, 0.80, 1.00), vec3(1.00, 0.92, 0.54), kGold), vec3(1.00, 0.80, 0.24), fPurple);

    vec3 col = metalBase * (0.46 + 0.76 * ndl) * (1.0 - grooveDark * 0.36)
             + specSatinCol * satinSpec * (0.22 + 0.40 * ridgeMask) * metalMask
             + specSharpCol * sharpSpec * (0.34 * ridgeMask + 0.64 * edgeCrest) * metalMask;

    float sweepWide = 0.0;
    float sweepRazor = 0.0;
    if (ShimmerCfg.x > 0.5) {
        float sxLoc = (px.x - ShimmerCfg.w) / sc;
        float syLoc = (px.y - ShimmerMeta.x) / sc;
        float diagCoord = sxLoc + syLoc * 0.60;
        float frameSpd = ShimmerCfg.y * 1.50;
        float frameSpan = max(ShimmerCfg.z, 200.0);
        float sCenter = mod(timeSec * frameSpd + 36.0, frameSpan) - 65.0;
        float distS = abs(diagCoord - sCenter);

        float wBand = 1.0 - smoothstep(0.0, 48.0, distS);
        sweepWide = wBand * wBand;
        float rBand = 1.0 - smoothstep(0.0, 12.0, distS);
        sweepRazor = rBand * rBand;

        vec3 shWideCol = mix(mix(vec3(0.72, 0.44, 1.00), vec3(1.00, 0.72, 0.18), kGold), vec3(0.76, 0.28, 1.00), fPurple);
        vec3 shCoreCol = mix(mix(vec3(0.92, 0.82, 1.00), vec3(1.00, 0.92, 0.62), kGold), vec3(1.00, 0.80, 0.24), fPurple);

        float sheenMask = (0.24 + 0.76 * ridgeMask) * (0.44 + 0.56 * ndl) * metalMask;
        float razorMask = (0.34 * ridgeMask + 0.66 * edgeCrest) * metalMask;
        col += shWideCol * sweepWide * sheenMask * 0.56
             + shCoreCol * sweepRazor * razorMask * 0.82;
    }

    float perim = (atan(fUv.y - 0.5, fUv.x - 0.5 + 0.0001) + 3.14159265) / 6.2831853;
    float flowSpd = mix(mix(0.18, 0.28, kGold), 0.34, fPurple);
    float phaseOff = isMain ? 0.0 : 0.45;
    float flowAng = (perim - timeSec * flowSpd + phaseOff) * 6.2831853;
    float arcWave = 0.5 + 0.5 * cos(flowAng * 2.0);
    float arcPeak = pow(max(arcWave, 0.0001), 2.4);

    float symPath = abs(fUv.x - 0.5) * 0.95 + fUv.y * 1.15;
    float dualSurge = pow(0.5 + 0.5 * sin(symPath * 10.5 - timeSec * (3.2 + kGold * 1.1 + fPurple * 1.4)), 2.6);
    float glyphFlicker = 0.82 + 0.18 * sin(perim * 56.0 - timeSec * 4.8);
    float runeEnergy = clamp(0.58 + 0.74 * arcPeak * glyphFlicker + 0.70 * dualSurge + 0.56 * sweepWide + pulse * 0.90, 0.0, 1.65);

    vec3 rSealed = mix(vec3(0.58, 0.16, 1.00), vec3(0.86, 0.56, 1.00), clamp(arcPeak * 0.55 + dualSurge * 0.45, 0.0, 1.0));
    vec3 rAwaken = mix(vec3(0.96, 0.40, 0.04), vec3(1.00, 0.86, 0.36), clamp(arcPeak * 0.65 + dualSurge * 0.50 + sweepWide * 0.35, 0.0, 1.0));
    float goldCrest = smoothstep(0.38, 0.84, max(max(arcPeak, dualSurge), sweepRazor));
    vec3 rFinal = mix(vec3(0.72, 0.16, 1.00), vec3(1.00, 0.76, 0.18), goldCrest * 0.90);
    vec3 runeCol = mix(mix(rSealed, rAwaken, kGold), rFinal, fPurple);

    vec3 runeBase = mix(col, metalBase * vec3(1.12, 0.74, 0.32), kGold * runeMask * 0.70);
    col = mix(col, runeBase, runeMask);
    col += runeCol * runeMask * (0.44 + 0.56 * lum + 0.45 * gemMask) * runeEnergy * (isMain ? 0.98 : 0.76);

    float arcNoise = fNoise(vec2(perim * 26.0 - timeSec * 2.9, fUv.y * 14.0 + timeSec * 1.6));
    float arcRazor = pow(clamp(1.0 - abs(arcNoise * 2.0 - 1.0), 0.0, 1.0), 3.0);
    float rimPulse = 0.60 + 0.44 * dualSurge + 0.62 * arcRazor + 0.36 * sweepWide + pulse * 0.62;
    float outerRimGain = (rimThin * 1.02 + rimMid * 0.40) * isOuterEdge * (isMain ? 1.0 : 0.68);
    float innerRimGain = rimThin * isInnerEdge * (0.24 + 0.18 * dualSurge) * (isMain ? 1.0 : 0.68);

    vec3 rimCol1 = mix(vec3(0.64, 0.22, 1.00), vec3(0.92, 0.78, 1.00), clamp(arcRazor * 0.75 + rimThin * 0.30, 0.0, 1.0));
    vec3 rimCol2 = mix(vec3(0.98, 0.48, 0.04), vec3(1.00, 0.90, 0.52), clamp(arcRazor * 0.75 + rimThin * 0.35, 0.0, 1.0));
    vec3 rimCol3 = mix(vec3(0.76, 0.18, 1.00), vec3(1.00, 0.76, 0.20), clamp(arcRazor * 0.62 + dualSurge * 0.54, 0.0, 1.0));
    vec3 rimRgb = mix(mix(rimCol1, rimCol2, kGold), rimCol3, fPurple);

    col += rimRgb * outerRimGain * rimPulse * 0.98;
    col += rimRgb * innerRimGain * 0.48;

    vec3 gemSparkCol = mix(mix(vec3(0.86, 0.62, 1.00), vec3(1.00, 0.88, 0.46), kGold), vec3(1.00, 0.78, 0.24), fPurple);
    col += gemSparkCol * gemMask * (0.30 + pow(max(ndh, 0.0001), 20.0) * 0.88 + sweepRazor * 0.90 + dualSurge * 0.42);

    vec2 crownUv = isMain ? vec2(0.500, 0.047) : vec2(0.500, 0.053);
    vec2 clawUv  = vec2(0.500, 0.968);
    float gCrown = exp(-dot((fUv - crownUv) * vec2(30.0, 42.0), (fUv - crownUv) * vec2(30.0, 42.0)));
    float gClaw  = exp(-dot((fUv - clawUv)  * vec2(34.0, 48.0), (fUv - clawUv)  * vec2(34.0, 48.0)));
    float gTL = exp(-dot((fUv - vec2(0.042, 0.066)) * vec2(38.0, 52.0), (fUv - vec2(0.042, 0.066)) * vec2(38.0, 52.0)));
    float gTR = exp(-dot((fUv - vec2(0.959, 0.067)) * vec2(38.0, 52.0), (fUv - vec2(0.959, 0.067)) * vec2(38.0, 52.0)));
    float gBL = exp(-dot((fUv - vec2(0.041, 0.959)) * vec2(38.0, 52.0), (fUv - vec2(0.041, 0.959)) * vec2(38.0, 52.0)));
    float gBR = exp(-dot((fUv - vec2(0.959, 0.960)) * vec2(38.0, 52.0), (fUv - vec2(0.959, 0.960)) * vec2(38.0, 52.0)));
    float gML = exp(-dot((fUv - vec2(0.036, 0.355)) * vec2(40.0, 48.0), (fUv - vec2(0.036, 0.355)) * vec2(40.0, 48.0)));
    float gMR = exp(-dot((fUv - vec2(0.965, 0.355)) * vec2(40.0, 48.0), (fUv - vec2(0.965, 0.355)) * vec2(40.0, 48.0)));

    float nodeSum = gCrown * 0.92 + gClaw * 0.72 + (gTL * (isMain ? 0.30 : 0.72) + gTR + gBL + gBR) * 0.72 + (gML + gMR) * 0.68;
    float nodeBreath = 0.72 + 0.28 * sin(timeSec * 2.5 + (isMain ? 0.0 : 1.4));
    vec3 nodeCol = mix(mix(vec3(0.76, 0.34, 1.00), vec3(1.00, 0.78, 0.24), kGold), vec3(1.00, 0.76, 0.20), fPurple);
    col += nodeCol * clamp(nodeSum, 0.0, 1.15) * (0.44 * nodeBreath + 0.42 * sweepWide + pulse * 0.55);

    return sanitizeRgb(col);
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

    float wallL = 1.0 - smoothstep(0.04, 0.16 + max(0.0, LightPara.z) * 0.05, rel.x);
    float wallR = 1.0 - smoothstep(0.04, 0.16 + max(0.0, -LightPara.z) * 0.05, 1.0 - rel.x);
    float wallT = 1.0 - smoothstep(0.03, 0.14 + max(0.0, LightPara.w) * 0.05, rel.y);
    float wallB = 1.0 - smoothstep(0.03, 0.13 + max(0.0, -LightPara.w) * 0.04, 1.0 - rel.y);
    float recessShadow = clamp(max(max(wallL, wallR), max(wallT, wallB)), 0.0, 1.0);
    col *= (1.0 - recessShadow * 0.54);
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
    float passMode = ShimmerMeta.y;
    vec2 px = guiPos;
    float boxSdf = steleBoxSdf(px);

    float chMask = chamberRectMask(px) * alphaMul;
    vec2 fUv = toFrameUv(px);
    vec4 fRaw = (ShimmerMeta.w > 0.5) ? sampleFrameTex(fUv) : vec4(0.0);
    float fA = fRaw.a * alphaMul;

    // 分层模式 1：仅输出框外翻涌魔焰与石碑外软投影（绘于双东方盘龙碑后段之前，避免外焰遮挡框外盘龙）
    if (passMode > 0.5 && passMode < 1.5) {
        float shBox = outerSoftShadow(px) * (isMain ? 0.56 : 0.46) * alphaMul;
        vec4 flamePremul = (ShimmerMeta.w > 0.5) ? (computeOuterFrameFlame(px, boxSdf, fRaw.a) * alphaMul) : vec4(0.0);
        // 碑内实体区域留给模式 2 渲染，此处避免往文字底板叠灰
        float inCut = 1.0 - smoothstep(0.35, 0.85, chMask);
        flamePremul *= inCut;
        float underA = shBox * inCut;
        vec3 outPremul = flamePremul.rgb;
        float outAlpha = flamePremul.a + underA * (1.0 - flamePremul.a);
        if (outAlpha <= 0.002) {
            discard;
        }
        vec3 straight = outPremul / max(outAlpha, 0.002);
        vec3 mapped = straight / (1.0 + straight * 0.18);
        fragColor = vec4(clamp(mapped, 0.0, 1.0) * outAlpha, outAlpha);
        return;
    }

    float shFrm = (ShimmerMeta.w > 0.5) ? computeFrameShadow(px) * 0.52 * alphaMul : 0.0;

    // 分层模式 2：仅输出石碑黑曜底片与精雕金属框本体（绘于双东方盘龙碑后段之后，构成真实实体遮挡边界）
    if (passMode >= 1.5) {
        vec3 chCol = vec3(0.0);
        if (chMask > 0.004) {
            chCol = shadeChamberOnly(px);
            chCol *= (1.0 - shFrm * 0.58);
        }
        vec3 underPremul = chCol * chMask;
        float underA = chMask;

        vec3 frmCol = vec3(0.0);
        if (fA > 0.004) {
            frmCol = shadeCarvedFrame(px, fUv, fRaw, boxSdf);
        }
        vec3 outPremul = frmCol * fA + underPremul * (1.0 - fA);
        float outAlpha = fA + underA * (1.0 - fA);
        if (outAlpha <= 0.002) {
            discard;
        }
        vec3 straight = outPremul / max(outAlpha, 0.002);
        vec3 mapped = straight / (1.0 + straight * 0.18);
        fragColor = vec4(clamp(mapped, 0.0, 1.0) * outAlpha, outAlpha);
        return;
    }

    // 默认模式 0：单次合成外焰、外影、底片与金属框（兼容独立调用）
    float shBox = outerSoftShadow(px) * (isMain ? 0.56 : 0.46) * alphaMul;
    vec4 flamePremul = (ShimmerMeta.w > 0.5) ? (computeOuterFrameFlame(px, boxSdf, fRaw.a) * alphaMul) : vec4(0.0);

    vec3 chCol = vec3(0.0);
    if (chMask > 0.004) {
        chCol = shadeChamberOnly(px);
        chCol *= (1.0 - shFrm * 0.58);
    }
    float shadowA = max(shBox, shFrm);
    float underA = max(chMask, shadowA);
    vec3 underPremul = chCol * chMask;

    vec3 flameOverUnderRgb = flamePremul.rgb + underPremul * (1.0 - flamePremul.a);
    float flameOverUnderA = flamePremul.a + underA * (1.0 - flamePremul.a);
    vec3 basePremul = mix(flameOverUnderRgb, underPremul, smoothstep(0.35, 0.85, chMask));
    float baseA = mix(flameOverUnderA, underA, smoothstep(0.35, 0.85, chMask));

    vec3 frmCol = vec3(0.0);
    if (fA > 0.004) {
        frmCol = shadeCarvedFrame(px, fUv, fRaw, boxSdf);
    }
    vec3 outPremul = frmCol * fA + basePremul * (1.0 - fA);
    float outAlpha = fA + baseA * (1.0 - fA);

    if (outAlpha <= 0.002) {
        discard;
    }
    vec3 straight = outPremul / max(outAlpha, 0.002);
    vec3 mapped = straight / (1.0 + straight * 0.18);
    fragColor = vec4(clamp(mapped, 0.0, 1.0) * outAlpha, outAlpha);
}
