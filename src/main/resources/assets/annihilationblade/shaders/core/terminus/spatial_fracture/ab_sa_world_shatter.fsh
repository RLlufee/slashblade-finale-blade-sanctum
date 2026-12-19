#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_sa_common.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SA 实景多效合一后处理（Stage 4 SCENE 双输出 outColor + outEmit）
// 1. 能力 B2 Track B（Embeddium / 光影优先）：爆心球域 R 内 3D Voronoi 8 板块地形刚体浮空错位 + 深渊断壁；
// 2. 非共点碎镜切屏（彻底消灭图 5 “8 条蜘蛛腿黑棍”）：6 条非共点倾斜主切线将视口切成多边形碎镜大错位；
// 3. 地面无底深渊星裂地疤（3D 视差深腔 + 边缘冷靛截交锋，贯穿终结高潮与 30s 独立余韵）。
// =================================================================================================

uniform sampler2D Sampler0;      // 当前线性场景色
uniform sampler2D Sampler1;      // 世界深度 R32F
uniform sampler2D Sampler2;      // 64×64 蓝噪声
uniform sampler2D PrevSceneEmit; // 上游 SceneEmit（可选）

uniform mat4 InvProj;
uniform mat4 InvView;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 FrameMeta;

uniform vec4 CenterRad;   // xyz = 爆心相机相对世界坐标, w = 领域半径 R
uniform vec4 GroundMeta;  // x = 地面高度相机相对 Y, y = 地形多块浮空强度 (0..1), z = 地疤可见度 (0..1), w = 地疤缝合进度 (0..1)
uniform vec4 ShatterMeta; // x = 全屏碎屏错位强度 (0..1), y = 背景黑丝绒压暗 (0..1), z = 蓝图混合 (0..1), w = 是否有上游 Emit (0/1)
uniform vec4 ShockMeta;   // x = 冲击波当前半径, y = 冲击波强度 (0..1), z = 是否有 Track A 区块切片 (0/1), w = 随机种子

in vec2 texCoord;
out vec4 outColor;
out vec4 outEmit;

vec3 reconstructWorldRel(vec2 uv, float rawDepth) {
    vec4 ndc = vec4(uv * 2.0 - 1.0, rawDepth * 2.0 - 1.0, 1.0);
    vec4 viewP = InvProj * ndc;
    vec3 vPos = viewP.xyz / max(abs(viewP.w), 1.0e-5);
    return (InvView * vec4(vPos, 0.0)).xyz;
}

void main() {
    vec2 uv = texCoord;
    float aspect = OutSize.x / max(OutSize.y, 1.0);
    vec2 screenP = (uv - 0.5) * vec2(aspect, 1.0);

    float rawDepth = textureLod(Sampler1, uv, 0.0).r;
    vec3 prevEmit = (ShatterMeta.w > 0.5) ? max(stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb), vec3(0.0)) : vec3(0.0);

    float liftAmt = clamp(GroundMeta.y, 0.0, 1.0);
    float scarAmt = clamp(GroundMeta.z, 0.0, 1.0);
    float scarHeal = clamp(GroundMeta.w, 0.0, 1.0);
    float shatterAmt = clamp(ShatterMeta.x, 0.0, 1.0);
    float darkVeil = clamp(ShatterMeta.y, 0.0, 1.0);
    float bpMix = clamp(ShatterMeta.z, 0.0, 1.0);
    float shockR = max(ShockMeta.x, 0.0);
    float shockStr = clamp(ShockMeta.y, 0.0, 1.0);
    float seed = ShockMeta.w;

    // ─── 1. 非共点多边形碎镜切屏（6 条错开屏幕中心的无限切线，绝对不聚成米字星黑棍！） ───
    vec2 sampleUv = uv;
    float cutVoidMask = 0.0;
    float cutLipGlow = 0.0;
    float polyTilt = 0.0;

    if (shatterAmt > 0.004) {
        vec2 totalSlip = vec2(0.0);
        float cellCode = 0.0;
        const float angles[6] = float[6](0.24, -0.58, 1.12, -1.34, 0.72, -0.18);
        const float offsets[6] = float[6](0.17, -0.19, 0.23, -0.15, -0.29, 0.31);
        for (int i = 0; i < 6; i++) {
            float ang = angles[i] + (seed - 0.5) * 0.45;
            vec2 nrm = vec2(cos(ang), sin(ang));
            vec2 tanDir = vec2(-nrm.y, nrm.x);
            float along = dot(screenP, tanDir);
            float jag = (stNoise2(vec2(along * 12.0 + float(i) * 5.7, seed * 19.0)) - 0.5) * 0.008;
            float distLine = dot(screenP, nrm) - offsets[i] + jag;

            float side = (distLine >= 0.0) ? 1.0 : -1.0;
            cellCode += (side > 0.0 ? 1.0 : 0.0) * pow(2.0, float(i));

            // 沿切线大幅非对称滑移
            float slipMag = (0.022 + 0.012 * float(i % 3)) * shatterAmt;
            totalSlip += tanDir * (side * slipMag);

            // 中心略宽向屏幕四角自然收窄的极夜深渊星海缝（告别等宽黑胶带）
            float edgeTaper = 1.0 - smoothstep(0.18, 0.92, abs(along));
            float gapHalf = (0.0022 + 0.0062 * edgeTaper) * shatterAmt;
            float absD = abs(distLine);
            float inGap = 1.0 - smoothstep(gapHalf * 0.55, gapHalf, absD);
            float lip = smoothstep(gapHalf * 0.5, gapHalf * 1.15, absD) * (1.0 - smoothstep(gapHalf * 1.15, gapHalf * 2.5, absD));
            cutVoidMask = max(cutVoidMask, inGap);
            cutLipGlow = max(cutLipGlow, lip * (0.65 + 0.35 * edgeTaper));
        }
        vec2 blockJitter = (abSaHash22(vec2(cellCode, seed * 7.3)) - 0.5) * 0.032 * shatterAmt;
        polyTilt = (fract(cellCode * 0.137) - 0.5) * 0.08 * shatterAmt;
        vec2 rawShift = totalSlip + blockJitter;
        float shiftLen = length(rawShift);
        if (shiftLen > 0.135) {
            rawShift *= (0.135 / shiftLen);
        }
        sampleUv = clamp(uv + rawShift, vec2(0.002), vec2(0.998));
    }

    // ─── 2. 3D 地形多块刚体浮空错位（Track B 深度重建） + 地面深渊星裂地疤 + 冲击波 ───
    vec3 col = max(stSanitize(textureLod(Sampler0, sampleUv, 0.0).rgb), vec3(0.0));
    vec3 emit = prevEmit;

    if (rawDepth < 0.99985) {
        vec3 worldRel = reconstructWorldRel(uv, rawDepth);
        vec3 fromCenter = worldRel - CenterRad.xyz;
        float dist3D = length(fromCenter);
        float radius = max(CenterRad.w, 6.0);
        float inSphere = 1.0 - smoothstep(radius * 0.72, radius * 1.05, dist3D);

        // 2a. B2 Track B：8 板块 3D Voronoi 地形刚体错位与深渊断壁（若 Track A 未接管或协同补光）
        if (liftAmt > 0.005 && inSphere > 0.005) {
            vec3 vor3 = abSaVoronoi3D(fromCenter * (2.2 / max(radius * 0.36, 3.0)) + vec3(seed * 5.0));
            float blockId = vor3.y;
            float seamDist = vor3.x;

            // 仅在 Track A 未接管（Embeddium/光影）时对图像做块级 UV 错位浮空，避免与 Track A 双重位移
            if (ShockMeta.z < 0.5) {
                vec2 blockDir = normalize(abSaHash22(vec2(blockId * 31.7, seed)) - 0.5 + vec2(1.0e-4));
                float blockSlide = (0.012 + 0.022 * blockId) * liftAmt * inSphere;
                vec2 bUv = clamp(sampleUv + vec2(blockDir.x * blockSlide, -blockSlide * 0.85), vec2(0.002), vec2(0.998));
                float bDepth = textureLod(Sampler1, bUv, 0.0).r;
                if (bDepth < 0.9998) {
                    col = mix(col, max(stSanitize(textureLod(Sampler0, bUv, 0.0).rgb), vec3(0.0)), inSphere * liftAmt * 0.88);
                }
            }
            // 板块间手术刀级深渊裂缝与极细冰青截交棱（杜绝宽糊网纹！）
            float abyssSeam = (1.0 - smoothstep(0.006, 0.022, seamDist)) * inSphere * liftAmt;
            float seamRim = smoothstep(0.010, 0.024, seamDist) * (1.0 - smoothstep(0.024, 0.044, seamDist)) * inSphere * liftAmt;
            vec3 viewDir = normalize(worldRel + vec3(1.0e-5));
            col = mix(col, abSaDeepStarfield(viewDir, StTime) * 0.72, abyssSeam * 0.95);
            emit += mix(AB_SA_CYAN, AB_SA_SILVER, blockId * 0.45) * (seamRim * 2.15);
        }

        // 2b. 地面全域无底深渊星裂地疤 + 绵延至整个 64m 域界的放射大裂谷与碎地脉络（与碎裂天穹 1:1 尺幅匹配！）
        if (scarAmt > 0.005) {
            float dyGround = abs(worldRel.y - GroundMeta.x);
            float onGround = 1.0 - smoothstep(1.8, 7.5, dyGround);
            vec2 xz = fromCenter.xz;
            float rXZ = length(xz);
            float domainSpan = radius * (1.0 - scarHeal * 0.88);
            if (onGround > 0.005 && rXZ < domainSpan * 1.08) {
                float ang = atan(xz.y, xz.x);
                // 中心深渊碎裂天坑（多谐波断裂锯齿 + Voronoi 刚体崩裂边缘，杜绝规则花瓣感！）
                vec4 groundVor = abSaVoronoiShards(xz * 0.115 + vec2(seed * 7.1, -seed * 5.3), 0.88);
                float jagged = sin(ang * 3.0 + seed * 6.28) * 0.16
                             + sin(ang * 7.0 - seed * 11.3) * 0.13
                             + sin(ang * 13.0 + seed * 4.7) * 0.08
                             + (groundVor.y - 0.5) * 0.34
                             + (stFbm2(xz * 0.16 + vec2(seed * 3.1)) - 0.5) * 0.38;
                float mouthR = min(domainSpan * 0.28, 17.0) * (0.58 + jagged);
                float inPit = (1.0 - smoothstep(mouthR * 0.88, mouthR * 1.02, rXZ)) * onGround * scarAmt;

                // 9 道蜿蜒绵延直抵 64m 域界外缘的巨型深渊地裂主干脉（近中心宽裂深渊，外缘自然收细）
                float radialFrac = clamp(rXZ / max(domainSpan, 1.0), 0.0, 1.0);
                float faultNoise = stFbm2(xz * 0.075 + vec2(seed * 4.3, -seed * 2.9));
                float rayWave = abs(sin(ang * 4.5 + faultNoise * 2.9 + seed * 9.0));
                float faultWidth = mix(0.068, 0.013, radialFrac);
                float fissure = (1.0 - smoothstep(0.0, faultWidth, rayWave))
                              * smoothstep(1.04, 0.72, radialFrac) * smoothstep(mouthR * 0.65, mouthR * 1.05, rXZ)
                              * onGround * scarAmt;
                float fissureLip = (1.0 - smoothstep(faultWidth * 0.5, faultWidth * 1.9, rayWave))
                                 * smoothstep(1.02, 0.60, radialFrac) * smoothstep(mouthR * 0.75, mouthR * 1.05, rXZ)
                                 * onGround * scarAmt;

                // 覆盖整个 64m 域界的碎地多边形 Voronoi 冰青细裂网（向域界外缘渐隐，清楚标定全域打击边界！）
                float gCrack = (1.0 - smoothstep(0.004, 0.022, groundVor.x))
                             * smoothstep(1.02, 0.18, radialFrac)
                             * smoothstep(mouthR * 0.85, mouthR * 1.25, rXZ) * onGround * scarAmt;
                float outerRingEdge = exp(-pow((radialFrac - 0.96) * 28.0, 2.0)) * onGround * scarAmt * 0.52;

                vec3 viewDir = normalize(worldRel + vec3(1.0e-5));
                // 深渊地疤内部 3D 视差星海 + 深坑底部碎镜折棱，使中央天坑具备深不见底的空间层次
                vec3 pitAbyss = abSaDeepStarfield(normalize(viewDir + vec3(0.0, -0.45, 0.0)), StTime);
                float pitFacet = (1.0 - smoothstep(0.006, 0.032, groundVor.x)) * inPit * 0.65;
                float pitLip = smoothstep(mouthR * 0.85, mouthR * 0.99, rXZ) * (1.0 - smoothstep(mouthR * 0.99, mouthR * 1.12, rXZ)) * onGround * scarAmt;
                float healFront = exp(-pow((radialFrac - 0.94) * 18.0, 2.0)) * smoothstep(0.03, 0.18, scarHeal) * (1.0 - scarHeal) * onGround * scarAmt;

                float combinedAbyss = clamp(inPit + fissure * 0.92 + gCrack * 0.48, 0.0, 1.0);
                col = mix(col, pitAbyss * 0.82 + AB_SA_CYAN * (pitFacet * 0.28), combinedAbyss * 0.95);
                emit += mix(AB_SA_CYAN, AB_SA_INDIGO, 0.28) * (pitLip * 2.55 + pitFacet * 1.35 + fissureLip * 1.85 + gCrack * 1.45 + outerRingEdge * 1.55)
                      + AB_SA_STAR_WHITE * (pitLip * 0.85 + healFront * 3.0);
            }
        }

        // 2c. 实景超新星扩散冲击波贴地/立体环
        if (shockStr > 0.005 && shockR > 0.5) {
            float waveW = max(1.4, radius * 0.09);
            float waveMask = exp(-pow((dist3D - shockR) / waveW, 2.0)) * shockStr;
            emit += mix(AB_SA_CYAN, AB_SA_SILVER, 0.45) * (waveMask * 3.2);
            col *= (1.0 - waveMask * 0.28);
        }
    }

    // ─── 3. 保高光黑丝绒压暗（压住亮绿草地，衬托深渊切缝与刀弧） ───
    if (darkVeil > 0.005) {
        float luma = stLuma(col);
        float keepHi = smoothstep(0.55, 1.45, luma);
        vec3 darkTint = mix(col * vec3(0.24, 0.30, 0.48), col, keepHi * 0.55);
        col = mix(col, darkTint, darkVeil * 0.72);
    }

    // ─── 4. 覆盖非共点碎镜切缝（极夜星海深缝 + 高饱和冰青/靛紫双唇） ───
    if (cutVoidMask > 0.002 || cutLipGlow > 0.002) {
        vec3 slitDir = normalize(vec3(screenP.x * 0.7 + polyTilt, screenP.y * 0.7, -1.0));
        vec3 slitVoid = abSaDeepStarfield(slitDir, StTime) * 0.78;
        col = mix(col, slitVoid, clamp(cutVoidMask * 0.96, 0.0, 1.0));
        vec3 lipTint = mix(AB_SA_CYAN, AB_SA_INDIGO, 0.35);
        emit += lipTint * (cutLipGlow * 2.85 * shatterAmt);
    }

    // 蓝图联动覆写（0% 杂色）
    if (bpMix > 0.005) {
        float l = stLuma(col);
        vec3 bpCol = mix(AB_SA_BP_INK, AB_SA_BP_PAPER, smoothstep(0.08, 0.85, l));
        col = mix(col, bpCol, bpMix * 0.75);
        float el = stLuma(emit);
        emit = mix(emit, AB_SA_BP_PAPER * el, bpMix);
    }

    outColor = vec4(max(stSanitize(col), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(9.5)), 0.0);
}
