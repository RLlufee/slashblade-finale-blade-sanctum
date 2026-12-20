#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_sa_common.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SA 实景多效合一后处理（Stage 4 SCENE 双输出 outColor + outEmit）
// 彻底铲除图 7“绿草地铺满六边形乌龟壳白网 + 6 根粗黑胶带横挡屏幕”！与图 8（天空碎裂镜穹）达成天地镜像美学统一：
//   1. 透明无黑棍的 4 道非共点玻璃错位切屏：仅靠画面空间错位滑移与 1.5px 极细冷青玻璃折射刃线表现破界，0 粗黑棍挡视线；
//   2. 中心真 3D 视差黑曜断崖深渊破口（Parallax Cliff Chasm）：锋利几何多边形崩裂口 + 具有真实向下三维透视厚度的
//      暗曜立面内壁与垂直光丝 + 万丈深渊底部的极夜碎星与 1.5px 4D 超立方体倒影（与图 8 天顶上下贯通！）；
//   3. 64m 全域极简空间伤疤：0 草地蜂窝网！仅保留 5 道刀劈折线空间大断层直抵外缘 + 1.5px 极细精密测绘边界环。
// =================================================================================================

uniform sampler2D Sampler0;      // 当前线性场景色
uniform sampler2D Sampler1;      // 世界深度 R32F
uniform sampler2D Sampler2;      // 64×64 蓝噪声
uniform sampler2D PrevSceneEmit; // 上游 SceneEmit（可选）

uniform mat4 InvProj;
uniform mat4 InvView;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 FrameMeta;

uniform vec4 CenterRad;   // xyz = 爆心相机相对世界坐标, w = 领域半径 R
uniform vec4 GroundMeta;  // x = 地面高度相机相对 Y, y = 地形多块浮空强度 (0..1), z = 地疤可见度 (0..1), w = 地疤缝合进度 (0..1)
uniform vec4 ShatterMeta; // x = 全屏碎屏错位强度 (0..1), y = 背景黑丝绒压暗 (0..1), z = 蓝图混合 (0..1), w = 是否有上游 Emit (0/1)
uniform vec4 ShockMeta;   // x = 冲击波当前半径, y = 冲击波强度 (0..1), z = 是否有 Track A 区块切片 (0/1), w = 随机种子

in vec2 texCoord;
out vec4 outColor;
out vec4 outEmit;

vec3 reconstructWorldRel(vec2 uv, float rawDepth) {
    vec4 ndc = vec4(uv * 2.0 - 1.0, rawDepth * 2.0 - 1.0, 1.0);
    vec4 viewP = InvProj * ndc;
    vec3 vPos = viewP.xyz / max(abs(viewP.w), 1.0e-5);
    return (InvView * vec4(vPos, 0.0)).xyz;
}

// 评估锋利几何多边形深渊破口有向距离（< 0 在深渊天坑内部，返回到坑口边缘的米制距离，彻底告别圆滑花瓣墨渍！）
float evalChasmPolygonDist(vec2 xz, float chasmRad, float seed) {
    // 7 边形非对称玻璃崩裂主腔 + 2 道锐角撕裂尖角
    float dPoly = -999.0;
    for (int i = 0; i < 7; i++) {
        float fi = float(i);
        float h = stHash11(fi * 13.7 + seed * 29.3);
        float ang = fi * (ST_TAU / 7.0) + (h - 0.5) * 0.34 + seed * ST_TAU;
        vec2 n = vec2(cos(ang), sin(ang));
        float planeR = chasmRad * mix(0.66, 1.04, stHash11(fi * 5.1 + seed * 11.7));
        dPoly = max(dPoly, dot(xz, n) - planeR);
    }
    // 叠加一处横向楔形崩裂延伸槽，强化自然玻璃刚体断裂感
    vec2 rotXZ = stRot2(seed * 6.28 + 0.42) * xz;
    float wedge = max(abs(rotXZ.y) - chasmRad * 0.34 + abs(rotXZ.x) * 0.24, abs(rotXZ.x) - chasmRad * 1.42);
    return min(dPoly, wedge);
}

// 评估 5 道从深渊尖角向外刀劈延伸的锋锐分段折线空间大断层（0 正弦波软面条，0 满地六边形网格！）
float evalAngularFaultFissures(vec2 xz, float rXZ, float domainSpan, float seed, out float outHairBranch) {
    outHairBranch = 0.0;
    float mainFault = 0.0;
    float ang = stSafeAtan(xz.y, xz.x);

    for (int k = 0; k < 5; k++) {
        float fk = float(k);
        float baseA = fk * (ST_TAU / 5.0) + seed * ST_TAU + (stHash11(fk * 9.1 + seed * 3.7) - 0.5) * 0.42;
        float dAng = ang - baseA;
        if (dAng > ST_PI) dAng -= ST_TAU;
        if (dAng < -ST_PI) dAng += ST_TAU;

        // 仅在方位角邻近扇区内求值
        if (abs(dAng) < 0.48) {
            vec2 fDir = vec2(cos(baseA), sin(baseA));
            vec2 fNrm = vec2(-fDir.y, fDir.x);
            float along = dot(xz, fDir);
            float perp  = dot(xz, fNrm);

            if (along > 2.5 && along < domainSpan * 0.96) {
                // 分段直线折角锯齿（每 7.5m 一个硬朗几何折拐，如闪电劈裂玻璃般干脆！）
                float segSize = 7.5;
                float segIdx = floor(along / segSize);
                float segFrac = fract(along / segSize);
                float off0 = (stHash11(segIdx * 17.3 + fk * 31.1 + seed * 13.0) - 0.5) * 2.8;
                float off1 = (stHash11((segIdx + 1.0) * 17.3 + fk * 31.1 + seed * 13.0) - 0.5) * 2.8;
                float kinkOffset = mix(off0, off1, segFrac) * smoothstep(2.5, 11.0, along);

                float distToFault = abs(perp - kinkOffset);
                float reachFrac = clamp(along / (domainSpan * 0.92), 0.0, 1.0);
                // 近坑口约 0.42m 半宽，向 64m 域界外缘锐利收尖归零
                float halfW = mix(0.44, 0.015, pow(reachFrac, 0.72));
                float fMask = (1.0 - smoothstep(halfW * 0.55, halfW, distToFault)) * (1.0 - smoothstep(0.86, 0.98, reachFrac));
                mainFault = max(mainFault, fMask);

                // 在第 2、4 段折拐点分叉出一条极细 1px 冰裂支脉
                float branchOrigin = (2.0 + mod(fk, 2.0)) * segSize;
                if (along > branchOrigin && along < branchOrigin + 14.0) {
                    float bAlong = along - branchOrigin;
                    float bSign = (mod(fk, 2.0) < 0.5) ? 1.0 : -1.0;
                    float bOff = kinkOffset + bSign * bAlong * 0.46;
                    float bDist = abs(perp - bOff);
                    float bFade = 1.0 - smoothstep(4.0, 14.0, bAlong);
                    outHairBranch = max(outHairBranch, exp(-bDist * 22.0) * bFade);
                }
            }
        }
    }
    return mainFault;
}

void main() {
    vec2 uv = texCoord;
    float aspect = OutSize.x / max(OutSize.y, 1.0);
    vec2 screenP = (uv - 0.5) * vec2(aspect, 1.0);

    float rawDepth = textureLod(Sampler1, uv, 0.0).r;
    vec3 prevEmit = (ShatterMeta.w > 0.5) ? max(stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb), vec3(0.0)) : vec3(0.0);

    float liftAmt = clamp(GroundMeta.y, 0.0, 1.0);
    float scarAmt = clamp(GroundMeta.z, 0.0, 1.0);
    float scarHeal = clamp(GroundMeta.w, 0.0, 1.0);
    float shatterAmt = clamp(ShatterMeta.x, 0.0, 1.0);
    float darkVeil = clamp(ShatterMeta.y, 0.0, 1.0);
    float bpMix = clamp(ShatterMeta.z, 0.0, 1.0);
    float shockR = max(ShockMeta.x, 0.0);
    float shockStr = clamp(ShockMeta.y, 0.0, 1.0);
    float seed = ShockMeta.w;

    // ─── 1. 4 道极锐非共点透明玻璃折射切屏（彻底去掉粗黑芯胶带！仅靠错位折射与 1.5px 冰青冷棱表现瞬间断界） ───
    vec2 sampleUv = uv;
    float cutRazorLine = 0.0;

    if (shatterAmt > 0.004) {
        vec2 totalSlip = vec2(0.0);
        const float angles[4]  = float[4](0.32, -0.64, 1.08, -0.22);
        const float offsets[4] = float[4](0.18, -0.21, 0.25, -0.28);
        for (int i = 0; i < 4; i++) {
            float ang = angles[i] + (seed - 0.5) * 0.35;
            vec2 nrm = vec2(cos(ang), sin(ang));
            vec2 tanDir = vec2(-nrm.y, nrm.x);
            float distLine = dot(screenP, nrm) - offsets[i];

            float side = (distLine >= 0.0) ? 1.0 : -1.0;
            float slipMag = (0.016 + 0.009 * float(i % 2)) * shatterAmt;
            totalSlip += tanDir * (side * slipMag);

            // 仅 1.5px 手术刀级玻璃折射亮线，0 黑粗棍遮挡视线！
            float razor = exp(-abs(distLine) * 420.0);
            cutRazorLine = max(cutRazorLine, razor);
        }
        sampleUv = clamp(uv + totalSlip, vec2(0.002), vec2(0.998));
    }

    vec3 col = max(stSanitize(textureLod(Sampler0, sampleUv, 0.0).rgb), vec3(0.0));
    vec3 emit = prevEmit;

    // ─── 2. 地面真 3D 视差断崖深渊天坑 × 5 道刀劈折线大断层 × 1.5px 域界刻度环（0 草地六边形乌龟壳！） ───
    if (rawDepth < 0.99985) {
        vec3 worldRel = reconstructWorldRel(uv, rawDepth);
        vec3 fromCenter = worldRel - CenterRad.xyz;
        float dist3D = length(fromCenter);
        float radius = max(CenterRad.w, 6.0);
        float inSphere = 1.0 - smoothstep(radius * 0.75, radius * 1.04, dist3D);

        // 2a. B2 Track B（无 Track A 区块错位时）：仅做极克制的大板块刚体位移与极细 1.5px 断缝，绝不铺满网纹！
        if (liftAmt > 0.005 && inSphere > 0.005 && ShockMeta.z < 0.5) {
            vec3 vor3 = abSaVoronoi3D(fromCenter * (1.15 / max(radius * 0.45, 4.0)) + vec3(seed * 5.0));
            float blockId = vor3.y;
            vec2 blockDir = normalize(abSaHash22(vec2(blockId * 31.7, seed)) - 0.5 + vec2(1.0e-4));
            float blockSlide = (0.009 + 0.016 * blockId) * liftAmt * inSphere;
            vec2 bUv = clamp(sampleUv + vec2(blockDir.x * blockSlide, -blockSlide * 0.75), vec2(0.002), vec2(0.998));
            float bDepth = textureLod(Sampler1, bUv, 0.0).r;
            if (bDepth < 0.9998) {
                col = mix(col, max(stSanitize(textureLod(Sampler0, bUv, 0.0).rgb), vec3(0.0)), inSphere * liftAmt * 0.85);
            }
            float fineSeam = exp(-vor3.x * 160.0) * inSphere * liftAmt;
            emit += AB_SA_CYAN * (fineSeam * 1.45);
        }

        // 2b. 地面深渊奇观（与图 8 天顶 1:1 呼应：真 3D 视差断崖深腔 + 4D 超立方体深渊倒影 + 5 道折线大断层）
        if (scarAmt > 0.005) {
            float dyGround = abs(worldRel.y - GroundMeta.x);
            float onGround = 1.0 - smoothstep(1.6, 6.5, dyGround);
            vec2 xz = fromCenter.xz;
            float rXZ = length(xz);
            float domainSpan = radius * (1.0 - scarHeal * 0.88);

            if (onGround > 0.005 && rXZ < domainSpan * 1.05) {
                float chasmR = min(domainSpan * 0.19, 10.5) * (1.0 - scarHeal * 0.65);
                float polyDist = evalChasmPolygonDist(xz, max(chasmR, 0.5), seed);

                // 像素自适应抗锯齿米制宽度
                float camDist = length(worldRel);
                float aaM = clamp(camDist * 0.0035, 0.025, 0.22);
                float inChasm = (1.0 - smoothstep(-aaM, aaM, polyDist)) * onGround * scarAmt;
                float chasmRim = exp(-abs(polyDist) / max(0.06, aaM * 1.4)) * onGround * scarAmt;

                // 5 道锋锐折线大断层 + 1px 冰裂细支脉
                float hairBranch;
                float faultBody = evalAngularFaultFissures(xz, rXZ, domainSpan, seed, hairBranch) * (1.0 - inChasm) * onGround * scarAmt;
                float faultLip  = smoothstep(0.02, 0.45, faultBody) * (1.0 - smoothstep(0.55, 0.92, faultBody));

                // 64m 域界外沿：仅一道极细克制的 1.5px 精密断续刻度环（彻底取代满地六边形乌龟壳！）
                float radialFrac = rXZ / max(domainSpan, 1.0);
                float borderDash = smoothstep(0.25, 0.45, abs(sin(stSafeAtan(xz.y, xz.x) * 36.0)));
                float outerRing = exp(-abs(rXZ - domainSpan * 0.97) / max(0.08, aaM * 1.8)) * borderDash * onGround * scarAmt;
                float healZip = exp(-abs(rXZ - domainSpan * 0.97) / 0.28) * smoothstep(0.03, 0.16, scarHeal) * (1.0 - scarHeal) * onGround * scarAmt;

                // ─── 真 3D 向下视差黑曜断崖立面 & 深渊 4D 超立方体倒影 ───
                float openHole = clamp(inChasm + faultBody * 0.95, 0.0, 1.0);
                if (openHole > 0.005) {
                    vec3 rayDir = normalize(worldRel + vec3(1.0e-5));
                    // 沿相机视线向地下深处投射：测试地下 depthY = 3.6m 处是否撞击竖直黑曜断崖侧壁！
                    float slopeY = max(-rayDir.y, 0.14);
                    float cliffDepthM = 3.6;
                    vec2 deepXZ = xz + rayDir.xz * (cliffDepthM / slopeY);
                    float deepPolyDist = evalChasmPolygonDist(deepXZ, max(chasmR, 0.5), seed);

                    // 若地表在坑内 (polyDist < 0) 但地下延伸点跑出坑外 (deepPolyDist > 0)，说明视线正打在 3D 竖直黑曜断崖内壁上！
                    float hitCliffWall = smoothstep(-0.15, 0.25, deepPolyDist) * inChasm;
                    // 计算撞壁的精确垂直深度比例 (0=坑口上沿, 1=3.6m 断崖底)
                    float wallFrac = clamp((-polyDist) / max(deepPolyDist - polyDist, 0.05), 0.0, 1.0);

                    // 竖直黑曜断崖立面：彻底去除规则斜条纹，采用极夜深渊玄武黑底（#01030C）+ 自然岩层裂理与顶部坑口反光！
                    float rockNoise = stFbm2(vec2(xz.x * 0.45 - xz.y * 0.35, wallFrac * 5.2 + seed * 7.0));
                    float cliffFacet = smoothstep(0.62, 0.92, rockNoise) * (1.0 - wallFrac);
                    vec3 cliffCol = mix(vec3(0.0015, 0.0035, 0.014), AB_SA_ROYAL * 0.26, (1.0 - wallFrac) * 0.72)
                                  + AB_SA_CYAN * (cliffFacet * 0.22)
                                  + AB_SA_ROYAL * (exp(-wallFrac * 4.5) * 0.18);

                    // 万丈深渊底部：压深至极夜宇宙黑底，令深处 1.5px 4D 超立方体倒影与针尖碎星呈现高反差深邃感！
                    vec3 abyssDir = normalize(vec3(rayDir.x, -abs(rayDir.y) - 0.35, rayDir.z));
                    vec3 abyssCol = abSaDeepStarfield(abyssDir, StTime) * 0.72;
                    vec2 abyssPlane = deepXZ / max(chasmR * 1.12, 2.0);
                    vec2 tessAbyss = abSaTesseractField(abyssPlane, StTime * 0.42 + seed * 6.28, 0.56);
                    float tessWire = exp(-tessAbyss.x * 125.0) * smoothstep(1.15, 0.08, length(abyssPlane)) * inChasm;
                    vec4 abyssVor = abSaVoronoiShards(abyssPlane * 2.8 + vec2(seed * 7.1), 0.88);
                    float abyssSeam = (1.0 - smoothstep(0.0025, 0.012, abyssVor.x)) * 0.38 * inChasm;

                    abyssCol += AB_SA_ROYAL * (exp(-dot(abyssPlane, abyssPlane) * 3.2) * 0.20)
                              + mix(AB_SA_CYAN, AB_SA_SILVER, tessAbyss.y) * (tessWire * 0.92)
                              + AB_SA_CYAN * (abyssSeam * 0.32);

                    vec3 interiorCol = mix(abyssCol, cliffCol, hitCliffWall * 0.96);
                    col = mix(col, interiorCol, openHole * 0.98);
                    emit += mix(AB_SA_CYAN, AB_SA_SILVER, 0.40) * (tessWire * (1.0 - hitCliffWall) * 2.15);
                }

                // 锋利高辨识度的 1.5px 冰青×恒星白坑口玻璃崩裂刃唇与 5 道折线断层切边！
                vec3 rimTint = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.42);
                col += rimTint * (chasmRim * 0.72 + faultLip * 0.48);
                emit += rimTint * (chasmRim * 3.45 + faultLip * 2.35)
                      + AB_SA_CYAN * (hairBranch * onGround * scarAmt * 1.35 + outerRing * 1.35)
                      + AB_SA_STAR_WHITE * (healZip * 2.8);
            }
        }

        // 2c. 实景超新星扩散冲击波：收紧为 0.52m 极锐空间激波细环（彻底消除草地上的淡青色宽糊雾带！）
        if (shockStr > 0.005 && shockR > 0.5) {
            float waveMask = exp(-pow((dist3D - shockR) / 0.52, 2.0)) * shockStr;
            col += mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.5) * (waveMask * 0.65);
            emit += mix(AB_SA_CYAN, AB_SA_SILVER, 0.45) * (waveMask * 3.4);
        }
    }

    // ─── 3. 保高光黑丝绒压暗（压住亮绿草地，烘托深渊天坑与折线断层） ───
    if (darkVeil > 0.005) {
        float luma = stLuma(col);
        float keepHi = smoothstep(0.55, 1.45, luma);
        vec3 darkTint = mix(col * vec3(0.24, 0.30, 0.48), col, keepHi * 0.55);
        col = mix(col, darkTint, darkVeil * 0.72);
    }

    // ─── 4. 覆盖 1.5px 极细透明玻璃折射切屏锋线（干净通透，0 黑棍糊屏！） ───
    if (cutRazorLine > 0.002) {
        vec3 razorTint = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.55);
        col += razorTint * (cutRazorLine * 0.65 * shatterAmt);
        emit += razorTint * (cutRazorLine * 3.15 * shatterAmt);
    }

    // 蓝图联动覆写（0% 杂色）
    if (bpMix > 0.005) {
        float l = stLuma(col);
        vec3 bpCol = mix(AB_SA_BP_INK, AB_SA_BP_PAPER, smoothstep(0.08, 0.85, l));
        col = mix(col, bpCol, bpMix * 0.75);
        float el = stLuma(emit);
        emit = mix(emit, AB_SA_BP_PAPER * el, bpMix);
    }

    outColor = vec4(max(stSanitize(col), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(9.5)), 0.0);
}
