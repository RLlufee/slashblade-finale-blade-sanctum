#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// SE 4「曲率撕裂」层 A · 目标真 3D 活体量子时间相移重影片元着色器（Step 6.2）
//   - 即使目标被 EntitySuspensionManager 彻底定身（速度为 0），亦以蓝移 (+Δt) / 红移 (-Δt)
//     双相移空灵量子躯壳清晰呈现相对论时间膨胀撕裂感！
//   - 躯壳内部极低透射绝不糊白，仅高次菲涅尔锐边、水平时间扫描切面与 64³ 量子晶纹发光！
// =================================================================================================
uniform sampler2D Sampler0; // R32F 纯净场景深度
uniform sampler2D Sampler1; // 3D 浮雕法阵 ReliefMeta
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 3D 体积噪声

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams; // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 GhostParams;  // x=globalAlpha(0..1), y=0, z=0, w=0
uniform vec4 BladePhase;   // x=phase(0..1), y=0, z=0, w=0

in vec4 vColor;
in vec2 vBodyUv;
in vec3 vNormalWorld;
in vec3 vWorldRel;
in float vViewDist;

out vec4 fragColor;

void main() {
    float alpha = stSaturate(GhostParams.x) * stSaturate(vColor.a);
    if (alpha <= 0.002) {
        discard;
    }

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneDepth = texture(Sampler0, screenUv).r;
    float sceneT = stSceneDistance(sceneDepth, screenUv, InvProj);
    // 被前景墙体/方块挡住时平滑截断；在目标本体近周 0.45m 放行，使蓝/红时间切片环绕躯体轮廓浮现
    float softDepth = stSaturate((sceneT - vViewDist + 0.36) / 0.44);
    if (softDepth <= 0.004) {
        discard;
    }
    if (ReliefParams.z > 0.5) {
        vec4 rMeta = texture(Sampler1, screenUv * ReliefParams.xy);
        if (rMeta.r < vViewDist - 0.12 && rMeta.g < 0.85) {
            softDepth *= rMeta.g;
        }
    }

    // 近距离贴脸柔化防挡视野
    float nearFade = smoothstep(0.65, 1.85, vViewDist);

    float isBlueSlice = stSaturate(vColor.r);
    float strain = stSaturate(vColor.g);
    float seed = vColor.b;
    float phase = stSaturate(BladePhase.x);

    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cBlue   = mix(vec3(0.08, 0.90, 1.00), cCyan, 0.40);
    vec3 cRed    = mix(cGold, cViolet, 0.44);

    vec3 sliceCol = mix(cRed, cBlue, isBlueSlice);

    vec3 viewDir = normalize(-vWorldRel + vec3(1.0e-5));
    float ndv = stSaturate(abs(dot(normalize(vNormalWorld), viewDir)));
    // 空灵菲涅尔轮廓：中心几乎全透，外缘刀锋锐利
    float fresnel = stSafePow(1.0 - ndv, 2.65);
    float rimSharp = stSafePow(1.0 - ndv, 5.4);

    // 垂向匀速扫过躯体的量子时间切片线（+Δt 向上、-Δt 向下反向对流）
    float dirSign = isBlueSlice * 2.0 - 1.0;
    float scanPhase = fract(vBodyUv.x * 16.0 - StTime * (1.45 + 1.15 * strain) * dirSign + seed * 7.1);
    float scanLine = exp(-pow((scanPhase - 0.5) * 9.5, 2.0));

    // 3D 量子相变噪点（高应力下在轮廓上闪烁时间裂纹）
    vec3 n3 = texture(Noise3D, fract(vWorldRel * 1.15 + vec3(seed * 3.1, StTime * 0.22 * dirSign, -seed * 2.3))).rgb;
    float quantumVeins = stSafePow(1.0 - abs(n3.r * 2.0 - 1.0), 4.5) * (0.35 + 0.65 * fresnel);

    // 脚底与头顶微柔化，避免与漏斗交界硬切
    float vertEnv = smoothstep(0.0, 0.08, vBodyUv.x) * (1.0 - smoothstep(0.95, 1.0, vBodyUv.x));

    float energy = (0.045 + fresnel * (0.56 + 0.44 * strain) + scanLine * (0.28 + 0.35 * fresnel) + quantumVeins * (0.32 + 0.48 * strain)) * vertEnv;
    vec3 outCol = sliceCol * energy + mix(sliceCol, cWhite, 0.62) * (rimSharp * (0.65 + 0.85 * strain) * vertEnv);
    outCol *= (alpha * softDepth * nearFade);

    // 软膝盖保护：严格不洗白目标本体，保持科幻透明质感
    outCol = outCol / (vec3(1.0) + outCol * 0.22);
    fragColor = vec4(max(stSanitize(outCol), vec3(0.0)), 1.0);
}
