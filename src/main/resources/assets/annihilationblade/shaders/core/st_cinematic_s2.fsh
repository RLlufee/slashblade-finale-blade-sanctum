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
// 星穹电影管线 Step 10.0：Act III 跨星系相对论光行差跃迁（实拍天文影像 + 真 3D 视差地标掠飞版）
//   - 彻底废除旧版 2D 噪声青雾球、2D 靶心圆环与粗块速度线；
//   - 3072×1536 NASA/Hubble/Spitzer 实拍 360° 银河全景 + 3 层精锐黑体星场 + 哈勃极深场微星系；
//   - 真 3D 透视高速掠飞：JWST 船底座宇宙悬崖、哈勃神秘山星云尘柱、M51 涡状星系、NGC 300 螺旋星系；
//   - 0.8px 稀疏超锐相对论星虹流束 + 尾段脱跃浑天大圣殿背光巨构剪影与水平变形冷光。
// =================================================================================================

uniform sampler2D Sampler0;      // 64×64 Void-and-Cluster 蓝噪声
uniform sampler2D Sampler1;      // 256×1 物理黑体 LUT
uniform sampler2D Sampler2;      // 3072×1536 实拍 360° 银河全景 (milky_way_pano.jpg)
uniform sampler2D Sampler3;      // 过渡源颜色（S1→S2 阶段为 S1 输出）
uniform sampler2D Sampler4;      // JWST 船底座宇宙悬崖 (nebula_cliffs.jpg)
uniform sampler2D Sampler5;      // 哈勃神秘山尘柱 (nebula_pillar.jpg)
uniform sampler2D Sampler6;      // 哈勃 M51 涡状星系 (galaxy_m51.jpg)
uniform sampler2D Sampler7;      // 哈勃 NGC 300 螺旋星系 (galaxy_ngc300.jpg)
uniform sampler2D Sampler8;      // 哈勃棒旋星系 (galaxy_barred.jpg)
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 体积噪声（预留）
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 过渡源自发光累积

uniform vec2 OutSize;
uniform vec4 FrameMeta;      // x=frameIdx, y=unused, z=hasPrevEmit(>0.5), w=unused
uniform vec4 CamRight;       // xyz=虚拟相机右基, w=tanHalfFov
uniform vec4 CamUp;          // xyz=虚拟相机上基, w=aspect
uniform vec4 CamForward;     // xyz=虚拟相机前基, w=totalProgress(0..1)
uniform vec4 CinematicState; // x=opacity(0..1), y=envVariant(0..3), z=seed01, w=timeSec
uniform vec4 CinematicBlend; // x=blendMode(0=全过场, 1=S1→S2拉伸溶解), y=s1Blend(0..1), z=bladePhase, w=handoffFlash(0..1)
uniform vec4 WarpParams;     // x=focusBoost(0..1 特写聚焦权重), y=beta(0.03..0.94), z=warpTravelPhase, w=capturePull(0..1)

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

    float angFoot = max(length(dFdx(rd)) + length(dFdy(rd)), 0.00055);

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
    float godRayMask;
    evalRelativisticWarpV2(
        uv, rd, right, up, fwd, angFoot,
        WarpParams.x, WarpParams.y, WarpParams.z, WarpParams.w, timeSec, seed, envVariant,
        Sampler1, Sampler2, Sampler4, Sampler5, Sampler6, Sampler7, Sampler8,
        wCol, wEmit, godRayMask
    );

    vec3 exposedCol = max(stSanitize(wCol), vec3(0.0)) * vExposure;
    vec3 exposedEmit = max(stSanitize(wEmit), vec3(0.0)) * mix(1.0, vExposure, 0.55);

    // 纯线性 HDR 契约：outColor.a = 穿隙体积光透光掩码，outEmit.a = 0（不注入非对称多普勒）
    outColor = vec4(exposedCol, godRayMask);
    outEmit = vec4(exposedEmit, 0.0);
}
