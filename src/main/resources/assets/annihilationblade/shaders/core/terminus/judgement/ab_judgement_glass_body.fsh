#version 150
#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SE 5「幻影审判·千刃星流」真 3D 黑曜蓝宝折射碎镜穹片 & 崩落碎晶（Body Pass · T4.2b）
// 彻底根除白昼草地上「浮空绿纸板」与「地平线红黄绿彩虹条」问题：
//   1. 对实景折射做强去绿与深渊冷靛压暗镀膜，仅保留干净锐利的空间错位剪影；
//   2. 融合 54%~72% 极夜深渊星海视差 + 冷穹顶天光镜面反射 + 双脊宝石折面 + 冷虹薄膜干涉；
//   3. 1 条主折裂 + 1 条分叉解析发丝微裂纹 + 炫目棱镜倒角锋边；
//   4. 溶解场改用平滑低频 Noise3D.b（pLow）与外缘权重，呈现晶莹升华而非碎噪点脏洞。
// =================================================================================================
uniform sampler2D Sampler0; // 线性 HDR 当前场景图（sceneA，零自采样）
uniform sampler2D Sampler1; // R32F 纯净场景深度
uniform sampler2D Sampler2; // 3x2 WorldCapture 立方图集（可选）
uniform sampler3D Noise3D;  // GL_TEXTURE12

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec4 CaptureMeta;   // x=hasCubeAtlas, y=faceSize, z=hasNoise3D, w=reserved

in vec4 vColor;     // r=shatterStrength, g=fallProgress, b=blueprintMix, a=alpha
in vec2 vUv;        // 局部折面坐标 [-1, 1]
in vec3 vWorldRel;
in vec3 vWorldNorm;
in vec3 vViewNorm;
in float vViewDist;
in float vSeed;
in float vExtra;    // dissolve (0..1)
in float vAuxA;     // edgeDist (0=棱, 1=心)
in float vAuxB;     // litEdgeWeight (0..1)
flat in int vPartId;

out vec4 outColor;

vec2 safeFacetRefractUv(vec2 baseUv, vec2 offset, float effectT, out float borderBlend) {
    vec2 rawTarget = baseUv + offset;
    vec2 clamped = clamp(rawTarget, vec2(0.004), vec2(0.996));
    vec2 over = abs(rawTarget - clamped);
    borderBlend = clamp(max(over.x, over.y) * 24.0, 0.0, 1.0);

    float dSample = textureLod(Sampler1, clamped, 0.0).r;
    if (dSample < 0.9999) {
        float tSample = stSceneDistance(dSample, clamped, InvProj);
        if (tSample + 0.14 < effectT) {
            return baseUv;
        }
    }
    return clamped;
}

float segDist2D(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-5), 0.0, 1.0);
    return length(pa - ba * h);
}

vec3 evalColdSkyRefl(vec3 reflDir) {
    float ry = reflDir.y;
    vec3 deepGround = vec3(0.003, 0.008, 0.032);
    vec3 horizonBlue = vec3(0.035, 0.155, 0.480);
    vec3 upperCyanSky = vec3(0.085, 0.360, 0.680);
    float upMask = smoothstep(-0.25, 0.55, ry);
    float horizonBand = exp(-pow((ry - 0.04) / 0.18, 2.0));
    vec3 skyCol = mix(deepGround, upperCyanSky, upMask) + horizonBlue * (horizonBand * 0.62);
    float sheen = smoothstep(0.42, 0.92, ry);
    skyCol += vec3(0.28, 0.78, 1.0) * (sheen * 0.28);
    return max(stSanitize(skyCol), vec3(0.0));
}

vec3 evalFacetNormal(vec3 baseN, vec2 uv, float seed, out float ridge) {
    vec3 T, B;
    stSafeOrthoBasis(baseN, T, B);
    float a1 = seed * ST_TAU * 1.37 + 0.48;
    vec2 d1v = vec2(cos(a1), sin(a1));
    float d1 = dot(uv, d1v) - 0.06;
    float s1 = smoothstep(-0.025, 0.025, d1) * 2.0 - 1.0;

    float a2 = a1 + 1.12;
    vec2 d2v = vec2(cos(a2), sin(a2));
    float d2 = dot(uv, d2v) + 0.16;
    float s2 = smoothstep(-0.025, 0.025, d2) * 2.0 - 1.0;

    vec2 tilt = d1v * (s1 * 0.26) + d2v * (s2 * 0.18) + uv * 0.06;
    ridge = stSaturate(max(exp(-pow(d1 / 0.014, 2.0)), exp(-pow(d2 / 0.016, 2.0)) * 0.65));
    return normalize(baseN + T * tilt.x + B * tilt.y);
}

vec3 evalColdThinFilm(float ndv, float seed) {
    float opd = 3.2 * (1.0 - clamp(ndv, 0.0, 1.0)) + seed * 3.14;
    float p1 = 0.5 + 0.5 * cos(opd * 3.4);
    float p2 = 0.5 + 0.5 * cos(opd * 3.4 + 2.094);
    float p3 = 0.5 + 0.5 * cos(opd * 3.4 + 4.188);
    return vec3(0.08, 0.18, 0.65) * (0.28 * p1)
         + vec3(0.28, 0.08, 0.85) * (0.48 * p2)
         + vec3(0.08, 0.82, 1.00) * (0.62 * p3)
         + vec3(0.85, 0.09, 0.72) * (0.36 * p1 * (1.0 - p3));
}

void main() {
    float dEdge = max(fwidth(vAuxA), 0.0025);
    float dUv = max(length(fwidth(vUv)), 0.003);
    vec2 safeSize = max(OutSize, vec2(1.0));
    vec2 screenUv = clamp(gl_FragCoord.xy / safeSize, vec2(0.0005), vec2(0.9995));
    float rawDepth = textureLod(Sampler1, screenUv, 0.0).r;

    vec3 nP = vec3(vUv * 1.15 + vec2(vSeed * 5.3, vSeed * 3.1), vSeed * 7.9 + AbTime * 0.03);
    vec4 sA = textureLod(Noise3D, nP, 0.0);

    float alphaIn = clamp(vColor.a, 0.0, 1.0);
    if (alphaIn <= 0.005) {
        discard;
    }

    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.08) {
        discard;
    }

    // 7.5t 后下坠碎晶：平滑低频外缘升华（告别碎噪点脏洞）
    float dissolve = clamp(vExtra, 0.0, 1.0);
    float burnFront = 0.0;
    if (dissolve > 0.004) {
        float field = vAuxA * 0.65 + sA.b * 0.35;
        float diff = field - dissolve * 1.08;
        if (diff < 0.0) {
            discard;
        }
        burnFront = 1.0 - smoothstep(0.0, 0.14, diff);
    }

    float shatterStr = clamp(vColor.r, 0.0, 1.0);
    float fallProg = clamp(vColor.g, 0.0, 1.0);
    float bp = clamp(vColor.b, 0.0, 1.0);
    float isLayer2 = (vPartId == 1) ? 1.0 : 0.0;
    float isFalling = (vPartId == 2) ? 1.0 : 0.0;

    vec3 baseN = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float facetRidge;
    vec3 N = evalFacetNormal(baseN, vUv, vSeed, facetRidge);
    vec3 vN = normalize(vViewNorm + vec3(0.0, 0.0, 1.0e-6));
    vec3 V = normalize(-vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    float ndv = abs(dot(N, V));
    float fresnel = stSafePow(1.0 - ndv, 2.4);

    // 克制精准的逐片仿射错位（上限 0.052，防止跨地平线扯出丑陋条纹）
    float h1 = fract(vSeed * 7.31 + 0.17);
    float h2 = fract(vSeed * 13.73 + 0.41);
    float h3 = fract(vSeed * 23.19 + 0.63);
    float facetScale = 1.0 + (0.04 + 0.065 * h1 + 0.035 * isLayer2) * (0.45 + 0.55 * shatterStr);
    float rotAng = (h2 - 0.5) * (0.06 + 0.11 * fallProg);
    vec2 centered = screenUv - vec2(0.5);
    vec2 scaledRot = (stRot2(rotAng) * centered) / facetScale;
    vec2 normalShift = vN.xy * (0.016 + 0.018 * isLayer2 + 0.022 * fallProg);
    vec2 seedShift = (vec2(h1, h3) - 0.5) * (0.024 + 0.028 * fallProg);
    vec2 deltaUv = (scaledRot - centered) + normalShift + seedShift;
    float dLen = length(deltaUv);
    if (dLen > 0.052) {
        deltaUv *= 0.052 / dLen;
    }

    // 紧致宝石级微色散 + 强去绿冷靛蓝宝镀膜（绝不把亮绿草地印成绿纸板！）
    float chroma = clamp(0.014 + 0.032 * (1.0 - ndv) + 0.018 * isLayer2, 0.0, 0.052);
    float bR, bG, bB;
    vec2 uvG = safeFacetRefractUv(screenUv, deltaUv, vViewDist, bG);
    vec2 uvR = safeFacetRefractUv(screenUv, deltaUv * (1.0 + chroma), vViewDist, bR);
    vec2 uvB = safeFacetRefractUv(screenUv, deltaUv * (1.0 - chroma), vViewDist, bB);
    float borderOut = clamp(max(bG, max(bR, bB)), 0.0, 1.0);

    vec3 rawRefr = vec3(
        max(stSanitize(textureLod(Sampler0, uvR, 0.0).rgb).r, 0.0),
        max(stSanitize(textureLod(Sampler0, uvG, 0.0).rgb).g, 0.0),
        max(stSanitize(textureLod(Sampler0, uvB, 0.0).rgb).b, 0.0)
    );
    float rLuma = stLuma(rawRefr);
    // 强力压制草绿与暖杂色，只保留优雅深邃的冷靛错位剪影明暗
    vec3 cooledRefr = mix(vec3(rLuma) * vec3(0.09, 0.22, 0.62), rawRefr * vec3(0.18, 0.26, 0.72), 0.24) * 0.62;

    // 极夜深渊星海视差 + 压深冷穹顶镜面反射（+ 可选 WorldCapture 冷靛化反射，避免在黑夜中像浅蓝贴纸）
    vec3 rd = reflect(-V, N);
    vec3 abyssCol = abEvalAbyssRiftParallax(rd, vUv * 1.4, vSeed, 0.35, AbTime, Noise3D, CaptureMeta.z);
    vec3 skyRefl = evalColdSkyRefl(rd) * 0.48;
    if (CaptureMeta.x > 0.5) {
        vec3 cubeRaw = max(stSanitize(abSampleWorldCubeAtlas(Sampler2, rd, CaptureMeta.y).rgb), vec3(0.0));
        float cLuma = stLuma(cubeRaw);
        vec3 cubeCool = vec3(cLuma) * vec3(0.12, 0.28, 0.68);
        skyRefl = mix(skyRefl, cubeCool, 0.38);
    }
    vec3 mirrorCol = mix(abyssCol * 0.78, skyRefl, 0.30 + 0.28 * fresnel);

    // 52%~70% 深黑曜星海镜面 + 30%~48% 强错位冷靛折射（真切看出世界在碎镜中错位！）
    float mirrorMix = clamp(0.50 + 0.22 * fresnel + borderOut * 0.26, 0.48, 0.90);
    vec3 glassSample = mix(cooledRefr, mirrorCol, mirrorMix);

    vec3 cAbyss = abPhaseAbyss(0.22);
    vec3 cCyan = abPhaseCyan(0.22);
    vec3 cSilver = abPhaseSilver(0.22);
    vec3 cIndigo = abPhaseElectricIndigo(0.22);
    vec3 cMag = abPhaseMagenta(0.22);
    vec3 cWhite = abPhaseIceWhite(0.22);

    // 抛光水晶对角斜反光带 + 克制冷虹薄膜干涉（保持深黑曜高级质感，不泛白发浅）
    float sheenCoord = (vUv.x * 0.72 + vUv.y * 0.69) - (0.38 * sin(vSeed * 9.2 + AbTime * 1.8 + fallProg * 3.8));
    float sheen = exp(-pow(sheenCoord / 0.14, 2.0)) * (0.12 + 0.20 * (1.0 - ndv));
    vec3 thinFilm = evalColdThinFilm(ndv, vSeed) * (0.14 + 0.28 * fresnel);

    // 光学级解析分叉微裂纹（1 条主折裂 + 1 条短分叉）
    vec2 cStart = vec2(cos(vSeed * 6.2831), sin(vSeed * 6.2831)) * 0.84;
    vec2 cMid = (vec2(h2, h3) - 0.5) * 0.50;
    vec2 cEnd = -cStart * (0.30 + 0.36 * h1);
    vec2 cFork = cMid + vec2(cEnd.y - cMid.y, -(cEnd.x - cMid.x)) * (h3 > 0.5 ? 0.55 : -0.55);
    float cd = min(min(segDist2D(vUv, cStart, cMid), segDist2D(vUv, cMid, cEnd)), segDist2D(vUv, cMid, cFork));
    float microCrack = (1.0 - smoothstep(0.0, max(0.010, dUv * 1.2), cd)) * 0.68;

    // 锐利黑曜倒角 + 炫目棱镜发光锋边（迎光主棱最亮，背光棱带微妙蓝宝微光）
    float edgeDist = clamp(vAuxA, 0.0, 1.0);
    float aa = max(dEdge * 1.25, 0.008);
    float bevelW = clamp(aa * 2.2, 0.028, 0.105);
    float darkBevel = 1.0 - smoothstep(bevelW * 0.25, bevelW * 1.35, edgeDist);
    float razorRim = 1.0 - smoothstep(0.0, aa * 1.15, edgeDist);
    float litW = clamp(vAuxB, 0.0, 1.0);
    vec3 rimTint = mix(cIndigo, cCyan, 0.45 + 0.55 * h1);

    vec3 bodyCol = mix(glassSample, cAbyss * 0.35, darkBevel * 0.86);
    bodyCol += thinFilm;
    bodyCol += mix(cSilver, cCyan, 0.55) * (sheen + facetRidge * 0.32);
    bodyCol += mix(cCyan, cWhite, 0.55) * (microCrack * 0.88 + fresnel * 0.32);
    bodyCol += mix(rimTint, cWhite, 0.52 * litW) * (razorRim * (0.28 + 1.35 * litW));
    bodyCol += cMag * (razorRim * litW * (0.28 + 0.65 * burnFront) + facetRidge * 0.18 * h3);
    bodyCol += mix(cCyan, cWhite, 0.58) * (burnFront * 1.55);

    if (bp > 0.004) {
        float wire = stSaturate(razorRim * 0.96 + microCrack * 0.78 + facetRidge * 0.45 + burnFront);
        float hatchCoord = (vUv.x + vUv.y) * 5.0;
        float hatch = (1.0 - smoothstep(0.0, max(0.04, dUv * 6.5), abs(fract(hatchCoord) - 0.5) * 2.0)) * 0.06;
        vec3 bpCol = abConvertToBlueprintCad(wire, hatch, 0.0);
        bodyCol = mix(bodyCol, bpCol, bp);
    }

    float paneAlpha = mix(0.86, 0.96, darkBevel) * alphaIn;
    if (bp > 0.004) {
        float bpA = clamp(0.45 + razorRim * 0.52 + burnFront * 0.50, 0.0, 0.96) * alphaIn;
        paneAlpha = mix(paneAlpha, bpA, bp);
    }
    outColor = vec4(stSanitize(bodyCol * paneAlpha), clamp(paneAlpha, 0.0, 0.98));
}
