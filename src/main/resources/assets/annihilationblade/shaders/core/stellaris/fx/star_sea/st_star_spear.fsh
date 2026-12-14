#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// Step 7.2：SA A4 七星星矢共享 D24 双通道片元着色器（st_star_spear_body / st_star_spear_hdr）
//   - Role 0：ZSWJ 分桶不透光实心晶矛（body 写共享 D24 立住白昼暗核，hdr 绽放轴心白热 + 双速下坠等离子流）；
//   - Role 1：八面体晶锋箭头与交叉星翼护格（蓝宝石深邃切面 + 炽白棱刃高光）；
//   - Role 2：2 道绕矛反向高速下冲 3D 螺旋能量带（彗星头冲锋脉冲）；
//   - Role 3：3 圈贴地 6 波长薄膜虹彩冲击激波环；
//   - Role 4/5：预发射瞄准引导针丝与高空星座聚能环。
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 纯净场景深度
uniform sampler2D Sampler1; // RGBA32F 3D 浮雕法阵 ReliefMeta
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积噪声

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 CameraFrac;
uniform vec4 ReliefParams;
uniform vec4 SpearParams; // x=passMode(0=body, 1=hdr), y=energyScale, z=bladePhase(0..1), w=0

in vec4 vertexColor;
in vec2 vUv;
in vec3 vRelPos;
in vec3 vWorldNormal;
flat in int vRole;
in float vPinch;
in float vFeather;
flat in int vSubIdx;

out vec4 fragColor;

void main() {
    float env = stSaturate(vertexColor.r);
    float areaComp = clamp(vertexColor.g, 0.25, 1.0);
    float seed = vertexColor.b;
    float alpha = stSaturate(vertexColor.a) * stSaturate(vFeather);
    if (alpha <= 0.003 || env <= 0.002) {
        discard;
    }

    float fragDist = max(length(vRelPos), 0.04);
    vec3 rayDir = vRelPos / fragDist;
    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));

    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(screenUv * vec2(depthDim)), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    float sceneT = stSceneDistance(sceneDepth, screenUv, InvProj);

    // 贴地激波环保留 0.35m 容差柔和贴合地形起伏，矛体严守精确深度遮挡防穿墙
    float depthBias = (vRole == 3) ? 0.35 : 0.06;
    if (fragDist > sceneT + depthBias) {
        discard;
    }
    float groundSoft = (vRole == 3 && sceneDepth < 0.9999)
        ? smoothstep(-0.35, 0.22, sceneT - fragDist)
        : 1.0;

    // 与高空 3D 浮雕星座环真前后互穿遮挡
    float reliefVis = 1.0;
    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = texture(Sampler1, rUv);
        if (rMeta.r < 5.0e5 && fragDist > rMeta.r + 0.08) {
            reliefVis = stSaturate(rMeta.g);
        }
    }
    if (reliefVis <= 0.01) {
        discard;
    }

    vec3 N = normalize(vWorldNormal);
    float ndv = abs(dot(N, -rayDir));
    float fresnel = pow(max(1.0 - ndv, 0.0), 2.35);

    bool isHdr = SpearParams.x >= 0.5;
    float globalGain = max(SpearParams.y, 0.2);
    float phase = stSaturate(SpearParams.z);

    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);

    vec3 wp = CameraFrac.xyz + vRelPos;
    vec4 n3 = texture(Noise3D, fract(wp * 0.34 + vec3(0.0, StTime * 4.8, 0.0) + vec3(seed * 2.7, 0.0, seed * 1.9)));

    if (!isHdr) {
        // ───────────── Bucket 1 BODY（写共享 D24，极夜深海蓝宝石暗核立住正午白昼锋芒） ─────────────
        if (vRole == 0) {
            // 实心矛体暗核：顶端羽化渐消区不写 D24，避免半透明端头挖黑背景星海
            float topMask = 1.0 - smoothstep(0.78, 1.0, vUv.y);
            float bodyA = clamp((0.88 + 0.08 * ndv) * alpha * topMask * reliefVis, 0.0, 0.96);
            if (bodyA < 0.32) {
                discard;
            }
            vec3 coreDark = mix(vec3(0.006, 0.016, 0.058), vec3(0.014, 0.032, 0.105), phase * 0.45);
            vec3 rimDark = mix(vec3(0.025, 0.16, 0.38), vec3(0.055, 0.24, 0.52), phase * 0.50);
            vec3 col = mix(coreDark, rimDark, fresnel * 0.72 + n3.r * 0.15);
            fragColor = vec4(col * bodyA, bodyA);
            return;
        }
        if (vRole == 1) {
            // 八面体晶锋箭头：纯正深蓝宝石内部吸收 + 锐利冷青暗边
            float bodyA = clamp(0.92 * alpha * reliefVis, 0.0, 0.95);
            vec3 crystalDark = mix(vec3(0.010, 0.032, 0.125), vec3(0.022, 0.058, 0.185), phase * 0.45);
            crystalDark += cCyan * (fresnel * 0.16);
            fragColor = vec4(crystalDark * bodyA, bodyA);
            return;
        }
        if (vRole == 3) {
            // 切地冲击波环暗影托底
            float ringRad = abs(vUv.y - 0.5) * 2.0;
            float ringProfile = exp(-ringRad * ringRad * 6.5);
            float bodyA = clamp(ringProfile * 0.36 * alpha * groundSoft * reliefVis, 0.0, 0.42);
            if (bodyA <= 0.004) {
                discard;
            }
            vec3 pad = vec3(0.008, 0.016, 0.052);
            fragColor = vec4(pad * bodyA, bodyA);
            return;
        }
        discard;
    }

    // ───────────── Bucket 2 HDR（读共享 D24 自遮挡，线性 HDR 辐射入 6 级 Bloom & 星芒） ─────────────
    vec3 hdr = vec3(0.0);

    if (vRole == 0) {
        // 实心星矢主柱：锐利轴心白热核（ndv^3.15）+ 顶端羽化收尖，克制过曝防糊成白柱
        float coreAxis = pow(ndv, 3.15);
        float topTaper = 1.0 - smoothstep(0.76, 1.0, vUv.y);
        float flowFast = 0.5 + 0.5 * sin(vUv.y * 28.0 + StTime * 34.0 + n3.r * 5.2);
        float flowFine = 0.5 + 0.5 * cos(vUv.y * 62.0 + StTime * 52.0 - n3.g * 6.0);
        float pinchSpike = sin(clamp(vPinch, 0.0, 1.0) * ST_PI);

        // 接地处炽白热斑（vUv.y 靠近 0）
        float groundFlare = exp(-max(vUv.y, 0.0) * 14.0) * 2.0;

        vec3 plasmaTint = mix(cCyan, cViolet, 0.35 + 0.35 * n3.b);
        plasmaTint = mix(plasmaTint, cGold, flowFine * 0.22 + pinchSpike * 0.30);

        vec3 coreGlow = mix(plasmaTint, cWhite, 0.48 + 0.44 * coreAxis) * ((2.4 + 4.4 * coreAxis + 2.8 * pinchSpike) * (0.72 + 0.32 * flowFast));
        vec3 rimGlow = mix(plasmaTint, cWhite, 0.22) * (fresnel * 1.55 + groundFlare);
        hdr = (coreGlow + rimGlow) * (env * alpha * topTaper * areaComp * globalGain * reliefVis);
    } else if (vRole == 1) {
        // 八面体晶锋箭头：锐利棱面炽白高光 + 6 波长晶面薄膜干涉
        vec3 irid = stThinFilmIridescence6Band(ndv, 440.0 + 140.0 * n3.a, 1.56);
        float facetEdge = pow(max(1.0 - ndv, 0.0), 1.65);
        float tipHot = exp(-max(vUv.y, 0.0) * 5.5);
        vec3 tipCol = mix(irid, cWhite, 0.58 + 0.35 * tipHot) * (3.6 + 6.8 * tipHot + 4.2 * facetEdge);
        hdr = tipCol * (env * alpha * globalGain * reliefVis);
    } else if (vRole == 2) {
        // 2 道绕矛反向螺旋能量带（彗星亮头沿矛高速冲坠）
        float crossProf = 1.0 - abs(vUv.x * 2.0 - 1.0);
        float bandCore = pow(max(crossProf, 0.0), 2.1);
        float cometHead = 0.55 + 0.45 * sin(vUv.y * 16.0 + StTime * 26.0 + float(vSubIdx) * 2.4);
        vec3 bandCol = (vSubIdx == 0) ? mix(cCyan, cWhite, bandCore * 0.62) : mix(cGold, cViolet, 0.42);
        hdr = bandCol * (bandCore * (2.8 + 4.6 * cometHead) * env * alpha * globalGain * reliefVis);
    } else if (vRole == 3) {
        // 3 圈贴地 6 波长虹彩冲击激波环
        float ringU = abs(vUv.y - 0.5) * 2.0;
        float sharpRidge = exp(-ringU * ringU * 14.0);
        float outerGlow = exp(-ringU * ringU * 3.5);
        vec3 irid6 = stThinFilmIridescence6Band(stSaturate(1.0 - ringU * 0.7), 390.0 + float(vSubIdx) * 95.0 + vPinch * 140.0, 1.46);
        float ringPulse = 0.75 + 0.25 * sin(vUv.x * ST_TAU * 12.0 - StTime * 8.0 + float(vSubIdx) * 2.0);
        vec3 shockCol = mix(irid6, cWhite, sharpRidge * 0.68) * (sharpRidge * 4.8 + outerGlow * 1.4) * ringPulse;
        hdr = shockCol * (env * alpha * groundSoft * globalGain * reliefVis);
    } else if (vRole == 4) {
        // 预发射瞄准引导针丝（纤细锐利金青光束）
        float crossP = 1.0 - abs(vUv.x * 2.0 - 1.0);
        float needle = pow(max(crossP, 0.0), 2.6);
        float scanPulse = 0.65 + 0.35 * sin(vUv.y * 36.0 + StTime * 42.0);
        vec3 needleCol = mix(cGold, cWhite, 0.52 * needle) * (2.6 + 3.4 * scanPulse) * needle;
        hdr = needleCol * (env * alpha * globalGain * reliefVis);
    } else {
        // Role 5: 天顶发射星座聚能环
        float ringU = abs(vUv.y - 0.5) * 2.0;
        float ridge = exp(-ringU * ringU * 12.0);
        float ticks = 0.72 + 0.28 * pow(0.5 + 0.5 * cos(vUv.x * ST_TAU * 24.0 + StTime * 5.0), 4.0);
        vec3 haloCol = mix(cCyan, cGold, 0.48) * (3.4 * ridge * ticks) + cWhite * (ridge * ridge * 2.8);
        hdr = haloCol * (env * alpha * globalGain * reliefVis);
    }

    if (dot(hdr, vec3(1.0)) <= 0.002) {
        discard;
    }
    fragColor = vec4(max(stSanitize(hdr), vec3(0.0)), 1.0);
}
