// 掌中观测终端「伽马霆爆」2D SDF 基元、利希滕贝格电弧、熔融焦裂与星穹龙骸轨道炮库（Step 9.2 自 st_tooltip_gamma.fsh 拆出，位于主着色器 uniform/in/out 声明之后原位引入）


float sdRoundedBox(vec2 p, vec2 halfExt, float r) {
    vec2 q = abs(p) - max(halfExt - vec2(r), vec2(1.0));
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float sdHexOutline(vec2 p, float r) {
    vec2 q = abs(p);
    float d = max(q.x * 0.8660254 + q.y * 0.5, q.y) - r;
    return abs(d);
}

// 精确 2D 线段有符号距离（供机械倒角细槽与导轨使用）
float sdSeg2D(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-5), 0.0, 1.0);
    return length(pa - ba * h);
}

// 精确 2D 三角形有符号距离（内部为负，外部为正，无圆钝感）
float sdTri2D(vec2 p, vec2 p0, vec2 p1, vec2 p2) {
    vec2 e0 = p1 - p0;
    vec2 e1 = p2 - p1;
    vec2 e2 = p0 - p2;
    vec2 v0 = p - p0;
    vec2 v1 = p - p1;
    vec2 v2 = p - p2;
    vec2 pq0 = v0 - e0 * clamp(dot(v0, e0) / max(dot(e0, e0), 1.0e-5), 0.0, 1.0);
    vec2 pq1 = v1 - e1 * clamp(dot(v1, e1) / max(dot(e1, e1), 1.0e-5), 0.0, 1.0);
    vec2 pq2 = v2 - e2 * clamp(dot(v2, e2) / max(dot(e2, e2), 1.0e-5), 0.0, 1.0);
    float s = sign(e0.x * e2.y - e0.y * e2.x);
    vec2 d = min(
        min(vec2(dot(pq0, pq0), s * (v0.x * e0.y - v0.y * e0.x)),
            vec2(dot(pq1, pq1), s * (v1.x * e1.y - v1.y * e1.x))),
        vec2(dot(pq2, pq2), s * (v2.x * e2.y - v2.y * e2.x))
    );
    return -sqrt(max(d.x, 0.0)) * sign(d.y);
}

// 精确 2D 凸四边形有符号距离（顺/逆时针均可，构成星穹机械龙首利落折面装甲）
float sdQuad2D(vec2 p, vec2 a, vec2 b, vec2 c, vec2 d) {
    return min(sdTri2D(p, a, b, c), sdTri2D(p, a, c, d));
}

// 绕指定枢轴旋转 2D 点（正角逆时针）
vec2 rotAround(vec2 p, vec2 pivot, float ang) {
    vec2 d = p - pivot;
    float cs = cos(ang);
    float sn = sin(ang);
    return pivot + vec2(d.x * cs - d.y * sn, d.x * sn + d.y * cs);
}

// 连续锯齿偏移求值（供 Lichtenberg 高压电弧斜率归一化防断丝）
float evalZigzagPx(float u, float tSnap, float seed, float guiScale, float ampScale) {
    float envEnds = sin(clamp(u, 0.0, 1.0) * ST_PI);
    float p1 = stHash33(vec3(tSnap, 1.1, seed)).x;
    float p2 = stHash33(vec3(tSnap, 2.7, seed)).y;
    float p3 = stHash33(vec3(tSnap, 4.3, seed)).z;
    float z1 = (abs(fract(u * 2.8 + p1) * 2.0 - 1.0) - 0.5) * 18.0;
    float z2 = (abs(fract(u * 6.4 - p2) * 2.0 - 1.0) - 0.5) * 8.2;
    float z3 = (abs(fract(u * 13.5 + p3) * 2.0 - 1.0) - 0.5) * 3.4;
    return (z1 + z2 + z3) * envEnds * guiScale * ampScale;
}

// Lichtenberg 高压锯齿电弧（含有限差分斜率归一化，尖角等宽不断丝，支持双分叉雷暴支链）
vec2 evalLichtenbergArc(vec2 pPx, vec2 a, vec2 b, float timePhase, float guiScale, float seed, float ampScale) {
    vec2 ab = b - a;
    float len = max(length(ab), 1.0);
    vec2 dir = ab / len;
    vec2 perp = vec2(-dir.y, dir.x);
    vec2 rel = pPx - a;
    float proj = dot(rel, dir);
    float u = proj / len;
    if (u < -0.04 || u > 1.04) {
        return vec2(0.0);
    }
    float across = dot(rel, perp);
    if (abs(across) > 54.0 * guiScale * ampScale) {
        return vec2(0.0);
    }

    float tSnap = floor(timePhase * 24.0) * 1.73 + seed * 19.3;
    float zig = evalZigzagPx(u, tSnap, seed, guiScale, ampScale);
    float du = 0.008;
    float zigSlope = (evalZigzagPx(u + du, tSnap, seed, guiScale, ampScale) - evalZigzagPx(u - du, tSnap, seed, guiScale, ampScale))
                   / max(2.0 * du * len, 1.0);
    float dMain = abs(across - zig) / sqrt(1.0 + zigSlope * zigSlope);

    float endMask = smoothstep(-0.02, 0.04, u) * (1.0 - smoothstep(0.96, 1.02, u));
    float core = exp(-pow(dMain / max(1.32 * guiScale, 0.92), 2.0)) * endMask;
    float halo = exp(-dMain / max(7.8 * guiScale, 3.8)) * endMask * 0.48;

    float brStart = 0.28 + 0.24 * fract(seed * 7.13);
    if (u > brStart && u < brStart + 0.38) {
        float bu = (u - brStart) / 0.38;
        float brSide = (fract(seed * 13.7) > 0.5) ? 1.0 : -1.0;
        float brOff = zig + brSide * (bu * 26.0 * guiScale * ampScale)
                    + (abs(fract(bu * 4.5 + tSnap * 0.3) * 2.0 - 1.0) - 0.5) * 6.0 * guiScale;
        float dBr = abs(across - brOff) * 0.84;
        float brEnv = smoothstep(0.0, 0.08, bu) * (1.0 - smoothstep(0.55, 1.0, bu));
        core = max(core, exp(-pow(dBr / max(0.92 * guiScale, 0.72), 2.0)) * brEnv * 0.82);
        halo = max(halo, exp(-dBr / max(4.6 * guiScale, 2.4)) * brEnv * 0.32);
    }

    return vec2(core, halo);
}

// 16 条爆心黑体熔融辐射焦裂（白热 -> 星金 -> 琥珀余烬）
vec2 evalMoltenFissures(vec2 relO, float distO, float reachPx, float guiScale, float seed) {
    if (distO > reachPx * 1.12 || distO < 3.0 * guiScale) {
        return vec2(0.0);
    }
    float ang = stSafeAtan(relO.y, relO.x);
    float coreSum = 0.0;
    float heatDist = 0.0;

    for (int k = 0; k < 16; k++) {
        vec3 h = stHash33(vec3(float(k) * 17.3, seed * 31.1 + 2.7, 9.4));
        float baseAng = float(k) * (ST_TAU / 16.0) + (h.x - 0.5) * 0.30 + seed * 3.1;
        float maxLen = reachPx * mix(0.46, 1.04, h.y);
        if (distO > maxLen) {
            continue;
        }
        float segU = distO / max(24.0 * guiScale, 13.0);
        float jPx = ((abs(fract(segU * 0.88 + h.z) * 2.0 - 1.0) - 0.5) * 7.2
                   + (abs(fract(segU * 2.1 - h.x * 3.1) * 2.0 - 1.0) - 0.5) * 2.6) * guiScale;
        float dAng = fract((ang - baseAng) / ST_TAU + 0.5) - 0.5;
        float arcPx = abs(dAng * ST_TAU * distO - jPx);

        float u = stSaturate(distO / max(maxLen, 1.0));
        float wPx = mix(1.65, 0.44, u) * guiScale;
        float tip = smoothstep(3.0 * guiScale, 12.0 * guiScale, distO) * (1.0 - smoothstep(0.68, 1.0, u));
        float cLine = exp(-pow(arcPx / max(wPx, 0.68), 2.0)) * tip;
        if (cLine > coreSum) {
            coreSum = cLine;
            heatDist = 1.0 - u;
        }
    }
    return vec2(coreSum, heatDist);
}

// =================================================================================================
// 风格 A：星穹几何龙首 / 机械星骸轨道炮（2D 高精度解析 SDF 雕塑）
//   终极龙王重炮专属：三重反旋星穹天体召唤法环 + 12 道径向抽能光丝 + 炮口两侧等离子反冲泄压尾焰！
// =================================================================================================
void evalAstralDragonCannon(
    vec2 q,
    float R,
    float jawOpen,
    float charge01,
    float beamInten,
    float isSovereign,
    float tGam,
    float seed,
    float guiScale,
    out float outBodyMask,
    out vec3 outBodyRgb,
    out vec3 outEmitRgb
) {
    outBodyMask = 0.0;
    outBodyRgb = vec3(0.0);
    outEmitRgb = vec3(0.0);

    // 严格深空蓝青星金炽白色板（0% 粉紫）
    vec3 cWhite   = vec3(0.98, 0.99, 1.00);
    vec3 cHotGold = vec3(1.00, 0.90, 0.56);
    vec3 cGold    = vec3(1.00, 0.76, 0.26);
    vec3 cCyan    = vec3(0.14, 0.94, 1.00);
    vec3 cRoyal   = vec3(0.10, 0.36, 0.96);
    vec3 cArmorDk = vec3(0.008, 0.019, 0.050);
    vec3 cArmorHi = vec3(0.058, 0.152, 0.295);

    float pxUnit = 1.0 / max(R, 8.0);
    float aa = max(1.35 * pxUnit, 0.016);
    float wireW = max(1.18 * guiScale * pxUnit, 0.024);

    float sideSign = (q.y >= 0.0) ? 1.0 : -1.0;
    vec2 p = vec2(q.x, abs(q.y));
    float rDist = length(q);
    float energyAct = stSaturate(charge01 * 0.88 + beamInten * 1.18);

    // ── 1. 后悬天文磁轨刻度光环（龙王重炮展开三重巨型星穹召唤法环 + 12 道抽能光丝，严格 radialSoft 零圆切边） ──
    float maxQ = (isSovereign > 0.5) ? 2.92 : 2.30;
    float radialSoft = 1.0 - smoothstep(maxQ * 0.68, maxQ * 0.97, rDist);

    vec2 crestRel = q - vec2(-0.34, 0.0);
    float crestRDist = length(crestRel);
    float crestAng = stSafeAtan(crestRel.y, crestRel.x);
    float rCrest1 = mix(0.94, 0.78, charge01) * (1.0 + 0.07 * beamInten);
    float dCrest1 = abs(crestRDist - rCrest1);
    float spin1 = crestAng + tGam * (2.8 + 4.4 * energyAct) + seed * ST_TAU;
    float backArc = smoothstep(-0.35, 0.45, -crestRel.x / max(crestRDist, 0.05));
    float dash1 = (0.35 + 0.65 * smoothstep(-0.15, 0.40, cos(spin1 * 8.0))) * (0.36 + 0.64 * backArc);
    float crestCore = exp(-pow(dCrest1 / max(wireW * 0.88, 0.019), 2.0)) * dash1;
    float crestHalo = exp(-dCrest1 / max(wireW * 3.4, 0.064)) * dash1 * 0.24;
    vec3 crestCol = mix(cCyan, cGold, isSovereign * 0.78 + energyAct * 0.30);
    outEmitRgb += (cWhite * (crestCore * 0.42) + crestCol * (crestCore * 0.68 + crestHalo)) * ((0.60 + 0.44 * energyAct) * radialSoft);

    if (isSovereign > 0.5) {
        // 龙王第二重反旋星金 12 宫磁环
        float rCrest2 = rCrest1 * 1.28;
        float dCrest2 = abs(crestRDist - rCrest2);
        float spin2 = crestAng - tGam * (2.4 + 3.4 * energyAct) - seed * ST_TAU;
        float dash2 = (0.28 + 0.72 * smoothstep(0.08, 0.52, cos(spin2 * 12.0))) * (0.32 + 0.68 * backArc);
        float c2Core = exp(-pow(dCrest2 / max(wireW * 0.84, 0.018), 2.0)) * dash2;
        float c2Halo = exp(-dCrest2 / max(wireW * 3.2, 0.062)) * dash2 * 0.24;
        outEmitRgb += (cWhite * (c2Core * 0.40) + cGold * (c2Core * 0.82 + c2Halo)) * ((0.68 + 0.44 * energyAct) * radialSoft);

        // 龙王第三重外域天体召唤巨环（蓄力/狂轰满载展开，自带 16 段切伦科夫刻度弧与 4 极星菱！）
        float rCrest3 = rCrest1 * (1.60 + 0.14 * beamInten - 0.10 * charge01);
        float dCrest3 = abs(crestRDist - rCrest3);
        float spin3 = crestAng + tGam * (1.8 + 2.8 * energyAct) + seed * 3.14;
        float dash3 = (0.22 + 0.78 * smoothstep(0.18, 0.62, cos(spin3 * 16.0))) * (0.42 + 0.58 * backArc);
        float tick4 = smoothstep(0.92, 0.995, cos(spin3 * 4.0)) * exp(-pow(dCrest3 / max(wireW * 3.2, 0.06), 2.0));
        float c3Core = exp(-pow(dCrest3 / max(wireW * 0.78, 0.017), 2.0)) * dash3;
        float c3Halo = exp(-dCrest3 / max(wireW * 3.0, 0.056)) * dash3 * 0.20;
        outEmitRgb += (cWhite * (c3Core * 0.34 + tick4 * 0.75) + mix(cCyan, cGold, 0.55) * (c3Core * 0.70 + c3Halo + tick4 * 0.58))
                    * ((0.50 + 0.60 * energyAct) * radialSoft);

        // 凝时抽能光丝（蓄力锁定期 12 条细光流从外环疯涌吸入龙喉！）
        if (charge01 > 0.12 && beamInten < 0.20) {
            vec2 siphRel = q - vec2(0.46, 0.0);
            float siphD = length(siphRel);
            float siphAng = stSafeAtan(siphRel.y, siphRel.x);
            float cellS = ST_TAU / 12.0;
            float tangS = abs(fract((siphAng + seed * ST_TAU) / cellS + 0.5) - 0.5) * cellS * siphD;
            float sLine = exp(-pow(tangS / max(wireW * 0.76, 0.018), 2.0));
            float sPulse = smoothstep(0.18, 0.92, sin(siphD * 6.8 + tGam * 28.0 + siphAng * 3.0) * 0.5 + 0.5);
            float sBand = smoothstep(0.28, 0.62, siphD) * (1.0 - smoothstep(1.90, 2.75, siphD));
            float sBoost = smoothstep(0.12, 0.85, charge01) * (1.0 - beamInten * 5.0);
            outEmitRgb += (mix(cCyan, cGold, 0.50 + 0.45 * charge01) * 0.78 + cWhite * 0.38)
                        * (sLine * sPulse * sBand * sBoost * radialSoft);
        }

        // 炮口反冲等离子泄压尾焰（自龙颚外铰链后缘向斜后方喷出对称宽锥形散热等离子羽流，不穿切颅骨！）
        if (beamInten > 0.10 && jawOpen > 0.25) {
            vec2 ventOrig = vec2(-0.08, 0.58);
            vec2 ventDir = normalize(vec2(-0.78, 0.62));
            vec2 ventPerp = vec2(-ventDir.y, ventDir.x);
            vec2 vRel = p - ventOrig;
            float vAlong = dot(vRel, ventDir);
            float vAcross = abs(dot(vRel, ventPerp));
            if (vAlong > -0.02 && vAlong < 1.55) {
                float vU = stSaturate(vAlong / 1.45);
                float vW = mix(0.08, 0.20, vU) * (1.0 - vU * 0.65) * (0.85 + 0.25 * beamInten);
                float vFlicker = 0.72 + 0.28 * sin(vAlong * 20.0 - tGam * 56.0 + seed * ST_TAU);
                float vCore = exp(-pow(vAcross / max(vW * 0.58, 0.020), 2.0)) * smoothstep(-0.01, 0.16, vAlong) * (1.0 - smoothstep(0.40, 1.0, vU));
                float vHalo = exp(-vAcross / max(vW * 1.90, 0.055)) * smoothstep(-0.01, 0.20, vAlong) * (1.0 - smoothstep(0.25, 1.0, vU)) * 0.44;
                outEmitRgb += (cWhite * (vCore * 0.68) + mix(cGold, cCyan, 0.35 + vU * 0.58) * (vCore * 0.78 + vHalo))
                            * (vFlicker * beamInten * radialSoft);
            }
        }
    }

    // ── 2. 精密多边形装甲雕塑（全部左右对称削面，零圆钝！） ──
    float dCranium = sdQuad2D(p, vec2(0.46, 0.00), vec2(0.32, 0.34), vec2(-0.34, 0.42), vec2(-0.68, 0.00));
    float dOcciput = sdTri2D(p, vec2(-0.42, 0.00), vec2(-0.28, 0.26), vec2(-0.88, 0.00));
    dCranium = min(dCranium, dOcciput);

    float dCheek = sdQuad2D(p, vec2(0.24, 0.32), vec2(-0.04, 0.56), vec2(-0.42, 0.52), vec2(-0.20, 0.30));

    float hornAngle = jawOpen * 0.18 + isSovereign * 0.07;
    vec2 pHorn = rotAround(p, vec2(-0.22, 0.34), -hornAngle);
    float dHornMain = sdQuad2D(pHorn, vec2(-0.06, 0.36), vec2(-0.54, 0.56), vec2(-1.28, 0.92), vec2(-0.78, 0.36));

    // 龙王重炮专属：次级后掠星金冠角 + 浮游肩翼炮盾
    float dHornSub = 10.0;
    if (isSovereign > 0.5) {
        vec2 pSub = rotAround(p, vec2(-0.38, 0.20), -hornAngle * 0.74);
        dHornSub = sdTri2D(pSub, vec2(-0.34, 0.18), vec2(-1.18, 0.58), vec2(-0.86, 0.14));
        vec2 pWing = rotAround(p, vec2(0.10, 0.48), -jawOpen * 0.26);
        float dFloatWing = sdQuad2D(pWing, vec2(0.50, 0.58), vec2(0.10, 0.76), vec2(-0.52, 0.90), vec2(-0.06, 0.58));
        dHornSub = min(dHornSub, dFloatWing);
    }

    // 可大角度张合的左右粒子龙颚（最大张开 58° 露出咽喉星核与加速导轨獠牙！）
    float jawAng = 0.03 + jawOpen * 0.48;
    vec2 jawPivot = vec2(0.06, 0.18);
    vec2 pJaw = rotAround(p - vec2(0.0, jawOpen * 0.14), jawPivot, -jawAng);
    float dJawBlade = sdQuad2D(pJaw, vec2(0.04, 0.14), vec2(0.58, 0.29), vec2(1.28, 0.10), vec2(0.76, 0.05));
    float dJawFin = sdTri2D(pJaw, vec2(0.30, 0.24), vec2(0.76, 0.25), vec2(0.50, 0.36));
    float dFang1 = sdTri2D(pJaw, vec2(0.42, 0.10), vec2(0.56, 0.08), vec2(0.48, -0.02));
    float dFang2 = sdTri2D(pJaw, vec2(0.76, 0.07), vec2(0.92, 0.07), vec2(0.84, -0.03));
    float dMandible = min(min(dJawBlade, dJawFin), min(dFang1, dFang2));

    float dSkullBase = min(min(dCranium, dCheek), min(dHornMain, dHornSub));
    float dBody = min(dSkullBase, dMandible);

    // ── 3. 标志性斜菱形龙目星核 ──
    float dEye = sdQuad2D(p, vec2(0.32, 0.14), vec2(0.14, 0.31), vec2(-0.10, 0.24), vec2(0.08, 0.11));

    // ── 4. 黑曜星骸装甲材质与双棱面金属反光 ──
    float bodyMask = 1.0 - smoothstep(-aa, aa, dBody);
    if (bodyMask > 0.002) {
        float ridgeShade = stSaturate(0.42 + 0.26 * (q.x * 0.65 - p.y * 0.52) + 0.18 * exp(-abs(dBody) * 5.5));
        float seamCranium = exp(-pow(abs(dCranium) / max(wireW * 0.95, 0.022), 2.0));
        float seamMand = exp(-pow(abs(dMandible) / max(wireW * 0.90, 0.022), 2.0));
        vec3 plateBase = mix(cArmorDk, cArmorHi * 0.86, ridgeShade);
        plateBase = mix(plateBase, vec3(0.12, 0.095, 0.045), isSovereign * ridgeShade * 0.42);
        vec3 seamTint = mix(cCyan, cGold, isSovereign * 0.74 + energyAct * 0.26);
        plateBase += seamTint * (max(seamCranium, seamMand) * 0.22);

        outBodyMask = bodyMask;
        outBodyRgb = plateBase;
    }

    // ── 5. 锐利机械倒角镶边 + 颅顶能量脊缝 + 充能流光 ──
    float edgeAll = exp(-pow(abs(dBody) / max(wireW * 0.88, 0.019), 2.0));
    float edgeMand = exp(-pow(abs(dMandible) / max(wireW * 0.86, 0.019), 2.0));
    float chargeFlow = 0.58 + 0.42 * sin(q.x * 7.5 - tGam * 18.0 + seed * ST_TAU);
    vec3 trimPrimary = mix(cCyan, cGold, isSovereign * 0.86 + charge01 * 0.22);
    vec3 trimMand = mix(cGold, cHotGold, stSaturate(energyAct * 0.65 + 0.15));

    outEmitRgb += (trimPrimary * (edgeAll * (0.66 + 0.30 * energyAct))
                 + cWhite * (edgeAll * (0.22 + 0.26 * energyAct) * chargeFlow)
                 + trimMand * (edgeMand * (0.36 + 0.48 * energyAct))) * (0.86 + 0.22 * isSovereign);

    float dSpine = sdSeg2D(p, vec2(-0.56, 0.0), vec2(0.32, 0.0));
    float spineLine = exp(-pow(dSpine / max(wireW * 0.76, 0.017), 2.0)) * bodyMask;
    float spinePulse = 0.62 + 0.38 * sin(q.x * 11.0 - tGam * 22.0);
    outEmitRgb += mix(cCyan, cHotGold, isSovereign * 0.68 + energyAct * 0.32) * (spineLine * (0.62 + 0.45 * energyAct) * spinePulse);

    float dFangs = min(dFang1, dFang2);
    float fangGlow = (1.0 - smoothstep(-aa, aa * 1.2, dFangs)) * energyAct;
    outEmitRgb += mix(cGold, cWhite, 0.48) * (fangGlow * 0.90);

    // ── 6. 双目星核爆燃（龙王专属左冰青 × 右星金异色双瞳，0% 粉紫） ──
    float eyeFill = 1.0 - smoothstep(-aa * 0.7, aa * 0.8, dEye);
    float eyeCore = 1.0 - smoothstep(-aa * 0.5, aa * 0.4, dEye + 0.032);
    float eyeHalo = exp(-max(dEye, 0.0) / max(wireW * 2.4, 0.055)) * (0.34 + 0.52 * energyAct);
    vec3 eyeTint = (isSovereign > 0.5)
        ? ((sideSign > 0.0) ? cCyan : cGold)
        : mix(cCyan, cHotGold, stSaturate(charge01 * 0.68 + beamInten * 0.55));
    float eyeBoost = 0.85 + 0.64 * energyAct;
    vec2 eyeRel = p - vec2(0.13, 0.20);
    float eyeFlare = exp(-abs(eyeRel.y) / max(wireW * 0.78, 0.018) - abs(eyeRel.x) / max(0.30 + 0.26 * energyAct, 0.20))
                   * (0.30 + 0.62 * energyAct) * radialSoft;
    outEmitRgb += (cWhite * (eyeCore * 0.90 + eyeFlare * 0.48) + eyeTint * (eyeFill * 0.94 + eyeHalo * 0.74 + eyeFlare * 0.56)) * eyeBoost;

    // ── 7. 咽喉聚能炉核 ──
    float throatVis = stSaturate(jawOpen * 1.15) * stSaturate(charge01 * 1.15 + beamInten * 0.85 + 0.12);
    if (throatVis > 0.01) {
        vec2 tRel = q - vec2(0.46, 0.0);
        float tDist = length(tRel);
        float coreR = mix(0.11, 0.23 + 0.04 * isSovereign, stSaturate(charge01 * 0.75 + beamInten * 0.75));
        float tCore = exp(-(tDist * tDist) / max(coreR * coreR * 0.36, 0.006));
        float tHalo = exp(-tDist / max(coreR * 1.50, 0.11)) * 0.38;
        float tRing = exp(-pow((tDist - coreR * 1.18) / max(wireW * 0.95, 0.022), 2.0)) * 0.78;
        float tSpk = (exp(-abs(tRel.y) / max(wireW * 0.82, 0.018) - abs(tRel.x) / (0.48 + 0.18 * isSovereign)) * 0.58
                    + exp(-abs(tRel.x) / max(wireW * 0.82, 0.018) - abs(tRel.y) / (0.54 + 0.20 * isSovereign)) * 0.66) * radialSoft;
        vec3 tCol = mix(cGold, cCyan, 0.24 * (1.0 - isSovereign));
        float throatScale = throatVis * mix(1.0, 0.56, bodyMask);
        outEmitRgb += (cWhite * (tCore * 0.98 + tRing * 0.48 + tSpk * 0.62)
                     + tCol * (tHalo * 0.88 + tRing * 0.72 + tSpk * 0.50)) * throatScale;

        vec2 tipPos = rotAround(vec2(0.96, 0.10), jawPivot, jawAng) + vec2(0.0, jawOpen * 0.14);
        float dGuide = sdSeg2D(p, vec2(0.46, 0.0), tipPos);
        float guideLine = exp(-pow(dGuide / max(wireW * 0.78, 0.018), 2.0)) * throatVis * charge01 * (1.0 - bodyMask * 0.72);
        outEmitRgb += mix(cCyan, cWhite, 0.50) * (guideLine * 0.78);
    }

    // 柔和深空外轮廓托底（乘 radialSoft 彻底消除圆边界）
    float outerShadow = exp(-max(dBody, 0.0) / 0.24) * (1.0 - bodyMask) * radialSoft * 0.42;
    outBodyMask = max(outBodyMask, outerShadow * 0.48);
    if (bodyMask <= 0.002) {
        outBodyRgb = vec3(0.003, 0.008, 0.022);
    }
}
