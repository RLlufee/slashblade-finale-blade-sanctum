#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_sa_common.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SA 导演过场 · Act IV「奇点归零·CRT 死寂与四连月牙居合斩」
// 双输出 MRT（outColor + outEmit），严格分三拍：
//   1. [0.00 .. 0.44] 蓝图残骸向心抽干 → 物理 CRT 纵压成剃刀纯白横线 → 横向坍缩为针尖（零色散纯白星芒）；
//   2. [0.44 .. 0.60] 0.50s 绝对死寂呼吸拍：极夜纯黑中唯余一颗微颤恒星针尖（极静反差）；
//   3. [0.60 .. 1.00] 四拍弯曲收锋月牙居合斩（彻底摒弃重叠直激光棍与块状错位）：
//      每拍单道高速掠过的真实弯曲月牙刀弧（针尖起锋 → 舒展弯刀腹 → 水墨收尾 + 刀尖星芒），
//      前拍落定后立刻退为 1.5px 极细星渊玻璃裂痕，第 3 拍触发空间错位滑移，第 4 拍黑曜墨芯巨弧劈开黑幕透出 Act V 星爆！
// =================================================================================================

uniform sampler2D Sampler0; // Act III 蓝图残骸帧（供 CRT 纵→横压扁真实折叠压缩！）
uniform sampler2D Sampler1; // Act III Emit
uniform sampler2D Sampler2; // 64×64 蓝噪声

uniform vec2 OutSize;
uniform vec4 FrameMeta; // x=frameIdx, y=timeSec, z=seed01, w=0
uniform vec4 ZeroMeta;  // x=actProgress(0..1), y=crtVertSquash(0..1), z=crtHorizSquash(0..1), w=silenceMix(0..1)
uniform vec4 SlashMeta; // x=slashStage(0..4), y=slashFlash(0..1), z=splitOpen(0..1), w=0

in vec2 texCoord;
out vec4 outColor;
out vec4 outEmit;

// 评估单道高速弯曲月牙居合刀弧 + 落定后的 1.5px 深渊发丝裂痕
void evalCurvedKatanaArc(
    vec2 p, vec2 arcCenter, float arcRad, float angStart, float angEnd,
    float maxThick, float beatAge, float seed, vec3 edgeTint, vec3 rimAccent, float isFinalCleave,
    inout vec3 col, inout vec3 emit, inout float riftOpenMask
) {
    if (beatAge <= 0.001) {
        return;
    }
    vec2 dVec = p - arcCenter;
    float distR = length(dVec);
    float signedD = distR - arcRad;
    float ang = stSafeAtan(dVec.y, dVec.x);

    // 将极角连续映射到沿挥刀弧线进度 u ∈ [0, 1]（正确处理正/反挥向）
    float span = angEnd - angStart;
    float relAng = ang - angStart;
    // 缠绕修正，确保跨越 ±PI 时无缝连续
    if (relAng > ST_PI) relAng -= ST_TAU;
    if (relAng < -ST_PI) relAng += ST_TAU;
    float u = relAng / (abs(span) > 1.0e-4 ? span : 1.0);

    // 刀尖高速贯掠与尾端水墨收锋包络
    float tSweep = clamp(beatAge * 1.15, 0.0, 1.0);
    float headU = 1.0 - pow(1.0 - clamp(tSweep * 2.15, 0.0, 1.0), 3.0);
    float tailU = pow(clamp((tSweep - 0.14) / 0.86, 0.0, 1.0), 1.8);
    float activeAlpha = 1.0 - smoothstep(0.58, 1.05, beatAge);

    // 细微手绘水墨笔触扰动（平滑低频，绝不做块状台阶！）
    float brushNoise = (stFbm2(vec2(u * 14.0 + seed * 7.0, signedD * 18.0)) - 0.5);
    float jagD = signedD + brushNoise * (0.0045 + 0.006 * isFinalCleave);

    // ─── A. 落定后的极细 1.5px 空间玻璃发丝裂痕（绝不留粗激光棒！） ───
    float cutEtched = smoothstep(-0.02, 0.04, u) * (1.0 - smoothstep(headU - 0.02, headU + 0.02, u));
    if (cutEtched > 0.005) {
        float crackHalf = mix(0.0016, 0.0042, isFinalCleave) * (0.35 + 0.65 * sin(clamp(u, 0.0, 1.0) * ST_PI));
        float hairCore = exp(-abs(jagD) / max(crackHalf, 0.0008)) * cutEtched;
        float coolFade = mix(1.0, 0.28, smoothstep(0.65, 1.45, beatAge));
        // 细裂缝中渗出极深宇宙星光
        vec3 seamTint = mix(AB_SA_SILVER, edgeTint, 0.55);
        col += seamTint * (hairCore * 0.22 * coolFade);
        emit += seamTint * (hairCore * (0.85 * coolFade + 0.55 * isFinalCleave));

        // 第 4 拍终焉破屏一闪：沿弯曲主弧线豁开星爆裂谷，预览 Act V 冷靛碎星深渊！
        if (isFinalCleave > 0.5) {
            float ripW = mix(0.004, 0.088, smoothstep(0.18, 0.92, beatAge)) * sin(clamp(u, 0.0, 1.0) * ST_PI);
            float insideRip = (1.0 - smoothstep(ripW * 0.65, ripW + 0.005, abs(jagD))) * cutEtched;
            float ripLip = exp(-abs(abs(jagD) - ripW) * 195.0) * cutEtched;
            riftOpenMask = max(riftOpenMask, insideRip);
            emit += mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.55) * (ripLip * 3.6)
                  + rimAccent * (exp(-abs(abs(jagD) - ripW * 1.18) * 135.0) * cutEtched * 1.65);
        }
    }

    // ─── B. 活跃拍次：单道弯曲收锋月牙居合刀弧（针尖 → 弯月刀腹 → 水墨拖尾） ───
    if (activeAlpha > 0.008 && headU > tailU + 0.01) {
        float s = (u - tailU) / max(headU - tailU, 0.06);
        if (s > -0.02 && s < 1.04) {
            float sClamped = clamp(s, 0.0, 1.0);
            // 真实太刀月牙轮廓：锋尖极锐针尖归零(s->1)、刀腹饱满(s~0.68)、尾端轻灵水墨收尖(s->0)
            float crescentW = maxThick * pow(sClamped, 1.25) * pow(max(1.0 - sClamped, 0.0), 0.72) * 2.25;
            // 非对称外锋锐切 + 内侧水墨拖曳
            float outerSide = step(0.0, jagD);
            float localW = crescentW * (outerSide > 0.5 ? 0.36 : 1.0);
            float edgeFalloff = abs(jagD) / max(localW, 0.0018);

            // 内侧流畅水墨飞白拖曳（顺弧低频拉丝，杜绝网格斜纹）
            float inkStreaks = stFbm2(vec2(u * 5.5 - beatAge * 2.2, jagD * 14.0 + seed * 11.0));
            float bellyMask = (1.0 - smoothstep(0.22, 1.04, edgeFalloff)) * smoothstep(0.0, 0.08, sClamped) * (1.0 - smoothstep(0.95, 1.02, sClamped));
            float dryBrush = mix(1.0, smoothstep(0.24, 0.76, inkStreaks), (1.0 - outerSide) * smoothstep(0.28, 0.96, edgeFalloff));
            float bladeBody = bellyMask * dryBrush * activeAlpha;

            // 外刃剃刀极锐白炽刃锋 + 黑曜墨芯（增强动漫居合重刀的明暗锐利反差）
            float razorEdge = exp(-abs(jagD) / max(crescentW * 0.13, 0.0016)) * smoothstep(0.06, 0.24, sClamped) * (1.0 - smoothstep(0.96, 1.01, sClamped)) * activeAlpha;
            float darkSpine = (1.0 - smoothstep(0.0, crescentW * 0.36, abs(jagD + crescentW * 0.22))) * bellyMask * activeAlpha;
            float outerAura = exp(-abs(jagD) / max(crescentW * 0.65, 0.007)) * smoothstep(0.02, 0.22, sClamped) * (1.0 - smoothstep(0.94, 1.02, sClamped)) * activeAlpha;

            // 沿刀弧切向高速飞溅的针尖碎晶拉丝（零圆斑散景糊点！）
            vec2 spCell = vec2(u * 14.0 - beatAge * 1.8, jagD * 165.0);
            vec2 spId = floor(spCell);
            vec2 spF = fract(spCell) - 0.5;
            vec2 spH = abSaHash22(spId + vec2(seed * 23.0, 7.1));
            float sparkStreak = step(0.935, spH.x)
                              * exp(-abs(spF.y) * 14.0 - abs(spF.x) * 3.8)
                              * exp(-abs(jagD) / max(crescentW * 1.65, 0.024))
                              * smoothstep(0.12, 0.92, sClamped) * activeAlpha;

            // 合成月牙刀弧色彩（克制洋红只落于极细外侧电离刃唇 < 8%）
            vec3 bodyTint = mix(edgeTint, AB_SA_STAR_WHITE, smoothstep(0.42, 0.95, sClamped) * 0.55);
            col += bodyTint * (bladeBody * 0.62) + AB_SA_STAR_WHITE * (razorEdge * 0.98);
            col = mix(col, vec3(0.002, 0.004, 0.012), darkSpine * (0.55 + 0.38 * isFinalCleave));

            emit += edgeTint * (outerAura * 1.35 + bladeBody * 1.75)
                  + rimAccent * (exp(-abs(jagD - crescentW * 0.30) / max(crescentW * 0.12, 0.0026)) * bladeBody * (1.0 + 1.35 * isFinalCleave))
                  + AB_SA_STAR_WHITE * (razorEdge * 4.9 + sparkStreak * 3.2);
        }

        // 刀尖锋芒 4 芒交叉星闪
        float headAng = angStart + span * headU;
        vec2 tipPos = arcCenter + vec2(cos(headAng), sin(headAng)) * arcRad;
        vec2 dt = p - tipPos;
        float tipD = length(dt);
        vec2 tipTan = normalize(vec2(-sin(headAng), cos(headAng)) * (span >= 0.0 ? 1.0 : -1.0));
        vec2 tipNrm = vec2(-tipTan.y, tipTan.x);
        float glintMain = exp(-abs(dot(dt, tipNrm)) * 220.0 - abs(dot(dt, tipTan)) * 12.0);
        float glintCross = exp(-abs(dot(dt, tipTan)) * 240.0 - abs(dot(dt, tipNrm)) * 24.0) * 0.65;
        float glintCore = exp(-tipD * tipD * 680.0);
        float tipFade = activeAlpha * (1.0 - smoothstep(0.75, 1.0, headU));
        emit += (AB_SA_STAR_WHITE * (glintCore * 4.5 + glintMain * 3.2 + glintCross * 2.2) + edgeTint * (glintMain * 1.8)) * tipFade;
    }
}

void main() {
    vec2 uv = texCoord;
    float aspect = OutSize.x / max(OutSize.y, 1.0);
    vec2 screenP = (uv - 0.5) * vec2(aspect, 1.0);

    float t = FrameMeta.y;
    float seed = FrameMeta.z;
    float actP = clamp(ZeroMeta.x, 0.0, 1.0);
    float vSquash = clamp(ZeroMeta.y, 0.0, 1.0);
    float hSquash = clamp(ZeroMeta.z, 0.0, 1.0);
    float silence = clamp(ZeroMeta.w, 0.0, 1.0);
    float slashStage = clamp(SlashMeta.x, 0.0, 4.0);
    float slashFlash = clamp(SlashMeta.y, 0.0, 1.0);

    vec3 col = AB_SA_BP_INK;
    vec3 emit = vec3(0.0);

    // ─── 拍次 1：物理 CRT 纵→横折叠压扁（零杂色纯黑白，配合零色散纯白变形水平星芒） ───
    if (actP < 0.48) {
        float scaleY = mix(1.0, 0.0045, vSquash * vSquash);
        float scaleX = mix(1.0, 0.0085, hSquash * hSquash);
        vec2 crtUv = (uv - 0.5) / vec2(max(scaleX, 0.002), max(scaleY, 0.002)) + 0.5;
        float inside = step(0.0, crtUv.x) * step(crtUv.x, 1.0) * step(0.0, crtUv.y) * step(crtUv.y, 1.0);

        if (inside > 0.5) {
            vec3 src = max(stSanitize(textureLod(Sampler0, crtUv, 0.0).rgb), vec3(0.0));
            vec3 srcE = max(stSanitize(textureLod(Sampler1, crtUv, 0.0).rgb), vec3(0.0));
            float l = stLuma(src);
            float scanline = 0.88 + 0.12 * sin(gl_FragCoord.y * 1.6);
            vec3 mono = AB_SA_BP_PAPER * (l * (1.0 + vSquash * 2.2 + hSquash * 2.8) * scanline);
            col = mono;
            emit = AB_SA_BP_PAPER * (stLuma(srcE) * (1.0 + vSquash * 1.4) + (vSquash * 1.6 + hSquash * 2.4) * smoothstep(0.1, 0.9, l));
        }

        float halfLenX = mix(aspect * 0.52, 0.012, hSquash);
        float xMask = 1.0 - smoothstep(halfLenX * 0.65, halfLenX + 0.02, abs(screenP.x));
        float lineY = exp(-abs(screenP.y) * mix(48.0, 340.0, vSquash)) * vSquash * xMask;
        float rC = length(screenP);
        float pin = exp(-rC * rC * mix(45.0, 1400.0, hSquash)) * smoothstep(0.12, 0.95, hSquash);

        col += AB_SA_BP_PAPER * (lineY * 0.95 + pin * 1.4);
        emit += AB_SA_BP_PAPER * (lineY * 4.8 + pin * 7.8);
    }

    // ─── 拍次 2：绝对死寂呼吸拍（0.50s 纯黑唯余中心一颗微颤恒星针尖） ───
    if (silence > 0.01) {
        float rC = length(screenP);
        float breath = 0.78 + 0.22 * sin(t * 28.0);
        float dotCore = exp(-rC * rC * 2600.0) * breath;
        float hSpike = exp(-abs(screenP.y) * 520.0 - abs(screenP.x) * 14.0) * 0.55;
        float vSpike = exp(-abs(screenP.x) * 520.0 - abs(screenP.y) * 18.0) * 0.40;
        vec3 pinCol = AB_SA_BP_PAPER * (dotCore * 1.35 + hSpike + vSpike);
        vec3 pinEmit = AB_SA_BP_PAPER * (dotCore * 5.2 + (hSpike + vSpike) * 2.4);
        col = mix(col, pinCol, silence);
        emit = mix(emit, pinEmit, silence);
    }

    // ─── 拍次 3：四拍弯曲收锋月牙居合斩（ufotable / 崩铁黄泉级刀弧构图，0 廉价直激光！） ───
    if (slashStage > 0.01) {
        // 第 3 拍触发优雅的整片半平面空间斜向错位（使前两道裂痕瞬间错开，体现真空间切断！）
        float shearOn = smoothstep(2.05, 2.38, slashStage);
        vec2 shearDir = normalize(vec2(0.92, -0.39));
        vec2 shearNrm = vec2(0.39, 0.92);
        float halfSign = step(0.0, dot(screenP, shearNrm)) * 2.0 - 1.0;
        vec2 pEarly = screenP + shearDir * (halfSign * 0.042 * shearOn);

        float riftOpenMask = 0.0;

        // Beat 1（初闪·纯黑白水墨月牙）：左下至右上陡峭昂扬疾挑
        evalCurvedKatanaArc(
            pEarly, vec2(1.02, -1.15), 1.54, 2.86, 1.72,
            0.056, slashStage - 0.0, seed + 0.11,
            AB_SA_BP_PAPER, AB_SA_BP_SILVER, 0.0,
            col, emit, riftOpenMask
        );

        // Beat 2（反挑·空间冰青碎镜月牙）：左上至右下反向陡斩（截然相反的弧弯方向）
        evalCurvedKatanaArc(
            pEarly, vec2(0.98, 1.18), 1.53, -2.84, -1.72,
            0.064, slashStage - 1.0, seed + 0.37,
            AB_SA_CYAN, AB_SA_SILVER, 0.0,
            col, emit, riftOpenMask
        );

        // Beat 3（断界·渊蓝靛紫十字月牙）：自右上向左下斜劈并物理错位剪断前两道发丝裂痕！
        evalCurvedKatanaArc(
            screenP, vec2(-1.06, 1.10), 1.53, -0.24, -1.36,
            0.072, slashStage - 2.0, seed + 0.63,
            mix(AB_SA_CYAN, AB_SA_INDIGO, 0.58), AB_SA_CYAN, 0.0,
            col, emit, riftOpenMask
        );

        // Beat 4（终焉破屏一闪·黑曜墨芯巨弧）：横贯全银幕的宏伟弯曲地平主斩，撕开黑幕透出 Act V 深渊星海！
        evalCurvedKatanaArc(
            screenP, vec2(0.04, -1.92), 1.94, 2.26, 0.88,
            0.102, slashStage - 3.0, seed + 0.89,
            AB_SA_CYAN, AB_SA_MAGENTA, 1.0,
            col, emit, riftOpenMask
        );

        // 第 4 拍劈开的裂缝深处透出极夜冷靛深空星海 + 锐利碎镜折面（高反差深空底，绝不糊成粉白青带！）
        if (riftOpenMask > 0.005) {
            vec3 rayDir = normalize(vec3(screenP * 0.95, -1.0));
            float nebN = stFbm2(screenP * 5.2 + vec2(t * 0.25, -t * 0.18));
            vec3 peekVoid = abSaDeepStarfield(rayDir, t) * 1.15
                          + mix(AB_SA_ROYAL, AB_SA_INDIGO, nebN) * (0.28 * smoothstep(0.28, 0.88, nebN))
                          + AB_SA_CYAN * (exp(-dot(screenP, screenP) * 9.5) * 0.42);
            vec4 vorPeek = abSaVoronoiShards(screenP * 8.2 + vec2(seed * 9.0), 0.90);
            float peekEdge = 1.0 - smoothstep(0.004, 0.022, vorPeek.x);
            float facetGlint = smoothstep(0.68, 0.98, vorPeek.y) * 0.14;
            col = mix(col, peekVoid + AB_SA_CYAN * (peekEdge * 0.48 + facetGlint), riftOpenMask * 0.96);
            emit = mix(emit, vec3(0.0), riftOpenMask * 0.65)
                 + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.50) * ((peekEdge * 1.65 + exp(-dot(screenP, screenP) * 14.0) * 1.85) * riftOpenMask);
        }

        // 外围极克制的日式手绘集中线（仅框定画面四周边缘，绝对不糊住正中刀弧！）
        float rEdge = length(screenP * vec2(0.82, 1.0));
        float outerRing = smoothstep(0.42, 0.92, rEdge);
        if (outerRing > 0.01 && slashFlash > 0.02) {
            float radAng = stSafeAtan(screenP.y, screenP.x);
            float beatIdx = floor(slashStage);
            float rayN = stNoise2(vec2(radAng * 48.0 + beatIdx * 11.3, rEdge * 2.5));
            float speedLines = smoothstep(0.84, 0.985, rayN) * outerRing * slashFlash * 0.72;
            vec3 lineTint = (beatIdx < 0.5) ? AB_SA_BP_PAPER : mix(AB_SA_SILVER, AB_SA_CYAN, 0.45);
            col += lineTint * (speedLines * 0.55);
            emit += lineTint * (speedLines * 1.15);
        }
    }

    outColor = vec4(max(stSanitize(col), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(9.5)), 0.0);
}
