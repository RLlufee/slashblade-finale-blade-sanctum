#version 150

#moj_import <annihilationblade:st_common.glsl>

// 魔龙夜陨 Tooltip 3.0 碑后三态魔龙翼专用片元着色器（预乘 Alpha 输出）
// Sampler0 = 魔龙翼精绘彩色贴图（RGBA）
// Sampler1 = 四通道语义掩码（R=翼膜, G=翼膜腹心薄透距离, B=骨甲高光棱脊, A=外缘尾边光带）
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

// x=kGold(0..1), y=fPurple(0..1), z=elapsedSec, w=transitionPulse(0..1)
uniform vec4 WingState;
// x=lightDirX, y=lightDirY, z=isSecondaryWing(0/1), w=spreadProgress(0..1)
uniform vec4 WingLight;
// x=invTexW, y=invTexH, z=hasMask(>0.5), w=unused
uniform vec4 WingTexInfo;

in vec4 vMeta; // r=mode(<0.5 wing, >=0.5 ember), g=isRightMirror, b=depthMul, a=localAlpha
in vec2 vUv;

out vec4 fragColor;

float wHash21(vec2 p) {
    p = fract(p * vec2(234.34, 435.345));
    p += dot(p, p + 34.23);
    return fract(p.x * p.y);
}

float wNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = wHash21(i);
    float b = wHash21(i + vec2(1.0, 0.0));
    float c = wHash21(i + vec2(0.0, 1.0));
    float d = wHash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

// 纤细枝状裂脉噪声（用于二态熔金裂脉与三态星渊裂隙）
float evalVeinField(vec2 uv, float t) {
    vec2 p = uv * vec2(5.4, 7.2);
    float warpA = wNoise(p * 0.65 + vec2(t * 0.14, -t * 0.11));
    float warpB = wNoise(p * 0.65 + vec2(-t * 0.10 + 4.1, t * 0.15 + 1.7));
    vec2 q = p + vec2(warpA - 0.5, warpB - 0.5) * 1.45;
    float r1 = 1.0 - abs(wNoise(q) * 2.0 - 1.0);
    float r2 = 1.0 - abs(wNoise(q * 2.15 + vec2(3.7, -2.3) - vec2(t * 0.18, 0.0)) * 2.0 - 1.0);
    float v1 = stSafePow(stSaturate(r1), 9.0);
    float v2 = stSafePow(stSaturate(r2), 11.0) * 0.72;
    return stSaturate(v1 + v2);
}

// 离散星尘微点（用于三态翼膜中心星渊深处）
float evalStarDust(vec2 uv, float t) {
    vec2 cell = floor(uv * vec2(34.0, 44.0));
    vec2 f = fract(uv * vec2(34.0, 44.0));
    float h1 = wHash21(cell);
    float h2 = wHash21(cell + vec2(17.3, 9.1));
    vec2 center = vec2(0.22 + 0.56 * h1, 0.22 + 0.56 * h2);
    float d = length(f - center);
    float present = step(0.84, wHash21(cell + vec2(5.2, 13.7)));
    float twinkle = 0.45 + 0.55 * sin(t * (2.2 + 3.0 * h1) + h2 * 6.28318);
    return present * twinkle * exp(-d * d * 42.0);
}

void main() {
    float kGold = stSaturate(WingState.x);
    float fPurple = stSaturate(WingState.y);
    float timeSec = WingState.z;
    float pulse = stSaturate(WingState.w);

    float lx = WingLight.x;
    float ly = WingLight.y;
    float isSecondary = stSaturate(WingLight.z);

    vec2 invTex = max(WingTexInfo.xy, vec2(1.0e-4));
    float hasMask = WingTexInfo.z;

    float modeRaw = vMeta.r;
    float isRight = vMeta.g;
    float depthMul = vMeta.b;
    float localAlpha = vMeta.a;

    // 顶层一致控制流：先采样彩色基图、4-tap 高度邻域与语义掩码
    vec2 uvClamped = clamp(vUv, vec2(0.001), vec2(0.999));
    vec4 baseSamp = textureLod(Sampler0, uvClamped, 0.0);
    vec4 maskSamp = (hasMask > 0.5)
        ? textureLod(Sampler1, uvClamped, 0.0)
        : vec4(0.35, 0.25, 0.20, 0.10);

    vec4 sL = textureLod(Sampler0, clamp(uvClamped - vec2(invTex.x, 0.0), vec2(0.001), vec2(0.999)), 0.0);
    vec4 sR = textureLod(Sampler0, clamp(uvClamped + vec2(invTex.x, 0.0), vec2(0.001), vec2(0.999)), 0.0);
    vec4 sU = textureLod(Sampler0, clamp(uvClamped - vec2(0.0, invTex.y), vec2(0.001), vec2(0.999)), 0.0);
    vec4 sD = textureLod(Sampler0, clamp(uvClamped + vec2(0.0, invTex.y), vec2(0.001), vec2(0.999)), 0.0);

    if (localAlpha <= 0.004) {
        discard;
    }

    // ── 分支 1：翼缘解析圆形龙烬 / 星屑微粒 ──
    if (modeRaw >= 0.5) {
        vec2 p = vUv * 2.0 - vec2(1.0);
        float d = length(p);
        if (d >= 1.0) {
            discard;
        }
        float fall = 1.0 - d;
        float glow = fall * fall;
        float core = exp(-d * d * 9.0);
        float a = glow * localAlpha;
        if (a <= 0.004) {
            discard;
        }
        vec3 c1 = vec3(0.56, 0.22, 0.96);
        vec3 c2 = vec3(1.00, 0.68, 0.16);
        vec3 c3 = mix(vec3(0.72, 0.28, 1.00), vec3(0.98, 0.78, 0.30), isRight * 0.75);
        vec3 emberTint = mix(mix(c1, c2, kGold), c3, fPurple);
        vec3 col = mix(emberTint, vec3(1.0, 0.96, 0.92), core * 0.62) * (1.08 * depthMul);
        fragColor = vec4(stSanitize(col) * a, a);
        return;
    }

    // ── 分支 2：魔龙翼精绘蒙皮网格（四通道语义材质 + Sobel 浮雕打光 + 三态重映射） ──
    // 最右侧肩根端（藏于碑框背后）柔和淡隐，避免强视差时露出贴图切边
    float rootEdgeFade = 1.0 - smoothstep(0.958, 0.994, vUv.x);
    float a = baseSamp.a * localAlpha * rootEdgeFade;
    if (a <= 0.005) {
        discard;
    }

    float memMask = stSaturate(maskSamp.r);
    float memCenter = stSaturate(maskSamp.g);
    float boneRidge = stSaturate(maskSamp.b);
    float edgeBand = stSaturate(maskSamp.a);
    float boneMask = 1.0 - memMask;

    // 1. 4-tap 实时浮雕法线（右翼翻转 X 梯度，保证左右翼对鼠标方向光一致受光）
    float lumC = dot(baseSamp.rgb, vec3(0.299, 0.587, 0.114));
    float lumL = dot(sL.rgb, vec3(0.299, 0.587, 0.114)) * sL.a;
    float lumR = dot(sR.rgb, vec3(0.299, 0.587, 0.114)) * sR.a;
    float lumU = dot(sU.rgb, vec3(0.299, 0.587, 0.114)) * sU.a;
    float lumD = dot(sD.rgb, vec3(0.299, 0.587, 0.114)) * sD.a;
    float sideFlip = (isRight > 0.5) ? -1.0 : 1.0;
    float reliefScale = mix(2.85, 1.35, memMask);
    vec3 N = normalize(vec3((lumL - lumR) * reliefScale * sideFlip, (lumU - lumD) * reliefScale, 0.72));

    vec3 lightDir = normalize(vec3(lx * 0.70 + 0.18, -ly * 0.55 + 0.36, 0.80));
    vec3 H = normalize(lightDir + vec3(0.0, 0.0, 1.0));
    float ndl = stSaturate(dot(N, lightDir));
    float specBone = stSafePow(stSaturate(dot(N, H)), 42.0) * boneMask;
    float specMem = stSafePow(stSaturate(dot(N, H)), 14.0) * memMask;

    // 2. 动态能量场（呼吸节奏、枝状皮下裂脉、三态星尘与切态冲击波）
    float breath = 0.76 + 0.24 * sin(timeSec * 2.15 + isRight * 0.45 + isSecondary * 1.1);
    float veinField = evalVeinField(uvClamped, timeSec + isSecondary * 2.7);
    float starDust = evalStarDust(uvClamped, timeSec + isRight * 1.9);
    float distFromRoot = stSaturate(1.0 - uvClamped.x);
    float pulseWave = pulse * exp(-pow((distFromRoot - (1.0 - pulse)) / 0.18, 2.0));

    // 3. 三态差异化基色重映射
    // 形态一（封印淬血）：深炭冷黑曜骨甲 + 暗渊冷紫厚皮革（不含暖金）
    vec3 bone1 = baseSamp.rgb * vec3(0.80, 0.78, 0.96) * (0.60 + 0.62 * ndl);
    bone1 += vec3(0.54, 0.30, 0.90) * (specBone * 0.34 + boneRidge * (0.10 + 0.14 * ndl));
    vec3 mem1 = baseSamp.rgb * vec3(0.68, 0.56, 0.92) * (0.58 + 0.48 * ndl);
    mem1 += vec3(0.40, 0.12, 0.80) * (memCenter * 0.10 * breath + veinField * memCenter * 0.14 * breath);
    mem1 += vec3(0.48, 0.20, 0.86) * (edgeBand * memMask * 0.09);
    vec3 col1 = mix(bone1, mem1, memMask);

    // 形态二（龙魂复苏）：深炭焦黑曜基底 + 骨节金缮高光棱 + 黑曜暗紫皮革下炽熔金裂脉与灼金尾缘
    vec3 darkObs2 = vec3(lumC) * vec3(0.72, 0.60, 0.66);
    vec3 bone2 = mix(baseSamp.rgb * vec3(0.72, 0.66, 0.72), darkObs2, 0.45) * (0.56 + 0.66 * ndl);
    float kintsugiBevel = stSafePow(boneRidge, 1.30);
    bone2 += vec3(1.00, 0.72, 0.18) * (kintsugiBevel * (0.44 + 0.36 * ndl + 0.16 * breath) + specBone * 0.48);
    bone2 += vec3(0.95, 0.48, 0.08) * (edgeBand * boneMask * 0.15);

    // 翼膜锚定深暗紫黑曜皮革基底，对比衬托纤细炽熔金裂脉
    vec3 mem2 = vec3(lumC) * vec3(0.48, 0.28, 0.44) * (0.52 + 0.46 * ndl);
    float veinMask2 = stSafePow(veinField, 1.15) * (0.32 + 0.68 * memCenter);
    float sss2 = stSafePow(memCenter, 1.75) * (0.18 + 0.09 * breath);
    mem2 += vec3(0.68, 0.22, 0.04) * sss2;
    mem2 += mix(vec3(0.96, 0.42, 0.05), vec3(1.00, 0.86, 0.30), veinMask2) * (veinMask2 * (0.94 + 0.26 * breath));
    mem2 += vec3(1.00, 0.68, 0.16) * (edgeBand * memMask * (0.24 + 0.10 * breath));
    vec3 col2 = mix(bone2, mem2, memMask);

    // 形态三（神陨夜陨）：深渊黑曜骨甲配古金锋棱点睛 + 翼膜深暗紫皮革与锐细星渊裂隙、星尘
    float secVeinDamp = mix(1.0, 0.68, isSecondary);
    vec3 bone3 = baseSamp.rgb * vec3(0.72, 0.64, 0.94) * (0.54 + 0.66 * ndl);
    float regalGold = stSafePow(boneRidge, 1.38);
    bone3 += vec3(1.00, 0.80, 0.28) * (regalGold * (0.48 + 0.34 * ndl) * mix(1.0, 0.70, isSecondary) + specBone * 0.32);
    bone3 += vec3(0.64, 0.24, 1.00) * (specBone * 0.26 + edgeBand * boneMask * 0.16);

    vec3 mem3 = baseSamp.rgb * vec3(0.58, 0.38, 0.92) * (0.50 + 0.46 * ndl);
    float riftMask3 = stSafePow(veinField, 1.35) * (0.24 + 0.76 * memCenter);
    float abyssCore3 = stSafePow(memCenter, 1.65);
    mem3 += vec3(0.42, 0.10, 0.88) * (abyssCore3 * (0.20 + 0.10 * breath) * secVeinDamp);
    mem3 += mix(vec3(0.66, 0.20, 1.00), vec3(0.98, 0.84, 0.44), riftMask3 * 0.46) * (riftMask3 * (0.76 + 0.22 * breath) * secVeinDamp);
    mem3 += mix(vec3(0.94, 0.76, 1.00), vec3(1.00, 0.86, 0.44), step(0.50, uvClamped.y)) * (starDust * (0.25 + 0.75 * abyssCore3) * 1.15 * secVeinDamp);
    mem3 += vec3(0.72, 0.28, 1.00) * (edgeBand * memMask * (0.22 + 0.10 * breath));
    vec3 col3 = mix(bone3, mem3, memMask);

    vec3 col = mix(mix(col1, col2, kGold), col3, fPurple);

    // 皮革与骨甲统一细腻高光补光
    vec3 memSpecTint = mix(mix(vec3(0.66, 0.42, 0.96), vec3(1.00, 0.74, 0.34), kGold), vec3(0.84, 0.52, 1.00), fPurple);
    col += memSpecTint * (specMem * 0.14);

    // 切态瞬间沿翼根向翼尖扫过的赋能冲击波
    vec3 pulseCol = mix(mix(vec3(0.68, 0.30, 1.00), vec3(1.00, 0.78, 0.26), kGold), vec3(0.86, 0.48, 1.00), fPurple);
    col += pulseCol * (pulseWave * (0.35 + 0.55 * max(boneRidge, veinField * memMask)));

    // 靠近石碑背面的翼根柔和投射阴影（使翅膀自然衔接于石碑之后）
    float steleAo = mix(1.0, 0.44, smoothstep(0.76, 0.96, uvClamped.x));
    col *= steleAo * depthMul;

    // 保持三态翼膜略有薄透质感，骨甲保持实体厚重
    float memAlphaMod = mix(1.0, mix(0.96, 0.90, max(kGold, fPurple) * memCenter), memMask);
    float outA = stSaturate(a * memAlphaMod);
    fragColor = vec4(stSanitize(col) * outA, outA);
}
