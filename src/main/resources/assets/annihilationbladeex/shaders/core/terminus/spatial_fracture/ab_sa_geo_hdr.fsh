#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_sa_common.glsl>

// 湮灭之刃 SA 实景 3D 几何高阈值 HDR 泛光层（仅锋刃/断口端盖/光子环/卡钳尖冲破 st_bloom_down 0.92 阈值）

uniform sampler2D Sampler1; // 世界深度 R32F
uniform sampler3D Noise3D;  // 64³ 体积噪声（GL_TEXTURE12）

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec4 CaptureMeta; // x=faceSize, y=captureReady, z=blueprintGlobal, w=0

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in vec3 vViewNorm;
in float vViewDist;
in float vSeed;
in float vExtra;
in float vAuxA;
in float vAuxB;
flat in int vPartId;

out vec4 fragColor;

float linearDepthFromR32F(vec2 uv) {
    float rawD = textureLod(Sampler1, clamp(uv, vec2(0.001), vec2(0.999)), 0.0).r;
    if (rawD >= 0.9999) {
        return 1.0e5;
    }
    vec4 ndc = vec4(uv * 2.0 - 1.0, rawD * 2.0 - 1.0, 1.0);
    vec4 viewP = InvProj * ndc;
    return length(viewP.xyz / max(abs(viewP.w), 1.0e-5));
}

void main() {
    vec2 fwUv = max(fwidth(vUv), vec2(1.0e-4));
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float worldDist = linearDepthFromR32F(screenUv);
    if (vViewDist > worldDist + 0.08) {
        discard;
    }

    float overload = clamp(vColor.r, 0.0, 1.0);
    float bpMix = clamp(max(vColor.g, CaptureMeta.z), 0.0, 1.0);
    float tone = clamp(vColor.b, 0.0, 1.0);
    float alpha = clamp(vColor.a, 0.0, 1.0);
    if (alpha <= 0.004) {
        discard;
    }

    vec3 viewDir = normalize(-vWorldRel + vec3(1.0e-5));
    vec3 wN = normalize(vWorldNorm + vec3(1.0e-5));
    float ndv = abs(dot(wN, viewDir));
    float fresnel = pow(1.0 - ndv, 3.2);
    vec3 n3 = textureLod(Noise3D, vWorldRel * 0.16 + vec3(0.0, AbTime * 0.08, vSeed), 0.0).rgb;

    vec3 emit = vec3(0.0);

    if (vPartId == 0) {
        // 炮环仅内外双折棱 1.5px 细线与端盖外圈 1.5px 金属切框触发真 Bloom（彻底根除满环斑马纹与惨白端盖！）
        float isCap = step(0.82, vAuxA);
        if (isCap > 0.5) {
            float capRim = smoothstep(0.82, 0.96, vAuxB);
            vec3 rimCol = mix(AB_SA_CYAN, AB_SA_SILVER, 0.35);
            emit = rimCol * (capRim * (2.4 + 1.8 * overload));
        } else {
            float bevelEdge = exp(-abs(vUv.y - 0.14) * 64.0) + exp(-abs(vUv.y - 0.86) * 64.0);
            float sparseNotch = smoothstep(0.988, 0.999, abs(cos(vUv.x * 3.0 * ST_PI))) * (1.0 - smoothstep(0.16, 0.36, abs(vUv.y - 0.5)));
            float pulse = pow(0.5 + 0.5 * sin(vUv.x * ST_TAU * 2.0 - AbTime * 4.8 + vSeed * 6.28), 8.0);
            vec3 baseTint = mix(AB_SA_CYAN, AB_SA_SILVER, tone);
            emit = baseTint * (bevelEdge * (1.15 + 1.65 * pulse) + sparseNotch * 2.1);
        }
    } else if (vPartId == 1) {
        // 磁轨导叶：内侧剃刀导能锋线 + 外棱微银光
        float innerRazor = smoothstep(0.78, 0.98, vUv.x);
        float outerBevel = exp(-min(vUv.x, abs(vUv.y - 0.45)) * 32.0) * 0.35;
        vec3 railCol = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.45);
        emit = railCol * (innerRazor * (2.6 + 2.2 * overload)) + AB_SA_SILVER * (outerBevel * 1.15);
    } else if (vPartId == 2) {
        // 准星导能丝与缠绕撕裂电弧
        float vAbs = abs(vUv.y - 0.5) * 2.0;
        float core = exp(-vAbs * vAbs * 7.5);
        float wave = 0.55 + 0.45 * pow(0.5 + 0.5 * sin(vUv.x * 14.0 - AbTime * 11.0 + vSeed * 6.28), 3.0);
        vec3 arcTint = (tone > 0.85) ? mix(AB_SA_CYAN, AB_SA_MAGENTA, 0.48) : mix(AB_SA_CYAN, AB_SA_INDIGO, 0.32);
        emit = arcTint * (core * (2.6 + 2.2 * wave));
    } else if (vPartId == 3) {
        // 主光束：中心极细针芯 + 外沿锐利冰青撕裂锋（严格守住中段 60% 纯黑暗鞘 0 Bloom，绝不洗成灰白管！）
        float vAbs = abs(vUv.y - 0.5) * 2.0;
        float flowA = textureLod(Noise3D, vec3(vUv.x * 6.5 - AbTime * 5.4, vUv.y * 2.5, vSeed), 0.0).r;
        float flowB = textureLod(Noise3D, vec3(vUv.x * 14.0 - AbTime * 8.8, vUv.y * 4.0, vSeed + 0.37), 0.0).g;
        float jagV = vAbs + (flowA - 0.5) * 0.09 + (flowB - 0.5) * 0.05;

        float needleCore = exp(-vAbs * vAbs * 220.0);
        float tearRim = exp(-pow((jagV - 0.72) * 16.0, 2.0));
        vec3 edgeCol = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.42);
        emit = AB_SA_STAR_WHITE * (needleCore * 5.2)
             + edgeCol * (tearRim * (3.8 + 2.2 * overload))
             + AB_SA_INDIGO * (tearRim * flowB * 1.5);
    } else if (vPartId == 4) {
        // 奇点核：极窄爱因斯坦光子环
        float rim = pow(1.0 - ndv, 8.2);
        emit = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.55) * (rim * (4.8 + 2.8 * overload));
    } else if (vPartId == 5) {
        // 实景舒展弯月剃刀空间裂痕：刺破白昼的高能冰青恒星白主切锋 + 靛紫裂界内脉
        float headCut = smoothstep(vExtra - 0.05, vExtra, vUv.x);
        float tailCut = 1.0 - smoothstep(vAuxB, vAuxB + 0.07, vUv.x);
        float spanMask = (1.0 - headCut) * (1.0 - tailCut);
        float tipTaper = sin(clamp((vUv.x - vAuxB) / max(vExtra - vAuxB, 0.04), 0.0, 1.0) * ST_PI);
        float razor = exp(-pow((vUv.y - 0.86) * 15.0, 2.0));
        float innerVein = exp(-pow((vUv.y - 0.68) * 12.0, 2.0));
        vec3 bladeCol = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.55);
        vec3 veinCol = (tone > 0.85) ? AB_SA_MAGENTA : AB_SA_INDIGO;
        emit = (bladeCol * (razor * 7.8) + veinCol * (innerVein * 2.2)) * spanMask * tipTaper;
    } else if (vPartId == 6) {
        // 3D 碎镜：仅迎光单侧极锐倒角切锋与细裂纹闪光
        float bevel = (1.0 - smoothstep(0.0, 0.09, vAuxA)) * (0.12 + 0.88 * vAuxB);
        float glint = pow(fresnel, 2.2) * (0.4 + 0.6 * vAuxB);
        emit = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.48) * (bevel * 3.1 + glint * 1.4);
    } else {
        // 余韵中心主空间裂隙：4D 线框节点星芒与裂唇极细冰青锋线
        vec2 p = (vUv - 0.5) * vec2(1.4, 2.2);
        float mask = 1.0 - smoothstep(0.52, 0.88, length(p * vec2(1.55, 0.82)) + (n3.r - 0.5) * 0.26);
        float lip = smoothstep(0.08, 0.35, mask) * (1.0 - smoothstep(0.35, 0.62, mask));
        vec2 tess = abSaTesseractField(p * 1.25, AbTime * 0.85 + vSeed * 6.28, 0.68);
        float wire = exp(-tess.x * 65.0) * mask;
        emit = mix(AB_SA_CYAN, AB_SA_SILVER, tess.y) * (wire * 2.8) + AB_SA_CYAN * (lip * 2.4);
    }

    if (bpMix > 0.005) {
        float wire = max(
            1.0 - smoothstep(0.0, fwUv.x * 1.8 + 0.012, min(vUv.x, 1.0 - vUv.x)),
            1.0 - smoothstep(0.0, fwUv.y * 1.8 + 0.012, min(vUv.y, 1.0 - vUv.y))
        );
        emit = mix(emit, AB_SA_BP_PAPER * (wire * 2.4 + fresnel * 0.8), bpMix);
    }

    vec3 outRgb = min(max(stSanitize(emit * alpha), vec3(0.0)), vec3(9.5));
    fragColor = vec4(outRgb, 0.0);
}
