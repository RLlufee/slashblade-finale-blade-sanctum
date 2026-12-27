#version 150

#moj_import <annihilationblade:st_common.glsl>

// D3 纯客户端 TBO 实例化立体翻块片元着色器（支持 PassMode 0=不透明写D24本体 / 1=HDR熔岩焦边自发光）
uniform sampler2D BlockAtlas; // Minecraft BLOCK_ATLAS (GL_TEXTURE0)
uniform sampler2D DepthTex;   // 场景硬件深度 R32F (GL_TEXTURE1)
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform int PassMode;         // 0=Body(预乘线性本体), 1=HdrGeo(焦边/裂缝自发光)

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

// 轻量 2D 折角岩缝场（避免块面出现平滑圈纹）
float evalBlockFracture(vec2 uv, vec3 localP, float aaUv) {
    vec2 p = uv * 4.5 + localP.xz * 2.7;
    vec2 n = floor(p);
    vec2 f = fract(p);
    float d1 = 8.0;
    float d2 = 8.0;
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec2 g = vec2(float(i), float(j));
            vec2 cell = n + g;
            float h = stHash12(cell + vec2(13.7, 29.3));
            vec2 o = vec2(0.2 + 0.6 * h, 0.2 + 0.6 * fract(h * 17.3));
            vec2 r = g + o - f;
            float d = dot(r, r);
            if (d < d1) {
                d2 = d1;
                d1 = d;
            } else if (d < d2) {
                d2 = d;
            }
        }
    }
    float edge = sqrt(d2) - sqrt(d1);
    float w = max(0.035, aaUv * 6.0);
    return 1.0 - smoothstep(0.02, 0.02 + w, edge);
}

void main() {
    // 顶层一致控制流求导与纹理采样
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

    // 底部与侧面下半截焦黑撕裂掩码，保留顶面与上半侧原方块材质
    vec2 edgeDist = min(vLocalUv, vec2(1.0) - vLocalUv);
    float border = 1.0 - smoothstep(0.010, 0.055 + uvAa, min(edgeDist.x, edgeDist.y));
    float isBottomFace = step(vLocalPos.y, -0.495);
    float sideLower = smoothstep(0.24, -0.44, vLocalPos.y);
    float sideBottomLip = smoothstep(-0.18, -0.48, vLocalPos.y) * (1.0 - isBottomFace);
    float crackLine = evalBlockFracture(vLocalUv, vLocalPos, uvAa);
    float sideOnly = 1.0 - isTop;

    float heatCurve = heat * smoothstep(0.16, 0.78, heat);
    float emberMask = stSaturate(
        border * (0.28 + 0.72 * sideLower) * sideOnly
        + sideBottomLip * 0.50 * sideOnly
        + crackLine * (0.42 + 0.58 * sideLower) * (1.0 - isTop * 0.78)
    ) * heatCurve;

    // 三态空间分离色板：一态纯紫无金，二态紫底熔金脊，三态皇紫为主仅热缝尖峰带古金
    vec3 cPurple = vec3(0.60, 0.08, 1.46);
    vec3 cGold = vec3(1.56, 0.80, 0.10);
    vec3 cAntiqueGold = vec3(1.42, 0.80, 0.14);
    float goldSel = stSaturate(crackLine * 0.86 + border * sideLower * 0.54);
    vec3 f1Col = cPurple;
    vec3 f2Col = mix(cPurple * 0.85, cGold, smoothstep(0.24, 0.58, goldSel));
    vec3 f3Col = mix(cPurple, cAntiqueGold, smoothstep(0.72, 0.90, goldSel));
    vec3 emberColor = mix(mix(f1Col, f2Col, smoothstep(0.05, 0.45, form)), f3Col, smoothstep(0.55, 0.95, form));

    if (PassMode == 1) {
        float pulse = 0.80 + 0.20 * sin(StTime * 3.8 + vLocalPos.x * 7.0);
        float sharpEmber = smoothstep(0.20, 0.84, emberMask);
        vec3 hdr = emberColor * (sharpEmber * 1.08 * pulse * alpha * alpha);
        hdr = clamp(stSanitize(hdr), vec3(0.0), vec3(3.0));
        fragColor = vec4(hdr, 0.0);
        return;
    }

    vec3 albedoLin = stSrgbToLinear(texSample.rgb * vTintRgb);
    vec3 n = normalize(vWorldNorm);
    vec3 sunDir = normalize(vec3(0.35, 0.85, 0.40));
    float ndotl = stSaturate(dot(n, sunDir));
    float hemi = 0.42 + 0.58 * ndotl;
    vec3 lit = albedoLin * hemi;

    // 下半截侧面与底面黑曜焦炭化，衬托裂纹高对比
    float charMask = stSaturate((sideLower * 0.72 + border * 0.40 + isBottomFace * 0.95) * sideOnly * (0.45 + 0.55 * heat));
    lit = mix(lit, vec3(0.009, 0.005, 0.018), charMask * 0.88);
    lit += emberColor * (smoothstep(0.22, 0.86, emberMask) * 0.24);

    vec3 premul = stSanitize(lit) * alpha;
    fragColor = vec4(premul, alpha);
}
