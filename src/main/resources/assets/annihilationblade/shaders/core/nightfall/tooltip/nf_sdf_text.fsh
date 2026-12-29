#version 150

// 异步 R8 SDF 文本片元着色器
// 支持顶层导数抗锯齿、按字号轮廓加粗补偿、SDF 外描边、垂直双色渐变与逻辑坐标斜向流光

uniform sampler2D Sampler0;

// x=onedge 阈值(180/255), y=weightBias 加粗偏移, z=outlineDist 描边宽度, w=softness 羽化系数
uniform vec4 SdfMetrics;
uniform vec4 OutlineColor;

// x=boxX, y=boxY, z=refY, w=bandHalf（均为逻辑 GUI 像素）
uniform vec4 ShimmerBox;
// x=enable(>0.5), y=sCenter, z=strength, w=slopeY（默认 0.60 对应约 31 度）
uniform vec4 ShimmerParams;
uniform vec4 ShimmerEdge;
uniform vec4 ShimmerMid;
uniform vec4 ShimmerCore;

in vec4 vertexColor;
in vec2 texCoord0;
in vec2 guiPos;

out vec4 fragColor;

void main() {
    // 在动态分支之前计算纹理采样与屏幕空间导数，避免 OpenGL 3.2 Core 未定义行为
    float sdf = texture(Sampler0, texCoord0).r;
    float fw = max(fwidth(sdf), 0.002);

    float softness = max(SdfMetrics.w, 0.45);
    float maxAa = mix(0.115, 0.22, smoothstep(1.0, 1.8, softness));
    float aa = clamp(fw * softness, 0.006, maxAa);
    // 依据真实物理像素导数给予轻度细笔画补偿，避免低分辨率小字发虚同时不令高分屏发肥
    float autoBias = clamp((fw - 0.06) * 0.12, 0.0, 0.020);
    float edge = clamp(SdfMetrics.x - (SdfMetrics.y + autoBias), 0.24, 0.88);
    float fillMask = smoothstep(edge - aa, edge + aa, sdf);

    float outlineDist = max(SdfMetrics.z, 0.0);
    float hasOutline = step(0.001, outlineDist) * step(0.001, OutlineColor.a);
    float outEdge = clamp(edge - outlineDist, 0.05, edge);
    float outMask = smoothstep(outEdge - aa, outEdge + aa, sdf) * hasOutline;

    vec3 fillRgb = vertexColor.rgb;
    if (ShimmerParams.x > 0.5 && ShimmerParams.z > 0.001) {
        float bandHalf = max(ShimmerBox.w, 1.0);
        float diag = (guiPos.x - ShimmerBox.x) + (guiPos.y - ShimmerBox.z) * ShimmerParams.w;
        float distS = abs(diag - ShimmerParams.y);
        if (distS < bandHalf) {
            float u = 1.0 - distS / bandHalf;
            float wEdge = smoothstep(0.0, 0.42, u);
            float wMid = smoothstep(0.28, 0.78, u);
            float wCore = smoothstep(0.64, 1.0, u);
            vec3 shCol = mix(ShimmerEdge.rgb, ShimmerMid.rgb, wMid);
            shCol = mix(shCol, ShimmerCore.rgb, wCore);
            float shAlpha = clamp(
                ShimmerEdge.a * wEdge * (1.0 - wMid)
                + ShimmerMid.a * wMid * (1.0 - wCore)
                + ShimmerCore.a * wCore,
                0.0,
                1.0
            ) * ShimmerParams.z;
            fillRgb = mix(fillRgb, shCol, shAlpha);
            // 窄芯提亮层，用于表现字锋处高光
            float coreSpark = wCore * wCore * ShimmerParams.z * 0.36;
            fillRgb += (fillRgb * 0.35 + ShimmerCore.rgb * 0.65) * coreSpark;
        }
    }

    float fillA = fillMask * vertexColor.a;
    float outA = outMask * OutlineColor.a * vertexColor.a;
    float finalA = fillA + outA * (1.0 - fillA);
    if (finalA <= 0.002) {
        discard;
    }

    vec3 finalRgb = (fillRgb * fillA + OutlineColor.rgb * outA * (1.0 - fillA)) / max(finalA, 0.002);
    fragColor = vec4(clamp(finalRgb, 0.0, 1.0), finalA);
}
