#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_sa_common.glsl>

// 湮灭之刃 3.0 SA 实景 3D 几何暗部本体层（写入共享 D24 硬件深度自遮挡）
// partId 分区：
//   0 = 10 顶点斜切倒角厚壁黑曜蓝钢双主炮环（含 45° 机械断口亮端盖与 72/12 铂银刻度）
//   1 = 4 组 3D 机械黑曜棱晶卡钳与尖端过载脉络
//   2 = 双环间外暗内透空间吸积隧道与重墨黑曜螺旋导轨
//   3 = 暗曜墨芯 × 冰青双锋空间断裂主光束与加速压环
//   4 = 炮口/爆心绝对漆黑史瓦西奇点核（仅外缘薄光子环，0 洗白）
//   5 = 次元之花 10 道黑曜暗芯巨型 3D 刀弧与星晶
//   6 = 3D 实景折射厚晶碎镜片（消费 WorldCapture + 单侧迎光倒角）
//   7 = 余韵中心高耸主空间裂隙（内透冷蓝碎星与 4D 线框，预留 Step T5.5 入口）

uniform sampler2D Sampler0; // 当前线性场景色（或占位）
uniform sampler2D Sampler1; // 世界深度 R32F
uniform sampler2D Sampler2; // WorldCapture 3×2 立方图集
uniform sampler3D Noise3D;  // 64³ 体积噪声（GL_TEXTURE12）

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec4 CaptureMeta; // x=faceSize, y=captureReady(0/1), z=blueprintGlobal, w=0

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in vec3 vViewNorm;
in float vViewDist;
in float vSeed;
in float vExtra;
in float vAuxA;
in float vAuxB;
flat in int vPartId;

out vec4 fragColor;

float linearDepthFromR32F(vec2 uv) {
    float rawD = textureLod(Sampler1, clamp(uv, vec2(0.001), vec2(0.999)), 0.0).r;
    if (rawD >= 0.9999) {
        return 1.0e5;
    }
    vec4 ndc = vec4(uv * 2.0 - 1.0, rawD * 2.0 - 1.0, 1.0);
    vec4 viewP = InvProj * ndc;
    return length(viewP.xyz / max(abs(viewP.w), 1.0e-5));
}

void main() {
    // 均匀控制流顶层预计算导数，严格规避 GLSL 150 动态分支内 fwidth 风险
    vec2 fwUv = max(fwidth(vUv), vec2(1.0e-4));

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float worldDist = linearDepthFromR32F(screenUv);
    if (vViewDist > worldDist + 0.08) {
        discard;
    }

    float overload = clamp(vColor.r, 0.0, 1.0);
    float bpMix = clamp(max(vColor.g, CaptureMeta.z), 0.0, 1.0);
    float tone = clamp(vColor.b, 0.0, 1.0);
    float alpha = clamp(vColor.a, 0.0, 1.0);
    if (alpha <= 0.004) {
        discard;
    }

    vec3 viewDir = normalize(-vWorldRel + vec3(1.0e-5));
    vec3 wN = normalize(vWorldNorm + vec3(1.0e-5));
    float ndv = abs(dot(wN, viewDir));
    float fresnel = pow(1.0 - ndv, 3.0);

    vec3 n3 = textureLod(Noise3D, vWorldRel * 0.14 + vec3(0.0, AbTime * 0.06, vSeed), 0.0).rgb;
    vec3 col = AB_SA_ABYSS;
    float outA = alpha;

    if (vPartId == 0) {
        // 10 顶点斜切厚壁黑曜蓝钢炮环（压黑主体 + 拉丝微纹理 + 72/12 铂银刻度 + 45° 断口端盖）
        float brush = sin(vUv.x * 96.0 + n3.r * 5.0) * 0.5 + 0.5;
        float tick72 = smoothstep(0.92, 0.99, abs(cos(vUv.x * 72.0 * ST_PI)));
        float tick12 = smoothstep(0.96, 0.996, abs(cos(vUv.x * 12.0 * ST_PI)));
        float seamLine = smoothstep(0.12, 0.0, abs(vUv.y - 0.5));
        float capBoost = smoothstep(0.75, 0.98, vAuxA);

        vec3 obsidian = mix(AB_SA_ABYSS * 0.75, AB_SA_ROYAL * 0.34, brush * 0.45 + fresnel * 0.55);
        vec3 accent = mix(AB_SA_CYAN, AB_SA_SILVER, tone);
        col = obsidian + accent * (tick12 * 0.38 + tick72 * 0.14 + seamLine * 0.22)
            + mix(AB_SA_CYAN, AB_SA_MAGENTA, overload * 0.55) * (capBoost * 0.42 + fresnel * 0.24);
        outA = clamp(alpha * 0.97, 0.0, 1.0);
    } else if (vPartId == 1) {
        // 4 组 3D 机械黑曜棱晶卡钳：冷峻暗钢斜切面 + 边缘锐棱
        float edgeBevel = 1.0 - smoothstep(0.0, 0.12, min(min(vUv.x, 1.0 - vUv.x), min(vUv.y, 1.0 - vUv.y)));
        float tipPulse = smoothstep(0.55, 1.0, vUv.x) * (0.35 + 0.65 * overload);
        col = mix(AB_SA_ABYSS * 0.65, AB_SA_ROYAL * 0.42, fresnel * 0.65 + n3.g * 0.25);
        col += mix(AB_SA_SILVER, AB_SA_CYAN, 0.6) * (edgeBevel * 0.32);
        col += mix(AB_SA_CYAN, AB_SA_MAGENTA, overload * 0.72) * (tipPulse * 0.48);
        outA = clamp(alpha * 0.98, 0.0, 1.0);
    } else if (vPartId == 2) {
        // 双环空间吸积隧道与重墨黑曜螺旋导轨（外暗内透，彻底告别紫色塑料筒）
        float coreBand = exp(-pow((vUv.y - 0.5) * 2.6, 2.0));
        float streak = smoothstep(0.32, 0.85, n3.r * 0.6 + n3.g * 0.4);
        float edgeRim = smoothstep(0.36, 0.49, abs(vUv.y - 0.5));
        col = mix(AB_SA_ABYSS * 0.5, AB_SA_INDIGO * 0.45, streak * 0.55) + AB_SA_CYAN * (edgeRim * 0.30);
        outA = alpha * clamp(coreBand * 0.82 + edgeRim * 0.45, 0.0, 0.94);
    } else if (vPartId == 3) {
        // 暗曜墨芯 × 冰青双锋空间断裂主光束（黑芯强锚定白昼对比度，绝不糊成白棍）
        float vAbs = abs(vUv.y - 0.5) * 2.0;
        float inkCore = 1.0 - smoothstep(0.32, 0.64, vAbs);
        float bladeEdge = smoothstep(0.54, 0.82, vAbs) * (1.0 - smoothstep(0.86, 1.0, vAbs));
        float flow = textureLod(Noise3D, vec3(vUv.x * 3.5 - AbTime * 3.2, vUv.y * 2.0, vSeed), 0.0).r;
        col = AB_SA_ABYSS * (0.45 + 0.55 * flow) + mix(AB_SA_CYAN, AB_SA_SILVER, flow) * (bladeEdge * 0.65);
        outA = alpha * clamp(inkCore * 0.95 + bladeEdge * 0.72, 0.0, 0.98);
    } else if (vPartId == 4) {
        // 绝对漆黑史瓦西奇点核（中心纯黑吞光，外缘仅留 1 缕冰青光子环）
        float photonRim = pow(1.0 - ndv, 5.2);
        col = AB_SA_ABYSS * 0.15 + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, overload * 0.5) * (photonRim * 0.85);
        outA = clamp(alpha * 0.99, 0.0, 1.0);
    } else if (vPartId == 5) {
        // 次元之花黑曜暗芯巨型 3D 刀弧
        float headCut = smoothstep(vExtra - 0.06, vExtra, vUv.x);
        float tailCut = 1.0 - smoothstep(vAuxB, vAuxB + 0.08, vUv.x);
        float spanMask = (1.0 - headCut) * (1.0 - tailCut);
        if (spanMask <= 0.01) {
            discard;
        }
        float jag = (n3.r - 0.5) * 0.18;
        float bodyMask = smoothstep(0.08, 0.34, vUv.y + jag) * (1.0 - smoothstep(0.82, 0.98, vUv.y));
        float sharpTip = smoothstep(0.76, 0.96, vUv.y);
        col = AB_SA_ABYSS * 0.6 + AB_SA_ROYAL * (n3.g * 0.25) + mix(AB_SA_CYAN, AB_SA_SILVER, tone) * (sharpTip * 0.55);
        outA = alpha * spanMask * clamp(bodyMask * 0.92 + sharpTip * 0.85, 0.0, 0.96);
    } else if (vPartId == 6) {
        // 3D 实景折射厚晶碎镜片（采样 WorldCapture / 实景 + 去绿冷靛化 + 单侧迎光倒角）
        float edgeDist = vAuxA;
        float litSide = vAuxB;
        vec3 reflDir = reflect(-viewDir, wN);
        vec3 mirrorCol;
        if (CaptureMeta.y > 0.5) {
            vec3 cap = abSaSampleWorldCapture(Sampler2, reflDir, CaptureMeta.x).rgb;
            float luma = stLuma(cap);
            mirrorCol = mix(vec3(luma) * AB_SA_ROYAL * 1.45, cap * vec3(0.55, 0.72, 1.18), 0.42);
        } else {
            vec2 refrUv = clamp(screenUv + vViewNorm.xy * 0.045, vec2(0.002), vec2(0.998));
            vec3 sc = textureLod(Sampler0, refrUv, 0.0).rgb;
            float luma = stLuma(sc);
            mirrorCol = mix(vec3(luma) * AB_SA_ROYAL * 1.35, sc * vec3(0.50, 0.68, 1.15), 0.38);
        }
        vec3 starDeep = abSaDeepStarfield(reflDir, AbTime);
        float crack = smoothstep(0.06, 0.0, abs(n3.r - 0.52)) * 0.45;
        float bevel = (1.0 - smoothstep(0.0, 0.14, edgeDist)) * (0.18 + 0.82 * litSide);
        col = mix(starDeep, mirrorCol, 0.48) * 0.78 + AB_SA_CYAN * (bevel * 0.65 + crack * 0.35 + fresnel * 0.22);
        outA = clamp(alpha * 0.94, 0.0, 0.98);
    } else {
        // partId == 7：余韵中心高耸主空间裂隙（极暗深渊视窗 + 4D 线框 + 碎星）
        vec2 p = (vUv - 0.5) * vec2(1.4, 2.2);
        float mask = 1.0 - smoothstep(0.52, 0.88, length(p * vec2(1.55, 0.82)) + (n3.r - 0.5) * 0.26);
        if (mask <= 0.02) {
            discard;
        }
        vec3 starDir = normalize(vec3(p.x * 0.65, p.y * 0.65, -1.0) + viewDir * 0.35);
        vec3 abyss = abSaDeepStarfield(starDir, AbTime);
        vec2 tess = abSaTesseractField(p * 1.25, AbTime * 0.85 + vSeed * 6.28, 0.68);
        float wire = exp(-tess.x * 58.0);
        float rim = smoothstep(0.45, 0.72, 1.0 - mask);
        col = abyss * 0.85 + mix(AB_SA_CYAN, AB_SA_SILVER, tess.y) * (wire * 0.80 + rim * 0.50);
        outA = alpha * mask * 0.98;
    }

    // 蓝图域覆写：100% 纯黑墨底 × 极锐瓷白 CAD 轮廓线（0% 杂色）
    if (bpMix > 0.005) {
        float wire = max(
            1.0 - smoothstep(0.0, fwUv.x * 2.0 + 0.015, min(vUv.x, 1.0 - vUv.x)),
            1.0 - smoothstep(0.0, fwUv.y * 2.0 + 0.015, min(vUv.y, 1.0 - vUv.y))
        );
        vec3 bpCol = mix(AB_SA_BP_INK, AB_SA_BP_PAPER, clamp(wire * 0.85 + fresnel * 0.28, 0.0, 1.0));
        col = mix(col, bpCol, bpMix);
    }

    vec3 safeCol = max(stSanitize(col), vec3(0.0));
    fragColor = vec4(safeCol * outA, clamp(outA, 0.0, 1.0));
}
