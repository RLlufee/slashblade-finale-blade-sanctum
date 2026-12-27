#version 150

#moj_import <annihilationblade:st_common.glsl>

// D1 三段龙翼本体着色器（写入共享 D24 硬件深度：深黑曜淬火龙骨 + 曲面暗革翼膜）
uniform sampler2D Sampler0;   // 场景深度图 (R32F)
uniform sampler3D Noise3D;    // GL_TEXTURE12 64^3 体积噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 WingMeta;        // x=全局透明度, y=形态覆盖(<0用顶点), z=环境光倍率, w=是否有Noise3D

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
    // 在任何动态分支前计算 UV 与世界空间屏幕导数，抑制远距与掠射角噪点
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
    float ndotv = abs(dot(n, viewDir));
    float fresnel = stSafePow(1.0 - ndotv, 2.8);

    vec3 keyDir = normalize(vec3(0.45, 0.82, 0.36));
    vec3 fillDir = normalize(vec3(-0.55, 0.28, -0.78));
    float ndlKey = stSaturate(dot(n, keyDir) * 0.5 + 0.5);
    float ndlFill = stSaturate(dot(n, fillDir) * 0.5 + 0.5);
    vec3 halfKey = normalize(keyDir + viewDir);
    vec3 halfFill = normalize(fillDir + viewDir);
    float specSharp = stSafePow(stSaturate(dot(n, halfKey)), 64.0);
    float specBroad = stSafePow(stSaturate(dot(n, halfKey)), 22.0);
    float specRim = stSafePow(stSaturate(dot(n, halfFill)), 34.0);

    vec3 colPurple = vec3(0.48, 0.08, 0.96);
    vec3 colGold = vec3(0.95, 0.54, 0.10);
    float pulse = 0.78 + 0.22 * sin(StTime * 2.4 - vUv.y * 5.0 + vUv.x * 3.0);

    vec3 color = vec3(0.0);
    if (vPartType == 0) {
        // 曲面暗黑曜哑光龙革翼膜（网格已承载弯月后缘弧凹）
        float grain = 0.82 + 0.24 * nLeather;
        vec3 leather = vec3(0.013, 0.010, 0.026) * grain;
        color = leather * (0.36 + 0.88 * ndlKey + 0.34 * ndlFill)
              + vec3(0.24, 0.20, 0.38) * (specBroad * 0.18 + fresnel * 0.22);

        // 沿指骨方向辐射的平滑细筋脉（受 UV 导数抗锯齿衰减）
        float ribWave = abs(sin(vUv.x * ST_PI * 4.0 + (nLeather - 0.5) * 0.35));
        float fineVein = stSafePow(max(1.0 - ribWave, 0.0), 12.0) * smoothstep(0.08, 0.92, vUv.y) * aaFade;
        float sssWrap = stSaturate(dot(-n, fillDir) * 0.5 + 0.5);
        float sssTrans = stSafePow(sssWrap, 2.0) * smoothstep(0.24, 0.92, vUv.y) * (0.14 + 0.24 * (1.0 - ndotv));

        // 弯月后缘平滑窄边（一态纯魔紫，二/三态古铜金焦锋）
        float edgeTrim = smoothstep(0.89, 0.995, vUv.y);
        vec3 edgeTint = (form > 0.30) ? colGold * 0.72 : colPurple * 0.72;

        color += colPurple * (fineVein * 0.34 + sssTrans * 0.30) * pulse;
        color += edgeTint * edgeTrim * (0.24 + 0.42 * fineVein) * pulse;

        float memAlpha = mix(0.96, 0.85, smoothstep(0.35, 0.96, vUv.y));
        alpha *= memAlpha;
    } else if (vPartType == 2 || vPartType == 3) {
        // 腕部弯爪、肩肘护刺与指尖黑曜骨刃
        vec3 coldIron = vec3(0.020, 0.017, 0.036) * (0.86 + 0.20 * nLeather);
        float edgeSlot = smoothstep(0.60, 0.85, vWingMeta.z);
        float tipMask = smoothstep(0.68, 0.99, vUv.x);
        vec3 edgeAccent = mix(colPurple, colGold, smoothstep(0.30, 0.70, form) * stSaturate(vColor.b));
        color = coldIron * (0.36 + 0.92 * ndlKey + 0.36 * ndlFill)
              + vec3(0.38, 0.36, 0.56) * (specSharp * 0.62 + specBroad * 0.12)
              + vec3(0.26, 0.22, 0.48) * (specRim * 0.30 + fresnel * 0.22)
              + edgeAccent * (edgeSlot * 0.32 + tipMask * 0.20) * pulse;
    } else {
        // 六棱流线变截面黑曜冷铁龙骨（柔化硬棱镜面峰值，避免单侧过亮发白）
        vec3 darkObsIron = vec3(0.019, 0.016, 0.035) * (0.86 + 0.18 * nLeather);
        float seamSlot = smoothstep(0.64, 0.86, vWingMeta.z);
        color = darkObsIron * (0.38 + 0.88 * ndlKey + 0.38 * ndlFill)
              + vec3(0.36, 0.34, 0.54) * (specSharp * 0.52 + specBroad * 0.11)
              + vec3(0.28, 0.22, 0.52) * (specRim * 0.28 + fresnel * 0.20)
              + colPurple * (seamSlot * 0.28) * pulse;
    }

    color *= max(WingMeta.z, 0.25);
    vec3 premul = stSanitize(color) * alpha;
    fragColor = vec4(premul, alpha);
}
