#version 150

#ifdef GL_ARB_explicit_attrib_location
#extension GL_ARB_explicit_attrib_location : enable
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outEmit;
#else
out vec4 outColor;
out vec4 outEmit;
#endif

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_astro.glsl>
#moj_import <annihilationblade:st_relativity.glsl>

// =================================================================================================
// 星穹引擎 Step 9.6：Act III 跨星系超光速相对论光行差跃迁（独立全屏着色器）
//   1. 极夜天鹅绒深空底幕 + 针尖切伦科夫头灯细环（中心留暗核，零灰白洗盘）；
//   2. 3 座倾斜哈勃级螺旋星系沿航道左右翼相对论掠飞 + 宇宙弦微丝闪影；
//   3. 144 刻度阿尔库别瑞曲率测地环 + S1→S2 径向拉伸溶解 + 尾段浑天圣环捕获前兆；
//   4. 严格纯深空蓝青星白星金色板（0% 粉紫），4 维度显著视觉变体。
// =================================================================================================

uniform sampler2D Sampler0;      // 64×64 Void-and-Cluster 蓝噪声
uniform sampler2D Sampler1;      // 256×1 物理黑体 LUT
uniform sampler2D Sampler3;      // 过渡源颜色（S1→S2 阶段为 S1 输出，或底图）
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 体积噪声
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 过渡源自发光累积

uniform vec2 OutSize;
uniform vec4 FrameMeta;      // x=frameIdx, y=unused, z=hasPrevEmit(>0.5), w=unused
uniform vec4 CamRight;       // xyz=虚拟相机右基, w=tanHalfFov
uniform vec4 CamUp;          // xyz=虚拟相机上基, w=aspect
uniform vec4 CamForward;     // xyz=虚拟相机前基, w=totalProgress(0..1)
uniform vec4 CinematicState; // x=opacity(0..1), y=envVariant(0..3), z=seed01, w=timeSec
uniform vec4 CinematicBlend; // x=blendMode(0=全过场, 1=S1→S2拉伸溶解), y=s1Blend(0..1), z=bladePhase, w=handoffFlash(0..1)
uniform vec4 WarpParams;     // x=unused(1.0), y=beta(0..0.94), z=warpTravelPhase, w=capturePull(0..1)

in vec2 texCoord;
flat in float vExposure;

#moj_import <annihilationblade:st_cinematic_s2_warp.glsl>

void main() {
    vec2 uv = texCoord;
    float opacity = stSaturate(CinematicState.x);

    // 一致控制流顶层求导（遵守 OpenGL 3.2 Core 红线）
    float tanHalfFov = max(CamRight.w, 0.22);
    float aspect = max(CamUp.w, 0.50);
    vec2 ndc = uv * 2.0 - 1.0;

    vec3 fwd = normalize(CamForward.xyz);
    vec3 right = normalize(CamRight.xyz);
    vec3 up = normalize(CamUp.xyz);
    vec3 rd = normalize(fwd + right * (ndc.x * aspect * tanHalfFov) + up * (ndc.y * tanHalfFov));

    float angFoot = max(length(dFdx(rd)) + length(dFdy(rd)), 0.00075);

    if (opacity <= 0.002) {
        outColor = stSanitize4(textureLod(Sampler3, uv, 0.0));
        outEmit = (FrameMeta.z > 0.5) ? stSanitize4(textureLod(PrevSceneEmit, uv, 0.0)) : vec4(0.0);
        return;
    }

    int envVariant = int(CinematicState.y + 0.5);
    float seed = CinematicState.z;
    float timeSec = CinematicState.w;

    vec3 wCol;
    vec3 wEmit;
    evalRelativisticWarp(
        uv, rd, right, up, fwd, angFoot,
        WarpParams.y, WarpParams.z, WarpParams.w, timeSec, seed, envVariant,
        wCol, wEmit
    );

    vec3 exposedCol = max(stSanitize(wCol), vec3(0.0)) * vExposure;
    vec3 exposedEmit = max(stSanitize(wEmit), vec3(0.0)) * mix(1.0, vExposure, 0.60);

    vec2 vigP = uv - 0.5;
    float vig = 1.0 - smoothstep(0.34, 0.92, dot(vigP, vigP) * 1.30) * 0.22;
    exposedCol *= vig;

    float handoffFlash = stSaturate(CinematicBlend.w);
    if (handoffFlash > 0.002) {
        float cGlow = exp(-dot(vigP, vigP) * 6.5);
        vec3 fCol = mix(vec3(0.20, 0.88, 1.00), vec3(0.96, 0.99, 1.00), cGlow) * (handoffFlash * (0.24 + 0.68 * cGlow));
        exposedCol += fCol;
        exposedEmit += fCol * 1.15;
    }

    outColor = vec4(max(stSanitize(exposedCol), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(exposedEmit), vec3(0.0)), 1.0);
}
