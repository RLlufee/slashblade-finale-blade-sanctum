#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// 可复用 octLod 亚像素能量守恒 3D 体积分形闪电着色器（Step 5.3 · 供 SE 3 与 Step 7 SA A4 直接复用）
//   1. Far-Face-Only 定向包围盒（GL_FRONT + GL_DEPTH_CLAMP）：穿行安全且零每帧 VBO 构建；
//   2. 5 八度分段线性利希滕贝格折角（真雷锐利折角，非平滑正弦面条）+ octLod 亚像素八度剔除；
//   3. 每段解析斜率导出精确 Lipschitz 欧氏下界 inversesqrt(1 + |dOff/dy|²)，大折角绝不跳穿断层；
//   4. 2~4 条真实 3D 分叉严丝合缝焊死于主干节点 + 半径钳位通量守恒（r_orig / r_eff），远观零爆闪；
//   5. 三重解析终点截断：SceneDepth（地形/建筑）+ ReliefMeta（3D 浮雕圆管）+ 解析实心主柱圆柱求交
//      （彻底解决 Far-Face 被共享 D24 误掏洞，实现闪电绕行不透光实心主柱真前后穿插！）。
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 纯净场景深度
uniform sampler2D Sampler1; // RGBA32F 3D 浮雕法阵 ReliefMeta
uniform sampler2D Sampler2; // 64×64 Void-and-Cluster 蓝噪声

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams;  // xy=reliefUvMax, z=hasRelief(>0.5)
uniform vec4 BoltStart;     // xyz=起点相对相机坐标 A（顶锚）, w=主干物理核心半径(m)
uniform vec4 BoltEnd;       // xyz=终点相对相机坐标 B（底锚）, w=主干基础摆幅(m)
uniform vec4 BoltBox;       // x=横向半包络宽(m), y=两端安全边距(m), z=invFocalPx, w=branchCount(0..4)
uniform vec4 BoltState;     // x=seed(0..100), y=stepBudget(16..48), z=leaderProg(0..1), w=alpha(0..1)
uniform vec4 BoltColor;     // rgb=主电晕线性副色, a=hdrGain
uniform vec4 BeamOccluder;  // x=柱心相对X, y=柱心相对Z, z=实心柱半径(<=0禁用), w=柱底相对Y
uniform vec4 BeamOccluderY; // x=柱顶相对Y, y=bladePhase(0..1), z=bowOutDirX/flag, w=unused

in vec3 vRelPos;

out vec4 fragColor;

void buildRightHandedBoltBasis(vec3 axis, out vec3 uAxis, out vec3 vAxis) {
    vec3 upRef = (abs(axis.y) < 0.92) ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
    uAxis = normalize(cross(upRef, axis));
    vAxis = cross(uAxis, axis);
}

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

// 解析射线与垂直不透光实心主柱圆柱求交（仅 6 ALU，彻底解决 Far-Face 被 D24 误剔除问题！）
float intersectSolidBeamCore(vec3 rd, vec4 occl, float topY) {
    float r = occl.z;
    if (r <= 0.02) {
        return 1.0e6;
    }
    vec2 oc = -occl.xy;
    vec2 d = rd.xz;
    float c = dot(oc, oc) - r * r;
    if (c <= 0.0) {
        return 1.0e6; // 相机处于实心主柱内部，不截断外部步进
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
    if (hitY < occl.w || hitY > topY) {
        return 1.0e6;
    }
    return tHit;
}

vec2 boltHash2(float id, float salt) {
    return vec2(
        stHash12(vec2(id, salt)) * 2.0 - 1.0,
        stHash12(vec2(id + 31.7, salt + 19.3)) * 2.0 - 1.0
    );
}

// 5 八度分段线性利希滕贝格主干偏移 + 解析精确斜率（内置 octLod 亚像素八度剔除）
void evalTrunkOffset(
    float yL,
    float len,
    float swayAmp,
    float seed,
    float pxWorld,
    out vec2 outOff,
    out vec2 outSlope
) {
    float s = clamp(yL / len, 0.0, 1.0);
    // 顶锚紧扣 3D 浮雕环、底锚钉死真实地表（严格保证 smoothstep edge0 < edge1 跨显卡零 UB）
    float pin = smoothstep(0.0, 0.085, s) * (1.0 - smoothstep(0.90, 1.0, s));

    outOff = vec2(0.0);
    outSlope = vec2(0.0);

    // 5 阶倍频折线八度（分段线性 mix 造就真雷锐利折角，无软绵绵正弦感）
    float freq = 3.2;
    float amp = swayAmp;
    for (int k = 0; k < 5; k++) {
        float lodW = smoothstep(pxWorld * 0.65, pxWorld * 2.25, amp);
        if (lodW > 0.002) {
            float salt = seed * 17.3 + float(k) * 11.7;
            float u = s * freq + seed * (5.3 + float(k) * 3.1);
            float id = floor(u);
            float fr = u - id;
            vec2 p0 = boltHash2(id, salt);
            vec2 p1 = boltHash2(id + 1.0, salt);
            float scale = amp * lodW * pin;
            outOff += mix(p0, p1, fr) * scale;
            outSlope += (p1 - p0) * (scale * freq / len);
        }
        freq *= 2.08;
        amp *= 0.47;
    }
}

void main() {
    float alphaIn = stSaturate(BoltState.w);
    if (alphaIn <= 0.003) {
        discard;
    }

    vec3 rd = normalize(vRelPos);
    vec4 bn = stBlueNoise(Sampler2, gl_FragCoord.xy, floor(StTime * 60.0));

    vec3 delta = BoltEnd.xyz - BoltStart.xyz;
    float len = max(length(delta), 0.15);
    vec3 axis = delta / len;

    vec3 uAxis;
    vec3 vAxis;
    buildRightHandedBoltBasis(axis, uAxis, vAxis);

    float halfW = max(BoltBox.x, 0.65);
    float endPad = max(BoltBox.y, 0.35);

    // 转入以起点 A 为原点的闪电局部右手正交系（yL ∈ [-endPad, len + endPad]）
    vec3 relO = -BoltStart.xyz;
    vec3 roL = vec3(dot(relO, uAxis), dot(relO, axis), dot(relO, vAxis));
    vec3 rdL = vec3(dot(rd, uAxis), dot(rd, axis), dot(rd, vAxis));

    float tEnter;
    float tExit;
    if (!intersectAabb(roL, rdL, vec3(-halfW, -endPad, -halfW), vec3(halfW, len + endPad, halfW), tEnter, tExit)) {
        discard;
    }
    tEnter = max(0.05, tEnter);

    // ── 三重解析终点截断：SceneDepth + ReliefMeta + 解析实心主柱圆柱 ──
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
        vec4 rMeta = texture(Sampler1, rUv);
        if (rMeta.r < 5.0e5) {
            if (tEnter > rMeta.r + 0.08) {
                reliefVis = stSaturate(rMeta.g);
            } else if (rMeta.g < 0.25 && rMeta.r > tEnter) {
                tEnd = min(tEnd, rMeta.r + 0.06);
            }
        }
    }

    float tCore = intersectSolidBeamCore(rd, BeamOccluder, BeamOccluderY.x);
    tEnd = min(tEnd, tCore);

    float marchLen = tEnd - tEnter;
    if (marchLen <= 0.004 || reliefVis <= 0.005) {
        discard;
    }

    float baseRadius = max(BoltStart.w, 0.025);
    float swayAmp = max(BoltEnd.w, 0.35);
    float invFocalPx = max(BoltBox.z, 0.0003);
    int branchCount = clamp(int(BoltBox.w + 0.5), 0, 4);
    float seed = BoltState.x;
    int stepBudget = clamp(int(BoltState.y + 0.5), 16, 48);
    float leaderProg = stSaturate(BoltState.z);
    float phase = stSaturate(BeamOccluderY.y);

    // ── 步进前一次性预计算 2~4 条真实 3D 分叉的焊点原点、方向与长度（避免循环内重复求解） ──
    vec3 bOrig[4];
    vec3 bDir[4];
    vec3 bSideU[4];
    vec3 bSideV[4];
    float bLen[4];
    float bStartS[4];
    float midPxEst = max(0.5 * (tEnter + tEnd) * invFocalPx, 0.003);

    for (int b = 0; b < 4; b++) {
        if (b >= branchCount) {
            bLen[b] = 0.0;
            continue;
        }
        float fb = float(b);
        float s0 = 0.14 + 0.62 * stHash12(vec2(seed * 23.1, fb * 13.7 + 1.3));
        bStartS[b] = s0;
        vec2 trunkAtS0;
        vec2 dummySlope;
        evalTrunkOffset(s0 * len, len, swayAmp, seed, midPxEst, trunkAtS0, dummySlope);
        bOrig[b] = vec3(trunkAtS0.x, s0 * len, trunkAtS0.y);

        float azim = stHash12(vec2(seed * 41.3 + fb * 7.9, 5.1)) * ST_TAU;
        float spreadSin = 0.44 + 0.34 * stHash12(vec2(seed * 19.7, fb * 29.3 + 2.7));
        float downCos = sqrt(max(0.15, 1.0 - spreadSin * spreadSin));
        vec3 dir = normalize(vec3(cos(azim) * spreadSin, downCos, sin(azim) * spreadSin));
        bDir[b] = dir;
        buildRightHandedBoltBasis(dir, bSideU[b], bSideV[b]);
        bLen[b] = len * (0.19 + 0.17 * stHash12(vec2(fb * 17.1, seed * 37.9)));
    }

    // ── 色彩配方（推荐定案：冷白针芯 + 切伦科夫冰青电晕 + 伽马电紫分叉，同步响应 BladePhase） ──
    vec3 cWhite  = stPhaseStarWhite(phase);
    vec3 cCyan   = mix(stPhaseNebulaCyan(phase), BoltColor.rgb, 0.35);
    vec3 cViolet = stPhaseNebulaViolet(phase);

    // ── 自适应 Lipschitz 安全体积步进 ──
    float maxStep = max(marchLen / float(stepBudget) * 1.45, 0.16);
    float t = tEnter + bn.r * min(maxStep * 0.38, marchLen * 0.12);

    float accumCore = 0.0;
    float accumHalo = 0.0;
    float accumBranchCore = 0.0;
    float accumBranchHalo = 0.0;
    float accumImpact = 0.0;

    for (int step = 0; step < 48; step++) {
        if (step >= stepBudget || t >= tEnd) {
            break;
        }
        vec3 pL = roL + rdL * t;
        float pxWorld = max(t * invFocalPx, 0.002);

        // 1. 主干精确分段线性距离 + Lipschitz 欧氏下界
        float yClamped = clamp(pL.y, 0.0, len);
        float s = yClamped / len;
        vec2 trunkOff;
        vec2 trunkSlope;
        evalTrunkOffset(pL.y, len, swayAmp, seed, pxWorld, trunkOff, trunkSlope);

        float rPerp = length(pL.xz - trunkOff);
        float lipScale = inversesqrt(1.0 + dot(trunkSlope, trunkSlope));
        float yOut = max(0.0, max(-pL.y, pL.y - len));
        float dTrunk = length(vec2(rPerp * lipScale, yOut));

        // 顶端下劈先导级联遮罩（每次重劈首拍 0.4t 内由顶向底超音速闪贯，严格 edge0 < edge1）
        float leaderMask = 1.0 - smoothstep(leaderProg - 0.02, leaderProg + 0.08, s);

        // 半径钳位 + 线性通量能量守恒（r_orig / r_eff，60~150m 远观彻底零爆闪！）
        float rCoreOrig = baseRadius * (1.08 - 0.24 * s);
        float rCoreEff = max(rCoreOrig, pxWorld * 0.85);
        float consCore = rCoreOrig / rCoreEff;

        float rHaloOrig = baseRadius * 5.2;
        float rHaloEff = max(rHaloOrig, pxWorld * 2.6);
        float consHalo = rHaloOrig / rHaloEff;

        // 2. 2~4 条真实 3D 分叉距离与渐变辉光
        float dBranchMin = 1.0e5;
        float bestBrCore = 0.0;
        float bestBrHalo = 0.0;

        for (int b = 0; b < 4; b++) {
            if (b >= branchCount || bLen[b] <= 0.1) {
                break;
            }
            if (bStartS[b] > leaderProg + 0.02) {
                continue;
            }
            vec3 q = pL - bOrig[b];
            float proj = dot(q, bDir[b]);
            if (proj < -0.6 || proj > bLen[b] + 0.6) {
                continue;
            }
            float bs = clamp(proj / bLen[b], 0.0, 1.0);
            float bPin = smoothstep(0.0, 0.12, bs); // 根部 100% 焊死在主干节点
            float bAmp = swayAmp * 0.36;

            // 分叉 2 八度 octLod 折角 + 精确解析斜率
            vec2 bOff = vec2(0.0);
            vec2 bSlope = vec2(0.0);
            float bFreq = 4.2;
            float bA = bAmp;
            for (int bk = 0; bk < 2; bk++) {
                float bLod = smoothstep(pxWorld * 0.65, pxWorld * 2.2, bA);
                if (bLod > 0.002) {
                    float salt = seed * 31.1 + float(b) * 19.7 + float(bk) * 7.3;
                    float bu = bs * bFreq + float(b) * 2.9;
                    float bid = floor(bu);
                    float bfr = bu - bid;
                    vec2 bp0 = boltHash2(bid, salt);
                    vec2 bp1 = boltHash2(bid + 1.0, salt);
                    float bsc = bA * bLod * bPin;
                    bOff += mix(bp0, bp1, bfr) * bsc;
                    bSlope += (bp1 - bp0) * (bsc * bFreq / bLen[b]);
                }
                bFreq *= 2.15;
                bA *= 0.46;
            }

            vec2 qPerp = vec2(dot(q, bSideU[b]), dot(q, bSideV[b])) - bOff;
            float bLip = inversesqrt(1.0 + dot(bSlope, bSlope));
            float bOut = max(0.0, max(-proj, proj - bLen[b]));
            float dB = length(vec2(length(qPerp) * bLip, bOut));
            dBranchMin = min(dBranchMin, dB);

            float taper = 1.0 - bs * 0.78;
            float rbOrig = baseRadius * 0.56 * taper;
            float rbEff = max(rbOrig, pxWorld * 0.78);
            float rbCons = (rbOrig / rbEff) * taper;
            float brThresh = bStartS[b] + bs * 0.18;
            float brLeader = smoothstep(brThresh - 0.04, brThresh + 0.04, leaderProg);

            bestBrCore = max(bestBrCore, exp(-(dB * dB) / (rbEff * rbEff * 0.78)) * rbCons * brLeader);
            bestBrHalo = max(bestBrHalo, exp(-dB / max(rbOrig * 4.8, pxWorld * 2.2)) * rbCons * brLeader);
        }

        // 自适应 Lipschitz 安全步长：远离闪电迅速跨空，贴近主干/分叉自动细步捕获发丝级白芯
        float dNearest = min(dTrunk, dBranchMin);
        float dt = clamp(dNearest * 0.58, max(rCoreEff * 0.48, 0.032), maxStep);
        dt = min(dt, tEnd - t);
        float stepNorm = clamp(dt / max(rCoreEff * 1.15, 0.06), 0.0, 1.85);

        float trunkCoreW = exp(-(dTrunk * dTrunk) / (rCoreEff * rCoreEff * 0.68)) * consCore * leaderMask;
        float trunkHaloW = exp(-dTrunk / rHaloEff) * consHalo * leaderMask;

        accumCore += trunkCoreW * stepNorm;
        accumHalo += trunkHaloW * stepNorm;
        accumBranchCore += bestBrCore * stepNorm;
        accumBranchHalo += bestBrHalo * stepNorm;

        // 地表落雷焊点炽亮电弧闪斑（s → 1.0 紧贴底锚处）
        if (pL.y > len - 1.4 && leaderProg > 0.92) {
            float dGroundPt = length(pL - vec3(0.0, len, 0.0));
            accumImpact += exp(-dGroundPt * 2.4) * (dt * 0.65);
        }

        t += max(dt, 0.012);
    }

    // 软膝盖压缩单像素重复累加，守住针芯高对比度与电晕饱满色度
    float coreVal = accumCore / (1.0 + accumCore * 0.22);
    float haloVal = accumHalo / (1.0 + accumHalo * 0.35);
    float brCoreVal = accumBranchCore / (1.0 + accumBranchCore * 0.28);
    float brHaloVal = accumBranchHalo / (1.0 + accumBranchHalo * 0.42);
    float impactVal = accumImpact / (1.0 + accumImpact * 0.35);

    vec3 col = cWhite * (coreVal * 7.8 + brCoreVal * 3.4 + impactVal * 5.2)
        + cCyan * (coreVal * 2.4 + haloVal * 2.15 + impactVal * 3.2)
        + cViolet * (haloVal * 0.85 + brCoreVal * 2.6 + brHaloVal * 1.85);

    float totalGain = max(BoltColor.a, 0.1) * alphaIn * reliefVis;
    fragColor = vec4(max(stSanitize(col * totalGain), vec3(0.0)), 1.0);
}
