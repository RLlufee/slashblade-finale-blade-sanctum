#version 150

#moj_import <annihilationblade:st_common.glsl>

// 永夜引擎 Body 预乘层国风水墨特效着色器（压暗白昼背景，提供浓墨骨架、虚空裂口与黑曜碎屑体）
// VfxMeta.x: 0=水墨魔焰丝带, 1=古龙破环气环, 3=拍翼弯月墨风弧, 4=2x2深渊空间撕裂爪痕, 5=2x2暗曜残鳞碎屑
uniform sampler2D Sampler0; // R32F 场景硬件深度
uniform sampler2D Sampler1; // 对应模式多通道 RGBA 贴图
uniform sampler3D Noise3D;  // GL_TEXTURE12 64^3 体积噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 VfxMeta;       // x=mode(0/1/3/4/5), y=form01, z=gain, w=hasNoise3D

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

vec3 evalVfxTint(float form, float goldSelect) {
    vec3 cPurple = vec3(0.40, 0.036, 1.72);
    vec3 cCrimson = vec3(0.84, 0.028, 0.62);
    vec3 cMolten = vec3(2.22, 1.34, 0.14);
    vec3 cAntique = vec3(2.04, 1.22, 0.14);
    vec3 f1 = mix(cPurple, cCrimson, smoothstep(0.65, 0.95, goldSelect) * 0.32);
    if (form < 0.22) {
        return f1;
    }
    if (goldSelect < 0.015) {
        return cPurple;
    }
    vec3 f2 = mix(cPurple * 0.84, cMolten, smoothstep(0.20, 0.56, goldSelect));
    vec3 f3 = mix(cPurple, cAntique, smoothstep(0.50, 0.78, goldSelect));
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

    float depthFade = stSaturate((sceneLinZ - vViewDist + 0.14) / 0.34);
    if (depthFade <= 0.004 || vColor.a <= 0.004) {
        discard;
    }

    if (mode < 0.5) {
        // Mode 0: 黑芯国风水墨魔焰龙气绸带（低频平滑笔触主体，避免高频噪点颗粒感）
        float crossDist = abs(vUv.y * 2.0 - 1.0);
        float scrollU = fract(vUv.x * 3.0 - StTime * (1.15 + 0.50 * vColor.g) + vColor.b * 3.1 + (n0.r - 0.5) * 0.045);
        float flameV = clamp(1.0 - crossDist * (0.86 + 0.07 * n0.g) + (n0.b - 0.5) * 0.055, 0.02, 0.99);
        vec4 tex = textureLod(Sampler1, vec2(scrollU, flameV), 0.75);

        float endEnv = smoothstep(0.0, 0.12, vUv.x) * (1.0 - smoothstep(0.84, 1.0, vUv.x));
        float coreEnv = 1.0 - smoothstep(0.32, 0.92, crossDist);
        float inkSolid = smoothstep(0.18, 0.62, max(tex.r * 1.12, tex.a * 0.96));
        float inkMask = mix(coreEnv * coreEnv, inkSolid * coreEnv, 0.62) * endEnv;
        float outAlpha = stSaturate(inkMask * vColor.a * gain * 0.94 * depthFade);
        if (outAlpha <= 0.018) {
            discard;
        }
        vec3 rimTint = evalVfxTint(form, stSaturate(vColor.r * (0.30 + 0.70 * tex.b)));
        float edgeMask = smoothstep(0.38, 0.88, crossDist) * stSafePow(tex.g, 2.15);
        vec3 inkCol = vec3(0.0005, 0.0002, 0.0018) * (0.82 + 0.25 * tex.r)
                    + rimTint * (edgeMask * 0.16);
        fragColor = vec4(stSanitize(inkCol * outAlpha), outAlpha);
        return;
    }

    if (mode < 1.5) {
        // Mode 1: 古龙水墨破环龙威气环（Body 墨环基底 + 飞墨雾气；三态加重浓黑焦墨边）
        float rad = length(vUv);
        if (rad >= 1.02) {
            discard;
        }
        float spin = StTime * (0.85 + 0.45 * vColor.b) + vColor.b * 6.28318;
        float cs = cos(spin), sn = sin(spin);
        vec2 rotUv = vec2(vUv.x * cs - vUv.y * sn, vUv.x * sn + vUv.y * cs);
        vec2 sampleUv = clamp(rotUv * 0.5 + 0.5 + (n0.rg - 0.5) * 0.025, vec2(0.005), vec2(0.995));
        vec4 ring = textureLod(Sampler1, sampleUv, 0.0);

        float life01 = stSaturate(vColor.g);
        float diss = smoothstep((1.0 - life01) * 0.65 - 0.15, (1.0 - life01) * 0.65 + 0.25, ring.a + n0.b * 0.25);
        float f3Ring = smoothstep(0.65, 0.90, form);
        float rawRingMask = max(ring.r * mix(1.0, 1.38, f3Ring), ring.a * mix(0.84, 1.05, f3Ring));
        float outAlpha = stSaturate(rawRingMask * diss * vColor.a * gain * mix(0.92, 0.99, f3Ring) * depthFade);
        if (outAlpha <= 0.015) {
            discard;
        }
        vec3 rimTint = evalVfxTint(form, vColor.r * 0.55);
        vec3 inkCol = mix(vec3(0.0008, 0.0004, 0.0026), vec3(0.0002, 0.0001, 0.0009), f3Ring)
                    + rimTint * (stSafePow(ring.g, 1.8) * mix(0.12, 0.10, f3Ring));
        fragColor = vec4(stSanitize(inkCol * outAlpha), outAlpha);
        return;
    }

    if (mode < 3.5) {
        // Mode 3: 拍翼弯月裂空墨风弧（浓黑水墨飞白弧主体压暗背景；三态强化纯黑墨骨底对标虚空爪痕）
        vec2 sampleUv = clamp(vUv + (n0.rg - 0.5) * 0.018, vec2(0.006), vec2(0.994));
        vec4 tex = textureLod(Sampler1, sampleUv, 0.0);
        float life01 = stSaturate(vColor.g);
        float diss = smoothstep((1.0 - life01) * 0.72 - 0.16, (1.0 - life01) * 0.72 + 0.24, tex.a + n0.b * 0.28);
        float f3Arc = smoothstep(0.65, 0.90, form);
        float inkBase = max(tex.r * mix(1.05, 1.48, f3Arc), tex.a * mix(0.78, 1.10, f3Arc));
        float inkMask = mix(inkBase, smoothstep(0.12, 0.62, inkBase), f3Arc) * diss;
        float outAlpha = stSaturate(inkMask * vColor.a * gain * mix(0.95, 0.99, f3Arc) * depthFade);
        if (outAlpha <= 0.015) {
            discard;
        }
        vec3 purpleTint = evalVfxTint(form, 0.22 * vColor.r);
        vec3 goldTint = evalVfxTint(form, 0.94 * vColor.r);
        vec3 inkCol = mix(vec3(0.0007, 0.0003, 0.0024), vec3(0.00018, 0.00008, 0.00075), f3Arc) * (0.72 + 0.35 * tex.r)
                    + purpleTint * (stSafePow(tex.g, mix(1.8, 2.3, f3Arc)) * mix(0.10, 0.07, f3Arc))
                    + goldTint * (stSafePow(tex.b, mix(1.9, 2.4, f3Arc)) * mix(0.09, 0.07, f3Arc));
        fragColor = vec4(stSanitize(inkCol * outAlpha), outAlpha);
        return;
    }

    if (mode < 4.5) {
        // Mode 4: 2x2 深渊空间撕裂爪痕（裂口内腔漆黑虚空实体吞光 + 外缘暗烟，按格钳位防止跨格采样）
        vec2 cellBase = floor(clamp(vUv, vec2(0.001), vec2(0.999)) * 2.0) * 0.5;
        vec2 sampleUv = clamp(vUv + (n0.rg - 0.5) * 0.008, cellBase + vec2(0.008), cellBase + vec2(0.492));
        vec4 tex = textureLod(Sampler1, sampleUv, 0.0);
        float life01 = stSaturate(vColor.g);
        float diss = smoothstep((1.0 - life01) * 0.68 - 0.18, (1.0 - life01) * 0.68 + 0.24, tex.a + n0.b * 0.22);
        float voidMask = max(tex.r * 1.18, tex.a * 0.86) * diss;
        float outAlpha = stSaturate(voidMask * vColor.a * gain * 0.98 * depthFade);
        if (outAlpha <= 0.015) {
            discard;
        }
        vec3 lipTint = evalVfxTint(form, 0.26 * vColor.r);
        vec3 voidCol = vec3(0.0002, 0.0001, 0.0009) + lipTint * (stSafePow(tex.g, 2.0) * 0.08);
        fragColor = vec4(stSanitize(voidCol * outAlpha), outAlpha);
        return;
    }

    // Mode 5: 2x2 暗曜龙鳞与焦焰残膜碎屑（黑曜石刻面雕塑主体 + 翻滚冷钢反光）
    vec2 cellBase = floor(clamp(vUv, vec2(0.001), vec2(0.999)) * 2.0) * 0.5;
    vec2 sampleUv = clamp(vUv, cellBase + vec2(0.008), cellBase + vec2(0.492));
    vec4 tex = textureLod(Sampler1, sampleUv, 0.0);
    float life01 = stSaturate(vColor.g);
    float diss = smoothstep((1.0 - life01) * 0.72 - 0.22, (1.0 - life01) * 0.72 + 0.20, tex.a + n0.b * 0.18);
    float outAlpha = stSaturate(tex.a * diss * vColor.a * gain * 0.99 * depthFade);
    if (outAlpha <= 0.015) {
        discard;
    }
    float glint = stSafePow(0.5 + 0.5 * sin(StTime * 6.8 + vColor.b * 31.4), 5.0) * smoothstep(0.42, 0.90, tex.r);
    vec3 stoneCol = mix(vec3(0.0045, 0.0030, 0.0110), vec3(0.072, 0.056, 0.125), tex.r)
                  + vec3(0.18, 0.15, 0.30) * glint
                  + evalVfxTint(form, 0.24 * vColor.r) * (tex.g * 0.14)
                  + evalVfxTint(form, 0.94 * vColor.r) * (tex.b * 0.16);
    fragColor = vec4(stSanitize(stoneCol * outAlpha), outAlpha);
}
