#version 150
#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SE 4「归墟回响」极夜黑曜多面空间晶盾 × 真实撞击玻璃裂纹 × 薄膜干涉（Body Pass · T4.1c）
//   - 告别扁平蓝白六芒徽章与同心圆白雾靶心！
//   - 对标神明环 ab_mirror_halo_body 工艺：解析式宝石多面折脊 + 冷穹顶天光镜面反射 +
//     70%+ 极夜黑曜暗腔 + 真实受击点放射折弯分叉玻璃裂纹 + 单侧迎光薄膜干涉锋刃。
// =================================================================================================
uniform sampler2D Sampler0; // WorldCaptureTex (3x2 图集)
uniform sampler2D Sampler1; // SceneDepthTex (R32F)
uniform sampler3D Noise3D;  // GL_TEXTURE12

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec4 CaptureMeta; // x=hasWorldCapture, y=faceSize, z=hasNoise3D, w=reserved

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in vec3 vViewNorm;
in float vViewDist;
in vec3 vMeta;
flat in int vPartId;
flat in float vExtraPhase;

out vec4 outColor;

// 物理冷穹顶天光-地平线镜面反射（赋予黑曜晶盾真实上亮下暗切面层次）
vec3 evalColdSkyRefl(vec3 reflDir, float phase) {
    float ry = reflDir.y;
    vec3 deepGround = abPhaseAbyss(phase) * 0.75;
    vec3 horizonBlue = mix(vec3(0.020, 0.105, 0.320), vec3(0.045, 0.095, 0.420), phase);
    vec3 upperCyanSky = mix(vec3(0.070, 0.280, 0.480), vec3(0.120, 0.300, 0.580), phase);
    float upMask = smoothstep(-0.22, 0.55, ry);
    float horizonBand = exp(-pow((ry - 0.04) / 0.16, 2.0));
    vec3 skyCol = mix(deepGround, upperCyanSky, upMask) + horizonBlue * (horizonBand * 0.48);
    float sheen = smoothstep(0.45, 0.94, ry);
    skyCol += mix(abPhaseCyan(phase), abPhaseSilver(phase), 0.55) * (sheen * 0.16);
    return max(stSanitize(skyCol), vec3(0.0));
}

// 解析式宝石大折面法线（2 条错角晶脊，无网格辐射伪影）
vec3 evalMirrorFacetNormal(vec3 baseN, vec2 uv, float seed, out float outRidge) {
    vec3 T, B;
    stSafeOrthoBasis(baseN, T, B);
    float ang1 = seed * ST_TAU * 1.37 + 0.52;
    vec2 a1 = vec2(cos(ang1), sin(ang1));
    float d1 = dot(uv, a1) - 0.08;
    float side1 = smoothstep(-0.025, 0.025, d1) * 2.0 - 1.0;

    float ang2 = ang1 + 1.08;
    vec2 a2 = vec2(cos(ang2), sin(ang2));
    float d2 = dot(uv, a2) + 0.18;
    float side2 = smoothstep(-0.025, 0.025, d2) * 2.0 - 1.0;

    vec2 tilt = a1 * (side1 * 0.24) + a2 * (side2 * 0.16) + uv * 0.08;
    vec3 fN = normalize(baseN + T * tilt.x + B * tilt.y);
    float r1 = exp(-pow(d1 / 0.011, 2.0));
    float r2 = exp(-pow(d2 / 0.013, 2.0)) * 0.65;
    outRidge = stSaturate(max(r1, r2));
    return fN;
}

// 真实受击撞击点放射分叉玻璃裂纹（主折弯裂纹 + 3 条分支细裂纹，彻底取代圆靶心！）
float evalImpactGlassCracks(vec2 uv, float seed, float crackGrow) {
    vec2 imp = vec2(cos(seed * 9.1), sin(seed * 7.3)) * 0.14;
    vec2 rel = uv - imp;
    float accum = 0.0;
    for (int k = 0; k < 4; k++) {
        float fk = float(k);
        float ang = seed * ST_TAU + fk * 1.57079 + sin(fk * 3.7 + seed * 11.0) * 0.34;
        vec2 fwd = vec2(cos(ang), sin(ang));
        vec2 lat = vec2(-fwd.y, fwd.x);
        float along = dot(rel, fwd);
        float perp = dot(rel, lat);
        float bendAt = 0.24 + 0.14 * fract(seed * 5.3 + fk * 0.41);
        float bendSlope = (mod(fk, 2.0) < 0.5 ? 0.34 : -0.30);
        float mainAxis = max(0.0, along - bendAt) * bendSlope;
        float mainDist = abs(perp - mainAxis);
        float maxLen = (0.52 + 0.34 * fract(seed * 3.1 + fk * 0.67)) * crackGrow;
        float width = mix(0.0085, 0.0022, clamp(along / max(maxLen, 0.05), 0.0, 1.0));
        float mask = smoothstep(-0.01, 0.02, along) * (1.0 - smoothstep(maxLen * 0.68, maxLen, along));
        float mainC = exp(-pow(mainDist / width, 2.0)) * mask;

        // 次级分叉细裂
        float brAlong = along - bendAt;
        float brDist = abs(perp + brAlong * (-bendSlope * 1.45));
        float brMask = smoothstep(0.0, 0.02, brAlong) * (1.0 - smoothstep(0.18 * crackGrow, 0.34 * crackGrow, brAlong));
        float brC = exp(-pow(brDist / 0.0038, 2.0)) * brMask * 0.72;
        accum = max(accum, max(mainC, brC));
    }
    float impPin = exp(-dot(rel, rel) * 380.0) * 0.42 * crackGrow;
    return stSaturate(accum + impPin);
}

// 物理薄膜干涉冷虹（仅在斜掠角与撞击棱锋呈现高级暗紫↔冰青↔极克制洋红干涉）
vec3 evalColdThinFilm(float ndotv, float phaseShift, float seed) {
    float opd = 2.9 * (1.0 - clamp(ndotv, 0.0, 1.0)) + phaseShift * 1.6 + seed * 3.14;
    float p1 = 0.5 + 0.5 * cos(opd * 3.4);
    float p2 = 0.5 + 0.5 * cos(opd * 3.4 + 2.094);
    float p3 = 0.5 + 0.5 * cos(opd * 3.4 + 4.188);
    return abPhaseRoyalBlue(0.45) * (0.24 * p1)
         + abPhaseElectricIndigo(0.55) * (0.42 * p2)
         + abPhaseCyan(0.45) * (0.58 * p3)
         + abPhaseMagenta(0.35) * (0.26 * p1 * (1.0 - p3));
}

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, screenUv, 0.0).r;
    float r = length(vUv);
    float dR = max(fwidth(r), 0.002);
    float dLine = max(max(fwidth(vUv.x), fwidth(vUv.y)), 0.002);
    float dV = max(fwidth(vUv.y), 0.002);

    float seed = vMeta.x;
    vec4 nSample = (CaptureMeta.z > 0.5)
        ? textureLod(Noise3D, vec3(vUv * 1.6 + seed, AbTime * 0.18), 0.0)
        : vec4(0.5);

    float alphaIn = vColor.a;
    if (alphaIn <= 0.004) {
        discard;
    }
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.08) {
        discard;
    }

    float phase = clamp(vColor.r, 0.0, 1.0);
    float ripplePulse = clamp(vColor.g, 0.0, 1.0);
    float bp = clamp(vColor.b, 0.0, 1.0);
    float energy = vMeta.y;
    float rimW = vMeta.z;

    vec3 viewDir = normalize(vWorldRel + vec3(0.0, 0.0, 1.0e-5));
    vec3 wN = normalize(vWorldNorm);
    float ndotv = abs(dot(normalize(vViewNorm), vec3(0.0, 0.0, 1.0)));

    vec3 cAbyss = abPhaseAbyss(phase);
    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cMag = abPhaseMagenta(phase);

    float nearFade = smoothstep(0.55, 1.25, vViewDist);
    float centerHole = mix(smoothstep(0.14, 0.50, r), 1.0, nearFade);

    vec3 bodyCol = vec3(0.0);
    float outAlpha = 0.0;

    if (vPartId == 0) {
        // Part 0: 极夜黑曜多面空间晶盾主镜面（缩放 1.18 使六边形上下两尖角 100% 落在 [-1,1] quad 内部，零平切！）
        vec2 mUv = vUv * 1.18;
        float hexEdge = max(abs(mUv.x), abs(mUv.x) * 0.5 + abs(mUv.y) * 0.8660254);
        float insideMask = 1.0 - smoothstep(0.965 - dR, 1.0, hexEdge);
        if (insideMask <= 0.002) {
            discard;
        }

        // 解析式宝石大折面法线 + 真实天光反射 + 暗黑曜实景折射
        float facetRidge = 0.0;
        vec3 facetN = evalMirrorFacetNormal(wN, mUv, seed, facetRidge);
        vec3 reflDir = reflect(viewDir, facetN);
        float fNdotV = abs(dot(facetN, -viewDir));
        float fresnel = pow(clamp(1.0 - fNdotV, 0.0, 1.0), 2.8);

        // 单侧迎光方向掩码（彻底消除整圈死板亮框，只突出迎光 2 条锋边！）
        vec2 light2d = normalize(vec2(0.72, 0.69));
        float litSide = smoothstep(-0.15, 0.85, dot(normalize(mUv + vec2(1.0e-4)), light2d));
        float bevelBand = smoothstep(0.84, 0.99, hexEdge);
        float sharpBevel = bevelBand * (0.14 + 0.86 * litSide);

        // 受击分叉玻璃碎裂纹 + 极克制微蚀刻六芒星仪
        float crackGrow = clamp(0.45 + 0.65 * (1.0 - ripplePulse * 0.4), 0.45, 1.05);
        float glassCracks = evalImpactGlassCracks(mUv, seed, crackGrow);
        float triA = max(mUv.y * 0.5 + abs(mUv.x) * 0.8660254, -mUv.y);
        float triB = max(-mUv.y * 0.5 + abs(mUv.x) * 0.8660254, mUv.y);
        float microHexagram = (1.0 - smoothstep(0.002, 0.006 + dLine * 0.8, abs(triA - 0.47)))
                            + (1.0 - smoothstep(0.002, 0.006 + dLine * 0.8, abs(triB - 0.47)));
        microHexagram = clamp(microHexagram, 0.0, 1.0);

        // 75% 极夜墨黑暗腔 + 暗曜冷穹顶天光 + 实景寒冰折射
        vec3 skyRefl = evalColdSkyRefl(reflDir, phase);
        vec3 worldRefr = cAbyss * 1.1;
        if (CaptureMeta.x > 0.5) {
            vec3 refrDir = normalize(viewDir + facetN * (0.18 + glassCracks * 0.14));
            vec4 cap = abSampleWorldCubeAtlas(Sampler0, refrDir, CaptureMeta.y);
            worldRefr = cap.rgb * vec3(0.14, 0.30, 0.58) * 0.35;
        }

        // 内部深渊微尘星云（极压暗，赋予厚度感）
        float nebula = smoothstep(0.42, 0.88, nSample.r * 0.65 + nSample.g * 0.35) * (1.0 - hexEdge * 0.6);
        vec3 irid = evalColdThinFilm(fNdotV, glassCracks * 0.8 + facetRidge * 0.5 + ripplePulse * 0.6, seed);

        bodyCol = vec3(0.0012, 0.0028, 0.0110)
            + worldRefr
            + skyRefl * (0.28 + 0.42 * fresnel)
            + cRoyal * (nebula * 0.22)
            + irid * (0.12 + 0.52 * fresnel + sharpBevel * 0.65 + facetRidge * 0.36)
            + mix(cCyan, cSilver, 0.55) * (glassCracks * (0.48 + 0.52 * ripplePulse))
            + cSilver * (microHexagram * (0.09 + 0.18 * litSide) * centerHole)
            + cMag * (glassCracks * ripplePulse * 0.32);

        // 蓝图 CAD 态：纯黑墨底 × 极锐瓷白六芒工程图纸 + 裂纹拓扑
        float bpBorder = 1.0 - smoothstep(0.004, 0.011 + dLine, abs(hexEdge - 0.96));
        vec3 bpCol = vec3(0.96, 0.98, 1.0) * clamp(microHexagram * 0.88 + bpBorder * 0.95 + glassCracks * 0.72 + facetRidge * 0.35, 0.0, 1.0);
        bodyCol = mix(bodyCol, bpCol, bp);

        float baseAlpha = mix(0.68, 0.92, clamp(sharpBevel * 0.6 + fresnel * 0.45 + glassCracks * 0.5, 0.0, 1.0));
        outAlpha = insideMask * baseAlpha * alphaIn * mix(0.42 + 0.58 * centerHole, 1.0, bp);
    } else if (vPartId == 1) {
        // Part 1: 90% 极夜黑曜深蓝钢斜切棱框 / 非对称护翼 / 定向锁标（各棱径向法线定向受光：仅迎光 2 棱燃 1px 冰青冷锋，背光 4 棱沉入绝对黑曜钢！）
        vec3 reflDir = reflect(viewDir, wN);
        float fresnel = pow(clamp(1.0 - ndotv, 0.0, 1.0), 3.6);
        vec3 skyRefl = evalColdSkyRefl(reflDir, phase) * 0.16;
        vec3 irid = evalColdThinFilm(ndotv, ripplePulse * 0.35, seed);
        float lit = smoothstep(0.18, 0.88, dot(wN, normalize(vec3(0.62, 0.72, 0.32))));
        float dVc = clamp(dV, 0.002, 0.12);
        // 严禁内/外双亮边重叠把细框涂白！只给外锋 1px 在迎光棱上提亮，其余 90% 面积保持深邃黑曜深蓝钢！
        float outerRidge = exp(-pow((vUv.y - 0.93) / max(0.036, dVc * 0.48), 2.0)) * smoothstep(0.74, 0.92, vUv.y);
        float razorBevel = outerRidge * (0.14 + 0.86 * lit) * (0.45 + 0.55 * rimW);
        vec3 facet = vec3(0.0008, 0.0022, 0.0102)
            + cRoyal * (0.06 + 0.16 * lit + 0.09 * fresnel)
            + skyRefl * (0.45 + 0.55 * lit)
            + irid * (0.10 * fresnel + 0.42 * razorBevel)
            + mix(cCyan, cSilver, 0.45) * (razorBevel * (0.68 + 0.36 * energy));
        vec3 bpCol = vec3(0.96, 0.98, 1.0) * clamp(0.04 + 0.96 * outerRidge, 0.0, 1.0);
        bodyCol = mix(facet, bpCol, bp);
        outAlpha = 0.98 * alphaIn;
    } else {
        // Part 2: 镜后镰刃黑曜断缺星弧（紧贴像素 AA，保留 85% 实心黑曜弧身 + 1px 冰青外锋）
        float u = clamp(vUv.x, 0.0, 1.0);
        float v = clamp(vUv.y, 0.0, 1.0);
        float dVc = clamp(dV, 0.002, 0.14);
        float aaV = max(0.035, dVc * 0.75);
        float tipSharp = smoothstep(0.0, 0.06, u) * smoothstep(0.0, 0.06, 1.0 - u);
        float band = smoothstep(0.0, aaV, v) * (1.0 - smoothstep(1.0 - aaV, 1.0, v));
        float razor = exp(-pow((v - 0.91) / max(0.040, dVc * 0.50), 2.0)) * smoothstep(0.72, 0.91, v);
        float tipGlint = pow(max(1.0 - u * 5.0, 0.0), 2.2) + pow(max(1.0 - (1.0 - u) * 5.0, 0.0), 2.2);
        vec3 arcCol = vec3(0.0008, 0.0022, 0.0105) + cRoyal * 0.11
            + mix(cCyan, cSilver, 0.40) * (razor * (0.50 + 0.58 * tipGlint) * energy);
        vec3 bpCol = vec3(0.965, 0.985, 1.0) * razor;
        bodyCol = mix(arcCol, bpCol, bp);
        outAlpha = tipSharp * band * 0.95 * alphaIn;
    }

    bodyCol = stSanitize(bodyCol) * outAlpha;
    outColor = vec4(bodyCol, clamp(outAlpha, 0.0, 1.0));
}
