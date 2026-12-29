#version 150

#moj_import <annihilationblade:st_common.glsl>

// 魔龙夜陨 Tooltip 3.0 左上角破框双龙圣环底阵片元着色器（预乘 Alpha 输出）
// Sampler0 = nf_gui_dragon_halo_mask.png（128x128：R=双龙图腾与符文环镂空掩码, B=底盘柔晕, A=外圆掩码）
uniform sampler2D Sampler0;

uniform vec4 HaloState; // x=kGold(0..1), y=fPurple(0..1), z=haloAngle(rad), w=alphaMul(0..1)
uniform vec4 HaloMeta;  // x=hasMaskTex(>0.5), y=transitionPulse(0..1), z=elapsedSec, w=unused

in vec2 texCoord0;

out vec4 fragColor;

mat2 nfHaloRot(float a) {
    float c = cos(a);
    float s = sin(a);
    return mat2(c, -s, s, c);
}

// 依据三态权重为双龙圣环浮雕着色（一态不含暖金；二态熔金；三态帝王紫主体配高光古金点睛）
vec3 tintHaloRelief(float lum, float kGold, float fPurple) {
    vec3 colSealed = mix(vec3(0.46, 0.14, 0.86), vec3(0.86, 0.56, 1.00), stSafePow(lum, 0.82));
    vec3 colAwakened = mix(vec3(0.76, 0.34, 0.04), vec3(1.00, 0.84, 0.36), stSafePow(lum, 0.78));
    vec3 colFinalPurple = mix(vec3(0.54, 0.14, 0.90), vec3(0.88, 0.48, 1.00), stSafePow(lum, 0.82));
    vec3 colFinalGold = vec3(0.98, 0.82, 0.40);
    vec3 colFinal = mix(colFinalPurple, colFinalGold, smoothstep(0.58, 0.92, lum) * 0.76);
    return mix(mix(colSealed, colAwakened, kGold), colFinal, fPurple);
}

vec3 tintAuraBase(float kGold, float fPurple) {
    vec3 aSealed = vec3(0.18, 0.04, 0.38);
    vec3 aAwakened = vec3(0.32, 0.14, 0.03);
    vec3 aFinal = vec3(0.24, 0.05, 0.44);
    return mix(mix(aSealed, aAwakened, kGold), aFinal, fPurple);
}

void main() {
    // 顶点面片覆盖半径 1.15 * haloR，r=1.0 对应底晕外缘，rHalo=1.0 对应圣环外缘
    vec2 p = texCoord0 * 2.0 - vec2(1.0);
    float r = length(p);
    if (r >= 1.0) {
        discard;
    }

    float kGold = stSaturate(HaloState.x);
    float fPurple = stSaturate(HaloState.y);
    float angle = HaloState.z;
    float alphaMul = stSaturate(HaloState.w);
    float hasMask = HaloMeta.x;
    float pulse = stSaturate(HaloMeta.y);
    float time = HaloMeta.z;

    float act = stSaturate(kGold + fPurple);
    float breath = 0.92 + 0.08 * sin(time * 2.2);

    // 1. 深渊暗紫柔底晕（深色底盘承托 3D 魔龙整刀与镂空双龙环，避免糊成实心亮圆饼）
    float bgA;
    if (r < 0.70) {
        bgA = mix(0.88, 0.62, smoothstep(0.12, 0.70, r));
    } else {
        bgA = mix(0.62, 0.0, smoothstep(0.70, 1.0, r));
    }
    vec3 bgCol = vec3(0.030, 0.012, 0.064);
    vec3 premulRgb = bgCol * bgA;
    float premulA = bgA;

    // 2. 主慢旋双龙圣环（仅以 R 通道镂空图腾驱动前景高光，B 通道仅作低强度内底氛围）
    vec2 pHalo = p * 1.15;
    float rHalo = r * 1.15;
    vec2 uvMain = nfHaloRot(-angle) * pHalo * 0.5 + vec2(0.5);
    vec2 uvInner = nfHaloRot(angle * 0.80) * (pHalo / 0.72) * 0.5 + vec2(0.5);

    vec4 sampMain = (hasMask > 0.5) ? textureLod(Sampler0, clamp(uvMain, vec2(0.002), vec2(0.998)), 0.0) : vec4(0.0);
    vec4 sampInner = (hasMask > 0.5) ? textureLod(Sampler0, clamp(uvInner, vec2(0.002), vec2(0.998)), 0.0) : vec4(0.0);

    float inMain = 1.0 - smoothstep(0.95, 1.00, rHalo);
    // 圆心区域适度压暗圣环纹样，为前景 3D 魔龙整刀留出暗曜衬底
    float centerWell = mix(0.42, 1.0, smoothstep(0.16, 0.58, rHalo));
    float diskAura = stSaturate(sampMain.b) * sampMain.a * inMain * (0.16 + 0.06 * act) * breath * centerWell;
    premulRgb += tintAuraBase(kGold, fPurple) * diskAura;

    float mainRelief = smoothstep(0.06, 0.78, sampMain.r) * sampMain.a * inMain * centerWell;
    float mainStrength = mix(0.82, 0.96, act) * breath * (1.0 + 0.16 * pulse);
    float srcMainA = stSaturate(mainRelief * mainStrength);
    vec3 srcMainCol = tintHaloRelief(sampMain.r, kGold, fPurple) * (1.06 + 0.20 * pulse);

    premulRgb = srcMainCol * srcMainA + premulRgb * (1.0 - srcMainA * 0.65);
    premulA = stSaturate(srcMainA + premulA * (1.0 - srcMainA));

    // 3. 二/三态反旋 0.72x 镂空内环虚影（同样仅取 R 通道）
    float inSub = 1.0 - smoothstep(0.68, 0.73, rHalo);
    float subRelief = smoothstep(0.10, 0.80, sampInner.r) * sampInner.a * inSub * act * centerWell;
    float srcSubA = stSaturate(subRelief * 0.30);
    vec3 srcSubCol = tintHaloRelief(sampInner.r, kGold, fPurple) * 1.15;
    premulRgb += srcSubCol * srcSubA;
    premulA = stSaturate(premulA + srcSubA * 0.50);

    // 4. 纤细暗金/紫罗兰外轨细环与刻度光晕（勾勒圣环外边界）
    float rimRing = exp(-pow((rHalo - 0.93) / 0.018, 2.0)) * (0.34 + 0.20 * act) * breath;
    float innerRing = exp(-pow((rHalo - 0.70) / 0.014, 2.0)) * (0.14 + 0.14 * act) * breath;
    vec3 rimCol = tintHaloRelief(0.88, kGold, fPurple);
    premulRgb += rimCol * (rimRing + innerRing);
    premulA = stSaturate(premulA + rimRing * 0.55);

    premulRgb *= alphaMul;
    premulA *= alphaMul;
    if (premulA <= 0.002) {
        discard;
    }
    fragColor = vec4(stSanitize(premulRgb), stSaturate(premulA));
}
