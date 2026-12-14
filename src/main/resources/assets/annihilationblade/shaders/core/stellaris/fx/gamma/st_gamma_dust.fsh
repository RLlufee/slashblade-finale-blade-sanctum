#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// 可复用 Far-Face-Only 盒步进翻卷电离尘浪着色器（Step 5.3 · 双通道电影实体质感）
//   - Body（DustParams.x < 0.5）：6~10 步深靛烟灰比尔-朗伯消光，在白昼草地与晴空前立住厚重体积感；
//   - HDR （DustParams.x >= 0.5）：8~16 步蓝噪抖动 64³ Noise3D 环面翻卷涡流步进 + 朝向白热主柱的
//     1-Tap 方向自阴影 + Henyey-Greenstein 前向散射 + Beer-Powder 背光银边，令尘云面向主柱内壁炽亮翻涌！
//   - 解析三重终点截断：SceneDepth（严密贴合台阶/墙面）+ ReliefMeta + 解析主柱圆柱交点 tCoreHit
//     （柱前尘云包裹主柱下缘，柱后尘云被不透光实心主柱 100% 物理遮挡，走进尘浪内部零裁切！）。
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 纯净不透明场景深度
uniform sampler2D Sampler1; // RGBA32F 3D 浮雕法阵 ReliefMeta
uniform sampler2D Sampler2; // 64×64 Void-and-Cluster 蓝噪声
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积与无散度 Curl 噪声

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 CameraFrac;     // xyz = 相机世界坐标 mod 64, w = frameCounter
uniform vec4 ReliefParams;   // xy = reliefUvMax, z = hasRelief(>0.5)
uniform vec4 DustBoxCenter;  // xyz = 落点相对相机坐标, w = outerR(m)
uniform vec4 DustBoxExtents; // x = innerR(m), y = torusR(m), z = maxH(m), w = botRelY(<=0)
uniform vec4 DustParams;     // x = passMode(0=body, 1=hdr), y = stepCount(8..16), z = expandProg(0..1), w = alpha(0..1)
uniform vec4 DustLighting;   // x = beamPower/riftTopGlow(0..1.5), y = seed01, z = bladePhase(0..1), w = solidCoreRadius(<=0禁用)
uniform vec4 DustBeamSpan;   // x = coreBotRelY, y = coreTopRelY, z = shapeMode(0=地面翻卷尘浪, 1=高空扭曲电离残云柱), w = 0

in vec3 vRelPos;

out vec4 fragColor;

bool intersectAabb(vec3 ro, vec3 rd, vec3 bMin, vec3 bMax, out float tEnter, out float tExit) {
    vec3 invD = vec3(
        abs(rd.x) > 1.0e-6 ? 1.0 / rd.x : 1.0e6,
        abs(rd.y) > 1.0e-6 ? 1.0 / rd.y : 1.0e6,
        abs(rd.z) > 1.0e-6 ? 1.0 / rd.z : 1.0e6
    );
    vec3 t0 = (bMin - ro) * invD;
    vec3 t1 = (bMax - ro) * invD;
    vec3 lo = min(t0, t1);
    vec3 hi = max(t0, t1);
    tEnter = max(max(lo.x, lo.y), lo.z);
    tExit  = min(min(hi.x, hi.y), hi.z);
    return tExit >= max(tEnter, 0.0);
}

// 解析射线与不透光实心主柱圆柱求交（仅 6 ALU，彻底解决 Far-Face 被共享 D24 误掏洞）
float intersectBeamCore(vec3 rd, vec2 coreXZ, float coreR, float botY, float topY) {
    if (coreR <= 0.02) {
        return 1.0e6;
    }
    vec2 oc = -coreXZ;
    vec2 d = rd.xz;
    float c = dot(oc, oc) - coreR * coreR;
    if (c <= 0.0) {
        return 1.0e6;
    }
    float a = dot(d, d);
    if (a <= 1.0e-6) {
        return 1.0e6;
    }
    float b = dot(oc, d);
    float disc = b * b - a * c;
    if (disc <= 0.0) {
        return 1.0e6;
    }
    float tHit = (-b - sqrt(disc)) / a;
    if (tHit <= 0.05) {
        return 1.0e6;
    }
    float hitY = rd.y * tHit;
    if (hitY < botY || hitY > topY) {
        return 1.0e6;
    }
    return tHit;
}

// 环面翻卷涡流电离尘浪 3D 体积密度场（无任何硬盒边界，自带外沿翻卷与贴地气裙）
float evalDustDensity(
    vec3 localP,
    float innerR,
    float torusR,
    float outerR,
    float maxH,
    float botRelY,
    float expandProg,
    float seed,
    bool detailed,
    out float outBillowRidge,
    out float outInnerFace
) {
    outBillowRidge = 0.0;
    outInnerFace = 0.0;

    float rHoriz = length(localP.xz);
    if (rHoriz >= outerR * 0.99 || localP.y >= maxH * 0.99 || localP.y <= botRelY) {
        return 0.0;
    }

    // 盒内平滑边界保护，绝对消除立方体包络硬切痕
    float rOuterFade = 1.0 - smoothstep(outerR * 0.74, outerR * 0.985, rHoriz);
    float yTopFade   = 1.0 - smoothstep(maxH * 0.68, maxH * 0.98, localP.y);
    float yBotFade   = smoothstep(botRelY, botRelY + 0.55, localP.y);
    float innerHollow = smoothstep(innerR * 0.42, innerR * 1.12, rHoriz);
    float boxEnv = rOuterFade * yTopFade * yBotFade * innerHollow;
    if (boxEnv <= 0.002) {
        return 0.0;
    }

    // 1. 环面翻卷剖面坐标系（外前沿上冲翻顶、顶冠向柱心卷回、底裙沿地表高速外推！）
    float minorR = clamp(max(outerR - torusR, torusR * 0.42), 1.35, 5.2);
    float torusH = clamp(minorR * 0.48, 0.85, maxH * 0.44);
    float dr = rHoriz - torusR;
    float dy = localP.y - torusH;

    // 环面截面管距（扁圆翻卷云墙比例：底宽顶拱）
    float tubeMetric = length(vec2(dr / (minorR * 1.12), dy / (minorR * 0.82)));
    float torusMask = 1.0 - smoothstep(0.45, 1.24, tubeMetric);

    // 贴地高速扩散气浪裙边（紧贴地表提前扫出，与斜坡台阶亲密咬合）
    float skirtH = 1.0 - smoothstep(0.25, max(1.45, maxH * 0.34), localP.y);
    float skirtR = smoothstep(innerR * 0.65, torusR * 0.92, rHoriz) * (1.0 - smoothstep(torusR * 0.96, outerR * 0.96, rHoriz));
    float skirtMask = skirtH * skirtR * 0.72;

    float baseShape = max(torusMask, skirtMask);
    if (baseShape <= 0.004) {
        return 0.0;
    }

    // 2. 真实环面截面翻卷旋转采样坐标（stRot2(+θ) 为顺时针采样反演，令尘浪底裙沿地表外推、外前沿上冲翻顶、顶冠向柱心卷回！）
    vec2 radDir = (rHoriz > 1.0e-4) ? (localP.xz / rHoriz) : vec2(1.0, 0.0);
    float rollSpeed = 2.05 * (1.18 - 0.42 * expandProg);
    vec2 rolled = stRot2(StTime * rollSpeed) * vec2(dr, dy);
    vec3 rollPos = vec3(
        radDir.x * (torusR + rolled.x),
        torusH + rolled.y,
        radDir.y * (torusR + rolled.x)
    );

    // 八度 1：大尺度翻卷菜花状积云团块（动态分支内严格使用 textureLod 零导数 UB 且省硬件 2×2 导数计算）
    vec3 seedOff = vec3(seed * 9.7, seed * 5.3, seed * 13.1);
    vec4 nLo = textureLod(Noise3D, rollPos * 0.145 + vec3(0.0, -StTime * 0.28, 0.0) + seedOff * 0.17, 0.0);
    float billow = smoothstep(0.22, 0.78, nLo.b * 0.58 + nLo.r * 0.42);

    // 八度 2（高画质/HDR 路径开启）：数学无损上界门控，确保空区 100% 跳过高频 3D 纹理采样
    float ridge = 0.5;
    if (detailed && baseShape * (0.80 + 0.663 * billow) > 0.16) {
        vec3 curlWarp = vec3(nLo.a - 0.5, nLo.g - 0.5, nLo.b - 0.5) * 0.52;
        vec4 nHi = textureLod(Noise3D, rollPos * 0.33 + curlWarp + vec3(0.0, -StTime * 0.62, 0.0) + seedOff * 0.31, 0.0);
        float finePuff = smoothstep(0.24, 0.80, nHi.b * 0.55 + nHi.r * 0.45);
        billow = mix(billow, billow * 0.62 + finePuff * 0.56, 0.65);
        ridge = stSafePow(1.0 - abs(nHi.a * 2.0 - 1.0), 2.2);
    }

    // 侵蚀边缘：让外沿呈有机云团裂瓣而非光滑甜甜圈
    float carved = smoothstep(0.16, 0.72, baseShape * (0.48 + 0.88 * billow));
    float density = carved * boxEnv * (1.25 - 0.45 * expandProg);

    outBillowRidge = ridge * billow;
    // 面向中心白热主柱的内壁权重（dr <= 0 一侧直接承接主柱直射强光）
    outInnerFace = 1.0 - smoothstep(-minorR * 0.35, minorR * 0.58, dr);
    return density;
}

// Step 5.4 模式 1：高空扭曲上升电离残云柱 3D 体积密度场（主柱熄灭后沿原柱轴缓慢上升扭曲、内部尚有电离放电微光）
float evalPlumeDensity(
    vec3 localP,
    float baseColR,
    float swayAmp,
    float outerR,
    float maxH,
    float botRelY,
    float afterProg,
    float seed,
    bool detailed,
    out float outSparkRidge,
    out float outCoreProx
) {
    outSparkRidge = 0.0;
    outCoreProx = 0.0;

    float rBox = length(localP.xz);
    if (rBox >= outerR * 0.99 || localP.y >= maxH * 0.99 || localP.y <= botRelY) {
        return 0.0;
    }

    float h = stSaturate((localP.y - botRelY) / max(maxH - botRelY, 2.0));
    float yEnv = smoothstep(0.0, 0.12, h) * (1.0 - smoothstep(0.82, 0.99, h));
    float boxEnv = (1.0 - smoothstep(outerR * 0.72, outerR * 0.985, rBox)) * yEnv;
    if (boxEnv <= 0.002) {
        return 0.0;
    }

    // 随高度与余韵递增的有机螺旋漂移中心线（模拟大气热对流扭曲残云）
    float twistAng = h * 4.4 - StTime * 0.65 + seed * ST_TAU;
    float driftR = swayAmp * (0.16 + 0.84 * h) * (0.45 + 0.55 * afterProg);
    vec2 axisOff = vec2(cos(twistAng), sin(twistAng)) * driftR
                 + vec2(sin(h * 9.2 + StTime * 0.42 + seed * 7.0), cos(h * 8.1 - StTime * 0.48)) * (swayAmp * 0.22 * h);
    vec2 qXZ = localP.xz - axisOff;
    float dAxis = length(qXZ);
    float colR = max(0.55, baseColR * (0.72 + 0.62 * h) * (0.86 + 0.58 * afterProg));
    float rNorm = dAxis / colR;
    if (rNorm > 1.75) {
        return 0.0;
    }

    vec2 rotXZ = stRot2(h * 1.9 - StTime * 0.36) * qXZ;
    vec3 seedOff = vec3(seed * 11.3, seed * 4.7, seed * 8.9);
    // 负向 Y 时间偏移令 3D 体积噪声肉眼可见地向天顶缓慢上升翻腾
    vec3 sampleP = vec3(rotXZ.x, localP.y * 0.55, rotXZ.y) * 0.17 + vec3(0.0, -StTime * 0.48, 0.0) + seedOff * 0.15;
    vec4 nLo = textureLod(Noise3D, sampleP, 0.0);
    float puff = smoothstep(0.22, 0.78, nLo.b * 0.56 + nLo.r * 0.44);

    float spark = 0.35;
    if (detailed) {
        // 数学无损上界门控：即使 fine=1.0 仍无法跨过 smoothstep(0.14, ...) 时直接跳过高频 3D 采样
        float puffMax = 0.752 * puff + 0.3596;
        float radialMaskMax = 1.0 - smoothstep(0.35, 1.38 + (puffMax - 0.5) * 0.55, rNorm);
        if (radialMaskMax * (0.42 + 0.92 * puffMax) <= 0.14) {
            return 0.0;
        }
        vec3 curlW = vec3(nLo.a - 0.5, nLo.g - 0.5, nLo.b - 0.5) * 0.60;
        vec4 nHi = textureLod(Noise3D, sampleP * 2.25 + curlW + vec3(0.0, -StTime * 0.82, 0.0) + seedOff * 0.29, 0.0);
        float fine = smoothstep(0.24, 0.82, nHi.b * 0.52 + nHi.r * 0.48);
        puff = mix(puff, puff * 0.60 + fine * 0.58, 0.62);
        spark = stSafePow(1.0 - abs(nHi.a * 2.0 - 1.0), 3.6);
    }

    float radialMask = 1.0 - smoothstep(0.35, 1.38 + (puff - 0.5) * 0.55, rNorm);
    float carved = smoothstep(0.14, 0.72, radialMask * (0.42 + 0.92 * puff));
    float density = carved * boxEnv * (1.10 - 0.48 * afterProg);

    outSparkRidge = spark * puff;
    outCoreProx = 1.0 - smoothstep(0.0, 0.88, rNorm);
    return density;
}

void main() {
    float alphaIn = stSaturate(DustParams.w);
    if (alphaIn <= 0.003) {
        discard;
    }

    vec3 rd = normalize(vRelPos);
    vec4 bn = stBlueNoise(Sampler2, gl_FragCoord.xy, CameraFrac.w);

    bool isPlumeMode = (DustBeamSpan.z >= 0.5);
    vec3 centerRel = DustBoxCenter.xyz;
    float outerR   = max(DustBoxCenter.w, 1.5);
    float innerR   = max(DustBoxExtents.x, 0.4);
    float torusR   = isPlumeMode ? max(DustBoxExtents.y, 0.15) : max(DustBoxExtents.y, innerR + 0.5);
    float maxH     = max(DustBoxExtents.z, 1.2);
    float botRelY  = min(DustBoxExtents.w, -0.2);

    vec3 bMin = centerRel + vec3(-outerR, botRelY, -outerR);
    vec3 bMax = centerRel + vec3( outerR, maxH,     outerR);

    float tEnter;
    float tExit;
    if (!intersectAabb(vec3(0.0), rd, bMin, bMax, tEnter, tExit)) {
        discard;
    }

    // Step 9.3：外圆柱解析相交裁剪（削去 AABB 四角 21.5% 纯空气区域，零步进早退并收窄穿行厚度）
    vec2 roXZ = -centerRel.xz;
    float cylA = dot(rd.xz, rd.xz);
    float cylB = dot(roXZ, rd.xz);
    float cylC = dot(roXZ, roXZ) - outerR * outerR;
    if (cylA <= 1.0e-7) {
        if (cylC > 0.0) {
            discard;
        }
    } else {
        float cylDisc = cylB * cylB - cylA * cylC;
        if (cylDisc < 0.0) {
            discard;
        }
        float cylSq = sqrt(cylDisc);
        float invCylA = 1.0 / cylA;
        tEnter = max(tEnter, (-cylB - cylSq) * invCylA);
        tExit = min(tExit, (-cylB + cylSq) * invCylA);
        if (tExit <= tEnter) {
            discard;
        }
    }
    tEnter = max(0.05, tEnter);

    // ── 三重解析终点截断：SceneDepth + ReliefMeta + 解析不透光实心主柱圆柱 ──
    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(screenUv * vec2(depthDim)), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    float sceneT = stSceneDistance(sceneDepth, screenUv, InvProj);

    float tEnd = min(tExit, sceneT);
    float reliefVis = 1.0;
    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = textureLod(Sampler1, rUv, 0.0);
        if (rMeta.r < 5.0e5) {
            if (tEnter > rMeta.r + 0.08) {
                reliefVis = stSaturate(rMeta.g);
            } else if (rMeta.g < 0.25 && rMeta.r > tEnter) {
                tEnd = min(tEnd, rMeta.r + 0.08);
            }
        }
    }

    float tCore = intersectBeamCore(rd, centerRel.xz, DustLighting.w, DustBeamSpan.x, DustBeamSpan.y);
    tEnd = min(tEnd, tCore);

    float marchLen = tEnd - tEnter;
    if (marchLen <= 0.02 || reliefVis <= 0.005) {
        discard;
    }

    // 贴近地形与墙面柔和过渡，绝无硬多边形切痕
    float geoSoft = stSaturate(marchLen / 0.58);
    bool isBodyPass = (DustParams.x < 0.5);
    int rawSteps = clamp(int(DustParams.y + 0.5), 6, 16);
    float expandProg = stSaturate(DustParams.z);
    float beamPower = max(DustLighting.x, 0.0);
    float seed = DustLighting.y;
    float phase = stSaturate(DustLighting.z);

    vec3 cAbyss  = stPhaseAbyss(phase);
    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);

    // ── 模式 1：Step 5.4 高空扭曲上升电离残云柱（双通道复用，零新增着色器数量） ──
    if (isPlumeMode) {
        if (isBodyPass) {
            int pMax = clamp((rawSteps * 2 + 1) / 3, 5, 9);
            int pSteps = clamp(int(ceil(marchLen * 0.85)), 4, pMax);
            float dtP = marchLen / float(pSteps);
            float transP = 1.0;
            for (int i = 0; i < 9; i++) {
                if (i >= pSteps || transP < 0.16) {
                    break;
                }
                float t = tEnter + (float(i) + bn.r) * dtP;
                vec3 localP = rd * t - centerRel;
                float dummyS;
                float dummyC;
                float dens = evalPlumeDensity(localP, innerR, torusR, outerR, maxH, botRelY, expandProg, seed, false, dummyS, dummyC);
                if (dens > 0.005) {
                    float camSoft = smoothstep(0.12, 1.15, t);
                    transP *= exp(-dens * dtP * 0.24 * camSoft);
                }
            }
            float opacityP = stSaturate((1.0 - transP) * 0.52 * alphaIn * geoSoft * reliefVis);
            if (opacityP <= 0.004) {
                discard;
            }
            vec3 smokeCol = mix(cAbyss * 1.65, vec3(0.028, 0.042, 0.078), 0.56);
            fragColor = vec4(smokeCol * opacityP, opacityP);
            return;
        }

        int phSteps = clamp(int(ceil(marchLen * 1.20)), 5, rawSteps);
        float dtH = marchLen / float(phSteps);
        float transH = 1.0;
        vec3 plumeEmit = vec3(0.0);
        for (int i = 0; i < 16; i++) {
            if (i >= phSteps || transH < 0.07) {
                break;
            }
            float t = tEnter + (float(i) + bn.g) * dtH;
            vec3 localP = rd * t - centerRel;
            float sparkR;
            float coreProx;
            float dens = evalPlumeDensity(localP, innerR, torusR, outerR, maxH, botRelY, expandProg, seed, transH > 0.26, sparkR, coreProx);
            if (dens <= 0.006) {
                continue;
            }
            float h = stSaturate((localP.y - botRelY) / max(maxH - botRelY, 2.0));
            float powder = 1.0 - exp(-dens * 2.15);
            // 顶部受未闭合天顶星海裂口照亮、底部受灼热炮坑向上反照、柱芯闪烁残余电离放电丝
            float topLit = stSafePow(h, 1.35) * (0.35 + 0.95 * beamPower);
            float baseLit = stSafePow(1.0 - h, 1.85) * (1.0 - expandProg * 0.72);
            vec3 vaporCol = mix(cViolet, cCyan, 0.35 + 0.45 * coreProx + 0.20 * topLit) * (0.48 + 0.52 * powder);
            vec3 sparkCol = mix(cCyan, cWhite, 0.55) * (sparkR * coreProx * (1.85 - 1.15 * expandProg));
            vec3 baseGlow = mix(cGold, cViolet, 0.55) * (baseLit * 0.85);

            float camSoft = smoothstep(0.10, 1.05, t);
            float sigma = dens * dtH * 0.34 * camSoft;
            plumeEmit += (vaporCol * (0.85 + topLit) + sparkCol + baseGlow) * sigma * transH;
            transH *= exp(-dens * dtH * 0.24 * camSoft);
        }
        vec3 finalPlume = stSoftKneeClamp(plumeEmit, 0.26) * (alphaIn * geoSoft * reliefVis);
        fragColor = vec4(max(stSanitize(finalPlume), vec3(0.0)), 1.0);
        return;
    }

    // ── 模式 0 通道 A：Body 深靛烟灰比尔-朗伯消光（白昼下立住厚重物理云浪厚度） ──
    if (isBodyPass) {
        int bMax = clamp((rawSteps * 2 + 1) / 3, 5, 9);
        int bSteps = clamp(int(ceil(marchLen * 0.95)), 4, bMax);
        float dt = marchLen / float(bSteps);
        float trans = 1.0;

        for (int i = 0; i < 9; i++) {
            if (i >= bSteps || trans < 0.12) {
                break;
            }
            float t = tEnter + (float(i) + bn.r) * dt;
            vec3 localP = rd * t - centerRel;
            float dummyR;
            float dummyIn;
            float dens = evalDustDensity(localP, innerR, torusR, outerR, maxH, botRelY, expandProg, seed, false, dummyR, dummyIn);
            if (dens > 0.005) {
                float camSoft = smoothstep(0.08, 0.95, t);
                trans *= exp(-dens * dt * 0.44 * camSoft);
            }
        }

        float opacity = stSaturate((1.0 - trans) * 0.78 * alphaIn * geoSoft * reliefVis);
        if (opacity <= 0.004) {
            discard;
        }
        // 深靛灰电离尘云暗底（冷调微灰靛，不黑成墨团亦不泛白）
        vec3 ashCol = mix(cAbyss * 1.45, vec3(0.024, 0.044, 0.086), 0.52);
        fragColor = vec4(ashCol * opacity, opacity);
        return;
    }

    // ── 通道 B：HDR 主柱内壁强照亮 + 1-Tap 方向自阴影 + Beer-Powder 银边翻卷气浪 ──
    int hSteps = clamp(int(ceil(marchLen * 1.40)), 5, rawSteps);
    float dt = marchLen / float(hSteps);
    float trans = 1.0;
    vec3 accumEmit = vec3(0.0);
    float beamTopLocalY = max(4.0, DustBeamSpan.y - centerRel.y);

    for (int i = 0; i < 16; i++) {
        if (i >= hSteps || trans < 0.06) {
            break;
        }
        float t = tEnter + (float(i) + bn.g) * dt;
        vec3 localP = rd * t - centerRel;
        float ridge;
        float innerFace;
        float dens = evalDustDensity(localP, innerR, torusR, outerR, maxH, botRelY, expandProg, seed, trans > 0.26, ridge, innerFace);
        if (dens <= 0.006) {
            continue;
        }

        // 1. 指向白热主柱轴心最近点的入射光方向
        vec3 beamPt = vec3(0.0, clamp(localP.y, 0.65, beamTopLocalY), 0.0);
        vec3 toBeam = beamPt - localP;
        float dBeam = max(length(toBeam), 0.45);
        vec3 lDir = toBeam / dBeam;

        // 2. 1-Tap 沿柱向自阴影采样：内壁直射炽白青，外腹入影深邃紫靛（极低穿透或柱灭时解析近似省 1 次 3D 采样）
        float lightTrans;
        if (trans > 0.18 && beamPower > 0.04) {
            float occR;
            float occIn;
            float occDens = evalDustDensity(localP + lDir * 1.15, innerR, torusR, outerR, maxH, botRelY, expandProg, seed, false, occR, occIn);
            lightTrans = exp(-occDens * 2.65);
        } else {
            lightTrans = 0.35 + 0.55 * innerFace;
        }

        // 3. Beer-Powder 糖粉银边 + 双瓣 Henyey-Greenstein 前向背光散射
        float powder = 1.0 - exp(-dens * 2.40);
        float cosLight = dot(rd, lDir);
        float hgFwd = stSafePow(0.5 + 0.5 * cosLight, 3.2);
        float hgPhase = 0.46 + 1.48 * hgFwd;

        // 随离柱距离与主柱功率平滑衰减
        float beamAtten = (1.0 / (1.0 + dBeam * dBeam * 0.022)) * (0.22 + 1.18 * beamPower);
        float innerLit = lightTrans * (0.48 + 0.85 * innerFace) * (0.55 + 0.45 * powder);

        // 内壁白热切伦科夫青 × 中腹电紫电离气浪 × 贴地余烬微金火星
        vec3 wallCol = mix(cCyan, cWhite, stSaturate(0.32 + 0.55 * lightTrans * innerFace)) * (innerLit * 2.85 + hgFwd * powder * lightTrans * 1.95);
        vec3 bodyGlow = mix(cViolet, cCyan, 0.42 + 0.36 * ridge) * (dens * (0.42 + 0.55 * powder) * hgPhase * 0.92);
        float lowSkirt = 1.0 - smoothstep(0.0, 1.35, max(localP.y, 0.0));
        vec3 emberRim = mix(cGold, cCyan, 0.45) * (lowSkirt * ridge * innerFace * 0.95);

        vec3 stepLight = (wallCol + bodyGlow + emberRim) * beamAtten;
        float camSoft = smoothstep(0.06, 0.85, t);
        float stepSigma = dens * dt * 0.48 * camSoft;
        accumEmit += stepLight * stepSigma * trans;
        trans *= exp(-dens * dt * 0.38 * camSoft);
    }

    vec3 finalEmit = stSoftKneeClamp(accumEmit, 0.24) * (alphaIn * geoSoft * reliefVis);
    fragColor = vec4(max(stSanitize(finalEmit), vec3(0.0)), 1.0);
}
