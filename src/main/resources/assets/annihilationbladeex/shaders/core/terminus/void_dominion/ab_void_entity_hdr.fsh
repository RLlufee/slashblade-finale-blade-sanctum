#version 150
#moj_import <annihilationbladeex:st_common.glsl>

// 实体切片蒸发 & CAD 角标/引线/删除线（HDR Pass · 加法混合，读取 D24 不写深度）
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

const vec3 SILVER_EMIT = vec3(0.84, 0.85, 0.86);
const vec3 WHITE_EMIT  = vec3(0.98, 0.985, 0.99);

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, clamp(screenUv, vec2(0.0005), vec2(0.9995)), 0.0).r;
    vec3 baryFw = max(fwidth(vBary), vec3(1.0e-4));
    float vFw = max(fwidth(vUv.y), 1.0e-4);

    float alphaIn = clamp(vColor.a, 0.0, 1.0);
    if (alphaIn <= 0.005) discard;
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.09) discard;

    vec3 emit = vec3(0.0);
    if (vPartId == 0) {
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
            sliceRim = 1.0 - smoothstep(0.012, 0.12, abs(cutGap - (1.0 - lp)));
        }

        // 受控锐利 1px 模型棱线（0.76 绝不糊白成灯泡！）+ 细激光扫描线 + 切片高能白炽刃
        vec3 bDist = vBary + vEdgeHide * 10.0;
        vec3 bLine = 1.0 - smoothstep(baryFw * 0.38, baryFw * 1.05, bDist);
        float wire = max(bLine.x, max(bLine.y, bLine.z));
        float scanLine = (1.0 - smoothstep(0.0035, 0.0035 + vFw * 1.25, abs(vUv.y - vScanY))) * (1.0 - vErase);
        vec3 viewDir = normalize(-vWorldRel + vec3(0.0, 0.0, 1.0e-5));
        float fres = pow(max(1.0 - abs(dot(normalize(vWorldNorm), viewDir)), 0.0), 4.8);
        emit = WHITE_EMIT * (wire * 0.76 + fres * 0.28 + scanLine * 1.65 + sliceRim * 2.85);
    } else if (vPartId == 1) {
        // 3D L型角标 & 45° 折角 CAD 引出线
        float across = abs(vUv.y - 0.5) * 2.0;
        float core = 1.0 - smoothstep(0.18, 0.90, across);
        float pulse = 0.84 + 0.16 * sin(vUv.x * 24.0 - AbTime * 8.0 + vSeed * 12.0);
        emit = mix(SILVER_EMIT, WHITE_EMIT, vColor.r) * core * (0.90 + vColor.g * 1.15) * pulse;
    } else if (vPartId == 2) {
        // 处决瞬间水平白炽删除线（极锐剃刀核心）
        float across = abs(vUv.y - 0.5) * 2.0;
        float core = exp(-across * across * 16.0);
        float tipFade = smoothstep(0.0, 0.08, vUv.x) * (1.0 - smoothstep(0.92, 1.0, vUv.x));
        emit = WHITE_EMIT * core * (0.45 + 0.55 * tipFade) * 5.0;
    } else if (vPartId == 3) {
        vec3 bDist = vBary + vEdgeHide * 10.0;
        vec3 bLine = 1.0 - smoothstep(baryFw * 0.35, baryFw * 1.0, bDist);
        float wire = max(bLine.x, max(bLine.y, bLine.z));
        emit = SILVER_EMIT * wire * 0.25;
    }

    emit *= alphaIn;
    outColor = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(10.0)), 0.0);
}
