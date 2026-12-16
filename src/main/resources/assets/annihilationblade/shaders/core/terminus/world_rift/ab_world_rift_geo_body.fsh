#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// 湮灭之刃 3.0 SE 2「裂界·因果伤痕（神威）」共享 D24 立体空间雕塑 Body 通道（彻底重铸版）
//  - PART 0: 纯黑天鹅绒 D24 硬件吞噬核（零廉价描边！所有事件视界光学交给 Stage 4 相对论吸积盘与双拱透镜）
//  - PART 1: 非对称撕裂水墨风空间裂带（Noise3D  ragged 侵蚀边缘，彻底告别均匀蓝塑料面条）
//  - PART 2: 环绕奇点潮汐轨道的 3D 破碎黑曜空间镜晶（内藏星渊视差 + 刀锋棱面倒角反光，写 D24 真前后互穿）
//  - PART 3: 拧断瞬间极细相对论两极微喷流暗芯
//  - PART 4/5: 单链空间折跃裂弧 & 断空共振引力导轨
uniform sampler2D Sampler0; // R32F 场景原始深度
uniform sampler3D Noise3D;  // GL_TEXTURE12 64³ 3D 噪声

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 GeoMeta; // x = hasNoise3D

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in vec3 vParams;
flat in int vPartType;

out vec4 fragColor;

void main() {
    float alpha = vColor.a;
    if (alpha <= 0.004) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.001), vec2(0.999));
    float rawDepth = textureLod(Sampler0, screenUv, 0.0).r;
    float sceneT = stSceneDistance(rawDepth, screenUv, InvProj);
    if (vViewDist > sceneT + 0.08) {
        discard;
    }
    float softDepth = smoothstep(vViewDist - 0.14, vViewDist + 0.12, sceneT);

    vec3 V = normalize(-vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    vec3 N = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float ndv = abs(dot(N, V));
    float fresnel = stSafePow(1.0 - ndv, 3.2);

    float energy = vColor.r;
    float magMix = vColor.g;
    float bpMix = vColor.b;
    float seedVal = vParams.x;
    float pulse = vParams.y;
    float hasNoise = GeoMeta.x;

    vec3 cAbyss = abPhaseAbyss(0.42);
    vec3 cRoyal = abPhaseRoyalBlue(0.45);
    vec3 cIndigo = abPhaseElectricIndigo(0.55);
    vec3 cCyan = abPhaseCyan(0.54);
    vec3 cMag = abPhaseMagenta(0.68);
    vec3 cSilver = abPhaseSilver(0.48);

    vec3 bodyCol = cAbyss;
    float outAlpha = alpha * softDepth;
    float cadLine = 0.0;
    float cadMinor = 0.0;

    if (vPartType == 0) {
        // 部件 0：隐边纯黑天鹅绒 D24 吞噬核（绝不画死板青圈！仅负责硬件深度裁切坠入黑洞的残骸与碎块）
        float softEdge = smoothstep(0.04, 0.34, ndv);
        bodyCol = vec3(0.0003, 0.0007, 0.0026);
        outAlpha = clamp(alpha * softEdge * 0.995 * softDepth, 0.0, 0.995);
        cadLine = 0.0;
        cadMinor = 0.0;
    } else if (vPartType == 1) {
        // 部件 1：深渊水墨烟纱空间撕裂带（柔和暗曜底色 + 锐利冰青切伦科夫撕裂丝，与 Binet 星云盘真 3D 互穿！）
        float across = abs(vUv.y * 2.0 - 1.0);
        float tipFade = smoothstep(0.0, 0.18, vUv.x) * smoothstep(1.0, 0.72, vUv.x)
            * stSafePow(sin(clamp(vUv.x, 0.0, 1.0) * ST_PI), 1.25);
        float n1 = 0.55;
        float n2 = 0.55;
        if (hasNoise > 0.5) {
            vec4 ns = textureLod(Noise3D, vec3(vUv.x * 2.4 - StTime * 1.7, vUv.y * 1.1, seedVal * 3.7), 0.0);
            n1 = ns.r;
            n2 = ns.g;
        }
        float softRibbon = stSafePow(clamp(1.0 - across, 0.0, 1.0), 1.85) * smoothstep(0.24, 0.86, n1 * 0.72 + 0.28);
        float tearSpark = exp(-pow((vUv.y - (0.22 + 0.14 * n2)) / 0.065, 2.0)) * smoothstep(0.46, 0.88, n2);
        vec3 darkInk = mix(vec3(0.0012, 0.0036, 0.017), cRoyal * 0.42, n1 * 0.56);
        vec3 edgeTint = mix(cIndigo, cCyan, 0.72) + cMag * (0.12 * magMix * n2);
        bodyCol = darkInk + edgeTint * (tearSpark * (0.38 + 0.36 * pulse));
        outAlpha = clamp(alpha * softRibbon * tipFade * 0.58 * softDepth, 0.0, 0.64);
        cadLine = tearSpark * tipFade * 0.82;
        cadMinor = softRibbon * tipFade * 0.24;
    } else if (vPartType == 2) {
        // 部件 2：3D 悬浮锐锋黑曜空间碎晶（深黑曜镜面内藏冷靛星渊视差，杜绝泛灰石片感 + 冰青/冷银刀锋棱边！）
        vec3 T = normalize(cross(N, vec3(0.0, 1.0, 0.0)) + vec3(1.0e-5, 0.0, 0.0));
        vec3 L = normalize(vec3(0.45, 0.82, 0.36));
        vec3 mirrorVoid = abEvalAbyssRiftParallax(reflect(-V, N), vUv * 1.8, seedVal, 0.55, StTime, Noise3D, hasNoise);
        vec3 metalSpec = abAnisoBrushedMetal(N, V, T, L, vec3(0.0015, 0.0038, 0.016), cCyan * 0.65 + cSilver * 0.35, 0.08, 0.24, 0.92);
        float edgeDist = min(min(vUv.x, 1.0 - vUv.x), min(vUv.y, 1.0 - vUv.y));
        float chamfer = 1.0 - smoothstep(0.0, 0.12, edgeDist);
        vec3 edgeCol = mix(cIndigo, cCyan, 0.78) + cMag * (0.14 * pulse);
        bodyCol = mix(vec3(0.0014, 0.0040, 0.018) + mirrorVoid * 0.82, metalSpec * 0.65, 0.16 + 0.32 * fresnel)
            + edgeCol * (chamfer * (0.65 + 0.75 * energy));
        outAlpha = clamp(alpha * 0.96 * softDepth, 0.0, 0.98);
        cadLine = chamfer;
        cadMinor = fresnel * 0.45;
    } else if (vPartType == 3) {
        // 部件 3：拧断瞬态 8 道非对称空间撕裂尖刺（刀锋暗曜芯，0 模糊白圆环！）
        float across = abs(vUv.y * 2.0 - 1.0);
        float tipFade = smoothstep(0.0, 0.12, vUv.x) * smoothstep(1.0, 0.65, vUv.x);
        float bladeMask = 1.0 - smoothstep(0.22, 0.92, across);
        bodyCol = vec3(0.0012, 0.0038, 0.018) + mix(cIndigo, cCyan, 0.72) * (exp(-across * across * 24.0) * 0.55);
        outAlpha = clamp(alpha * bladeMask * tipFade * 0.78 * softDepth, 0.0, 0.84);
        cadLine = exp(-across * across * 20.0) * tipFade;
    } else {
        // 部件 4（单链折跃弧）& 部件 5（断空×神威引力导轨）：深渊蓝暗骨 + 空间冰青流光芯
        float across = abs(vUv.y * 2.0 - 1.0);
        float endFade = smoothstep(0.0, 0.06, vUv.x) * smoothstep(1.0, 0.94, vUv.x);
        float coreMask = 1.0 - smoothstep(0.42, 0.96, across);
        float wave = 0.5 + 0.5 * sin(vUv.x * 16.0 - StTime * 20.0 + seedVal * 6.283);
        vec3 railTint = mix(cIndigo, cCyan, 0.65 + 0.25 * wave) + cMag * (0.15 * magMix * wave);
        bodyCol = vec3(0.0018, 0.0055, 0.022) + railTint * (exp(-across * across * 18.0) * (0.48 + 0.52 * wave));
        outAlpha = clamp(alpha * coreMask * endFade * 0.90 * softDepth, 0.0, 0.94);
        cadLine = exp(-across * across * 16.0) * endFade;
        cadMinor = coreMask * 0.18;
    }

    if (outAlpha <= 0.004) {
        discard;
    }

    if (bpMix > 0.002) {
        vec3 cadCol = (vPartType == 0)
            ? vec3(0.0005)
            : abConvertToBlueprintCad(cadLine, cadMinor, 0.015);
        bodyCol = mix(bodyCol, cadCol, bpMix);
    }

    vec3 finalRgb = max(stSanitize(bodyCol), vec3(0.0));
    fragColor = vec4(finalRgb * outAlpha, outAlpha);
}
