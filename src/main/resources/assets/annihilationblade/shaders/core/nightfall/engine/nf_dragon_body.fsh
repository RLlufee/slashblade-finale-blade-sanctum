#version 150

#moj_import <annihilationblade:st_common.glsl>

// D1 活体龙躯不透明暗核着色器（写入共享 D24 硬件深度：深黑曜分节龙甲 + 雕塑龙首 + 抗锯齿衰减）
uniform sampler2D Sampler0;   // 场景深度图 (R32F)
uniform sampler3D Noise3D;    // GL_TEXTURE12 64^3 体积噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 DragonMeta;      // x=全局不透明度, y=形态覆盖(<0使用顶点值), z=环境光倍率, w=是否有Noise3D

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in vec3 vMeta;                // x=seed01, y=pulse01, z=partAccent01
flat in int vPartType;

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
    // 在任何动态分支前计算 UV 与世界空间屏幕导数，用于远端龙尾抗锯齿衰减
    vec2 dUv = fwidth(vUv);
    float uvFootprint = max(dUv.x, dUv.y);
    float worldStep = length(fwidth(vWorldRel));
    float aaFade = (1.0 - smoothstep(0.06, 0.24, uvFootprint))
                 * (1.0 - smoothstep(0.03, 0.14, worldStep));

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneLinZ = evalLinearDepth(screenUv);
    if (vViewDist > sceneLinZ + 0.08) {
        discard;
    }

    float form = (DragonMeta.y >= 0.0) ? stSaturate(DragonMeta.y) : stSaturate(vColor.g);
    float alpha = stSaturate(vColor.a * DragonMeta.x);
    if (alpha <= 0.004) {
        discard;
    }

    // 在动态分支前统一采样 3D 噪声，避免分支内隐式导数
    float nHammer = (DragonMeta.w > 0.5)
        ? textureLod(Noise3D, vWorldRel * 0.48 + vec3(vMeta.x * 2.3, 0.0, 0.0), 0.0).r
        : stNoise3(vWorldRel * 1.25 + vec3(vMeta.x * 2.3, 0.0, 0.0));

    vec3 n = normalize(vWorldNorm);
    if (!gl_FrontFacing) {
        n = -n;
    }
    vec3 viewDir = normalize(-vWorldRel);
    float ndotv = abs(dot(n, viewDir));
    float fresnel = stSafePow(1.0 - ndotv, 2.8);

    vec3 keyDir = normalize(vec3(0.45, 0.82, 0.36));
    vec3 fillDir = normalize(vec3(-0.55, 0.28, -0.78));
    float ndlKey = stSaturate(dot(n, keyDir) * 0.5 + 0.5);
    float ndlFill = stSaturate(dot(n, fillDir) * 0.5 + 0.5);
    vec3 halfKey = normalize(keyDir + viewDir);
    vec3 halfFill = normalize(fillDir + viewDir);
    float specSharp = stSafePow(stSaturate(dot(n, halfKey)), 64.0);
    float specBroad = stSafePow(stSaturate(dot(n, halfKey)), 20.0);
    float specRim = stSafePow(stSaturate(dot(n, halfFill)), 32.0);

    vec3 colPurple = vec3(0.48, 0.08, 0.96);
    vec3 colGold = vec3(0.95, 0.56, 0.10);
    float goldBias = smoothstep(0.30, 0.72, form) * stSaturate(vColor.b);
    vec3 accent = mix(colPurple, colGold, goldBias * (vPartType == 0 ? 0.35 : 0.72));
    float pulse = 0.78 + 0.22 * sin(StTime * 2.8 - vUv.y * 5.0 + vWorldRel.y * 2.4);

    vec3 color = vec3(0.0);
    if (vPartType == 4) {
        // 雕塑龙首双龙瞳（vMeta.z > 0.90）、口中龙息核（> 0.70）与飘逸东方长龙须
        if (vMeta.z > 0.90) {
            vec3 eyeBase = (form > 0.28) ? vec3(1.22, 0.82, 0.16) : vec3(0.82, 0.20, 1.42);
            color = eyeBase * (0.88 + 0.24 * pulse) + vec3(0.95, 0.88, 0.75) * specSharp * 0.70;
        } else if (vMeta.z > 0.70) {
            color = colPurple * (0.76 + 0.28 * pulse) + colGold * (goldBias * 0.38);
        } else {
            float tipMask = smoothstep(0.15, 0.96, vUv.y);
            color = mix(vec3(0.028, 0.016, 0.055), accent * 0.88, tipMask * 0.78 + fresnel * 0.22) * pulse;
        }
    } else if (vPartType == 1 || vPartType == 2) {
        // 倒掠黑曜背棘与立体三叉尾鳍：冷铁根部 + 尖端锐锋边
        float tipMask = smoothstep(0.54, 0.98, vUv.y);
        vec3 bladeBase = vec3(0.019, 0.016, 0.035) * (0.86 + 0.20 * nHammer);
        color = bladeBase * (0.36 + 0.92 * ndlKey + 0.34 * ndlFill)
              + vec3(0.42, 0.40, 0.60) * (specSharp * 0.74 + specBroad * 0.12)
              + accent * (tipMask * 0.38 * smoothstep(0.45, 0.85, vMeta.z) + fresnel * 0.20) * pulse;
    } else if (vPartType == 3) {
        // 龙角、鼻角、颊刺与獠牙
        float tipMask = smoothstep(0.48, 0.98, vUv.y) * smoothstep(0.55, 0.88, vMeta.z);
        vec3 hornBase = vec3(0.020, 0.017, 0.036) * (0.86 + 0.20 * nHammer);
        color = hornBase * (0.36 + 0.94 * ndlKey + 0.34 * ndlFill)
              + vec3(0.44, 0.42, 0.62) * (specSharp * 0.78 + specBroad * 0.14)
              + accent * (tipMask * 0.36 + fresnel * 0.18) * pulse;
    } else {
        // 分节覆瓦黑曜龙甲主躯：前缘叠压 AO + 后缘冷钢倒角边光 + 节裙凹槽微脉（无像素噪点）
        float frontAo = mix(0.58, 1.08, smoothstep(0.0, 0.32, vUv.x));
        float lipCatch = smoothstep(0.72, 0.86, vUv.x) * (1.0 - smoothstep(0.86, 0.93, vUv.x));
        float skirtGroove = smoothstep(0.87, 0.99, vUv.x);
        float microGrain = 0.86 + 0.18 * nHammer;
        vec3 obsPlate = vec3(0.022, 0.018, 0.042) * microGrain * frontAo * (1.0 - skirtGroove * 0.55);
        float seamLine = smoothstep(0.89, 0.99, vUv.x) * aaFade;

        color = obsPlate * (0.38 + 0.92 * ndlKey + 0.36 * ndlFill)
              + vec3(0.24, 0.22, 0.38) * lipCatch * (0.28 + 0.42 * ndlKey) * aaFade
              + mix(vec3(0.42, 0.40, 0.60), accent * 0.42, 0.25) * (specSharp * 0.68 + specRim * 0.28)
              + accent * (fresnel * 0.16 + seamLine * 0.24 * pulse);
    }

    color *= max(DragonMeta.z, 0.25);
    vec3 premul = stSanitize(color) * alpha;
    fragColor = vec4(premul, alpha);
}
