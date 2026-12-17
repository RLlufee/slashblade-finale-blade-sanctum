// 湮灭之刃 3.0 SE 3「因果坍缩·时空裂痕」高维空间几何与破碎晶格矩阵公共着色器库（Step T3.3c 高维星群流云版）
// 核心美学母题（0% 龙眼/生物感 · 0% 暖金 · 100% 冷靛原画高维空间美学）：
//   1) 真 4D 旋转超立方体（Tesseract：16 顶点 / 32 棱 / XW·YW·ZW·XY 四平面旋转 / 4D→3D→视窗精确针孔投影）；
//   2) 真 4D 对偶十六胞体（Orthoplex / Hexadecachoron：8 顶点 / 24 棱星钻晶体，与超立方体构成对偶高维形态反差）；
//   3) 远景错落高维正二十面体（Icosahedron：12 顶点 / 30 棱）与极深微缩 4D 线框，构建“透过门缝窥见无尽高维几何星群”的纵深；
//   4) 多层视差破碎空间水晶晶格矩阵（等宽 Voronoi 晶棱 + 三角结晶内切面 + 冷靛/冰青微棱镜切面反光 + 节点微十字星芒）；
//   5) 吞噬联动：devourOverload 拉满时高维星群加速塌缩翻转，W 轴桥接棱与晶格节点迸发克制裂界洋红→冰白脉冲。

vec2 abHash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

// 2D 线段精确平方距离（供高维多面体 3D 棱线解析抗锯齿渲染）
float abSegDist(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-6), 0.0, 1.0);
    return length(pa - ba * h);
}

// 将 4D 超立方体单顶点经 XW / YW / ZW / XY 四平面旋转并透视投影至 3D 空间
vec3 abRotateProject4D(vec4 v, float angXW, float angYW, float angZW, float angXY, float d4) {
    float c = cos(angXW);
    float s = sin(angXW);
    vec2 r = vec2(v.x * c - v.w * s, v.x * s + v.w * c);
    v.x = r.x; v.w = r.y;

    c = cos(angYW); s = sin(angYW);
    r = vec2(v.y * c - v.w * s, v.y * s + v.w * c);
    v.y = r.x; v.w = r.y;

    c = cos(angZW); s = sin(angZW);
    r = vec2(v.z * c - v.w * s, v.z * s + v.w * c);
    v.z = r.x; v.w = r.y;

    c = cos(angXY); s = sin(angXY);
    r = vec2(v.x * c - v.y * s, v.x * s + v.y * c);
    v.x = r.x; v.y = r.y;

    float persp = d4 / max(d4 - v.w, 0.65);
    return v.xyz * persp;
}

// 3D 欧拉旋向（供正二十面体与远景高维几何优雅缓旋）
vec3 abRotate3D(vec3 v, float ax, float ay, float az) {
    float cx = cos(ax), sx = sin(ax);
    v.yz = vec2(v.y * cx - v.z * sx, v.y * sx + v.z * cx);
    float cy = cos(ay), sy = sin(ay);
    v.xz = vec2(v.x * cy - v.z * sy, v.x * sy + v.z * cy);
    float cz = cos(az), sz = sin(az);
    v.xy = vec2(v.x * cz - v.y * sz, v.x * sz + v.y * cz);
    return v;
}

// 评估裂口深渊内一座真 4D 旋转超立方体（Tesseract：16 顶点 / 32 棱 / 真实深度针孔投影）
// 严格在裂口 z=0 光学平坦视窗 pFlat 上按视线斜率 parallaxSlope 向深处 depthZ 投影，零穿出裂口！
void abEvalTesseract4D(
    vec2 pFlat,
    vec2 parallaxSlope,
    vec2 centerOffset,
    float depthZ,
    float scale3D,
    float timeVal,
    float seedPhase,
    float devourOverload,
    float open01,
    float edgeThickness,
    out float outOuterEdge,
    out float outInnerEdge,
    out float outWBridgeEdge,
    out float outVertexStar,
    out float outFacetGlow
) {
    outOuterEdge = 0.0;
    outInnerEdge = 0.0;
    outWBridgeEdge = 0.0;
    outVertexStar = 0.0;
    outFacetGlow = 0.0;

    if (open01 <= 0.06) {
        return;
    }

    // 中心粗包围圆快速剔除（远离超立方体投影区域直接跳过全部 32 条棱计算，极低 GPU 负载）
    vec2 centerProj = centerOffset - parallaxSlope * depthZ;
    float boundR = scale3D * 3.15;
    float centerDist = length(pFlat - centerProj);
    if (centerDist > boundR) {
        return;
    }

    // 吞噬瞬间角速度陡增 + 空间向内急剧塌缩旋转
    float collapse = 1.0 - 0.24 * devourOverload;
    float s3 = scale3D * collapse * (0.58 + 0.42 * min(open01, 1.15));
    float tRot = timeVal * (0.48 + 1.15 * devourOverload) + seedPhase * 1.7;
    float angXW = tRot * 1.08;
    float angYW = tRot * 0.74 + seedPhase * 0.6;
    float angZW = tRot * 0.46 - seedPhase * 0.4;
    float angXY = tRot * 0.58 + seedPhase * 1.1;
    float d4 = mix(3.15, 2.55, devourOverload);

    // 1) 计算 16 个 4D 顶点经 4D→3D→裂口视窗精确针孔投影后的 2D 坐标与深度权重
    vec2 projPts[16];
    float depthW[16];
    for (int i = 0; i < 16; i++) {
        vec4 v4 = vec4(
            ((i & 1) != 0) ? 1.0 : -1.0,
            ((i & 2) != 0) ? 1.0 : -1.0,
            ((i & 4) != 0) ? 1.0 : -1.0,
            ((i & 8) != 0) ? 1.0 : -1.0
        );
        vec3 p3 = abRotateProject4D(v4, angXW, angYW, angZW, angXY, d4) * s3;
        float vDepth = max(depthZ - p3.z, 0.08);
        // 真实针孔透视缩放（前大后小，赋予四维圣器强烈立体纵深感！）
        float persp2 = depthZ / vDepth;
        vec2 q = (centerOffset + p3.xy * persp2) - parallaxSlope * vDepth;
        projPts[i] = q;
        // 前侧顶点更亮，后侧顶点柔和沉入深渊
        depthW[i] = clamp(0.45 + 0.55 * (0.5 + 0.5 * clamp(p3.z / max(s3 * 1.6, 0.01), -1.0, 1.0)), 0.35, 1.15);

        // 16 节点精致微十字星芒
        vec2 dv = pFlat - q;
        float r2 = length(dv);
        float corePin = exp(-r2 / max(edgeThickness * 1.55, 0.0012));
        float crossSp = exp(-abs(dv.x) / max(edgeThickness * 0.55, 0.0005)) * exp(-abs(dv.y) / max(edgeThickness * 5.2, 0.003))
            + exp(-abs(dv.y) / max(edgeThickness * 0.55, 0.0005)) * exp(-abs(dv.x) / max(edgeThickness * 5.2, 0.003));
        outVertexStar = max(outVertexStar, (corePin * 0.85 + crossSp * 0.42) * depthW[i]);
    }

    // 2) 精确遍历全部 32 条 4D 棱（位运算生成全部汉明距离=1 的顶点对：4 组轴向 × 8 条棱）
    float invThick = 1.0 / max(edgeThickness, 0.0008);
    for (int axis = 0; axis < 4; axis++) {
        int bit = 1 << axis;
        for (int i = 0; i < 16; i++) {
            if ((i & bit) != 0) {
                continue;
            }
            int j = i | bit;
            float dSeg = abSegDist(pFlat, projPts[i], projPts[j]);
            float dWeight = 0.5 * (depthW[i] + depthW[j]);
            float lineCore = exp(-dSeg * invThick * 1.15) * dWeight;
            float lineHalo = exp(-dSeg * invThick * 0.36) * dWeight * 0.24;
            float val = lineCore + lineHalo;

            if (axis == 3) {
                // 第 4 维 W 轴桥接棱（连接内外立方体，吞噬过载瞬间主导洋红/星白脉冲！）
                outWBridgeEdge = max(outWBridgeEdge, val);
            } else if ((i & 8) != 0) {
                outOuterEdge = max(outOuterEdge, val);
            } else {
                outInnerEdge = max(outInnerEdge, val);
            }
        }
    }

    // 3) 4D 水晶半透明内核微光（让超立方体带有剔透晶面体积感而非干瘪线框）
    float coreSphere = exp(-pow(centerDist / max(s3 * 1.55, 0.02), 2.2));
    float crystalFill = clamp((outOuterEdge + outInnerEdge + outWBridgeEdge) * 0.22, 0.0, 0.45);
    outFacetGlow = coreSphere * (0.24 + 0.35 * crystalFill + 0.25 * devourOverload);
}

// 评估裂口深渊内一座真 4D 对偶十六胞体（Orthoplex / Hexadecachoron：8 顶点 / 24 棱星钻晶体，超立方体精确数学对偶）
// 轮廓锋锐剔透如多维星钻，与超立方体的正交刚毅、二十面体的晶球结构形成鲜明高维形态反差！
void abEvalOrthoplex4D(
    vec2 pFlat,
    vec2 parallaxSlope,
    vec2 centerOffset,
    float depthZ,
    float scale3D,
    float timeVal,
    float seedPhase,
    float devourOverload,
    float open01,
    float edgeThickness,
    out float outEqEdge,
    out float outWEdge,
    out float outVertexStar,
    out float outFacetGlow
) {
    outEqEdge = 0.0;
    outWEdge = 0.0;
    outVertexStar = 0.0;
    outFacetGlow = 0.0;

    if (open01 <= 0.07) {
        return;
    }

    vec2 centerProj = centerOffset - parallaxSlope * depthZ;
    float boundR = scale3D * 2.65;
    float centerDist = length(pFlat - centerProj);
    if (centerDist > boundR) {
        return;
    }

    float collapse = 1.0 - 0.20 * devourOverload;
    float s3 = scale3D * collapse * (0.58 + 0.42 * min(open01, 1.15));
    float tRot = timeVal * (0.52 + 1.05 * devourOverload) + seedPhase * 1.35;
    float angXW = -tRot * 0.96 + seedPhase * 0.8;
    float angYW = tRot * 0.68 - seedPhase * 0.5;
    float angZW = tRot * 0.82 + seedPhase * 1.2;
    float angXY = -tRot * 0.44 + seedPhase * 0.4;
    float d4 = mix(2.95, 2.40, devourOverload);

    // 8 个 4D 正轴体单位顶点：(±1,0,0,0), (0,±1,0,0), (0,0,±1,0), (0,0,0,±1)
    vec4 rawV[8] = vec4[8](
        vec4( 1.0,  0.0,  0.0,  0.0), vec4(-1.0,  0.0,  0.0,  0.0),
        vec4( 0.0,  1.0,  0.0,  0.0), vec4( 0.0, -1.0,  0.0,  0.0),
        vec4( 0.0,  0.0,  1.0,  0.0), vec4( 0.0,  0.0, -1.0,  0.0),
        vec4( 0.0,  0.0,  0.0,  1.0), vec4( 0.0,  0.0,  0.0, -1.0)
    );

    vec2 projPts[8];
    float depthW[8];
    for (int i = 0; i < 8; i++) {
        vec3 p3 = abRotateProject4D(rawV[i], angXW, angYW, angZW, angXY, d4) * s3;
        float vDepth = max(depthZ - p3.z, 0.08);
        float persp2 = depthZ / vDepth;
        vec2 q = (centerOffset + p3.xy * persp2) - parallaxSlope * vDepth;
        projPts[i] = q;
        depthW[i] = clamp(0.45 + 0.55 * (0.5 + 0.5 * clamp(p3.z / max(s3 * 1.45, 0.01), -1.0, 1.0)), 0.35, 1.15);

        vec2 dv = pFlat - q;
        float r2 = length(dv);
        float corePin = exp(-r2 / max(edgeThickness * 1.50, 0.0011));
        float crossSp = exp(-abs(dv.x) / max(edgeThickness * 0.52, 0.0005)) * exp(-abs(dv.y) / max(edgeThickness * 4.8, 0.0028))
            + exp(-abs(dv.y) / max(edgeThickness * 0.52, 0.0005)) * exp(-abs(dv.x) / max(edgeThickness * 4.8, 0.0028));
        outVertexStar = max(outVertexStar, (corePin * 0.85 + crossSp * 0.40) * depthW[i]);
    }

    // 精确遍历全部 24 条 4D 十六胞体棱（连接所有非对跖顶点对 (i>>1) != (j>>1)）
    float invThick = 1.0 / max(edgeThickness, 0.0008);
    for (int i = 0; i < 8; i++) {
        int pairI = i >> 1;
        for (int j = i + 1; j < 8; j++) {
            if ((j >> 1) == pairI) {
                continue;
            }
            float dSeg = abSegDist(pFlat, projPts[i], projPts[j]);
            float dWeight = 0.5 * (depthW[i] + depthW[j]);
            float val = (exp(-dSeg * invThick * 1.18) + exp(-dSeg * invThick * 0.38) * 0.20) * dWeight;
            if (j >= 6) {
                // 涉及第四维 ±W 极点的 12 条高维棱
                outWEdge = max(outWEdge, val);
            } else {
                // 3D 赤道正八面体 12 条棱
                outEqEdge = max(outEqEdge, val);
            }
        }
    }

    float coreSphere = exp(-pow(centerDist / max(s3 * 1.32, 0.02), 2.3));
    float crystalFill = clamp((outEqEdge + outWEdge) * 0.24, 0.0, 0.45);
    outFacetGlow = coreSphere * (0.22 + 0.34 * crystalFill + 0.22 * devourOverload);
}

// 评估深处错落悬浮的「高维正二十面体（Icosahedron：12 顶点 / 30 棱）」，丰富门缝深渊几何纵深与层次
void abEvalIcosahedron3D(
    vec2 pFlat,
    vec2 parallaxSlope,
    vec2 centerOffset,
    float depthZ,
    float scale3D,
    float timeVal,
    float seedPhase,
    float open01,
    float edgeThickness,
    out float outEdge,
    out float outStar,
    out float outFacet
) {
    outEdge = 0.0;
    outStar = 0.0;
    outFacet = 0.0;

    if (open01 <= 0.08) {
        return;
    }

    vec2 centerProj = centerOffset - parallaxSlope * depthZ;
    float centerDist = length(pFlat - centerProj);
    if (centerDist > scale3D * 2.45) {
        return;
    }

    float s3 = scale3D * (0.60 + 0.40 * min(open01, 1.15));
    float t = timeVal * 0.34 + seedPhase;
    float ax = t * 0.72;
    float ay = t * 1.05 + seedPhase;
    float az = t * 0.41;

    // 黄金比例正二十面体 12 顶点（归一化半径 1.0）
    const float A = 0.5257311;
    const float B = 0.8506508;
    vec3 rawV[12] = vec3[12](
        vec3(-A,  B,  0.0), vec3( A,  B,  0.0), vec3(-A, -B,  0.0), vec3( A, -B,  0.0),
        vec3( 0.0, -A,  B), vec3( 0.0,  A,  B), vec3( 0.0, -A, -B), vec3( 0.0,  A, -B),
        vec3( B,  0.0, -A), vec3( B,  0.0,  A), vec3(-B,  0.0, -A), vec3(-B,  0.0,  A)
    );

    vec2 proj[12];
    float dw[12];
    for (int i = 0; i < 12; i++) {
        vec3 p3 = abRotate3D(rawV[i], ax, ay, az) * s3;
        float vDepth = max(depthZ - p3.z, 0.12);
        float persp = depthZ / vDepth;
        vec2 q = (centerOffset + p3.xy * persp) - parallaxSlope * vDepth;
        proj[i] = q;
        dw[i] = clamp(0.42 + 0.58 * (0.5 + 0.5 * clamp(p3.z / max(s3, 0.01), -1.0, 1.0)), 0.30, 1.05);

        float r2 = length(pFlat - q);
        outStar = max(outStar, exp(-r2 / max(edgeThickness * 1.5, 0.0012)) * dw[i]);
    }

    // 30 条正二十面体精确无重复棱索引（12 顶点各 5 度，总计 30 条）
    const int eA[30] = int[30](
        0, 0, 0, 0, 0,  1, 1, 1, 1,  2, 2, 2, 2, 2,  3, 3, 3, 3,
        4, 4, 4,  5, 5,  6, 6, 6,  7, 7,  8, 10
    );
    const int eB[30] = int[30](
        1, 5, 7, 10, 11,  5, 7, 8, 9,  3, 4, 6, 10, 11,  4, 6, 8, 9,
        5, 9, 11,  9, 11,  7, 8, 10,  8, 10,  9, 11
    );
    float invThick = 1.0 / max(edgeThickness, 0.0008);
    for (int k = 0; k < 30; k++) {
        int ia = eA[k];
        int ib = eB[k];
        float dSeg = abSegDist(pFlat, proj[ia], proj[ib]);
        float w = 0.5 * (dw[ia] + dw[ib]);
        outEdge = max(outEdge, (exp(-dSeg * invThick * 1.15) + exp(-dSeg * invThick * 0.36) * 0.18) * w);
    }

    outFacet = exp(-pow(centerDist / max(s3 * 1.25, 0.02), 2.4)) * 0.30;
}

// 评估「裂缝.jpg」灵魂：立体破碎高维水晶晶格矩阵（Voronoi 等宽晶棱 + 内三角结晶线 + 冷棱镜晶面色散 + 节点星芒）
void abEvalCrystalMatrixLayer(
    vec2 uvLayer,
    float scaleFreq,
    float seedPhase,
    float timeVal,
    float edgeWidth,
    out float outGridLine,
    out float outSubTriLine,
    out float outNodeStar,
    out vec3 outFacetPrismTint,
    out float outFacetAlpha
) {
    vec2 p = uvLayer * scaleFreq + vec2(seedPhase * 1.73, seedPhase * 2.41);
    vec2 n = floor(p);
    vec2 f = fract(p);

    vec2 bestOff = vec2(0.0);
    vec2 bestCell = vec2(0.0);
    float d1 = 8.0;
    float d2 = 8.0;
    float d3 = 8.0;

    // 第一遍：求最近晶胞点（含轻微高维呼吸律动）
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec2 g = vec2(float(i), float(j));
            vec2 rnd = abHash22(n + g);
            vec2 o = 0.5 + 0.42 * sin(timeVal * 0.18 + 6.2831853 * rnd);
            vec2 r = g + o - f;
            float d = dot(r, r);
            if (d < d1) {
                d3 = d2;
                d2 = d1;
                d1 = d;
                bestOff = r;
                bestCell = n + g;
            } else if (d < d2) {
                d3 = d2;
                d2 = d;
            } else if (d < d3) {
                d3 = d;
            }
        }
    }

    // 第二遍：精确到多边形 Voronoi 晶棱的欧氏垂直距离（真等宽直线锐棱，彻底告别畸变曲线！）
    float minEdgeDist = 8.0;
    float secondEdgeDist = 8.0;
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec2 g = vec2(float(i), float(j));
            vec2 cell = n + g;
            if (abs(cell.x - bestCell.x) < 0.1 && abs(cell.y - bestCell.y) < 0.1) {
                continue;
            }
            vec2 rnd = abHash22(cell);
            vec2 o = 0.5 + 0.42 * sin(timeVal * 0.18 + 6.2831853 * rnd);
            vec2 r = g + o - f;
            vec2 diff = r - bestOff;
            float diffLen = max(length(diff), 1.0e-5);
            float ed = dot(0.5 * (bestOff + r), diff / diffLen);
            if (ed < minEdgeDist) {
                secondEdgeDist = minEdgeDist;
                minEdgeDist = ed;
            } else if (ed < secondEdgeDist) {
                secondEdgeDist = ed;
            }
        }
    }

    // 主多边形晶棱（极细锋锐水晶骨架）
    outGridLine = exp(-minEdgeDist / max(edgeWidth, 0.004));

    // 多面体内部微细三角结晶切面线（营造裂缝.jpg 里晶体多面体折射结构感）
    vec2 cellRnd = abHash22(bestCell);
    float diagAng = cellRnd.x * 3.1415926;
    vec2 diagDir = vec2(cos(diagAng), sin(diagAng));
    float diagDist = abs(dot(bestOff, diagDir));
    outSubTriLine = exp(-diagDist / max(edgeWidth * 0.72, 0.003)) * (0.35 + 0.65 * step(0.32, cellRnd.y));

    // 三晶棱交汇顶点处绽放精致十字星芒节点（minEdgeDist 与 secondEdgeDist 同时趋近 0）
    float cornerDist = length(vec2(minEdgeDist, secondEdgeDist));
    outNodeStar = exp(-cornerDist / max(edgeWidth * 2.1, 0.008));

    // 半透明水晶多面体切面冷棱镜反光（皇家蓝 / 冰青 / 极克制微靛紫折射，0% 暖黄！）
    float facetSlope = dot(normalize(bestOff + vec2(1.0e-4)), vec2(cos(cellRnd.y * 6.283), sin(cellRnd.y * 6.283)));
    float prismBand = smoothstep(0.15, 0.92, 0.5 + 0.5 * facetSlope);
    float innerSheen = exp(-minEdgeDist * 5.8) * 0.65 + 0.18 * smoothstep(0.45, 0.95, cellRnd.x);
    vec3 cFacetBlue = vec3(0.055, 0.24, 0.72);
    vec3 cFacetCyan = vec3(0.16, 0.84, 1.00);
    vec3 cFacetViolet = vec3(0.42, 0.20, 0.92);
    outFacetPrismTint = mix(mix(cFacetBlue, cFacetViolet, cellRnd.y * 0.65), cFacetCyan, prismBand * 0.70);
    outFacetAlpha = clamp(innerSheen * (0.28 + 0.72 * step(0.28, cellRnd.x)), 0.0, 0.55);
}
