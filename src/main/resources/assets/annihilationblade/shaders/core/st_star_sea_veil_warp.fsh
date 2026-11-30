#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// 立体星海光幕边缘引力透镜折射遮罩着色器（Step 3.8 · P5 复用 volumeVbo 写入 Stage 2b WarpMask）
//   - 仅作用于外轮廓边缘（borderRim）、封闭 3D 侧断面与诞生织梭电离前锋，跳过被 0.92 深空暗底覆盖的内芯；
//   - 输出标准 RGBA16F WarpMask 协议 (uvDelta.x, uvDelta.y, tNear * w, w)，无缝接入 st_warp_apply 防前景鬼影！
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 场景深度
uniform sampler2D Sampler1; // 3D 浮雕法阵 RGBA32F ReliefMeta
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ Curl 体积噪声

uniform mat4 ModelViewMat;
uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 CameraFrac;   // xyz = 相机世界坐标 mod 64
uniform vec4 ReliefParams; // xy = reliefUvMax, z = hasRelief(>0.5)
uniform vec4 WarpParams;   // x = globalRimWarpScale

in vec3 vRelPos;
in vec3 vWorldNormal;
in vec2 texCoord0;
in vec4 vVeilAttr;
in vec4 vVeilGeom;
in vec4 vVeilAnim;
flat in int vModeId;

out vec4 fragColor;

void main() {
    float lifeFade = stSaturate(vVeilAttr.x);
    if (lifeFade <= 0.005) {
        discard;
    }

    float u = stSaturate(texCoord0.x);
    float v = stSaturate(texCoord0.y);
    float revealFront = vVeilAnim.x;
    float dissolveFront = stSaturate(vVeilAnim.y);
    if (u > revealFront + 0.045 || dissolveFront >= 0.96) {
        discard;
    }

    float tFar = max(length(vRelPos), 0.04);
    vec3 rayDir = vRelPos / tFar;
    vec3 Nw = normalize(vWorldNormal);
    float cosExit = abs(dot(rayDir, Nw));
    bool isSideCap = vVeilAttr.w >= 0.5;

    float halfThick = vVeilGeom.x;
    float spanWidth = vVeilGeom.y;
    float maxChord  = vVeilGeom.z;
    float panelSeed = vVeilGeom.w;

    float chord = isSideCap
        ? clamp(mix(halfThick * 2.4, min(maxChord, spanWidth * 0.42), smoothstep(0.18, 0.88, cosExit)), halfThick * 1.15, maxChord)
        : min((2.0 * halfThick) / max(cosExit, 0.24), maxChord);
    float tNear = max(0.05, tFar - chord);

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(screenUv * vec2(depthDim)), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    float sceneT = stSceneDistance(sceneDepth, screenUv, InvProj);
    if (tNear >= sceneT - 0.02) {
        discard;
    }

    float reliefVis = 1.0;
    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = texture(Sampler1, rUv);
        if (rMeta.r < 5.0e5) {
            float behind = smoothstep(rMeta.r - 0.14, rMeta.r + 0.18, tNear);
            reliefVis = mix(1.0, stSaturate(rMeta.g), behind);
        }
    }
    if (reliefVis <= 0.01) {
        discard;
    }

    // 仅在柔边过渡带（v∈[0.04..0.28]）与诞生织梭电离前锋注入克制的引力透镜微折，剔除硬切侧封盖盒边畸变
    if (isSideCap) {
        discard;
    }
    float vEdgeDist = min(v, 1.0 - v);
    float uEdgeDist = min(u, 1.0 - u);
    float rimMask = smoothstep(0.01, 0.10, vEdgeDist) * exp(-max(vEdgeDist - 0.08, 0.0) * 11.0) * smoothstep(0.01, 0.12, uEdgeDist);
    float fresnel = stSafePow(1.0 - cosExit, 2.2);
    float shuttleActive = 1.0 - smoothstep(0.94, 1.14, revealFront);
    float shuttleWave = exp(-pow((u - min(revealFront, 1.0)) / 0.055, 2.0)) * shuttleActive * smoothstep(0.02, 0.14, vEdgeDist);

    float zoneWeight = rimMask * (0.55 + 0.45 * fresnel) + shuttleWave * 1.15;
    float revealClip = smoothstep(revealFront + 0.038, revealFront - 0.022, u);
    float disFade = 1.0 - dissolveFront * 0.85;
    float camDamp = smoothstep(0.30, 1.80, tNear);
    float w = stSaturate(zoneWeight * lifeFade * revealClip * disFade * reliefVis * camDamp * max(WarpParams.x, 0.0));
    if (w <= 0.004) {
        discard;
    }

    // 世界空间锁定 Curl 旋度扰动 + 视图空间法线偏折，使光幕边缘后方山川云海呈现优雅时空微折
    vec3 wp = CameraFrac.xyz + rayDir * tNear;
    vec4 n3 = texture(Noise3D, wp * 0.24 + vec3(StTime * 0.16, -StTime * 0.12, panelSeed * 3.7));
    vec2 viewN = (ModelViewMat * vec4(Nw, 0.0)).xy;
    vec2 curlXY = vec2(n3.a - 0.5, n3.g - 0.5) * 1.45;
    vec2 dirRaw = viewN * 0.68 + curlXY * (0.62 + 0.65 * shuttleWave);
    float dLen2 = dot(dirRaw, dirRaw);
    vec2 screenDir = (dLen2 > 1.0e-6) ? (dirRaw * inversesqrt(dLen2)) : vec2(0.0, 1.0);

    float magPx = (9.5 + 13.5 * shuttleWave) * w;
    float aspect = max(OutSize.x, 1.0) / max(OutSize.y, 1.0);
    vec2 refSize = vec2(1080.0 * aspect, 1080.0);
    vec2 uvDelta = clamp(screenDir * (magPx / refSize), vec2(-0.035), vec2(0.035));

    float safeDist = clamp(tNear, 0.05, 220.0);
    fragColor = vec4(
        isnan(uvDelta.x) || isinf(uvDelta.x) ? 0.0 : uvDelta.x,
        isnan(uvDelta.y) || isinf(uvDelta.y) ? 0.0 : uvDelta.y,
        clamp(safeDist * w, 0.0, 8000.0),
        w
    );
}
