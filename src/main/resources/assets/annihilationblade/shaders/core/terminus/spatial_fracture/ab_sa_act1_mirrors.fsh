#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_sa_common.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SA 导演过场 · Prologue 真 3D 碎屏破界转场 & Act I「万象碎界·高维镜碑裂谷 → 斩碎拨幕揭露碎星核」
// 双输出 MRT（outColor + outEmit），100% 原画冷靛宇宙色板（0% 暖金）
//   - 核心视觉叙事：
//       1. 镜头沿极夜高维深渊走廊高速俯冲，四周环绕 14 座精确 3D 射线-倾斜平面求交（Ray-Plane Intersection）
//          的不规则黑曜空间镜碑，内部实时折射 360° 真实 Minecraft 战场；
//       2. 终幕叙事破壁衔接（Step T5d · 彻底取代生硬 Alpha 淡入淡出）：
//          - 临近裂谷尽头时，前方镜碑群向中轴聚拢构成层叠黑曜镜障；
//          - [finaleCleave 0->1] 交叉十字断界居合刀光贯空斩落，将整群 3D 镜碑在三维空间中十字四裂斩碎，
//            灼亮 1.5px 断口刃缝间率先透出背后 Act II 碎星终焉核的冷靛紫髓微光；
//          - [finalePart 0->1] 剑压气浪将四分五裂的 3D 镜碑碎片群向左右上下四周强行拨开掀散，
//            碎片翻滚擦过镜头两侧，豁然揭露出深空正中央巍峨崩解的 Act II「碎星终焉核」，实现零跳变无缝交接！
// =================================================================================================

uniform sampler2D Sampler0; // Prologue 实景交叉帧 / 尾段 Act II 碎星终焉核只读背景帧（scratchScene.color）
uniform sampler2D Sampler1; // Prologue 实景上游 Emit / 尾段 Act II 碎星终焉核只读背景 Emit（scratchScene.emit）
uniform sampler2D Sampler2; // WorldCapture / TesseractWorldSnapshot 3×2 立方图集
uniform sampler2D Sampler3; // 1024² 冷靛哈勃星云图集 (TERMINUS_CAUSALITY_NEBULA)
uniform sampler2D Sampler4; // 64×64 蓝噪声
uniform sampler3D Noise3D;  // 64³ 体积噪声（GL_TEXTURE12）

uniform vec2 OutSize;
uniform vec4 FrameMeta;  // x=frameIdx, y=timeSec, z=seed01, w=qualitySteps
uniform vec4 ActMeta;    // x=actProgress(0..1), y=opacity(0..1), z=worldCaptureFaceSize, w=worldCaptureReady(0/1)
uniform vec4 BreakMeta;  // x=碎屏转场进度(0=纯Act1, 0..1=真实世界炸裂掀开), y=hasPrevEmit(0/1), z=camRollRad, w=slashIntensity(0..1)
uniform vec4 FinaleMeta; // x=finaleCleave(0..1 斩碎镜群), y=finalePart(0..1 向四周拨开碎片群), z=act2BackdropMix(0..1), w=cleaveFlash(0..1)

in vec2 texCoord;
out vec4 outColor;
out vec4 outEmit;

// 不规则锐角五边形镜碑 2D 有向距离场（< 0 为镜碑内部，精确构造锋利碎玻璃多面体剪影）
float sdIrregularShardPoly(vec2 p, vec2 size, float variant) {
    vec2 q = p / max(size, vec2(0.05));
    float a0 = 0.22 + variant * 0.35;
    float a1 = 1.42 - variant * 0.24;
    float a2 = 2.68 + variant * 0.28;
    float a3 = -2.28 - variant * 0.22;
    float a4 = -0.96 + variant * 0.31;

    float d = dot(q, vec2(cos(a0), sin(a0))) - 0.86;
    d = max(d, dot(q, vec2(cos(a1), sin(a1))) - 0.94);
    d = max(d, dot(q, vec2(cos(a2), sin(a2))) - 0.82);
    d = max(d, dot(q, vec2(cos(a3), sin(a3))) - 0.90);
    d = max(d, dot(q, vec2(cos(a4), sin(a4))) - 0.84);
    return d * min(size.x, size.y);
}

// 镜碑内部万象世界映射：高保真保留真实战场建筑/山川/天空结构，无快照时合成高反差倒悬立体天际线
vec3 sampleMirrorWorldView(vec3 reflDir, float wcReady, float wcFace, float slabSeed, float t) {
    vec3 d = normalize(reflDir + vec3(1.0e-5));
    float invertFlag = step(0.45, fract(slabSeed * 7.13));
    vec3 sampleD = normalize(vec3(d.x, mix(d.y, -d.y * 0.92 + 0.08, invertFlag), d.z));

    if (wcReady > 0.5) {
        vec3 sideShift = normalize(cross(sampleD, vec3(0.0, 1.0, 0.1)) + vec3(1.0e-4)) * 0.010;
        float rCh = abSaSampleWorldCapture(Sampler2, normalize(sampleD + sideShift), wcFace).r;
        vec3 gzb  = abSaSampleWorldCapture(Sampler2, sampleD, wcFace).rgb;
        float bCh = abSaSampleWorldCapture(Sampler2, normalize(sampleD - sideShift), wcFace).b;
        vec3 raw = max(vec3(rCh, gzb.g, bCh), vec3(0.0));

        float lum = stLuma(raw);
        float contrastLum = smoothstep(0.05, 0.72, lum);
        vec3 naturalCool = vec3(raw.r * 0.42, raw.g * 0.78, raw.b * 1.25);
        vec3 sapphire = mix(vec3(0.005, 0.014, 0.048), mix(AB_SA_ROYAL * 1.15, mix(AB_SA_CYAN, AB_SA_SILVER, 0.45), contrastLum), contrastLum);
        return mix(sapphire, naturalCool * (0.45 + 0.85 * contrastLum), 0.38);
    }

    float vy = sampleD.y;
    float az = stSafeAtan(sampleD.z, sampleD.x);
    float cityCol = floor(az * 14.0 + slabSeed * 19.0);
    float colFrac = fract(az * 14.0 + slabSeed * 19.0);
    float towerH = -0.04 + 0.28 * pow(stHash11(cityCol * 3.7 + 1.1), 1.5);
    float inSky = smoothstep(towerH - 0.005, towerH + 0.005, vy);

    vec3 skyGrad = mix(AB_SA_ROYAL * 0.85, AB_SA_CYAN * 0.48, smoothstep(-0.05, 0.55, vy))
                 + abSaDeepStarfield(sampleD, t) * 0.75;
    vec4 skyCrack = abSaVoronoiShards(vec2(az * 3.0, vy * 3.8) + vec2(slabSeed * 9.0), 0.88);
    float skyEdge = 1.0 - smoothstep(0.002, 0.012, skyCrack.x);
    skyGrad += AB_SA_SILVER * (skyEdge * 0.58);

    float towerEdge = exp(-min(colFrac, 1.0 - colFrac) * 65.0) * 0.55 + exp(-abs(vy - towerH) * 180.0) * 0.75;
    vec3 monolith = vec3(0.003, 0.007, 0.022) + AB_SA_CYAN * (towerEdge * 0.65);
    return mix(monolith, skyGrad, inSky);
}

// 评估真 3D 透视高维镜碑深渊走廊 + 尾段「十字斩碎镜群 → 拨开碎片帷幕发现 Act II 碎星核」
void evalMirrorCanyon3D(
    vec2 uv, vec2 screenP, float t, float actP, float seed, float wcFace, float wcReady, float slashPower,
    vec4 finaleMeta, out vec3 canyonCol, out vec3 canyonEmit
) {
    float finaleCleave = clamp(finaleMeta.x, 0.0, 1.0);
    float finalePart   = clamp(finaleMeta.y, 0.0, 1.0);
    float act2Mix      = clamp(finaleMeta.z, 0.0, 1.0);
    float cleaveFlash  = clamp(finaleMeta.w, 0.0, 1.0);

    // 1. 构建沿 -Z 穿行的 3D 相机射线：进入尾段斩碎拨幕期（actP > 0.64）时锁定走廊推进深度，避免无限循环刷出未拨开的新镜碑！
    float cruiseP = (actP <= 0.64) ? actP : (0.64 + (actP - 0.64) * (1.0 - 0.78 * smoothstep(0.64, 1.0, actP)));
    float camAdvance = cruiseP * 24.0;
    float swayFade = 1.0 - finalePart;
    vec2 sway = vec2(sin(actP * ST_PI * 1.5) * 0.22, cos(actP * ST_PI) * 0.14) * swayFade;
    vec3 ro = vec3(sway, -camAdvance);
    vec3 rd = normalize(vec3(screenP * 0.96, -1.22));

    // 2. 极夜深渊底色 vs 镜群深处待揭晓的 Act II「碎星终焉核」真实画面
    vec3 canyonBgCol = abSaDeepStarfield(rd, t) * 0.62;
    vec2 nebUv = fract(vec2(stSafeAtan(rd.x, -rd.z) / ST_TAU + 0.5, rd.y * 0.5 + 0.5));
    vec3 neb = max(stSanitize(textureLod(Sampler3, nebUv, 0.0).rgb), vec3(0.0));
    canyonBgCol += mix(AB_SA_ROYAL, AB_SA_INDIGO, 0.42) * (pow(clamp(stLuma(neb), 0.0, 1.0), 1.8) * 0.14);
    vec3 canyonBgEmit = vec3(0.0);

    float corridorKeep = 1.0 - smoothstep(0.05, 0.72, act2Mix);
    if (corridorKeep > 0.01) {
        // 2a. 四壁向中心消失点透视汇聚的极细高维光轨（随冲出走廊口自然消隐）
        float tunnelWallDist = 3.35 + finalePart * 2.5;
        vec2 tWalls = (vec2(tunnelWallDist) - sign(rd.xy) * ro.xy) / max(abs(rd.xy), vec2(1.0e-4));
        float tCorridor = min(tWalls.x, tWalls.y);
        if (tCorridor > 0.5 && tCorridor < 52.0) {
            vec3 wp = ro + rd * tCorridor;
            float depthAtt = exp(-tCorridor * 0.072) * smoothstep(52.0, 8.0, tCorridor) * corridorKeep;
            float hitVertical = step(tWalls.x, tWalls.y);
            float latCoord = mix(wp.x, wp.y, hitVertical);
            float zRib = exp(-abs(fract(wp.z * 0.25) - 0.5) * 56.0);
            float fineChord = exp(-abs(fract(latCoord * 1.5) - 0.5) * 48.0);
            vec3 railCol = mix(AB_SA_ROYAL, AB_SA_CYAN, 0.45) * ((zRib * 0.42 + fineChord * 0.24) * depthAtt);
            canyonBgCol += railCol * 0.26;
            canyonBgEmit += railCol * 0.52;
        }

        // 2b. 深渊尽头消失点信标（在 Act II 碎星核接管深空前指引航向）
        vec2 vanishP = rd.xy / max(-rd.z, 0.15) - sway * 0.06;
        float rV = length(vanishP);
        float portalScale = mix(0.32, 0.54, clamp(actP * 1.2, 0.0, 1.0));
        vec2 tess = abSaTesseractField(vanishP, t * 0.58 + seed * 6.28, portalScale);
        float tessWire = exp(-tess.x * 165.0) * smoothstep(0.95, 0.10, rV) * corridorKeep;
        vec4 endVor = abSaVoronoiShards(vanishP * 4.2 + vec2(seed * 7.1, -seed * 5.3), 0.88);
        float endCrack = (1.0 - smoothstep(0.0018, 0.0085, endVor.x)) * smoothstep(1.05, 0.16, rV) * 0.72 * corridorKeep;
        float endHalo = exp(-rV * rV * 5.8) * corridorKeep;

        canyonBgCol += AB_SA_ROYAL * (endHalo * 0.34) + AB_SA_CYAN * (endCrack * 0.38) + mix(AB_SA_CYAN, AB_SA_SILVER, tess.y) * (tessWire * 0.85);
        canyonBgEmit += AB_SA_CYAN * (endCrack * 1.35 + endHalo * 0.45) + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.45) * (tessWire * 2.45);
    }

    // 采样只读 scratchScene 中实时渲染的 Act II「碎星终焉核」作为镜碑帷幕背后的真实深空景象！
    vec3 act2Col = vec3(0.0);
    vec3 act2Emit = vec3(0.0);
    if (act2Mix > 0.002) {
        act2Col  = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
        act2Emit = max(stSanitize(textureLod(Sampler1, uv, 0.0).rgb), vec3(0.0));
    }
    vec3 col  = mix(canyonBgCol, act2Col, act2Mix);
    vec3 emit = mix(canyonBgEmit, act2Emit, act2Mix);

    // 3. 14 座真 3D 倾斜黑曜镜碑：常规穿行 -> 聚拢成镜障 -> 十字斩碎成 56 块残片 -> 向四周霸道拨开揭露碎星核！
    const int SLAB_COUNT = 14;
    float baseZ = floor(camAdvance / 2.6) * 2.6;
    float gatherVeil = smoothstep(0.42, 0.68, actP) * (1.0 - smoothstep(0.02, 0.55, finalePart));
    float partEase = finalePart * finalePart * (3.0 - 2.0 * finalePart);

    for (int k = SLAB_COUNT - 1; k >= 0; k--) {
        float slotZ = -(baseZ + float(k) * 2.6 + 2.2);
        float slabIdx = floor(-slotZ / 2.6 + 0.5);
        vec3 h = abSaHash33(vec3(slabIdx * 3.17, seed * 19.3, slabIdx * 0.71));

        float ringAng = slabIdx * 2.39996 + seed * ST_TAU;
        // 斩碎前夕中近景镜碑向中央视轴聚拢掩映成帷幕，使“斩碎后拨开镜群才赫然发现背后碎星核”产生强烈戏剧反差！
        float baseRad = mix(1.55, 3.05, h.x);
        float veilRad = mix(0.55, 1.85, h.x);
        float ringRad = mix(baseRad, veilRad, gatherVeil * smoothstep(26.0, 5.0, float(k) * 2.2));

        // ─── 拨开碎片群（finalePart 0 -> 1）：由中心近处率先破开，各镜碑集群沿径向左右上下大幅掀开并向镜头两侧后掠！ ───
        float layerDelay = clamp(float(k) / float(SLAB_COUNT) * 0.30, 0.0, 0.30);
        float localPart = clamp((finalePart - layerDelay) / max(1.0 - layerDelay, 0.35), 0.0, 1.0);
        float lpEase = localPart * localPart * (3.0 - 2.0 * localPart);

        vec2 outwardDir = vec2(cos(ringAng), sin(ringAng) * 0.86);
        // 强制左右双翼主导分流（如同双掌向左右两侧拨开重重破碎镜幕！），彻底让出中央黄金宽银幕画幅
        outwardDir.x += ((outwardDir.x >= 0.0) ? 0.68 : -0.68);
        outwardDir = normalize(outwardDir);

        vec2 partXY = outwardDir * (lpEase * mix(5.4, 8.8, h.y));
        float partZ = lpEase * mix(2.8, 5.6, h.z); // 同时向镜头后侧掠过

        vec3 slabCenter = vec3(
            cos(ringAng) * ringRad + partXY.x,
            sin(ringAng) * ringRad * 0.82 + partXY.y,
            slotZ + partZ
        );

        // 真 3D 倾斜镜面法线：拨开时镜片随气浪向外侧翻滚倾斜（折射出碎星核侧向寒芒）
        vec3 toAxis = normalize(vec3(-cos(ringAng), -sin(ringAng), 0.0));
        float wobble = sin(t * (0.9 + h.y * 0.8) + slabIdx * 1.7) * 0.16;
        vec3 partTilt = vec3(outwardDir * (lpEase * 1.15), lpEase * 0.35);
        vec3 slabN = normalize(vec3(0.0, 0.0, 1.0) * 0.62 + toAxis * (0.58 + wobble) + vec3(0.0, h.z - 0.5, 0.0) * 0.28 + partTilt);

        float denom = dot(rd, slabN);
        if (abs(denom) < 0.06) {
            continue;
        }
        float hitT = dot(slabCenter - ro, slabN) / denom;
        if (hitT < 0.38 || hitT > 34.0) {
            continue;
        }

        vec3 hitP = ro + rd * hitT;
        vec3 upRef = (abs(slabN.y) > 0.88) ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0);
        vec3 slabU = normalize(cross(upRef, slabN));
        vec3 slabV = cross(slabN, slabU);
        vec2 lp = vec2(dot(hitP - slabCenter, slabU), dot(hitP - slabCenter, slabV));

        // ─── 空间刀锋真三维切断 + 终幕十字四裂斩碎（finaleCleave）：将每座大镜碑刚体劈成 4 块飞散锋锐残片！ ───
        float regularCut = smoothstep(14.5, 5.5, hitT) * step(0.34, fract(slabIdx * 0.618 + seed)) * slashPower;
        float primaryCutAmt = max(regularCut, finaleCleave);

        float cutAngA = (h.y - 0.5) * 1.4 + 0.48;
        vec2 cutDirA = vec2(cos(cutAngA), sin(cutAngA));
        vec2 cutNrmA = vec2(-cutDirA.y, cutDirA.x);
        float signedCutA = dot(lp, cutNrmA) - (h.z - 0.5) * 0.22;
        float sideA = (signedCutA >= 0.0) ? 1.0 : -1.0;

        // 第二道正交斜斩面（专在终幕 finaleCleave 爆发，把镜碑一刀四裂斩成碎块群！）
        float cutAngB = cutAngA + 1.38 + (h.x - 0.5) * 0.35;
        vec2 cutDirB = vec2(cos(cutAngB), sin(cutAngB));
        vec2 cutNrmB = vec2(-cutDirB.y, cutDirB.x);
        float signedCutB = dot(lp, cutNrmB) + (h.x - 0.5) * 0.18;
        float sideB = (signedCutB >= 0.0) ? 1.0 : -1.0;

        float slipA = 0.32 * regularCut + (0.24 * finaleCleave + 0.95 * lpEase);
        float gapA  = 0.042 * regularCut + (0.068 * finaleCleave + 0.36 * lpEase);
        float slipB = 0.22 * finaleCleave + 0.85 * lpEase;
        float gapB  = 0.058 * finaleCleave + 0.32 * lpEase;

        vec2 shiftedLp = lp
                       - cutDirA * (sideA * slipA) - cutNrmA * (sideA * gapA)
                       - cutDirB * (sideB * slipB) - cutNrmB * (sideB * gapB);

        // 拨开时每块四分之一子残片各自带微旋转散开，彻底呈现“碎镜群被拨开”的立体颗粒层次
        float subRot = (sideA * 0.22 - sideB * 0.17) * (0.35 * finaleCleave + 1.15 * lpEase);
        if (abs(subRot) > 1.0e-4) {
            shiftedLp = stRot2(subRot) * shiftedLp;
        }

        float inCutGapA = step(abs(signedCutA), gapA) * step(0.005, primaryCutAmt);
        float inCutGapB = step(abs(signedCutB), gapB) * step(0.005, finaleCleave);
        float inAnyGap = max(inCutGapA, inCutGapB);

        vec2 slabSize = vec2(mix(0.95, 1.75, h.y), mix(0.85, 1.55, h.z));
        float sd = sdIrregularShardPoly(shiftedLp, slabSize, h.x);

        float aa = clamp(hitT * 0.0022, 0.004, 0.025);
        float outerMask = (1.0 - smoothstep(0.045 - aa, 0.045 + aa, sd)) * (1.0 - inAnyGap);
        float distFade = smoothstep(34.0, 22.0, hitT) * smoothstep(0.38, 1.05, hitT) * (1.0 - smoothstep(0.84, 1.0, localPart));
        float mask = outerMask * distFade;

        if (mask > 0.01) {
            float glassMask = 1.0 - smoothstep(-aa, aa, sd);
            float obsidianRimMask = clamp(outerMask - glassMask, 0.0, 1.0);

            vec3 faceN = (denom < 0.0) ? slabN : -slabN;
            vec3 reflDir = reflect(rd, faceN);
            vec3 worldRefl = sampleMirrorWorldView(reflDir, wcReady, wcFace, h.x + slabIdx * 0.13, t);
            float fresnel = pow(1.0 - clamp(abs(denom), 0.0, 1.0), 3.2);

            // 当背后已是 Act II 碎星核时，半透黑曜镜片还会带棱镜折射透出一丝背后碎星核的幽蓝紫星光！
            if (act2Mix > 0.05) {
                vec2 refrUv = clamp(uv + faceN.xy * 0.032, vec2(0.002), vec2(0.998));
                vec3 behindStar = max(stSanitize(textureLod(Sampler0, refrUv, 0.0).rgb), vec3(0.0));
                worldRefl = mix(worldRefl, behindStar * vec3(0.65, 0.88, 1.20), act2Mix * 0.46);
            }

            float specSheen = exp(-pow(dot(shiftedLp, vec2(0.62, 0.78)) - sin(t * 1.4 + slabIdx) * 0.45, 2.0) * 18.0) * 0.22;
            float hairCrack = exp(-abs(dot(shiftedLp, vec2(0.7, -0.71)) + 0.15) * 110.0) * (0.38 + 0.45 * finaleCleave);

            vec2 gradDir = normalize(shiftedLp + vec2(1.0e-4));
            vec2 toCenter2D = normalize(vec2(dot(-slabCenter, slabU), dot(-slabCenter, slabV)) + vec2(1.0e-4));
            float litSide = smoothstep(-0.10, 0.80, dot(gradDir, toCenter2D));
            float sharpBevel = exp(-abs(sd) / max(0.014, aa * 1.3)) * (0.08 + 0.92 * litSide);

            // 双十字新鲜斩断刃唇（1.5px 极锐冰青×恒星白切口寒芒）
            float cutLipA = exp(-max(abs(signedCutA) - gapA, 0.0) * 110.0) * step(sd, 0.025) * primaryCutAmt;
            float cutLipB = exp(-max(abs(signedCutB) - gapB, 0.0) * 110.0) * step(sd, 0.025) * finaleCleave;
            float cutLip = max(cutLipA, cutLipB) * (1.0 + 0.65 * cleaveFlash);

            vec3 glassBody = worldRefl * (0.84 + 0.20 * fresnel)
                           + AB_SA_SILVER * (fresnel * 0.20 + hairCrack * 0.32 + specSheen)
                           + AB_SA_CYAN * (sharpBevel * 0.62);
            vec3 obsidianFrame = mix(AB_SA_ABYSS * 0.28, AB_SA_ROYAL * 0.22, fresnel);
            vec3 slabCol = mix(glassBody, obsidianFrame, obsidianRimMask * 0.92)
                         + AB_SA_STAR_WHITE * (cutLip * 0.88);

            col = mix(col, slabCol, mask * 0.96);

            vec3 bevelTint = mix(AB_SA_CYAN, AB_SA_SILVER, h.y * 0.45);
            vec3 cutTint = (int(slabIdx) % 4 == 0) ? mix(AB_SA_CYAN, AB_SA_MAGENTA, 0.45) : AB_SA_CYAN;
            emit = mix(emit, vec3(0.0), mask * 0.58)
                 + bevelTint * (sharpBevel * mask * (2.55 + 0.85 * lpEase))
                 + mix(cutTint, AB_SA_STAR_WHITE, 0.55) * (cutLip * mask * 4.4);
        }
    }

    // 4. 常规穿梭镜间剃刀斩丝（拨开尾段自动收刀，交由终幕十字破障主斩接管！）
    float roamSlashWeight = slashPower * (1.0 - smoothstep(0.05, 0.45, finaleCleave));
    if (roamSlashWeight > 0.01) {
        for (int s = 0; s < 4; s++) {
            float sf = float(s);
            float cycle = fract(actP * 2.0 + sf * 0.25 + seed * 0.41);
            float sFade = smoothstep(0.0, 0.08, cycle) * (1.0 - smoothstep(0.28, 0.68, cycle));
            if (sFade <= 0.005) {
                continue;
            }
            float ang = sf * 0.86 + 0.38 + seed * 4.1 + floor(actP * 2.0 + sf * 0.25) * 0.65;
            vec2 nrm = vec2(cos(ang), sin(ang));
            vec2 dir = vec2(-nrm.y, nrm.x);
            float off = (fract(sf * 0.43 + seed) - 0.5) * 0.52;
            float along = dot(screenP, dir);
            float dLine = abs(dot(screenP, nrm) - off);

            float headPos = mix(-1.45, 1.45, clamp(cycle * 2.9, 0.0, 1.0));
            float tailPos = headPos - 1.15;
            float segMask = smoothstep(tailPos, tailPos + 0.42, along) * (1.0 - smoothstep(headPos - 0.03, headPos + 0.02, along));
            float taper = sin(clamp((along - tailPos) / 1.15, 0.0, 1.0) * ST_PI);

            float razorCore = exp(-dLine * 460.0) * segMask * taper * sFade;
            float tightHalo = exp(-dLine * 145.0) * segMask * taper * sFade;
            vec3 slashTint = (s == 3) ? mix(AB_SA_CYAN, AB_SA_MAGENTA, 0.52) : AB_SA_CYAN;

            col += AB_SA_STAR_WHITE * (razorCore * 0.90 * roamSlashWeight);
            emit += (slashTint * tightHalo * 1.85 + AB_SA_STAR_WHITE * razorCore * 4.8) * roamSlashWeight;
        }
    }

    // 5. 终幕「破障十字斩 + 碎片飞溅气浪」（finaleCleave 爆发瞬间贯通全屏的 1.5px 十字交叉断界刀闪与微晶碎屑！）
    if (cleaveFlash > 0.005 || (finalePart > 0.01 && finalePart < 0.96)) {
        // 5a. 贯通银幕的 X 型双剃刀断界切线（一刀斩碎全部前路镜障）
        if (cleaveFlash > 0.005) {
            vec2 nA = normalize(vec2(-0.52, 0.854));
            vec2 nB = normalize(vec2( 0.56, 0.828));
            float dA = abs(dot(screenP, nA) - 0.015);
            float dB = abs(dot(screenP, nB) + 0.012);
            float spanEnv = smoothstep(1.42, 0.15, abs(screenP.x));

            float coreX = (exp(-dA * 720.0) + exp(-dB * 720.0)) * spanEnv * cleaveFlash;
            float haloX = (exp(-dA * 220.0) + exp(-dB * 220.0)) * spanEnv * cleaveFlash;
            // 十字交点剃刀级变形水平星芒 + 针尖星核（杜绝柔雾白球！）
            float crossPin   = exp(-dot(screenP, screenP) * 1650.0) * cleaveFlash;
            float horizGlint = exp(-abs(screenP.y) * 560.0 - abs(screenP.x) * 4.2) * cleaveFlash;

            col += AB_SA_STAR_WHITE * (coreX * 1.10 + crossPin * 1.15 + horizGlint * 0.75);
            emit += AB_SA_CYAN * (haloX * 1.95 + horizGlint * 2.1)
                  + AB_SA_STAR_WHITE * (coreX * 5.8 + crossPin * 5.2 + horizGlint * 3.6);
        }

        // 5b. 伴随拨开镜群向屏幕外围飞散的锋锐微型三角形碎玻璃星屑（增强物理拨幕感）
        float dustEnv = sin(clamp(finalePart, 0.0, 1.0) * ST_PI) * smoothstep(0.18, 0.52, length(screenP));
        if (dustEnv > 0.01) {
            float angP = stSafeAtan(screenP.y, screenP.x);
            float rP = length(screenP);
            vec2 dustGrid = vec2(angP * 14.0, log(max(rP, 0.06)) * 6.5 - partEase * 4.8);
            vec2 dCell = floor(dustGrid);
            vec2 dFrac = fract(dustGrid) - 0.5;
            vec2 dh = abSaHash22(dCell + vec2(seed * 37.0, 11.3));
            if (dh.x > 0.86) {
                vec2 pRot = stRot2(dh.y * ST_TAU + t * 2.4) * (dFrac - (dh - 0.5) * 0.35);
                // 极小锐角三角晶屑
                float triD = max(abs(pRot.x) * 1.7 + pRot.y, -pRot.y * 1.3) - 0.085;
                float speck = (1.0 - smoothstep(-0.015, 0.015, triD)) * dustEnv;
                vec3 speckCol = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, dh.y);
                col += speckCol * (speck * 0.85);
                emit += speckCol * (speck * 2.9);
            }
        }
    }

    canyonCol = col;
    canyonEmit = emit;
}

void main() {
    vec2 uv = texCoord;
    float aspect = OutSize.x / max(OutSize.y, 1.0);
    vec2 screenP = (uv - 0.5) * vec2(aspect, 1.0);
    float roll = BreakMeta.z;
    if (abs(roll) > 1.0e-4) {
        screenP = stRot2(roll) * screenP;
    }

    float timeSec = FrameMeta.y;
    float seed = FrameMeta.z;
    float actP = clamp(ActMeta.x, 0.0, 1.0);
    float opacity = clamp(ActMeta.y, 0.0, 1.0);
    float wcFace = max(ActMeta.z, 32.0);
    float wcReady = ActMeta.w;
    float breakProg = clamp(BreakMeta.x, 0.0, 1.0);
    float slashPower = clamp(BreakMeta.w, 0.0, 1.0);

    vec3 canyonCol;
    vec3 canyonEmit;
    evalMirrorCanyon3D(uv, screenP, timeSec, actP, seed, wcFace, wcReady, slashPower, FinaleMeta, canyonCol, canyonEmit);

    vec3 finalCol = canyonCol;
    vec3 finalEmit = canyonEmit;

    // ─── Prologue 46~56t 碎屏破界转场：真实世界视口沿 1.5px 锋锐玻璃切线炸裂掀开，无缝坠入 3D 镜碑裂谷！ ───
    if (breakProg > 0.002 && breakProg < 0.998 && FinaleMeta.z < 0.001) {
        vec3 realEmit = (BreakMeta.y > 0.5) ? max(stSanitize(textureLod(Sampler1, uv, 0.0).rgb), vec3(0.0)) : vec3(0.0);

        vec2 shatterGrid = screenP * 3.8 + vec2(seed * 13.7, -seed * 8.9);
        vec4 vor = abSaVoronoiShards(shatterGrid, 0.92);
        float edgeD = vor.x;
        float shardId = vor.y;
        vec2 shardCenterP = screenP + vor.zw / 3.8;
        float distC = length(shardCenterP);

        float waveStart = clamp(distC * 0.40 + shardId * 0.16, 0.0, 0.50);
        float localFly = clamp((breakProg - waveStart) / max(1.0 - waveStart, 0.25), 0.0, 1.0);
        float flyEase = localFly * localFly * (3.0 - 2.0 * localFly);

        float crackGap = mix(0.003, 0.32, flyEase);
        float shardPresent = smoothstep(crackGap, crackGap + 0.008, edgeD) * (1.0 - smoothstep(0.74, 0.98, localFly));

        vec2 flyDir = normalize(shardCenterP + vec2(1.0e-4, 1.0e-4));
        vec2 shardUvShift = -flyDir * (flyEase * 0.20) + (abSaHash22(vec2(shardId * 29.0, seed)) - 0.5) * (flyEase * 0.07);
        vec2 suvR = clamp(uv + shardUvShift + flyDir * (0.006 * flyEase), vec2(0.001), vec2(0.999));
        vec2 suvG = clamp(uv + shardUvShift, vec2(0.001), vec2(0.999));
        vec2 suvB = clamp(uv + shardUvShift - flyDir * (0.006 * flyEase), vec2(0.001), vec2(0.999));

        vec3 shardScene = vec3(
            max(stSanitize(textureLod(Sampler0, suvR, 0.0).rgb).r, 0.0),
            max(stSanitize(textureLod(Sampler0, suvG, 0.0).rgb).g, 0.0),
            max(stSanitize(textureLod(Sampler0, suvB, 0.0).rgb).b, 0.0)
        );
        float bevel = exp(-max(edgeD - crackGap, 0.0) * 185.0) * shardPresent;
        shardScene = mix(shardScene, shardScene * vec3(0.45, 0.68, 1.10), flyEase * 0.65) * (1.0 - flyEase * 0.26);

        finalCol = mix(canyonCol, shardScene, shardPresent);
        vec3 crackGlow = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.55) * (bevel * (3.6 + 2.0 * (1.0 - flyEase)));
        finalEmit = mix(canyonEmit, realEmit * (1.0 - flyEase * 0.7), shardPresent) + crackGlow;
    } else if (opacity < 0.995 && FinaleMeta.z < 0.001) {
        vec3 realWorld = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
        vec3 realEmit = (BreakMeta.y > 0.5) ? max(stSanitize(textureLod(Sampler1, uv, 0.0).rgb), vec3(0.0)) : vec3(0.0);
        finalCol = mix(realWorld, canyonCol, opacity);
        finalEmit = mix(realEmit, canyonEmit, opacity);
    }

    outColor = vec4(max(stSanitize(finalCol), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(finalEmit), vec3(0.0)), vec3(9.5)), 0.0);
}
