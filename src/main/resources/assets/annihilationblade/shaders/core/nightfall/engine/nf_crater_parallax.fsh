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
// 采用 12 步粗步进 + 4 步二分精细求交消除斜壁阶梯条纹，配合有机焦土炭化外环与沸腾深渊熔核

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

// 2D Voronoi 玄武岩巨板场：返回 x=边界距离(F2-F1), y=岩板哈希, z=倾角X, w=倾角Z
vec4 evalVoronoiBasalt(vec2 p, float seed) {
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
    float edge = sqrt(d2) - sqrt(d1);
    vec2 h2 = hash22(bestCell + vec2(seed * 19.1, seed * 7.7));
    vec2 tilt = (h2 - vec2(0.5)) * 0.76 + bestDiff * 0.22;
    return vec4(edge, h2.x, tilt.x, tilt.y);
}

float evalCraterSdf(vec2 relXZ, float radius, float seed) {
    float r = length(relXZ);
    float ang = stSafeAtan(relXZ.y, relXZ.x);
    float jag = sin(ang * 5.0 + seed * 6.28318) * 0.10
              + sin(ang * 11.0 - seed * 13.7) * 0.055
              + (stNoise2(relXZ * 0.42 + vec2(seed * 19.3, seed * 7.1)) - 0.5) * 0.20;
    float effR = max(0.35, radius * (1.0 + jag));
    return (r - effR) / effR;
}

// 连续光滑的 3D 陨坑腔体深度场 [0..1]（用于 12 步粗步进 + 4 步二分连续求交，避免分层切片）
float evalCraterDepthField(vec2 pXZ, float radius, float seed) {
    float s = evalCraterSdf(pXZ, radius, seed);
    float bowl = smoothstep(0.03, -0.58, s);
    float deepWell = smoothstep(-0.30, -0.85, s) * 0.26;
    float rockShelf = (stNoise2(pXZ * 0.85 + vec2(seed * 9.0, -seed * 4.0)) - 0.35) * 0.14 * bowl;
    return stSaturate(bowl * 0.78 + deepWell + rockShelf);
}

// 多尺度双重域扭曲玄武岩裂谷场：主裂隙 + 近缝分叉细纹，形成碎裂黑曜岩壁而非平滑大板
// 返回 (crackLine, crackCore, slabHash, wallBounce)
vec4 evalBasaltFracture(vec2 p, float seed, float aaFootprint, out vec2 outSlabTilt, out float outEdgeDist) {
    vec2 w1 = vec2(stNoise2(p * 1.15 + seed * 11.0), stNoise2(p * 1.15 - seed * 7.0)) - vec2(0.5);
    vec2 w2 = vec2(stNoise2(p * 3.15 + w1 * 2.1 - seed * 3.1), stNoise2(p * 3.15 - w1 * 2.1 + seed * 13.7)) - vec2(0.5);
    vec2 q = p + w1 * 0.28 + w2 * 0.11;

    vec4 vMain = evalVoronoiBasalt(q * 1.16, seed);
    vec4 vSub = evalVoronoiBasalt(q * 2.48 + vec2(4.3, -2.7), seed + 0.37);
    outSlabTilt = vMain.zw * 0.78 + vSub.zw * 0.28;
    outEdgeDist = vMain.x;

    float aaMain = max(0.008, aaFootprint * 1.25);
    float mainCore = 1.0 - smoothstep(0.003, 0.011 + aaMain * 0.90, vMain.x);
    float mainLine = 1.0 - smoothstep(0.010, 0.026 + aaMain * 1.85, vMain.x);

    // 仅在主裂谷近旁生成细密分支次级裂纹
    float subBranchGate = 1.0 - smoothstep(0.06, 0.34, vMain.x);
    float subCore = (1.0 - smoothstep(0.002, 0.009 + aaMain * 1.10, vSub.x)) * subBranchGate * 0.62;
    float subLine = (1.0 - smoothstep(0.008, 0.022 + aaMain * 1.90, vSub.x)) * subBranchGate * 0.68;

    float wallBounce = 1.0 - smoothstep(0.014, 0.14 + aaMain * 2.0, vMain.x);
    float slabHash = mix(vMain.y, vSub.y, 0.28);
    return vec4(max(mainLine, subLine), max(mainCore, subCore), slabHash, wallBounce);
}

// 深王室紫 + 古铜金三态熔岩色板（一态不含金，二态熔金，三态深紫为主辅以古铜金）
vec3 evalNightfallMagmaColor(float form, float goldSelect) {
    vec3 cPurple = vec3(0.44, 0.022, 1.72);
    vec3 cCrimson = vec3(0.90, 0.052, 0.84);
    vec3 cMoltenGold = vec3(2.30, 1.06, 0.05);
    vec3 cAntiqueGold = vec3(2.08, 0.94, 0.06);

    vec3 form1Col = mix(cPurple, cCrimson, smoothstep(0.60, 0.94, goldSelect) * 0.36);
    vec3 form2Col = mix(cPurple * 0.76, cMoltenGold, smoothstep(0.20, 0.54, goldSelect));
    vec3 form3Col = mix(cPurple, cAntiqueGold, smoothstep(0.56, 0.78, goldSelect));

    float t12 = smoothstep(0.12, 0.46, form);
    float t23 = smoothstep(0.56, 0.90, form);
    return mix(mix(form1Col, form2Col, t12), form3Col, t23);
}

void main() {
    // 顶层一致控制流求导与纹理采样
    vec2 uv = clamp(texCoord, vec2(0.0005), vec2(0.9995));
    vec3 sceneCol = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
    vec3 prevEmit = (CraterMeta.w > 0.5)
        ? max(stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb), vec3(0.0))
        : vec3(0.0);

    float rawDepth = textureLod(Sampler1, uv, 0.0).r;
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
    vec3 keyLight = normalize(vec3(0.42, 0.84, 0.34));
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
        float yMask = 1.0 - smoothstep(0.85, 3.10, abs(rel.y));
        if (yMask <= 0.005) {
            continue;
        }

        float sdf = evalCraterSdf(rel.xz, radius, st.w);
        if (sdf > 0.86) {
            continue;
        }

        float form = stSaturate(st.z);
        float cellScale = 1.05 / max(radius * 0.48, 1.35);
        float cellAa = worldFootprint * cellScale;
        float radialNorm = length(rel.xz) / radius;
        float surgeWave = 0.70 + 0.44 * stSafePow(0.5 + 0.5 * sin(StTime * 2.8 - radialNorm * 3.8 + st.w * 6.28318), 3.4);

        // 1. 有机羽化焦黑炭化与灰烬晕染外环（幂次柔化外缘，避免在草坪上切出硬黑多边形底影）
        float charNoise = stNoise2(rel.xz * 0.58 + vec2(st.w * 23.0, -st.w * 11.0));
        float charFine = stNoise2(rel.xz * 1.85 - vec2(st.w * 7.0, st.w * 19.0));
        float scorchSdf = sdf - (charNoise - 0.45) * 0.32 - (charFine - 0.5) * 0.10;
        float scorchRaw = (1.0 - smoothstep(-0.08, 0.78, scorchSdf)) * yMask * heat;
        float scorchChar = stSafePow(scorchRaw, 1.55);

        // 坑外仅在近坑唇焦土区保留收窄碳化细裂隙，避免向草坪外延出宽光带
        vec2 outerTilt;
        float outerEdge;
        vec4 outerFrac = evalBasaltFracture(rel.xz * cellScale, st.w, cellAa, outerTilt, outerEdge);
        float outerGate = smoothstep(0.42, 0.78, charNoise) * (0.45 + 0.55 * charFine);
        float outerFade = stSafePow(1.0 - smoothstep(-0.04, 0.24, sdf), 2.4) * outerGate;
        float outerCrack = outerFrac.x * outerFade;
        float outerCore = outerFrac.y * outerFade;

        vec3 charredFloor = accCol * mix(1.0, 0.09, scorchChar * 0.90);
        vec3 scorchTint = vec3(0.004, 0.0028, 0.0085) * scorchChar;
        accCol = mix(accCol, charredFloor + scorchTint, stSaturate(scorchChar * 0.96));
        accCol = mix(accCol, vec3(0.0015, 0.0008, 0.0035), stSaturate(outerCrack * 0.85 * yMask));
        craterEmit += evalNightfallMagmaColor(form, stSaturate(outerCore * 0.85))
                    * ((outerCrack * 0.24 + outerCore * 0.62) * yMask * heat * surgeWave);

        // 2. 坑内连续 3D 视差黑曜玄武岩深渊腔（12 步粗步进 + 4 步二分精细求交）
        float cavityMask = (1.0 - smoothstep(-0.10, 0.04, sdf)) * yMask;
        if (cavityMask > 0.005) {
            float maxDepth = clamp(st.x, 0.8, 5.8);
            float downCos = max(abs(viewDir.y), 0.34);
            vec2 totalOffsetXZ = (viewDir.xz / downCos) * maxDepth;

            float prevT = 0.0;
            float currT = 0.0;
            bool hit = false;
            float startJitter = (dither - 0.5) * 0.028;

            for (int stepIdx = 1; stepIdx <= 12; stepIdx++) {
                float t = clamp((float(stepIdx) / 12.0) + startJitter, 0.01, 1.0);
                vec2 sampleXZ = rel.xz + totalOffsetXZ * t;
                float surfDepth = evalCraterDepthField(sampleXZ, radius, st.w);
                if (t >= surfDepth) {
                    currT = t;
                    hit = true;
                    break;
                }
                prevT = t;
            }

            float hitFrac = 1.0;
            if (hit) {
                float loT = prevT;
                float hiT = currT;
                for (int bi = 0; bi < 4; bi++) {
                    float midT = 0.5 * (loT + hiT);
                    vec2 midXZ = rel.xz + totalOffsetXZ * midT;
                    float midSurf = evalCraterDepthField(midXZ, radius, st.w);
                    if (midT >= midSurf) {
                        hiT = midT;
                    } else {
                        loT = midT;
                    }
                }
                hitFrac = 0.5 * (loT + hiT);
            }
            vec2 hitXZ = rel.xz + totalOffsetXZ * hitFrac;

            // 真实腔壁 3D 坡度法线（有限差分）叠加高频碎岩刻面微法线，消除平滑绒布感
            float eps = max(0.08, radius * 0.032);
            float dPx = evalCraterDepthField(hitXZ + vec2(eps, 0.0), radius, st.w);
            float dMx = evalCraterDepthField(hitXZ - vec2(eps, 0.0), radius, st.w);
            float dPz = evalCraterDepthField(hitXZ + vec2(0.0, eps), radius, st.w);
            float dMz = evalCraterDepthField(hitXZ - vec2(0.0, eps), radius, st.w);
            vec2 wallGrad = vec2(dPx - dMx, dPz - dMz) * (maxDepth / (2.0 * eps));

            float rEps = 0.14;
            float rkC = stNoise2(hitXZ * 2.15 + vec2(st.w * 7.3, -st.w * 4.1)) * 0.65
                      + stNoise2(hitXZ * 5.20 - vec2(st.w * 3.1, st.w * 9.7)) * 0.35;
            float rkX = stNoise2((hitXZ + vec2(rEps, 0.0)) * 2.15 + vec2(st.w * 7.3, -st.w * 4.1)) * 0.65
                      + stNoise2((hitXZ + vec2(rEps, 0.0)) * 5.20 - vec2(st.w * 3.1, st.w * 9.7)) * 0.35;
            float rkZ = stNoise2((hitXZ + vec2(0.0, rEps)) * 2.15 + vec2(st.w * 7.3, -st.w * 4.1)) * 0.65
                      + stNoise2((hitXZ + vec2(0.0, rEps)) * 5.20 - vec2(st.w * 3.1, st.w * 9.7)) * 0.35;
            vec2 cragGrad = vec2(rkX - rkC, rkZ - rkC) * 4.2;

            // 使用真实 3D 视差命中坐标采样体积噪声，形成深渊坑底浮岩结痂与沸腾熔脉
            vec4 lavaBoil3D = textureLod(Noise3D, vec3(hitXZ.x, -hitFrac * maxDepth, hitXZ.y) * 0.56 + vec3(0.0, -StTime * 0.22, 0.0), 0.0);

            float wallSlope = 1.0 - hitFrac;
            vec2 slabTilt;
            float edgeDist;
            vec4 deepFrac = evalBasaltFracture(hitXZ * cellScale, st.w, cellAa * (1.0 + hitFrac * 0.55), slabTilt, edgeDist);
            float slabCrack = deepFrac.x;
            float slabCore = deepFrac.y;
            float slabTone = deepFrac.z;
            float wallBounce = deepFrac.w;

            // 噪声门控各条岩缝熔岩充盈度，保持深黑碎岩与窄熔脉的明暗反差
            float hitRadNorm = length(hitXZ) / radius;
            float warpRad = hitRadNorm + (stNoise2(hitXZ * 0.95 + vec2(st.w * 11.3, -st.w * 5.7)) - 0.5) * 0.24;
            float fissureGate = smoothstep(0.24, 0.72, stNoise2(hitXZ * 0.85 + vec2(st.w * 17.0, st.w * 9.0)));
            float centerFocus = 1.0 - smoothstep(0.14, 0.86, warpRad);
            float crackActivity = stSaturate(centerFocus * 0.90 + fissureGate * (1.0 - smoothstep(0.45, 0.98, hitRadNorm)) * 0.68);

            float lavaMask = slabCrack * crackActivity;
            float hotMaskRaw = slabCore * stSaturate(centerFocus * 1.15 + fissureGate * 0.45);

            // 坑底深渊区以大片冷却黑曜结痂为主，仅在结痂缝隙与热流细脉处沸腾发光，避免大片泛白紫雾
            float coreDepth = smoothstep(0.58, 0.96, hitFrac);
            float boil = 0.68 + 0.54 * stSafePow(lavaBoil3D.r, 1.9);
            float poolShape = smoothstep(0.36, 0.06, warpRad) * coreDepth;
            float crustIsland = smoothstep(0.05, 0.22, edgeDist);
            float magmaVein = smoothstep(0.52, 0.84, lavaBoil3D.g * (1.0 - crustIsland * 0.72)) * poolShape;
            float abyssPool = magmaVein * (0.42 + 0.58 * lavaBoil3D.r);

            vec3 rockN = normalize(vec3(
                wallGrad.x * 0.68 + slabTilt.x * 0.82 + cragGrad.x * 0.22,
                1.0,
                wallGrad.y * 0.68 + slabTilt.y * 0.82 + cragGrad.y * 0.22
            ));
            float ndl = stSaturate(dot(rockN, keyLight));
            vec3 hVec = normalize(keyLight - viewDir);
            float rockSpec = stSafePow(stSaturate(dot(rockN, hVec)), 64.0) * (1.0 - slabCrack);
            float facetShade = 0.54 + 0.56 * rkC;

            float grooveAo = mix(1.0, 0.10, slabCrack * (1.0 - lavaMask));
            vec3 rockWall = mix(vec3(0.022, 0.015, 0.038), vec3(0.0022, 0.0012, 0.0052), hitFrac);
            rockWall *= (0.46 + 0.86 * slabTone) * facetShade * (0.36 + 0.96 * ndl) * grooveAo;
            rockWall += vec3(0.085, 0.068, 0.145) * rockSpec * (0.35 + 0.45 * wallSlope) * grooveAo;

            float pulse = (0.78 + 0.24 * sin(StTime * 2.8 + st.w * 6.28318 + slabTone * 6.28318)) * surgeWave;
            float glowMask = stSaturate(lavaMask * (0.68 + 0.44 * coreDepth) + abyssPool * 0.85) * heat * pulse;
            float hotMask = stSaturate(hotMaskRaw * (0.72 + 0.74 * centerFocus + 0.42 * coreDepth) * boil + abyssPool * 0.68 * boil) * heat * pulse;

            vec3 magmaGlowCol = evalNightfallMagmaColor(form, stSaturate(lavaMask * 0.34 + abyssPool * 0.30));
            vec3 magmaCoreCol = evalNightfallMagmaColor(form, stSaturate(0.76 + centerFocus * 0.22));

            vec3 bounceCol = magmaGlowCol * (wallBounce * crackActivity * (1.0 - lavaMask) * heat * 0.11 * surgeWave);
            vec3 cavityColor = rockWall + bounceCol + magmaGlowCol * (glowMask * 0.15) + magmaCoreCol * (hotMask * 0.22);
            vec3 cavityEmit = magmaGlowCol * (glowMask * 0.98) + magmaCoreCol * (hotMask * 2.10);

            accCol = mix(accCol, cavityColor, cavityMask * (0.92 + 0.08 * heat));
            craterEmit += cavityEmit * (cavityMask * (0.58 + 0.42 * heat));
        }
    }

    vec3 finalEmit = prevEmit + craterEmit * (1.0 - bodyOcc);
    outColor = vec4(stSanitize(accCol), 1.0);
    outEmit = vec4(clamp(stSanitize(finalEmit), vec3(0.0), vec3(4.5)), 0.0);
}
