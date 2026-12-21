#version 150
#moj_import <annihilationbladeex:st_common.glsl>

// 实体切片蒸发 & 暗墨体素（Body Pass · 预乘 Alpha 写入共享 D24，彻底根治史莱姆双层叠加糊白！）
uniform sampler2D Sampler1; // R32F 场景深度
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in vec3 vBary;
flat in vec3 vEdgeHide;
in float vViewDist;
in float vSeed;
in float vErase;
in float vScanY;
flat in int vPartId;

out vec4 outColor;

const vec3 INK_CORE  = vec3(0.002, 0.0021, 0.0023);
const vec3 DARK_FACE = vec3(0.024, 0.025, 0.027);
const vec3 PORCELAIN = vec3(0.98, 0.985, 0.99);

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, clamp(screenUv, vec2(0.0005), vec2(0.9995)), 0.0).r;
    vec3 baryFw = max(fwidth(vBary), vec3(1.0e-4));
    float vFw = max(fwidth(vUv.y), 1.0e-4);

    float alphaIn = clamp(vColor.a, 0.0, 1.0);
    if (alphaIn <= 0.005) discard;
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.08) discard;

    if (vPartId == 0) {
        // 14 层精确水平切片蒸发（无论模型三角面多大，切口 100% 水平锐利）
        float layerF = vUv.y * 14.0;
        float layerIdx = floor(layerF);
        float layerFrac = fract(layerF);
        float sliceRim = 0.0;
        if (vErase > 0.005) {
            float lHash = stHash11(layerIdx * 17.3 + vSeed * 93.1);
            float tStart = (layerIdx / 14.0) * 0.42 + lHash * 0.16;
            float lp = clamp((vErase - tStart) / 0.44, 0.0, 1.0);
            if (lp >= 0.995) discard;
            float cutGap = abs(layerFrac - 0.5) * 2.0;
            if (cutGap > (1.0 - lp)) discard;
            float distEdge = abs(cutGap - (1.0 - lp));
            sliceRim = 1.0 - smoothstep(0.015, 0.14, distEdge);
        }

        // 硬件重心坐标极锐 1px 矩形棱线（隐藏对角线 vEdgeHide）
        vec3 bDist = vBary + vEdgeHide * 10.0;
        vec3 bLine = 1.0 - smoothstep(baryFw * 0.42, baryFw * 1.15, bDist);
        float wire = max(bLine.x, max(bLine.y, bLine.z));

        // 编目期上下扫掠的极细 1px 激光测绘线
        float scanLine = (1.0 - smoothstep(0.004, 0.004 + vFw * 1.4, abs(vUv.y - vScanY))) * (1.0 - vErase);

        // 微弱法线朝向分级（区分顶面/侧面，不失去剪影层次）
        vec3 n = normalize(vWorldNorm);
        float faceTone = clamp(n.y * 0.5 + 0.5, 0.0, 1.0) * 0.65 + abs(n.x) * 0.35;
        vec3 rgb = mix(INK_CORE, DARK_FACE, faceTone);
        // 编目微弱 45° 细斜纹
        float hatch = step(0.86, fract((vWorldRel.x + vWorldRel.y * 2.0 + AbTime * 0.2) * 10.0)) * 0.036;
        rgb += vec3(hatch);
        rgb = mix(rgb, PORCELAIN, clamp(max(wire * 0.82, max(scanLine * 0.90, sliceRim)), 0.0, 0.96));
        outColor = vec4(max(stSanitize(rgb * alphaIn), vec3(0.0)), alphaIn);
        return;
    }

    if (vPartId == 3) {
        // 暗墨体素残骸（与 HDR 瓷白粒子形成极简黑白碎块雨）
        vec3 bDist = vBary + vEdgeHide * 10.0;
        vec3 bLine = 1.0 - smoothstep(baryFw * 0.40, baryFw * 1.15, bDist);
        float wire = max(bLine.x, max(bLine.y, bLine.z));
        vec3 rgb = mix(vec3(0.002), vec3(0.60, 0.61, 0.62), wire * 0.68);
        outColor = vec4(rgb * alphaIn, alphaIn);
        return;
    }

    // partId 1/2 为细线，Body 层仅做极轻黑边衬底防亮背景发淡
    float across = abs(vUv.y - 0.5) * 2.0;
    float edge = 1.0 - smoothstep(0.65, 1.0, across);
    if (edge <= 0.01) discard;
    float a = edge * alphaIn * 0.55;
    outColor = vec4(vec3(0.0), a);
}
