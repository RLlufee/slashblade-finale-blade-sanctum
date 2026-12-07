#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_optics_cosmic.glsl>

// =================================================================================================
// 立体体积星海光幕全分辨率双边升采样 × 像素级 3D 视差深空星海 Resolve 着色器（Step 3.8 震撼版 v2）
//   - 1.0x 全分辨率单点 texelFetch 零损耗短路；0.60x / 0.75x 执行 dFdx/dFdy 斜坡自适应 2×2 双边升采样；
//   - Mode 0 (Body): 极夜深靛宇宙吸光上限 0.96，白昼晴空与绿草背景前也能撕开深不见底的午夜星渊窗；
//   - Mode 1 (HDR):
//       1) 主体四色星云云团经保色相软膝盖（k=0.22）鲜亮绽放（皇家蓝/电紫/玫瑰品红/切伦科夫冰青）；
//       2) 在 100% 原生全分辨率下往光幕深空窗内部（受 sumTau 严密裁剪、0 外溢）直接投影 3 层 3D 球面视差繁星：
//          远景密星尘（scale=34）+ 中景 4 芒亮星（scale=17）+ 前景 4/8 芒呼吸钻石主星（stWeaponHeroStars3D），
//          像素级刀锋锐利、彻底告别降分辨率双边滤波糊星！
//       3) 稀疏高能针尖（星团核/织梭前锋/烧蚀星金燃边/顶级主星）保宝石色度直达 5~12 HDR 激发 Bloom & 变形星芒！
// =================================================================================================
uniform sampler2D Sampler0; // StellarisVeilTarget Attachment 0: (emit.rgb, sumTau)
uniform sampler2D Sampler1; // StellarisVeilTarget Attachment 1: (sum(tNear*w), sum(w), sum(phase*w), highEnergySpike)
uniform sampler2D Sampler2; // 全分辨率 R32F 共享场景深度
uniform sampler2D Sampler3; // 256x1 RGBA16F 普朗克黑体 LUT

uniform mat4 InvProj;
uniform mat4 InvView;
uniform float StTime;
uniform vec2 OutSize;
uniform vec2 VeilActiveSize;
uniform vec2 VeilUvMax;
uniform vec4 CameraFrac;    // xyz = 相机世界坐标 mod 64（供全分辨率 3D 视差星海产生真实行走视差）
uniform vec4 ResolveParams; // x=mode(0=body吸光, 1=hdr发光), y=strength(0..1), z=0, w=0

in vec2 texCoord;

out vec4 fragColor;

float decodeWeightedDepth(vec4 meta) {
    if (meta.g <= 1.0e-4) {
        return 1.0e6;
    }
    return clamp(meta.r / meta.g, 0.05, 512.0);
}

void sampleVeilBilateral(vec2 uv, float fullSceneT, float depthSlope, out vec4 outEmitTau, out vec4 outMeta) {
    vec2 safeActive = max(VeilActiveSize, vec2(2.0));
    vec2 safeUvMax = clamp(VeilUvMax, vec2(0.05), vec2(1.0));
    float pixelScale = max(OutSize.x / safeActive.x, OutSize.y / safeActive.y);
    float tolerance = max(0.35, max(fullSceneT * 0.008, min(depthSlope * pixelScale * 2.2, fullSceneT * 0.045)));

    // 1:1 满分辨率（ULTIMATE 1.0x）直接 texelFetch 短路
    if (abs(safeActive.x - OutSize.x) < 1.5 && abs(safeActive.y - OutSize.y) < 1.5) {
        ivec2 dim = textureSize(Sampler0, 0);
        ivec2 p = clamp(ivec2(stSaturate2(uv) * safeActive), ivec2(0), dim - ivec2(1));
        vec4 m = stSanitize4(texelFetch(Sampler1, p, 0));
        float vt = decodeWeightedDepth(m);
        if (m.g <= 1.0e-4 || (vt < 5.0e5 && (vt - fullSceneT) > tolerance * 2.0)) {
            outEmitTau = vec4(0.0);
            outMeta = vec4(0.0);
            return;
        }
        outEmitTau = max(stSanitize4(texelFetch(Sampler0, p, 0)), vec4(0.0));
        outMeta = max(m, vec4(0.0));
        return;
    }

    vec2 invTex = safeUvMax / safeActive;
    vec2 minUv = invTex * 0.5;
    vec2 maxUv = max(minUv, safeUvMax - invTex * 0.5);

    vec2 fCoord = stSaturate2(uv) * safeActive - 0.5;
    vec2 base = floor(fCoord);
    vec2 f = stSaturate2(fCoord - base);

    vec2 uv00 = clamp((base + vec2(0.5, 0.5)) * invTex, minUv, maxUv);
    vec2 uv10 = clamp((base + vec2(1.5, 0.5)) * invTex, minUv, maxUv);
    vec2 uv01 = clamp((base + vec2(0.5, 1.5)) * invTex, minUv, maxUv);
    vec2 uv11 = clamp((base + vec2(1.5, 1.5)) * invTex, minUv, maxUv);

    vec4 m00 = max(stSanitize4(texture(Sampler1, uv00)), vec4(0.0));
    vec4 m10 = max(stSanitize4(texture(Sampler1, uv10)), vec4(0.0));
    vec4 m01 = max(stSanitize4(texture(Sampler1, uv01)), vec4(0.0));
    vec4 m11 = max(stSanitize4(texture(Sampler1, uv11)), vec4(0.0));

    float t00 = decodeWeightedDepth(m00);
    float t10 = decodeWeightedDepth(m10);
    float t01 = decodeWeightedDepth(m01);
    float t11 = decodeWeightedDepth(m11);

    float d00 = t00 - fullSceneT;
    float d10 = t10 - fullSceneT;
    float d01 = t01 - fullSceneT;
    float d11 = t11 - fullSceneT;

    float v00 = (m00.g <= 1.0e-4) ? 1.0 : ((d00 > tolerance * 2.0) ? 0.0 : exp(-max(d00, 0.0) / tolerance));
    float v10 = (m10.g <= 1.0e-4) ? 1.0 : ((d10 > tolerance * 2.0) ? 0.0 : exp(-max(d10, 0.0) / tolerance));
    float v01 = (m01.g <= 1.0e-4) ? 1.0 : ((d01 > tolerance * 2.0) ? 0.0 : exp(-max(d01, 0.0) / tolerance));
    float v11 = (m11.g <= 1.0e-4) ? 1.0 : ((d11 > tolerance * 2.0) ? 0.0 : exp(-max(d11, 0.0) / tolerance));

    float w00 = (1.0 - f.x) * (1.0 - f.y) * v00;
    float w10 = f.x * (1.0 - f.y) * v10;
    float w01 = (1.0 - f.x) * f.y * v01;
    float w11 = f.x * f.y * v11;
    float wSum = w00 + w10 + w01 + w11;

    if (wSum < 1.0e-4) {
        outEmitTau = vec4(0.0);
        outMeta = vec4(0.0);
        return;
    }

    vec4 e00 = max(stSanitize4(texture(Sampler0, uv00)), vec4(0.0));
    vec4 e10 = max(stSanitize4(texture(Sampler0, uv10)), vec4(0.0));
    vec4 e01 = max(stSanitize4(texture(Sampler0, uv01)), vec4(0.0));
    vec4 e11 = max(stSanitize4(texture(Sampler0, uv11)), vec4(0.0));

    float invW = 1.0 / wSum;
    float edgeSoft = smoothstep(0.04, 0.30, wSum);
    outEmitTau = ((e00 * w00 + e10 * w10 + e01 * w01 + e11 * w11) * invW) * edgeSoft;
    outMeta = ((m00 * w00 + m10 * w10 + m01 * w01 + m11 * w11) * invW) * edgeSoft;
}

void main() {
    vec2 suv = clamp(texCoord, vec2(0.0005), vec2(0.9995));
    float fullDepth = texture(Sampler2, suv).r;
    float fullSceneT = stSceneDistance(fullDepth, suv, InvProj);
    // 严格置于一致控制流，在所有 discard 与分支前计算屏幕导数（100% 零 GLSL UB）
    float depthSlope = abs(dFdx(fullSceneT)) + abs(dFdy(fullSceneT));
    vec3 rayDir = stViewRay(suv, InvProj, InvView);
    float angFoot = clamp(max(length(dFdx(rayDir)), length(dFdy(rayDir))), 0.0004, 0.040);

    float strength = stSaturate(ResolveParams.y);
    if (strength <= 0.002) {
        discard;
    }

    vec4 emitTau;
    vec4 meta;
    sampleVeilBilateral(suv, fullSceneT, depthSlope, emitTau, meta);
    float sumTau = emitTau.a;
    vec3 rawEmit = emitTau.rgb;
    float rawSpike = max(meta.a, 0.0);
    if (sumTau <= 1.0e-4 && max(rawEmit.r, max(rawEmit.g, rawEmit.b)) <= 1.0e-4 && rawSpike <= 1.0e-4) {
        discard;
    }

    float avgPhase = (meta.g > 1.0e-4) ? stSaturate(meta.b / meta.g) : 0.0;

    if (ResolveParams.x < 0.5) {
        // Mode 0 → body FBO（预乘 ONE, 1-SRC_ALPHA）：
        // 真·极夜深靛宇宙吸收窗（上限 0.96）：白昼绿草与蓝天背景前亦压出深邃宇宙裂隙，绝不发灰！
        float absorb = clamp((1.0 - exp(-sumTau * 1.42)) * 0.96 * strength, 0.0, 0.96);
        if (absorb <= 0.003) {
            discard;
        }
        float deepDustCore = smoothstep(1.40, 3.60, sumTau);
        vec3 deepCosmicIndigo = mix(vec3(0.0018, 0.0042, 0.026), vec3(0.016, 0.0022, 0.022), avgPhase);
        vec3 abyssCol = mix(deepCosmicIndigo, stPhaseAbyss(avgPhase) * 0.35, deepDustCore);
        fragColor = vec4(stSanitize(abyssCol * absorb), absorb);
        return;
    }

    // Mode 1 → hdrGeo FBO（加法 ONE, ONE · 100% 原生全分辨率）：
    // 1) 主体四色星云云团：温和软膝盖（k=0.22）保鲜亮与饱满皇家蓝/电紫/玫瑰品红/冰青色相
    vec3 clampedCloud = stSoftKneeClamp(rawEmit, 0.22);

    // 2) 100% 原生全分辨率 3 层 3D 球面视差深空星海（严格裁剪在光幕深空窗 sumTau 内，像素级锐利零模糊！）
    float starWindow = smoothstep(0.22, 1.30, sumTau);
    vec3 fullResStars = vec3(0.0);
    float starPinSpike = 0.0;
    if (starWindow > 0.01) {
        float veilT = decodeWeightedDepth(meta);
        // 缓慢宇宙天球进动 + 真实相机移动视差，绕行与穿入拱桥时繁星如置身深空般立体游动
        float rotA = StTime * 0.022;
        float ca = cos(rotA);
        float sa = sin(rotA);
        vec3 dRot = vec3(rayDir.x * ca - rayDir.z * sa, rayDir.y, rayDir.x * sa + rayDir.z * ca);
        vec3 parallax3D = CameraFrac.xyz * 0.028 + vec3(clamp(veilT, 0.5, 48.0) * 0.009, 0.0, -StTime * 0.014);

        vec3 dFar = normalize(dRot + parallax3D * 0.08);
        vec3 dMid = normalize(dRot + parallax3D * 0.20);

        // 远景细密银河星尘 + 中景带微型 4 芒衍射的璀璨恒星群 + 前景 4/8 芒呼吸钻石主星
        vec3 starsFar  = stStarLayer3DConserved(dFar, 34.0, StTime, angFoot, 0.42, 0.95, false, Sampler3, 1.0);
        vec3 starsMid  = stStarLayer3DConserved(dMid, 17.5, StTime, angFoot, 0.30, 1.48, true,  Sampler3, 1.0);
        vec3 starsHero = stWeaponHeroStars3D(dRot, parallax3D, StTime, angFoot, avgPhase, Sampler3, 1.0);

        // 在极厚暗尘带内适度保留前景主星穿透、部分遮挡远景微星，造出真实的星海前后层次纵深
        float dustVeil = 1.0 - smoothstep(2.40, 4.40, sumTau) * 0.55;
        fullResStars = (starsFar * 0.72 * dustVeil + starsMid * 0.95 * (0.55 + 0.45 * dustVeil) + starsHero * 1.18) * starWindow;
        float heroPeak = max(starsHero.r, max(starsHero.g, starsHero.b));
        starPinSpike = max(heroPeak - 0.65, 0.0) * 2.20 * starWindow;
    }

    // 3) P1 稀疏高能通道：保宝石色度（仅 20% 混白），驱动 6 级 Bloom 与电影变形水平星芒
    float rawPeak = max(rawEmit.r, max(rawEmit.g, rawEmit.b));
    vec3 emitHue = (rawPeak > 0.04)
        ? (rawEmit / rawPeak)
        : mix(stPhaseNebulaCyan(avgPhase), stPhaseNebulaViolet(avgPhase), 0.45);
    vec3 spikeTint = mix(emitHue, stPhaseStarWhite(avgPhase), 0.20);
    vec3 highEnergy = stSoftKneeClamp(spikeTint * ((rawSpike + starPinSpike) * 1.55), 0.048);

    vec3 finalHdr = (clampedCloud + fullResStars + highEnergy) * strength;
    if (max(finalHdr.r, max(finalHdr.g, finalHdr.b)) <= 1.0e-4) {
        discard;
    }
    fragColor = vec4(max(stSanitize(finalHdr), vec3(0.0)), 1.0);
}
