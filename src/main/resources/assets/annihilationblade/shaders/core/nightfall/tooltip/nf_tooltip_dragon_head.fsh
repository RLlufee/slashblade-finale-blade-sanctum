#version 150

// 魔龙夜陨 Tooltip 3.0 破框魔龙首片元着色器（预乘 Alpha 输出）
// 职责：内腔裁切背光与 3-tap 偏移剪影柔影 + 破框龙首实时三态调色 + 双瞳与紫焰巨口呼吸微芒

uniform sampler2D Sampler0; // nf_tooltip_dragon_head.png (512x868 RGBA)

// x=left, y=top, z=drawW, w=drawH
uniform vec4 HeadRect;
// x=clipX0, y=clipY0, z=clipX1, w=clipY1（内腔裁切框，仅约束背光与投影，不裁切龙首破框双角）
uniform vec4 ClipRect;
// x=kGold, y=fPurple, z=transitionPulse, w=timeSec
uniform vec4 HeadState;
// x=paraX, y=paraY, z=alphaMul, w=layoutScale
uniform vec4 HeadPara;

in vec2 guiPos;
out vec4 fragColor;

vec4 sampleHead(vec2 uv) {
    if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {
        return vec4(0.0);
    }
    return textureLod(Sampler0, uv, 0.0);
}

// 实时三态龙首配色（分离眉骨古金缝与双瞳/龙口紫光，免去 CPU 预烘焙 4 份图）
vec3 recolorHead(vec3 src, float kGold, float fPurple) {
    float lum = dot(src, vec3(0.299, 0.587, 0.114));
    float isWarmGold = clamp(((src.r - src.b) - 0.094) / 0.275, 0.0, 1.0)
                     * clamp(((src.g - src.b) + 0.039) / 0.216, 0.0, 1.0);
    float isPurpleGlow = clamp(((src.b - src.g) - 0.071) / 0.255, 0.0, 1.0)
                       * clamp(((src.r - src.g) + 0.098) / 0.314, 0.0, 1.0);

    // 一态：压暗脱去古金暖色转向冷峻黑曜紫铁甲，保留双瞳与口中幽紫冷光
    vec3 cold = vec3(
        lum * 0.72 + (src.r - lum) * 0.35,
        lum * 0.62 + (src.g - lum) * 0.30,
        lum * 0.88 + (src.b - lum) * 0.45
    );
    vec3 colSealed = vec3(
        mix(cold.r, lum * 0.60, isWarmGold * 0.65),
        mix(cold.g, lum * 0.50, isWarmGold * 0.72),
        mix(cold.b, lum * 0.78, isWarmGold * 0.45)
    );
    colSealed = mix(colSealed, src * vec3(0.96, 0.82, 1.05), isPurpleGlow * 0.50);
    colSealed *= vec3(0.84, 0.80, 0.92);

    // 二态：绽放眉骨与角棱古金金缮鳞缝
    vec3 colAwaken = src * vec3(1.04, 1.02, 0.98) + vec3(0.165, 0.094, -0.039) * isWarmGold;

    // 三态：高对比暗黑曜魔紫，保留眉棱角脊古金亮点
    vec3 colFinal = (src - 0.5) * vec3(1.08, 1.06, 1.10) + vec3(0.494, 0.471, 0.518)
                  + vec3(0.063, 0.039, 0.0) * isWarmGold
                  + vec3(0.055, 0.0, 0.094) * isPurpleGlow;

    return clamp(mix(mix(colSealed, colAwaken, kGold), colFinal, fPurple), 0.0, 1.0);
}

void main() {
    float alphaMul = clamp(HeadPara.z, 0.0, 1.0);
    if (alphaMul <= 0.002) {
        discard;
    }
    float kGold = HeadState.x;
    float fPurple = HeadState.y;
    float pulse = HeadState.z;
    float timeSec = HeadState.w;
    float sc = max(HeadPara.w, 0.20);
    float breath = 0.84 + 0.16 * sin(timeSec * 2.0);

    vec2 px = guiPos;
    vec2 uv = (px - HeadRect.xy) / max(HeadRect.zw, vec2(1.0));

    // 1. 内腔裁切区的龙首焦点背光与 3-tap 偏移剪影柔影
    float insideClip = step(ClipRect.x, px.x) * step(px.x, ClipRect.z)
                     * step(ClipRect.y, px.y) * step(px.y, ClipRect.w);
    vec3 underPremul = vec3(0.0);
    float underAlpha = 0.0;

    if (insideClip > 0.5) {
        vec2 auraCenter = vec2(HeadRect.x + HeadRect.z * 0.50, HeadRect.y + HeadRect.w * 0.613 - 2.0 * sc);
        float dAura = length(px - auraCenter) / (82.0 * sc);
        float auraFalloff = clamp(1.0 - dAura, 0.0, 1.0);
        auraFalloff = auraFalloff * auraFalloff;

        vec3 auraSealed = vec3(0.50, 0.15, 0.89) * (0.24 * breath);
        vec3 auraAwaken = mix(vec3(0.69, 0.22, 0.97) * (0.28 * breath), vec3(0.91, 0.56, 0.15) * (0.14 * breath), smoothstep(0.25, 0.72, dAura));
        vec3 auraFinal = vec3(0.75, 0.24, 1.0) * (0.32 * breath);
        vec3 auraCol = mix(mix(auraSealed, auraAwaken, kGold), auraFinal, fPurple);
        float auraA = auraFalloff * (0.28 * breath) * alphaMul;
        underPremul = auraCol * auraFalloff * alphaMul;
        underAlpha = auraA;

        // 上腔 12 颗柔和解析圆星烬微火（替代硬方块，加法叠加于龙头背光层之上）
        float emberCx = HeadRect.x + HeadRect.z * 0.50;
        float emberBaseY = ClipRect.y + 130.0 * sc;
        for (int i = 0; i < 12; i++) {
            float fi = float(i);
            float side = (mod(fi, 2.0) < 0.5) ? -1.0 : 1.0;
            float seed = fi * 1.73 + 0.4;
            float ph = fract(timeSec * (0.15 + mod(fi, 4.0) * 0.035) + seed * 0.37);
            float spreadX = (30.0 + mod(fi * 31.0, 76.0)) * sc;
            float ex = emberCx + side * spreadX + sin(timeSec * 1.4 + seed) * 5.0 * sc + HeadPara.x * 2.8 * sc;
            float ey = emberBaseY - ph * 116.0 * sc + HeadPara.y * 2.0 * sc;
            float er = (1.6 + mod(fi, 3.0) * 0.65) * sc;
            float dEmb = length(px - vec2(ex, ey)) / max(er, 0.5);
            float eMask = clamp(1.0 - dEmb, 0.0, 1.0);
            eMask = eMask * eMask;
            float ea = sin(ph * 3.14159265) * mix(0.55, 0.78, clamp(kGold + fPurple, 0.0, 1.0)) * alphaMul;
            float goldWeight = clamp(kGold * step(0.5, mod(fi, 3.0)) + fPurple * step(2.5, mod(fi, 4.0)), 0.0, 1.0);
            vec3 eCol = mix(vec3(0.84, 0.48, 1.0), vec3(1.0, 0.84, 0.42), goldWeight);
            vec3 eCore = mix(eCol, vec3(1.0, 0.96, 1.0), eMask * 0.65);
            underPremul += eCore * (eMask * ea);
            underAlpha = max(underAlpha, eMask * ea * 0.45);
        }

        // 3-tap 透明剪影偏移柔影
        vec2 sBase = vec2((5.0 + HeadPara.x * 4.4) * sc, (8.0 + HeadPara.y * 3.2) * sc);
        vec2 d1 = vec2(-3.4 * sc, -1.6 * sc);
        vec2 d2 = vec2( 3.4 * sc,  2.4 * sc);
        float sa0 = sampleHead((px - sBase - HeadRect.xy) / max(HeadRect.zw, vec2(1.0))).a;
        float sa1 = sampleHead((px - sBase - d1 - HeadRect.xy) / max(HeadRect.zw, vec2(1.0))).a;
        float sa2 = sampleHead((px - sBase - d2 - HeadRect.xy) / max(HeadRect.zw, vec2(1.0))).a;
        float shA = clamp((sa0 * 0.48 + (sa1 + sa2) * 0.22) * 0.82 * alphaMul, 0.0, 0.85);
        vec3 shRgb = vec3(0.016, 0.004, 0.039);
        // 阴影覆在背光之上
        underPremul = shRgb * shA + underPremul * (1.0 - shA);
        underAlpha = shA + underAlpha * (1.0 - shA);
    }

    // 2. 破框魔龙首主体（不裁切，双角破出顶框）
    vec4 rawHead = sampleHead(uv);
    float headA = rawHead.a * alphaMul;
    vec3 headRgb = recolorHead(rawHead.rgb, kGold, fPurple);

    vec3 outPremul = headRgb * headA + underPremul * (1.0 - headA);
    float outAlpha = headA + underAlpha * (1.0 - headA);

    // 3. 锚定双瞳 (0.354,0.613) / (0.647,0.612) 与紫焰巨口 (0.500,0.855) 的实时呼吸微芒
    float pulseBoost = 0.26 + 0.28 * breath + pulse * 0.55;
    vec2 eyeL = HeadRect.xy + HeadRect.zw * vec2(0.354, 0.613);
    vec2 eyeR = HeadRect.xy + HeadRect.zw * vec2(0.647, 0.612);
    vec2 maw = HeadRect.xy + HeadRect.zw * vec2(0.500, 0.855);

    float rEye = 12.5 * sc;
    float dEL = clamp(1.0 - length(px - eyeL) / rEye, 0.0, 1.0);
    float dER = clamp(1.0 - length(px - eyeR) / rEye, 0.0, 1.0);
    float eGlow = dEL * dEL + dER * dER;

    vec3 eyeCoreS = vec3(0.91, 0.66, 1.0);
    vec3 eyeEdgeS = vec3(0.64, 0.20, 1.0);
    vec3 eyeCoreA = vec3(1.0, 0.94, 0.74);
    vec3 eyeEdgeA = vec3(0.91, 0.50, 1.0);
    vec3 eyeCoreF = vec3(1.0, 0.93, 0.68);
    vec3 eyeEdgeF = vec3(0.82, 0.38, 1.0);
    vec3 eyeCore = mix(mix(eyeCoreS, eyeCoreA, kGold), eyeCoreF, fPurple);
    vec3 eyeEdge = mix(mix(eyeEdgeS, eyeEdgeA, kGold), eyeEdgeF, fPurple);
    vec3 eyeCol = mix(eyeEdge, eyeCore, clamp(max(dEL, dER) * 1.4, 0.0, 1.0));
    float eyeStr = mix(mix(0.52, 0.66, kGold), 0.74, fPurple) * pulseBoost * alphaMul;

    float dMaw = clamp(1.0 - length(px - maw) / (16.0 * sc), 0.0, 1.0);
    vec3 mawCol = vec3(0.75, 0.31, 1.0) * (dMaw * dMaw * 0.32 * pulseBoost * alphaMul);

    // 预乘加法叠加微芒（不拉爆 Alpha）
    vec3 glowAdd = eyeCol * (eGlow * eyeStr) + mawCol;
    outPremul += glowAdd;
    outAlpha = max(outAlpha, clamp(max(glowAdd.r, max(glowAdd.g, glowAdd.b)) * 0.65, 0.0, 1.0));

    if (outAlpha <= 0.002) {
        discard;
    }
    fragColor = vec4(clamp(outPremul, 0.0, 1.0), clamp(outAlpha, 0.0, 1.0));
}
