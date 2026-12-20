#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_sa_common.glsl>

// =================================================================================================
// 湮灭之刃 3.0 Step T5.5 · 四维超立方体独立真维度（annihilationblade:tesseract_4d）
// 《星际穿越》五维超立方体建筑语言降维重铸 × 100% 湮灭冷靛宇宙色板（0% 暖金）× 真实 MC 世界时间切片
//
// 核心渲染架构（OpenGL 3.2 Core / GLSL 150，双输出 MRT：outColor + outEmit）：
//   1. 精确 3D DDA 网格光线步进（Amanatides-Woo，24 层正交超晶格穿透）：零步进伪影、世界坐标绝对锁定双面一致；
//   2. 高反差电影建筑构图（深黑曜实心巨梁 × 锐利冷银退阶倒角 × 密集明暗交错时间拉丝光弦帘幕 × 真实世界时间切片透窗）：
//      - 压深建筑暗部与虚空纵深至极夜渊黑（avgLuma ~ 0.19~0.24），令冰青/星白光弦与冻结世界窗口具备强烈 IMAX 反差；
//      - 约 42% 格窗嵌入跨维冻结的 360° WorldSnapshotTex 真实 MC 世界时间切片（沿时间轴各向异性拉丝 + 细密胶片竖肋），
//        让玩家在四维空间里透过发光引力弦望见自己刚刚踏出的 Minecraft 真实世界与破碎战场残影！
//   3. 与 Minecraft 共享 R32F 硬件深度（Sampler1）像素级精确遮挡融合。
// =================================================================================================

uniform sampler2D Sampler0;         // 主场景线性 HDR
uniform sampler2D Sampler1;         // R32F 硬件深度
uniform sampler2D Sampler2;         // 黑体 LUT
uniform sampler2D Sampler3;         // 64×64 蓝噪声
uniform sampler3D Noise3D;          // 64³ 3D 噪声
uniform sampler2D PrevSceneEmit;    // 先前 Stage 4 Emit
uniform sampler2D WorldSnapshotTex; // 跨维冻结的 3×2 真实 MC 世界 360° 时间切片快照（GL_TEXTURE15）

uniform mat4 InvProj;
uniform mat4 InvView;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 FrameMeta;     // x=frameIdx, y=qualityScale, z=0, w=0
uniform vec4 CamWorldPos;   // xyz=玩家相机真实世界坐标, w=fadeAlpha(0..1)
uniform vec4 TesseractMeta; // x=intensity(0..1), y=cellSize(默认16.0), z=wPhase(4D截面相位), w=blueprintMix(0..1)
uniform vec4 SnapshotMeta;  // x=hasSnapshot(0/1), y=faceSize, z=maxSteps(12..26), w=0
uniform vec4 ReturnRiftPos; // xyz=归返主裂隙世界坐标, w=1

in vec2 texCoord;
out vec4 outColor;
out vec4 outEmit;

// 将冻结的 360° MC 真实世界切片沿时间轴做 3-tap 各向异性拉丝：
// 清晰保留地形/树影/建筑/破碎天穹轮廓，同时融汇冷靛冰青高维透窗质感（0% 暖金）
vec3 sampleWorldTimeSlice(vec3 sliceDir, vec3 stretchAxis, float alongPos, float hasSnap, float faceSz, float cellSeed) {
    vec3 d = normalize(sliceDir + vec3(1.0e-5));
    if (hasSnap > 0.5) {
        vec3 s0 = abSaSampleWorldCapture(WorldSnapshotTex, d, faceSz).rgb;
        vec3 s1 = abSaSampleWorldCapture(WorldSnapshotTex, normalize(d + stretchAxis * 0.036), faceSz).rgb;
        vec3 s2 = abSaSampleWorldCapture(WorldSnapshotTex, normalize(d - stretchAxis * 0.036), faceSz).rgb;
        vec3 raw = max((s0 * 0.56 + s1 * 0.22 + s2 * 0.22), vec3(0.0));
        float lum = stLuma(raw);
        // 保留 58% 真实世界可辨识色彩与明暗（仅抑制过暖黄红），叠加 42% 星渊冰青玻璃冷辉
        vec3 naturalCool = vec3(raw.r * 0.68, raw.g * 0.96, raw.b * 1.18);
        vec3 crystalGrade = mix(AB_SA_ABYSS * 1.6, mix(AB_SA_ROYAL * 1.15, AB_SA_CYAN * 0.95, smoothstep(0.18, 0.78, lum)), smoothstep(0.04, 0.85, lum));
        vec3 graded = mix(crystalGrade, naturalCool * 1.18, 0.58);
        // 细微时间切片水平微曝光纹
        float scan = 0.86 + 0.14 * sin(alongPos * 38.0 + cellSeed * 17.0);
        return graded * scan;
    }

    // 无快照兜底：合成高反差冷靛体素山脉剪影 + 碎裂星穹光幕记忆窗
    float horiz = smoothstep(-0.06, 0.10, d.y);
    float az = stSafeAtan(d.z, d.x);
    float ridgeH = -0.04 + 0.20 * stHash11(floor(az * 9.0 + cellSeed * 13.0))
                 + 0.08 * stHash11(floor(az * 23.0 - cellSeed * 7.0));
    float skyline = step(d.y, ridgeH);
    vec3 skyEcho = mix(AB_SA_ROYAL * 0.95, AB_SA_CYAN * 0.62, smoothstep(-0.08, 0.65, d.y))
                 + AB_SA_INDIGO * (0.28 * stFbm2(vec2(az * 2.8, d.y * 4.5 + alongPos * 0.2)));
    vec3 groundEcho = vec3(0.006, 0.024, 0.055) + AB_SA_ROYAL * (0.20 * smoothstep(-0.45, 0.0, d.y));
    vec3 fallback = mix(groundEcho, skyEcho, horiz);
    fallback = mix(fallback, vec3(0.004, 0.012, 0.036) + AB_SA_CYAN * 0.10, skyline * (1.0 - horiz * 0.35));
    vec4 vEcho = abSaVoronoiShards(vec2(az * 2.6, d.y * 3.8) + vec2(cellSeed * 5.0), 0.86);
    float vLine = 1.0 - smoothstep(0.008, 0.036, vEcho.x);
    return fallback + AB_SA_CYAN * (vLine * 0.42 * horiz);
}

// 评估单道 16m×16m 正交四维超立方体格面（返回 rgba: rgb=直视色彩, a=不透明度; outFaceEmit=HDR 泛光）
vec4 evalTesseractFace(
    vec2 uvFace, vec3 wallId, int axisIdx, float distM, float cosIncidence,
    float timeSec, float wPhase, float hasSnap, float faceSz, float bpMix,
    out vec3 outFaceEmit
) {
    outFaceEmit = vec3(0.0);

    vec2 p = uvFace - 0.5;
    float ax = abs(p.x);
    float ay = abs(p.y);
    float e = max(ax, ay);

    vec3 cHash = abSaHash33(wallId + vec3(float(axisIdx) * 17.3, 3.7, 11.1));
    float cellSeed = cHash.x;

    // 随距离平滑放宽抗锯齿宽度，彻底杜绝远景平行弦闪烁
    float aa = clamp(distM * 0.00052, 0.0014, 0.020);
    float distFade = exp(-distM * 0.0105);
    float nearClear = smoothstep(1.0, 3.4, distM);

    // ─── 第 1 层：深邃漆黑曜石建筑巨梁（消除斑马纹，强化深暗体量 + 极锐冷银倒角刃线） ───
    float frameMask = smoothstep(0.398 - aa, 0.404 + aa, e);
    float stepShelf = smoothstep(0.438 - aa, 0.444 + aa, e);
    float innerEdge = exp(-abs(e - 0.403) / max(0.0036, aa * 1.25));
    float stepEdge  = exp(-abs(e - 0.441) / max(0.0032, aa * 1.15));
    float miterJoint = exp(-abs(ax - ay) / max(0.005, aa * 1.6)) * frameMask;
    // 梁角交汇处的极小针尖星芒节点（取代旧版发糊大亮块）
    float cornerPin = exp(-dot(vec2(ax - 0.403, ay - 0.403), vec2(ax - 0.403, ay - 0.403)) * 1800.0);
    // 仅在退阶槽内刻画克制精密建筑标尺
    float longCoord = (ax > ay) ? p.y : p.x;
    float recessTicks = smoothstep(0.91, 0.98, abs(sin(longCoord * 44.0))) * (frameMask - stepShelf);

    // 次级非对称结构横/竖隔断柱（让腔室呈星际穿越式错落嵌套书架结构）
    float orientVert = step(0.48, fract(cHash.z * 3.17 + float(axisIdx) * 0.37));
    float paraCoord = mix(p.y, p.x, orientVert);
    float alongCoord = mix(p.x, p.y, orientVert);
    float subBarPos = (cHash.y - 0.5) * 0.34;
    float hasSub = step(0.46, cHash.y);
    float subMullion = (1.0 - smoothstep(0.013, 0.017 + aa, abs(paraCoord - subBarPos))) * (1.0 - frameMask) * hasSub;
    float subEdge = exp(-abs(abs(paraCoord - subBarPos) - 0.016) / max(0.0034, aa)) * (1.0 - frameMask) * hasSub;

    float solidArch = clamp(frameMask + subMullion, 0.0, 1.0);
    if (solidArch > 0.02) {
        float fres = pow(1.0 - clamp(cosIncidence, 0.0, 1.0), 2.8);
        // 梁本体极暗黑曜金属底（#01030A ~ #051026），靠锐利冷银倒角边勾勒出电影级 IMAX 反差！
        vec3 darkSteel = mix(vec3(0.0015, 0.0035, 0.011), vec3(0.005, 0.013, 0.036), stepShelf * 0.45 + fres * 0.45);
        vec3 archCol = darkSteel
                     + AB_SA_SILVER * (innerEdge * 0.46 + stepEdge * 0.18 + subEdge * 0.34 + miterJoint * 0.10 + recessTicks * 0.09)
                     + AB_SA_CYAN * (innerEdge * 0.22 + cornerPin * 0.85);

        float archAlpha = clamp(solidArch * 0.98, 0.0, 0.99) * nearClear;
        vec3 archEmit = AB_SA_CYAN * ((innerEdge * 0.48 + subEdge * 0.35) * distFade)
                      + AB_SA_STAR_WHITE * ((cornerPin * 3.0 + innerEdge * 0.12) * distFade);
        if (bpMix > 0.01) {
            float bl = stLuma(archCol);
            archCol = mix(archCol, mix(AB_SA_BP_INK, AB_SA_BP_PAPER, smoothstep(0.08, 0.58, bl)), bpMix);
            archEmit = mix(archEmit, AB_SA_BP_PAPER * stLuma(archEmit), bpMix);
        }
        outFaceEmit = archEmit * archAlpha;
        if (archAlpha > 0.88) {
            return vec4(archCol, archAlpha);
        }
    }

    // ─── 第 2 层：高反差《星际穿越》平行时间拉丝光弦帘幕（宽幅光带 + 漆黑阴影间条 + 锐利引力丝） ───
    // 约 38% 腔室保持高通透开阔走廊，令无限深邃井道与厚重光弦书架层形成震撼疏密对比！
    float isOpenShaft = step(0.62, cHash.z);
    float curtainDensity = mix(1.0, 0.20, isOpenShaft);

    float wShift = sin(wPhase + dot(wallId, vec3(0.47, 0.83, 0.61))) * 0.06;
    float sCoord = paraCoord + wShift;

    // 不均匀成簇书架光带节奏（有的条带漆黑深凹、有的条带明亮拉丝——星际穿越最核心视觉特征！）
    float clusterId = floor(sCoord * 14.0 + cellSeed * 31.0);
    float clusterRnd = stHash11(clusterId);
    float subBandRnd = stHash11(floor(sCoord * 42.0 - cellSeed * 19.0));
    float brightBundle = smoothstep(0.38, 0.88, clusterRnd) * (0.45 + 0.55 * subBandRnd);

    // 漆黑阻光时间断层条（把明亮光弦切出极其立体的百叶/书架层次，绝不糊白！）
    float darkBar = smoothstep(0.18, 0.42, 1.0 - clusterRnd) * smoothstep(0.32, 0.72, 0.5 + 0.5 * cos(sCoord * 88.0 + cellSeed * 9.0));

    // 距离自适应锐利平行引力弦（高锐度冷银×冰青细丝）
    float sharpPow1 = mix(14.0, 3.5, clamp(distM / 95.0, 0.0, 1.0));
    float sharpPow2 = mix(18.0, 4.5, clamp(distM / 80.0, 0.0, 1.0));
    float fineStrands = pow(0.5 + 0.5 * cos(sCoord * 130.0 + cellSeed * 17.0), sharpPow1) * (0.35 + 0.85 * brightBundle)
                      + pow(0.5 + 0.5 * cos(sCoord * 270.0 - cellSeed * 29.0), sharpPow2) * 0.52;

    // 顺时间弦滑动的莫尔斯引力波光脉冲
    float waveDir = (clusterRnd > 0.5) ? 1.0 : -1.0;
    float pulseWave = pow(0.5 + 0.5 * sin(alongCoord * 10.5 - timeSec * (0.9 + cellSeed * 1.1) * waveDir + clusterId * 2.1), 9.0);

    float bayInnerMask = (1.0 - frameMask) * smoothstep(0.402, 0.345, e);
    float strandEnergy = fineStrands * curtainDensity * bayInnerMask;

    // ─── 第 3 层：高清晰「真实 MC 世界时间切片透窗」（星际穿越“书架后的房间”MC 终极版！） ───
    float hasWindow = step(0.48, fract(cHash.x * 5.73 + cHash.y * 2.11)) * (1.0 - isOpenShaft);
    vec3 windowCol = vec3(0.0);
    float windowAlpha = 0.0;
    float windowRim = 0.0;
    if (hasWindow > 0.5 && bayInnerMask > 0.05) {
        // 内缩矩形时间切片窗口（带锐利银框，像镶嵌在超立方体走廊里的冻结时空画窗）
        float wx = smoothstep(0.31, 0.285, ax);
        float wy = smoothstep(0.31, 0.285, ay);
        float winBox = wx * wy;
        float winBorder = max(ax, ay);
        windowRim = exp(-abs(winBorder - 0.295) / max(0.004, aa * 1.2)) * smoothstep(0.32, 0.29, winBorder) * distFade;
        if (winBox > 0.01) {
            // 将该格窗方位与窗口局部 UV 精准映射回冻结的 360° MC 世界视角（保留水平地平线与天空层次！）
            vec3 baseDir;
            if (axisIdx == 0) {
                float sx = (cHash.x > 0.5) ? 1.0 : -1.0;
                baseDir = vec3(sx, p.y * 1.55 + 0.06, p.x * 1.75);
            } else if (axisIdx == 1) {
                baseDir = vec3(p.x * 1.85, (cHash.y > 0.5 ? 0.55 : -0.35), p.y * 1.85);
            } else {
                float sz = (cHash.z > 0.5) ? 1.0 : -1.0;
                baseDir = vec3(p.x * 1.75, p.y * 1.55 + 0.06, sz);
            }
            vec3 stretchAxis = (axisIdx == 1) ? vec3(orientVert, 0.0, 1.0 - orientVert) : vec3(0.0, 1.0 - orientVert, orientVert);
            vec3 sliceSample = sampleWorldTimeSlice(baseDir, stretchAxis, alongCoord + wPhase * 0.35, hasSnap, faceSz, cellSeed);

            // 窗口被平行时间弦自然切割成时间片层，同时保证清晰度让玩家一眼认出外面的 MC 世界！
            float filmRibs = 0.62 + 0.38 * smoothstep(0.10, 0.90, 0.5 + 0.5 * cos(sCoord * 52.0));
            windowCol = sliceSample * filmRibs;
            windowAlpha = winBox * 0.68 * distFade * nearClear;
        }
    }

    // ─── 合成格面色彩与 HDR Emit（严格冷靛宇宙高反差，0% 暖金，蓝图态 100% 纯黑白） ───
    vec3 strandTint = mix(AB_SA_ROYAL * 1.15, AB_SA_CYAN, 0.52 + 0.38 * clusterRnd);
    strandTint = mix(strandTint, AB_SA_SILVER, smoothstep(0.35, 0.95, fineStrands) * 0.55);
    vec3 pulseTint = mix(AB_SA_STAR_WHITE, mix(AB_SA_INDIGO, AB_SA_MAGENTA, 0.32), step(0.84, cHash.x) * 0.40);

    vec3 col = windowCol * windowAlpha;
    // 暗曜断层条压实黑位（大幅提升像电影截图一样的明暗反差）
    col = mix(col, vec3(0.002, 0.005, 0.015), darkBar * 0.72 * curtainDensity * bayInnerMask);
    col += strandTint * (strandEnergy * 0.92) + pulseTint * (strandEnergy * pulseWave * 1.55);
    col += AB_SA_SILVER * (windowRim * 0.55);

    if (solidArch > 0.01) {
        vec3 archCol = vec3(0.003, 0.006, 0.018) + AB_SA_SILVER * (innerEdge * 0.55 + subEdge * 0.38);
        col = mix(col, archCol, solidArch);
    }

    float darkAlpha = darkBar * 0.56 * curtainDensity * bayInnerMask * nearClear;
    float strandAlpha = clamp(strandEnergy * 0.66, 0.0, 0.74) * nearClear;
    float totalAlpha = clamp(max(max(darkAlpha, windowAlpha), strandAlpha) + solidArch * 0.94, 0.0, 0.98);

    vec3 faceEmit = strandTint * (strandEnergy * 0.42 * distFade)
                  + pulseTint * (strandEnergy * pulseWave * 3.05 * distFade)
                  + AB_SA_CYAN * ((innerEdge * 0.45 + subEdge * 0.32 + windowRim * 0.72) * distFade)
                  + windowCol * (windowAlpha * 0.18);

    if (bpMix > 0.01) {
        float l = stLuma(col);
        col = mix(col, mix(AB_SA_BP_INK, AB_SA_BP_PAPER, smoothstep(0.06, 0.64, l)), bpMix);
        faceEmit = mix(faceEmit, AB_SA_BP_PAPER * stLuma(faceEmit), bpMix);
    }

    outFaceEmit = faceEmit * nearClear;
    return vec4(col, totalAlpha);
}

void main() {
    vec2 uv = texCoord;
    vec3 baseCol = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
    vec3 baseEmit = max(stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb), vec3(0.0));
    float depth = textureLod(Sampler1, uv, 0.0).r;
    vec4 bn = stBlueNoise(Sampler3, gl_FragCoord.xy, FrameMeta.x);

    float fadeAlpha = clamp(CamWorldPos.w * TesseractMeta.x, 0.0, 1.0);
    if (fadeAlpha <= 0.002) {
        outColor = vec4(baseCol, 1.0);
        outEmit = vec4(baseEmit, 0.0);
        return;
    }

    vec2 ndc = uv * 2.0 - 1.0;
    vec4 viewFar = InvProj * vec4(ndc, 1.0, 1.0);
    vec3 viewRay = normalize(viewFar.xyz / max(abs(viewFar.w), 1.0e-5));
    vec3 worldRay = normalize((InvView * vec4(viewRay, 0.0)).xyz);

    bool isSky = depth >= 0.99985;
    float sceneDistM = 1.0e5;
    if (!isSky) {
        vec4 clipP = vec4(ndc, depth * 2.0 - 1.0, 1.0);
        vec4 viewP = InvProj * clipP;
        vec3 viewPos = viewP.xyz / max(abs(viewP.w), 1.0e-5);
        sceneDistM = length(viewPos);
    }

    float cellSize = max(TesseractMeta.y, 8.0);
    float wPhase = TesseractMeta.z;
    float bpMix = clamp(TesseractMeta.w, 0.0, 1.0);
    float hasSnap = SnapshotMeta.x;
    float faceSz = max(SnapshotMeta.y, 32.0);
    int maxSteps = int(clamp(SnapshotMeta.z, 12.0, 26.0) + 0.5);
    float inRealDim = SnapshotMeta.w;

    vec3 originOffset = vec3(7.5, -57.0, 7.5);
    vec3 roGrid = (CamWorldPos.xyz + originOffset) / cellSize;

    // ─── 精确 3D DDA（Amanatides-Woo）初始化 ───
    vec3 safeRd = vec3(
        abs(worldRay.x) < 1.0e-5 ? (worldRay.x >= 0.0 ? 1.0e-5 : -1.0e-5) : worldRay.x,
        abs(worldRay.y) < 1.0e-5 ? (worldRay.y >= 0.0 ? 1.0e-5 : -1.0e-5) : worldRay.y,
        abs(worldRay.z) < 1.0e-5 ? (worldRay.z >= 0.0 ? 1.0e-5 : -1.0e-5) : worldRay.z
    );
    vec3 mapCell = floor(roGrid);
    vec3 stepDir = sign(safeRd);
    vec3 deltaDist = abs(1.0 / safeRd);
    vec3 sideDist = ((mapCell - roGrid) + 0.5 + 0.5 * stepDir) * (1.0 / safeRd);

    vec3 fogAbyss = mix(vec3(0.002, 0.006, 0.022), AB_SA_BP_INK, bpMix);
    vec3 accumCol = vec3(0.0);
    vec3 accumEmit = vec3(0.0);
    float trans = 1.0;
    float tCur = 0.0;

    for (int i = 0; i < 26; i++) {
        if (i >= maxSteps || trans < 0.022) {
            break;
        }

        int axisIdx;
        float tHit;
        if (sideDist.x <= sideDist.y && sideDist.x <= sideDist.z) {
            axisIdx = 0;
            tHit = sideDist.x;
            sideDist.x += deltaDist.x;
            mapCell.x += stepDir.x;
        } else if (sideDist.y <= sideDist.z) {
            axisIdx = 1;
            tHit = sideDist.y;
            sideDist.y += deltaDist.y;
            mapCell.y += stepDir.y;
        } else {
            axisIdx = 2;
            tHit = sideDist.z;
            sideDist.z += deltaDist.z;
            mapCell.z += stepDir.z;
        }

        float tHitM = tHit * cellSize;
        float tPrevM = tCur * cellSize;
        float segEndM = min(tHitM, sceneDistM);
        float segLenM = max(0.0, segEndM - tPrevM);

        // 克制清透的井道体积光柱（保留极暗深空黑位，绝不把画面洗灰！）
        if (segLenM > 0.05 && segEndM > 2.0) {
            float midM = 0.5 * (tPrevM + segEndM);
            vec3 midGrid = roGrid + worldRay * (midM / cellSize);
            vec3 localP = abs(fract(midGrid) - 0.5);
            float shaftCore = exp(-dot(localP.xz, localP.xz) * 9.5) * 0.55
                            + exp(-dot(localP.xy, localP.xy) * 9.5) * 0.25
                            + exp(-dot(localP.yz, localP.yz) * 9.5) * 0.25;
            float dust = textureLod(Noise3D, midGrid * 0.42 + vec3(0.0, -StTime * 0.014, StTime * 0.008), 0.0).r;
            float fogTerm = (1.0 - exp(-segLenM * 0.0032)) * exp(-midM * 0.0095);
            vec3 shaftTint = mix(AB_SA_ROYAL * 0.85, AB_SA_CYAN * 0.90, 0.30 + 0.25 * dust);
            if (bpMix > 0.01) {
                shaftTint = mix(shaftTint, AB_SA_BP_PAPER * 0.28, bpMix);
            }
            float shaftAmp = fogTerm * (0.08 + shaftCore * (0.42 + 0.58 * dust));
            accumCol += trans * shaftTint * (shaftAmp * 0.65);
            accumEmit += trans * shaftTint * (shaftAmp * 0.16);
            trans *= exp(-segLenM * 0.0024);
        }

        if (tHitM >= sceneDistM) {
            break;
        }

        vec3 hitGrid = roGrid + worldRay * tHit;
        vec2 uvFace;
        float cosInc;
        vec3 wallId;
        if (axisIdx == 0) {
            uvFace = fract(hitGrid.zy);
            cosInc = abs(worldRay.x);
            wallId = vec3(floor(hitGrid.x + 0.5), floor(hitGrid.y), floor(hitGrid.z));
        } else if (axisIdx == 1) {
            uvFace = fract(hitGrid.xz);
            cosInc = abs(worldRay.y);
            wallId = vec3(floor(hitGrid.x), floor(hitGrid.y + 0.5), floor(hitGrid.z));
        } else {
            uvFace = fract(hitGrid.xy);
            cosInc = abs(worldRay.z);
            wallId = vec3(floor(hitGrid.x), floor(hitGrid.y), floor(hitGrid.z + 0.5));
        }

        vec3 faceEmit;
        vec4 faceRgba = evalTesseractFace(
            uvFace, wallId, axisIdx, tHitM, cosInc,
            StTime, wPhase, hasSnap, faceSz, bpMix,
            faceEmit
        );

        if (ReturnRiftPos.w > 0.5) {
            vec3 toRift = ReturnRiftPos.xyz - CamWorldPos.xyz;
            float riftDist = length(toRift);
            if (riftDist > 1.0 && tHitM > riftDist) {
                float align = dot(worldRay, toRift / riftDist);
                float riftClear = smoothstep(0.955, 0.992, align);
                faceRgba.rgb *= (1.0 - riftClear * 0.55);
                faceEmit *= (1.0 - riftClear * 0.68);
            }
        }

        float farAtt = exp(-tHitM * 0.0108);
        vec3 shadedFace = mix(fogAbyss, faceRgba.rgb, farAtt);
        float a = clamp(faceRgba.a, 0.0, 0.99);

        accumCol += trans * shadedFace * a;
        accumEmit += trans * faceEmit * farAtt;
        trans *= (1.0 - a);
        tCur = tHit;
    }

    vec3 deepBg = abSaDeepStarfield(worldRay, StTime) * 0.80
                + AB_SA_ROYAL * (0.08 * pow(max(0.0, abs(worldRay.y)), 1.8));
    if (bpMix > 0.01) {
        deepBg = mix(deepBg, AB_SA_BP_INK, bpMix);
    }

    vec3 tesseractCol = accumCol + trans * deepBg;
    vec3 tesseractEmit = accumEmit;

    vec3 finalCol;
    vec3 finalEmit;
    if (isSky) {
        // 真实四维维度（固定极夜底色 ABYSS_FOG = sRGB 0.012,0.028,0.082 -> 线性 ~0.0009,0.0022,0.0075）中，
        // 保留所有未写深度的前景加法发光层（如刀挂台/第三人称拔刀剑的 WORLD_LUMINOUS 护手光环、刃壳与粒子），
        // 彻底避免无实体方块遮挡时护手光环在空天背景前消失。
        vec3 fgGlow = vec3(0.0);
        if (inRealDim > 0.5) {
            vec3 skyFloorLin = vec3(0.0014, 0.0030, 0.0095);
            vec3 diff = max(baseCol - skyFloorLin, vec3(0.0));
            float peak = max(diff.r, max(diff.g, diff.b));
            fgGlow = diff * smoothstep(0.0035, 0.018, peak);
        }
        finalCol = mix(baseCol, tesseractCol + fgGlow, fadeAlpha);
        finalEmit = mix(baseEmit, tesseractEmit + fgGlow * 0.60, fadeAlpha);
    } else {
        float fgMist = clamp(1.0 - trans, 0.0, 0.62);
        vec3 worldWithMist = baseCol * trans + accumCol;
        float darkObj = (1.0 - smoothstep(0.06, 0.25, stLuma(baseCol))) * smoothstep(28.0, 2.0, sceneDistM);
        worldWithMist += mix(AB_SA_ROYAL, AB_SA_BP_SILVER, bpMix) * (darkObj * 0.055 * fadeAlpha);

        finalCol = mix(baseCol, worldWithMist, fadeAlpha);
        finalEmit = baseEmit + accumEmit * (fadeAlpha * (0.42 + 0.58 * fgMist));
    }

    // 蓝图态最终极严格去色，确保 100% 纯黑白建筑图纸质感（avgChroma < 0.005）
    if (bpMix > 0.01) {
        finalCol = mix(finalCol, vec3(stLuma(finalCol)) * vec3(0.96, 0.98, 1.00), bpMix);
        finalEmit = mix(finalEmit, vec3(stLuma(finalEmit)) * vec3(0.96, 0.98, 1.00), bpMix);
    }

    finalCol += (bn.rgb - 0.5) * 0.0020;

    outColor = vec4(max(stSanitize(finalCol), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(finalEmit), vec3(0.0)), vec3(8.5)), 0.0);
}
