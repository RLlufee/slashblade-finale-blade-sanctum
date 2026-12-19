#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_sa_common.glsl>

// 湮灭之刃 3.0 SA 实景 3D 几何高阈值 HDR 泛光层（仅锋刃/断口端盖/光子环/卡钳尖冲破 st_bloom_down 0.92 阈值）

uniform sampler2D Sampler1; // 世界深度 R32F
uniform sampler3D Noise3D;  // 64³ 体积噪声（GL_TEXTURE12）

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec4 CaptureMeta; // x=faceSize, y=captureReady, z=blueprintGlobal, w=0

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
    float fresnel = pow(1.0 - ndv, 3.2);
    vec3 n3 = textureLod(Noise3D, vWorldRel * 0.16 + vec3(0.0, AbTime * 0.08, vSeed), 0.0).rgb;

    vec3 emit = vec3(0.0);

    if (vPartId == 0) {
        // 炮环仅 45° 断口亮端盖、主刻度与纤细巡游流光脉冲触发真 Bloom（暗钢主体 0 Bloom）
        float capGlow = smoothstep(0.72, 0.98, vAuxA);
        float tick12 = smoothstep(0.965, 0.996, abs(cos(vUv.x * 12.0 * ST_PI)));
        float rail = exp(-pow((vUv.y - 0.5) * 14.0, 2.0));
        float pulse = pow(0.5 + 0.5 * sin(vUv.x * ST_TAU * 3.0 - AbTime * 5.2 + vSeed * 6.28), 6.0);
        vec3 baseTint = mix(AB_SA_CYAN, AB_SA_SILVER, tone);
        vec3 hotTint = mix(AB_SA_CYAN, AB_SA_MAGENTA, overload * 0.62);
        emit = baseTint * (tick12 * 1.45 + rail * (0.95 + 1.85 * pulse))
             + hotTint * (capGlow * (2.6 + 2.4 * overload) + fresnel * 0.65);
    } else if (vPartId == 1) {
        // 卡钳：仅尖端过载脉络与锐边发光
        float edgeBevel = 1.0 - smoothstep(0.0, 0.08, min(min(vUv.x, 1.0 - vUv.x), min(vUv.y, 1.0 - vUv.y)));
        float tip = smoothstep(0.62, 0.98, vUv.x);
        vec3 tipCol = mix(AB_SA_CYAN, AB_SA_MAGENTA, overload * 0.78);
        emit = AB_SA_SILVER * (edgeBevel * 1.15) + tipCol * (tip * (1.8 + 3.6 * overload));
    } else if (vPartId == 2) {
        // 空间螺旋导轨：纤锐冰青/靛紫双锋流光丝
        float edgeRim = smoothstep(0.32, 0.48, abs(vUv.y - 0.5));
        float wave = pow(0.5 + 0.5 * sin(vUv.x * 16.0 - AbTime * 9.0 + vSeed * 6.28), 4.0);
        emit = mix(AB_SA_INDIGO, AB_SA_CYAN, 0.65) * (edgeRim * (1.4 + 2.2 * wave));
    } else if (vPartId == 3) {
        // 主光束：仅双侧剃刀切锋冲上高能 HDR，正中保持深渊黑芯高反差！
        float vAbs = abs(vUv.y - 0.5) * 2.0;
        float razor = exp(-pow((vAbs - 0.72) * 9.5, 2.0));
        float spark = pow(smoothstep(0.55, 0.95, n3.r), 2.0);
        vec3 edgeCol = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.42 + 0.38 * overload);
        emit = edgeCol * (razor * (3.8 + 2.8 * overload)) + AB_SA_MAGENTA * (razor * spark * overload * 2.2);
    } else if (vPartId == 4) {
        // 奇点核：极窄爱因斯坦光子环刺破泛光阈值，中心严格 0.0 纯黑
        float rim = pow(1.0 - ndv, 7.5);
        emit = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.55) * (rim * (4.4 + 2.8 * overload));
    } else if (vPartId == 5) {
        // 次元之花 3D 刀弧：单侧极锐恒星白→冰青切锋
        float headCut = smoothstep(vExtra - 0.06, vExtra, vUv.x);
        float tailCut = 1.0 - smoothstep(vAuxB, vAuxB + 0.08, vUv.x);
        float spanMask = (1.0 - headCut) * (1.0 - tailCut);
        float razor = exp(-pow((vUv.y - 0.90) * 14.0, 2.0));
        float vein = smoothstep(0.66, 0.96, n3.g) * smoothstep(0.25, 0.85, vUv.y);
        vec3 bladeCol = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.45);
        emit = (bladeCol * (razor * 5.2) + mix(AB_SA_INDIGO, AB_SA_MAGENTA, tone) * (vein * 1.9)) * spanMask;
    } else if (vPartId == 6) {
        // 3D 碎镜：仅迎光单侧极锐倒角切锋与细裂纹闪光
        float bevel = (1.0 - smoothstep(0.0, 0.09, vAuxA)) * (0.12 + 0.88 * vAuxB);
        float glint = pow(fresnel, 2.2) * (0.4 + 0.6 * vAuxB);
        emit = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.48) * (bevel * 3.1 + glint * 1.4);
    } else {
        // 余韵中心主空间裂隙：4D 线框节点星芒与裂唇极细冰青锋线
        vec2 p = (vUv - 0.5) * vec2(1.4, 2.2);
        float mask = 1.0 - smoothstep(0.52, 0.88, length(p * vec2(1.55, 0.82)) + (n3.r - 0.5) * 0.26);
        float lip = smoothstep(0.08, 0.35, mask) * (1.0 - smoothstep(0.35, 0.62, mask));
        vec2 tess = abSaTesseractField(p * 1.25, AbTime * 0.85 + vSeed * 6.28, 0.68);
        float wire = exp(-tess.x * 65.0) * mask;
        emit = mix(AB_SA_CYAN, AB_SA_SILVER, tess.y) * (wire * 2.8) + AB_SA_CYAN * (lip * 2.4);
    }

    if (bpMix > 0.005) {
        float wire = max(
            1.0 - smoothstep(0.0, fwUv.x * 1.8 + 0.012, min(vUv.x, 1.0 - vUv.x)),
            1.0 - smoothstep(0.0, fwUv.y * 1.8 + 0.012, min(vUv.y, 1.0 - vUv.y))
        );
        emit = mix(emit, AB_SA_BP_PAPER * (wire * 2.4 + fresnel * 0.8), bpMix);
    }

    vec3 outRgb = min(max(stSanitize(emit * alpha), vec3(0.0)), vec3(9.5));
    fragColor = vec4(outRgb, 0.0);
}
