#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_hud.glsl>

// =================================================================================================
// SE 3「伽马霆爆」Bucket 2：全构件合批发光层 + 蓝图微暗托底（Step 5.2 · 读共享 D24 + ReliefMeta）
//   vPartType:
//     0 = 柱周外雾鞘 + 高斯边缘光（stepDown 接地辉光 + 64³ 上升电离气缕，严守能量纪律防洗白主柱）
//     1 = 3 条高速面向相机 3D 螺旋能量带（经共享 D24 真绕柱前后遮挡）
//     2 = 5 层绕柱反旋条码扫描壳（零纹理多轨二进制条码 + 72 刻度游标 + 金白激光读头）
//     3 = 空中毫米级线框光学蓝图（左翼：vMeta.x < 0.5）与动态光谱标尺+七段读数（右翼：vMeta.x >= 0.5）
//     4 = 贯地底部水平星穹冲击激波环（6 波长薄膜虹彩 + 高压切伦科夫锋面）
// =================================================================================================
uniform sampler2D Sampler0; // R32F 共享不透明场景深度
uniform sampler2D Sampler1; // RGBA32F 3D 浮雕法阵 ReliefMeta
uniform sampler2D Sampler2; // 256×1 RGBA16F 普朗克×CIE 黑体 LUT
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积噪声

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 CameraFrac;   // xyz = 相机世界坐标 mod 64
uniform vec4 ReliefParams; // xy = reliefUvMax, z = hasRelief(>0.5)
uniform vec4 FxParams;     // x=passMode(0=body, 1=hdr), y=energyScale, z=depthBiasNdc, w=schematicHalfW(m)
uniform vec4 BladePhase;   // x=phase(0..1), y=relicPulse, z=0, w=0

in vec4 vertexColor; // r=beamEnv/age, g=flux/surge, b=seed01, a=alpha
in vec2 texCoord0;
in vec3 vRelPos;
in vec3 vWorldNormal;
in vec2 vMeta;       // x=subParamA, y=subParamB
flat in int vPartType;

out vec4 fragColor;

// 左翼：空中毫米级轨道炮截面线框蓝图（全解析像素脚印，任意视距保持 1~1.4px 精密工程墨线锐度）
void evalLeftBlueprintWing(
    vec2 p,
    float fp,
    float beamEnv,
    float flux,
    float seed,
    vec3 cCyan,
    vec3 cGold,
    vec3 cViolet,
    vec3 cWhite,
    out vec3 outRgb
) {
    // p ∈ [-1.0, +1.0]²（宽略大于高，由几何面板比例决定）
    vec2 halfExt = vec2(0.92, 0.88);
    float inside = step(stChamferBoxSdf(p, halfExt, 0.16), 0.01);

    // 1. 极细毫米方格工程底网（克制 0.14 辉度，营造精密光学绘图纸质感）
    vec2 gCell = abs(fract(p * 8.0) - 0.5);
    float fineGrid = stAaStrokeFp(min(gCell.x, gCell.y), 0.018, fp * 8.0) * 0.16 * inside;

    // 2. 45° 斜切六边形精密仪器外框 + 四角十字基准标
    float outerFrame = stHexBracketFp(p, halfExt, 0.16, max(0.0085, fp * 0.72), fp);
    float innerHair = stAaStrokeFp(abs(stChamferBoxSdf(p, halfExt - vec2(0.055), 0.13)), max(0.0042, fp * 0.45), fp) * 0.42;

    // 3. 轨道炮聚焦炮管横截面蓝图（中心微左偏，留出右侧指向实心柱的引线空间）
    vec2 bc = p - vec2(-0.08, 0.02);
    float r = length(bc);
    float rOut  = stAaStrokeFp(abs(r - 0.56), max(0.0072, fp * 0.65), fp);
    float rMid  = stDashedRingFp(bc, 0.46, max(0.0065, fp * 0.58), 36.0, StTime * 0.65 + seed * ST_TAU, fp);
    float rCore = stAaStrokeFp(abs(r - 0.25), max(0.0078, fp * 0.68), fp);
    float rPin  = stAaStrokeFp(abs(r - 0.11), max(0.0052, fp * 0.50), fp);
    vec4 gauge  = stEntropyArcGaugeFp(bc, 0.36, 0.036, stSaturate(0.35 + 0.65 * flux), -StTime * 1.15 + seed * 3.1, fp);

    // 6 臂聚焦镜头截面连杆与精密十字标线
    float struts = 0.0;
    for (int k = 0; k < 6; k++) {
        float a = float(k) * (ST_TAU / 6.0) + StTime * 0.28 + seed * 1.7;
        vec2 dir = vec2(cos(a), sin(a));
        float seg = stSegDist(bc, dir * 0.26, dir * 0.55);
        struts = max(struts, stAaStrokeFp(seg, max(0.0052, fp * 0.52), fp));
    }
    float axisH = stAaStrokeFp(stSegDist(bc, vec2(-0.68, 0.0), vec2(0.68, 0.0)), max(0.0038, fp * 0.42), fp) * 0.48;
    float axisV = stAaStrokeFp(stSegDist(bc, vec2(0.0, -0.68), vec2(0.0, 0.68)), max(0.0038, fp * 0.42), fp) * 0.48;

    // 4. 指向实心柱中心的斜向引线 + 精密菱形锁定节点（尺度并置核心笔触！）
    float leader1 = stAaStrokeFp(stSegDist(p, vec2(0.14, 0.16), vec2(0.42, 0.46)), max(0.0068, fp * 0.62), fp);
    float leader2 = stAaStrokeFp(stSegDist(p, vec2(0.42, 0.46), vec2(0.98, 0.46)), max(0.0068, fp * 0.62), fp);
    float leader3 = stAaStrokeFp(stSegDist(p, vec2(0.18, -0.22), vec2(0.56, -0.52)), max(0.0052, fp * 0.48), fp) * 0.72;
    float leader4 = stAaStrokeFp(stSegDist(p, vec2(0.56, -0.52), vec2(0.98, -0.52)), max(0.0052, fp * 0.48), fp) * 0.72;
    float nodeD = abs(p.x - 0.14) + abs(p.y - 0.16);
    float diamondNode = stAaStrokeFp(abs(nodeD - 0.048), max(0.0065, fp * 0.58), fp);
    float centerPulse = exp(-r * r * 140.0) * (0.65 + 0.35 * sin(StTime * 16.0));

    // 5. 顶部微缩毫米刻度尺（横向 24 细分）
    float topRule = 0.0;
    if (p.y > 0.66 && p.y < 0.80 && abs(p.x) < 0.78) {
        float tx = fract((p.x + 0.78) * 16.0) - 0.5;
        float tickLine = stAaStrokeFp(abs(tx), 0.06, fp * 16.0);
        float isMaj = step(0.82, cos((p.x + 0.78) * 16.0 * ST_PI * 0.25));
        float hMask = step(abs(p.y - 0.73), mix(0.024, 0.048, isMaj));
        topRule = tickLine * hMask * 0.85;
    }

    vec3 cyanLines = cCyan * (fineGrid + innerHair + rOut * 1.15 + rMid * 0.92 + rPin * 0.85 + struts * 0.78 + axisH + axisV + leader3 + leader4 + topRule + gauge.x * 0.65);
    vec3 goldLines = cGold * (outerFrame * 1.38 + gauge.y * 1.45 + leader1 * 1.28 + leader2 * 1.28 + diamondNode * 1.65);
    vec3 hotAccent = mix(cCyan, cWhite, 0.72) * (rCore * 1.45 + gauge.z * 0.95 + gauge.w * 2.2 + centerPulse * 2.8);
    vec3 violetSub = cViolet * (rOut * 0.28 + struts * 0.22);

    outRgb = (cyanLines + goldLines + hotAccent + violetSub) * beamEnv;
}

// 右翼：动态电磁光谱标尺 + 100 格对数毫米尺 + 实时七段温度/通量读数
void evalRightSpectrumWing(
    vec2 p,
    float fp,
    float beamEnv,
    float flux,
    float seed,
    vec3 cCyan,
    vec3 cGold,
    vec3 cViolet,
    vec3 cWhite,
    out vec3 outRgb
) {
    vec2 halfExt = vec2(0.92, 0.88);
    float inside = step(stChamferBoxSdf(p, halfExt, 0.16), 0.01);

    // 1. 外框 + 左侧连接柱芯引线
    float outerFrame = stHexBracketFp(p, halfExt, 0.16, max(0.0085, fp * 0.72), fp);
    float innerHair  = stAaStrokeFp(abs(stChamferBoxSdf(p, halfExt - vec2(0.055), 0.13)), max(0.0042, fp * 0.45), fp) * 0.38;
    float stubTop    = stAaStrokeFp(stSegDist(p, vec2(-0.98,  0.46), vec2(-0.76,  0.46)), max(0.0068, fp * 0.62), fp);
    float stubBot    = stAaStrokeFp(stSegDist(p, vec2(-0.98, -0.52), vec2(-0.76, -0.52)), max(0.0052, fp * 0.48), fp) * 0.72;

    // 2. 左侧 50 格精密垂直毫米标尺（x ∈ [-0.74, -0.44], y ∈ [-0.70, +0.70]）
    float rulerSpine = stAaStrokeFp(stSegDist(p, vec2(-0.68, -0.70), vec2(-0.68, 0.70)), max(0.0062, fp * 0.55), fp);
    float rulerTicks = 0.0;
    float rulerMajor = 0.0;
    if (p.x > -0.69 && p.x < -0.42 && abs(p.y) < 0.72) {
        float yNorm = (p.y + 0.70) / 1.40; // 0..1
        float subT = fract(yNorm * 40.0) - 0.5;
        float majT = fract(yNorm * 8.0) - 0.5;
        float subLine = stAaStrokeFp(abs(subT), 0.085, fp * 28.0) * step(p.x, -0.56);
        float majLine = stAaStrokeFp(abs(majT), 0.055, fp * 5.8) * step(p.x, -0.46);
        rulerTicks = subLine * 0.85;
        rulerMajor = majLine * 1.25;
    }
    // 实时滑移标尺游标尖峰（随发射脉动上下追踪伽马峰位）
    float cursorY = mix(-0.42, 0.52, stSaturate(flux * 0.85 + 0.12 * sin(StTime * 9.5 + seed * 6.0)));
    float cursorTri = stAaStrokeFp(stSegDist(p, vec2(-0.74, cursorY), vec2(-0.44, cursorY)), max(0.0075, fp * 0.65), fp);

    // 3. 中列实时动态电磁光谱条（x ∈ [-0.36, -0.02], y ∈ [-0.68, +0.68]）
    vec3 specRgb = vec3(0.0);
    if (p.x > -0.37 && p.x < -0.01 && abs(p.y) < 0.69) {
        float sy = stSaturate((p.y + 0.68) / 1.36); // 0=红外/暗紫 → 1=硬伽马/炽白
        float sx = stSaturate((p.x + 0.36) / 0.34);
        // 实时频谱包络波（多谐波跳动条柱，量化为 28 通道光谱频段）
        float binId = floor(sy * 28.0);
        float binFrac = fract(sy * 28.0);
        float binGap = smoothstep(0.08, 0.20, binFrac) * (1.0 - smoothstep(0.80, 0.92, binFrac));
        float waveA = 0.5 + 0.5 * sin(binId * 0.58 - StTime * 12.0 + seed * 11.0);
        float waveB = 0.5 + 0.5 * cos(binId * 1.25 + StTime * 7.8 + seed * 5.0);
        float gammaPeak = exp(-pow((sy - (0.68 + 0.14 * sin(StTime * 5.5))) / 0.24, 2.0));
        float barFill = stSaturate((0.28 + 0.56 * gammaPeak + 0.24 * waveA * waveB) * (0.45 + 0.55 * flux));
        float barMask = (1.0 - smoothstep(barFill - 0.04, barFill + 0.04, sx)) * binGap;

        // 物理黑体 + 伽马紫外电紫/切伦科夫青色阶
        float kelvin = mix(4200.0, 39000.0, sy);
        vec3 bb = stSampleBlackbodyLut(Sampler2, kelvin);
        vec3 gammaRamp = mix(cViolet, mix(cCyan, mix(bb, cWhite, 0.55), smoothstep(0.28, 0.76, sy)), smoothstep(0.08, 0.55, sy));
        specRgb = gammaRamp * (barMask * (1.25 + 1.15 * gammaPeak));
    }
    float specBorder = stAaStrokeFp(abs(stChamferBoxSdf(p - vec2(-0.19, 0.0), vec2(0.18, 0.69), 0.03)), max(0.0048, fp * 0.45), fp) * 0.72;

    // 4. 右侧双行实时七段科学读数（上行：开尔文科学计数法温度；下行：相对能量通量百分比 + 功率条）
    float readoutTemp = 0.0;
    float readoutFlux = 0.0;
    // 上行：4.8×10^7 K 级别实时飙升温度
    vec2 tempUv = (p - vec2(0.45, 0.36)) / 0.118;
    if (abs(tempUv.x) < 3.6 && abs(tempUv.y) < 1.1) {
        float logK = mix(5.20, 7.68, stSaturate(flux)) + 0.06 * sin(StTime * 15.0 + seed * 9.0);
        readoutTemp = stKelvinSciReadoutFp(tempUv, logK, 0.0, fp / 0.118);
    }
    // 下行：输出能量百分比（00.00 ~ 99.99）
    vec2 fluxUv = (p - vec2(0.44, -0.34)) / 0.145;
    if (abs(fluxUv.x) < 2.6 && abs(fluxUv.y) < 1.0) {
        float fluxPct = clamp(flux * 99.99, 0.0, 99.99);
        readoutFlux = stReadoutXX_XX_Fp(fluxUv, fluxPct, fp / 0.145);
    }
    // 中间水平分隔标线与双脉冲能量条
    float midSep = stAaStrokeFp(stSegDist(p, vec2(0.08, 0.04), vec2(0.84, 0.04)), max(0.0050, fp * 0.48), fp) * 0.65;
    float barTrack = 0.0;
    if (p.x > 0.08 && p.x < 0.84 && p.y > -0.14 && p.y < -0.02) {
        float bx = (p.x - 0.08) / 0.76;
        float seg = fract(bx * 16.0);
        float segMask = smoothstep(0.12, 0.22, seg) * (1.0 - smoothstep(0.78, 0.88, seg));
        barTrack = segMask * step(bx, stSaturate(flux)) * 1.15;
    }

    vec3 cyanPart = cCyan * (innerHair + rulerSpine * 0.95 + rulerTicks + specBorder + midSep + stubBot);
    vec3 goldPart = cGold * (outerFrame * 1.38 + rulerMajor + stubTop * 1.28 + barTrack * 0.95);
    vec3 hotPart  = mix(cCyan, cWhite, 0.68) * (cursorTri * 2.1 + readoutTemp * 1.75 + readoutFlux * 1.55);

    outRgb = (cyanPart + goldPart + hotPart + specRgb) * beamEnv * max(inside, outerFrame);
}

void main() {
    float alphaIn = stSaturate(vertexColor.a);
    if (alphaIn <= 0.002) {
        discard;
    }

    bool isBodyPass = (FxParams.x < 0.5);
    // bodyPass 仅用于空中蓝图/光谱双翼的极夜微暗托底（depthMask=false），其余纯发光构件直接早退
    if (isBodyPass && vPartType != 3) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    float sceneDepth = texture(Sampler0, screenUv).r;
    float sceneT = stSceneDistance(sceneDepth, screenUv, InvProj);
    float fragDist = max(length(vRelPos), 0.05);

    // 软场景深度融合（外雾与冲击环用较宽柔边贴地，蓝图与条码壳保持干脆锐度）
    float depthSoft = (vPartType == 0 || vPartType == 4) ? 0.52 : 0.18;
    float depthVis = stSoftDepthFade(sceneT, fragDist, depthSoft);
    if (depthVis <= 0.003) {
        discard;
    }

    // 3D 物理圆管浮雕法阵真实前后穿孔遮挡
    float reliefVis = 1.0;
    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = texture(Sampler1, rUv);
        if (rMeta.r < 5.0e5 && fragDist > rMeta.r + 0.08) {
            reliefVis = stSaturate(rMeta.g);
        }
    }
    float totalVis = depthVis * reliefVis * alphaIn;
    if (totalVis <= 0.003) {
        discard;
    }

    float beamEnv = stSaturate(vertexColor.r);
    float stateG  = stSaturate(vertexColor.g);
    float seed    = vertexColor.b;
    float phase   = stSaturate(BladePhase.x);
    float energyScale = max(FxParams.y, 0.1);

    vec3 cAbyss  = stPhaseAbyss(phase);
    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);

    // ── Part 3：空中面向相机的毫米级线框光学蓝图（左）与动态光谱标尺（右） ──
    if (vPartType == 3) {
        vec2 p = texCoord0 * 2.0 - 1.0;
        if (isBodyPass) {
            float sdf = stChamferBoxSdf(p, vec2(0.92, 0.88), 0.16);
            float cardMask = 1.0 - smoothstep(-0.02, 0.015, sdf);
            // 克制极夜微透暗底（alpha≈0.26），仅稳住白昼白云前的毫米墨线可读性，绝不厚重遮景
            float a = stSaturate(cardMask * 0.26 * beamEnv * totalVis);
            if (a <= 0.003) {
                discard;
            }
            fragColor = vec4(cAbyss * a, a);
            return;
        }

        float panelHalfW = max(FxParams.w, 0.65);
        float fpWorld = stAnalyticFootprint(fragDist, OutSize.y, 1.0, 0.88);
        float fpLocal = clamp(fpWorld / panelHalfW, 0.0022, 0.042);
        vec3 wingRgb;
        if (vMeta.x < 0.5) {
            evalLeftBlueprintWing(p, fpLocal, beamEnv, stateG, seed, cCyan, cGold, cViolet, cWhite, wingRgb);
        } else {
            evalRightSpectrumWing(p, fpLocal, beamEnv, stateG, seed, cCyan, cGold, cViolet, cWhite, wingRgb);
        }
        // 微弱全息扫描呼吸线，提升精密仪器在轨工作实感
        float scan = 0.90 + 0.10 * sin(p.y * 54.0 - StTime * 11.0);
        vec3 finalWing = stSoftKneeClamp(wingRgb * scan, 0.28) * totalVis * energyScale;
        fragColor = vec4(max(stSanitize(finalWing), vec3(0.0)), 1.0);
        return;
    }

    vec3 rayDir = vRelPos / fragDist;
    vec3 N = normalize(vWorldNormal);

    // ── Part 0：柱周外雾鞘 + 高斯边缘光（stepDown 接地辉光 + 上升电离气缕） ──
    if (vPartType == 0) {
        float edgeFade = stSaturate(vMeta.x);
        float ndv = abs(dot(N, -rayDir));
        float radial = sqrt(max(0.0, 1.0 - ndv * ndv));
        float gaussSheath = exp(-radial * radial * 3.1) * smoothstep(1.0, 0.55, radial);
        float rimBand = exp(-pow((radial - 0.68) / 0.19, 2.0)) * smoothstep(1.0, 0.72, radial);

        vec3 wp = CameraFrac.xyz + vRelPos;
        vec4 nMist = texture(Noise3D, wp * 0.20 - vec3(0.0, StTime * 5.2, 0.0) + vec3(seed * 4.3, 0.0, seed * 2.9));
        float filaments = 0.52 + 0.48 * stSafePow(1.0 - abs(nMist.a * 2.0 - 1.0), 2.0);

        float contactGap = max(sceneT - fragDist, 0.0);
        float groundFlare = exp(-contactGap * 0.72) * (1.0 - smoothstep(0.0, 0.28, max(texCoord0.y, 0.0)));

        vec3 hazeCol = mix(cViolet, cCyan, 0.58 + 0.24 * nMist.r) * (gaussSheath * filaments * 0.85)
            + mix(cCyan, cWhite, 0.42) * (rimBand * filaments * 1.48)
            + mix(cCyan, cWhite, 0.52) * (groundFlare * 1.65);

        float camDamp = smoothstep(0.30, 1.60, fragDist);
        vec3 finalHaze = stSoftKneeClamp(hazeCol, 0.35) * (beamEnv * edgeFade * camDamp * totalVis * energyScale);
        fragColor = vec4(max(stSanitize(finalHaze), vec3(0.0)), 1.0);
        return;
    }

    // ── Part 1：3 条高速螺旋能量带（经共享 D24 真绕实心柱前后穿插） ──
    if (vPartType == 1) {
        float dx = abs(texCoord0.x - 0.5) * 2.0; // 0=带心, 1=带边
        float v = texCoord0.y;                   // 0=高空顶端 → 1=柱底落点
        float endFade = smoothstep(0.0, 0.06, v) * (1.0 - smoothstep(0.94, 1.0, v));

        float coreLine = exp(-dx * dx * 72.0);
        float plasmaBody = exp(-dx * dx * 9.5);
        float pulsePos = fract(v * 6.5 - StTime * 10.5 + seed * 3.0 + vMeta.x * 0.333);
        float energyNode = exp(-pow((pulsePos - 0.5) * 11.0, 2.0)) * exp(-dx * dx * 18.0);
        float streakNoise = 0.68 + 0.32 * sin(v * 72.0 - StTime * 28.0 + vMeta.x * 9.0);

        // 3 条螺旋带三分频色彩：切伦科夫冰青 / 高能电紫 / 天文星金辅带
        vec3 ribTint = (vMeta.x < 0.33)
            ? cCyan
            : ((vMeta.x < 0.67) ? mix(cViolet, cCyan, 0.35) : mix(cGold, cCyan, 0.42));

        vec3 ribCol = ribTint * (plasmaBody * streakNoise * 2.25 + energyNode * 2.6)
            + mix(ribTint, cWhite, 0.75) * (coreLine * 4.8 + energyNode * 3.4);

        fragColor = vec4(max(stSanitize(ribCol * endFade * beamEnv * totalVis * energyScale), vec3(0.0)), 1.0);
        return;
    }

    // ── Part 2：5 层绕柱反旋条码扫描壳（零纹理多轨脉冲条码 + 游标刻度 + 激光读头） ──
    if (vPartType == 2) {
        float u = texCoord0.x; // 0..1 环绕方位（已含反旋角偏移）
        float y = texCoord0.y; // 0=壳底 → 1=壳顶
        float layerId = vMeta.x * 5.0;

        // 上下发丝级限位双轨
        float railTop = exp(-pow((y - 0.92) / 0.028, 2.0));
        float railBot = exp(-pow((y - 0.08) / 0.028, 2.0));
        float rails = max(railTop, railBot);

        // 72 格精密天文微刻度（贴近上下双轨内缘）
        float tickCell = abs(fract(u * 72.0) - 0.5);
        float tickMask = (1.0 - smoothstep(0.10, 0.24, tickCell))
            * (smoothstep(0.10, 0.14, y) * (1.0 - smoothstep(0.18, 0.22, y))
             + smoothstep(0.78, 0.82, y) * (1.0 - smoothstep(0.86, 0.90, y)));

        // 中部多轨二进制条码带（96 离散扇区，随机粗细长短条块 + 数据流呼吸闪烁）
        float barMask = 0.0;
        if (y > 0.23 && y < 0.77) {
            float sector = floor(u * 96.0);
            float localU = fract(u * 96.0);
            float h0 = stHash12(vec2(sector, floor(layerId) * 13.7 + floor(seed * 100.0)));
            float h1 = stHash12(vec2(sector + 37.0, floor(layerId) * 7.3 + 1.9));
            float activeBar = step(0.36, h0);
            float halfDuty = mix(0.14, 0.42, h1);
            float barU = 1.0 - smoothstep(halfDuty - 0.06, halfDuty + 0.06, abs(localU - 0.5));
            // 上下子轨错落高度（模仿高精度轨道扫描条码）
            float yMin = (h1 > 0.55) ? 0.26 : 0.36;
            float yMax = (h0 > 0.72) ? 0.74 : 0.62;
            float barY = smoothstep(yMin - 0.03, yMin + 0.03, y) * (1.0 - smoothstep(yMax - 0.03, yMax + 0.03, y));
            float dataPulse = 0.68 + 0.32 * sin(StTime * (6.0 + h1 * 8.0) + sector * 0.8);
            barMask = activeBar * barU * barY * dataPulse;
        }

        // 高速巡航扫描激光读头（双对置亮针 + 拖尾扇光）
        float headU = fract(u - StTime * (0.45 + 0.15 * layerId) * (vMeta.y > 0.5 ? 1.0 : -1.0));
        float dHead = min(headU, 1.0 - headU);
        float readNeedle = exp(-dHead * 140.0) * smoothstep(0.04, 0.12, y) * (1.0 - smoothstep(0.88, 0.96, y));
        float readTail   = exp(-headU * 14.0) * smoothstep(0.18, 0.30, y) * (1.0 - smoothstep(0.70, 0.82, y)) * 0.42;

        // 掠射轻度菲涅尔增亮，凸显圆壳立体弧度
        float shellFres = 0.58 + 0.52 * stSafePow(1.0 - abs(dot(N, -rayDir)), 1.6);
        vec3 baseCol = mix(cCyan, cViolet, stSaturate(vMeta.x * 0.45));
        vec3 shellCol = baseCol * (barMask * 1.45 + rails * 1.25 + readTail * 1.1)
            + cGold * (tickMask * 1.35 + rails * 0.45)
            + mix(cGold, cWhite, 0.70) * (readNeedle * 3.8);

        fragColor = vec4(max(stSanitize(shellCol * shellFres * beamEnv * totalVis * energyScale), vec3(0.0)), 1.0);
        return;
    }

    // ── Part 4：贯地水平冲击激波环（贴地高压切伦科夫锋面 + 6 波长薄膜虹彩） ──
    float ang = texCoord0.x * ST_TAU + seed * ST_TAU;
    float rPos = texCoord0.y; // 0=内沿 → 1=外扩锋面
    float turb = stNoise2(vec2(cos(ang) * 4.2, sin(ang) * 4.2) + vec2(StTime * 2.4, rPos * 5.2 + seed * 9.0));
    float leadEdge = exp(-pow((rPos - 0.82) / 0.085, 2.0));
    float bodyRing = smoothstep(0.08, 0.48, rPos) * (1.0 - smoothstep(0.84, 1.0, rPos)) * (0.52 + 0.48 * turb);
    vec3 irid = stThinFilmIridescence6Band(stSaturate(1.0 - rPos * 0.82), 420.0 + turb * 120.0, 1.44);

    vec3 shockCol = mix(cCyan, irid, 0.48) * (bodyRing * 1.85)
        + mix(cCyan, cWhite, 0.68) * (leadEdge * 4.2);

    fragColor = vec4(max(stSanitize(shockCol * beamEnv * totalVis * energyScale), vec3(0.0)), 1.0);
}
