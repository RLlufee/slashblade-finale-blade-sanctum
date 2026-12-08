// Act IV 行星级深空浑天星穹大圣殿光线追踪库（Step 9.6 原创 GLSL 150）
// 核心构造：
//   1. 三层正交行星级立体厚度金属浑天仪环（精确解析顶/底平面 + 内/外圆柱壁求交，100% 真实前后穿插遮挡）；
//   2. 车床拉丝各向异性 Ward 金属着色 + 144/72/24 宫精密天文刻度 + 纯深空蓝青星白星金贵族色板（0% 粉紫）；
//   3. 7 枚 SevenStarPattern 蓝宝石八面体星穹棱镜 + 7 道 3D 深度遮挡准直星白冷青聚焦激光；
//   4. 中央爱因斯坦双环史瓦西奇点撕裂核（同心无缝衔接 Act V 卡冈图雅超级黑洞）。

// 纯深空限定薄膜高光：锁死在深宝蓝→切伦科夫冰青→星白→克制天文星金，绝不产出粉紫/洋红杂色
vec3 evalSanctumPureFilm(float phaseVal, int envVariant) {
    float s = 0.5 + 0.5 * sin(phaseVal);
    float c = 0.5 + 0.5 * cos(phaseVal * 0.72 + 0.8);
    vec3 colA = (envVariant == 2) ? vec3(0.95, 0.58, 0.18) : vec3(0.06, 0.44, 0.98);
    vec3 colB = vec3(0.14, 0.92, 1.00);
    vec3 colC = (envVariant == 3) ? vec3(0.92, 0.98, 1.00) : vec3(1.00, 0.84, 0.44);
    vec3 mid = mix(colA, colB, s);
    return mix(mid, colC, c * (envVariant == 3 ? 0.30 : 0.48));
}

// 构造绕基础圣殿正交系倾斜并自转的局部浑天环正交基 (rU, rV, rN)
void buildArmillaryBasis(
    vec3 bU, vec3 bV, vec3 bN,
    float tiltX, float tiltY, float spinAngle,
    out vec3 rU, out vec3 rV, out vec3 rN
) {
    float cx = cos(tiltX);
    float sx = sin(tiltX);
    vec3 n1 = bN * cx + bV * sx;
    vec3 v1 = bV * cx - bN * sx;
    vec3 u1 = bU;

    float cy = cos(tiltY);
    float sy = sin(tiltY);
    rN = normalize(n1 * cy + u1 * sy);
    vec3 u2 = normalize(u1 * cy - n1 * sy);
    vec3 v2 = normalize(cross(rN, u2));

    float cs = cos(spinAngle);
    float ss = sin(spinAngle);
    rU = u2 * cs + v2 * ss;
    rV = -u2 * ss + v2 * cs;
}

// 判定环面镂空窗：返回 true 表示该点为实体锻造金属，false 表示镂空透雕窗口（射线穿透）
bool isArmillaryCapSolid(int ringId, float r, float ang, float rIn, float rOut) {
    float u = stSaturate((r - rIn) / max(rOut - rIn, 1.0e-4));
    if (ringId == 0) {
        // 外层黄道双轨环：内外双实心主轨 + 24 根精密桁架辐条 + 中央游标细轨
        if (u < 0.23 || u > 0.77 || (u > 0.46 && u < 0.54)) {
            return true;
        }
        float strut = abs(cos(ang * 12.0));
        return strut > 0.945;
    }
    if (ringId == 1) {
        // 中层倾斜赤道切伦科夫环：宽阔黑曜精钢双边 + 中央能量导流槽间断透窗
        if (u < 0.30 || u > 0.70) {
            return true;
        }
        float bridge = cos(ang * 18.0);
        return bridge > 0.42;
    }
    // 内层子午星金圣环：精细星金双框 + 24 宫几何桁架透雕
    if (u < 0.25 || u > 0.75) {
        return true;
    }
    float web = abs(cos(ang * 12.0));
    return web > 0.88;
}

// 精确解析有限厚度中空金属圆环射线求交（顶面/底面 + 外/内圆柱侧壁）
// 返回是否命中，并输出最近命中深度 outT、世界空间法线 outWorldN、局部坐标 outLocalP、面类型 outFace(0=平面,1=外壁,2=内壁)
bool intersectArmillaryRing(
    vec3 roW,
    vec3 rdW,
    vec3 rU,
    vec3 rV,
    vec3 rN,
    float rIn,
    float rOut,
    float halfH,
    int ringId,
    float maxT,
    out float outT,
    out vec3 outWorldN,
    out vec3 outLocalP,
    out int outFace
) {
    outT = maxT;
    outWorldN = rN;
    outLocalP = vec3(0.0);
    outFace = 0;

    // 转换至局部环坐标系 (x=rU, y=rV, z=rN)
    vec3 ro = vec3(dot(roW, rU), dot(roW, rV), dot(roW, rN));
    vec3 rd = vec3(dot(rdW, rU), dot(rdW, rV), dot(rdW, rN));

    // 包围球快速剔除（极大降低空白太空像素 ALU 开销）
    float boundR = sqrt(rOut * rOut + halfH * halfH) + 0.06;
    float bSp = dot(ro, rd);
    float cSp = dot(ro, ro) - boundR * boundR;
    if (bSp > 0.0 && cSp > 0.0) {
        return false;
    }
    if (bSp * bSp - cSp < 0.0) {
        return false;
    }

    bool hit = false;
    float bestT = maxT;
    vec3 bestLocalN = vec3(0.0, 0.0, 1.0);
    vec3 bestLocalP = vec3(0.0);
    int bestFace = 0;

    // 1. 顶面 z = +halfH 与 底面 z = -halfH
    if (abs(rd.z) > 1.0e-5) {
        for (int s = 0; s < 2; s++) {
            float zPlane = (s == 0) ? halfH : -halfH;
            float tP = (zPlane - ro.z) / rd.z;
            if (tP > 0.12 && tP < bestT) {
                vec3 p = ro + rd * tP;
                float r = length(p.xy);
                if (r >= rIn && r <= rOut) {
                    float ang = stSafeAtan(p.y, p.x);
                    if (isArmillaryCapSolid(ringId, r, ang, rIn, rOut)) {
                        bestT = tP;
                        bestLocalP = p;
                        bestLocalN = vec3(0.0, 0.0, (s == 0) ? 1.0 : -1.0);
                        if (dot(bestLocalN, rd) > 0.0) {
                            bestLocalN = -bestLocalN;
                        }
                        bestFace = 0;
                        hit = true;
                    }
                }
            }
        }
    }

    // 2. 外圆柱侧壁 r = rOut 与 内圆柱侧壁 r = rIn
    float aCyl = dot(rd.xy, rd.xy);
    if (aCyl > 1.0e-6) {
        float bCyl = dot(ro.xy, rd.xy);
        float ro2 = dot(ro.xy, ro.xy);

        // 外圆柱面 r = rOut
        float discOut = bCyl * bCyl - aCyl * (ro2 - rOut * rOut);
        if (discOut > 0.0) {
            float sq = sqrt(discOut);
            for (int k = 0; k < 2; k++) {
                float tC = (k == 0) ? ((-bCyl - sq) / aCyl) : ((-bCyl + sq) / aCyl);
                if (tC > 0.12 && tC < bestT) {
                    vec3 p = ro + rd * tC;
                    if (abs(p.z) <= halfH) {
                        bestT = tC;
                        bestLocalP = p;
                        vec2 n2 = normalize(p.xy + vec2(1.0e-5));
                        bestLocalN = vec3(n2.x, n2.y, 0.0);
                        if (dot(bestLocalN, rd) > 0.0) {
                            bestLocalN = -bestLocalN;
                        }
                        bestFace = 1;
                        hit = true;
                    }
                }
            }
        }

        // 内圆柱面 r = rIn（向心发光倒角壁）
        float discIn = bCyl * bCyl - aCyl * (ro2 - rIn * rIn);
        if (discIn > 0.0) {
            float sq = sqrt(discIn);
            for (int k = 0; k < 2; k++) {
                float tC = (k == 0) ? ((-bCyl - sq) / aCyl) : ((-bCyl + sq) / aCyl);
                if (tC > 0.12 && tC < bestT) {
                    vec3 p = ro + rd * tC;
                    if (abs(p.z) <= halfH) {
                        bestT = tC;
                        bestLocalP = p;
                        vec2 n2 = normalize(p.xy + vec2(1.0e-5));
                        bestLocalN = vec3(-n2.x, -n2.y, 0.0);
                        if (dot(bestLocalN, rd) > 0.0) {
                            bestLocalN = -bestLocalN;
                        }
                        bestFace = 2;
                        hit = true;
                    }
                }
            }
        }
    }

    if (!hit) {
        return false;
    }
    outT = bestT;
    outLocalP = bestLocalP;
    outWorldN = normalize(rU * bestLocalN.x + rV * bestLocalN.y + rN * bestLocalN.z);
    outFace = bestFace;
    return true;
}

// 浑天仪金属环 Ward 各向异性车床拉丝着色 + 天文精密刻度雕刻 + 中心奇点动态重打光
void shadeArmillaryRing(
    int ringId,
    vec3 worldP,
    vec3 worldN,
    vec3 localP,
    int faceType,
    vec3 rd,
    vec3 rU,
    vec3 rV,
    float rIn,
    float rOut,
    float halfH,
    float hitT,
    float angFoot,
    float lockProg,
    float tearProg,
    float lockPulse,
    float laserPower,
    float timeSec,
    int envVariant,
    out vec3 outCol,
    out vec3 outEmit
) {
    float r = length(localP.xy);
    float ang = stSafeAtan(localP.y, localP.x);
    float u = stSaturate((r - rIn) / max(rOut - rIn, 1.0e-4));
    float zNorm = abs(localP.z) / max(halfH, 1.0e-4);

    // 切向拉丝方向（沿圆周切线，打造真实车床精磨金属高光）
    vec2 tang2 = normalize(vec2(-localP.y, localP.x) + vec2(1.0e-5));
    vec3 tangW = normalize(rU * tang2.x + rV * tang2.y);
    vec3 viewDir = -rd;
    float ndv = max(dot(worldN, viewDir), 0.04);

    // 距离自适应像素足迹，保证 144 精细刻度远近零摩尔纹闪烁
    float pxWorld = clamp(hitT * angFoot / max(ndv, 0.18), 0.0035, 0.045);
    float brushN = textureLod(Noise3D, vec3(ang * 2.2, r * 3.8, localP.z * 5.0) * 0.35 + vec3(0.5), 0.0).r;

    // 4 维度贵族金属调色板（压深钛银明暗对比，严格零粉紫）
    vec3 silverBase = (envVariant == 2) ? vec3(0.11, 0.095, 0.095) : ((envVariant == 3) ? vec3(0.16, 0.23, 0.34) : vec3(0.13, 0.19, 0.29));
    vec3 obsidianBase = (envVariant == 2) ? vec3(0.036, 0.028, 0.032) : vec3(0.018, 0.036, 0.090);
    vec3 goldMetal = (envVariant == 3) ? vec3(0.68, 0.86, 1.00) : ((envVariant == 2) ? vec3(1.00, 0.62, 0.20) : vec3(1.00, 0.78, 0.34));
    vec3 cyanGlow = (envVariant == 3) ? vec3(0.32, 0.94, 1.00) : vec3(0.10, 0.88, 1.00);
    vec3 starWhite = vec3(0.96, 0.99, 1.00);

    vec3 albedo = silverBase;
    vec3 specF0 = vec3(0.68, 0.78, 0.92);
    float roughT = 0.22; // 沿切向粗糙度
    float roughB = 0.44; // 沿径向粗糙度（形成拉丝长高光带）
    vec3 emissive = vec3(0.0);

    // 边缘微倒角亮脊（提升立体棱角锋利感）
    float edgeBevel = smoothstep(0.78, 0.98, zNorm);
    float railEdge = smoothstep(0.06, 0.0, u) + smoothstep(0.94, 1.0, u);
    float edgeHighlight = max(edgeBevel * (faceType != 0 ? 1.0 : 0.0), railEdge * (faceType == 0 ? 1.0 : 0.0));

    if (ringId == 0) {
        // 外层黄道双轨星银仪环：拉丝星银体 + 144 精密游标 + 12 宫锐利星金长针 + 扫描脉冲头
        albedo = mix(silverBase * 0.85, silverBase * 1.18, brushN);
        if (faceType == 0) {
            float tick144 = smoothstep(0.84, 0.985, cos(ang * 144.0)) * smoothstep(0.16, 0.04, abs(u - 0.14));
            float major12 = smoothstep(0.985, 0.9995, cos(ang * 12.0)) * (1.0 - smoothstep(0.18, 0.34, abs(u - 0.86)));
            float dMidTrack = (u - 0.50) / max(0.028, pxWorld * 0.6);
            float midTrack = exp(-(dMidTrack * dMidTrack));
            float scanPulse = smoothstep(0.90, 0.998, cos(ang * 3.0 - timeSec * 1.65)) * (0.4 + 0.6 * lockProg);
            albedo = mix(albedo, goldMetal * 0.55, major12 * 0.85);
            emissive += cyanGlow * (tick144 * 0.52 + midTrack * (0.45 + 0.85 * scanPulse))
                      + goldMetal * (major12 * 1.45)
                      + starWhite * (scanPulse * midTrack * 1.65);
        } else if (faceType == 2) {
            // 向心内壁：切伦科夫冰青能量槽带
            float groove = exp(-zNorm * zNorm * 16.0);
            emissive += mix(cyanGlow, starWhite, groove * 0.55) * (groove * (0.65 + 0.75 * lockProg + 0.60 * laserPower));
        } else {
            // 外侧金属壁：精密环形刻线 + 暗星金饰条
            float sideLine = exp(-zNorm * zNorm * 28.0);
            albedo = mix(albedo, goldMetal * 0.45, sideLine * 0.72);
            emissive += goldMetal * (sideLine * 0.28);
        }
    } else if (ringId == 1) {
        // 中层倾斜赤道环：黑曜深蓝精钢 + 切伦科夫冰青电离流道 + 纯深空薄膜内缘
        albedo = mix(obsidianBase, obsidianBase * 1.65, brushN);
        specF0 = vec3(0.42, 0.74, 0.96);
        roughT = 0.18;
        roughB = 0.38;
        float flowWave = 0.55 + 0.45 * sin(ang * 6.0 + timeSec * 3.2);
        if (faceType == 0) {
            float tick72 = smoothstep(0.90, 0.992, cos(ang * 72.0)) * (1.0 - smoothstep(0.06, 0.24, abs(u - 0.20)));
            float innerEdge = smoothstep(0.18, 0.0, u);
            vec3 filmCol = evalSanctumPureFilm(ang * 2.0 + ndv * 5.2 + timeSec * 0.8, envVariant);
            emissive += cyanGlow * (tick72 * 0.88 + innerEdge * (0.75 + 0.65 * flowWave))
                      + filmCol * (innerEdge * 0.42);
        } else if (faceType == 2) {
            float groove = exp(-zNorm * zNorm * 10.0);
            vec3 filmCol = evalSanctumPureFilm(ang * 3.0 + ndv * 6.0, envVariant);
            emissive += mix(cyanGlow, filmCol, 0.34) * (groove * (0.95 + 0.95 * flowWave) * (0.55 + 0.65 * lockProg));
        } else {
            float rib = smoothstep(0.88, 0.99, cos(ang * 36.0)) * (1.0 - zNorm * 0.5);
            emissive += cyanGlow * (rib * 0.32);
        }
    } else {
        // 内层子午星金圣环：锻造天文星金主框 + 24 宫精密星纹 + 锁定冷白脉冲
        albedo = mix(goldMetal * 0.32, goldMetal * 0.56, brushN);
        specF0 = mix(goldMetal, starWhite, 0.25);
        roughT = 0.16;
        roughB = 0.34;
        if (faceType == 0) {
            float rune24 = smoothstep(0.86, 0.985, cos(ang * 24.0)) * smoothstep(0.28, 0.04, abs(u - 0.50));
            float outerRim = smoothstep(0.82, 0.98, u);
            emissive += goldMetal * (outerRim * 0.72 + rune24 * 0.90)
                      + mix(cyanGlow, starWhite, 0.6) * (rune24 * (0.45 + 1.25 * tearProg));
        } else if (faceType == 2) {
            // 最靠近中心奇点的内侧壁：被 7 束聚焦激光与奇点核炽热照耀
            float coreGlow = exp(-zNorm * zNorm * 9.0);
            emissive += mix(goldMetal, starWhite, 0.55 + 0.35 * tearProg) * (coreGlow * (0.95 + 1.35 * tearProg));
        }
    }

    // ── 三光源物理金属着色（核心奇点点光源 + 远星逆侧方向光 + 极夜银河微蓝环境光） ──
    // 1. 中心奇点动态点光源（从圣殿中心 (0,0,0) 向外辐射冷青-星白高能光）
    float distCenter = max(length(worldP), 0.5);
    vec3 lCore = -worldP / distCenter;
    float ndlCore = max(dot(worldN, lCore), 0.0);
    float corePower = 1.65 + 4.20 * laserPower + 5.80 * tearProg;
    float coreAtten = corePower / (1.0 + distCenter * distCenter * 0.24);
    vec3 coreLightCol = mix(cyanGlow, starWhite, 0.58 + 0.32 * tearProg);

    vec3 halfCore = normalize(lCore + viewDir);
    float ndhCore = max(dot(worldN, halfCore), 0.0);
    float tdhCore = dot(tangW, halfCore);
    vec3 bTangW = normalize(cross(worldN, tangW));
    float bdhCore = dot(bTangW, halfCore);
    float wardCore = exp(-( (tdhCore * tdhCore) / (roughT * roughT) + (bdhCore * bdhCore) / (roughB * roughB) ) / max(ndhCore * ndhCore, 0.04));
    vec3 specCore = specF0 * (wardCore * 0.42 * ndlCore);

    // 2. 遥远恒星侧逆光（雕刻三层金属巨构的冷冽立体明暗面）
    vec3 lStar = normalize(vec3(-0.62, 0.58, 0.53));
    float ndlStar = max(dot(worldN, lStar), 0.0);
    vec3 starLightCol = (envVariant == 2) ? vec3(1.00, 0.74, 0.42) : vec3(0.88, 0.94, 1.00);
    vec3 halfStar = normalize(lStar + viewDir);
    float ndhStar = max(dot(worldN, halfStar), 0.0);
    float tdhStar = dot(tangW, halfStar);
    float bdhStar = dot(bTangW, halfStar);
    float wardStar = exp(-( (tdhStar * tdhStar) / (roughT * roughT) + (bdhStar * bdhStar) / (roughB * roughB) ) / max(ndhStar * ndhStar, 0.04));
    vec3 specStar = specF0 * (wardStar * 0.55 * ndlStar);

    // 3. 菲涅耳冷青星白金属掠射边缘 + 极夜银河环境蓝光
    float fresnel = stSafePow(1.0 - ndv, 4.0);
    vec3 ambCol = (envVariant == 2) ? vec3(0.028, 0.022, 0.030) : vec3(0.012, 0.036, 0.105);
    vec3 rimSpec = mix(cyanGlow, starWhite, 0.45) * (fresnel * (0.48 + 0.52 * edgeHighlight) * (0.65 + 0.65 * lockProg));

    // 正交锁定共振冲击脉冲（克制聚焦于金属棱角倒角与刻度细丝，保住雕塑立体明暗绝不洗白整环！）
    float lockArc = smoothstep(0.60, 0.99, sin(ang * 6.0 - timeSec * 14.0));
    float lockWave = lockPulse * (0.12 + 0.74 * edgeHighlight + 0.32 * lockArc);
    vec3 lockEmit = mix(cyanGlow, starWhite, 0.68) * (lockWave * 0.68);

    vec3 lit = albedo * (ambCol + coreLightCol * (ndlCore * coreAtten * 0.78) + starLightCol * (ndlStar * 1.18))
             + coreLightCol * (specCore * coreAtten * 0.85)
             + starLightCol * specStar
             + rimSpec;

    outCol = lit + emissive * 0.78 + lockEmit * 0.72;
    outEmit = emissive * 1.02 + lockEmit * 1.05 + rimSpec * 0.32 + coreLightCol * (specCore * coreAtten * 0.38);
}

// 7 枚 SevenStarPattern 蓝宝石八面体星穹棱镜 + 7 道 3D 深度遮挡准直星白冷青聚焦激光
void evalSanctumPrismsAndLasers(
    vec3 relCam,
    vec3 rd,
    vec3 bU,
    vec3 bV,
    vec3 bN,
    float solidHitT,
    float coreShadowWorldR,
    float lockProg,
    float laserPower,
    float tearProg,
    float timeSec,
    int envVariant,
    out vec3 outFxCol,
    out vec3 outFxEmit
) {
    outFxCol = vec3(0.0);
    outFxEmit = vec3(0.0);

    float sites[7];
    sites[0] = RingSitesA.x;
    sites[1] = RingSitesA.y;
    sites[2] = RingSitesA.z;
    sites[3] = RingSitesA.w;
    sites[4] = RingSitesB.x;
    sites[5] = RingSitesB.y;
    sites[6] = RingSitesB.z;

    float orbitSpin = RingSitesB.w;
    float rAnchor = 3.84;

    vec3 cyanLaser = (envVariant == 3) ? vec3(0.30, 0.94, 1.00) : vec3(0.10, 0.90, 1.00);
    vec3 sapphireCol = (envVariant == 2) ? vec3(1.00, 0.66, 0.24) : vec3(0.06, 0.48, 1.00);
    vec3 starWhite = vec3(0.97, 0.99, 1.00);

    // 7 道聚焦激光严格止于中央漆黑奇点光子环外缘，100% 根除激光穿入漆黑视界核心！
    float coreStop = max(0.05, coreShadowWorldR * 1.08);

    for (int i = 0; i < 7; i++) {
        float fi = float(i);
        float sa = sites[i] + orbitSpin;
        float elev = sin(fi * 1.85 + 0.6) * 0.26 * (1.0 - 0.55 * lockProg);
        vec3 pAnchor = (bU * cos(sa) + bV * sin(sa)) * rAnchor + bN * elev;

        // 逐颗依次点亮（第 0 颗在 lockProg=0.05 点燃，第 6 颗在 lockProg=0.68 点燃）
        float igniteTh = 0.04 + fi * 0.105;
        float act = smoothstep(igniteTh, igniteTh + 0.14, lockProg);
        float dIgn = (lockProg - igniteTh - 0.05) / 0.055;
        float ignFlash = exp(-(dIgn * dIgn)) * smoothstep(0.0, 0.08, lockProg);

        // ── A. 蓝宝石八面体星穹棱镜（修长锋利多面晶体切割 + 细锐十字星芒，绝非圆白灯球） ──
        vec3 toAnchor = pAnchor - relCam;
        float tProj = dot(toAnchor, rd);
        if (tProj > 0.2 && tProj < solidHitT + 0.18) {
            vec3 closest = relCam + rd * tProj;
            vec3 dVec = closest - pAnchor;
            float distSq = dot(dVec, dVec);
            if (distSq < 0.60 * 0.60) {
                float dz = dot(dVec, bN);
                float dr = length(dVec - bN * dz);
                float octaMetric = dr * 1.85 + abs(dz) * 0.62;
                float crystalBody = 1.0 - smoothstep(0.14, 0.22, octaMetric);
                float dRim = (octaMetric - 0.17) / 0.025;
                float crystalRim = exp(-(dRim * dRim));
                float facetGlint = smoothstep(0.28, 0.94, abs(sin(stSafeAtan(dr, dz) * 4.0 + timeSec * 2.4 + fi * 1.3)));
                float gemCore = exp(-distSq * 360.0);

                // 相机平面纤细四芒星芒
                vec3 cRight, cUp;
                stSafeOrthoBasis(rd, cRight, cUp);
                vec2 sp = vec2(dot(dVec, cRight), dot(dVec, cUp));
                float spike = (exp(-abs(sp.y) * 92.0 - abs(sp.x) * 8.5) + exp(-abs(sp.x) * 92.0 - abs(sp.y) * 8.5)) * (0.35 + 0.85 * act + 1.4 * ignFlash);

                vec3 gemRgb = mix(sapphireCol, cyanLaser, 0.35 + 0.55 * facetGlint) * (crystalBody * (0.75 + 1.15 * act) + crystalRim * 0.85)
                            + starWhite * (gemCore * (0.85 + 1.45 * act + 2.2 * ignFlash) + spike * 0.52);
                float vis = (tProj < solidHitT) ? 1.0 : 0.0;
                outFxCol += gemRgb * (vis * 0.85);
                outFxEmit += gemRgb * (vis * 1.12);
            }
        }

        // ── B. 准直星白冷青聚焦激光束（精确 3D 射线到线段最短距离 + 严守金属环与漆黑视界双重深度遮挡） ──
        float beamGate = act * laserPower;
        if (beamGate > 0.005) {
            vec3 pStart = pAnchor;
            vec3 pEnd = normalize(pAnchor) * coreStop;
            vec3 seg = pEnd - pStart;
            float segLen2 = max(dot(seg, seg), 1.0e-4);
            vec3 w0 = relCam - pStart;

            float bDot = dot(rd, seg);
            float dDot = dot(rd, w0);
            float eDot = dot(seg, w0);
            float denom = max(segLen2 - bDot * bDot, 1.0e-5);

            float tRay = clamp((bDot * eDot - segLen2 * dDot) / denom, 0.15, 40.0);
            float sSeg = stSaturate((bDot * tRay + eDot) / segLen2);
            vec3 pOnSeg = pStart + seg * sSeg;
            tRay = max(dot(pOnSeg - relCam, rd), 0.15);

            if (tRay < solidHitT) {
                vec3 pOnRay = relCam + rd * tRay;
                float rRayOrigin = length(pOnRay);
                float dBeam = length(pOnRay - pOnSeg);
                float impactB = length(cross(relCam, rd));
                float coreMask = (coreShadowWorldR > 0.02)
                    ? smoothstep(coreShadowWorldR * 0.96, coreShadowWorldR * 1.14, impactB)
                    : 1.0;
                if (dBeam < 0.34 && coreMask > 0.004 && (coreShadowWorldR <= 0.02 || rRayOrigin >= coreShadowWorldR * 1.01)) {
                    float widthScale = mix(1.02, 0.56, sSeg);
                    float wCore = 0.017 * widthScale;
                    float wSheath = 0.076 * widthScale;
                    float core = exp(-(dBeam * dBeam) / (wCore * wCore));
                    float sheath = exp(-(dBeam * dBeam) / (wSheath * wSheath));
                    float pulseFlow = 0.72 + 0.48 * sin(sSeg * 24.0 - timeSec * 19.0 + fi * 1.1);
                    float endFade = smoothstep(0.0, 0.06, sSeg) * (1.0 - smoothstep(0.95, 1.0, sSeg));
                    float contactSpark = smoothstep(0.86, 0.99, sSeg) * tearProg * 1.35;
                    float power = beamGate * coreMask * (pulseFlow * endFade * (0.82 + 0.55 * sSeg) + contactSpark * 0.45);

                    vec3 bCol = cyanLaser * (sheath * 0.50 * power) + starWhite * (core * 1.85 * power);
                    outFxCol += bCol * 0.76;
                    outFxEmit += bCol * 1.18;
                }
            }
        }
    }
}
