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
// 星穹引擎 Step 7.2：SA「真空衰变·坍缩」A3 360° 双层域扭曲极光帷幕（Stage 4 双输出 SceneEmit）
//   - 层 1（全档 0 步进双环解析圆柱极光）：内外两道环绕战场的立体极光幕，经 64³ Curl Noise3D 域扭曲
//     与 96 频竖直磁力线光丝驱动，并与山脉/建筑/树木执行连续软深度穿插（smoothstep(0, 5.5, sceneT - t)）；
//   - 层 2（CINEMATIC/ULTIMATE 高空穹顶极光冠）：蓝噪抖动 12~20 层三角波×域扭曲极光带，巧妙避开天顶云洞核心
//     为史瓦西黑洞留出最高对比留白；
//   - 物理多光谱色阶：O[I] 557.7nm 电离冰青绿 → N2+ 427.8nm 宇宙电紫 → O[I] 630.0nm 炽红品红（随 BladePhase 相变）；
//   - 完整预留 Step 7.3 A5 剥离倒灌（AuroraInfall.x）与 A7 现实重绘擦回（RedrawMeta），零返工衔接。
// =================================================================================================
uniform sampler2D Sampler0;      // 线性 HDR 当前场景
uniform sampler2D Sampler1;      // R32F 纯净场景深度
uniform sampler2D Sampler2;      // 256×1 普朗克黑体 LUT
uniform sampler2D Sampler3;      // 64×64 蓝噪声
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 体积 Curl 噪声
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 上一阶段自发光累积
uniform sampler2D ReliefMetaTex; // GL_TEXTURE14: 3D 浮雕法阵深度元数据

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 FrameMeta;       // x=frameIdx
uniform vec4 ReliefParams;    // xy=reliefUvMax, z=hasRelief(>0.5)
uniform vec4 AuroraCenterRad; // xyz=结界地面中心相对相机, w=zoneRadius(m)
uniform vec4 AuroraParams;    // x=alpha(0..1), y=bladePhase(0..1), z=canopyLayers(0..24), w=seed01
uniform vec4 AuroraInfall;    // x=infallProgress(0..1 预留 Step 7.3), y=bhRelHeight(m), z=baseHeight(m), w=curtainHeight(m)
uniform vec4 RedrawMeta;      // x=redrawRadius(m), y=redrawFeather(m), z=redrawAlpha(0..1), w=0

in vec2 texCoord;

// 评估单道 3D 解析圆柱极光幕（双侧近/远壁求交 + 连续深度软穿插 + 64³ Curl 域扭曲 + 96 频磁力线光丝）
vec3 evalCylindricalAuroraCurtain(
    vec3 rd,
    vec3 centerRel,
    float cylRadius,
    float baseY,
    float heightSpan,
    float sceneT,
    bool isSky,
    float reliefDist,
    float reliefTrans,
    float phase,
    float seed,
    float infall,
    float timeOffset
) {
    vec2 o = -centerRel.xz;
    vec2 d = rd.xz;
    float a = dot(d, d);
    if (a < 1.0e-6) {
        return vec3(0.0);
    }
    float b = dot(o, d);
    float c = dot(o, o) - cylRadius * cylRadius;
    float disc = b * b - a * c;
    if (disc <= 0.0) {
        return vec3(0.0);
    }
    float sq = sqrt(disc);
    float tTime = StTime + timeOffset;
    vec3 accum = vec3(0.0);

    for (int side = 0; side < 2; side++) {
        float t = (-b + (side == 0 ? -sq : sq)) / a;
        if (t <= 1.2) {
            continue;
        }
        // 连续软深度穿插：极光柔软浮于远处山峦之前、淡隐于近处方块与建筑之后，零锯齿硬切
        float depthSoft = isSky ? 1.0 : smoothstep(0.0, 5.5, sceneT - t);
        if (depthSoft <= 0.004) {
            continue;
        }
        // 按前景 3D 物理浮雕法阵真实透射率连续退让（圆管实体后柔和隐退，环内空隙保持 100% 透亮）
        float reliefSoft = (reliefDist < 5.0e5 && t > reliefDist) ? mix(0.28, 1.0, reliefTrans) : 1.0;

        vec3 p = rd * t - centerRel;
        // A5 剥离倒灌预留：高度场沿向心漩涡抬升拉扯
        float hRaw = (p.y - baseY - infall * 8.0) / max(heightSpan, 4.0);
        if (hRaw <= 0.0 || hRaw >= 1.0) {
            continue;
        }

        // A7 现实重绘波掩码：波扫过区域内极光同步擦净
        float keepMask = 1.0;
        if (RedrawMeta.x > 0.001) {
            float rf = max(RedrawMeta.y, 3.0);
            float pRad = length(p.xz);
            keepMask = smoothstep(RedrawMeta.x - rf, RedrawMeta.x + rf, pRad);
            if (keepMask <= 0.004) {
                continue;
            }
        }

        float ang = stSafeAtan(p.z, p.x) + seed * ST_TAU;
        // A5 剥离旋转扭曲
        ang += infall * (2.8 - hRaw * 1.6);

        // 64³ Curl 3D 噪声域扭曲：形成真实飘逸翻褶的磁层极光绸带
        vec3 nCoord = vec3(cos(ang) * 0.42, hRaw * 0.36 - tTime * 0.018, sin(ang) * 0.42) + vec3(seed * 0.37, 0.0, -seed * 0.29);
        vec4 nBig = texture(Noise3D, nCoord);
        vec4 nFine = texture(Noise3D, nCoord * 2.4 + (nBig.rgb - 0.5) * 0.16 + vec3(0.0, -tTime * 0.045, 0.0));
        float warpAng = ang + (nBig.a - 0.5) * 0.92 + (nFine.r - 0.5) * 0.32;

        // 宏观帷幕折褶 + 呼吸缺口（A5 剥离倒灌期碎裂为高对比离散星河倾泻光束，杜绝呆板整墙）
        float foldA = 0.5 + 0.5 * sin(warpAng * 7.0 + sin(hRaw * 4.2 + tTime * 0.48) * 0.85 - tTime * 0.28);
        float foldB = 0.5 + 0.5 * cos(warpAng * 13.0 - hRaw * 2.6 + tTime * 0.42);
        float curtainRibbon = stSafePow(foldA * 0.68 + foldB * 0.32, mix(3.4, 5.2, infall));
        float shatterStreams = smoothstep(0.26, 0.82, nFine.g * 0.65 + 0.35 * sin(warpAng * 22.0 - hRaw * 9.0 + tTime * 5.2));
        float gaps = smoothstep(0.18, 0.82, nBig.r * 0.65 + 0.35 * sin(ang * 3.0 - tTime * 0.14 + seed * 5.0));
        gaps = mix(gaps, gaps * shatterStreams * 1.45, infall);

        // 96 频竖直磁力线光丝纤维（沿地磁线垂直抖动闪耀）
        float fiberWave = 0.5 + 0.5 * sin(warpAng * 96.0 + nFine.g * 5.0 - tTime * 2.15);
        float fibers = stSafePow(fiberWave, 7.5);
        float microSpark = stSafePow(nFine.a, 4.0) * 0.65;

        // 底部锐利明亮发光电离前沿 + 顶部丝滑渐消入星海
        float bottomEdge = smoothstep(0.0, 0.14, hRaw);
        float topFade = 1.0 - smoothstep(0.32, 1.0, hRaw);
        float vertEnv = bottomEdge * topFade * (0.45 + 0.85 * exp(-hRaw * 2.4));

        // 距离柔和衰减，避免紧贴极光壁时糊眼
        float nearClear = smoothstep(3.0, 14.0, t);
        float farAtten = 1.0 - smoothstep(140.0, 260.0, t);

        // 物理多光谱极光色阶：O[I] 557.7nm 电离冰青绿 → N2+ 427.8nm 宇宙电紫 → O[I] 630.0nm 炽红品红
        vec3 colLow = mix(vec3(0.02, 0.96, 0.86), vec3(0.10, 0.90, 1.00), 0.42 + 0.35 * nFine.b);
        vec3 colMid = mix(vec3(0.24, 0.20, 1.00), vec3(0.70, 0.18, 0.96), phase * 0.68);
        vec3 colTop = mix(vec3(0.88, 0.16, 0.54), vec3(1.00, 0.30, 0.42), phase * 0.72);
        vec3 specCol = mix(colLow, colMid, smoothstep(0.08, 0.52, hRaw));
        specCol = mix(specCol, colTop, smoothstep(0.48, 0.92, hRaw));
        // 底部最强电离脊线点缀冷白微光
        float bottomRidge = exp(-pow((hRaw - 0.12) / 0.08, 2.0));
        specCol += vec3(0.38, 0.95, 1.00) * (bottomRidge * 0.36);

        float strength = curtainRibbon * gaps * vertEnv * (0.36 + fibers * 0.92 + microSpark)
            * depthSoft * reliefSoft * nearClear * farAtten * keepMask;
        // 远壁略柔和以拉出前后空间纵深
        float sideScale = (side == 0) ? 1.0 : 0.68;
        accum += specCol * (strength * sideScale);
    }
    return accum;
}

void main() {
    vec2 uv = texCoord;
    vec3 rd = stViewRay(uv, InvProj, InvView);
    vec3 origCol = max(stSanitize(texture(Sampler0, uv).rgb), vec3(0.0));
    vec3 prevEmit = max(stSanitize(texture(PrevSceneEmit, uv).rgb), vec3(0.0));

    float alpha = stSaturate(AuroraParams.x);
    if (alpha <= 0.002) {
        outColor = vec4(origCol, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    float depth = texture(Sampler1, uv).r;
    bool isSky = depth >= 0.9999;
    float sceneT = stSceneDistance(depth, uv, InvProj);
    float reliefDist = 1.0e6;
    float reliefTrans = 1.0;
    if (ReliefParams.z > 0.5) {
        vec4 rMeta = texture(ReliefMetaTex, clamp(uv * ReliefParams.xy, vec2(0.0005), max(vec2(0.0005), ReliefParams.xy - vec2(0.0005))));
        if (rMeta.r < 5.0e5) {
            reliefDist = rMeta.r;
            reliefTrans = stSaturate(rMeta.g);
        }
    }

    float zoneR = max(AuroraCenterRad.w, 18.0);
    float phase = stSaturate(AuroraParams.y);
    int canopyLayers = clamp(int(AuroraParams.z + 0.5), 0, 20);
    float seed = AuroraParams.w;
    float infall = stSaturate(AuroraInfall.x);
    float baseY = AuroraInfall.z;
    float heightSpan = max(AuroraInfall.w, 24.0);

    // 1. 双环 360° 解析圆柱极光幕（内环环抱结界外沿，外环铺开深远空间层次，全档 0 步进）
    vec3 cylInner = evalCylindricalAuroraCurtain(
        rd, AuroraCenterRad.xyz,
        max(22.0, zoneR * 0.94) * (1.0 - infall * 0.45),
        baseY, heightSpan, sceneT, isSky, reliefDist, reliefTrans,
        phase, seed, infall, 0.0
    );
    vec3 cylOuter = evalCylindricalAuroraCurtain(
        rd, AuroraCenterRad.xyz,
        max(40.0, zoneR * 1.48) * (1.0 - infall * 0.35),
        baseY + 8.0, heightSpan * 1.24, sceneT, isSky, reliefDist, reliefTrans,
        phase, fract(seed + 0.43), infall * 0.85, 3.7
    );
    vec3 auroraTotal = cylInner * 0.92 + cylOuter * 0.62;

    // 2. CINEMATIC / ULTIMATE 高空穹顶层叠极光冠（仅天空像素且自动避开天顶云洞与黑洞核心）
    if (isSky && canopyLayers >= 12 && rd.y > 0.04 && rd.y < 0.78) {
        float bn = stBlueNoise(Sampler3, gl_FragCoord.xy, FrameMeta.x).r;
        // 巧妙框出天顶留白（rd.y > 0.52 起柔和退让，绝不遮挡黑洞光子环与吸积盘！）
        float zenithClear = 1.0 - smoothstep(0.46, 0.74, rd.y);
        float horizonRise = smoothstep(0.04, 0.22, rd.y);
        float canopyKeep = 1.0;
        if (RedrawMeta.x > 0.001) {
            vec3 zenithRef = normalize(vec3(AuroraCenterRad.x * 0.0035, 1.0, AuroraCenterRad.z * 0.0035));
            float zenAng = acos(clamp(dot(rd, zenithRef), -1.0, 1.0));
            float skyRefR = max(zoneR * 2.1, 36.0);
            float redrawAng = clamp(RedrawMeta.x / skyRefR, 0.0, 1.35) * 1.65;
            float featherAng = clamp(RedrawMeta.y / skyRefR, 0.05, 0.28);
            canopyKeep = smoothstep(redrawAng - featherAng, redrawAng + featherAng, zenAng);
        }
        if (zenithClear * horizonRise * canopyKeep > 0.004) {
            // 对射线方向施加轻微 3D Curl 域扭曲，让高空极光带更具天体流体呼吸感
            vec4 curlN = texture(Noise3D, fract(rd * 1.45 + vec3(StTime * 0.015, -StTime * 0.01, seed)));
            vec3 warpedDir = normalize(rd + (curlN.rgb - 0.5) * (0.09 + 0.14 * infall));
            vec3 canopy = stAuroraCurtainsJittered(warpedDir, StTime * 0.85 + seed * 10.0, canopyLayers, bn);
            // 随 BladePhase 协同高空红紫极光冠
            vec3 phaseTint = mix(vec3(0.88, 1.05, 1.12), vec3(1.18, 0.86, 1.24), phase);
            auroraTotal += canopy * phaseTint * (zenithClear * horizonRise * canopyKeep * 0.54);
        }
    }

    // 柔和能量塑形：色彩饱和通透、零糊白抢黑洞主镜头
    auroraTotal *= alpha;
    vec3 finalCol = origCol + auroraTotal * 0.78;
    // 仅提取较亮极光光脊汇入 SceneEmit，令 6 级 Bloom 泛出丝绸般光晕
    vec3 auroraEmit = max(auroraTotal - vec3(0.20), vec3(0.0)) * 0.76;
    vec3 finalEmit = prevEmit + auroraEmit;

    outColor = vec4(max(stSanitize(finalCol), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(finalEmit), vec3(0.0)), 1.0);
}
