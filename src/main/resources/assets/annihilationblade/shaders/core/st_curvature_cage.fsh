#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_hud.glsl>

// =================================================================================================
// SE 4「曲率撕裂」双交叉倾斜自旋 3D 约束环片元着色器（Step 6.2 · 共享 D24 硬件前后自遮挡）
//   - body (CageParams.x < 0.5)：写入共享 D24 深度与极夜暗核环体，两道交叉环互穿绝对立体无乱序；
//   - hdr  (CageParams.x > 0.5)：读共享 D24 自遮挡，绘制 4 段离散应力充能弧（1→4 层切伦科夫青→电紫
//     →天文星金白热）、72 精密刻度、双对向高速读头、6 波长薄膜镀膜与束缚锁扣核心！
// =================================================================================================
uniform sampler2D Sampler0; // R32F 纯净场景深度
uniform sampler2D Sampler1; // 3D 浮雕法阵 ReliefMeta

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams; // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 CageParams;   // x=passMode(0=body,1=hdr), y=totalAlpha(0..1), z=0, w=0
uniform vec4 BladePhase;   // x=phase(0..1), y=relicPulse, z=0, w=0

in vec4 vColor;
in vec2 vUv;
in vec2 vAux;
in vec3 vNormalWorld;
in vec3 vWorldRel;
in float vViewDist;

out vec4 fragColor;

void main() {
    float alpha = stSaturate(CageParams.y) * stSaturate(vColor.a);
    if (alpha <= 0.002) {
        discard;
    }

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneDepth = texture(Sampler0, screenUv).r;
    float sceneT = stSceneDistance(sceneDepth, screenUv, InvProj);
    // 与目标躯体及世界方块自然前后环抱遮挡
    float softDepth = stSaturate((sceneT - vViewDist + 0.16) / 0.28);
    if (softDepth <= 0.004) {
        discard;
    }
    if (ReliefParams.z > 0.5) {
        vec4 rMeta = texture(Sampler1, screenUv * ReliefParams.xy);
        if (rMeta.r < vViewDist - 0.10 && rMeta.g < 0.85) {
            softDepth *= rMeta.g;
        }
    }

    float strain = stSaturate(vColor.r);
    float partKind = vColor.g;
    float pinch = stSaturate(vColor.b);
    float subP = stSaturate(vAux.x);
    float seed = vAux.y;
    float phase = stSaturate(BladePhase.x);

    vec3 cAbyss  = stPhaseAbyss(phase);
    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);

    vec3 stressCol = mix(cCyan, cViolet, smoothstep(0.15, 0.72, strain));
    stressCol = mix(stressCol, mix(cGold, cWhite, 0.58), smoothstep(0.68, 1.0, strain));
    stressCol = mix(stressCol, cWhite, pinch * 0.75);

    vec3 viewDir = normalize(-vWorldRel + vec3(1.0e-5));
    float ndv = stSaturate(abs(dot(normalize(vNormalWorld), viewDir)));
    vec3 irid = stThinFilmIridescence6Band(ndv, 350.0 + 140.0 * strain, 1.38);
    float fp = stAnalyticFootprint(vViewDist, OutSize.y, 1.0, max(ndv, 0.24));

    float bodyCov = 0.0;
    vec3 hdrCol = vec3(0.0);

    if (partKind < 0.5) {
        // 部件 0：倾斜交叉自旋 3D 约束环（vUv.x=周向0..1, vUv.y=环宽0..1）
        float y = vUv.y * 2.0 - 1.0;
        float absY = abs(y);
        float edgeMask = 1.0 - smoothstep(0.84, 1.0, absY);

        float outerRail = stAaStrokeFp(abs(absY - 0.82), 0.085, fp * 1.1);
        float innerTrack = stAaStrokeFp(abs(absY - 0.28), 0.055, fp * 1.1);

        // 72 精密天文游标细刻度
        float t72 = abs(fract(vUv.x * 72.0) - 0.5);
        float tick72 = (1.0 - smoothstep(0.08, 0.24, t72)) * smoothstep(0.28, 0.42, absY) * (1.0 - smoothstep(0.72, 0.84, absY));

        // 4 段离散应力充能弧（每段占 90° 并留 6° 精密隔离槽，逐层点燃！）
        float segIdx = floor(vUv.x * 4.0);
        float segLocal = fract(vUv.x * 4.0);
        float segGap = smoothstep(0.035, 0.075, segLocal) * (1.0 - smoothstep(0.925, 0.965, segLocal));
        float litThreshold = (segIdx + 0.5) / 4.0;
        float segLit = smoothstep(litThreshold - 0.14, litThreshold - 0.02, strain + 0.08);
        float chargeBand = (1.0 - smoothstep(0.22, 0.36, absY)) * segGap;

        // 双对向高速扫掠读头（随应力加速，临坍缩白热爆发）
        float spd = 0.45 + 0.95 * strain + 1.8 * pinch;
        float h1 = abs(fract(vUv.x - StTime * spd + seed) - 0.5);
        float h2 = abs(fract(vUv.x + StTime * (spd * 0.78) + seed + 0.5) - 0.5);
        float heads = (exp(-h1 * h1 * 480.0) + exp(-h2 * h2 * 640.0) * 0.75) * edgeMask;

        // 临满层高频共振微脉动
        float resonance = (strain > 0.72) ? (0.85 + 0.30 * sin(StTime * 28.0 + seed * ST_TAU)) : 1.0;

        bodyCov = edgeMask * (0.62 + 0.32 * max(outerRail, chargeBand)) * softDepth * alpha;
        hdrCol = mix(cCyan * 0.55, stressCol, 0.45 + 0.55 * segLit) * (outerRail * 1.15 + tick72 * 0.58)
               + stressCol * (chargeBand * (0.20 + 1.45 * segLit) * resonance + innerTrack * 0.42)
               + mix(stressCol, cWhite, 0.72) * (heads * (2.2 + 1.8 * strain + 2.5 * pinch))
               + irid * (edgeMask * (0.18 + 0.25 * (1.0 - ndv)));
        // 下一次叠层临近时微亮内轨提示
        hdrCol += cGold * (innerTrack * subP * 0.55 * segGap);
    } else {
        // 部件 1：4 方位径向束缚锁扣（菱形装甲卡扣 + 炽白锁芯）
        vec2 q = vUv * 2.0 - 1.0;
        float manhattan = abs(q.x) + abs(q.y);
        float mask = 1.0 - smoothstep(0.86, 1.0, manhattan);
        float rim = stAaStrokeFp(abs(manhattan - 0.80), 0.09, fp * 1.1);
        float core = exp(-dot(q, q) * 7.5);
        bodyCov = mask * 0.85 * softDepth * alpha;
        hdrCol = cGold * (rim * 1.35) + mix(stressCol, cWhite, 0.65) * (core * (2.1 + 1.9 * strain)) + irid * (rim * 0.35);
    }

    if (CageParams.x < 0.5) {
        if (bodyCov <= 0.01) {
            discard;
        }
        vec3 darkRing = cAbyss * 1.25 + stressCol * 0.04;
        fragColor = vec4(darkRing * bodyCov, bodyCov);
    } else {
        vec3 outHdr = hdrCol * (softDepth * alpha);
        outHdr = outHdr / (vec3(1.0) + outHdr * 0.15);
        fragColor = vec4(max(stSanitize(outHdr), vec3(0.0)), 1.0);
    }
}
