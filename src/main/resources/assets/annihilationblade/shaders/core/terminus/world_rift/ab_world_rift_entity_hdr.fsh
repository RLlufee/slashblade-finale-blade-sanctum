#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// 湮灭之刃 3.0 SE 2「裂界·因果伤痕（神威）」3D 螺旋扭曲 & Voronoi 碎解实体 HDR 通道（真加法 ONE, ONE）
// 仅在 1.5 像素抗锯齿重心裂边与极细烧蚀前沿写入 HDR，杜绝碎片糊成惨白发光板！
uniform sampler2D Sampler0; // R32F 场景原始深度
uniform sampler2D Sampler1; // 生物真实皮肤贴图（仅用于 alpha 裁切一致）
uniform sampler3D Noise3D;  // GL_TEXTURE12 64³ 3D 噪声

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 EntityMeta; // x = hasNoise3D, y = hasSkinTex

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
    // 一致控制流预先求值重心坐标屏幕导数（严格遵守 GLSL 150 规范）
    vec3 baryFw = max(fwidth(vBary), vec3(1.0e-4));
    vec3 baryPx = vBary / baryFw;
    float minBaryPx = min(baryPx.x, min(baryPx.y, baryPx.z));
    // 极克制微棱光，彻底告别全三角网格亮白铁丝鸟巢！
    float baryHairline = 1.0 - smoothstep(0.10, 0.85, minBaryPx);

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
    if (vMode == 1 && hasSkin > 0.5) {
        if (textureLod(Sampler1, vUv, 0.0).a < 0.12) {
            discard;
        }
    }

    float burnRim = smoothstep(pixelDissolve - 0.042, pixelDissolve + 0.018, burnThreshold);
    vec3 V = normalize(-vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    vec3 N = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float fresnel = stSafePow(1.0 - abs(dot(N, V)), 4.8);

    float ridge = stSafePow(clamp(1.0 - abs(crackN1 * 2.0 - 1.0), 0.0, 1.0), 13.0)
        * smoothstep(0.42, 0.88, crackN2);
    // 仅在溶解前沿附近或稀疏外碎片微亮冷靛棱边，绝不把所有三角形描成白铁丝网！
    float shardEdge = baryHairline * smoothstep(0.08, 0.45, shatter) * (0.14 + 0.55 * burnRim);
    float crackLine = clamp(max(ridge * strain * 0.85, shardEdge), 0.0, 1.0);

    vec3 cIndigo = abPhaseElectricIndigo(0.55);
    vec3 cCyan = abPhaseCyan(0.56);
    vec3 cMag = abPhaseMagenta(0.70);
    vec3 cIceW = abPhaseIceWhite(0.60);

    vec3 emitCol = vec3(0.0);
    if (vMode == 2) {
        float capRim = smoothstep(0.82, 0.99, vUv.y);
        emitCol += (mix(cIndigo, cCyan, 0.74) + cMag * 0.14) * (capRim * (0.95 + 0.65 * shatter));
    }

    // 高级深邃冷靛/皇家蓝边缘辉光 + 仅烧蚀前沿燃起一抹冷冰青，零泛白噪杂！
    vec3 crackTint = mix(cIndigo, cCyan, 0.48) + cMag * (0.10 * clamp(strain + burnRim, 0.0, 1.0));
    emitCol += crackTint * (crackLine * (0.48 + 0.36 * strain + 0.28 * shatter));
    emitCol += mix(cIndigo, cCyan, 0.45) * (fresnel * (0.08 + 0.14 * strain + 0.12 * shatter));
    emitCol += mix(cCyan, cIceW, 0.42) * (burnRim * 0.92);
    float critWhite = smoothstep(0.88, 1.0, strain) * smoothstep(0.82, 0.99, crackLine);
    emitCol += cIceW * (critWhite * 0.42);

    emitCol *= alpha;
    if (bpMix > 0.002) {
        float cadE = (crackLine * 0.85 + burnRim * 0.95 + fresnel * 0.22) * alpha;
        emitCol = mix(emitCol, vec3(0.965, 0.982, 1.0) * cadE, bpMix);
    }

    vec3 outRgb = max(stSanitize(emitCol), vec3(0.0));
    if (outRgb.r + outRgb.g + outRgb.b <= 0.001) {
        discard;
    }
    fragColor = vec4(outRgb, 1.0);
}
