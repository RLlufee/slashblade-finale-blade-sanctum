#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_tooltip_lib.glsl>

// =================================================================================================
// 湮灭之刃掌中终端 Pass 4：1 SA + 6 SE 全屏空间变形与现实蓝图删档后处理（读取全屏拷贝，零自采样）
//   LawType:
//     1 = SA 空间破碎·万象裂隙（双环炮阵 + 多面体棱镜全屏碎裂错位 + 紫金超新星散射）
//     2 = SE 断空·瞬狱终闪（4 道锐利冰青空间切线连带玻璃与全屏错位滑移 + 合缝闪光）
//     3 = SE 裂界·因果伤痕（芯片锚点神威对数螺旋引力涡眼吸扯扭曲全屏）
//     4 = SE 因果坍缩·时空裂痕（4 道悬停锯齿时空狭缝，内部透出星渊与金色纵瞳）
//     5 = SE 归墟回响·因果反噬（芯片黑金薄膜干涉偏折六芒镜 + 弧形因果光轨击穿棱镜舱）
//     6 = SE 幻影审判·千刃星流（12 枚黑曜紫晶飞刃沿对数弧线环绕面板追猎齐刺）
//     7 = SE 虚无权域·万象湮灭（拉普拉斯极简黑白蓝图球形删档 + [REDACTED] + CRT 水平白线归零）
// =================================================================================================

uniform sampler2D Sampler0; // screenSliceCopy（整屏拷贝快照）
uniform sampler2D Sampler1; // 64x64 蓝噪声

uniform vec2 OutSize;
uniform vec4 LawMeta;       // x=lawType(1..7), y=lawProg(0..1), z=lawInten(0..1), w=lawSeed
uniform vec4 LawOrigin;     // xy=触发芯片中心像素(GL Y-up), zw=主方向
uniform vec4 PanelCenterPx; // xy=主面板中心像素, zw=主面板半宽高像素
uniform vec4 PodCenterPx;   // xy=观测舱中心像素, z=观测舱半径像素, w=podEnabled
uniform vec4 ScreenMeta;    // x=timeSec, y=guiScale, z=masterAlpha, w=0

in vec2 texCoord;
out vec4 fragColor;

// 3x3 亮度边缘检测（用于虚无权域真实建筑/界面白线蓝图提取）
float evalScreenLaplaceEdge(vec2 uv, vec2 px) {
    vec3 lumaW = vec3(0.299, 0.587, 0.114);
    float c  = dot(textureLod(Sampler0, uv, 0.0).rgb, lumaW);
    float l  = dot(textureLod(Sampler0, uv + vec2(-px.x, 0.0), 0.0).rgb, lumaW);
    float r  = dot(textureLod(Sampler0, uv + vec2( px.x, 0.0), 0.0).rgb, lumaW);
    float u  = dot(textureLod(Sampler0, uv + vec2(0.0,  px.y), 0.0).rgb, lumaW);
    float d  = dot(textureLod(Sampler0, uv + vec2(0.0, -px.y), 0.0).rgb, lumaW);
    float gx = abs(r - l);
    float gy = abs(u - d);
    float lap = abs(4.0 * c - (l + r + u + d));
    return stSaturate((gx + gy) * 1.9 + lap * 1.6);
}

void main() {
    int lawType = clamp(int(LawMeta.x + 0.5), 0, 7);
    float prog = stSaturate(LawMeta.y);
    float inten = stSaturate(LawMeta.z);
    float masterAlpha = stSaturate(ScreenMeta.z);
    if (lawType <= 0 || inten <= 0.002 || masterAlpha <= 0.002) {
        fragColor = vec4(0.0);
        return;
    }

    vec2 invOut = 1.0 / max(OutSize, vec2(1.0));
    vec2 pPx = texCoord * OutSize;
    float guiScale = max(ScreenMeta.y, 1.0);
    float timeSec = ScreenMeta.x;
    float seed = LawMeta.w;
    vec2 origin = LawOrigin.xy;

    vec3 baseSample = textureLod(Sampler0, texCoord, 0.0).rgb;
    vec3 outRgb = baseSample;
    float outAlpha = 0.0;

    if (lawType == 1) {
        // ── 1. SA「空间破碎·万象裂隙」：双环炮阵 + 多面体镜面碎裂折射 + 紫金超新星散射 ──
        float charge = smoothstep(0.0, 0.34, prog) * (1.0 - smoothstep(0.42, 0.54, prog));
        float burst = smoothstep(0.32, 0.44, prog) * (1.0 - smoothstep(0.76, 1.0, prog));
        vec2 rel = pPx - PanelCenterPx.xy;
        float dist = length(rel);
        float maxR = length(PanelCenterPx.zw) * 2.35;

        //  Voronoi/多面体镜面碎块折射偏移
        vec2 cell = floor((pPx - PanelCenterPx.xy) / max(58.0 * guiScale, 42.0));
        float h1 = abHash12(cell + vec2(seed, 3.1));
        float h2 = abHash12(cell + vec2(7.4, seed));
        vec2 shardDir = normalize(vec2(h1 - 0.5, h2 - 0.5) + vec2(1.0e-4));
        float waveR = burst * maxR * 1.35;
        float ringMask = exp(-abs(dist - waveR) / max(82.0 * guiScale, 42.0));
        vec2 offPx = shardDir * (22.0 * guiScale * burst * (0.35 + 0.65 * ringMask) * inten);
        vec2 uvR = clamp(texCoord + offPx * 1.18 * invOut, vec2(0.002), vec2(0.998));
        vec2 uvG = clamp(texCoord + offPx * invOut,        vec2(0.002), vec2(0.998));
        vec2 uvB = clamp(texCoord + offPx * 0.82 * invOut, vec2(0.002), vec2(0.998));
        vec3 fracCol = vec3(
            textureLod(Sampler0, uvR, 0.0).r,
            textureLod(Sampler0, uvG, 0.0).g,
            textureLod(Sampler0, uvB, 0.0).b
        );

        // 双环魔导炮法阵
        vec3 ring1 = abEvalCausalSeal(rel, maxR * (0.48 + 0.14 * charge), timeSec * 1.8, 1.8 * guiScale);
        vec3 ring2 = abEvalCausalSeal(rel, maxR * (0.72 + 0.12 * charge), -timeSec * 2.4, 1.3 * guiScale);
        float shardEdge = exp(-abs(fract((pPx.x * 0.013 + pPx.y * 0.009) + h1) - 0.5) * 42.0) * ringMask * burst;
        vec3 fxAdd = vec3(1.00, 0.74, 0.28) * (ring1.x * charge * 0.95)
                   + vec3(0.25, 0.90, 1.00) * (ring2.x * charge * 0.85)
                   + mix(vec3(0.62, 0.24, 1.00), vec3(0.94, 0.30, 0.86), h2) * (ringMask * burst * 0.55)
                   + vec3(0.96, 0.98, 1.00) * shardEdge * 0.75;

        outRgb = fracCol + fxAdd * inten;
        outAlpha = stSaturate((burst * 0.92 + charge * 0.78) * inten * masterAlpha);

    } else if (lawType == 2) {
        // ── 2. SE「断空·瞬狱终闪」：4 道锐利冰青空间切线连带整屏错位滑移 + 合缝闪光 ──
        float shiftEnv = smoothstep(0.14, 0.32, prog) * (1.0 - smoothstep(0.70, 0.92, prog));
        float snapFlash = exp(-abs(prog - 0.76) * 26.0);
        vec2 totalShift = vec2(0.0);
        float cutGlow = 0.0;
        float cutCore = 0.0;
        for (int i = 0; i < 4; i++) {
            float fi = float(i);
            float appear = smoothstep(fi * 0.06, fi * 0.06 + 0.12, prog) * (1.0 - smoothstep(0.80, 1.0, prog));
            float ang = -0.62 + fi * 0.58 + sin(seed + fi * 1.9) * 0.22;
            vec2 dir = vec2(cos(ang), sin(ang));
            vec2 norm = vec2(-dir.y, dir.x);
            vec2 anchor = mix(origin, PanelCenterPx.xy, 0.45) + norm * ((fi - 1.5) * 56.0 * guiScale);
            float sd = dot(pPx - anchor, norm);
            float side = sign(sd);
            totalShift += dir * (side * (9.5 + fi * 2.5) * guiScale * shiftEnv * appear);
            float lineCore = exp(-abs(sd) / max(1.5 * guiScale, 1.0)) * appear;
            float lineHalo = exp(-abs(sd) / max(9.0 * guiScale, 5.0)) * appear;
            cutCore = max(cutCore, lineCore);
            cutGlow += lineHalo * 0.36;
        }
        vec2 sampleUv = clamp(texCoord + totalShift * invOut * inten, vec2(0.002), vec2(0.998));
        vec3 shifted = textureLod(Sampler0, sampleUv, 0.0).rgb;
        // 缝隙处露出极夜虚空暗腔与极锐冰青锋刃
        vec3 riftCol = vec3(0.02, 0.006, 0.05) + vec3(0.25, 0.92, 1.00) * (cutGlow + cutCore * 1.35)
                     + vec3(0.96, 0.99, 1.00) * (cutCore * (0.65 + snapFlash * 1.2));
        outRgb = mix(shifted, shifted * 0.65 + riftCol, stSaturate(cutGlow + cutCore * 0.85));
        outAlpha = stSaturate((shiftEnv * 0.96 + cutGlow + snapFlash * 0.8) * inten * masterAlpha);

    } else if (lawType == 3) {
        // ── 3. SE「裂界·因果伤痕（神威）」：芯片锚点神威对数螺旋引力涡眼吸扯全屏 ──
        float env = smoothstep(0.0, 0.22, prog) * (1.0 - smoothstep(0.76, 1.0, prog));
        float snap = exp(-abs(prog - 0.72) * 22.0);
        vec2 rel = pPx - origin;
        float r = length(rel);
        float maxR = max(210.0 * guiScale, 140.0);
        float influence = exp(-(r * r) / (maxR * maxR * 0.48)) * env * inten;
        float swirlAng = (4.6 * influence) / (0.28 + r / maxR);
        vec2 twisted = abRot2(swirlAng) * rel * mix(1.0, 0.52, influence * 0.85);
        vec2 sampleUv = clamp((origin + twisted) * invOut, vec2(0.002), vec2(0.998));
        vec3 warped = textureLod(Sampler0, sampleUv, 0.0).rgb;
        float coreDark = exp(-r / max(24.0 * guiScale, 14.0)) * env;
        float rimGlow = exp(-abs(r - 32.0 * guiScale * (1.0 - 0.35 * prog)) / max(7.0 * guiScale, 4.0)) * env;
        // 对数螺旋丝纹
        float ang = stSafeAtan(rel.y, rel.x);
        float spiral = stSafePow(0.5 + 0.5 * sin(ang * 4.0 + log(max(r, 2.0)) * 5.2 - timeSec * 5.5), 4.0) * influence;
        outRgb = warped * (1.0 - coreDark * 0.92)
               + vec3(0.62, 0.24, 1.00) * (spiral * 0.68)
               + vec3(0.94, 0.30, 0.86) * (rimGlow * (0.75 + snap * 0.9))
               + vec3(0.25, 0.90, 1.00) * (rimGlow * 0.45);
        outAlpha = stSaturate((influence * 1.35 + coreDark + rimGlow) * inten * masterAlpha);

    } else if (lawType == 4) {
        // ── 4. SE「因果坍缩·时空裂痕」：4 道悬停锯齿时空狭缝透出星渊与金色纵瞳 ──
        float openEnv = smoothstep(0.0, 0.24, prog) * (1.0 - smoothstep(0.78, 1.0, prog));
        vec3 accum = baseSample;
        float maskTotal = 0.0;
        for (int i = 0; i < 4; i++) {
            float fi = float(i);
            float ang = (fi - 1.5) * 0.52 + sin(seed + fi * 2.3) * 0.35;
            vec2 offset = vec2(cos(fi * 1.7 + seed), sin(fi * 2.1 - seed)) * (96.0 * guiScale);
            vec2 center = mix(origin, PanelCenterPx.xy, 0.55) + offset;
            vec2 lp = abRot2(-ang) * (pPx - center);
            float halfLen = (68.0 + 22.0 * sin(fi * 3.1)) * guiScale * openEnv;
            float jag = sin(lp.x * 0.08 + fi * 4.0) * 4.5 * guiScale;
            float slitW = (11.0 * guiScale * openEnv) * stSaturate(1.0 - (lp.x * lp.x) / max(halfLen * halfLen, 1.0));
            float distToSlit = abs(lp.y - jag) - slitW;
            if (abs(lp.x) < halfLen * 1.15 && distToSlit < 18.0 * guiScale) {
                float inside = 1.0 - smoothstep(-1.5 * guiScale, 1.5 * guiScale, distToSlit);
                float edge = exp(-abs(distToSlit) / max(2.2 * guiScale, 1.2));
                // 狭缝内深渊 + 金色纵瞳
                float eyePupil = exp(-length(vec2(lp.x / max(4.5 * guiScale, 2.0), (lp.y - jag) / max(9.5 * guiScale, 4.0))) * 1.8);
                vec3 slitCol = vec3(0.015, 0.004, 0.04)
                             + vec3(0.62, 0.24, 1.00) * 0.25
                             + vec3(1.00, 0.78, 0.30) * eyePupil * 1.15;
                accum = mix(accum, slitCol, inside * 0.94);
                accum += mix(vec3(0.94, 0.30, 0.86), vec3(0.25, 0.90, 1.00), 0.5) * edge * 0.85;
                maskTotal = max(maskTotal, stSaturate(inside + edge));
            }
        }
        outRgb = accum;
        outAlpha = stSaturate(maskTotal * openEnv * inten * masterAlpha);

    } else if (lawType == 5) {
        // ── 5. SE「归墟回响·因果反噬」：芯片黑金偏折六芒镜 + 弧形因果光轨击穿棱镜舱 ──
        float shieldEnv = smoothstep(0.0, 0.16, prog) * (1.0 - smoothstep(0.74, 1.0, prog));
        vec2 target = (PodCenterPx.w > 0.5) ? PodCenterPx.xy : PanelCenterPx.xy;
        vec2 midCtrl = (origin + target) * 0.5 + vec2(0.0, 96.0 * guiScale);

        // 偏折六芒镜面（芯片位置）
        vec2 sRel = pPx - origin;
        float sRadius = 46.0 * guiScale * (0.65 + 0.35 * shieldEnv);
        vec3 hexMirror = abEvalCausalSeal(sRel, sRadius, timeSec * 1.4, 1.4 * guiScale);
        float hexDisc = 1.0 - smoothstep(sRadius * 0.96, sRadius * 1.04, length(sRel));

        // 弧形二次贝塞尔因果光轨（采样 10 段折线）
        float beamProg = stSaturate((prog - 0.16) / 0.42);
        float beamFade = 1.0 - smoothstep(0.68, 1.0, prog);
        float minBeamD = 1.0e5;
        vec2 prevPt = origin;
        for (int s = 1; s <= 10; s++) {
            float t = (float(s) / 10.0) * beamProg;
            float omt = 1.0 - t;
            vec2 pt = omt * omt * origin + 2.0 * omt * t * midCtrl + t * t * target;
            minBeamD = min(minBeamD, abSdSeg(pPx, prevPt, pt));
            prevPt = pt;
        }
        float beamCore = exp(-minBeamD / max(2.2 * guiScale, 1.4)) * beamFade * step(0.16, prog);
        float beamHalo = exp(-minBeamD / max(11.0 * guiScale, 6.0)) * beamFade * step(0.16, prog);

        // 命中棱镜舱激起弹性涟漪环
        float hitProg = stSaturate((prog - 0.54) / 0.46);
        float hitR = hitProg * 140.0 * guiScale;
        float hitRing = exp(-abs(length(pPx - target) - hitR) / max(6.0 * guiScale, 3.0)) * (1.0 - hitProg) * step(0.54, prog);

        vec3 fx = vec3(1.00, 0.76, 0.30) * (hexMirror.x * shieldEnv * 1.15 + beamCore * 1.35 + hitRing * 0.9)
                + vec3(0.62, 0.24, 1.00) * (hexDisc * shieldEnv * 0.28 + beamHalo * 0.55)
                + vec3(0.25, 0.90, 1.00) * (hexMirror.y * shieldEnv * 0.72 + hitRing * 0.55);
        outRgb = baseSample + fx * inten;
        outAlpha = stSaturate((hexDisc * 0.55 * shieldEnv + hexMirror.x * shieldEnv + beamCore + beamHalo * 0.6 + hitRing) * inten * masterAlpha);

    } else if (lawType == 6) {
        // ── 6. SE「幻影审判·千刃星流」：12 枚黑曜紫晶飞刃环绕追猎并在中心骤缩齐刺 ──
        float env = smoothstep(0.0, 0.14, prog) * (1.0 - smoothstep(0.84, 1.0, prog));
        vec2 focus = mix(PanelCenterPx.xy, origin, 0.35);
        float baseOrbit = max(length(PanelCenterPx.zw) * 0.95, 110.0 * guiScale);
        float converge = smoothstep(0.54, 0.78, prog);
        vec3 bladesCol = vec3(0.0);
        float bladesA = 0.0;
        for (int i = 0; i < 12; i++) {
            float fi = float(i);
            float ang = fi * (ST_TAU / 12.0) + prog * 4.8 + seed;
            float orbitR = mix(baseOrbit * (0.82 + 0.25 * sin(fi * 2.1)), 12.0 * guiScale, converge);
            vec2 pos = focus + vec2(cos(ang), sin(ang)) * orbitR;
            vec2 dir = normalize(mix(vec2(-sin(ang), cos(ang)), focus - pos, converge * 0.85) + vec2(1.0e-4));
            vec2 rel = pPx - pos;
            float along = dot(rel, dir);
            float across = dot(rel, vec2(-dir.y, dir.x));
            // 细长棱晶剑形
            float bladeD = length(vec2(along / max(22.0 * guiScale, 12.0), across / max(3.6 * guiScale, 2.0)));
            float bladeMask = 1.0 - smoothstep(0.75, 1.05, bladeD);
            float trail = exp(-abSdSeg(pPx, pos, pos - dir * (48.0 * guiScale)) / max(1.8 * guiScale, 1.1)) * 0.45;
            vec3 c = (i % 3 == 0) ? vec3(1.00, 0.76, 0.30) : ((i % 2 == 0) ? vec3(0.25, 0.90, 1.00) : vec3(0.62, 0.24, 1.00));
            bladesCol += (mix(vec3(0.04, 0.01, 0.09), c, 0.55) * bladeMask + c * (trail + exp(-abs(bladeD - 0.92) * 9.0) * 0.6));
            bladesA = max(bladesA, stSaturate(bladeMask + trail));
        }
        outRgb = baseSample + bladesCol * env * inten;
        outAlpha = stSaturate(bladesA * env * inten * masterAlpha);

    } else if (lawType == 7) {
        // ── 7. SE「虚无权域·万象湮灭」：极简纯黑瓷白蓝图球形删档 + [REDACTED] + CRT 归零 ──
        float maxR = length(OutSize) * 0.72;
        float sweepR = smoothstep(0.0, 0.44, prog) * maxR;
        float restoreR = smoothstep(0.80, 1.0, prog) * maxR;
        float dist = length(pPx - origin);
        float inRestore = (prog > 0.80)
            ? smoothstep(restoreR - 10.0 * guiScale, restoreR + 10.0 * guiScale, dist)
            : 1.0;
        float inDomain = (1.0 - smoothstep(sweepR - 8.0 * guiScale, sweepR + 8.0 * guiScale, dist)) * inRestore;
        float waveFront = exp(-abs(dist - sweepR) / max(5.5 * guiScale, 3.0)) * step(prog, 0.52);
        float restoreFront = exp(-abs(dist - restoreR) / max(6.5 * guiScale, 3.5)) * step(0.78, prog);

        // 实时提取整屏瓷白建筑线稿（100% 纯黑瓷白苍银，0% 杂色）
        float edge = evalScreenLaplaceEdge(texCoord, invOut * max(guiScale * 0.8, 1.0));
        float gridStep = max(28.0 * guiScale, 20.0);
        vec2 gPos = abs(fract((pPx - origin) / gridStep + 0.5) - 0.5) * gridStep;
        float gridLine = exp(-min(gPos.x, gPos.y) / max(0.8 * guiScale, 0.7)) * 0.14;

        // 悬浮 [REDACTED] 漆黑删档条
        vec2 rRel = pPx - origin;
        float redactBox = abSdSquircle(rRel, vec2(84.0 * guiScale, 11.0 * guiScale), 1.5 * guiScale, 4.0);
        float redactFill = (1.0 - smoothstep(-1.0, 1.0, redactBox)) * smoothstep(0.20, 0.34, prog) * (1.0 - smoothstep(0.62, 0.72, prog));
        float redactEdge = exp(-abs(redactBox) / max(1.2 * guiScale, 0.9)) * smoothstep(0.20, 0.34, prog) * (1.0 - smoothstep(0.62, 0.72, prog));

        vec3 bpScreen = vec3(0.005, 0.006, 0.008) + vec3(0.95, 0.98, 1.00) * stSaturate(edge * 1.15 + gridLine);
        bpScreen = mix(bpScreen, vec3(0.0), redactFill * 0.96) + vec3(0.96, 0.98, 1.00) * redactEdge;

        // 0.62..0.80 现代 CRT 关机归零（纵向压扁为极亮水平白线 → 横向塌缩为一点白核）
        float crtT = stSaturate((prog - 0.60) / 0.18);
        if (prog >= 0.60 && prog <= 0.82) {
            float hShrink = mix(1.0, 0.008, smoothstep(0.0, 0.62, crtT));
            float wShrink = mix(1.0, 0.012, smoothstep(0.55, 1.0, crtT));
            vec2 cn = (pPx - origin) / max(OutSize * 0.5, vec2(1.0));
            float crtLine = exp(-abs(cn.y) / max(hShrink * 0.25, 0.003))
                          * smoothstep(wShrink * 1.15, wShrink * 0.65, abs(cn.x));
            float crtDot = exp(-length(cn) / max(0.016, 0.006)) * smoothstep(0.65, 1.0, crtT);
            bpScreen = mix(bpScreen, vec3(0.0), smoothstep(0.0, 0.45, crtT))
                     + vec3(0.98, 0.99, 1.00) * (crtLine * 1.15 + crtDot * 1.45);
        }

        // 波前反相撕裂闪锋 + 苍银现实重绘环
        vec3 finalVoid = mix(baseSample, bpScreen, inDomain)
                       + (vec3(1.0) - baseSample) * (waveFront * 0.72)
                       + vec3(0.84, 0.90, 0.98) * (restoreFront * 0.88);
        outRgb = finalVoid;
        outAlpha = stSaturate((inDomain * 0.94 + waveFront + restoreFront) * inten * masterAlpha);
    }

    float dither = (textureLod(Sampler1, pPx / 64.0, 0.0).r - 0.5) / 255.0;
    fragColor = vec4(stSanitize(outRgb + vec3(dither)), outAlpha);
}
