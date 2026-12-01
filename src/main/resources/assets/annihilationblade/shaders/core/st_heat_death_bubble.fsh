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
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_hud.glsl>

// =================================================================================================
// SE 1「熵增蚀解」满层「热寂归零」双输出 SCENE Pass（Step 4.2 · 单次合批最多 6 个并发热寂泡）
//   - Attachment 0 (outColor): 3.5 格热寂泡内绝对零度抽色冰蓝改写 + 泡壁三重遮挡薄膜折射色散 +
//                              3×3 最小深度梯度体素轴吸附地面/墙面/台阶单 Pass 寒霜压暗与星芒焦散；
//   - Attachment 1 (outEmit) : 泡壁冷虹高光、世界锁 stHashU32 冰晶微闪、地面辐射霜裂锐脉与爆发冲击波，
//                              精准汇入 6 级 HDR Bloom 与变形星芒，严守四阶线性 HDR 纪律。
// =================================================================================================
uniform sampler2D Sampler0;      // 线性 HDR 当前场景
uniform sampler2D Sampler1;      // R32F 纯净不透明场景深度
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 3D 体积噪声
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 上一场景 Pass 自发光累积
uniform sampler2D ReliefMetaTex; // GL_TEXTURE14: 3D 浮雕法阵 ReliefMeta

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 CameraFrac;   // xyz=相机 64m 周期小数坐标, w=frameCounter
uniform vec4 BladePhase;   // x=phase(0..1), y=relicPulse, z=0, w=0
uniform vec4 BubbleMeta;   // x=bubbleCount(0..6), y=qualityTier(0..3), z=0, w=0
uniform vec4 ReliefParams; // xy=reliefUvMax, z=hasRelief(>0.5), w=0

// Java 端通过 GL20.glUniform4fv 批量上传（绕过 Mojang ShaderInstance JSON 限制）
uniform vec4 BubblePosRad[6]; // xyz=泡心相对相机坐标, w=当前半径 R(m)
uniform vec4 BubbleTiming[6]; // x=ageNorm(0..1), y=burstFlash(t=6t 峰值), z=envAlpha(0..1), w=seed01
uniform vec4 BubbleScreen[6]; // xy=泡心屏幕 UV, z=屏距早退半径(UV), w=cameraInsideFlag(>0.5)

in vec2 texCoord;

// CPU/GPU 同源 32 位整型哈希世界空间微粒冰晶闪烁：死死锚定在真实世界体素上，转视角零滑动
float stHeatDeathVoxelSparkle(vec3 worldPosAbs, vec3 rayDir, float densityScale, float timePhase) {
    ivec3 cell = ivec3(floor(worldPosAbs * densityScale));
    uint hx = uint(cell.x) * 73856093u ^ uint(cell.y) * 19349663u ^ uint(cell.z) * 83492791u;
    float r0 = stHashU32Float(hx);
    float r1 = stHashU32Float(hx ^ 0x9E3779B9u);
    float r2 = stHashU32Float(hx ^ 0x85EBCA6Bu);
    float mask = smoothstep(0.962, 0.999, r0);
    if (mask <= 0.001) {
        return 0.0;
    }
    vec3 microN = normalize(vec3(r0 - 0.5, r1 - 0.5, r2 - 0.5) + vec3(0.001));
    float viewGlint = stSafePow(abs(dot(microN, rayDir)), 9.0);
    float breathe = 0.62 + 0.38 * sin(timePhase * 5.2 + r1 * ST_TAU);
    return mask * (0.28 + 1.45 * viewGlint) * breathe;
}

// 径向 6/8 瓣热寂星芒霜裂纹（贴合平地/墙面/台阶局部二维坐标）
vec2 stRadialFrostStarPattern(vec2 p, float radius, float burstWave, float seed, float footprint) {
    float r = length(p);
    float rNorm = r / max(radius, 0.1);
    float ang = stSafeAtan(p.y, p.x) + seed * ST_TAU;

    // 6 主脉 + 12 细支脉沿径向劈裂蔓延
    float sector6 = abs(fract(ang * (6.0 / ST_TAU) + 0.5) - 0.5) * (ST_TAU / 6.0);
    float sector12 = abs(fract(ang * (12.0 / ST_TAU) + 0.25) - 0.5) * (ST_TAU / 12.0);
    float jitter = (stNoise2(vec2(r * 2.1, ang * 2.5) + seed * 11.3) - 0.5) * 0.16;

    float arcDist6 = abs(sector6 * r + jitter * 0.22 * r);
    float arcDist12 = abs(sector12 * r - jitter * 0.14 * r);
    float mainVein = stAaStrokeFp(arcDist6, mix(0.055, 0.016, stSaturate(rNorm)), footprint)
        * smoothstep(0.06, 0.20, rNorm) * (1.0 - smoothstep(0.68, 1.08, rNorm));
    float subVein = stAaStrokeFp(arcDist12, 0.014, footprint)
        * smoothstep(0.18, 0.35, rNorm) * (1.0 - smoothstep(0.55, 0.96, rNorm));

    // 六边形霜晶度规网 + 爆发寒潮冲击波环
    vec4 hex = stHexGrid(p * 1.45 + vec2(seed * 7.1, -seed * 4.3));
    float hexStroke = stAaStrokeFp(hex.z, 0.030, footprint * 1.35) * (1.0 - smoothstep(0.45, 1.05, rNorm));

    float shockR = mix(0.14, 1.06, stSaturate(burstWave));
    float shockBand = exp(-pow((rNorm - shockR) / 0.085, 2.0)) * (1.0 - smoothstep(0.75, 1.0, burstWave));

    float frostShadow = stSaturate((1.0 - smoothstep(0.15, 1.05, rNorm)) * 0.72 + hexStroke * 0.35 + mainVein * 0.40);
    float causticEmit = mainVein * 0.95 + subVein * 0.45 + hexStroke * 0.38 + shockBand * (1.15 + 0.65 * mainVein);
    return vec2(frostShadow, causticEmit);
}

void main() {
    vec2 uv = texCoord;
    // ── 一致控制流最顶部求取视线与基色，零动态分支导数 UB ──
    vec3 rd = stViewRay(uv, InvProj, InvView);
    vec3 origCol = max(stSanitize(texture(Sampler0, uv).rgb), vec3(0.0));
    vec3 prevEmit = max(stSanitize(texture(PrevSceneEmit, uv).rgb), vec3(0.0));

    int count = clamp(int(BubbleMeta.x + 0.5), 0, 6);
    if (count <= 0) {
        outColor = vec4(origCol, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    float aspect = OutSize.x / max(OutSize.y, 1.0);
    bool anyScreenHit = false;
    for (int i = 0; i < 6; i++) {
        if (i >= count) {
            break;
        }
        if (BubbleTiming[i].z <= 0.002 || BubblePosRad[i].w <= 0.05) {
            continue;
        }
        if (BubbleScreen[i].w > 0.5) {
            anyScreenHit = true;
            break;
        }
        vec2 duv = (uv - BubbleScreen[i].xy) * vec2(aspect, 1.0);
        float maxScreenR = BubbleScreen[i].z;
        if (dot(duv, duv) <= maxScreenR * maxScreenR) {
            anyScreenHit = true;
            break;
        }
    }
    if (!anyScreenHit) {
        outColor = vec4(origCol, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    float rawDepth = texture(Sampler1, uv).r;
    float rawSceneT = stSceneDistance(rawDepth, uv, InvProj);
    bool hasRelief = ReliefParams.z > 0.5;
    float phase = stSaturate(BladePhase.x);

    vec3 phAbyss  = stPhaseAbyss(phase);
    vec3 phCyan   = stPhaseNebulaCyan(phase);
    vec3 phViolet = stPhaseNebulaViolet(phase);
    vec3 phWhite  = stPhaseStarWhite(phase);
    vec3 iceDeep  = mix(vec3(0.012, 0.042, 0.145), phAbyss * 2.4 + vec3(0.008, 0.025, 0.10), 0.45);
    vec3 iceCyan  = mix(vec3(0.08, 0.86, 1.00), phCyan, 0.45);
    vec3 iceEdge  = mix(iceCyan, phViolet, 0.25 + 0.30 * phase);

    // ── 阶段 A：泡壁物理薄膜折射 + 三重遮挡保护（RGB 微色散） ──
    vec2 totalRefrOffset = vec2(0.0);
    float totalDispersion = 0.0;
    float minRefrEntryT = 1.0e6;
    float shellEmitAccum = 0.0;
    vec3 shellIridAccum = vec3(0.0);
    float bubbleChordWeight = 0.0;
    float insideFrostRim = 0.0;
    float peakBurstLocal = 0.0;
    float anySurfaceNear = 0.0;

    for (int i = 0; i < 6; i++) {
        if (i >= count) {
            break;
        }
        vec3 cRel = BubblePosRad[i].xyz;
        float R = BubblePosRad[i].w;
        float ageNorm = stSaturate(BubbleTiming[i].x);
        float burstFlash = stSaturate(BubbleTiming[i].y);
        float env = stSaturate(BubbleTiming[i].z);
        float seed = BubbleTiming[i].w;
        if (env <= 0.002 || R <= 0.05) {
            continue;
        }

        // 射线与 3.5 格热寂泡球面解析求交
        vec2 hit = stIntersectSphere(vec3(0.0), rd, cRel, R);
        bool camInside = dot(cRel, cRel) < (R * R);

        if (hit.y > 0.0) {
            float tEnter = max(hit.x, 0.0);
            float tExit = min(hit.y, rawSceneT);
            float chord = max(0.0, tExit - tEnter);
            if (chord > 0.001) {
                float chordNorm = stSaturate(chord / (R * 1.45));
                bubbleChordWeight = max(bubbleChordWeight, chordNorm * env);
                peakBurstLocal = max(peakBurstLocal, burstFlash * chordNorm * env);
            }

            if (!camInside && hit.x > 0.05 && hit.x < rawSceneT) {
                vec3 pFront = rd * hit.x;
                vec3 nFront = normalize(pFront - cRel);
                float ndv = stSaturate(dot(nFront, -rd));
                float rim = stSafePow(1.0 - ndv, 2.35);
                float shellBand = smoothstep(0.05, 0.92, rim);

                // 球壁表面微冰晶涟漪法线扰动（3D 噪声零接缝）
                vec3 n3 = texture(Noise3D, (pFront - cRel) * 0.42 + vec3(seed * 3.1, StTime * 0.09, -seed * 1.9)).rgb;
                vec3 pertN = normalize(nFront + (n3 - 0.5) * 0.24);
                vec4 projN = ViewProj * vec4(pertN, 0.0);
                vec2 dirPx = projN.xy - (uv * 2.0 - 1.0) * projN.w;
                float dirLen = length(dirPx);
                vec2 screenDir = (dirLen > 1.0e-4) ? (dirPx / dirLen) : vec2(0.0);

                float refrAmp = (0.011 + 0.014 * burstFlash) * (0.28 + 0.72 * shellBand) * env;
                totalRefrOffset += screenDir * refrAmp;
                totalDispersion = max(totalDispersion, refrAmp * 0.42);
                minRefrEntryT = min(minRefrEntryT, hit.x);

                vec3 irid = stThinFilmIridescence6Band(ndv, 330.0 + 160.0 * n3.r + 120.0 * ageNorm, 1.36);
                float crackNoise = stSafePow(1.0 - abs(n3.g * 2.0 - 1.0), 4.2);
                shellIridAccum += irid * ((rim * 0.72 + crackNoise * 0.35 * rim) * env * (1.0 + 0.95 * burstFlash));
                shellEmitAccum += (stSafePow(rim, 3.6) * (0.85 + 1.35 * burstFlash) + crackNoise * rim * 0.65) * env;
            } else if (camInside && hit.y > 0.08 && hit.y < rawSceneT) {
                // 相机步入热寂泡内部：严格降透保视野，仅在远端内壁显露柔美寒霜极光边
                vec3 pBack = rd * hit.y;
                vec3 nBack = normalize(cRel - pBack);
                float ndvIn = stSaturate(dot(nBack, -rd));
                float innerRim = stSafePow(1.0 - ndvIn, 3.2) * env;
                insideFrostRim = max(insideFrostRim, innerRim * 0.45);
                shellIridAccum += stThinFilmIridescence6Band(ndvIn, 380.0, 1.34) * (innerRim * 0.22);
            }
        }

        // 粗判非天空表面是否落入 1.35×R 寒霜焦散覆盖域
        if (rawDepth < 0.9999) {
            vec3 rawWp = stReconstructWorldRel(rawDepth, uv, InvProj, InvView);
            vec3 dSurf = rawWp - cRel;
            float maxSurfR = R * 1.35;
            if (dot(dSurf, dSurf) < maxSurfR * maxSurfR) {
                anySurfaceNear = 1.0;
            }
        }
    }

    // ── 阶段 B：执行三重遮挡保护折射采样（SceneDepth + ReliefMeta 防前景鬼影） ──
    vec3 worldCol = origCol;
    vec2 sampleUv = uv;
    float refDepth = rawDepth;
    float refSceneT = rawSceneT;
    if (dot(totalRefrOffset, totalRefrOffset) > 1.0e-8 && minRefrEntryT < 5.0e5) {
        vec2 uvG = stSafeRefractUvRelief(uv, totalRefrOffset, minRefrEntryT, Sampler1, ReliefMetaTex, ReliefParams.xy, hasRelief, InvProj);
        vec2 uvR = stSafeRefractUvRelief(uv, totalRefrOffset * 1.24, minRefrEntryT, Sampler1, ReliefMetaTex, ReliefParams.xy, hasRelief, InvProj);
        vec2 uvB = stSafeRefractUvRelief(uv, totalRefrOffset * 0.76, minRefrEntryT, Sampler1, ReliefMetaTex, ReliefParams.xy, hasRelief, InvProj);
        float cR = max(stSanitize(texture(Sampler0, uvR).rgb).r, 0.0);
        float cG = max(stSanitize(texture(Sampler0, uvG).rgb).g, 0.0);
        float cB = max(stSanitize(texture(Sampler0, uvB).rgb).b, 0.0);
        worldCol = vec3(cR, cG, cB);
        sampleUv = uvG;
        refDepth = texture(Sampler1, sampleUv).r;
        refSceneT = stSceneDistance(refDepth, sampleUv, InvProj);
    }

    // ── 阶段 C：泡内绝对零度空间抽色 + 极夜深靛寒雾（严守 Tier 0~1 不发灰） ──
    vec3 emitCol = vec3(0.0);
    if (bubbleChordWeight > 0.002) {
        float luma = stLuma(worldCol);
        // 抽色至 14% 饱和度并染绝对零度深靛冰蓝（压暗暖色光，突出冷冽冰晶反差）
        vec3 frozenCol = mix(vec3(luma), worldCol, 0.14) * vec3(0.46, 0.72, 1.12);
        frozenCol = mix(frozenCol, iceDeep + iceCyan * (luma * 0.34), 0.32);
        float desatAmt = stSaturate(bubbleChordWeight * 0.88);
        worldCol = mix(worldCol, frozenCol, desatAmt);
        // 轻微极夜寒雾（绝不把泡内洗成白雾，保持通透深邃）
        worldCol = mix(worldCol, iceDeep * 1.35 + iceEdge * 0.035, bubbleChordWeight * 0.16);
    }

    // ── 阶段 D：3×3 最小深度梯度 + 体素轴吸附法线单 Pass 寒霜压暗与星芒焦散 ──
    if (refDepth < 0.9999 && anySurfaceNear > 0.5) {
        vec3 wp = stReconstructWorldRel(refDepth, sampleUv, InvProj, InvView);
        vec3 normal = stReconstructNormal3x3(Sampler1, sampleUv, OutSize, InvProj, InvView);
        vec3 an = abs(normal);
        float absNdotV = abs(dot(normal, -rd));
        vec3 worldAbs = wp + CameraFrac.xyz;

        float totalFrostShadow = 0.0;
        vec3 totalRelight = vec3(0.0);
        vec3 totalFrostEmit = vec3(0.0);
        float totalSparkle = 0.0;
        float surfaceFrostMask = 0.0;

        for (int i = 0; i < 6; i++) {
            if (i >= count) {
                break;
            }
            vec3 cRel = BubblePosRad[i].xyz;
            float R = BubblePosRad[i].w;
            float ageNorm = stSaturate(BubbleTiming[i].x);
            float burstFlash = stSaturate(BubbleTiming[i].y);
            float env = stSaturate(BubbleTiming[i].z);
            float seed = BubbleTiming[i].w;
            if (env <= 0.002 || R <= 0.05) {
                continue;
            }

            vec3 rel = wp - cRel;
            float dist = length(rel);
            float maxSurfR = R * 1.32;
            if (dist >= maxSurfR) {
                continue;
            }

            // 体素轴吸附二维投影：平地走 xz、东西墙走 zy、南北墙走 xy，楼梯/墙角零拉伸零穿模
            vec2 projUv = (an.y >= an.x && an.y >= an.z) ? rel.xz
                : ((an.x >= an.z) ? rel.zy : rel.xy);
            // 垂直面/斜坡略微补偿衰减，使整面墙与台阶自然攀附寒霜
            float radFactor = 1.0 - smoothstep(R * 0.30, maxSurfR, dist);
            float footprint = stAnalyticFootprint(refSceneT, OutSize.y, 1.05, absNdotV);

            // 爆发冲击波自 t=6t（ageNorm≈0.20）向外扩散
            float waveProg = stSaturate((ageNorm - 0.16) / 0.55);
            vec2 frostPat = stRadialFrostStarPattern(projUv, maxSurfR * 0.96, waveProg, seed, footprint);

            // 世界锁双频寒霜焦散波纹
            float caA = stNoise2(projUv * 1.65 + vec2(StTime * 0.42, -StTime * 0.28) + seed * 5.0);
            float caB = stNoise2(projUv * 2.25 - vec2(StTime * 0.30,  StTime * 0.38) + 9.4);
            float causticWeb = stSafePow(1.0 - abs(caA - caB), 5.2) * radFactor * env;

            // 3D 体积噪声雕琢自然结霜边沿（彻底避免规则圆形贴纸感）
            vec3 n3Surf = texture(Noise3D, worldAbs * 0.28 + vec3(seed * 4.1)).rgb;
            float organicMask = smoothstep(0.18, 0.82, radFactor + (n3Surf.r - 0.5) * 0.38) * env;
            surfaceFrostMask = max(surfaceFrostMask, organicMask);

            // 1) 单 Pass 寒霜阴影压暗（正午草地/石地上呈现深靛冻土底影）
            totalFrostShadow = max(totalFrostShadow, frostPat.x * organicMask * (0.58 + 0.18 * (1.0 - an.y)));

            // 2) 心脏冷光源动态重打光（复用 stWorldRelight）
            vec3 heartLight = stWorldRelight(
                wp, normal, cRel,
                mix(iceCyan, phWhite, 0.32 + 0.35 * burstFlash),
                R * 1.15,
                (0.95 + 1.35 * burstFlash) * env,
                0.95,
                StTime
            );
            totalRelight += heartLight;

            // 3) 表面冰裂星芒焦散与世界锁 stHashU32 冰晶微闪（写入 outEmit 进 Bloom）
            float spHi = stHeatDeathVoxelSparkle(worldAbs, rd, 11.5, StTime + seed * 10.0);
            float spFine = stHeatDeathVoxelSparkle(worldAbs + vec3(0.37), rd, 21.0, StTime * 1.3 + seed * 7.0);
            float sparkle = (spHi + spFine * 0.65) * organicMask;
            totalSparkle += sparkle;

            vec3 veinEmit = mix(iceCyan, iceEdge, 0.32) * (frostPat.y * organicMask * (0.68 + 0.95 * burstFlash))
                + iceCyan * (causticWeb * (0.72 + 0.85 * burstFlash));
            vec3 sharpSpike = phWhite * (sparkle * (2.6 + 1.8 * burstFlash)
                + stSafePow(stSaturate(frostPat.y * 0.65), 2.8) * organicMask * (1.35 + 1.65 * burstFlash));
            totalFrostEmit += veinEmit + sharpSpike;
        }

        // 单 Pass 同步完成：先压暗底影再叠加冷霜焦散与重打光
        if (surfaceFrostMask > 0.002) {
            float lSurf = stLuma(worldCol);
            vec3 frostBase = mix(worldCol, vec3(lSurf) * vec3(0.38, 0.68, 1.08), surfaceFrostMask * 0.72);
            // 压暗底层（正午白昼下清晰勾勒冻霜暗域）
            frostBase *= (1.0 - totalFrostShadow * 0.56);
            frostBase += iceDeep * (totalFrostShadow * 0.42);
            // 叠加心脏冷光与寒霜焦散（经软膝盖防止多泡叠加洗白）
            vec3 clampedRelight = stSoftKneeClamp(totalRelight, 0.38);
            frostBase += frostBase * clampedRelight * 1.15 + clampedRelight * 0.085;
            frostBase += iceCyan * (totalSparkle * 0.16);
            worldCol = frostBase;

            emitCol += stSoftKneeClamp(totalFrostEmit, 0.28) + phWhite * min(totalSparkle * 1.45, 5.5);
        }
    }

    // ── 阶段 E：汇总泡壁薄膜虹彩与稀疏针尖高光至 outColor / outEmit ──
    vec3 clampedIrid = stSoftKneeClamp(shellIridAccum, 0.32);
    worldCol += clampedIrid * 0.22 + iceDeep * (insideFrostRim * 0.25);

    vec3 bubbleShellEmit = clampedIrid * (0.48 + 0.40 * peakBurstLocal)
        + mix(iceCyan, phWhite, 0.48) * (min(shellEmitAccum, 2.2) * 0.75 + insideFrostRim * 0.55)
        + phWhite * (stSafePow(min(shellEmitAccum, 1.6), 2.4) * (1.15 + 1.35 * peakBurstLocal));
    emitCol += bubbleShellEmit;

    outColor = vec4(max(stSanitize(worldCol), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(prevEmit + emitCol), vec3(0.0)), 1.0);
}
