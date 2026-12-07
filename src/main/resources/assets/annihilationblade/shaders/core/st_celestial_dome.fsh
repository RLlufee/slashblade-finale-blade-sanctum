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
#moj_import <annihilationblade:st_optics_cosmic.glsl>
#moj_import <annihilationblade:st_astro.glsl>
#moj_import <annihilationblade:st_hud.glsl>

// =================================================================================================
// 星穹引擎 Stage 2e SKY 立体体积星海穹顶与天顶苍穹裂口（Step 5.1 底座 + Step 7.1 全天 360° 电影级升维）
//   - 严格执行于 Stage 2b WARP 之后、Stage 3 HEAVY_MRT（黑洞）之前，不占黑洞 MRT 槽位，
//     并使后续史瓦西黑洞 Tier 3 逃逸天空借景可直接把这片立体紫蓝星海穹顶卷入爱因斯坦环！
//   - Mode A（SE 3 伽马霆爆）：最多 2 座并发「有机苍穹撕裂口」；
//   - Mode B（Step 7.1 SA 真空衰变）：全天 360° 径向夺夜相变波前 × 双对数天穹旋臂引导 64³ 体积星云
//     × 单 Pass 暗尘埃吸光银河 × 3 座远景对数螺旋星系 × 7 颗高空 8 芒导航主星与星座连线
//     × 周期性弧形流星 × 星穹暮光大气 × A7 现实重绘波预埋（+ 云洞降级时解析旋涡云兜底）；
//   - Attachment 0 (outColor): 改写后的天空线性 HDR 色彩（严格仅作用于 depth >= 0.9999，地形 0 穿墙）；
//   - Attachment 1 (outEmit) : 夺夜/裂口电离锋线、七星导航星核与 <3% 极亮主星核直入 6 级 Bloom & 星芒。
// =================================================================================================
#define ST_MAX_SKY_RIFTS 2
#define ST_STAR_ANCHORS 7

uniform sampler2D Sampler0;      // 线性 HDR 当前场景
uniform sampler2D Sampler1;      // R32F 纯净不透明场景深度
uniform sampler2D Sampler2;      // 256×1 普朗克×CIE 黑体 LUT
uniform sampler2D Sampler3;      // 64×64 Void-and-Cluster 蓝噪声
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 体积 Curl 噪声（R云密/G锐丝/B大尺度/A旋度）
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 上一阶段自发光累积

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 FrameMeta;      // x=frameIdx
uniform vec4 DomeMeta;       // x=riftCount(0..2), y=stepBudget(6..16), z=fullDomeStrength(0..1), w=bladePhase(0..1)
uniform vec4 FullDomeCenter; // xyz=全天穹顶中心相对相机, w=水平作用半径
uniform vec4 FullDomeState;  // x=openProgress(0..1), y=energySurge(0..1), z=seed01, w=nightBlend(0..1)
uniform vec4 FullDomeRedraw; // x=redrawRadius(m), y=redrawFeather(m), z=starReveal(0..1), w=analyticalCloudFallback(>0.5)

// Java 端通过 GL20.glUniform4fv 批量上传（绕过 ShaderInstance JSON 数组限制）
uniform vec4 RiftCenterRad[ST_MAX_SKY_RIFTS]; // xyz=裂口天穹中心相对相机, w=目标裂口半径(m)
uniform vec4 RiftState[ST_MAX_SKY_RIFTS];     // x=openProgress(0..1), y=energySurge(0..1), z=alpha(0..1), w=seed01
uniform vec4 RiftAux[ST_MAX_SKY_RIFTS];       // x=壳底高差(m), y=壳顶高差(m), z=闭合余韵因子(0..1), w=预留
uniform vec4 StarAnchorDirs[ST_STAR_ANCHORS]; // xyz=七星天穹单位方向, w=ignite(0..1)

in vec2 texCoord;

// 评估 7 颗天穹星座导航主星（8 芒韦伯光学衍射星芒）与纤细天文星金/冰青星座连线
void evalSevenStarConstellation(
    vec3 rd,
    float starReveal,
    float surge,
    float phase,
    float angFoot,
    out vec3 outCol,
    out vec3 outEmit
) {
    outCol = vec3(0.0);
    outEmit = vec3(0.0);
    if (starReveal <= 0.004) {
        return;
    }

    vec3 cCyan  = stPhaseNebulaCyan(phase);
    vec3 cGold  = stPhaseAstroGold(phase);
    vec3 cWhite = stPhaseStarWhite(phase);
    vec3 cRose  = stPhaseNebulaRose(phase);

    // 1. 七颗特大号 8 芒导航主星（切空间解析 stGlint，任意视场零拉伸）
    for (int i = 0; i < ST_STAR_ANCHORS; i++) {
        vec4 sd = StarAnchorDirs[i];
        float ignite = sd.w * starReveal;
        if (ignite <= 0.004 || dot(sd.xyz, sd.xyz) < 0.1) {
            continue;
        }
        vec3 sDir = normalize(sd.xyz);
        float align = dot(rd, sDir);
        if (align < 0.94) {
            continue;
        }
        vec3 tanU;
        vec3 tanV;
        stSafeOrthoBasis(sDir, tanU, tanV);
        vec3 delta = rd - sDir * align;
        vec2 local = vec2(dot(delta, tanU), dot(delta, tanV));
        // 自转微呼吸 + 角足迹抗闪烁下限
        float spin = StTime * (0.14 + float(i) * 0.025) + float(i) * 0.62;
        vec2 rotLocal = stRot2(spin) * local;
        float pulse = 0.86 + 0.14 * sin(StTime * (2.6 + float(i) * 0.45) + float(i) * 1.9);
        float starRad = max(0.028 * (0.72 + 0.36 * ignite + 0.18 * surge), angFoot * 2.8);
        float g = stGlint(rotLocal, starRad);
        float halo = exp(-length(local) * 28.0) * 0.42;

        vec3 tint = (i % 3 == 0) ? mix(cCyan, cWhite, 0.55) : ((i % 3 == 1) ? mix(cGold, cWhite, 0.45) : mix(cRose, cWhite, 0.48));
        float gain = ignite * pulse * (1.15 + 0.85 * surge);
        outCol += tint * (g * 0.95 + halo) * gain;
        // 星核尖峰直入 SceneEmit（第 3 阶，精准触发变形星芒与柔晕）
        outEmit += mix(tint, cWhite, 0.52) * (max(g - 0.18, 0.0) * 1.45 + halo * 0.35) * gain;
    }

    // 2. 天穹七星星座大圆连线（环形 0->1->2->3->4->5->6->0 + 2 条星图内弦 0->3, 2->5）
    if (starReveal > 0.12) {
        float linePx = max(0.0014, angFoot * 1.35);
        float lineAcc = 0.0;
        for (int e = 0; e < 9; e++) {
            int i0 = (e < 7) ? e : ((e == 7) ? 0 : 2);
            int i1 = (e < 7) ? ((e + 1) % 7) : ((e == 7) ? 3 : 5);
            vec4 a = StarAnchorDirs[i0];
            vec4 b = StarAnchorDirs[i1];
            float edgeGate = min(a.w, b.w) * starReveal;
            if (edgeGate <= 0.01 || dot(a.xyz, a.xyz) < 0.1 || dot(b.xyz, b.xyz) < 0.1) {
                continue;
            }
            vec3 da = normalize(a.xyz);
            vec3 db = normalize(b.xyz);
            vec3 ab = db - da;
            float ab2 = max(dot(ab, ab), 1.0e-5);
            float tProj = clamp(dot(rd - da, ab) / ab2, 0.0, 1.0);
            vec3 closest = normalize(da + ab * tProj);
            float angDist = length(rd - closest);
            float stroke = (1.0 - smoothstep(linePx * 0.55, linePx * 2.1, angDist));
            // 沿星图连线流动的纤细星光脉冲
            float flow = 0.52 + 0.48 * sin(tProj * 14.0 - StTime * 2.4 + float(e) * 1.3);
            float endFade = smoothstep(0.04, 0.18, tProj) * (1.0 - smoothstep(0.82, 0.96, tProj));
            float chordWeight = (e < 7) ? 0.58 : 0.34;
            lineAcc += stroke * flow * endFade * edgeGate * chordWeight;
        }
        vec3 lineCol = mix(cGold, cCyan, 0.58);
        outCol += lineCol * lineAcc * 0.55;
        outEmit += lineCol * lineAcc * 0.42;
    }
}

// 周期性天穹弧形电离流星（2 条慢节奏优雅流光，为 360° 苍穹增添鲜活呼吸感）
vec3 evalSkyMeteors(vec3 rd, float seed, float phase, float angFoot) {
    if (rd.y < 0.06) {
        return vec3(0.0);
    }
    vec3 sum = vec3(0.0);
    for (int m = 0; m < 2; m++) {
        float fm = float(m);
        float period = 5.4 + fm * 2.9;
        float cycle = floor((StTime + seed * 17.0 + fm * 3.1) / period);
        float localT = fract((StTime + seed * 17.0 + fm * 3.1) / period);
        if (localT > 0.28) {
            continue;
        }
        float prog = localT / 0.28;
        float az0 = stHash11(cycle * 13.7 + fm * 7.3 + seed * 5.1) * ST_TAU;
        float el0 = mix(0.32, 0.82, stHash11(cycle * 29.1 + fm * 3.7));
        float az1 = az0 + mix(0.45, 0.85, stHash11(cycle * 41.3 + fm * 11.1)) * (m == 0 ? 1.0 : -1.0);
        float el1 = max(0.14, el0 - mix(0.18, 0.36, stHash11(cycle * 53.7 + fm * 5.9)));

        vec3 pStart = vec3(cos(az0) * cos(el0), sin(el0), sin(az0) * cos(el0));
        vec3 pEnd   = vec3(cos(az1) * cos(el1), sin(el1), sin(az1) * cos(el1));
        vec3 headDir = normalize(mix(pStart, pEnd, prog));
        vec3 tailDir = normalize(mix(pStart, pEnd, max(0.0, prog - 0.22)));
        vec3 seg = headDir - tailDir;
        float seg2 = max(dot(seg, seg), 1.0e-5);
        float u = clamp(dot(rd - tailDir, seg) / seg2, 0.0, 1.0);
        vec3 closest = normalize(tailDir + seg * u);
        float d = length(rd - closest);
        float w = max(0.0018 * (0.25 + 0.75 * u), angFoot * 1.45);
        float core = exp(-(d * d) / max(w * w * 0.45, 1.0e-7));
        float env = sin(prog * ST_PI) * (u * u);
        vec3 col = mix(stPhaseNebulaCyan(phase), stPhaseStarWhite(phase), u);
        sum += col * (core * env * 2.1);
    }
    return sum;
}

// 8~16 步虚拟厚球壳 3D 体积星海步进（严守四阶线性 HDR 动态范围纪律：云体锁 0.12~0.60 保饱和，仅 <3% 星核/亮丝入高能）
void evalVolumetricStarSeaDome(
    vec3 rd,
    vec3 anchorRel,
    float shellBotY,
    float shellTopY,
    int steps,
    float jitter,
    float phase,
    float swirlAmt,
    float surge,
    float angFoot,
    float seed,
    bool isFullDome,
    out vec3 outSkyCol,
    out vec3 outSkyEmit
) {
    float safeY = max(rd.y, 0.08);
    float hBot = max(shellBotY, 18.0);
    float hTop = max(shellTopY, hBot + 36.0);
    float invSin = clamp(1.0 / safeY, 1.0, 5.2);
    float t0 = hBot * invSin;
    float t1 = hTop * invSin;
    float dt = (t1 - t0) / float(steps);

    vec3 cAbyss  = stPhaseAbyss(phase);
    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cRose   = stPhaseNebulaRose(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);

    vec3 accumNebula = vec3(0.0);
    vec3 accumCoreEmit = vec3(0.0);
    float transmittance = 1.0;

    // 锚定至天顶核心方向的背光光源方向，令星云团块与暗尘带边缘呈现饱满立体背光银边
    vec3 coreLightDir = normalize(vec3(0.24, 0.88, -0.41));

    for (int i = 0; i < 16; i++) {
        if (i >= steps || transmittance < 0.04) {
            break;
        }
        float frac = (float(i) + jitter) / float(steps);
        float t = t0 + (t1 - t0) * frac;
        vec3 pRel = rd * t - vec3(anchorRel.x, 0.0, anchorRel.z);

        // 缓慢向心旋流 + 全天模式双对数天穹旋臂引导场（宏大星穹构图，彻底告别均匀平铺噪点）
        float rHoriz = length(pRel.xz);
        float twist = swirlAmt * (0.34 / (1.0 + rHoriz * 0.015)) + StTime * 0.016;
        vec2 pSwirl = stRot2(twist) * pRel.xz;

        float spiralGuide = 1.0;
        if (isFullDome) {
            float az = stSafeAtan(pSwirl.y, pSwirl.x);
            float logArm = sin(az * 2.0 - log(max(rHoriz * 0.045, 0.25)) * 2.45 - StTime * 0.09 + seed * ST_TAU);
            float crossArm = cos(az * 3.0 + log(max(rHoriz * 0.03, 0.20)) * 1.65 + StTime * 0.05);
            spiralGuide = 0.62 + 0.38 * smoothstep(-0.45, 0.85, logArm * 0.72 + crossArm * 0.28);
        }

        // 映射到 64³ 周期 3D 纹理空间（无接缝平铺）
        float horizScale = isFullDome ? 0.0062 : 0.0085;
        vec3 uvw1 = vec3(pSwirl.x * horizScale, (pRel.y - hBot) * 0.0102, pSwirl.y * horizScale)
            + vec3(seed * 0.37, -StTime * 0.0042, StTime * 0.0058 + seed * 0.19);
        vec4 n1 = texture(Noise3D, uvw1);

        // 利用真 3D Curl 旋度分量做二次域扭曲，雕出精致星云脊线与蓬松云团
        vec3 warp = (n1.rgb - 0.5) * 0.15 + vec3(n1.a - 0.5) * 0.095;
        vec4 n2 = texture(Noise3D, uvw1 * 2.15 + warp + vec3(0.23, -StTime * 0.007, -0.31));

        float hEnv = sin(frac * ST_PI);
        hEnv = hEnv * hEnv;

        float cloudShape = (n1.r * 0.54 + n2.r * 0.30 + n2.g * 0.16) * spiralGuide;
        float density = smoothstep(0.28, 0.78, cloudShape) * hEnv;
        // 锐利电离星丝（韦伯星云级高能氢氧冲击脊线）
        float filament = stSafePow(1.0 - abs(n2.g * 2.0 - 1.0), 4.4) * smoothstep(0.22, 0.72, n1.b * spiralGuide) * hEnv;
        // 暗分子尘埃裂谷（高吸收、低自发光，造出深邃立体阴影与反差）
        float darkDust = smoothstep(0.45, 0.82, n1.b * 0.58 + n2.a * 0.42) * hEnv;

        // 1-tap 内光源方向自阴影近似 + Beer-Powder 银边散射，赋予云团饱满 3D 立体感
        vec3 shadowUvw = uvw1 + coreLightDir * 0.055;
        float shadowDens = texture(Noise3D, shadowUvw).r;
        float selfLit = exp(-shadowDens * 1.48);
        float powder = 1.0 - exp(-density * 2.85);
        float silverRim = selfLit * powder * (0.45 + 0.55 * (1.0 - frac));

        // 第 1 阶深空星穹色域调色（纯正皇家蓝 × 切伦科夫冰青 × 极光深靛 × 克制星金脊锋，彻底告别粉紫偏色）
        float hueMix = stSaturate(n1.b * 0.68 + (1.0 - frac) * 0.32);
        vec3 nebTint = mix(cCyan, cViolet, smoothstep(0.20, 0.78, hueMix));
        nebTint = mix(nebTint, cRose, smoothstep(0.56, 0.90, n2.a) * (0.34 + 0.18 * phase));
        nebTint = mix(nebTint, cGold, smoothstep(0.80, 0.97, filament) * (0.14 + 0.12 * surge));

        vec3 stepEmit = nebTint * (density * (0.30 + 0.65 * silverRim) + filament * (0.55 + 0.50 * surge));
        vec3 hotSpike = mix(cCyan, cWhite, 0.55) * (filament * filament * (0.26 + 0.72 * surge));

        float sigmaA = (density * 0.56 + darkDust * 1.88) * (dt * 0.021);
        float stepAlpha = 1.0 - exp(-sigmaA);

        accumNebula += transmittance * stepEmit * (0.22 + 0.78 * stepAlpha) * (1.0 - darkDust * 0.62);
        accumCoreEmit += transmittance * hotSpike * (0.30 + 0.70 * stepAlpha);
        transmittance *= (1.0 - stepAlpha);
    }

    // 穿透体积星云后的深邃宇宙背景：高对比暗尘埃裂谷银河 + 普朗克黑体远景密星场 + 4/8 芒呼吸导航主星
    float galDustT = 1.0;
    vec3 milkyWay = stMilkyWayTex(rd, StTime, Noise3D, galDustT);
    milkyWay = mix(milkyWay, milkyWay * vec3(0.86, 1.04, 1.18), phase * 0.45);
    // 低仰角地平线平滑收敛体积云层防止拉伸，保留纯粹极夜星渊
    float volHorizonFade = smoothstep(-0.04, 0.14, rd.y);
    accumNebula *= volHorizonFade;
    accumCoreEmit *= volHorizonFade;
    milkyWay *= smoothstep(-0.18, 0.08, rd.y);

    vec3 farStars = stStarfieldLut(rd, StTime, angFoot, Sampler2) * (0.28 + 0.72 * galDustT);
    vec3 heroStars = stWeaponHeroStars3D(rd, vec3(0.0), StTime, angFoot * 1.12, phase, Sampler2, 1.0) * (isFullDome ? 0.72 : 0.58);

    // 3 座不同方位与色温的远景对数螺旋星系（蓝白银青深空构图，抬头即可见宏伟宇宙深空层次）
    vec3 galaxies = stSpiralGalaxy(
        rd,
        normalize(vec3(0.28, 0.88, -0.36)),
        vec3(0.0, 0.0, 1.0),
        0.145, 3.8,
        mix(vec3(0.98, 0.90, 0.74), cWhite, 0.42),
        mix(cCyan, cViolet, 0.42)
    ) * 0.46;
    if (isFullDome) {
        galaxies += stSpiralGalaxy(
            rd,
            normalize(vec3(-0.62, 0.56, 0.54)),
            vec3(0.3, 1.0, 0.2),
            0.12, 4.4,
            mix(cCyan, cWhite, 0.52),
            mix(cViolet, cRose, 0.46)
        ) * 0.42;
        galaxies += stSpiralGalaxy(
            rd,
            normalize(vec3(0.54, 0.42, 0.72)),
            vec3(-0.5, 0.8, 0.2),
            0.095, 3.2,
            mix(cGold, cWhite, 0.58),
            mix(cCyan, cViolet, 0.35)
        ) * 0.36;
    }

    vec3 meteors = isFullDome ? evalSkyMeteors(rd, seed, phase, angFoot) : vec3(0.0);

    // 四阶线性 HDR 能量校准：星云主体锁 [0.08, 0.64] 保饱和，仅极亮主星核/流星/高能丝锋进 SceneEmit
    vec3 nebulaBody = stSoftKneeClamp(accumNebula * 0.94 + milkyWay * transmittance * 0.92 + galaxies * transmittance, 0.92);
    vec3 starLight = farStars * (0.38 + 0.62 * transmittance) + heroStars * (0.55 + 0.45 * transmittance) + meteors * (0.65 + 0.35 * transmittance);

    outSkyCol = cAbyss + nebulaBody + starLight * 0.72;
    vec3 brightStarEmit = max(starLight - vec3(0.68), vec3(0.0)) * 0.96;
    outSkyEmit = accumCoreEmit * 0.65 + brightStarEmit;
}

// 评估单座有机苍穹撕裂裂口的掩码与电离裂纹（Mode A · SE 3 伽马霆爆）
void evalOrganicSkyRift(
    vec3 rd,
    vec3 centerRel,
    float targetRad,
    float openProg,
    float surge,
    float alpha,
    float seed,
    float phase,
    out float outWindowMask,
    out float outDarkenHalo,
    out vec3 outCrackCol,
    out vec3 outCrackEmit
) {
    outWindowMask = 0.0;
    outDarkenHalo = 0.0;
    outCrackCol = vec3(0.0);
    outCrackEmit = vec3(0.0);

    if (alpha <= 0.002 || openProg <= 0.002 || targetRad <= 1.0) {
        return;
    }

    float planeH = centerRel.y;
    if (planeH <= 2.0 || rd.y <= 0.035) {
        return;
    }
    float tPlane = planeH / rd.y;
    if (tPlane <= 0.5 || tPlane > 950.0) {
        return;
    }
    vec2 q = rd.xz * tPlane - centerRel.xz;
    float r = length(q);
    float maxReach = targetRad * 2.55;
    if (r > maxReach) {
        return;
    }

    float horizonGuard = smoothstep(0.035, 0.16, rd.y);
    float ang = stSafeAtan(q.y, q.x) + seed * ST_TAU;
    vec2 dir2 = vec2(cos(ang), sin(ang));

    float lobes = 1.0
        + 0.16 * sin(ang * 3.0 + seed * 11.3 + StTime * 0.16)
        + 0.11 * cos(ang * 5.0 - seed * 7.7 - StTime * 0.22)
        + 0.07 * sin(ang * 8.0 + seed * 19.1);
    float jagMid = (stNoise2(dir2 * 2.6 + vec2(seed * 9.3, StTime * 0.06)) - 0.5) * 0.24;
    float jagFine = (stNoise2(dir2 * 8.4 - vec2(StTime * 0.11, seed * 14.7)) - 0.5) * 0.12;
    float organicScale = clamp(lobes + jagMid + jagFine, 0.64, 1.38);

    float openEase = 1.0 - pow(1.0 - stSaturate(openProg), 2.4);
    float activeRad = max(1.8, targetRad * mix(0.14, 1.0, openEase));
    float effR = r / max(activeRad * organicScale, 0.5);

    float win = (1.0 - smoothstep(0.84, 1.03, effR)) * alpha * horizonGuard;
    float halo = (1.0 - smoothstep(0.75, 2.15, effR)) * smoothstep(0.65, 1.08, effR) * alpha * horizonGuard;
    outDarkenHalo = halo * (0.58 + 0.26 * surge);

    float lipDist = abs(effR - 0.96);
    float innerDarkLip = exp(-pow((effR - 0.88) / 0.065, 2.0)) * 0.55;
    float lipSharp = exp(-lipDist / 0.036);
    float lipHalo = exp(-lipDist / 0.15);

    float rimStream = 0.55 + 0.45 * stNoise2(vec2(ang * 4.5 + StTime * 0.85, effR * 7.0 - StTime * 1.3));
    float crackReach = activeRad * mix(1.35, 2.25, openEase);
    float skyCrack = stOrganicSkyCrack(q, crackReach, StTime + seed * 17.0);
    float crackEnv = smoothstep(0.55, 0.96, effR) * (1.0 - smoothstep(1.45, 2.30, effR)) * alpha * horizonGuard;
    float crackEnergy = skyCrack * crackEnv * (0.85 + 0.80 * surge);

    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);
    vec3 irid    = stThinFilmIridescence6Band(stSaturate(1.0 - lipDist * 3.5), 420.0 + sin(ang * 3.0 + StTime) * 60.0, 1.48);

    vec3 lipColor = mix(cViolet, cCyan, 0.62) * (lipHalo * 0.65 * rimStream)
        + mix(cCyan, irid, 0.34) * (lipSharp * (0.95 + 0.75 * surge) * rimStream)
        + mix(cGold, cWhite, 0.45 + 0.45 * surge) * (stSafePow(lipSharp, 2.4) * (0.70 + 1.10 * surge));

    vec3 crackColor = mix(cViolet, cCyan, stSaturate(skyCrack * 0.75)) * (crackEnergy * 0.82)
        + mix(cGold, cWhite, 0.55 + 0.35 * surge) * (stSafePow(min(crackEnergy, 2.2), 1.8) * 0.58);

    vec3 totalEdge = (lipColor * alpha * horizonGuard + crackColor);
    outWindowMask = win;
    outCrackCol = totalEdge * 0.85 - vec3(innerDarkLip * 0.02 * alpha * horizonGuard);
    outCrackEmit = stSoftKneeClamp(totalEdge * (0.95 + 0.55 * surge), 0.20);
}

void main() {
    vec2 uv = texCoord;
    // 一致控制流顶部先求取视线与像素角足迹，彻底避免动态分支导数 UB
    vec3 rd = stViewRay(uv, InvProj, InvView);
    float angFoot = max(length(dFdx(rd)), length(dFdy(rd)));
    vec3 origCol = max(stSanitize(texture(Sampler0, uv).rgb), vec3(0.0));
    vec3 prevEmit = max(stSanitize(texture(PrevSceneEmit, uv).rgb), vec3(0.0));

    int riftCount = clamp(int(DomeMeta.x + 0.5), 0, ST_MAX_SKY_RIFTS);
    float fullStr = stSaturate(DomeMeta.z);
    if (riftCount <= 0 && fullStr <= 0.002) {
        outColor = vec4(origCol, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    // 严格仅对真实天空像素（depth >= 0.9999）生效，前景山脉/树木/建筑/实体 100% 零穿透！
    // Step 7.5 修复高空俯视地平线黄昏渗色：全天夺夜模式下（fullStr > 0.002）不再在 rd.y <= -0.04 早退，完整接管地平线以下远景天空像素
    float depth = texture(Sampler1, uv).r;
    if (depth < 0.9999 || (fullStr <= 0.002 && rd.y <= -0.04)) {
        outColor = vec4(origCol, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    int steps = clamp(int(DomeMeta.y + 0.5), 6, 16);
    float phase = stSaturate(DomeMeta.w);
    float jitter = stBlueNoise(Sampler3, gl_FragCoord.xy, FrameMeta.x).r;

    // 1. 聚合全部局部苍穹撕裂口（Mode A · SE 3 伽马霆爆，最多 2 座并发）
    float riftWinMask = 0.0;
    float darkenHalo = 0.0;
    vec3 crackColSum = vec3(0.0);
    vec3 crackEmitSum = vec3(0.0);
    vec3 domAnchor = FullDomeCenter.xyz;
    float domBotY = 28.0;
    float domTopY = 124.0;
    float domSurge = FullDomeState.y;
    float domSeed = FullDomeState.z;
    float bestWin = 0.0;

    for (int i = 0; i < ST_MAX_SKY_RIFTS; i++) {
        if (i >= riftCount) {
            break;
        }
        float wMask;
        float dHalo;
        vec3 cCol;
        vec3 cEmit;
        evalOrganicSkyRift(
            rd,
            RiftCenterRad[i].xyz,
            RiftCenterRad[i].w,
            RiftState[i].x,
            RiftState[i].y,
            RiftState[i].z,
            RiftState[i].w,
            phase,
            wMask, dHalo, cCol, cEmit
        );
        riftWinMask = max(riftWinMask, wMask);
        darkenHalo = max(darkenHalo, dHalo);
        crackColSum += max(cCol, vec3(0.0));
        crackEmitSum += max(cEmit, vec3(0.0));
        if (wMask > bestWin) {
            bestWin = wMask;
            domAnchor = RiftCenterRad[i].xyz;
            domBotY = max(18.0, RiftAux[i].x);
            domTopY = max(domBotY + 32.0, RiftAux[i].y);
            domSurge = max(domSurge, RiftState[i].y);
            domSeed = RiftState[i].w;
        }
    }

    // 2. 全天 360° 径向夺夜相变波前（Mode B · Step 7.1 SA 真空衰变）
    float fullMask = 0.0;
    vec3 waveLipCol = vec3(0.0);
    vec3 waveLipEmit = vec3(0.0);
    vec3 redrawRimCol = vec3(0.0);
    vec3 redrawRimEmit = vec3(0.0);

    if (fullStr > 0.002) {
        float openProg = stSaturate(FullDomeState.x);
        // Step 7.5：平滑延伸至地平线下方（rd.y = -0.38..0.02），高空飞行俯瞰远景彻底零原版橙黄日落渗边
        float horizonBlend = smoothstep(-0.38, -0.04, rd.y);
        // 以落点天顶正上方为奇点计算球面俯仰展开角，带 3 频有机撕裂扰动
        vec3 zenithRef = normalize(vec3(FullDomeCenter.x * 0.0035, 1.0, FullDomeCenter.z * 0.0035));
        float zenAngle = acos(clamp(dot(rd, zenithRef), -1.0, 1.0));
        float az = stSafeAtan(rd.z, rd.x) + FullDomeState.z * ST_TAU;
        float orgJitter = 0.055 * sin(az * 5.0 + StTime * 0.65)
            + 0.035 * cos(az * 9.0 - StTime * 0.95)
            + 0.028 * (stNoise2(vec2(cos(az), sin(az)) * 3.8 + StTime * 0.14) - 0.5);

        float openEase = 1.0 - pow(1.0 - openProg, 2.25);
        float frontAngle = mix(0.02, 2.02, openEase) + orgJitter * (1.0 - openEase * 0.65);
        float waveMask = 1.0 - smoothstep(frontAngle - 0.12, frontAngle + 0.04, zenAngle);
        fullMask = fullStr * horizonBlend * waveMask;

        // 夺夜相变波前正在横扫苍穹时：在波前锋线燃起电离冰青星白撕裂锋 + 分叉空间电灼裂纹
        float waveActive = smoothstep(0.005, 0.06, openProg) * (1.0 - smoothstep(0.86, 0.995, openProg));
        if (waveActive > 0.004) {
            float dFront = abs(zenAngle - frontAngle);
            float lipCore = exp(-dFront * 34.0);
            float lipHalo = exp(-dFront * 9.5);
            // 波前领先处先将晴空压暗成暴风深靛
            float preDark = exp(-max(zenAngle - frontAngle, 0.0) * 6.5) * smoothstep(frontAngle - 0.04, frontAngle + 0.04, zenAngle);
            darkenHalo = max(darkenHalo, preDark * waveActive * fullStr * 0.72);

            vec3 cCyan = stPhaseNebulaCyan(phase);
            vec3 cGold = stPhaseAstroGold(phase);
            vec3 cWhite = stPhaseStarWhite(phase);
            float crack = stOrganicSkyCrack(rd.xz * 78.0, 58.0, StTime * 1.1 + FullDomeState.z * 11.0);
            float crackBand = exp(-dFront * 12.0) * crack * smoothstep(-0.02, 0.15, rd.y);

            vec3 lip = mix(cCyan, cWhite, 0.38) * (lipHalo * 0.85 + lipCore * 1.45)
                + mix(cWhite, cGold, 0.22) * (lipCore * lipCore * 1.35 + crackBand * 1.25);
            waveLipCol = lip * (waveActive * fullStr * horizonBlend);
            waveLipEmit = stSoftKneeClamp(waveLipCol * 1.15, 0.25);
        }

        // Step 7.5 双模退场：FullDomeRedraw.x > 0 走径向清冷重绘波；< 0 走 L2 拂晓式地平线→天顶温柔退回原天色
        if (FullDomeRedraw.x > 0.001) {
            float skyRefR = max(FullDomeCenter.w * 0.62, 36.0);
            float redrawNorm = clamp(FullDomeRedraw.x / skyRefR, 0.0, 1.35);
            float redrawAng = redrawNorm * 1.85;
            float featherAng = clamp(FullDomeRedraw.y / skyRefR, 0.05, 0.28);
            float keepDome = smoothstep(redrawAng - featherAng, redrawAng + featherAng, zenAngle);
            float rimDist = abs(zenAngle - redrawAng);
            float rim = exp(-rimDist / max(featherAng * 0.28, 0.016)) * (1.0 - smoothstep(1.12, 1.35, redrawNorm));
            vec3 softRim = mix(stPhaseNebulaCyan(phase), stPhaseStarWhite(phase), 0.58) * (rim * fullStr * horizonBlend * 1.35);
            redrawRimCol = softRim;
            redrawRimEmit = stSoftKneeClamp(softRim * 0.85, 0.20);
            fullMask *= keepDome;
        } else if (FullDomeRedraw.x < -0.001) {
            float dawnReturn = clamp(-FullDomeRedraw.x, 0.0, 1.0);
            float dawnCutY = mix(-0.36, 1.08, dawnReturn);
            float dawnKeep = smoothstep(dawnCutY - 0.24, dawnCutY + 0.16, rd.y);
            float dawnEndFade = 1.0 - smoothstep(0.84, 1.0, dawnReturn);
            fullMask *= dawnKeep * dawnEndFade;
            float dawnVeil = exp(-abs(rd.y - dawnCutY) * 10.5) * smoothstep(0.02, 0.18, dawnReturn) * dawnEndFade;
            vec3 softDawn = mix(vec3(0.14, 0.54, 0.96), vec3(0.76, 0.94, 1.00), 0.45) * (dawnVeil * fullStr * 0.34);
            redrawRimCol = softDawn;
            redrawRimEmit = stSoftKneeClamp(softDawn * 0.52, 0.12);
        }
    }

    float totalDomeMask = max(riftWinMask, fullMask);
    if (totalDomeMask <= 0.002 && darkenHalo <= 0.002
        && dot(crackColSum + waveLipCol + redrawRimCol, vec3(1.0)) <= 1.0e-5) {
        outColor = vec4(origCol, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    // 3. 仅在命中全天穹顶或局部裂口的天空像素上执行 6~16 步 3D 体积星海步进
    vec3 domeCol = vec3(0.0);
    vec3 domeEmit = vec3(0.0);
    bool isFullPrimary = (fullMask >= riftWinMask && fullMask > 0.002);
    if (totalDomeMask > 0.002) {
        float swirlAmt = isFullPrimary ? (0.48 + 0.35 * domSurge) : (0.95 + 0.65 * domSurge);
        evalVolumetricStarSeaDome(
            rd,
            domAnchor,
            domBotY,
            domTopY,
            steps,
            jitter,
            phase,
            swirlAmt,
            domSurge,
            angFoot,
            domSeed,
            isFullPrimary,
            domeCol,
            domeEmit
        );
        if (fullMask > 0.002) {
            // 全天 360° 模式下叠加地平线星穹暮光大气 + 低空极夜暗蓝底（防俯瞰橙黄渗色）+ 7 颗高空星座导航主星与连线
            bool deepVoidEnv = (FullDomeRedraw.w < -0.5);
            float twilightScale = deepVoidEnv ? 0.22 : (0.64 + 0.22 * FullDomeState.w);
            vec3 twilight = stCosmicAtmosphereTwilight(vec3(rd.x, max(rd.y, 0.0), rd.z), vec3(0.0, 1.0, 0.0)) * twilightScale;
            float subHorizMix = 1.0 - smoothstep(-0.08, 0.07, rd.y);
            vec3 subHorizAbyss = vec3(0.0020, 0.0052, 0.0195) + vec3(0.014, 0.052, 0.115) * exp(-abs(rd.y - 0.005) * 18.0);
            domeCol = mix(domeCol + twilight * fullMask, subHorizAbyss, subHorizMix * 0.90);
            domeEmit *= (1.0 - subHorizMix * 0.85);
            if (deepVoidEnv) {
                domeCol *= 1.12;
            }

            vec3 starCol;
            vec3 starEmit;
            evalSevenStarConstellation(rd, FullDomeRedraw.z, FullDomeState.y, phase, angFoot, starCol, starEmit);
            domeCol += starCol * fullMask;
            domeEmit += starEmit * fullMask;

            // 若体积云洞因驱动降级不可用，回退至零步进解析旋涡云洞保障奇观完整（末地/下界不叠加主世界积雨云）
            if (FullDomeRedraw.w > 0.5) {
                vec4 swirlCloud = stSwirlCloudHole(
                    rd,
                    FullDomeCenter.xyz,
                    58.0,
                    max(24.0, FullDomeCenter.w * 0.65),
                    max(56.0, FullDomeCenter.w * 1.45),
                    StTime,
                    900.0
                );
                float cA = stSaturate(swirlCloud.a * fullMask);
                domeCol = mix(domeCol, swirlCloud.rgb, cA);
                domeEmit *= (1.0 - cA * 0.72);
            }
        }
    }

    vec3 stormSky = mix(origCol, origCol * vec3(0.14, 0.20, 0.38), stSaturate(darkenHalo));
    vec3 finalSky = mix(stormSky, domeCol, stSaturate(totalDomeMask));
    finalSky += crackColSum * 0.55 + waveLipCol * 0.75 + redrawRimCol * 0.85;

    vec3 addedEmit = domeEmit * stSaturate(totalDomeMask) + crackEmitSum + waveLipEmit + redrawRimEmit;
    outColor = vec4(max(stSanitize(finalSky), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(prevEmit + addedEmit), vec3(0.0)), 1.0);
}
