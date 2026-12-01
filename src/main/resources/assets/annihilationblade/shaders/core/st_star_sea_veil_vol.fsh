#version 150

#ifdef GL_ARB_explicit_attrib_location
#extension GL_ARB_explicit_attrib_location : enable
layout(location = 0) out vec4 outEmit;
layout(location = 1) out vec4 outMeta;
#else
out vec4 outEmit;
out vec4 outMeta;
#endif

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// 立体体积星海光幕 Far-Face-Only 电影级深空银河体积步进着色器（Step 3.8 震撼版 v2 · GL 3.2 MRT-2）
//   1. 物理透镜掠射羽化（grazeFeather）+ 3D 噪声有机撕扯边缘：彻底消灭玻璃罩硬轮廓与白塑料侧壁；
//   2. 四色交织高对比宇宙星云：深宝石皇家蓝 × 绚烂伽马电紫 × 炽美 H-alpha 玫瑰品红 × 切伦科夫冰湖青电离脊
//      + 仅作细脉点缀的天文星金（严禁青金混灰），配合曲面星绸流线与 3D Curl 双域扭曲雕出鲜明旋臂与云崖；
//   3. 亮暗彻底分离：低内部自吞光（localTrans）保 8~12 步立体云层鲜亮璀璨（HDR 1.0~2.8），
//      同时高物理吸收深度（totalTau 达 2.6~5.2）令暗尘埃裂谷在白昼草地蓝天前亦深沉发黑；
//   4. 像素级锐利 3D 视差繁星迁移至 100% 原生全分辨率 st_star_sea_veil_resolve.fsh，彻底杜绝降分辨率糊星！
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 共享场景深度
uniform sampler2D Sampler1; // 256x1 RGBA16F 普朗克黑体 LUT
uniform sampler2D Sampler2; // 64x64 Void-and-Cluster 蓝噪声
uniform sampler2D Sampler3; // 3D 浮雕法阵 RGBA32F ReliefMeta
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积与无散度 Curl 噪声

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;       // 当前 veilTarget 活跃分辨率（0.60x / 0.75x / 1.0x）
uniform vec4 CameraFrac;    // xyz = 相机世界坐标 mod 64（锁定体积星云于世界空间）, w = frameCounter
uniform vec4 ReliefParams;  // xy = reliefUvMax, z = hasRelief(>0.5), w = 0
uniform vec4 VeilParams;    // x = stepCount(6..12), y = globalEnergyScale, z = detailOctaveOn(0/1), w = 0
uniform vec4 BladePhase;    // x = phase(0..1), y = relicPulse, z = 0, w = 0

in vec3 vRelPos;
in vec3 vWorldNormal;
in vec2 texCoord0;
in vec4 vVeilAttr;
in vec4 vVeilGeom;
in vec4 vVeilAnim;
flat in int vModeId;

// Henyey-Greenstein 散射相函数（正 g 强化背光暗尘云崖边缘散射）
float stHgPhase(float cosTheta, float g) {
    float g2 = g * g;
    float denom = max(1.0 + g2 - 2.0 * g * cosTheta, 0.08);
    return (1.0 - g2) / (4.0 * ST_PI * denom * sqrt(denom));
}

void main() {
    // ── 严格置于所有 discard 与分支之前，零 GLSL UB ──
    float tFar = max(length(vRelPos), 0.04);
    vec3 rayDir = vRelPos / tFar;
    vec4 bn = stBlueNoise(Sampler2, gl_FragCoord.xy, CameraFrac.w);

    float lifeFade = stSaturate(vVeilAttr.x);
    if (lifeFade <= 0.003) {
        discard;
    }

    float u = stSaturate(texCoord0.x);
    float v = stSaturate(texCoord0.y);
    float revealFront = vVeilAnim.x;
    float dissolveFront = stSaturate(vVeilAnim.y);
    float ageCycle = stSaturate(vVeilAnim.z);
    float hasKnot = vVeilAnim.w;

    // P3 织梭诞生前锋裁剪
    if (u > revealFront + 0.045) {
        discard;
    }

    float panelEnergy = max(vVeilAttr.y * 2.0, 0.20) * max(VeilParams.y, 0.10);
    float collapseWave = stSaturate(vVeilAttr.z);
    bool isSideCap = vVeilAttr.w >= 0.5;
    bool isMelee = (vModeId == 0);
    bool detailOn = (VeilParams.z > 0.5);

    float halfThick = vVeilGeom.x;
    float spanWidth = vVeilGeom.y;
    float maxChord  = vVeilGeom.z;
    float panelSeed = vVeilGeom.w;

    // ── 1. Far-Face-Only 透镜曲面安全入射弦长（在掠射轮廓 cosExit→0 平滑收束，杜绝玻璃罩硬边！） ──
    vec3 Nw = normalize(vWorldNormal);
    float cosExit = abs(dot(rayDir, Nw));
    float chord;
    if (isSideCap) {
        float sideDepth = mix(halfThick * 1.2, min(maxChord, spanWidth * 0.28), smoothstep(0.20, 0.88, cosExit));
        chord = clamp(sideDepth, halfThick * 0.55, maxChord);
    } else {
        // 扁透镜体积弦长：正视取 2h，斜视略增厚展现立体纵深，临近切线轮廓时受透镜曲率约束不冲向无穷大
        float slabChord = (2.0 * halfThick) / max(cosExit, 0.42);
        float lensCap = (2.0 * halfThick) * (0.65 + 1.45 * sqrt(max(cosExit, 0.01)));
        chord = min(min(slabChord, lensCap), maxChord);
    }
    float tNear = max(0.05, tFar - chord);

    // ── 2. 全分辨率 R32F 场景深度与 3D 浮雕法阵双重截断 ──
    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(screenUv * vec2(depthDim)), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    float sceneT = stSceneDistance(sceneDepth, screenUv, InvProj);

    if (tNear >= sceneT - 0.01) {
        discard;
    }

    float reliefVis = 1.0;
    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = texture(Sampler3, rUv);
        if (rMeta.r < 5.0e5) {
            float midTCheck = 0.5 * (tNear + min(tFar, sceneT));
            float behind = smoothstep(rMeta.r - 0.14, rMeta.r + 0.18, midTCheck);
            reliefVis = mix(1.0, stSaturate(rMeta.g), behind);
            if (rMeta.r > tNear && rMeta.r < sceneT && rMeta.g < 0.25) {
                sceneT = min(sceneT, rMeta.r);
            }
        }
    }

    float tEnd = min(tFar, sceneT);
    float marchLen = tEnd - tNear;
    if (marchLen <= 0.004 || reliefVis <= 0.004) {
        discard;
    }

    float geoSoftFade = stSaturate(marchLen / max(min(chord * 0.42, 0.44), 0.07));
    float insideDamp = isMelee
        ? mix(0.48, 1.0, smoothstep(0.22, 2.20, tNear))
        : mix(0.76, 1.0, smoothstep(0.05, 0.58, tNear));

    float phase = stSaturate(BladePhase.x);
    if (vModeId == 3) {
        phase = max(phase, 0.78);
    }

    // ── 3. 有机丝绸边界羽化 + 曲面掠射轮廓羽化（贴合双轨无空隙、顶部圆弧柔散无玻璃罩硬切边！） ──
    float midT = 0.5 * (tNear + tEnd);
    vec3 midWp = CameraFrac.xyz + rayDir * midT;
    vec3 seedOffset = vec3(panelSeed * 11.7, panelSeed * 7.3, panelSeed * 17.9);
    vec4 edgeN = texture(Noise3D, midWp * 0.22 + vec3(StTime * 0.05, -StTime * 0.035, StTime * 0.03) + seedOffset * 0.13);
    float edgeWisp = (edgeN.r * 0.55 + edgeN.a * 0.45 - 0.48) * 0.24;

    float vDist = min(v, 1.0 - v);
    float uDist = min(u, 1.0 - u);
    // 紧贴双轨展开宽阔星海（仅外沿 11% 做卷云丝缕柔边，彻底消除下轨 1/3 透明大空档！）
    float vFeather = smoothstep(0.005, 0.115, vDist + edgeWisp * 0.42);
    float uFeather = smoothstep(0.008, 0.125, uDist + edgeWisp * 0.50);
    // 物理曲面掠射轮廓羽化：弯曲拱桥顶部切线边自然羽化成星云薄纱，彻底消除生硬圆顶硬框！
    float grazeFeather = isSideCap
        ? (smoothstep(0.02, 0.15, edgeWisp) * 0.36 * smoothstep(0.03, 0.15, uDist))
        : smoothstep(0.02, 0.42, cosExit + edgeWisp * 0.55);

    // P3 织梭诞生包络与炽亮电离前锋带（模式 C 两端额外做羽化收敛，杜绝末端平截白杠）
    float revealClip = smoothstep(revealFront + 0.035, revealFront - 0.020, u);
    float shuttleActive = 1.0 - smoothstep(0.94, 1.14, revealFront);
    float shuttleEndGuard = (vModeId == 2) ? (smoothstep(0.02, 0.14, u) * (1.0 - smoothstep(0.84, 0.98, u))) : 1.0;
    float shuttleBand = exp(-pow((u - min(revealFront, 1.0)) / 0.042, 2.0)) * shuttleActive * shuttleEndGuard;
    float condenseZone = smoothstep(0.0, 0.12, max(0.0, revealFront - u));

    float organicEnv = vFeather * uFeather * grazeFeather * lifeFade * revealClip * geoSoftFade * reliefVis;
    if (organicEnv <= 0.003) {
        discard;
    }

    // ── 4. P4 宏观银河天体构图（双对数旋臂 + 鲜明紫/青双星绸流带 + 墨黑赤道暗尘埃大裂谷） ──
    vec2 gCoord = vec2((u - 0.50) * 2.05, (v - 0.50) * 1.65);
    float gRad = length(gCoord);
    float gAng = stSafeAtan(gCoord.y, gCoord.x);
    float spiralPhase = 2.0 * gAng - 5.1 * log(gRad + 0.12) - StTime * 0.24 + panelSeed * ST_TAU;
    float spiralWave = 0.5 + 0.5 * cos(spiralPhase);
    float spiralArms = smoothstep(0.22, 0.88, spiralWave);
    float armMacro = mix(0.30, 1.48, spiralArms);

    // 银河核心与双 OB 星团
    float bulge;
    if (isMelee) {
        vec2 k1 = vec2((u - 0.30) * 3.8, (v - 0.50) * 2.8);
        vec2 k2 = vec2((u - 0.70) * 3.8, (v - 0.50) * 2.8);
        bulge = max(exp(-dot(k1, k1)), exp(-dot(k2, k2)) * 0.88);
    } else {
        vec2 bD = vec2((u - 0.50) * 1.60, (v - 0.50) * 2.40);
        bulge = exp(-dot(bD, bD) * 3.6);
    }

    // 蜿蜒贯穿银河腹部的墨黑赤道暗尘埃大裂谷（拉开极暗宇宙裂谷 vs 璀璨星云脊的雕塑级立体反差！）
    float laneCenter = 0.50 + 0.105 * sin(u * 7.2 + panelSeed * ST_TAU) + 0.048 * cos(u * 14.0 - StTime * 0.20)
        + (edgeN.b - 0.5) * 0.14;
    float laneDist = abs(v - laneCenter);
    float dustLaneCore = exp(-pow(laneDist / 0.105, 2.0));
    float pillarZone = smoothstep(0.035, 0.135, laneDist) * (1.0 - smoothstep(0.18, 0.35, laneDist));

    // 驻留期沿轨迹流动的银河脉动波
    float lingerPulse = 0.85 + 0.28 * stSafePow(0.5 + 0.5 * cos(u * 8.4 - StTime * 2.2 + panelSeed * ST_TAU), 3.0);

    // ── 5. P2 体内体积光照与双瓣 Henyey-Greenstein 散射 ──
    vec3 Tw, Bw;
    stSafeOrthoBasis(Nw, Tw, Bw);
    float toCoreU = (shuttleActive > 0.15) ? (min(revealFront, 1.0) - u) : (0.50 - u);
    float toCoreV = 0.50 - v;
    vec3 lightDirW = normalize(Tw * (toCoreU * 1.60) + Bw * (toCoreV * 1.20) + Nw * 0.42 + vec3(0.0, 0.18, 0.0));
    float cosLight = dot(rayDir, lightDirW);
    float hgPhase = clamp((stHgPhase(cosLight, 0.56) * 0.72 + stHgPhase(cosLight, -0.20) * 0.28) * 5.8, 0.55, 2.20);

    // ── 6. 绝美 JWST 四阶高饱和星渊色板（深皇家蓝 × 鲜艳伽马电紫 × 玫瑰品红 × 切伦科夫冰青 × 点缀星金） ──
    vec3 cRoyalBlue  = mix(vec3(0.025, 0.15, 1.00), vec3(0.45, 0.035, 0.88), phase);
    vec3 cElecViolet = mix(vec3(0.52,  0.06, 1.00), vec3(0.92, 0.050, 0.32), phase);
    vec3 cNebMagenta = mix(vec3(0.96,  0.07, 0.58), vec3(1.00, 0.20,  0.14), phase);
    vec3 cIceCyan    = mix(vec3(0.020, 0.82, 1.00), vec3(0.88, 0.12,  1.00), phase);
    vec3 cAstroGold  = mix(vec3(1.00,  0.54, 0.08), vec3(1.00, 0.36,  0.05), phase);
    vec3 cWhite      = stPhaseStarWhite(phase);

    // ── 7. 6~12 步「曲面星绸流线 × 世界锁定 3D Curl 体积雕塑」步进 ──
    int steps = clamp(int(VeilParams.x + 0.5), 4, 12);
    float invSteps = 1.0 / float(steps);
    float normOptical = clamp(marchLen / max(halfThick * 1.85, 0.24), 0.42, 2.20);
    float flowT = StTime * 0.10;

    // 模式 C（SE2 宇宙弦切双翼银河牢笼）：与空中银河拱桥同级的极夜深空吸光（2.65）与浓郁四色星云浓度（1.26），
    // 在正午绿草背景前彻底撕出深邃黑绒宇宙裂隙并激活全分辨率繁星，杜绝灰白透绿塑料感！
    float modeDensityScale = (vModeId == 2) ? 1.26 : (isMelee ? 1.02 : 1.24);
    float modeTauScale = (vModeId == 2) ? 2.65 : (isMelee ? 1.55 : 2.35);

    vec3 accumEmit = vec3(0.0);
    float accumTau = 0.0;
    float localTrans = 1.0;
    float spikeAccum = 0.0;
    float survivedSteps = 0.0;

    for (int i = 0; i < 12; i++) {
        if (i >= steps) {
            break;
        }
        float sFrac = (float(i) + bn.r) * invSteps;
        float t = tNear + marchLen * sFrac;
        vec3 wp = CameraFrac.xyz + rayDir * t;

        float depthProfile = 0.46 + 0.54 * sin(ST_PI * sFrac);

        // 八度 1：世界锁定大尺度 3D 旋度场
        vec3 pLo = wp * 0.20 + vec3(flowT * 0.16, -flowT * 0.11, flowT * 0.14) + seedOffset * 0.11;
        vec4 nLo = texture(Noise3D, pLo);
        vec3 curlWarp1 = vec3(nLo.a - 0.5, nLo.g - 0.5, nLo.b - 0.5) * 0.62;

        // 八度 2：沿银河走向拉伸的立体星绸纤维坐标（将清晰锐利的星云流丝雕塑进三维体积！）
        vec3 silkCoord = vec3(u * 2.25 - flowT * 0.24, v * 3.10 + sFrac * 0.55, sFrac * 1.25 + panelSeed * 3.1)
            + curlWarp1 * 0.68 + wp * 0.18;
        vec4 nSilk = texture(Noise3D, silkCoord);

        // P3 噪声阈值烧蚀消散：三维噪声掏空云体，边界燃出炽亮星金/玫红余烬！
        float burnEdge = 0.0;
        if (dissolveFront > 0.005) {
            float erosionVal = nLo.r * 0.48 + nSilk.g * 0.34 + (1.0 - u) * 0.18;
            float eGap = erosionVal - dissolveFront;
            if (eGap < -0.015) {
                continue;
            }
            burnEdge = smoothstep(0.125, 0.0, abs(eGap)) * smoothstep(0.0, 0.06, dissolveFront);
        }
        survivedSteps += 1.0;

        // 八度 3（高画质云团区按需采样）：超精细 JWST 星云微丝
        float fineFil = 0.5;
        if (detailOn && (nSilk.r > 0.24 || pillarZone > 0.16)) {
            vec3 curlWarp2 = vec3(nSilk.a - 0.5, nSilk.r - 0.5, nSilk.g - 0.5) * 0.28;
            fineFil = texture(Noise3D, silkCoord * 2.25 + curlWarp2 + seedOffset * 0.37).b;
        }

        // 锐利分明的星云结构雕塑：团块云体 + 刀刻电离脊线 + 螺旋卷丝
        float cloudBase = smoothstep(0.24, 0.74, nLo.b * 0.45 + nSilk.b * 0.45 + nSilk.r * 0.10);
        float puff = cloudBase * cloudBase * (1.45 - 0.45 * cloudBase);

        // 两条交错锐利脊线：ridgeA（冰青电离锋）、ridgeB（电紫×玫瑰品红星云绸）
        float ridgeA = stSafePow(stSaturate(1.0 - abs(nSilk.b * 2.0 - 1.0)), 3.2);
        float ridgeB = stSafePow(stSaturate(1.0 - abs((nLo.b * 0.55 + fineFil * 0.45) * 2.0 - 1.0)), 2.8);
        float curlWisp = smoothstep(0.32, 0.82, nSilk.a * 0.65 + nLo.a * 0.35);
        float pillarMask = pillarZone * smoothstep(0.32, 0.78, nSilk.g * 0.58 + ridgeB * 0.42);

        float macroDensity = (puff * 0.74 * armMacro + ridgeA * 0.72 + ridgeB * 0.65 + curlWisp * 0.34 + bulge * 0.32 + pillarMask * 0.55)
            * depthProfile * mix(0.45, 1.0, condenseZone) * modeDensityScale;

        // 墨黑深靛暗尘埃大裂谷（强遮蔽、极低发光，打造深邃立体星崖反差！）
        float dustRift = stSaturate(
            dustLaneCore * smoothstep(0.18, 0.68, 1.0 - nSilk.b * 0.52) * 0.96
            + pillarMask * 0.56
            + smoothstep(0.56, 0.88, 1.0 - (nLo.b * 0.50 + nSilk.b * 0.50)) * 0.44
        );

        // P2 1-Tap 方向导数自阴影 + Beer-Powder 背光云崖亮边
        float occSample = texture(Noise3D, pLo + lightDirW * 0.135).b;
        float occDensity = smoothstep(0.24, 0.78, occSample) * (0.95 + 1.45 * dustLaneCore + 0.90 * pillarMask);
        float lightTrans = exp(-occDensity * 2.10);
        float powder = 1.0 - exp(-macroDensity * 2.45);
        float cliffRim = stSafePow(1.0 - lightTrans, 1.25) * powder * smoothstep(0.14, 0.66, macroDensity + dustRift * 0.45);

        // SE2 宇宙弦切坍缩波纹
        float shearSpark = 0.0;
        if (collapseWave > 0.005) {
            float wave = sin((u * 26.0 - v * 14.0) - StTime * 28.0 + nSilk.a * 7.0);
            shearSpark = smoothstep(0.72, 0.98, abs(wave)) * collapseWave;
            macroDensity = mix(macroDensity, macroDensity * (0.42 + 0.58 * step(0.42, nSilk.r)), collapseWave * 0.75);
        }

        // ── 四色交织星海显色（明确空间分频，彻底告别单调暗青灰！） ──
        //   · 下侧/外旋臂与卷云带：浓郁伽马电紫 & 炽美玫瑰品红（确保鲜明红紫通道！）
        //   · 上侧/主旋臂与深层云：深宝石皇家蓝 & 切伦科夫冰湖青电离脊！
        float violetZone  = smoothstep(0.22, 0.78, (1.0 - v) * 0.45 + nLo.a * 0.45 + sFrac * 0.25);
        float magentaZone = smoothstep(0.42, 0.86, nSilk.a * 0.55 + (1.0 - spiralWave) * 0.45);
        float cyanZone    = smoothstep(0.32, 0.84, spiralWave * 0.58 + v * 0.34 + bulge * 0.35);

        vec3 baseCloudCol = mix(cRoyalBlue, cElecViolet, violetZone);
        baseCloudCol = mix(baseCloudCol, cNebMagenta, magentaZone * 0.68);
        baseCloudCol = mix(baseCloudCol, cIceCyan, cyanZone * 0.42);

        // 1) 立体多色星云主体 + 两条锐利电离星绸脊（暗尘裂谷内压暗 92% 造真墨黑深渊！）
        float darkSuppress = 1.0 - dustRift * 0.92;
        vec3 ambientCloud = (
            baseCloudCol * (puff * 1.15 * armMacro + curlWisp * 0.48)
            + mix(cIceCyan, cRoyalBlue, 0.25) * (ridgeA * (0.95 + 0.55 * spiralArms))
            + mix(cElecViolet, cNebMagenta, 0.55) * (ridgeB * (0.98 + 0.52 * magentaZone))
            + cAstroGold * (stSafePow(bulge, 2.4) * ridgeA * ridgeB * 1.35)
        ) * darkSuppress * lingerPulse;

        // 2) 体内星团前向散射与背光云崖银边（紫/玫/青双色交替照亮，不再全片染青！）
        vec3 clusterTint = mix(cElecViolet, cIceCyan, stSaturate(bulge * 0.65 + cyanZone * 0.45));
        vec3 directScatter = clusterTint * (macroDensity * lightTrans * powder * hgPhase * (0.48 + 0.68 * bulge + 0.55 * shuttleBand));
        vec3 rimTint = mix(cIceCyan, cNebMagenta, magentaZone * 0.58);
        vec3 cliffRimCol = rimTint * (cliffRim * hgPhase * (0.62 + 0.75 * dustLaneCore + 0.90 * pillarMask));

        // 3) 织梭炽亮电离前锋 + 烧蚀星金/玫红燃边 + SE2 剪切火花
        vec3 burnCol = mix(cAstroGold, cNebMagenta, 0.32) * (burnEdge * 2.85) + cWhite * (burnEdge * burnEdge * 1.25);
        vec3 shuttleCol = mix(cIceCyan, cWhite, 0.44) * (shuttleBand * (0.90 + 1.20 * ridgeA));

        vec3 stepRad = ambientCloud + directScatter + cliffRimCol + burnCol + shuttleCol
            + mix(cIceCyan, cWhite, 0.48) * (shearSpark * 1.50);

        // 关键解耦：
        //   · accumTau 记录真实背景遮蔽深度（令白昼背景草地彻底沉入极夜黑靛宇宙窗）；
        //   · localTrans 用温和自吸收系数 0.16，防止第 3 步之后把绚丽的多层紫/青/玫星云全部自吞成黑雾！
        float stepTau = (0.36 * depthProfile + macroDensity * 0.56 + dustRift * 1.45 * depthProfile)
            * normOptical * invSteps * modeTauScale;
        accumEmit += stepRad * (depthProfile * normOptical * invSteps * 1.72) * localTrans;
        accumTau += stepTau;
        localTrans *= exp(-stepTau * 0.16);

        // P1 严控稀疏高能尖峰（仅烧蚀灼热边缘 / 织梭电离尖锋 / SE2 剪切波 / 银河核心极细交锋脉）
        spikeAccum += (
            burnEdge * burnEdge * 4.6
            + shuttleBand * (0.45 + 1.15 * ridgeA) * 2.8
            + stSafePow(bulge, 3.0) * ridgeA * ridgeB * 2.2
            + shearSpark * 3.0
        ) * invSteps * localTrans;
    }

    if (survivedSteps < 0.5) {
        discard;
    }

    // 驻留期极稀疏「恒星诞生」瞬间微闪（<0.4% 像素，点缀星金/冷白闪辉）
    float coreWindow = smoothstep(0.10, 0.55, organicEnv);
    vec2 birthCell = floor(vec2(u * 20.0, v * 10.0) + panelSeed * 23.0);
    float bh = stHash12(birthCell);
    float birthFlash = 0.0;
    if (bh > 0.966 && dissolveFront < 0.45 && !isSideCap) {
        vec2 bf = fract(vec2(u * 20.0, v * 10.0) + panelSeed * 23.0) - 0.5;
        float bCore = exp(-dot(bf, bf) * 90.0);
        float bPulse = stSafePow(max(0.0, sin(StTime * (1.8 + bh * 1.5) + bh * ST_TAU)), 12.0);
        birthFlash = bCore * bPulse * (1.0 - dustLaneCore * 0.65) * coreWindow;
    }

    // 模式 A 连斩接缝星结体积内核共振
    float knotVolumeBoost = 0.0;
    if (hasKnot > 0.5 && !isSideCap) {
        vec2 kd = vec2((u - 0.50) * 8.0, (v - 0.50) * 5.6);
        knotVolumeBoost = exp(-dot(kd, kd)) * (1.0 - smoothstep(0.15, 0.65, ageCycle)) * 2.8;
    }

    vec3 birthTint = stSampleBlackbodyLut(Sampler1, mix(4600.0, 34000.0, fract(bh * 19.7)));
    vec3 totalEmit = accumEmit * panelEnergy * organicEnv * insideDamp
        + mix(birthTint, cWhite, 0.32) * (birthFlash * 3.0 * insideDamp);

    float maxTauCap = isMelee ? 3.20 : 5.00;
    float totalTau = clamp(accumTau * organicEnv * insideDamp, 0.0, maxTauCap);

    float finalSpike = clamp((spikeAccum * 1.50 * organicEnv + birthFlash * 6.5 + knotVolumeBoost) * panelEnergy * insideDamp, 0.0, 14.0);

    float metaWeight = clamp(totalTau * 0.85 + stLuma(totalEmit) * 0.65 + finalSpike * 0.25, 0.002, 4.5);
    outEmit = vec4(max(stSanitize(totalEmit), vec3(0.0)), totalTau);
    outMeta = vec4(clamp(tNear, 0.05, 512.0) * metaWeight, metaWeight, phase * metaWeight, finalSpike);
}
