// 3D 天穹史瓦西黑洞吸积盘、双极喷流与屏幕/世界捕获逃逸光线场求值库（Step 9.2 自 st_blackhole.fsh 拆出，位于主着色器 uniform/in/out 声明之后原位引入）

// 吸积盘局部半厚 H(r)：ISCO 处紧致收薄、向外微微外展
float evalDiskScaleHeight(float r, float innerR, float outerR, float baseR) {
    float u = stSaturate((r - innerR) / max(outerR - innerR, 1.0e-3));
    return baseR * (0.062 + 0.056 * stSafePow(u, 1.18));
}

// 采样单点吸积盘体积介质（整数倍公共周期防剪切径向带 + 256² 带 Mip 脊噪声各向异性 textureLod + Novikov-Thorne + 三轨光能）
void evalDiskPoint(
    vec3 p,
    vec3 rayDir,
    vec3 ringU,
    vec3 ringV,
    vec3 ringNormal,
    float rs,
    float innerR,
    float outerR,
    float baseR,
    float energy,
    float fadeEnv,
    float hawkingPulse,
    float stepWeight,
    out vec3 outMainCol,
    out vec3 outSymEmit,
    out float outDopplerExcess,
    out float outOpticalDepth
) {
    outMainCol = vec3(0.0);
    outSymEmit = vec3(0.0);
    outDopplerExcess = 0.0;
    outOpticalDepth = 0.0;

    float px = dot(p, ringU);
    float py = dot(p, ringV);
    float r = sqrt(px * px + py * py);
    if (r <= innerR * 0.90 || r >= outerR) {
        return;
    }

    float uNorm = stSaturate((r - innerR) / max(outerR - innerR, 1.0e-3));
    float ang = stSafeAtan(py, px);

    // 1. 永不剪切撕裂的开普勒差速旋转：对数半径重叠离散带 + 公共周期 T_BASE = 3600s 整数倍谐波
    const float T_BASE = 3600.0;
    float logR = log(max(r / innerR, 1.0)) * 2.25;
    float band0 = floor(logR);
    float band1 = band0 + 1.0;
    float bandBlend = smoothstep(0.14, 0.86, fract(logR));

    float rRep0 = innerR * exp((band0 + 0.5) / 2.25);
    float rRep1 = innerR * exp((band1 + 0.5) / 2.25);
    float harm0 = max(1.0, floor(680.0 * stSafePow(innerR / max(rRep0, innerR), 1.5) + 0.5));
    float harm1 = max(1.0, floor(680.0 * stSafePow(innerR / max(rRep1, innerR), 1.5) + 0.5));
    float shift0 = fract(harm0 * (StTime / T_BASE)) * ST_TAU;
    float shift1 = fract(harm1 * (StTime / T_BASE)) * ST_TAU;

    float spiralTwist = log(max(r / innerR, 1.0)) * 0.44;
    vec2 uv0 = vec2(fract((ang - shift0) * (1.0 / ST_TAU) + spiralTwist), fract(logR * 0.52 + band0 * 0.29));
    vec2 uv1 = vec2(fract((ang - shift1) * (1.0 / ST_TAU) + spiralTwist), fract(logR * 0.52 + band1 * 0.29));

    // 2. 按盘面掠射余弦与步距显式计算各向异性 Mip 级别，杜绝大倾角俯视/平视噪点与摩尔纹
    float cosGraze = max(abs(dot(rayDir, ringNormal)), 0.085);
    float distScale = max((r / max(baseR, 0.1)) * 0.42, 0.35);
    float diskLod = clamp(log2(distScale / cosGraze) + 0.25, 0.0, 5.2);

    vec4 n0 = textureLod(DiskNoiseTex, uv0, diskLod);
    vec4 n1 = textureLod(DiskNoiseTex, uv1, diskLod);
    vec4 dn = mix(n0, n1, bandBlend);

    // 叠加轻微 3D Curl 旋度纵向翻涌，双开普勒环带同步按 bandBlend 插值，消除周期跳变
    float hLocal = dot(p, ringNormal) / max(evalDiskScaleHeight(r, innerR, outerR, baseR), 1.0e-3);
    float zVol = hLocal * 0.14 + StTime * 0.025;
    float curl0 = texture(Noise3D, vec3(uv0.x, uv0.y, zVol)).a;
    float curl1 = texture(Noise3D, vec3(uv1.x, uv1.y, zVol)).a;
    float curl3d = mix(curl0, curl1, bandBlend);

    // 预烘焙平方脊噪声 (dn.b) 驱动锐利炽热等离子磁丝，R/G 驱动云带基底，A 驱动细碎热斑
    float cloudBase = dn.r * 0.54 + dn.g * 0.28 + curl3d * 0.18;
    float filaments = dn.b;
    float hotKnots = dn.a * dn.b;
    float structure = smoothstep(0.14, 0.90, cloudBase * 0.52 + filaments * 0.62 + hotKnots * 0.34);

    // 3. Novikov-Thorne 归一化径向温谱 + 平滑内外缘衰减
    float ntTemp = stNovikovThorneTemp(r, innerR);
    float innerSoft = smoothstep(innerR * 0.90, innerR * 1.12, r);
    float outerSoft = 1.0 - smoothstep(0.54, 1.0, uNorm);
    float radialEnv = innerSoft * outerSoft * outerSoft;

    // 4. 开普勒相对论切向速度 + 多普勒聚束 + 引力红移
    float betaMag = clamp(sqrt(0.5 * rs / max(r - rs, rs * 0.52)), 0.06, 0.56);
    vec3 tangDir = normalize(-sin(ang) * ringU + cos(ang) * ringV);
    float gDoppler = stDopplerFactor(tangDir * betaMag, -rayDir);
    float gGrav = stGravitationalRedshift(r, rs);
    float gTotal = clamp(gDoppler * gGrav, 0.24, 2.85);

    // 结合 Novikov-Thorne 物理色温与 Planck-CIE 黑体 LUT（内脊炽热蓝白金、外缘深橘绯红）
    float baseKelvin = mix(2000.0, 17800.0, stSafePow(ntTemp, 0.72));
    baseKelvin += hotKnots * 4200.0 * ntTemp + hawkingPulse * 6500.0;
    vec3 bbCol = stSampleBlackbodyLut(Sampler2, baseKelvin * gTotal);

    // 极高温迎面区自然叠加切伦科夫冰青特征，高能相变期（CaptureMeta.y）提亮为星白青蓝（杜绝粉紫漂染）
    float approachCyan = smoothstep(1.38, 2.25, gDoppler) * ntTemp * 0.36;
    vec3 phaseAccent = mix(vec3(0.18, 0.90, 1.00), vec3(0.56, 0.95, 1.00), stSaturate(CaptureMeta.y) * 0.45);
    bbCol = mix(bbCol, phaseAccent, approachCyan);

    // 5. 三轨光能解耦（介质密度随 fadeEnv 同步衰减，使光深 tau 与辐射度同比归零，杜绝退场暗灰遮罩与 fadeEnv² 骤暗）：
    //    - 主显示清晰辐射（outMainCol → outColor.rgb，不进泛光，保丝状磁结构与高对比层次）
    //    - 常规对称泛光（outSymEmit → outEmissive.rgb，聚焦炽热高能区驱动 6 级对称双频泛光）
    //    - 超额多普勒聚束标量（outDopplerExcess → outEmissive.a，驱动零显存独立 1.65× DOPPLER_SIGMA 单侧镜头眩光）
    float density = radialEnv * (0.20 + 1.38 * structure) * stSaturate(fadeEnv);
    float tau = density * stepWeight * (1.28 / max(baseR, 0.1));
    float dopplerPower = stSafePow(gTotal, 2.65);
    float rawRadiant = density * dopplerPower * (0.35 + 1.55 * filaments + 0.75 * hotKnots) * energy * (stepWeight / max(baseR, 0.1));

    outMainCol = bbCol * (rawRadiant * 0.78);
    float hotHighlight = smoothstep(0.28, 0.92, ntTemp * 0.55 + filaments * 0.45 + hotKnots * 0.35);
    outSymEmit = bbCol * (rawRadiant * (0.68 + 0.95 * hotHighlight));
    float excessBeam = max(gDoppler - 1.16, 0.0);
    outDopplerExcess = excessBeam * excessBeam * stLuma(outSymEmit) * (0.85 + 0.75 * ntTemp);
    outOpticalDepth = tau;
}

// 对穿越厚吸积盘包络的射线弦段 [pPrev, pCur] 执行 erf/erfInv 高斯垂向重要性采样积分（零横纹切片）
void integrateDiskSegment(
    vec3 pPrev,
    vec3 pCur,
    vec3 rayDir,
    vec3 ringU,
    vec3 ringV,
    vec3 ringNormal,
    float rs,
    float innerR,
    float outerR,
    float baseR,
    float energy,
    float fadeEnv,
    float hawkingPulse,
    float blueJitter,
    int maxSubSamples,
    inout vec3 accumMainCol,
    inout vec3 accumSymEmit,
    inout float accumDoppler,
    inout float diskTrans,
    inout float bestHitT,
    vec3 relCam,
    float sceneT
) {
    vec3 pMid = 0.5 * (pPrev + pCur);
    float rMid = length(pMid - ringNormal * dot(pMid, ringNormal));
    if (rMid <= innerR * 0.86 || rMid >= outerR * 1.05 || diskTrans <= 0.015) {
        return;
    }

    float H = evalDiskScaleHeight(clamp(rMid, innerR, outerR), innerR, outerR, baseR);
    float envH = H * 2.60;
    float z0 = dot(pPrev, ringNormal);
    float z1 = dot(pCur, ringNormal);

    // 若整段都在盘体上下包络之外且未跨越中平面，立即跳过
    if ((z0 > envH && z1 > envH) || (z0 < -envH && z1 < -envH)) {
        return;
    }

    // 精确裁出落入 [-envH, +envH] 的参数子区间 [sA, sB] ⊂ [0, 1]
    float sA = 0.0;
    float sB = 1.0;
    float dz = z1 - z0;
    if (abs(dz) > 1.0e-5) {
        float tLo = (-envH - z0) / dz;
        float tHi = ( envH - z0) / dz;
        sA = max(0.0, min(tLo, tHi));
        sB = min(1.0, max(tLo, tHi));
        if (sB <= sA + 1.0e-4) {
            return;
        }
    }

    vec3 pA = mix(pPrev, pCur, sA);
    vec3 pB = mix(pPrev, pCur, sB);
    float hitDistA = length(pA - relCam);
    if (hitDistA >= sceneT) {
        return;
    }
    float hitDistB = length(pB - relCam);
    if (hitDistB > sceneT) {
        float clipFrac = stSaturate((sceneT - hitDistA) / max(hitDistB - hitDistA, 1.0e-4));
        pB = mix(pA, pB, clipFrac);
    }

    float segLen = length(pB - pA);
    if (segLen <= 1.0e-4) {
        return;
    }

    float zA = dot(pA, ringNormal);
    float zB = dot(pB, ringNormal);
    float dzSeg = zB - zA;
    float invSqrt2H = 0.70710678 / max(H, 1.0e-4);
    float vA = zA * invSqrt2H;
    float vB = zB * invSqrt2H;

    // 按穿段垂直跨度分配子样本数（1..12），匹配 BALANCED/CINEMATIC/ULTIMATE 的 10/16/24 子样预算
    float spanH = abs(dzSeg) / max(H, 1.0e-4);
    int subN = clamp(int(ceil(spanH * 1.45 + segLen / max(H * 2.2, 0.08))), 1, clamp(maxSubSamples / 2, 2, 12));
    bool useErfImportance = abs(dzSeg) > H * 0.06;

    float cA = useErfImportance ? stErf(vA) : 0.0;
    float cB = useErfImportance ? stErf(vB) : 0.0;
    float invSub = 1.0 / float(subN);
    // erf/erfInv 高斯垂向重要性采样解析雅可比常数：
    //   int exp(-v²) ds = (segLen / |dzSeg|) * sqrt(2)*H * (sqrt(pi)/2) * |cB - cA| * E[f(z_q)]
    //   其中 exp(v_q²) 与高斯密度 exp(-v_q²) 精确抵消，彻底零溢出、零切片！
    float erfWeightConst = useErfImportance
        ? (abs(cB - cA) * 0.5 * 1.253314137 * (1.41421356 * H) * (segLen / max(abs(dzSeg), 1.0e-4)) * invSub)
        : 0.0;

    for (int q = 0; q < 12; q++) {
        if (q >= subN || diskTrans <= 0.015) {
            break;
        }
        float uq = (float(q) + fract(blueJitter + float(q) * 0.61803399)) * invSub;
        float tPos;
        float sampleWeight;

        if (useErfImportance) {
            // 混合 80% erfInv 垂向高斯重要性采样 + 20% 均匀兜底
            float cq = mix(cA, cB, uq);
            float vq = stErfInv(cq);
            float zq = vq * (1.41421356 * H);
            tPos = stSaturate((zq - zA) / dzSeg);
            sampleWeight = erfWeightConst;
        } else {
            tPos = uq;
            float zq = mix(zA, zB, tPos);
            float vq = zq * invSqrt2H;
            sampleWeight = exp(-vq * vq) * segLen * invSub;
        }

        vec3 pq = mix(pA, pB, tPos);
        vec3 mainCol;
        vec3 symEmit;
        float dopplerEx;
        float tau;
        evalDiskPoint(
            pq, rayDir, ringU, ringV, ringNormal,
            rs, innerR, outerR, baseR, energy, fadeEnv, hawkingPulse, sampleWeight,
            mainCol, symEmit, dopplerEx, tau
        );
        if (tau > 1.0e-5) {
            float absorb = 1.0 - exp(-tau * 1.35);
            accumMainCol += mainCol * diskTrans;
            accumSymEmit += symEmit * diskTrans;
            accumDoppler += dopplerEx * diskTrans;
            diskTrans *= (1.0 - absorb * 0.88);
            bestHitT = min(bestHitT, length(pq - relCam));
        }
    }
}

// 螺旋磁场双极相对论喷流（沿 ±ringNormal，融合 64³ Curl-3D 噪声 + 迎面切伦科夫蓝移）
void evalBipolarJet(
    vec3 rayOrigin,
    vec3 rayDir,
    vec3 center,
    vec3 axis,
    vec3 ringU,
    vec3 ringV,
    float baseR,
    float jetStrength,
    float energy,
    float sceneT,
    float blueJitter,
    inout vec3 outJetEmit,
    inout float outJetDoppler
) {
    if (jetStrength <= 0.01 || energy <= 0.001) {
        return;
    }
    float jetLen = baseR * 5.8;
    float jetMaxR = baseR * 1.15;
    vec2 boundHit = stIntersectSphere(rayOrigin, rayDir, center, jetLen);
    if (boundHit.y <= 0.0 || boundHit.x >= sceneT) {
        return;
    }
    float t0 = max(0.0, boundHit.x);
    float t1 = min(boundHit.y, sceneT);
    if (t1 <= t0 + 0.05) {
        return;
    }

    const int JSTEPS = 10;
    float dt = (t1 - t0) / float(JSTEPS);
    float t = t0 + dt * blueJitter;
    for (int i = 0; i < JSTEPS; i++) {
        vec3 p = (rayOrigin + rayDir * t) - center;
        float h = dot(p, axis);
        float ah = abs(h);
        if (ah > baseR * 0.55 && ah < jetLen) {
            vec3 radial = p - axis * h;
            float r = length(radial);
            float hNorm = stSaturate((ah - baseR * 0.55) / max(jetLen - baseR * 0.55, 0.1));
            float coneR = mix(baseR * 0.14, jetMaxR * 0.52, stSafePow(hNorm, 0.82));
            if (r < coneR * 2.2) {
                float ang = stSafeAtan(dot(radial, ringV), dot(radial, ringU));
                float poleSign = (h >= 0.0) ? 1.0 : -1.0;
                // 螺旋磁力线双股缠绕
                float helixPhase = ang * 2.0 - poleSign * ah * (2.4 / max(baseR, 0.1)) + StTime * 4.2;
                float helixStrand = 0.45 + 0.55 * stSafePow(0.5 + 0.5 * cos(helixPhase), 2.0);

                vec3 nPos = vec3(p.x, p.y, p.z) / max(baseR * 2.2, 0.2) - axis * (poleSign * StTime * 0.55);
                vec4 n3 = texture(Noise3D, nPos);
                float coreProf = exp(-(r * r) / max(coneR * coneR * 0.55, 1.0e-4));
                float longEnv = smoothstep(0.0, 0.16, hNorm) * stSafePow(1.0 - hNorm, 1.65);

                // 朝向观测者的一侧喷流整体多普勒聚束蓝移至切伦科夫冰青白热，背离侧沉入纯正极夜深靛蓝
                vec3 jetDir = axis * poleSign;
                float gJet = stDopplerFactor(jetDir * 0.48, -rayDir);
                float jPhase = stSaturate(CaptureMeta.y);
                vec3 jetFar = mix(vec3(0.10, 0.24, 0.94), vec3(0.22, 0.36, 0.98), jPhase * 0.48);
                vec3 jetNear = mix(vec3(0.12, 0.92, 1.00), vec3(0.46, 0.95, 1.00), jPhase * 0.38);
                vec3 jetCol = mix(jetFar, jetNear, stSaturate((gJet - 0.65) * 0.95));
                jetCol = mix(jetCol, vec3(0.96, 0.99, 1.00), coreProf * 0.42);

                float dens = coreProf * longEnv * helixStrand * (0.40 + 0.60 * n3.a) * (dt / max(baseR, 0.1));
                vec3 contrib = jetCol * (dens * energy * jetStrength * stSafePow(gJet, 1.65) * 1.15);
                outJetEmit += contrib;
                outJetDoppler += max(gJet - 1.15, 0.0) * stLuma(contrib) * 0.45;
            }
        }
        t += dt;
    }
}

// 由深度缓冲精确还原相对 frame.camera 的三维世界相对坐标（保留 InvView 平移，在 View Bobbing 下与 BobOffset 严格同系）
vec3 reconstructSceneWorldRel(float depth, vec2 uv) {
    vec4 v = InvProj * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    float denom = abs(v.w) < 1.0e-5 ? (v.w < 0.0 ? -1.0e-5 : 1.0e-5) : v.w;
    vec3 vp = v.xyz / denom;
    return (InvView * vec4(vp, 1.0)).xyz;
}

// 投影相对相机 3D 点到屏幕 UV + 到真实光心 rayOrigin 的线性距离
bool projectToScreen(vec3 relPos, vec3 rayOrigin, out vec2 outUv, out float outDist) {
    vec4 clip = ViewProj * vec4(relPos, 1.0);
    if (clip.w <= 0.12) {
        outUv = vec2(-1.0);
        outDist = 1.0e6;
        return false;
    }
    outUv = (clip.xy / clip.w) * 0.5 + 0.5;
    outDist = length(relPos - rayOrigin);
    return outUv.x >= 0.002 && outUv.x <= 0.998 && outUv.y >= 0.002 && outUv.y <= 0.998;
}

// Tier 1: 实时活屏 SSR（12 步二次直尾 + 深度符号翻转 + 厚度护卫 + 6 步二分求精）
bool traceLiveScreenSsr(
    vec3 startRel,
    vec3 dir,
    vec3 rayOrigin,
    float maxTraceDist,
    float protectNearDist,
    out vec3 outColorLin,
    out vec2 outHitUv
) {
    outColorLin = vec3(0.0);
    outHitUv = texCoord;

    const int SSR_STEPS = 12;
    float tPrev = 0.0;
    float prevDiff = -1.0;
    bool hasPrev = false;

    for (int i = 1; i <= SSR_STEPS; i++) {
        float frac = float(i) / float(SSR_STEPS);
        float tCur = maxTraceDist * frac * frac;
        vec3 pCur = startRel + dir * tCur;
        vec2 uv;
        float rayDist;
        if (!projectToScreen(pCur, rayOrigin, uv, rayDist)) {
            hasPrev = false;
            tPrev = tCur;
            continue;
        }
        float dSample = texture(Sampler1, uv).r;
        float sceneD = (dSample >= 0.9999) ? 1.0e6 : length(reconstructSceneWorldRel(dSample, uv) - rayOrigin);
        float diff = rayDist - sceneD;

        if (dSample < 0.9999 && sceneD > protectNearDist && hasPrev && prevDiff <= 0.0 && diff > 0.0) {
            float stepLen = max(tCur - tPrev, 0.5);
            // 厚度护卫：避免细柱/悬空块背面被误认为实心厚墙
            if (diff < max(3.2, stepLen * 1.55)) {
                float lo = tPrev;
                float hi = tCur;
                vec2 bestUv = uv;
                for (int b = 0; b < 6; b++) {
                    float mid = 0.5 * (lo + hi);
                    vec3 pm = startRel + dir * mid;
                    vec2 mUv;
                    float mDist;
                    if (projectToScreen(pm, rayOrigin, mUv, mDist)) {
                        float mDepth = texture(Sampler1, mUv).r;
                        float mScene = (mDepth >= 0.9999) ? 1.0e6 : length(reconstructSceneWorldRel(mDepth, mUv) - rayOrigin);
                        if (mDepth < 0.9999 && mDist > mScene) {
                            hi = mid;
                            bestUv = mUv;
                        } else {
                            lo = mid;
                        }
                    } else {
                        lo = mid;
                    }
                }
                outHitUv = bestUv;
                outColorLin = max(stSanitize(texture(Sampler0, bestUv).rgb), vec3(0.0));
                return true;
            }
        }
        prevDiff = diff;
        hasPrev = true;
        tPrev = tCur;
    }
    return false;
}

// Tier 2: 3×2 世界捕获图集追踪（10 步 + 6 步二分 + 捕获命中点回投当前 ViewProj 升级高清实时 SceneColor）
bool traceWorldCaptureAtlas(
    vec3 startRel,
    vec3 dir,
    vec3 rayOrigin,
    out vec3 outColorLin,
    out float outEdgeFade
) {
    outColorLin = vec3(0.0);
    outEdgeFade = 0.0;
    if (CaptureMeta.z < 0.5 || CaptureCenter.w < 4.0) {
        return false;
    }

    float capRadius = CaptureCenter.w;
    float faceSize = CaptureMeta.x;
    vec3 capOrigin = CaptureCenter.xyz;

    // 射线起点转换到捕获中心坐标系，求与捕获球出口交点
    vec3 oCap = startRel - capOrigin;
    vec2 capSphere = stIntersectSphere(oCap, dir, vec3(0.0), capRadius);
    if (capSphere.y <= 0.05) {
        return false;
    }
    float tStart = max(0.0, capSphere.x);
    float tEnd = capSphere.y;
    if (tEnd <= tStart + 0.05) {
        return false;
    }

    const int CAP_STEPS = 14;
    float rStart = length(oCap + dir * tStart);
    float prevDiff = -60000.0;
    vec4 s0 = vec4(0.0, 0.0, 0.0, 60000.0);
    if (rStart >= 0.25) {
        s0 = stSampleCaptureAtlas(WorldCaptureTex, (oCap + dir * tStart) / rStart, faceSize);
        if (s0.a < 55000.0) {
            prevDiff = rStart - s0.a;
        }
    }

    float tPrev = tStart;
    bool hit = false;
    float hitLo = tStart;
    float hitHi = tEnd;
    vec4 hitSample = vec4(0.0);

    // 起点贴近表面（轻微渗入 <= 2.5m）直接锁定；若已深处障碍物背后阴影锥（prevDiff > 2.5）则不误判穿越
    if (prevDiff > 0.0 && prevDiff <= 2.5) {
        hit = true;
        hitLo = tStart;
        hitHi = tStart;
        hitSample = s0;
    }

    for (int i = 1; i <= CAP_STEPS && !hit; i++) {
        float frac = float(i) / float(CAP_STEPS);
        float tCur = mix(tStart, tEnd, frac * frac);
        float stepLen = max(tCur - tPrev, 0.05);
        vec3 pCap = oCap + dir * tCur;
        float rCap = length(pCap);
        if (rCap < 0.25) {
            tPrev = tCur;
            prevDiff = -60000.0;
            continue;
        }
        vec4 s = stSampleCaptureAtlas(WorldCaptureTex, pCap / rCap, faceSize);
        float curDiff = (s.a < 55000.0) ? (rCap - s.a) : -60000.0;
        float thickTol = max(4.0, min(18.0, stepLen * 1.65));
        // 穿越守卫 + 厚度上限：防止光线掠过柱体/树木后方进入背侧无穷投影阴影锥时被假命中截断
        if (prevDiff <= 0.0 && curDiff > 0.0 && curDiff <= thickTol) {
            hit = true;
            hitLo = tPrev;
            hitHi = tCur;
            hitSample = s;
            break;
        }
        tPrev = tCur;
        prevDiff = curDiff;
    }

    if (!hit) {
        return false;
    }

    // 6 步二分精确锁定捕获图集三维命中点
    if (hitHi > hitLo + 1.0e-3) {
        for (int b = 0; b < 6; b++) {
            float mid = 0.5 * (hitLo + hitHi);
            vec3 pm = oCap + dir * mid;
            float rm = length(pm);
            if (rm > 0.2) {
                vec4 sm = stSampleCaptureAtlas(WorldCaptureTex, pm / rm, faceSize);
                if (sm.a < 55000.0 && rm >= sm.a) {
                    hitHi = mid;
                    hitSample = sm;
                } else {
                    hitLo = mid;
                }
            } else {
                hitLo = mid;
            }
        }
    }

    vec3 hitPosCap = oCap + dir * hitHi;
    float hitDistCap = length(hitPosCap);
    // 二分残差复核：拒绝跨轮廓进入孤立物体背侧阴影锥导致的深度断裂假命中
    if (hitSample.a >= 55000.0 || abs(hitDistCap - hitSample.a) > 3.2) {
        return false;
    }
    vec3 hitPosRel = capOrigin + hitPosCap;

    // 捕获命中点回投当前帧 ViewProj：若正好落在实时屏可见区且深度一致，立即升级采样全分辨率高清 SceneColor！
    vec3 resolvedCol = max(hitSample.rgb, vec3(0.0));
    vec2 projUv;
    float projDist;
    if (projectToScreen(hitPosRel, rayOrigin, projUv, projDist)) {
        if (projUv.x >= 0.006 && projUv.x <= 0.994 && projUv.y >= 0.006 && projUv.y <= 0.994) {
            float liveDepth = texture(Sampler1, projUv).r;
            if (liveDepth < 0.9999) {
                float liveDist = length(reconstructSceneWorldRel(liveDepth, projUv) - rayOrigin);
                float tol = max(1.5, 0.025 * projDist);
                if (abs(projDist - liveDist) < tol) {
                    vec3 liveCol = max(stSanitize(texture(Sampler0, projUv).rgb), vec3(0.0));
                    // 靠近屏幕边缘平滑混合升级，避免硬边跳变
                    float edgeGuard = smoothstep(0.006, 0.04, min(min(projUv.x, 1.0 - projUv.x), min(projUv.y, 1.0 - projUv.y)));
                    resolvedCol = mix(resolvedCol, liveCol, edgeGuard);
                }
            }
        }
    }

    outColorLin = resolvedCol;
    outEdgeFade = 1.0 - smoothstep(capRadius * 0.78, capRadius * 0.99, hitDistCap);
    return outEdgeFade > 0.01;
}
