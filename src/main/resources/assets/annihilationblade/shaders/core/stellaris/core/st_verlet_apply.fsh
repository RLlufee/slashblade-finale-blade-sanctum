#version 150

#moj_import <annihilationblade:st_common.glsl>

// Step 6.3：星穹引擎 v4.0 Stage 4c · GPU 2D Verlet 物理曲率波纹折射 + RGB 柯西色散 + 波峰曲率进 Bloom
// 同步内置 BALANCED 档零 FBO 解析引力波环优雅降级分支

uniform sampler2D Sampler0;      // currentSceneTex (线性 HDR)
uniform sampler2D Sampler1;      // SceneDepth (R32F)
uniform sampler2D Sampler2;      // activeRippleTex (RG16F 波场)
uniform sampler2D Sampler3;      // BlueNoise
uniform sampler2D PrevSceneEmit; // 已有场景自发光

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 RippleMeta;         // x = useVerlet (1=GPU Verlet / 0=Analytic), y = analyticRingCount, z = chromaScale, w = glowScale
uniform vec4 RippleTexel;        // xy = (1/rw, 1/rh), z = hasPrevEmit, w = bladePhase

uniform vec4 RingScreen[6];      // xy = scrUv, z = radiusUv, w = strength
uniform vec4 RingMeta[6];        // x = worldDist, y = progress01, z = aspect, w = unused

in vec2 texCoord;

out vec4 outColor;
out vec4 outEmit;

void main() {
    vec2 uv = texCoord;
    vec3 baseColor = stSanitize(texture(Sampler0, uv).rgb);
    vec3 baseEmit = (RippleTexel.z > 0.5) ? stSanitize(texture(PrevSceneEmit, uv).rgb) : vec3(0.0);

    float rawDepth = texture(Sampler1, uv).r;
    float fragDist = stSceneDistance(rawDepth, uv, InvProj);
    // 第一人称手部/贴脸保护（1.55m 内平滑豁免，杜绝手中拔刀与前景边缘被波纹拉歪）
    float fgGuard = smoothstep(1.20, 2.05, fragDist);

    vec2 grad = vec2(0.0);
    float crestEnergy = 0.0;

    if (RippleMeta.x > 0.5) {
        // ── 模式 A（CINEMATIC / ULTIMATE）：读取 RG16F GPU 2D Verlet 波动方程实时解 ──
        vec2 tx = RippleTexel.xy;
        float uC = stSanitize1(texture(Sampler2, uv).r);
        float uL = stSanitize1(texture(Sampler2, clamp(uv + vec2(-tx.x, 0.0), vec2(0.0), vec2(1.0))).r);
        float uR = stSanitize1(texture(Sampler2, clamp(uv + vec2( tx.x, 0.0), vec2(0.0), vec2(1.0))).r);
        float uD = stSanitize1(texture(Sampler2, clamp(uv + vec2(0.0, -tx.y), vec2(0.0), vec2(1.0))).r);
        float uU = stSanitize1(texture(Sampler2, clamp(uv + vec2(0.0,  tx.y), vec2(0.0), vec2(1.0))).r);

        grad = vec2(uR - uL, uU - uD) * 0.5;
        float lap = abs((uL + uR + uD + uU) - 4.0 * uC);
        float slopeMag = length(grad);
        // 仅当波峰梯度与曲率超出微小死区才施加折射与辉光（无波区 100% 原像素直通！）
        crestEnergy = smoothstep(0.015, 0.36, slopeMag + lap * 0.55);
    } else {
        // ── 模式 B（BALANCED 档）：零 FBO 解析引力波环叠加折射兜底 ──
        int rCount = int(clamp(RippleMeta.y + 0.5, 0.0, 6.0));
        float aspect = OutSize.x / max(OutSize.y, 1.0);
        for (int i = 0; i < 6; i++) {
            if (i >= rCount) {
                break;
            }
            vec4 rs = RingScreen[i];
            vec4 rm = RingMeta[i];
            float str = rs.w;
            if (str <= 0.003 || rs.z <= 1.0e-4) {
                continue;
            }
            vec2 d = vec2((uv.x - rs.x) * aspect, uv.y - rs.y);
            float distUv = length(d);
            float bandW = max(0.016, rs.z * 0.16);
            float x = (distUv - rs.z) / bandW;
            if (abs(x) < 3.6) {
                // 导数型双极波峰 + 次级谐波涟漪
                float wave = (-2.0 * x * exp(-x * x) + 0.35 * sin(x * 4.2) * exp(-x * x * 0.7)) * str;
                vec2 dir = (distUv > 1.0e-5) ? (d / distUv) : vec2(1.0, 0.0);
                grad += vec2(dir.x / aspect, dir.y) * (wave * 0.42);
                crestEnergy += exp(-x * x * 1.4) * str;
            }
        }
        crestEnergy = clamp(crestEnergy, 0.0, 1.5);
    }

    float gradMag = length(grad);
    if (gradMag <= 0.0025 && crestEnergy <= 0.0025) {
        outColor = vec4(baseColor, 1.0);
        outEmit = vec4(baseEmit, 1.0);
        return;
    }

    // 视口边缘柔和钳位（防边界拉伸黑条）
    float edgeMask = smoothstep(0.0, 0.04, min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y)));
    float effectWeight = fgGuard * edgeMask;

    // 物理梯度折射偏移 + RGB 三通道柯西棱镜色散（蓝光折射率最高，红光最低）
    float chroma = clamp(RippleMeta.z, 0.4, 2.0);
    vec2 refractUv = clamp(grad * (0.048 * effectWeight), vec2(-0.045), vec2(0.045));
    vec2 uvR = clamp(uv + refractUv * (0.86 * chroma), vec2(0.003), vec2(0.997));
    vec2 uvG = clamp(uv + refractUv * (1.06 * chroma), vec2(0.003), vec2(0.997));
    vec2 uvB = clamp(uv + refractUv * (1.30 * chroma), vec2(0.003), vec2(0.997));

    // 防前景手部/近景物体被抽进波纹中产生重影
    float dG = texture(Sampler1, uvG).r;
    float sampleDistG = stSceneDistance(dG, uvG, InvProj);
    float safeSample = smoothstep(1.15, 2.00, sampleDistG);

    vec3 dispCol = vec3(
        stSanitize(texture(Sampler0, uvR).rgb).r,
        stSanitize(texture(Sampler0, uvG).rgb).g,
        stSanitize(texture(Sampler0, uvB).rgb).b
    );
    vec3 dispEmit = (RippleTexel.z > 0.5) ? stSanitize(texture(PrevSceneEmit, uvG).rgb) : vec3(0.0);

    vec3 finalCol = mix(baseColor, dispCol, safeSample);
    vec3 finalEmit = mix(baseEmit, dispEmit, safeSample * 0.88);

    // 曲率波峰精细高光焦散（切伦科夫冰青→皇家深蓝→克制星金，汇入 outEmit 触发 6 级 Bloom 与星芒）
    float phase = clamp(RippleTexel.w, 0.0, 1.0);
    vec3 colCyan = mix(vec3(0.18, 0.92, 1.00), vec3(0.46, 0.96, 1.00), phase * 0.45);
    vec3 colGold = vec3(0.98, 0.84, 0.48);
    vec3 colViolet = mix(vec3(0.16, 0.34, 0.98), vec3(0.28, 0.36, 0.96), phase * 0.55);
    float ridge = clamp(crestEnergy * effectWeight * RippleMeta.w, 0.0, 1.6);
    float dirMix = 0.5 + 0.5 * clamp(grad.x * 4.5, -1.0, 1.0);
    vec3 ridgeCol = mix(colViolet, colCyan, dirMix) * (ridge * 0.72) + colGold * (ridge * ridge * 0.48);

    finalCol += ridgeCol * 0.34;
    finalEmit += ridgeCol * 1.15;

    outColor = vec4(max(stSanitize(finalCol), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(finalEmit), vec3(0.0)), 1.0);
}
