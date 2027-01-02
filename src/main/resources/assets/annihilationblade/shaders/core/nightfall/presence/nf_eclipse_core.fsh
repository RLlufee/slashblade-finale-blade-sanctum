#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:nf_presence_math.glsl>

// 三态吞光黑蚀日核着色器（Body 写共享 D24 深度与冷黑暗底；Absorption 通道写 hdrGeo.a 吞光吸收与切线双层日冕）
// EclipseMeta : x=Pass模式(0=Body深度与暗底, 1=Absorption吞光核+切线紫金日冕/双贝利珠), y=F5近距可见度, z=是否有Noise3D, w=HDR增益
// LightMeta   : x=环境光亮度(0.42..1.0), y=全局透明度倍率, z=仅写深度PrePass(>0.5), w=战斗增强(0..1)
// Sampler1    : nf_form3_eclipse_corona.png（R=暗蚀外羽, G=帝紫日珥, B=切线古金火环与贝利珠, A=包络）
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler3D Noise3D;
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 EclipseMeta;
uniform vec4 LightMeta;

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in vec2 vMeta;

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
    float n2 = stNoise3(p * 5.0 + vec3(1.7, 2.9, 1.1));
    return vec4(n1, n2, fract(n1 * 1.97 + n2), n1 * 0.55 + n2 * 0.45);
}

void main() {
    // 顶层一致控制流采样场景深度与可见性检查
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneDist = evalSceneDist(screenUv);
    float f5Vis = clamp(EclipseMeta.y, 0.18, 1.0);
    float guard = nfReticleVisibility(gl_FragCoord.xy, OutSize, vViewDist, f5Vis);
    float baseAlpha = stSaturate(stSanitize1(vColor.a * LightMeta.y));
    if (guard == 0.0 || baseAlpha < 0.01 || vViewDist > sceneDist + 0.05) {
        discard;
    }

    // F5 两步表层透化 Depth Pre-Pass：仅向共享 D24 写入前景深度
    if (LightMeta.z > 0.5) {
        fragColor = vec4(0.0);
        return;
    }

    vec3 n = nfUnit(vWorldNorm, vec3(0.0, 1.0, 0.0));
    if (!gl_FrontFacing) {
        n = -n;
    }
    vec3 vDir = nfUnit(-vWorldRel, vec3(0.0, 0.0, 1.0));
    float ndv = clamp(dot(n, vDir), 0.0, 1.0);
    float vis = guard * f5Vis;

    // Body 阶段：写入极暗黑曜死黑体遮蔽，保证前景实体与后方物体深度关系正确
    if (EclipseMeta.x < 0.5) {
        float bodyAlpha = clamp(baseAlpha * vis, 0.0, 1.0);
        fragColor = vec4(0.0, 0.0, 0.0, bodyAlpha);
        return;
    }

    // Absorption 阶段：写入 hdrGeo.rgb（切线日冕与双贝利珠）及 hdrGeo.a（吞光核吸收率）
    float hasNoise = EclipseMeta.z;
    float hdrGain = max(EclipseMeta.w, 0.0);
    float combat = stSaturate(max(vColor.g, LightMeta.w));
    float goldRatio = stSaturate(vColor.b);
    float pulse = 0.90 + 0.10 * sin(StTime * 2.6 + vMeta.x * 6.28318) + 0.24 * combat + 0.16 * vMeta.y;

    // 球心区域（ndv > 0.34）输出纯黑 RGB=0 与满额吸收率，切线火环区（ndv < 0.22）保持低吸收供金环与贝利珠透出。
    float coreAbsorb = smoothstep(0.18, 0.38, ndv);
    float hardZeroCore = 1.0 - smoothstep(0.28, 0.34, ndv);

    // 将视线正交投影映射到切线极角，用于驱动切线日冕流纹与双贝利珠高亮点。
    vec3 tRight, tUp;
    stSafeOrthoBasis(vDir, tRight, tUp);
    vec2 limbProj = vec2(dot(n, tRight), dot(n, tUp));
    float limbLen = length(limbProj);
    vec2 limbDir = (limbLen > 1.0e-4) ? (limbProj / limbLen) : vec2(1.0, 0.0);
    float limbAng = stSafeAtan(limbDir.y, limbDir.x);

    // 在日冕新贴图的切线火环带（归一化盘半径 r in [0.42, 0.49]，对应 UV 半径 0.5 * r）采样切向日珥细节
    float spin = StTime * 0.22 + vMeta.x * 6.28318;
    float cs = cos(spin), sn = sin(spin);
    vec2 rotLimb = vec2(limbDir.x * cs - limbDir.y * sn, limbDir.x * sn + limbDir.y * cs);
    float radialSample = mix(0.42, 0.49, 1.0 - clamp(ndv / 0.38, 0.0, 1.0));
    vec2 coronaUv = clamp(rotLimb * (radialSample * 0.5) + 0.5, vec2(0.004), vec2(0.996));
    vec4 coronaTex = textureLod(Sampler1, coronaUv, 0.0);

    vec4 nFlow = sampleNoise3(vec3(limbDir * 3.2, StTime * 0.48 + vMeta.x * 2.7), hasNoise);
    vec4 nArc = sampleNoise3(vec3(limbDir * 6.8, -StTime * 1.15 + vMeta.x * 4.3), hasNoise);

    // 内层深靛魔紫引力视界边（ndv 约 0.16..0.32）+ 外缘细锐古帝真金丝与对角双贝利珠（ndv 约 0.0..0.14）
    float purpleBand = exp(-nfSquare((ndv - 0.22) / 0.070)) * hardZeroCore;
    float goldLimb = exp(-nfSquare((ndv - 0.068) / 0.036)) * hardZeroCore;
    float arcFilament = stSafePow(stSaturate(0.5 + 0.5 * sin(limbAng * 12.0 - StTime * 4.2 + nArc.r * 5.2)), 4.5);
    float texPurple = 0.46 + 0.56 * coronaTex.g;
    float texGold = 0.58 + 0.88 * coronaTex.b;

    // 对角双贝利珠亮点（随时间缓慢进动，保持高反差小面积）
    float beadAng = limbAng - 0.74 - sin(StTime * 0.35 + vMeta.x * 6.28318) * 0.14;
    float beadA = exp(-nfSquare(sin(beadAng) * 7.2)) * step(0.0, cos(beadAng));
    float beadB = exp(-nfSquare(sin(beadAng - 2.95) * 7.6)) * step(0.0, cos(beadAng - 2.95));
    float bailyBeads = (beadA * 1.12 + beadB * 0.82) * exp(-nfSquare((ndv - 0.082) / 0.048)) * hardZeroCore;

    vec3 violetCol = vec3(0.28, 0.010, 1.48);
    vec3 electricViolet = vec3(0.52, 0.036, 2.02);
    vec3 antiqueGoldCol = vec3(2.24, 1.26, 0.10);
    vec3 beadCol = vec3(2.72, 1.66, 0.22);

    float dayBoost = mix(0.92, 1.12, smoothstep(0.42, 0.96, clamp(LightMeta.x, 0.40, 1.20)));
    float goldScale = clamp(0.68 + goldRatio * 0.85, 0.68, 1.0);
    vec3 coronaRgb = violetCol * (purpleBand * (0.28 + 0.20 * nFlow.r) * texPurple)
                   + electricViolet * (purpleBand * arcFilament * 0.28)
                   + antiqueGoldCol * (goldLimb * 0.94 * texGold * goldScale)
                   + beadCol * (bailyBeads * (0.94 + 0.36 * coronaTex.b) * goldScale);
    coronaRgb *= pulse * dayBoost * hdrGain * baseAlpha * (vis * vis);
    // 球心内部（ndv > 0.34）清零 RGB，避免环境底色或溢光污染死黑核。
    coronaRgb *= step(ndv, 0.34);
    coronaRgb = clamp(stSanitize(coronaRgb), vec3(0.0), vec3(2.35));

    float outAbsorb = clamp(coreAbsorb * baseAlpha * vis, 0.0, 1.0);
    if (outAbsorb < 0.004 && max(coronaRgb.r, max(coronaRgb.g, coronaRgb.b)) < 0.004) {
        discard;
    }
    fragColor = vec4(coronaRgb, outAbsorb);
}
