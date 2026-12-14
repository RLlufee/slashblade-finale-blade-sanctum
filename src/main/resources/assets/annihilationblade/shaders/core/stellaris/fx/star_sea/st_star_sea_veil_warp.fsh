#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// 立体星海光幕边缘引力微折射遮罩着色器（Step 9.4：共享中剑禁折防中缝 + 早期内部剔除 + 全量 textureLod）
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
flat in vec2 vSeamFlags;
flat in int vModeId;

out vec4 fragColor;

void main() {
    float lifeFade = stSaturate(vVeilAttr.x);
    bool isSideCap = vVeilAttr.w >= 0.5;
    if (lifeFade <= 0.005 || isSideCap) {
        discard;
    }

    float u = stSaturate(texCoord0.x);
    float v = stSaturate(texCoord0.y);
    float revealFront = vVeilAnim.x;
    float dissolveFront = stSaturate(vVeilAnim.y);
    if (u > revealFront + 0.045 || dissolveFront >= 0.96) {
        discard;
    }

    // 早期边缘筛选（早于场景深度与 3D 噪声采样，直接砍掉内部 75% 像素开销！）
    // 共享中剑接缝侧（seamA/seamB > 0.5）不施加折射，杜绝连续翼幕中央出现折痕！
    float distA = (vSeamFlags.x > 0.5) ? 1.0 : v;
    float distB = (vSeamFlags.y > 0.5) ? 1.0 : (1.0 - v);
    float vEdgeDist = min(distA, distB);
    float uEdgeDist = min(u, 1.0 - u);

    float rimMask = smoothstep(0.01, 0.10, vEdgeDist) * exp(-max(vEdgeDist - 0.07, 0.0) * 12.0) * smoothstep(0.01, 0.12, uEdgeDist);
    float shuttleActive = 1.0 - smoothstep(0.94, 1.14, revealFront);
    float shuttleWave = exp(-pow((u - min(revealFront, 1.0)) / 0.052, 2.0)) * shuttleActive * smoothstep(0.02, 0.14, min(v, 1.0 - v));
    if (rimMask + shuttleWave <= 0.012) {
        discard;
    }

    float tFar = max(length(vRelPos), 0.04);
    vec3 rayDir = vRelPos / tFar;
    vec3 Nw = normalize(vWorldNormal);
    float cosExit = abs(dot(rayDir, Nw));

    float halfThick = vVeilGeom.x;
    float maxChord  = vVeilGeom.z;
    float panelSeed = vVeilGeom.w;

    float chord = min((2.0 * halfThick) / max(cosExit, 0.24), maxChord);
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
        vec4 rMeta = textureLod(Sampler1, rUv, 0.0);
        if (rMeta.r < 5.0e5) {
            float behind = smoothstep(rMeta.r - 0.14, rMeta.r + 0.18, tNear);
            reliefVis = mix(1.0, stSaturate(rMeta.g), behind);
        }
    }
    if (reliefVis <= 0.01) {
        discard;
    }

    float fresnel = stSafePow(1.0 - cosExit, 2.2);
    float zoneWeight = rimMask * (0.50 + 0.45 * fresnel) + shuttleWave * 1.10;
    float revealClip = smoothstep(revealFront + 0.038, revealFront - 0.022, u);
    float disFade = 1.0 - dissolveFront * 0.85;
    float camDamp = smoothstep(0.30, 1.80, tNear);
    float w = stSaturate(zoneWeight * lifeFade * revealClip * disFade * reliefVis * camDamp * max(WarpParams.x, 0.0));
    if (w <= 0.004) {
        discard;
    }

    vec3 wp = CameraFrac.xyz + rayDir * tNear;
    vec4 n3 = textureLod(Noise3D, wp * 0.22 + vec3(StTime * 0.14, -StTime * 0.10, panelSeed * 3.7), 0.0);
    vec2 viewN = (ModelViewMat * vec4(Nw, 0.0)).xy;
    vec2 curlXY = vec2(n3.a - 0.5, n3.g - 0.5) * 1.35;
    vec2 dirRaw = viewN * 0.65 + curlXY * (0.60 + 0.60 * shuttleWave);
    float dLen2 = dot(dirRaw, dirRaw);
    vec2 screenDir = (dLen2 > 1.0e-6) ? (dirRaw * inversesqrt(dLen2)) : vec2(0.0, 1.0);

    float magPx = (8.5 + 12.5 * shuttleWave) * w;
    float aspect = max(OutSize.x, 1.0) / max(OutSize.y, 1.0);
    vec2 refSize = vec2(1080.0 * aspect, 1080.0);
    vec2 uvDelta = clamp(screenDir * (magPx / refSize), vec2(-0.032), vec2(0.032));

    float safeDist = clamp(tNear, 0.05, 220.0);
    fragColor = vec4(
        isnan(uvDelta.x) || isinf(uvDelta.x) ? 0.0 : uvDelta.x,
        isnan(uvDelta.y) || isinf(uvDelta.y) ? 0.0 : uvDelta.y,
        clamp(safeDist * w, 0.0, 8000.0),
        w
    );
}
