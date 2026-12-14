#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_optics_cosmic.glsl>
#moj_import <annihilationblade:st_avaritia_cosmic.glsl>

// =================================================================================================
// 可复用无破坏延迟局部星渊炮坑着色器（Step 5.4 · 供 SE 3 伽马霆爆与 Step 7 SA A6 直接复用）
//   - 消费 AFTER_BLOCK_ENTITIES 纯净不透明 R32F 深度（Sampler0），绝不破坏任何世界方块，天然兼容浅水河床与光影包；
//   - GL_FRONT + GL_DEPTH_CLAMP 穿行安全代理盒，立于坑口俯视脚下深渊 100% 连续零裁切；
//   - 双通道物理分离：
//     * Body（CraterState.x < 0.5）：坑内 opacity→0.995 绝对阻断白昼绿草/黄沙透底 + 琉璃黑曜阶梯岩壁暗底 + 唇缘焦黑羽化；
//     * HDR （CraterState.x >= 0.5）：8~16 步真 3D 视差阶梯岩壁与黑体冷却熔岩脉 + 喉底 3 层视差星海深渊（4/8 芒呼吸主星 +
//       64³ Noise3D 旋流星云 + 3 道沉降引力深度环）+ 坑口黑体灼热唇缘 + 闭合阶段星金×电紫维度缝合锋线！
//   - 6-ALU 解析主柱圆柱遮挡（CraterOccluder）：贯地期间星辰与唇缘被不透光实心白热主柱精准遮挡，零加法穿柱重影。
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 纯净不透明场景深度
uniform sampler2D Sampler1; // RGBA32F 3D 浮雕法阵 ReliefMeta
uniform sampler2D Sampler2; // 256×1 RGBA16F 普朗克×CIE 物理黑体 LUT
uniform sampler2D Sampler3; // 64×64 Void-and-Cluster 蓝噪声
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积与无散度 Curl 噪声

uniform mat4 InvProj;
uniform mat4 InvView;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams;   // xy=reliefUvMax, z=hasRelief(>0.5)
uniform vec4 CraterBox;      // xyz=炮坑中心相对相机坐标, w=水平外包络半径 outerR(m)
uniform vec4 CraterGeom;     // x=坑口基半径 craterR(m), y=视觉深渊深 pitDepth(m), z=顶缘上探 topLift(m), w=底缘下探 botDepth(m)
uniform vec4 CraterState;    // x=passMode(0=body, 1=hdr), y=craterSteps(8..16), z=openScale(0..1), w=coolingProg(0..1)
uniform vec4 CraterStyle;    // x=alpha(0..1), y=seed01, z=bladePhase(0..1), w=sutureGlow(0..1)
uniform vec4 CraterOccluder; // x=实心主柱半径(<=0禁用), y=柱底相对Y, z=柱顶相对Y, w=wallMode(0=纯深空窗, 1=SE3阶梯壁, 2=SA阶梯壁+无尽贪婪星喉)

out vec4 fragColor;

vec3 stSnapVoxelAxisCrater(vec3 rawN) {
    vec3 a = abs(rawN);
    vec3 axis;
    if (a.y >= a.x && a.y >= a.z) {
        axis = vec3(0.0, rawN.y >= 0.0 ? 1.0 : -1.0, 0.0);
    } else if (a.x >= a.z) {
        axis = vec3(rawN.x >= 0.0 ? 1.0 : -1.0, 0.0, 0.0);
    } else {
        axis = vec3(0.0, 0.0, rawN.z >= 0.0 ? 1.0 : -1.0);
    }
    return normalize(mix(rawN, axis, 0.72));
}

// 6-ALU 解析射线与垂直不透光实心主柱圆柱求交
float intersectCraterBeamCore(vec3 rd, vec2 coreXZ, float coreR, float botY, float topY) {
    if (coreR <= 0.02) {
        return 1.0e6;
    }
    vec2 oc = -coreXZ;
    vec2 d = rd.xz;
    float c = dot(oc, oc) - coreR * coreR;
    if (c <= 0.0) {
        return 1.0e6;
    }
    float a = dot(d, d);
    if (a <= 1.0e-6) {
        return 1.0e6;
    }
    float b = dot(oc, d);
    float disc = b * b - a * c;
    if (disc <= 0.0) {
        return 1.0e6;
    }
    float tHit = (-b - sqrt(disc)) / a;
    if (tHit <= 0.05) {
        return 1.0e6;
    }
    float hitY = rd.y * tHit;
    if (hitY < botY || hitY > topY) {
        return 1.0e6;
    }
    return tHit;
}

// Step 7.5 宇宙星渊纯冷冷却色带（炽星白 #F2FAFF → 切伦科夫冰青 #1DF5FF → 皇家蓝 #1E6BFF → 极夜深靛 #19245A，含极克制星金边缘折射，绝无暗橘红粉紫）
vec3 evalCraterCoolingColor(float heat, float phase, vec3 cCyan, vec3 cViolet, vec3 cWhite) {
    float h = stSaturate(heat);
    vec3 deepIndigo = vec3(0.06, 0.11, 0.32);
    vec3 royalBlue  = mix(vec3(0.10, 0.38, 0.98), cViolet, 0.32);
    vec3 iceCyan    = mix(vec3(0.09, 0.92, 1.00), cCyan, 0.45);
    vec3 starWhite  = mix(cWhite, vec3(0.98, 0.96, 0.88), 0.10);
    vec3 col = mix(deepIndigo, royalBlue, smoothstep(0.05, 0.42, h));
    col = mix(col, iceCyan, smoothstep(0.42, 0.78, h));
    col = mix(col, starWhite, smoothstep(0.78, 0.98, h));
    float hotGold = smoothstep(0.84, 1.0, h) * 0.08 * (0.65 + 0.35 * phase);
    return mix(col, vec3(0.98, 0.82, 0.44), hotGold);
}

// 无 ±π 接缝的有机锯齿裂口轮廓半径缩放
float evalCraterMouthJagged(vec2 dirXZ, float seed) {
    float nLo = stNoise2(dirXZ * 2.4 + vec2(seed * 11.3, seed * 7.1)) * 2.0 - 1.0;
    float nHi = stNoise2(dirXZ * 6.2 - vec2(seed * 17.9, seed * 4.3)) * 2.0 - 1.0;
    float nSaw = 1.0 - abs(stNoise2(dirXZ * 11.5 + vec2(seed * 3.7, -seed * 13.1)) * 2.0 - 1.0);
    return 1.0 + nLo * 0.14 + nHi * 0.065 + (nSaw - 0.5) * 0.085;
}

// 阶梯状收敛黑曜岩壁漏斗半径（depthBelow >= 0，返回该深度的允许洞腔半径）
float evalChasmFunnelRadius(vec3 pLocal, float depthBelow, float mouthR, float craterR, float seed, bool widerThroat) {
    float minThroat = widerThroat ? 0.78 : 0.40;
    float taper = minThroat + (1.0 - minThroat) * exp(-depthBelow / max(craterR * (widerThroat ? 0.65 : 0.92), 1.1));
    // 3D 体积岩层纹理：造出真实阶梯状断崖与碎岩凹凸（SA 模式保留平滑沉稳曜岩崖壁，避免过碎凹坑）
    vec3 nCoord = pLocal * (widerThroat ? 0.14 : 0.21) + vec3(seed * 5.3, -depthBelow * 0.08, seed * 9.7);
    vec4 n3 = texture(Noise3D, nCoord);
    float terrace = sin(depthBelow * (widerThroat ? 2.6 : 3.8) + n3.r * 2.0) * (widerThroat ? 0.024 : 0.045);
    float crag = (n3.b - 0.5) * (widerThroat ? 0.08 : 0.18) + (n3.g - 0.5) * (widerThroat ? 0.035 : 0.08);
    float depthGrow = smoothstep(0.0, 0.55, depthBelow);
    return mouthR * max(0.16, taper + (terrace + crag) * depthGrow);
}

void main() {
    float alphaIn = stSaturate(CraterState.z) * stSaturate(CraterStyle.x);
    if (alphaIn <= 0.003) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(screenUv * vec2(depthDim)), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    if (sceneDepth >= 0.9999) {
        discard;
    }

    vec3 wp = stReconstructWorldRel(sceneDepth, screenUv, InvProj, InvView);
    float fragDist = length(wp);
    vec3 rd = wp / max(fragDist, 1.0e-4);

    vec3 centerRel = CraterBox.xyz;
    float outerR   = max(CraterBox.w, 1.5);
    float craterR  = max(CraterGeom.x, 0.6);
    float pitDepth = max(CraterGeom.y, 2.0);
    float topLift  = max(CraterGeom.z, 0.8);
    float botDepth = max(CraterGeom.w, 1.2);

    vec3 localP = wp - centerRel;
    if (abs(localP.x) > outerR || abs(localP.z) > outerR || localP.y < -botDepth || localP.y > topLift) {
        discard;
    }

    bool isHdrPass = (CraterState.x >= 0.5);

    // 6-ALU 实心主柱圆柱遮挡：HDR 通道中处于白热主柱背面的坑内星辰与唇缘严格丢弃，杜绝加法穿柱
    if (isHdrPass) {
        float tCore = intersectCraterBeamCore(rd, centerRel.xz, CraterOccluder.x, CraterOccluder.y, CraterOccluder.z);
        if (tCore < fragDist - 0.06) {
            discard;
        }
    }

    float reliefVis = 1.0;
    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = texture(Sampler1, rUv);
        if (rMeta.r < fragDist - 0.08) {
            reliefVis = stSaturate(rMeta.g);
            if (reliefVis <= 0.005) {
                discard;
            }
        }
    }

    // 重建体素轴吸附法线：严格排除洞穴天花板底面，同时保护周边高墙与树冠不被错误吞噬
    vec3 rawN = stReconstructNormal3x3(Sampler0, screenUv, OutSize, InvProj, InvView);
    vec3 surfN = stSnapVoxelAxisCrater(rawN);

    float ceilMask = smoothstep(-0.35, -0.05, surfN.y);
    float tallWallGuard = 1.0 - smoothstep(1.35, 2.45, localP.y) * (1.0 - smoothstep(0.18, 0.55, surfN.y));
    float vertBoxFade = (1.0 - smoothstep(topLift * 0.65, topLift, localP.y))
                      * (1.0 - smoothstep(botDepth * 0.72, botDepth, -localP.y));
    float surfMask = ceilMask * tallWallGuard * vertBoxFade * reliefVis;
    if (surfMask <= 0.004) {
        discard;
    }

    float openScale   = stSaturate(CraterState.z);
    float coolingProg = stSaturate(CraterState.w);
    float masterAlpha = stSaturate(CraterStyle.x);
    float seed        = CraterStyle.y;
    float phase       = stSaturate(CraterStyle.z);
    float sutureGlow  = stSaturate(CraterStyle.w);
    bool useWalls     = (CraterOccluder.w >= 0.5);
    bool useAvaritia  = (CraterOccluder.w < 0.5 || CraterOccluder.w >= 1.5);
    int stepBudget    = clamp(int(CraterState.y + 0.5), 6, 16);

    float rHoriz = length(localP.xz);
    vec2 dirXZ = (rHoriz > 1.0e-4) ? (localP.xz / rHoriz) : vec2(1.0, 0.0);
    float jagged = evalCraterMouthJagged(dirXZ, seed);
    float mouthR = max(0.08, craterR * openScale * jagged);
    float rRatio = rHoriz / mouthR;

    // 超过焦黑外沿立即退出
    if (rRatio > 1.62) {
        discard;
    }

    float insideMask = 1.0 - smoothstep(0.93, 1.03, rRatio);
    float scorchNoise = stNoise2(localP.xz * 0.92 + vec2(seed * 9.1, -seed * 5.7));
    float scorchRing = (1.0 - smoothstep(0.95, 1.36 + scorchNoise * 0.24, rRatio)) * smoothstep(0.84, 0.98, rRatio);

    // 裂口边缘物理距离与黑体灼热唇缘
    float lipDist = abs(rHoriz - mouthR);
    float lipCore = exp(-(lipDist * lipDist) / max(mouthR * mouthR * 0.0042, 0.010));
    float lipHalo = exp(-lipDist / max(mouthR * 0.16, 0.18));

    vec3 cAbyss  = stPhaseAbyss(phase);
    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);

    // ── 若位于坑腔内部：执行 8~16 步真 3D 视差深渊步进（先探黑曜岩壁，穿透喉部直通无限深空星海） ──
    bool hitWall = false;
    float hitDepthFrac = 1.0;
    vec3 hitLocalP = localP;

    if (insideMask > 0.004 && useWalls) {
        // 掠射角度安全上限：避免 rd.y→0 时步距拉爆，确保任何俯仰角都能锐利命中远侧坑壁
        float downSlope = max(-rd.y, 0.08);
        float sMax = min(pitDepth / downSlope, mouthR * 2.85 + pitDepth * 0.65);
        float ds = sMax / float(stepBudget);
        float sPrev = 0.0;
        // SA 模式禁用逐帧蓝噪像素抖动（60Hz bn.r 会让 hitLocalP 在相邻像素间跳变 1~2m 产生白青沙粒），改用确定性起点 + 5 次二分精化
        float startJitter = useAvaritia
            ? 0.15
            : stBlueNoise(Sampler3, gl_FragCoord.xy, floor(StTime * 60.0)).r * 0.45;
        float sCur = startJitter * ds;
        int refineSteps = useAvaritia ? 5 : 4;

        for (int i = 0; i < 16; i++) {
            if (i >= stepBudget || sCur >= sMax) {
                break;
            }
            vec3 p = localP + rd * sCur;
            float depthBelow = max(0.0, localP.y - p.y);
            float wR = evalChasmFunnelRadius(p, depthBelow, mouthR, craterR, seed, useAvaritia);
            if (length(p.xz) >= wR) {
                // 4~5 次二分精化交点，彻底消灭步进台阶锯齿与沙粒噪点
                float lo = sPrev;
                float hi = sCur;
                for (int r = 0; r < 5; r++) {
                    if (r >= refineSteps) {
                        break;
                    }
                    float mid = 0.5 * (lo + hi);
                    vec3 pm = localP + rd * mid;
                    float dm = max(0.0, localP.y - pm.y);
                    float wm = evalChasmFunnelRadius(pm, dm, mouthR, craterR, seed, useAvaritia);
                    if (length(pm.xz) >= wm) {
                        hi = mid;
                    } else {
                        lo = mid;
                    }
                }
                hitWall = true;
                hitLocalP = localP + rd * hi;
                hitDepthFrac = stSaturate(max(0.0, localP.y - hitLocalP.y) / pitDepth);
                break;
            }
            sPrev = sCur;
            sCur += ds;
        }
    }

    // ── 预计算 SA 坑喉共享的无尽贪婪视角跟随星空（精致 2.35× 缩放 + 纯蓝青白色板） ──
    vec3 avBgLin = vec3(0.0005, 0.0012, 0.0055);
    vec3 avStarsLin = vec3(0.0);
    if (useAvaritia && insideMask > 0.004 && !hitWall) {
        vec3 abyssRay = normalize(vec3(rd.x, -abs(rd.y) - 0.18, rd.z));
        vec3 avParallax = vec3(localP.x, 0.0, localP.z) * (0.12 / max(craterR, 1.0));
        vec3 cosmicDir = stAvaritiaViewRay(abyssRay, InvView, 0.85, avParallax);
        stEvalAvaritiaCosmic(cosmicDir, StTime, 2.35, phase, 1.55, avBgLin, avStarsLin);
    }

    // ── 通道 A：Body 暗核掩膜（坑内彻底阻断白昼草地透底，外沿焦黑圈在 AABB 内完整羽化归零无方框硬切） ──
    if (!isHdrPass) {
        float cavityOpacity = insideMask * 0.995;
        float boxSmoothFade = 1.0 - smoothstep(1.18, 1.50, rRatio);
        float rimCharOpacity = scorchRing * boxSmoothFade * (0.58 - 0.22 * coolingProg) * (1.0 - insideMask * 0.55);
        float finalOp = stSaturate(max(cavityOpacity, rimCharOpacity) * masterAlpha * surfMask);
        if (finalOp <= 0.004) {
            discard;
        }
        vec3 wallCharCol = useAvaritia
            ? mix(vec3(0.006, 0.009, 0.024), cAbyss * 0.36, hitDepthFrac)
            : mix(vec3(0.012, 0.014, 0.026), cAbyss * 0.45, hitDepthFrac);
        vec3 voidCol = useAvaritia ? avBgLin : vec3(0.0005, 0.0012, 0.0055);
        vec3 innerCol = hitWall ? wallCharCol : voidCol;
        vec3 rimCol = vec3(0.006, 0.009, 0.018);
        vec3 bodyRgb = mix(rimCol, innerCol, smoothstep(0.05, 0.55, insideMask));
        fragColor = vec4(max(stSanitize(bodyRgb * finalOp), vec3(0.0)), finalOp);
        return;
    }

    // ── 通道 B：HDR 3D 视差深渊星海 + 黑曜岩壁熔脉 + 黑体灼热唇缘 + 维度缝合锋线 ──
    vec3 hdrAccum = vec3(0.0);

    if (insideMask > 0.004) {
        if (hitWall) {
            if (useAvaritia) {
                // SA 专属顺滑极夜黑曜崖壁：低频流畅岩层脉 + 柔和深空星海冷青底光，彻底杜绝高频像素沙粒噪点
                vec3 nCoord = hitLocalP * 0.16 + vec3(seed * 7.3, StTime * 0.012, seed * 11.1);
                vec4 nW = texture(Noise3D, nCoord);
                float strataSmooth = stSafePow(0.5 + 0.5 * sin(hitDepthFrac * 18.0 + nW.r * 3.2), 3.0);
                float veinMask = stSaturate(strataSmooth * 0.65 + (1.0 - abs(nW.g * 2.0 - 1.0)) * 0.25) * (0.45 + 0.55 * nW.b);
                float wallHeat = stSaturate((1.0 - coolingProg * 0.80) * (0.58 + 0.42 * (1.0 - hitDepthFrac)));
                vec3 veinCol = evalCraterCoolingColor(wallHeat, phase, cCyan, cViolet, cWhite);
                float abyssBounce = smoothstep(0.16, 0.96, hitDepthFrac);
                vec3 bounceCol = mix(cViolet, cCyan, 0.42 + 0.30 * nW.r) * (abyssBounce * 0.46 * (1.0 - coolingProg * 0.35));
                float lipEdgeHeat = (1.0 - smoothstep(0.0, 0.22, hitDepthFrac)) * (0.45 - 0.28 * coolingProg);
                hdrAccum += veinCol * (veinMask * (1.05 - 0.60 * coolingProg) + lipEdgeHeat * 0.45) + bounceCol;
            } else {
                // SE 3 经典阶梯黑曜岩壁：琉璃暗岩受下方星海冷光照亮 + 水平/纵向炽热黑体熔岩脉
                vec3 nCoord = hitLocalP * 0.34 + vec3(seed * 7.3, StTime * 0.02, seed * 11.1);
                vec4 nW = texture(Noise3D, nCoord);
                vec4 nFine = texture(Noise3D, hitLocalP * 0.85 - vec3(0.0, StTime * 0.035, 0.0));

                float strataVein = stSafePow(1.0 - abs(nW.a * 2.0 - 1.0), 5.0);
                float crackVein  = stSafePow(1.0 - abs(nFine.g * 2.0 - 1.0), 6.5);
                float veinMask   = stSaturate(strataVein * 0.85 + crackVein * 0.72) * (0.38 + 0.62 * nW.b);
                float wallHeat   = stSaturate((1.0 - coolingProg * 0.82) * (0.72 + 0.28 * (1.0 - hitDepthFrac)) + 0.14 * nFine.r);
                vec3 veinCol     = evalCraterCoolingColor(wallHeat, phase, cCyan, cViolet, cWhite);

                float abyssBounce = smoothstep(0.18, 0.98, hitDepthFrac);
                vec3 bounceCol = mix(cViolet, cCyan, 0.45 + 0.35 * nW.r) * (abyssBounce * 0.58 * (1.0 - coolingProg * 0.35));

                float lipEdgeHeat = (1.0 - smoothstep(0.0, 0.24, hitDepthFrac)) * (0.65 - 0.42 * coolingProg);
                hdrAccum += veinCol * (veinMask * (2.65 - 1.55 * coolingProg) + lipEdgeHeat * 0.55) + bounceCol;
            }
        } else if (useAvaritia) {
            // 2a. SA 专属喉底：无尽贪婪 16 层视角跟随精致星海（宽阔澄澈，与窄崖自然衔接）
            float throatFade = 1.0 - smoothstep(0.72, 0.99, rRatio);
            hdrAccum += avStarsLin * (0.82 + 0.38 * throatFade);
        } else {
            // 2. 穿透喉部直望无底 3D 视差星海深渊（Beyond-the-Rift）
            vec3 abyssDir = normalize(vec3(rd.x, -abs(rd.y) - 0.18, rd.z));
            vec3 parallax = vec3(localP.x, 0.0, localP.z) * (0.14 / max(craterR, 1.0));
            float angFoot = clamp(1.35 / max(OutSize.y, 1.0), 0.0005, 0.004);

            vec3 deepCosmos = stCosmicAbyss3D(abyssDir, parallax, StTime * 1.15, angFoot, Sampler2, 1.0, 1.55);
            vec3 heroStars  = stWeaponHeroStars3D(abyssDir, parallax * 1.45, StTime * 1.10, angFoot, phase, Sampler2, 1.0);

            // 3 层深渊体积旋流星云（挂于坑下 -1.8m / -4.2m / -7.0m 平面，制造惊人纵深视差）
            vec3 abyssNeb = vec3(0.0);
            float downY = max(-rd.y, 0.16);
            for (int l = 0; l < 3; l++) {
                float fl = float(l);
                float layerD = (1.6 + fl * 2.4) * (pitDepth / 8.0);
                float tPlane = layerD / downY;
                vec2 q = localP.xz + rd.xz * tPlane;
                vec2 qRot = stRot2(StTime * (0.18 - fl * 0.06) + fl * 1.9 + seed * ST_TAU) * q;
                vec4 nL = texture(Noise3D, vec3(qRot * (0.14 + fl * 0.04), StTime * 0.025 + fl * 0.31 + seed));
                float swirl = smoothstep(0.28, 0.80, nL.r * 0.55 + nL.b * 0.45);
                float fil = stSafePow(1.0 - abs(nL.a * 2.0 - 1.0), 3.2);
                vec3 nebTint = mix(cViolet, cCyan, 0.35 + 0.55 * nL.g);
                abyssNeb += nebTint * (swirl * 0.36 + fil * 0.62) * (1.0 - fl * 0.22);

                // 沉降引力深度环（三道纤细透视正圆星环悬浮于锯齿裂渊的不同深度，强化几何与碎岩尺度反差）
                float ringR = max(0.25, craterR * openScale * (0.52 - fl * 0.12));
                float rDist = abs(length(q) - ringR);
                float ringLine = exp(-(rDist * rDist) / max(ringR * ringR * 0.0028, 0.005));
                float ringDash = 0.60 + 0.40 * sin(stSafeAtan(qRot.y, qRot.x) * (10.0 + fl * 4.0) + StTime * (1.4 - fl * 0.3));
                abyssNeb += mix(cCyan, cGold, fl * 0.28) * (ringLine * ringDash * (0.95 - fl * 0.22));
            }

            // 喉部边缘微弱热雾过渡（严格 edge0 < edge1 零跨卡 UB）
            float throatFade = 1.0 - smoothstep(0.62, 0.98, rRatio);
            hdrAccum += (deepCosmos * 1.25 + heroStars * 1.35 + abyssNeb * (0.85 - 0.25 * coolingProg)) * (0.45 + 0.55 * throatFade);
        }
        hdrAccum *= insideMask;
    }

    // 3. 裂口黑体灼热唇缘（随 coolingProg 从白热冰青 → 电紫 → 熔融绯红冷却）+ 闭合维度缝合锋线
    float lipHeat = stSaturate(1.0 - coolingProg * 0.88 + 0.12 * scorchNoise);
    vec3 lipCol = evalCraterCoolingColor(lipHeat, phase, cCyan, cViolet, cWhite);
    float lipIntensity = (3.85 - 2.65 * coolingProg) * (0.65 + 0.35 * sin(StTime * 5.2 + scorchNoise * ST_TAU));
    hdrAccum += lipCol * (lipCore * lipIntensity + lipHalo * lipIntensity * 0.28);

    // 闭合缝合阶段（30s 余韵收官 26~30s 收缩闭合）：裂口边缘绽放冰青×炽白×克制星金维度缝合锋线
    if (sutureGlow > 0.004) {
        vec3 sutureCol = mix(cCyan, mix(cWhite, cGold, 0.34), 0.56 + 0.44 * scorchNoise);
        hdrAccum += sutureCol * (lipCore * 5.2 + lipHalo * 1.35) * sutureGlow;
    }

    vec3 finalHdr = stSoftKneeClamp(hdrAccum, 0.16) * (masterAlpha * surfMask);
    fragColor = vec4(max(stSanitize(finalHdr), vec3(0.0)), 1.0);
}
