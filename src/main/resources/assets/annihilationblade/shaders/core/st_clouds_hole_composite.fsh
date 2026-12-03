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

// =================================================================================================
// 星穹引擎 Step 7.1：球壳 Beer-Powder 体积云洞全分辨率双输出合成 Pass（Stage 2e SKY）
//   - 紧随 st_celestial_dome 之后、严格早于 Stage 3 HEAVY_MRT（黑洞），使黑洞爱因斯坦环一并卷曲云墙与星海；
//   - 仅作用于天空（depth >= 0.9999），前景山脉/树木/建筑 100% 干净遮挡；
//   - 5-tap 交叉滤波平滑升采样 1/2 分辨率云洞追踪图，保留锐利银边同时消除 2×2 棋盘颗粒；
//   - 云墙背后按 cloudTrans 真实遮蔽星海穹顶与主星，洞缘银边高光直入 outEmit 驱动 6 级 Bloom。
// =================================================================================================
uniform sampler2D Sampler0;      // 线性 HDR 当前场景（已写入全天星海穹顶）
uniform sampler2D Sampler1;      // R32F 纯净场景深度
uniform sampler2D Sampler2;      // 1/2 分辨率云洞追踪图 cloudDst (rgb=lit, a=transmittance)
uniform sampler2D Sampler3;      // 64×64 蓝噪声
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 上一阶段自发光累积

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 FrameMeta;
uniform vec4 CloudCenter;    // xyz=云洞中心相对相机, w=洞口半径
uniform vec4 CloudTraceSize; // xy=traceW/H, z=alpha(0..1), w=bladePhase(0..1)
uniform vec4 CloudRedraw;    // x=redrawRadius, y=redrawFeather, z=wallIntensity, w=openProgress

in vec2 texCoord;

void main() {
    vec2 uv = texCoord;
    vec3 origCol = max(stSanitize(texture(Sampler0, uv).rgb), vec3(0.0));
    vec3 prevEmit = max(stSanitize(texture(PrevSceneEmit, uv).rgb), vec3(0.0));

    float alpha = stSaturate(CloudTraceSize.z);
    if (alpha <= 0.002) {
        outColor = vec4(origCol, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    float depth = texture(Sampler1, uv).r;
    if (depth < 0.9999) {
        outColor = vec4(origCol, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    vec3 rd = stViewRay(uv, InvProj, InvView);

    // 5-tap 高斯交叉升采样（中心 0.44 + 四邻域各 0.14），兼顾 2×2 棋盘顺滑与银边锐度
    vec2 px = 1.0 / max(CloudTraceSize.xy, vec2(2.0));
    vec4 cC = stSanitize4(texture(Sampler2, clamp(uv, vec2(0.001), vec2(0.999))));
    vec4 cL = stSanitize4(texture(Sampler2, clamp(uv - vec2(px.x, 0.0), vec2(0.001), vec2(0.999))));
    vec4 cR = stSanitize4(texture(Sampler2, clamp(uv + vec2(px.x, 0.0), vec2(0.001), vec2(0.999))));
    vec4 cD = stSanitize4(texture(Sampler2, clamp(uv - vec2(0.0, px.y), vec2(0.001), vec2(0.999))));
    vec4 cU = stSanitize4(texture(Sampler2, clamp(uv + vec2(0.0, px.y), vec2(0.001), vec2(0.999))));
    vec4 cloud = cC * 0.44 + (cL + cR + cD + cU) * 0.14;

    float keepMask = 1.0;
    if (CloudRedraw.x > 0.001) {
        vec3 zenithRef = normalize(vec3(CloudCenter.x * 0.0035, 1.0, CloudCenter.z * 0.0035));
        float zenAngle = acos(clamp(dot(rd, zenithRef), -1.0, 1.0));
        // 与 st_celestial_dome / st_vacuum_aurora 统一球面展角基数（CloudCenter.w ≈ 1.18*zoneR → *1.78 ≈ 2.1*zoneR）
        float skyRefR = max(CloudCenter.w * 1.78, 36.0);
        float redrawNorm = clamp(CloudRedraw.x / skyRefR, 0.0, 1.35);
        float redrawAng = redrawNorm * 1.65;
        float featherAng = clamp(CloudRedraw.y / skyRefR, 0.05, 0.28);
        keepMask = smoothstep(redrawAng - featherAng, redrawAng + featherAng, zenAngle);
    }

    float cloudTrans = mix(1.0, clamp(cloud.a, 0.0, 1.0), keepMask);
    vec3 cloudLit = max(cloud.rgb, vec3(0.0)) * keepMask;

    // 真实光学透射合成：厚重风暴云墙遮蔽后方星海与主星，洞口内 cloudTrans ≈ 1.0 完整袒露立体星海穹顶
    vec3 finalCol = origCol * cloudTrans + cloudLit;
    // 仅抽取洞缘受奇点强照亮的银边高光入 SceneEmit（守住四阶 HDR 动态范围纪律，绝不整片云海过曝泛白）
    vec3 silverEmit = max(cloudLit - vec3(0.46), vec3(0.0)) * 0.95;
    vec3 finalEmit = prevEmit * (0.15 + 0.85 * cloudTrans) + silverEmit;

    outColor = vec4(max(stSanitize(finalCol), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(finalEmit), vec3(0.0)), 1.0);
}
