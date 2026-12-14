#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 背后常驻奇观「破碎镜界光轮 × 逆向空间日晷 × 拔/纳刀震荡」HDR & Warp Pass（精铸版）
// =================================================================================================
uniform sampler2D Sampler0; // R32F 主世界深度
uniform sampler3D Noise3D;  // GL_TEXTURE12

uniform mat4 ProjMat;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 HaloParams;   // x=1(hdr), y=warpMode(>0.5), z=depthBiasNdc, w=globalAlpha
uniform vec4 PhaseState;   // x=liberationPhase, y=blueprintPhase, z=combatEnergy, w=hasNoise3D
uniform vec4 CaptureMeta;  // x=hasWorldCapture, y=faceSize, z=dialSpinA, w=dialSpinB

in vec4 vMeta;
in vec2 vUv;
in vec3 vWorldRelPos;
in vec3 vWorldNormal;
in vec3 vViewPos;
in float vViewDist;

out vec4 fragColor;

void main() {
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(gl_FragCoord.xy), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    if (sceneDepth < 0.9999) {
        float ndc = sceneDepth * 2.0 - 1.0;
        float sceneLinear = ProjMat[3][2] / (ndc + ProjMat[2][2]);
        if (vViewDist > sceneLinear + 0.08) {
            discard;
        }
    }

    float partKind = vMeta.r;
    float shardSeed = vMeta.g;
    float energyW = vMeta.b;
    float alpha = stSaturate(vMeta.a * HaloParams.w);
    if (alpha <= 0.004) {
        discard;
    }

    bool warpMode = HaloParams.y > 0.5;
    float phase = stSaturate(PhaseState.x);
    float blueprint = stSaturate(PhaseState.y);
    float combat = stSaturate(PhaseState.z);

    vec3 viewDirWorld = normalize(-vWorldRelPos + vec3(0.0, 0.0, 1.0e-6));
    vec3 N = normalize(vWorldNormal + vec3(0.0, 1.0e-6, 0.0));
    float ndv = abs(dot(N, viewDirWorld));
    float fresnel = stSafePow(1.0 - ndv, 3.0);

    // ── Warp Pass：拔刀震荡环与中心裂隙锐利空气剪切位移 ──
    if (warpMode) {
        if (partKind < 0.68) {
            discard;
        }
        float radial = abs(vUv.y - 0.5) * 2.0;
        float axial = (partKind > 0.765 && partKind < 0.805) ? 1.0 : (1.0 - abs(vUv.x - 0.5) * 2.0);
        float env = smoothstep(0.0, 0.25, axial) * (1.0 - smoothstep(0.20, 0.98, radial));
        float shearSign = (vUv.y >= 0.5) ? 1.0 : -1.0;
        vec2 warpVec = vec2(cos(shardSeed * ST_TAU), sin(shardSeed * ST_TAU)) * (shearSign * 0.018 * env * alpha * energyW);
        float wDepth = stSaturate(1.0 / (1.0 + vViewDist * 0.08)) * env * alpha;
        fragColor = vec4(stSanitize(vec3(warpVec.x, warpVec.y, wDepth)), stSaturate(env * alpha * 0.75));
        return;
    }

    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cMagenta = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);

    vec3 emit = vec3(0.0);

    if (partKind < 0.12) {
        // 逆向日晷极细 12 主刻度 + 扫光游标波峰
        float ang = vUv.x * ST_TAU;
        float spinAng = ang + ((shardSeed > 0.5) ? CaptureMeta.z : -CaptureMeta.w);
        float ticks12 = smoothstep(0.985, 0.9995, cos(spinAng * 12.0));
        float sweep = stSafePow(0.5 + 0.5 * cos(ang - StTime * (2.6 + combat * 2.8)), 12.0);
        float centerSlot = exp(-pow((vUv.y - 0.5) / 0.055, 2.0));
        emit = cSilver * (ticks12 * 1.15)
            + cCyan * (centerSlot * sweep * (1.15 + 0.75 * combat))
            + cMagenta * (ticks12 * (0.25 + 1.45 * phase))
            + cWhite * (ticks12 * sweep * 1.65);
    } else if (partKind < 0.38) {
        // 破碎镜片极锐 1.5px 切锋边光 + 单角冷白星闪
        float edgeDist = min(min(vUv.x, 1.0 - vUv.x), min(vUv.y, 1.0 - vUv.y));
        float razorEdge = 1.0 - smoothstep(0.006, 0.026, edgeDist);
        float cornerSpark = stSafePow(1.0 - smoothstep(0.0, 0.12, length(vUv - vec2(0.04, 0.04))), 2.5);
        float pulse = 0.68 + 0.32 * sin(StTime * 3.1 + shardSeed * 15.0);
        emit = mix(cCyan, cSilver, 0.38) * (razorEdge * (0.85 + 0.55 * combat) * pulse)
            + cMagenta * (razorEdge * phase * 0.92 * pulse)
            + cWhite * (cornerSpark * (1.55 + 0.85 * combat));
    } else if (partKind < 0.62) {
        // 厚晶切壁仅在掠射高光角闪现冷冽虹光
        emit = mix(cCyan, cIndigo, 0.38) * (stSafePow(fresnel, 2.4) * (0.88 + 0.52 * energyW))
            + cMagenta * (stSafePow(fresnel, 3.2) * phase * 1.15);
    } else if (partKind > 0.765 && partKind < 0.805) {
        // 拔刀水平空间涟漪环：极锐双细星轨刀锋光圈（绝不糊宽带）
        float rBand = abs(vUv.y - 0.5) * 2.0;
        float outerBlade = exp(-pow((rBand - 0.72) / 0.055, 2.0));
        float innerBlade = exp(-pow((rBand - 0.30) / 0.045, 2.0)) * 0.62;
        float shimmer = 0.72 + 0.28 * cos(vUv.x * ST_TAU * 12.0 - StTime * 4.0);
        emit = (cCyan * (outerBlade * 1.45 + innerBlade * 1.05)
            + cMagenta * (outerBlade * (0.35 + 1.35 * phase))
            + cWhite * (outerBlade * 1.15)) * (shimmer * energyW);
    } else if (partKind < 0.88) {
        // 中心菱形深渊裂隙 & 拔刀斜向微缩刀痕：严格沿菱形轮廓外缘亮出 1.5px 极锐冰青锋边，中腹保持漆黑！
        float axial = 1.0 - abs(vUv.x - 0.5) * 2.0;
        float slitHalfW = stSafePow(max(axial, 0.0), 1.35);
        float radial = abs(vUv.y - 0.5) * 2.0;
        float normR = radial / max(slitHalfW, 0.001);
        float endFade = smoothstep(0.0, 0.16, axial) * step(normR, 1.05);
        float razorRim = exp(-pow((normR - 0.78) / 0.11, 2.0));
        float tipSpark = exp(-pow((axial - 0.12) / 0.14, 2.0)) * exp(-pow(normR / 0.55, 2.0));
        emit = (cCyan * (razorRim * 1.35)
            + cMagenta * (razorRim * (0.22 + 1.15 * phase))
            + cWhite * (razorRim * 0.75 + tipSpark * 1.45)) * (endFade * energyW);
    } else {
        // 纳刀合缝冷白封刃线：极锐单像素级竖向针锋（告别模糊宽光柱！）
        float axial = 1.0 - abs(vUv.x - 0.5) * 2.0;
        float radial = abs(vUv.y - 0.5) * 2.0;
        float needle = exp(-pow(radial / 0.055, 2.0)) * smoothstep(0.0, 0.18, axial);
        float aura = exp(-pow(radial / 0.22, 2.0)) * smoothstep(0.0, 0.22, axial);
        emit = (cWhite * (needle * 2.85) + cCyan * (aura * 0.95) + cMagenta * (aura * phase * 0.85)) * energyW;
    }

    // 蓝图态纯瓷白高亮（0 杂色）
    if (blueprint > 0.004) {
        float mono = max(emit.r, max(emit.g, emit.b));
        vec3 bpEmit = vec3(0.965, 0.982, 1.0) * (mono * 0.85);
        emit = mix(emit, bpEmit, blueprint);
    }

    vec3 outHdr = stSoftKneeClamp(emit * alpha, 0.18);
    fragColor = vec4(stSanitize(outHdr), 1.0);
}
