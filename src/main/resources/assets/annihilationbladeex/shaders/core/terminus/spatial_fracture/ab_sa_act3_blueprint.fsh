#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_sa_common.glsl>
#moj_import <annihilationbladeex:ab_void_glyphs.glsl>

// =================================================================================================
// 湮灭之刃 SA 导演过场 · Act III「维度降维·现实格式化」
// 全模组独一无二的视觉核爆点：
//   一道极锐纯白剃刀降维扫描平面横扫画面——
//   波前未及之处仍是绚丽冷靛碎星核（Sampler0/Sampler1）；
//   波前扫过之处 100% 抽骨剥色为 纯黑墨底 (#000000) × 瓷白建筑测绘线稿 (#F5FAFF) × 苍银刻线 (#B8CBE8)：
//     - 精密球面经纬剖面 CAD 线稿 + 4D 超立方体工程制图线框；
//     - 14 层水平切片逐层蒸发抹除 + 世界空间 [REDACTED] 涂黑封条与条形码矩阵；
//     - 装有 Modern UI 时直接消费 TerminusRedactionAtlas 4 槽 2D SDF 判决铭文，否则无缝回退纯矢量字形！
// =================================================================================================

uniform sampler2D Sampler0; // Act II 冷靛碎星核主画面（供波前右侧未格式化区显示与边缘提取）
uniform sampler2D Sampler1; // Act II 冷靛碎星核 Emit
uniform sampler2D Sampler2; // TerminusRedactionAtlas 铭文 SDF 图集（未装时为占位纹理）
uniform sampler2D Sampler3; // 64×64 蓝噪声

uniform vec2 OutSize;
uniform vec4 FrameMeta;  // x=frameIdx, y=timeSec, z=seed01, w=atlasReady(0/1)
uniform vec4 FormatMeta; // x=actProgress(0..1), y=sweepU(-0.15..1.25), z=sliceErase(0..1), w=redactPop(0..1)

in vec2 texCoord;
out vec4 outColor;
out vec4 outEmit;

float sampleLuma0(vec2 uv) {
    vec3 c = max(stSanitize(textureLod(Sampler0, clamp(uv, vec2(0.001), vec2(0.999)), 0.0).rgb), vec3(0.0));
    return stLuma(c / (1.0 + c));
}

void main() {
    vec2 uv = texCoord;
    float aspect = OutSize.x / max(OutSize.y, 1.0);
    vec2 screenP = (uv - 0.5) * vec2(aspect, 1.0);
    vec2 px = 1.0 / max(OutSize, vec2(1.0));

    float t = FrameMeta.y;
    float seed = FrameMeta.z;
    float atlasReady = FrameMeta.w;
    float actP = clamp(FormatMeta.x, 0.0, 1.0);
    float sweepU = FormatMeta.y;
    float sliceErase = clamp(FormatMeta.z, 0.0, 1.0);
    float redactPop = clamp(FormatMeta.w, 0.0, 1.0);

    vec3 srcCol = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
    vec3 srcEmit = max(stSanitize(textureLod(Sampler1, uv, 0.0).rgb), vec3(0.0));

    // ─── 1. 纯白剃刀降维扫描平面（微倾 8° 的锐利故障撕裂前沿） ───
    float frontPos = sweepU + (uv.y - 0.5) * 0.14;
    float glitchJitter = (stHash11(floor(uv.y * 42.0) + floor(t * 24.0) * 7.13) - 0.5) * 0.022;
    float signedFront = (frontPos + glitchJitter) - uv.x;
    float formatted = smoothstep(-0.006, 0.006, signedFront);
    float razorBand = exp(-abs(signedFront) * 145.0) * smoothstep(-0.08, 0.04, sweepU) * (1.0 - smoothstep(1.06, 1.20, sweepU));

    // ─── 2. 构建 100% 纯黑瓷白 CAD 建筑测绘蓝图世界（0% 紫/青/金/红杂色） ───
    vec3 bpCol = AB_SA_BP_INK;
    vec3 bpEmit = vec3(0.0);

    // 2a. 从 Act II 画面做高清 Sobel 结构线提取，把碎星核实时转译为精确白墨建筑线稿
    float tl = sampleLuma0(uv + vec2(-px.x,  px.y) * 1.4);
    float tc = sampleLuma0(uv + vec2(  0.0,  px.y) * 1.4);
    float tr = sampleLuma0(uv + vec2( px.x,  px.y) * 1.4);
    float ml = sampleLuma0(uv + vec2(-px.x,   0.0) * 1.4);
    float mc = sampleLuma0(uv);
    float mr = sampleLuma0(uv + vec2( px.x,   0.0) * 1.4);
    float bl = sampleLuma0(uv + vec2(-px.x, -px.y) * 1.4);
    float bc = sampleLuma0(uv + vec2(  0.0, -px.y) * 1.4);
    float br = sampleLuma0(uv + vec2( px.x, -px.y) * 1.4);
    float gx = -tl - 2.0 * ml - bl + tr + 2.0 * mr + br;
    float gy = -tl - 2.0 * tc - tr + bl + 2.0 * bc + br;
    float sobel = smoothstep(0.09, 0.34, sqrt(gx * gx + gy * gy));

    // 14 层水平切片逐层蒸发抹除（sliceErase 0 -> 1 由外向内水平切碎并擦除）
    float sliceRow = floor((uv.y + 0.02 * sin(t * 2.0)) * 14.0);
    float rowRand = stHash11(sliceRow * 13.7 + seed * 31.0);
    float rowShift = (rowRand - 0.5) * 0.22 * smoothstep(0.15, 0.95, sliceErase);
    float rowAlive = 1.0 - smoothstep(rowRand * 0.55 + 0.15, rowRand * 0.55 + 0.42, sliceErase);
    float sliceCutLine = exp(-abs(fract(uv.y * 14.0) - 0.5) * 90.0) * smoothstep(0.05, 0.35, sliceErase) * rowAlive;

    // 2b. 背景工程图纸精密坐标格（纯黑墨底 #000000 × 极细 1px 瓷白 CAD 细线 + 十字标尺）
    vec2 gridP = (screenP + vec2(rowShift * 0.35, 0.0)) * 8.0;
    vec2 gFrac = abs(fract(gridP) - 0.5);
    float gridMinor = max(smoothstep(0.482, 0.497, gFrac.x), smoothstep(0.482, 0.497, gFrac.y));
    vec2 gMajor = abs(fract(gridP * 0.25) - 0.5);
    float gridMaj = max(smoothstep(0.491, 0.499, gMajor.x), smoothstep(0.491, 0.499, gMajor.y));
    float nodeCross = smoothstep(0.44, 0.495, gMajor.x) * smoothstep(0.44, 0.495, gMajor.y);
    float hatch45 = smoothstep(0.93, 0.992, abs(sin((screenP.x + screenP.y) * 95.0))) * smoothstep(0.18, 0.48, mc);

    // 2c. 中心球面经纬测绘线稿 + 4D 超立方体蓝图线框 + 极坐标圆规标尺
    vec2 centerP = screenP + vec2(rowShift, 0.0);
    float rC = length(centerP);
    float circleA = exp(-abs(rC - 0.34) * 240.0);
    float circleB = exp(-abs(rC - 0.46) * 260.0);
    float circleC = exp(-abs(rC - 0.62) * 210.0);
    float angC = atan(centerP.y, centerP.x);
    float ticks = smoothstep(0.95, 0.995, abs(cos(angC * 36.0))) * smoothstep(0.42, 0.46, rC) * (1.0 - smoothstep(0.46, 0.50, rC));
    float crossHair = (exp(-abs(centerP.x) * 380.0) + exp(-abs(centerP.y) * 380.0)) * smoothstep(0.78, 0.14, rC);

    vec2 tess = abSaTesseractField(centerP * 1.15, t * 0.36 + seed * 6.28, 0.72);
    float tessWire = exp(-tess.x * 135.0) * rowAlive;

    // 汇总结构白墨线稿（100% 严格纯黑墨底 × 锐利瓷白 CAD 线稿，0% 灰雾、0% 杂色）
    float structural = clamp(
        sobel * 0.85 * rowAlive
        + hatch45 * 0.20 * rowAlive
        + (circleA + circleB * 0.85 + circleC * 0.55 + ticks * 0.95 + crossHair * 0.38) * rowAlive
        + tessWire * 0.96
        + sliceCutLine * 0.65,
        0.0, 1.0
    );
    bpCol = vec3(0.0015, 0.0018, 0.0024)
          + AB_SA_BP_SILVER * (gridMinor * 0.085 + gridMaj * 0.22 + nodeCross * 0.55)
          + AB_SA_BP_PAPER * (structural * 0.96);
    bpEmit = AB_SA_BP_PAPER * (clamp(tessWire * 1.55 + circleA * 1.45 + sliceCutLine * 1.35 + sobel * 0.55 * rowAlive, 0.0, 3.4));

    // 2d. 3 组悬浮机密文档 [REDACTED] 涂黑删档封条 + 条形码（覆盖住核心线稿形成强视觉反差）
    if (redactPop > 0.02) {
        vec2 boxCenters[3];
        boxCenters[0] = vec2(-0.34,  0.22);
        boxCenters[1] = vec2( 0.30, -0.18);
        boxCenters[2] = vec2( 0.02,  0.00);
        vec2 boxHalf[3];
        boxHalf[0] = vec2(0.24, 0.044);
        boxHalf[1] = vec2(0.26, 0.046);
        boxHalf[2] = vec2(0.32, 0.054);

        for (int b = 0; b < 3; b++) {
            float appear = smoothstep(float(b) * 0.18, float(b) * 0.18 + 0.14, redactPop);
            if (appear <= 0.01) {
                continue;
            }
            vec2 halfSz = boxHalf[b] * vec2(appear, 1.0);
            vec2 rel = screenP - boxCenters[b];
            vec2 dBox = abs(rel) - halfSz;
            float inside = step(dBox.x, 0.0) * step(dBox.y, 0.0);
            float border = (1.0 - smoothstep(0.0, 0.0045, abs(max(dBox.x, dBox.y)))) * step(max(dBox.x, dBox.y), 0.006);

            if (inside > 0.5) {
                vec2 buv = (rel / max(halfSz * 2.0, vec2(0.001))) + 0.5;
                // 左侧纯黑涂黑块 + 极锐瓷白矢量 [REDACTED] 字样 / 右侧 22% 精密条形码
                float glyph = 0.0;
                if (buv.x < 0.78) {
                    if (atlasReady > 0.5) {
                        // Modern UI 4 槽 SDF 判决铭文图集采样（槽位 b%4）
                        float slotY = (float(b) + clamp(buv.y, 0.04, 0.96)) * 0.25;
                        vec4 s = textureLod(Sampler2, vec2(clamp(buv.x / 0.78, 0.01, 0.99), slotY), 0.0);
                        glyph = smoothstep(0.44, 0.56, max(s.r, s.a));
                    } else {
                        vec2 gv = vec2((buv.x / 0.78 - 0.5) * (b == 2 ? 15.2 : 10.6), (buv.y - 0.5) * 1.45);
                        if (b == 0) {
                            glyph = abWordRedacted(gv, 0.075, 0.032);
                        } else if (b == 1) {
                            glyph = abWordVoidNull(gv, 0.075, 0.032);
                        } else {
                            glyph = abWordFormatPurged(gv, 0.070, 0.030);
                        }
                    }
                } else {
                    float barX = (buv.x - 0.78) / 0.22;
                    float yPad = step(0.16, buv.y) * step(buv.y, 0.84);
                    glyph = abBarcodeStrip(barX, float(b) * 13.7 + seed * 9.0, 22.0) * yPad * 0.88;
                }
                bpCol = mix(AB_SA_BP_INK, AB_SA_BP_PAPER, glyph * 0.95);
                bpEmit = AB_SA_BP_PAPER * (glyph * 1.35);
            }
            if (border > 0.01) {
                bpCol = mix(bpCol, AB_SA_BP_PAPER, border);
                bpEmit += AB_SA_BP_PAPER * (border * 1.45);
            }
        }
    }

    // ─── 3. 波前合成：右侧保留冷靛星核、左侧强制刷写纯黑白蓝图、波前闪耀纯白剃刀线 ───
    vec3 finalCol = mix(srcCol, bpCol, formatted);
    vec3 finalEmit = mix(srcEmit, bpEmit, formatted);
    finalCol = mix(finalCol, AB_SA_BP_PAPER, clamp(razorBand * 0.92, 0.0, 1.0));
    finalEmit += AB_SA_BP_PAPER * (razorBand * 6.8);

    outColor = vec4(max(stSanitize(finalCol), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(finalEmit), vec3(0.0)), vec3(9.5)), 0.0);
}
