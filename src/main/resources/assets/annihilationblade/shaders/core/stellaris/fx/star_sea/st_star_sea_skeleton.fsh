#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// 全分辨率星海骨架 4 形态着色器（Step 9.4 v3：断续星河流光丝 × 奔袭彗星微核，彻底消灭笔直白铁丝）
//   - Style A (<0.35)：贴幕柔和断续星流纱（纯深空皇家蓝×切伦科夫冰青呼吸波 + 双颗奔袭星金/星白彗星）；
//   - Style B (0.35~0.60)：幻影剑破空光锥；
//   - Style C (0.60~0.80)：幻影剑命中 3D 双层电离冲击环；
//   - Style D (>=0.80)：模式 A 连斩接缝「星结」与诞生织梭头 8 芒钻石闪辉。
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 场景深度
uniform sampler2D Sampler1; // 3D 浮雕法阵 RGBA32F ReliefMeta

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams;
uniform vec4 BladePhase;

in vec4 vertexColor;
in vec2 texCoord0;
in vec3 vRelPos;
in float vViewDist;

out vec4 fragColor;

void main() {
    float lifeFade = stSaturate(vertexColor.r);
    if (lifeFade <= 0.003) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(screenUv * vec2(depthDim)), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    float sceneT = stSceneDistance(sceneDepth, screenUv, InvProj);
    float depthVis = stSaturate((sceneT - vViewDist) / 0.16);

    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = textureLod(Sampler1, rUv, 0.0);
        if (rMeta.r < 5.0e5) {
            float behind = smoothstep(rMeta.r - 0.08, rMeta.r + 0.12, vViewDist);
            depthVis *= mix(1.0, stSaturate(rMeta.g), behind);
        }
    }
    if (depthVis <= 0.004) {
        discard;
    }

    float u = stSaturate(texCoord0.x);
    float v = stSaturate(texCoord0.y);
    float signedV = (v - 0.5) * 2.0;
    float across = abs(signedV);
    float style = vertexColor.g;
    float energy = max(vertexColor.b * 2.0, 0.25);
    float seed = vertexColor.a;
    float phase = stSaturate(BladePhase.x);

    vec3 cCyan  = stPhaseNebulaCyan(phase);
    vec3 cRoyal = stPhaseNebulaViolet(phase);
    vec3 cGold  = stPhaseAstroGold(phase);
    vec3 cWhite = stPhaseStarWhite(phase);

    // ── Style D (>= 0.80)：模式 A 连斩接缝「星结」/ 织梭诞生炽亮星头 ──
    if (style >= 0.80) {
        vec2 p = vec2(u - 0.5, v - 0.5) * 2.0;
        float r = length(p);
        if (r > 1.0) {
            discard;
        }
        float radEnv = 1.0 - smoothstep(0.55, 1.0, r);
        float corePin = exp(-r * r * 78.0);
        float rayH = exp(-abs(p.y) * 28.0 - abs(p.x) * 3.6);
        float rayV = exp(-abs(p.x) * 28.0 - abs(p.y) * 3.6);
        float rays = (rayH + rayV) * radEnv;
        float ringR = exp(-pow((r - 0.34) / 0.042, 2.0)) * (0.72 + 0.28 * sin(stSafeAtan(p.y, p.x) * 6.0 - StTime * 8.0 + seed * ST_TAU));
        float softHalo = exp(-r * r * 6.2) * radEnv;

        vec3 haloCol = stSoftKneeClamp((cCyan * softHalo * 0.95 + cRoyal * softHalo * 0.58 + cGold * ringR * 1.20) * energy, 0.32);
        vec3 pinCol = stSoftKneeClamp((cWhite * (corePin * 6.5 + rays * 3.2) + cGold * (corePin * 2.0) + cCyan * (rays * 2.2)) * energy, 0.08);
        vec3 outHdr = (haloCol + pinCol) * lifeFade * depthVis;
        fragColor = vec4(max(stSanitize(outHdr), vec3(0.0)), 1.0);
        return;
    }

    // ── Style C (0.60 ~ 0.80)：幻影剑命中 3D 双层电离冲击环 ──
    if (style >= 0.60) {
        float outerRing = exp(-pow((v - 0.84) / 0.068, 2.0));
        float innerRing = exp(-pow((v - 0.42) / 0.085, 2.0));
        float outerNeedle = exp(-pow((v - 0.85) / 0.022, 2.0));
        float notches = 0.72 + 0.28 * cos(u * 24.0 * ST_PI - StTime * 14.0 + seed * ST_TAU);
        float arcBreak = smoothstep(0.10, 0.55, 0.5 + 0.5 * sin(u * 6.0 * ST_PI + seed * ST_TAU));
        float radialFade = smoothstep(0.0, 0.16, v) * (1.0 - smoothstep(0.92, 1.0, v));

        vec3 softRing = stSoftKneeClamp((cCyan * outerRing * 1.25 + cRoyal * innerRing * 0.95 * arcBreak + cGold * innerRing * 0.55) * notches * energy, 0.28);
        vec3 hotEdge = stSoftKneeClamp((cWhite * outerNeedle * 4.8 + cCyan * outerNeedle * 2.4) * notches * energy, 0.08);
        vec3 outHdr = (softRing + hotEdge) * radialFade * lifeFade * depthVis;
        fragColor = vec4(max(stSanitize(outHdr), vec3(0.0)), 1.0);
        return;
    }

    // ── Style B (0.35 ~ 0.60)：幻影剑破空光锥 ──
    if (style >= 0.35) {
        float headTaper = smoothstep(0.0, 0.22, u) * (1.0 - smoothstep(0.92, 1.0, u));
        float coneRing = exp(-pow((u - 0.80) / 0.075, 2.0));
        float coreNeedle = exp(-pow(across / 0.085, 2.0));
        float outerAura = exp(-pow(across / 0.54, 2.0)) * (1.0 - across);
        float pulse = 0.74 + 0.26 * sin(u * 24.0 - StTime * 18.0 + seed * ST_TAU);

        vec3 auraCol = stSoftKneeClamp(
            (cCyan * outerAura * (0.95 + 0.70 * coneRing) * pulse + cRoyal * outerAura * 0.55 * (1.0 - u)) * energy,
            0.30
        );
        vec3 pinCol = stSoftKneeClamp(
            (cWhite * coreNeedle * (3.0 + 2.4 * coneRing) + cGold * coneRing * coreNeedle * 2.0) * energy,
            0.09
        );
        vec3 outHdr = (auraCol + pinCol) * headTaper * lifeFade * depthVis;
        fragColor = vec4(max(stSanitize(outHdr), vec3(0.0)), 1.0);
        return;
    }

    // ── Style A0 (< 0.10)：幻影剑齐射专用「游走星尘微彗星」（零连续笔直白线，仅留 2 颗柔美蓝青星金流星随幕滑行！） ──
    if (style < 0.10) {
        float ends = smoothstep(0.06, 0.24, u) * (1.0 - smoothstep(0.70, 0.96, u));
        float twist = u * 9.0 - StTime * 2.6 + seed * ST_TAU;
        float yA = 0.24 * sin(twist);
        float yB = 0.24 * sin(twist + 2.55);

        float cometU1 = fract(StTime * 0.40 + seed);
        float du1 = cometU1 - u;
        if (du1 < -0.5) du1 += 1.0;
        float cometHead1 = exp(-pow((u - cometU1) / 0.018, 2.0)) * exp(-pow((signedV - yA) / 0.24, 2.0));
        float cometTail1 = smoothstep(0.16, 0.0, du1) * step(0.0, du1) * exp(-pow((signedV - yA) / 0.42, 2.0));

        float cometU2 = fract(StTime * 0.31 + seed + 0.53);
        float du2 = cometU2 - u;
        if (du2 < -0.5) du2 += 1.0;
        float cometHead2 = exp(-pow((u - cometU2) / 0.016, 2.0)) * exp(-pow((signedV - yB) / 0.22, 2.0));
        float cometTail2 = smoothstep(0.13, 0.0, du2) * step(0.0, du2) * exp(-pow((signedV - yB) / 0.38, 2.0));

        vec3 softTail = stSoftKneeClamp(
            (cRoyal * (cometTail1 * 0.42 + cometTail2 * 0.34)
             + cCyan * (cometTail1 * 0.65)
             + cGold * (cometTail2 * 0.50)) * energy,
            0.55
        );
        vec3 cometPin = stSoftKneeClamp(
            (cWhite * (cometHead1 * 1.65 + cometHead2 * 1.15)
             + cCyan * (cometHead1 * 1.95)
             + cGold * (cometHead2 * 1.60)) * energy,
            0.20
        );
        vec3 outHdr = (softTail + cometPin) * ends * lifeFade * depthVis;
        if (max(outHdr.r, max(outHdr.g, outHdr.b)) <= 1.0e-4) {
            discard;
        }
        fragColor = vec4(max(stSanitize(outHdr), vec3(0.0)), 1.0);
        return;
    }

    // ── Style A (0.10 ~ 0.35)：近战连斩 / 展示拱桥轻柔断续蓝青星河流纱 + 双颗奔袭微彗星 ──
    float ends = smoothstep(0.05, 0.28, u) * (1.0 - smoothstep(0.66, 0.95, u));
    float twist = u * 10.0 - StTime * 2.8 + seed * ST_TAU;

    float yA = 0.26 * sin(twist);
    float yB = 0.26 * sin(twist + 2.55);
    float strandCyan = exp(-pow((signedV - yA) / 0.30, 2.0));
    float strandGold = exp(-pow((signedV - yB) / 0.28, 2.0));
    float silkGlow   = exp(-pow(across / 0.82, 2.0)) * (1.0 - across);

    // 真正有留白断续的星河波（波谷彻底降至 0，绝不连成一整条实心白铁丝）
    float waveRaw = sin(u * 9.5 - StTime * 2.4 + seed * ST_TAU) * 0.55
        + cos(u * 15.0 - StTime * 3.5 + seed * 11.3) * 0.45;
    float breath = smoothstep(0.06, 0.72, waveRaw);

    // 双颗错峰游走的精致流星彗头 + 纤柔蓝青彗尾
    float cometU1 = fract(StTime * 0.38 + seed);
    float du1 = cometU1 - u;
    if (du1 < -0.5) du1 += 1.0;
    float cometHead1 = exp(-pow((u - cometU1) / 0.015, 2.0)) * exp(-pow((signedV - yA) / 0.22, 2.0));
    float cometTail1 = smoothstep(0.24, 0.0, du1) * step(0.0, du1) * exp(-pow((signedV - yA) / 0.32, 2.0));

    float cometU2 = fract(StTime * 0.29 + seed + 0.53);
    float du2 = cometU2 - u;
    if (du2 < -0.5) du2 += 1.0;
    float cometHead2 = exp(-pow((u - cometU2) / 0.013, 2.0)) * exp(-pow((signedV - yB) / 0.20, 2.0));
    float cometTail2 = smoothstep(0.20, 0.0, du2) * step(0.0, du2) * exp(-pow((signedV - yB) / 0.28, 2.0));

    vec3 softSilk = (
        cRoyal * (silkGlow * 0.26 * breath)
        + cCyan * (strandCyan * 0.28 * breath + cometTail1 * 0.52)
        + cGold * (strandGold * 0.16 * breath + cometTail2 * 0.38)
    ) * energy;
    vec3 clampedSoft = stSoftKneeClamp(softSilk, 0.65);

    vec3 accentPin = (
        cWhite * (cometHead1 * 1.45 + cometHead2 * 0.95)
        + cCyan * (cometHead1 * 1.65 + cometTail1 * 0.32)
        + cGold * (cometHead2 * 1.35 + cometHead1 * 0.65)
    ) * energy;
    vec3 sharpCore = stSoftKneeClamp(accentPin, 0.24);

    vec3 outHdr = (clampedSoft + sharpCore) * ends * lifeFade * depthVis;
    if (max(outHdr.r, max(outHdr.g, outHdr.b)) <= 1.0e-4) {
        discard;
    }
    fragColor = vec4(max(stSanitize(outHdr), vec3(0.0)), 1.0);
}
