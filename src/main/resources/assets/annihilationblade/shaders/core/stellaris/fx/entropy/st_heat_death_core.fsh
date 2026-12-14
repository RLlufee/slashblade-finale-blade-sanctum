#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_hud.glsl>

// =================================================================================================
// SE 1 满层「热寂归零」心脏 4/8 芒解析衍射星芒 × 水平熵灭视界薄盘片元着色器（Step 4.2）
//   - 共享 D24 硬件深度 + SceneDepth/ReliefMeta 软遮挡 + 四阶线性 HDR 动态范围纪律：
//       Part 0: 水平「熵灭视界薄盘」（极夜深靛真空底盘 + 双层超薄冰白冲击锋 + 36 刻度径向冰裂微纹 + 6 波长薄膜冷虹）
//       Part 1: 心脏 4 芒 + 8 芒解析衍射星芒（水平主芒衔接变形星芒 + 45° 副芒 + 针尖白热奇点核 HDR 6~11）
//       Part 2: 纵轴极地冰针射线（垂直贯穿视界薄盘的冷冽针芒，拉满三维空间立体纵深）
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 共享场景深度
uniform sampler2D Sampler1; // 3D 浮雕法阵 RGBA32F ReliefMeta

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams; // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 CoreParams;   // x=passMode(0=body, 1=hdr), y=energyScale, z=depthBiasNdc, w=0
uniform vec4 BladePhase;   // x=phase(0..1), y=relicPulse, z=0, w=0

in vec4 vertexColor;
in vec2 texCoord0;
in vec3 vRelPos;
in vec3 vWorldNormal;
in vec2 vMeta;
flat in int vPartType;

out vec4 fragColor;

void main() {
    // ── 所有导数严格置于 discard 与动态分支之前（零 GLSL UB） ──
    float fragDist = max(length(vRelPos), 0.04);
    vec3 rayDir = vRelPos / fragDist;
    float absNdotV = max(abs(dot(normalize(vWorldNormal), rayDir)), 0.14);
    float uvPx = clamp(max(length(dFdx(texCoord0)), length(dFdy(texCoord0))) * (1.75 / sqrt(absNdotV)), 0.0012, 0.10);

    float alpha = stSaturate(vertexColor.a);
    if (alpha <= 0.004) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(screenUv * vec2(depthDim)), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    float sceneDist = stSceneDistance(sceneDepth, screenUv, InvProj);
    float softMargin = (vPartType == 0) ? 0.18 : 0.24;
    float depthVis = stSaturate((sceneDist - fragDist + 0.10) / softMargin);

    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = texture(Sampler1, rUv);
        if (rMeta.r < 5.0e5) {
            float behind = smoothstep(rMeta.r - 0.08, rMeta.r + 0.12, fragDist);
            depthVis *= mix(1.0, stSaturate(rMeta.g), behind);
        }
    }
    if (depthVis <= 0.004) {
        discard;
    }

    bool hdrPass = CoreParams.x >= 0.5;
    float energyScale = max(CoreParams.y, 0.25);
    float phase = stSaturate(BladePhase.x);
    float prog = stSaturate(vertexColor.r);
    float flash = stSaturate(vertexColor.g);
    float seed01 = vertexColor.b;
    float spinAng = vMeta.x;
    float extra = vMeta.y;

    vec3 phAbyss  = stPhaseAbyss(phase);
    vec3 phCyan   = stPhaseNebulaCyan(phase);
    vec3 phViolet = stPhaseNebulaViolet(phase);
    vec3 phGold   = stPhaseAstroGold(phase);
    vec3 phWhite  = stPhaseStarWhite(phase);
    vec3 iceCyan  = mix(vec3(0.08, 0.90, 1.00), phCyan, 0.45);
    vec3 irid     = stThinFilmIridescence6Band(absNdotV, 350.0 + 180.0 * seed01 + 140.0 * prog, 1.38);

    vec2 p = texCoord0 * 2.0 - 1.0;

    // ═══════════════════════════════ Part 0：水平「熵灭视界薄盘」 ═══════════════════════════════
    if (vPartType == 0) {
        float r = length(p);
        if (r > 1.0) {
            discard;
        }
        float ang = stSafeAtan(p.y, p.x);
        float frontR = mix(0.24, 0.94, prog);
        float trailWidth = mix(0.22, 0.09, prog);

        if (!hdrPass) {
            // 极夜深靛真空暗核底环：确保正午强光下视界薄盘切面极其凌厉
            float band = exp(-pow((r - frontR * 0.88) / max(trailWidth * 0.85, 0.05), 2.0));
            float innerDisc = (1.0 - smoothstep(frontR * 0.15, frontR * 0.98, r)) * (0.48 * (1.0 - prog * 0.68));
            float darkMask = max(band * 0.82, innerDisc);
            float outA = stSaturate(darkMask * alpha * depthVis);
            if (outA <= 0.004) {
                discard;
            }
            vec3 abyssCol = phAbyss * 1.9 + iceCyan * (0.018 + 0.032 * flash);
            fragColor = vec4(stSanitize(abyssCol * outA), outA);
            return;
        }

        // 外缘双层锋锐冲击环 + 36 刻度径向冰裂微纹 + 12 宫星金游标微点
        float outerSharp = stAaStrokeFp(abs(r - frontR), mix(0.022, 0.008, prog), uvPx);
        float innerEcho = stAaStrokeFp(abs(r - frontR * 0.78), 0.008, uvPx) * (1.0 - prog * 0.55);
        float ticks36 = stDashedRingFp(p, frontR * 0.88, 0.012, 36.0, spinAng, uvPx);
        float ticks12 = stDashedRingFp(p, frontR * 0.64, 0.009, 12.0, -spinAng * 0.65, uvPx);

        // 径向冷冻等离子细丝
        float radialNoise = stNoise2(vec2(ang * 4.5 + spinAng, r * 6.5 - prog * 4.0) + seed01 * 7.0);
        float radialBand = exp(-pow((r - frontR * 0.91) / max(trailWidth, 0.045), 2.0)) * (0.35 + 0.65 * radialNoise);
        float centerGlow = exp(-r * r * 14.0) * (0.45 + 1.15 * flash) * (1.0 - prog * 0.85);

        vec3 baseFill = iceCyan * (radialBand * 0.95 + ticks36 * 0.62 + innerEcho * 0.75)
            + mix(phViolet, irid, 0.55) * (radialBand * 0.52 + outerSharp * 0.65)
            + phGold * (ticks12 * 0.78);
        baseFill = stSoftKneeClamp(baseFill * (0.85 + 0.65 * flash), 0.28);

        // <3% 稀疏针尖高能锋线直入 Bloom 与变形星芒
        vec3 spikes = phWhite * (outerSharp * (3.6 + 4.2 * flash) + centerGlow * 4.8 + innerEcho * flash * 2.2);
        vec3 emit = (baseFill + spikes) * energyScale * alpha * depthVis;
        fragColor = vec4(stSanitize(emit), 0.0);
        return;
    }

    // ═══════════════════════════════ Part 1：心脏 4 芒 + 8 芒解析衍射星芒 ═══════════════════════════════
    if (vPartType == 1) {
        float r = length(p);
        if (r > 1.0) {
            discard;
        }
        if (!hdrPass) {
            // 极克制暗心对比衬底（仅包裹核心 25% 半径，凸显白热奇点）
            float coreDark = exp(-r * r * 16.0) * 0.52 * (0.45 + 0.55 * flash);
            float outA = stSaturate(coreDark * alpha * depthVis);
            if (outA <= 0.004) {
                discard;
            }
            fragColor = vec4(stSanitize(phAbyss * 1.8 * outA), outA);
            return;
        }

        // 主 4 芒（水平主芒刻意拉长衔接水平变形星芒，垂直芒锐利）
        float horizRay = exp(-abs(p.y) * (36.0 + 18.0 * prog)) * exp(-abs(p.x) * (1.9 + 1.2 * prog));
        float vertRay  = exp(-abs(p.x) * (42.0 + 20.0 * prog)) * exp(-abs(p.y) * (3.2 + 1.4 * prog));
        // 45° 旋转副 4 芒构成精密 8 芒衍射星芒
        vec2 p45 = stRot2(0.78539816 + spinAng * 0.12) * p;
        float diagA = exp(-abs(p45.y) * (54.0 + 22.0 * prog)) * exp(-abs(p45.x) * (4.6 + 1.8 * prog));
        float diagB = exp(-abs(p45.x) * (54.0 + 22.0 * prog)) * exp(-abs(p45.y) * (4.6 + 1.8 * prog));
        float star4 = horizRay * 1.25 + vertRay * 0.95;
        float star8 = (diagA + diagB) * 0.68;

        // 中心衍射艾里环（Airy Ring）+ 极点白热奇点核
        float airyRing = stAaStrokeFp(abs(r - mix(0.11, 0.34, prog)), 0.010, uvPx) * (0.55 + 0.85 * flash);
        float halo = exp(-r * r * 10.5) * (0.55 + 0.75 * flash);
        float needleCore = exp(-r * r * 95.0) * (1.0 + 1.4 * flash);

        // 严格边缘归零，杜绝任何公告板方框边界
        float edgeMask = 1.0 - smoothstep(0.68, 1.0, r);
        vec3 baseFill = iceCyan * ((star4 * 0.55 + star8 * 0.75 + halo * 0.65) * edgeMask)
            + mix(phViolet, irid, 0.55) * ((star8 * 0.65 + airyRing * 1.15) * edgeMask);
        baseFill = stSoftKneeClamp(baseFill, 0.28);

        // <2% 面积针尖白核（HDR 6~11）精准点亮 6 级 Bloom 与水平变形星芒
        vec3 spikes = phWhite * ((needleCore * 8.5 + horizRay * (2.6 + 3.8 * flash) + vertRay * (2.1 + 2.6 * flash) + star8 * 1.45) * edgeMask);
        vec3 emit = (baseFill + spikes) * energyScale * alpha * depthVis;
        fragColor = vec4(stSanitize(emit), 0.0);
        return;
    }

    // ═══════════════════════════════ Part 2：纵轴极地冰针射线 ═══════════════════════════════
    if (!hdrPass) {
        discard;
    }
    float uAbs = abs(p.x);
    float vAbs = abs(p.y);
    float widthProfile = mix(0.055, 0.018, stSaturate(vAbs * 1.1));
    float beamCore = exp(-pow(uAbs / max(widthProfile, 0.01), 2.0));
    float beamHalo = exp(-pow(uAbs / max(widthProfile * 3.4, 0.03), 2.0));
    float vFade = (1.0 - smoothstep(0.55, 1.0, vAbs)) * (1.0 - prog * 0.45);
    float pulse = 0.78 + 0.22 * sin(p.y * 24.0 - StTime * 18.0 + extra * ST_TAU);

    vec3 baseFill = stSoftKneeClamp(mix(iceCyan, phViolet, vAbs * 0.55) * (beamHalo * vFade * 0.92 * pulse), 0.28);
    vec3 spikes = phWhite * (beamCore * vFade * (3.2 + 3.4 * flash));
    vec3 emit = (baseFill + spikes) * energyScale * alpha * depthVis;
    fragColor = vec4(stSanitize(emit), 0.0);
}
