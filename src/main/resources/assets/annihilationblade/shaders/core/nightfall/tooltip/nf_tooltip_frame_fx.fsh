#version 150

// 魔龙夜陨 Tooltip 3.0 边框破形结界片元着色器（预乘 Alpha 输出）
// 模式（由 vCol.r 编码）：
//   < 0.09 : 天穹日蚀古龙大圣环（双轨星轮 + 古龙符文阵 + 十二宫辐射圣光束 + 暗蚀辉晕）
//   < 0.25 : 残缺古龙法阵星轨弧（四角/底饰/翼座双层偏心星环 + 刻度刻痕 + 外缘弧焰）
//   < 0.44 : 立体黑曜古剑封诏剑尾与破框黑曜棱翼（双切面暗曜刃体 + 中脊燃烧裂隙 + 锯齿龙骨倒钩）
//   < 0.64 : 凌空拱起狂暴双股龙雷电弧（灼热电芯 + 双丝分叉 + 外拱跃迁轨迹 + 浓郁辉鞘）
//   < 0.84 : 宽幅细针八芒十字宝石星芒 / 翼-框能量漩涡爆发晕 / 上升星烬
//   >=0.84 : 框外大型悬浮黑曜多面晶块（非对称双切面暗曜晶芯 + 中脊折棱高光 + 尾晕）

// x=kGold(二态熔金), y=fPurple(三态终焉), z=transitionPulse, w=timeSec
uniform vec4 FxForm;
// x=isMain(>0.5 主碑 / 否则副碑), y=alphaMul, z=lightX, w=lightY
uniform vec4 FxMeta;

in vec2 vUv;
in vec4 vCol;

out vec4 fragColor;

float fxHash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
}

float fxNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(fxHash(i), fxHash(i + vec2(1.0, 0.0)), u.x),
        mix(fxHash(i + vec2(0.0, 1.0)), fxHash(i + vec2(1.0, 1.0)), u.x),
        u.y
    );
}

float fxFbm(vec2 p) {
    float v = 0.0;
    float amp = 0.54;
    for (int i = 0; i < 3; i++) {
        v += amp * fxNoise(p);
        p = p * 2.10 + vec2(11.3, -6.7);
        amp *= 0.48;
    }
    return v;
}

vec3 fxSanitize(vec3 c) {
    return clamp(max(c, vec3(0.0)), vec3(0.0), vec3(6.0));
}

// 三态配色工具（一态不含暖金，二态熔金赤焰，三态帝王紫配饱和古金锋芒）
vec3 paletteCore(float kGold, float fPurple, float hot, float goldAccent) {
    vec3 c1 = mix(vec3(0.58, 0.18, 1.00), vec3(0.95, 0.88, 1.00), hot);
    vec3 c2 = mix(vec3(0.98, 0.42, 0.04), vec3(1.00, 0.94, 0.62), hot);
    vec3 c3 = mix(vec3(0.72, 0.14, 1.00), vec3(0.95, 0.80, 1.00), hot);
    vec3 goldCol = mix(vec3(0.98, 0.62, 0.06), vec3(1.00, 0.88, 0.30), hot);
    c3 = mix(c3, goldCol, clamp(goldAccent, 0.0, 1.0));
    return mix(mix(c1, c2, kGold), c3, fPurple);
}

vec3 paletteOuter(float kGold, float fPurple) {
    vec3 c1 = vec3(0.32, 0.04, 0.78);
    vec3 c2 = vec3(0.84, 0.24, 0.02);
    vec3 c3 = vec3(0.46, 0.06, 0.88);
    return mix(mix(c1, c2, kGold), c3, fPurple);
}

void main() {
    float mode = vCol.r;
    float styleArg = vCol.g;
    float auxArg = vCol.b;
    float localA = clamp(vCol.a * FxMeta.y, 0.0, 1.0);
    if (localA <= 0.002) {
        discard;
    }

    float kGold = FxForm.x;
    float fPurple = FxForm.y;
    float pulse = FxForm.z;
    float timeSec = FxForm.w;
    bool isMain = FxMeta.x > 0.5;

    // ─── 模式 0：天穹日蚀古龙大圣环（碑后上部大型暗蚀星轮与十二宫辐射圣光束） ───
    if (mode < 0.09) {
        vec2 p = vUv * 2.0 - 1.0;
        float r = length(p);
        if (r > 1.0) {
            discard;
        }
        float ang = atan(p.y, p.x); // +X 为上方中心方向（由旋转矩阵对齐 -HALF_PI）
        float halfSpan = mix(1.45, 2.35, styleArg);
        float spanMask = 1.0 - smoothstep(halfSpan * 0.58, halfSpan, abs(ang));
        if (spanMask <= 0.002) {
            discard;
        }

        float rotSlow = timeSec * mix(mix(0.14, 0.20, kGold), 0.26, fPurple);
        float a1 = ang + rotSlow;
        float a2 = ang - rotSlow * 1.45;

        // 1. 十二宫辐射圣光束（柔化光翼向外发散）
        float rayPat = pow(0.5 + 0.5 * cos(a1 * 12.0), 4.0) * 0.75 + pow(0.5 + 0.5 * cos(a2 * 24.0), 6.0) * 0.45;
        float rayRadial = smoothstep(0.32, 0.56, r) * (1.0 - smoothstep(0.62, 1.0, r));
        float rays = rayPat * rayRadial;

        // 2. 主双轨星环与外圈精雕星芒刻痕断弧（紧贴主环不孤悬）
        float rMainOut = exp(-pow((r - 0.76) / 0.017, 2.0));
        float rMainIn  = exp(-pow((r - 0.58) / 0.015, 2.0));
        float rMidHair = exp(-pow((r - 0.67) / 0.008, 2.0)) * 0.72;
        float dashMask = smoothstep(0.18, 0.58, sin(a2 * 12.0));
        float rOuterBroken = exp(-pow((r - 0.835) / 0.011, 2.0)) * dashMask * 0.82;

        // 3. 古龙符文带 + 锯齿齿环 + 12 处日蚀耀斑锐尖星标
        float runeBand = smoothstep(0.58, 0.62, r) * (1.0 - smoothstep(0.72, 0.76, r));
        float runeTicks = pow(max(0.0, cos(a1 * 36.0)), 6.0) * 0.74 + smoothstep(0.42, 0.78, fxNoise(vec2(a1 * 18.0, r * 24.0))) * 0.56;
        float runes = runeTicks * runeBand;

        float crownTooth = pow(clamp(1.0 - abs(sin(a2 * 6.0)), 0.0, 1.0), 18.0);
        float toothRadial = smoothstep(0.74, 0.77, r) * (1.0 - smoothstep(0.78, 0.90, r));
        float spikes = crownTooth * toothRadial * 1.38;
        float starDots = exp(-pow((r - 0.76) / 0.032, 2.0)) * pow(clamp(1.0 - abs(sin(a2 * 6.0)), 0.0, 1.0), 14.0);

        // 4. 暗蚀深渊魔焰雾晕（环周翻腾云气）
        float neb = fxFbm(vec2(ang * 4.2 + timeSec * 0.45, r * 5.2 - timeSec * 0.85));
        float eclipseHalo = exp(-pow((r - 0.68) / 0.24, 2.0)) * (0.42 + 0.58 * neb);
        float darkRim = exp(-pow((r - 0.64) / 0.16, 2.0)) * 0.45;

        float innerFade = smoothstep(0.28, 0.48, r);
        float structSum = rMainOut * 1.15 + rMainIn * 0.90 + rMidHair + rOuterBroken * 0.85 + runes * 0.88 + spikes + starDots * 1.35;
        float alpha = clamp((structSum * 0.82 + rays * 0.46 + eclipseHalo * 0.48 + darkRim * 0.35) * spanMask * innerFade * localA, 0.0, 0.94);
        if (alpha <= 0.003) {
            discard;
        }

        float hot = clamp(structSum * 0.72 + starDots * 0.65, 0.0, 1.0);
        float wave = 0.72 + 0.28 * sin(ang * 3.0 - timeSec * 2.2);
        float goldMask = smoothstep(0.24, 0.78, rMainOut + spikes + starDots + rOuterBroken + runes * 0.75);

        vec3 darkNeb = mix(mix(vec3(0.14, 0.02, 0.36), vec3(0.34, 0.08, 0.01), kGold), vec3(0.18, 0.02, 0.44), fPurple);
        vec3 lineCol = paletteCore(kGold, fPurple, hot, goldMask * 0.96);
        vec3 outerCol = paletteOuter(kGold, fPurple);

        vec3 rgb = mix(darkNeb, outerCol, clamp(eclipseHalo + rays * 0.65, 0.0, 1.0));
        rgb = mix(rgb, lineCol * (1.02 + 0.36 * wave + pulse * 0.45), clamp(structSum * 0.85 + rays * 0.30, 0.0, 1.0));
        rgb = fxSanitize(rgb);
        vec3 mapped = rgb / (1.0 + rgb * 0.16);
        fragColor = vec4(mapped * alpha, alpha);
        return;
    }

    // ─── 模式 1：四角/底饰/翼座残缺古龙法阵星轨弧 ───
    if (mode < 0.25) {
        vec2 p = vUv * 2.0 - 1.0;
        float r = length(p);
        if (r > 1.02 || r < 0.16) {
            discard;
        }
        float ang = atan(p.y, p.x);
        float halfSpan = mix(0.95, 1.92, styleArg);
        float spanMask = 1.0 - smoothstep(halfSpan * 0.56, halfSpan, abs(ang));
        if (spanMask <= 0.003) {
            discard;
        }

        float dirSign = (auxArg > 0.5) ? 1.0 : -1.0;
        float rotSpd = mix(mix(0.42, 0.58, kGold), 0.72, fPurple) * dirSign;

        float outerRing = exp(-pow((r - 0.84) / 0.032, 2.0));
        float innerRing = exp(-pow((r - 0.60) / 0.026, 2.0));
        float fineRing  = exp(-pow((r - 0.72) / 0.014, 2.0)) * 0.72;

        float aRot1 = ang + timeSec * rotSpd;
        float aRot2 = ang - timeSec * rotSpd * 1.42;
        float tickWave = pow(max(0.0, cos(aRot1 * 24.0)), 6.0);
        float glyphBand = smoothstep(0.60, 0.65, r) * (1.0 - smoothstep(0.79, 0.84, r));
        float glyphCells = smoothstep(0.36, 0.76, fxNoise(vec2(aRot1 * 12.0, r * 18.0)));
        float glyphTicks = (tickWave * 0.75 + glyphCells * 0.56) * glyphBand;

        float starPhase = abs(sin(aRot2 * 3.0));
        float nodeBlip = exp(-pow((r - 0.84) / 0.056, 2.0)) * pow(clamp(1.0 - starPhase, 0.0, 1.0), 9.0);

        float arcWave = 0.55 + 0.45 * sin(ang * 4.0 - timeSec * 3.4 * dirSign);
        float flameN = fxFbm(vec2(ang * 3.8 + timeSec * 0.8 * dirSign, r * 6.5 - timeSec * 1.6));
        float haloBand = exp(-pow((r - 0.76) / 0.20, 2.0)) * (0.44 + 0.56 * flameN);

        float innerFade = smoothstep(0.34, 0.54, r);
        float structure = outerRing * 1.12 + innerRing * 0.88 + fineRing + glyphTicks * 0.88 + nodeBlip * 1.45;
        float alpha = clamp((structure * 0.90 + haloBand * 0.42) * spanMask * innerFade * localA, 0.0, 0.96);
        if (alpha <= 0.003) {
            discard;
        }

        float hot = clamp(structure * 0.78 + nodeBlip * 0.55, 0.0, 1.0);
        float goldPeak = smoothstep(0.24, 0.80, outerRing * (0.50 + 0.50 * arcWave) + nodeBlip * 1.2 + tickWave * glyphBand);
        vec3 baseCol = mix(paletteOuter(kGold, fPurple), paletteCore(kGold, fPurple, hot, goldPeak * 0.96), clamp(hot * 0.88 + 0.16, 0.0, 1.0));
        vec3 rgb = baseCol * (0.94 + 0.42 * arcWave + 0.52 * nodeBlip + pulse * 0.48) * (isMain ? 1.08 : 0.86);
        rgb = fxSanitize(rgb);
        vec3 mapped = rgb / (1.0 + rgb * 0.16);
        fragColor = vec4(mapped * alpha, alpha);
        return;
    }

    // ─── 模式 2：立体黑曜古剑封诏剑尾与破框黑曜棱翼甲 ───
    if (mode < 0.44) {
        // vUv.x: 0(接金属框根部) -> 1(锋芒尖端); vUv.y: 0..1 跨刃宽
        float u = clamp(vUv.x, 0.0, 1.0);
        float vSigned = vUv.y * 2.0 - 1.0;
        float v = abs(vSigned);

        // 宏大黑曜剑锋廓形：根部宽厚稳重，前 28% 外鼓带双级龙骨倒钩，后半段凌厉收剑尖
        float baseW = mix(0.66, 0.88, smoothstep(0.0, 0.24, u)) * pow(max(1.0 - u, 0.0), 0.72);
        float barb1 = 1.0 - 0.22 * exp(-pow((u - 0.34) / 0.055, 2.0));
        float barb2 = 1.0 - 0.18 * exp(-pow((u - 0.62) / 0.050, 2.0));
        float halfW = max(0.012, baseW * barb1 * barb2);

        float sdf = v - halfW;
        float bodyMask = 1.0 - smoothstep(-0.045, 0.032, sdf);
        // 宽幅外燃火焰鞘（环绕黑曜剑刃的烈焰轮廓）
        float fNoise = fxFbm(vec2(u * 10.0 - timeSec * 3.2 + styleArg * 9.0, vSigned * 4.5 + timeSec * 1.4));
        float edgeGlow = exp(-pow(max(sdf + 0.01, 0.0) / 0.24, 2.0)) * (0.55 + 0.55 * fNoise) * (1.0 - smoothstep(0.95, 1.0, u));

        // 双刃电弧边与贯穿中脊的龙纹裂隙
        float rimLine   = exp(-pow((v - halfW * 0.88) / 0.075, 2.0)) * bodyMask;
        float bevelLine = exp(-pow((v - halfW * 0.45) / 0.060, 2.0)) * bodyMask * 0.42;
        float spineCrack = exp(-pow(v / 0.095, 2.0)) * bodyMask * (0.55 + 0.45 * u);
        float runePulse = 0.60 + 0.40 * sin(u * 14.0 - timeSec * 5.6 + styleArg * 6.28);
        float tipFlare = exp(-pow((u - 0.90) / 0.12, 2.0)) * exp(-pow(v / 0.26, 2.0));
        float rootBlend = smoothstep(0.0, 0.06, u);

        // 立体双斜切面黑曜石受光（左明右暗，形成雕凿黑曜实体感）
        float facetSplit = smoothstep(-0.04, 0.04, vSigned);
        float facetLit = mix(0.42, 1.18, facetSplit) * (0.76 + 0.24 * (1.0 - u));
        vec3 obsidian1 = vec3(0.11, 0.04, 0.24);
        vec3 obsidian2 = vec3(0.24, 0.11, 0.03);
        vec3 obsidian3 = vec3(0.14, 0.04, 0.28);
        vec3 bodyDark = mix(mix(obsidian1, obsidian2, kGold), obsidian3, fPurple) * facetLit;

        float edgeEnergy = clamp(rimLine * 1.25 + spineCrack * 0.95 + tipFlare * 1.15 + bevelLine, 0.0, 1.5);
        float goldEdge = smoothstep(0.20, 0.82, u * 0.65 + rimLine * 0.65 + spineCrack * 0.68);
        vec3 energyCol = paletteCore(kGold, fPurple, clamp(edgeEnergy * 0.64 + u * 0.30, 0.0, 1.0), goldEdge * 0.96);
        vec3 glowCol = paletteOuter(kGold, fPurple);

        float bodyA = bodyMask * (0.94 - 0.14 * u) * rootBlend;
        float glowA = edgeGlow * (0.64 + 0.36 * runePulse) * rootBlend;
        float totalA = clamp((bodyA + glowA * (1.0 - bodyA * 0.72)) * localA, 0.0, 0.98);
        if (totalA <= 0.003) {
            discard;
        }

        vec3 bodyRgb = bodyDark + energyCol * (rimLine * 1.28 + spineCrack * 1.05 + bevelLine * 0.52 + tipFlare * 1.25) * (0.82 + 0.34 * runePulse + pulse * 0.45);
        vec3 outRgb = mix(glowCol * (1.28 + 0.38 * runePulse), bodyRgb, clamp(bodyMask * 1.20, 0.0, 1.0));
        outRgb = fxSanitize(outRgb);
        vec3 mapped = outRgb / (1.0 + outRgb * 0.16);
        fragColor = vec4(mapped * totalA, totalA);
        return;
    }

    // ─── 模式 3：凌空拱起狂暴双股龙雷电弧 ───
    if (mode < 0.64) {
        float u = clamp(vUv.x, 0.0, 1.0);
        float vSigned = vUv.y * 2.0 - 1.0;
        float endFade = smoothstep(0.0, 0.08, u) * (1.0 - smoothstep(0.92, 1.0, u));
        float seed = styleArg * 41.0;

        // auxArg 编码向外拱起弯曲幅度（0.5 无拱起，>0.5 向 +v 凌空拱起，<0.5 向 -v 拱起）
        float arch = (auxArg - 0.5) * 1.15 * sin(u * 3.14159265);
        float tStep = floor(timeSec * 15.5 + seed * 0.37);
        float jag1 = fxNoise(vec2(u * 12.0 + seed, tStep * 0.67)) * 2.0 - 1.0;
        float jag2 = fxNoise(vec2(u * 28.0 - seed * 1.7, tStep * 1.31 + timeSec * 5.0)) * 2.0 - 1.0;
        float centerOff = arch + (jag1 * 0.34 + jag2 * 0.22) * sin(u * 3.14159265);
        float distMain = abs(vSigned - centerOff);

        // 双伴生缠绕细电丝
        float sub1Off = centerOff + (fxNoise(vec2(u * 17.0 + seed * 2.3, tStep * 0.89)) - 0.5) * 0.54;
        float sub2Off = centerOff - (fxNoise(vec2(u * 21.0 - seed * 1.9, tStep * 1.13)) - 0.5) * 0.48;
        float distSub1 = abs(vSigned - sub1Off);
        float distSub2 = abs(vSigned - sub2Off);

        float core   = exp(-pow(distMain / 0.115, 2.0));
        float sheath = exp(-pow(distMain / 0.44, 2.0));
        float fork1  = exp(-pow(distSub1 / 0.080, 2.0)) * 0.58 * smoothstep(0.14, 0.84, u);
        float fork2  = exp(-pow(distSub2 / 0.072, 2.0)) * 0.44 * smoothstep(0.22, 0.78, u);

        float flicker = 0.78 + 0.22 * sin(timeSec * 34.0 + seed * 3.1);
        float alpha = clamp((core * 1.12 + sheath * 0.66 + fork1 * 0.72 + fork2 * 0.60) * endFade * flicker * localA, 0.0, 0.98);
        if (alpha <= 0.003) {
            discard;
        }

        float hot = clamp(core * 0.94 + (fork1 + fork2) * 0.42, 0.0, 1.0);
        vec3 col = mix(paletteOuter(kGold, fPurple), paletteCore(kGold, fPurple, hot, smoothstep(0.16, 0.82, core + fork1 * 0.6) * 0.94), clamp(sheath * 0.76 + core * 0.48, 0.0, 1.0));
        vec3 whiteHot = mix(mix(vec3(0.97, 0.92, 1.00), vec3(1.00, 0.97, 0.78), kGold), vec3(1.00, 0.90, 0.50), fPurple);
        col += whiteHot * smoothstep(0.55, 0.98, core) * 0.76;
        col = fxSanitize(col * (1.24 + pulse * 0.48));
        vec3 mapped = col / (1.0 + col * 0.18);
        fragColor = vec4(mapped * alpha, alpha);
        return;
    }

    // ─── 模式 4：宽幅细针八芒十字星芒 / 翼-框能量漩涡爆发晕 / 上升星烬 ───
    if (mode < 0.84) {
        vec2 p = vUv * 2.0 - 1.0;
        float r = length(p);
        if (r > 1.0) {
            discard;
        }

        // 子模式 A：不等长横向拉长十字星芒（细长横针 + 纵针 + 45 度旋转斜芒 + 紧致星核）
        if (styleArg < 0.45) {
            float rot = timeSec * (0.40 + 0.22 * auxArg) + styleArg * 12.0;
            float cr = cos(rot);
            float sr = sin(rot);
            vec2 pr = vec2(p.x * cr - p.y * sr, p.x * sr + p.y * cr);
            vec2 pd = vec2(pr.x + pr.y, pr.y - pr.x) * 0.70710678;

            float rayH = exp(-abs(p.y) * 34.0 - abs(p.x) * 1.45) * 1.15;
            float rayV = exp(-abs(p.x) * 30.0 - abs(p.y) * 2.15) * 0.95;
            float rayDiag = (exp(-abs(pd.y) * 32.0 - abs(pd.x) * 4.4) + exp(-abs(pd.x) * 32.0 - abs(pd.y) * 4.4)) * 0.62;
            float coreDot = exp(-r * r * 52.0) * 0.96;
            float softHalo = exp(-r * r * 5.2) * 0.42;
            float miniRing = exp(-pow((r - 0.30) / 0.025, 2.0)) * (0.50 + 0.50 * cos(atan(pr.y, pr.x) * 6.0)) * 0.66;

            float radialFade = 1.0 - smoothstep(0.72, 1.0, r);
            float glint = 0.82 + 0.18 * sin(timeSec * 3.8 + auxArg * 6.28);
            float energy = (rayH + rayV + rayDiag + coreDot + softHalo + miniRing) * radialFade * glint;
            float alpha = clamp(energy * localA, 0.0, 0.96);
            if (alpha <= 0.003) {
                discard;
            }

            float hot = clamp(coreDot * 0.78 + (rayH + rayV) * 0.55, 0.0, 1.0);
            vec3 col = mix(paletteOuter(kGold, fPurple), paletteCore(kGold, fPurple, hot, smoothstep(0.16, 0.82, hot + miniRing * 0.6) * 0.96), clamp(hot * 0.78 + 0.28, 0.0, 1.0));
            col = fxSanitize(col * (1.26 + pulse * 0.50));
            vec3 mapped = col / (1.0 + col * 0.16);
            fragColor = vec4(mapped * alpha, alpha);
            return;
        }

        // 子模式 B：左右翼根-石碑能量漩涡爆发晕
        if (styleArg < 0.75) {
            float ang = atan(p.y, p.x);
            float swirl = fxFbm(vec2(ang * 3.0 + timeSec * 2.0, r * 5.2 - timeSec * 2.8));
            float ring1 = exp(-pow((r - fract(timeSec * 0.65 + auxArg) * 0.86) / 0.12, 2.0)) * (1.0 - r);
            float ring2 = exp(-pow((r - fract(timeSec * 0.65 + auxArg + 0.5) * 0.86) / 0.12, 2.0)) * (1.0 - r);
            float core = exp(-r * r * 5.2);
            float aura = exp(-r * r * 2.1) * (0.56 + 0.44 * swirl);
            float alpha = clamp((core * 0.78 + aura * 0.66 + (ring1 + ring2) * 0.58) * (1.0 - smoothstep(0.70, 1.0, r)) * localA, 0.0, 0.92);
            if (alpha <= 0.003) {
                discard;
            }
            vec3 col = mix(paletteOuter(kGold, fPurple), paletteCore(kGold, fPurple, clamp(core + (ring1 + ring2) * 0.45, 0.0, 1.0), clamp((ring1 + ring2) * 0.92, 0.0, 1.0)), clamp(core * 0.68 + 0.32, 0.0, 1.0));
            col = fxSanitize(col * (1.22 + pulse * 0.45));
            vec3 mapped = col / (1.0 + col * 0.16);
            fragColor = vec4(mapped * alpha, alpha);
            return;
        }

        // 子模式 C：上升飞火星烬微粒
        float coreE = exp(-r * r * 9.0);
        float tailE = exp(-r * r * 2.6) * 0.56;
        float alphaE = clamp((coreE + tailE) * (1.0 - smoothstep(0.72, 1.0, r)) * localA, 0.0, 0.96);
        if (alphaE <= 0.003) {
            discard;
        }
        vec3 colE = paletteCore(kGold, fPurple, clamp(coreE * 0.90, 0.0, 1.0), auxArg * 0.96);
        colE = fxSanitize(colE * (1.30 + pulse * 0.48));
        vec3 mappedE = colE / (1.0 + colE * 0.16);
        fragColor = vec4(mappedE * alphaE, alphaE);
        return;
    }

    // ─── 模式 5：框外大型悬浮黑曜多面晶块（双切面暗曜实体 + 燃烧中脊 + 外焰柔晕） ───
    vec2 p = vUv * 2.0 - 1.0;
    float rotS = styleArg * 6.2831853 + timeSec * (0.45 + 0.30 * auxArg);
    float cs = cos(rotS);
    float sn = sin(rotS);
    vec2 q = vec2(p.x * cs - p.y * sn, p.x * sn + p.y * cs);
    float yStretch = (q.y > 0.0) ? 0.72 : 1.08;
    float dPoly = abs(q.x) * 2.15 + abs(q.y) * yStretch;
    float bodyM = 1.0 - smoothstep(0.62, 0.72, dPoly);
    float rimM  = exp(-pow((dPoly - 0.65) / 0.085, 2.0)) * smoothstep(0.35, 0.66, dPoly);
    float spineM = exp(-abs(q.x) * 14.0) * bodyM;
    float auraM = exp(-pow(max(dPoly - 0.54, 0.0) / 0.30, 2.0)) * 0.62;

    float alphaS = clamp((bodyM * 0.97 + auraM) * localA, 0.0, 0.98);
    if (alphaS <= 0.003) {
        discard;
    }
    float rightFace = smoothstep(-0.04, 0.04, q.x);
    float upperFace = smoothstep(-0.06, 0.06, q.y);
    float facetShade = mix(0.36, 1.14, rightFace) * mix(0.74, 1.18, upperFace);

    vec3 shardDark1 = vec3(0.15, 0.05, 0.34);
    vec3 shardDark2 = vec3(0.34, 0.14, 0.03);
    vec3 shardDark3 = vec3(0.19, 0.05, 0.42);
    vec3 shardBodyCol = mix(mix(shardDark1, shardDark2, kGold), shardDark3, fPurple) * facetShade;
    vec3 shardRim = paletteCore(kGold, fPurple, clamp(rimM * 0.72 + spineM * 0.60, 0.0, 1.0), clamp(spineM * 0.94 + rimM * 0.58, 0.0, 1.0));

    vec3 crystalRgb = shardBodyCol + shardRim * (rimM * 1.08 + spineM * 0.96);
    vec3 rgbS = mix(paletteOuter(kGold, fPurple) * 1.12, crystalRgb, bodyM);
    rgbS = fxSanitize(rgbS * (1.12 + pulse * 0.40));
    vec3 mappedS = rgbS / (1.0 + rgbS * 0.16);
    fragColor = vec4(mappedS * alphaS, alphaS);
}
