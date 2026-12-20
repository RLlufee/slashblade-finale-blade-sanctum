#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_sa_common.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SA 导演过场 · Act IV「奇点归零·CRT 死寂与四拍断界剃刀处决」（Step T5d 彻底重铸）
// 双输出 MRT（outColor + outEmit），彻底铲除旧版“粗糊荧光管、粗刻度量角器圆环、第 4 拍嘴唇状椭圆口”的廉价感：
//   1. [0.00 .. 0.44] 蓝图残骸向心抽干 → 物理 CRT 纵压成剃刀纯白横线 → 横向坍缩为针尖（零色散纯白星芒）；
//   2. [0.44 .. 0.58] 0.50s 绝对死寂呼吸拍：极夜纯黑中唯余一颗微颤恒星针尖；
//   3. [0.58 .. 1.00] 四拍高张力「片切刃（Katakiriha）断界剃刀居合 × 黑曜空间镜壁刚体剪切」：
//      - 每一刀均为大曲率半径（R > 6.0）紧绷拔刀反曲弧，具备 1.2px 极锐恒星白刃口、单侧黑曜血槽（樋）与冷青金属刀身，
//        零波浪噪声毛边、零粗糊霓虹光管；
//      - 刀锋掠过即对整个二维视口空间施加真实数学半平面刚体错位（Rigid Half-Plane Shear），
//        扯开硬边纯黑真空断层与 1.0px 双侧冷棱镜折射玻璃刃唇；后一刀将前一刀的玻璃断层硬生生剪断错位，交点迸发一闪十字星芒；
//      - 第 4 拍终焉破界斩：交叉刀网引爆整块黑曜次元玻璃，化作数十块硬脆不规则黑曜多边形残片向四周炸裂飞散（0 椭圆嘴唇口！），
//        从崩碎的多边形黑曜碎块缝隙间直接透出 Act V 的极夜深空与高维 4D 超立方体寒芒！
// =================================================================================================

uniform sampler2D Sampler0; // Act III 蓝图残骸帧（供前半段 CRT 纵→横压扁折叠）
uniform sampler2D Sampler1; // Act III Emit
uniform sampler2D Sampler2; // 64×64 蓝噪声

uniform vec2 OutSize;
uniform vec4 FrameMeta; // x=frameIdx, y=timeSec, z=seed01, w=0
uniform vec4 ZeroMeta;  // x=actProgress(0..1), y=crtVertSquash(0..1), z=crtHorizSquash(0..1), w=silenceMix(0..1)
uniform vec4 SlashMeta; // x=slashStage(0..4), y=slashFlash(0..1), z=0, w=0

in vec2 texCoord;
out vec4 outColor;
out vec4 outEmit;

// 计算大曲率半径紧绷太刀反曲弧（Sori）精确有向距离（彻底杜绝紧圆弧马卡龙/嘴唇感，保持拔刀疾斩的凌厉直线张力！）
float sdTautKatanaCurve(vec2 p, vec2 dir, vec2 nrm, float off, float sori, out float outAlong) {
    outAlong = dot(p, dir);
    return dot(p, nrm) - off - sori * (outAlong * outAlong - 0.32);
}

// 评估被逐刀刚体剪切错位的「深渊黑曜次元晶壁」（>84% 极夜纯黑底，仅刀震应力波唤醒 1.0px 纤锐 4D 晶丝与图 8 同源折线裂纹！）
void evalShearedObsidianMonolith(
    vec2 pSheared, float slashStage, float slashFlash, float minFaultDist, float t, float seed, float inVacuumGap,
    inout vec3 col, inout vec3 emit
) {
    float reveal = smoothstep(0.02, 0.20, slashStage);
    if (reveal <= 0.004 || inVacuumGap > 0.98) {
        return;
    }

    float r = length(pSheared);
    // 刀锋两侧空间应力冲击区更亮，远离刀口处沉入极夜黑曜，杜绝满屏杂乱网格抢戏
    float stressWave = exp(-minFaultDist * 5.2) * (0.55 + 0.65 * slashFlash) + 0.16 + 0.28 * slashFlash;

    // 1. 极细 1.0px 高维 4D 超立方体建筑晶丝（锐度 540，彻底根除旧版 235 粗白霓虹管糊成一团！）
    vec2 tessOuter = abSaTesseractField(pSheared * 1.08, 1.18 + seed * 6.28, 0.64);
    vec2 tessInner = abSaTesseractField(pSheared * 2.10, -0.72 + seed * 3.14, 0.56);
    float wireOuter = exp(-tessOuter.x * 540.0) * smoothstep(0.95, 0.12, r);
    float wireInner = exp(-tessInner.x * 580.0) * smoothstep(0.55, 0.04, r);

    // 2. 图 8 同款大尺度硬朗多边形黑曜玻璃裂网（1.2px 锋锐折线 + 块间极微弱黑曜镜面倾角反光）
    vec4 wallVor = abSaVoronoiShards(pSheared * 3.3 + vec2(seed * 7.3, -seed * 4.9), 0.90);
    float glassSeam = 1.0 - smoothstep(0.0012, 0.0052, wallVor.x);
    float facetSheen = pow(wallVor.y, 3.0) * exp(-minFaultDist * 6.5) * 0.055;

    // 3. 原画 annihilation_blade.png 右上同款 1px 极细天文测绘辅助斜线与空心微菱形锚点（彻底取代廉价粗刻度量角器圆环！）
    float auxLine = exp(-abs(dot(pSheared - vec2(0.08, 0.04), normalize(vec2(0.64, 0.768)))) * 680.0)
                  * smoothstep(0.75, 0.15, r) * 0.45;
    vec2 diaP1 = pSheared - vec2(-0.34, 0.16);
    vec2 diaP2 = pSheared - vec2( 0.38, -0.14);
    float microDiamonds = exp(-abs((abs(diaP1.x) + abs(diaP1.y)) - 0.020) * 620.0)
                        + exp(-abs((abs(diaP2.x) + abs(diaP2.y)) - 0.016) * 620.0);

    float coldShift = smoothstep(0.65, 1.85, slashStage);
    vec3 wireTint = mix(AB_SA_BP_PAPER, mix(AB_SA_CYAN, AB_SA_SILVER, 0.48), coldShift);
    vec3 seamTint = mix(AB_SA_BP_SILVER, mix(AB_SA_ROYAL * 1.45, AB_SA_CYAN, 0.42), coldShift);

    float vis = reveal * (1.0 - inVacuumGap);
    vec3 monolithCol = mix(AB_SA_ROYAL, AB_SA_CYAN, 0.35) * (facetSheen * vis)
                     + seamTint * ((glassSeam * 0.46 + auxLine * 0.55) * stressWave * vis)
                     + wireTint * ((wireOuter * 0.88 + wireInner * 0.65 + microDiamonds * 0.75) * stressWave * vis);

    col += monolithCol;
    emit += wireTint * ((wireOuter * 1.75 + wireInner * 1.15 + microDiamonds * 1.10) * stressWave * vis)
          + seamTint * (glassSeam * 0.78 * stressWave * vis);
}

// 评估单道「片切刃（Katakiriha）高张力剃刀居合斩 + 硬边真空断层 + 飞溅三角黑曜碎晶」
void evalRazorExecutionCut(
    vec2 p, vec2 dir, vec2 nrm, float off, float sori,
    float beatAge, float focusAlong, float gapMaxHalf, float bladeSheathW,
    vec3 mainTint, vec3 accentTint, float seed,
    inout vec3 col, inout vec3 emit
) {
    if (beatAge <= 0.001) {
        return;
    }
    float along;
    float signedD = sdTautKatanaCurve(p, dir, nrm, off, sori, along);

    // 极速拔刀贯屏（0.24 拍内从一端贯通全银幕至另一端，干脆利落绝不拖泥带水！）
    float drawT = clamp(beatAge * 4.2, 0.0, 1.0);
    float drawEase = 1.0 - pow(1.0 - drawT, 3.0);
    float headPos = mix(-1.62, 1.62, drawEase);
    float cutSpan = smoothstep(-1.58, -1.32, along) * (1.0 - smoothstep(headPos - 0.03, headPos + 0.015, along));

    // ─── A. 物理硬边空间真空断层裂口（硬脆玻璃台阶切口 + 1.0px 双侧冷棱镜刃唇，0 模糊粗白带！） ───
    if (cutSpan > 0.005) {
        float openEnv = smoothstep(0.02, 0.28, beatAge);
        float centerTaper = clamp(1.0 - pow(along / 1.68, 4.0), 0.0, 1.0);
        float gapHalf = gapMaxHalf * openEnv * (0.35 + 0.65 * centerTaper);

        // 切口内部沉入绝对深渊死黑（像两块厚黑曜玻璃被利刃硬生生错位推开！）
        float inGap = (1.0 - smoothstep(gapHalf - 0.0014, gapHalf + 0.0014, abs(signedD))) * cutSpan;
        col = mix(col, vec3(0.0005, 0.0010, 0.0035), inGap * 0.98);
        emit *= (1.0 - inGap * 0.96);

        // 上下两片错位玻璃边缘各自仅 1.0px 极锐高光切棱（一侧冰青冷银，另一侧微带冷靛/裂界洋红棱镜色散！）
        float distLipPos = abs(signedD - gapHalf);
        float distLipNeg = abs(signedD + gapHalf);
        float razorLipPos = exp(-distLipPos * 760.0) * cutSpan * openEnv;
        float razorLipNeg = exp(-distLipNeg * 760.0) * cutSpan * openEnv;
        float subRimPos   = exp(-distLipPos * 220.0) * cutSpan * openEnv;
        float subRimNeg   = exp(-distLipNeg * 220.0) * cutSpan * openEnv;
        float coolDecay   = mix(1.0, 0.58, smoothstep(0.65, 2.4, beatAge));

        vec3 lipColA = mix(AB_SA_STAR_WHITE, mainTint, 0.42);
        vec3 lipColB = mix(AB_SA_SILVER, accentTint, 0.48);

        col += (lipColA * razorLipPos + lipColB * razorLipNeg) * (0.85 * coolDecay);
        emit += lipColA * ((razorLipPos * 3.8 + subRimPos * 0.72) * coolDecay)
              + lipColB * ((razorLipNeg * 3.2 + subRimNeg * 0.62) * coolDecay);
    }

    // ─── B. 挥刀瞬态「片切刃（Katakiriha）」锋芒（单侧锐薄冷钢刀身 + 黑曜血槽 + 1.2px 刺目白刃线 + 焦点一闪十字星芒） ───
    float flashFade = 1.0 - smoothstep(0.10, 0.72, beatAge);
    if (flashFade > 0.005 && cutSpan > 0.005) {
        float tailPos = mix(-1.62, 0.85, clamp((beatAge - 0.06) * 2.2, 0.0, 1.0));
        float activeSeg = smoothstep(tailPos, tailPos + 0.55, along) * cutSpan;
        float taper = sin(clamp((along - (-1.55)) / 3.10, 0.0, 1.0) * ST_PI);
        float sheathW = bladeSheathW * (0.35 + 0.65 * taper) * flashFade;

        // 1) 刃口（signedD == 0）：1.2px 手术刀级恒星白极细亮芯
        float cuttingWire = exp(-abs(signedD) * 780.0) * activeSeg * flashFade;

        // 2) 片切刃单侧金属刀腹（仅在 signedD < 0 刀背侧展开极窄高反差流光，刃前 signedD > 0 陡峭截断绝不糊边！）
        float spineSide = step(signedD, 0.0);
        float normBack = clamp(-signedD / max(sheathW, 0.0015), 0.0, 2.0);
        float metallicBelly = spineSide * (1.0 - smoothstep(0.15, 1.0, normBack)) * activeSeg * flashFade;
        // 紧贴刃口后侧的一条 1.5px 纯黑血槽（樋 / Fuller），赋予冷兵器凌厉层次！
        float darkFuller = spineSide * exp(-pow((normBack - 0.24) / 0.11, 2.0)) * activeSeg * flashFade;
        float tightEdgeAura = exp(-abs(signedD) * 240.0) * activeSeg * flashFade;

        col = mix(col, mix(mainTint, AB_SA_SILVER, 0.38) * 0.85, metallicBelly * 0.82);
        col = mix(col, vec3(0.001, 0.002, 0.006), darkFuller * 0.90);
        col += AB_SA_STAR_WHITE * (cuttingWire * 1.30);

        emit += mainTint * (metallicBelly * 2.15 + tightEdgeAura * 1.45) * (1.0 - darkFuller * 0.80)
              + accentTint * (spineSide * exp(-abs(normBack - 0.92) * 9.0) * activeSeg * flashFade * 1.65)
              + AB_SA_STAR_WHITE * (cuttingWire * 6.8);

        // 3) 居合一闪焦点横向变形星芒（Anamorphic Horizon Glint）
        vec2 focusP = dir * focusAlong + nrm * (off + sori * (focusAlong * focusAlong - 0.32));
        vec2 df = p - focusP;
        float focusReach = smoothstep(focusAlong - 0.12, focusAlong + 0.02, headPos);
        float glintFade = focusReach * (1.0 - smoothstep(0.05, 0.52, beatAge));
        if (glintFade > 0.005) {
            float horizSpike = exp(-abs(df.y) * 580.0 - abs(df.x) * 3.6);
            float perpNeedle = exp(-abs(dot(df, dir)) * 520.0 - abs(dot(df, nrm)) * 16.0) * 0.65;
            float starPin    = exp(-dot(df, df) * 1800.0);
            col += AB_SA_STAR_WHITE * ((starPin + horizSpike * 0.75) * glintFade);
            emit += (AB_SA_STAR_WHITE * (starPin * 6.2 + horizSpike * 4.2 + perpNeedle * 2.6)
                   + mainTint * (horizSpike * 2.2)) * glintFade;
        }
    }

    // ─── C. 沿断层切线高速飞溅的硬朗锐角三角形微晶残屑（替代圆糊光斑） ───
    float shardLife = smoothstep(0.01, 0.10, beatAge) * (1.0 - smoothstep(0.45, 1.35, beatAge));
    if (shardLife > 0.01 && abs(signedD) < 0.13) {
        float driftU = along - beatAge * 0.65;
        float driftV = signedD - sign(signedD + 1.0e-5) * (beatAge * 0.055);
        vec2 sGrid = vec2(driftU * 15.0 + seed * 19.0, driftV * 46.0);
        vec2 sId = floor(sGrid);
        vec2 sF = fract(sGrid) - 0.5;
        vec2 sh = abSaHash22(sId + vec2(seed * 31.0, 5.7));
        if (sh.x > 0.895) {
            vec2 q = stRot2(sh.y * ST_TAU + beatAge * 5.0) * (sF - (sh - 0.5) * 0.28);
            float tri = max(abs(q.x) * 1.65 + q.y, -q.y * 1.35) - 0.095;
            float chip = (1.0 - smoothstep(-0.018, 0.018, tri)) * exp(-abs(signedD) * 26.0) * shardLife;
            vec3 chipCol = mix(mainTint, AB_SA_STAR_WHITE, 0.55);
            col += chipCol * (chip * 0.90);
            emit += chipCol * (chip * 3.8);
        }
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

    // ─── 拍次 3：四拍片切刃断界剃刀处决 × 真半平面黑曜玻璃剪切错位 × 第 4 拍多边形黑曜碎块崩解！ ───
    if (slashStage > 0.01) {
        // 4 道经过黄金构图调校的紧绷斩击几何基准（交叉错落切割全画幅，绝不对称呆板！）
        vec2 dir1 = normalize(vec2( 0.885,  0.465)); vec2 nrm1 = vec2(-dir1.y, dir1.x); float off1 =  0.032; float sori1 =  0.055;
        vec2 dir2 = normalize(vec2( 0.555, -0.832)); vec2 nrm2 = vec2(-dir2.y, dir2.x); float off2 = -0.038; float sori2 = -0.062;
        vec2 dir3 = normalize(vec2(-0.842, -0.539)); vec2 nrm3 = vec2(-dir3.y, dir3.x); float off3 =  0.055; float sori3 =  0.050;
        vec2 dir4 = normalize(vec2( 0.991, -0.134)); vec2 nrm4 = vec2(-dir4.y, dir4.x); float off4 = -0.006; float sori4 =  0.038;

        // 逆向回溯累积空间错位（后一刀把前一刀的裂口与底层晶壁一并刚体剪断推歪！）
        vec2 pFor3 = screenP;
        vec2 pFor2 = screenP;
        vec2 pFor1 = screenP;
        vec2 pWall = screenP;
        float inVacuumGap = 0.0;
        float minFaultDist = 9.0;

        float aTmp;
        // Beat 4 刚体剪切
        float s4 = smoothstep(3.03, 3.24, slashStage);
        if (s4 > 0.004) {
            float d4 = sdTautKatanaCurve(screenP, dir4, nrm4, off4, sori4, aTmp);
            vec2 sh4 = dir4 * (((d4 >= 0.0) ? 1.0 : -1.0) * 0.072 * s4);
            pFor3 -= sh4; pFor2 -= sh4; pFor1 -= sh4; pWall -= sh4;
            minFaultDist = min(minFaultDist, abs(d4));
            inVacuumGap = max(inVacuumGap, 1.0 - smoothstep(0.007 * s4, 0.009 * s4, abs(d4)));
        }

        // Beat 3 刚体剪切
        float s3 = smoothstep(2.04, 2.28, slashStage);
        if (s3 > 0.004) {
            float d3 = sdTautKatanaCurve(pFor3, dir3, nrm3, off3, sori3, aTmp);
            vec2 sh3 = dir3 * (((d3 >= 0.0) ? 1.0 : -1.0) * 0.058 * s3);
            pFor2 -= sh3; pFor1 -= sh3; pWall -= sh3;
            minFaultDist = min(minFaultDist, abs(d3));
            inVacuumGap = max(inVacuumGap, 1.0 - smoothstep(0.0055 * s3, 0.0072 * s3, abs(d3)));
        }

        // Beat 2 刚体剪切
        float s2 = smoothstep(1.04, 1.28, slashStage);
        if (s2 > 0.004) {
            float d2 = sdTautKatanaCurve(pFor2, dir2, nrm2, off2, sori2, aTmp);
            vec2 sh2 = dir2 * (((d2 >= 0.0) ? 1.0 : -1.0) * 0.050 * s2);
            pFor1 -= sh2; pWall -= sh2;
            minFaultDist = min(minFaultDist, abs(d2));
            inVacuumGap = max(inVacuumGap, 1.0 - smoothstep(0.0048 * s2, 0.0064 * s2, abs(d2)));
        }

        // Beat 1 刚体剪切
        float s1 = smoothstep(0.04, 0.28, slashStage);
        if (s1 > 0.004) {
            float d1 = sdTautKatanaCurve(pFor1, dir1, nrm1, off1, sori1, aTmp);
            vec2 sh1 = dir1 * (((d1 >= 0.0) ? 1.0 : -1.0) * 0.042 * s1);
            pWall -= sh1;
            minFaultDist = min(minFaultDist, abs(d1));
            inVacuumGap = max(inVacuumGap, 1.0 - smoothstep(0.0042 * s1, 0.0058 * s1, abs(d1)));
        }

        // 1. 绘制被逐拍刚体剪断错位的深渊黑曜次元晶壁（克制幽暗，绝不喧宾夺主）
        evalShearedObsidianMonolith(pWall, slashStage, slashFlash, minFaultDist, t, seed, inVacuumGap, col, emit);

        // 2. 依次绘制四拍高张力片切刃断界剃刀斩（每条旧刀痕都会被后续新刀真实剪断错开！）
        // Beat 1（初闪·冷瓷白断界拔刀）：左下至右上昂扬斜挑
        evalRazorExecutionCut(
            pFor1, dir1, nrm1, off1, sori1,
            slashStage - 0.0, -0.08, 0.0052, 0.022,
            AB_SA_BP_PAPER, AB_SA_SILVER, seed + 0.11,
            col, emit
        );

        // Beat 2（反斩·空间冰青截断）：左上至右下陡峭劈断第 1 刀！
        evalRazorExecutionCut(
            pFor2, dir2, nrm2, off2, sori2,
            slashStage - 1.0, 0.05, 0.0062, 0.025,
            AB_SA_CYAN, AB_SA_SILVER, seed + 0.37,
            col, emit
        );

        // Beat 3（绝影次元网·主重斩 + 2 道 0.8px 极细副弦同时锁死空间！）：右上向左下对角绞杀
        evalRazorExecutionCut(
            pFor3, dir3, nrm3, off3, sori3,
            slashStage - 2.0, -0.04, 0.0070, 0.028,
            mix(AB_SA_CYAN, AB_SA_INDIGO, 0.38), AB_SA_MAGENTA, seed + 0.63,
            col, emit
        );
        if (slashStage > 2.02) {
            float subAge = slashStage - 2.02;
            float subFade = smoothstep(0.0, 0.10, subAge) * mix(1.0, 0.45, smoothstep(0.35, 1.4, subAge));
            float subA, subB;
            float dSub1 = abs(sdTautKatanaCurve(pFor3, normalize(vec2(-0.42, 0.907)), vec2(-0.907, -0.42), 0.24, -0.03, subA));
            float dSub2 = abs(sdTautKatanaCurve(pFor3, normalize(vec2( 0.95, 0.312)), vec2(-0.312,  0.95), -0.21, 0.03, subB));
            float chordWires = (exp(-dSub1 * 820.0) + exp(-dSub2 * 820.0)) * subFade;
            col += AB_SA_SILVER * (chordWires * 0.72);
            emit += mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.45) * (chordWires * 2.85);
        }

        // Beat 4（终焉破屏一闪·横贯天地的处决剃刀主斩 + 多边形黑曜次元镜彻底崩碎掀开！）
        evalRazorExecutionCut(
            screenP, dir4, nrm4, off4, sori4,
            slashStage - 3.0, 0.02, 0.0095, 0.034,
            AB_SA_CYAN, AB_SA_MAGENTA, seed + 0.89,
            col, emit
        );

        // ─── 第 4 拍高潮：多边形黑曜次元壁硬脆崩裂（彻底废除椭圆嘴唇口！沿直线多边形玻璃缝炸裂露出 Act V 高维魔方深渊！） ───
        float shatterProg = smoothstep(3.10, 3.98, slashStage);
        if (shatterProg > 0.004) {
            vec2 shGrid = pWall * 3.15 + vec2(seed * 9.7, -seed * 6.3);
            vec4 vorS = abSaVoronoiShards(shGrid, 0.92);
            float edgeD = vorS.x;
            float shardId = vorS.y;
            vec2 cellCenter = screenP + vorS.zw / 3.15;
            float rCell = length(cellCenter);

            // 中心交汇区黑曜碎块率先被第 4 刀震飞脱落，外围碎块依次崩裂扩张，与 Act V 开场无缝咬合！
            float triggerT = clamp(rCell * 0.48 + shardId * 0.20, 0.0, 0.62);
            float localBreak = clamp((shatterProg - triggerT) / max(1.0 - triggerT, 0.28), 0.0, 1.0);
            float breakEase = localBreak * localBreak * (3.0 - 2.0 * localBreak);

            // 每块多边形黑曜残片随爆裂向四周退缩分离，打开硬脆直线折角缺口！
            float polyGap = mix(0.001, 0.34, breakEase);
            float shardAlive = smoothstep(polyGap - 0.002, polyGap + 0.002, edgeD) * (1.0 - smoothstep(0.76, 0.98, localBreak));
            float voidReveal = 1.0 - shardAlive;
            float polyBevel = exp(-abs(edgeD - polyGap) * 420.0) * smoothstep(0.01, 0.14, localBreak) * (1.0 - smoothstep(0.84, 1.0, localBreak));

            if (voidReveal > 0.004) {
                // 崩碎缺口背后：直接透出 Act V 开场同一坐标的极夜冷靛深空与旋转 4D 超立方体神核！
                vec3 rayDir = normalize(vec3(screenP * 0.95, -1.25));
                vec2 peekTess = abSaTesseractField(screenP * 1.05, t * 0.85 + seed * 6.28, 0.46);
                float peekWire = exp(-peekTess.x * 360.0);
                float centerGlow = exp(-dot(screenP, screenP) * 5.2);

                vec3 act5PeekCol = abSaDeepStarfield(rayDir, t) * 0.95
                                 + AB_SA_ROYAL * (centerGlow * 0.42)
                                 + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, peekTess.y * 0.55) * (peekWire * 0.95);
                vec3 act5PeekEmit = AB_SA_ROYAL * (centerGlow * 0.85)
                                  + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.52) * (peekWire * 3.2);

                col = mix(col, act5PeekCol, voidReveal);
                emit = mix(emit, act5PeekEmit, voidReveal);
            }

            // 黑曜残片自身的 1.2px 锋利冰青玻璃断棱高光
            vec3 rimCol = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.55);
            col += rimCol * (polyBevel * 0.88);
            emit += rimCol * (polyBevel * 4.4);
        }

        // 四角克制手绘冲击速度丝（仅在每拍起刀爆闪瞬间一掠而过）
        float rEdge = length(screenP * vec2(0.82, 1.0));
        float outerRing = smoothstep(0.48, 0.94, rEdge);
        if (outerRing > 0.01 && slashFlash > 0.04) {
            float radAng = stSafeAtan(screenP.y, screenP.x);
            float beatIdx = floor(slashStage);
            float rayN = stNoise2(vec2(radAng * 56.0 + beatIdx * 11.3, rEdge * 2.5));
            float speedLines = smoothstep(0.88, 0.99, rayN) * outerRing * slashFlash * 0.68;
            vec3 lineTint = (beatIdx < 0.5) ? AB_SA_BP_PAPER : mix(AB_SA_SILVER, AB_SA_CYAN, 0.48);
            col += lineTint * (speedLines * 0.52);
            emit += lineTint * (speedLines * 1.15);
        }
    }

    outColor = vec4(max(stSanitize(col), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(9.5)), 0.0);
}
