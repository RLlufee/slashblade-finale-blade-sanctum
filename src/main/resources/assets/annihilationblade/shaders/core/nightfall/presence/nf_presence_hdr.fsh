#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:nf_presence_math.glsl>
#moj_import <annihilationblade:nf_presence_amber.glsl>

// 魔龙夜陨常驻奇观立体雕塑 HDR 自发光着色器（输出龙晶/龙珠/窄流脉/刃锋高光，按 F5 vis^2 压制）
uniform sampler2D Sampler0;   // R32F 场景深度图
uniform sampler3D Noise3D;    // GL_TEXTURE12 64^3 噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 PresenceMeta;    // x=全局透明度, y=F5表层可见度(0.18..1.0), z=全局热链强度, w=是否有Noise3D
uniform vec4 LightMeta;       // x=环境光亮度, y=HDR增益, z=保留, w=战斗增强

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in vec4 vMeta;
flat in int vMatId;

out vec4 fragColor;

float evalSceneDist(vec2 screenUv) {
    float rawDepth = textureLod(Sampler0, clamp(screenUv, vec2(0.001), vec2(0.999)), 0.0).r;
    if (!(rawDepth >= 0.0 && rawDepth < 0.99995)) {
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
    float n2 = stNoise3(p * 5.2 + vec3(1.5, 2.3, 3.1));
    return vec4(n1, n2, fract(n1 * 2.03 + n2), n1 * 0.5 + n2 * 0.5);
}

float evalObsidianVein(vec3 p, vec2 uv, float seed, float rimWeight, float hasNoise3d) {
    vec3 q = p * 2.05 + vec3(seed * 3.7, 0.0, seed * 2.1);
    vec4 w = sampleNoise3(q * 0.55, hasNoise3d);
    vec3 warped = q + (w.xyz - 0.5) * 0.58;
    vec4 nA = sampleNoise3(warped * 1.48, hasNoise3d);
    float ridge = 1.0 - abs(nA.r * 2.0 - 1.0);
    float fineCrack = smoothstep(0.880, 0.986, ridge) * smoothstep(0.30, 0.72, w.a);
    float surgeArc = stSafePow(0.5 + 0.5 * sin(uv.y * 12.0 - StTime * 5.2 + seed * 6.28318), 3.0);
    float flowWave = 0.44 + 0.56 * surgeArc;
    float spineLine = smoothstep(0.72, 0.97, rimWeight) * smoothstep(0.14, 0.95, uv.y) * flowWave;
    float zigzag = (nA.g - 0.5) * 0.22;
    float fullerArc = exp(-nfSquare((fract(uv.x * 2.0) - 0.5 + zigzag) * 8.5))
                    * smoothstep(0.16, 0.94, uv.y) * (0.40 + 0.60 * surgeArc);
    return clamp(fineCrack * 0.94 + max(spineLine * 0.74, fullerArc * 0.84), 0.0, 1.20);
}

vec3 evalFormEmitColor(float form, float veinNoise) {
    vec3 cSealed = vec3(0.66, 0.085, 2.04);
    if (form < 0.22) {
        vec3 cSealedSilver = vec3(0.92, 1.04, 1.88);
        return mix(cSealed, cSealedSilver, smoothstep(0.70, 0.96, veinNoise) * 0.26);
    }
    vec3 cAwakenedGold = vec3(2.24, 1.32, 0.14);
    vec3 cAwakenedPurple = vec3(0.84, 0.12, 2.28);
    vec3 cAwakened = mix(cAwakenedPurple, cAwakenedGold, smoothstep(0.24, 0.72, veinNoise));
    vec3 cFinalPurple = vec3(0.88, 0.12, 2.20);
    vec3 cFinalGold = vec3(2.14, 1.26, 0.14);

    float t12 = smoothstep(0.22, 0.46, form);
    float t23 = smoothstep(0.58, 0.88, form);
    vec3 cFinal = mix(cFinalPurple, cFinalGold, smoothstep(0.66, 0.90, veinNoise) * 0.56);
    return mix(mix(cSealed, cAwakened, t12), cFinal, t23);
}

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneDist = evalSceneDist(screenUv);
    float angularAA = 1.0 - smoothstep(0.022, 0.058, fwidth(vUv.x));
    float orbPixel = length(fwidth(vWorldNorm));
    float baseAlpha = stSaturate(stSanitize1(vColor.a * PresenceMeta.x));
    float guard = nfReticleVisibility(gl_FragCoord.xy, OutSize, vViewDist, PresenceMeta.y);
    if (guard == 0.0 || baseAlpha < 0.015 || vViewDist > sceneDist + 0.04) {
        discard;
    }

    vec3 n = nfUnit(vWorldNorm, vec3(0.0, 1.0, 0.0));
    if (!gl_FrontFacing) {
        n = -n;
    }
    vec3 vDir = nfUnit(-vWorldRel, vec3(0.0, 0.0, 1.0));

    float form = stSaturate(vColor.b);
    bool sealedForm = (form < 0.22);
    int effMat = vMatId;
    if (sealedForm && (effMat == 7 || effMat == 10 || effMat == 13)) {
        effMat = 1;
    } else if (sealedForm && (effMat == 3 || effMat == 9)) {
        effMat = 2;
    }

    if (effMat == 9) {
        float visibility = guard * clamp(PresenceMeta.y, 0.18, 1.0);
        vec3 amber = nfAmber(n, vDir, vMeta.y, max(vMeta.z, LightMeta.w), StTime, orbPixel, true);
        float f3Orb = smoothstep(0.65, 0.90, form);
        if (f3Orb > 0.001) {
            float orbNdv = clamp(dot(n, vDir), 0.0, 1.0);
            amber = mix(amber, amber * mix(0.22, 0.78, pow(orbNdv, 1.8)) * vec3(0.96, 0.82, 0.68), f3Orb);
        }
        vec3 radiance = amber * (baseAlpha * visibility * visibility * LightMeta.y);
        fragColor = vec4(clamp(stSanitize(radiance), vec3(0.0), vec3(3.2)), 0.0);
        return;
    }
    float ndv = clamp(dot(n, vDir), 0.04, 1.0);

    vec4 n3 = sampleNoise3(vWorldRel * 1.65 + vec3(vMeta.y * 2.7, -StTime * 0.08, 0.0), PresenceMeta.w);
    float emissiveMask = stSaturate(vColor.g);
    float heat = stSaturate(max(PresenceMeta.z, vMeta.x));
    float pulse = 0.88 + 0.12 * sin(StTime * 3.1 + vMeta.y * 6.28318) + vMeta.z * 0.28 + LightMeta.w * 0.30;

    vec3 emit = vec3(0.0);
    if (effMat == 6) {
        discard;
    } else if (effMat == 5) {
        float ring = exp(-nfSquare((vUv.y - 0.14) * 5.4));
        float rays = 0.80 + 0.20 * angularAA * sin(vUv.x * 81.68141 - vUv.y * 2.4);
        float shock = exp(-nfSquare((vUv.y - (0.94 - 0.84 * vMeta.w)) * 6.3));
        vec3 source = mix(vec3(0.38, 0.055, 1.56) * ring, vec3(1.52, 0.030, 0.42) * shock, vMeta.w);
        emit = source * rays * emissiveMask * pulse;
    } else if (effMat == 8) {
        float core = pow(ndv, 2.2);
        float rim = stSafePow(1.0 - ndv, 2.8) * 0.52;
        emit = vec3(0.52, 0.048, 2.12) * (0.16 + 0.86 * core + rim) * (0.72 + 0.60 * vMeta.z) * emissiveMask * pulse;
    } else if (effMat == 7 || effMat == 10) {
        bool isArmor = (effMat == 10);
        float flowRun = 0.56 + 0.44 * stSafePow(0.5 + 0.5 * sin(vUv.y * 9.0 - StTime * 2.6 + vMeta.y * 6.28318), 2.2);
        float edgeGlow = (isArmor ? 0.10 : 0.20) + 0.46 * stSafePow(1.0 - ndv, 2.4) + 0.30 * vMeta.z;
        float ridgeGate = isArmor ? (0.24 + 0.76 * smoothstep(0.72, 0.96, vMeta.w)) : 1.0;
        emit = vec3(2.04, 1.18, 0.12) * (emissiveMask * edgeGlow * flowRun * ridgeGate * (isArmor ? 0.52 : 0.74)) * pulse;
        if (!isArmor) {
            emit *= mix(vec3(1.0), vec3(0.42, 0.34, 0.22), smoothstep(0.65, 0.90, form));
        }
    } else if (effMat == 2) {
        float core = 0.42 + 0.68 * pow(ndv, 1.45);
        float rim = stSafePow(1.0 - ndv, 2.5) * 0.72;
        emit = vec3(0.84, 0.12, 2.56) * (core + rim) * (0.64 + 0.36 * emissiveMask) * pulse;
    } else if (effMat == 3) {
        float core = pow(ndv, 1.75) * (0.74 + 0.32 * n3.r);
        float rim = stSafePow(1.0 - ndv, 2.4) * 0.62;
        emit = vec3(2.36, 1.40, 0.16) * (core * 1.08 + rim) * pulse;
    } else if (effMat == 11) {
        float surgeBand = 0.55 + 0.45 * sin(vUv.y * 8.0 - StTime * 3.2 + vMeta.y * 6.28318);
        float bloodMix = stSaturate(0.32 + 0.44 * vMeta.z + 0.24 * surgeBand);
        vec3 col = mix(vec3(0.66, 0.06, 2.12), vec3(1.78, 0.045, 0.62), bloodMix);
        float core = pow(ndv, 1.7) * 0.92 + stSafePow(1.0 - ndv, 2.4) * 0.68;
        emit = col * core * (0.58 + 0.42 * emissiveMask) * pulse;
    } else if (effMat == 12) {
        float helix = 0.5 + 0.5 * sin(vUv.y * 9.0 + n3.r * 3.8 - StTime * 2.6 + vMeta.y * 6.28318);
        float core = pow(ndv, 1.65);
        float rim = stSafePow(1.0 - ndv, 2.2);
        vec3 col = sealedForm
            ? mix(vec3(0.66, 0.08, 2.18), vec3(0.96, 1.06, 1.98), stSaturate(rim * 0.85 + helix * 0.28))
            : mix(vec3(0.72, 0.10, 2.24), vec3(2.28, 1.38, 0.18), stSaturate(rim * 1.05 + helix * 0.36));
        emit = col * (0.34 + 0.78 * max(core, rim * 0.90)) * (0.64 + 0.36 * emissiveMask) * pulse;
    } else if (effMat == 13) {
        // 三态黑蚀吸光曜石 HDR：暗面不发光，仅窄裂隙燃冷靛紫脉、掠射锋尖微勾暗金
        float vein = evalObsidianVein(vWorldRel, vUv, vMeta.y, vMeta.w, PresenceMeta.w);
        float narrowVein = smoothstep(0.36, 0.94, vein);
        float tipSharp = smoothstep(0.64, 0.97, emissiveMask) * smoothstep(0.80, 0.98, vMeta.w);
        float goldRidge = smoothstep(0.88, 0.99, vMeta.w) * smoothstep(0.66, 0.98, vUv.y)
                        * (0.22 + 0.78 * stSafePow(1.0 - ndv, 2.2));
        vec3 violetEmit = mix(vec3(0.42, 0.015, 1.82), vec3(0.68, 0.052, 2.30), smoothstep(0.45, 0.95, n3.g * 0.5 + vUv.y * 0.5));
        vec3 antiqueGoldEmit = vec3(2.22, 1.26, 0.12);
        emit = (violetEmit * (narrowVein * (0.42 + 0.44 * emissiveMask) * 0.82 + tipSharp * 0.36)
              + antiqueGoldEmit * (goldRidge * (0.24 + 0.18 * emissiveMask))) * pulse;
        if (heat > 0.02) {
            float hotMask = heat * smoothstep(0.28, 0.88, vein + n3.r * 0.45);
            emit += vec3(2.15, 0.78, 0.09) * (hotMask * 1.12);
        }
    } else {
        vec3 materialPos = (effMat == 1 && sealedForm)
            ? vec3(vUv * vec2(0.22, 0.108), vMeta.y) : vWorldRel;
        float vein = evalObsidianVein(materialPos, vUv, vMeta.y, vMeta.w, PresenceMeta.w);
        float tipSharp = smoothstep(0.48, 0.94, emissiveMask) * smoothstep(0.68, 0.98, vMeta.w);
        vec3 crackCol = evalFormEmitColor(form, n3.g * 0.55 + vUv.y * 0.45);
        emit = crackCol * (vein * (0.50 + 0.54 * emissiveMask) * 1.06 + tipSharp * 0.84) * pulse;

        if (sealedForm && effMat == 1) {
            float travel = smoothstep(0.58, 0.98, vMeta.z) * smoothstep(0.12, 0.16, emissiveMask);
            float edge = smoothstep(0.82, 0.96, vMeta.w);
            emit += vec3(0.44, 0.065, 1.62) * (nfSquare(vMeta.z) * smoothstep(0.16, 0.56, emissiveMask) + travel * edge);
        }
        float matHeat = (effMat == 4) ? max(heat, 0.72) : heat;
        if (matHeat > 0.02) {
            float hotMask = matHeat * smoothstep(0.28, 0.88, vein + n3.r * 0.45);
            emit += vec3(2.15, 0.78, 0.09) * (hotMask * 1.12);
        }
    }

    // F5 近距按 vis^2 压制自发光，防止近景泛光糊眼
    float vis = guard * clamp(PresenceMeta.y, 0.18, 1.0);
    float gain = baseAlpha * (vis * vis) * LightMeta.y;
    emit = clamp(stSanitize(emit * gain), vec3(0.0), vec3(3.2));
    if (max(emit.r, max(emit.g, emit.b)) < 0.004) {
        discard;
    }
    fragColor = vec4(emit, 0.0);
}
