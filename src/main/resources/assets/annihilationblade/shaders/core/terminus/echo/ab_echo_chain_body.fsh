#version 150
#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SE 4「归墟回响」黑曜空间因果裂丝 × 镰刃断弧 × 暗曜测绘锁印（Body Pass · T4.1e 终极精雕）
//   - 修正薄几何在 4~6px 下 fwidth(v) 吞噬黑曜暗体的问题：实心极夜墨黑 80% 刀身 + 1px 冰青冷锋！
//   - Part 3：Noise3D 锯齿化极夜黑曜空间撕裂暗槽 + 非对称单侧冰青锋边 + 定向彗星因果回溯脉冲。
//   - Part 4：实心黑曜镰刃断缺星弧 & 脚下暗曜测绘弧（实体暗曜蓝钢刀体 + 极锐 1px 外刃 + 针尖微燃）。
// =================================================================================================
uniform sampler2D Sampler1; // SceneDepthTex (R32F)
uniform sampler3D Noise3D;  // GL_TEXTURE12
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in vec3 vViewNorm;
in float vViewDist;
in vec3 vMeta; // x=seed01, y=energy01, z=rimWeight01
flat in int vPartId;
flat in float vExtraPhase;

out vec4 outColor;

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, screenUv, 0.0).r;
    float dU = clamp(fwidth(vUv.x), 0.002, 0.08);
    float dV = clamp(fwidth(vUv.y), 0.002, 0.14);

    float seed = vMeta.x;
    vec4 nA = textureLod(Noise3D, vec3(vUv.x * 4.5 - AbTime * 1.35 + seed * 3.1, vUv.y * 2.4, AbTime * 0.24), 0.0);
    vec4 nB = textureLod(Noise3D, vec3(vUv.x * 12.0 - AbTime * 2.8 + nA.r * 0.45, vUv.y * 5.2, seed * 2.3 + 0.41), 0.0);

    float alphaIn = vColor.a;
    if (alphaIn <= 0.004) {
        discard;
    }
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.08) {
        discard;
    }

    float phase = clamp(vColor.r, 0.0, 1.0);
    float linkage = clamp(vColor.g, 0.0, 1.0);
    float bp = clamp(vColor.b, 0.0, 1.0);
    float energy = vMeta.y;

    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cWhite = abPhaseIceWhite(phase);
    vec3 cMag = abPhaseMagenta(phase);

    vec3 col = vec3(0.0);
    float outAlpha = 0.0;

    if (vPartId == 3) {
        // Part 3: 锯齿黑曜空间撕裂因果主丝 / 分叉微裂丝
        float u = clamp(vUv.x, 0.0, 1.0);
        float sv = (vUv.y - 0.5) * 2.0; // [-1, 1]
        float endTaper = smoothstep(0.0, 0.055, u) * smoothstep(0.0, 0.055, 1.0 - u);

        // 高频空间碎裂微抖 + 不规则锯齿墨黑撕裂轮廓
        float coreWarp = (nA.g - 0.5) * 0.26 + (nB.r - 0.5) * 0.16;
        float distC = abs(sv + coreWarp);
        float serrate = 0.56 + 0.30 * nB.g + 0.12 * nA.r;
        float aaEdge = max(0.06, dV * 0.85);
        float voidTear = 1.0 - smoothstep(serrate - aaEdge, serrate + aaEdge, distC);

        // 1px 冰白/冰青神经脉冲芯（绝不糊宽）
        float coreSig = max(0.075, dV * 0.72);
        float razorCore = exp(-pow(distC / coreSig, 2.0));
        // 单侧迎光 1px 锐锋（仅上沿冷青切边，下沿保持绝对深渊墨黑！）
        float upperRim = exp(-pow(((sv + coreWarp) - serrate * 0.76) / max(0.06, dV * 0.68), 2.0)) * voidTear;

        // 方向性因果回溯彗星脉冲（偏折镜 -> 攻击者高速奔涌）
        float cometCycle = fract(u * 3.2 - AbTime * 2.6 + seed * 3.7);
        float cometTail = pow(cometCycle, 6.0) * (1.0 - smoothstep(0.92, 1.0, cometCycle));
        float cometHead = exp(-pow((cometCycle - 0.90) / 0.042, 2.0));
        float packet = clamp(cometTail * 0.72 + cometHead * 1.25, 0.0, 1.35);

        float crackVein = pow(clamp(1.0 - abs(nB.b * 2.0 - 1.0), 0.0, 1.0), 8.0) * voidTear;

        // 78% 极夜墨黑空间撕裂体，在白昼草地上极具压迫感与刀锋高级感！
        col = vec3(0.0006, 0.0016, 0.0075) * voidTear
            + cRoyal * (voidTear * 0.09 + crackVein * 0.28)
            + cIndigo * (razorCore * 0.26 + upperRim * 0.34 + crackVein * 0.24)
            + mix(cCyan, cWhite, clamp(packet * 0.65, 0.0, 1.0)) * ((razorCore * (0.34 + 0.95 * packet) + upperRim * 0.44) * energy)
            + cMag * (razorCore * cometHead * (0.24 + 0.55 * linkage));

        vec3 bpCol = vec3(0.965, 0.985, 1.0) * clamp(razorCore * (0.65 + 0.45 * packet) + upperRim * 0.72, 0.0, 1.0);
        col = mix(col, bpCol, bp);
        outAlpha = clamp(max(voidTear * 0.95, razorCore) * endTaper * alphaIn, 0.0, 0.98);
    } else {
        // Part 4: 镰刃收尖黑曜断缺星弧 & 脚下暗曜测绘弧（紧贴像素 AA，保留 82% 实心极夜黑曜钢刀身！）
        float u = clamp(vUv.x, 0.0, 1.0);
        float v = clamp(vUv.y, 0.0, 1.0);
        float aaU = max(0.035, dU * 0.8);
        float aaV = max(0.035, dV * 0.75);
        float tipSharp = smoothstep(0.0, aaU, u) * smoothstep(0.0, aaU, 1.0 - u);
        float widthMask = smoothstep(0.0, aaV, v) * (1.0 - smoothstep(1.0 - aaV, 1.0, v));
        if (tipSharp * widthMask <= 0.004) {
            discard;
        }
        // 仅最外沿 1px 冰青刀锋 + 尖端冷芒（绝不向内漫溢吞噬黑曜本体！）
        float outerRazor = exp(-pow((v - 0.92) / max(0.042, dV * 0.52), 2.0)) * smoothstep(0.70, 0.90, v);
        float tipGlint = pow(max(1.0 - u * 5.2, 0.0), 2.4) + pow(max(1.0 - (1.0 - u) * 5.2, 0.0), 2.4);
        float crystalGrain = smoothstep(0.42, 0.80, nA.r * 0.6 + nB.g * 0.4);
        float microTick = smoothstep(0.945, 0.992, abs(sin(u * 40.0 + seed * 6.28)))
                        * smoothstep(0.32, 0.72, v) * (1.0 - outerRazor) * 0.48;

        // 85% 面积绝对极夜黑曜蓝钢（在草地上呈现锋利黑色镰刃廓形，彻底告别廉价细白圈！）
        col = vec3(0.0008, 0.0022, 0.0105)
            + cRoyal * (0.09 + 0.14 * crystalGrain)
            + cIndigo * (0.10 * crystalGrain + tipGlint * 0.36)
            + mix(cCyan, cSilver, 0.36) * (outerRazor * (0.52 + 0.68 * tipGlint) * energy + microTick * 0.65)
            + cMag * (tipGlint * outerRazor * linkage * 0.45);

        vec3 bpCol = vec3(0.965, 0.985, 1.0) * clamp(outerRazor * 0.98 + microTick * 0.85, 0.0, 1.0);
        col = mix(col, bpCol, bp);
        outAlpha = clamp(tipSharp * widthMask * 0.96 * alphaIn, 0.0, 0.98);
    }

    col = stSanitize(col) * outAlpha;
    outColor = vec4(col, clamp(outAlpha, 0.0, 1.0));
}
