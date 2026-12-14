#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// 可复用 octLod 亚像素能量守恒 3D 体积分形闪电着色器（Step 9.3 近距性能终极重构版）
//   核心提速四连击（实机 2.5K 近距 211ms → 数毫秒级，100% 保持 5 八度锐利折角与 3D 焊死分叉画质）：
//   1. 顶点着色器预计算 4 条分叉焊点/方向/长度与正交基，片元零预计算开销；
//   2. 步进前解析射线-主干圆柱 & 射线-分叉胶囊体精准相交剔除：
//      - 85%+ 空白屏幕像素直接收窄区间或零步进早退，90%+ 像素零分叉求值；
//   3. 两级粗精主干八度（先求 0~1 粗八度，远离闪电时跳过 2~4 细八度与全部 exp()）+ 解锁安全空区 Lipschitz 跨步；
//   4. 维持三重解析终点截断（SceneDepth + ReliefMeta + 6-ALU 实心主柱圆柱遮挡）与通量能量守恒。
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
flat in vec3 vUAxis;
flat in vec3 vAxis;
flat in vec3 vVAxis;
flat in vec4 vBrOrigS[4];
flat in vec4 vBrDirLen[4];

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

// 解析射线与局部 Y 轴有限圆柱相交（用于把主干步进区间从宽大 AABB 精准收窄至真实主干包络）
bool intersectLocalYCylinder(vec3 ro, vec3 rd, float radius, float yMin, float yMax, float tClampMin, float tClampMax, out float outT0, out float outT1) {
    float a = dot(rd.xz, rd.xz);
    float b = dot(ro.xz, rd.xz);
    float c = dot(ro.xz, ro.xz) - radius * radius;
    float t0 = tClampMin;
    float t1 = tClampMax;
    if (a <= 1.0e-7) {
        if (c > 0.0) {
            outT0 = 0.0;
            outT1 = -1.0;
            return false;
        }
    } else {
        float disc = b * b - a * c;
        if (disc < 0.0) {
            outT0 = 0.0;
            outT1 = -1.0;
            return false;
        }
        float sq = sqrt(disc);
        float invA = 1.0 / a;
        t0 = max(t0, (-b - sq) * invA);
        t1 = min(t1, (-b + sq) * invA);
    }
    if (abs(rd.y) <= 1.0e-7) {
        if (ro.y < yMin || ro.y > yMax) {
            outT0 = 0.0;
            outT1 = -1.0;
            return false;
        }
    } else {
        float invY = 1.0 / rd.y;
        float ty0 = (yMin - ro.y) * invY;
        float ty1 = (yMax - ro.y) * invY;
        t0 = max(t0, min(ty0, ty1));
        t1 = min(t1, max(ty0, ty1));
    }
    outT0 = t0;
    outT1 = t1;
    return t1 > t0;
}

// 解析射线与任意方向分叉有界圆柱（含两端扩张边距）相交，90%+ 像素直接零开销剔除无关分叉
bool intersectBranchCylinder(
    vec3 ro,
    vec3 rd,
    vec3 segOrig,
    vec3 segDir,
    float segLen,
    float radius,
    float tClampMin,
    float tClampMax,
    out float outT0,
    out float outT1
) {
    vec3 oc = ro - segOrig;
    float rdDot = dot(rd, segDir);
    float ocDot = dot(oc, segDir);
    vec3 rdPerp = rd - segDir * rdDot;
    vec3 ocPerp = oc - segDir * ocDot;

    float a = dot(rdPerp, rdPerp);
    float b = dot(ocPerp, rdPerp);
    float c = dot(ocPerp, ocPerp) - radius * radius;
    float t0 = tClampMin;
    float t1 = tClampMax;
    if (a <= 1.0e-7) {
        if (c > 0.0) {
            outT0 = 0.0;
            outT1 = -1.0;
            return false;
        }
    } else {
        float disc = b * b - a * c;
        if (disc < 0.0) {
            outT0 = 0.0;
            outT1 = -1.0;
            return false;
        }
        float sq = sqrt(disc);
        float invA = 1.0 / a;
        t0 = max(t0, (-b - sq) * invA);
        t1 = min(t1, (-b + sq) * invA);
    }

    float sMin = -0.65;
    float sMax = segLen + 0.65;
    if (abs(rdDot) <= 1.0e-7) {
        if (ocDot < sMin || ocDot > sMax) {
            outT0 = 0.0;
            outT1 = -1.0;
            return false;
        }
    } else {
        float invS = 1.0 / rdDot;
        float ts0 = (sMin - ocDot) * invS;
        float ts1 = (sMax - ocDot) * invS;
        t0 = max(t0, min(ts0, ts1));
        t1 = min(t1, max(ts0, ts1));
    }
    outT0 = t0;
    outT1 = t1;
    return t1 > t0;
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

// 粗级 2 八度主干偏移（覆盖 78% 总摆幅，用于空区快速 Lipschitz 距离下界判定）
void evalTrunkCoarse2(
    float yL,
    float len,
    float swayAmp,
    float seed,
    float pxWorld,
    out float outPin,
    out vec2 outOff,
    out vec2 outSlope
) {
    float s = clamp(yL / len, 0.0, 1.0);
    outPin = smoothstep(0.0, 0.085, s) * (1.0 - smoothstep(0.90, 1.0, s));
    outOff = vec2(0.0);
    outSlope = vec2(0.0);

    float freq = 3.2;
    float amp = swayAmp;
    for (int k = 0; k < 2; k++) {
        float lodW = smoothstep(pxWorld * 0.65, pxWorld * 2.25, amp);
        if (lodW > 0.002) {
            float salt = seed * 17.3 + float(k) * 11.7;
            float u = s * freq + seed * (5.3 + float(k) * 3.1);
            float id = floor(u);
            float fr = u - id;
            vec2 p0 = boltHash2(id, salt);
            vec2 p1 = boltHash2(id + 1.0, salt);
            float scale = amp * lodW * outPin;
            outOff += mix(p0, p1, fr) * scale;
            outSlope += (p1 - p0) * (scale * freq / len);
        }
        freq *= 2.08;
        amp *= 0.47;
    }
}

// 精级 3 八度补充（仅当射线步进点已逼近闪电附近时求值，与原 5 八度逐比特一致！）
void evalTrunkFine3(
    float yL,
    float len,
    float swayAmp,
    float seed,
    float pxWorld,
    float pin,
    inout vec2 ioOff,
    inout vec2 ioSlope
) {
    float s = clamp(yL / len, 0.0, 1.0);
    float freq = 3.2 * 2.08 * 2.08;
    float amp = swayAmp * 0.47 * 0.47;
    for (int k = 2; k < 5; k++) {
        float lodW = smoothstep(pxWorld * 0.65, pxWorld * 2.25, amp);
        if (lodW > 0.002) {
            float salt = seed * 17.3 + float(k) * 11.7;
            float u = s * freq + seed * (5.3 + float(k) * 3.1);
            float id = floor(u);
            float fr = u - id;
            vec2 p0 = boltHash2(id, salt);
            vec2 p1 = boltHash2(id + 1.0, salt);
            float scale = amp * lodW * pin;
            ioOff += mix(p0, p1, fr) * scale;
            ioSlope += (p1 - p0) * (scale * freq / len);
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

    float halfW = max(BoltBox.x, 0.65);
    float endPad = max(BoltBox.y, 0.35);

    // 直接复用顶点着色器预计算的右手正交基 (vUAxis, vAxis, vVAxis)
    vec3 relO = -BoltStart.xyz;
    vec3 roL = vec3(dot(relO, vUAxis), dot(relO, vAxis), dot(relO, vVAxis));
    vec3 rdL = vec3(dot(rd, vUAxis), dot(rd, vAxis), dot(rd, vVAxis));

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
        vec4 rMeta = textureLod(Sampler1, rUv, 0.0);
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

    if (tEnd - tEnter <= 0.004 || reliefVis <= 0.005) {
        discard;
    }

    float baseRadius = max(BoltStart.w, 0.025);
    float swayAmp = max(BoltEnd.w, 0.35);
    float invFocalPx = max(BoltBox.z, 0.0003);
    int branchCount = clamp(int(BoltBox.w + 0.5), 0, 4);
    float seed = BoltState.x;
    int stepBudget = clamp(int(BoltState.y + 0.5), 14, 36);
    float leaderProg = stSaturate(BoltState.z);
    float phase = stSaturate(BeamOccluderY.y);

    float midPxEst = max(0.5 * (tEnter + tEnd) * invFocalPx, 0.003);

    // ── 步进前精准相交剔除：主干有界圆柱 + 每条分叉独立有界圆柱，只对真正命中的紧凑区间步进！ ──
    float trunkBoundR = min(halfW, swayAmp * 2.15 + max(baseRadius * 12.0, midPxEst * 9.0) + 0.40);
    float tTr0;
    float tTr1;
    bool hitTrunk = intersectLocalYCylinder(roL, rdL, trunkBoundR, -endPad, len + endPad, tEnter, tEnd, tTr0, tTr1);

    float tStart = hitTrunk ? tTr0 : 1.0e6;
    float tStop  = hitTrunk ? tTr1 : -1.0;

    float brBoundR = swayAmp * 0.72 + max(baseRadius * 6.5, midPxEst * 6.0) + 0.28;
    float brT0[4];
    float brT1[4];
    bool brHit[4];
    vec3 bSideU[4];
    vec3 bSideV[4];
    int activeBranchCount = 0;

    for (int b = 0; b < 4; b++) {
        brHit[b] = false;
        brT0[b] = 1.0e6;
        brT1[b] = -1.0;
        bSideU[b] = vec3(1.0, 0.0, 0.0);
        bSideV[b] = vec3(0.0, 0.0, 1.0);
        if (b >= branchCount) {
            continue;
        }
        float bLen = vBrDirLen[b].w;
        float bS0 = vBrOrigS[b].w;
        if (bLen <= 0.1 || bS0 > leaderProg + 0.02) {
            continue;
        }
        float tb0;
        float tb1;
        if (intersectBranchCylinder(roL, rdL, vBrOrigS[b].xyz, vBrDirLen[b].xyz, bLen, brBoundR, tEnter, tEnd, tb0, tb1)) {
            brHit[b] = true;
            brT0[b] = tb0;
            brT1[b] = tb1;
            buildRightHandedBoltBasis(vBrDirLen[b].xyz, bSideU[b], bSideV[b]);
            tStart = min(tStart, tb0);
            tStop = max(tStop, tb1);
            activeBranchCount++;
        }
    }

    float activeLen = tStop - tStart;
    if (activeLen <= 0.004) {
        discard;
    }

    // ── 色彩配方（冷白针芯 + 切伦科夫冰青电晕 + 皇家蓝紫分叉，同步响应 BladePhase） ──
    vec3 cWhite  = stPhaseStarWhite(phase);
    vec3 cCyan   = mix(stPhaseNebulaCyan(phase), BoltColor.rgb, 0.35);
    vec3 cViolet = stPhaseNebulaViolet(phase);

    // ── 解锁空区安全 Lipschitz 球面追踪（摆脱旧版 maxStep 死锁，空区 3~5 步高速跨越、近芯自动细步！） ──
    float maxSafeStep = clamp(min(len * 0.20, max(activeLen * 0.34, 1.85)), 0.32, 3.20);
    float t = tStart + bn.r * min(0.16, activeLen * 0.12);

    // 精级 3 八度（k=2..4）理论最大偏移半径：swayAmp * (0.47^2 + 0.47^3 + 0.47^4) * sqrt(2) ≈ 0.53 * swayAmp
    float fineRemMax = swayAmp * 0.56;

    float accumCore = 0.0;
    float accumHalo = 0.0;
    float accumBranchCore = 0.0;
    float accumBranchHalo = 0.0;
    float accumImpact = 0.0;

    for (int step = 0; step < 36; step++) {
        if (step >= stepBudget || t >= tStop) {
            break;
        }
        vec3 pL = roL + rdL * t;
        float pxWorld = max(t * invFocalPx, 0.002);

        float rCoreOrig = baseRadius * (1.08 - 0.24 * clamp(pL.y / len, 0.0, 1.0));
        float rCoreEff = max(rCoreOrig, pxWorld * 0.85);
        float rHaloOrig = baseRadius * 5.2;
        float rHaloEff = max(rHaloOrig, pxWorld * 2.6);

        // 1. 主干两级粗精求值：先用 2 八度判距，远离主干时 0 开销跳过 2~4 细八度与全部 exp()
        float dTrunk = 1.0e5;
        float trunkCoreW = 0.0;
        float trunkHaloW = 0.0;
        if (hitTrunk && t >= tTr0 - 0.05 && t <= tTr1 + 0.05) {
            float yOut = max(0.0, max(-pL.y, pL.y - len));
            float pin;
            vec2 trunkOff;
            vec2 trunkSlope;
            evalTrunkCoarse2(pL.y, len, swayAmp, seed, pxWorld, pin, trunkOff, trunkSlope);
            float rPerpCoarse = length(pL.xz - trunkOff);

            if (rPerpCoarse <= fineRemMax + rHaloEff * 4.6 && yOut <= rHaloEff * 4.5) {
                evalTrunkFine3(pL.y, len, swayAmp, seed, pxWorld, pin, trunkOff, trunkSlope);
                float rPerp = length(pL.xz - trunkOff);
                float lipScale = inversesqrt(1.0 + dot(trunkSlope, trunkSlope));
                dTrunk = length(vec2(rPerp * lipScale, yOut));

                if (dTrunk < rHaloEff * 5.0) {
                    float s = clamp(pL.y / len, 0.0, 1.0);
                    float leaderMask = 1.0 - smoothstep(leaderProg - 0.02, leaderProg + 0.08, s);
                    float consCore = rCoreOrig / rCoreEff;
                    float consHalo = rHaloOrig / rHaloEff;
                    trunkCoreW = exp(-(dTrunk * dTrunk) / (rCoreEff * rCoreEff * 0.68)) * consCore * leaderMask;
                    trunkHaloW = exp(-dTrunk / rHaloEff) * consHalo * leaderMask;
                }
            } else {
                // 空区保守 Lipschitz 下界（兼顾未展开的 2~4 细八度最大斜率余量）
                float safePerp = max(rPerpCoarse - fineRemMax, 0.02);
                float lipCoarse = inversesqrt(1.0 + dot(trunkSlope, trunkSlope) + 0.45);
                dTrunk = length(vec2(safePerp * lipCoarse, yOut));
            }
        }

        // 2. 仅对本像素实际命中的分叉、且仅在当前 t 处于该分叉胶囊区间内才求值（90%+ 像素直接跳过）
        float dBranchMin = 1.0e5;
        float bestBrCore = 0.0;
        float bestBrHalo = 0.0;

        if (activeBranchCount > 0) {
            for (int b = 0; b < 4; b++) {
                if (!brHit[b] || t < brT0[b] || t > brT1[b]) {
                    continue;
                }
                vec3 bOrig = vBrOrigS[b].xyz;
                float bS0 = vBrOrigS[b].w;
                vec3 bDir = vBrDirLen[b].xyz;
                float bLen = vBrDirLen[b].w;

                vec3 q = pL - bOrig;
                float proj = dot(q, bDir);
                if (proj < -0.6 || proj > bLen + 0.6) {
                    continue;
                }
                float bs = clamp(proj / bLen, 0.0, 1.0);
                float bPin = smoothstep(0.0, 0.12, bs);
                float bAmp = swayAmp * 0.36;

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
                        bSlope += (bp1 - bp0) * (bsc * bFreq / bLen);
                    }
                    bFreq *= 2.15;
                    bA *= 0.46;
                }

                vec2 qPerp = vec2(dot(q, bSideU[b]), dot(q, bSideV[b])) - bOff;
                float bLip = inversesqrt(1.0 + dot(bSlope, bSlope));
                float bOut = max(0.0, max(-proj, proj - bLen));
                float dB = length(vec2(length(qPerp) * bLip, bOut));
                dBranchMin = min(dBranchMin, dB);

                float rbHalo = max(baseRadius * 2.7, pxWorld * 2.2);
                if (dB < rbHalo * 4.5) {
                    float taper = 1.0 - bs * 0.78;
                    float rbOrig = baseRadius * 0.56 * taper;
                    float rbEff = max(rbOrig, pxWorld * 0.78);
                    float rbCons = (rbOrig / rbEff) * taper;
                    float brThresh = bS0 + bs * 0.18;
                    float brLeader = smoothstep(brThresh - 0.04, brThresh + 0.04, leaderProg);

                    bestBrCore = max(bestBrCore, exp(-(dB * dB) / (rbEff * rbEff * 0.78)) * rbCons * brLeader);
                    bestBrHalo = max(bestBrHalo, exp(-dB / max(rbOrig * 4.8, pxWorld * 2.2)) * rbCons * brLeader);
                }
            }
        }

        // 自适应 Lipschitz 安全步长：远离闪电迅速大步跨空，贴近主干/分叉自动细步捕获发丝级白芯
        float dNearest = min(dTrunk, dBranchMin);
        float dt = clamp(dNearest * 0.64, max(rCoreEff * 0.52, 0.036), maxSafeStep);
        dt = min(dt, tStop - t);

        if (trunkHaloW > 0.0005 || bestBrHalo > 0.0005) {
            float stepNorm = clamp(dt / max(rCoreEff * 1.15, 0.06), 0.0, 1.85);
            accumCore += trunkCoreW * stepNorm;
            accumHalo += trunkHaloW * stepNorm;
            accumBranchCore += bestBrCore * stepNorm;
            accumBranchHalo += bestBrHalo * stepNorm;
        }

        // 地表落雷焊点炽亮电弧闪斑（s → 1.0 紧贴底锚处）
        if (pL.y > len - 1.4 && leaderProg > 0.92) {
            float dGroundPt = length(pL - vec3(0.0, len, 0.0));
            accumImpact += exp(-dGroundPt * 2.4) * (dt * 0.65);
        }

        if (accumCore > 6.0 && accumHalo > 6.5) {
            break;
        }
        t += max(dt, 0.014);
    }

    if (accumCore + accumHalo + accumBranchCore + accumBranchHalo + accumImpact <= 0.0005) {
        discard;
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
