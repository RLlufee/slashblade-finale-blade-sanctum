#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// SE 3「伽马霆爆」Bucket 0：切向热浪空气畸变遮罩（Step 5.2 · Stage 2b WARP）
//   - 在所有条件分支前以一致控制流求 vec2(dFdx(vAlong), dFdy(vAlong))，零 CPU 投影自动获得屏幕柱轴；
//   - 融合 64³ Curl/Noise3D 高速上升对流热浪 + 柱周超音速径向压力折射波 + 接地热浪增幅；
//   - 输出标准 RGBA16F WarpMask 协议 (uvDelta.x, uvDelta.y, safeDist * w, w)，无缝接入 st_warp_apply
//     执行 SceneDepth + ReliefMeta 前景防鬼影与柯西棱镜色散！
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 纯净场景深度
uniform sampler2D Sampler1; // RGBA32F 3D 浮雕法阵 ReliefMeta
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积噪声

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 CameraFrac;   // xyz = 相机世界坐标 mod 64
uniform vec4 ReliefParams; // xy = reliefUvMax, z = hasRelief(>0.5)
uniform vec4 WarpParams;   // x = globalWarpScale, y = heatIntensity, z = 0, w = 0

in vec4 vertexColor; // r=beamEnv, g=pinchFactor, b=seed01, a=alpha
in float vAlong;
in vec3 vRelPos;
in vec3 vWorldNormal;
in float vEdgeFade;

out vec4 fragColor;

void main() {
    // 严格在任意 discard / 非一致分支之前求柱轴屏幕梯度，100% 杜绝 GLSL 2×2 Quad 导数 UB
    vec2 gradAlong = vec2(dFdx(vAlong), dFdy(vAlong));
    float gLen2 = dot(gradAlong, gradAlong);
    vec2 axisScreen = (gLen2 > 1.0e-12) ? (gradAlong * inversesqrt(gLen2)) : vec2(0.0, 1.0);
    vec2 perpScreen = vec2(-axisScreen.y, axisScreen.x);

    float beamEnv = stSaturate(vertexColor.r);
    float alpha = stSaturate(vertexColor.a) * stSaturate(vEdgeFade);
    if (beamEnv <= 0.003 || alpha <= 0.003) {
        discard;
    }

    float fragDist = max(length(vRelPos), 0.05);
    vec3 rayDir = vRelPos / fragDist;

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(screenUv * vec2(depthDim)), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    float sceneT = stSceneDistance(sceneDepth, screenUv, InvProj);
    if (fragDist >= sceneT - 0.04) {
        discard;
    }

    // 高空 3D 浮雕圆管真实前后穿孔遮挡
    float reliefVis = 1.0;
    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = texture(Sampler1, rUv);
        if (rMeta.r < 5.0e5 && fragDist > rMeta.r + 0.08) {
            reliefVis = stSaturate(rMeta.g);
        }
    }
    if (reliefVis <= 0.01) {
        discard;
    }

    // 柱面平滑轮廓权重（外沿平滑归零绝不出现硬柱框，中心覆盖实心柱热层）
    vec3 N = normalize(vWorldNormal);
    float ndv = abs(dot(N, -rayDir));
    float radial = sqrt(max(0.0, 1.0 - ndv * ndv));
    float outerFeather = smoothstep(1.0, 0.56, radial);
    // 边界热浪层峰值落在实心柱外沿（radial ∈ [0.35..0.85]）
    float boundaryPeak = 0.65 + 0.60 * smoothstep(0.18, 0.62, radial);

    // 由世界法线与视线水平右向叉积确定左右舷符号，完全无 0/2π 接缝
    vec3 rightHint = cross(vec3(0.0, 1.0, 0.0), rayDir);
    float rLen2 = dot(rightHint, rightHint);
    vec3 rightAxis = (rLen2 > 1.0e-5) ? (rightHint * inversesqrt(rLen2)) : vec3(1.0, 0.0, 0.0);
    float sideSign = (dot(N, rightAxis) >= 0.0) ? 1.0 : -1.0;

    // 世界空间锁定 64³ 3D 上升热对流与高频电离热颤
    float seed = vertexColor.b;
    vec3 wp = CameraFrac.xyz + vRelPos;
    vec4 nRise = texture(Noise3D, wp * 0.22 - vec3(0.0, StTime * 4.4, 0.0) + vec3(seed * 3.7, 0.0, seed * 2.1));
    vec4 nFine = texture(Noise3D, wp * 0.58 - vec3(0.0, StTime * 8.8, 0.0) + vec3(0.29, seed * 1.3, 0.61));
    float shockRipple = sin(vAlong * 34.0 - StTime * 21.0 + nRise.r * 5.0);

    // 接地热气蒸腾增幅（柱底贴地处空气扭曲格外剧烈）
    float groundProximity = 1.0 + 0.55 * exp(-max(sceneT - fragDist, 0.0) * 0.65) * (1.0 - smoothstep(0.0, 0.25, max(vAlong, 0.0)));
    float camDamp = smoothstep(0.35, 1.95, fragDist);

    float w = stSaturate(outerFeather * boundaryPeak * beamEnv * alpha * reliefVis * camDamp * max(WarpParams.x, 0.0));
    if (w <= 0.004) {
        discard;
    }

    // 切向（沿屏幕柱轴高速上升对流）+ 径向（向柱外推开的超音速压力折射 + 剪切湍流）
    float tangComp = (nRise.g - 0.5) * 0.92 + (nFine.r - 0.5) * 0.58 + shockRipple * 0.24;
    float perpComp = sideSign * (0.42 + (nRise.a - 0.5) * 1.25 + (nFine.a - 0.5) * 0.65 + shockRipple * 0.22);

    vec2 screenFlow = axisScreen * tangComp + perpScreen * perpComp;
    float magPx = (14.5 * max(WarpParams.y, 0.2)) * groundProximity * w;
    float aspect = max(OutSize.x, 1.0) / max(OutSize.y, 1.0);
    vec2 refSize = vec2(1080.0 * aspect, 1080.0);
    vec2 uvDelta = clamp(screenFlow * (magPx / refSize), vec2(-0.048), vec2(0.048));

    float safeDist = clamp(fragDist, 0.05, 220.0);
    fragColor = vec4(
        isnan(uvDelta.x) || isinf(uvDelta.x) ? 0.0 : uvDelta.x,
        isnan(uvDelta.y) || isinf(uvDelta.y) ? 0.0 : uvDelta.y,
        clamp(safeDist * w, 0.0, 8000.0),
        w
    );
}
