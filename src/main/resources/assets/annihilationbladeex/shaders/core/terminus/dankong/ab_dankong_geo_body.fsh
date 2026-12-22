#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_spatial_refraction.glsl>

// 湮灭之刃 SE 1「断空」几何 Body Pass（精修版：极夜冷靛幽影剑客残影 + 白昼刀刻墨黑空间伤口斩线，0% 暖金）
uniform sampler2D Sampler0; // R32F 世界场景深度
uniform sampler2D Sampler1; // 64x64 蓝噪声
uniform sampler3D Noise3D;  // GL_TEXTURE12 64^3 体积噪声

uniform mat4 ProjMat;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec3 CamPos;

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in vec3 vMeta;
flat in int vPartType;

out vec4 fragColor;

float abLinearViewZ(float rawDepth) {
    float ndcZ = rawDepth * 2.0 - 1.0;
    return ProjMat[3][2] / (ndcZ + ProjMat[2][2]);
}

void main() {
    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.001), vec2(0.999));
    float rawDepth = textureLod(Sampler0, screenUv, 0.0).r;
    if (rawDepth < 0.9999) {
        float sceneZ = abLinearViewZ(rawDepth);
        if (vViewDist > sceneZ + 0.14) {
            discard;
        }
    }

    vec3 viewDir = normalize(vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    vec3 N = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float ndv = abs(dot(N, -viewDir));
    float fresnel = stSafePow(1.0 - ndv, 3.2);

    float magPulse = vColor.r;
    float energy = vColor.g * 2.5;
    float bpMix = vColor.b;
    float alpha = vColor.a;
    float dissolve = vMeta.x;
    float phase01 = vMeta.y;
    float auxEdge = vMeta.z;

    float nVal = textureLod(Noise3D, (vWorldRel + CamPos) * 0.55 + vec3(0.0, -AbTime * 0.35, phase01 * 4.0), 0.0).r;

    vec3 cAbyss = abPhaseAbyss(magPulse);
    vec3 cRoyal = abPhaseRoyalBlue(magPulse);
    vec3 cIndigo = abPhaseElectricIndigo(magPulse);
    vec3 cCyan = abPhaseCyan(magPulse);
    vec3 cSilver = abPhaseSilver(magPulse);
    vec3 cWhite = abPhaseIceWhite(magPulse);
    vec3 cMagenta = abPhaseMagenta(magPulse);

    vec3 col = cAbyss;
    float outA = alpha;

    if (vPartType == 0) {
        // Part 0： 极夜冷靛幽影剑客残影（深邃渊蓝半透暗骨躯体 + 极细冰青掠射轮廓 + 精密因果扫线）
        float h = stSaturate(vUv.y);
        float cutY = dissolve * 1.18;
        if (dissolve > 0.01 && h + (nVal - 0.5) * 0.22 < cutY) {
            discard;
        }
        float burn = (dissolve > 0.01) ? smoothstep(cutY + 0.12, cutY, h + (nVal - 0.5) * 0.22) : 0.0;
        float scan = smoothstep(0.86, 0.99, sin(h * 52.0 - AbTime * 8.5 + phase01 * 12.0) * 0.5 + 0.5);
        float wireEdge = smoothstep(0.86, 0.99, auxEdge);
        // 压深躯体主面积为极夜渊蓝与皇家深空蓝，白昼草地上轮廓轮廓锐利绝不发白！
        col = mix(cAbyss * 0.90, cRoyal * 0.42, fresnel * 0.65 + (1.0 - h) * 0.22);
        col += cIndigo * (fresnel * 0.38);
        col += mix(cCyan, cSilver, 0.45) * ((fresnel * 0.55 + wireEdge * 0.22 + scan * 0.25) * (0.55 + 0.35 * energy));
        col += mix(cCyan, cWhite, burn) * (burn * 1.05);
        col += cMagenta * ((fresnel * 0.45 + burn * 0.85) * magPulse);
        outA = alpha * (0.76 + 0.22 * fresnel + 0.16 * burn);
    } else if (vPartType == 1) {
        // Part 1：以宽厚漆黑空间伤口为骨（占 70% 宽度，白昼高反差吃光绝不发白）× 中央极锐冰青白脊
        float across = abs(vUv.y - 0.5) * 2.0;
        float razorCore = exp(-across * across * 44.0);
        float cyanEdge = exp(-across * across * 14.0);
        float darkWound = 1.0 - smoothstep(0.68, 0.98, across);
        float rimTear = smoothstep(0.42, 0.76, across) * (1.0 - smoothstep(0.78, 0.98, across));
        float taper = smoothstep(0.0, 0.04, vUv.x) * smoothstep(1.0, 0.96, vUv.x);
        col = mix(cAbyss * 0.14, cRoyal * 0.42, rimTear * 0.55);
        col += cIndigo * (cyanEdge * (1.0 - razorCore) * 0.52);
        col = mix(col, mix(cCyan, cWhite, clamp(razorCore * 1.08, 0.0, 1.0)), razorCore * (0.88 + 0.25 * energy));
        col += cMagenta * ((razorCore * 0.68 + rimTear * 0.45) * magPulse);
        outA = alpha * darkWound * taper * (0.96 + 0.04 * razorCore);
    } else if (vPartType == 2) {
        float rim = smoothstep(0.62, 0.96, abs(vUv.y - 0.5) * 2.0);
        col = mix(cAbyss * 0.75, mix(cCyan, cWhite, rim), 0.28 + 0.72 * rim);
        outA = alpha * (0.78 + 0.22 * rim);
    } else if (vPartType == 3) {
        // Part 3：锐利轻透电冰青/深靛紫斩裂冲击波刃环（拒绝惨白实心呼啦圈）
        float across = abs(vUv.y - 0.5) * 2.0;
        float core = exp(-across * across * 44.0);
        float envelope = 1.0 - smoothstep(0.45, 0.98, across);
        col = mix(cAbyss * 0.28, cIndigo * 0.78, envelope * 0.65);
        col = mix(col, mix(cCyan, cWhite, core * 0.72), core * 0.88);
        outA = alpha * envelope * (0.58 + 0.36 * core);
    } else if (vPartType == 5) {
        // Part 5：修长极锐一闪十字剑芒（寒光刺破切口，绝不糊成白球）
        float ax = abs(vUv.x - 0.5) * 2.0;
        float ay = abs(vUv.y - 0.5) * 2.0;
        float darkCore = exp(-(ax * ax * 14.0 + ay * ay * 28.0));
        float razor = exp(-ax * 3.4) * exp(-ay * ay * 44.0);
        col = mix(cAbyss * 0.20, mix(cCyan, cWhite, razor * 0.82), clamp(razor * 1.10, 0.0, 1.0));
        col += cMagenta * (razor * magPulse * 0.65);
        outA = alpha * clamp(darkCore * 0.55 + razor * 0.92, 0.0, 0.95);
    } else {
        float edgeSharp = smoothstep(0.75, 1.0, vUv.y);
        col = mix(cAbyss * 0.90, mix(cCyan, cWhite, edgeSharp), edgeSharp * 0.95);
        outA = alpha * 0.96;
    }

    if (bpMix > 0.005) {
        float cadLine = (vPartType == 0)
            ? clamp(fresnel * 0.92 + smoothstep(0.88, 0.99, auxEdge) * 0.35, 0.0, 1.0)
            : clamp(exp(-pow((vUv.y - 0.5) * 8.0, 2.0)), 0.0, 1.0);
        col = mix(col, abConvertToBlueprintCad(cadLine, fresnel * 0.28, stLuma(col) * 0.2), bpMix);
    }

    outA = stSaturate(outA);
    if (outA < 0.004) {
        discard;
    }
    fragColor = vec4(max(stSanitize(col), vec3(0.0)) * outA, outA);
}
