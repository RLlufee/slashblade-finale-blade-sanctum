#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// SE 4「曲率撕裂」Stage 1b MODULATE 硬件单 Pass 明暗同混重力暗影与引力透镜焦散（Step 6.1）
//   - 硬件混合模式：GL_DST_COLOR, GL_SRC_ALPHA, GL_ZERO, GL_ONE
//     out.rgb = dst.rgb * (src.rgb + src.a)，单 DrawCall 同时覆盖：
//       * 重力压暗暗影 (f <= 1.0) → src.rgb = darkTint * f, src.a = 0.0
//       * 引力透镜星芒焦散提亮 (f > 1.0) → src.rgb = vec3(1.0), src.a = clamp(f - 1.0, 0.0, 0.90)
//   - 严守红线 #2：绝不采样活动写入的 sceneA，仅读取纯净 R32F 场景深度与 64³ Noise3D！
// =================================================================================================
#define ST_MAX_CURV_WELLS 8

uniform sampler2D Sampler0; // R32F 纯净不透明场景深度
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 3D 体积噪声

uniform mat4 InvProj;
uniform mat4 InvView;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 CameraFrac;  // xyz=相机 64m 周期小数坐标, w=frameCounter
uniform vec4 DomainBox;   // xyz=领域中心相对相机坐标, w=领域半径 R(m)
uniform vec4 DomainExt;   // x=向下覆盖深度, y=向上覆盖高度, z=展开波前比例(0..1), w=总不透明度(0..1)
uniform vec4 CausticMeta; // x=wellCount(0..8), y=bladePhase(0..1), z=detailTier(0..3), w=seed01

// Java 端通过 GL20.glUniform4fv 批量上传（16 vec4 = 64 floats）
uniform vec4 WellPosRad[ST_MAX_CURV_WELLS]; // xyz=目标脚下相对相机坐标, w=重力井参考半径(m)
uniform vec4 WellState[ST_MAX_CURV_WELLS];  // x=strainNorm(0..1), y=subProgress(0..1), z=wellAlpha(0..1), w=seed01

out vec4 fragColor;

void main() {
    float alpha = stSaturate(DomainExt.w);
    float expandProg = stSaturate(DomainExt.z);
    if (alpha <= 0.002 || expandProg <= 0.002) {
        fragColor = vec4(1.0, 1.0, 1.0, 0.0);
        return;
    }

    vec2 uv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float depth = texture(Sampler0, uv).r;
    // 天空像素零改动直通（out = dst * (1 + 0) = dst）
    if (depth >= 0.9999) {
        fragColor = vec4(1.0, 1.0, 1.0, 0.0);
        return;
    }

    vec3 wp = stReconstructWorldRel(depth, uv, InvProj, InvView);
    vec3 relDom = wp - DomainBox.xyz;
    float R = max(DomainBox.w, 2.0);
    float activeR = R * expandProg;
    float dist3D = length(relDom);
    float distXZ = length(relDom.xz);

    // 超出当前展开球壳范围快速无损直通
    if (dist3D > activeR + 2.4 || relDom.y < -DomainExt.x - 1.0 || relDom.y > DomainExt.y + 1.0) {
        fragColor = vec4(1.0, 1.0, 1.0, 0.0);
        return;
    }

    vec3 rawN = stReconstructNormal3x3(Sampler0, uv, OutSize, InvProj, InvView);
    vec3 snapN = stSnapVoxelAxis(rawN);
    // 朝上表面最强，侧面墙体与台阶适度衰减保自然层次
    float upWeight = mix(0.48, 1.0, stSaturate(abs(snapN.y)));
    float insideDom = (1.0 - smoothstep(activeR * 0.88, activeR + 0.65, dist3D));

    // 1. 领域全域重力暗场 + 动态引力透镜焦散网（在正午草地/石地上呈现光学透镜流动星芒网）
    vec3 worldAbs = wp + CameraFrac.xyz;
    float seed = CausticMeta.w;
    float tier = CausticMeta.z;

    vec3 flowA = worldAbs * 0.085 + vec3(StTime * 0.022, StTime * 0.011, -StTime * 0.018) + vec3(seed * 3.1);
    vec4 nA = texture(Noise3D, fract(flowA));
    float ridgeA = stSafePow(1.0 - abs(nA.r * 2.0 - 1.0), 5.2);
    float ridgeB = 0.0;
    if (tier >= 1.5) {
        vec3 flowB = worldAbs * 0.19 - vec3(StTime * 0.031, -StTime * 0.014, StTime * 0.026) + vec3(seed * 7.7);
        vec4 nB = texture(Noise3D, fract(flowB));
        ridgeB = stSafePow(1.0 - abs(nB.g * 2.0 - 1.0), 6.5);
    }
    float causticNet = stSaturate(ridgeA * 0.72 + ridgeB * 0.56);

    // 展开波前前沿聚光锋线（展开过程中如巨型凸透镜环扫过大地）
    float frontBand = exp(-pow((dist3D - activeR) / max(0.85, R * 0.045), 2.0)) * (1.0 - smoothstep(0.88, 1.0, expandProg));
    // 静态边界微聚焦环
    float rimFocus = exp(-pow((dist3D - R * 0.985) / max(0.75, R * 0.04), 2.0)) * smoothstep(0.85, 1.0, expandProg);

    // 领域基础倍率：中心轻微重力压暗 (0.82~0.92)，焦散亮脉拉升至 1.08~1.36
    float radialDark = mix(0.82, 0.93, smoothstep(0.0, R, distXZ));
    float domFactor = mix(1.0, radialDark, insideDom * upWeight * alpha);
    float domBoost = (causticNet * 0.34 * insideDom + frontBand * 0.55 + rimFocus * 0.24) * upWeight * alpha;

    // 2. 最多 8 个被俘获目标脚下的局部重力井压暗（预埋 Step 6.2 3D 漏斗深渊底）+ 外缘旋转爱因斯坦焦散环
    int wellCount = clamp(int(CausticMeta.x + 0.5), 0, ST_MAX_CURV_WELLS);
    float wellDarkMul = 1.0;
    float wellBoostSum = 0.0;
    for (int i = 0; i < ST_MAX_CURV_WELLS; i++) {
        if (i >= wellCount) {
            break;
        }
        float wAlpha = stSaturate(WellState[i].z) * alpha;
        float wR = max(WellPosRad[i].w, 0.85);
        if (wAlpha <= 0.002) {
            continue;
        }
        vec3 dW = wp - WellPosRad[i].xyz;
        if (abs(dW.y) > wR * 2.6 + 2.5) {
            continue;
        }
        float rH = length(dW.xz);
        if (rH > wR * 2.45) {
            continue;
        }
        float rNorm = rH / wR;
        float strain = stSaturate(WellState[i].x);
        float subP = stSaturate(WellState[i].y);
        float wSeed = WellState[i].w;
        float yFalloff = 1.0 - smoothstep(wR * 1.15, wR * 2.5 + 1.5, abs(dW.y));

        // 井心深邃重力阴影：1 层 ~0.72 → 满层压至 0.34，制造强烈三维空间塌陷错觉
        float pitCore = exp(-rNorm * rNorm * (2.25 - 0.55 * strain));
        float pitStrength = mix(0.28, 0.66, strain) * pitCore * yFalloff * wAlpha;
        wellDarkMul *= (1.0 - pitStrength);

        // 井缘爱因斯坦引力透镜焦散亮环（r ≈ 1.02~1.48 * wR）+ 6 瓣旋转聚光波纹
        float ang = stSafeAtan(dW.z, dW.x);
        float spinAng = ang - StTime * (1.2 + 1.8 * strain) + wSeed * ST_TAU;
        float petals = 0.62 + 0.38 * cos(spinAng * 6.0);
        float ringR = mix(1.08, 1.38, strain) - 0.14 * subP;
        float causticRing = exp(-pow((rNorm - ringR) / (0.24 - 0.06 * strain), 2.0));
        float innerSpoke = exp(-pow((rNorm - 0.62) / 0.16, 2.0)) * (0.45 + 0.55 * cos(ang * 12.0 + StTime * 2.1));
        float wellBoost = (causticRing * petals * (0.44 + 0.48 * strain) + innerSpoke * 0.18 * strain) * yFalloff * wAlpha * upWeight;
        wellBoostSum += wellBoost;
    }

    // 合成最终物理倍率 f ∈ [0.30, 1.90]
    float finalFactor = domFactor * wellDarkMul + domBoost + wellBoostSum;

    // 严格按 GL_DST_COLOR, GL_SRC_ALPHA 映射：
    //   f <= 1.0 → 压暗（带极夜冷靛重力色偏，越深越冷冽），srcA = 0
    //   f >  1.0 → 提亮（srcRGB = 1.0，srcA = f - 1.0），无损放大人眼真实地表纹理亮度
    if (finalFactor <= 1.0) {
        float f = clamp(finalFactor, 0.28, 1.0);
        float phase = stSaturate(CausticMeta.y);
        vec3 coldBias = mix(vec3(0.84, 0.92, 1.06), vec3(1.02, 0.86, 1.04), phase * 0.55);
        vec3 darkRgb = mix(vec3(f) * coldBias, vec3(1.0), smoothstep(0.88, 1.0, f));
        fragColor = vec4(clamp(darkRgb, vec3(0.24), vec3(1.0)), 0.0);
    } else {
        float boostA = clamp(finalFactor - 1.0, 0.0, 0.88);
        fragColor = vec4(1.0, 1.0, 1.0, boostA);
    }
}
