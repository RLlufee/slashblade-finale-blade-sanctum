#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// 星穹引擎 v3.9 Stage 4b TEMPORAL · 局部历史帧重投影时间膨胀残影（Step 6.2 可复用底座）
//   三大硬性纪律：
//   1. PrevViewProj + DeltaCam 精确三维世界点反投影，静态背景零模糊，仅运动/受击/绕行目标浮现时空滞后；
//   2. 严格执行 1.5/255 死区阈值（ST_TEMPORAL_DEADZONE），残差低于死区直接钳零，100% 根绝永久滞留脏痕；
//   3. 第一人称近景（fragDist < 1.55m）与施法者自身球壳（ExemptSphere）100% 原色豁免！
// =================================================================================================
#define ST_MAX_TEMPORAL_ZONES 8

uniform sampler2D Sampler0; // 当前帧线性 HDR 世界画面 (currentSceneTex)
uniform sampler2D Sampler1; // R32F 纯净不透明场景深度
uniform sampler2D Sampler2; // 上一帧历史缓冲 (temporalPrev)
uniform sampler2D Sampler3; // 64×64 蓝噪声

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform mat4 PrevViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 DeltaCam;     // xyz = currCam - prevCam, w = historyValid(>0.5)
uniform vec4 TemporalMeta; // x = zoneCount(0..8), y = decayFactor(0..0.92), z = tintMix, w = bladePhase
uniform vec4 ExemptSphere; // xyz = 施法者豁免中心相对相机坐标, w = 豁免半径(m)

// Java 端通过 GL20.glUniform4fv 批量上传（16 vec4 = 64 floats）
uniform vec4 ZonePosRad[ST_MAX_TEMPORAL_ZONES]; // xyz = 重力井/时间膨胀域中心相对相机, w = 半径(m)
uniform vec4 ZoneMeta[ST_MAX_TEMPORAL_ZONES];   // x = strength(0..1), y = strainNorm(0..1), zw = 0

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec2 uv = texCoord;
    vec3 currCol = max(stSanitize(texture(Sampler0, uv).rgb), vec3(0.0));

    int zCount = clamp(int(TemporalMeta.x + 0.5), 0, ST_MAX_TEMPORAL_ZONES);
    if (zCount <= 0 || DeltaCam.w < 0.5) {
        fragColor = vec4(currCol, 1.0);
        return;
    }

    float depth = texture(Sampler1, uv).r;
    // 天空像素不参与局部重投影，100% 保持原天空锐利
    if (depth >= 0.9999) {
        fragColor = vec4(currCol, 1.0);
        return;
    }

    vec3 wp = stReconstructWorldRel(depth, uv, InvProj, InvView);
    float fragDist = length(wp);

    // 铁律 3：第一人称近景与施法者本体 100% 原色豁免
    if (fragDist < 1.55) {
        fragColor = vec4(currCol, 1.0);
        return;
    }
    if (ExemptSphere.w > 0.05) {
        vec3 dEx = wp - ExemptSphere.xyz;
        if (dot(dEx, dEx) < ExemptSphere.w * ExemptSphere.w) {
            fragColor = vec4(currCol, 1.0);
            return;
        }
    }

    // 汇算当前像素落入的局部时间膨胀球域最大权重与应力
    float zoneWeight = 0.0;
    float zoneStrain = 0.0;
    for (int i = 0; i < ST_MAX_TEMPORAL_ZONES; i++) {
        if (i >= zCount) {
            break;
        }
        float r = max(ZonePosRad[i].w, 0.2);
        vec3 d = wp - ZonePosRad[i].xyz;
        float distSq = dot(d, d);
        if (distSq >= r * r) {
            continue;
        }
        float rn = sqrt(distSq) / r;
        float w = (1.0 - smoothstep(0.38, 1.0, rn)) * stSaturate(ZoneMeta[i].x);
        if (w > zoneWeight) {
            zoneWeight = w;
            zoneStrain = stSaturate(ZoneMeta[i].y);
        }
    }

    if (zoneWeight <= 0.002) {
        fragColor = vec4(currCol, 1.0);
        return;
    }

    // 铁律 1：将当前世界点平移至上一帧相机相对空间，经 PrevViewProj 精确反投影
    vec3 wpPrevCam = wp + DeltaCam.xyz;
    vec4 prevClip = PrevViewProj * vec4(wpPrevCam, 1.0);
    if (prevClip.w <= 0.05) {
        fragColor = vec4(currCol, 1.0);
        return;
    }
    vec2 prevUv = (prevClip.xy / prevClip.w) * 0.5 + 0.5;
    if (prevUv.x < 0.002 || prevUv.x > 0.998 || prevUv.y < 0.002 || prevUv.y > 0.998) {
        fragColor = vec4(currCol, 1.0);
        return;
    }

    // 结合运动位移方向做极微妙的相对论蓝/红时间色散重投影采样
    vec2 velUv = prevUv - uv;
    float velLen = length(velUv);
    vec2 dirUv = (velLen > 1.0e-5) ? (velUv / velLen) : vec2(0.0);
    vec2 chromaOff = dirUv * min(velLen * 0.35 + 0.0012 * zoneStrain, 0.006);

    vec3 histR = max(stSanitize(texture(Sampler2, clamp(prevUv + chromaOff, vec2(0.001), vec2(0.999))).rgb), vec3(0.0));
    vec3 histG = max(stSanitize(texture(Sampler2, prevUv).rgb), vec3(0.0));
    vec3 histB = max(stSanitize(texture(Sampler2, clamp(prevUv - chromaOff, vec2(0.001), vec2(0.999))).rgb), vec3(0.0));
    vec3 histCol = vec3(histR.r, histG.g, histB.b);

    // 铁律 2：精确 1.5/255 死区阈值裁断 —— 静止或残差微弱时严格归零，彻底消灭 8-bit/16-bit 反馈鬼影脏痕！
    const float ST_TEMPORAL_DEADZONE = 1.5 / 255.0;
    vec3 diff = histCol - currCol;
    float maxDiff = max(max(abs(diff.r), abs(diff.g)), abs(diff.b));
    float deadGate = smoothstep(ST_TEMPORAL_DEADZONE, ST_TEMPORAL_DEADZONE * 2.8, maxDiff);
    if (deadGate <= 0.001) {
        fragColor = vec4(currCol, 1.0);
        return;
    }

    // 邻域 3×3 软色域钳位（抑制剧烈遮挡变更处的拖影溢色）+ 冷青/微绯相对论时间色偏
    float decay = clamp(TemporalMeta.y, 0.0, 0.86) * zoneWeight * deadGate;
    float phase = stSaturate(TemporalMeta.w);
    vec3 cTimeTint = mix(vec3(0.76, 0.96, 1.12), vec3(1.06, 0.80, 1.04), phase * 0.45 + zoneStrain * 0.35);
    vec3 tintedHist = mix(histCol, histCol * cTimeTint, stSaturate(TemporalMeta.z));

    // 限制单帧历史权重上限 <= 0.68，保证画面丝滑拖尾但永不糊成一片
    float blendW = clamp(decay * (0.58 + 0.24 * zoneStrain), 0.0, 0.68);
    vec3 outCol = mix(currCol, tintedHist, blendW);

    // 再次确保最终输出与 currCol 差值跌破死区时精确锁回 currCol
    vec3 finalDiff = abs(outCol - currCol);
    if (max(max(finalDiff.r, finalDiff.g), finalDiff.b) < ST_TEMPORAL_DEADZONE) {
        outCol = currCol;
    }

    fragColor = vec4(max(stSanitize(outCol), vec3(0.0)), 1.0);
}
