// =================================================================================================
// 星穹引擎 Step 9.7 D5 黑洞事件视界潜入奇观（r0 <= rs · Round 4 终极定稿：正立 1:1 圣典 × 丝绸天眼 × 棱柱黑曜圣殿）
//   - 严守 OpenGL 3.2 Core / GLSL 150：零嵌套 #moj_import、零保留字、分支内统一使用 textureLod 与传入 basePixAng
//   - 严守纯深空蓝青金白色板（0% 粉紫杂色）与「一半以上画面是极夜暗黑」四阶 HDR 纪律
//   - 仅当 InteriorMeta.y > 0.5（检测到整合包安装 Modern UI 且启用文本引擎）时渲染 360° 1:1 正立 3D 厚体挤出圣典铭文
// =================================================================================================

// 史瓦西视界内部精确解析拉伸固有深度积分：tau(rho) ∈ [0, 1]，越接近奇点 rho -> 0 越深
float stInteriorProperDepth(float rho) {
    float r = clamp(rho, 0.002, 1.0);
    float sr = sqrt(r);
    float term = sqrt(max(0.0, r * (1.0 - r)));
    return (0.5 * ST_PI - asin(clamp(sr, 0.0, 1.0)) + term) / (0.5 * ST_PI);
}

// 4D 超立方（Tesseract）双平面复旋转 + S³ 球极透视投影至黑洞圣殿中心局部 3D 坐标
vec3 stInteriorProject4D(vec4 p4, float t, float tidalStretch) {
    float a1 = t * 0.21;
    float a2 = t * 0.15 + 0.68;
    float a3 = t * 0.11 - 0.35;
    float c1 = cos(a1), s1 = sin(a1);
    float c2 = cos(a2), s2 = sin(a2);
    float c3 = cos(a3), s3 = sin(a3);

    vec2 xw = vec2(p4.x * c1 - p4.w * s1, p4.x * s1 + p4.w * c1);
    p4.x = xw.x; p4.w = xw.y;
    vec2 yz = vec2(p4.y * c2 - p4.z * s2, p4.y * s2 + p4.z * c2);
    p4.y = yz.x; p4.z = yz.y;
    vec2 zw = vec2(p4.z * c3 - p4.w * s3, p4.z * s3 + p4.w * c3);
    p4.z = zw.x; p4.w = zw.y;

    float persp = 1.38 / max(3.05 - p4.w, 0.65);
    vec3 p3 = p4.xyz * persp;
    float stretchY = 1.0 + 0.32 * tidalStretch;
    float squeezeXZ = inversesqrt(stretchY);
    return vec3(p3.x * squeezeXZ, p3.y * stretchY, p3.z * squeezeXZ);
}

// 射线与 3D 线段精确最近距离（返回 vec2(垂直距离, 沿射线参数 t)）
vec2 stInteriorRaySegDist(vec3 ro, vec3 rd, vec3 a, vec3 b) {
    vec3 ba = b - a;
    vec3 oa = ro - a;
    float dBa = dot(rd, ba);
    float ba2 = max(dot(ba, ba), 1.0e-6);
    float denom = max(ba2 - dBa * dBa, 1.0e-5);
    float dOa = dot(rd, oa);
    float baOa = dot(ba, oa);

    float s = clamp((baOa - dBa * dOa) / denom, 0.0, 1.0);
    float t = max(0.0, s * dBa - dOa);
    return vec2(length((ro + rd * t) - (a + ba * s)), t);
}

// 16 点顶部逃逸锥吸积盘面积光积分（含多普勒迎面切伦科夫冰青 / 退行熔炼星金 + 奇点暗核球面阴影遮挡）
vec3 stEvalInteriorDiskAreaLight(
    vec3 pos,
    vec3 normal,
    vec3 viewDir,
    vec3 coneAxis,
    vec3 coneU,
    vec3 coneV,
    float roughness,
    vec3 metalTint,
    float time
) {
    vec3 accum = vec3(0.0);
    float rCone = 3.5;
    float hCone = 5.2;
    float r2 = roughness * roughness;
    float specExp = mix(112.0, 16.0, clamp(r2, 0.0, 1.0));
    float spin = time * 0.38;

    for (int i = 0; i < 16; i++) {
        float ang = (float(i) / 16.0) * ST_TAU + spin;
        vec3 lightPos = coneAxis * hCone + (coneU * cos(ang) + coneV * sin(ang)) * rCone;
        vec3 toL = lightPos - pos;
        float dist = max(length(toL), 0.35);
        vec3 lDir = toL / dist;

        // 中心奇点暗核球面软阴影遮挡
        vec3 toSing = -pos;
        float proj = dot(toSing, lDir);
        float shadow = 1.0;
        if (proj > 0.0 && proj < dist) {
            float perp = length(toSing - lDir * proj);
            shadow = smoothstep(0.42, 0.92, perp);
        }

        // 迎面切伦科夫冰青 / 退行熔炼星金双色多普勒面积光（偏向冷冽高对比星海金属感）
        float doppler = 0.5 + 0.5 * sin(ang - 0.55);
        vec3 lightCol = mix(vec3(1.06, 0.72, 0.30), vec3(0.32, 0.88, 1.22), doppler * 0.82 + 0.18);
        float atten = shadow / (1.0 + 0.068 * dist * dist);

        float ndl = max(dot(normal, lDir), 0.0);
        vec3 hVec = normalize(lDir + viewDir);
        float ndh = max(dot(normal, hVec), 0.0);
        float spec = pow(ndh, specExp) * (0.38 + 0.62 * (1.0 - roughness));

        accum += lightCol * atten * (metalTint * (ndl * 0.52) + mix(vec3(0.62, 0.92, 1.08), metalTint, 0.38) * spec * 1.75);
    }
    return accum * (1.0 / 16.0);
}

// 顶部相对论「后视逃逸锥」宇宙天眼 + 极锐爱因斯坦色散边环（双八度旋流抗棋盘斑点）
void stEvalInteriorEscapeCone(
    vec3 rdWorld,
    vec3 upOut,
    vec3 coneU,
    vec3 coneV,
    float rho,
    float properDepth,
    float time,
    float basePixAng,
    float nightOv,
    float bhPhase,
    out vec3 outColor,
    out vec3 outEmit,
    out float outDoppler,
    out float outConeMask
) {
    outColor = vec3(0.0);
    outEmit = vec3(0.0);
    outDoppler = 0.0;

    float coneCos = mix(0.34, 0.80, clamp(1.0 - rho, 0.0, 1.0));
    float mu = dot(rdWorld, upOut);
    float edgeFeather = max(basePixAng * 2.0, 0.0055);
    outConeMask = smoothstep(coneCos - edgeFeather, coneCos + edgeFeather * 1.10, mu);

    float azim = atan(dot(rdWorld, coneV), dot(rdWorld, coneU));
    float diskSweep = 0.5 + 0.5 * sin(azim - time * 0.58);
    float diskFine = 0.5 + 0.5 * sin(azim * 5.0 + time * 1.10);

    // 极锐爱因斯坦视界天窗光环（纯深空冰青 × 炽白 × 克制星金）
    float ringDist = abs(mu - coneCos);
    float ringCore = exp(-pow(ringDist / max(edgeFeather * 0.92, 0.0040), 2.0));
    float ringTight = exp(-ringDist / max(0.016 * (1.0 - 0.30 * properDepth), 0.007));
    float ringOuter = exp(-ringDist / 0.048) * smoothstep(coneCos + 0.01, coneCos - 0.02, mu);

    vec3 rimCol = mix(vec3(0.22, 0.84, 1.18), vec3(1.12, 0.80, 0.34), smoothstep(0.55, 0.98, 1.0 - diskSweep) * 0.52);
    vec3 ringEnergy = mix(rimCol, vec3(0.92, 0.98, 1.04), 0.48) * ringCore * (1.28 + 0.52 * properDepth);
    ringEnergy += rimCol * ringTight * (0.26 + 0.14 * diskFine) + vec3(0.05, 0.24, 0.58) * ringOuter * 0.20;
    outColor += ringEnergy * 0.45;
    outEmit += ringEnergy * 0.56;
    outDoppler += ringCore * (0.25 + 0.75 * diskSweep) * 0.90;

    if (outConeMask > 0.002) {
        float tNorm = clamp((mu - coneCos) / max(1.0 - coneCos, 0.08), 0.0, 1.0);
        float extTheta = acos(clamp(1.0 - (1.0 - tNorm) * (1.0 - tNorm) * 1.75, -0.95, 1.0));
        float swirlAzim = azim + (1.0 - tNorm) * (0.55 + 0.82 * properDepth) + time * 0.035;
        vec3 extDir = normalize(upOut * cos(extTheta) + (coneU * cos(swirlAzim) + coneV * sin(swirlAzim)) * sin(extTheta));

        // 外部深空：深邃银河暗尘 + 旋涡星系 + 针尖蓝移星群
        float dustTrans = 1.0;
        vec3 skyCol = vec3(0.002, 0.006, 0.018);
        skyCol += stMilkyWayTex(extDir, time, Noise3D, dustTrans) * 0.88;
        skyCol += stSpiralGalaxy(extDir, normalize(upOut * 0.65 + coneU * 0.76), coneV, 0.18, 5.4, vec3(0.95, 0.92, 0.84), vec3(0.18, 0.76, 1.05)) * 0.85;
        skyCol += stStarfieldLut(extDir, time, max(basePixAng * (1.05 + 1.35 * (1.0 - tNorm)), 0.0010), Sampler2) * 1.15;

        if (CaptureMeta.z > 0.5) {
            vec4 cap = stSampleCaptureAtlas(WorldCaptureTex, extDir, CaptureMeta.x);
            if (cap.a < 55000.0) {
                float worldBand = smoothstep(0.0, 0.38, 1.0 - tNorm) * (1.0 - 0.55 * nightOv);
                skyCol = mix(skyCol, max(cap.rgb, vec3(0.0)) * 0.85, worldBand * 0.52);
            }
        }

        // 双八度切向等离子体磁丝旋流（方位角乘数严格取整数 2.0 / 4.0，跨越 ±PI 零接缝；直采 DiskNoiseTex.b/.a 脊丝）
        float innerRimBand = exp(-pow((tNorm - 0.085) / 0.068, 2.0));
        float midSwirlBand = exp(-pow((tNorm - 0.22) / 0.14, 2.0)) * 0.45;
        vec2 diskUvA = vec2(swirlAzim * (2.0 / ST_TAU) - time * 0.075, log(max(tNorm + 0.06, 0.06)) * 0.85 + 0.14 * sin(swirlAzim * 2.0));
        vec2 diskUvB = vec2(swirlAzim * (4.0 / ST_TAU) - time * 0.135, log(max(tNorm + 0.05, 0.05)) * 1.45 - 0.11 * cos(swirlAzim * 3.0));
        vec4 dnA = textureLod(DiskNoiseTex, fract(diskUvA), 0.0);
        vec4 dnB = textureLod(DiskNoiseTex, fract(diskUvB), 0.0);
        float silkRidge = clamp(dnA.b * 0.58 + dnB.b * 0.30 + dnB.a * 0.22, 0.0, 1.0);
        float silkFil = pow(smoothstep(0.18, 0.92, silkRidge), 1.38);

        vec3 accCol = mix(vec3(1.16, 0.72, 0.24), vec3(0.18, 0.84, 1.24), 0.44 + 0.56 * diskSweep);
        vec3 diskArc = accCol * (innerRimBand + midSwirlBand) * (0.14 + 0.94 * silkFil) * (0.85 + 0.25 * bhPhase);

        // 史瓦西内部引力蓝移
        float blueShiftG = 1.08 + 0.42 * properDepth + 0.16 * (1.0 - tNorm);
        vec3 shiftedSky = stDopplerSpectralShift3Band(skyCol + diskArc * 0.44, blueShiftG);

        float limbBoost = 0.70 + 0.30 * pow(1.0 - tNorm, 2.0);
        vec3 finalCone = shiftedSky * limbBoost * outConeMask;
        outColor += finalCone * 0.84;
        outEmit += (finalCone * 0.20 + diskArc * outConeMask * 0.46);
        outDoppler += innerRimBand * outConeMask * diskSweep * 0.62;
    }
}

// 精确 Lipschitz 安全的「八方斜切黑曜星穹巨碑柱阵 × 高悬黑曜镶金薄刃双穹环」SDF
float stInteriorSanctumSdf(vec3 p, float time, out int outMatId) {
    // 1. 远景 8 尊刀削棱角黑曜方尖巨碑（旋转半扇区 22.5° 避让正中主轴，向两端自然收尖无平头棒感）
    float rXZ = length(p.xz);
    float ang = atan(p.z, p.x);
    float sector = ST_TAU / 8.0;
    float foldAng = mod(ang, sector) - 0.5 * sector;
    vec3 q = vec3(cos(foldAng) * rXZ, p.y, sin(foldAng) * rXZ);

    float taper = clamp(1.0 - 0.16 * abs(p.y), 0.35, 1.0);
    float pillarR = 4.65 + 0.14 * p.y * p.y * 0.28;
    vec3 pBox = q - vec3(pillarR, 0.0, 0.0);
    // 锐利切角八面棱柱（小倒角 0.008 凸显黑曜巨石锋利棱面）
    vec3 bHalf = vec3(0.24 * taper, 4.15, 0.14 * taper);
    vec3 dVec = abs(pBox) - bHalf;
    float dBox = length(max(dVec, vec3(0.0))) + min(max(dVec.x, max(dVec.y, dVec.z)), 0.0) - 0.008;
    float dChamfer = (abs(pBox.x) * 0.78 + abs(pBox.z) * 1.15 - 0.25 * taper) * 0.72;
    float dPillar = max(dBox, dChamfer);

    // 2. 高悬与下沉的精密黑曜镶金薄刃双穹环（稳居 y = ±2.18 / R = 3.75 & 3.30，不侵入近景）
    float tiltA = 0.11;
    float ca = cos(tiltA), sa = sin(tiltA);
    vec3 pTop = vec3(p.x, (p.y - 2.18) * ca - p.z * sa, (p.y - 2.18) * sa + p.z * ca);
    vec2 ringTop2 = abs(vec2(length(pTop.xz) - 3.75, pTop.y)) - vec2(0.088, 0.013);
    float dTopRing = length(max(ringTop2, vec2(0.0))) + min(max(ringTop2.x, ringTop2.y), 0.0) - 0.003;

    vec3 pBot = vec3(p.x * ca - (p.y + 2.18) * sa, p.x * sa + (p.y + 2.18) * ca, p.z);
    vec2 ringBot2 = abs(vec2(length(pBot.xz) - 3.30, pBot.y)) - vec2(0.075, 0.011);
    float dBotRing = length(max(ringBot2, vec2(0.0))) + min(max(ringBot2.x, ringBot2.y), 0.0) - 0.003;

    float dRings = min(dTopRing, dBotRing);
    if (dRings < dPillar) {
        outMatId = 2; // 黑曜镶星金薄刃穹环
        return dRings;
    }
    outMatId = 1; // 极夜黑曜棱柱巨碑
    return dPillar;
}

vec3 stInteriorSanctumNormal(vec3 p, float time) {
    int dummy;
    const vec2 e = vec2(0.008, -0.008);
    return normalize(
        e.xyy * stInteriorSanctumSdf(p + e.xyy, time, dummy) +
        e.yyx * stInteriorSanctumSdf(p + e.yyx, time, dummy) +
        e.yxy * stInteriorSanctumSdf(p + e.yxy, time, dummy) +
        e.xxx * stInteriorSanctumSdf(p + e.xxx, time, dummy)
    );
}

// 渲染中心悬浮高维 4D 旋转超立方（精细激光棱线 + 高对比针尖节点）
void stEvalInteriorTesseract4D(
    vec3 roLocal,
    vec3 rdLocal,
    float maxT,
    float time,
    float tidalStretch,
    float basePixAng,
    inout vec3 col,
    inout vec3 emit
) {
    vec2 sp = stIntersectSphere(roLocal, rdLocal, vec3(0.0), 1.25);
    if (sp.y <= 0.0 || sp.x > maxT) {
        return;
    }

    vec3 verts[16];
    for (int i = 0; i < 16; i++) {
        vec4 v4 = vec4(
            ((i & 1) != 0) ? 1.0 : -1.0,
            ((i & 2) != 0) ? 1.0 : -1.0,
            ((i & 4) != 0) ? 1.0 : -1.0,
            ((i & 8) != 0) ? 1.0 : -1.0
        ) * 0.34;
        verts[i] = stInteriorProject4D(v4, time, tidalStretch);
    }

    vec3 edgeGlow = vec3(0.0);
    vec3 nodeGlow = vec3(0.0);

    for (int i = 0; i < 16; i++) {
        vec3 toV = verts[i] - roLocal;
        float tv = dot(toV, rdLocal);
        if (tv > 0.18 && tv < maxT) {
            float dv = length(toV - rdLocal * tv);
            float rNode = max(0.0064, tv * basePixAng * 0.92);
            float nCore = exp(-pow(dv / rNode, 2.0));
            float nodeNearDamp = smoothstep(0.18, 0.52, tv);
            vec3 nCol = ((i & 8) != 0) ? vec3(1.12, 0.84, 0.38) : vec3(0.36, 0.92, 1.16);
            nodeGlow += nCol * nCore * 0.58 * nodeNearDamp;
        }

        for (int bit = 0; bit < 4; bit++) {
            int mask = 1 << bit;
            if ((i & mask) == 0) {
                int j = i | mask;
                vec2 seg = stInteriorRaySegDist(roLocal, rdLocal, verts[i], verts[j]);
                if (seg.y > 0.18 && seg.y < maxT) {
                    float wPx = max(0.0036, seg.y * basePixAng * 0.70);
                    float core = exp(-pow(seg.x / wPx, 2.0));
                    float halo = exp(-seg.x / (wPx * 2.2)) * 0.085;
                    vec3 lCol = (bit == 3)
                        ? vec3(1.08, 0.78, 0.34)
                        : (((i & 8) != 0) ? vec3(0.24, 0.86, 1.14) : vec3(0.18, 0.46, 0.98));
                    float nearDamp = smoothstep(0.18, 0.52, seg.y);
                    float energyComp = clamp(0.0066 / wPx, 0.34, 1.0) * nearDamp;
                    edgeGlow += lCol * (core * 0.90 + halo) * energyComp;
                }
            }
        }
    }

    vec3 clampedEdge = edgeGlow / (1.0 + edgeGlow * 0.68);
    col += clampedEdge * 0.32 + nodeGlow * 0.22;
    emit += clampedEdge * 0.64 + nodeGlow * 0.82;
}

// 360° 双对称正立 3D 立体挤出终焉圣典铭文（14 步精确 3D SDF 厚体 + 16 点吸积盘面积光 + 径向潮汐拉伸）
void stTraceInteriorInscriptionBand(
    vec3 roLocal,
    vec3 rdLocal,
    float maxT,
    float cylRadius,
    float halfThick,
    float bandYCenter,
    float bandHalfHeight,
    float repeatCount,
    float fillRatio,
    float rotOffset,
    float slotVMin,
    float slotVMax,
    float tidalStretch,
    vec3 coneAxisLocal,
    vec3 coneULocal,
    vec3 coneVLocal,
    float time,
    inout float bestHitDist,
    inout vec3 hitColor,
    inout vec3 hitEmit,
    inout float hitAlpha
) {
    float rOut = cylRadius + halfThick;
    float rIn = max(0.15, cylRadius - halfThick);
    float a = dot(rdLocal.xz, rdLocal.xz);
    if (a < 1.0e-6) {
        return;
    }
    float b = dot(roLocal.xz, rdLocal.xz);
    float cOut = dot(roLocal.xz, roLocal.xz) - rOut * rOut;
    float discOut = b * b - a * cOut;
    if (discOut < 0.0) {
        return;
    }
    float sqOut = sqrt(discOut);
    float tOut0 = (-b - sqOut) / a;
    float tOut1 = (-b + sqOut) / a;
    if (tOut1 <= 0.04 || tOut0 >= min(maxT, bestHitDist)) {
        return;
    }

    float cIn = dot(roLocal.xz, roLocal.xz) - rIn * rIn;
    float discIn = b * b - a * cIn;
    float segStart[2];
    float segEnd[2];
    int segCount = 0;

    if (discIn > 0.0) {
        float sqIn = sqrt(discIn);
        float tIn0 = (-b - sqIn) / a;
        float tIn1 = (-b + sqIn) / a;
        if (tIn0 > tOut0 && tIn0 > 0.04) {
            segStart[segCount] = max(0.04, tOut0);
            segEnd[segCount] = min(min(maxT, bestHitDist), tIn0);
            if (segEnd[segCount] > segStart[segCount]) segCount++;
        }
        if (tOut1 > tIn1 && tOut1 > 0.04) {
            segStart[segCount] = max(0.04, tIn1);
            segEnd[segCount] = min(min(maxT, bestHitDist), tOut1);
            if (segEnd[segCount] > segStart[segCount]) segCount++;
        }
    } else {
        segStart[0] = max(0.04, tOut0);
        segEnd[0] = min(min(maxT, bestHitDist), tOut1);
        if (segEnd[0] > segStart[0]) segCount = 1;
    }

    float sectorSpan = ST_TAU / max(repeatCount, 1.0);
    float activeSpan = sectorSpan * clamp(fillRatio, 0.35, 0.94);

    for (int sIdx = 0; sIdx < 2; sIdx++) {
        if (sIdx >= segCount) break;
        float t0 = segStart[sIdx];
        float t1 = segEnd[sIdx];

        float y0 = roLocal.y + rdLocal.y * t0;
        float y1 = roLocal.y + rdLocal.y * t1;
        if (max(y0, y1) < bandYCenter - bandHalfHeight * 1.55 || min(y0, y1) > bandYCenter + bandHalfHeight * 1.55) {
            continue;
        }

        const int STEPS = 14;
        float dt = (t1 - t0) / float(STEPS);
        float prevSdf = -1.0;

        for (int st = 0; st <= STEPS; st++) {
            float tCur = t0 + dt * float(st);
            if (tCur >= bestHitDist) break;

            vec3 p = roLocal + rdLocal * tCur;
            float rCur = length(p.xz);
            // 严格右手系(X, Y_up, Z=X×Y)下：站于环内向外看，向右移动等价于 atan(z, x) 递增（+angLocal），中英文 100% 从左至右正读！
            float angRaw = atan(p.z, p.x) - rotOffset;
            float angLocal = mod(angRaw + 0.5 * sectorSpan, sectorSpan) - 0.5 * sectorSpan;
            float u = 0.5 + angLocal / activeSpan;

            // 径向潮汐拉伸：靠近奇点时下缘向心拉长并泛起熔金光丝
            float dy = (p.y - bandYCenter) / max(bandHalfHeight, 0.05);
            float downMask = smoothstep(0.18, -1.05, dy);
            float stretchY = dy / (1.0 + tidalStretch * (0.16 + 0.46 * downMask));
            float twistU = u + tidalStretch * 0.020 * downMask * sin(u * 10.0 + time * 0.65);
            float vLocal = 0.5 + 0.5 * stretchY;

            if (twistU <= 0.02 || twistU >= 0.98 || vLocal <= 0.02 || vLocal >= 0.98) {
                prevSdf = -1.0;
                continue;
            }

            float vAtlas = mix(slotVMin, slotVMax, vLocal);
            vec4 texSample = textureLod(InscriptionTex, vec2(twistU, vAtlas), 0.0);

            float zFrac = clamp((rCur - cylRadius) / max(halfThick, 0.005), -1.0, 1.0);
            float bevelInset = pow(abs(zFrac), 4.0) * 0.045;
            float sdfVal = (texSample.g - 0.5) - bevelInset;

            if (sdfVal > 0.0) {
                bool frontCap = (st == 0) || (prevSdf < -0.5);
                vec3 radOut = normalize(vec3(p.x, 0.0, p.z));
                vec3 faceN = (dot(radOut, rdLocal) > 0.0) ? -radOut : radOut;
                // 切向轴严格对齐 +u（即 atan(z,x) 递增方向 = (-sin, 0, cos) = (-radOut.z, 0, radOut.x)）
                vec3 tangU = normalize(vec3(-radOut.z, 0.0, radOut.x));
                vec3 tangV = vec3(0.0, 1.0, 0.0);

                vec2 n2d = normalize(texSample.ba * 2.0 - 1.0 + vec2(1.0e-4, 0.0));
                vec3 wallN = normalize(tangU * n2d.x + tangV * n2d.y);
                float edgeProximity = 1.0 - smoothstep(0.0, 0.078, sdfVal);
                vec3 surfN = frontCap
                    ? normalize(mix(faceN, wallN, edgeProximity * 0.70))
                    : normalize(mix(wallN, faceN, 0.14));

                // 16 点逃逸锥吸积盘面积光金属反射：正面深幽星铁泛冰青高光，倒角与厚壁炽耀熔炼星金！
                vec3 metalBase = frontCap ? vec3(0.07, 0.16, 0.30) : vec3(1.04, 0.74, 0.28);
                float rough = frontCap ? 0.15 : 0.26;
                vec3 areaLit = stEvalInteriorDiskAreaLight(
                    p, surfN, -rdLocal,
                    coneAxisLocal, coneULocal, coneVLocal,
                    rough, metalBase, time
                );

                float fres = pow(1.0 - max(dot(surfN, -rdLocal), 0.0), 3.0);
                vec3 bevelCol = mix(vec3(0.32, 0.94, 1.22), vec3(1.20, 0.84, 0.34), frontCap ? (0.35 + 0.60 * edgeProximity) : 0.92);
                vec3 bodyCol = areaLit * (frontCap ? 1.55 : 1.28) + metalBase * 0.10;
                vec3 selfEmit = bevelCol * (frontCap ? (edgeProximity * 0.96 + fres * 0.42 + 0.16 * texSample.r) : (0.64 + fres * 0.65));

                float spagGlow = tidalStretch * downMask * (0.40 + 0.60 * edgeProximity);
                selfEmit += vec3(1.16, 0.80, 0.32) * spagGlow * 0.74;

                float edgeAlpha = smoothstep(0.0, 0.022, sdfVal + (frontCap ? 0.022 : 0.012));
                bestHitDist = tCur;
                hitColor = bodyCol;
                hitEmit = selfEmit;
                hitAlpha = clamp(edgeAlpha, 0.0, 1.0);
                return;
            }
            prevSdf = sdfVal;
        }
    }
}

// 视界内部奇观主入口（r0 <= 1.14 * rs 时由 st_blackhole.fsh 调用）
void stRenderBlackHoleInterior(
    vec3 relCam,
    vec3 rdWorld,
    vec3 ringU,
    vec3 ringV,
    vec3 ringNormal,
    float rs,
    float energy,
    float fadeEnv,
    float time,
    float basePixAng,
    float nightOv,
    float bhPhase,
    vec4 bn,
    out vec3 outRgb,
    out vec3 outEmit,
    out float outDoppler,
    out float outHitT
) {
    float r0 = length(relCam);
    float rho = clamp(r0 / max(rs, 1.0e-4), 0.015, 1.15);
    float properDepth = stInteriorProperDepth(rho);
    float tidalStretch = smoothstep(0.95, 0.12, rho);

    vec3 upOut = (r0 > 1.0e-3) ? (relCam / r0) : ringNormal;
    vec3 downSing = -upOut;
    vec3 coneU;
    vec3 coneV;
    stSafeOrthoBasis(upOut, coneU, coneV);

    // 显式构造严格右手系局部圣殿基：(X = basisX, Y = ringNormal, Z = cross(basisX, ringNormal))，保证 3D 铭文手性绝对稳定不镜像！
    vec3 basisY = ringNormal;
    vec3 basisX = ringU;
    vec3 basisZ = normalize(cross(basisX, basisY));

    vec3 roLocal = vec3(dot(relCam, basisX), dot(relCam, basisY), dot(relCam, basisZ)) / max(rs, 1.0e-4);
    vec3 rdLocal = normalize(vec3(dot(rdWorld, basisX), dot(rdWorld, basisY), dot(rdWorld, basisZ)));
    vec3 coneAxisLocal = normalize(vec3(dot(upOut, basisX), dot(upOut, basisY), dot(upOut, basisZ)));
    vec3 coneULocal = normalize(vec3(dot(coneU, basisX), dot(coneU, basisY), dot(coneU, basisZ)));
    vec3 coneVLocal = normalize(vec3(dot(coneV, basisX), dot(coneV, basisY), dot(coneV, basisZ)));

    // ── 1. 极夜墨黑深靛基底 + 顶部相对论「后视逃逸锥」宇宙天眼 ──
    vec3 col = vec3(0.0012, 0.0028, 0.0095);
    vec3 emit = vec3(0.0);
    float doppler = 0.0;

    vec3 coneCol;
    vec3 coneEmit;
    float coneDoppler;
    float coneMask;
    stEvalInteriorEscapeCone(
        rdWorld, upOut, coneU, coneV, rho, properDepth, time, basePixAng, nightOv, bhPhase,
        coneCol, coneEmit, coneDoppler, coneMask
    );
    col += coneCol;
    emit += coneEmit;
    doppler += coneDoppler;

    // ── 2. 逃逸锥外：无斑点双八度暗潮星雾 + 极细非欧星轨 + 锋利高对比奇点深渊 ──
    float outsideCone = 1.0 - coneMask;
    if (outsideCone > 0.005) {
        float lat = asin(clamp(dot(rdWorld, upOut), -1.0, 1.0));
        float lon = atan(dot(rdWorld, coneV), dot(rdWorld, coneU));
        float flowPhase = lat * 4.2 + time * 0.35 + properDepth * 2.0;

        float merDist = abs(fract((lon / ST_TAU) * 24.0 + 0.08 * sin(flowPhase)) - 0.5) * 2.0;
        float merLine = exp(-pow(merDist / max(basePixAng * 9.0, 0.015), 2.0));
        float parDist = abs(fract((lat / ST_PI + 0.5) * 14.0 - time * 0.06) - 0.5) * 2.0;
        float parLine = exp(-pow(parDist / max(basePixAng * 10.0, 0.017), 2.0));

        // 3D 世界方向双八度非周期 FBM 采样（采 Noise3D.r/.b 周期梯度云雾，柔和极夜深海暗流）
        vec3 pFlow1 = rdWorld * 0.72 + upOut * (-time * 0.026);
        vec3 pFlow2 = (rdWorld * mat3(0.80, 0.60, 0.0, -0.60, 0.80, 0.0, 0.0, 0.0, 1.0)) * 1.85 + upOut * (-time * 0.055);
        vec4 nf1 = textureLod(Noise3D, fract(pFlow1 + 0.5), 0.0);
        vec4 nf2 = textureLod(Noise3D, fract(pFlow2 + 0.5), 0.0);
        float fbm = nf1.b * 0.58 + nf2.r * 0.42;
        float strand = pow(smoothstep(0.46, 0.88, fbm), 2.0);
        vec3 deepTint = mix(vec3(0.008, 0.036, 0.13), vec3(0.028, 0.22, 0.44), nf2.g);
        col += deepTint * strand * 0.22 * outsideCone;

        vec3 bgStars = stStarfieldLut(rdWorld, time * 0.7, max(basePixAng * 1.10, 0.0011), Sampler2) * 0.32;
        col += bgStars * outsideCone;
        emit += vec3(0.10, 0.44, 0.78) * (merLine * 0.048 + parLine * 0.028) * (0.35 + 0.65 * fbm) * outsideCone;

        // 下方奇点引力喉渊：高对比漆黑核心 + 锐利星金/冰青螺旋吸光锋环
        float muDown = dot(rdWorld, downSing);
        float singCore = smoothstep(0.968 - 0.015 * properDepth, 0.992, muDown);
        float rimZone = smoothstep(0.84, 0.968, muDown) * (1.0 - singCore);
        float spiralAng = lon * 3.0 + pow(max(0.0, 1.0 - muDown), 0.36) * 28.0 - time * 1.9;
        float spiralFil = pow(0.5 + 0.5 * sin(spiralAng), 3.0);
        float tightWave = pow(0.5 + 0.5 * sin(pow(max(0.0, 1.0 - muDown), 0.42) * 52.0 - time * 2.8), 2.5);
        vec3 throatFil = mix(vec3(0.14, 0.68, 1.04), vec3(1.10, 0.76, 0.28), spiralFil * 0.62)
            * rimZone * (0.20 + 0.80 * tightWave) * (0.42 + 0.42 * properDepth);
        float singEdge = exp(-pow((muDown - (0.972 - 0.012 * properDepth)) / 0.0080, 2.0));
        vec3 edgeGlint = vec3(0.58, 0.92, 1.15) * singEdge * (0.62 + 0.42 * properDepth);

        col = mix(col + throatFil * 0.26, vec3(0.0), singCore * 0.995);
        emit = mix(emit + throatFil * 0.46 + edgeGlint * 0.82, vec3(0.0), singCore * 0.96);
        float crossH = exp(-abs(dot(rdWorld, coneV)) * 105.0) * smoothstep(0.90, 0.985, muDown) * (1.0 - singCore * 0.7);
        emit += vec3(0.75, 0.96, 1.15) * crossH * (0.34 + 0.26 * properDepth);
    }

    // ── 3. 远景冷黑曜星穹巨碑 × 高悬黑曜镶金精密薄刃双穹环 ──
    int maxSteps = (InteriorMeta.z > 1.5) ? 36 : 24;
    float tMarch = 0.25 + 0.02 * bn.r;
    float hitDist = 9.8;
    int hitMat = 0;

    for (int i = 0; i < 36; i++) {
        if (i >= maxSteps || tMarch > 9.2) break;
        vec3 p = roLocal + rdLocal * tMarch;
        int matId;
        float d = stInteriorSanctumSdf(p, time, matId);
        if (d < 0.008) {
            hitDist = tMarch;
            hitMat = matId;
            break;
        }
        tMarch += max(d * 0.92, 0.032);
    }

    if (hitMat > 0) {
        vec3 pHit = roLocal + rdLocal * hitDist;
        vec3 nHit = stInteriorSanctumNormal(pHit, time);
        float stoneNoise = textureLod(Noise3D, fract(pHit * 0.35), 0.0).b;
        // 统一深邃冷黑曜石基底（低漫反射 + 锋利冰青/星金边线，彻底消灭灰塑料管感）
        vec3 matTint = (hitMat == 2)
            ? vec3(0.045, 0.095, 0.18)
            : vec3(0.014, 0.032, 0.072) * (0.72 + 0.55 * stoneNoise);
        float rough = (hitMat == 2) ? 0.14 : (0.19 + 0.14 * stoneNoise);

        vec3 lit = stEvalInteriorDiskAreaLight(
            pHit, nHit, -rdLocal,
            coneAxisLocal, coneULocal, coneVLocal,
            rough, matTint, time
        );
        float fres = pow(1.0 - max(dot(nHit, -rdLocal), 0.0), 4.0);
        float yEndFade = (hitMat == 1) ? smoothstep(4.20, 2.35, abs(pHit.y)) : 1.0;
        float distFade = exp(-max(0.0, hitDist - 2.0) * 0.15) * yEndFade;

        // 巨碑与双穹环边缘微光：极细切伦科夫冰青棱线 + 克制星金中脊细线
        float ringRimLine = smoothstep(0.78, 0.99, abs(nHit.y));
        float fineGold = (1.0 - ringRimLine) * smoothstep(0.65, 0.98, abs(dot(nHit, -rdLocal)));
        float pillarLine = exp(-pow(abs(fract((atan(pHit.z, pHit.x) / ST_TAU) * 8.0) - 0.5) * 42.0, 2.0));
        vec3 edgeRune = (hitMat == 2)
            ? (vec3(0.24, 0.86, 1.16) * fres * 0.62 + vec3(1.12, 0.80, 0.34) * fineGold * 0.42)
            : (vec3(0.18, 0.72, 1.08) * fres * 0.52 + vec3(1.04, 0.76, 0.32) * pillarLine * 0.26);

        vec3 solidCol = lit * (0.82 + 0.16 * energy) + matTint * 0.04;
        col = mix(col, solidCol, distFade * 0.95);
        emit = mix(emit, edgeRune * distFade, 0.68 * yEndFade) + edgeRune * distFade * 0.34;
    }

    // ── 4. 中心悬浮 4D 旋转超立方圣殿核 ──
    stEvalInteriorTesseract4D(roLocal, rdLocal, hitDist, time, tidalStretch, basePixAng, col, emit);

    // ── 5. Modern UI 双向兼容专属彩蛋：360° 1:1 端正正立 3D 厚体挤出终焉圣典铭文 ──
    if (InteriorMeta.y > 0.5) {
        float insBestT = hitDist;
        vec3 insCol = vec3(0.0);
        vec3 insEmit = vec3(0.0);
        float insAlpha = 0.0;

        // 严格按 1024×256（4:1）图集比例匹配物理弧宽 L / 槽高 H = 4.0，中文字形严格 1:1 端正无拉扁！
        // 四方圣殿 4 重对称环绕（每 90° 一句完整圣典），360° 任意角度进入都能直视完整圣谕且飞穿中轴零跳变！
        // 上环主圣谕（「群星归寂 · 终焉视界」：R=2.65, bandHalfH=0.38 -> H=0.76, L=3.04 -> activeSpan=1.147 -> fillRatio=0.73）
        stTraceInteriorInscriptionBand(
            roLocal, rdLocal, hitDist,
            2.65, 0.070,
            0.68, 0.38,
            4.0, 0.73, time * 0.018,
            0.505, 0.995,
            tidalStretch * 0.36,
            coneAxisLocal, coneULocal, coneVLocal, time,
            insBestT, insCol, insEmit, insAlpha
        );

        // 下环副圣典（「越此界者 · 时空皆为终焉所裁」：R=2.38, bandHalfH=0.34 -> H=0.68, L=2.72 -> activeSpan=1.143 -> fillRatio=0.73）
        stTraceInteriorInscriptionBand(
            roLocal, rdLocal, hitDist,
            2.38, 0.054,
            -0.74, 0.34,
            4.0, 0.73, -time * 0.024,
            0.005, 0.495,
            0.14 + tidalStretch * 0.82,
            coneAxisLocal, coneULocal, coneVLocal, time,
            insBestT, insCol, insEmit, insAlpha
        );

        if (insAlpha > 0.01) {
            col = mix(col, insCol, insAlpha * 0.95);
            emit = mix(emit, insEmit, insAlpha * 0.42) + insEmit * insAlpha * 0.66;
            hitDist = min(hitDist, insBestT);
        }
    }

    float envScale = stSaturate(fadeEnv * 1.25);
    outRgb = stSanitize(col * envScale);
    outEmit = stSanitize(emit * envScale);
    outDoppler = clamp(doppler * envScale, 0.0, 8.0);
    outHitT = max(0.15, hitDist * max(rs, 0.05));
}
