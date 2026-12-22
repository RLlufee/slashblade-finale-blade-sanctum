#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_spatial_refraction.glsl>

// 湮灭之刃 SE 1「断空」3D 实体单平面剖分 Body Pass（精修版：完整保护真实生物皮肤 + 极细 2px 冰青切缝 + 深邃极夜深渊星海实心断面）
uniform sampler2D Sampler0; // R32F 世界场景深度
uniform sampler2D Sampler1; // 生物真实皮肤贴图
uniform sampler2D Sampler2; // 64x64 蓝噪声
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
flat in int vMode;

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

    vec4 skinTex = textureLod(Sampler1, vUv, 0.0);
    vec3 viewDir = normalize(vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    vec3 N = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float ndv = abs(dot(N, -viewDir));
    float fresnel = stSafePow(1.0 - ndv, 3.2);

    float magPulse = vColor.r;
    float seamMask = vColor.g;
    float bpMix = vColor.b;
    float alpha = vColor.a;
    float dissolve = vMeta.x;
    float seamCharge = vMeta.y * 2.0;
    float split01 = vMeta.z;

    if (vMode == 1 && skinTex.a < 0.12) {
        discard;
    }

    vec3 worldCoord = vWorldRel + CamPos;
    float noiseVal = textureLod(Noise3D, worldCoord * 0.42 + vec3(0.0, AbTime * 0.18, 0.0), 0.0).r;
    if (dissolve > 0.01 && noiseVal < dissolve * 0.94) {
        discard;
    }
    float burnEdge = (dissolve > 0.01) ? smoothstep(dissolve * 0.94 + 0.12, dissolve * 0.94, noiseVal) : 0.0;

    vec3 cAbyss = abPhaseAbyss(magPulse);
    vec3 cRoyal = abPhaseRoyalBlue(magPulse);
    vec3 cIndigo = abPhaseElectricIndigo(magPulse);
    vec3 cCyan = abPhaseCyan(magPulse);
    vec3 cWhite = abPhaseIceWhite(magPulse);
    vec3 cMagenta = abPhaseMagenta(magPulse);

    vec3 bodyRgb = cAbyss;
    if (vMode == 2) {
        // 实心横截面：深邃极夜深渊星海 + 劈开瞬间高光宽锐冰青熔边
        vec3 abyssCore = abEvalAbyssRiftParallax(viewDir, vUv, 1.37, magPulse, AbTime, Noise3D, 1.0);
        float rim = smoothstep(0.76, 1.0, vUv.y);
        float razor = smoothstep(0.89, 1.0, vUv.y);
        float freshSplit = (1.0 - smoothstep(0.15, 0.78, split01)) * smoothstep(0.01, 0.08, split01);
        bodyRgb = mix(cAbyss * 0.62, abyssCore * 1.12, 0.85)
                + mix(cCyan, cWhite, razor) * (rim * (0.48 + 0.42 * freshSplit) + razor * (0.95 + 0.55 * freshSplit));
        bodyRgb += cMagenta * (razor * magPulse * 0.85);
    } else if (vMode == 1) {
        // 真实生物皮肤 + 宽黑焦痕刀口（5cm）× 极锐 1cm 冰青切线 + 瞬闪受击边缘轮廓爆闪（绝不把躯干中段刷成白块）
        vec3 skinLin = stSafePow3(max(skinTex.rgb, vec3(0.0)), vec3(2.2));
        float keyLight = 0.45 + 0.55 * max(dot(N, normalize(vec3(0.35, 0.86, 0.36))), 0.0);
        vec3 litSkin = skinLin * keyLight;
        litSkin = mix(litSkin, litSkin * vec3(0.72, 0.88, 1.14), 0.32);
        float razorSeam = smoothstep(0.93, 0.997, seamMask);
        float darkLip = smoothstep(0.48, 0.90, seamMask);
        float hitFlash = clamp((seamCharge - 1.15) * 1.25, 0.0, 1.0) * (1.0 - smoothstep(0.02, 0.24, split01));
        bodyRgb = mix(litSkin, cAbyss * 0.30, darkLip * 0.84);
        bodyRgb += mix(cCyan, cWhite, razorSeam * 0.68) * (razorSeam * (0.48 + 0.32 * seamCharge));
        bodyRgb += mix(cIndigo, cCyan, 0.62) * (fresnel * (0.22 + 0.30 * split01 + 1.05 * hitFlash));
        bodyRgb += cWhite * (hitFlash * (0.14 + 0.72 * fresnel));
    } else {
        vec3 abyssProxy = abEvalAbyssRiftParallax(viewDir, vUv, 2.71, magPulse, AbTime, Noise3D, 1.0);
        float facet = 0.55 + 0.45 * abs(dot(N, normalize(vec3(0.3, 0.85, 0.4))));
        bodyRgb = abyssProxy * facet + mix(cIndigo, cCyan, fresnel) * (fresnel * 0.56);
        bodyRgb += mix(cCyan, cWhite, seamMask) * (smoothstep(0.74, 0.99, seamMask) * 1.05);
    }

    bodyRgb += mix(cCyan, cWhite, burnEdge) * (burnEdge * 1.45);
    bodyRgb += cMagenta * (burnEdge * magPulse * 0.85);

    if (bpMix > 0.005) {
        float cadLine = clamp(smoothstep(0.84, 0.995, seamMask) * 1.1 + fresnel * 0.78 + burnEdge + (vMode == 2 ? smoothstep(0.88, 1.0, vUv.y) : 0.0), 0.0, 1.0);
        bodyRgb = mix(bodyRgb, abConvertToBlueprintCad(cadLine, fresnel * 0.32, stLuma(bodyRgb) * 0.25), bpMix);
    }

    float outA = stSaturate(alpha);
    fragColor = vec4(max(stSanitize(bodyRgb), vec3(0.0)) * outA, outA);
}
