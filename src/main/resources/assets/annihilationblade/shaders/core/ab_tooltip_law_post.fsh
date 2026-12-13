#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_tooltip_lib.glsl>

// =================================================================================================
// 湮灭之刃掌中终端 Pass Z4：1 SA + 6 SE 全屏空间变形与现实蓝图删档后处理（读取全屏拷贝，零自采样）
//   - 统一冷冽刀身主材质色板（空间冰青 × 电光湛蓝 × 皇家靛紫 × 极克制裂界洋红 × 炽星银白），
//     虚无权域严格遵循 100% 纯黑瓷白蓝图域。
//   LawType:
//     1 = SA 空间破碎·万象裂隙（双环炮阵 + 多面体棱镜全屏碎裂错位 + 冰青靛紫超新星散射）
//     2 = SE 断空·瞬狱终闪（4 道锐利冰青空间切线连带全屏错位滑移 + 合缝闪光）
//     3 = SE 裂界·因果伤痕（芯片锚点神威对数螺旋引力涡眼吸扯扭曲全屏）
//     4 = SE 因果坍缩·时空裂痕（4 道悬停锯齿时空狭缝，内部透出星渊与银青纵瞳）
//     5 = SE 归墟回响·因果反噬（芯片电光冰青偏折六芒镜 + 弧形因果光轨击穿黑洞中心）
//     6 = SE 幻影审判·千刃星流（12 枚黑曜紫青飞刃沿对数弧线环绕面板追猎齐刺）
//     7 = SE 虚无权域·万象湮灭（拉普拉斯极简黑白蓝图球形删档 + [REDACTED] + CRT 水平白线归零）
// =================================================================================================

uniform sampler2D Sampler0; // screenCopy（整屏拷贝快照）
uniform sampler2D Sampler1; // 64x64 蓝噪声

uniform vec2 OutSize;
uniform vec4 LawMeta;       // x=lawType(1..7), y=lawProg(0..1), z=lawInten(0..1), w=lawSeed
uniform vec4 LawOrigin;     // xy=触发芯片中心像素(GL Y-up), zw=主方向
uniform vec4 PanelCenterPx; // xy=主面板中心像素, zw=主面板半宽高像素
uniform vec4 PodCenterPx;   // xy=黑洞视界中心像素, z=参考半径像素, w=enabled
uniform vec4 ScreenMeta;    // x=timeSec, y=guiScale, z=masterAlpha, w=0

in vec2 texCoord;
out vec4 fragColor;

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

    vec3 cCyan   = vec3(0.20, 0.90, 1.00);
    vec3 cBlue   = vec3(0.16, 0.48, 1.00);
    vec3 cIndigo = vec3(0.48, 0.24, 1.00);
    vec3 cMag    = vec3(0.92, 0.24, 0.80);
    vec3 cWhite  = vec3(0.95, 0.98, 1.00);

    vec3 baseSample = textureLod(Sampler0, texCoord, 0.0).rgb;
    vec3 outRgb = baseSample;
    float outAlpha = 0.0;

    if (lawType == 1) {
        // ── 1. SA「空间破碎·万象裂隙」：双环炮阵 + 多面体镜面碎裂折射 + 冰青靛紫超新星散射 ──
        float charge = smoothstep(0.0, 0.34, prog) * (1.0 - smoothstep(0.42, 0.54, prog));
        float burst = smoothstep(0.32, 0.44, prog) * (1.0 - smoothstep(0.76, 1.0, prog));
        vec2 rel = pPx - PanelCenterPx.xy;
        float dist = length(rel);
        float maxR = length(PanelCenterPx.zw) * 2.35;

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

        vec3 ring1 = abEvalCausalSeal(rel, maxR * (0.48 + 0.14 * charge), timeSec * 1.8, 1.8 * guiScale);
        vec3 ring2 = abEvalCausalSeal(rel, maxR * (0.72 + 0.12 * charge), -timeSec * 2.4, 1.3 * guiScale);
        float shardEdge = exp(-abs(fract((pPx.x * 0.013 + pPx.y * 0.009) + h1) - 0.5) * 42.0) * ringMask * burst;
        vec3 fxAdd = cIndigo * (ring1.x * charge * 0.95)
                   + cCyan * (ring2.x * charge * 0.90)
                   + mix(cBlue, cMag, h2 * 0.65) * (ringMask * burst * 0.55)
                   + cWhite * (shardEdge * 0.78);

        outRgb = fracCol + fxAdd * inten;
        outAlpha = stSaturate((burst * 0.92 + charge * 0.78) * inten * masterAlpha);

    } else if (lawType == 2) {
        // ── 2. SE「断空·瞬狱终闪」：主斩线破界错位滑移 + 视界黑心与入射侧真刀退让 + 屏幕边缘零折钩 + 合缝闪光 ──
        float shiftEnv = smoothstep(0.14, 0.32, prog) * (1.0 - smoothstep(0.70, 0.92, prog));
        float slashFlash = smoothstep(0.03, 0.12, prog) * (1.0 - smoothstep(0.16, 0.28, prog));
        float snapFlash = exp(-abs(prog - 0.76) * 26.0);
        vec2 podCenter = (PodCenterPx.w > 0.5) ? PodCenterPx.xy : PanelCenterPx.xy;
        float podRefR = max(PodCenterPx.z, 80.0 * guiScale);
        vec2 relPod = pPx - podCenter;
        float podNormR = length(relPod) / podRefR;

        // 距离屏幕四边 4.5% 内平滑收束像素错位与边线，彻底消除贴边 clamp 产生的 90° L 形直角折钩
        float edgeMargin = min(min(texCoord.x, 1.0 - texCoord.x), min(texCoord.y, 1.0 - texCoord.y));
        float screenEdgeFade = smoothstep(0.004, 0.052, edgeMargin);

        vec2 mainDir = normalize(LawOrigin.zw + vec2(1.0e-4, 0.0));
        // 入射侧（alongPod < 0）在刀体悬停/沉入期间主动退让 2D 白光束，避免粗白线盖住真实三维紫晶刀柄与圆环刀镡！
        float alongPod = dot(relPod, mainDir) / podRefR;
        float bladeCorridor = smoothstep(0.05, -0.35, alongPod) * (1.0 - smoothstep(1.35, 1.85, -alongPod));
        float bladePresent = smoothstep(0.02, 0.12, prog) * (1.0 - smoothstep(0.66, 0.76, prog));
        float bladeYield = 1.0 - bladeCorridor * bladePresent * 0.88;

        // 核心区已由 Z1 黑洞测地线错位与碎镜刚体切瓣分离承担，外围施加屏幕错位以避免二次腰斩刀体与文字
        float outerShiftGate = smoothstep(0.56, 1.26, podNormR) * screenEdgeFade * mix(1.0, 0.25, bladeCorridor * bladePresent);
        // 断口展开期间退让中心粗光束，清晰显露事件视界黑心断层、光子环断点与三维刀体剪影
        float centerLineGate = mix(smoothstep(0.42, 0.94, podNormR) * bladeYield, 1.0, stSaturate(slashFlash * 0.75 + snapFlash)) * screenEdgeFade;

        vec2 totalShift = vec2(0.0);
        float cutGlow = 0.0;
        float cutCore = 0.0;
        for (int i = 0; i < 4; i++) {
            float fi = float(i);
            float appear = smoothstep(fi * 0.06, fi * 0.06 + 0.12, prog) * (1.0 - smoothstep(0.80, 1.0, prog));
            float angleOffset = (fi - 1.5) * 0.035 + sin(seed + fi * 1.9) * 0.025;
            float cs = cos(angleOffset);
            float sn = sin(angleOffset);
            vec2 dir = vec2(mainDir.x * cs - mainDir.y * sn, mainDir.x * sn + mainDir.y * cs);
            vec2 norm = vec2(-dir.y, dir.x);
            float companion = (fi == 1.0 || fi == 2.0) ? 0.22 : 0.0;
            float shiftWeight = (fi == 0.0) ? 1.0 : (companion * 0.18);
            float offset = (fi == 0.0) ? 0.0 : (fi - 1.5) * 52.0 * guiScale;
            vec2 anchor = origin + norm * offset;
            float sd = dot(pPx - anchor, norm);
            float side = sign(sd);
            totalShift += dir * (side * (fi == 0.0 ? 13.0 : 7.0 + fi * 1.5) * shiftWeight * outerShiftGate * guiScale * shiftEnv * appear);
            float lineMask = appear * ((fi == 0.0) ? centerLineGate : (companion * outerShiftGate));
            float lineCore = exp(-abs(sd) / max(1.30 * guiScale, 1.0)) * lineMask;
            float lineHalo = exp(-abs(sd) / max(7.0 * guiScale, 4.2)) * lineMask;
            cutCore = max(cutCore, lineCore);
            cutGlow += lineHalo * ((fi == 0.0) ? 0.28 : 0.10);
        }
        vec2 sampleUv = clamp(texCoord + totalShift * invOut * inten, vec2(0.002), vec2(0.998));
        vec3 shifted = textureLod(Sampler0, sampleUv, 0.0).rgb;
        vec3 riftCol = vec3(0.02, 0.006, 0.05) + cCyan * (cutGlow + cutCore * 1.25)
                     + cWhite * (cutCore * (0.58 + snapFlash * 1.25));
        float lineBlend = stSaturate(cutGlow + cutCore * 0.82);
        outRgb = mix(shifted, shifted * 0.70 + riftCol, lineBlend);
        outAlpha = stSaturate((shiftEnv * outerShiftGate * 0.96 + lineBlend + snapFlash * 0.80 * screenEdgeFade) * inten * masterAlpha);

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
        float ang = stSafeAtan(rel.y, rel.x);
        float spiral = stSafePow(0.5 + 0.5 * sin(ang * 4.0 + log(max(r, 2.0)) * 5.2 - timeSec * 5.5), 4.0) * influence;
        outRgb = warped * (1.0 - coreDark * 0.92)
               + cIndigo * (spiral * 0.68)
               + cMag * (rimGlow * (0.68 + snap * 0.82))
               + cCyan * (rimGlow * 0.52);
        outAlpha = stSaturate((influence * 1.35 + coreDark + rimGlow) * inten * masterAlpha);

    } else if (lawType == 4) {
        // ── 4. SE「因果坍缩·时空裂痕」：4 道悬停锯齿时空狭缝透出星渊与冷冽冰青纵瞳 ──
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
                float eyePupil = exp(-length(vec2(lp.x / max(4.5 * guiScale, 2.0), (lp.y - jag) / max(9.5 * guiScale, 4.0))) * 1.8);
                vec3 slitCol = vec3(0.012, 0.008, 0.04)
                             + cIndigo * 0.28
                             + mix(cCyan, cWhite, 0.52) * (eyePupil * 1.18);
                accum = mix(accum, slitCol, inside * 0.94);
                accum += mix(cMag, cCyan, 0.62) * edge * 0.85;
                maskTotal = max(maskTotal, stSaturate(inside + edge));
            }
        }
        outRgb = accum;
        outAlpha = stSaturate(maskTotal * openEnv * inten * masterAlpha);

    } else if (lawType == 5) {
        // ── 5. SE「归墟回响·因果反噬」：芯片冷靛冰青偏折六芒镜 + 弧形因果光轨击穿黑洞核心 ──
        float shieldEnv = smoothstep(0.0, 0.16, prog) * (1.0 - smoothstep(0.74, 1.0, prog));
        vec2 target = (PodCenterPx.w > 0.5) ? PodCenterPx.xy : PanelCenterPx.xy;
        vec2 midCtrl = (origin + target) * 0.5 + vec2(0.0, 96.0 * guiScale);

        vec2 sRel = pPx - origin;
        float sRadius = 46.0 * guiScale * (0.65 + 0.35 * shieldEnv);
        vec3 hexMirror = abEvalCausalSeal(sRel, sRadius, timeSec * 1.4, 1.4 * guiScale);
        float hexDisc = 1.0 - smoothstep(sRadius * 0.96, sRadius * 1.04, length(sRel));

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

        float hitProg = stSaturate((prog - 0.54) / 0.46);
        float hitR = hitProg * 140.0 * guiScale;
        float hitRing = exp(-abs(length(pPx - target) - hitR) / max(6.0 * guiScale, 3.0)) * (1.0 - hitProg) * step(0.54, prog);

        vec3 fx = mix(cCyan, cWhite, 0.35) * (hexMirror.x * shieldEnv * 1.15 + beamCore * 1.35 + hitRing * 0.95)
                + cIndigo * (hexDisc * shieldEnv * 0.30 + beamHalo * 0.58)
                + cBlue * (hexMirror.y * shieldEnv * 0.78 + hitRing * 0.52);
        outRgb = baseSample + fx * inten;
        outAlpha = stSaturate((hexDisc * 0.55 * shieldEnv + hexMirror.x * shieldEnv + beamCore + beamHalo * 0.6 + hitRing) * inten * masterAlpha);

    } else if (lawType == 6) {
        // ── 6. SE「幻影审判·千刃星流」：12 枚黑曜紫青飞刃环绕追猎并在中心骤缩齐刺 ──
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
            float bladeD = length(vec2(along / max(22.0 * guiScale, 12.0), across / max(3.6 * guiScale, 2.0)));
            float bladeMask = 1.0 - smoothstep(0.75, 1.05, bladeD);
            float trail = exp(-abSdSeg(pPx, pos, pos - dir * (48.0 * guiScale)) / max(1.8 * guiScale, 1.1)) * 0.45;
            vec3 c = (i % 3 == 0) ? cWhite : ((i % 2 == 0) ? cCyan : cIndigo);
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

        float edge = evalScreenLaplaceEdge(texCoord, invOut * max(guiScale * 0.8, 1.0));
        float gridStep = max(28.0 * guiScale, 20.0);
        vec2 gPos = abs(fract((pPx - origin) / gridStep + 0.5) - 0.5) * gridStep;
        float gridLine = exp(-min(gPos.x, gPos.y) / max(0.8 * guiScale, 0.7)) * 0.14;

        vec2 rRel = pPx - origin;
        float redactBox = abSdSquircle(rRel, vec2(84.0 * guiScale, 11.0 * guiScale), 1.5 * guiScale, 4.0);
        float redactFill = (1.0 - smoothstep(-1.0, 1.0, redactBox)) * smoothstep(0.20, 0.34, prog) * (1.0 - smoothstep(0.62, 0.72, prog));
        float redactEdge = exp(-abs(redactBox) / max(1.2 * guiScale, 0.9)) * smoothstep(0.20, 0.34, prog) * (1.0 - smoothstep(0.62, 0.72, prog));

        vec3 bpScreen = vec3(0.005, 0.006, 0.008) + cWhite * stSaturate(edge * 1.15 + gridLine);
        bpScreen = mix(bpScreen, vec3(0.0), redactFill * 0.96) + cWhite * redactEdge;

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

        vec3 finalVoid = mix(baseSample, bpScreen, inDomain)
                       + (vec3(1.0) - baseSample) * (waveFront * 0.72)
                       + vec3(0.84, 0.90, 0.98) * (restoreFront * 0.88);
        outRgb = finalVoid;
        outAlpha = stSaturate((inDomain * 0.94 + waveFront + restoreFront) * inten * masterAlpha);
    }

    float dither = (textureLod(Sampler1, pPx / 64.0, 0.0).r - 0.5) / 255.0;
    fragColor = vec4(stSanitize(outRgb + vec3(dither)), outAlpha);
}
