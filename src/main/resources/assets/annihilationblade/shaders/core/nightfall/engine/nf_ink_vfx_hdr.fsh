#version 150

#moj_import <annihilationblade:st_common.glsl>

// 永夜引擎 HDR 加法层国风水墨流光 / 古龙篆纹气环 / 雷电弧 / 弯月墨风弧 / 深渊空间裂口 / 暗曜碎屑着色器
// VfxMeta.x: 0=水墨丝带, 1=古龙气环, 2=3D雷电弧, 3=拍翼弯月墨风弧, 4=2x2深渊空间撕裂爪痕, 5=2x2暗曜残鳞碎屑
uniform sampler2D Sampler0; // R32F 场景硬件深度
uniform sampler2D Sampler1; // 对应模式多通道 RGBA 贴图
uniform sampler3D Noise3D;  // GL_TEXTURE12 64^3 体积噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 VfxMeta;       // x=mode(0..5), y=form01, z=hdrGain, w=hasNoise3D

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in float vViewDist;

out vec4 fragColor;

float evalLinearDepth(vec2 screenUv) {
    float rawDepth = textureLod(Sampler0, clamp(screenUv, vec2(0.001), vec2(0.999)), 0.0).r;
    if (rawDepth >= 0.99995) {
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
    float n2 = stNoise3(p * 4.8 + vec3(1.9, 3.3, 2.7));
    return vec4(n1, n2, fract(n1 * 2.07 + n2), n1 * 0.55 + n2 * 0.45);
}

vec3 evalHdrPalette(float form, float goldSelect) {
    vec3 cPurple = vec3(0.46, 0.042, 1.98);
    vec3 cCrimson = vec3(0.92, 0.030, 0.68);
    vec3 cMolten = vec3(2.45, 1.48, 0.16);
    vec3 cAntique = vec3(2.26, 1.35, 0.15);
    vec3 f1 = mix(cPurple, cCrimson, smoothstep(0.62, 0.94, goldSelect) * 0.32);
    if (form < 0.22) {
        return f1;
    }
    if (goldSelect < 0.015) {
        return cPurple;
    }
    vec3 f2 = mix(cPurple * 0.84, cMolten, smoothstep(0.18, 0.52, goldSelect));
    vec3 f3Purple = vec3(0.34, 0.015, 1.88);
    vec3 f3 = mix(f3Purple, cAntique, smoothstep(0.48, 0.76, goldSelect));
    float t12 = smoothstep(0.22, 0.46, form);
    float t23 = smoothstep(0.56, 0.88, form);
    return mix(mix(f1, f2, t12), f3, t23);
}

void main() {
    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    float sceneLinZ = evalLinearDepth(screenUv);
    float hasTex = VfxMeta.w;
    float mode = VfxMeta.x;
    float form = stSaturate(VfxMeta.y);
    float gain = max(VfxMeta.z, 0.0);

    vec3 nP = vec3(vUv * 1.4, vColor.b * 4.7) + vec3(-StTime * 0.55, StTime * 0.25, 0.0);
    vec4 n0 = sampleNoise3(nP, hasTex);

    float depthFade = stSaturate((sceneLinZ - vViewDist + 0.14) / 0.32);
    if (depthFade <= 0.004 || vColor.a <= 0.004) {
        discard;
    }

    vec3 hdr = vec3(0.0);

    if (mode < 0.5) {
        // Mode 0: 龙气水墨丝带 HDR 紫金燃锋与飞白电丝（中轴收暗留浓墨骨，边缘流光燃锋）
        float crossDist = abs(vUv.y * 2.0 - 1.0);
        float scrollU = fract(vUv.x * 3.0 - StTime * (1.15 + 0.50 * vColor.g) + vColor.b * 3.1 + (n0.r - 0.5) * 0.045);
        float flameV = clamp(1.0 - crossDist * (0.86 + 0.07 * n0.g) + (n0.b - 0.5) * 0.055, 0.02, 0.99);
        vec4 tex = textureLod(Sampler1, vec2(scrollU, flameV), 0.75);

        float endEnv = smoothstep(0.0, 0.12, vUv.x) * (1.0 - smoothstep(0.84, 1.0, vUv.x));
        float edgeRim = smoothstep(0.36, 0.88, crossDist);
        float flowPulse = 0.74 + 0.44 * stSafePow(0.5 + 0.5 * sin(vUv.x * 9.5 - StTime * 5.2 + vColor.b * 6.28318), 3.0);
        vec3 colEdge = evalHdrPalette(form, stSaturate(vColor.r * (0.24 + 0.76 * edgeRim)));
        vec3 colSpark = evalHdrPalette(form, stSaturate(vColor.r * 0.98));
        float crest = stSafePow(stSaturate(tex.g), 2.05) * (0.10 + 0.90 * edgeRim);
        float filaments = stSafePow(stSaturate(tex.b), 2.05) * (0.22 + 0.78 * edgeRim);
        hdr = (colEdge * (crest * 0.74 * flowPulse) + colSpark * (filaments * 1.12)) * endEnv;
    } else if (mode < 1.5) {
        // Mode 1: 古龙篆纹气环 HDR（清晰旋转古龙铭文环 + 离心飞白斩锋，控能防糊白）
        float rad = length(vUv);
        if (rad >= 1.02) {
            discard;
        }
        float spin = StTime * (0.85 + 0.45 * vColor.b) + vColor.b * 6.28318;
        float cs = cos(spin), sn = sin(spin);
        vec2 rotUv = vec2(vUv.x * cs - vUv.y * sn, vUv.x * sn + vUv.y * cs);
        vec2 sampleUv = clamp(rotUv * 0.5 + 0.5 + (n0.rg - 0.5) * 0.020, vec2(0.005), vec2(0.995));
        vec4 ring = textureLod(Sampler1, sampleUv, 0.0);

        float runeBand = smoothstep(0.32, 0.40, rad) * (1.0 - smoothstep(0.50, 0.58, rad));
        float life01 = stSaturate(vColor.g);
        float diss = smoothstep((1.0 - life01) * 0.60 - 0.15, (1.0 - life01) * 0.60 + 0.25, ring.a + n0.b * 0.22);
        float f3Ring = smoothstep(0.65, 0.90, form);
        vec3 runeCol = evalHdrPalette(form, stSaturate(vColor.r * (0.84 + 0.16 * runeBand)));
        vec3 slashCol = evalHdrPalette(form, stSaturate(0.28 * vColor.r));
        float runeSharp = stSafePow(stSaturate(ring.g), mix(1.45, 2.05, f3Ring));
        float slashSharp = stSafePow(stSaturate(ring.b), mix(1.55, 2.10, f3Ring));
        hdr = (runeCol * (runeSharp * (mix(0.46, 0.34, f3Ring) + mix(0.92, 0.84, f3Ring) * runeBand)) + slashCol * (slashSharp * mix(0.62, 0.54, f3Ring))) * diss;
    } else if (mode < 2.5) {
        // Mode 2: 3D 高频分叉锯齿紫金雷电弧（三态收窄白芯并加深冷靛帝紫电鞘）
        vec2 boltUv = clamp(vUv, vec2(0.004), vec2(0.996));
        vec4 bolt = textureLod(Sampler1, boltUv, 0.0);
        if (bolt.a <= 0.015) {
            discard;
        }
        float flicker = 0.86 + 0.34 * sin(StTime * 42.0 + vColor.b * 19.0);
        float f3Bolt = smoothstep(0.65, 0.90, form);
        vec3 boltHueBase = evalHdrPalette(form, vColor.r);
        float coreGoldMask = step(0.015, vColor.r) * smoothstep(0.45, 0.88, vColor.r) * smoothstep(0.24, 0.52, form);
        vec3 f3SheathHue = mix(vec3(0.30, 0.008, 2.08), vec3(2.14, 1.22, 0.11), coreGoldMask);
        vec3 boltHue = mix(boltHueBase, f3SheathHue, f3Bolt);
        vec3 coreTintBase = mix(vec3(1.58, 1.04, 2.85), vec3(2.85, 2.24, 0.88), coreGoldMask);
        vec3 coreTintF3 = mix(vec3(0.76, 0.24, 2.55), vec3(2.38, 1.42, 0.18), coreGoldMask);
        vec3 coreTint = mix(coreTintBase, coreTintF3, f3Bolt);
        float coreSharp = stSafePow(stSaturate(bolt.r), mix(1.32, 2.35, f3Bolt));
        float sheathVal = stSafePow(stSaturate(bolt.g), mix(1.05, 1.15, f3Bolt));
        hdr = (coreTint * (coreSharp * mix(2.15, 1.22, f3Bolt)) + boltHue * (sheathVal * mix(2.25, 2.32, f3Bolt) + bolt.b * 0.56)) * flicker;
    } else if (mode < 3.5) {
        // Mode 3: 拍翼弯月裂空墨风弧 HDR（三态压低中腹保持黑墨骨底，仅在最外刀锋燃出深紫暗金）
        vec2 sampleUv = clamp(vUv + (n0.rg - 0.5) * 0.018, vec2(0.006), vec2(0.994));
        vec4 tex = textureLod(Sampler1, sampleUv, 0.0);
        if (tex.a <= 0.015) {
            discard;
        }
        float life01 = stSaturate(vColor.g);
        float diss = smoothstep((1.0 - life01) * 0.72 - 0.16, (1.0 - life01) * 0.72 + 0.24, tex.a + n0.b * 0.28);
        float pulse = 0.88 + 0.20 * sin(StTime * 18.0 + vColor.b * 23.0);
        float f3Arc = smoothstep(0.65, 0.90, form);
        float goldMask = step(0.015, vColor.r) * smoothstep(0.24, 0.50, form) * vColor.r;
        vec3 purpleCol = evalHdrPalette(form, 0.16 * vColor.r);
        vec3 edgeCol = evalHdrPalette(form, 0.96 * vColor.r);
        vec3 hotCore = mix(vec3(0.72, 0.09, 2.30), vec3(2.40, 1.44, 0.18), goldMask);
        float pVal = stSafePow(stSaturate(tex.g), mix(1.40, 2.35, f3Arc));
        float gVal = stSafePow(stSaturate(tex.b), mix(1.32, 2.15, f3Arc));
        float hVal = stSafePow(stSaturate(tex.b), mix(2.80, 3.60, f3Arc));
        float boneSuppress = mix(1.0, 1.0 - smoothstep(0.55, 0.92, tex.r) * (1.0 - smoothstep(0.32, 0.72, max(tex.g, tex.b))), f3Arc);
        hdr = (purpleCol * (pVal * mix(0.96, 0.74, f3Arc)) + edgeCol * (gVal * mix(1.06, 0.94, f3Arc)) + hotCore * (hVal * 0.40)) * boneSuppress * diss * pulse;
    } else if (mode < 4.5) {
        // Mode 4: 2x2 深渊空间撕裂爪痕 HDR（裂口内腔压零保持漆黑虚空洞，外唇燃出高饱和紫金裂焰）
        vec2 cellBase = floor(clamp(vUv, vec2(0.001), vec2(0.999)) * 2.0) * 0.5;
        vec2 sampleUv = clamp(vUv + (n0.rg - 0.5) * 0.008, cellBase + vec2(0.008), cellBase + vec2(0.492));
        vec4 tex = textureLod(Sampler1, sampleUv, 0.0);
        if (tex.a <= 0.015) {
            discard;
        }
        float life01 = stSaturate(vColor.g);
        float diss = smoothstep((1.0 - life01) * 0.68 - 0.18, (1.0 - life01) * 0.68 + 0.24, tex.a + n0.b * 0.22);
        float crackle = 0.86 + 0.24 * sin(StTime * 28.0 + vColor.b * 37.0);
        float goldMask = step(0.015, vColor.r) * smoothstep(0.24, 0.50, form) * vColor.r;
        float voidHoleSuppress = 1.0 - smoothstep(0.68, 0.94, tex.r) * (1.0 - smoothstep(0.18, 0.45, max(tex.g, tex.b)));
        vec3 flameCol = evalHdrPalette(form, 0.16 * vColor.r);
        vec3 crackCol = evalHdrPalette(form, 0.96 * vColor.r);
        vec3 hotLip = mix(vec3(0.88, 0.16, 2.45), vec3(2.50, 1.55, 0.22), goldMask);
        float fVal = stSafePow(stSaturate(tex.g), 1.35);
        float cVal = stSafePow(stSaturate(tex.b), 1.25);
        float hVal = stSafePow(stSaturate(tex.b), 2.55);
        hdr = (flameCol * (fVal * 1.12) + crackCol * (cVal * 1.22) + hotLip * (hVal * 0.52)) * voidHoleSuppress * diss * crackle;
    } else {
        // Mode 5: 2x2 暗曜龙鳞与焦焰残膜碎屑 HDR（紫焰曳尾 + 熔金岩浆裂缝与灼热刃锋）
        vec2 cellBase = floor(clamp(vUv, vec2(0.001), vec2(0.999)) * 2.0) * 0.5;
        vec2 sampleUv = clamp(vUv, cellBase + vec2(0.008), cellBase + vec2(0.492));
        vec4 tex = textureLod(Sampler1, sampleUv, 0.0);
        if (tex.a <= 0.015) {
            discard;
        }
        float life01 = stSaturate(vColor.g);
        float diss = smoothstep((1.0 - life01) * 0.72 - 0.22, (1.0 - life01) * 0.72 + 0.20, tex.a + n0.b * 0.18);
        float shimmer = 0.88 + 0.22 * sin(StTime * 14.0 + vColor.b * 27.0);
        vec3 flameCol = evalHdrPalette(form, 0.18 * vColor.r);
        vec3 magmaCol = evalHdrPalette(form, 0.96 * vColor.r);
        float fVal = stSafePow(stSaturate(tex.g), 1.30);
        float mVal = stSafePow(stSaturate(tex.b), 1.18);
        hdr = (flameCol * (fVal * 1.32) + magmaCol * (mVal * 1.54)) * diss * shimmer;
    }

    hdr *= vColor.a * gain * depthFade;
    hdr = clamp(stSanitize(hdr), vec3(0.0), vec3(4.5));
    fragColor = vec4(hdr, 0.0);
}
