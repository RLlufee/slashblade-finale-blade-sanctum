#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// 全分辨率星海骨架 4 形态着色器（Step 3.8 · P1 针尖免膝盖 + P6 3股螺旋编织丝/彗星头/冲击环/星结）
//   - Style A (<0.35)：3 股螺旋编织光丝（星白针尖芯绕过软膝盖直达 5~9 HDR + 冰青/星金螺旋副丝 + 奔跑彗星头）；
//   - Style B (0.35~0.60)：幻影剑破空光锥（尖端白热脊免膝盖，外层柔晕稳控）；
//   - Style C (0.60~0.80)：幻影剑命中 3D 双层电离冲击环；
//   - Style D (>=0.80)：模式 A 连斩接缝「星结」与诞生织梭头 8 芒钻石闪辉。
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 场景深度
uniform sampler2D Sampler1; // 3D 浮雕法阵 RGBA32F ReliefMeta

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams; // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 BladePhase;   // x=phase(0..1), y=relicPulse, z=0, w=0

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
        vec4 rMeta = texture(Sampler1, rUv);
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
    float signedV = (v - 0.5) * 2.0; // [-1, +1]
    float across = abs(signedV);     // 0=轴心, 1=外沿
    float style = vertexColor.g;
    float energy = max(vertexColor.b * 2.0, 0.25);
    float seed = vertexColor.a;
    float phase = stSaturate(BladePhase.x);

    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);

    // ── Style D (>= 0.80)：模式 A 连斩接缝「星结」/ 织梭诞生炽亮星头 ──
    if (style >= 0.80) {
        vec2 p = vec2(u - 0.5, v - 0.5) * 2.0;
        float r = length(p);
        if (r > 1.0) {
            discard;
        }
        float radEnv = (1.0 - smoothstep(0.55, 1.0, r));
        float corePin = exp(-r * r * 72.0);
        // 锐利 4 芒长星针 + 内旋天文星金微环
        float rayH = exp(-abs(p.y) * 26.0 - abs(p.x) * 3.4);
        float rayV = exp(-abs(p.x) * 26.0 - abs(p.y) * 3.4);
        float rays = (rayH + rayV) * radEnv;
        float ringR = exp(-pow((r - 0.34) / 0.045, 2.0)) * (0.72 + 0.28 * sin(stSafeAtan(p.y, p.x) * 6.0 - StTime * 8.0 + seed * ST_TAU));
        float softHalo = exp(-r * r * 5.5) * radEnv;

        vec3 haloCol = stSoftKneeClamp((cCyan * softHalo * 1.15 + cViolet * softHalo * 0.65 + cGold * ringR * 1.35) * energy, 0.24);
        // 针尖星核与星芒脊绕过云体软膝盖，直达 6~10 HDR 触发电影横向星芒
        vec3 pinCol = stSoftKneeClamp((cWhite * (corePin * 7.5 + rays * 3.8) + cGold * (corePin * 2.2) + cCyan * (rays * 2.4)) * energy, 0.06);
        vec3 outHdr = (haloCol + pinCol) * lifeFade * depthVis;
        fragColor = vec4(max(stSanitize(outHdr), vec3(0.0)), 1.0);
        return;
    }

    // ── Style C (0.60 ~ 0.80)：幻影剑命中 3D 双层电离冲击环 ──
    if (style >= 0.60) {
        // v=0 内缘 → v=1 外缘；u=0..1 环周方位角
        float outerRing = exp(-pow((v - 0.84) / 0.075, 2.0));
        float innerRing = exp(-pow((v - 0.42) / 0.095, 2.0));
        float outerNeedle = exp(-pow((v - 0.85) / 0.025, 2.0));
        float notches = 0.72 + 0.28 * cos(u * 24.0 * ST_PI - StTime * 14.0 + seed * ST_TAU);
        float arcBreak = smoothstep(0.10, 0.55, 0.5 + 0.5 * sin(u * 6.0 * ST_PI + seed * ST_TAU));
        float radialFade = smoothstep(0.0, 0.16, v) * (1.0 - smoothstep(0.92, 1.0, v));

        vec3 softRing = stSoftKneeClamp((cCyan * outerRing * 1.45 + cViolet * innerRing * 1.05 * arcBreak + cGold * innerRing * 0.55) * notches * energy, 0.22);
        vec3 hotEdge = stSoftKneeClamp((cWhite * outerNeedle * 5.6 + cCyan * outerNeedle * 2.8) * notches * energy, 0.07);
        vec3 outHdr = (softRing + hotEdge) * radialFade * lifeFade * depthVis;
        fragColor = vec4(max(stSanitize(outHdr), vec3(0.0)), 1.0);
        return;
    }

    // ── Style B (0.35 ~ 0.60)：幻影剑破空光锥 / 高速星轨尾针 ──
    if (style >= 0.35) {
        float headTaper = smoothstep(0.0, 0.22, u) * (1.0 - smoothstep(0.92, 1.0, u));
        float coneRing = exp(-pow((u - 0.80) / 0.075, 2.0));
        float coreNeedle = exp(-pow(across / 0.09, 2.0));
        float outerAura = exp(-pow(across / 0.58, 2.0)) * (1.0 - across);
        float pulse = 0.74 + 0.26 * sin(u * 24.0 - StTime * 18.0 + seed * ST_TAU);

        vec3 auraCol = stSoftKneeClamp(
            (cCyan * outerAura * (1.05 + 0.80 * coneRing) * pulse + cViolet * outerAura * 0.52 * (1.0 - u)) * energy,
            0.24
        );
        vec3 pinCol = stSoftKneeClamp(
            (cWhite * coreNeedle * (3.6 + 3.0 * coneRing) + cGold * coneRing * coreNeedle * 2.2) * energy,
            0.07
        );
        vec3 outHdr = (auraCol + pinCol) * headTaper * lifeFade * depthVis;
        fragColor = vec4(max(stSanitize(outHdr), vec3(0.0)), 1.0);
        return;
    }

    // ── Style A (< 0.35)：3 股流动宝石星链（冰青/电紫/星金螺旋交织 + 断续星尘呼吸节 + 奔跑彗星头，告别死硬白铁丝） ──
    float ends = smoothstep(0.0, 0.095, u) * (1.0 - smoothstep(0.905, 1.0, u));
    float twist = u * 18.0 - StTime * 5.2 + seed * ST_TAU;

    // 3 股相位互错 120° 的立体螺旋编织丝（沿横截面 signedV 交织）
    float y0 = 0.22 * sin(twist);
    float y1 = 0.30 * sin(twist + 2.0943951);
    float y2 = 0.30 * sin(twist + 4.1887902);
    float z0 = 0.58 + 0.42 * cos(twist);
    float z1 = 0.58 + 0.42 * cos(twist + 2.0943951);
    float z2 = 0.58 + 0.42 * cos(twist + 4.1887902);

    float strandWhitePin = exp(-pow((signedV - y0) / 0.042, 2.0)) * z0;
    float strandCyan     = exp(-pow((signedV - y1) / 0.092, 2.0)) * z1;
    float strandGoldVio  = exp(-pow((signedV - y2) / 0.088, 2.0)) * z2;
    float outerSilk      = exp(-pow(across / 0.68, 2.0)) * (1.0 - across);

    // 沿轨流动的星尘波节调制（让边缘呈活体流光星链而非僵直实心铁丝）
    float chainBreath = 0.36 + 0.64 * stSafePow(0.5 + 0.5 * sin(u * 14.0 - StTime * 4.2 + seed * ST_TAU), 1.6);

    // 奔跑彗星头（沿轨迹高速奔袭的炽亮彗头 + 拖尾电离流）
    float cometU = fract(StTime * 0.56 + seed);
    float duComet = cometU - u;
    if (duComet < -0.5) {
        duComet += 1.0;
    }
    float cometHead = exp(-pow((u - cometU) / 0.022, 2.0)) * exp(-pow((signedV - y0) / 0.14, 2.0));
    float cometTail = smoothstep(0.24, 0.0, duComet) * step(0.0, duComet) * exp(-pow((signedV - y0) / 0.18, 2.0));

    float flowWave = stSafePow(0.5 + 0.5 * cos(u * 12.0 - StTime * 7.2 + seed * ST_TAU), 5.0);
    float microTicks = smoothstep(0.82, 0.97, cos(u * 48.0 * ST_PI - StTime * 11.0)) * exp(-pow((across - 0.28) / 0.10, 2.0));

    // P1 拆离：高饱和冰青/电紫/星金副丝温柔贴合银河边缘；仅波峰针尖与奔跑彗星头绽放星白耀辉
    vec3 softLayer = cCyan * (strandCyan * (0.72 + 0.50 * flowWave) * chainBreath + outerSilk * 0.20 + cometTail * 1.10)
        + mix(cViolet, cGold, 0.42) * (strandGoldVio * (0.78 + 0.46 * flowWave) * chainBreath + microTicks * 0.80)
        + cViolet * (outerSilk * 0.48 * chainBreath);
    vec3 clampedSoft = stSoftKneeClamp(softLayer * energy, 0.30);

    vec3 needleLayer = cCyan * (strandWhitePin * (1.25 + 1.15 * flowWave) * chainBreath + cometHead * 4.2)
        + cViolet * (strandWhitePin * 0.65 * chainBreath + cometHead * 1.45)
        + cWhite * (strandWhitePin * (0.45 + 1.05 * flowWave) * chainBreath + cometHead * 5.0)
        + cGold * (cometHead * 2.10 + strandWhitePin * flowWave * 1.05);
    vec3 sharpCore = stSoftKneeClamp(needleLayer * energy, 0.075);

    vec3 outHdr = (clampedSoft + sharpCore) * ends * lifeFade * depthVis;
    fragColor = vec4(max(stSanitize(outHdr), vec3(0.0)), 1.0);
}
