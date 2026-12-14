#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 圣物级 GUI 45° 菱形破碎星核光环片元着色器（Step T2.4 精铸版）
//   - 更纤细锐利的主/次 45° 菱形星仪框 + 四尖角星针芒刺 + 测绘短刻度；
//   - 蓝图态 100% 纯黑瓷白精密 CAD 测绘框架。
// =================================================================================================
uniform float StTime;
uniform vec4 HaloParams; // x=isOverlay(>0.5), y=liberationPhase(0..1), z=pulseEnergy(0..1), w=blueprintPhase(0..1)

in vec2 vUv;
out vec4 fragColor;

float sdDiamond(vec2 p, float radius) {
    return (abs(p.x) + abs(p.y)) - radius;
}

void main() {
    bool isOverlay = HaloParams.x > 0.5;
    float phase = stSaturate(HaloParams.y);
    float pulse = stSaturate(HaloParams.z);
    float blueprint = stSaturate(HaloParams.w);

    vec2 p = vUv * 2.0 - 1.0;
    float r = length(p);
    float ang = stSafeAtan(p.y, p.x);

    vec3 cAbyss = abPhaseAbyss(phase);
    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cMagenta = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);

    if (!isOverlay) {
        float radialFeather = 1.0 - smoothstep(0.72, 0.99, r);
        if (radialFeather <= 0.002) {
            discard;
        }
        // 更纤细锐利的主 45° 菱形冰青框 + 内平行极细微框
        float dMain = abs(sdDiamond(p, 0.85));
        float mainFrame = exp(-pow(dMain / 0.019, 2.0));
        float mainInner = exp(-pow(abs(sdDiamond(p, 0.77)) / 0.011, 2.0)) * 0.45;
        float mainGlow = exp(-pow(dMain / 0.11, 2.0)) * 0.34;

        // 缓慢微旋的纤细八角次框
        vec2 pRot = stRot2(0.785398 + sin(StTime * 0.55) * 0.05) * p;
        float dSub = abs(sdDiamond(pRot, 0.79));
        float subFrame = exp(-pow(dSub / 0.014, 2.0));

        // 上下左右四尖角星针芒刺（强化圣物仪式锋锐感）
        float axisNeedle = (exp(-abs(p.x) * 44.0) * smoothstep(0.62, 0.84, abs(p.y)) * (1.0 - smoothstep(0.85, 0.97, abs(p.y))))
            + (exp(-abs(p.y) * 44.0) * smoothstep(0.62, 0.84, abs(p.x)) * (1.0 - smoothstep(0.85, 0.97, abs(p.x))));
        float cornerTicks = smoothstep(0.92, 0.992, cos(ang * 16.0 - StTime * 0.6)) * exp(-pow((r - 0.76) / 0.04, 2.0));

        float breath = 0.80 + 0.20 * sin(StTime * (2.2 + pulse * 2.5));
        vec3 bg = mix(cAbyss * 1.4, cRoyal * 0.32, exp(-r * r * 2.6))
            + cIndigo * (mainGlow * (0.62 + 0.42 * pulse));
        vec3 lineCol = cCyan * ((mainFrame * 1.05 + mainInner) * (0.95 + 0.40 * pulse) * breath)
            + cSilver * (subFrame * 0.58 + cornerTicks * 0.52)
            + cWhite * (axisNeedle * 1.35)
            + cMagenta * ((cornerTicks + axisNeedle * 0.65) * (0.24 + 0.95 * phase));

        vec3 colLin = bg + lineCol;
        float alpha = stSaturate((0.46 * radialFeather + mainFrame * 0.62 + subFrame * 0.30 + axisNeedle * 0.55) * radialFeather);

        if (blueprint > 0.004) {
            float cad = stSaturate(mainFrame * 1.15 + mainInner * 0.65 + subFrame * 0.75 + axisNeedle * 1.1 + cornerTicks * 0.5);
            vec3 bpCol = abConvertToBlueprintCad(cad, 0.04 * radialFeather, 0.0);
            colLin = mix(colLin, bpCol, blueprint);
        }
        vec3 srgb = stLinearToSrgb(stAgxToneMap(colLin));
        fragColor = vec4(stSanitize(srgb * alpha), alpha);
        return;
    }

    // Overlay：斜向刀锋切光扫掠 + 右上/左下双极 4 芒空间微星尖
    float diagCoord = (p.x - p.y) * 0.7071;
    float sweepCycle = fract(StTime * 0.36) * 3.6 - 1.8;
    float bladeSweep = exp(-pow((diagCoord - sweepCycle) / 0.065, 2.0)) * (1.0 - smoothstep(0.55, 0.95, r));

    vec2 spA = p - vec2(0.46, -0.46);
    float starA = exp(-abs(spA.x) * 34.0) * exp(-abs(spA.y) * 5.8) + exp(-abs(spA.y) * 34.0) * exp(-abs(spA.x) * 5.8);
    starA *= exp(-length(spA) * 3.4) * (0.58 + 0.42 * sin(StTime * 3.4));

    vec3 ovCol = mix(cCyan, cWhite, 0.52) * (bladeSweep * (0.80 + 0.50 * pulse))
        + mix(cCyan, cWhite, 0.68) * (starA * 0.95)
        + cMagenta * (starA * (0.24 + 0.82 * phase));

    if (blueprint > 0.004) {
        float mono = max(ovCol.r, max(ovCol.g, ovCol.b));
        ovCol = mix(ovCol, vec3(0.965, 0.982, 1.0) * mono, blueprint);
    }

    float ovAlpha = stSaturate((bladeSweep * 0.44 + starA * 0.52) * (1.0 - smoothstep(0.75, 0.98, r)));
    if (ovAlpha <= 0.004) {
        discard;
    }
    vec3 ovSrgb = stLinearToSrgb(stAgxToneMap(ovCol));
    fragColor = vec4(stSanitize(ovSrgb), ovAlpha);
}
