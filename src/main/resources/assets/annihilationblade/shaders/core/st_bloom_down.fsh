#version 150

#moj_import <annihilationblade:st_common.glsl>

// 6 级 HDR 泛光降采样（Step 2 升级：零额外显存复用 RGBA16F Alpha 通道承载独立 DOPPLER_SIGMA 非对称多普勒泛光！）
//  - RGB：四源合流（几何+TBO粒子/丝带 + Heavy MRT 对称自发光 + 3D 浮雕法阵 + Stage 4 SceneEmit），13-tap + Soft-Knee + Karis Average；
//  - Alpha：首级提取 Heavy MRT Attachment 2.a 超额多普勒聚束标量，后续各级采用偏重外圈的宽核扩散权重！
uniform sampler2D Sampler0; // 主 HDR 层（几何+粒子+丝带）或上一级泛光（RGB=常规, A=多普勒超额）
uniform sampler2D Sampler1; // Heavy MRT 附件 2（RGB=对称纯自发光, A=超额多普勒聚束标量，仅首级启用）
uniform sampler2D Sampler2; // 3D 物理浮雕法阵 ReliefPass HDR 辐射层（仅首级启用）
uniform sampler2D Sampler3; // Stage 4 场景改写纯自发光层 SceneEmit（仅首级启用）

uniform vec2 TexelSize;
uniform vec2 HeavyUvMax;    // 动态分辨率 Heavy MRT 有效 UV 上限
uniform vec2 ReliefUvMax;   // 动态分辨率 3D 浮雕法阵有效 UV 上限
uniform float Prefilter;
uniform vec4 LayerWeights;  // x=primary/hdrGeo, y=heavyEmit, z=reliefColor, w=sceneEmit

in vec2 texCoord;

out vec4 fragColor;

vec3 prefilterHdr(vec3 c) {
    vec3 col = max(stSanitize(c), vec3(0.0));
    float peak = max(max(col.r, col.g), col.b);
    const float clampPeak = 28.0;
    if (peak > clampPeak) {
        col *= clampPeak / peak;
        peak = clampPeak;
    }
    const float threshold = 0.92;
    const float knee = 0.52;
    float soft = clamp(peak - threshold + knee, 0.0, 2.0 * knee);
    soft = (soft * soft) / (4.0 * knee + 1.0e-4);
    float contrib = max(soft, peak - threshold) / max(peak, 1.0e-4);
    return col * stSaturate(contrib);
}

vec4 tapSample(vec2 offset) {
    vec2 uv = clamp(texCoord + offset * TexelSize, vec2(0.0005), vec2(0.9995));
    vec3 col = vec3(0.0);
    float doppler = 0.0;

    if (Prefilter > 0.5) {
        if (LayerWeights.x > 0.5) {
            col += max(stSanitize(texture(Sampler0, uv).rgb), vec3(0.0));
        }
        if (LayerWeights.y > 0.5) {
            vec2 safeMax = clamp(HeavyUvMax, vec2(0.05), vec2(1.0));
            vec2 hUv = clamp(uv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.001)));
            vec4 hEmit = stSanitize4(texture(Sampler1, hUv));
            col += max(hEmit.rgb, vec3(0.0));
            // 仅将黑洞超额多普勒聚束标量（Attachment 2.a）送入独立 Alpha 泛光金字塔
            doppler = clamp(max(hEmit.a, 0.0), 0.0, 20.0);
        }
        if (LayerWeights.z > 0.5) {
            vec2 safeR = clamp(ReliefUvMax, vec2(0.05), vec2(1.0));
            vec2 rUv = clamp(uv * safeR, vec2(0.0005), max(vec2(0.0005), safeR - vec2(0.001)));
            col += max(stSanitize(texture(Sampler2, rUv).rgb), vec3(0.0));
        }
        if (LayerWeights.w > 0.5) {
            col += max(stSanitize(texture(Sampler3, uv).rgb), vec3(0.0));
        }
        col = prefilterHdr(col);
    } else {
        vec4 prev = stSanitize4(texture(Sampler0, uv));
        col = max(prev.rgb, vec3(0.0));
        doppler = max(prev.a, 0.0);
    }
    return vec4(stSanitize(col), clamp(doppler, 0.0, 20.0));
}

float karisWeight(vec3 c) {
    return 1.0 / (1.0 + stLuma(c));
}

void main() {
    vec4 a = tapSample(vec2(-2.0,  2.0));
    vec4 b = tapSample(vec2( 0.0,  2.0));
    vec4 c = tapSample(vec2( 2.0,  2.0));
    vec4 d = tapSample(vec2(-2.0,  0.0));
    vec4 e = tapSample(vec2( 0.0,  0.0));
    vec4 f = tapSample(vec2( 2.0,  0.0));
    vec4 g = tapSample(vec2(-2.0, -2.0));
    vec4 h = tapSample(vec2( 0.0, -2.0));
    vec4 i = tapSample(vec2( 2.0, -2.0));
    vec4 j = tapSample(vec2(-1.0,  1.0));
    vec4 k = tapSample(vec2( 1.0,  1.0));
    vec4 l = tapSample(vec2(-1.0, -1.0));
    vec4 m = tapSample(vec2( 1.0, -1.0));

    vec3 outCol;
    float outDoppler;
    if (Prefilter > 0.5) {
        vec3 g0 = (a.rgb + b.rgb + d.rgb + e.rgb) * 0.25;
        vec3 g1 = (b.rgb + c.rgb + e.rgb + f.rgb) * 0.25;
        vec3 g2 = (d.rgb + e.rgb + g.rgb + h.rgb) * 0.25;
        vec3 g3 = (e.rgb + f.rgb + h.rgb + i.rgb) * 0.25;
        vec3 g4 = (j.rgb + k.rgb + l.rgb + m.rgb) * 0.25;
        float w0 = karisWeight(g0) * 0.125;
        float w1 = karisWeight(g1) * 0.125;
        float w2 = karisWeight(g2) * 0.125;
        float w3 = karisWeight(g3) * 0.125;
        float w4 = karisWeight(g4) * 0.500;
        outCol = (g0 * w0 + g1 * w1 + g2 * w2 + g3 * w3 + g4 * w4) / max(w0 + w1 + w2 + w3 + w4, 1.0e-4);

        // Alpha 通道同步在 5 个四连窗上施加标量 Karis 平均，抑制光子环亚像素单侧多普勒闪烁
        float d0 = (a.a + b.a + d.a + e.a) * 0.25;
        float d1 = (b.a + c.a + e.a + f.a) * 0.25;
        float d2 = (d.a + e.a + g.a + h.a) * 0.25;
        float d3 = (e.a + f.a + h.a + i.a) * 0.25;
        float d4 = (j.a + k.a + l.a + m.a) * 0.25;
        float kw0 = 0.125 / (1.0 + d0);
        float kw1 = 0.125 / (1.0 + d1);
        float kw2 = 0.125 / (1.0 + d2);
        float kw3 = 0.125 / (1.0 + d3);
        float kw4 = 0.500 / (1.0 + d4);
        outDoppler = (d0 * kw0 + d1 * kw1 + d2 * kw2 + d3 * kw3 + d4 * kw4) / max(kw0 + kw1 + kw2 + kw3 + kw4, 1.0e-4);
    } else {
        outCol = e.rgb * 0.125 + (a.rgb + c.rgb + g.rgb + i.rgb) * 0.03125 + (b.rgb + d.rgb + f.rgb + h.rgb) * 0.0625 + (j.rgb + k.rgb + l.rgb + m.rgb) * 0.125;
        // 独立 DOPPLER_SIGMA 更宽扩散核权重（总和 = 0.08 + 4*0.06 + 4*0.09 + 4*0.08 = 1.00）
        outDoppler = e.a * 0.08 + (a.a + c.a + g.a + i.a) * 0.06 + (b.a + d.a + f.a + h.a) * 0.09 + (j.a + k.a + l.a + m.a) * 0.08;
    }
    fragColor = vec4(stSanitize(outCol), max(isnan(outDoppler) || isinf(outDoppler) ? 0.0 : outDoppler, 0.0));
}
