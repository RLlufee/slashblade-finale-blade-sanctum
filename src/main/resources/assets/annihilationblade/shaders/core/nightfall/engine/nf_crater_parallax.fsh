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
// 大尺度非对称域扭曲玄武岩断裂巨板 + 门控熔岩裂谷 + 8步视差深渊熔核 + 扩大焦黑炭化外环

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
    vec2 tilt = (h2 - vec2(0.5)) * 0.80 + bestDiff * 0.22;
    return vec4(edge, h2.x, tilt.x, tilt.y);
}

float evalCraterSdf(vec2 relXZ, float radius, float seed) {
    float r = length(relXZ);
    float ang = stSafeAtan(relXZ.y, relXZ.x);
    float jag = sin(ang * 5.0 + seed * 6.28318) * 0.10
              + sin(ang * 11.0 - seed * 13.7) * 0.055
              + (stNoise2(relXZ * 0.45 + vec2(seed * 19.3, seed * 7.1)) - 0.5) * 0.18;
    float effR = max(0.35, radius * (1.0 + jag));
    return (r - effR) / effR;
}

// 大尺度双重域扭曲玄武岩裂谷场（无对称辐射辐条，单层厚重巨岩块+天然断裂折角）
// 返回 (crackLine, crackCore, slabHash, wallBounce)
vec4 evalBasaltFracture(vec2 p, float seed, float aaFootprint, out vec2 outSlabTilt, out float outEdgeDist) {
    vec2 w1 = vec2(stNoise2(p * 1.05 + seed * 11.0), stNoise2(p * 1.05 - seed * 7.0)) - vec2(0.5);
    vec2 w2 = vec2(stNoise2(p * 2.40 + w1 * 1.8 - seed * 3.1), stNoise2(p * 2.40 - w1 * 1.8 + seed * 13.7)) - vec2(0.5);
    vec2 q = p + w1 * 0.34 + w2 * 0.12;

    vec4 vMain = evalVoronoiBasalt(q * 0.72, seed);
    outSlabTilt = vMain.zw;
    outEdgeDist = vMain.x;

    float aaMain = max(0.010, aaFootprint * 1.15);
    float mainCore = 1.0 - smoothstep(0.005, 0.015 + aaMain * 1.10, vMain.x);
    float mainLine = 1.0 - smoothstep(0.018, 0.036 + aaMain * 2.20, vMain.x);
    float wallBounce = 1.0 - smoothstep(0.020, 0.22 + aaMain * 2.6, vMain.x);
    return vec4(mainLine, mainCore, vMain.y, wallBounce);
}

// 深沉王室紫 + 古铜金三态熔岩色板
vec3 evalNightfallMagmaColor(float form, float goldSelect) {
    vec3 cPurple = vec3(0.44, 0.025, 1.66);
    vec3 cCrimson = vec3(0.92, 0.06, 0.80);
    vec3 cMoltenGold = vec3(2.26, 1.08, 0.06);
    vec3 cAntiqueGold = vec3(2.04, 0.96, 0.08);

    vec3 form1Col = mix(cPurple, cCrimson, smoothstep(0.60, 0.94, goldSelect) * 0.36);
    vec3 form2Col = mix(cPurple * 0.78, cMoltenGold, smoothstep(0.22, 0.56, goldSelect));
    vec3 form3Col = mix(cPurple, cAntiqueGold, smoothstep(0.58, 0.80, goldSelect));

    float t12 = smoothstep(0.12, 0.46, form);
    float t23 = smoothstep(0.56, 0.90, form);
    return mix(mix(form1Col, form2Col, t12), form3Col, t23);
}

void main() {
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
    vec4 lavaBoilTex = textureLod(Noise3D, worldRel * 0.28 + vec3(0.0, -StTime * 0.22, 0.0), 0.0);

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
        float yMask = 1.0 - smoothstep(0.75, 2.85, abs(rel.y));
        if (yMask <= 0.005) {
            continue;
        }

        float sdf = evalCraterSdf(rel.xz, radius, st.w);
        if (sdf > 0.68) {
            continue;
        }

        float form = stSaturate(st.z);
        float cellScale = 1.05 / max(radius * 0.48, 1.35);
        float cellAa = worldFootprint * cellScale;
        float radialNorm = length(rel.xz) / radius;
        float surgeWave = 0.68 + 0.48 * stSafePow(0.5 + 0.5 * sin(StTime * 3.0 - radialNorm * 4.2 + st.w * 6.28318), 3.6);

        // 1. 扩大不规则焦黑炭化焦土晕染带（向外延伸至翘起碎块外缘），让深渊与草地自然咬合
        float charNoise = stNoise2(rel.xz * 0.65 + vec2(st.w * 23.0, -st.w * 11.0));
        float charFine = stNoise2(rel.xz * 1.95 - vec2(st.w * 7.0, st.w * 19.0));
        float scorchSdf = sdf - (charNoise - 0.46) * 0.24 - (charFine - 0.5) * 0.08;
        float scorchRing = (1.0 - smoothstep(-0.04, 0.60, scorchSdf)) * yMask * heat;
        float scorchChar = smoothstep(0.05, 0.72, scorchRing);

        // 坑外仅极稀疏主裂隙透出微弱余烬
        vec2 outerTilt;
        float outerEdge;
        vec4 outerFrac = evalBasaltFracture(rel.xz * cellScale, st.w, cellAa, outerTilt, outerEdge);
        float outerGate = smoothstep(0.54, 0.78, charNoise);
        float outerFade = stSafePow(1.0 - smoothstep(-0.02, 0.30, sdf), 2.2) * outerGate;
        float outerCrack = outerFrac.x * outerFade;
        float outerCore = outerFrac.y * outerFade;

        vec3 charredFloor = accCol * mix(1.0, 0.055, scorchChar * 0.92);
        vec3 scorchTint = vec3(0.003, 0.002, 0.006) * scorchChar;
        accCol = mix(accCol, charredFloor + scorchTint, scorchRing);
        craterEmit += evalNightfallMagmaColor(form, stSaturate(outerCore * 0.85))
                    * ((outerCrack * 0.44 + outerCore * 0.88) * yMask * heat * surgeWave);

        // 2. 坑内 8 步 3D 视差黑曜玄武岩深渊腔
        float cavityMask = (1.0 - smoothstep(-0.06, 0.02, sdf)) * yMask;
        if (cavityMask > 0.005) {
            float maxDepth = clamp(st.x, 0.8, 5.8);
            float downCos = max(abs(viewDir.y), 0.30);
            vec2 stepXZ = (viewDir.xz / downCos) * (maxDepth / 8.0);

            float hitFrac = 1.0;
            vec2 hitXZ = rel.xz;
            for (int stepIdx = 0; stepIdx < 8; stepIdx++) {
                float frac = (float(stepIdx) + 0.38 + (dither - 0.5) * 0.24) / 8.0;
                vec2 sampleXZ = rel.xz + stepXZ * (float(stepIdx) + 0.5);
                float sampleSdf = evalCraterSdf(sampleXZ, radius, st.w);
                float wallDepth = smoothstep(0.02, -0.52, sampleSdf);
                float rockShelf = stNoise2(sampleXZ * 0.95 + vec2(st.w * 9.0, -st.w * 4.0)) * 0.16;
                float layerDepth = stSaturate(wallDepth + rockShelf * wallDepth);
                if (frac >= layerDepth && hitFrac >= 0.999) {
                    hitFrac = frac;
                    hitXZ = sampleXZ;
                }
            }

            float wallSlope = 1.0 - hitFrac;
            vec2 slabTilt;
            float edgeDist;
            vec4 deepFrac = evalBasaltFracture(hitXZ * cellScale, st.w, cellAa * (1.0 + hitFrac * 0.55), slabTilt, edgeDist);
            float slabCrack = deepFrac.x;
            float slabCore = deepFrac.y;
            float slabTone = deepFrac.z;
            float wallBounce = deepFrac.w;

            // 用有机噪声门控各条岩缝的熔岩充盈度，配合不规则坑心沸腾深渊裂核（无车轮对称）
            float hitRadNorm = length(hitXZ) / radius;
            float warpRad = hitRadNorm + (stNoise2(hitXZ * 0.85 + vec2(st.w * 11.3, -st.w * 5.7)) - 0.5) * 0.28;
            float fissureGate = smoothstep(0.32, 0.72, stNoise2(hitXZ * 0.75 + vec2(st.w * 17.0, st.w * 9.0)));
            float centerFocus = 1.0 - smoothstep(0.18, 0.86, warpRad);
            float crackActivity = stSaturate(centerFocus * 0.85 + fissureGate * (1.0 - smoothstep(0.45, 0.98, hitRadNorm)) * 0.65);

            float lavaMask = slabCrack * crackActivity;
            float hotMaskRaw = slabCore * stSaturate(centerFocus * 1.15 + fissureGate * 0.45);

            // 坑心最深处的不规则沸腾熔岩裂潭（透出深紫与古金慢涌岩浆，浮岩黑块点缀其中）
            float coreDepth = smoothstep(0.52, 0.98, hitFrac);
            float boil = 0.64 + 0.62 * stSafePow(lavaBoilTex.r, 1.7);
            float poolShape = smoothstep(0.42, 0.08, warpRad) * coreDepth;
            float floatIsland = smoothstep(0.16, 0.34, edgeDist);
            float abyssPool = poolShape * (0.28 + 0.72 * (1.0 - floatIsland)) * (0.55 + 0.45 * lavaBoilTex.r);

            // 碎玄武岩巨板凹凸法线与冷黑曜折棱反光
            vec3 rockN = normalize(vec3(slabTilt.x + (lavaBoilTex.g - 0.5) * 0.30, 1.0, slabTilt.y + (lavaBoilTex.b - 0.5) * 0.30));
            float ndl = stSaturate(dot(rockN, keyLight));
            vec3 hVec = normalize(keyLight - viewDir);
            float rockSpec = stSafePow(stSaturate(dot(rockN, hVec)), 42.0) * (1.0 - slabCrack);

            float terrace = smoothstep(0.80, 0.96, fract(hitFrac * 4.0));
            float grooveAo = mix(1.0, 0.14, slabCrack * (1.0 - lavaMask));
            vec3 rockWall = mix(vec3(0.0085, 0.0062, 0.015), vec3(0.0014, 0.0008, 0.0032), hitFrac);
            rockWall *= (0.52 + 0.76 * slabTone) * (0.38 + 0.90 * ndl) * grooveAo;
            rockWall += vec3(0.16, 0.15, 0.25) * rockSpec * (0.30 + 0.36 * wallSlope) * grooveAo;
            rockWall += vec3(0.015, 0.012, 0.028) * terrace * wallSlope * 0.68;

            float pulse = (0.78 + 0.24 * sin(StTime * 2.8 + st.w * 6.28318 + slabTone * 6.28318)) * surgeWave;
            float glowMask = stSaturate(lavaMask * (0.62 + 0.48 * coreDepth) + abyssPool * 0.90) * heat * pulse;
            float hotMask = stSaturate(hotMaskRaw * (0.65 + 0.75 * centerFocus + 0.45 * coreDepth) * boil + abyssPool * 0.65 * boil) * heat * pulse;

            vec3 magmaGlowCol = evalNightfallMagmaColor(form, stSaturate(lavaMask * 0.32 + abyssPool * 0.28));
            vec3 magmaCoreCol = evalNightfallMagmaColor(form, stSaturate(0.74 + centerFocus * 0.24));

            vec3 bounceCol = magmaGlowCol * (wallBounce * crackActivity * (1.0 - lavaMask) * heat * 0.11 * surgeWave);
            vec3 cavityColor = rockWall + bounceCol + magmaGlowCol * (glowMask * 0.13) + magmaCoreCol * (hotMask * 0.18);
            vec3 cavityEmit = magmaGlowCol * (glowMask * 0.92) + magmaCoreCol * (hotMask * 1.98);

            accCol = mix(accCol, cavityColor, cavityMask * (0.88 + 0.12 * heat));
            craterEmit += cavityEmit * (cavityMask * (0.54 + 0.46 * heat));
        }
    }

    vec3 finalEmit = prevEmit + craterEmit * (1.0 - bodyOcc);
    outColor = vec4(stSanitize(accCol), 1.0);
    outEmit = vec4(clamp(stSanitize(finalEmit), vec3(0.0), vec3(4.5)), 0.0);
}
