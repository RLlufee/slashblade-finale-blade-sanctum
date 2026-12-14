#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// 圣物级 GUI 星海光环 & 4/8 芒钻石星辉片元着色器（Step 3.6）
//   - Underlay（HaloParams.x < 0.5 · st_gui_halo.json 预乘 ONE, 1-SRC_ALPHA · 24×24）：
//       深邃极夜圆盘底幕 + 旋转双臂星海星云（r>=0.96 严格羽化归 0，绝无方形硬边截断！）+
//       外星青 24 格逆旋微游标环 + 内星金 12 宫顺旋微游标环与 4 象限锚点 + 4 颗绕行微星；
//   - Overlay（HaloParams.x >= 0.5 · st_gui_halo_overlay.json 真加法 SRC_ALPHA, ONE · 18×18）：
//       沿刀体对角线呼吸闪烁的 8 芒宝石主星 + 4 芒天文星金副星 + 周期性斜向棱镜扫光。
// =================================================================================================
uniform float StTime;
uniform vec4 HaloParams; // x=passMode(0=underlay, 1=overlay), y=phase(0..1), z=relicPulse(0..1), w=alphaScale

in vec2 texCoord0;

out vec4 fragColor;

float evalGuiStar(vec2 p, vec2 center, float size, float rotAngle, bool eightPoint) {
    vec2 d = (p - center) / max(size, 0.02);
    vec2 rd = stRot2(rotAngle) * d;
    float r2 = dot(rd, rd);
    if (r2 > 2.4) {
        return 0.0;
    }
    float core = exp(-r2 * 18.0);
    float s4 = exp(-abs(rd.y) * 18.0 - abs(rd.x) * 2.8) + exp(-abs(rd.x) * 18.0 - abs(rd.y) * 2.8);
    float sig = core * 1.35 + s4 * 0.72;
    if (eightPoint) {
        vec2 diag = vec2(rd.x + rd.y, rd.x - rd.y) * 0.70710678;
        float s8 = exp(-abs(diag.y) * 22.0 - abs(diag.x) * 4.4) + exp(-abs(diag.x) * 22.0 - abs(diag.y) * 4.4);
        sig += s8 * 0.42;
    }
    return sig * max(1.0 - sqrt(r2) * 0.65, 0.0);
}

void main() {
    vec2 p = texCoord0 * 2.0 - 1.0;
    float r = length(p);
    float a = stSafeAtan(p.y, p.x);

    bool isOverlay = HaloParams.x >= 0.5;
    float phase = stSaturate(HaloParams.y);
    float pulse = stSaturate(HaloParams.z);
    float alphaScale = stSaturate(HaloParams.w);

    vec3 phCyan   = stPhaseNebulaCyan(phase);
    vec3 phViolet = stPhaseNebulaViolet(phase);
    vec3 phRose   = stPhaseNebulaRose(phase);
    vec3 phGold   = stPhaseAstroGold(phase);
    vec3 phWhite  = stPhaseStarWhite(phase);
    vec3 phAbyss  = stPhaseAbyss(phase);

    if (!isOverlay) {
        // ── Underlay（24×24 羽化圆形极夜星海 Halo + 双反向微游标天文环） ──
        float circleEnv = 1.0 - smoothstep(0.56, 0.96, r);
        if (circleEnv <= 0.002) {
            discard;
        }
        float breath = 0.86 + 0.14 * sin(StTime * 2.2) + pulse * 0.24;

        // 1. 深邃极夜圆盘核心（把浅灰原版槽位瞬间压出高贵宇宙对比底色）
        float abyssDisc = exp(-r * r * 3.15) * (0.72 + 0.14 * pulse);

        // 2. 双旋臂星云涡旋 + 2D 有机微噪
        vec2 rotP = stRot2(-StTime * 0.34) * p;
        float n1 = stNoise2(rotP * 4.2 + vec2(StTime * 0.18, -StTime * 0.14));
        float n2 = stNoise2(rotP * 8.4 - vec2(n1 * 1.4, StTime * 0.22));
        float spiralA = 0.5 + 0.5 * cos(a * 2.0 - r * 5.6 + StTime * 1.15 + n1 * 1.3);
        float spiralB = 0.5 + 0.5 * cos(a * 3.0 + r * 4.2 - StTime * 0.85 + n2 * 1.1);
        float nebBand = smoothstep(0.16, 0.44, r) * circleEnv;

        vec3 nebCol = phCyan * (stSafePow(spiralA, 2.2) * 0.56 * nebBand)
            + phViolet * (stSafePow(spiralB, 2.0) * 0.62 * nebBand)
            + phRose * (smoothstep(0.42, 0.88, n2) * spiralA * 0.28 * nebBand);

        // 3. 外环（r=0.76）：切伦科夫冰青 24 格逆旋精密游标微环
        float outerRing = exp(-pow((r - 0.76) / 0.022, 2.0));
        float outerTicks = smoothstep(0.55, 0.92, cos((a + StTime * 0.48) * 24.0))
            * exp(-pow((r - 0.76) / 0.056, 2.0));

        // 4. 内环（r=0.58）：天文星金 12 宫顺旋微环 + 4 象限宝石锚点
        float innerRing = exp(-pow((r - 0.58) / 0.018, 2.0));
        float innerTicks = smoothstep(0.62, 0.94, cos((a - StTime * 0.64) * 12.0))
            * exp(-pow((r - 0.58) / 0.048, 2.0));
        float cardinal4 = stSafePow(0.5 + 0.5 * cos((a - StTime * 0.64) * 4.0), 14.0)
            * exp(-pow((r - 0.58) / 0.068, 2.0));

        // 5. 4 颗绕行微星点
        float orbitStars = 0.0;
        for (int i = 0; i < 4; i++) {
            float ang = StTime * (0.72 + float(i) * 0.14) + float(i) * (ST_TAU * 0.25);
            vec2 sp = vec2(cos(ang), sin(ang)) * (0.67 + 0.05 * sin(StTime * 1.9 + float(i)));
            orbitStars += exp(-dot(p - sp, p - sp) * 260.0) * (0.65 + 0.35 * sin(StTime * 4.2 + float(i) * 2.1));
        }

        vec3 ringCol = phCyan * (outerRing * 0.48 + outerTicks * 0.38)
            + phGold * (innerRing * 0.36 + innerTicks * 0.44 + cardinal4 * 0.88)
            + phWhite * (orbitStars * 0.92 + cardinal4 * 0.34);

        vec3 haloRgb = phAbyss * 2.4 + (nebCol + ringCol) * breath;
        // 转换至 sRGB 域并保持高雅宝石色度（GUI 槽位直接处于 sRGB 渲染目标）
        vec3 srgbCol = stLinearToSrgb(stSoftKneeClamp(haloRgb, 0.36));

        float ringAlpha = stSaturate(outerRing * 0.52 + outerTicks * 0.32 + innerRing * 0.44 + innerTicks * 0.34 + cardinal4 * 0.62 + orbitStars * 0.55);
        float nebAlpha = stSaturate((spiralA * 0.36 + spiralB * 0.34) * nebBand * 0.78);
        float outA = stSaturate((abyssDisc + nebAlpha * (1.0 - abyssDisc * 0.45) + ringAlpha * 0.72) * circleEnv * alphaScale);
        if (outA <= 0.003) {
            discard;
        }
        fragColor = vec4(stSanitize(srgbCol * outA), outA);
        return;
    }

    // ── Overlay（18×18 刀体表层呼吸 4/8 芒钻石星辉 + 对角棱镜流光，绝不遮挡堆叠数字） ──
    float softClip = 1.0 - smoothstep(0.62, 0.96, r);
    if (softClip <= 0.002) {
        discard;
    }

    float t = StTime;
    float breathA = 0.50 + 0.50 * sin(t * 2.7 + 0.4);
    float breathB = 0.50 + 0.50 * sin(t * 3.3 + 2.5);
    float breathC = 0.50 + 0.50 * sin(t * 4.1 + 4.3);

    vec2 c1 = vec2(-0.34 + 0.05 * sin(t * 1.1),  0.34 + 0.05 * cos(t * 1.3));
    vec2 c2 = vec2( 0.36 + 0.05 * cos(t * 1.2), -0.30 + 0.05 * sin(t * 1.0));
    vec2 c3 = vec2( 0.08 + 0.06 * sin(t * 1.7),  0.10 + 0.06 * cos(t * 1.5));

    float star1 = evalGuiStar(p, c1, 0.25 + 0.04 * breathA,  t * 0.28, true)  * (0.58 + 0.42 * breathA);
    float star2 = evalGuiStar(p, c2, 0.20 + 0.03 * breathB, -t * 0.34, false) * (0.52 + 0.48 * breathB);
    float star3 = evalGuiStar(p, c3, 0.13 + 0.02 * breathC,  t * 0.45, false) * (0.35 + 0.65 * breathC * breathC);

    // 每 3.4 秒一道细腻斜向棱镜扫光掠过刀体
    float sweepPhase = fract(t * 0.294) * 3.4 - 1.2;
    float diagCoord = (p.x + p.y) * 0.70710678;
    float sheen = exp(-pow((diagCoord - sweepPhase) / 0.14, 2.0)) * smoothstep(0.88, 0.12, r) * 0.34;

    vec3 colLin = mix(phCyan, phWhite, stSaturate(star1 * 0.55)) * (star1 * 0.92)
        + mix(phGold, phWhite, stSaturate(star2 * 0.45)) * (star2 * 0.84)
        + mix(phRose, phWhite, 0.52) * (star3 * 0.72)
        + mix(phCyan, phGold, 0.38) * sheen;
    colLin *= (1.0 + pulse * 0.35) * softClip;

    vec3 outSrgb = stLinearToSrgb(stSoftKneeClamp(colLin, 0.30));
    float outAlpha = stSaturate(max(max(outSrgb.r, outSrgb.g), outSrgb.b) * alphaScale * 0.92);
    if (outAlpha <= 0.004) {
        discard;
    }
    fragColor = vec4(stSanitize(outSrgb), outAlpha);
}
