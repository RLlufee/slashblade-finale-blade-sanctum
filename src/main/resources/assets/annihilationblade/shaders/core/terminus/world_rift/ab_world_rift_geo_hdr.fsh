#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// 湮灭之刃 3.0 SE 2「裂界·因果伤痕（神威）」共享 D24 立体空间雕塑 HDR 泛光通道（真加法 ONE, ONE）
uniform sampler2D Sampler0; // R32F 场景原始深度
uniform sampler3D Noise3D;  // GL_TEXTURE12 64³ 3D 噪声

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 GeoMeta;

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in vec3 vParams;
flat in int vPartType;

out vec4 fragColor;

void main() {
    // 部件 0 为纯吞光 D24 硬件核心，绝不发射任何廉价均匀圆圈光晕（全部视界光学由 Stage 4 相对论黑洞负责）
    if (vPartType == 0) {
        discard;
    }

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

    float energy = vColor.r;
    float magMix = vColor.g;
    float bpMix = vColor.b;
    float seedVal = vParams.x;
    float pulse = vParams.y;
    float hasNoise = GeoMeta.x;

    vec3 cIndigo = abPhaseElectricIndigo(0.55);
    vec3 cCyan = abPhaseCyan(0.56);
    vec3 cMag = abPhaseMagenta(0.70);
    vec3 cIceW = abPhaseIceWhite(0.60);
    vec3 cSilver = abPhaseSilver(0.50);

    vec3 emitCol = vec3(0.0);
    float cadEmit = 0.0;

    if (vPartType == 1) {
        // 部件 1：深渊水墨烟纱空间撕裂带 —— 锐利冰青/冷靛撕裂能量丝（精准跨过 0.92 Bloom 阈值！）
        float tipFade = smoothstep(0.0, 0.18, vUv.x) * smoothstep(1.0, 0.72, vUv.x)
            * stSafePow(sin(clamp(vUv.x, 0.0, 1.0) * ST_PI), 1.25);
        float nVal = (hasNoise > 0.5)
            ? textureLod(Noise3D, vec3(vUv.x * 2.5 - StTime * 1.8, vUv.y * 1.3, seedVal * 3.7), 0.0).g
            : 0.62;
        float sparkGate = smoothstep(0.44, 0.90, nVal);
        float razorEdge = exp(-pow((vUv.y - 0.20) / 0.058, 2.0)) * sparkGate;
        vec3 mainTint = mix(cIndigo, cCyan, 0.76) + cMag * (0.12 * magMix * sparkGate);
        emitCol = mainTint * (razorEdge * (1.15 + 1.05 * pulse)) * tipFade
            + cIceW * (stSafePow(razorEdge, 2.8) * tipFade * (0.42 + 0.72 * pulse));
        cadEmit = razorEdge * tipFade * 0.72;
    } else if (vPartType == 2) {
        // 部件 2：3D 锐锋黑曜空间碎晶 —— 晶体倒角棱锋绽出高能星银×冰青刀锋高光（冲破 0.92 触发真实微星芒！）
        float edgeDist = min(min(vUv.x, 1.0 - vUv.x), min(vUv.y, 1.0 - vUv.y));
        float chamfer = exp(-edgeDist * 30.0);
        float glint = 0.68 + 0.32 * sin(StTime * 9.5 + seedVal * 18.0 + vUv.x * 6.0);
        vec3 edgeCol = mix(cIndigo, cCyan, 0.78) + cMag * (0.14 * pulse);
        emitCol = edgeCol * (chamfer * (1.85 + 1.55 * pulse) * glint)
            + cSilver * (stSafePow(chamfer, 2.8) * (1.10 + 1.25 * pulse));
        cadEmit = chamfer * 0.92;
    } else if (vPartType == 3) {
        // 部件 3：临界裂界斩断双侧 3D 刀锋空间撕裂翼（极锐冷青刀刃，呼应「线破圆」空间断口！）
        float across = abs(vUv.y * 2.0 - 1.0);
        float tipFade = smoothstep(0.0, 0.15, vUv.x) * smoothstep(1.0, 0.38, vUv.x);
        float needle = exp(-across * across * 44.0) * tipFade;
        vec3 spikeCol = mix(cIndigo, cCyan, 0.80) + cMag * (0.10 * magMix);
        emitCol = spikeCol * (needle * (1.15 + 1.05 * pulse)) + cIceW * (stSafePow(needle, 2.8) * (0.58 + 0.72 * pulse));
        cadEmit = needle * 0.92;
    } else {
        // 部件 4（单链折跃裂丝）& 部件 5（断空×神威引力导轨）：纤细冷靛冰青脉冲丝，杜绝粗白硬棍
        float across = abs(vUv.y * 2.0 - 1.0);
        float endFade = smoothstep(0.0, 0.06, vUv.x) * smoothstep(1.0, 0.94, vUv.x);
        float coreLine = exp(-across * across * 42.0);
        float haloLine = exp(-across * across * 9.5) * 0.24;
        float travelWave = 0.55 + 0.45 * sin(vUv.x * 22.0 - StTime * 24.0 + seedVal * 6.283);
        vec3 arcTint = mix(cIndigo, cCyan, 0.68 + 0.26 * travelWave)
            + cMag * ((vPartType == 4 ? 0.14 : 0.10) * travelWave);
        emitCol = (arcTint * (coreLine * 1.18 + haloLine * 0.48) + cSilver * (coreLine * 0.46 * travelWave))
            * endFade * (0.68 + 0.42 * energy + 0.48 * pulse);
        cadEmit = (coreLine * 1.05 + haloLine * 0.22) * endFade;
    }

    float scaleFactor = alpha * softDepth * (0.55 + 0.85 * energy);
    emitCol *= scaleFactor;

    if (bpMix > 0.002) {
        vec3 cadRgb = vec3(0.965, 0.982, 1.0) * (cadEmit * scaleFactor * 0.68);
        emitCol = mix(emitCol, cadRgb, bpMix);
    }

    vec3 outRgb = max(stSanitize(emitCol), vec3(0.0));
    if (outRgb.r + outRgb.g + outRgb.b <= 0.001) {
        discard;
    }
    fragColor = vec4(outRgb, 1.0);
}
