#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_spatial_refraction.glsl>

// 湮灭之刃 SE 1「断空」3D 实体单平面剖分 HDR Pass（精修版：严格门控仅 2px 切缝进 Bloom，绝不把实体爆成白砖！）
uniform sampler2D Sampler0; // R32F 世界场景深度
uniform sampler2D Sampler1; // 皮肤贴图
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
    if (vMode == 1 && skinTex.a < 0.12) {
        discard;
    }

    vec3 worldCoord = vWorldRel + CamPos;
    float noiseVal = textureLod(Noise3D, worldCoord * 0.42 + vec3(0.0, AbTime * 0.18, 0.0), 0.0).r;
    float dissolve = vMeta.x;
    if (dissolve > 0.01 && noiseVal < dissolve * 0.94) {
        discard;
    }
    float burnEdge = (dissolve > 0.01) ? smoothstep(dissolve * 0.94 + 0.12, dissolve * 0.94, noiseVal) : 0.0;

    vec3 viewDir = normalize(vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    vec3 N = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float fresnel = stSafePow(1.0 - abs(dot(N, -viewDir)), 4.0);

    float magPulse = vColor.r;
    float seamMask = vColor.g;
    float bpMix = vColor.b;
    float alpha = vColor.a;
    float seamCharge = vMeta.y * 2.0;

    vec3 cCyan = abPhaseCyan(magPulse);
    vec3 cWhite = abPhaseIceWhite(magPulse);
    vec3 cMagenta = abPhaseMagenta(magPulse);
    vec3 cIndigo = abPhaseElectricIndigo(magPulse);

    vec3 emit = vec3(0.0);
    if (vMode == 2) {
        // 实心横截面：劈开瞬间外圈高亮白青熔刃进 Bloom，内部深渊星海依然深邃黑蓝
        float razor = smoothstep(0.87, 1.0, vUv.y);
        float freshSplit = (1.0 - smoothstep(0.15, 0.78, vMeta.z)) * smoothstep(0.01, 0.08, vMeta.z);
        emit += mix(cCyan, cWhite, razor * 0.82) * (razor * (1.55 + 1.35 * seamCharge + 1.45 * freshSplit));
        emit += cMagenta * (razor * magPulse * (1.28 + 0.75 * freshSplit));
    } else {
        // 外壳：极锐 1cm 冰青切线（紧嵌在宽黑焦痕中央）+ 瞬闪受击轮廓光 + 晶化烧蚀熔边
        float razorSeam = smoothstep(0.93, 0.997, seamMask);
        float hitFlash = clamp((seamCharge - 1.15) * 1.25, 0.0, 1.0) * (1.0 - smoothstep(0.02, 0.24, vMeta.z));
        emit += mix(cCyan, cWhite, razorSeam * 0.68) * (razorSeam * (0.95 + 0.88 * seamCharge));
        emit += mix(cIndigo, cCyan, 0.65) * (fresnel * (0.28 * seamCharge + 1.95 * hitFlash));
        emit += mix(cCyan, cWhite, burnEdge) * (burnEdge * 2.65);
        emit += cMagenta * ((razorSeam * 0.95 + burnEdge * 1.20) * magPulse);
    }

    if (bpMix > 0.005) {
        float mono = min(stLuma(emit) * 0.85, 2.0);
        emit = mix(emit, vec3(mono * 0.965, mono * 0.982, mono), bpMix);
    }

    emit *= alpha;
    if (max(emit.r, max(emit.g, emit.b)) < 0.005) {
        discard;
    }
    fragColor = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(7.5)), 1.0);
}
