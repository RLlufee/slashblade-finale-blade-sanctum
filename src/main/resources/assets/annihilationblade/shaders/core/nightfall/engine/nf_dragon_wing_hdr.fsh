#version 150

#moj_import <annihilationblade:st_common.glsl>

// D1 三段龙翼线性 HDR 自发光层（翼膜细脉与弯月后缘焦锋 + 骨槽与刃尖锋芒）
uniform sampler2D Sampler0;   // 场景深度图 (R32F)
uniform sampler3D Noise3D;    // GL_TEXTURE12 64^3 体积噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 WingMeta;        // x=全局透明度, y=形态覆盖(<0用顶点), z=HDR增益, w=是否有Noise3D

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in vec3 vWingMeta;            // x=seed01, y=flapPulse01, z=auxSlot/sssWeight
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
    // 在任何动态分支前计算屏幕导数，用于远距细脉抗锯齿衰减
    vec2 dUv = fwidth(vUv);
    float uvFootprint = max(dUv.x, dUv.y);
    float worldStep = length(fwidth(vWorldRel));
    float aaFade = (1.0 - smoothstep(0.05, 0.22, uvFootprint))
                 * (1.0 - smoothstep(0.025, 0.11, worldStep));

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneLinZ = evalLinearDepth(screenUv);
    if (vViewDist > sceneLinZ + 0.08) {
        discard;
    }

    float nLeather = (WingMeta.w > 0.5)
        ? textureLod(Noise3D, vWorldRel * 0.52 + vec3(vWingMeta.x * 3.1, 0.0, 0.0), 0.0).r
        : stNoise3(vWorldRel * 1.45 + vec3(vWingMeta.x * 3.1, 0.0, 0.0));

    float alpha = stSaturate(vColor.a * WingMeta.x);
    if (alpha <= 0.004) {
        discard;
    }

    float form = (WingMeta.y >= 0.0) ? stSaturate(WingMeta.y) : stSaturate(vColor.g);
    vec3 n = normalize(vWorldNorm);
    if (!gl_FrontFacing) {
        n = -n;
    }
    vec3 viewDir = normalize(-vWorldRel);
    float fresnel = stSafePow(1.0 - abs(dot(n, viewDir)), 3.2);

    vec3 cPurple = vec3(0.62, 0.10, 1.46);
    vec3 cGold = vec3(1.48, 0.80, 0.12);
    float pulse = 0.76 + 0.24 * sin(StTime * 2.8 - vUv.y * 5.0 + vUv.x * 3.0);

    vec3 hdr = vec3(0.0);
    if (vPartType == 0) {
        float ribWave = abs(sin(vUv.x * ST_PI * 4.0 + (nLeather - 0.5) * 0.35));
        float fineVein = stSafePow(max(1.0 - ribWave, 0.0), 12.0) * smoothstep(0.08, 0.92, vUv.y) * aaFade;
        float edgeTrim = smoothstep(0.90, 0.995, vUv.y);
        vec3 rimColor = (form > 0.30) ? cGold * 0.82 : cPurple * 0.78;
        hdr = cPurple * (fineVein * 0.48) * pulse
            + rimColor * edgeTrim * (0.28 + 0.48 * fineVein) * pulse;
    } else if (vPartType == 2 || vPartType == 3) {
        float edgeSlot = smoothstep(0.60, 0.85, vWingMeta.z);
        float tip = smoothstep(0.66, 0.99, vUv.x);
        vec3 accent = mix(cPurple, cGold, smoothstep(0.30, 0.70, form) * stSaturate(vColor.b));
        hdr = accent * (edgeSlot * 0.78 + tip * 0.62 + fresnel * 0.16) * pulse;
    } else {
        float seamSlot = smoothstep(0.64, 0.86, vWingMeta.z);
        hdr = cPurple * (seamSlot * 0.56 + fresnel * 0.08) * pulse;
    }

    float vis2 = alpha * alpha;
    hdr *= (0.35 + 0.80 * vColor.r) * max(WingMeta.z, 0.0) * vis2;
    hdr = clamp(stSanitize(hdr), vec3(0.0), vec3(5.2));
    fragColor = vec4(hdr, 0.0);
}
