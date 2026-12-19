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
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SE 5「幻影审判·千刃星流」Stage 4 双输出锯齿晶裂全屏切缝与多边形分区错位
// 全面超越旧版 fx_slice_scene.fsh（告别笔直等宽黑胶管 + 模糊灰青外晕）：
//   1. 最多 10 条（4 条横贯全屏主裂 + 6 条目标锚定放射微裂）带确定性折角锯齿的晶裂切线；
//   2. 每条无限切线翻转分区哈希位，让同一块被切碎的屏幕多边形共享独立微缩放与深度差滑移；
//   3. 极窄极锐极夜深渊星海暗隙 + 手术刀级 1.5px 冰青/铂银双唇（交叉点硬钳位零白管）；
//   4. 54~56t 抽气与 0~7.5t 悬停期保高光极冷黑丝绒压暗；蓝图态 100% 纯黑瓷白 CAD 裂网。
// =================================================================================================
uniform sampler2D Sampler0;      // 线性 HDR 场景图
uniform sampler2D Sampler1;      // R32F 硬件深度
uniform sampler2D Sampler2;      // 黑体 LUT
uniform sampler2D Sampler3;      // 蓝噪声
uniform sampler3D Noise3D;       // GL_TEXTURE12
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13

uniform mat4 InvProj;
uniform mat4 InvView;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ShatterMeta;  // x=cutCount(0..10), y=gapStrength(0..1), z=edgeGlow(0..2), w=cellZoomAmp(0..1)
uniform vec4 ShatterMood;  // x=veilDim(0..1), y=caBurst(0..1), z=blueprintMix(0..1), w=magPulse(0..1)

// 每个 mat4 打包两条切线：col0/2 = (ax, ay, bx, by) UV，col1/3 = (slipAmt, halfWidth, infinite01, seed)
uniform mat4 CutsA;
uniform mat4 CutsB;
uniform mat4 CutsC;
uniform mat4 CutsD;
uniform mat4 CutsE;

in vec2 texCoord;

vec3 reconstructRay(vec2 uv) {
    vec4 viewP = InvProj * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    vec3 viewDir = normalize(viewP.xyz / max(abs(viewP.w), 1.0e-5));
    return normalize((InvView * vec4(viewDir, 0.0)).xyz);
}

// 确定性晶裂微折角（长直锋锐晶段 + 极稀疏 1~2 处锐利转折，绝不成蜿蜒波浪蚯蚓线！）
float crystalJitter(float alongDist, float seed) {
    float p1 = alongDist * 1.65 + seed * 13.7;
    float p2 = alongDist * 4.30 + seed * 29.3;
    float tri1 = abs(fract(p1) * 2.0 - 1.0) - 0.5;
    float tri2 = abs(fract(p2) * 2.0 - 1.0) - 0.5;
    return tri1 * 0.0024 + tri2 * 0.00055;
}

void evalCrystalCut(
    vec4 seg, vec4 prm, vec2 p, float aspect, float depthFactor, int bitIdx,
    inout vec2 offsetAccum, inout float seamAccum, inout float gapAccum, inout float cellCode
) {
    vec2 a = vec2(seg.x * aspect, seg.y);
    vec2 b = vec2(seg.z * aspect, seg.w);
    vec2 ab = b - a;
    float len = length(ab);
    if (len < 1.0e-4) {
        return;
    }
    vec2 dir = ab / len;
    vec2 n = vec2(-dir.y, dir.x);
    vec2 q = p - a;
    float tCoord = dot(q, dir);
    float tNorm = tCoord / len;
    float jitter = crystalJitter(tCoord, prm.w);
    float d = dot(q, n) + jitter;
    float absD = abs(d);

    float infMode = stSaturate(prm.z);
    float finiteAlong = smoothstep(-0.18, 0.02, tNorm) * (1.0 - smoothstep(0.98, 1.18, tNorm));
    float along = mix(finiteAlong, 1.0, infMode);
    float band = mix(exp(-absD / 0.052), 1.0, infMode);
    float side = (d >= 0.0) ? 1.0 : -1.0;

    if (infMode > 0.5 && d >= 0.0) {
        cellCode += exp2(float(bitIdx));
    }

    // 深度差视差：近景草地与远景天空错位量略有区分，告别平面 2D 贴纸感
    float parallax = mix(0.76, 1.18, depthFactor);
    vec2 o = dir * (side * prm.x * along * band * parallax);
    offsetAccum += vec2(o.x / max(aspect, 0.5), o.y);

    // 中心裂口略宽（~12px）、向屏幕四角自然收窄为剃刀锋（告别等宽黑胶带感！）× 1.2px 高饱和冰青双唇
    float razorW = clamp(prm.y * 0.44, 0.00042, 0.00082);
    float centerTaper = 0.52 + 0.68 * exp(-abs(tNorm - 0.5) * 1.15);
    float gapHalf = min(abs(prm.x) * 0.24, 0.0088) * (0.45 + 0.55 * infMode) * centerTaper;
    float flicker = 0.92 + 0.08 * sin(StTime * 49.0 + tCoord * 33.0 + prm.w * 11.0);

    if (gapHalf > 0.0005) {
        float gMask = along * (1.0 - smoothstep(gapHalf * 0.55, gapHalf, absD));
        gapAccum = max(gapAccum, gMask);
        float lipDist = abs(absD - gapHalf * 0.96);
        float lipCore = exp(-lipDist / razorW);
        float lipAura = exp(-lipDist / (razorW * 1.65)) * 0.09;
        seamAccum += (lipCore + lipAura) * along * flicker * (0.72 + 0.28 * infMode);
    } else {
        float lineCore = exp(-absD / razorW);
        seamAccum += lineCore * along * flicker * 0.88;
    }
}

void main() {
    vec2 uv = clamp(texCoord, vec2(0.0005), vec2(0.9995));
    vec2 safeSize = max(OutSize, vec2(1.0));
    float aspect = safeSize.x / safeSize.y;

    vec3 baseScene = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
    vec3 prevEmit = max(stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb), vec3(0.0));
    float rawDepth = textureLod(Sampler1, uv, 0.0).r;
    float sceneT = (rawDepth < 0.9999) ? stSceneDistance(rawDepth, uv, InvProj) : 120.0;
    float depthFactor = clamp(1.0 - sceneT / 42.0, 0.0, 1.0);

    int count = clamp(int(ShatterMeta.x + 0.5), 0, 10);
    float gapStrength = clamp(ShatterMeta.y, 0.0, 1.0);
    float edgeGlow = max(ShatterMeta.z, 0.0);
    float cellZoomAmp = clamp(ShatterMeta.w, 0.0, 1.0);
    float veilDim = clamp(ShatterMood.x, 0.0, 1.0);
    float caBurst = clamp(ShatterMood.y, 0.0, 1.0);
    float bpMix = clamp(ShatterMood.z, 0.0, 1.0);
    float magPulse = clamp(ShatterMood.w, 0.0, 1.0);

    vec2 p = vec2(uv.x * aspect, uv.y);
    vec2 offset = vec2(0.0);
    float seam = 0.0;
    float gap = 0.0;
    float cellCode = 0.0;

    if (count > 0) evalCrystalCut(CutsA[0], CutsA[1], p, aspect, depthFactor, 0, offset, seam, gap, cellCode);
    if (count > 1) evalCrystalCut(CutsA[2], CutsA[3], p, aspect, depthFactor, 1, offset, seam, gap, cellCode);
    if (count > 2) evalCrystalCut(CutsB[0], CutsB[1], p, aspect, depthFactor, 2, offset, seam, gap, cellCode);
    if (count > 3) evalCrystalCut(CutsB[2], CutsB[3], p, aspect, depthFactor, 3, offset, seam, gap, cellCode);
    if (count > 4) evalCrystalCut(CutsC[0], CutsC[1], p, aspect, depthFactor, 4, offset, seam, gap, cellCode);
    if (count > 5) evalCrystalCut(CutsC[2], CutsC[3], p, aspect, depthFactor, 5, offset, seam, gap, cellCode);
    if (count > 6) evalCrystalCut(CutsD[0], CutsD[1], p, aspect, depthFactor, 6, offset, seam, gap, cellCode);
    if (count > 7) evalCrystalCut(CutsD[2], CutsD[3], p, aspect, depthFactor, 7, offset, seam, gap, cellCode);
    if (count > 8) evalCrystalCut(CutsE[0], CutsE[1], p, aspect, depthFactor, 8, offset, seam, gap, cellCode);
    if (count > 9) evalCrystalCut(CutsE[2], CutsE[3], p, aspect, depthFactor, 9, offset, seam, gap, cellCode);

    // 同一多边形碎块内共享明显独立缩放 + 微偏置（真正像碎裂的镜面拼图错位！）
    if (cellZoomAmp > 0.002 && count > 0) {
        float ch = fract(sin(cellCode * 12.9898 + 78.233) * 43758.5453);
        float ch2 = fract(sin(cellCode * 41.1234 + 19.731) * 29431.8173);
        float cScale = 1.0 + (ch - 0.5) * 0.095 * cellZoomAmp;
        vec2 cShift = ((uv - 0.5) / cScale - (uv - 0.5)) + (vec2(ch, ch2) - 0.5) * (0.028 * cellZoomAmp);
        offset += cShift;
    }

    // 多线叠加软限幅，允许剧烈可见的碎裂错位（0.135）同时防拉出黑边
    float offLen = length(offset);
    if (offLen > 1.0e-5) {
        offset *= (0.135 * tanh(offLen / 0.135)) / offLen;
    }

    vec3 finalRgb = baseScene;
    if (offLen > 1.0e-4 || caBurst > 0.003) {
        vec2 radialCa = (uv - 0.5) * (0.0056 * caBurst);
        vec2 chromaVec = offset * 0.095 + radialCa;
        vec2 uvR = clamp(uv + offset + chromaVec, vec2(0.002), vec2(0.998));
        vec2 uvG = clamp(uv + offset, vec2(0.002), vec2(0.998));
        vec2 uvB = clamp(uv + offset - chromaVec, vec2(0.002), vec2(0.998));
        finalRgb = max(stSanitize(vec3(
            textureLod(Sampler0, uvR, 0.0).r,
            textureLod(Sampler0, uvG, 0.0).g,
            textureLod(Sampler0, uvB, 0.0).b
        )), vec3(0.0));
    }

    // 极冷保高光黑丝绒压暗（修复旧版 veilDim 平方退化：单发直接压暗白昼草地 62%~72%，让斩痕与碎晶炸裂跳出！）
    if (veilDim > 0.004) {
        float luma = stLuma(finalRgb);
        float protect = smoothstep(0.95, 2.4, luma);
        float rad = length((uv - 0.5) * vec2(aspect, 1.0));
        float vig = 0.86 + 0.24 * smoothstep(0.22, 0.95, rad);
        float dimW = clamp(veilDim * vig, 0.0, 1.0) * (1.0 - protect);
        vec3 nocturnal = mix(finalRgb * vec3(0.45, 0.62, 1.08), vec3(luma) * vec3(0.18, 0.34, 0.78), 0.74 * dimW);
        finalRgb = mix(finalRgb, nocturnal * (1.0 - 0.66 * dimW), dimW);
    }

    vec3 cAbyss = abPhaseAbyss(magPulse);
    vec3 cCyan = abPhaseCyan(magPulse);
    vec3 cIndigo = abPhaseElectricIndigo(magPulse);
    vec3 cMag = abPhaseMagenta(magPulse);
    vec3 cWhite = abPhaseIceWhite(magPulse);

    // 极窄极夜深渊星海暗隙
    float gapW = stSaturate(gap * gapStrength);
    if (gapW > 0.01) {
        vec3 rayDir = reconstructRay(uv);
        vec3 abyss = abEvalAbyssRiftParallax(rayDir, (uv - 0.5) * 2.4, 2.71, magPulse, StTime * 1.1, Noise3D, 1.0);
        finalRgb = mix(finalRgb, mix(cAbyss * 0.28, abyss * 1.15, 0.88), gapW);
    }

    // 手术刀级双唇锋芒（严控能量，保留宽黑深渊裂缝主体 × 高饱和 1.5px 电冰青/靛紫双唇，绝不成粗白激光棒！）
    vec3 addEmit = vec3(0.0);
    if (seam > 0.004 && edgeGlow > 0.004) {
        float sc = min(seam * edgeGlow, 1.85);
        vec3 edgeCol = mix(cCyan, cWhite, clamp((sc - 0.95) * 0.32, 0.0, 0.42));
        finalRgb += edgeCol * (sc * 0.48);
        addEmit += mix(cIndigo, cCyan, 0.72) * (sc * 0.58);
        addEmit += edgeCol * (sc * 0.38);
        addEmit += cMag * (sc * (0.14 + 0.42 * magPulse));
    }

    // 虚无权域蓝图球壳：100% 纯黑瓷白 CAD 裂网（0% 杂色）
    if (bpMix > 0.004) {
        float mono = stLuma(finalRgb);
        float lineSig = stSaturate(seam * edgeGlow * 0.72 + stLuma(addEmit) * 0.55);
        vec3 bpSolid = vec3(mono * 0.965, mono * 0.982, mono);
        vec3 bpCrack = abConvertToBlueprintCad(lineSig, gapW * 0.12, 0.0);
        finalRgb = mix(finalRgb, mix(bpSolid, bpCrack, stSaturate(gapW + lineSig * 0.65)), bpMix);
        float me = min(stLuma(addEmit) * 0.85, 1.85);
        addEmit = mix(addEmit, vec3(me * 0.965, me * 0.982, me), bpMix);
    }

    outColor = vec4(max(stSanitize(finalRgb), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(prevEmit + addEmit), vec3(0.0)), vec3(8.0)), 1.0);
}
