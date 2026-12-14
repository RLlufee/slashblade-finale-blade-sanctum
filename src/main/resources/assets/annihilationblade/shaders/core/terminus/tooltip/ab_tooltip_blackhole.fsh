#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_tooltip_lib.glsl>
#moj_import <annihilationblade:ab_tooltip_blackhole_lib.glsl>

// =================================================================================================
// 湮灭之刃掌中终焉终端核心着色器（电影级 3D 体积流体星云吸积盘 × 日全食级双色温光子环 · OpenGL 3.2 Core）：
//   - Attachment 0 (outColor)：Z1 背层纯线性 HDR（无框 RK4 零测地线史瓦西黑洞 + 完整单路能量守恒 5 层纺锤哈勃星云吸积盘
//                              + 暗尘埃自吸收丝缕 + 日蚀炽白双色温光子环 + 发丝级爱因斯坦透镜弧
//                              + 深黑针尖星空 + 360° 外环后半圈），严格 0 混入原版 MC 屏幕！
//   - Attachment 1 (outEmit) ：Z3 前景穿插层纯线性 HDR（360° 环抱星渊外环前半圈与蓄力彗星头 + 断空空间刀痕）
//   - 纹理资产：
//       * Sampler0：terminus_nebula_disk.png（1024×1024 周期无缝 Curl 流体哈勃星云 4 通道图集）
//       * Sampler1：64x64 Void-and-Cluster 蓝噪声（仅轻柔平滑外围低频 3D 体积气晕）
//       * Sampler2：milky_way_pano.jpg（球面银河全景）
//       * Sampler3：256x256 无缝带硬件 Mipmap 4 通道等离子脊噪声（驱动 360° 裂隙外环内部星云）
//       * Noise3D ：64³ 可平铺 3D Perlin-Worley + 无散度 Curl 旋度噪声（驱动柔云体积气晕包络）
// =================================================================================================

uniform sampler2D Sampler0; // terminus_nebula_disk.png（1024² 哈勃流体星云图集）
uniform sampler2D Sampler1; // 64x64 蓝噪声
uniform sampler2D Sampler2; // milky_way_pano.jpg
uniform sampler2D Sampler3; // 256x256 无缝带 Mipmap 4 通道吸积盘脊噪声
uniform sampler3D Noise3D;  // 64x64x64 3D Perlin-Worley & Curl 体积噪声

uniform vec2 OutSize;       // 当前 HDR 渲染目标像素尺寸
uniform vec4 BhCenterScale; // xy=黑洞圆心像素(GL Y-up), z=视场基准缩放像素, w=归一化角动量强度 spinEnergy(0..1)
uniform vec4 PanelRect;     // xy=透明文字板中心像素, zw=透明文字板半宽高像素
uniform vec4 OrbitCam;      // x=orbitYawRad(360°拖拽), y=orbitPitchRad(俯仰), z=camDist(滚轮缩放), w=rollRad(构图斜角)
uniform vec4 StateMeta;     // x=timeSec, y=blueprintMix(0..1), z=panelOpacity(0..1), w=ringAlphaScale(0..1)
uniform vec4 QualityMeta;   // x=maxSteps(68..128), y=masterAlpha(0..1), z=bpScanEdge(0..1), w=pinFlash(0..1)
uniform vec4 LawMeta;       // x=lawType(0..7), y=lawProg(0..1), z=lawInten(0..1), w=lawSeed
uniform vec4 LawOrigin;     // xy=触发原点像素(GL Y-up), zw=主方向
uniform vec4 RingPinMeta;     // x=pinProgress(0..1), y=pinLocked(0/1), z=ringHoverStrength(0..1), w=ringHoverAngleRad
uniform vec4 RingPulseMeta;   // x=ringPulseAge(0..1), y=ringPulseOriginAng, z=lockExpand(0..1), w=stickyEnabled(0/1)
uniform vec4 CausalCoordMeta; // xy=黑洞视界中心像素(GL Y-up), zw=clusterRadius 像素(rx, ry)
uniform vec4 CausalGlobal;    // x=activeCutCount, y=activeVortexCount, z=fieldVisAlpha(0..1), w=echoFieldMix(0..1)
uniform vec4 CutEnd0;
uniform vec4 CutEnd1;
uniform vec4 CutEnd2;
uniform vec4 CutEnd3;
uniform vec4 CutCtrl0;
uniform vec4 CutCtrl1;
uniform vec4 CutCtrl2;
uniform vec4 CutCtrl3;
uniform vec4 CutTag0;
uniform vec4 CutTag1;
uniform vec4 CutTag2;
uniform vec4 CutTag3;
uniform vec4 VortexPos0;
uniform vec4 VortexPos1;
uniform vec4 VortexPos2;
uniform vec4 VortexTag0;
uniform vec4 VortexTag1;
uniform vec4 VortexTag2;
uniform vec4 VoidZonePx;   // xy=局部虚无权域球壳中心物理像素(GL Y-up), z=球壳半径像素, w=zoneMix(0..1)
uniform vec4 HarmonicMeta; // x=六律共鸣混合度(0..1), yzw=预留

in vec2 texCoord;
out vec4 outColor;
out vec4 outEmit;

vec4 bhGetCutEnd(int idx) {
    if (idx == 0) return CutEnd0;
    if (idx == 1) return CutEnd1;
    if (idx == 2) return CutEnd2;
    return CutEnd3;
}

vec4 bhGetCutCtrl(int idx) {
    if (idx == 0) return CutCtrl0;
    if (idx == 1) return CutCtrl1;
    if (idx == 2) return CutCtrl2;
    return CutCtrl3;
}

vec4 bhGetCutTag(int idx) {
    if (idx == 0) return CutTag0;
    if (idx == 1) return CutTag1;
    if (idx == 2) return CutTag2;
    return CutTag3;
}

vec4 bhGetVortexPos(int idx) {
    if (idx == 0) return VortexPos0;
    if (idx == 1) return VortexPos1;
    return VortexPos2;
}

vec4 bhGetVortexTag(int idx) {
    if (idx == 0) return VortexTag0;
    if (idx == 1) return VortexTag1;
    return VortexTag2;
}

void main() {
    float masterAlpha = stSaturate(QualityMeta.y);
    if (masterAlpha <= 0.002) {
        outColor = vec4(0.0);
        outEmit = vec4(0.0);
        return;
    }

    vec2 pPx = texCoord * OutSize;
    vec2 bhCenter = BhCenterScale.xy;
    float fovScalePx = max(BhCenterScale.z, 8.0);
    float spinEnergy = stSaturate(BhCenterScale.w);

    float orbitYaw   = OrbitCam.x;
    float orbitPitch = clamp(OrbitCam.y, -1.36, 1.36);
    float camDist    = clamp(OrbitCam.z, 6.2, 24.0);
    float rollRad    = OrbitCam.w;

    float timeSec      = StateMeta.x;
    float bpRaw        = stSaturate(StateMeta.y);
    float panelOpacity = stSaturate(StateMeta.z);
    float ringScale    = stSaturate(StateMeta.w);
    int maxSteps       = clamp(int(QualityMeta.x + 0.5), 56, 128);
    float bpScanEdge   = stSaturate(QualityMeta.z);
    float pinFlash     = stSaturate(QualityMeta.w);

    int lawType    = clamp(int(LawMeta.x + 0.5), 0, 7);
    float lawProg  = stSaturate(LawMeta.y);
    float lawInten = stSaturate(LawMeta.z);

    // 蓝图降维扫描波 + T1.6-F 局部球壳虚无权域（∅-01 内即时显露纯黑白测绘态，域外保持原彩！）
    vec2 bpWave = abEvalBlueprintWave(texCoord.x, bpRaw, bpScanEdge, timeSec, texCoord.y);
    float bhGuiApprox = max(min(OutSize.x, OutSize.y) / 360.0, 1.0);
    vec2 vzMask = abEvalVoidZoneMask(pPx, VoidZonePx, bhGuiApprox, timeSec);
    float inBp = max(bpWave.x, vzMask.x);
    float scanLine = bpWave.y;

    // T1.6-D 持久化空间因果干涉场直接改写黑洞光线空间（纯享观星时 fieldVis == 0 零影响零开销）
    vec2 workPx = pPx;
    float slashSeam = 0.0;
    vec3 persistentSeamHdr = vec3(0.0);
    float energyPulse = pinFlash * 0.45 + spinEnergy * 0.42;

    float causalVis = stSaturate(CausalGlobal.z);
    if (causalVis > 0.002) {
        int pCutCount = clamp(int(CausalGlobal.x + 0.5), 0, 4);
        int pVortexCount = clamp(int(CausalGlobal.y + 0.5), 0, 3);
        float cRefR = max(min(CausalCoordMeta.z, CausalCoordMeta.w), 24.0);

        // 1. 持久裂界涡眼先拧卷光线空间，让周围星云吸积盘与光子环真实卷入神威涡心
        for (int vi = 0; vi < 3; vi++) {
            if (vi >= pVortexCount) {
                break;
            }
            vec4 vPos = bhGetVortexPos(vi);
            vec4 vTag = bhGetVortexTag(vi);
            float vw = stSaturate(vPos.w) * causalVis;
            if (vw <= 0.003) {
                continue;
            }
            vec2 vcPx = CausalCoordMeta.xy + vPos.xy * CausalCoordMeta.zw;
            float radPx = max(vPos.z * cRefR, 18.0);
            float spinSign = vTag.w >= 0.0 ? 1.0 : -1.0;
            vec2 relV = workPx - vcPx;
            float rn = length(relV) / radPx;
            if (rn < 2.25) {
                float inf = exp(-(rn * rn) * 1.12) * vw;
                float twist = spinSign * (1.58 * inf) / (0.34 + rn);
                workPx = vcPx + abRot2(twist) * relV * mix(1.0, 0.78, inf * 0.65);
                energyPulse += inf * 0.22;
            }
        }

        // 2. 持久断空断口沿曲线局部切线双向错位撕开黑洞视界、光子环与吸积盘（直线或涡眼弯折弧）
        vec2 cutTotalShift = vec2(0.0);
        for (int ci = 0; ci < 4; ci++) {
            if (ci >= pCutCount) {
                break;
            }
            vec4 cEnd = bhGetCutEnd(ci);
            vec4 cCtrl = bhGetCutCtrl(ci);
            vec4 cTag = bhGetCutTag(ci);
            float cw = stSaturate(cCtrl.w) * causalVis;
            if (cw <= 0.003) {
                continue;
            }
            vec2 p0 = CausalCoordMeta.xy + cEnd.xy * CausalCoordMeta.zw;
            vec2 p1 = CausalCoordMeta.xy + cEnd.zw * CausalCoordMeta.zw;
            vec2 pc = CausalCoordMeta.xy + cCtrl.xy * CausalCoordMeta.zw;
            vec3 proj = bhEvalQuadBezierDistPx(pPx, p0, pc, p1);
            float distPx = proj.x;
            float t = proj.y;
            float side = proj.z;

            float spanHalf = mix(0.06, 0.50, smoothstep(0.0, 0.88, cw));
            float spanMask = 1.0 - smoothstep(spanHalf - 0.06, spanHalf + 0.02, abs(t - 0.5));
            float tipMask = smoothstep(0.0, 0.09, t) * (1.0 - smoothstep(0.91, 1.0, t));
            // 距断口近处产生锐利真实错位台阶，远处平滑衰减防止边缘伪影与多刀互撕
            float falloff = exp(-distPx / max(fovScalePx * 0.46, 36.0));
            vec2 tanDir = bhEvalQuadTan(p0, pc, p1, t);
            float shiftMag = fovScalePx * 0.046 * cw * spanMask * tipMask * falloff;
            cutTotalShift += tanDir * (side * shiftMag);

            // 线性 HDR 持久切缝微光（极克制收细：守住事件视界漆黑负空间，仅在光子环与吸积盘处泛出清冽寒芒）
            float orderRank = clamp(cTag.y, 0.45, 1.0);
            float revClose = stSaturate(cTag.z);
            float bendStr = stSaturate(cCtrl.z);
            float bhCoreCalm = mix(0.28, 1.0, smoothstep(0.32, 0.62, length(pPx - bhCenter) / fovScalePx));
            // 瞬态断空正在收束或高潮时，将合缝/破界高光精准汇入最新一道持久断口，杜绝直线与弯弧并排双影！
            float livePulse = 0.0;
            if (lawType == 2 && lawInten > 0.005 && orderRank > 0.96) {
                float pStart = smoothstep(0.05, 0.16, lawProg) * (1.0 - smoothstep(0.22, 0.34, lawProg));
                float pSnap  = smoothstep(0.70, 0.76, lawProg) * (1.0 - smoothstep(0.76, 0.86, lawProg));
                livePulse = (pStart * 0.90 + pSnap * 1.35) * lawInten;
            }
            float seamGlow = exp(-distPx / max(fovScalePx * 0.0036, 1.0)) * cw * spanMask * tipMask * mix(0.45, 0.92, orderRank);
            vec3 sCol = mix(vec3(0.14, 0.88, 1.00), vec3(0.98, 0.76, 0.34), revClose * 0.90);
            sCol = mix(sCol, vec3(0.96, 0.99, 1.00), inBp);
            persistentSeamHdr += sCol * (seamGlow * ((0.30 + 0.16 * bendStr) * bhCoreCalm + livePulse * 0.95));
        }
        // 多道断口合成错位平滑限幅，兼顾锐度与满载稳定性
        float totalShiftLen = length(cutTotalShift);
        float maxShiftPx = fovScalePx * 0.088;
        if (totalShiftLen > maxShiftPx) {
            cutTotalShift *= (maxShiftPx / totalShiftLen);
        }
        workPx += cutTotalShift;
    }

    // 实时法则直接作用于黑洞光线空间（同时叠加角动量潮汐共鸣）
    if (lawInten > 0.005) {
        if (lawType == 2) {
            // 若场中已写入持久断口（投入生效），由持久断口（含弯折弧刃）统一主导黑洞撕裂，彻底消灭瞬态直线与弯弧的双影！
            // 单击芯片预演（场上无持久断口或未写入新断口）仍保留完整瞬态直切演出。
            float persistentYield = (causalVis > 0.01 && CausalGlobal.x > 0.5) ? 0.0 : 1.0;
            float splitEnv = smoothstep(0.14, 0.34, lawProg) * (1.0 - smoothstep(0.72, 0.94, lawProg)) * lawInten * persistentYield;
            vec2 slashDir = normalize(LawOrigin.zw + vec2(1.0e-4, 0.0));
            vec2 slashN = vec2(-slashDir.y, slashDir.x);
            vec2 slashT = vec2(slashN.y, -slashN.x);
            float sd = dot(workPx - bhCenter, slashN);
            workPx += slashT * (sign(sd) * (fovScalePx * 0.082) * splitEnv);
            float slashStart = smoothstep(0.05, 0.14, lawProg) * (1.0 - smoothstep(0.18, 0.28, lawProg));
            float slashSnap  = smoothstep(0.71, 0.76, lawProg) * (1.0 - smoothstep(0.76, 0.84, lawProg));
            float cutBurst = slashStart + slashSnap * 1.20;
            float alongBh = dot(pPx - bhCenter, slashDir) / fovScalePx;
            float bladeSideYield = mix(1.0, 0.08, smoothstep(0.05, -0.35, alongBh) * smoothstep(0.02, 0.12, lawProg) * (1.0 - smoothstep(0.66, 0.76, lawProg)));
            float seamOuter = smoothstep(0.46, 0.68, length(pPx - bhCenter) / fovScalePx) * bladeSideYield;
            slashSeam = exp(-abs(sd) / max(fovScalePx * 0.0048, 1.35)) * splitEnv * (0.20 * seamOuter + 1.85 * cutBurst * bladeSideYield);
            energyPulse += exp(-abs(lawProg - 0.76) * 20.0) * lawInten * 0.85;
        } else if (lawType == 3) {
            float env = sin(lawProg * ST_PI) * lawInten;
            // 裂界涡眼瞬态演出的中心与 LawOrigin.xy 严格同心（沿旧断口坍缩时精准咬住旧痕涡心！）
            vec2 riftCenter = mix(bhCenter, LawOrigin.xy, step(1.0, length(LawOrigin.xy)));
            vec2 d = workPx - riftCenter;
            float rn = length(d) / fovScalePx;
            float angTwist = (1.15 * env) / (rn + 0.45);
            workPx = riftCenter + abRot2(angTwist) * d * mix(1.0, 0.86, env * exp(-rn * 0.85));
            energyPulse += env * 0.65;
        } else if (lawType == 1 || lawType == 4 || lawType == 5 || lawType == 6) {
            energyPulse += sin(lawProg * ST_PI) * lawInten * 0.75;
        }
    }

    vec2 pNorm = (workPx - bhCenter) / fovScalePx;
    float screenR = length(pNorm);

    // 360° 球面轨道相机
    float cp = cos(orbitPitch);
    float sp = sin(orbitPitch);
    float cy = cos(orbitYaw);
    float sy = sin(orbitYaw);
    vec3 camPos = vec3(camDist * cp * sy, camDist * sp, camDist * cp * cy);

    vec3 camFwd = normalize(-camPos);
    vec3 worldUp = vec3(0.0, 1.0, 0.0);
    vec3 camRight0 = normalize(cross(camFwd, worldUp));
    vec3 camUp0 = normalize(cross(camRight0, camFwd));
    vec3 camRight = camRight0 * cos(rollRad) + camUp0 * sin(rollRad);
    vec3 camUp    = -camRight0 * sin(rollRad) + camUp0 * cos(rollRad);

    // 角动量耦合相对论透视广角呼吸：高速甩动时焦距微拉宽，阻尼减速时丝滑回正
    float focalLen = 2.18 - spinEnergy * 0.15;
    vec3 rayDir = normalize(camFwd * focalLen + camRight * pNorm.x + camUp * pNorm.y);

    const float RS    = 1.0;
    const float R_IN  = 1.82;
    const float R_OUT = 7.85;

    // 精确无抖动 RK4 光线起点：相邻像素测地线 100% 空间连续，彻底根除低掠射切线与高阶引力倒像的单像素点状虚线！
    // （保留 Sampler1 极微幅抖动仅用于外围微距 3D 柔云气晕平滑，绝不污染 5 层精确解析星云曲面！）
    float bnJitter = textureLod(Sampler1, pPx / 64.0, 0.0).r - 0.5;
    vec3 pos = camPos;
    vec3 vel = rayDir;

    vec3 Lvec = cross(pos, vel);
    float h2 = dot(Lvec, Lvec);

    vec3 accumDiskHdr = vec3(0.0);
    float accumDiskTrans = 1.0;

    bool hitHorizon = false;
    bool escaped = false;
    float minR = 1.0e5;
    int sheetCross[5];
    sheetCross[0] = 0; sheetCross[1] = 0; sheetCross[2] = 0; sheetCross[3] = 0; sheetCross[4] = 0;
    const float SHEET_SIGNS[5] = float[5](-1.0, -0.46, 0.0, 0.46, 1.0);
    // 全黑洞吸积盘统一走单一物理透射率 (accumDiskTrans) 与单路 Z1 AgX 色调映射，彻底根治：
    //   1) 非观星态下前景/背层各自满血透射 + 双路 AgX/Gamma/Bloom 叠加导致的对角线爆亮发白；
    //   2) 进入观星过渡前几 tick 滞留极亮再突降回正常的视觉跳变；
    //   3) 吸积盘白光覆盖面板文字的可读性干扰（Z3 专注承载 360° 环抱星渊外环前半圈与断空刀痕！）。
    float panelCalm = mix(1.0, 0.94, panelOpacity);

    // 单遍 4 阶龙格-库塔（RK4）零测地线光线追踪：
    //   1) 5 层 3D 紧致纺锤曲面精确解析求交哈勃 Curl 星云盘（0 沙噪、0 竖帘、0 步进人字纹、4K 蕾丝锐度！）
    //   2) 低频 64³ Noise3D 柔云大气包络（柔和无缝衔接 5 层曲面，全 360° 俯仰含赤道平视皆饱满立体，步数充裕零截断！）
    for (int i = 0; i < 128; i++) {
        if (i >= maxSteps) {
            break;
        }
        float r = length(pos);
        minR = min(minR, r);
        if (r <= RS * 1.02) {
            hitHorizon = true;
            break;
        }
        if (r > max(camDist * 1.55, 19.5) && dot(pos, vel) > 0.0) {
            escaped = true;
            break;
        }

        float rCyl = length(pos.xz);
        float uCylStep = stSaturate((rCyl - R_IN) / max(R_OUT - R_IN, 0.01));
        float envH = evalDiskHalfHeight(rCyl, R_IN, R_OUT);
        // 仅在紧贴纺锤盘真实厚度包络内收紧步长（内圈 0.12 保高阶倒像极度丝滑，外圈 0.24 保全画幅 <90 步零截断！）
        bool inDiskBox = (rCyl > R_IN * 0.85 && rCyl < R_OUT * 1.02 && abs(pos.y) < envH * 1.75 + 0.16);
        float volMaxStep = mix(0.12, 0.24, uCylStep);
        float stepSz = clamp((r - RS * 0.85) * 0.145, 0.032, inDiskBox ? volMaxStep : 0.58);

        vec3 k1r = vel;
        vec3 k1v = geodesicAccel(pos, h2, RS);
        vec3 p2 = pos + 0.5 * stepSz * k1r;
        vec3 v2 = vel + 0.5 * stepSz * k1v;
        vec3 k2r = v2;
        vec3 k2v = geodesicAccel(p2, h2, RS);
        vec3 p3 = pos + 0.5 * stepSz * k2r;
        vec3 v3 = vel + 0.5 * stepSz * k2v;
        vec3 k3r = v3;
        vec3 k3v = geodesicAccel(p3, h2, RS);
        vec3 p4 = pos + stepSz * k3r;
        vec3 v4 = vel + stepSz * k3v;
        vec3 k4r = v4;
        vec3 k4v = geodesicAccel(p4, h2, RS);

        vec3 nextPos = pos + (stepSz / 6.0) * (k1r + 2.0 * k2r + 2.0 * k3r + k4r);
        vec3 nextVel = normalize(vel + (stepSz / 6.0) * (k1v + 2.0 * k2v + 2.0 * k3v + k4v));

        // 1. 5 层 3D 纺锤星云曲面精确解析求交（单一严格能量守恒透射积分，零双路重算爆亮！）
        float rCylNext = length(nextPos.xz);
        if (max(rCyl, rCylNext) > R_IN * 0.86 && min(rCyl, rCylNext) < R_OUT * 1.04) {
            float h0 = envH;
            float h1 = evalDiskHalfHeight(rCylNext, R_IN, R_OUT);
            if (min(abs(pos.y), abs(nextPos.y)) <= max(h0, h1) * 1.15 + 0.12) {
                for (int s = 0; s < 5; s++) {
                    if (sheetCross[s] >= 3) {
                        continue;
                    }
                    float sSign = SHEET_SIGNS[s];
                    float f0 = pos.y - sSign * h0;
                    float f1 = nextPos.y - sSign * h1;
                    if ((f0 > 0.0 && f1 <= 0.0) || (f0 < 0.0 && f1 >= 0.0)) {
                        float frac = clamp(abs(f0) / max(abs(f0) + abs(f1), 1.0e-5), 0.0, 1.0);
                        vec3 hitP = mix(pos, nextPos, frac);
                        vec3 hitV = normalize(mix(vel, nextVel, frac));
                        vec4 dHit = evalNebulaSheetHdr(Sampler0, hitP, hitV, RS, R_IN, R_OUT, timeSec, inBp, sSign, sheetCross[s], energyPulse, panelCalm);
                        if (dHit.a > 0.002) {
                            accumDiskHdr += accumDiskTrans * dHit.rgb;
                            accumDiskTrans *= (1.0 - dHit.a * 0.78);
                            sheetCross[s]++;
                        }
                    }
                }
            }
        }

        // 2. 低频 64³ Noise3D 柔云体积气晕（与 5 层星云曲面共享同一物理透射率，绝不额外叠加透亮！）
        if (inDiskBox) {
            float absY = abs(pos.y);
            float softH = envH * 1.32 + 0.055;
            if (absY < softH * 1.90) {
                float vNorm = absY / max(softH, 0.045);
                float vertEnv = exp(-(vNorm * vNorm) * 1.60);
                float innerEnv = smoothstep(R_IN * 0.88, R_IN * 1.22, rCyl);
                // 体积雾在中段暗尘谷略收敛、在外缘收束云臂 (u≈0.74) 轻托一层柔和星云气晕，把多层丝绸融为浑然一体的云浪！
                float volRimBump = 0.28 * exp(-pow((uCylStep - 0.74) / 0.14, 2.0));
                float volContain = 1.0 - smoothstep(0.80, 0.985, uCylStep);
                float outerEnv = (stSafePow(1.0 - smoothstep(0.0, 0.95, uCylStep), 1.35) + volRimBump) * volContain;
                float baseEnv = vertEnv * innerEnv * outerEnv;

                if (baseEnv > 0.008) {
                    vec3 samplePos3 = pos + vel * (bnJitter * stepSz * 0.35);
                    vec3 p3 = samplePos3 * vec3(0.16, 0.42, 0.16) + vec3(0.0, 0.0, -timeSec * 0.022);
                    vec4 n3 = textureLod(Noise3D, p3, 0.0);
                    float softCloud = smoothstep(0.14, 0.86, n3.r);
                    float softWisp = stSafePow(n3.g, 1.25);
                    float ang = stSafeAtan(pos.z, pos.x);

                    float beta = clamp(sqrt(0.52 * RS / max(rCyl - RS * 0.72, RS * 0.48)), 0.14, 0.60);
                    vec3 vDir = normalize(vec3(-sin(ang), 0.0, cos(ang)));
                    float cosTheta = dot(vDir, -vel);
                    float gamma = inversesqrt(max(1.0 - beta * beta, 0.15));
                    float doppler = clamp(1.0 / max(gamma * (1.0 - beta * cosTheta), 0.30), 0.56, 2.22);
                    float gravR = sqrt(max(1.0 - RS / max(rCyl, RS * 1.08), 0.30));
                    float gFac = clamp(doppler * gravR, 0.54, 2.12);
                    float beaming = stSafePow(gFac, 1.12);

                    float iscoGlow = exp(-max(rCyl - R_IN * 1.02, 0.0) * 1.02);
                    float temp = stSaturate((1.0 - uCylStep * 0.78) * 0.52 + iscoGlow * 0.56 + softWisp * 0.24);
                    vec3 vCol = evalDiskPalette(temp, softCloud * 0.58 + softWisp * 0.38, softWisp * 0.44, doppler, gFac, uCylStep);

                    float lowerDust = smoothstep(softH * 0.18, -softH * 0.52, pos.y) * smoothstep(0.06, 0.28, uCylStep);
                    float emitSigma = baseEnv * (0.16 + 0.84 * softCloud) * (0.58 + 0.85 * softWisp) * (1.0 - lowerDust * 0.58) * 0.48;
                    float dustSigma = baseEnv * (0.26 + 0.74 * n3.a) * lowerDust * 0.58;
                    float totalSigma = emitSigma + dustSigma;
                    float stepAtten = 1.0 - exp(-totalSigma * stepSz);
                    float emitFrac = emitSigma / max(totalSigma, 1.0e-4);

                    vec3 vEmit = vCol * (stepAtten * emitFrac * beaming * (0.92 + iscoGlow * 1.82) * (1.0 + energyPulse * 0.22) * panelCalm);
                    if (inBp > 0.002) {
                        vEmit = mix(vEmit, vec3(0.84, 0.90, 0.98) * (stepAtten * softCloud * 0.22), inBp);
                    }

                    accumDiskHdr += accumDiskTrans * vEmit;
                    accumDiskTrans *= (1.0 - stepAtten * 0.74);
                }
            }
        }

        pos = nextPos;
        vel = nextVel;
        if (accumDiskTrans < 0.012) {
            break;
        }
    }

    if (!escaped && minR <= RS * 1.56) {
        hitHorizon = true;
    }

    // ===================== 日全食级炽白双色温光子环（物理 minR 精确贴合视界外缘，零错位零溢出！） =====================
    float closeTension = stSaturate((11.2 - camDist) / 4.0);
    vec2 pDir = normalize(pNorm + vec2(1.0e-4));
    float prAng = stSafeAtan(pDir.y, pDir.x);
    // 右半圈电光冰青炽白 ↔ 左半圈通透薰衣草紫粉白（完整闭合双色温日蚀白金环！）
    float rightBias = smoothstep(-0.56, 0.56, pDir.x);
    vec3 rimTint = mix(vec3(0.76, 0.34, 1.00), vec3(0.10, 0.88, 1.00), rightBias);
    vec3 ringCoreWhite = mix(vec3(1.00, 0.93, 1.00), vec3(0.95, 0.99, 1.00), rightBias);
    if (inBp > 0.002) {
        rimTint = mix(rimTint, vec3(0.96, 0.99, 1.00), inBp);
        ringCoreWhite = mix(ringCoreWhite, vec3(0.99, 0.99, 1.00), inBp);
    }

    vec3 photonHdr = vec3(0.0);
    float ringEnergyMul = (1.0 + energyPulse * 0.55 + closeTension * 0.20) * mix(1.0, 0.94, panelOpacity);

    if (!hitHorizon) {
        // 实测精确逃逸临界边界 minR = 2.90：刀锋般紧实聚光的日全食双色温白金环！
        float dPhoton = max(minR - 2.90, 0.0);
        float coreRazor  = exp(-dPhoton * 17.5) * 7.8;
        float innerRim   = exp(-dPhoton * 7.2) * 1.38;
        float outerVeil  = exp(-dPhoton * 3.1) * 0.10;
        float sideGain = mix(0.90, 1.16, rightBias);
        vec3 eclipseRing = (ringCoreWhite * coreRazor + rimTint * (innerRim + outerVeil)) * (sideGain * ringEnergyMul);

        // 外围 2 道极细防断续抗锯齿爱因斯坦引力透镜银丝弧（1.35px 丝滑连续蛛丝，绝不断点亦不抢星云戏份！）
        float arcGate = mix(1.0, 0.10, panelOpacity) * (1.0 - inBp * 0.78);
        float a1 = exp(-abs(minR - 4.42) * 145.0) * stSafePow(0.5 + 0.5 * sin(prAng * 1.0 - orbitYaw * 1.2 + 2.35), 7.2);
        float a2 = exp(-abs(minR - 5.45) * 160.0) * stSafePow(0.5 + 0.5 * sin(prAng * 1.0 + orbitYaw * 0.9 - 0.55), 8.2);
        float fineArcs = (a1 * 0.095 + a2 * 0.068) * arcGate * (1.0 + spinEnergy * 0.45);
        vec3 arcHdr = mix(rimTint, ringCoreWhite, 0.78) * fineArcs;

        // T1.6-F 隐藏「六律共鸣 · 终焉法典」：光子环最外沿渗出纯正黑曜熔金日冕微锋（绝不染黄紫青吸积盘亦不洗白！）
        float harmCorona = stSaturate(HarmonicMeta.x) * (1.0 - inBp);
        if (harmCorona > 0.004) {
            float coronaWave = 0.68 + 0.32 * sin(prAng * 6.0 - timeSec * 1.15);
            float coronaLine = exp(-abs(dPhoton - 0.22) * 28.0) * coronaWave * harmCorona;
            float coronaHalo = exp(-abs(dPhoton - 0.28) * 10.5) * 0.26 * harmCorona;
            eclipseRing += vec3(1.00, 0.62, 0.12) * ((coronaLine * 1.85 + coronaHalo) * ringEnergyMul);
        }

        // 蓝图态下光子环极锐利瓷白，保持极简建筑线稿质感
        if (inBp > 0.002) {
            eclipseRing = mix(eclipseRing, ringCoreWhite * (exp(-dPhoton * 18.0) * 3.6 + exp(-dPhoton * 6.2) * 0.38), inBp);
        }

        float ringVisTrans = mix(0.56, 1.0, accumDiskTrans);
        photonHdr = eclipseRing * ringVisTrans + arcHdr * accumDiskTrans;
    }

    // 同步计算 360° 外环背半圈与前半圈（非线性感知亮度映射精确抵消 AgX + pow(1/2.2) 抬亮，彻底消除退场滞后！）
    float ringVis = ringScale * ringScale * (3.0 - 2.0 * ringScale);
    float ringEnergyGain = ringVis * ringVis * sqrt(max(ringVis, 0.0));
    float ringAlphaGain  = ringVis * ringVis;

    vec4 backRing = vec4(0.0);
    vec4 frontRing = vec4(0.0);
    if (ringScale > 0.002) {
        evalEmbracingCosmosRingBoth(Sampler3, RingPinMeta, RingPulseMeta, workPx, PanelRect, timeSec, orbitYaw, orbitPitch, inBp, pinFlash, ringVis, backRing, frontRing);
    }

    // ===================== Attachment 0：Z1 背层纯黑洞/完整吸积盘/星海/背环 HDR（严格单路能量守恒！） =====================
    float cosmosHalo = exp(-max(screenR - 0.65, 0.0) * 0.66) * (1.0 - smoothstep(1.88, 3.45, screenR));
    float cosmosCover = stSaturate(mix(1.0, cosmosHalo * 0.96, panelOpacity));
    vec3 bgHdr = vec3(0.0);
    float bgCover = 0.0;
    if (hitHorizon) {
        bgHdr = vec3(0.0);
        bgCover = 1.0;
    } else if (cosmosCover > 0.002) {
        vec3 lensedCosmosHdr = evalLensedCosmosHdr(Sampler2, vel, timeSec, inBp);
        bgHdr = lensedCosmosHdr * cosmosCover;
        bgCover = cosmosCover;
    }

    if (ringScale > 0.002 && !hitHorizon && backRing.a > 0.001) {
        float ra = backRing.a * ringAlphaGain;
        bgHdr = bgHdr * (1.0 - ra * 0.92) + backRing.rgb * (backRing.a * ringEnergyGain);
        bgCover = stSaturate(bgCover + ra * 0.92 * (1.0 - bgCover));
    }

    float diskOcc = stSaturate(1.0 - accumDiskTrans);
    vec3 totalBackHdr = bgHdr * (1.0 - diskOcc * 0.94) + accumDiskHdr + photonHdr;
    float totalBackCover = stSaturate(bgCover + diskOcc * 0.94 * (1.0 - bgCover));

    totalBackHdr += mix(vec3(0.24, 0.94, 1.00), vec3(0.98, 0.99, 1.00), inBp) * slashSeam;
    totalBackHdr += persistentSeamHdr;
    totalBackHdr += vec3(0.96, 0.99, 1.00) * (scanLine * 0.24 * (0.42 + 0.58 * totalBackCover));
    outColor = vec4(stSanitize(totalBackHdr), totalBackCover);

    // ===================== Attachment 1：Z3 前景穿插层 HDR（360° 环抱星渊外环前半圈 + 断空空间刀痕） =====================
    // 外环前半圈不再在固定矩形内压暗，而是以饱满流光真实穿梭于 Z2A 环后碎镜与 Z2B 环前碎镜夹层之间！
    float ringA = frontRing.a * ringAlphaGain;
    vec3 fgHdr = frontRing.rgb * (frontRing.a * ringEnergyGain);
    float fgAlpha = stSaturate(ringA);

    if (slashSeam > 0.01) {
        fgHdr += mix(vec3(0.28, 0.96, 1.00), vec3(0.98, 0.99, 1.00), inBp) * slashSeam;
        fgAlpha = max(fgAlpha, stSaturate(slashSeam * 0.55));
    }

    outEmit = vec4(stSanitize(fgHdr), stSaturate(fgAlpha));
}
