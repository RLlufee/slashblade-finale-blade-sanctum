#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_astro.glsl>
#moj_import <annihilationblade:st_relativity.glsl>

// =================================================================================================
// 星穹引擎 Step 8.3：掌中观测舱专属 —— 实时 32 步 2D Binet 卡冈图雅微缩黑洞 × 瑞士天文表圈
//   - 继承 Step 8.2 Round 5 全套物理精修成果：
//       1. 32~40 步 2D 共面 Binet RK4 + 顺行紧致 ISCO (innerR = 2.15 * rs) + 低仰角近赤道对称上下双拱；
//       2. 入站射线腿前景盘透射率 frontDiskTrans 真实遮挡背后光子环，100% 消除悬空错位白圈；
//       3. 迎面切伦科夫冰青星白 × 背离克制天文星金多普勒聚束（严守 Step 7.5 纯深空色板，0% 粉紫）；
//       4. 交互式鼠标微视差倾角（±6°），令掌中黑洞随光标轻轻转动呈现真实三维景深；
//       5. 紧致解析圆柱 12 步丝滑微型双极喷流 + 双反向 72/12 刻度瑞士天文星盘表圈 + 7 枚星座微星标；
//       6. 输出经 Troy Sobotka AgX + IEC sRGB 色调映射，供 st_liquid_glass 透过曲面水晶透镜封装折射。
// =================================================================================================

uniform sampler2D Sampler0; // 64×64 Void-and-Cluster 蓝噪声
uniform sampler2D Sampler1; // 256×1 Planck-CIE 物理黑体 LUT
uniform sampler2D Sampler2; // 256² 带硬件 Mipmap 4 通道吸积盘脊噪声 (DiskNoiseTex)
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积 Curl 噪声

uniform vec2 OutSize;
uniform vec4 PodParams;     // x=timeSec, y=bladePhase(0..1), z=hasNoise3D(>0.5), w=binetSteps(28..40)
uniform vec4 PodTilt;       // x=cursorYawRad, y=cursorPitchRad, z=frameIdx, w=zoomScale
uniform vec4 PodFx;         // Step 8.5: x=accretionSurge(0..1.5), y=jetBoost(0..2.0), z=frostTint(0..1), w=capturePulse(0..1)
uniform vec4 PodFx2;        // Step 8.6: x=spinFreeze(0..1 熵增熄光冻结), y=collapsePinch(0..1 真空奇点捏缩), z=tidalOrRelight(0..1 潮汐/复燃闪回), w=gammaOverdrive(0..1 伽马极轴过载)

in vec2 texCoord;
out vec4 fragColor;


#moj_import <annihilationblade:st_tooltip_blackhole_lib.glsl>

void main() {
    vec2 p = (texCoord - 0.5) * 2.0;
    float rPod = length(p);
    float timeSec = PodParams.x;
    bool hasNoise3D = PodParams.z > 0.5;
    int cfgSteps = clamp(int(PodParams.w + 0.5), 24, 44);
    float zoom = max(PodTilt.w, 0.65);

    // ── 一致控制流顶层构建虚拟观测舱相机并求屏幕导数（100% GLSL 150 无 UB） ──
    float camDist = 6.25 / zoom;
    float azim = -0.22 + clamp(PodTilt.x, -0.22, 0.22);
    float elev = clamp(0.118 + PodTilt.y, 0.04, 0.28);
    vec3 relCam = vec3(
        camDist * cos(elev) * sin(azim),
        camDist * sin(elev),
        camDist * cos(elev) * cos(azim)
    );
    vec3 fwd = normalize(-relCam);
    vec3 upHint = vec3(0.0, 1.0, 0.0);
    vec3 right = normalize(cross(fwd, upHint));
    vec3 up = normalize(cross(right, fwd));

    float tanHalfFov = 0.44;
    vec3 rd = normalize(fwd + right * (p.x * tanHalfFov) + up * (p.y * tanHalfFov));

    float angFoot = max(length(dFdx(rd)) + length(dFdy(rd)), 0.0022);
    float rawImpactB = length(cross(relCam, rd));
    float dbPixel = max(fwidth(rawImpactB), 0.0012);
    float drPix = max(fwidth(rPod), 0.004);

    vec4 bn = stBlueNoise(Sampler0, gl_FragCoord.xy, PodTilt.z);

    // 史瓦西/自旋卡冈图雅微缩黑洞几何参数（倾斜 16° 如高级陀飞轮星象表；Step 8.6 支持真空衰变向心捏缩至针尖奇点）
    float collapsePinch = stSaturate(PodFx2.y);
    float tidalPulse = stSaturate(PodFx2.z);
    float spinFreeze = stSaturate(PodFx2.x);
    float gammaOver = stSaturate(PodFx2.w);
    float pinchScale = mix(1.0, 0.36, collapsePinch * collapsePinch);
    float rs = 0.285 * pinchScale;
    float innerR = rs * 2.15;
    float outerR = 2.68 * mix(1.0, 0.56, collapsePinch);
    float lensR = 6.15;
    vec3 ringNormal = normalize(vec3(-0.26, 0.955, 0.13));
    vec3 ringU;
    vec3 ringV;
    stSafeOrthoBasis(ringNormal, ringU, ringV);

    vec2 lensHit = stIntersectSphere(relCam, rd, vec3(0.0), lensR);
    bool enteredLens = (lensHit.y > 0.0);
    bool captured = false;

    vec3 diskMain = vec3(0.0);
    vec3 diskEmit = vec3(0.0);
    float diskTrans = 1.0;
    float frontDiskTrans = 1.0;
    float minRadiusVisited = 1.0e6;
    float totalPhiTurned = 0.0;
    float impactB = rawImpactB;
    float occludeHitT = camDist;
    vec3 exitDir = rd;

    if (enteredLens) {
        vec3 rayStart = relCam;
        vec3 rayDir = rd;
        if (lensHit.x > 0.0) {
            rayStart = relCam + rd * lensHit.x;
            rayDir = stFiniteSegmentDeflect(relCam, rd, rs, camDist, lensR, false);
        }

        StBinetOrbit orb = stInitBinetOrbit(rayStart, rayDir, rs);
        impactB = orb.b;
        captured = !orb.valid;

        float u = orb.u;
        float du = orb.du;
        float phi = orb.phi;
        float uHorizon = 1.0 / max(rs * 1.008, 1.0e-4);
        float uEscape = 1.0 / max(lensR * 1.03, 1.0);
        float baseDphi = (cfgSteps >= 38) ? 0.125 : 0.148;

        if (captured) {
            float rP0 = length(rayStart);
            if (rP0 > rs * 1.01) {
                vec3 capPos = (rayStart / rP0) * (rs * 1.03);
                integratePodDiskSeg(
                    rayStart, capPos, rayDir, ringU, ringV, ringNormal,
                    rs, innerR, outerR, timeSec, hasNoise3D, bn.g, true,
                    diskMain, diskEmit, diskTrans, frontDiskTrans
                );
                occludeHitT = min(occludeHitT, max(0.25, length(capPos - relCam)));
            }
        } else {
            vec3 pPrev = stBinetPos(orb, max(u, 1.0e-5), phi);
            minRadiusVisited = min(minRadiusVisited, length(pPrev));
            float firstJitter = 0.96 + 0.08 * bn.r;
            bool ended = false;

            for (int step = 0; step < 44; step++) {
                if (step >= cfgSteps) {
                    break;
                }
                float duLimit = (0.36 * max(u, 1.0 / lensR) + 0.05 / rs) / max(abs(du), 1.0e-4);
                float dphi = min(stBinetAdaptiveDphi(u, rs, baseDphi), max(0.018, duLimit)) * (step == 0 ? firstJitter : 1.0);
                float uPrev = u;
                float duPrev = du;
                float phiPrev = phi;

                stBinetStep(u, du, rs, dphi);
                phi += dphi;
                totalPhiTurned = phi;

                if (u >= uHorizon) {
                    captured = true;
                    vec3 capPos = stBinetPos(orb, uHorizon, phi);
                    vec3 capDir = stBinetDir(orb, max(0.5 * (uPrev + uHorizon), 1.0e-5), 0.5 * (duPrev + du), 0.5 * (phiPrev + phi));
                    integratePodDiskSeg(
                        pPrev, capPos, capDir, ringU, ringV, ringNormal,
                        rs, innerR, outerR, timeSec, hasNoise3D, bn.g, true,
                        diskMain, diskEmit, diskTrans, frontDiskTrans
                    );
                    occludeHitT = min(occludeHitT, max(0.25, length(capPos - relCam)));
                    ended = true;
                    break;
                }

                vec3 pCur = stBinetPos(orb, max(u, 1.0e-5), phi);
                minRadiusVisited = min(minRadiusVisited, length(pCur));

                vec3 segDir = stBinetDir(orb, max(0.5 * (uPrev + u), 1.0e-5), 0.5 * (duPrev + du), 0.5 * (phiPrev + phi));
                bool inwardLeg = (duPrev > 0.0) || (du > 0.0);
                integratePodDiskSeg(
                    pPrev, pCur, segDir, ringU, ringV, ringNormal,
                    rs, innerR, outerR, timeSec, hasNoise3D, bn.g, inwardLeg,
                    diskMain, diskEmit, diskTrans, frontDiskTrans
                );

                pPrev = pCur;
                if (u <= uEscape && du < 0.0) {
                    ended = true;
                    break;
                }
                if (phi > ST_TAU * 2.0) {
                    captured = true;
                    ended = true;
                    break;
                }
            }

            if (!ended && u > 1.0 / (rs * 2.2) && du > 0.0) {
                captured = true;
            }
            if (!captured) {
                vec3 escP = stBinetPos(orb, max(u, 1.0e-5), phi);
                vec3 rawExit = stBinetDir(orb, max(u, 1.0e-5), du, phi);
                exitDir = stFiniteSegmentDeflect(escP, rawExit, rs, 1.0e4, max(length(escP), lensR), true);
            }
        }
    }

    // 1. 透镜深空星图背景（黑洞视界绝对纯黑，边缘亚像素 AA）
    vec3 bgCol = vec3(0.0);
    vec3 bgEmit = vec3(0.0);
    float bcShadow = 2.59807621 * rs;
    if (!captured) {
        float lensStretch = 1.0 + totalPhiTurned * 0.55;
        vec3 spEmit = vec3(0.0);
        vec3 spCol = evalPodSpaceBackdrop(exitDir, timeSec, clamp(angFoot * lensStretch, angFoot, 0.09), hasNoise3D, spEmit);
        float aaW = max(1.25 * dbPixel, 0.018 * rs);
        float edgeAA = enteredLens ? (1.0 - smoothstep(bcShadow - 0.15 * aaW, bcShadow + aaW, impactB)) : 0.0;
        float vis = (1.0 - edgeAA * 0.96) * (0.10 + 0.90 * diskTrans);
        bgCol = spCol * vis;
        bgEmit = spEmit * vis;
    }

    // 2. 真实前景盘遮挡的纤细光子环（frontDiskTrans³ 保证赤道黑洞视界绒黑利落，仅在净空弧段泛出蓝宝石锐边！）
    vec3 photonEmit = vec3(0.0);
    if (enteredLens) {
        float dwellGate = smoothstep(2.30 * rs, 1.56 * rs, minRadiusVisited) + smoothstep(1.40, 2.60, totalPhiTurned) * 0.62;
        vec3 toCenter = -relCam;
        vec3 rOffset = rd * dot(toCenter, rd) - toCenter;
        vec3 sideVec = normalize(cross(ringNormal, normalize(toCenter + vec3(1.0e-4))));
        float asymSign = dot(normalize(rOffset + vec3(1.0e-4)), sideVec);
        float dopplerAsym = mix(0.54, 1.85, stSaturate(0.5 + 0.5 * asymSign));
        float prOcc = frontDiskTrans * frontDiskTrans * frontDiskTrans;
        float prGlow = stPhotonRingFluxConserved(impactB, dbPixel, rs, dwellGate, dopplerAsym) * prOcc;
        if (prGlow > 0.002) {
            float prSurge = (1.0 + clamp(PodFx.x, 0.0, 1.5) * 0.68 + stSaturate(PodFx.w) * 1.15 + tidalPulse * 1.45)
                          * mix(1.0, 0.32, spinFreeze);
            vec3 bbRing = mix(vec3(0.18, 0.88, 1.00), vec3(0.96, 0.99, 1.00), stSaturate(0.5 + 0.5 * asymSign));
            bbRing = mix(bbRing, vec3(1.00, 0.84, 0.42), stSaturate(PodFx.w) * 0.58);
            bbRing = mix(bbRing, vec3(0.72, 0.97, 1.00), stSaturate(PodFx.z + tidalPulse * 0.65) * 0.65);
            photonEmit = bbRing * (prGlow * 0.56 * prSurge);
        }
    }

    // 2.5 Step 8.6：黑洞观测舱专属奇点压境（真空衰变 0.18s 瞬暗针尖奇点）× 熵增表镜凝霜与冰青闪回冲击环
    vec3 podSpecialMain = vec3(0.0);
    vec3 podSpecialEmit = vec3(0.0);
    if (collapsePinch > 0.02) {
        float singPow = smoothstep(0.32, 1.0, collapsePinch);
        float singCore = exp(-(rPod * rPod) / mix(0.024, 0.0028, singPow));
        float singFlare = exp(-abs(p.y) / mix(0.024, 0.009, singPow) - abs(p.x) / mix(0.32, 0.88, singPow));
        float singV = exp(-abs(p.x) / 0.014 - abs(p.y) / 0.22) * 0.45;
        vec3 singCol = vec3(0.96, 0.99, 1.00) * (singCore * 5.2 + singFlare * 2.4 + singV)
                     + vec3(0.18, 0.92, 1.00) * (exp(-rPod * 5.5) * 0.85);
        podSpecialMain += singCol * (singPow * 0.72);
        podSpecialEmit += singCol * (singPow * 1.45);
    }
    if (spinFreeze > 0.02) {
        // 0.00 K 绝对零度蓝宝石表镜边缘霜花脉络（清晰可见黑洞舱结霜，同时保留中心深邃轮廓）
        float rimZone = smoothstep(0.28, 0.88, rPod);
        float fAng = stSafeAtan(p.y, p.x);
        float crystal6 = abs(cos(fAng * 3.0 + rPod * 4.2)) * abs(sin(fAng * 6.0 - rPod * 7.5));
        float frostSpike = stSafePow(crystal6, 2.2) * rimZone;
        float rIce = abs(rPod - 0.76) * 28.0;
        float iceRing = exp(-rIce * rIce) * 0.65;
        vec3 iceC = mix(vec3(0.16, 0.82, 1.00), vec3(0.90, 0.98, 1.00), stSaturate(frostSpike * 1.4 + iceRing));
        podSpecialMain += iceC * ((frostSpike * 0.85 + iceRing * 0.55) * spinFreeze);
        podSpecialEmit += iceC * ((frostSpike * 0.65 + iceRing * 0.75) * spinFreeze);
    }
    if (tidalPulse > 0.02) {
        // 曲率潮汐与熵增碎裂复燃的高能冰青冲击波环
        float waveR = mix(0.22, 0.94, 1.0 - tidalPulse);
        float dw = (rPod - waveR) / 0.055;
        float shockR = exp(-dw * dw) * tidalPulse;
        vec3 shockC = mix(vec3(0.16, 0.94, 1.00), vec3(0.96, 0.99, 1.00), 0.52);
        podSpecialMain += shockC * (shockR * 0.95);
        podSpecialEmit += shockC * (shockR * 2.10);
    }

    // 3. 微型无噪双极喷流
    vec3 jetCol;
    vec3 jetEmit;
    evalPodMiniJet(relCam, rd, ringNormal, ringU, ringV, timeSec, bn.b, captured, occludeHitT, jetCol, jetEmit);

    // 4. 瑞士天文星盘级双反向表圈刻度（72 细刻度 + 12 宫星金主针 + 7 枚星座微星标）
    float podAng = stSafeAtan(p.y, p.x);
    float wLine = max(0.0055, drPix * 1.05);
    float dRingIn = abs(rPod - 0.835);
    float qIn = dRingIn / wLine;
    float lineIn = exp(-(qIn * qIn)) * (0.0055 / wLine);

    float dRingOut = abs(rPod - 0.912);
    float qOut = dRingOut / (wLine * 0.92);
    float rotOut = podAng - timeSec * 0.16;
    float dashOut = 0.28 + 0.72 * smoothstep(-0.12, 0.45, sin(rotOut * 6.0));
    float lineOut = exp(-(qOut * qOut)) * (0.0052 / (wLine * 0.92)) * dashOut;

    float rotIn = podAng + timeSec * 0.22;
    float tick72 = smoothstep(0.88, 0.992, cos(rotIn * 72.0)) * (1.0 - smoothstep(0.018, 0.044, dRingIn));
    float major12 = smoothstep(0.980, 0.999, cos(rotIn * 12.0)) * (1.0 - smoothstep(0.036, 0.072, dRingIn));

    // 7 枚微星座点缀于内外表圈间隙 r = 0.874
    float starDots = 0.0;
    for (int k = 0; k < 7; k++) {
        float sa = float(k) * (ST_TAU / 7.0) + 0.35 + timeSec * 0.09;
        vec2 dp = p - vec2(cos(sa), sin(sa)) * 0.874;
        float distD = length(dp);
        float coreD = exp(-distD * distD * 2200.0);
        float spD = (exp(-abs(dp.x) * 180.0 - abs(dp.y) * 28.0) + exp(-abs(dp.y) * 180.0 - abs(dp.x) * 28.0)) * 0.48 * max(1.0 - distD * 10.0, 0.0);
        starDots += coreD * 1.15 + spD;
    }

    vec3 bezelCyan = vec3(0.14, 0.88, 1.00);
    vec3 bezelGold = vec3(1.00, 0.80, 0.38);
    vec3 bezelWhite = vec3(0.96, 0.99, 1.00);
    float capGlow = stSaturate(PodFx.w);
    float surgeGlow = clamp(PodFx.x, 0.0, 1.5);
    float bezelDim = mix(1.0, 0.42, collapsePinch);
    vec3 bezelRgb = (bezelCyan * (lineIn * (0.72 + tidalPulse * 0.95 + spinFreeze * 0.45) + tick72 * 0.48 + lineOut * 0.58)
                  + bezelGold * (major12 * (1.35 + surgeGlow * 0.55 + gammaOver * 1.35) * (1.0 - spinFreeze * 0.72) + lineOut * 0.14 + lineIn * capGlow * 1.40)
                  + bezelWhite * (starDots * (1.10 + surgeGlow * 0.35 + gammaOver * 0.85) + lineIn * (capGlow * 0.65 + tidalPulse * 0.85))) * bezelDim;

    // 汇总线性 HDR 能量并通过 Troy Sobotka AgX + IEC sRGB 输出（高能量类星体过载自动走 AgX 柔和压肩，绝不爆白！）
    vec3 totalMain = bgCol * mix(1.0, 0.25, collapsePinch) + diskMain + photonEmit * 0.55 + jetCol + bezelRgb * 0.75 + podSpecialMain;
    vec3 totalEmit = bgEmit * mix(1.0, 0.25, collapsePinch) + diskEmit + photonEmit * 0.95 + jetEmit + bezelRgb * 0.92 + podSpecialEmit;

    // 舱室最外缘自然压暗嵌入曲面玻璃槽口
    float rimSeat = 1.0 - smoothstep(0.88, 1.02, rPod) * 0.36;
    float expBoost = 1.08 + surgeGlow * 0.08;
    vec3 tonemapped = stCompositeHdrEnergy(max(stSanitize(totalMain), vec3(0.0)) * rimSeat, max(stSanitize(totalEmit), vec3(0.0)) * rimSeat, expBoost);
    vec3 srgb = stLinearToSrgb(tonemapped);
    fragColor = vec4(stSaturate3(srgb), 1.0);
}
