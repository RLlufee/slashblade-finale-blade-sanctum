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

// D3 深度重建 3D 视差玄武岩熔岩坑底着色器（Stage 4 SCENE 双输出）
// 从硬件 R32F 深度重建像素相对世界坐标，使用 2D Voronoi 晶胞边距离场绘制多边形黑曜玄武岩龟裂与下陷腔体。

#define NF_MAX_CRATERS 8

uniform sampler2D Sampler0;      // 当前线性 HDR 场景颜色 (RGBA16F)
uniform sampler2D Sampler1;      // 场景硬件深度 (R32F)
uniform sampler2D Sampler3;      // 64x64 蓝噪声
uniform sampler3D Noise3D;       // GL_TEXTURE12 64^3 体积噪声
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13 上一 Stage 4 累积泛光源
uniform sampler2D BodyMaskTex;   // GL_TEXTURE15 前景不透明本体层，用于遮挡地表坑底泛光

uniform mat4 InvProj;
uniform mat4 InvView;
uniform float StTime;
uniform vec4 CraterMeta;         // x=活跃陨坑数[0..8], y=全局强度, z=hasBodyMask, w=hasPrevEmit
uniform vec4 CraterPosRad[NF_MAX_CRATERS]; // xyz=相对相机坑心坐标, w=坑半径(米)
uniform vec4 CraterState[NF_MAX_CRATERS];  // x=腔体深度(米), y=余温heat01[0..1], z=形态进度[0..1], w=不规则种子

in vec2 texCoord;

vec3 reconstructWorldRel(vec2 uv, float rawDepth) {
    vec4 ndc = vec4(uv * 2.0 - 1.0, rawDepth * 2.0 - 1.0, 1.0);
    vec4 viewP = InvProj * ndc;
    vec3 viewPos = viewP.xyz / max(abs(viewP.w), 1.0e-5);
    return (InvView * vec4(viewPos, 0.0)).xyz;
}

vec2 hash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

// 2D Voronoi 晶胞距离场：返回 x = 次近与最近边界差 (F2 - F1), y = 所在岩板哈希, z = F1
vec3 evalVoronoiBasalt(vec2 p, float seed) {
    vec2 n = floor(p);
    vec2 f = fract(p);
    float d1 = 8.0;
    float d2 = 8.0;
    vec2 bestCell = vec2(0.0);
    vec2 bestDiff = vec2(0.0);

    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec2 g = vec2(float(i), float(j));
            vec2 cell = n + g;
            vec2 o = 0.12 + 0.76 * hash22(cell + vec2(seed * 31.7, seed * 17.3));
            vec2 r = g + o - f;
            float d = dot(r, r);
            if (d < d1) {
                d2 = d1;
                d1 = d;
                bestCell = cell;
                bestDiff = r;
            } else if (d < d2) {
                d2 = d;
            }
        }
    }
    // 使用精确到最近边界的垂直距离近似，保持裂纹宽度均匀锐直
    float edge = sqrt(d2) - sqrt(d1);
    float cellId = stHash12(bestCell + vec2(seed * 19.1, seed * 7.7));
    return vec3(edge, cellId, sqrt(d1));
}

// 非圆形锯齿陨坑边界距离：返回值 < 0 在坑内，0 为锯齿断崖缘，> 0 为外缘焦黑区
float evalCraterSdf(vec2 relXZ, float radius, float seed) {
    float r = length(relXZ);
    float ang = stSafeAtan(relXZ.y, relXZ.x);
    float jag = sin(ang * 5.0 + seed * 6.28318) * 0.09
              + sin(ang * 11.0 - seed * 13.7) * 0.05
              + (stNoise2(relXZ * 0.50 + vec2(seed * 19.3, seed * 7.1)) - 0.5) * 0.15;
    float effR = max(0.35, radius * (1.0 + jag));
    return (r - effR) / effR;
}

// 玄武岩多边形双尺度龟裂：返回 x=裂缝亮度[0..1], y=岩板明暗高度差[0..1]
vec2 evalBasaltFracture(vec2 p, float seed, float aaFootprint) {
    // 轻微折线微扰，保持直折多边形棱角而不变成圆环
    vec2 warp = vec2(stNoise2(p * 1.9 + seed * 11.0), stNoise2(p * 1.9 - seed * 7.0)) - vec2(0.5);
    vec2 q = p + warp * 0.18;

    vec3 vMain = evalVoronoiBasalt(q * 1.05, seed);
    vec3 vSub = evalVoronoiBasalt(q * 2.25 + vec2(4.7, -3.1), seed + 0.37);

    float aaMain = max(0.018, aaFootprint * 1.35);
    float aaSub = max(0.024, aaFootprint * 2.40);
    float mainLine = 1.0 - smoothstep(0.022, 0.022 + aaMain * 2.4, vMain.x);
    float subLine = (1.0 - smoothstep(0.016, 0.016 + aaSub * 2.2, vSub.x)) * 0.62;
    // 远距按像素足迹平滑压制过细次级缝，避免闪烁白点
    float subFade = 1.0 - smoothstep(0.08, 0.24, aaFootprint);
    float crack = stSaturate(max(mainLine, subLine * subFade));
    return vec2(crack, vMain.y);
}

// 三态空间分离色板：一态纯夜陨魔紫，二态暗紫底配熔金主缝，三态皇紫为主仅热缝尖峰出古金
vec3 evalNightfallMagmaColor(float form, float goldSelect) {
    vec3 cPurple = vec3(0.54, 0.06, 1.36);
    vec3 cCrimson = vec3(0.88, 0.10, 0.68);
    vec3 cGold = vec3(1.56, 0.80, 0.08);
    vec3 cAntiqueGold = vec3(1.42, 0.80, 0.14);

    vec3 form1Col = mix(cPurple, cCrimson, smoothstep(0.60, 0.94, goldSelect) * 0.42);
    vec3 form2Col = mix(cPurple * 0.85, cGold, smoothstep(0.32, 0.68, goldSelect));
    vec3 form3Col = mix(cPurple, cAntiqueGold, smoothstep(0.76, 0.93, goldSelect));

    float t12 = smoothstep(0.05, 0.45, form);
    float t23 = smoothstep(0.55, 0.95, form);
    return mix(mix(form1Col, form2Col, t12), form3Col, t23);
}

void main() {
    vec2 uv = clamp(texCoord, vec2(0.0005), vec2(0.9995));
    vec3 sceneCol = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
    vec3 prevEmit = (CraterMeta.w > 0.5)
        ? max(stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb), vec3(0.0))
        : vec3(0.0);

    float rawDepth = textureLod(Sampler1, uv, 0.0).r;
    // 在任何动态分支前计算世界坐标与屏幕足迹导数，满足 OpenGL 3.2 Core 一致控制流要求
    vec3 worldRel = reconstructWorldRel(uv, min(rawDepth, 0.9999));
    float worldFootprint = clamp(length(fwidth(worldRel.xz)), 0.004, 0.45);
    float bodyOcc = (CraterMeta.z > 0.5) ? stSaturate(textureLod(BodyMaskTex, uv, 0.0).a) : 0.0;
    float dither = textureLod(Sampler3, gl_FragCoord.xy / 64.0, 0.0).r;

    int craterCount = int(clamp(CraterMeta.x + 0.5, 0.0, float(NF_MAX_CRATERS)));
    if (rawDepth >= 0.99995 || craterCount <= 0 || CraterMeta.y <= 0.001) {
        outColor = vec4(sceneCol, 1.0);
        outEmit = vec4(prevEmit, 0.0);
        return;
    }

    vec3 viewDir = normalize(worldRel);
    vec3 accCol = sceneCol;
    vec3 craterEmit = vec3(0.0);

    for (int i = 0; i < NF_MAX_CRATERS; i++) {
        if (i >= craterCount) {
            break;
        }
        vec4 pr = CraterPosRad[i];
        vec4 st = CraterState[i];
        float radius = max(pr.w, 0.5);
        float heat = stSaturate(st.y) * stSaturate(CraterMeta.y);
        if (heat <= 0.004) {
            continue;
        }

        vec3 rel = worldRel - pr.xyz;
        float yMask = 1.0 - smoothstep(0.75, 2.85, abs(rel.y));
        if (yMask <= 0.005) {
            continue;
        }

        float sdf = evalCraterSdf(rel.xz, radius, st.w);
        if (sdf > 0.40) {
            continue;
        }

        float form = stSaturate(st.z);
        float cellScale = 2.6 / max(radius * 0.48, 1.35);
        float cellAa = worldFootprint * cellScale;

        // 1. 坑外焦黑炭化与多边形放射裂隙（sdf in [0..0.40]）
        float scorchRing = (1.0 - smoothstep(-0.04, 0.38, sdf)) * yMask * heat;
        vec2 outerFrac = evalBasaltFracture(rel.xz * cellScale, st.w, cellAa);
        float outerFade = 1.0 - smoothstep(0.0, 0.34, sdf);
        float outerCrack = outerFrac.x * outerFade;
        vec3 charredFloor = accCol * mix(1.0, 0.10, scorchRing * 0.90);
        accCol = mix(accCol, charredFloor + vec3(0.005, 0.003, 0.011) * scorchRing, scorchRing);
        craterEmit += evalNightfallMagmaColor(form, outerCrack * 0.85) * (outerCrack * yMask * heat * 0.72);

        // 2. 坑内 6 步 3D 视差玄武岩阶梯深腔（sdf < 0.0）
        float cavityMask = (1.0 - smoothstep(-0.06, 0.02, sdf)) * yMask;
        if (cavityMask > 0.005) {
            float maxDepth = clamp(st.x, 0.6, 5.5);
            float downCos = max(abs(viewDir.y), 0.32);
            vec2 stepXZ = (viewDir.xz / downCos) * (maxDepth / 6.0);

            float hitFrac = 1.0;
            vec2 hitXZ = rel.xz;
            for (int stepIdx = 0; stepIdx < 6; stepIdx++) {
                float frac = (float(stepIdx) + 0.40 + (dither - 0.5) * 0.25) / 6.0;
                vec2 sampleXZ = rel.xz + stepXZ * (float(stepIdx) + 0.5);
                float sampleSdf = evalCraterSdf(sampleXZ, radius, st.w);
                float wallDepth = smoothstep(0.02, -0.46, sampleSdf);
                float rockShelf = stNoise2(sampleXZ * 1.15 + vec2(st.w * 9.0, -st.w * 4.0)) * 0.14;
                float layerDepth = stSaturate(wallDepth + rockShelf * wallDepth);
                if (frac >= layerDepth && hitFrac >= 0.999) {
                    hitFrac = frac;
                    hitXZ = sampleXZ;
                }
            }

            float wallSlope = 1.0 - hitFrac;
            vec2 deepFrac = evalBasaltFracture(hitXZ * cellScale, st.w, cellAa * (1.0 + hitFrac * 0.6));
            float crackDeep = deepFrac.x;
            float slabTone = deepFrac.y;

            // 坑心深井中心仅在宽缝处汇出少量熔岩核，黑曜冷却玄武岩板保持 >=75% 暗面积
            float coreDepth = smoothstep(0.65, 0.98, hitFrac);
            float basaltDarkSlab = smoothstep(0.28, 0.62, slabTone);
            float poolCrack = crackDeep * (0.78 + 0.45 * coreDepth) + (1.0 - basaltDarkSlab) * coreDepth * 0.28;

            // 黑曜焦岩断壁 + 岩板明暗差异 + 阶梯冷铁崖沿
            float terrace = smoothstep(0.76, 0.96, fract(hitFrac * 3.5));
            vec3 rockWall = mix(vec3(0.022, 0.017, 0.036), vec3(0.004, 0.002, 0.008), hitFrac);
            rockWall *= (0.72 + 0.56 * slabTone);
            rockWall += vec3(0.024, 0.019, 0.042) * terrace * wallSlope * 0.70;

            float pulse = 0.84 + 0.16 * sin(StTime * 2.8 + st.w * 6.28318 + slabTone * 6.28318);
            float magmaMask = stSaturate(poolCrack) * heat * pulse;
            float goldSel = stSaturate(crackDeep * 0.95 + coreDepth * 0.35);
            vec3 magmaCol = evalNightfallMagmaColor(form, goldSel);

            vec3 cavityColor = rockWall + magmaCol * (magmaMask * 0.20);
            vec3 cavityEmit = magmaCol * (magmaMask * 1.22);

            accCol = mix(accCol, cavityColor, cavityMask * (0.72 + 0.28 * heat));
            craterEmit += cavityEmit * (cavityMask * (0.45 + 0.55 * heat));
        }
    }

    vec3 finalEmit = prevEmit + craterEmit * (1.0 - bodyOcc);
    outColor = vec4(stSanitize(accCol), 1.0);
    outEmit = vec4(clamp(stSanitize(finalEmit), vec3(0.0), vec3(4.2)), 0.0);
}
