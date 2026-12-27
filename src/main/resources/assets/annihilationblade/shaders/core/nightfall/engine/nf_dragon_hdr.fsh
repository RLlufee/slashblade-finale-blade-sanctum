#version 150

#moj_import <annihilationblade:st_common.glsl>

// D1 活体龙躯线性 HDR 自发光层（龙瞳/龙须焦点 + 背棘/角尖锋芒 + 抗锯齿甲缝微脉）
uniform sampler2D Sampler0;   // 场景深度图 (R32F)
uniform sampler3D Noise3D;    // GL_TEXTURE12 64^3 体积噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 DragonMeta;      // x=全局强度, y=形态覆盖(<0使用顶点值), z=HDR增益, w=是否有Noise3D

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
    // 在任何动态分支前计算 UV 与世界空间屏幕导数，抑制远端龙尾白点闪烁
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

    float alpha = stSaturate(vColor.a * DragonMeta.x);
    if (alpha <= 0.004) {
        discard;
    }

    float form = (DragonMeta.y >= 0.0) ? stSaturate(DragonMeta.y) : stSaturate(vColor.g);
    vec3 n = normalize(vWorldNorm);
    if (!gl_FrontFacing) {
        n = -n;
    }
    vec3 viewDir = normalize(-vWorldRel);
    float fresnel = stSafePow(1.0 - abs(dot(n, viewDir)), 3.2);

    vec3 cPurple = vec3(0.66, 0.10, 1.52);
    vec3 cGold = vec3(1.62, 0.88, 0.12);
    float goldBias = smoothstep(0.30, 0.72, form) * stSaturate(vColor.b);
    vec3 coreColor = mix(cPurple, cGold, goldBias * (vPartType == 0 ? 0.35 : 0.75));

    float wave = 0.74 + 0.26 * sin(StTime * 3.2 - vUv.y * 5.0 + vWorldRel.y * 2.4);
    float pulseBoost = 1.0 + vMeta.y * 0.45;
    vec3 hdr = vec3(0.0);

    if (vPartType == 4) {
        if (vMeta.z > 0.90) {
            vec3 eyeHdr = (form > 0.28) ? vec3(2.25, 1.38, 0.22) : vec3(1.24, 0.26, 2.35);
            hdr = eyeHdr * (1.05 + 0.30 * wave);
        } else if (vMeta.z > 0.70) {
            hdr = mix(cPurple, cGold, goldBias * 0.45) * (1.28 * wave);
        } else {
            float tip = smoothstep(0.18, 0.98, vUv.y);
            hdr = coreColor * (0.48 + 0.78 * tip) * wave;
        }
    } else if (vPartType == 1 || vPartType == 2) {
        float tip = smoothstep(0.58, 0.99, vUv.y) * smoothstep(0.45, 0.85, vMeta.z);
        hdr = coreColor * (tip * 0.92 + fresnel * 0.18) * wave;
    } else if (vPartType == 3) {
        float tip = smoothstep(0.52, 0.99, vUv.y) * smoothstep(0.55, 0.88, vMeta.z);
        hdr = coreColor * (tip * 0.85 + fresnel * 0.12) * wave;
    } else {
        // 龙甲主躯：仅节裙凹槽缝隙在近中距透出克制微光，无高频噪点
        float seamLine = smoothstep(0.90, 0.995, vUv.x) * aaFade;
        hdr = coreColor * (seamLine * 0.30 + fresnel * 0.08 * aaFade) * wave;
    }

    float vis2 = alpha * alpha;
    hdr *= (0.38 + 0.78 * vColor.r) * pulseBoost * max(DragonMeta.z, 0.0) * vis2;
    hdr = clamp(stSanitize(hdr), vec3(0.0), vec3(5.8));
    fragColor = vec4(hdr, 0.0);
}
