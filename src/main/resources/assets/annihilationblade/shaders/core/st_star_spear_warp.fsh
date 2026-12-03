#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// Step 7.2：SA A4 七星星矢 Bucket 0 切向热浪空气畸变片元着色器（Stage 2b WARP）
//   - 一致控制流顶部求 vec2(dFdx(vAlong), dFdy(vAlong))，兼容任意三维斜插星矢零投影切向热浪；
//   - 输出标准 RGBA16F WarpMask (uvDelta.x, uvDelta.y, safeDist * w, w) 接入 st_warp_apply 防鬼影与色散。
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 纯净场景深度
uniform sampler2D Sampler1; // RGBA32F 3D 浮雕法阵 ReliefMeta
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积 Curl 噪声

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 CameraFrac;
uniform vec4 ReliefParams;
uniform vec4 WarpParams; // x=globalScale, y=strength

in vec4 vertexColor;
in float vAlong;
in vec3 vRelPos;
in vec3 vWorldNormal;
in float vEdgeFade;

out vec4 fragColor;

void main() {
    vec2 gradAlong = vec2(dFdx(vAlong), dFdy(vAlong));
    float gLen2 = dot(gradAlong, gradAlong);
    vec2 axisScreen = (gLen2 > 1.0e-12) ? (gradAlong * inversesqrt(gLen2)) : vec2(0.0, 1.0);
    vec2 perpScreen = vec2(-axisScreen.y, axisScreen.x);

    float env = stSaturate(vertexColor.r);
    float alpha = stSaturate(vertexColor.a) * stSaturate(vEdgeFade);
    if (env <= 0.004 || alpha <= 0.004) {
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

    vec3 N = normalize(vWorldNormal);
    float ndv = abs(dot(N, -rayDir));
    float radial = sqrt(max(0.0, 1.0 - ndv * ndv));
    float outerFeather = 1.0 - smoothstep(0.56, 1.0, radial);
    float rimBoost = 0.58 + 0.62 * smoothstep(0.20, 0.64, radial);

    vec3 rightHint = cross(vec3(0.0, 1.0, 0.0), rayDir);
    float rLen2 = dot(rightHint, rightHint);
    vec3 rightAxis = (rLen2 > 1.0e-5) ? (rightHint * inversesqrt(rLen2)) : vec3(1.0, 0.0, 0.0);
    float sideSign = (dot(N, rightAxis) >= 0.0) ? 1.0 : -1.0;

    float seed = vertexColor.b;
    vec3 wp = CameraFrac.xyz + vRelPos;
    vec4 nFlow = texture(Noise3D, fract(wp * 0.28 + vec3(0.0, StTime * 5.6, 0.0) + vec3(seed * 2.3, 0.0, seed * 1.7)));
    float machWave = sin(vAlong * 42.0 + StTime * 28.0 + nFlow.r * 4.5);

    float camDamp = smoothstep(0.45, 2.2, fragDist);
    float w = stSaturate(outerFeather * rimBoost * env * alpha * reliefVis * camDamp * max(WarpParams.x, 0.0));
    if (w <= 0.004) {
        discard;
    }

    float tangComp = (nFlow.g - 0.5) * 0.85 + machWave * 0.28;
    float perpComp = sideSign * (0.48 + (nFlow.a - 0.5) * 1.15 + machWave * 0.24);
    vec2 screenFlow = axisScreen * tangComp + perpScreen * perpComp;

    float magPx = (12.5 * max(WarpParams.y, 0.2)) * w;
    float aspect = max(OutSize.x, 1.0) / max(OutSize.y, 1.0);
    vec2 refSize = vec2(1080.0 * aspect, 1080.0);
    vec2 uvDelta = clamp(screenFlow * (magPx / refSize), vec2(-0.040), vec2(0.040));

    float safeDist = clamp(fragDist, 0.05, 220.0);
    fragColor = vec4(
        isnan(uvDelta.x) || isinf(uvDelta.x) ? 0.0 : uvDelta.x,
        isnan(uvDelta.y) || isinf(uvDelta.y) ? 0.0 : uvDelta.y,
        clamp(safeDist * w, 0.0, 8000.0),
        w
    );
}
