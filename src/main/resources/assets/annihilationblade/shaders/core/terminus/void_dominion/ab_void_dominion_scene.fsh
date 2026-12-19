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

// =================================================================================================
// 湮灭之刃 3.0 SE 6「虚无权域·万象湮灭」Stage 4 双输出场景着色器（Step T4.3 · Embeddium 主轨 Track B）
// 五阶建筑制图色阶（100% 纯黑 × 瓷白 × 苍银，0% 杂色 / 0% RGB 色散 / 0% 蓝肥皂泡）：
//   L0 深墨底 (#000000~#030304)  L1 炭灰 45° CAD 排线与 AO   L2 暗银辅线 (<0.38, 0 Bloom)
//   L3 瓷白结构主线 (0.68~0.94)  L4 白炽锋刃/CRT 核 (2.4~13.0, 专触 Bloom 与零色散纯白星芒)
// 方案 A 球内外双视角：
//   · 球内看球外：outerR 处立起 98.5%~100% 绝对密闭深墨测绘幕墙 + 8 向垂直铅垂标尺柱，彻底消灭绿草带；
//   · 球外看球内：球外 100% 保留鲜艳原色，球壳呈极锐 1.5px 透明剖切界，内部露出纯黑瓷白 CAD 世界。
// =================================================================================================
uniform sampler2D Sampler0;      // 线性 HDR 场景图
uniform sampler2D Sampler1;      // R32F 场景深度
uniform sampler2D Sampler2;      // 黑体 LUT（未使用，按引擎约定保留占位）
uniform sampler2D Sampler3;      // 64x64 蓝噪声
uniform sampler3D Noise3D;       // GL_TEXTURE12
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13（透传上游 Stage 4 自发光）

uniform mat4 InvProj;
uniform mat4 InvView;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 FrameMeta;  // x = frameIdx

uniform vec4 VoidDome;   // xyz = 穹顶球心（相机相对）, w = 当前外边界半径 outerR
uniform vec4 VoidWave;   // x = 存在度, y = 活跃已删档半径 voidR, z = 扫描波前 frontR, w = 波前宽度 waveW
uniform vec4 VoidState;  // x = 重绘半径 restoreR, y = 阶段 (0..4), z = 原始满半径 baseR, w = trackAActive (0/1)
uniform vec4 VoidCamMod; // xyz = camera - 16*floor(camera/16)（彻底根治 4m/16m 跳格）, w = 编目脉冲相位
uniform vec4 VoidCrt;    // xy = centerUv, z = vSquish (0..1), w = hSquish (0..1)
uniform vec4 VoidFx;     // x = snapFlash (0..1), y = collapseProg (0..1), z = centerVisible (0/1), w = stampCount (0..16)
uniform mat4 Stamps0;    // 每列 = (relX, relY, relZ, floor(radius*100) + clamp(fade,0,0.999))
uniform mat4 Stamps1;
uniform mat4 Stamps2;
uniform mat4 Stamps3;

in vec2 texCoord;

// 严格 0% 色偏的纯黑 × 暗银 × 瓷白色板
const vec3 INK_BLACK    = vec3(0.0018, 0.0019, 0.0020);
const vec3 INK_DARK     = vec3(0.0090, 0.0093, 0.0098);
const vec3 PAPER_SILVER = vec3(0.78, 0.79, 0.80);
const vec3 PORCELAIN    = vec3(0.98, 0.985, 0.99);

// 零分支 textureLod 深度采样辅助
float sampleDepthLod(vec2 uv) {
    return textureLod(Sampler1, clamp(uv, vec2(0.0005), vec2(0.9995)), 0.0).r;
}

// Ben Golus 能量守恒 Pristine Grid（近处像素级锐利、远距自动衰减绝不摩尔纹/糊白）
float pristineGrid2(vec2 uv, vec2 ddx, vec2 ddy, float linePx, float minWorldW) {
    vec2 deriv = max(vec2(length(vec2(ddx.x, ddy.x)), length(vec2(ddx.y, ddy.y))), vec2(1.0e-5));
    vec2 targetW = max(deriv * linePx, vec2(minWorldW));
    vec2 drawW = clamp(targetW, deriv, vec2(0.5));
    vec2 lineAA = deriv * 1.40;
    vec2 gridUV = 1.0 - abs(fract(uv) * 2.0 - 1.0);
    vec2 g = smoothstep(drawW + lineAA, drawW - lineAA, gridUV);
    g *= clamp(targetW / drawW, 0.0, 1.0);
    g = mix(g, targetW, clamp(deriv * 2.0 - 1.0, 0.0, 1.0));
    return max(g.x, g.y);
}

// 单轴 1D 能量守恒 Pristine 线条（用于等高线与 45° CAD 阴影排线）
float pristineLine1(float coord, float dcDx, float dcDy, float linePx, float minWorldW) {
    float deriv = max(length(vec2(dcDx, dcDy)), 1.0e-5);
    float targetW = max(deriv * linePx, minWorldW);
    float drawW = clamp(targetW, deriv, 0.5);
    float aa = deriv * 1.40;
    float gUV = 1.0 - abs(fract(coord) * 2.0 - 1.0);
    float g = smoothstep(drawW + aa, drawW - aa, gUV);
    g *= clamp(targetW / drawW, 0.0, 1.0);
    return mix(g, targetW, clamp(deriv * 2.0 - 1.0, 0.0, 1.0));
}

// 4m / 16m 格点极细十字准星 '+'
float gridCrosshair(vec2 uv, vec2 ddx, vec2 ddy, float armLen, float thickPx) {
    vec2 deriv = max(vec2(length(vec2(ddx.x, ddy.x)), length(vec2(ddx.y, ddy.y))), vec2(1.0e-5));
    float fade = 1.0 - smoothstep(0.08, 0.24, max(deriv.x, deriv.y));
    vec2 f = abs(fract(uv + 0.5) - 0.5);
    vec2 w = deriv * thickPx;
    float hBar = (1.0 - smoothstep(w.y * 0.45, w.y * 1.35, f.y)) * (1.0 - smoothstep(armLen, armLen + deriv.x * 1.2, f.x));
    float vBar = (1.0 - smoothstep(w.x * 0.45, w.x * 1.35, f.x)) * (1.0 - smoothstep(armLen, armLen + deriv.y * 1.2, f.y));
    return max(hBar, vBar) * fade;
}

// 1m 网格交点微锚点（近中距 CAD 点阵质感，远距平滑淡出绝不摩尔纹）
float gridDotMatrix(vec2 uv, vec2 ddx, vec2 ddy, float dotPx) {
    vec2 deriv = max(vec2(length(vec2(ddx.x, ddy.x)), length(vec2(ddx.y, ddy.y))), vec2(1.0e-5));
    float fade = 1.0 - smoothstep(0.06, 0.18, max(deriv.x, deriv.y));
    vec2 f = abs(fract(uv + 0.5) - 0.5);
    float rad = max(max(deriv.x, deriv.y) * dotPx, 0.018);
    return (1.0 - smoothstep(rad * 0.55, rad * 1.35, length(f))) * fade;
}

// 16m 区块内角 L 型建筑定位角标
float gridCornerBrackets(vec2 uv, vec2 ddx, vec2 ddy, float armLen, float thickPx) {
    vec2 deriv = max(vec2(length(vec2(ddx.x, ddy.x)), length(vec2(ddx.y, ddy.y))), vec2(1.0e-5));
    float fade = 1.0 - smoothstep(0.035, 0.11, max(deriv.x, deriv.y));
    vec2 cell = fract(uv);
    vec2 c = min(cell, 1.0 - cell);
    float inset = 0.022;
    vec2 d = abs(c - vec2(inset));
    vec2 w = deriv * thickPx;
    float hArm = (1.0 - smoothstep(w.y * 0.45, w.y * 1.4, d.y)) * step(inset - w.x, c.x) * (1.0 - smoothstep(inset + armLen, inset + armLen + deriv.x * 1.4, c.x));
    float vArm = (1.0 - smoothstep(w.x * 0.45, w.x * 1.4, d.x)) * step(inset - w.y, c.y) * (1.0 - smoothstep(inset + armLen, inset + armLen + deriv.y * 1.4, c.y));
    return max(hArm, vArm) * fade;
}

// 精密天文台建筑测绘墨穹（真球面弧度导数抗锯齿 · 零断裂锯齿、零蓝灰雾、零色偏）
vec3 renderBlueprintSky(vec3 dir, float dAng, float hitT, float domeR, float timeSec) {
    vec3 d = normalize(dir);
    float elev = clamp(d.y, -0.35, 1.0);
    float elRad = asin(clamp(d.y, -1.0, 1.0));
    float azRad = stSafeAtan(d.z, d.x);
    float az = azRad / ST_TAU + 0.5;
    float cosEl = max(sqrt(max(1.0 - d.y * d.y, 0.0)), 0.05);

    // 1. 深墨宣纸渐变基底 + 微妙建筑暗纸纹理（消除黑塑料感）
    vec3 zenith = vec3(0.0005, 0.0005, 0.0006);
    vec3 horizon = vec3(0.0165, 0.0170, 0.0178);
    vec3 sky = mix(horizon, zenith, pow(clamp(elev * 1.18 + 0.12, 0.0, 1.0), 0.72));
    float nPaper = textureLod(Noise3D, d * 2.4 + vec3(0.0, timeSec * 0.005, 0.0), 0.0).r;
    float nFine = textureLod(Noise3D, d * 9.5, 0.0).g;
    float lowBand = 1.0 - smoothstep(0.02, 0.52, max(d.y, 0.0));
    sky += vec3(0.0055) * (nPaper - 0.45) * (0.45 + 0.55 * lowBand);
    sky += vec3(0.0022) * (nFine - 0.5);

    // 低仰角极轻 45° 建筑制图暗影排线（仅在近地平幕墙若隐若现，赋予宏大空间纵深）
    float hatchCoord = (az * 36.0 + elRad / ST_PI * 36.0);
    float hatchDist = abs(fract(hatchCoord) - 0.5) * (ST_TAU / 36.0) * 0.707;
    float skyHatch = (1.0 - smoothstep(dAng * 0.55, dAng * 1.65, hatchDist)) * lowBand * (1.0 - smoothstep(0.008, 0.032, dAng));
    sky += PAPER_SILVER * skyHatch * 0.016;

    // 2. 丝滑连续经纬测绘网（精确球面弧度距离 / dAng，任何视角永不断裂！）
    float oculusMask = 1.0 - smoothstep(0.895, 0.942, d.y);
    float mer16Rad = abs(fract(az * 16.0) - 0.5) * (ST_TAU / 16.0) * cosEl;
    float mer8Rad  = abs(fract(az * 8.0) - 0.5) * (ST_TAU / 8.0) * cosEl;
    float merFine = (1.0 - smoothstep(dAng * 0.48, dAng * 1.40, mer16Rad)) * oculusMask;
    float merMaj  = (1.0 - smoothstep(dAng * 0.62, dAng * 1.65, mer8Rad)) * oculusMask;

    float lat6Rad  = abs(fract((elRad / ST_PI + 0.5) * 6.0) - 0.5) * (ST_PI / 6.0);
    float lat12Rad = abs(fract((elRad / ST_PI + 0.5) * 12.0) - 0.5) * (ST_PI / 12.0);
    float latMaj  = (1.0 - smoothstep(dAng * 0.55, dAng * 1.55, lat6Rad)) * oculusMask;
    float latDash = step(0.32, fract(az * 72.0));
    float latFine = (1.0 - smoothstep(dAng * 0.42, dAng * 1.30, lat12Rad)) * latDash * oculusMask;

    // 8×6 主经纬交点极小 '+' 测绘锚标
    float nodeH = (1.0 - smoothstep(dAng * 0.55, dAng * 1.55, lat6Rad)) * (1.0 - smoothstep(0.016, 0.016 + dAng * 1.5, mer8Rad));
    float nodeV = (1.0 - smoothstep(dAng * 0.55, dAng * 1.55, mer8Rad)) * (1.0 - smoothstep(0.016, 0.016 + dAng * 1.5, lat6Rad));
    float gridNode = max(nodeH, nodeV) * oculusMask * (1.0 - smoothstep(0.008, 0.024, dAng));

    // 3. 双倾斜天球测绘大圆轨道（赋穹顶精密天文仪立体层次）
    float rotA = timeSec * 0.018;
    float rotB = -timeSec * 0.012 + 1.15;
    vec3 nOrbA = normalize(vec3(sin(rotA) * 0.44, 0.898, cos(rotA) * 0.44));
    vec3 nOrbB = normalize(vec3(-sin(rotB) * 0.56, 0.828, cos(rotB) * 0.56));
    float orbADist = abs(asin(clamp(dot(d, nOrbA), -1.0, 1.0)));
    float orbBDist = abs(asin(clamp(dot(d, nOrbB), -1.0, 1.0)));
    float orbALine = 1.0 - smoothstep(dAng * 0.55, dAng * 1.60, orbADist);
    float orbBAng = stSafeAtan(dot(d, normalize(cross(nOrbB, vec3(0.0, 1.0, 0.0)))), dot(d, vec3(0.0, 1.0, 0.0))) / ST_TAU + 0.5;
    float orbBLine = (1.0 - smoothstep(dAng * 0.48, dAng * 1.45, orbBDist)) * step(0.36, fract(orbBAng * 64.0));
    // 轨道 A 缓慢巡游游标短段
    vec3 orbAU = normalize(cross(nOrbA, vec3(0.0, 1.0, 0.0)));
    vec3 orbAV = cross(nOrbA, orbAU);
    float orbAPos = fract(stSafeAtan(dot(d, orbAV), dot(d, orbAU)) / ST_TAU + 0.5 - timeSec * 0.032);
    float orbACursor = orbALine * smoothstep(0.0, 0.015, orbAPos) * (1.0 - smoothstep(0.025, 0.14, orbAPos));

    // 4. 地平线 360° 精密建筑标尺带（双横轨 + 144/36/12 级刻度 + 8 方位菱形标）
    float railLow  = 1.0 - smoothstep(dAng * 0.65, dAng * 1.80, abs(elRad - 0.006));
    float railHigh = 1.0 - smoothstep(dAng * 0.48, dAng * 1.40, abs(elRad - 0.056));
    float inBand = smoothstep(0.003, 0.007, elRad) * (1.0 - smoothstep(0.054, 0.060, elRad));
    float tick144Rad = abs(fract(az * 144.0) - 0.5) * (ST_TAU / 144.0) * cosEl;
    float tick36Rad  = abs(fract(az * 36.0) - 0.5) * (ST_TAU / 36.0) * cosEl;
    float tick12Rad  = abs(fract(az * 12.0) - 0.5) * (ST_TAU / 12.0) * cosEl;
    float t144 = (1.0 - smoothstep(dAng * 0.42, dAng * 1.25, tick144Rad)) * step(0.006, elRad) * step(elRad, 0.020) * (1.0 - smoothstep(0.004, 0.014, dAng));
    float t36  = (1.0 - smoothstep(dAng * 0.52, dAng * 1.45, tick36Rad))  * step(0.006, elRad) * step(elRad, 0.032);
    float t12  = (1.0 - smoothstep(dAng * 0.65, dAng * 1.75, tick12Rad))  * step(0.006, elRad) * step(elRad, 0.054);
    // 8 方位精致空心菱形方位标
    float cardAzRad = abs(fract(az * 8.0) - 0.5) * (ST_TAU / 8.0) * cosEl;
    float cardDia = cardAzRad + abs(elRad - 0.031);
    float cardMark = (1.0 - smoothstep(dAng * 0.55, dAng * 1.55, abs(cardDia - 0.013))) * step(0.010, elRad);
    float horizonBand = max(max(railLow * 0.34, railHigh * 0.16), max(max(t144 * 0.12, t36 * 0.22), max(t12 * 0.36, cardMark * 0.38)));
    // 标尺带内部极淡墨带底纹
    sky += PAPER_SILVER * inBand * 0.008;

    // 5. 天顶「∅」天文台穹眼（零极点畸变切平面 SDF：3 环 + 36 刻度 + 核心斜刃）
    float oculus = 0.0;
    if (d.y > 0.88) {
        vec2 zP = d.xz;
        float zR = length(zP);
        float zRing1 = 1.0 - smoothstep(dAng * 0.62, dAng * 1.75, abs(zR - 0.335));
        float zRing2 = 1.0 - smoothstep(dAng * 0.52, dAng * 1.50, abs(zR - 0.245));
        float zRing3 = 1.0 - smoothstep(dAng * 0.58, dAng * 1.65, abs(zR - 0.145));
        float zAng = stSafeAtan(zP.y, zP.x) / ST_TAU + 0.5;
        float zTick36 = (1.0 - smoothstep(dAng * 0.48, dAng * 1.40, abs(fract(zAng * 36.0) - 0.5) * (ST_TAU / 36.0) * max(zR, 0.08)))
            * step(0.255, zR) * step(zR, 0.325);
        float zTick12 = (1.0 - smoothstep(dAng * 0.62, dAng * 1.70, abs(fract(zAng * 12.0) - 0.5) * (ST_TAU / 12.0) * max(zR, 0.08)))
            * step(0.220, zR) * step(zR, 0.335);
        // 穹眼核心 45°「/」基准斜切 + 微十字
        float zSlash = (1.0 - smoothstep(dAng * 0.60, dAng * 1.70, abs(zP.x - zP.y) * 0.7071)) * step(zR, 0.215);
        float zCross = max(1.0 - smoothstep(dAng * 0.42, dAng * 1.30, abs(zP.x)), 1.0 - smoothstep(dAng * 0.42, dAng * 1.30, abs(zP.y)))
            * step(0.035, zR) * step(zR, 0.135);
        oculus = max(max(zRing1 * 0.28, max(zRing2 * 0.18, zRing3 * 0.26)), max(max(zTick36 * 0.15, zTick12 * 0.24), max(zSlash * 0.28, zCross * 0.12)));
    }

    // 6. 锐利多阶星图（纯冷白零杂色，主星附微型十字芒）
    vec3 sp1 = d * 136.0;
    float h1 = stHash13(floor(sp1));
    float star1 = step(0.9922, h1) * (1.0 - smoothstep(0.04, 0.19, length(fract(sp1) - 0.5)));
    float tw1 = 0.68 + 0.32 * sin(timeSec * 1.6 + h1 * 63.0);

    vec3 sp2 = d * 68.0;
    float h2 = stHash13(floor(sp2));
    vec2 sf = fract(sp2).xy - 0.5;
    float star2Core = 1.0 - smoothstep(0.02, 0.09, length(sf));
    float star2Cross = max(
        (1.0 - smoothstep(0.010, 0.038, abs(sf.x))) * (1.0 - smoothstep(0.14, 0.32, abs(sf.y))),
        (1.0 - smoothstep(0.010, 0.038, abs(sf.y))) * (1.0 - smoothstep(0.14, 0.32, abs(sf.x)))
    );
    float star2 = step(0.9958, h2) * max(star2Core * 1.1, star2Cross * 0.78);
    float tw2 = 0.80 + 0.20 * sin(timeSec * 1.1 + h2 * 41.0);

    float lineSum = merFine * 0.042 + merMaj * 0.115 + latMaj * 0.082 + latFine * 0.034
        + gridNode * 0.22 + orbALine * 0.11 + orbBLine * 0.068 + horizonBand + oculus;
    sky += PAPER_SILVER * clamp(lineSum, 0.0, 0.55);
    sky += PORCELAIN * (orbACursor * 0.28 + star1 * 0.40 * tw1 + star2 * 0.56 * tw2);
    float depthTint = clamp(hitT / max(domeR, 1.0), 0.0, 1.0);
    sky *= mix(0.94, 1.0, depthTint);
    return max(sky, vec3(0.0));
}

// 评估单枚贴地 [X] 抹除标记
float evalStamp(vec3 pRel, vec4 s, out float fillMask) {
    fillMask = 0.0;
    if (s.w <= 0.001) return 0.0;
    float rad = max(floor(s.w) * 0.01, 0.22);
    float fade = fract(s.w);
    if (fade <= 0.005) return 0.0;
    vec3 d = pRel - s.xyz;
    if (abs(d.y) > 0.85 || abs(d.x) > rad * 1.35 || abs(d.z) > rad * 1.35) return 0.0;
    float vFade = 1.0 - smoothstep(0.42, 0.85, abs(d.y));
    vec2 q = abs(d.xz) / rad;
    float box = max(q.x, q.y);
    fillMask = (1.0 - smoothstep(0.92, 1.02, box)) * fade * vFade;
    float border = 1.0 - smoothstep(0.015, 0.055, abs(box - 1.0));
    float diag = min(abs(d.x - d.z), abs(d.x + d.z)) / rad;
    float crossX = (1.0 - smoothstep(0.02, 0.075, diag)) * (1.0 - smoothstep(0.74, 0.86, box));
    return max(border, crossX * 0.92) * fade * vFade;
}

void main() {
    vec2 uv = texCoord;
    vec2 px = 1.0 / max(OutSize, vec2(1.0));

    float vSquish = clamp(VoidCrt.z, 0.0, 1.0);
    float hSquish = clamp(VoidCrt.w, 0.0, 1.0);
    vec2 crtCenter = clamp(VoidCrt.xy, vec2(0.08), vec2(0.92));

    vec3 baseLin = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
    vec3 prevEmit = max(stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb), vec3(0.0));

    float outerR = VoidDome.w;
    float presence = VoidWave.x;
    // 在一致控制流中预先计算所有深度、法线、导数与双边边缘（零 GLSL UB）
    float dC = sampleDepthLod(uv);
    float dL = sampleDepthLod(uv - vec2(px.x, 0.0));
    float dR = sampleDepthLod(uv + vec2(px.x, 0.0));
    float dD = sampleDepthLod(uv - vec2(0.0, px.y));
    float dU = sampleDepthLod(uv + vec2(0.0, px.y));
    float dL2 = sampleDepthLod(uv - vec2(px.x * 2.0, 0.0));
    float dR2 = sampleDepthLod(uv + vec2(px.x * 2.0, 0.0));
    float dD2 = sampleDepthLod(uv - vec2(0.0, px.y * 2.0));
    float dU2 = sampleDepthLod(uv + vec2(0.0, px.y * 2.0));

    bool isSky = dC >= 0.9999;
    vec3 rd = stViewRay(uv, InvProj, InvView);
    vec3 pC = stReconstructWorldRel(min(dC, 0.99985), uv, InvProj, InvView);
    float sceneT = isSky ? 1.0e5 : length(pC);
    vec3 pL = stReconstructWorldRel(min(dL, 0.99985), uv - vec2(px.x, 0.0), InvProj, InvView);
    vec3 pR = stReconstructWorldRel(min(dR, 0.99985), uv + vec2(px.x, 0.0), InvProj, InvView);
    vec3 pD = stReconstructWorldRel(min(dD, 0.99985), uv - vec2(0.0, px.y), InvProj, InvView);
    vec3 pU = stReconstructWorldRel(min(dU, 0.99985), uv + vec2(0.0, px.y), InvProj, InvView);

    float tC = min(sceneT, 160.0);
    float tL = (dL >= 0.9999) ? 160.0 : min(length(pL), 160.0);
    float tR = (dR >= 0.9999) ? 160.0 : min(length(pR), 160.0);
    float tD = (dD >= 0.9999) ? 160.0 : min(length(pD), 160.0);
    float tU = (dU >= 0.9999) ? 160.0 : min(length(pU), 160.0);

    // 最小斜率分支无关法线重建
    float pickR = step(abs(tR - tC), abs(tC - tL));
    float pickU = step(abs(tU - tC), abs(tC - tD));
    vec3 segX = mix(pC - pL, pR - pC, pickR);
    vec3 segY = mix(pC - pD, pU - pC, pickU);
    vec3 rawCross = cross(segX, segY);
    float rcLen2 = dot(rawCross, rawCross);
    vec3 rawN = (rcLen2 > 1.0e-10) ? (rawCross * inversesqrt(rcLen2)) : vec3(0.0, 1.0, 0.0);
    rawN *= (dot(rawN, -rd) < 0.0) ? -1.0 : 1.0;
    vec3 snapN = stSnapVoxelAxis(rawN);

    // 二阶拉普拉斯深度边缘 + 法线折角边缘 + 轻量凹角 AO
    float lapD = max(abs(tL + tR - 2.0 * tC), abs(tD + tU - 2.0 * tC)) / max(tC, 1.2);
    float depthEdge = isSky ? 0.0 : smoothstep(0.020, 0.088, lapD);

    vec3 pL2 = stReconstructWorldRel(min(dL2, 0.99985), uv - vec2(px.x * 2.0, 0.0), InvProj, InvView);
    vec3 pR2 = stReconstructWorldRel(min(dR2, 0.99985), uv + vec2(px.x * 2.0, 0.0), InvProj, InvView);
    vec3 pD2 = stReconstructWorldRel(min(dD2, 0.99985), uv - vec2(0.0, px.y * 2.0), InvProj, InvView);
    vec3 pU2 = stReconstructWorldRel(min(dU2, 0.99985), uv + vec2(0.0, px.y * 2.0), InvProj, InvView);
    vec3 nL = normalize(cross(pC - pL2, segY) + vec3(0.0, 1.0e-5, 0.0));
    vec3 nR = normalize(cross(pR2 - pC, segY) + vec3(0.0, 1.0e-5, 0.0));
    vec3 nD = normalize(cross(segX, pC - pD2) + vec3(0.0, 1.0e-5, 0.0));
    vec3 nU = normalize(cross(segX, pU2 - pC) + vec3(0.0, 1.0e-5, 0.0));
    float sameX = step(abs(tR - tC) + abs(tC - tL), tC * 0.14);
    float sameY = step(abs(tU - tC) + abs(tC - tD), tC * 0.14);
    float normDiff = max((1.0 - abs(dot(nL, nR))) * sameX, (1.0 - abs(dot(nD, nU))) * sameY);
    float normEdge = isSky ? 0.0 : smoothstep(0.18, 0.56, normDiff);
    float geomEdge = max(depthEdge, normEdge * 0.92);

    // 4-tap 轻量凹角 AO
    float occ = (max(tC - tL, 0.0) + max(tC - tR, 0.0) + max(tC - tD, 0.0) + max(tC - tU, 0.0)) / max(tC * 0.22, 0.35);
    float ao = 1.0 - clamp(occ * 0.48, 0.0, 0.74);

    // 8-tap 双环宽域平滑亮度（彻底抹平 16x16 原版草地杂乱颗粒，保住建筑受光面与树影对比！）
    vec2 b1 = px * 2.2;
    vec2 b2 = px * 4.4;
    vec3 s0 = max(stSanitize(textureLod(Sampler0, clamp(uv + vec2(-b1.x, -b1.y), vec2(0.001), vec2(0.999)), 0.0).rgb), vec3(0.0));
    vec3 s1 = max(stSanitize(textureLod(Sampler0, clamp(uv + vec2( b1.x, -b1.y), vec2(0.001), vec2(0.999)), 0.0).rgb), vec3(0.0));
    vec3 s2 = max(stSanitize(textureLod(Sampler0, clamp(uv + vec2(-b1.x,  b1.y), vec2(0.001), vec2(0.999)), 0.0).rgb), vec3(0.0));
    vec3 s3 = max(stSanitize(textureLod(Sampler0, clamp(uv + vec2( b1.x,  b1.y), vec2(0.001), vec2(0.999)), 0.0).rgb), vec3(0.0));
    vec3 s4 = max(stSanitize(textureLod(Sampler0, clamp(uv + vec2( b2.x,  0.0), vec2(0.001), vec2(0.999)), 0.0).rgb), vec3(0.0));
    vec3 s5 = max(stSanitize(textureLod(Sampler0, clamp(uv + vec2(-b2.x,  0.0), vec2(0.001), vec2(0.999)), 0.0).rgb), vec3(0.0));
    vec3 s6 = max(stSanitize(textureLod(Sampler0, clamp(uv + vec2( 0.0,  b2.y), vec2(0.001), vec2(0.999)), 0.0).rgb), vec3(0.0));
    vec3 s7 = max(stSanitize(textureLod(Sampler0, clamp(uv + vec2( 0.0, -b2.y), vec2(0.001), vec2(0.999)), 0.0).rgb), vec3(0.0));
    float lumaRaw = stLuma(stLinearToSrgb(baseLin));
    float lumaSmooth = stLuma(stLinearToSrgb((s0 + s1 + s2 + s3 + s4 + s5 + s6 + s7) * 0.125));

    // 世界空间网格坐标（模 16 对齐，1m/2m/4m/16m 全部绝对零跳格！）
    vec3 worldMod = pC + VoidCamMod.xyz;
    vec3 an = abs(snapN);
    vec2 triUv = (an.y >= an.x && an.y >= an.z) ? worldMod.xz : ((an.x >= an.z) ? worldMod.zy : worldMod.xy);
    vec2 ddxP = (an.y >= an.x && an.y >= an.z) ? dFdx(worldMod.xz) : ((an.x >= an.z) ? dFdx(worldMod.zy) : dFdx(worldMod.xy));
    vec2 ddyP = (an.y >= an.x && an.y >= an.z) ? dFdy(worldMod.xz) : ((an.x >= an.z) ? dFdy(worldMod.zy) : dFdy(worldMod.xy));
    float dyDx = dFdx(worldMod.y);
    float dyDy = dFdy(worldMod.y);
    float gridValid = isSky ? 0.0 : step(max(length(ddxP), length(ddyP)), max(tC * 0.26, 0.24));

    // 三级建筑制图网格：1m 极细 + 交点点阵 / 4m 主轴 + '+' 十字标 / 16m 区块双界 + L 型定位角标
    float g1  = pristineGrid2(triUv, ddxP, ddyP, 0.58, 0.0050) * gridValid;
    float g4  = pristineGrid2(triUv * 0.25, ddxP * 0.25, ddyP * 0.25, 0.88, 0.0028) * gridValid;
    float g16 = pristineGrid2(triUv * 0.0625, ddxP * 0.0625, ddyP * 0.0625, 1.25, 0.0018) * gridValid;
    float dot1 = gridDotMatrix(triUv, ddxP, ddyP, 1.15) * gridValid;
    float cross4 = gridCrosshair(triUv * 0.25, ddxP * 0.25, ddyP * 0.25, 0.046, 0.95) * gridValid;
    float brk16 = gridCornerBrackets(triUv * 0.0625, ddxP * 0.0625, ddyP * 0.0625, 0.072, 1.05) * an.y * gridValid;

    // 2m 垂直建筑等高线
    float contour2 = pristineLine1(worldMod.y * 0.5, dyDx * 0.5, dyDy * 0.5, 0.82, 0.0055) * (1.0 - an.y) * gridValid;

    // 45° 三平面 CAD 阴影排线（南北面疏斜线 / 东西面密斜线 / 顶面极简留黑）
    float hDiagA = (triUv.x + triUv.y) * 3.0;
    float hDiagB = (triUv.x - triUv.y) * 4.0;
    float hatchNS = pristineLine1(hDiagA, (ddxP.x + ddxP.y) * 3.0, (ddyP.x + ddyP.y) * 3.0, 0.52, 0.007) * an.z * gridValid;
    float hatchEW = pristineLine1(hDiagB, (ddxP.x - ddxP.y) * 4.0, (ddyP.x - ddyP.y) * 4.0, 0.58, 0.007) * an.x * gridValid;
    float hatchWall = (hatchNS * 0.085 + hatchEW * 0.145) * (0.55 + 0.45 * (1.0 - lumaSmooth));
    float shadowMask = smoothstep(0.46, 0.20, lumaSmooth);
    float hatchTop = pristineLine1((triUv.x + triUv.y) * 2.0, (ddxP.x + ddxP.y) * 2.0, (ddyP.x + ddyP.y) * 2.0, 0.48, 0.005) * an.y * shadowMask * 0.045 * gridValid;

    // 巨型多层天文贴地罗盘（解析屏幕导数零接缝抗锯齿，直接投影于真实 3D 表面，绝不悬空穿模）
    vec2 rXZ = pC.xz - VoidDome.xz;
    float rDist = length(rXZ);
    float drDx = dFdx(rDist);
    float drDy = dFdy(rDist);
    float drPx = max(length(vec2(drDx, drDy)), 0.004);
    float xzPx = max(length(vec2(dFdx(pC.x), dFdx(pC.z))), length(vec2(dFdy(pC.x), dFdy(pC.z))));
    float angPx = xzPx / max(rDist, 0.18);
    float baseR = max(VoidState.z, 1.0);
    float rAng = stSafeAtan(rXZ.y, rXZ.x) / ST_TAU + 0.5;
    float flatGround = an.y * gridValid * step(rDist, max(outerR, 0.1));

    // A. 中枢底座双轨小罗盘（3.1m / 3.55m + 72 格刻度齿 + 中心细十字）
    float rInnerA = 1.0 - smoothstep(drPx * 0.65, drPx * 1.85, abs(rDist - 3.10));
    float rInnerB = 1.0 - smoothstep(drPx * 0.55, drPx * 1.65, abs(rDist - 3.55));
    float innerTick72 = (1.0 - smoothstep(angPx * 0.55, angPx * 1.65, abs(fract(rAng * 72.0) - 0.5) * (ST_TAU / 72.0)))
        * step(3.12, rDist) * step(rDist, 3.52) * (1.0 - smoothstep(0.015, 0.045, angPx));
    float innerCross = max(
        1.0 - smoothstep(xzPx * 0.55, xzPx * 1.60, abs(rXZ.x)),
        1.0 - smoothstep(xzPx * 0.55, xzPx * 1.60, abs(rXZ.y))
    ) * step(0.45, rDist) * step(rDist, 3.05);

    // B. 中环双轨刻度圆（0.36R / 0.39R + 24 格刻度）+ 0.62R 虚线过渡环
    float midR = baseR * 0.36;
    float rMidA = 1.0 - smoothstep(drPx * 0.72, drPx * 1.95, abs(rDist - midR));
    float rMidB = 1.0 - smoothstep(drPx * 0.52, drPx * 1.55, abs(rDist - (midR + 0.58)));
    float midTick24 = (1.0 - smoothstep(angPx * 0.65, angPx * 1.85, abs(fract(rAng * 24.0) - 0.5) * (ST_TAU / 24.0)))
        * step(midR - 0.05, rDist) * step(rDist, midR + 0.58);
    float rAuxDash = (1.0 - smoothstep(drPx * 0.55, drPx * 1.60, abs(rDist - baseR * 0.62))) * step(0.38, fract(rAng * 64.0));

    // C. 外环柱列警戒刻度带（0.82R 细双轨 + 精致内齿，远距自动淡出防球外鸟瞰变粗齿轮）
    float warnR = baseR * 0.82;
    float rWarn = (1.0 - smoothstep(drPx * 0.58, drPx * 1.65, abs(rDist - warnR))) * (0.45 + 0.55 * step(0.18, fract(rAng * 48.0)));
    float warnTick = (1.0 - smoothstep(angPx * 0.48, angPx * 1.45, abs(fract(rAng * 72.0) - 0.5) * (ST_TAU / 72.0)))
        * step(warnR - 0.42, rDist) * step(rDist, warnR) * (1.0 - smoothstep(0.006, 0.018, angPx));

    // D. 4 向正交双轨主轴 + 4 向 45° 虚线次轴 + 每 4m 距离横尺
    float orthoDist = min(abs(rXZ.x), abs(rXZ.y));
    float orthoDual = 1.0 - smoothstep(xzPx * 0.55, xzPx * 1.60, abs(orthoDist - 0.11));
    float orthoTick = (1.0 - smoothstep(drPx * 0.60, drPx * 1.75, abs(fract(rDist * 0.25 + 0.5) - 0.5) * 4.0)) * step(orthoDist, 0.36);
    float orthoAxis = max(orthoDual * 0.72, orthoTick * 0.62) * smoothstep(3.4, 4.0, rDist);
    float diagDist = min(abs(rXZ.x - rXZ.y), abs(rXZ.x + rXZ.y)) * 0.7071;
    float diagAxis = (1.0 - smoothstep(xzPx * 0.52, xzPx * 1.55, diagDist)) * step(0.36, fract(rDist * 0.85)) * smoothstep(3.4, 4.0, rDist);

    float compassSoft = max(
        max(max(rInnerB * 0.42, innerTick72 * 0.36), max(innerCross * 0.28, rAuxDash * 0.32)),
        max(max(rMidB * 0.36, midTick24 * 0.45), max(warnTick * 0.36, max(orthoAxis * 0.38, diagAxis * 0.26)))
    ) * flatGround;
    float compassMajor = max(max(rInnerA * 0.78, rMidA * 0.68), rWarn * 0.64) * flatGround;
    float compass = max(compassSoft, compassMajor);

    // 地面哑光图纸微噪声 + 天球每像素球面弧度导数（全部在一致控制流求值！）
    float paperGrain = textureLod(Noise3D, worldMod * 0.28, 0.0).r;
    vec2 hitPre = stIntersectSphere(vec3(0.0), rd, VoidDome.xyz, max(outerR, 0.08));
    vec3 skyDirPre = normalize(rd * max(hitPre.y, 1.0) - VoidDome.xyz);
    float dRayAng = max(length(dFdx(rd)), length(dFdy(rd)));
    float dSkyAng = clamp(max(length(dFdx(skyDirPre)), length(dFdy(skyDirPre))), max(dRayAng * 0.85, 0.0005), max(dRayAng * 5.0, 0.016));

    // 蓝噪声 & 1m 方块哈希（用于波前与重绘的像素化格点显影）
    vec4 bn = stBlueNoise(Sampler3, gl_FragCoord.xy, FrameMeta.x);
    float blockHash = stHash13(floor(worldMod + 0.001));

    // 水平单色撕裂采样（零 RGB 彩边！）
    float glitchShift = (stHash11(floor(gl_FragCoord.y / 3.0) + floor(StTime * 26.0)) - 0.5) * 0.014;
    vec3 tornBase = max(stSanitize(textureLod(Sampler0, clamp(uv + vec2(glitchShift, 0.0), vec2(0.001), vec2(0.999)), 0.0).rgb), vec3(0.0));
    float tornLuma = stLuma(stLinearToSrgb(tornBase));

    // 若领域不可见则直出
    if (outerR <= 0.08 || presence <= 0.001) {
        outColor = vec4(baseLin, 1.0);
        outEmit = vec4(prevEmit, 0.0);
        return;
    }

    vec2 hit = stIntersectSphere(vec3(0.0), rd, VoidDome.xyz, outerR);
    float distToCenter = length(pC - VoidDome.xyz);
    bool surfIn = (!isSky && hit.y > 0.0 && distToCenter < outerR);
    bool rayThrough = (hit.y > 0.0 && max(hit.x, 0.0) < sceneT);

    float phase = VoidState.y;
    float restoreR = VoidState.x;
    float trackAActive = VoidState.w;
    float camDist = length(VoidDome.xyz);
    float camInside = 1.0 - smoothstep(outerR * 0.88, outerR * 1.03, camDist);

    vec3 outRgb = baseLin;
    vec3 addEmit = vec3(0.0);

    if (surfIn || rayThrough) {
        if (!surfIn) {
            // ─── 天空或透过穹顶看球外远处地形（方案 A：球内 360° 100% 密闭深墨幕墙，0% 绿草泄露！）───
            float skyRestore = 0.0;
            float skyCutEdge = 0.0;
            if (phase > 3.5 && restoreR > 0.02) {
                float rNorm = clamp(restoreR / baseR, 0.0, 1.0);
                float tc = max(dot(VoidDome.xyz, rd), 0.0);
                float rayD = length(VoidDome.xyz - rd * tc);
                float outerOpen = 1.0 - smoothstep(restoreR - 0.45, restoreR + 0.45, rayD);
                vec3 toCenter = normalize(VoidDome.xyz + vec3(0.0, 1.0e-5, 0.0));
                float ang = acos(clamp(dot(rd, toCenter), -1.0, 1.0));
                // 幂次同步开窗曲线：地面重绘圆与天空视口开窗严格同步扩张，绝不提前一瞬全蓝！
                float openAng = pow(rNorm, 1.85) * 3.25;
                float angOpen = 1.0 - smoothstep(openAng - 0.028, openAng + 0.028, ang);
                skyRestore = mix(outerOpen, angOpen, camInside);
                // 极细 1px 苍银显影切边（绝非厚重肥皂泡！）
                skyCutEdge = exp(-abs(ang - openAng) / 0.0065) * camInside * smoothstep(0.02, 0.12, rNorm) * (1.0 - smoothstep(0.86, 0.99, rNorm));
            }

            float tFar = hit.y;
            vec3 farDir = normalize(rd * max(tFar, 0.5) - VoidDome.xyz);
            vec3 vaultSky = renderBlueprintSky(farDir, dSkyAng, tFar, outerR, StTime);

            if (isSky) {
                float chord = clamp((hit.y - max(hit.x, 0.0)) / max(outerR * 0.45, 0.5), 0.0, 1.0);
                float skyCover = max(smoothstep(0.0, 0.35, chord), camInside);
                float skyMix = clamp(presence * skyCover * (1.0 - skyRestore), 0.0, 1.0);
                outRgb = mix(baseLin, vaultSky, skyMix);
                outRgb += PAPER_SILVER * skyCutEdge * 0.65 * presence;
                addEmit += PORCELAIN * skyCutEdge * 1.35 * presence;
            } else {
                float behindDist = max(sceneT - tFar, 0.0);
                // 球内往外看远景：98.5%~100% 密闭深墨幕墙；球外透过球体看后方远景：同步呈现密闭单色穹顶剖切（不透出后方彩色塔楼）
                float chord = clamp((hit.y - max(hit.x, 0.0)) / max(outerR * 0.25, 0.4), 0.0, 1.0);
                float insideCurtain = mix(0.985, 1.0, smoothstep(0.0, outerR * 0.22, behindDist)) * camInside;
                float outsideShell = smoothstep(0.0, 0.30, chord) * (1.0 - camInside) * 0.975;
                float curtainAmt = max(insideCurtain, outsideShell) * presence * (1.0 - skyRestore);
                vec3 ghostMono = vec3(pow(max(lumaSmooth, 0.0), 2.0) * 0.014) + PORCELAIN * geomEdge * 0.025;
                vec3 wallColor = mix(ghostMono, vaultSky * 0.96, 0.93);
                // 幕墙底部贴地极细双轨水平基准线
                float wallGroundCut = exp(-behindDist * 4.5);
                wallColor += PORCELAIN * wallGroundCut * 0.42;
                vec3 safeBase = mix(baseLin, vec3(stLuma(baseLin) * 0.02), max(camInside, outsideShell) * presence * (1.0 - skyRestore));
                outRgb = mix(safeBase, wallColor, curtainAmt);
                outRgb += PAPER_SILVER * skyCutEdge * 0.55 * camInside * presence;
            }

            // 球外看球内：单色冷银建筑玻璃双层菲涅尔剖切壳 + 极锐 1.5px 瓷白外锋（绝非黑塑料球或彩色肥皂泡！）
            float tc = dot(VoidDome.xyz, rd);
            if (tc > 0.0 && camInside < 0.85) {
                float closest = length(VoidDome.xyz - rd * tc);
                float rimW = max(outerR * 0.0022, 0.020);
                float rim = exp(-abs(closest - outerR) / rimW);
                float rimInner = exp(-abs(closest - outerR * 0.988) / (rimW * 1.45)) * 0.32;
                float shellGlass = 0.0;
                if (hit.x > 0.0) {
                    vec3 frontN = normalize(rd * hit.x - VoidDome.xyz);
                    float fNdv = clamp(abs(dot(frontN, -rd)), 0.0, 1.0);
                    shellGlass = pow(1.0 - fNdv, 3.8) * 0.13 + pow(1.0 - fNdv, 10.0) * 0.28;
                }
                float glitchTick = 0.82 + 0.18 * step(0.45, stHash11(floor(gl_FragCoord.y * 0.25) + floor(StTime * 18.0)));
                float rimMask = (1.0 - camInside) * presence * (1.0 - skyRestore);
                outRgb += PAPER_SILVER * (shellGlass + rimInner) * rimMask;
                outRgb += PORCELAIN * rim * 0.62 * rimMask * glitchTick;
                addEmit += PORCELAIN * rim * 1.85 * rimMask * glitchTick;
            }
        } else {
            // ─── 域内真实场景表面：五阶建筑制图色阶 ───
            float domEdge = 1.0 - smoothstep(outerR - 0.16, outerR, distToCenter);
            float restored = 0.0;
            if (phase > 3.5 && restoreR > 0.02) {
                // 1m 方块微阶梯逐格显影（极细腻、零肥皂泡）
                float jitterR = restoreR + (blockHash - 0.5) * 0.65;
                restored = 1.0 - smoothstep(jitterR - 0.18, jitterR + 0.18, distToCenter);
            }

            // A. 编目/降维预备态（Act 1~2）：顺滑建筑石板灰黑白（草地颗粒已 8-tap 柔化）+ 1px 建筑草图网
            float toneLuma = mix(lumaSmooth, lumaRaw, 0.12);
            float contrast = clamp(smoothstep(0.08, 0.90, toneLuma), 0.0, 1.0);
            float preLin = stSrgbToLinear(vec3(contrast * 0.34 + 0.018)).r * ao;
            vec3 preMono = vec3(preLin);
            // 暗面亮白线、亮面压黑线，轮廓清晰
            vec3 preInk = mix(PAPER_SILVER * 0.68, INK_BLACK, smoothstep(0.45, 0.74, contrast));
            preMono = mix(preMono, preInk, geomEdge * 0.78);
            preMono += PAPER_SILVER * max(max(g4 * 0.18, g16 * 0.42), compass * 0.32);

            // Act 2 编目双脉动测绘波纹（沿真实地形起伏扫过）
            if (phase > 0.5 && phase < 1.5) {
                float pWave = VoidCamMod.w;
                float rPulse1 = exp(-abs(distToCenter - pWave * baseR) / 0.26);
                float rPulse2 = exp(-abs(distToCenter - fract(pWave + 0.5) * baseR) / 0.26) * 0.60;
                float pulse = max(rPulse1, rPulse2);
                preMono += PORCELAIN * pulse * (0.04 + g1 * 0.26 + g4 * 0.52 + geomEdge * 0.55);
                addEmit += PORCELAIN * pulse * (0.28 + geomEdge * 0.95);
            }

            // B. 已删档五阶蓝图态（Act 3~4 以及 Act 5 尚未重绘的区域，确保 4t 死寂→重绘零亮度跳变！）
            float voidR = VoidWave.y;
            float waveW = max(VoidWave.w, 0.16);
            float wiped = (phase > 3.5) ? 1.0 : ((voidR > 0.05)
                ? (1.0 - smoothstep(voidR - waveW * 0.25, voidR + waveW * 0.25, distToCenter + (bn.r - 0.5) * 0.18))
                : 0.0);

            vec3 blueprint;
            if (trackAActive > 0.5) {
                blueprint = vec3(stLuma(baseLin)) + PAPER_SILVER * compass * 0.45;
            } else {
                // Track B（Embeddium 主轨）：完整五阶建筑制图材质 + 哑光图纸微纹理 + 径向纵深基调
                float softShade = pow(clamp(lumaSmooth, 0.0, 1.0), 1.70) * 0.015 * ao;
                float radialLift = smoothstep(baseR * 0.18, baseR * 0.96, rDist) * 0.0085 * an.y;
                blueprint = mix(INK_BLACK, INK_DARK, softShade * 34.0) + vec3(radialLift);
                blueprint += vec3(0.0055) * (paperGrain - 0.48) * ao;
                // L1 45° 三平面 CAD 阴影排线（区分顶面/南北墙/东西墙/阴影）
                blueprint += PAPER_SILVER * (hatchWall + hatchTop) * ao;
                // L2 暗银辅线（<0.38 零 Bloom：1m 极细线/点阵、4m 主格、2m 等高线、罗盘次刻度）
                float l2 = max(
                    max(max(g1 * 0.095, dot1 * 0.22), max(g4 * 0.30, contour2 * 0.24)),
                    compassSoft * 0.56
                );
                blueprint += PAPER_SILVER * l2;
                // L3 瓷白结构主线（16m 区块界线、L 型角标、4m 十字准星、罗盘主环、真实几何轮廓）
                float l3 = max(
                    max(max(g16 * 0.72, brk16 * 0.64), max(cross4 * 0.58, compassMajor * 0.62)),
                    geomEdge * 0.88
                );
                blueprint = mix(blueprint, PORCELAIN * 0.90, clamp(l3, 0.0, 0.95));
            }

            // 贴地 [X] 抹除标记（最多 16 枚，100% 贴合地形起伏）
            float stampN = VoidFx.w;
            if (stampN > 0.5) {
                float sFillMax = 0.0;
                float sLineMax = 0.0;
                float sf;
                if (stampN > 0.5)  { sLineMax = max(sLineMax, evalStamp(pC, Stamps0[0], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 1.5)  { sLineMax = max(sLineMax, evalStamp(pC, Stamps0[1], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 2.5)  { sLineMax = max(sLineMax, evalStamp(pC, Stamps0[2], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 3.5)  { sLineMax = max(sLineMax, evalStamp(pC, Stamps0[3], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 4.5)  { sLineMax = max(sLineMax, evalStamp(pC, Stamps1[0], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 5.5)  { sLineMax = max(sLineMax, evalStamp(pC, Stamps1[1], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 6.5)  { sLineMax = max(sLineMax, evalStamp(pC, Stamps1[2], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 7.5)  { sLineMax = max(sLineMax, evalStamp(pC, Stamps1[3], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 8.5)  { sLineMax = max(sLineMax, evalStamp(pC, Stamps2[0], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 9.5)  { sLineMax = max(sLineMax, evalStamp(pC, Stamps2[1], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 10.5) { sLineMax = max(sLineMax, evalStamp(pC, Stamps2[2], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 11.5) { sLineMax = max(sLineMax, evalStamp(pC, Stamps2[3], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 12.5) { sLineMax = max(sLineMax, evalStamp(pC, Stamps3[0], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 13.5) { sLineMax = max(sLineMax, evalStamp(pC, Stamps3[1], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 14.5) { sLineMax = max(sLineMax, evalStamp(pC, Stamps3[2], sf)); sFillMax = max(sFillMax, sf); }
                if (stampN > 15.5) { sLineMax = max(sLineMax, evalStamp(pC, Stamps3[3], sf)); sFillMax = max(sFillMax, sf); }
                blueprint = mix(blueprint, vec3(0.0), sFillMax * 0.96);
                blueprint = mix(blueprint, PORCELAIN, sLineMax * 0.95);
                addEmit += PORCELAIN * sLineMax * 1.25 * domEdge * (1.0 - restored);
            }

            vec3 domColor = mix(preMono, blueprint, wiped);

            // C. 外边界常驻极细双轨剖切锋线（展开期亮锐，坍缩/死寂拍平滑隐退，绝不残留亮柱！）
            float outerDist = abs(distToCenter - outerR);
            float outerFade = (phase >= 2.5 && phase < 3.5) ? (1.0 - clamp(VoidFx.y * 1.15, 0.0, 1.0)) : 1.0;
            float outerBlade = exp(-outerDist / (phase < 0.5 ? 0.085 : 0.055)) * outerFade;
            float outerSub = exp(-abs(distToCenter - (outerR - 0.42)) / 0.038) * outerFade * 0.45;
            float outerGain = (phase < 0.5) ? 2.1 : 0.85;
            addEmit += PORCELAIN * outerBlade * outerGain * presence * (1.0 - restored);
            domColor = mix(domColor, PORCELAIN, clamp(outerBlade * 0.82 + outerSub * 0.55, 0.0, 0.95));

            // D. Act 3 扫描波前刀锋（极窄纯黑白 1-bit 反相 + 水平单色撕裂，0% RGB 彩边！）
            float frontR = VoidWave.z;
            if (phase > 1.5 && phase < 2.5 && frontR > 0.05) {
                float fDist = abs(distToCenter - frontR);
                float band = 1.0 - smoothstep(waveW * 0.08, waveW * 0.65, fDist);
                if (band > 0.001) {
                    float stripH = stHash11(floor(gl_FragCoord.y / 3.0) + floor(StTime * 26.0));
                    float stripMask = step(0.76, stripH) * band;
                    domColor = mix(domColor, vec3(tornLuma), stripMask * 0.68);
                    float invBand = 1.0 - smoothstep(0.02, waveW * 0.28, fDist);
                    domColor = mix(domColor, vec3(0.94) - domColor, invBand * 0.86);
                    float cutCore = exp(-fDist / max(waveW * 0.065, 0.024));
                    addEmit += PORCELAIN * cutCore * 3.2 * presence * domEdge;
                }
            }

            // E. Act 4 坍缩回卷锋线
            if (phase >= 2.5 && phase < 3.5 && voidR > 0.08) {
                float cDist = abs(distToCenter - voidR);
                float cCore = exp(-cDist / 0.075);
                addEmit += PORCELAIN * cCore * 2.8 * presence * domEdge;
            }

            float effMask = domEdge * presence * (1.0 - restored);
            outRgb = mix(baseLin, domColor, effMask);

            // F. Act 5 现实重绘极细苍银显影带（0 泡泡，1m 网格逐格浮现）
            if (phase > 3.5 && restoreR > 0.05) {
                float rDistB = abs(distToCenter - restoreR);
                float rCut = exp(-rDistB / 0.048) * domEdge * presence;
                float rGrid = exp(-rDistB / 0.36) * domEdge * presence * max(g1 * 0.60, max(g4, geomEdge * 0.85));
                outRgb += PAPER_SILVER * (rGrid * 0.45 + rCut * 0.72);
                addEmit += PORCELAIN * (rCut * 1.45 + rGrid * 0.65);
            }
        }
    }

    // ─── G. 真 · 物理 CRT 关机归零（高反差 OLED 绝对纯黑幕布 × 剃刀白炽水平线 × 恒星针尖）───
    float snapFlash = clamp(VoidFx.x, 0.0, 1.0);
    if ((vSquish > 0.002 || snapFlash > 0.002) && (camInside > 0.05 || VoidFx.z > 0.5)) {
        float crtScope = max(camInside, VoidFx.z * 0.75) * presence;
        float aspect = OutSize.x / max(OutSize.y, 1.0);
        float dy = abs(uv.y - crtCenter.y);
        float dx = abs(uv.x - crtCenter.x);

        if (vSquish > 0.002) {
            // 上下黑色卷帘迅速合拢为极窄亮带，幕布外彻底压入深黑（绝不泛灰雾！）
            float bandH = mix(0.54, 0.0018, pow(vSquish, 0.68));
            float lineW = mix(0.68, 0.0032, hSquish);
            float outsideBand = smoothstep(bandH * 0.78, bandH * 1.08 + 0.008, dy);
            float dimW = outsideBand * pow(vSquish, 0.65) * crtScope * 0.992;
            outRgb = mix(outRgb, vec3(0.0004), dimW);
            addEmit *= (1.0 - dimW * 0.96);

            // 带内细密 CRT 水平扫描线
            float scan = 0.78 + 0.22 * sin(gl_FragCoord.y * 3.14159);
            outRgb *= mix(1.0, scan, vSquish * (1.0 - outsideBand) * crtScope * 0.70);

            // 极窄剃刀白炽水平扫描线（sigma 始终紧绷在 1~8px，绝不溢成全屏灰雾！）
            float hMask = 1.0 - smoothstep(lineW * 0.80, lineW + 0.006, dx);
            float lineSigma = mix(0.0095, 0.0012, vSquish);
            float vCore = exp(-dy / lineSigma);
            float lineEnergy = vCore * hMask * pow(vSquish, 1.35) * (1.0 - hSquish * 0.45) * crtScope;
            addEmit += PORCELAIN * lineEnergy * 7.2;
            outRgb = mix(outRgb, PORCELAIN, clamp(lineEnergy * 0.95, 0.0, 1.0));
        }

        // 刺目恒星白核针尖（深邃纯黑底 × 横贯纯白 CRT 归零针线 × 零色散纯白变形水平星芒！）
        if (snapFlash > 0.002 && VoidFx.z > 0.5) {
            float bgCrush = clamp(snapFlash * 1.35, 0.0, 0.96) * crtScope;
            outRgb *= (1.0 - bgCrush);
            addEmit *= (1.0 - bgCrush * 0.85);

            vec2 delta = (uv - crtCenter) * vec2(aspect, 1.0);
            float distPt = length(delta);
            float starCore = exp(-distPt * 165.0) * 14.0;
            float starHalo = exp(-distPt * 34.0) * 0.55;
            float horizNeedle = exp(-dy * 640.0) * exp(-dx * 1.75) * 9.5;
            float vertNeedle = exp(-dx * 540.0 * aspect) * exp(-dy * 18.0) * 1.35;
            vec3 snapRgb = PORCELAIN * (starCore + starHalo + horizNeedle + vertNeedle) * snapFlash * crtScope;
            addEmit += snapRgb;
            outRgb += snapRgb * 0.18;
        }
    }

    // 4 tick 绝对死寂呼吸拍（t=74.6..78.0）：球内维持深沉黑曜静默与极暗骨架剪影，杜绝蓝天提前回弹
    if (phase > 2.5 && phase < 3.5 && VoidWave.y <= 0.05 && vSquish <= 0.002 && snapFlash <= 0.002 && camInside > 0.1) {
        float stillMask = camInside * presence;
        float monoL = stLuma(outRgb) * 0.075;
        outRgb = mix(outRgb, vec3(monoL), stillMask * 0.94);
        addEmit *= (1.0 - stillMask * 0.95);
    }

    // 轻微 8-bit 蓝噪声抖动防纯黑渐变色带
    outRgb += (bn.g - 0.5) * 0.0006;
    outColor = vec4(max(stSanitize(outRgb), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(prevEmit + addEmit), vec3(0.0)), vec3(14.0)), 0.0);
}
