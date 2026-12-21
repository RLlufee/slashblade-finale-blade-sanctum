#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_spatial_refraction.glsl>

// 湮灭之刃 SE 2「裂界·因果伤痕（神威）」3D 螺旋扭曲 & Voronoi 碎解实体 Body 通道（写入共享 D24）
// 采用硬件重心坐标抗锯齿发丝裂边：碎块本体深邃冷靛立体保留真实皮肤，绝不洗成惨白发光三角形！
uniform sampler2D Sampler0; // R32F 场景原始深度
uniform sampler2D Sampler1; // 生物真实皮肤贴图
uniform sampler3D Noise3D;  // GL_TEXTURE12 64³ 3D 噪声

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 EntityMeta; // x = hasNoise3D, y = hasSkinTex, zw = reserved

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in vec3 vMeta; // x=cellHash01, y=shatter01, z=implode01
in vec3 vBary;
flat in int vMode;

out vec4 fragColor;

void main() {
    // 铁律：fwidth 导数必须在任何动态分支 / discard 之前的一致控制流中求值！
    vec3 baryFw = max(fwidth(vBary), vec3(1.0e-4));
    vec3 baryPx = vBary / baryFw;
    float minBaryPx = min(baryPx.x, min(baryPx.y, baryPx.z));
    // 极细微 0.9px 暗靛折面棱线（彻底告别“亮白铁丝网鸟巢”，突出厚重暗曜实心碎块质感！）
    float baryHairline = 1.0 - smoothstep(0.15, 0.95, minBaryPx);

    float alpha = vColor.a;
    if (alpha <= 0.004) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.001), vec2(0.999));
    float rawDepth = textureLod(Sampler0, screenUv, 0.0).r;
    float sceneT = stSceneDistance(rawDepth, screenUv, InvProj);
    if (vViewDist > sceneT + 0.14) {
        discard;
    }

    float strain = vColor.r;
    float bpMix = vColor.b;
    float cellHash = vMeta.x;
    float shatter = vMeta.y;
    float implode = vMeta.z;
    float hasNoise = EntityMeta.x;
    float hasSkin = EntityMeta.y;

    float crackN1 = (hasNoise > 0.5)
        ? textureLod(Noise3D, vWorldRel * 2.25 + vec3(cellHash * 3.1, StTime * 0.12, 0.0), 0.0).r
        : 0.5;
    float crackN2 = (hasNoise > 0.5)
        ? textureLod(Noise3D, vWorldRel * 4.10 - vec3(0.0, cellHash * 2.3, StTime * 0.16), 0.0).g
        : 0.5;
    float pixelDissolve = cellHash * 0.62 + crackN1 * 0.38;
    float burnThreshold = implode * 1.18 - 0.16;
    if (burnThreshold > pixelDissolve + 0.04) {
        discard;
    }
    float burnRim = smoothstep(pixelDissolve - 0.045, pixelDissolve + 0.020, burnThreshold);

    vec3 V = normalize(-vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    vec3 N = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float ndv = abs(dot(N, V));
    float fresnel = stSafePow(1.0 - ndv, 3.2);
    float lightWrap = 0.36 + 0.64 * clamp(dot(N, normalize(vec3(0.35, 0.85, 0.35))) * 0.5 + 0.5, 0.0, 1.0);

    vec3 cAbyss = abPhaseAbyss(0.45);
    vec3 cRoyal = abPhaseRoyalBlue(0.45);
    vec3 cIndigo = abPhaseElectricIndigo(0.55);
    vec3 cCyan = abPhaseCyan(0.52);
    vec3 cMag = abPhaseMagenta(0.68);

    // 仅极克制暗冷靛轮廓与溶解烧蚀微光，碎片本体厚重深邃、绝不泛白成蜘蛛网！
    float ridge = stSafePow(clamp(1.0 - abs(crackN1 * 2.0 - 1.0), 0.0, 1.0), 12.0)
        * smoothstep(0.40, 0.86, crackN2);
    float shardEdge = baryHairline * smoothstep(0.05, 0.45, shatter) * 0.28;
    float crackLine = clamp(max(ridge * strain * 0.85, shardEdge), 0.0, 1.0);

    vec3 bodyCol = cAbyss;
    if (vMode == 1 && hasSkin > 0.5) {
        vec4 skinTex = textureLod(Sampler1, vUv, 0.0);
        if (skinTex.a < 0.12) {
            discard;
        }
        vec3 linSkin = pow(max(skinTex.rgb, vec3(0.0)), vec3(2.2)) * lightWrap;
        // 碎裂阶段压暗为冷靛黑曜剪影底色，保留清晰生物皮肤纹路，彻底告别惨白纸片！
        float voidShift = clamp(strain * 0.28 + shatter * 0.52 + implode * 0.40, 0.0, 0.84);
        vec3 abyssSkin = mix(cAbyss * 1.2 + cRoyal * 0.14, linSkin * vec3(0.30, 0.44, 0.88), 0.52);
        bodyCol = mix(linSkin, abyssSkin, voidShift);
        bodyCol += mix(cRoyal, cCyan, 0.48) * (fresnel * (0.14 + 0.18 * strain));
    } else if (vMode == 2) {
        vec3 capAbyss = abEvalAbyssRiftParallax(V, vUv * 1.35, cellHash, 0.52, StTime, Noise3D, hasNoise);
        float rimMask = smoothstep(0.76, 0.98, vUv.y);
        bodyCol = capAbyss * 1.10 + (mix(cIndigo, cCyan, 0.72) + cMag * 0.14) * (rimMask * 0.45);
    } else {
        vec3 proxyAbyss = abEvalAbyssRiftParallax(V, vUv, cellHash, 0.45, StTime, Noise3D, hasNoise);
        bodyCol = proxyAbyss * (0.78 + 0.32 * lightWrap) + mix(cRoyal, cCyan, fresnel) * (0.24 * fresnel);
    }

    // 仅在烧蚀前沿与极细冷靛裂纹透出暗邃寒光，绝不洗白碎片主体
    vec3 crackCol = mix(cRoyal, cIndigo, 0.55) + cCyan * (0.28 * burnRim) + cMag * (0.10 * burnRim);
    bodyCol += crackCol * (crackLine * 0.36 + burnRim * 0.48);

    if (bpMix > 0.002) {
        float cadMain = max(max(crackLine, burnRim), baryHairline * 0.75);
        vec3 cadCol = abConvertToBlueprintCad(cadMain, fresnel * 0.42, 0.015);
        bodyCol = mix(bodyCol, cadCol, bpMix);
    }

    float outAlpha = clamp(alpha * (1.0 - burnRim * 0.35), 0.0, 0.985);
    vec3 finalRgb = max(stSanitize(bodyCol), vec3(0.0));
    fragColor = vec4(finalRgb * outAlpha, outAlpha);
}
