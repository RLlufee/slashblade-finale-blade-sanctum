#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_hud.glsl>

// =================================================================================================
// SE 4「曲率撕裂」领域赤道 144 刻度双轨游标环 × 4 方位悬浮度规锚桩片元着色器（Step 6.1）
//   - RingParams.x = 0: body 极夜暗核托底（写共享 D24 深度，正午晴空背景仍清晰勾勒天文精密构件）
//   - RingParams.x = 1: hdrGeo 线性 HDR 自发光层（读共享 D24 自遮挡，阿库别瑞前蓝/后红双极相位微染 + 天文星金刻度）
//   - vColor.r = dipoleNorm(0..1: 0=后缘红移, 0.5=赤道过渡, 1=前缘蓝移)
//   - vColor.g = partKind(0.0~0.33=赤道双轨游标环, 0.34~0.66=方位悬浮度规锚桩, 0.67~1.0=外轨扫描读头)
//   - vColor.b = expandReveal(0..1)
//   - vColor.a = localAlpha(0..1)
// =================================================================================================
uniform sampler2D Sampler0; // R32F 纯净场景深度
uniform sampler2D Sampler1; // 3D 浮雕法阵 ReliefMeta

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams; // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 RingParams;   // x=passMode(0=body,1=hdr), y=totalAlpha(0..1), z=camInside(0或1), w=0
uniform vec4 BladePhase;   // x=phase(0..1), y=relicPulse, z=0, w=0

in vec4 vColor;
in vec2 vUv;
in vec3 vNormalWorld;
in vec3 vWorldRel;
in float vViewDist;

out vec4 fragColor;

void main() {
    float totalAlpha = stSaturate(RingParams.y) * stSaturate(vColor.a);
    if (totalAlpha <= 0.002) {
        discard;
    }

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneDepth = texture(Sampler0, screenUv).r;
    float sceneT = stSceneDistance(sceneDepth, screenUv, InvProj);
    // 柔和场景深度截断（0.45m 软穿插防方块切面锯齿）
    float softDepth = stSaturate((sceneT - vViewDist + 0.35) / 0.65);
    if (softDepth <= 0.002) {
        discard;
    }
    if (ReliefParams.z > 0.5) {
        vec4 rMeta = texture(Sampler1, screenUv * ReliefParams.xy);
        if (rMeta.r < vViewDist - 0.12 && rMeta.g < 0.85) {
            softDepth *= rMeta.g;
        }
    }

    // 相机贴近构件时柔和淡出，杜绝近距穿模挡准星
    float nearFade = smoothstep(0.65, 2.4, vViewDist);
    float insideScale = (RingParams.z > 0.5) ? 0.72 : 1.0;

    float phase = stSaturate(BladePhase.x);
    vec3 cAbyss  = stPhaseAbyss(phase);
    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);
    vec3 cRed    = mix(vec3(1.00, 0.22, 0.38), vec3(0.84, 0.20, 0.96), 0.26);

    // 阿库别瑞双极相位色彩：前缘蓝移 / 后缘绯红移
    float dipole = vColor.r * 2.0 - 1.0;
    vec3 dipoleCol = mix(cViolet, cCyan, smoothstep(-0.2, 0.72, dipole));
    dipoleCol = mix(dipoleCol, cRed, (1.0 - smoothstep(-0.72, 0.2, dipole)) * 0.86);

    vec3 viewDir = normalize(-vWorldRel + vec3(1.0e-5));
    float ndv = stSaturate(abs(dot(normalize(vNormalWorld), viewDir)));
    vec3 irid = stThinFilmIridescence6Band(ndv, 360.0 + 120.0 * dipole, 1.38);

    // 解析像素脚印抗锯齿，远距保细线防闪烁
    float fp = stAnalyticFootprint(vViewDist, OutSize.y, 1.0, max(ndv, 0.25));
    float partKind = vColor.g;

    float bodyCov = 0.0;
    vec3 hdrCol = vec3(0.0);

    if (partKind < 0.34) {
        // 部件 0：领域赤道悬浮双轨 144 刻度天文游标环（vUv.x ∈ [0,1] 环周角，vUv.y ∈ [0,1] 环宽）
        float y = vUv.y * 2.0 - 1.0;
        float absY = abs(y);
        float edgeMask = 1.0 - smoothstep(0.82, 1.0, absY);

        // 双轨锐利边界轨 + 中心 144 细游标刻度 + 12 宫星金主刻度
        float outerRail = stAaStrokeFp(abs(absY - 0.78), 0.075, fp * 0.9);
        float innerRail = stAaStrokeFp(abs(absY - 0.30), 0.045, fp * 0.9);

        float t144 = abs(fract(vUv.x * 144.0 + StTime * 0.04) - 0.5);
        float tick144 = (1.0 - smoothstep(0.08, 0.22, t144)) * smoothstep(0.25, 0.38, absY) * (1.0 - smoothstep(0.70, 0.80, absY));

        float t12 = abs(fract(vUv.x * 12.0 + StTime * 0.04) - 0.5);
        float tick12 = (1.0 - smoothstep(0.025, 0.075, t12)) * (1.0 - smoothstep(0.84, 0.94, absY));

        // 沿环对向疾驰的双扫描游标读头
        float hA = abs(fract(vUv.x - StTime * 0.14) - 0.5);
        float hB = abs(fract(vUv.x + StTime * 0.11 + 0.5) - 0.5);
        float headPulse = (exp(-hA * hA * 900.0) + exp(-hB * hB * 1100.0) * 0.72) * edgeMask;

        bodyCov = edgeMask * (0.28 + 0.42 * max(outerRail, tick12)) * totalAlpha * softDepth * nearFade * insideScale;
        hdrCol = dipoleCol * (outerRail * 0.95 + innerRail * 0.45 + tick144 * 0.52)
               + cGold * (tick12 * 1.45 + innerRail * 0.25)
               + mix(dipoleCol, irid, 0.45) * (edgeMask * 0.14)
               + mix(dipoleCol, cWhite, 0.72) * (headPulse * 2.85);
    } else if (partKind < 0.67) {
        // 部件 1：4 方位悬浮度规锚桩（菱形精密天文标柱，内置垂向刻度与核心晶体脊）
        float u = vUv.x * 2.0 - 1.0;
        float v = vUv.y;
        float diamondFade = smoothstep(0.0, 0.14, v) * (1.0 - smoothstep(0.86, 1.0, v));
        float spine = exp(-u * u * 18.0) * diamondFade;
        float rim = stAaStrokeFp(abs(abs(u) - 0.82), 0.10, fp) * diamondFade;
        float rungs = (1.0 - smoothstep(0.10, 0.26, abs(fract(v * 14.0 - StTime * 0.35) - 0.5))) * (1.0 - smoothstep(0.55, 0.80, abs(u))) * diamondFade;
        float coreNode = exp(-pow((v - 0.5) * 5.2, 2.0) - u * u * 10.0);

        bodyCov = diamondFade * (0.48 + 0.35 * rim) * totalAlpha * softDepth * nearFade;
        hdrCol = mix(dipoleCol, cWhite, 0.48) * (spine * 1.55 + coreNode * 2.4)
               + cGold * (rim * 1.15 + rungs * 0.85)
               + irid * (rim * 0.35);
    } else {
        // 部件 2：外环高能游标节点（精锐点状星芒载体）
        vec2 q = vUv * 2.0 - 1.0;
        float r = length(q);
        float core = exp(-r * r * 12.0);
        float crossS = exp(-abs(q.y) * 14.0 - abs(q.x) * 2.2) + exp(-abs(q.x) * 14.0 - abs(q.y) * 2.2);
        bodyCov = (1.0 - smoothstep(0.20, 0.95, r)) * 0.45 * totalAlpha * softDepth * nearFade;
        hdrCol = mix(cGold, cWhite, 0.62) * (core * 2.6 + crossS * 1.1) + dipoleCol * (exp(-r * 3.0) * 0.45);
    }

    if (RingParams.x < 0.5) {
        if (bodyCov <= 0.002) {
            discard;
        }
        vec3 darkBody = cAbyss * (1.2 + 0.4 * ndv) + dipoleCol * 0.035;
        fragColor = vec4(darkBody * bodyCov, bodyCov);
    } else {
        vec3 outHdr = hdrCol * (totalAlpha * softDepth * nearFade * insideScale);
        // 软膝盖钳位：保持精密刻度纤毫毕现绝不糊成白团
        outHdr = outHdr / (vec3(1.0) + outHdr * 0.16);
        fragColor = vec4(max(stSanitize(outHdr), vec3(0.0)), 1.0);
    }
}
