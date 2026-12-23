#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_sa_common.glsl>

// =================================================================================================
// 湮灭之刃 SA 导演过场 · Act II「高维审视·碎星终焉核」
// 对应原画 annihilation_blade.png 右上角构图：
//   1. 高对比度天体光影：左下方约 78% 球面为低亮度近黑壳体（不绘制球面网格与大面积灰雾），
//      左上方球缘渲染窄弧形的银白→青白→深蓝逆光新月边缘（Crescent Rim）；
//   2. 中心偏右断崖裂口与右上缺口：仅在右侧崩解区切开分叉裂缝，显露内部亮靛紫与青白色核心；
//   3. 18 块射线-凸多面体（Ray-ConvexPolyhedron）求交的多面体碎岩块与斜穿星体的暗尘碎石环带，
//      表现为暗色折面剪影与朝向星核内侧的窄蓝光边缘；
//   4. 对应原画的 1~1.5px 交叉椭圆星轨、辅助切线与空心菱形游标（含 3D 前后深度遮挡），
//      缺口内部嵌套细线 4D 超立方体核心与纵向高维审视裂口。
// =================================================================================================

uniform sampler2D Sampler0; // 上一幕交叉混合源（Act I -> Act II 转场）
uniform sampler2D Sampler1; // 上一幕 Emit
uniform sampler2D Sampler2; // 1024² 冷靛哈勃星云 (TERMINUS_CAUSALITY_NEBULA)
uniform sampler2D Sampler3; // 64×64 蓝噪声
uniform sampler3D Noise3D;  // 64³ 体积噪声（GL_TEXTURE12）

uniform vec2 OutSize;
uniform vec4 FrameMeta;  // x=frameIdx, y=timeSec, z=seed01, w=qualitySteps
uniform vec4 ActMeta;    // x=actProgress(0..1), y=slitOpen(0..1), z=prevBlendWeight(0..1), w=alertTension(0..1)
uniform vec4 CamMeta;    // x=camYawRad, y=camPitchRad, z=camDist, w=camRollRad

in vec2 texCoord;
out vec4 outColor;
out vec4 outEmit;

// 解析射线-球交点（返回 vec2(tNear, tFar)，无交则 tNear > tFar）
vec2 intersectSphere(vec3 ro, vec3 rd, float rad) {
    float b = dot(ro, rd);
    float c = dot(ro, ro) - rad * rad;
    float h = b * b - c;
    if (h < 0.0) {
        return vec2(1.0, -1.0);
    }
    h = sqrt(h);
    return vec2(-b - h, -b + h);
}

// 射线-凸六面体碎岩求交（6 组非对称倾斜平面半空间裁切，生成棱角多面体）
bool intersectSharpRock(vec3 ro, vec3 rd, vec3 center, float scale, float rockSeed, float rotPh, out float tHit, out vec3 hitNormal) {
    vec3 relRo = ro - center;
    // 包围球快速早期剔除
    float b = dot(relRo, rd);
    float c = dot(relRo, relRo) - (scale * 1.45) * (scale * 1.45);
    if (b * b - c < 0.0) {
        tHit = 999.0;
        hitNormal = vec3(0.0, 1.0, 0.0);
        return false;
    }

    float ca = cos(rotPh), sa = sin(rotPh);
    mat2 rMat = mat2(ca, -sa, sa, ca);

    float tNear = 0.05;
    float tFar = 999.0;
    vec3 bestN = vec3(0.0, 1.0, 0.0);

    // 6 个非对称斜切面法线，用于生成带棱角的碎岩几何
    const vec3 baseNormals[6] = vec3[6](
        vec3( 0.86,  0.34,  0.38),
        vec3(-0.79,  0.48,  0.38),
        vec3( 0.18, -0.91,  0.37),
        vec3( 0.24,  0.52, -0.82),
        vec3(-0.55, -0.42, -0.72),
        vec3( 0.42, -0.22,  0.88)
    );

    for (int i = 0; i < 6; i++) {
        vec3 h = abSaHash33(vec3(rockSeed * 17.3 + float(i) * 5.1, float(i) * 2.7, rockSeed * 9.2));
        vec3 n = normalize(baseNormals[i] + (h - 0.5) * 0.42);
        n.xz = rMat * n.xz;
        n.xy = rMat * n.xy;

        float planeD = scale * mix(0.42, 0.88, h.z);
        float denom = dot(rd, n);
        float dist = planeD - dot(relRo, n);

        if (abs(denom) < 1.0e-5) {
            if (dist < 0.0) {
                tHit = 999.0;
                hitNormal = bestN;
                return false;
            }
        } else {
            float t = dist / denom;
            if (denom < 0.0) {
                if (t > tNear) {
                    tNear = t;
                    bestN = n;
                }
            } else {
                tFar = min(tFar, t);
            }
            if (tNear > tFar) {
                tHit = 999.0;
                hitNormal = bestN;
                return false;
            }
        }
    }

    tHit = tNear;
    hitNormal = bestN;
    return tNear < tFar && tNear > 0.05;
}

// 分叉窄裂纹函数（Ridge FBM，用于右侧崩解区，避免均质 Voronoi 六边形网格）
float evalTectonicRift(vec3 p) {
    vec2 q = vec2(stSafeAtan(p.z, p.x) * 2.4 + p.y * 0.8, p.y * 2.8 - p.x * 0.5);
    float r1 = 1.0 - abs(stFbm2(q * 1.9) * 2.0 - 1.0);
    float r2 = 1.0 - abs(stFbm2(q * 4.3 + vec2(r1 * 0.65, -r1 * 0.45)) * 2.0 - 1.0);
    return pow(clamp(r1, 0.0, 1.0), 5.5) * 0.72 + pow(clamp(r2, 0.0, 1.0), 7.5) * 0.48;
}

// 斜穿星体的暗色碎石尘带与 3 道 1~1.5px 交叉椭圆轨道（按 occluderDist 执行 3D 前后遮挡）
void evalDebrisBeltAndFineOrbits(
    vec3 ro, vec3 rd, float t, float actP, float alertT, float occluderDist,
    inout vec3 col, inout vec3 emit
) {
    // 1. 左下至右上倾斜的碎石暗尘环带（含遮光暗尘、内圈冷色星流与小尺寸碎砾）
    vec3 beltN = normalize(vec3(-0.48, 0.74, 0.47));
    float bDenom = dot(rd, beltN);
    if (abs(bDenom) > 1.0e-4) {
        float bHitT = -dot(ro, beltN) / bDenom;
        if (bHitT > 0.15 && bHitT < occluderDist) {
            vec3 hp = ro + rd * bHitT;
            float r = length(hp);
            if (r > 1.28 && r < 2.95) {
                vec3 uAx = normalize(cross(beltN, vec3(0.0, 1.0, 0.0)));
                vec3 vAx = cross(beltN, uAx);
                float ang = stSafeAtan(dot(hp, vAx), dot(hp, uAx)) - t * 0.12;
                float radial01 = (r - 1.28) / (2.95 - 1.28);
                float beltEnv = sin(clamp(radial01, 0.0, 1.0) * ST_PI);

                float swirlA = stFbm2(vec2(ang * 3.5 + r * 2.2, r * 6.8 - t * 0.08));
                float swirlB = stFbm2(vec2(ang * 9.0 - r * 3.4, r * 14.0));
                // 暗色尘带吸收遮罩（压暗背景以形成斜向暗尘环）
                float darkDust = smoothstep(0.32, 0.76, swirlA) * beltEnv * 0.76;
                col = mix(col, AB_SA_ABYSS * 0.25, darkDust);

                // 靠近残星内环的冷蓝色细丝与稀疏小点碎砾高光
                float innerStream = pow(clamp(swirlB, 0.0, 1.0), 3.2) * exp(-(r - 1.30) * 2.6) * beltEnv;
                vec2 gritCell = floor(vec2(ang * 64.0, r * 42.0));
                vec2 gritF = fract(vec2(ang * 64.0, r * 42.0)) - 0.5;
                vec2 gh = abSaHash22(gritCell);
                float grit = step(0.86, gh.x) * exp(-dot(gritF, gritF) * 28.0) * beltEnv;
                // 大部分碎石保持暗色剪影，少量迎向星核的一侧带弱青光
                col = mix(col, vec3(0.002, 0.004, 0.012), grit * 0.85);
                float litGrit = grit * step(0.94, gh.y);

                vec3 streamCol = mix(AB_SA_ROYAL, AB_SA_CYAN, 0.52) * (innerStream * 0.95)
                               + AB_SA_SILVER * (litGrit * 0.85);
                col += streamCol * 0.65;
                emit += streamCol * 1.45;
            }
        }
    }

    // 2. 3 道 1~1.5px 交叉椭圆轨道线
    vec3 normals[3];
    normals[0] = normalize(vec3(-0.46, 0.75, 0.47));
    normals[1] = normalize(vec3( 0.58, 0.62, 0.53));
    normals[2] = normalize(vec3( 0.22, -0.42, 0.88));
    float radii[3] = float[3](1.96, 2.28, 1.66);

    for (int i = 0; i < 3; i++) {
        vec3 n = normals[i];
        float denom = dot(rd, n);
        if (abs(denom) < 1.0e-4) {
            continue;
        }
        float hitT = -dot(ro, n) / denom;
        if (hitT <= 0.15 || hitT >= occluderDist) {
            continue;
        }
        vec3 hitP = ro + rd * hitT;
        float r = length(hitP);
        float dR = abs(r - radii[i]);
        // 自适应抗锯齿窄线宽（约 1.2~1.5px）
        float lineHalfW = clamp(hitT * 0.0014, 0.0035, 0.009);
        if (dR > lineHalfW * 5.0) {
            continue;
        }

        vec3 uAx = normalize(cross(n, abs(n.y) > 0.9 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0)));
        vec3 vAx = cross(n, uAx);
        float ang = stSafeAtan(dot(hitP, vAx), dot(hitP, uAx)) + t * (0.16 - float(i) * 0.11) * ((i & 1) == 0 ? 1.0 : -1.0);

        // 保留少量不对称断口，叠加窄刻度线与空心小菱形锚点
        float arcGap = smoothstep(0.08, 0.16, abs(sin(ang * 1.5 + float(i) * 2.1)));
        float hairline = exp(-dR / lineHalfW) * arcGap;
        float fineTick = smoothstep(0.985, 0.998, abs(cos(ang * 24.0))) * exp(-dR / (lineHalfW * 2.8)) * arcGap;
        float sweep = pow(0.5 + 0.5 * sin(ang - t * 1.8 + float(i) * 2.0), 14.0);

        vec3 orbitTint = (i == 0) ? AB_SA_SILVER : mix(AB_SA_CYAN, AB_SA_SILVER, 0.45);
        vec3 hotTint = mix(orbitTint, AB_SA_MAGENTA, alertT * 0.42 * sweep);
        vec3 eAdd = orbitTint * (hairline * 0.85 + fineTick * 0.95) + hotTint * (hairline * sweep * 2.15);

        col += eAdd * 0.58;
        emit += eAdd * 1.42;
    }
}

void main() {
    vec2 uv = texCoord;
    float aspect = OutSize.x / max(OutSize.y, 1.0);
    vec2 screenP = (uv - 0.5) * vec2(aspect, 1.0);
    if (abs(CamMeta.w) > 1.0e-4) {
        screenP = stRot2(CamMeta.w) * screenP;
    }

    float t = FrameMeta.y;
    float seed = FrameMeta.z;
    float actP = clamp(ActMeta.x, 0.0, 1.0);
    float slitOpen = clamp(ActMeta.y, 0.0, 1.0);
    float prevW = clamp(ActMeta.z, 0.0, 1.0);
    float alertT = clamp(ActMeta.w, 0.0, 1.0);

    // 环绕碎星核的轨道机位（将崩解缺口置于右上构图位置）
    float yaw = CamMeta.x * 0.45;
    float pitch = CamMeta.y * 0.55;
    float camDist = max(CamMeta.z, 3.35);
    vec3 camPos = vec3(
        sin(yaw) * cos(pitch) * camDist,
        sin(pitch) * camDist,
        cos(yaw) * cos(pitch) * camDist
    );
    vec3 camFwd = normalize(-camPos);
    vec3 camRight = normalize(cross(camFwd, vec3(0.0, 1.0, 0.0)));
    vec3 camUp = cross(camRight, camFwd);
    vec3 rd = normalize(camFwd * 1.42 + camRight * screenP.x + camUp * screenP.y);

    // 1. 低亮度背景基底（保持 >70% 暗色区域，突出左上新月弧光与右侧碎岩剪影）
    vec3 col = abSaDeepStarfield(rd, t) * 0.58;
    vec2 nebUv = fract(vec2(stSafeAtan(rd.x, rd.z) / ST_TAU + 0.5 + actP * 0.02, rd.y * 0.5 + 0.5));
    vec3 neb = max(stSanitize(textureLod(Sampler2, nebUv, 0.0).rgb), vec3(0.0));
    float backNebMask = smoothstep(-0.18, 0.72, screenP.x * 0.75 + screenP.y * 0.25) * exp(-dot(screenP, screenP) * 1.05);
    col += mix(AB_SA_ROYAL, AB_SA_INDIGO, 0.35) * (stLuma(neb) * (0.07 + 0.28 * backNebMask));
    vec3 emit = vec3(0.0);

    // 2. 崩解残星本体（半径 R=1.22，右中偏上象限缺口，位于 2.39:1 画幅构图区内）
    float planetR = 1.22;
    vec2 sph = intersectSphere(camPos, rd, planetR);
    float occluderDist = 999.0;
    vec3 breakDir = normalize(vec3(0.80, 0.22, 0.34)); // 降低 Y 仰角，使碎岩分布落在 2.39:1 画幅内

    // 左上逆光新月主光源（左上球缘呈现窄冷银蓝弧光，左下方大面积保持暗色）
    vec3 crescentLight = normalize(vec3(-0.82, 0.50, -0.28));

    if (sph.x > 0.0 && sph.x < sph.y) {
        vec3 pHit = camPos + rd * sph.x;
        vec3 n = normalize(pHit);
        vec3 pSurf = pHit;
        pSurf.xz = stRot2(actP * 0.22) * pSurf.xz;

        // 断崖切口（折角岩石剪影，避免宽白描边）
        float cliffJag = (stFbm2(vec2(stSafeAtan(pSurf.y, pSurf.x) * 4.2, pSurf.z * 3.6 + seed * 5.0)) - 0.5) * 0.34
                       + (stFbm2(pSurf.xy * 9.0) - 0.5) * 0.15;
        float breakField = dot(n, breakDir) + cliffJag;

        if (breakField < 0.44) {
            occluderDist = sph.x;
            float ndl = max(dot(n, crescentLight), 0.0);
            float rimGrazing = pow(1.0 - max(dot(n, -rd), 0.0), 6.2);

            // 1) 约 80% 暗色壳体（#010208）与左上窄冷银蓝弧光，避免左半球整体提亮
            float crescentArc = rimGrazing * smoothstep(0.05, 0.72, dot(n, crescentLight));
            vec3 n3 = textureLod(Noise3D, pSurf * 2.6, 0.0).rgb;
            vec3 darkCrust = mix(vec3(0.0012, 0.0024, 0.008), AB_SA_ROYAL * 0.18, pow(ndl, 3.2) * (0.35 + 0.65 * n3.r));
            vec3 crescentCol = mix(AB_SA_ROYAL, mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.65), smoothstep(0.18, 0.82, crescentArc)) * (crescentArc * 1.95);

            // 2) 仅在中心偏右至缺口处绘制高对比度裂缝（保留 1px 窄切口亮线与暗蓝紫裂纹）
            float fractureMask = pow(smoothstep(-0.12, 0.42, breakField), 1.45);
            float riftVein = evalTectonicRift(pSurf) * fractureMask;
            float razorCliff = exp(-abs(breakField - 0.435) * 95.0);

            vec3 veinCol = mix(AB_SA_ROYAL * 1.3, AB_SA_INDIGO * 1.4, smoothstep(0.10, 0.45, riftVein));
            veinCol = mix(veinCol, AB_SA_CYAN, smoothstep(0.42, 0.78, riftVein));
            veinCol = mix(veinCol, AB_SA_STAR_WHITE, smoothstep(0.72, 0.96, riftVein));

            col = darkCrust + crescentCol + veinCol * (riftVein * 1.15) + AB_SA_CYAN * (razorCliff * 0.65);
            emit = crescentCol * 1.45
                 + veinCol * (riftVein * (2.6 + 1.4 * alertT))
                 + mix(AB_SA_CYAN, AB_SA_MAGENTA, alertT * 0.45) * (razorCliff * 2.4);
        } else {
            // 右侧缺口内部：低亮度深蓝腔体与嵌套的 1.2px 细线 4D 超立方体核心
            float distCore = length(cross(camPos, rd));
            float innerCavity = exp(-distCore * distCore * 3.8);
            float plasma = stFbm2(screenP * 6.5 + vec2(-t * 0.22, t * 0.16));
            float hotCore = pow(clamp(plasma, 0.0, 1.0), 2.8) * innerCavity;

            vec2 coreOffsetP = screenP - vec2(0.16, 0.04);
            vec2 tess = abSaTesseractField(coreOffsetP, t * 0.62 + seed * 6.28, 0.29);
            float tessWire = exp(-tess.x * 295.0) * smoothstep(0.58, 0.10, length(coreOffsetP));
            vec3 tessCol = mix(AB_SA_CYAN, mix(AB_SA_STAR_WHITE, AB_SA_MAGENTA, alertT * 0.55), tess.y);

            vec3 marrow = mix(AB_SA_ABYSS, AB_SA_ROYAL, 0.55) * (innerCavity * 0.42)
                        + mix(AB_SA_INDIGO, AB_SA_CYAN, 0.65) * (hotCore * 0.68)
                        + tessCol * (tessWire * 0.96);
            col += marrow;
            emit += AB_SA_CYAN * (hotCore * 1.85) + tessCol * (tessWire * (2.75 + 1.4 * alertT));
        }
    } else {
        // 仅在左上新月侧叠加窄冷蓝大气弧（宽度 0.025，避免大面积散光晕）
        float closestR = length(cross(camPos, rd));
        vec3 nearDir = normalize(camPos + rd * max(dot(-camPos, rd), 0.0));
        float litSide = smoothstep(0.12, 0.80, dot(nearDir, crescentLight));
        float thinAtmo = exp(-max(closestR - planetR, 0.0) * 32.0) * step(planetR * 0.99, closestR) * litSide;
        col += mix(AB_SA_ROYAL, AB_SA_CYAN, 0.55) * (thinAtmo * 0.55);
        emit += AB_SA_CYAN * (thinAtmo * 1.05);
    }

    // 3. 右中偏上崩解区飞散的 24 块凸多面体碎岩（限定在画幅内，暗色剪影配窄冷蓝背光边）
    for (int r = 0; r < 24; r++) {
        float rf = float(r);
        vec3 rh = abSaHash33(vec3(rf * 7.13 + seed * 11.0, rf * 3.71, seed * 23.7));
        // 水平向右分布，垂直范围收敛在 2.39:1 画幅高度内，避免被黑边裁切
        vec3 coneJitter = (rh - 0.5) * vec3(0.75, 0.52, 0.82);
        vec3 ejectDir = normalize(breakDir * 1.35 + coneJitter * 0.62);
        float radialDist = planetR * mix(0.84, 1.92, pow(rh.x, 0.75)) + actP * (0.08 + 0.14 * rh.y);
        vec3 rockPos = ejectDir * radialDist;
        float rockScale = mix(0.17, 0.048, pow(rh.x, 0.62));

        float tRock;
        vec3 nRock;
        if (intersectSharpRock(camPos, rd, rockPos, rockScale, rf + seed * 10.0, t * (0.25 + rh.z * 0.45) + rf, tRock, nRock)) {
            if (tRock < occluderDist) {
                occluderDist = tRock;
                vec3 toMarrow = normalize(vec3(0.15, 0.04, 0.08) - rockPos);
                float backLit = pow(max(dot(nRock, toMarrow), 0.0), 2.0);
                float graze = pow(1.0 - max(dot(nRock, -rd), 0.0), 3.0);

                // 碎岩主体为近黑剪影，朝向星核内侧的棱面带高对比度深蓝至青白边缘光
                vec3 rockBody = vec3(0.0015, 0.003, 0.010)
                              + AB_SA_ROYAL * (backLit * 0.52)
                              + AB_SA_CYAN * (backLit * graze * 1.45 + graze * 0.18);
                col = rockBody;
                emit = mix(AB_SA_ROYAL, AB_SA_CYAN, 0.78) * (backLit * graze * 3.1 + backLit * 0.65);
            }
        }
    }

    // 4. 斜穿星体的暗尘碎石环带与 3 道 1~1.5px 交叉椭圆轨道（含深度遮挡）
    evalDebrisBeltAndFineOrbits(camPos, rd, t, actP, alertT, occluderDist, col, emit);

    // 5. 右上角 1px 几何辅助斜切线与空心小菱形游标
    {
        float dLine1 = abs(dot(screenP - vec2(0.08, 0.05), normalize(vec2(0.82, 0.57))));
        float dLine2 = abs(dot(screenP - vec2(0.16, 0.02), normalize(vec2(-0.34, 0.94))));
        float span1 = smoothstep(0.68, 0.18, length(screenP - vec2(0.10, 0.06)));
        float geoHair = (exp(-dLine1 * 560.0) * 0.55 + exp(-dLine2 * 580.0) * 0.45) * span1;

        // 2 枚 1px 空心小菱形游标
        vec2 dPosA = screenP - vec2(0.36, -0.06);
        vec2 dPosB = screenP - vec2(-0.18, 0.12);
        float diaA = exp(-abs((abs(dPosA.x) + abs(dPosA.y)) - 0.022) * 520.0);
        float diaB = exp(-abs((abs(dPosB.x) + abs(dPosB.y)) - 0.016) * 520.0);

        vec3 markCol = AB_SA_SILVER * (geoHair + (diaA + diaB) * 0.85);
        col += markCol * 0.62;
        emit += markCol * 1.35;
    }

    // 6. 尾段从 4D 超立方体中心纵向展开的审视裂口（与核心坐标对齐）
    if (slitOpen > 0.01) {
        float slitH = mix(0.04, 0.38, slitOpen);
        float slitW = mix(0.0015, 0.024, slitOpen) * (1.0 - alertT * 0.35);
        vec2 sp = screenP - vec2(0.16, 0.04);
        float jag = (stNoise2(vec2(sp.y * 24.0, t * 1.1)) - 0.5) * 0.0045 * slitOpen;
        float normY = sp.y / max(slitH, 0.01);
        float pinch = max(0.0, 1.0 - normY * normY);
        float dSlit = abs(sp.x + jag) - slitW * pinch * pinch;
        float inSlit = (1.0 - smoothstep(-0.0015, 0.0015, dSlit)) * step(abs(normY), 1.0);
        float slitRim = exp(-abs(dSlit) * 320.0) * smoothstep(1.02, 0.06, abs(normY)) * slitOpen;
        float razorLip = exp(-abs(dSlit) * 620.0) * smoothstep(0.98, 0.0, abs(normY)) * slitOpen;

        col = mix(col, vec3(0.001, 0.0015, 0.004), inSlit * 0.99);
        emit *= (1.0 - inSlit * 0.98);
        vec3 rimCol = mix(AB_SA_CYAN, AB_SA_MAGENTA, alertT * 0.60);
        col += rimCol * (slitRim * 0.65) + AB_SA_STAR_WHITE * (razorLip * 0.90);
        emit += rimCol * (slitRim * 3.2) + AB_SA_STAR_WHITE * (razorLip * 5.0);
    }

    // 7. 幕间平滑溶解（Act I -> Act II）
    if (prevW > 0.002) {
        vec3 prevCol = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
        vec3 prevEmit = max(stSanitize(textureLod(Sampler1, uv, 0.0).rgb), vec3(0.0));
        col = mix(col, prevCol, prevW);
        emit = mix(emit, prevEmit, prevW);
    }

    outColor = vec4(max(stSanitize(col), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(9.5)), 0.0);
}
