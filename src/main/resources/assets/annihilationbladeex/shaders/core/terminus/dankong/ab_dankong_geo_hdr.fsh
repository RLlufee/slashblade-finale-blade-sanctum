#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_spatial_refraction.glsl>

// 湮灭之刃 SE 1「断空」几何 HDR Pass（精修版：残影 0 主体白雾，仅纤细冷青轮廓与极锐 1px 激光斩芯进 Bloom）
uniform sampler2D Sampler0; // R32F 世界场景深度
uniform sampler2D Sampler1; // 64x64 蓝噪声
uniform sampler3D Noise3D;  // GL_TEXTURE12 64^3 体积噪声

uniform mat4 ProjMat;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec3 CamPos;

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in vec3 vMeta;
flat in int vPartType;

out vec4 fragColor;

float abLinearViewZ(float rawDepth) {
    float ndcZ = rawDepth * 2.0 - 1.0;
    return ProjMat[3][2] / (ndcZ + ProjMat[2][2]);
}

void main() {
    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.001), vec2(0.999));
    float rawDepth = textureLod(Sampler0, screenUv, 0.0).r;
    if (rawDepth < 0.9999) {
        float sceneZ = abLinearViewZ(rawDepth);
        if (vViewDist > sceneZ + 0.14) {
            discard;
        }
    }

    vec3 viewDir = normalize(vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    vec3 N = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float fresnel = stSafePow(1.0 - abs(dot(N, -viewDir)), 4.4);

    float magPulse = vColor.r;
    float energy = vColor.g * 2.5;
    float bpMix = vColor.b;
    float alpha = vColor.a;
    float dissolve = vMeta.x;
    float phase01 = vMeta.y;
    float auxEdge = vMeta.z;

    float nVal = textureLod(Noise3D, (vWorldRel + CamPos) * 0.55 + vec3(0.0, -AbTime * 0.35, phase01 * 4.0), 0.0).r;

    vec3 cIndigo = abPhaseElectricIndigo(magPulse);
    vec3 cCyan = abPhaseCyan(magPulse);
    vec3 cSilver = abPhaseSilver(magPulse);
    vec3 cWhite = abPhaseIceWhite(magPulse);
    vec3 cMagenta = abPhaseMagenta(magPulse);

    vec3 emit = vec3(0.0);

    if (vPartType == 0) {
        // 幽影剑客残影：严禁整块躯体发白光，仅极锐轮廓边 + 极细水平因果扫描纹 + 溶解前沿发精准泛光
        float h = stSaturate(vUv.y);
        float cutY = dissolve * 1.18;
        if (dissolve > 0.01 && h + (nVal - 0.5) * 0.22 < cutY) {
            discard;
        }
        float burn = (dissolve > 0.01) ? smoothstep(cutY + 0.10, cutY, h + (nVal - 0.5) * 0.22) : 0.0;
        float scan = smoothstep(0.93, 0.995, sin(h * 52.0 - AbTime * 8.5 + phase01 * 12.0) * 0.5 + 0.5);
        float sharpRim = fresnel * 0.95 + scan * 0.42;
        emit += mix(cCyan, cSilver, 0.35) * (sharpRim * (0.48 + 0.52 * energy));
        emit += mix(cCyan, cWhite, burn) * (burn * 2.20);
        emit += cMagenta * ((fresnel * 0.85 + burn * 1.45) * magPulse);
    } else if (vPartType == 1) {
        // 爆裂重居合斩线 HDR：极锐中心冰青白脊 + 深电靛翼鞘，绝不吞噬 Body 宽黑伤口轮廓！
        float across = abs(vUv.y - 0.5) * 2.0;
        float needle = exp(-across * across * 52.0);
        float sheath = exp(-across * across * 14.0);
        float taper = smoothstep(0.0, 0.04, vUv.x) * smoothstep(1.0, 0.96, vUv.x);
        float travelWave = 0.86 + 0.14 * sin(vUv.x * 24.0 - AbTime * 22.0 + phase01 * 6.28);
        emit = (mix(cCyan, cWhite, needle * 0.78) * (needle * (1.75 + 1.85 * energy))
              + mix(cIndigo, cCyan, 0.45) * (sheath * (0.34 + 0.36 * energy))) * taper * travelWave;
        emit += cMagenta * ((needle * 1.35 + sheath * 0.35) * magPulse * (1.05 + 0.85 * energy) * taper);
    } else if (vPartType == 2) {
        float rim = smoothstep(0.72, 0.98, abs(vUv.y - 0.5) * 2.0);
        emit = mix(cCyan, cWhite, rim * 0.7) * (rim * (1.20 + 1.50 * energy));
        emit += cMagenta * (rim * magPulse * 1.25);
    } else if (vPartType == 3) {
        float across = abs(vUv.y - 0.5) * 2.0;
        float needle = exp(-across * across * 48.0);
        float halo = exp(-across * across * 14.0);
        emit = mix(cCyan, cWhite, needle * 0.68) * (needle * (1.55 + 1.65 * energy))
             + mix(cIndigo, cCyan, 0.55) * (halo * (0.28 + 0.28 * energy));
        emit += cMagenta * (needle * magPulse * 1.35);
    } else if (vPartType == 5) {
        // 切口一闪十字星核 HDR：修长极锐剑芒刺，克制中心泛光防多怪叠成白球
        float ax = abs(vUv.x - 0.5) * 2.0;
        float ay = abs(vUv.y - 0.5) * 2.0;
        float spike = exp(-ax * 3.2) * exp(-ay * ay * 46.0);
        float core = exp(-(ax * ax * 32.0 + ay * ay * 32.0));
        emit = mix(cCyan, cWhite, clamp(core * 0.85 + spike * 0.68, 0.0, 1.0)) * ((spike * 2.15 + core * 2.35) * (0.75 + 0.55 * energy))
             + cIndigo * (exp(-ax * 4.5) * exp(-ay * ay * 12.0) * 0.45);
        emit += cMagenta * ((spike * 1.25 + core * 1.15) * magPulse * (0.75 + 0.60 * energy));
    } else {
        float edgeSharp = smoothstep(0.78, 1.0, vUv.y);
        emit = mix(cCyan, cWhite, edgeSharp * 0.8) * (edgeSharp * (1.60 + 1.80 * energy));
    }

    if (bpMix > 0.005) {
        float mono = min(stLuma(emit) * 0.85, 2.2);
        emit = mix(emit, vec3(mono * 0.965, mono * 0.982, mono), bpMix);
    }

    emit *= alpha;
    if (max(emit.r, max(emit.g, emit.b)) < 0.004) {
        discard;
    }
    fragColor = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(9.0)), 1.0);
}
