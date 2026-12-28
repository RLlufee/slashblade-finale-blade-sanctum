#version 150

#moj_import <annihilationblade:st_common.glsl>

// D3 客户端 TBO 实例化立体翻块片元着色器（PassMode 0=不透明写D24本体 / 1=双层炽芯HDR焦边自发光）
uniform sampler2D BlockAtlas; // Minecraft BLOCK_ATLAS (GL_TEXTURE0)
uniform sampler2D DepthTex;   // 场景硬件深度 R32F (GL_TEXTURE1)
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform int PassMode;         // 0=Body(预乘线性本体), 1=HdrGeo(内环双层炽芯焦边自发光)

in vec2 vAtlasUv;
in vec2 vLocalUv;
in vec3 vWorldNorm;
in vec3 vLocalPos;
in vec3 vTintRgb;
in vec4 vBlockMeta; // x=heat01, y=formState01, z=alphaFade, w=isTopFace
in float vViewDist;

out vec4 fragColor;

float evalSceneLinearDepth(vec2 screenUv) {
    float rawDepth = textureLod(DepthTex, clamp(screenUv, vec2(0.001), vec2(0.999)), 0.0).r;
    if (rawDepth >= 0.99995) {
        return 1.0e5;
    }
    vec4 ndc = vec4(screenUv * 2.0 - 1.0, rawDepth * 2.0 - 1.0, 1.0);
    vec4 viewP = InvProj * ndc;
    return max(-viewP.z / max(abs(viewP.w), 1.0e-5), 0.01);
}

// 域扭曲不规则岩裂场：避免在方块表面形成规则多边形网格
vec3 evalBlockFracture(vec2 uv, vec3 localP, float aaUv) {
    vec2 baseP = uv * 2.1 + localP.xz * 1.45 + vec2(localP.y * 0.85, -localP.y * 0.65);
    vec2 warp = vec2(stNoise2(baseP * 1.85 + vec2(3.1, 7.4)), stNoise2(baseP * 1.85 - vec2(5.7, 2.3))) - vec2(0.5);
    vec2 p = baseP + warp * 0.56;
    vec2 n = floor(p);
    vec2 f = fract(p);
    float d1 = 8.0;
    float d2 = 8.0;
    float cellH = 0.5;
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec2 g = vec2(float(i), float(j));
            vec2 cell = n + g;
            float h = stHash12(cell + vec2(13.7, 29.3));
            vec2 o = vec2(0.18 + 0.64 * h, 0.18 + 0.64 * fract(h * 17.3));
            vec2 r = g + o - f;
            float d = dot(r, r);
            if (d < d1) {
                d2 = d1;
                d1 = d;
                cellH = h;
            } else if (d < d2) {
                d2 = d;
            }
        }
    }
    float edge = sqrt(d2) - sqrt(d1);
    float w = max(0.016, aaUv * 2.8);
    float outerCrack = 1.0 - smoothstep(0.008, 0.012 + w, edge);
    float innerCore = 1.0 - smoothstep(0.003, 0.007 + w * 0.45, edge);
    return vec3(outerCrack, innerCore, cellH);
}

void main() {
    float uvAa = clamp(length(fwidth(vLocalUv)), 0.002, 0.14);
    vec4 texSample = textureLod(BlockAtlas, vAtlasUv, 0.0);

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneLinZ = evalSceneLinearDepth(screenUv);
    if (vViewDist > sceneLinZ + 0.14) {
        discard;
    }

    float alpha = stSaturate(vBlockMeta.z);
    if (alpha <= 0.004 || texSample.a < 0.25) {
        discard;
    }

    float heat = stSaturate(vBlockMeta.x);
    float form = stSaturate(vBlockMeta.y);
    float isTop = vBlockMeta.w;

    float sootNoise = stNoise2(vLocalUv * 4.2 + vLocalPos.xz * 3.1);
    float jagGate = smoothstep(0.24, 0.76, stNoise2(vLocalUv * 6.4 + vLocalPos.xy * 4.7));
    vec2 edgeDist = min(vLocalUv, vec2(1.0) - vLocalUv);
    float minEdge = min(edgeDist.x, edgeDist.y);
    float border = (1.0 - smoothstep(0.004, 0.044 + uvAa, minEdge)) * (0.30 + 0.70 * jagGate);
    float borderCore = (1.0 - smoothstep(0.002, 0.018 + uvAa * 0.55, minEdge)) * jagGate;
    float topRimChar = (1.0 - smoothstep(0.01, 0.22 + 0.10 * sootNoise, minEdge)) * isTop;
    float isBottomFace = step(vLocalPos.y, -0.495);
    float sideLower = smoothstep(0.30, -0.36, vLocalPos.y);
    float sideBottomLip = smoothstep(-0.08, -0.46, vLocalPos.y) * (1.0 - isBottomFace) * (0.40 + 0.60 * jagGate);
    vec3 frac = evalBlockFracture(vLocalUv, vLocalPos, uvAa);
    float crackLine = frac.x;
    float crackCore = frac.y;
    float charGrain = frac.z;
    float sideOnly = 1.0 - isTop;

    float heatCurve = heat * smoothstep(0.22, 0.82, heat);
    float highHeatBoost = smoothstep(0.56, 0.92, heat);
    // 裂纹自发光集中在侧面下部断口与坑心碎岩，顶面保持真实方块原貌不被网格线覆盖
    float lowerBand = smoothstep(0.08, -0.44, vLocalPos.y);
    float emberMask = stSaturate(
        border * (0.06 + 0.52 * lowerBand) * sideOnly
        + sideBottomLip * 0.54 * sideOnly
        + crackLine * lowerBand * 0.90 * sideOnly
        + crackLine * isTop * highHeatBoost * jagGate * 0.28
    ) * heatCurve;
    float hotCoreMask = stSaturate(
        borderCore * lowerBand * sideOnly * 0.46
        + sideBottomLip * sideBottomLip * 0.58 * sideOnly
        + crackCore * lowerBand * 0.88 * sideOnly
        + crackCore * isTop * highHeatBoost * jagGate * 0.22
    ) * heatCurve * (0.34 + 0.90 * highHeatBoost);

    vec3 cPurple = vec3(0.42, 0.018, 1.72);
    vec3 cCrimson = vec3(0.90, 0.048, 0.82);
    vec3 cMoltenGold = vec3(2.28, 1.06, 0.05);
    vec3 cAntiqueGold = vec3(2.04, 0.94, 0.06);
    float goldSel = stSaturate(crackCore * 0.82 + sideBottomLip * 0.78);

    vec3 f1Col = mix(cPurple, cCrimson, smoothstep(0.60, 0.94, goldSel) * 0.36);
    vec3 f2Col = mix(cPurple * 0.76, cMoltenGold, smoothstep(0.20, 0.54, goldSel));
    vec3 f3Col = mix(cPurple, cAntiqueGold, smoothstep(0.56, 0.78, goldSel));
    vec3 emberColor = mix(mix(f1Col, f2Col, smoothstep(0.12, 0.46, form)), f3Col, smoothstep(0.56, 0.90, form));

    if (PassMode == 1) {
        float lickWave = 0.78 + 0.32 * stSafePow(0.5 + 0.5 * sin(StTime * 4.2 - vLocalPos.y * 8.0 + vLocalPos.x * 6.0), 2.6);
        float sharpEmber = smoothstep(0.22, 0.84, emberMask);
        float sharpCore = smoothstep(0.18, 0.80, hotCoreMask);
        vec3 hdr = emberColor * ((sharpEmber * 0.76 + sharpCore * 1.62) * lickWave * alpha * alpha);
        hdr = clamp(stSanitize(hdr), vec3(0.0), vec3(3.6));
        fragColor = vec4(hdr, 0.0);
        return;
    }

    vec3 albedoLin = stSrgbToLinear(texSample.rgb * vTintRgb);
    vec3 n = normalize(vWorldNorm);
    vec3 sunDir = normalize(vec3(0.35, 0.85, 0.40));
    float ndotl = stSaturate(dot(n, sunDir));
    float hemi = 0.32 + 0.68 * ndotl;
    vec3 lit = albedoLin * hemi;

    // 侧面下部与底面烤成深黑曜火山基岩；顶面仅在外缘做有机烟熏与坑心焦斑，不在草面绘制网格纹
    float sideChar = (sideLower * 0.92 + border * 0.42 + crackLine * 0.52 + isBottomFace * 1.0) * sideOnly * (0.64 + 0.36 * heat);
    float topEdgeScorch = topRimChar * (0.48 + 0.52 * sootNoise) * isTop * smoothstep(0.22, 0.84, heat);
    float topCoreScorch = (0.28 + 0.48 * sootNoise + crackLine * jagGate * 0.35) * highHeatBoost * isTop;
    float charMask = stSaturate(sideChar + topEdgeScorch + topCoreScorch);
    vec3 charBase = vec3(0.0042, 0.0028, 0.0096) * (0.58 + 0.76 * charGrain);
    lit = mix(lit, charBase, charMask * 0.95);

    // 来自坑心熔岩向上的底光反照（照亮朝下和朝内翘起断口）
    float underBounce = stSaturate(-n.y * 0.65 + 0.38) * heat * (0.42 + 0.58 * sideOnly);
    vec3 bounceTint = mix(cPurple, cMoltenGold, smoothstep(0.18, 0.50, form) * (1.0 - smoothstep(0.58, 0.88, form)) * 0.65);
    lit += bounceTint * (underBounce * 0.080);
    lit += emberColor * (smoothstep(0.20, 0.86, emberMask) * 0.17 + smoothstep(0.16, 0.80, hotCoreMask) * 0.25);

    vec3 premul = stSanitize(lit) * alpha;
    fragColor = vec4(premul, alpha);
}
