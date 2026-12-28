#version 150

#moj_import <annihilationblade:st_common.glsl>

// 永夜引擎 Stage 2b 热浪与径向气浪折射片元着色器
// 输出标准 RGBA16F WarpMask 协议 vec4(uvDelta.x, uvDelta.y, safeDist * w, w)
uniform sampler2D Sampler0; // R32F 场景硬件深度
uniform sampler3D Noise3D;  // GL_TEXTURE12 64^3 体积噪声

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 WarpMeta;      // x=全局强度, y=hasNoise3D(>0.5), z=0, w=0

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in vec3 vWarpMeta;          // x=seed01, y=progress01, z=aux01
flat in int vMode;

out vec4 fragColor;

float evalLinearDepth(vec2 screenUv) {
    float rawDepth = textureLod(Sampler0, clamp(screenUv, vec2(0.001), vec2(0.999)), 0.0).r;
    if (rawDepth >= 0.99995) {
        return 1.0e5;
    }
    vec4 ndc = vec4(screenUv * 2.0 - 1.0, rawDepth * 2.0 - 1.0, 1.0);
    vec4 viewP = InvProj * ndc;
    return max(-viewP.z / max(abs(viewP.w), 1.0e-5), 0.01);
}

void main() {
    // 在条件分支前计算屏幕空间梯度并采样 3D 噪声，避免动态分支求导未定义行为
    vec2 gradV = vec2(dFdx(vUv.y), dFdy(vUv.y));
    float gLen2 = dot(gradV, gradV);
    vec2 axisScreen = (gLen2 > 1.0e-12) ? (gradV * inversesqrt(gLen2)) : vec2(0.0, 1.0);
    vec2 perpScreen = vec2(-axisScreen.y, axisScreen.x);

    vec3 nCoordA = vWorldRel * 0.42 + vec3(vWarpMeta.x * 4.1, -StTime * 2.8, vWarpMeta.x * 2.7);
    vec3 nCoordB = vWorldRel * 0.96 + vec3(vWarpMeta.x * 1.9, -StTime * 5.6, 0.43);
    vec4 nA = (WarpMeta.y > 0.5)
        ? textureLod(Noise3D, nCoordA, 0.0)
        : vec4(stNoise3(nCoordA * 2.0), stNoise3(nCoordA * 2.0 + 3.1), 0.5, 0.5);
    vec4 nB = (WarpMeta.y > 0.5)
        ? textureLod(Noise3D, nCoordB, 0.0)
        : vec4(stNoise3(nCoordB * 2.0), stNoise3(nCoordB * 2.0 + 5.7), 0.5, 0.5);

    float alpha = stSaturate(vColor.a) * max(WarpMeta.x, 0.0);
    if (alpha <= 0.004) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    float sceneLinZ = evalLinearDepth(screenUv);
    if (vViewDist > sceneLinZ + 0.08) {
        discard;
    }

    float fragDist = max(length(vWorldRel), 0.08);
    float camDamp = smoothstep(0.35, 1.80, fragDist);

    vec2 screenFlow = vec2(0.0);
    float magPx = 0.0;
    float weight = 0.0;

    if (vMode == 0) {
        // Mode 0: D3 砸地瞬态径向气浪冲击环（控制偏移幅度避免边界断裂）
        float band = sin(stSaturate(vUv.y) * ST_PI);
        float frontWave = sin((vUv.y - 0.5) * ST_PI * 2.0);
        float turb = (nA.r - 0.5) * 0.85 + (nB.g - 0.5) * 0.55;
        weight = stSaturate(band * band * alpha * camDamp * vColor.r);
        screenFlow = axisScreen * (frontWave * 0.82 + turb * 0.35) + perpScreen * ((nA.g - 0.5) * 0.65);
        magPx = (6.8 * max(vColor.g, 0.25)) * weight;
    } else if (vMode == 1) {
        // Mode 1: D3 熔岩坑口上升热浪罩
        float vertEnv = smoothstep(0.0, 0.16, vUv.y) * (1.0 - smoothstep(0.45, 1.0, vUv.y));
        float radialEnv = smoothstep(0.0, 0.18, vUv.x) * (1.0 - smoothstep(0.82, 1.0, vUv.x));
        float env = vertEnv * (0.45 + 0.55 * radialEnv);
        weight = stSaturate(env * alpha * camDamp * vColor.r);
        screenFlow = axisScreen * ((nA.r - 0.5) * 0.75 + (nB.r - 0.5) * 0.45)
                   + perpScreen * ((nA.g - 0.5) * 0.95 + (nB.g - 0.5) * 0.55);
        magPx = (4.6 * max(vColor.g, 0.25)) * weight;
    } else {
        // Mode 2: D1 龙息口核与爆发态拍翼热浪壳
        vec2 centered = vUv * 2.0 - 1.0;
        float r2 = dot(centered, centered);
        float diskEnv = stSafePow(max(1.0 - r2, 0.0), 2.2);
        weight = stSaturate(diskEnv * alpha * camDamp * vColor.r);
        screenFlow = vec2((nA.r - 0.5) * 1.1 + (nB.r - 0.5) * 0.5, (nA.g - 0.5) * 1.1 + (nB.g - 0.5) * 0.5);
        magPx = (3.6 * max(vColor.g, 0.25)) * weight;
    }

    if (weight <= 0.003) {
        discard;
    }

    float aspect = max(OutSize.x, 1.0) / max(OutSize.y, 1.0);
    vec2 refSize = vec2(1080.0 * aspect, 1080.0);
    vec2 uvDelta = clamp(screenFlow * (magPx / refSize), vec2(-0.018), vec2(0.018));
    float safeDist = clamp(fragDist, 0.05, 220.0);

    fragColor = vec4(
        isnan(uvDelta.x) || isinf(uvDelta.x) ? 0.0 : uvDelta.x,
        isnan(uvDelta.y) || isinf(uvDelta.y) ? 0.0 : uvDelta.y,
        clamp(safeDist * weight, 0.0, 8000.0),
        weight
    );
}
