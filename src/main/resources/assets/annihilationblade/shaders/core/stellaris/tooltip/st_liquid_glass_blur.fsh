#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// 星穹引擎 Step 8.3：液态玻璃双遍可分离高斯模糊 & 1/4 分辨率菲涅尔环境反射柔化 Pass
//   - mode 0（BlurDir.z < 0.5）：硬件双线性优化 13-tap 等效高斯核（仅 7 次纹理采样，H+V 两遍覆盖 25×25 丝滑磨砂）；
//   - mode 1（BlurDir.z >= 0.5）：1/4 分辨率 9-tap 广域柔化 + 轻提饱和度，专供液态玻璃 Schlick 菲涅尔边缘反射；
//   - 全部偏移严格钳位在 UvBounds.xy..zw 有效分桶子矩形内，彻底杜绝 64px 分桶边缘渗黑或残影！
// =================================================================================================

uniform sampler2D Sampler0;
uniform vec4 BlurDir;   // xy=纹理空间单步方向向量, z=mode(0=13tap可分离高斯, 1=1/4反射柔化), w=scale
uniform vec4 UvBounds;  // xy=有效UV下界(含半纹素内缩), zw=有效UV上界(含半纹素内缩)

in vec2 texCoord;
out vec4 fragColor;

vec3 sampleClamped(vec2 uv) {
    vec2 suv = clamp(uv, UvBounds.xy, UvBounds.zw);
    return max(stSanitize(texture(Sampler0, suv).rgb), vec3(0.0));
}

void main() {
    // texCoord ∈ [0,1] 映射到当前分桶有效子区域 [UvBounds.xy, UvBounds.zw]
    vec2 uv = mix(UvBounds.xy, UvBounds.zw, stSaturate2(texCoord));
    vec2 stepUv = BlurDir.xy * max(BlurDir.w, 0.25);

    if (BlurDir.z < 0.5) {
        // 硬件双线性优化 13-tap 等效高斯核（σ ≈ 3.2，7 次采样覆盖 [-6, +6] 纹素）
        const float w0 = 0.14830;
        const float w1 = 0.25120;
        const float w2 = 0.12940;
        const float w3 = 0.04525;

        const float o1 = 1.448;
        const float o2 = 3.382;
        const float o3 = 5.318;

        vec3 sum = sampleClamped(uv) * w0;
        sum += (sampleClamped(uv + stepUv * o1) + sampleClamped(uv - stepUv * o1)) * w1;
        sum += (sampleClamped(uv + stepUv * o2) + sampleClamped(uv - stepUv * o2)) * w2;
        sum += (sampleClamped(uv + stepUv * o3) + sampleClamped(uv - stepUv * o3)) * w3;

        fragColor = vec4(stSaturate3(sum), 1.0);
    } else {
        // 1/4 分辨率 9-tap 广域反射柔化（供 Schlick 菲涅尔边缘反射捕捉柔和流光色泽）
        vec2 dx = vec2(stepUv.x, 0.0);
        vec2 dy = vec2(0.0, stepUv.y);
        vec3 acc = sampleClamped(uv) * 0.22;
        acc += (sampleClamped(uv + dx * 1.6 + dy * 1.6)
              + sampleClamped(uv - dx * 1.6 + dy * 1.6)
              + sampleClamped(uv + dx * 1.6 - dy * 1.6)
              + sampleClamped(uv - dx * 1.6 - dy * 1.6)) * 0.115;
        acc += (sampleClamped(uv + dx * 2.6)
              + sampleClamped(uv - dx * 2.6)
              + sampleClamped(uv + dy * 2.6)
              + sampleClamped(uv - dy * 2.6)) * 0.08;

        // 轻度提升反射色度与高光通透感，使液态玻璃倒角边缘映出温润色彩
        float luma = stLuma(acc);
        vec3 lifted = mix(vec3(luma), acc, 1.18) * 1.08;
        fragColor = vec4(stSaturate3(lifted), 1.0);
    }
}
