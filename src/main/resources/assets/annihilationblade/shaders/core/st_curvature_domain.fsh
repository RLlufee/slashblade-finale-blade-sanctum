#version 150

#ifdef GL_ARB_explicit_attrib_location
#extension GL_ARB_explicit_attrib_location : enable
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outEmit;
#else
out vec4 outColor;
out vec4 outEmit;
#endif

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_hud.glsl>

// =================================================================================================
// SE 4「曲率撕裂」Stage 4 双输出 SCENE Pass（Step 6.1 · 纯粹广义相对论度规美学终极版）
//   单次合批最多 2 座并发领域 + 最多 8 个核心重力井（总活跃 Uniform ~163/1024 floats，GL 3.2 Core 合规）：
//   1. 阿库别瑞曲速泡壁（Alcubierre Dipole Shell）：前缘切伦科夫冷青蓝移微凸压缩折射 / 后缘多普勒绯红
//      电紫红移微凹拉伸折射 + 6 波长薄膜干涉 + stSafeRefractUvRelief 三重遮挡防前景鬼影；
//      cameraInside 自动压低正面不透明仅保边缘流光与交线，彻底守护激战视野通透！
//   2. 球面 × 真实世界 3D 物理交线（Metric Horizon Seam）：在山丘、树木与墙体切面刻出锋利度规光刃；
//   3. 3×3 最小深度梯度 + 体素轴吸附极夜星盘经纬网 + 目标坡度加密等势线 + 正立七段读数。
// =================================================================================================
#define ST_MAX_CURV_DOMAINS 2
#define ST_MAX_CURV_WELLS   8

uniform sampler2D Sampler0;      // 线性 HDR 当前场景（已含 Stage 1b MODULATE 硬件重力暗影与星芒焦散）
uniform sampler2D Sampler1;      // R32F 纯净不透明场景深度
uniform sampler2D Sampler2;      // 256×1 RGBA16F 黑体 LUT
uniform sampler2D Sampler3;      // 64×64 蓝噪声
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 3D 体积噪声
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 上一阶段自发光累积
uniform sampler2D ReliefMetaTex; // GL_TEXTURE14: 3D 浮雕法阵 ReliefMeta

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 CameraFrac;   // xyz=相机 64m 周期小数坐标, w=frameCounter
uniform vec4 BladePhase;   // x=phase(0..1), y=relicPulse, z=0, w=0
uniform vec4 DomainMeta;   // x=domainCount(0..2), y=wellCount(0..8), z=detailTier(0..3), w=0
uniform vec4 ReliefParams; // xy=reliefUvMax, z=hasRelief(>0.5), w=0

// Java 端通过 GL20.glUniform4fv 批量上传
uniform vec4 DomainPosRad[ST_MAX_CURV_DOMAINS];   // xyz=领域中心相对相机坐标, w=领域半径 R(m)
uniform vec4 DomainForward[ST_MAX_CURV_DOMAINS];  // xyz=水平前向单位向量(驱阿库别瑞蓝/红移主轴), w=targetCount(浮点读数)
uniform vec4 DomainTiming[ST_MAX_CURV_DOMAINS];   // x=expandProg(0..1), y=totalAlpha(0..1), z=seed01, w=frameScale
uniform vec4 DomainScreen[ST_MAX_CURV_DOMAINS];   // xy=中心屏幕UV, z=屏距早退半径(UV), w=cameraInsideFlag(>0.5)

uniform vec4 WellPosRad[ST_MAX_CURV_WELLS];       // xyz=目标脚下相对相机坐标, w=漏斗半径(m)
uniform vec4 WellState[ST_MAX_CURV_WELLS];        // x=strainNorm(0..1), y=subProgress(0..1), z=wellAlpha(0..1), w=domainIdx(0或1)

in vec2 texCoord;

// 面向玩家正立的领域外环双行精密七段读数（上行：度规半径 R，下行：当前俘获目标 / 应力峰值读数）
float evalDomainReadout(vec2 p, vec2 fwdXZ, float radius, float valTop, float valBot, float fp) {
    vec2 fwd = (dot(fwdXZ, fwdXZ) > 1.0e-4) ? normalize(fwdXZ) : vec2(0.0, 1.0);
    vec2 right = vec2(fwd.y, -fwd.x);
    vec2 anchor = fwd * (radius * 0.90);
    vec2 d = p - anchor;
    vec2 local = vec2(dot(d, right), -dot(d, fwd));

    float scale = clamp(radius * 0.024, 0.24, 0.56);
    vec2 boxP = local / scale;
    if (abs(boxP.x) > 3.1 || abs(boxP.y) > 2.2) {
        return 0.0;
    }

    vec2 uvTop = (local - vec2(0.0,  scale * 0.84)) / scale;
    vec2 uvBot = (local - vec2(0.0, -scale * 0.84)) / (scale * 0.84);
    float fpTop = fp / scale;
    float fpBot = fp / (scale * 0.84);

    float m = 0.0;
    if (abs(uvTop.x) < 2.65 && abs(uvTop.y) < 0.85) {
        m = max(m, stReadoutXX_XX_Fp(uvTop, valTop, fpTop));
    }
    if (abs(uvBot.x) < 2.65 && abs(uvBot.y) < 0.85) {
        m = max(m, stReadoutXX_XX_Fp(uvBot, valBot, fpBot) * 0.82);
    }
    float bracket = stCornerBracketsFp(boxP, vec2(2.48, 1.66), 0.58, 0.044, fpTop) * 0.72;
    float divBar = stAaStrokeFp(stSegDist(boxP, vec2(-2.12, 0.0), vec2(2.12, 0.0)), 0.024, fpTop) * 0.42;
    return max(m, max(bracket, divBar));
}

void main() {
    vec2 uv = texCoord;
    // 一致控制流最顶部构建视线与基色，零动态分支导数 UB
    vec3 rd = stViewRay(uv, InvProj, InvView);
    vec3 origCol = max(stSanitize(texture(Sampler0, uv).rgb), vec3(0.0));
    vec3 prevEmit = max(stSanitize(texture(PrevSceneEmit, uv).rgb), vec3(0.0));

    int domCount = clamp(int(DomainMeta.x + 0.5), 0, ST_MAX_CURV_DOMAINS);
    if (domCount <= 0) {
        outColor = vec4(origCol, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    float aspect = OutSize.x / max(OutSize.y, 1.0);
    bool anyScreenHit = false;
    for (int i = 0; i < ST_MAX_CURV_DOMAINS; i++) {
        if (i >= domCount) {
            break;
        }
        if (DomainTiming[i].y <= 0.002 || DomainPosRad[i].w <= 0.5) {
            continue;
        }
        if (DomainScreen[i].w > 0.5) {
            anyScreenHit = true;
            break;
        }
        vec2 duv = (uv - DomainScreen[i].xy) * vec2(aspect, 1.0);
        float sr = DomainScreen[i].z;
        if (dot(duv, duv) <= sr * sr) {
            anyScreenHit = true;
            break;
        }
    }
    if (!anyScreenHit) {
        outColor = vec4(origCol, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    float rawDepth = texture(Sampler1, uv).r;
    float rawSceneT = stSceneDistance(rawDepth, uv, InvProj);
    bool hasRelief = ReliefParams.z > 0.5;
    float phase = stSaturate(BladePhase.x);
    float detailTier = DomainMeta.z;

    // 四阶 HDR 标准星穹色盘（常态极夜靛×切伦科夫青×电紫×天文星金，后缘相对论红移限定绯红）
    vec3 cAbyss   = stPhaseAbyss(phase);
    vec3 cCyan    = stPhaseNebulaCyan(phase);
    vec3 cViolet  = stPhaseNebulaViolet(phase);
    vec3 cGold    = stPhaseAstroGold(phase);
    vec3 cWhite   = stPhaseStarWhite(phase);
    vec3 cBlueShift = mix(vec3(0.10, 0.90, 1.00), cCyan, 0.35);
    vec3 cRedShift  = mix(vec3(1.00, 0.22, 0.38), vec3(0.84, 0.20, 0.96), 0.28 + 0.18 * phase);

    // ──────────────────────── 阶段 A：阿库别瑞双极折射泡壁解析求交（Alcubierre Warp Shell） ────────────────────────
    vec2 totalRefrOffset = vec2(0.0);
    float minRefrEntryT = 1.0e6;
    float refrDipoleAccum = 0.0;
    float refrWeightAccum = 0.0;

    vec3 shellBodyTint = vec3(0.0);
    float shellBodyAlpha = 0.0;
    vec3 shellEmit = vec3(0.0);
    float insideDomFactor = 0.0;
    float anySurfaceNear = 0.0;

    for (int i = 0; i < ST_MAX_CURV_DOMAINS; i++) {
        if (i >= domCount) {
            break;
        }
        vec3 cRel = DomainPosRad[i].xyz;
        float R = max(DomainPosRad[i].w, 2.0);
        float expandProg = stSaturate(DomainTiming[i].x);
        float alpha = stSaturate(DomainTiming[i].y);
        float seed = DomainTiming[i].z;
        float activeR = R * expandProg;
        if (alpha <= 0.002 || activeR <= 0.2) {
            continue;
        }

        vec3 fwd = DomainForward[i].xyz;
        float fwdLen = length(fwd);
        fwd = (fwdLen > 1.0e-4) ? (fwd / fwdLen) : vec3(0.0, 0.0, 1.0);

        bool camInside = dot(cRel, cRel) < (activeR * activeR);
        vec2 hit = stIntersectSphere(vec3(0.0), rd, cRel, activeR);

        if (hit.y > 0.0) {
            float tEnter = max(hit.x, 0.0);
            float tExit = min(hit.y, rawSceneT);
            float chord = max(0.0, tExit - tEnter);
            if (chord > 0.01) {
                float chordNorm = stSaturate(chord / max(activeR * 1.65, 2.0));
                insideDomFactor = max(insideDomFactor, chordNorm * alpha * (camInside ? 0.45 : 0.85));
            }

            // 泡外前壁：完整阿库别瑞前蓝后红双极折射膜 + 赤道度规波纹 + 6 波长薄膜干涉
            if (!camInside && hit.x > 0.08 && hit.x < rawSceneT) {
                vec3 pHit = rd * hit.x;
                vec3 nHit = normalize(pHit - cRel);
                float ndv = stSaturate(dot(nHit, -rd));
                float fresnel = stSafePow(1.0 - ndv, 2.45);
                float rimHard = stSafePow(1.0 - ndv, 5.2);

                // 阿库别瑞曲速张量双极因子：前缘(+1)压缩蓝移、后缘(-1)膨胀红移
                float dipole = clamp(dot(nHit, fwd), -1.0, 1.0);
                float blueMask = smoothstep(-0.15, 0.72, dipole);
                float redMask  = 1.0 - smoothstep(-0.72, 0.15, dipole);
                float eqBand   = exp(-dipole * dipole * 7.5);

                vec3 nSamplePos = (pHit - cRel) * (0.095 + 0.03 * detailTier) + vec3(seed * 2.7, -StTime * 0.075, seed * 1.9);
                vec3 n3 = texture(Noise3D, fract(nSamplePos)).rgb;
                float tensionWave = stSafePow(1.0 - abs(n3.r * 2.0 - 1.0), 4.0);

                // 球面经纬极细度规线（极克制，仅在掠射边缘隐约显影，绝不糊成笼子）
                float latLine = smoothstep(0.955, 0.996, abs(cos(asin(clamp(nHit.y, -1.0, 1.0)) * 12.0)));
                float lonAng = stSafeAtan(nHit.z, nHit.x);
                float lonLine = smoothstep(0.968, 0.997, abs(cos(lonAng * 12.0 - StTime * 0.14)));
                float gridRim = max(latLine, lonLine) * (0.28 + 0.72 * fresnel) * 0.35;

                // 双极透镜折射（前缘压缩+、后缘拉伸-）+ 全周空间波浪扰动（与 signScale 解耦，球顶与中心同样清晰）
                vec3 pertN = normalize(nHit + (n3 - 0.5) * 0.34);
                vec4 projN = ViewProj * vec4(pertN, 0.0);
                vec2 dirPx = projN.xy - (uv * 2.0 - 1.0) * projN.w;
                float dirLen = length(dirPx);
                vec2 sDir = (dirLen > 1.0e-4) ? (dirPx / dirLen) : vec2(0.0);

                vec2 rawWave = n3.rg - vec2(0.5);
                float waveLen = length(rawWave);
                vec2 waveDir = (waveLen > 1.0e-4) ? (rawWave / waveLen) : sDir;

                float signScale = mix(-0.82, 1.0, smoothstep(-0.6, 0.6, dipole));
                float dipoleAmp = (0.010 + 0.024 * fresnel) * alpha;
                float waveAmp   = (0.013 + 0.014 * fresnel + 0.008 * tensionWave) * alpha;
                totalRefrOffset += sDir * (dipoleAmp * signScale) + waveDir * waveAmp;
                minRefrEntryT = min(minRefrEntryT, hit.x);
                refrDipoleAccum += dipole * (dipoleAmp + waveAmp);
                refrWeightAccum += (dipoleAmp + waveAmp);

                vec3 dipoleCol = mix(cViolet, cBlueShift, blueMask);
                dipoleCol = mix(dipoleCol, cRedShift, redMask * 0.88);
                vec3 irid = stThinFilmIridescence6Band(ndv, 360.0 + 180.0 * n3.g + 90.0 * dipole, 1.38);

                // 极夜微吸光体色（第 0~1 阶，不发灰）
                shellBodyTint += mix(cAbyss * 1.4, dipoleCol * 0.28, fresnel * 0.65) * alpha;
                shellBodyAlpha = max(shellBodyAlpha, (0.06 + 0.24 * fresnel) * alpha);

                // 边缘精锐蓝/红移辉光入 outEmit（严守四阶 HDR，面积 <3% 才进高能）
                vec3 rimCol = mix(dipoleCol, irid, 0.32 + 0.28 * eqBand);
                shellEmit += rimCol * ((fresnel * 0.68 + tensionWave * eqBand * 0.42 + gridRim) * alpha);
                shellEmit += mix(dipoleCol, cWhite, 0.58) * (rimHard * 1.65 * alpha);
            } else if (camInside && hit.y > 0.15 && hit.y < rawSceneT) {
                // ★ cameraInside 泡内通透守卫：大幅压低内壁不透明与折射，保障 100% 清晰战斗视野！
                vec3 pBack = rd * hit.y;
                vec3 nBack = normalize(pBack - cRel);
                float ndvIn = stSaturate(dot(-nBack, -rd));
                float dipole = clamp(dot(nBack, fwd), -1.0, 1.0);
                float blueMask = smoothstep(-0.15, 0.72, dipole);
                float redMask  = 1.0 - smoothstep(-0.72, 0.15, dipole);

                // 仅在天顶高仰角与水平远端地平带显露极细腻的半透星盘弧与前蓝/后红边晕
                float horizonBand = exp(-pow(nBack.y * 3.8, 2.0));
                float zenithRing = smoothstep(0.84, 0.992, nBack.y) * smoothstep(0.92, 0.985, abs(cos(asin(clamp(nBack.y, -1.0, 1.0)) * 18.0)));
                float edgeRim = stSafePow(1.0 - ndvIn, 3.8) * 0.36;

                vec3 dipoleCol = mix(cViolet, cBlueShift, blueMask);
                dipoleCol = mix(dipoleCol, cRedShift, redMask * 0.84);
                vec3 irid = stThinFilmIridescence6Band(ndvIn, 410.0 + 70.0 * dipole, 1.35);

                // 极微弱内壁折射：准星中心视野（0.14~0.42）完全免扰动不遮挡，仅外围地平线带留轻微空间微颤
                float centerClear = smoothstep(0.14, 0.42, length(uv - vec2(0.5)));
                float inRefr = horizonBand * 0.0032 * centerClear * alpha;
                if (inRefr > 1.0e-4) {
                    vec4 projN = ViewProj * vec4(nBack, 0.0);
                    vec2 dirPx = projN.xy - (uv * 2.0 - 1.0) * projN.w;
                    float dirLen = length(dirPx);
                    vec2 sDir = (dirLen > 1.0e-4) ? (dirPx / dirLen) : vec2(0.0);
                    totalRefrOffset += sDir * inRefr;
                    minRefrEntryT = min(minRefrEntryT, hit.y);
                    refrDipoleAccum += dipole * inRefr;
                    refrWeightAccum += inRefr;
                }

                shellEmit += mix(dipoleCol, irid, 0.28) * ((horizonBand * 0.22 + edgeRim + zenithRing * 0.32) * alpha);
            }
        }

        // 粗判当前非天空像素是否落入地表星盘或球壁交线影响域
        if (rawDepth < 0.9999) {
            vec3 rawWp = stReconstructWorldRel(rawDepth, uv, InvProj, InvView);
            float d3 = length(rawWp - cRel);
            if (d3 <= activeR + 3.2) {
                anySurfaceNear = 1.0;
            }
        }
    }

    // ──────────────────────── 阶段 B：三重遮挡保护折射采样（防前景方块/手臂鬼影 + 柯西色散） ────────────────────────
    vec3 worldCol = origCol;
    vec2 sampleUv = uv;
    float refDepth = rawDepth;
    float refSceneT = rawSceneT;
    if (dot(totalRefrOffset, totalRefrOffset) > 1.0e-9 && minRefrEntryT < 5.0e5) {
        float offsetLen = length(totalRefrOffset);
        float clampedLen = 0.068 * (offsetLen / (offsetLen + 0.068));
        vec2 safeDelta = totalRefrOffset * (clampedLen / max(offsetLen, 1.0e-6));
        float meanDipole = (refrWeightAccum > 1.0e-5) ? (refrDipoleAccum / refrWeightAccum) : 0.0;
        // 前缘蓝移色散偏紧、后缘红移色散略宽，体现物理多普勒差异
        float chroma = 0.22 + 0.10 * abs(meanDipole);
        vec2 uvG = stSafeRefractUvRelief(uv, safeDelta, minRefrEntryT, Sampler1, ReliefMetaTex, ReliefParams.xy, hasRelief, InvProj);
        vec2 uvR = stSafeRefractUvRelief(uv, safeDelta * (1.0 + chroma), minRefrEntryT, Sampler1, ReliefMetaTex, ReliefParams.xy, hasRelief, InvProj);
        vec2 uvB = stSafeRefractUvRelief(uv, safeDelta * (1.0 - chroma), minRefrEntryT, Sampler1, ReliefMetaTex, ReliefParams.xy, hasRelief, InvProj);
        worldCol = vec3(
            max(stSanitize(texture(Sampler0, uvR).rgb).r, 0.0),
            max(stSanitize(texture(Sampler0, uvG).rgb).g, 0.0),
            max(stSanitize(texture(Sampler0, uvB).rgb).b, 0.0)
        );
        sampleUv = uvG;
        refDepth = texture(Sampler1, sampleUv).r;
        refSceneT = stSceneDistance(refDepth, sampleUv, InvProj);
    }

    // 泡内极克制深空冷色调微调（绝不糊眼、不发灰，仅轻度拉升对比）
    if (insideDomFactor > 0.002) {
        float luma = stLuma(worldCol);
        vec3 metricTint = mix(vec3(luma), worldCol, 0.86) * vec3(0.92, 0.97, 1.04);
        worldCol = mix(worldCol, metricTint, insideDomFactor * 0.28);
    }
    if (shellBodyAlpha > 0.002) {
        worldCol = worldCol * (1.0 - shellBodyAlpha) + shellBodyTint * shellBodyAlpha;
    }

    vec3 emitAdd = shellEmit;

    // ──────────────────────── 阶段 C：3×3 体素轴吸附极夜星盘经纬网 × 球壁切地 3D 交线 × 目标坡度等势线 ────────────────────────
    if (refDepth < 0.9999 && anySurfaceNear > 0.5) {
        vec3 wp = stReconstructWorldRel(refDepth, sampleUv, InvProj, InvView);
        vec3 rawN = stReconstructNormal3x3(Sampler1, sampleUv, OutSize, InvProj, InvView);
        vec3 snapN = stSnapVoxelAxis(rawN);
        float absNdotV = max(abs(dot(snapN, -rd)), 0.16);
        float slopeFade = smoothstep(0.04, 0.22, absNdotV);
        float upSurface = smoothstep(0.35, 0.82, abs(snapN.y));
        float wallSurface = 1.0 - upSurface;
        float fragDist = length(wp);

        int wellCount = clamp(int(DomainMeta.y + 0.5), 0, ST_MAX_CURV_WELLS);

        for (int i = 0; i < ST_MAX_CURV_DOMAINS; i++) {
            if (i >= domCount) {
                break;
            }
            vec3 cRel = DomainPosRad[i].xyz;
            float R = max(DomainPosRad[i].w, 2.0);
            float expandProg = stSaturate(DomainTiming[i].x);
            float alpha = stSaturate(DomainTiming[i].y);
            float seed = DomainTiming[i].z;
            float activeR = R * expandProg;
            if (alpha <= 0.002 || activeR <= 0.2) {
                continue;
            }

            vec3 rel = wp - cRel;
            float dist3D = length(rel);
            if (dist3D > activeR + 2.6) {
                continue;
            }

            vec3 fwd = DomainForward[i].xyz;
            float fwdLen = length(fwd);
            fwd = (fwdLen > 1.0e-4) ? (fwd / fwdLen) : vec3(0.0, 0.0, 1.0);

            float fp = stAnalyticFootprint(fragDist, OutSize.y, 1.0, absNdotV);
            float insideMask = (1.0 - smoothstep(activeR - 0.55, activeR + 0.25, dist3D));

            // 1. 球面 × 真实世界 3D 物理交线（山丘、悬崖、树冠、建筑立面均被精准切出度规光刃！）
            float seamDist = abs(dist3D - activeR);
            float seamCore = exp(-(seamDist * seamDist) / max(0.0065, fp * fp * 1.9));
            float seamGlow = exp(-seamDist / max(0.32, fp * 4.5));
            vec3 relDir = (dist3D > 1.0e-4) ? (rel / dist3D) : vec3(0.0, 1.0, 0.0);
            float seamDipole = clamp(dot(relDir, fwd), -1.0, 1.0);
            vec3 seamCol = mix(cViolet, cBlueShift, smoothstep(-0.2, 0.7, seamDipole));
            seamCol = mix(seamCol, cRedShift, (1.0 - smoothstep(-0.7, 0.2, seamDipole)) * 0.85);
            vec3 seamIrid = stThinFilmIridescence6Band(absNdotV, 340.0 + 140.0 * seamDipole, 1.38);

            // 交线焦黑/极夜对比细边：白昼绿草与石砖上亦一眼清晰
            float seamDark = exp(-seamDist / max(0.55, fp * 5.0)) * 0.42 * alpha;
            worldCol *= (1.0 - seamDark);
            worldCol += mix(seamCol, seamIrid, 0.25) * (seamGlow * 0.36 * alpha);
            emitAdd += mix(seamCol, cWhite, 0.48) * (seamCore * 1.95 * alpha) + seamCol * (seamGlow * 0.42 * alpha);

            if (insideMask <= 0.002) {
                continue;
            }

            // 2. 3×3 体素轴吸附极夜星盘经纬网（平地 xz / 墙面三平面防拉伸）
            vec2 pSurf = stTriplanarVoxelUv(rel, snapN);
            float rXZ = length(rel.xz);
            float rNorm = rXZ / R;
            float ang = stSafeAtan(rel.z, rel.x);

            // 极夜深靛星盘底幕微染（第 0 阶，仅在星盘线上与外环轨上微微沉底）
            float bandFloor = smoothstep(0.08, 0.25, rNorm) * insideMask * upSurface;

            // (a) 12 宫天文星金主经线 + 36 细副经线（随角度像素脚印解析抗锯齿，零中心糊死）
            float spinSlow = StTime * 0.035 + seed * ST_TAU;
            float sector12 = abs(fract((ang + spinSlow) * (12.0 / ST_TAU) + 0.5) - 0.5) * (ST_TAU / 12.0);
            float mer12 = stAaStrokeFp(sector12 * max(rXZ, 0.4), 0.022, fp) * smoothstep(1.35, 3.2, rXZ);

            float sector36 = abs(fract((ang - spinSlow * 0.5) * (36.0 / ST_TAU) + 0.5) - 0.5) * (ST_TAU / 36.0);
            float mer36 = stAaStrokeFp(sector36 * max(rXZ, 0.4), 0.012, fp) * smoothstep(4.5, 9.0, rXZ) * 0.45;

            // (b) 同心度规等势圆环（间距 4.0m）+ 随引力波缓慢向心滑移的脉冲等势环
            float ringSpacing = max(3.0, R / 5.5);
            float ringMod = abs(fract(rXZ / ringSpacing + 0.5) - 0.5) * ringSpacing;
            float concentric = stAaStrokeFp(ringMod, 0.024, fp) * smoothstep(1.4, 2.8, rXZ);

            float waveR = fract(-StTime * 0.14 + rNorm * 2.0);
            float pulseRing = exp(-pow(abs(waveR - 0.5) * 16.0, 2.0)) * 0.42 * smoothstep(0.08, 0.20, rNorm);

            // (c) 领域外缘精密 72 细刻度 + 12 主刻度双轨游标（r ≈ 0.945 R & 0.985 R）
            float outerTrack = stDashedRingFp(rel.xz, R * 0.955, 0.038, 72.0, StTime * 0.05, fp);
            float outerSolid = stAaStrokeFp(abs(rXZ - R * 0.982), 0.028, fp);
            float innerGuide = stDashedRingFp(rel.xz, R * 0.52, 0.022, 36.0, -StTime * 0.04, fp) * 0.65;

            // (d) 缓慢旋转的雷达度规扫描扇面（极克制，赋予实时监测感）
            float radarAng = fract((ang - StTime * 0.52) / ST_TAU);
            float radarSweep = smoothstep(0.84, 1.0, radarAng) * exp(-(1.0 - radarAng) * 9.0) * 0.34;
            float radarEdge = stAaStrokeFp(abs(fract((ang - StTime * 0.52) / ST_TAU + 0.5) - 0.5) * ST_TAU * max(rXZ, 0.5), 0.026, fp) * 0.62;

            // (e) 墙壁/悬崖立面上的垂直高程标尺（三平面自动接管，让立面同样充满科幻精密感）
            float wallGrad = 0.0;
            if (wallSurface > 0.05) {
                float yMod = abs(fract(rel.y * 0.5 + 0.5) - 0.5) * 2.0;
                float yLine = stAaStrokeFp(yMod, 0.018, fp);
                float hGrid = stAaStrokeFp(abs(fract(pSurf.x * 0.25 + 0.5) - 0.5) * 4.0, 0.015, fp) * 0.5;
                wallGrad = max(yLine, hGrid) * wallSurface * 0.42;
            }

            // (f) 面向玩家正立的外环双行七段精密读数（上行：领域半径 R，下行：当前锁敌数）
            float readoutMask = 0.0;
            if (upSurface > 0.35 && rNorm > 0.68 && rNorm < 1.04) {
                float tgtNum = clamp(DomainForward[i].w, 0.0, 99.99);
                readoutMask = evalDomainReadout(rel.xz, fwd.xz, R, R, tgtNum, fp) * upSurface;
            }

            // 3. 被俘获目标脚下的二维向心引力坡度加密等势网格（与 Step 6.2 3D 顶点漏斗双层共振）
            vec3 wellGridCol = vec3(0.0);
            vec3 wellGridEmit = vec3(0.0);
            for (int w = 0; w < ST_MAX_CURV_WELLS; w++) {
                if (w >= wellCount) {
                    break;
                }
                int ownerIdx = int(WellState[w].w + 0.5);
                if (ownerIdx != i) {
                    continue;
                }
                float wAlpha = stSaturate(WellState[w].z);
                float wR = max(WellPosRad[w].w, 0.85);
                if (wAlpha <= 0.002) {
                    continue;
                }
                vec3 dW = wp - WellPosRad[w].xyz;
                float rH = length(dW.xz);
                if (rH > wR * 2.25 || abs(dW.y) > wR * 2.2 + 2.0) {
                    continue;
                }
                float strain = stSaturate(WellState[w].x);
                float subP = stSaturate(WellState[w].y);
                float yFade = 1.0 - smoothstep(wR * 1.1, wR * 2.1 + 1.5, abs(dW.y));
                float rW = rH / wR;
                float wEnv = (1.0 - smoothstep(1.35, 2.20, rW)) * yFade * wAlpha;

                // 爱因斯坦势阱坐标压缩：越靠近目标中心等势环越密集（u = r + k * ln(1 + r) 反向映射）
                float gravWarp = rW * (1.0 + (1.15 + 1.65 * strain) / (rW + 0.38));
                float isoRing = stAaStrokeFp(abs(fract(gravWarp * 1.65 - StTime * (0.28 + 0.45 * strain)) - 0.5) / 1.65, 0.022 / max(wR, 1.0), fp / max(wR, 1.0));
                float wAng = stSafeAtan(dW.z, dW.x);
                float spoke8 = stAaStrokeFp(abs(fract((wAng + StTime * 0.25) * (8.0 / ST_TAU) + 0.5) - 0.5) * (ST_TAU / 8.0) * max(rH, 0.2), 0.018, fp);
                float stressArc = stDashedRingFp(dW.xz, wR * (1.12 - 0.24 * strain), 0.032, 24.0, -StTime * (0.6 + 1.4 * strain), fp);
                float subPulse = exp(-pow((rW - mix(1.45, 0.22, subP)) / 0.12, 2.0)) * 0.65;

                // 应力演进色温：1 层切伦科夫青 → 2~3 层伽马电紫 → 满层临坍缩白热星金
                vec3 wTint = mix(cBlueShift, cViolet, smoothstep(0.15, 0.72, strain));
                wTint = mix(wTint, mix(cGold, cWhite, 0.55), smoothstep(0.70, 1.0, strain));

                float pattern = max(max(isoRing * 0.85, spoke8 * 0.55), max(stressArc * 1.15, subPulse));
                wellGridCol += wTint * (pattern * 0.48 * wEnv);
                wellGridEmit += mix(wTint, cWhite, 0.32 * strain) * (pattern * (0.45 + 0.95 * strain) * wEnv);
            }

            float gridAlpha = insideMask * alpha * slopeFade;
            // 汇总星盘主色（严守四阶 HDR：大面积经纬网锁定第 1 阶，仅外轨/主经线/七段读数/满应力井入第 2 阶泛光）
            vec3 astroBase = cCyan * (concentric * 0.42 + innerGuide * 0.36 + mer36 * 0.30 + radarSweep * 0.48 + pulseRing * 0.36 + wallGrad)
                           + cGold * (mer12 * 0.58 + outerTrack * 0.62)
                           + mix(cCyan, cWhite, 0.45) * (outerSolid * 0.70 + radarEdge * 0.50 + readoutMask * 0.95);

            // 极夜微沉底：让细星盘线与七段读数在正午明亮草地上依然根根清晰
            float lineMask = stSaturate(max(max(concentric, mer12), max(outerTrack, max(outerSolid, readoutMask))));
            worldCol = mix(worldCol, worldCol * 0.55 + cAbyss * 0.16, lineMask * 0.45 * gridAlpha * upSurface);
            worldCol += astroBase * (0.52 * gridAlpha * mix(0.45, 1.0, upSurface)) + wellGridCol * gridAlpha;

            vec3 astroEmit = cCyan * (concentric * 0.24 + outerSolid * 0.55 + radarEdge * 0.42 + pulseRing * 0.28 + wallGrad * 0.35)
                           + cGold * (mer12 * 0.32 + outerTrack * 0.52)
                           + mix(cCyan, cWhite, 0.55) * (readoutMask * 1.25);
            emitAdd += astroEmit * (gridAlpha * mix(0.42, 1.0, upSurface)) + wellGridEmit * gridAlpha;
        }
    }

    // 软膝盖保护：杜绝极端多领域/多井重叠烧穿 AgX
    emitAdd = max(stSanitize(emitAdd), vec3(0.0));
    emitAdd = emitAdd / (vec3(1.0) + emitAdd * 0.12);

    outColor = vec4(max(stSanitize(worldCol), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(prevEmit + emitAdd), vec3(0.0)), 1.0);
}
