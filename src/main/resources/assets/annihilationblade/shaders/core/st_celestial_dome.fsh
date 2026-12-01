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
#moj_import <annihilationblade:st_astro.glsl>

// =================================================================================================
// 星穹引擎 Stage 2e SKY 立体体积星海穹顶与天顶苍穹裂口（Step 5.1 · C1 零撞车双模公共底座）
//   - 严格执行于 Stage 2b WARP 之后、Stage 3 HEAVY_MRT（黑洞）之前，不占黑洞 MRT 槽位，
//     并使后续史瓦西黑洞 Tier 3 逃逸天空借景可直接把这片立体紫蓝星海穹顶卷入爱因斯坦环！
//   - Mode A（SE 3 伽马霆爆）：最多 2 座并发「有机苍穹撕裂口」（锯齿裂口 + 分叉空间电灼裂纹 +
//     白昼压暗电离外晕 + 8~16 步 64³ Noise3D 立体星云球壳 + 暗尘埃银河 + 4/8 芒呼吸导航主星）；
//   - Mode B（预留 Step 7 SA 真空衰变）：全天 360° 立体体积星海穹顶 + 星穹暮光大气 + 连续 BladePhase 相变；
//   - Attachment 0 (outColor): 改写后的天空线性 HDR 色彩（严格仅作用于 depth >= 0.9999，地形 0 穿墙）；
//   - Attachment 1 (outEmit) : 裂口电离锋线、分叉空间裂纹与 <3% 极亮主星核直入 6 级 Bloom & 星芒。
// =================================================================================================
#define ST_MAX_SKY_RIFTS 2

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
uniform vec4 DomeMeta;       // x=riftCount(0..2), y=stepBudget(8..16), z=fullDomeStrength(0..1), w=bladePhase(0..1)
uniform vec4 FullDomeCenter; // xyz=全天穹顶中心相对相机, w=水平作用半径
uniform vec4 FullDomeState;  // x=openProgress(0..1), y=energySurge(0..1), z=seed01, w=nightBlend(0..1)

// Java 端通过 GL20.glUniform4fv 批量上传局部苍穹撕裂口（绕过 ShaderInstance JSON 数组限制）
uniform vec4 RiftCenterRad[ST_MAX_SKY_RIFTS]; // xyz=裂口天穹中心相对相机, w=目标裂口半径(m)
uniform vec4 RiftState[ST_MAX_SKY_RIFTS];     // x=openProgress(0..1), y=energySurge(0..1), z=alpha(0..1), w=seed01
uniform vec4 RiftAux[ST_MAX_SKY_RIFTS];       // x=壳底高差(m), y=壳顶高差(m), z=闭合余韵因子(0..1), w=俯仰旋转偏置

in vec2 texCoord;

// 8~16 步虚拟厚球壳 3D 体积星海步进（严守四阶线性 HDR 动态范围纪律：云体锁 0.12~0.58 保饱和，仅 <3% 星核/亮丝入高能）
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
    out vec3 outSkyCol,
    out vec3 outSkyEmit
) {
    float safeY = max(rd.y, 0.10);
    // 沿视线计算穿过虚拟厚球壳的起止距，按视仰角自适应收敛避免地平线方向步距拉过长
    float hBot = max(shellBotY, 18.0);
    float hTop = max(shellTopY, hBot + 36.0);
    float invSin = clamp(1.0 / safeY, 1.0, 4.6);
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

    // 锚定到裂口/穹顶中心方向的背光光源方向，令星云团块与暗尘带边缘呈现立体背光银边
    vec3 coreLightDir = normalize(vec3(0.24, 0.88, -0.41));

    for (int i = 0; i < 16; i++) {
        if (i >= steps || transmittance < 0.04) {
            break;
        }
        float frac = (float(i) + jitter) / float(steps);
        float t = t0 + (t1 - t0) * frac;
        vec3 pRel = rd * t - vec3(anchorRel.x, 0.0, anchorRel.z);

        // 缓慢向心旋流 + 3D 高度缓动，让天穹星云像真实星系悬臂一样缓慢翻涌
        float rHoriz = length(pRel.xz);
        float twist = swirlAmt * (0.28 / (1.0 + rHoriz * 0.018)) + StTime * 0.018;
        vec2 pSwirl = stRot2(twist) * pRel.xz;

        // 映射到 64³ 周期 3D 纹理空间（无接缝平铺）
        vec3 uvw1 = vec3(pSwirl.x * 0.0085, (pRel.y - hBot) * 0.0105, pSwirl.y * 0.0085)
            + vec3(seed * 0.37, -StTime * 0.0045, StTime * 0.0062 + seed * 0.19);
        vec4 n1 = texture(Noise3D, uvw1);

        // 利用真 3D Curl 旋度分量做二次域扭曲，雕出精致星云脊线与蓬松云团
        vec3 warp = (n1.rgb - 0.5) * 0.14 + vec3(n1.a - 0.5) * 0.09;
        vec4 n2 = texture(Noise3D, uvw1 * 2.15 + warp + vec3(0.23, -StTime * 0.007, -0.31));

        // 垂直壳层包络（底/顶平滑羽化，消除硬层切面）
        float hEnv = sin(frac * ST_PI);
        hEnv = hEnv * hEnv;

        float cloudShape = n1.r * 0.54 + n2.r * 0.30 + n2.g * 0.16;
        float density = smoothstep(0.32, 0.80, cloudShape) * hEnv;
        // 锐利电离星丝（像哈勃/韦伯星云中的高能氢氧冲击脊线）
        float filament = stSafePow(1.0 - abs(n2.g * 2.0 - 1.0), 4.5) * smoothstep(0.24, 0.72, n1.b) * hEnv;
        // 暗分子尘埃裂谷（高吸收、低自发光，造出深邃立体阴影与反差）
        float darkDust = smoothstep(0.46, 0.82, n1.b * 0.58 + n2.a * 0.42) * hEnv;

        // 1-tap 内光源方向自阴影近似 + Beer-Powder 银边散射，赋予云团饱满 3D 立体感
        vec3 shadowUvw = uvw1 + coreLightDir * 0.055;
        float shadowDens = texture(Noise3D, shadowUvw).r;
        float selfLit = exp(-shadowDens * 1.45);
        float powder = 1.0 - exp(-density * 2.8);
        float silverRim = selfLit * powder * (0.45 + 0.55 * (1.0 - frac));

        // 第 1 阶宝石色域调色（钴青 ↔ 极光紫罗兰 ↔ 微樱粉，严控饱和度防变灰发白）
        float hueMix = stSaturate(n1.b * 0.72 + (1.0 - frac) * 0.28);
        vec3 nebTint = mix(cCyan, cViolet, smoothstep(0.22, 0.78, hueMix));
        nebTint = mix(nebTint, cRose, smoothstep(0.58, 0.92, n2.a) * 0.46);
        nebTint = mix(nebTint, cGold, smoothstep(0.76, 0.96, filament) * (0.28 + 0.24 * surge));

        vec3 stepEmit = nebTint * (density * (0.28 + 0.62 * silverRim) + filament * (0.52 + 0.48 * surge));
        // 极少量高能丝锋在临爆蓄能期抬升至第 2 阶（供泛光微晕）
        vec3 hotSpike = mix(cCyan, cWhite, 0.52) * (filament * filament * (0.24 + 0.68 * surge));

        float sigmaA = (density * 0.58 + darkDust * 1.65) * (dt * 0.022);
        float stepAlpha = 1.0 - exp(-sigmaA);

        accumNebula += transmittance * stepEmit * (0.22 + 0.78 * stepAlpha) * (1.0 - darkDust * 0.55);
        accumCoreEmit += transmittance * hotSpike * (0.30 + 0.70 * stepAlpha);
        transmittance *= (1.0 - stepAlpha);
    }

    // 穿透体积星云后的深邃宇宙背景：单 Pass 暗尘埃吸光银河 + 普朗克黑体远景密星场 + 4/8 芒呼吸导航主星
    float galDustT = 1.0;
    vec3 milkyWay = stMilkyWayTex(rd, StTime, Noise3D, galDustT);
    // 随 BladePhase 对深空银河微调色相，保持极夜反差
    milkyWay = mix(milkyWay, milkyWay * vec3(1.38, 0.72, 1.05), phase * 0.65);

    vec3 farStars = stStarfieldLut(rd, StTime, angFoot, Sampler2) * (0.30 + 0.70 * galDustT);
    vec3 heroStars = stWeaponHeroStars3D(rd, vec3(0.0), StTime, angFoot * 1.15, phase, Sampler2, 1.0) * 0.58;

    // 深空螺旋星系点缀（极低开销、抬头惊艳细节）
    vec3 gal1 = stSpiralGalaxy(
        rd,
        normalize(vec3(0.28, 0.92, -0.26)),
        vec3(0.0, 0.0, 1.0),
        0.13, 3.6,
        mix(vec3(0.95, 0.84, 0.68), cWhite, 0.35),
        mix(cCyan, cViolet, 0.45)
    ) * 0.38;

    // 四阶线性 HDR 能量校准：
    //  - 星云主体（~70% 面积）经保色相软膝盖严锁于 [0.08, 0.62]，色彩如深海宝石绝不洗白；
    //  - 仅稀疏极亮主星核与高能丝锋进入 outEmit（第 2~3 阶），唤醒精准柔晕与星芒。
    vec3 nebulaBody = stSoftKneeClamp(accumNebula * 0.92 + milkyWay * transmittance * 0.85 + gal1 * transmittance, 0.95);
    vec3 starLight = farStars * (0.40 + 0.60 * transmittance) + heroStars * (0.55 + 0.45 * transmittance);

    outSkyCol = cAbyss + nebulaBody + starLight * 0.68;
    // 仅抽取超过 0.72 阈值的极亮星核 + 高能星丝入 SceneEmit，保持 70%+ 面积深邃克制
    vec3 brightStarEmit = max(starLight - vec3(0.72), vec3(0.0)) * 0.95;
    outSkyEmit = accumCoreEmit * 0.62 + brightStarEmit;
}

// 评估单座有机苍穹撕裂裂口的掩码与电离裂纹（A 方案：把蓝天硬生生撕开一扇深邃星海天窗）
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

    // 计算视线与天顶虚拟裂口平面的交点（若相机位于裂口面之上或近乎平视，平滑退化并保护不炸无穷大）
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

    // 三频有机撕裂边缘形变（杜绝呆板圆洞，呈现高能轨道炮硬撕苍穹的不规则星穹裂缝轮廓）
    float lobes = 1.0
        + 0.16 * sin(ang * 3.0 + seed * 11.3 + StTime * 0.16)
        + 0.11 * cos(ang * 5.0 - seed * 7.7 - StTime * 0.22)
        + 0.07 * sin(ang * 8.0 + seed * 19.1);
    float jagMid = (stNoise2(dir2 * 2.6 + vec2(seed * 9.3, StTime * 0.06)) - 0.5) * 0.24;
    float jagFine = (stNoise2(dir2 * 8.4 - vec2(StTime * 0.11, seed * 14.7)) - 0.5) * 0.12;
    float organicScale = clamp(lobes + jagMid + jagFine, 0.64, 1.38);

    // 随 openProg 展开：初期先出现一道炽亮空间撕裂核心，随后骤然崩开成大尺幅星海天窗
    float openEase = 1.0 - pow(1.0 - stSaturate(openProg), 2.4);
    float activeRad = max(1.8, targetRad * mix(0.14, 1.0, openEase));
    float effR = r / max(activeRad * organicScale, 0.5);

    // 内部深邃宇宙天窗掩码
    float win = (1.0 - smoothstep(0.84, 1.03, effR)) * alpha * horizonGuard;

    // 裂口外围白昼压暗电离晕（先把裂口周遭晴空吸暗成暴风深靛，让裂口与电灼裂纹在正午刺眼锐利！）
    float halo = (1.0 - smoothstep(0.75, 2.15, effR)) * smoothstep(0.65, 1.08, effR) * alpha * horizonGuard;
    outDarkenHalo = halo * (0.58 + 0.26 * surge);

    // 裂口唇边三重精细结构：
    //  1. 内侧暗紫空间断层边；
    //  2. 锋口高速内卷电离火焰唇 + 6 波长薄膜微虹彩；
    //  3. 向周围蓝天蔓延的非 Voronoi 有机分叉空间电灼裂纹（stOrganicSkyCrack）
    float lipDist = abs(effR - 0.96);
    float innerDarkLip = exp(-pow((effR - 0.88) / 0.065, 2.0)) * 0.55;
    float lipSharp = exp(-lipDist / 0.036);
    float lipHalo = exp(-lipDist / 0.15);

    // 沿裂口唇边奔涌的向心等离子流丝
    float rimStream = 0.55 + 0.45 * stNoise2(vec2(ang * 4.5 + StTime * 0.85, effR * 7.0 - StTime * 1.3));
    float crackReach = activeRad * mix(1.35, 2.25, openEase);
    float skyCrack = stOrganicSkyCrack(q, crackReach, StTime + seed * 17.0);
    // 裂纹在裂口外沿与裂口边缘最强，内部适度淡出不遮挡立体星海
    float crackEnv = smoothstep(0.55, 0.96, effR) * (1.0 - smoothstep(1.45, 2.30, effR)) * alpha * horizonGuard;
    float crackEnergy = skyCrack * crackEnv * (0.85 + 0.80 * surge);

    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);
    vec3 irid    = stThinFilmIridescence6Band(stSaturate(1.0 - lipDist * 3.5), 420.0 + sin(ang * 3.0 + StTime) * 60.0, 1.48);

    // 裂口锋线与分叉裂纹颜色：常态冰青×电紫×星金微弧，临爆蓄能向白热攀升
    vec3 lipColor = mix(cViolet, cCyan, 0.62) * (lipHalo * 0.65 * rimStream)
        + mix(cCyan, irid, 0.34) * (lipSharp * (0.95 + 0.75 * surge) * rimStream)
        + mix(cGold, cWhite, 0.45 + 0.45 * surge) * (stSafePow(lipSharp, 2.4) * (0.70 + 1.10 * surge));

    vec3 crackColor = mix(cViolet, cCyan, stSaturate(skyCrack * 0.75)) * (crackEnergy * 0.82)
        + mix(cGold, cWhite, 0.55 + 0.35 * surge) * (stSafePow(min(crackEnergy, 2.2), 1.8) * 0.58);

    // 施加柔和上限防大面积死白，但保留锋尖/裂纹热点直达第 2~3 阶唤醒星芒
    vec3 totalEdge = (lipColor * alpha * horizonGuard + crackColor);
    outWindowMask = win;
    // 内侧暗唇略压暗裂口边界内缘增立体纵深
    outCrackCol = totalEdge * 0.85 - vec3(innerDarkLip * 0.02 * alpha * horizonGuard);
    outCrackEmit = stSoftKneeClamp(totalEdge * (0.95 + 0.55 * surge), 0.20);
}

void main() {
    vec2 uv = texCoord;
    // ── 一致控制流顶部先求取视线与像素角足迹，彻底避免动态分支导数 UB ──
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
    float depth = texture(Sampler1, uv).r;
    if (depth < 0.9999 || rd.y <= -0.02) {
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
    float domBotY = 26.0;
    float domTopY = 114.0;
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

    // 2. 全天 360° 立体星海穹顶掩码（Mode B · 预留给 Step 7 SA 真空衰变）
    float fullMask = 0.0;
    if (fullStr > 0.002) {
        float horizonBlend = smoothstep(-0.01, 0.14, rd.y);
        fullMask = fullStr * horizonBlend;
    }

    float totalDomeMask = max(riftWinMask, fullMask);
    // 裂口外既无穹顶又无压暗晕也无裂纹的天空像素直接零步进早退！
    if (totalDomeMask <= 0.002 && darkenHalo <= 0.002 && dot(crackColSum, crackColSum) <= 1.0e-6) {
        outColor = vec4(origCol, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    // 仅在真正命中星海窗或全天穹顶的像素上执行 8~16 步 3D 体积星云步进
    vec3 domeCol = vec3(0.0);
    vec3 domeEmit = vec3(0.0);
    if (totalDomeMask > 0.002) {
        float swirlAmt = (fullMask > riftWinMask) ? 0.35 : (0.95 + 0.65 * domSurge);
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
            domeCol,
            domeEmit
        );
        // 全天 360° 模式下于低仰角柔和融合星穹暮光大气散射，防止地平线死黑断层
        if (fullMask > 0.002) {
            vec3 twilight = stCosmicAtmosphereTwilight(rd, vec3(0.0, 1.0, 0.0)) * 0.65;
            domeCol += twilight * fullMask;
        }
    }

    // 合成最终天空颜色：
    //  - 裂口外缘晴空先受电离暗晕压暗成暴风深靛，衬托出锋利电灼裂纹；
    //  - 裂口内部以 totalDomeMask 替换为四阶 HDR 立体体积星海穹顶；
    //  - 裂口锋线与分叉裂纹叠加并直入 outEmit 驱动 6 级 Bloom。
    vec3 stormSky = mix(origCol, origCol * vec3(0.18, 0.24, 0.42), stSaturate(darkenHalo));
    vec3 finalSky = mix(stormSky, domeCol, stSaturate(totalDomeMask));
    finalSky += crackColSum * 0.55;

    vec3 addedEmit = domeEmit * stSaturate(totalDomeMask) + crackEmitSum;
    outColor = vec4(max(stSanitize(finalSky), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(prevEmit + addedEmit), vec3(0.0)), 1.0);
}
