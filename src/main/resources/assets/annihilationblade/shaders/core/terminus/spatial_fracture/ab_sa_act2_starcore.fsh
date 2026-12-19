#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_sa_common.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SA 导演过场 · Act II「高维审视·碎星终焉核」
// 100% 致敬原画 annihilation_blade.png 右上角核心构图（0% 暖金、0% 生物眼球感）：
//   1. 极夜深渊中央悬浮一颗正在崩解碎裂的巨型冷蓝星核（黑曜龟裂岩壳透出炽冷冰青星核脉络，
//      右上象限崩离出漫天深蓝黑曜碎岩块与尘流，精准复现原画剪影神韵）；
//   2. 外围嵌套三轴斜倾黑曜铂银神构巨环（含 72/12 精密刻标与 45° 机械断口）；
//   3. 旋转 4D 超立方体高维线框投影框架 + 中心缓缓撕开的极冷冽高维拓扑纵缝；
//   4. 无数细锐冷靛因果牵引丝将万象碎块拉向核心，尾段为 Act III 蓝图格式化蓄满张力！
// =================================================================================================

uniform sampler2D Sampler0; // 上一幕交叉混合源（Act I -> Act II 转场时使用）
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

// 评估斜倾三轴黑曜铂银神构巨环的射线相交贡献
void evalCelestialRings(
    vec3 ro, vec3 rd, float t, float actP, float alertT,
    float planetDist,
    inout vec3 col, inout vec3 emit
) {
    // 3 道互呈斜角的神构精密星轨环（匹配原画双椭圆细轨道 + 立体厚环层次）
    vec3 normals[3];
    normals[0] = normalize(vec3(0.28, 0.90, 0.33));
    normals[1] = normalize(vec3(-0.62, 0.56, 0.55));
    normals[2] = normalize(vec3(0.42, -0.35, 0.84));
    float radii[3]  = float[3](2.05, 2.52, 1.72);
    float widths[3] = float[3](0.062, 0.036, 0.028);

    for (int i = 0; i < 3; i++) {
        vec3 n = normals[i];
        float denom = dot(rd, n);
        if (abs(denom) < 1.0e-4) {
            continue;
        }
        float hitT = -dot(ro, n) / denom;
        if (hitT <= 0.1 || hitT >= planetDist) {
            continue;
        }
        vec3 hitP = ro + rd * hitT;
        float r = length(hitP);
        float dR = abs(r - radii[i]);
        if (dR > widths[i] * 3.2) {
            continue;
        }

        // 局部环面极角用于刻度与 45° 机械断口
        vec3 uAx = normalize(cross(n, abs(n.y) > 0.9 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0)));
        vec3 vAx = cross(n, uAx);
        float ang = atan(dot(hitP, vAx), dot(hitP, uAx)) + t * (0.24 - float(i) * 0.16) * ((i & 1) == 0 ? 1.0 : -1.0);

        // 保留 2 处机械断口避免封闭呼啦圈
        float gap = smoothstep(0.10, 0.18, abs(sin(ang * 1.5 + float(i) * 1.9)));
        float coreLine = exp(-pow(dR / max(widths[i] * 0.42, 0.004), 2.0)) * gap;
        float fineRail = exp(-pow((dR - widths[i] * 1.25) / 0.008, 2.0)) * gap;
        float tick72 = smoothstep(0.90, 0.99, abs(cos(ang * 36.0)));
        float tick12 = smoothstep(0.96, 0.996, abs(cos(ang * 6.0)));
        float sweep = pow(0.5 + 0.5 * sin(ang * 2.0 - t * 2.8 + float(i) * 2.1), 8.0);

        // 主环带压黑曜暗体遮罩，外棱亮铂银/冰青刻度
        float darkBand = (1.0 - smoothstep(widths[i] * 0.55, widths[i] * 1.15, dR)) * gap;
        col = mix(col, AB_SA_ABYSS * 0.55, darkBand * 0.72);

        vec3 ringTint = (i == 1) ? AB_SA_SILVER : mix(AB_SA_CYAN, AB_SA_SILVER, 0.35);
        vec3 hotTint = mix(ringTint, AB_SA_MAGENTA, alertT * 0.35 * sweep);
        vec3 addE = ringTint * (fineRail * 1.45 + coreLine * (0.55 + 0.95 * tick12 + 0.35 * tick72))
                  + hotTint * (coreLine * sweep * 2.65);
        col += addE * 0.42;
        emit += addE * 1.18;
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

    // 环绕冷蓝碎星核的宏伟电影轨道机位
    float yaw = CamMeta.x;
    float pitch = CamMeta.y;
    float camDist = max(CamMeta.z, 2.8);
    vec3 camPos = vec3(
        sin(yaw) * cos(pitch) * camDist,
        sin(pitch) * camDist,
        cos(yaw) * cos(pitch) * camDist
    );
    vec3 camFwd = normalize(-camPos);
    vec3 camRight = normalize(cross(camFwd, vec3(0.0, 1.0, 0.0)));
    vec3 camUp = cross(camRight, camFwd);
    vec3 rd = normalize(camFwd * 1.38 + camRight * screenP.x + camUp * screenP.y);

    // 1. 极夜冷靛星渊背景 + 1024² 星云微澜
    vec3 col = abSaDeepStarfield(rd, t);
    vec2 nebUv = fract(vec2(atan(rd.x, rd.z) / ST_TAU + 0.5 + actP * 0.03, rd.y * 0.5 + 0.5));
    vec3 neb = max(stSanitize(textureLod(Sampler2, nebUv, 0.0).rgb), vec3(0.0));
    col += mix(AB_SA_ROYAL, AB_SA_INDIGO, 0.42) * (stLuma(neb) * 0.36);
    vec3 emit = vec3(0.0);

    // 2. 崩解冷蓝碎星核本体（半径 R=1.22，右上象限崩解缺口 + 深渊龟裂冰青岩浆核）
    float planetR = 1.22;
    vec2 sph = intersectSphere(camPos, rd, planetR);
    float hitDist = 999.0;
    bool hitPlanet = (sph.x > 0.0 && sph.x < sph.y);

    // 2a. 先算外围崩离碎岩带（环绕右上崩解象限飞散的深蓝黑曜碎块群，精准还原原画！）
    vec2 debrisSph = intersectSphere(camPos, rd, planetR * 1.92);
    if (debrisSph.y > 0.0) {
        float tStart = max(debrisSph.x, 0.1);
        float tEnd = hitPlanet ? min(sph.x, debrisSph.y) : debrisSph.y;
        float stepLen = (tEnd - tStart) / 14.0;
        if (stepLen > 0.005) {
            vec3 shatterDir = normalize(vec3(0.68, 0.52, 0.32));
            for (int k = 0; k < 14; k++) {
                float tm = tStart + (float(k) + 0.5) * stepLen;
                vec3 p = camPos + rd * tm;
                float pr = length(p);
                if (pr < planetR * 1.02 || pr > planetR * 1.90) {
                    continue;
                }
                // 集中在右上崩解象限 + 赤道碎石带
                vec3 pDir = p / max(pr, 1.0e-4);
                float shatterCone = smoothstep(0.05, 0.72, dot(pDir, shatterDir));
                float eqBelt = exp(-pow(pDir.y * 3.8 + pDir.x * 1.2, 2.0));
                float zone = clamp(shatterCone * 0.95 + eqBelt * 0.55, 0.0, 1.0);
                if (zone <= 0.08) {
                    continue;
                }
                vec3 rotP = p;
                rotP.xz = stRot2(-t * 0.16) * rotP.xz;
                vec3 n3 = textureLod(Noise3D, rotP * 1.15 + vec3(actP * 0.35, 0.0, 0.0), 0.0).rgb;
                float chunk = smoothstep(0.64, 0.80, n3.r * zone + n3.g * 0.25);
                if (chunk > 0.08) {
                    float rimLit = smoothstep(0.60, 0.88, n3.b) * (1.0 - (pr - planetR) / (planetR * 0.9));
                    vec3 rockCol = mix(AB_SA_ABYSS * 0.5, AB_SA_ROYAL * 0.65, rimLit);
                    col = mix(col, rockCol, chunk * 0.72);
                    emit += AB_SA_CYAN * (chunk * rimLit * 1.35);
                }
            }
        }
    }

    // 2b. 冷蓝碎星核表面与深渊裂缝辉光
    if (hitPlanet) {
        vec3 pHit = camPos + rd * sph.x;
        vec3 n = normalize(pHit);
        // 旋转局部星核坐标
        vec3 pRot = pHit;
        pRot.xz = stRot2(t * 0.10 + actP * 0.55) * pRot.xz;

        // 右上象限大块崩缺剥离（低频平滑构造断崖，彻底杜绝碎斑噪点，露出身后炽冷星髓！）
        vec3 breakAxis = normalize(vec3(0.64, 0.48, 0.28));
        float smoothCliff = stFbm2(vec2(atan(pRot.z, pRot.x) * 1.8, pRot.y * 2.2) + vec2(seed * 5.0));
        float breakField = dot(n, breakAxis) + (smoothCliff - 0.5) * 0.36;
        float breakMask = smoothstep(0.58, 0.80, breakField);

        if (breakMask < 0.78) {
            hitDist = sph.x;
            vec3 vor = abSaVoronoi3D(pRot * 2.65 + vec3(seed * 7.0));
            // 极锐构造熔岩裂纹：宽黑曜玄武岩板块 + 窄炽冷冰青缝隙（告别肥大足球网格！）
            float crack = 1.0 - smoothstep(0.008, 0.038, vor.x);
            float crackCore = 1.0 - smoothstep(0.002, 0.015, vor.x);
            float fineCrack = (1.0 - smoothstep(0.005, 0.022, abSaVoronoi3D(pRot * 5.8).x)) * smoothstep(0.02, 0.14, vor.x);
            vec3 n3 = textureLod(Noise3D, pRot * 2.1, 0.0).rgb;

            // 冷峻左侧天体高光 + 极夜暗面阴影（原画同款高反差球体体积光影！）
            vec3 lightDir = normalize(vec3(-0.68, 0.58, 0.45));
            float ndl = max(dot(n, lightDir), 0.0);
            float fresnel = pow(1.0 - max(dot(n, -rd), 0.0), 4.0);
            float coreDepth = smoothstep(0.15, 0.85, crack + breakMask * 0.65);

            vec3 darkCrust = mix(AB_SA_ABYSS * 0.16, AB_SA_ROYAL * 0.48, pow(ndl, 1.55) * (0.35 + 0.65 * n3.r));
            vec3 atmoRim = mix(AB_SA_CYAN, AB_SA_SILVER, 0.42) * (fresnel * (0.48 + 0.72 * ndl));

            vec3 magmaCol = mix(AB_SA_ROYAL * 1.4, AB_SA_CYAN, smoothstep(0.15, 0.85, crack + n3.g * 0.28));
            vec3 crackHot = mix(magmaCol, AB_SA_STAR_WHITE, crackCore * 0.88);
            vec3 breakEdge = smoothstep(0.58, 0.78, breakMask) * mix(AB_SA_CYAN, AB_SA_MAGENTA, alertT * 0.55);

            col = darkCrust * (1.0 - coreDepth * 0.5) + atmoRim * 0.85 + crackHot * (crack * 0.85 + fineCrack * 0.18);
            emit += crackHot * (crack * (2.2 + 1.6 * alertT) + crackCore * 1.8 + fineCrack * 0.45)
                  + atmoRim * 0.95
                  + breakEdge * 3.0;
        } else {
            // 崩缺镂空区域保持身后深邃宇宙星渊与飞散碎岩穿透感（精准还原原画右上崩解缺口！），仅在靠近球心处透出微弱炽冷星髓
            float r2 = dot(screenP, screenP);
            float coreGlow = exp(-r2 * 8.5) * 0.62;
            float swirl = stFbm2(screenP * 5.2 + vec2(t * 0.18, -t * 0.12));
            col += AB_SA_ROYAL * (coreGlow * (0.45 + 0.55 * swirl)) + AB_SA_CYAN * (coreGlow * 0.28);
            emit += mix(AB_SA_ROYAL, AB_SA_CYAN, 0.65) * (coreGlow * 1.45);
        }
    }

    // 2c. 柔和极夜星核外大气晕（严格克制不洗白）
    float closestApproach = length(cross(camPos, rd));
    float corona = exp(-max(closestApproach - planetR * 0.96, 0.0) * 4.8) * smoothstep(planetR * 0.55, planetR * 1.02, closestApproach);
    col += mix(AB_SA_ROYAL, AB_SA_CYAN, 0.48) * (corona * 0.52);
    emit += AB_SA_CYAN * (corona * 1.05);

    // 3. 三轴黑曜铂银神构巨环（精确与星核前后互穿遮挡！）
    evalCelestialRings(camPos, rd, t, actP, alertT, hitDist, col, emit);

    // 4. 外围旋转 4D 超立方体投影框架（与 SE 3 因果坍缩同源呼应）
    vec2 tess = abSaTesseractField(screenP * 1.05, t * 0.52 + seed * 6.28, 0.78);
    float tessWire = exp(-tess.x * 78.0);
    vec3 tessTint = mix(AB_SA_SILVER, mix(AB_SA_CYAN, AB_SA_MAGENTA, alertT * 0.75), tess.y);
    col += tessTint * (tessWire * 0.55);
    emit += tessTint * (tessWire * (1.65 + 1.45 * alertT));

    // 5. 星核正中缓缓撕开的高维空间拓扑纵缝（手术刀级极夜绝对漆黑裂缝 + 锋利白青双唇，0% 生物眼球感！）
    if (slitOpen > 0.01) {
        float slitH = mix(0.05, 0.44, slitOpen);
        float slitW = mix(0.002, 0.036, slitOpen) * (1.0 - alertT * 0.38);
        vec2 sp = screenP;
        float jag = (stNoise2(vec2(sp.y * 22.0, t * 1.1)) - 0.5) * 0.006 * slitOpen;
        float normY = sp.y / max(slitH, 0.01);
        float pinch = max(0.0, 1.0 - normY * normY);
        float dSlit = abs(sp.x + jag) - slitW * pinch * pinch;
        float inSlit = (1.0 - smoothstep(-0.0018, 0.0018, dSlit)) * step(abs(normY), 1.0);
        float slitRim = exp(-abs(dSlit) * 260.0) * smoothstep(1.02, 0.08, abs(normY)) * slitOpen;
        float razorLip = exp(-abs(dSlit) * 520.0) * smoothstep(0.98, 0.0, abs(normY)) * slitOpen;

        // 纵缝内部绝对死黑虚无（连上游 emit 也一并吞噬！），仅缝唇燃起极锐白青锋芒
        col = mix(col, vec3(0.001, 0.002, 0.006), inSlit * 0.99);
        emit *= (1.0 - inSlit * 0.98);
        vec3 rimCol = mix(AB_SA_CYAN, AB_SA_MAGENTA, alertT * 0.65);
        col += rimCol * (slitRim * 0.65) + AB_SA_STAR_WHITE * (razorLip * 0.85);
        emit += rimCol * (slitRim * 3.4) + AB_SA_STAR_WHITE * (razorLip * 5.2);
    }

    // 6. 幕间平滑溶解（Act I -> Act II）
    if (prevW > 0.002) {
        vec3 prevCol = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
        vec3 prevEmit = max(stSanitize(textureLod(Sampler1, uv, 0.0).rgb), vec3(0.0));
        col = mix(col, prevCol, prevW);
        emit = mix(emit, prevEmit, prevW);
    }

    outColor = vec4(max(stSanitize(col), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(9.5)), 0.0);
}
