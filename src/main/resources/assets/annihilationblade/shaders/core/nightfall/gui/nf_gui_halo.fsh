#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// 魔龙夜陨不规则古龙棘冠圣物 GUI 光环双层片元着色器
//   - Underlay（HaloParams.w < 0.5，预乘混合）：连缀式不规则 7 芒弯曲古龙棘冠 + 三态逆旋炽古金副棘 +
//     不规则破界裂空射线 + 3 段破碎龙纹残弧与绕轨龙魄星 + 柔和双龙暗纹底托；
//   - Overlay（HaloParams.w >= 0.5，真加法混合）：护手龙晶 8 芒主星 + 刀尖/柄首 4 芒副星 + 沿刃斜向双轨斩光。
// Sampler0 = 128x128 nf_gui_dragon_halo_mask.png（仅作 Underlay 中心双龙暗影呼吸浮雕）
uniform sampler2D Sampler0;

uniform float StTime;
uniform vec4 HaloParams; // x=formProgress(0/0.5/1), y=energyScale, z=hasMaskTex(>0.5), w=isOverlay(>0.5)

in vec2 texCoord0;

out vec4 fragColor;

mat2 nfRot2(float a) {
    float c = cos(a);
    float s = sin(a);
    return mat2(c, -s, s, c);
}

// 评估单枚带镰刃弯弧、立体刻面亮脊与紧致黑曜描边的古龙棘刃
// 返回 vec4: x=实体掩码, y=边锋亮棱, z=中脊高光, w=紧致黑曜描边
vec4 evalCurvedDragonFang(vec2 p, float baseAng, float innerR, float tipR, float halfWidth, float bendDir) {
    vec2 q = nfRot2(-baseAng) * p;
    float span = max(tipR - innerR, 0.05);
    float u = (q.x - innerR) / span;
    if (u < -0.14 || u > 1.06) {
        return vec4(0.0);
    }
    float uc = stSaturate(u);
    // 沿径向施加非对称龙角镰刃弯弧
    float bend = bendDir * (0.088 * uc * uc + 0.024 * uc);
    float yLocal = q.y - bend;
    float asym = (yLocal * bendDir > 0.0) ? 1.20 : 0.80;
    // 根部饱满外扩衔接棘冠环基，尖端利落收尖
    float wProfile = halfWidth * asym * stSafePow(1.0 - uc, 1.18) * smoothstep(-0.12, 0.12, u);
    float distEdge = abs(yLocal) - wProfile;

    float aa = 0.011;
    float capMask = smoothstep(-0.12, 0.04, u) * (1.0 - smoothstep(0.97, 1.03, u));
    float body = (1.0 - smoothstep(-aa, aa, distEdge)) * capMask;
    // 镂空暗槽：棘刺中腹留出深黑曜凹槽以突出边缘锋线与中心细脊
    float edgeLine = exp(-pow(distEdge / 0.013, 2.0)) * capMask * (0.68 + 0.32 * uc);
    float centerSpine = exp(-pow(yLocal / max(wProfile * 0.22, 0.006), 2.0)) * body * (0.30 + 0.70 * uc);
    float darkRim = (1.0 - smoothstep(0.002, 0.022, max(distEdge, 0.0))) * (1.0 - body * 0.90) * capMask;
    return vec4(body, edgeLine, centerSpine, darkRim);
}

// 评估 4/8 芒纤细钻石星辉（Overlay 焦点星芒）
float evalDragonStar(vec2 p, vec2 center, float size, float rotAng, bool eightPoint) {
    vec2 d = (p - center) / max(size, 0.02);
    vec2 rd = nfRot2(rotAng) * d;
    float r2 = dot(rd, rd);
    if (r2 > 2.6) {
        return 0.0;
    }
    float core = exp(-r2 * 24.0);
    float s4 = exp(-abs(rd.y) * 26.0 - abs(rd.x) * 2.5) + exp(-abs(rd.x) * 26.0 - abs(rd.y) * 2.5);
    float sig = core * 1.25 + s4 * 0.86;
    if (eightPoint) {
        vec2 diag = vec2(rd.x + rd.y, rd.x - rd.y) * 0.70710678;
        float s8 = exp(-abs(diag.y) * 30.0 - abs(diag.x) * 4.0) + exp(-abs(diag.x) * 30.0 - abs(diag.y) * 4.0);
        sig += s8 * 0.54;
    }
    return sig * max(1.0 - sqrt(r2) * 0.62, 0.0);
}

void main() {
    vec2 p = texCoord0 * 2.0 - vec2(1.0);
    float r = length(p);
    if (r >= 0.995) {
        discard;
    }

    float form = stSaturate(HaloParams.x);
    float energy = max(HaloParams.y, 0.25);
    float hasMask = HaloParams.z;
    bool isOverlay = HaloParams.w >= 0.5;

    float t12 = smoothstep(0.14, 0.46, form);
    float t23 = smoothstep(0.54, 0.86, form);

    // 统一对齐魔龙刀本体三态色板：一态冷渊暗靛紫 / 二态暗赤炽橙熔金 / 三态浓郁帝王紫主体配炽古金点缀
    vec3 f1Dark   = vec3(0.010, 0.004, 0.028);
    vec3 f1Main   = vec3(0.32, 0.016, 1.62);
    vec3 f1Accent = vec3(0.68, 0.13, 2.22);
    vec3 f1Deep   = vec3(0.15, 0.006, 0.92);

    vec3 f2Dark   = vec3(0.024, 0.005, 0.002);
    vec3 f2Main   = vec3(1.78, 0.30, 0.007);
    vec3 f2Accent = vec3(2.34, 0.82, 0.036);
    vec3 f2Deep   = vec3(1.02, 0.06, 0.003);

    vec3 f3Dark   = vec3(0.014, 0.003, 0.028);
    vec3 f3Main   = vec3(0.62, 0.015, 1.94);
    vec3 f3Accent = vec3(2.42, 0.88, 0.018); // 三态炽古金用于逆旋副棘、龙魄星与 8 芒主星
    vec3 f3Deep   = vec3(0.28, 0.007, 1.08);

    vec3 darkCol   = mix(mix(f1Dark,   f2Dark,   t12), f3Dark,   t23);
    vec3 mainCol   = mix(mix(f1Main,   f2Main,   t12), f3Main,   t23);
    vec3 accentCol = mix(mix(f1Accent, f2Accent, t12), f3Accent, t23);
    vec3 deepCol   = mix(mix(f1Deep,   f2Deep,   t12), f3Deep,   t23);

    if (!isOverlay) {
        // ─── Underlay：连缀式不规则 7 芒古龙棘冠 × 逆旋副棘 × 破界裂空光束 × 破碎龙纹残弧 ───
        float edgeGuard = 1.0 - smoothstep(0.92, 0.995, r);
        float ang = stSafeAtan(p.y, p.x);

        float spinMain = mix(mix(0.42, 0.68, t12), 0.82, t23);
        float spinSub  = -spinMain * 0.72;
        float breath = 0.92 + 0.08 * sin(StTime * 3.1);

        // 1. 不规则锯齿龙冠连襟底座（将 7 枚棘刃连成一体镂空圣冠骨架，消除孤立插针感）
        float crownAng = ang - StTime * spinMain;
        float crownWave = 0.085 * cos(crownAng * 7.0 - 0.8) + 0.045 * sin(crownAng * 3.0 + 0.5);
        float crownOuterR = 0.65 + crownWave;
        float crownInnerR = 0.50 + crownWave * 0.55;
        float crownBand = (1.0 - smoothstep(-0.012, 0.012, r - crownOuterR)) * smoothstep(crownInnerR - 0.012, crownInnerR + 0.012, r);
        float crownEdge = max(
            exp(-pow((r - crownOuterR) / 0.014, 2.0)),
            exp(-pow((r - crownInnerR) / 0.012, 2.0)) * 0.78
        );
        float crownRim = (1.0 - smoothstep(0.002, 0.022, max(r - crownOuterR, 0.0))) * (1.0 - crownBand * 0.90);
        float abyssCore = (1.0 - smoothstep(0.40, 0.76 + crownWave, r)) * 0.84;

        // 2. 柔和暗渊双龙呼吸浮雕（居中隐现）
        vec2 pMask = nfRot2(StTime * spinMain * 1.15) * p;
        vec2 maskUv = clamp(pMask * 0.68 + vec2(0.5), vec2(0.005), vec2(0.995));
        vec4 maskTex = (hasMask > 0.5) ? textureLod(Sampler0, maskUv, 0.0) : vec4(0.0);
        float dragonRelief = stSafePow(stSaturate(maskTex.r), 1.35) * maskTex.a * (1.0 - smoothstep(0.54, 0.74, r));

        // 3. 不规则 7 芒弯曲古龙主棘刃（饱满根部衔接连襟环基，长短错落破出火焰外沿）
        const float FANG_ANG[7] = float[7](0.14, 1.04, 1.92, 2.84, 3.72, 4.64, 5.50);
        const float FANG_LEN[7] = float[7](0.96, 0.82, 0.95, 0.79, 0.97, 0.83, 0.90);
        const float FANG_WID[7] = float[7](0.155, 0.122, 0.148, 0.118, 0.158, 0.124, 0.138);

        float mainBody = 0.0;
        float mainEdge = 0.0;
        float mainSpine = 0.0;
        float mainRim = 0.0;
        for (int i = 0; i < 7; i++) {
            float fi = float(i);
            float pulseLen = 0.96 + 0.04 * sin(StTime * (2.6 + 0.35 * fi) + fi * 1.9);
            float a0 = FANG_ANG[i] + StTime * spinMain;
            float tip = min(0.975, FANG_LEN[i] * pulseLen * mix(0.96, 1.01, t12));
            vec4 res = evalCurvedDragonFang(p, a0, 0.42, tip, FANG_WID[i], 1.0);
            mainBody  = max(mainBody,  res.x);
            mainEdge  = max(mainEdge,  res.y);
            mainSpine = max(mainSpine, res.z);
            mainRim   = max(mainRim,   res.w);
        }

        // 4. 错位逆旋 5 枚锋锐逆鳞副棘（三态呈现鲜明炽古金逆旋棘刃，独立几何分层不混色）
        const float SUB_ANG[5] = float[5](0.58, 1.84, 3.12, 4.36, 5.66);
        const float SUB_LEN[5] = float[5](0.90, 0.82, 0.93, 0.83, 0.88);
        float subBody = 0.0;
        float subEdge = 0.0;
        float subSpine = 0.0;
        float subRim = 0.0;
        for (int i = 0; i < 5; i++) {
            float fi = float(i);
            float a1 = SUB_ANG[i] + StTime * spinSub;
            float tip = min(0.965, SUB_LEN[i] * (0.95 + 0.045 * cos(StTime * 3.1 + fi * 2.3)));
            vec4 res = evalCurvedDragonFang(p, a1, 0.46, tip, 0.088, -1.0);
            subBody  = max(subBody,  res.x);
            subEdge  = max(subEdge,  res.y);
            subSpine = max(subSpine, res.z);
            subRim   = max(subRim,   res.w);
        }

        // 5. 不规则破界裂空射线（9 道不等长放射能量束，增强第一眼华丽冲击力）
        float rays = 0.0;
        for (int i = 0; i < 9; i++) {
            float fi = float(i);
            float rAng = fi * 0.69813 + sin(fi * 2.71) * 0.22 + StTime * (0.26 * (mod(fi, 2.0) < 0.5 ? 1.0 : -0.85));
            float da = abs(atan(sin(ang - rAng), cos(ang - rAng)));
            float beamW = 0.026 + 0.022 * fract(fi * 0.37);
            float beamLen = 0.76 + 0.21 * fract(fi * 0.61);
            float rEnv = smoothstep(0.34, 0.54, r) * (1.0 - smoothstep(beamLen * 0.55, beamLen, r));
            float flicker = 0.62 + 0.45 * stSafePow(0.5 + 0.5 * sin(StTime * (3.6 + fi * 0.7) + fi * 3.1), 2.0);
            rays += exp(-pow(da / beamW, 2.0)) * rEnv * flicker;
        }
        rays = stSaturate(rays * 0.85);

        // 6. 3 段破碎龙纹残弧（非闭合圆圈）+ 24 齿微刻度短线 + 5 颗黄金角分散公转的龙魄星
        float arcRot = ang - StTime * (spinMain * 1.32);
        float arcSeg = smoothstep(0.20, 0.38, sin(arcRot * 3.0 + 0.4 * sin(arcRot * 2.0)));
        float brokenArc = exp(-pow((r - 0.69) / 0.013, 2.0)) * arcSeg;
        float scaleTicks = smoothstep(0.70, 0.94, cos((ang + StTime * 0.88) * 24.0))
                         * exp(-pow((r - 0.69) / 0.036, 2.0)) * arcSeg;

        float orbitOrbs = 0.0;
        float orbGoldMask = 0.0;
        for (int i = 0; i < 5; i++) {
            float fi = float(i);
            // 按黄金角 2.39996 rad 分散初始相位并赋予差异化半径，防止多颗星聚团
            float oAng = fi * 2.39996 + StTime * (0.58 + fi * 0.14) * (mod(fi, 2.0) < 0.5 ? 1.0 : -0.82);
            float oRad = 0.66 + 0.17 * fract(fi * 0.618 + 0.25) + 0.04 * sin(StTime * 1.9 + fi * 2.7);
            vec2 op = vec2(cos(oAng), sin(oAng)) * oRad;
            float tw = 0.52 + 0.56 * stSafePow(0.5 + 0.5 * sin(StTime * (4.8 + fi * 1.1) + fi * 2.9), 2.0);
            float starDot = evalDragonStar(p, op, 0.095 + 0.025 * fract(fi * 0.43), StTime * 1.5 + fi, false) * tw;
            orbitOrbs += starDot;
            if (mod(fi, 2.0) < 0.5) {
                orbGoldMask += starDot;
            }
        }
        float orbGoldRatio = stSaturate(orbGoldMask / max(orbitOrbs, 1.0e-4));

        // 立体暗芯 + 亮锋边着色：棘刃内部保留深黑曜暗槽反差，外锋棱与中脊高饱和发光
        float crownUnion = max(mainBody, crownBand);
        vec3 mainFacetCol = mix(darkCol * 2.5 + deepCol * 0.34, mainCol * 1.12, stSaturate(mainEdge * 0.90 + mainSpine * 0.72))
                          + mix(accentCol, mainCol * 1.38, t23) * (stSafePow(max(mainEdge, mainSpine), 2.2) * 0.62);
        vec3 crownRingCol = mix(darkCol * 2.0 + deepCol * 0.36, mainCol * 1.05, crownEdge)
                          + mix(accentCol, accentCol * 0.85, t23) * (crownEdge * 0.42);

        vec3 subBaseCol = mix(mix(deepCol * 0.55, mainCol * 0.78, t12), accentCol * 0.48, t23);
        vec3 subEdgeCol = mix(accentCol, accentCol * 1.28, t23);
        vec3 subFacetCol = mix(subBaseCol, subEdgeCol, stSaturate(subEdge * 0.92 + subSpine * 0.78));

        // 主冠与逆旋副棘做遮挡分层（主冠在上、副棘从缝隙破出），避免三态紫金同像素叠加泛粉
        float subMask = subBody * (1.0 - crownUnion * 0.82);
        float subLineMask = max(subEdge, subSpine) * (1.0 - crownUnion * 0.78);
        vec3 rayTint = mix(mainCol, accentCol, mix(0.26, 0.12, t23));
        vec3 arcTint = mix(mainCol, accentCol, mix(0.32, 0.82, t23));
        vec3 orbTint = mix(mainCol * 1.25, accentCol * 1.25, mix(0.60, orbGoldRatio, t23));

        vec3 hdrLin = deepCol * (dragonRelief * 0.40)
                    + rayTint * (rays * 0.68)
                    + crownRingCol * (crownBand * (1.0 - mainBody * 0.7) * 0.82 + crownEdge * 0.45)
                    + mainFacetCol * (mainBody * 0.92 + mainEdge * 0.44)
                    + subFacetCol * (subMask * (0.76 + 0.34 * t23) + subLineMask * (0.36 + 0.42 * t23))
                    + arcTint * (brokenArc * 0.58 + scaleTicks * 0.55)
                    + orbTint * (orbitOrbs * 0.96);
        hdrLin *= (breath * energy * edgeGuard);

        // 紧致黑曜描边吸收：在 MC 浅灰槽位中切出干净利落的不规则棘冠剪影，不产生脏灰外晕
        float tightOutline = max(max(mainRim, crownRim) * 0.94, subRim * (1.0 - crownUnion * 0.7) * 0.88);
        float solidShape = max(max(crownUnion * 0.95, subBody * 0.90), tightOutline);
        float shapeAlpha = stSaturate(max(abyssCore, solidShape));
        vec3 glowSrgb = stLinearToSrgb(stAgxToneMap(hdrLin));
        float glowPeak = max(glowSrgb.r, max(glowSrgb.g, glowSrgb.b));
        float outAlpha = stSaturate(max(shapeAlpha, stSafePow(glowPeak, 0.86) * 0.84) * edgeGuard);
        if (outAlpha <= 0.005 && glowPeak <= 0.005) {
            discard;
        }
        vec3 outRgb = darkCol * outAlpha + glowSrgb * stSaturate(0.32 + glowPeak * 0.82);
        fragColor = vec4(stSanitize(outRgb), outAlpha);
        return;
    }

    // ─── Overlay（z=195 真加法前表层）：纤细 8/4 芒龙晶星辉 + 周期性沿刀双轨锋光 ───
    float ovFade = 1.0 - smoothstep(0.72, 0.98, r);
    if (ovFade <= 0.003) {
        discard;
    }

    float t = StTime;
    float bGuard = 0.52 + 0.48 * stSafePow(0.5 + 0.5 * sin(t * 3.1 + 0.3), 1.6);
    float bTip   = 0.45 + 0.55 * stSafePow(0.5 + 0.5 * sin(t * 3.8 + 2.4), 1.8);
    float bPom   = 0.40 + 0.60 * stSafePow(0.5 + 0.5 * sin(t * 4.4 + 4.5), 2.0);

    // GUI 坐标 Y 向下递增：左上柄(-,-) -> 护手(-0.24,-0.24) -> 右下刀尖(+0.52,+0.50)
    vec2 cGuard = vec2(-0.24 + 0.015 * sin(t * 1.3), -0.24 + 0.015 * cos(t * 1.5));
    vec2 cTip   = vec2( 0.52 + 0.015 * cos(t * 1.6),  0.50 + 0.015 * sin(t * 1.2));
    vec2 cPom   = vec2(-0.54 + 0.015 * sin(t * 1.4), -0.54 + 0.015 * cos(t * 1.7));
    vec2 cRing  = vec2( 0.24 + 0.015 * cos(t * 1.9), -0.22 + 0.015 * sin(t * 1.8));

    float starGuard = evalDragonStar(p, cGuard, 0.24 + 0.035 * bGuard,  t * 0.42, true)  * (0.58 + 0.42 * bGuard);
    float starTip   = evalDragonStar(p, cTip,   0.18 + 0.025 * bTip,   -t * 0.52, false) * (0.50 + 0.46 * bTip);
    float starPom   = evalDragonStar(p, cPom,   0.14 + 0.020 * bPom,    t * 0.65, false) * (0.40 + 0.52 * bPom);
    float starRing  = evalDragonStar(p, cRing,  0.12 + 0.018 * bTip,   -t * 0.72, false) * (0.38 + 0.46 * (1.0 - bTip));

    // 每 2.4 秒一道沿刀身对角线掠过的锋利双轨刀锋扫光
    float sweepPhase = fract(t * 0.416) * 3.4 - 1.7;
    float diag = (p.x + p.y) * 0.70710678;
    float mainSlash = exp(-pow((diag - sweepPhase) / 0.068, 2.0)) * smoothstep(0.92, 0.10, r);
    float trailSlash = exp(-pow((diag - (sweepPhase - 0.13)) / 0.11, 2.0)) * smoothstep(0.88, 0.15, r) * 0.46;

    // 贴合三态色板：一态亮电紫 / 二态炽锻金 / 三态护手主星与主锋扫光点缀古金、拖尾与副星保留帝王紫
    vec3 starMainCol = mix(accentCol, accentCol * 1.24, t23);
    vec3 starSubCol  = mix(accentCol, mainCol * 1.35, t23 * 0.65);
    vec3 slashLead   = mix(accentCol, accentCol * 1.18, t23);
    vec3 slashTrail  = mix(mainCol, mainCol * 1.25, t23);

    vec3 ovHdr = starMainCol * (starGuard * 0.86 + starTip * 0.70)
               + starSubCol * (starPom * 0.54 + starRing * 0.50)
               + slashLead * (mainSlash * 0.50)
               + slashTrail * (trailSlash * 0.44);
    ovHdr *= (energy * ovFade);

    vec3 ovSrgb = stLinearToSrgb(stAgxToneMap(ovHdr));
    float ovAlpha = stSaturate(max(ovSrgb.r, max(ovSrgb.g, ovSrgb.b)) * 0.84);
    if (ovAlpha <= 0.005) {
        discard;
    }
    fragColor = vec4(stSanitize(ovSrgb), ovAlpha);
}
