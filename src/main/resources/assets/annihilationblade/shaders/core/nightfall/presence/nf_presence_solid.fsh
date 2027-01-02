#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:nf_presence_math.glsl>
#moj_import <annihilationblade:nf_presence_amber.glsl>

// 魔龙夜陨常驻奇观立体雕塑 Body 本体着色器（支持常规写入 D24 与两步 Depth Pre-Pass 表层平滑预乘透化）
// 材质类别 vMatId：0=精锻黑曜石, 1=冷铁锁链/尖棘, 2=魔紫龙晶, 3=熔金晶, 4=炽红热链, 5=虹膜, 6=竖瞳,
//                  7=帝王真金, 8=龙核紫晶, 9=琉璃龙珠, 10=帝王锻金主甲, 11=一态镇狱渊血晶核, 12=双色琉璃神核,
//                  13=三态黑蚀吸光曜石
uniform sampler2D Sampler0;   // R32F 场景深度图
uniform sampler2D Sampler1;   // nf_dragon_scale.png (R=雕刻高度, GB=切线法线, A=凹缝掩码)
uniform sampler3D Noise3D;    // GL_TEXTURE12 64^3 可平铺 3D 噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 PresenceMeta;    // x=全局透明度, y=F5表层可见度(0.18..1.0), z=全局热链强度, w=是否有Noise3D
uniform vec4 LightMeta;       // x=环境光亮度(0.42..1.0), y=高光/自发光倍率, z=仅写深度PrePass(>0.5), w=战斗增强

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
    float n1 = stNoise3(p * 2.4);
    float n2 = stNoise3(p * 5.1 + vec3(1.9, 2.7, 1.3));
    return vec4(n1, n2, fract(n1 * 1.91 + n2), n1 * 0.55 + n2 * 0.45);
}

float ggxDistribution(float ndh, float rough) {
    float a = max(rough * rough, 0.022);
    float a2 = a * a;
    float denom = ndh * ndh * (a2 - 1.0) + 1.0;
    return min(a2 / max(ST_PI * denom * denom, 1.0e-5), 7.5);
}

vec3 fresnelSchlick(float cosTheta, vec3 f0) {
    return f0 + (vec3(1.0) - f0) * stSafePow(1.0 - stSaturate(cosTheta), 5.0);
}

// 随环境光自适应的天空与地平反射带，保留黑曜暗底并在白昼提供清晰的切面天空反光。
vec3 evalObsidianIbl(vec3 reflDir, float rough, float form, float dayMix) {
    float ry = reflDir.y;
    vec3 abyssFloor = vec3(0.0020, 0.0012, 0.0065);
    float form2Mask = smoothstep(0.24, 0.48, form) * (1.0 - smoothstep(0.66, 0.92, form));
    vec3 horizonCold = vec3(0.055, 0.012, 0.165);
    vec3 horizonGold = vec3(0.22, 0.128, 0.022);
    vec3 horizonGlow = (form < 0.22) ? horizonCold : mix(horizonCold, horizonGold, form2Mask);
    vec3 skyCol = mix(vec3(0.024, 0.030, 0.068), vec3(0.115, 0.175, 0.310), dayMix);
    vec3 zenithBand = mix(vec3(0.24, 0.27, 0.44), vec3(0.62, 0.72, 0.96), dayMix);

    float upMask = smoothstep(-0.22, 0.56, ry);
    float hBand = exp(-nfSquare((ry - 0.04) / max(0.15 + rough * 0.24, 0.15)));
    float specStreak = exp(-nfSquare((ry - 0.50) / max(0.10 + rough * 0.24, 0.10)))
                     * (0.58 + 0.42 * sin(reflDir.x * 3.1 + reflDir.z * 2.5));

    return max(
        mix(abyssFloor, skyCol, upMask)
        + horizonGlow * (hBand * (0.56 - rough * 0.22))
        + zenithBand * (specStreak * (0.64 - rough * 0.28)),
        vec3(0.0)
    );
}

// 黄金金属专用环境反射，保持低角暗部对比与高角亮金反射带。
vec3 evalGoldIbl(vec3 reflDir, float rough, float dayMix) {
    float ry = reflDir.y;
    vec3 lowReflect = vec3(0.022, 0.011, 0.002);
    vec3 midGold = mix(vec3(0.16, 0.092, 0.014), vec3(0.32, 0.19, 0.030), dayMix);
    vec3 skyGold = mix(vec3(0.38, 0.24, 0.050), vec3(0.76, 0.50, 0.12), dayMix);
    float upMask = smoothstep(-0.20, 0.58, ry);
    float streak = exp(-nfSquare((ry - 0.44) / max(0.10 + rough * 0.22, 0.10)))
                 * (0.60 + 0.40 * cos(reflDir.x * 2.8 - reflDir.z * 2.4));
    return max(mix(lowReflect, midGold, upMask) + skyGold * (streak * (0.68 - rough * 0.26)), vec3(0.0));
}

// 3D 域扭曲窄裂纹与沿刃长 UV0.y 定向精锻雷电脉流结合。
float evalObsidianVein(vec3 p, vec2 uv, float seed, float rimWeight, float hasNoise3d) {
    vec3 q = p * 2.05 + vec3(seed * 3.7, 0.0, seed * 2.1);
    vec4 w = sampleNoise3(q * 0.55, hasNoise3d);
    vec3 warped = q + (w.xyz - 0.5) * 0.58;
    vec4 nA = sampleNoise3(warped * 1.48, hasNoise3d);
    float ridge = 1.0 - abs(nA.r * 2.0 - 1.0);
    float fineCrack = smoothstep(0.865, 0.982, ridge) * smoothstep(0.28, 0.70, w.a);
    // 沿 UV0.y (0 根部 -> 1 锋尖) 高速奔涌的雷电脉流与棱脊电锋
    float surgeArc = stSafePow(0.5 + 0.5 * sin(uv.y * 12.0 - StTime * 5.2 + seed * 6.28318), 3.0);
    float flowWave = 0.46 + 0.54 * surgeArc;
    float spineLine = smoothstep(0.68, 0.96, rimWeight) * smoothstep(0.12, 0.94, uv.y) * flowWave;
    float zigzag = (nA.g - 0.5) * 0.22;
    float fullerArc = exp(-nfSquare((fract(uv.x * 2.0) - 0.5 + zigzag) * 8.5))
                    * smoothstep(0.14, 0.92, uv.y) * (0.42 + 0.58 * surgeArc);
    return clamp(fineCrack * 0.88 + max(spineLine * 0.78, fullerArc * 0.82), 0.0, 1.15);
}

vec3 evalFormCrackColor(float form, float veinNoise) {
    vec3 cSealed = vec3(0.56, 0.075, 1.72);
    if (form < 0.22) {
        vec3 cSealedSilver = vec3(0.78, 0.86, 1.56);
        return mix(cSealed, cSealedSilver, smoothstep(0.68, 0.96, veinNoise) * 0.28);
    }
    vec3 cAwakenedGold = vec3(1.76, 1.04, 0.12);
    vec3 cAwakenedPurple = vec3(0.68, 0.10, 1.92);
    vec3 cAwakened = mix(cAwakenedPurple, cAwakenedGold, smoothstep(0.26, 0.74, veinNoise));
    vec3 cFinalPurple = vec3(0.76, 0.11, 1.96);
    vec3 cFinalGold = vec3(1.72, 1.02, 0.12);

    float t12 = smoothstep(0.22, 0.46, form);
    float t23 = smoothstep(0.58, 0.88, form);
    vec3 cFinal = mix(cFinalPurple, cFinalGold, smoothstep(0.66, 0.92, veinNoise) * 0.55);
    return mix(mix(cSealed, cAwakened, t12), cFinal, t23);
}

void main() {
    // 顶层一致控制流求导与场景深度采样
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneDist = evalSceneDist(screenUv);
    vec3 dpDx = dFdx(vWorldRel);
    vec3 dpDy = dFdy(vWorldRel);
    vec2 duvDx = dFdx(vUv);
    vec2 duvDy = dFdy(vUv);
    float irisAA = 1.0 - smoothstep(0.006, 0.024, abs(duvDx.x) + abs(duvDy.x));
    float texMip = nfMip(duvDx, duvDy, vec2(textureSize(Sampler1, 0)) * 1.15);

    float orbPixel = length(fwidth(vWorldNorm));
    float baseAlpha = stSaturate(stSanitize1(vColor.a * PresenceMeta.x));
    float guard = nfReticleVisibility(gl_FragCoord.xy, OutSize, vViewDist, PresenceMeta.y);
    if (guard == 0.0 || baseAlpha < 0.015 || vViewDist > sceneDist + 0.04) {
        discard;
    }

    // F5 两步表层透化 Depth Pre-Pass：裁剪后直接返回，仅向共享 D24 写入前景深度
    if (LightMeta.z > 0.5) {
        fragColor = vec4(0.0);
        return;
    }

    vec3 nGeom = nfUnit(vWorldNorm, vec3(0.0, 1.0, 0.0));
    if (!gl_FrontFacing) {
        nGeom = -nGeom;
    }
    vec3 vDir = nfUnit(-vWorldRel, vec3(0.0, 0.0, 1.0));

    float form = stSaturate(vColor.b);
    bool sealedForm = (form < 0.22);
    // 一态屏蔽暖金与三态黑蚀材质编号，自动降级为寒铁或魔紫龙晶。
    int effMat = vMatId;
    if (sealedForm && (effMat == 7 || effMat == 10 || effMat == 13)) {
        effMat = 1;
    } else if (sealedForm && (effMat == 3 || effMat == 9)) {
        effMat = 2;
    }

    if (effMat == 9) {
        vec3 amber = nfAmber(nGeom, vDir, vMeta.y, max(vMeta.z, LightMeta.w), StTime, orbPixel, false);
        // 三态龙珠压暗外壳反差并提纯深琥珀熔核，避免高光泛成亮黄灯泡；二态 form<=0.65 不变
        float f3Orb = smoothstep(0.65, 0.90, form);
        if (f3Orb > 0.001) {
            float orbNdv = clamp(dot(nGeom, vDir), 0.0, 1.0);
            vec3 darkMolten = amber * mix(0.28, 0.92, pow(orbNdv, 1.65)) * vec3(0.94, 0.80, 0.68)
                + vec3(0.012, 0.004, 0.022) * (1.0 - orbNdv);
            amber = mix(amber, darkMolten, f3Orb);
        }
        float opacity = baseAlpha * guard * clamp(PresenceMeta.y, 0.18, 1.0);
        fragColor = vec4(clamp(stSanitize(amber), vec3(0.0), vec3(2.8)) * opacity, opacity);
        return;
    }

    vec3 tAxis, bAxis;
    nfUvBasis(nGeom, dpDx, dpDy, duvDx, duvDy, tAxis, bAxis);
    vec2 scaleUv = vUv * vec2(1.15, 1.15);
    vec4 scaleTex = textureLod(Sampler1, scaleUv, texMip);
    // 链环裂纹随局部轮廓移动，避免相机平移时采样位置沿表面滑动。
    vec3 materialPos = (effMat == 1 && sealedForm)
        ? vec3(vUv * vec2(0.22, 0.108), vMeta.y) : vWorldRel;
    vec4 n3 = sampleNoise3(materialPos * 1.30 + vec3(vMeta.y * 2.3, StTime * 0.04, 0.0), PresenceMeta.w);
    vec4 nFine = sampleNoise3(materialPos * 3.40 + vec3(0.0, -StTime * 0.08, vMeta.y * 3.1), PresenceMeta.w);

    float emissiveMask = stSaturate(vColor.g);
    float heat = stSaturate(max(PresenceMeta.z, vMeta.x));
    float dayLight = clamp(LightMeta.x, 0.35, 1.25);
    float dayMix = smoothstep(0.42, 0.96, dayLight);
    float combatBoost = stSaturate(LightMeta.w);
    float pulse = 0.90 + 0.10 * sin(StTime * 2.8 + vMeta.y * 6.28318) + vMeta.z * 0.24 + combatBoost * 0.22;

    float bumpAmp = (effMat == 0 || effMat == 1 || effMat == 4 || effMat == 10 || effMat == 13)
        ? (effMat == 0 ? 0.15 : (effMat == 10 ? 0.12 : (effMat == 13 ? 0.14 : 0.16))) : 0.04;
    vec2 tn = (scaleTex.gb * 2.0 - 1.0) * bumpAmp;
    vec3 n = nfUnit(nGeom + tAxis * tn.x + bAxis * tn.y, nGeom);

    float ndv = clamp(dot(n, vDir), 0.04, 1.0);
    vec3 reflDir = reflect(-vDir, n);
    vec3 keyDir = normalize(vec3(0.42, 0.80, 0.42));
    vec3 rimLightDir = normalize(vec3(-0.62, 0.36, -0.69));
    vec3 halfKey = nfUnit(keyDir + vDir, keyDir);
    vec3 halfRim = nfUnit(rimLightDir + vDir, rimLightDir);

    // 31 度斜向物理门控金属掠光
    float grazeCoord = dot(materialPos, normalize(vec3(0.857, 0.515, 0.18))) * 1.35 - StTime * 0.68;
    float grazeBand = exp(-nfSquare(fract(grazeCoord * 0.16 + vMeta.y) - 0.5) * 95.0);
    float grazeGate = smoothstep(0.20, 0.76, scaleTex.r) * (0.30 + 0.70 * vMeta.w);

    vec3 colorLin = vec3(0.0);

    if (effMat == 6) {
        colorLin = vec3(0.0007, 0.0003, 0.0024);
    } else if (effMat == 5) {
        // 周向纹理跟随晶状体顶点，按角向足迹滤去小于一个像素的虹膜细丝。
        float angle = vUv.x * 6.2831853;
        float r = stSaturate(vUv.y);
        float fiber = sin(angle * 37.0 + 1.3 * sin(angle * 9.0) + r * 2.8);
        float filaments = nfSquare(0.5 + 0.5 * fiber);
        float radialAA = 1.0 - smoothstep(0.022, 0.058, abs(duvDx.x) + abs(duvDy.x));
        float rays = 0.44 + 0.18 * radialAA * sin(13.0 * angle - r * 2.4) + 0.76 * mix(0.375, filaments, irisAA);
        float edge = 1.0 - smoothstep(0.60, 1.00, r);
        float corona = exp(-nfSquare((r - 0.13) * 8.2));
        vec3 iris = vec3(0.18, 0.015, 0.68) * (edge * rays)
            + vec3(0.54, 0.14, 1.24) * (corona * rays);
        float shock = exp(-nfSquare((r - (0.94 - 0.84 * vMeta.w)) * 6.3));
        iris = mix(iris, vec3(1.24, 0.028, 0.34) * (0.65 + 0.6 * shock) * rays, vMeta.w * (0.34 + 0.66 * shock));
        vec2 spot = vec2((vUv.x - 0.117 + 0.025 * dot(vDir, tAxis)) * 59.0,
                         (r - 0.52 + 0.09 * dot(vDir, bAxis)) * 13.0);
        float glint = exp(-dot(spot, spot)) * (0.28 + 0.72 * ndv);
        float catchLight = glint * (0.48 + 0.92 * glint);
        colorLin = vec3(0.006, 0.001, 0.022) + (iris * pulse + vec3(1.18, 0.92, 1.65) * catchLight) * emissiveMask;
    } else if (effMat == 8) {
        // 觉醒龙核内紫晶：深暗黑曜紫切面反差配合内折射火彩与冷蓝紫薄膜色散。
        float coreDepth = pow(ndv, 1.75);
        float ndlKey = max(dot(nGeom, keyDir), 0.0);
        float ndlRim = max(dot(nGeom, rimLightDir), 0.0);
        float flashKey = min(1.8, ggxDistribution(max(dot(nGeom, halfKey), 0.0), 0.09) * 0.38);
        float flashRim = min(1.2, ggxDistribution(max(dot(nGeom, halfRim), 0.0), 0.14) * 0.26);
        float facetShade = 0.28 + 0.72 * ndlKey + 0.30 * ndlRim;
        vec3 deepShell = vec3(0.018, 0.003, 0.068);
        vec3 heartViolet = vec3(0.48, 0.042, 1.78);
        vec3 iridesce = mix(vec3(0.32, 0.12, 1.38), vec3(0.76, 0.24, 1.88), 0.5 + 0.5 * sin(ndv * 9.0 + StTime * 1.4));
        vec3 violet = mix(deepShell, heartViolet, coreDepth * (0.46 + 0.54 * facetShade));
        vec3 rimEdge = iridesce * (0.58 * stSafePow(1.0 - ndv, 2.3));
        vec3 glint = vec3(0.96, 0.72, 1.55) * flashKey + vec3(0.66, 0.24, 1.35) * flashRim;
        colorLin = violet * (0.88 + 0.35 * vMeta.z) * pulse + rimEdge + glint;
    } else if (effMat == 2) {
        // 魔紫龙晶：深暗黑曜晶壳 + 内折光王室紫火彩 + 边缘冷紫虹彩
        vec3 baseCol = vec3(0.014, 0.003, 0.044);
        vec3 corePurple = vec3(0.62, 0.08, 1.78);
        float rough = 0.085;
        float ndh = max(dot(n, halfKey), 0.0);
        float spec = ggxDistribution(ndh, rough) * 0.62;
        vec3 fres = fresnelSchlick(ndv, vec3(0.18, 0.10, 0.34));
        float innerDepth = pow(ndv, 1.55) * (0.70 + 0.30 * nFine.r);
        vec3 rimIridesce = mix(vec3(0.42, 0.16, 1.15), vec3(0.84, 0.32, 1.75), 0.5 + 0.5 * sin(ndv * 8.0 + vMeta.y * 6.28318));
        colorLin = baseCol + corePurple * (0.26 + innerDepth * 0.92) * (0.58 + 0.42 * emissiveMask) * pulse;
        colorLin += fres * rimIridesce * 0.62 + vec3(0.94, 0.80, 1.18) * spec * 0.48;
    } else if (effMat == 3) {
        // 熔金切面晶：内部琥珀金核与切面高光反射
        vec3 deepAmber = vec3(0.075, 0.036, 0.005);
        vec3 moltenCore = vec3(1.74, 1.04, 0.13);
        vec3 goldEdge = vec3(1.38, 0.82, 0.12);
        float rough = 0.085;
        float ndhKey = max(dot(n, halfKey), 0.0);
        float ndhRim = max(dot(n, halfRim), 0.0);
        float specKey = ggxDistribution(ndhKey, rough) * 0.82;
        float specRim = ggxDistribution(ndhRim, 0.16) * 0.34;
        vec3 fres = fresnelSchlick(ndv, vec3(0.94, 0.68, 0.18));

        float ndl = max(dot(n, keyDir), 0.0);
        float swirl = smoothstep(0.32, 0.84, n3.r * 0.58 + nFine.g * 0.42);
        float innerCore = nfSquare(ndv) * (0.52 + 0.48 * swirl);
        float rimGlow = stSafePow(1.0 - ndv, 2.3) * (0.35 + 0.65 * ndl);

        colorLin = deepAmber * (0.45 + 0.55 * ndl)
            + moltenCore * (innerCore * 0.96 + swirl * 0.24 * ndl) * pulse
            + goldEdge * rimGlow * 0.78
            + fres * vec3(1.56, 1.12, 0.38) * specKey
            + vec3(1.26, 0.78, 0.20) * specRim;
    } else if (effMat == 11) {
        // 一态镇狱渊血晶核：纯冷暗渊紫晶壳 + 暗绯血脉冲核（无暖金）
        float ndlKey = max(dot(n, keyDir), 0.0);
        float ndhKey = max(dot(n, halfKey), 0.0);
        float spec = ggxDistribution(ndhKey, 0.09) * 0.58;
        float surgeBand = 0.55 + 0.45 * sin(vUv.y * 8.0 - StTime * 3.2 + vMeta.y * 6.28318);
        float bloodMix = stSaturate(0.32 + 0.44 * vMeta.z + 0.24 * surgeBand);
        vec3 deepShell = vec3(0.014, 0.002, 0.038);
        vec3 voidPurple = vec3(0.56, 0.055, 1.72);
        vec3 coldCrimson = vec3(1.36, 0.036, 0.48);
        vec3 coreCol = mix(voidPurple, coldCrimson, bloodMix * (0.45 + 0.55 * pow(ndv, 1.5)));
        float edgeFres = stSafePow(1.0 - ndv, 2.4);
        colorLin = deepShell * (0.40 + 0.60 * ndlKey)
            + coreCol * (0.32 + 0.88 * pow(ndv, 1.65) * (0.68 + 0.32 * nFine.r)) * (0.64 + 0.36 * emissiveMask) * pulse
            + mix(vec3(0.52, 0.14, 1.48), vec3(0.95, 0.12, 0.52), bloodMix * 0.6) * (edgeFres * 0.76)
            + vec3(0.94, 0.86, 1.32) * spec * 0.46;
    } else if (effMat == 12) {
        // 双色琉璃神核：二态为内渊紫+外真金双色折射，一态为幽渊紫+冷银裂芒
        float ndlKey = max(dot(n, keyDir), 0.0);
        float ndhKey = max(dot(n, halfKey), 0.0);
        float spec = ggxDistribution(ndhKey, 0.085) * 0.74;
        float helix = 0.5 + 0.5 * sin(vUv.y * 9.0 + n3.r * 3.8 - StTime * 2.6 + vMeta.y * 6.28318);
        float innerCore = pow(ndv, 1.6);
        float outerShell = stSafePow(1.0 - ndv, 2.1);
        if (sealedForm) {
            vec3 coldCenter = vec3(0.54, 0.06, 1.78);
            vec3 coldRim = vec3(0.84, 0.92, 1.64);
            colorLin = vec3(0.014, 0.004, 0.044)
                + mix(coldCenter, coldRim, stSaturate(outerShell * 0.85 + helix * 0.25)) * (0.48 + 0.78 * innerCore) * pulse
                + vec3(1.12, 1.18, 1.62) * spec * 0.52;
        } else {
            vec3 innerViolet = vec3(0.58, 0.075, 1.88);
            vec3 outerGold = vec3(1.78, 1.08, 0.15);
            float blendGold = stSaturate(outerShell * 1.15 + helix * 0.36);
            colorLin = vec3(0.022, 0.008, 0.046) * (0.40 + 0.60 * ndlKey)
                + mix(innerViolet, outerGold, blendGold) * (0.44 + 0.86 * max(innerCore, outerShell * 0.82)) * pulse
                + mix(vec3(0.96, 0.72, 1.48), vec3(1.66, 1.24, 0.44), blendGold) * spec * 0.56;
        }
    } else if (effMat == 7 || effMat == 10) {
        // 帝王真金 (7) 与帝王锻金主甲/天轮金骨 (10)
        bool isArmor = (effMat == 10);
        float ndlKey = max(dot(n, keyDir), 0.0);
        float ndlRim = max(dot(n, rimLightDir), 0.0);
        float ndhKey = max(dot(n, halfKey), 0.0);
        float ndhRim = max(dot(n, halfRim), 0.0);
        float rough = isArmor ? (0.15 + 0.09 * (1.0 - scaleTex.r)) : (0.13 + 0.07 * (1.0 - scaleTex.r));
        vec3 f0Gold = isArmor ? vec3(0.94, 0.68, 0.18) : vec3(0.98, 0.74, 0.22);
        vec3 fresKey = fresnelSchlick(max(dot(halfKey, vDir), 0.0), f0Gold);
        vec3 fresView = fresnelSchlick(ndv, f0Gold);
        float specKey = ggxDistribution(ndhKey, rough) * (0.28 + 0.72 * ndlKey) * 0.52;
        float specRim = ggxDistribution(ndhRim, rough * 1.15) * (0.24 + 0.76 * ndlRim) * 0.34;
        vec3 iblGold = evalGoldIbl(reflDir, rough, dayMix);

        // 锻金主甲在凹缝保留深紫曜石蚀刻反差，凸面与棱边呈沉稳拉丝真金。
        float etchTrough = isArmor ? scaleTex.a * 0.82 : scaleTex.a * 0.34;
        float flowRun = 0.58 + 0.42 * stSafePow(0.5 + 0.5 * sin(vUv.y * 11.0 - StTime * 4.4 + vMeta.y * 6.28318), 2.0);
        vec3 goldBody = mix(vec3(0.165, 0.090, 0.011), vec3(0.68, 0.40, 0.050), smoothstep(0.22, 0.88, scaleTex.r * 0.55 + nFine.g * 0.45));
        vec3 etchDark = vec3(0.016, 0.006, 0.038);
        vec3 alloy = mix(goldBody, etchDark, etchTrough);
        float edgeFres = stSafePow(1.0 - ndv, 3.0) * (0.34 + 0.66 * vMeta.w);

        colorLin = alloy * (0.36 + 0.82 * ndlKey + 0.24 * ndlRim) * mix(0.84, 1.04, dayMix)
            + iblGold * fresView * (1.0 - etchTrough * 0.72) * 0.88
            + fresKey * vec3(1.52, 1.08, 0.34) * specKey
            + fresView * vec3(1.26, 0.80, 0.18) * specRim
            + vec3(1.48, 0.98, 0.22) * (grazeBand * grazeGate * 0.48)
            + vec3(1.12, 0.66, 0.10) * (edgeFres * 0.40)
            + vec3(1.38, 0.82, 0.11) * (emissiveMask * flowRun * (isArmor ? 0.24 : 0.36) * pulse * LightMeta.y);
        if (!isArmor) {
            colorLin *= mix(vec3(1.0), vec3(0.46, 0.36, 0.22), smoothstep(0.65, 0.90, form));
        }
    } else if (effMat == 13) {
        // 三态黑蚀吸光曜石 (MAT_ECLIPSE_OBSIDIAN)：深黑曜冷金属折面 + 窄缝内燃深靛紫脉 + 窄暗金锋棱
        vec3 albedo = vec3(0.0018, 0.0012, 0.0052);
        float rough = 0.22 + 0.14 * (1.0 - scaleTex.r);
        vec3 f0 = vec3(0.14, 0.12, 0.24);

        float ndlKey = max(dot(n, keyDir), 0.0);
        float ndlRim = max(dot(n, rimLightDir), 0.0);
        float ndhKey = max(dot(n, halfKey), 0.0);
        float ndhRim = max(dot(n, halfRim), 0.0);

        vec3 fresKey = fresnelSchlick(max(dot(halfKey, vDir), 0.0), f0);
        vec3 fresView = fresnelSchlick(ndv, f0);
        // 限制高俯视水平顶面的镜面与天顶反射峰值，保留深黑曜紫金属质感而不泛白
        float specKey = min(ggxDistribution(ndhKey, rough) * (0.24 + 0.76 * ndlKey) * 0.24, 0.52);
        float specRim = min(ggxDistribution(ndhRim, rough * 1.15) * (0.22 + 0.78 * ndlRim) * 0.20, 0.38);
        vec3 ibl = min(evalObsidianIbl(reflDir, max(rough, 0.34), form, dayMix * 0.20), vec3(0.16, 0.14, 0.30));

        float underFill = max(-n.y, 0.0) * 0.16;
        vec3 lit = albedo * (0.22 + 0.62 * ndlKey) * mix(0.76, 0.92, dayMix)
            + vec3(0.016, 0.003, 0.052) * underFill
            + fresKey * vec3(0.36, 0.32, 0.72) * specKey
            + fresView * vec3(0.30, 0.20, 0.74) * specRim
            + ibl * fresView * 0.52;

        // 收紧为高反差窄裂隙脉流，保留大面漆黑黑曜金属切面
        float vein = evalObsidianVein(materialPos, vUv, vMeta.y, vMeta.w, PresenceMeta.w);
        float narrowVein = smoothstep(0.32, 0.92, vein);
        float tipSharp = smoothstep(0.64, 0.97, emissiveMask) * smoothstep(0.80, 0.98, vMeta.w);
        float violetStrength = clamp(narrowVein * (0.34 + 0.42 * emissiveMask) + tipSharp * 0.28, 0.0, 0.92);
        vec3 violetCol = mix(vec3(0.32, 0.010, 1.52), vec3(0.56, 0.042, 2.08), smoothstep(0.45, 0.95, nFine.r * 0.5 + vUv.y * 0.5));
        lit += violetCol * (violetStrength * 0.44 * pulse * LightMeta.y);

        // 古暗金限定于棱角与掠射锋尖，大面维持冷黑曜金属质感
        float goldRidge = smoothstep(0.88, 0.99, vMeta.w) * smoothstep(0.66, 0.98, vUv.y)
                        * (0.22 + 0.78 * stSafePow(1.0 - ndv, 2.2));
        vec3 antiqueGold = vec3(1.88, 1.04, 0.09);
        vec3 grazeTint = mix(vec3(0.36, 0.24, 0.82), antiqueGold, goldRidge * 0.72);
        lit += grazeTint * (grazeBand * grazeGate * 0.26)
            + antiqueGold * (goldRidge * (0.24 + 0.14 * emissiveMask) * pulse * LightMeta.y);

        if (heat > 0.01) {
            vec3 hotIron = mix(vec3(1.25, 0.26, 0.02), vec3(1.85, 0.92, 0.10), stSaturate(heat * 0.85 + nFine.r * 0.35));
            float heatMask = heat * (0.42 + 0.58 * smoothstep(0.28, 0.84, vein + n3.g * 0.48));
            lit = mix(lit, hotIron, clamp(heatMask * 0.78, 0.0, 0.88));
        }

        float edgeFres = stSafePow(1.0 - ndv, 3.8) * (0.26 + 0.74 * vMeta.w);
        lit += vec3(0.44, 0.065, 1.48) * (edgeFres * 0.26);
        colorLin = lit;
    } else {
        // matId 0: 精锻镜面黑曜 | matId 1: 深渊玄黑寒铁 | matId 4: 炽红热链
        bool isColdIron = (effMat == 1 || effMat == 4);
        float matHeat = (effMat == 4) ? max(heat, 0.72) : heat;

        // 一态寒铁压暗至深渊玄铁，避免白昼高天光下偏灰白；高光聚焦冷银棱脊与电紫裂脉。
        vec3 coldIronAlbedo = sealedForm ? vec3(0.0085, 0.0095, 0.0195) : vec3(0.018, 0.022, 0.038);
        vec3 albedo = isColdIron ? coldIronAlbedo : vec3(0.0075, 0.0060, 0.0185);
        float rough = isColdIron
            ? (sealedForm ? (0.16 + 0.10 * (1.0 - scaleTex.r)) : (0.14 + 0.09 * (1.0 - scaleTex.r)))
            : (0.13 + 0.10 * (1.0 - scaleTex.r));
        vec3 f0 = isColdIron
            ? (sealedForm ? vec3(0.22, 0.25, 0.38) : vec3(0.36, 0.40, 0.54))
            : vec3(0.18, 0.17, 0.30);

        float ndlKey = max(dot(n, keyDir), 0.0);
        float ndlRim = max(dot(n, rimLightDir), 0.0);
        float ndhKey = max(dot(n, halfKey), 0.0);
        float ndhRim = max(dot(n, halfRim), 0.0);

        vec3 fresKey = fresnelSchlick(max(dot(halfKey, vDir), 0.0), f0);
        float specKey = ggxDistribution(ndhKey, rough) * (0.24 + 0.76 * ndlKey) * (sealedForm && isColdIron ? 0.40 : 0.48);
        float specRim = ggxDistribution(ndhRim, rough * 1.15) * (0.22 + 0.78 * ndlRim) * (sealedForm && isColdIron ? 0.28 : 0.34);
        // 一态寒铁降低白昼天空反射权重，保留深沉玄铁重甲对比。
        float iblDayMix = (sealedForm && isColdIron) ? dayMix * 0.38 : dayMix;
        vec3 ibl = evalObsidianIbl(reflDir, rough, form, iblDayMix);
        vec3 fresView = fresnelSchlick(ndv, f0);

        float underFill = max(-n.y, 0.0) * 0.24;
        vec3 underCol = sealedForm ? vec3(0.022, 0.008, 0.064) : vec3(0.045, 0.024, 0.056);
        float diffDayScale = (sealedForm && isColdIron) ? mix(0.76, 0.92, dayMix) : mix(0.82, 1.16, dayMix);
        vec3 lit = albedo * (0.30 + 0.74 * ndlKey) * diffDayScale
            + underCol * underFill
            + fresKey * vec3(0.88, 0.92, 1.18) * specKey
            + fresView * vec3(0.62, 0.70, 1.06) * specRim
            + ibl * fresView * (sealedForm && isColdIron ? 0.72 : 1.08);

        // 31 度门控掠光（一态冷银幽紫，二态真金香槟）
        vec3 grazeTint = sealedForm
            ? vec3(0.64, 0.70, 1.28)
            : mix(vec3(1.44, 0.92, 0.22), vec3(0.82, 0.56, 1.28), smoothstep(0.62, 0.90, form));
        lit += grazeTint * (grazeBand * grazeGate * (sealedForm && isColdIron ? 0.30 : 0.44));

        // 定向沿刃雷电脉流 + 域扭曲裂纹 + 锋尖亮芒
        float vein = evalObsidianVein(materialPos, vUv, vMeta.y, vMeta.w, PresenceMeta.w);
        float tipSharp = smoothstep(0.48, 0.94, emissiveMask) * smoothstep(0.66, 0.98, vMeta.w);
        float bladeEdge = smoothstep(0.80, 0.98, vMeta.w) * smoothstep(0.22, 0.95, vUv.y) * 0.52;
        float crackFactor = clamp(vein * (0.46 + 0.58 * emissiveMask) + tipSharp * 0.68 + bladeEdge, 0.0, 1.25);
        vec3 crackCol = evalFormCrackColor(form, nFine.r * 0.55 + vUv.y * 0.45);
        lit += crackCol * (crackFactor * 0.80 * pulse * LightMeta.y);

        // 崩链炽红热态覆写（仅破封转态 matHeat > 0.01 时触发）
        if (matHeat > 0.01) {
            vec3 hotIron = mix(vec3(1.25, 0.26, 0.02), vec3(1.85, 0.92, 0.10), stSaturate(matHeat * 0.85 + nFine.r * 0.35));
            float heatMask = matHeat * (0.42 + 0.58 * smoothstep(0.28, 0.84, vein + n3.g * 0.48));
            lit = mix(lit, hotIron, clamp(heatMask * 0.78, 0.0, 0.88));
        }

        // 边缘倒角轮廓光，突出神兵切面立体度
        float edgeFres = stSafePow(1.0 - ndv, 3.2) * (0.30 + 0.70 * vMeta.w);
        vec3 rimCol = sealedForm
            ? vec3(0.48, 0.16, 1.24)
            : mix(vec3(1.16, 0.68, 0.12), vec3(0.54, 0.20, 1.15), smoothstep(0.62, 0.90, form));
        lit += rimCol * (edgeFres * 0.44);

        // 一态主链外侧倒角仅在窄锋面呈冷银反光，张力波峰沿链传递电紫雷脉。
        if (sealedForm && isColdIron) {
            float bevel = smoothstep(0.86, 0.96, vMeta.w);
            float polish = 0.08 + 0.38 * ndlKey + 0.26 * ndlRim + 0.40 * stSafePow(1.0 - ndv, 2.6);
            lit += vec3(0.052, 0.064, 0.118) * (bevel * polish * mix(0.80, 1.02, dayMix));
            float tension = nfSquare(vMeta.z) * (0.22 * bevel + smoothstep(0.12, 0.56, emissiveMask));
            float travel = smoothstep(0.58, 0.98, vMeta.z) * smoothstep(0.12, 0.16, emissiveMask);
            lit += vec3(0.28, 0.042, 0.96) * tension + vec3(0.42, 0.065, 1.32) * travel * bevel;
        }
        colorLin = lit;
    }

    float vis = guard * clamp(PresenceMeta.y, 0.18, 1.0);
    float outAlpha = clamp(baseAlpha * vis, 0.0, 1.0);
    colorLin = clamp(stSanitize(colorLin), vec3(0.0), vec3(2.8));
    fragColor = vec4(colorLin * outAlpha, outAlpha);
}
