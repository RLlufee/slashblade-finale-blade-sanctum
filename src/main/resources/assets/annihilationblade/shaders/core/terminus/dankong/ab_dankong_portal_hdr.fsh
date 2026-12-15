#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// 湮灭之刃能力 B1 真 3D 空间断面门 HDR & Warp 双模片元着色器（精修版：极细刮胡刀切锋入 Bloom，0 甜甜圈白晕）
uniform sampler2D Sampler0; // R32F 世界深度
uniform sampler2D Sampler1; // 线性场景图
uniform sampler2D Sampler2; // 立方环境图集
uniform sampler2D Sampler3; // 蓝噪声
uniform sampler3D Noise3D;  // 64^3 体积噪声

uniform mat4 ProjMat;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec3 CamPos;
uniform float PassMode;
uniform vec4 CaptureMeta;

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in vec3 vViewNorm;
in float vViewDist;
in vec3 vMeta;
flat in int vPartId;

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
        if (vViewDist > sceneZ + 0.12) {
            discard;
        }
    }

    float magPulse = vColor.r;
    float pulse = vColor.g * 2.5;
    float bpMix = vColor.b;
    float alpha = vColor.a;
    float seed01 = vMeta.x;
    float rimW = vMeta.z;

    float flowNoise = textureLod(Noise3D, (vWorldRel + CamPos) * 0.62 + vec3(0.0, AbTime * 0.45, seed01 * 5.0), 0.0).r;

    if (PassMode >= 0.5) {
        float warpStrength = 0.0;
        vec2 warpDir = normalize(vViewNorm.xy + vec2(0.001, 0.001));
        if (vPartId == 0) {
            warpStrength = 0.006 * (0.45 + 0.55 * rimW);
            warpDir = stRot2(seed01 * 6.28318 + flowNoise * 1.4) * warpDir;
        } else if (vPartId == 1) {
            warpStrength = 0.008 * exp(-vUv.y * 5.0) * (0.5 + 0.5 * pulse);
        } else {
            float ringBand = sin(stSaturate(vUv.y) * 3.14159);
            warpStrength = 0.014 * ringBand * clamp(pulse, 0.0, 1.5);
        }
        float w = stSaturate(alpha * (0.35 + 0.65 * clamp(pulse, 0.0, 1.2))) * (1.0 - bpMix * 0.75);
        if (w < 0.004 || warpStrength < 0.0005) {
            discard;
        }
        vec2 off = warpDir * (warpStrength * w);
        fragColor = vec4(off.x, off.y, vViewDist * w, w);
        return;
    }

    vec3 cCyan = abPhaseCyan(magPulse);
    vec3 cWhite = abPhaseIceWhite(magPulse);
    vec3 cIndigo = abPhaseElectricIndigo(magPulse);
    vec3 cMagenta = abPhaseMagenta(magPulse);

    vec3 emit = vec3(0.0);
    if (vPartId == 0) {
        // 门腔仅极细最内沿 1.5px 轻度发亮，绝不洗白深渊暗洞
        float innerRazor = smoothstep(0.94, 1.0, rimW);
        emit = mix(cCyan, cWhite, innerRazor) * (innerRazor * (0.95 + 1.15 * pulse));
        emit += cMagenta * (innerRazor * magPulse * 1.35);
    } else if (vPartId == 1) {
        // 暗曜厚晶裂框：极细刮胡刀内切刃（exp(-bevel*28.0)）+ 稀疏游动脉冲星丝
        float bevel = stSaturate(vUv.y);
        float razor = exp(-bevel * 28.0);
        float outerPin = exp(-pow((bevel - 0.93) / 0.045, 2.0));
        float arcRun = smoothstep(0.66, 0.98, sin(vUv.x * 18.849 - AbTime * 4.5 + seed01 * 6.28) * 0.5 + 0.5);
        emit = mix(cCyan, cWhite, razor * 0.78) * (razor * (1.25 + 1.45 * pulse) * (0.68 + 0.48 * arcRun));
        emit += cIndigo * (outerPin * 0.45);
        emit += cMagenta * ((razor * 1.45 + outerPin * 0.65) * magPulse * (0.75 + 0.65 * pulse));
    } else {
        float band = exp(-pow((vUv.y - 0.35) / 0.16, 2.0));
        float streak = 0.65 + 0.35 * smoothstep(0.25, 0.85, flowNoise);
        emit = mix(cCyan, cWhite, band * 0.7) * (band * streak * (1.15 + 1.50 * pulse));
        emit += cMagenta * (band * magPulse * 1.45);
    }

    if (bpMix > 0.005) {
        float mono = min(stLuma(emit) * 0.85, 2.4);
        emit = mix(emit, vec3(mono * 0.965, mono * 0.982, mono), bpMix);
    }

    emit *= alpha;
    if (max(emit.r, max(emit.g, emit.b)) < 0.005) {
        discard;
    }
    fragColor = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(8.0)), 1.0);
}
