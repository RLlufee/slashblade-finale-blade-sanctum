#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 背后常驻奇观「裂隙牵引的游动碎镜群 × 倾斜破缺断轨」HDR & Warp Pass（OpenGL 3.2 Core）
//   - 克制四阶 HDR：大面积保留深暗部，仅裂口近视角极细切锋、碎镜局部迎光切边与单束断轨流光进入泛光；
//   - Warp Pass：裂口微弱切向空气剪切 + 拔刀涟漪，赋予真实空间切开感而不糊屏。
// =================================================================================================
uniform sampler2D Sampler0; // R32F 主世界深度
uniform sampler3D Noise3D;  // GL_TEXTURE12

uniform mat4 ProjMat;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 HaloParams;   // x=1(hdr), y=warpMode(>0.5), z=depthBiasNdc, w=globalAlpha
uniform vec4 PhaseState;   // x=liberationPhase, y=blueprintPhase, z=combatEnergy, w=hasNoise3D
uniform vec4 CaptureMeta;  // x=hasWorldCapture, y=faceSize, z=arcSweepBoost, w=riftOpenness

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRelPos;
in vec3 vWorldNormal;
in vec3 vViewPos;
in float vViewDist;
in vec3 vPack;
flat in int vPartType;
flat in int vItemIdx;

out vec4 fragColor;

float evalImpactCrackHdr(vec2 uv, float seed) {
    vec2 p = uv - 0.5;
    float impAng = seed * ST_TAU * 1.618 + 0.42;
    vec2 impact = vec2(cos(impAng), sin(impAng)) * 0.39;
    vec2 rel = p - impact;

    float dirAng = impAng + ST_PI + (fract(seed * 7.31) - 0.5) * 0.62;
    vec2 fwd = vec2(cos(dirAng), sin(dirAng));
    vec2 lat = vec2(-fwd.y, fwd.x);
    float along = dot(rel, fwd);
    float perp = dot(rel, lat);
    float inFront = smoothstep(-0.015, 0.020, along);

    float bendAt = 0.22 + 0.14 * fract(seed * 5.17);
    float bendSlope = (fract(seed * 11.3) > 0.5) ? 0.34 : -0.34;
    float mainAxis = max(0.0, along - bendAt) * bendSlope;
    float mainWidth = mix(0.0055, 0.0018, clamp(along / 0.56, 0.0, 1.0));
    float mainCrack = exp(-pow(abs(perp - mainAxis) / mainWidth, 2.0)) * (1.0 - smoothstep(0.30, 0.58, along)) * inFront;

    float br1Along = along - (0.10 + 0.06 * fract(seed * 3.91));
    float br1Crack = exp(-pow(abs(perp + br1Along * bendSlope * 1.45) / 0.0030, 2.0))
        * smoothstep(0.0, 0.022, br1Along) * (1.0 - smoothstep(0.14, 0.28, br1Along)) * 0.65;

    return stSaturate(mainCrack + br1Crack);
}

void main() {
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(gl_FragCoord.xy), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    if (sceneDepth < 0.9999) {
        float ndc = sceneDepth * 2.0 - 1.0;
        float sceneLinear = ProjMat[3][2] / (ndc + ProjMat[2][2]);
        if (vViewDist > sceneLinear + 0.06) {
            discard;
        }
    }

    float seed = vColor.r;
    float energyW = vColor.b * 2.0;
    float alpha = stSaturate(vColor.a * HaloParams.w);
    if (alpha <= 0.004) {
        discard;
    }

    bool warpMode = HaloParams.y > 0.5;
    float phase = stSaturate(PhaseState.x);
    float blueprint = stSaturate(PhaseState.y);
    float combat = stSaturate(PhaseState.z);

    vec3 viewDirWorld = normalize(-vWorldRelPos + vec3(0.0, 0.0, 1.0e-6));
    vec3 Nraw = normalize(vWorldNormal + vec3(0.0, 1.0e-6, 0.0));
    float facingSign = dot(Nraw, viewDirWorld);
    vec3 N = (facingSign >= 0.0) ? Nraw : -Nraw;
    float ndv = stSaturate(dot(N, viewDirWorld));
    float fresnel = stSafePow(1.0 - ndv, 3.0);

    // ── Warp Pass：中心裂口微弱切向空气剪切 + 拔刀涟漪（常态极克制，绝不糊屏） ──
    if (warpMode) {
        if (vPartType == 1) {
            float tipEnv = smoothstep(0.0, 0.12, vUv.y) * (1.0 - smoothstep(0.88, 1.0, vUv.y));
            float cutBand = exp(-pow(vUv.x / 0.34, 2.0)) * tipEnv;
            float openW = vPack.y;
            float str = (0.0042 + 0.0095 * openW + 0.0065 * combat) * cutBand * alpha;
            if (str <= 0.0004) {
                discard;
            }
            float dirSign = (vItemIdx == 0) ? 1.0 : -1.0;
            vec2 warpVec = vec2(0.24, 0.97) * (dirSign * str);
            float wDepth = stSaturate(1.0 / (1.0 + vViewDist * 0.08)) * cutBand * alpha;
            fragColor = vec4(stSanitize(vec3(warpVec.x, warpVec.y, wDepth)), stSaturate(cutBand * alpha * 0.55));
            return;
        } else if (vPartType == 5 || vPartType == 6) {
            float radial = abs(vUv.y - 0.5) * 2.0;
            float axial = (vPartType == 5) ? 1.0 : (1.0 - abs(vUv.x - 0.5) * 2.0);
            float env = smoothstep(0.0, 0.22, axial) * (1.0 - smoothstep(0.18, 0.96, radial));
            float shearSign = (vUv.y >= 0.5) ? 1.0 : -1.0;
            vec2 warpVec = vec2(cos(seed * ST_TAU), sin(seed * ST_TAU)) * (shearSign * 0.015 * env * alpha * energyW);
            float wDepth = stSaturate(1.0 / (1.0 + vViewDist * 0.08)) * env * alpha;
            fragColor = vec4(stSanitize(vec3(warpVec.x, warpVec.y, wDepth)), stSaturate(env * alpha * 0.72));
            return;
        }
        discard;
    }

    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cMagenta = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);

    vec3 emit = vec3(0.0);

    if (vPartType == 0) {
        // 裂口内腔严格保持深黑，仅极稀疏针尖微星与蓄力内微涌
        float starCell = stHash12(floor(vec2(vUv.x * 16.0, vUv.y * 42.0 + StTime * 0.18)));
        vec2 starF = fract(vec2(vUv.x * 16.0, vUv.y * 42.0 + StTime * 0.18)) - 0.5;
        float pin = smoothstep(0.955, 0.996, starCell) * exp(-dot(starF, starF) * 58.0);
        float tipEnv = smoothstep(0.0, 0.10, vUv.y) * (1.0 - smoothstep(0.90, 1.0, vUv.y));
        emit = cSilver * (pin * (0.95 + 0.65 * combat) * tipEnv);
    } else if (vPartType == 1) {
        // 中心裂口前/后切面：近视角极细冰青冷白锋，远离视角沉入深靛紫
        float distOut = vUv.x;
        float tipEnv = smoothstep(0.0, 0.09, vUv.y) * (1.0 - smoothstep(0.91, 1.0, vUv.y));
        float rimBright = vPack.x;
        float isFrontGeo = vPack.z;
        float nearViewerLayer = (facingSign >= 0.0) ? isFrontGeo : (1.0 - isFrontGeo);

        float razor = exp(-pow(distOut / 0.11, 2.0));
        float sheath = exp(-distOut * 5.2);
        float flow = 0.84 + 0.16 * sin(vUv.y * 18.0 - StTime * (2.2 + combat * 3.8));

        vec3 nearEmit = cCyan * (razor * 1.25 + sheath * 0.24) * rimBright
            + cWhite * (razor * (0.85 + 0.55 * combat) * rimBright)
            + cMagenta * (razor * (0.14 + 0.85 * phase) * rimBright);
        vec3 farEmit = cIndigo * (razor * 0.52 + sheath * 0.18) * (0.55 + 0.45 * rimBright)
            + cMagenta * (razor * (0.08 + 0.55 * phase));

        emit = mix(farEmit, nearEmit, nearViewerLayer) * (tipEnv * flow * energyW);
    } else if (vPartType == 2) {
        // 游动碎镜：只点亮迎向裂口/迎光侧的局部极细切边与少数冷白尖点，绝不整圈发光！
        float edgeDist = vPack.x;
        float dirRim = vPack.y;
        float affinity = vPack.z;

        float razorEdge = smoothstep(0.942, 0.998, edgeDist);
        float localGate = smoothstep(0.40, 0.92, dirRim + fresnel * 0.26 + affinity * 0.14);
        float hotSpark = smoothstep(0.80, 0.98, dirRim) * smoothstep(0.962, 0.999, edgeDist);
        float crackHdr = evalImpactCrackHdr(vUv, seed) * (0.08 + 0.58 * fresnel + 0.48 * combat + 0.28 * affinity);

        emit = cCyan * (razorEdge * localGate * (0.76 + 0.62 * combat + 0.36 * affinity) + crackHdr * 0.45)
            + cWhite * (hotSpark * (1.32 + 0.85 * combat) + crackHdr * fresnel * 0.58)
            + cMagenta * (razorEdge * localGate * phase * 0.78);
    } else if (vPartType == 3) {
        // 暗晶侧壁：仅在翻面掠射角及局部切光侧闪出极克制冷光
        float wallRim = vPack.y;
        float gate = smoothstep(0.38, 0.90, wallRim + fresnel * 0.40);
        float spec = stSafePow(fresnel, 2.6) * gate;
        emit = mix(cCyan, cIndigo, 0.32) * (spec * (0.78 + 0.48 * combat))
            + cWhite * (stSafePow(fresnel, 3.8) * gate * 0.72)
            + cMagenta * (spec * phase * 0.72);
    } else if (vPartType == 4) {
        // 倾斜断轨弧片：待机低亮，仅少量极细银标与单束缓慢巡游流光（蓄力/拔刀沿断口加速脉冲）
        float uLocal = vUv.x;
        float vAcross = vUv.y;
        float uGlobal = vPack.x;
        float pulsePos = vPack.y;
        float isMain = smoothstep(0.4, 0.8, vPack.z);
        float sweepBoost = CaptureMeta.z;

        float markA = exp(-pow((uLocal - 0.26) / 0.0032, 2.0));
        float markB = exp(-pow((uLocal - 0.76) / 0.0026, 2.0)) * 0.75;
        float marks = (markA + markB) * isMain * smoothstep(0.24, 0.64, vAcross);

        float endDist = min(uLocal, 1.0 - uLocal);
        float endTip = (1.0 - smoothstep(0.0, 0.075, endDist)) * isMain;

        float dPulse = abs(fract(uGlobal - pulsePos + 0.5) - 0.5);
        float flowPulse = exp(-pow(dPulse / 0.045, 2.0)) * (0.35 + 0.65 * isMain);
        float outerRidge = smoothstep(0.78, 0.99, vAcross);

        float pulseGain = 0.68 + 0.95 * combat + 1.15 * sweepBoost;
        emit = cSilver * (marks * (0.72 + 0.45 * combat))
            + cCyan * (flowPulse * pulseGain * (0.55 + 0.65 * outerRidge) + endTip * (0.28 + 0.65 * flowPulse))
            + cWhite * (flowPulse * outerRidge * (0.55 + 0.85 * sweepBoost + 0.45 * combat))
            + cMagenta * (flowPulse * phase * 0.78);
    } else if (vPartType == 5) {
        // 拔刀水平空间涟漪环
        float rBand = abs(vUv.y - 0.5) * 2.0;
        float outerBlade = exp(-pow((rBand - 0.74) / 0.050, 2.0));
        float innerBlade = exp(-pow((rBand - 0.32) / 0.042, 2.0)) * 0.58;
        emit = (cCyan * (outerBlade * 1.25 + innerBlade * 0.85)
            + cWhite * (outerBlade * 0.90)
            + cMagenta * (outerBlade * (0.20 + 0.95 * phase))) * energyW;
    } else {
        // 拔刀斜向刀痕 (vItemIdx==0) / 纳刀极细合缝冷白封刃线 (vItemIdx==1)
        float axial = 1.0 - abs(vUv.x - 0.5) * 2.0;
        float radial = abs(vUv.y - 0.5) * 2.0;
        float tipFade = smoothstep(0.0, 0.16, axial);
        if (vItemIdx == 1) {
            float needle = exp(-pow(radial / 0.048, 2.0));
            float aura = exp(-pow(radial / 0.18, 2.0));
            emit = (cWhite * (needle * 2.40) + cCyan * (aura * 0.82) + cMagenta * (aura * phase * 0.65)) * (tipFade * energyW);
        } else {
            float slitW = stSafePow(max(axial, 0.0), 1.35);
            float normR = radial / max(slitW, 0.002);
            float edge = exp(-pow(normR / 0.28, 2.0)) * (1.0 - smoothstep(0.75, 1.0, normR));
            emit = (cWhite * (edge * 1.65) + cCyan * (edge * 1.10) + cMagenta * (edge * phase * 0.85)) * (tipFade * energyW);
        }
    }

    // 蓝图态纯瓷白高亮（0 杂色）
    if (blueprint > 0.004) {
        float mono = max(emit.r, max(emit.g, emit.b));
        vec3 bpEmit = vec3(0.965, 0.982, 1.0) * (mono * 0.82);
        emit = mix(emit, bpEmit, blueprint);
    }

    vec3 outHdr = stSoftKneeClamp(emit * alpha, 0.20);
    fragColor = vec4(stSanitize(outHdr), 1.0);
}
