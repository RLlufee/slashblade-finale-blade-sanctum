#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_hud.glsl>

// =================================================================================================
// SE 4「曲率撕裂」真 3D 64×64 爱因斯坦重力漏斗片元着色器（Step 6.2 主镜头核心）
//   - 双深度物理防穿墙：以地表开口参考深度 vSurfaceDist 校验 SceneDepth，前景墙体/山坡/目标实体
//     100% 物理遮挡绝不穿墙；穿过开口看向地下的真 3D 下陷漏斗壁则写入共享 D24，实现前壁严密遮挡后壁！
//   - body (FunnelStyle.x < 0.5)：铺设深邃极夜深渊吸光漏斗壁，白昼草地上真实撕出 4 米立体深井；
//   - hdr  (FunnelStyle.x > 0.5)：绘制弯曲正交爱因斯坦时空网格、向心坠落等势环、12 辐射测地线、
//     喉底 64³ Noise3D 旋流星渊与白热光子奇点环 + 6 波长薄膜虹彩边缘！
// =================================================================================================
uniform sampler2D Sampler0; // R32F 纯净不透明场景深度
uniform sampler2D Sampler1; // 3D 浮雕法阵 ReliefMeta
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 3D 体积噪声

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams; // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 FunnelOrigin; // xyz=中心相对相机, w=外缘半径 R
uniform vec4 FunnelShape;  // x=深度 D, y=r0, z=strainNorm(0..1), w=subProgress(0..1)
uniform vec4 FunnelStyle;  // x=passMode(0=body,1=hdr), y=alpha(0..1), z=seed01, w=pinchBoost
uniform vec4 BladePhase;   // x=phase(0..1), y=relicPulse, z=0, w=0

in vec2 vDiskPos;
in float vRadialNorm;
in float vSinkNorm;
in float vSurfaceDist;
in float vFunnelDist;
in vec3 vFunnelNormal;
in vec3 vWorldRel;

out vec4 fragColor;

void main() {
    float alpha = stSaturate(FunnelStyle.y);
    if (alpha <= 0.002 || vRadialNorm >= 0.998) {
        discard;
    }

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneDepth = texture(Sampler0, screenUv).r;
    float sceneT = stSceneDistance(sceneDepth, screenUv, InvProj);

    // ★ 双深度物理防穿墙：
    //   比较场景真实深度 sceneT 与“未下陷地表开口参考深度” vSurfaceDist：
    //   若有墙体/柱子/山坡/敌人躯干挡在漏斗开口之前（sceneT < vSurfaceDist - 0.34），平滑剔除绝不透墙！
    //   若视线畅通进入漏斗开口（sceneT >= vSurfaceDist - 0.34），则完整放行处于地下 1.4~4.8m 的 3D 漏斗壁！
    float frontOcc = smoothstep(-0.42, 0.14, sceneT - vSurfaceDist);
    if (frontOcc <= 0.004) {
        discard;
    }
    if (ReliefParams.z > 0.5) {
        vec4 rMeta = texture(Sampler1, screenUv * ReliefParams.xy);
        if (rMeta.r < vFunnelDist - 0.12 && rMeta.g < 0.85) {
            frontOcc *= rMeta.g;
        }
    }

    float rimFade = 1.0 - smoothstep(0.76, 0.995, vRadialNorm);
    float strain = stSaturate(FunnelShape.z);
    float subP = stSaturate(FunnelShape.w);
    float seed = FunnelStyle.z;
    float phase = stSaturate(BladePhase.x);

    vec3 cAbyss  = stPhaseAbyss(phase);
    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);

    // 应力色温演进：1 层切伦科夫青 → 2~3 层伽马电紫 → 满 4 层星金×白热奇点
    vec3 stressCol = mix(cCyan, cViolet, smoothstep(0.15, 0.72, strain));
    stressCol = mix(stressCol, mix(cGold, cWhite, 0.56), smoothstep(0.68, 1.0, strain));

    vec3 viewDir = normalize(-vWorldRel + vec3(1.0e-5));
    vec3 nSurf = normalize(vFunnelNormal);
    float ndv = stSaturate(abs(dot(nSurf, viewDir)));
    float fresnel = stSafePow(1.0 - ndv, 2.4);

    // ── Pass 0：body 极夜深渊吸光漏斗壁（写共享 D24 硬件深度，前壁 100% 遮挡后壁！） ──
    if (FunnelStyle.x < 0.5) {
        // 越往漏斗深处吸光越绝对（喉口 0.96 绝对黑底，外缘柔和渐隐融于草地）
        float pitAlpha = mix(0.24, 0.97, smoothstep(0.06, 0.78, vSinkNorm)) * rimFade * frontOcc * alpha;
        if (pitAlpha <= 0.008) {
            discard;
        }
        // 极深喉底带一丝微弱极夜深靛旋雾（第 0 阶 0.004~0.025，绝不发灰）
        vec3 darkWall = cAbyss * (0.65 + 0.55 * (1.0 - vSinkNorm)) + stressCol * (fresnel * 0.028 * vSinkNorm);
        fragColor = vec4(darkWall * pitAlpha, pitAlpha);
        return;
    }

    // ── Pass 1：hdrGeo 弯曲正交时空网格 × 向心坠落等势环 × 喉底 64³ 星渊奇点（读共享 D24 自遮挡） ──
    float R = max(FunnelOrigin.w, 1.0);
    float fp = stAnalyticFootprint(vFunnelDist, OutSize.y, 1.0, max(ndv, 0.22));
    float fpNorm = fp / R;

    // 1. 爱因斯坦弯曲正交笛卡尔时空网格（随 3D 曲面透视自然下弯并向喉口拉伸！）
    float gridFreq = mix(5.5, 7.5, strain);
    // 轻微向心时空拖拽扭曲，让网格线呈现出向奇点弯曲吸入的物理张力
    float ang = stSafeAtan(vDiskPos.y, vDiskPos.x);
    float swirl = (0.14 + 0.32 * strain) * vSinkNorm * vSinkNorm;
    vec2 warpedPos = stRot2(swirl) * vDiskPos;
    vec2 cellF = abs(fract(warpedPos * gridFreq + 0.5) - 0.5) / gridFreq;
    float lineW = max(0.011, fpNorm * 1.15);
    float cartX = stAaStrokeFp(cellF.x, lineW, fpNorm);
    float cartZ = stAaStrokeFp(cellF.y, lineW, fpNorm);
    float cartGrid = max(cartX, cartZ);
    // 网格交叉节点微亮星点
    float gridNode = (cartX * cartZ) * 1.35;

    // 2. 向心坠落引力等势圆环（空间以自由落体速度不断向喉底滑落）
    float fallPhase = vSinkNorm * (5.2 + 2.6 * strain) - StTime * (0.95 + 1.15 * strain) + seed * ST_TAU;
    float isoDist = abs(fract(fallPhase) - 0.5);
    float isoRing = 1.0 - smoothstep(0.035, 0.035 + max(0.045, fpNorm * 3.8), isoDist);
    // 叠层子周期倒计时收缩环（每次叠层前清晰聚向喉口）
    float subRingR = mix(0.88, 0.14, subP);
    float subRing = exp(-pow((vRadialNorm - subRingR) / 0.055, 2.0)) * (0.45 + 0.55 * strain);

    // 3. 12 条辐射测地线（弯曲顺着漏斗壁直插喉底奇点）
    float sec12 = abs(fract((ang + swirl * 1.4) * (12.0 / ST_TAU) + 0.5) - 0.5) * (ST_TAU / 12.0);
    float geoArcDist = sec12 * max(vRadialNorm, 0.06);
    float geodesics = stAaStrokeFp(geoArcDist, max(0.008, fpNorm * 0.95), fpNorm) * smoothstep(0.05, 0.18, vRadialNorm);

    // 4. 喉底深渊 64³ Noise3D 旋转星渊漩涡 + 炽白喉口光子环（仅占极小面积，精准激发 6 级 Bloom）
    float throatMask = smoothstep(0.45, 0.96, vSinkNorm);
    vec3 nCoord = vec3(warpedPos * 2.4, vSinkNorm * 1.6 - StTime * (0.28 + 0.25 * strain)) + vec3(seed * 3.7);
    vec3 n3 = texture(Noise3D, fract(nCoord)).rgb;
    float vortexFil = stSafePow(1.0 - abs(n3.r * 2.0 - 1.0), 3.6) * throatMask;

    // 喉口锐利光子奇点环（位于 rNorm ≈ 0.14~0.20）
    float photonRingR = mix(0.20, 0.13, strain);
    float photonRing = exp(-pow((vRadialNorm - photonRingR) / (0.032 + 0.012 * strain), 2.0));
    float throatCore = exp(-pow(vRadialNorm / max(0.09, photonRingR * 0.65), 2.0));

    // 6 波长掠射薄膜干涉（漏斗弯曲陡壁泛起精致物理色散膜）
    vec3 irid = stThinFilmIridescence6Band(ndv, 360.0 + 180.0 * vSinkNorm + 90.0 * n3.g, 1.38);

    // 严格遵守四阶线性 HDR 能量分布：
    //   - 弯曲网格与星云墙体锁定第 1~2 阶（清晰锐利不糊白）
    //   - 喉口光子环与满应力节点突破第 3 阶（3.2~5.8 HDR）点状激发 Bloom
    float depthBoost = 0.58 + 1.35 * vSinkNorm;
    vec3 gridCol = mix(cCyan, stressCol, 0.35 + 0.55 * vSinkNorm);
    vec3 hdr = vec3(0.0);
    hdr += gridCol * (cartGrid * 0.72 * depthBoost + geodesics * 0.42 * depthBoost);
    hdr += mix(stressCol, cWhite, 0.45) * (gridNode * 0.68 * depthBoost + isoRing * (0.48 + 0.55 * strain) * (0.4 + 0.6 * vSinkNorm));
    hdr += mix(stressCol, cGold, 0.35) * (subRing * 0.92);
    hdr += mix(cViolet, stressCol, 0.55) * (vortexFil * (0.42 + 0.58 * strain));
    hdr += irid * (fresnel * (0.28 + 0.36 * vSinkNorm));
    hdr += mix(stressCol, cWhite, 0.68) * (photonRing * (1.85 + 2.45 * strain));
    hdr += mix(cCyan, cWhite, 0.80) * (throatCore * (0.95 + 1.95 * strain));

    // 软膝盖保护，确保高应力下依然看得清每一根弯曲网格线
    hdr = hdr * (rimFade * frontOcc * alpha);
    hdr = hdr / (vec3(1.0) + hdr * 0.14);
    fragColor = vec4(max(stSanitize(hdr), vec3(0.0)), 1.0);
}
