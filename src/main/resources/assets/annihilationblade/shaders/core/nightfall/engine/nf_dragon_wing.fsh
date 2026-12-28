#version 150

#moj_import <annihilationblade:st_common.glsl>

// D1 三段龙翼本体着色器（实体写 D24，弯月暗焰曳尾裙在 depthMask=false 通道绘制）
// 材质：大马士革黑曜玄铁龙骨/爪刃 GGX PBR + 深暗双层视差翼膜 + 域扭曲分叉龙脉 + 流动弯月焦锋
uniform sampler2D Sampler0;   // 场景深度图 (R32F)
uniform sampler2D Sampler1;   // nf_vfx_ink_flame.png (水墨飞白魔焰贴图)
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

vec4 sampleNoise3(vec3 p, float hasTex) {
    if (hasTex > 0.5) {
        return textureLod(Noise3D, p, 0.0);
    }
    float n1 = stNoise3(p * 2.6);
    float n2 = stNoise3(p * 5.2 + vec3(2.1, 1.3, 3.7));
    return vec4(n1, n2, fract(n1 * 1.93 + n2), n1 * 0.58 + n2 * 0.42);
}

float ggxDistribution(float ndh, float rough) {
    float a = max(rough * rough, 0.032);
    float a2 = a * a;
    float denom = ndh * ndh * (a2 - 1.0) + 1.0;
    return min(a2 / max(ST_PI * denom * denom, 1.0e-5), 5.5);
}

vec3 fresnelSchlick(float cosTheta, vec3 f0) {
    return f0 + (vec3(1.0) - f0) * stSafePow(1.0 - stSaturate(cosTheta), 5.0);
}

vec3 evalObsidianIbl(vec3 reflDir, float rough, float form) {
    float ry = reflDir.y;
    vec3 abyssFloor = vec3(0.0012, 0.0005, 0.0038);
    vec3 horizonGlow = mix(
        vec3(0.020, 0.003, 0.056),
        vec3(0.052, 0.024, 0.008),
        smoothstep(0.30, 0.55, form) * (1.0 - smoothstep(0.65, 0.92, form))
    );
    vec3 nightSky = vec3(0.012, 0.015, 0.034);
    vec3 zenithBand = vec3(0.11, 0.12, 0.21);

    float upMask = smoothstep(-0.20, 0.58, ry);
    float hBand = exp(-pow((ry - 0.04) / max(0.15 + rough * 0.24, 0.15), 2.0));
    float specStreak = exp(-pow((ry - 0.54) / max(0.12 + rough * 0.26, 0.12), 2.0))
                     * (0.55 + 0.45 * sin(reflDir.x * 3.4 + reflDir.z * 2.8));

    return max(
        mix(abyssFloor, nightSky, upMask)
        + horizonGlow * (hBand * (0.48 - rough * 0.24))
        + zenithBand * (specStreak * (0.42 - rough * 0.26)),
        vec3(0.0)
    );
}

vec3 evalWingAccent(float form, float goldSelect) {
    vec3 cPurple = vec3(0.42, 0.03, 1.52);
    vec3 cCrimson = vec3(0.84, 0.06, 0.78);
    vec3 cMoltenGold = vec3(2.15, 1.04, 0.06);
    vec3 cAntiqueGold = vec3(1.96, 0.94, 0.08);

    vec3 f1 = mix(cPurple, cCrimson, smoothstep(0.66, 0.95, goldSelect) * 0.36);
    vec3 f2 = mix(cPurple * 0.78, cMoltenGold, smoothstep(0.22, 0.56, goldSelect));
    vec3 f3 = mix(cPurple, cAntiqueGold, smoothstep(0.66, 0.86, goldSelect));

    float t12 = smoothstep(0.18, 0.46, form);
    float t23 = smoothstep(0.56, 0.88, form);
    return mix(mix(f1, f2, t12), f3, t23);
}

void main() {
    vec2 dUv = fwidth(vUv);
    float uvFootprint = max(dUv.x, dUv.y);
    float worldStep = length(fwidth(vWorldRel));
    float aaFade = (1.0 - smoothstep(0.045, 0.20, uvFootprint))
                 * (1.0 - smoothstep(0.022, 0.11, worldStep));

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneLinZ = evalLinearDepth(screenUv);
    float hasTex = WingMeta.w;

    vec3 baseP = vWorldRel * 0.82 + vec3(vWingMeta.x * 3.1, 0.0, vWingMeta.x * 1.9);
    vec4 n0 = sampleNoise3(baseP, hasTex);
    vec4 n1 = sampleNoise3(baseP * 2.25 + vec3(n0.g * 0.38, -n0.r * 0.30, 0.45), hasTex);

    vec3 skirtP = vec3(vUv.x * 4.6 + vWingMeta.x * 3.7, vUv.y * 2.2 - StTime * 1.65, StTime * 0.28 + vWingMeta.x * 2.1);
    vec4 nfA = sampleNoise3(skirtP * 0.62, hasTex);
    vec4 nfB = sampleNoise3(skirtP * 1.40 + vec3(nfA.r * 0.42, -nfA.g * 0.36, 0.29), hasTex);

    if (vViewDist > sceneLinZ + 0.08) {
        discard;
    }

    float alpha = stSaturate(vColor.a * WingMeta.x);
    if (alpha <= 0.004) {
        discard;
    }

    float form = (WingMeta.y >= 0.0) ? stSaturate(WingMeta.y) : stSaturate(vColor.g);
    vec3 N0 = normalize(vWorldNorm);
    if (!gl_FrontFacing) {
        N0 = -N0;
    }
    vec3 V = normalize(-vWorldRel);
    float ndv0 = abs(dot(N0, V));

    // 弯月后缘手绘水墨狂舞焰裙（PART_WING_FLAME = 4），在 depthMask=false 通道绘制
    vec2 wingFlameUv = vec2(
        fract(vUv.x * 2.2 - StTime * 0.58 + vWingMeta.x * 1.9 + (nfA.r - 0.5) * 0.08),
        clamp(1.0 - vUv.y + (nfB.g - 0.5) * 0.07, 0.01, 0.99)
    );
    vec4 wingFlameTex = textureLod(Sampler1, wingFlameUv, 0.0);

    if (vPartType == 4) {
        float edgeSide = smoothstep(0.0, 0.10, vUv.x) * (1.0 - smoothstep(0.90, 1.0, vUv.x));
        float tipFade = 1.0 - smoothstep(0.22, 0.96, vUv.y);
        float flameAlpha = stSaturate(max(wingFlameTex.a, wingFlameTex.r * 0.95) * (0.45 + 0.55 * edgeSide) * tipFade * 0.92 * alpha);
        if (flameAlpha <= 0.015) {
            discard;
        }
        vec3 rimTint = (form > 0.28) ? evalWingAccent(form, stSaturate(0.32 + 0.58 * wingFlameTex.b) * stSaturate(vColor.b)) : evalWingAccent(0.0, 0.45);
        vec3 bodySmoke = vec3(0.0009, 0.0004, 0.0028) * (0.76 + 0.32 * wingFlameTex.r)
                       + rimTint * (stSafePow(wingFlameTex.g, 1.9) * 0.12);
        fragColor = vec4(stSanitize(bodySmoke * flameAlpha), flameAlpha);
        return;
    }

    vec3 T, B;
    stSafeOrthoBasis(N0, T, B);

    vec3 keyDir = normalize(vec3(0.44, 0.82, 0.36));
    vec3 rimDir = normalize(vec3(-0.66, 0.26, -0.70));
    float surge = smoothstep(0.86, 0.99, vColor.r);
    float flowWave = 0.48 + 0.52 * stSafePow(0.5 + 0.5 * sin(StTime * (2.6 + surge * 2.2) - vUv.y * 6.4 + vWingMeta.y * 2.2), 2.8);

    vec3 color = vec3(0.0);

    if (vPartType == 0) {
        // 墨黑曜翼膜：中段压暗，仅纤细域扭曲紫脉与弯月焦锋提亮
        vec2 viewTan = vec2(dot(V, T), dot(V, B)) / (ndv0 + 0.38);
        vec3 parA = baseP * 1.15 + (T * viewTan.x + B * viewTan.y) * 0.12 + vec3(0.0, -StTime * 0.24, 0.0);
        vec3 parB = baseP * 2.20 + (T * viewTan.x + B * viewTan.y) * 0.26 + vec3(0.31, -StTime * 0.46, 0.19);
        vec4 pCloudA = sampleNoise3(parA, hasTex);
        vec4 pCloudB = sampleNoise3(parB, hasTex);

        vec3 N = normalize(N0 + T * ((n1.r - 0.5) * 0.26 * aaFade) + B * ((n1.g - 0.5) * 0.26 * aaFade));
        float ndv = max(abs(dot(N, V)), 0.02);
        vec3 R = reflect(-V, N);
        float ndlK = stSaturate(dot(N, keyDir));
        float ndlR = stSaturate(dot(N, rimDir));
        vec3 Hk = normalize(keyDir + V);
        float specK = ggxDistribution(stSaturate(dot(N, Hk)), 0.46) * 0.065;
        vec3 F = fresnelSchlick(ndv, vec3(0.035, 0.030, 0.064));
        vec3 ibl = evalObsidianIbl(R, 0.48, form);

        float boneDist = min(vUv.x, 1.0 - vUv.x) * 2.0;
        float boneCreaseAo = mix(0.32, 1.0, smoothstep(0.0, 0.26, boneDist));

        vec2 warpUv = vec2(
            vUv.x * 3.0 + (pCloudA.r - 0.5) * 0.68 + (pCloudB.g - 0.5) * 0.26,
            vUv.y * 2.4 + (pCloudA.g - 0.5) * 0.44
        );
        float ridgeMain = 1.0 - abs(sin(warpUv.x * ST_PI + pCloudA.b * 2.4));
        float veinPrimary = stSafePow(stSaturate(ridgeMain), 15.0) * smoothstep(0.06, 0.88, vUv.y) * aaFade;
        float ridgeBranch = 1.0 - abs((pCloudA.r * 0.55 + pCloudB.r * 0.45) * 2.0 - 1.0);
        float veinWeb = stSafePow(stSaturate(ridgeBranch), 11.5) * smoothstep(0.14, 0.94, vUv.y) * aaFade;
        float veinMask = stSaturate(veinPrimary * 0.82 + veinWeb * 0.52);

        float abyssDepth = smoothstep(0.42, 0.90, pCloudA.g * 0.6 + pCloudB.b * 0.4) * smoothstep(0.14, 0.90, vUv.y);
        float sssWrap = stSafePow(stSaturate(dot(-N, rimDir) * 0.5 + 0.5), 2.8) * smoothstep(0.26, 0.94, vUv.y);

        float edgeWave = (nfA.r - 0.5) * 0.055;
        float edgePos = vUv.y + edgeWave;
        float edgeTrim = smoothstep(0.89, 0.988, edgePos);
        vec3 veinCol = evalWingAccent(form, (0.12 + 0.20 * veinPrimary) * stSaturate(vColor.b));
        vec3 rimCol = (form > 0.28) ? evalWingAccent(form, 0.94 * stSaturate(vColor.b)) : evalWingAccent(0.0, 0.50);

        vec3 darkLeather = vec3(0.0012, 0.0008, 0.0032) * (0.76 + 0.34 * n0.r) * boneCreaseAo;
        color = darkLeather * (0.22 + 0.74 * ndlK + 0.26 * ndlR)
              + ibl * F * (0.72 * boneCreaseAo)
              + vec3(0.36, 0.34, 0.58) * F * specK * (0.28 + ndlK)
              + vec3(0.032, 0.003, 0.092) * (abyssDepth * 0.42 + sssWrap * 0.14)
              + veinCol * (veinMask * 0.24 * flowWave)
              + rimCol * (edgeTrim * (0.38 + 0.32 * veinMask) * flowWave);

        float memAlpha = mix(0.96, 0.86, smoothstep(0.34, 0.98, vUv.y));
        alpha *= memAlpha;
    } else {
        // 六棱黑曜玄铁龙骨(1)、弯爪(2)与指尖骨刃(3)：大马士革流纹锻钢 GGX PBR
        float damCoord = vUv.y * 14.0 + vUv.x * 5.0 + (n0.r * 2.4 + n1.g * 1.2);
        float damWave = sin(damCoord * 2.6) * 0.5 + 0.5;
        float damStreak = smoothstep(0.30, 0.76, damWave);
        float damGrad = cos(damCoord * 2.6) * aaFade;

        vec3 N = normalize(N0 + T * (damGrad * 0.22 + (n1.r - 0.5) * 0.14 * aaFade) + B * ((n1.g - 0.5) * 0.14 * aaFade));
        float ndv = max(abs(dot(N, V)), 0.02);
        vec3 R = reflect(-V, N);

        float rough = mix(0.46, 0.22, damStreak);
        vec3 obsIron = mix(vec3(0.0014, 0.0011, 0.0032), vec3(0.0042, 0.0038, 0.0086), damStreak);
        vec3 f0 = mix(vec3(0.055, 0.050, 0.088), vec3(0.16, 0.15, 0.24), damStreak);

        vec3 Hk = normalize(keyDir + V);
        vec3 Hr = normalize(rimDir + V);
        float ndlK = stSaturate(dot(N, keyDir));
        float ndlR = stSaturate(dot(N, rimDir));
        float specK = ggxDistribution(stSaturate(dot(N, Hk)), rough) * 0.085;
        float specR = ggxDistribution(stSaturate(dot(N, Hr)), max(rough * 0.88, 0.18)) * 0.075;
        vec3 F = fresnelSchlick(ndv, f0);
        vec3 ibl = evalObsidianIbl(R, rough, form);

        float isClawOrBlade = (vPartType == 2 || vPartType == 3) ? 1.0 : 0.0;
        float slotGlow = smoothstep(0.60, 0.86, vWingMeta.z);
        float tipMask = smoothstep(0.60, 0.99, vUv.x) * isClawOrBlade;
        float rimEdge = stSafePow(1.0 - ndv, 3.8);
        vec3 accent = evalWingAccent(form, stSaturate(tipMask * 0.96 + slotGlow * 0.42 * isClawOrBlade) * stSaturate(vColor.b));

        color = obsIron * (0.26 + 0.92 * ndlK + 0.30 * ndlR)
              + ibl * F * 1.05
              + vec3(0.62, 0.65, 0.86) * F * (specK * (0.26 + ndlK) + specR * (0.20 + ndlR))
              + accent * ((slotGlow * 0.24 + tipMask * 0.34) * flowWave + rimEdge * 0.09);
    }

    color *= max(WingMeta.z, 0.25);
    vec3 premul = stSanitize(color) * alpha;
    fragColor = vec4(premul, alpha);
}
