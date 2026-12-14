#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_optics_cosmic.glsl>

// =================================================================================================
// 星穹引擎三阶段零重建复用网格刀光着色器（Step 3.6 极繁美学 3.0 · 兼供 Step 4 SE2 宇宙弦切月牙弧）
//   - Stage 0（ArcParams.x < 0.5 · st_warp_arc_body.json 预乘写入 body FBO）：
//       以 64³ Curl-3D 撕裂轮廓切开极深极夜宇宙断层暗核（随 BladePhase 在极夜靛黑 ↔ 超新星绯暗间相变），白昼对比度拉满；
//   - Stage 1（0.5 <= ArcParams.x < 1.5 · st_warp_arc.json 纯加法写入 hdrGeo）：
//       严格贯彻四阶线性 HDR 动态范围纪律：深邃相变星海切片 + 4/8 芒呼吸主星 + 软膝盖防重叠烧白 +
//       收窄高锐度外锋脊 + 冰青 64 格游标虚线与星金 12 宫大标节点；
//   - Stage 2（ArcParams.x >= 1.5 · st_warp_arc.json 纯加法写入 RGBA16F WarpMask）：
//       2×2 UV 偏导雅可比逆矩阵驱动双极激波 + B 通道加权真实距离前景防鬼影。
// =================================================================================================
uniform sampler2D Sampler0; // R32F 共享场景深度
uniform sampler2D Sampler1; // 256x1 RGBA16F 物理黑体 LUT
uniform sampler2D Sampler2; // 64x64 蓝噪声
uniform sampler2D Sampler3; // 3D 浮雕法阵 RGBA32F ReliefMeta
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ Curl-3D 体积噪声

uniform mat4 ProjMat;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams;  // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 ArcParams;     // x=stage(0=body暗核, 1=hdr星海锋刃, 2=warpMask), y=warpGain, z=energyScale, w=nearFadeDist
uniform vec4 BladePhase;    // x=phase(0..1), y=relicPulse, z=0, w=0

in vec4 vertexColor;
in vec2 texCoord0;
in vec3 vRelPos;
in float vViewDist;

out vec4 fragColor;

float linearSceneDepth(float d) {
    float ndc = d * 2.0 - 1.0;
    return ProjMat[3][2] / (ndc + ProjMat[2][2]);
}

void main() {
    // ── 严格在所有 discard/分支之前求取 2×2 UV 偏导雅可比与视线角足迹（零 GLSL UB） ──
    vec2 dU = vec2(dFdx(texCoord0.x), dFdy(texCoord0.x));
    vec2 dV = vec2(dFdx(texCoord0.y), dFdy(texCoord0.y));
    float detJ = dU.x * dV.y - dU.y * dV.x;

    vec3 rayDir = normalize(vRelPos);
    float angFoot = clamp(max(length(dFdx(rayDir)), length(dFdy(rayDir))), 0.0008, 0.055);

    float lifeFade = stSaturate(vertexColor.r);
    if (lifeFade <= 0.003) {
        discard;
    }

    // 近相机柔化防第一人称贴脸糊眼
    float nearFade = smoothstep(0.16, max(ArcParams.w, 0.26), vViewDist);
    if (nearFade <= 0.003) {
        discard;
    }

    // 像素级 R32F 场景深度软遮挡 + 3D 浮雕法阵前后穿孔遮挡
    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(screenUv * vec2(depthDim)), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    float sceneT = (sceneDepth >= 0.9999) ? 1.0e6 : linearSceneDepth(sceneDepth);
    float depthMask = stSaturate((sceneT - vViewDist) / 0.24) * nearFade;

    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = texture(Sampler3, rUv);
        if (rMeta.r < 5.0e5) {
            float fragDist = length(vRelPos);
            float behind = smoothstep(rMeta.r - 0.10, rMeta.r + 0.16, fragDist);
            depthMask *= mix(1.0, stSaturate(rMeta.g), behind);
        }
    }
    if (depthMask <= 0.004) {
        discard;
    }

    float u = stSaturate(texCoord0.x);
    float v = stSaturate(texCoord0.y);
    float phase = stSaturate(BladePhase.x);

    // 弧尾长羽化拖曳，弧首（u→1）极度凌厉直到 97.5% 仍保持破风尖锋
    float tailIn = smoothstep(0.0, 0.30, u);
    float headCut = 1.0 - smoothstep(0.972, 1.0, u);
    float arcEnv = tailIn * headCut;
    float headSurge = smoothstep(0.68, 0.96, u) * headCut;

    // 64³ Curl-3D 旋度撕裂纤维（三阶段统一轮廓，严丝合缝）
    vec4 nCurl = texture(Noise3D, vec3(u * 2.1 - StTime * 2.1, v * 1.9, StTime * 0.22));
    vec4 nFine = texture(Noise3D, vec3(u * 4.6 - StTime * 3.2, v * 3.8, -StTime * 0.18 + 0.41));
    float tearField = nCurl.r * 0.52 + nCurl.g * 0.26 + nFine.a * 0.22;

    // ── Stage 0（ArcParams.x < 0.5）：深空断层暗核本体层 → body FBO（预乘 ONE, 1-SRC_ALPHA） ──
    if (ArcParams.x < 0.5) {
        float darkBand = smoothstep(0.13, 0.44, v + (tearField - 0.45) * 0.24) * (1.0 - smoothstep(0.89, 0.985, v));
        float tearCut = smoothstep(0.15, 0.60, tearField + v * 0.45);
        float bodyWeight = smoothstep(0.25, 0.85, vertexColor.b);
        float outAlpha = stSaturate(darkBand * tearCut * arcEnv * lifeFade * depthMask * 0.92 * bodyWeight);
        if (outAlpha <= 0.004) {
            discard;
        }
        vec3 rimAbyss = mix(vec3(0.005, 0.018, 0.062), vec3(0.012, 0.034, 0.110), phase);
        vec3 deepSpace = mix(stPhaseAbyss(phase) * 1.15, rimAbyss, smoothstep(0.65, 0.92, v));
        fragColor = vec4(stSanitize(deepSpace * outAlpha), outAlpha);
        return;
    }

    // ── Stage 2（ArcParams.x >= 1.5）：复用同一 VBO → RGBA16F WarpMask（双极激波 + 加权真实深度） ──
    if (ArcParams.x >= 1.5) {
        float warpStrength = vertexColor.b * ArcParams.y * lifeFade * depthMask;
        if (warpStrength <= 0.002) {
            discard;
        }
        float bowZone = exp(-pow((v - 0.88) / 0.10, 2.0));
        float shearZone = smoothstep(0.06, 0.40, v) * (1.0 - smoothstep(0.86, 1.0, v));
        float waveTurb = 0.72 + 0.28 * sin(u * 22.0 - StTime * 16.0 + nCurl.a * 4.5);

        vec2 localFlow = vec2(1.0 * (0.65 + 0.45 * shearZone), (v - 0.56) * 0.48 + bowZone * 0.62 + (nFine.r - 0.5) * 0.24);
        vec2 adjFlow = vec2(dV.y * localFlow.x - dU.y * localFlow.y, -dV.x * localFlow.x + dU.x * localFlow.y);
        float detSign = (detJ >= 0.0) ? 1.0 : -1.0;
        vec2 screenDirRaw = adjFlow * detSign;
        float sLen2 = dot(screenDirRaw, screenDirRaw);
        float jacConf = smoothstep(1.0e-10, 1.0e-7, abs(detJ)) * step(1.0e-10, sLen2);
        vec2 screenDir = (sLen2 > 1.0e-10) ? (screenDirRaw * inversesqrt(sLen2)) : vec2(1.0, 0.0);

        float magPx = (shearZone * 0.62 + bowZone * 0.95) * (0.85 + 0.35 * headSurge) * arcEnv * waveTurb * warpStrength * jacConf * 26.0;
        float aspect = max(OutSize.x, 1.0) / max(OutSize.y, 1.0);
        vec2 refSize = vec2(1080.0 * aspect, 1080.0);
        vec2 uvDelta = screenDir * (magPx / refSize);
        float weight = stSaturate((shearZone * 0.72 + bowZone * 1.15) * arcEnv * warpStrength);

        float safeDist = clamp(vViewDist, 0.05, 220.0);
        fragColor = vec4(
            isnan(uvDelta.x) || isinf(uvDelta.x) ? 0.0 : clamp(uvDelta.x, -0.065, 0.065),
            isnan(uvDelta.y) || isinf(uvDelta.y) ? 0.0 : clamp(uvDelta.y, -0.065, 0.065),
            clamp(safeDist * weight, 0.0, 8000.0),
            weight
        );
        return;
    }

    // ── Stage 1（0.5 <= ArcParams.x < 1.5）：3D 相变星海切片 + 4/8 芒呼吸主星 + 收窄锋脊 + 星金游标 → hdrGeo ──
    float energy = (0.60 + 0.85 * vertexColor.g) * max(ArcParams.z, 0.1) * lifeFade * depthMask;

    // 1. 收窄高锐度破风主锋脊 + 相变次脊 + 极细外锋空气电离丝
    float outerCrest = exp(-pow((v - 0.924) / 0.022, 2.0));
    float innerCrest = exp(-pow((v - 0.760) / 0.058, 2.0));
    float hairEdge   = exp(-pow((v - 0.968) / 0.011, 2.0)) * (0.45 + 0.55 * headSurge);
    float coreBand   = smoothstep(0.12, 0.44, v) * (1.0 - smoothstep(0.88, 0.975, v));

    // 2. 尺度并置美学：64 格冰青游标虚线 + 12 宫天文星金节点
    float tickTrack = exp(-pow((v - 0.835) / 0.013, 2.0));
    float tickDash = smoothstep(0.70, 0.94, cos(u * 64.0 * ST_PI - StTime * 18.0));
    float majorNode = stSafePow(0.5 + 0.5 * cos(u * 12.0 * ST_PI - StTime * 9.0), 12.0) * exp(-pow((v - 0.835) / 0.026, 2.0));
    float vernierEnv = smoothstep(0.15, 0.40, u);

    // 3. 3D 无极点相变极夜星海切片 + 4/8 芒呼吸主星 + Curl-3D 切向星云丝（严格第 1 阶保色度）
    vec3 parallax3D = vec3(u * 0.55 - StTime * 0.32, v * 0.42, 0.0);
    vec3 cosmicCore = stCosmicAbyss3DPhase(rayDir, parallax3D, StTime, angFoot, phase, Sampler1, 1.0, 1.05);
    vec3 heroStars  = stWeaponHeroStars3D(rayDir, parallax3D * 0.65, StTime, angFoot, phase, Sampler1, 1.0);

    vec3 phCyan   = stPhaseNebulaCyan(phase);
    vec3 phViolet = stPhaseNebulaViolet(phase);
    vec3 phRose   = stPhaseNebulaRose(phase);
    vec3 phGold   = stPhaseAstroGold(phase);
    vec3 phWhite  = stPhaseStarWhite(phase);

    vec3 plasmaStream = mix(phCyan, mix(phViolet, phRose, 0.35), nCurl.a)
        * (stSafePow(1.0 - abs(nFine.r * 2.0 - 1.0), 3.4) * coreBand * 0.72);

    vec3 ridgeCol = phWhite * ((outerCrest * 2.15 + hairEdge * 1.55) * (1.0 + 0.45 * headSurge))
        + phCyan * (outerCrest * 1.45 + innerCrest * 1.15 + tickTrack * tickDash * 0.92 * vernierEnv)
        + phGold * (majorNode * 1.55 * vernierEnv)
        + phViolet * (innerCrest * 0.65 * (1.0 - u * 0.42));

    float tearMask = smoothstep(0.14, 0.72, tearField + v * 0.42);
    // 软膝盖保护星海切片与锋脊底光，连续多刀叠斩仍深邃瑰丽而不烧白
    vec3 sliceCol = stSoftKneeClamp((cosmicCore * 1.05 + plasmaStream) * (coreBand * tearMask), 0.36)
        + heroStars * (0.95 * coreBand * tearMask);

    // 4. 弧尾旋度撕裂碎星火花（冷青 ↔ 天文星金）
    float widthEnv = smoothstep(0.03, 0.28, v) * (1.0 - smoothstep(0.95, 1.0, v));
    float tailSpark = (1.0 - smoothstep(0.0, 0.54, u)) * stSafePow(nFine.a, 2.8) * widthEnv;
    vec3 sparkCol = mix(phCyan, phGold, nCurl.b) * (tailSpark * 1.65);

    vec3 finalHdr = (stSoftKneeClamp(ridgeCol, 0.26) + sliceCol + sparkCol) * arcEnv * energy;
    fragColor = vec4(stSanitize(finalHdr), 1.0);
}
