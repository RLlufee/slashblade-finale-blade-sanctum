#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_optics_cosmic.glsl>

// =================================================================================================
// 背后双轨三轴浑天仪 × 立体多翎极星观测翼 × 双面蓝宝石棱镜星晶 终极着色器（Step 3.6 极繁美学 3.0）
//   - 与 st_armillary_body.json（真预乘 ONE, 1-SRC_ALPHA + 24-bit D24 硬件深度自遮挡）
//     和 st_armillary_wing.json（真加法 ONE, ONE + 继承 D24 零透穿自遮挡）严格配对；
//   - 严格贯彻四阶线性 HDR 动态范围纪律 + D8 方案 A 动态双色域相变（极夜星海蓝紫×天文星金 ↔ 超新星炽紫×多普勒绯红）：
//       0 = 三轴浑天仪宽环（径向防叠加衰减 + 金/青/白针尖三频分色 + 软膝盖封顶，彻底终结中心白球）
//       1 = 6 片主观测翼偏振星窗（白昼草地透射狠压至 (0.05,0.08,0.14) + 高不透明黑曜极夜底幕 + 4 层视差含星金星座与 4/8 芒呼吸主星）
//       2 = 22 枚凸包蓝宝石棱镜星晶（深皇家蓝宝石/紫水晶双面体色吸收 + 取消烧白 coreGlow + 针尖火彩与细锐冷青棱线）
//       3 = 立体金属翼骨外框、赤经细轨、桁架连桥、肩胛星枢底座、中心双陀螺细环、翼尖微环（深空星钛 + 中心防叠加衰减）
//       4 = 18 枚错层悬浮切面副星晶翎羽（高不透明极夜蓝紫羽面 + 羽轴收细一半 + 4/8 芒微星点缀）
// =================================================================================================
uniform sampler2D Sampler0; // 线性 HDR 当前世界画面 sceneColor（body 折射层采样）
uniform sampler2D Sampler1; // R32F 共享场景深度
uniform sampler2D Sampler2; // 256x1 RGBA16F 物理黑体 LUT
uniform sampler2D Sampler3; // 64x64 蓝噪声
uniform sampler2D Sampler4; // 3D 浮雕法阵 RGBA32F ReliefMeta
uniform sampler3D Noise3D;      // GL_TEXTURE12: 64³ Curl-3D 体积噪声
uniform sampler2D WingAtlasTex; // GL_TEXTURE13: 512² 8× Aniso 羽翼/单行 24 格星文四通道资产图集

uniform mat4 ProjMat;
uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams; // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 WingParams;   // x=passMode(0=body, 1=hdr), y=globalAlpha, z=energyScale, w=aaK
uniform vec4 WingExtra;    // x=subPassMode(0=通用, 1=星晶内壁背面TIR, 2=星晶外壁正面), y=depthBiasNdc, z=0, w=0
uniform vec4 BladePhase;   // x=phase(0=极夜星海蓝紫×星金, 1=超新星炽紫×绯红), y=relicPulse, z=0, w=0

in vec4 vertexColor;
in vec2 texCoord0;
in vec3 vRelPos;
in vec3 vWorldNormal;
in vec3 vViewNormal;
in float vViewDist;
in vec4 vMeta;
flat in int vPartType;
flat in int vWingIdx;

out vec4 fragColor;

// 严格防前景鬼影的背景折射采样（校验目标像素距离 >= 翼面/晶面距离 - 0.08m 且不穿透前景浮雕法阵）
vec3 sampleProtectedBg(vec2 baseUv, vec2 offset, float fragDist, bool hasRelief) {
    vec2 target = clamp(baseUv + offset, vec2(0.001), vec2(0.999));
    float targetDepth = texture(Sampler1, target).r;
    float targetT = stSceneDistance(targetDepth, target, InvProj);
    if (targetT < fragDist - 0.08) {
        return max(stSanitize(texture(Sampler0, baseUv).rgb), vec3(0.0));
    }
    if (hasRelief) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec4 rDst = texture(Sampler4, clamp(target * safeMax, vec2(0.0005), safeMax - vec2(0.0005)));
        if (rDst.r < fragDist - 0.08 && rDst.g < 0.75) {
            return max(stSanitize(texture(Sampler0, baseUv).rgb), vec3(0.0));
        }
    }
    return max(stSanitize(texture(Sampler0, target).rgb), vec3(0.0));
}

// 主观测翼内部细分窗格与精密助骨掩码（立体金属外框已由真实 3D 骨架担当，此处绘细内嵌卡槽与光学分格）
vec3 evalWingPaneMask(vec2 uv) {
    float edgeRim = max(
        max(smoothstep(0.91, 0.99, uv.y), 1.0 - smoothstep(0.01, 0.085, uv.y)),
        max(1.0 - smoothstep(0.01, 0.065, uv.x), smoothstep(0.935, 0.995, uv.x))
    );
    // 2 道斜向星能导流细肋 + 翼中细脊
    float ribA = 1.0 - smoothstep(0.006, 0.018, abs(uv.x - 0.34 - (uv.y - 0.5) * 0.14));
    float ribB = 1.0 - smoothstep(0.005, 0.016, abs(uv.x - 0.67 - (uv.y - 0.5) * 0.12));
    float spine = 1.0 - smoothstep(0.007, 0.021, abs(uv.y - 0.55));
    float strut = stSaturate(edgeRim * 0.85 + (ribA + ribB) * 0.52 + spine * 0.42);
    float pane = stSaturate(1.0 - strut * 0.78);
    float glowLine = stSaturate(edgeRim + spine * 0.82 + (ribA + ribB) * 0.62);
    return vec3(strut, pane, glowLine);
}

void main() {
    // ── 全部屏幕空间导数（dFdx/dFdy/fwidth）严格置于任意 discard/分支之前，彻底零 GLSL UB！ ──
    float fragDist = max(length(vRelPos), 0.02);
    vec3 rayDir = vRelPos / fragDist;
    float angFoot = clamp(max(length(dFdx(rayDir)), length(dFdy(rayDir))), 0.0008, 0.055);
    vec3 baryFw = max(fwidth(vertexColor.rgb), vec3(1.0e-4));
    vec3 dPdx = dFdx(vRelPos);
    vec3 dPdy = dFdy(vRelPos);
    vec2 dUvdx = dFdx(texCoord0);
    vec2 dUvdy = dFdy(texCoord0);

    // 双面法线朝向相机（凸包晶体背面 Pass 保持朝向相机视角用于正确计算斯涅尔全内反射入射角）
    vec3 Nw = normalize(vWorldNormal);
    if (dot(Nw, -rayDir) < 0.0) {
        Nw = -Nw;
    }
    vec3 Nv = normalize(vViewNormal);
    if (Nv.z < 0.0) {
        Nv = -Nv;
    }
    float ndv = stSaturate(dot(Nw, -rayDir));
    float fresnel = stSafePow(1.0 - ndv, 3.0);

    // 绝对稳定无翻转的 Cotangent TBN
    vec3 dp2perp = cross(dPdy, Nw);
    vec3 dp1perp = cross(Nw, dPdx);
    vec3 Traw = dp2perp * dUvdx.x + dp1perp * dUvdy.x;
    vec3 Braw = dp2perp * dUvdx.y + dp1perp * dUvdy.y;
    float invMaxTB = inversesqrt(max(max(dot(Traw, Traw), dot(Braw, Braw)), 1.0e-8));
    vec3 Tw = Traw * invMaxTB;
    vec3 Bw = Braw * invMaxTB;
    if (dot(Tw, Tw) < 0.25 || dot(Bw, Bw) < 0.25) {
        stSafeOrthoBasis(Nw, Tw, Bw);
    }

    // 预采样 512² 8× 各向异性翼羽与单行 24 格高精度篆星微文图集
    vec4 wingAtlasSample = texture(WingAtlasTex, vec2(texCoord0.x * 1.4, texCoord0.y));
    float ringBandV = clamp((abs(texCoord0.y - 0.5) * 2.0) * 1.65, 0.04, 0.96);
    float glyphAtlasSample = texture(WingAtlasTex, vec2(texCoord0.x, ringBandV)).b;

    bool hdrPass = WingParams.x >= 0.5;
    float globalAlpha = stSaturate(WingParams.y);
    float energyScale = max(WingParams.z, 0.05);
    float aaK = max(WingParams.w, 1.0e-4);
    int subPassMode = int(WingExtra.x + 0.5);

    float partAlpha = (vPartType == 2) ? stSaturate(vMeta.y) : stSaturate(vertexColor.r);
    float totalAlpha = partAlpha * globalAlpha;
    if (totalAlpha <= 0.004) {
        discard;
    }

    // 像素级 R32F 场景深度遮挡 + 3D 浮雕法阵前后穿孔遮挡
    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    ivec2 depthDim = textureSize(Sampler1, 0);
    ivec2 depthPx = clamp(ivec2(screenUv * vec2(depthDim)), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler1, depthPx, 0).r;
    float sceneDist = stSceneDistance(sceneDepth, screenUv, InvProj);
    float softDist = (vPartType == 0 || vPartType == 3) ? 0.045 : 0.14;
    float depthVis = stSaturate((sceneDist - fragDist) / softDist);

    bool hasRelief = ReliefParams.z > 0.5;
    if (hasRelief) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec4 rMeta = texture(Sampler4, clamp(screenUv * safeMax, vec2(0.0005), safeMax - vec2(0.0005)));
        if (rMeta.r < 5.0e5) {
            float behind = smoothstep(rMeta.r - 0.08, rMeta.r + 0.12, fragDist);
            depthVis *= mix(1.0, stSaturate(rMeta.g), behind);
        }
    }
    if (depthVis <= 0.004) {
        discard;
    }

    float featherSeed = vMeta.x;
    float combatEnergy = vMeta.z;
    vec3 lightDir = normalize(vec3(0.32, 0.86, 0.40));
    vec3 viewDir = -rayDir;

    // D8 方案 A 动态双色域相变调色板（连续响应高评分/蓄力/SA爆发）
    float phase = stSaturate(BladePhase.x);
    vec3 phAbyss  = stPhaseAbyss(phase);
    vec3 phCyan   = stPhaseNebulaCyan(phase);
    vec3 phViolet = stPhaseNebulaViolet(phase);
    vec3 phRose   = stPhaseNebulaRose(phase);
    vec3 phGold   = stPhaseAstroGold(phase);
    vec3 phWhite  = stPhaseStarWhite(phase);

    // ══════════════════════════════════════════════════════════════════════════════════════
    // 部件 0：三轴精密浑天仪宽环（径向防叠加衰减 + 金/青/白针尖三色频分离 + 保色相软膝盖封顶）
    // ══════════════════════════════════════════════════════════════════════════════════════
    if (vPartType == 0) {
        float ringId01 = stSaturate(vertexColor.b); // 0.0=最外环, 0.5=中环, 1.0=最内环
        float ringEnergy = max(vertexColor.g * 2.0, 0.36);
        float metalTint = vertexColor.a;

        float u = texCoord0.x;
        float v = texCoord0.y;
        float bandCenter = abs(v - 0.5) * 2.0;

        float fluxMeridian;
        float meridianLine = stDistanceAdaptiveLineAA(bandCenter - 0.40, 0.013, fragDist, aaK * 2.8, fluxMeridian);

        // 144 精细游标刻度 + 12 宫大格主刻度 + 4 象限星象锚点
        float fluxTick144;
        float tick144 = stDistanceAdaptiveLineAA((fract(u * 144.0) - 0.5) / 144.0, 0.00068, fragDist, aaK * 0.52, fluxTick144)
            * smoothstep(0.16, 0.24, bandCenter) * (1.0 - smoothstep(0.46, 0.55, bandCenter));

        float fluxTick12;
        float tick12 = stDistanceAdaptiveLineAA((fract(u * 12.0) - 0.5) / 12.0, 0.0018, fragDist, aaK * 0.62, fluxTick12)
            * (1.0 - smoothstep(0.48, 0.60, bandCenter));

        float cardinalMark = exp(-pow((fract(u * 4.0) - 0.5) * 52.0, 2.0)) * (1.0 - smoothstep(0.28, 0.54, bandCenter));

        // 单行 24 格精密篆星微文带
        float glyphBand = smoothstep(0.42, 0.14, bandCenter);
        float glyphGlow = smoothstep(0.34, 0.74, glyphAtlasSample) * glyphBand;

        // 针尖化光学扫描读头脉冲（指数升至 16，仅尖峰入第 3 阶）
        float scanHead = stSafePow(0.5 + 0.5 * cos((u - StTime * (0.28 + ringId01 * 0.18)) * ST_TAU * 2.0 + ringId01 * 3.1), 16.0);

        vec3 thinFilm = stThinFilmIridescence6Band(ndv, 345.0 + 130.0 * ringId01 + 42.0 * sin(u * ST_TAU * 3.0 + StTime), 1.48);
        vec3 baseMetal = mix(vec3(0.032, 0.058, 0.118), vec3(0.185, 0.138, 0.085), metalTint * 0.58);
        baseMetal = mix(baseMetal, baseMetal * vec3(1.16, 0.78, 1.06), phase * 0.35);

        if (!hdrPass) {
            vec3 metalCol = stAnisoBrushedMetal(Nw, viewDir, Tw, lightDir, baseMetal, thinFilm, 0.14, 0.44, 0.44) * 0.78;
            // 深邃雕刻槽压暗，白昼下金属骨架与刻纹清晰立体
            metalCol *= (1.0 - tick144 * 0.56 - glyphGlow * 0.46 - tick12 * 0.30);
            float outA = stSaturate(0.985 * totalAlpha * depthVis);
            fragColor = vec4(stSanitize(metalCol * outA), outA);
            return;
        }

        // 越靠内环叠加越密集 -> 径向压低至 46%，彻底消除三环中心烧白成球！
        float radialAtten = mix(1.0, 0.46, ringId01);
        vec3 emit = phCyan * (meridianLine * fluxMeridian * 0.92 + tick144 * fluxTick144 * 0.68)
            + phGold * (tick12 * fluxTick12 * 1.18 + cardinalMark * 1.85 + glyphGlow * (0.94 + 0.72 * scanHead))
            + phWhite * (scanHead * (meridianLine * 1.20 + glyphGlow * 1.05))
            + thinFilm * (fresnel * (0.26 + 0.22 * combatEnergy));
        emit *= ringEnergy * 0.68 * radialAtten * energyScale * totalAlpha * depthVis * (1.0 + combatEnergy * 0.36);
        emit = stSoftKneeClamp(emit, 0.42);
        fragColor = vec4(stSanitize(emit), 1.0);
        return;
    }

    // ══════════════════════════════════════════════════════════════════════════════════════
    // 部件 3：立体金属翼骨外框、赤经细轨、桁架连桥、肩胛星枢底座、中心双陀螺细环、翼尖微环
    // ══════════════════════════════════════════════════════════════════════════════════════
    if (vPartType == 3) {
        float partEnergy = max(vertexColor.g * 2.0, 0.34);
        float spanT = stSaturate(vertexColor.b);
        float metalStyle = stSaturate(vertexColor.a);
        bool isCentralHub = (vWingIdx == 7);

        float filmNm = 350.0 + 140.0 * spanT + 55.0 * sin(texCoord0.x * 12.0 - StTime * 1.6 + featherSeed * ST_TAU);
        vec3 thinFilm = stThinFilmIridescence6Band(ndv, filmNm, 1.48);
        vec3 silverBase = mix(vec3(0.052, 0.086, 0.155), vec3(0.20, 0.155, 0.098), metalStyle * 0.58);
        silverBase = mix(silverBase, silverBase * vec3(1.14, 0.80, 1.08), phase * 0.32);

        if (!hdrPass) {
            vec3 metalCol = stAnisoBrushedMetal(Nw, viewDir, Tw, lightDir, silverBase, thinFilm, 0.13, 0.38, 0.42) * 0.82;
            float outA = stSaturate(0.99 * totalAlpha * depthVis);
            fragColor = vec4(stSanitize(metalCol * outA), outA);
            return;
        }

        // 沿立体翼骨棱脊奔涌的细能源导管脉动（青金交错，中心双陀螺环额外防叠加）
        float pulse = stSafePow(0.5 + 0.5 * sin(texCoord0.x * 18.0 - StTime * (4.6 + combatEnergy * 4.2) + featherSeed * ST_TAU), 5.0);
        float fluxRidge;
        float ridgeLine = stDistanceAdaptiveLineAA(abs(texCoord0.y - 0.5) - 0.02, 0.055, fragDist, aaK * 2.5, fluxRidge);
        vec3 coreTint = mix(phCyan, phGold, stSaturate(metalStyle * 0.58 + spanT * 0.25));
        vec3 tipSpark = mix(phGold, phWhite, 0.55);
        float hubAtten = isCentralHub ? 0.50 : 1.0;

        vec3 emit = coreTint * ((ridgeLine * fluxRidge * (0.48 + 0.56 * pulse) + metalStyle * 0.36) * (0.76 + 0.44 * combatEnergy))
            + tipSpark * (ridgeLine * fluxRidge * pulse * pulse * 0.52)
            + thinFilm * (fresnel * (0.30 + 0.24 * combatEnergy));
        emit *= partEnergy * 0.70 * hubAtten * energyScale * totalAlpha * depthVis;
        emit = stSoftKneeClamp(emit, 0.38);
        fragColor = vec4(stSanitize(emit), 1.0);
        return;
    }

    // ══════════════════════════════════════════════════════════════════════════════════════
    // 部件 1：六片主观测翼偏振星窗（彻底消灭白昼灰白磨砂感 → 深海星渊 × 4/8 芒呼吸主星 × 星金星图）
    // ══════════════════════════════════════════════════════════════════════════════════════
    if (vPartType == 1) {
        float wingEnergy = max(vertexColor.g * 2.0, 0.35);
        float spanT = stSaturate(vertexColor.b);
        float tipBoost = stSaturate(vertexColor.a);
        vec3 masks = evalWingPaneMask(texCoord0);
        float strutW = masks.x;
        float paneW = masks.y;
        float glowW = masks.z;

        float filmThickness = 390.0 + 175.0 * wingAtlasSample.g + 90.0 * sin(texCoord0.x * 9.0 - StTime * 1.2 + featherSeed * ST_TAU);
        vec3 irid = stThinFilmIridescence6Band(ndv, filmThickness, 1.45);
        float strandTex = wingAtlasSample.r;
        float reliefRib = wingAtlasSample.g;
        float sparkleTex = wingAtlasSample.a;

        if (!hdrPass) {
            // 极夜偏振玻璃窗：白昼草地背景透射狠压至 (0.05, 0.08, 0.14) 并把不透明度提至 0.88~0.96，彻底根治白昼发灰！
            vec2 refractShift = Nv.xy * (0.015 * (1.0 - ndv * 0.42) * (0.65 + 0.35 * reliefRib));
            vec3 bgR = sampleProtectedBg(screenUv, refractShift * 1.18, fragDist, hasRelief);
            vec3 bgG = sampleProtectedBg(screenUv, refractShift, fragDist, hasRelief);
            vec3 bgB = sampleProtectedBg(screenUv, refractShift * 0.82, fragDist, hasRelief);
            vec3 refractedBg = vec3(bgR.r, bgG.g, bgB.b);

            vec3 abyssBase = phAbyss * 1.65 + vec3(0.0020, 0.0055, 0.022);
            vec3 edgeFilmTint = mix(phViolet * 0.13, irid * 0.095, 0.55);
            vec3 abyssTint = mix(abyssBase, edgeFilmTint, fresnel * 0.56);
            vec3 paneCol = refractedBg * vec3(0.05, 0.08, 0.14) + abyssTint;

            vec3 strutCol = stAnisoBrushedMetal(Nw, viewDir, Tw, lightDir, vec3(0.048, 0.082, 0.148), irid, 0.14, 0.40, 0.42) * 0.82;
            vec3 bodyCol = mix(paneCol, strutCol, strutW * 0.76);
            float outA = stSaturate(mix(0.88 + 0.07 * fresnel, 0.96, strutW) * totalAlpha * depthVis);
            fragColor = vec4(stSanitize(bodyCol * outA), outA);
            return;
        }

        // ── Pass 1（HDR 自发光）：四阶动态范围纪律下的 4 层公制视差观测星窗 ──
        vec2 viewTan = vec2(dot(viewDir, Tw), dot(viewDir, Bw)) / max(ndv, 0.28);
        viewTan = clamp(viewTan, vec2(-2.2), vec2(2.2));

        // Layer 1（浅表层 0.16m）：天文星金 × 冰青克制星座连线星图 + 微细羽丝
        vec2 layer1Uv = texCoord0 + viewTan * 0.032;
        vec3 layer1Chart = stConstellationWindowGold(layer1Uv, featherSeed, StTime, fragDist, aaK, phase) * 0.58
            + phCyan * (strandTex * 0.09);

        // Layer 2（中深层 0.65m）：64³ Curl-3D 双采样体积深空星云 + 真实暗尘埃裂谷（严格锁死第 1 阶 0.14~0.54 高饱和区）
        vec3 nCoord = vec3(texCoord0.x * 1.85 - StTime * 0.22 + featherSeed * 3.1,
                           texCoord0.y * 1.45 + StTime * 0.09,
                           float(vWingIdx) * 0.19 + StTime * 0.055) + vec3(viewTan * 0.12, 0.0);
        vec4 n3 = texture(Noise3D, nCoord);
        vec4 n3b = texture(Noise3D, nCoord * 2.15 + vec3(0.37, -0.29, 0.51));
        float dustVoid = 1.0 - smoothstep(0.46, 0.80, n3b.b) * 0.72;
        float fil = stSafePow(1.0 - abs(n3.g * 2.0 - 1.0), 3.6);
        vec3 layer2Nebula = (
              phCyan   * (smoothstep(0.28, 0.82, n3.r) * 0.42)
            + phViolet * (smoothstep(0.30, 0.84, n3.a) * 0.48)
            + phRose   * (smoothstep(0.52, 0.90, n3b.r) * 0.24)
            + mix(phCyan, phRose, 0.28 + 0.25 * phase) * (fil * 0.36)
        ) * dustVoid;

        // Layer 3（极深宇宙 1.80m）：相变极夜深空星渊 + 4/8 芒呼吸宝石主星（针尖星芒穿透黑曜底幕！）
        vec3 deepRay = normalize(rayDir - Nw * 0.18);
        vec3 layer3Abyss = stCosmicAbyss3DPhase(deepRay, vec3(viewTan * 0.26, 0.14), StTime, angFoot, phase, Sampler2, 1.0, 0.88) * 0.82;
        vec3 heroStars = stWeaponHeroStars3D(deepRay, vec3(viewTan * 0.32, 0.18), StTime, angFoot, phase, Sampler2, 1.0) * 0.95;

        // Layer 4（边缘镀膜与助骨导流光）：克制 6 波长薄膜 + 翼尖星金微闪
        float edgeWave = 0.64 + 0.36 * sin(texCoord0.x * 16.0 - StTime * 4.5 + featherSeed * ST_TAU);
        float microSpark = stSafePow(sparkleTex, 3.6) * (0.42 + 0.58 * sin(StTime * 5.2 + texCoord0.x * 31.0 + featherSeed * 19.0));

        vec3 nebulaAndChart = stSoftKneeClamp(
            (layer1Chart + layer2Nebula + layer3Abyss) * paneW
            + irid * (fresnel * (0.36 + 0.22 * paneW) + strandTex * 0.10 * paneW),
            0.34
        );
        vec3 frameEmit = stSoftKneeClamp(
            mix(phCyan, phGold, tipBoost * 0.55) * (glowW * (0.42 + 0.45 * combatEnergy) * edgeWave)
            + mix(phGold, phWhite, 0.45) * (microSpark * 0.95),
            0.42
        );

        vec3 finalEmit = (nebulaAndChart + frameEmit + heroStars * paneW)
            * wingEnergy * 0.86 * energyScale * totalAlpha * depthVis * (1.0 + combatEnergy * 0.36);
        fragColor = vec4(stSanitize(finalEmit), 1.0);
        return;
    }

    // ══════════════════════════════════════════════════════════════════════════════════════
    // 部件 4：18 枚错层悬浮切面副星晶翎羽（高不透明极夜蓝紫羽片 + 收细羽轴 + 4/8 芒碎钻微星）
    // ══════════════════════════════════════════════════════════════════════════════════════
    if (vPartType == 4) {
        float plumeEnergy = max(vertexColor.g * 2.0, 0.38);
        float u = stSaturate(texCoord0.x); // 0=根部, 1=羽尖
        float v = stSaturate(texCoord0.y); // 0..1 羽宽（0.5=中心锋脊）
        float distFromAxis = abs(v - 0.5) * 2.0;

        float bladeWidth = sin(ST_PI * stSafePow(u, 0.68));
        float shapeMask = 1.0 - smoothstep(max(0.06, bladeWidth - 0.14), max(0.08, bladeWidth + 0.04), distFromAxis);
        if (shapeMask <= 0.005) {
            discard;
        }

        float filmNm = 410.0 + 160.0 * u + 75.0 * sin(u * 11.0 - StTime * 2.2 + featherSeed * ST_TAU);
        vec3 irid = stThinFilmIridescence6Band(ndv, filmNm, 1.50);
        // 羽轴宽度收细一半（0.14 -> 0.075），精致锐利不糊白
        float centerQuill = exp(-pow(distFromAxis / 0.075, 2.0)) * (1.0 - smoothstep(0.86, 1.0, u));
        float rimGlow = smoothstep(max(0.05, bladeWidth - 0.20), max(0.08, bladeWidth), distFromAxis) * shapeMask;
        float tipFlare = smoothstep(0.70, 0.98, u) * shapeMask;

        if (!hdrPass) {
            vec2 refractShift = Nv.xy * 0.010;
            vec3 bgCol = sampleProtectedBg(screenUv, refractShift, fragDist, hasRelief);
            vec3 vaneDarkCore = mix(phAbyss * 2.2 + vec3(0.008, 0.018, 0.068), phViolet * 0.22, smoothstep(0.18, 0.88, u));
            vec3 plumeBody = bgCol * vec3(0.06, 0.10, 0.18) + mix(vaneDarkCore, irid * 0.14, fresnel * 0.55 + rimGlow * 0.28);
            float outA = stSaturate((0.82 + 0.12 * centerQuill + 0.06 * fresnel) * shapeMask * totalAlpha * depthVis);
            fragColor = vec4(stSanitize(plumeBody * outA), outA);
            return;
        }

        float flow = 0.66 + 0.34 * sin(u * 14.0 - StTime * 5.0 + featherSeed * ST_TAU);
        vec3 vaneNebula = mix(phCyan, phViolet, smoothstep(0.10, 0.88, u)) * ((0.22 + 0.26 * (1.0 - distFromAxis)) * flow);
        vec3 miniStars = stWeaponHeroStars3D(rayDir, vec3(featherSeed * 0.5, u * 0.25, 0.0), StTime, angFoot, phase, Sampler2, 1.0) * (0.58 * shapeMask);
        vec3 quillCol = mix(phGold, phWhite, 0.65) * (centerQuill * (1.18 + 0.55 * combatEnergy))
            + vaneNebula * shapeMask
            + mix(phCyan, irid, 0.45) * ((rimGlow * 0.88 + tipFlare * 1.15) * flow)
            + irid * (fresnel * 0.34 * shapeMask);
        vec3 emit = (stSoftKneeClamp(quillCol, 0.38) + miniStars)
            * plumeEnergy * 0.78 * energyScale * shapeMask * totalAlpha * depthVis * (1.0 + combatEnergy * 0.38);
        fragColor = vec4(stSanitize(emit), 1.0);
        return;
    }

    // ══════════════════════════════════════════════════════════════════════════════════════
    // 部件 2：22 枚物理双面凸包蓝宝石棱镜星晶（深皇家蓝宝石/紫水晶折射 + 取消烧白 coreGlow）
    // ══════════════════════════════════════════════════════════════════════════════════════
    const float ior = 1.66; // 刚玉蓝宝石折射率
    const float invIor = 1.0 / ior; // 0.6024 -> 临界角 ~37.0°
    float crystalEnergy = max(vertexColor.a * 3.0, 0.40);
    bool isCenterCore = (vWingIdx == 7);
    bool isInnerOrb = (vWingIdx >= 8);

    vec3 bary = stSaturate3(vertexColor.rgb);
    vec3 edgePx = bary / baryFw;
    float minEdgePx = min(min(edgePx.x, edgePx.y), edgePx.z);
    // 收窄重心刀锋棱线，防止小晶体整面被宽白边刷白
    float crispEdge = 1.0 - smoothstep(0.26, 1.18, minEdgePx);

    float sinThetaI = sqrt(max(0.0, 1.0 - ndv * ndv));
    float tirFactor = smoothstep(invIor * 0.74, invIor * 1.06, sinThetaI);
    vec3 prismIrid = stThinFilmIridescence6Band(ndv, 470.0 + 150.0 * sin(StTime * 1.7 + featherSeed * ST_TAU), ior);

    // 深皇家蓝宝石 ↔ 深星海紫水晶体色（高相变切入星渊红宝紫晶）
    vec3 gemAbsorb = mix(vec3(0.008, 0.024, 0.155), vec3(0.072, 0.014, 0.175), smoothstep(0.25, 0.85, featherSeed));
    gemAbsorb = mix(gemAbsorb, vec3(0.145, 0.012, 0.095), phase * 0.85);

    if (!hdrPass) {
        if (subPassMode == 1) {
            // ── SubPass 1（GL_FRONT 剔除正面，仅画内壁背面）：深蓝宝石/紫水晶内腔吸收 + 适度内部 TIR 星海 ──
            vec3 internalRefl = reflect(rayDir, Nw);
            vec3 innerCosmos = stCosmicAbyss3DPhase(internalRefl, vec3(featherSeed, StTime * 0.04, 0.0), StTime, angFoot, phase, Sampler2, 1.0, 0.92);
            vec3 sapphireCore = gemAbsorb + innerCosmos * (0.36 + 0.56 * tirFactor) + prismIrid * (tirFactor * 0.24);
            float outA = stSaturate(0.92 * totalAlpha * depthVis);
            fragColor = vec4(stSanitize(sapphireCore * outA), outA);
            return;
        }

        // ── SubPass 2（GL_BACK 剔除背面，仅画外壁正面）：高饱和蓝宝石-紫水晶滤色柯西折射 + 锋利冷镜面反光 ──
        vec2 dispDir = Nv.xy * (0.032 * (1.0 - ndv * 0.34));
        vec3 bgR = sampleProtectedBg(screenUv, dispDir * 1.28, fragDist, hasRelief);
        vec3 bgG = sampleProtectedBg(screenUv, dispDir * 1.00, fragDist, hasRelief);
        vec3 bgB = sampleProtectedBg(screenUv, dispDir * 0.74, fragDist, hasRelief);
        vec3 crystalRefract = vec3(bgR.r, bgG.g, bgB.b);

        vec3 refractFilter = mix(vec3(0.08, 0.18, 0.44), vec3(0.16, 0.08, 0.42), smoothstep(0.25, 0.85, featherSeed));
        refractFilter = mix(refractFilter, vec3(0.38, 0.08, 0.24), phase * 0.82);

        vec3 halfV = normalize(lightDir + viewDir);
        float facetSpec = stSafePow(stSaturate(dot(Nw, halfV)), 96.0) * 0.92 + stSafePow(stSaturate(dot(Nw, halfV)), 22.0) * 0.18;
        vec3 sapphireGlass = crystalRefract * refractFilter * (0.42 + 0.32 * (1.0 - ndv))
            + gemAbsorb * (0.68 + 0.32 * ndv)
            + mix(phCyan, prismIrid, 0.52) * (facetSpec + fresnel * 0.44)
            + mix(phCyan, phGold, 0.28) * (crispEdge * 0.42);
        float outA = stSaturate((0.68 + 0.22 * fresnel + 0.14 * crispEdge) * totalAlpha * depthVis);
        fragColor = vec4(stSanitize(sapphireGlass * outA), outA);
        return;
    }

    // Pass 1（HDR 自发光）：剔除大面积烧白 coreGlow，仅留细锐棱线 + 6 波长 TIR 火彩 + 针尖反射主星
    vec3 reflDir = reflect(rayDir, Nw);
    vec3 tirStars = stWeaponHeroStars3D(reflDir, vec3(featherSeed * 0.4, 0.0, 0.0), StTime, angFoot, phase, Sampler2, 1.0) * (0.55 + 0.95 * tirFactor);
    float facetPulse = 0.78 + 0.22 * sin(StTime * 3.6 + float(vWingIdx) * 1.05 + featherSeed * ST_TAU);

    vec3 edgeCol = mix(phCyan, phWhite, 0.38) * (crispEdge * (1.28 + 0.68 * combatEnergy));
    vec3 tirFire = prismIrid * (tirFactor * 0.62 + fresnel * 0.36);
    vec3 innerAura = mix(phCyan, phViolet, 0.55) * (stSafePow(ndv, 3.2) * 0.18 * facetPulse);

    float centerScale = isCenterCore ? 0.58 : (isInnerOrb ? 0.68 : 0.82);
    vec3 crystalEmit = (
        stSoftKneeClamp((edgeCol + tirFire + innerAura) * crystalEnergy * centerScale * energyScale, 0.40)
        + tirStars * (0.45 * centerScale)
    ) * totalAlpha * depthVis;
    fragColor = vec4(stSanitize(crystalEmit), 1.0);
}
