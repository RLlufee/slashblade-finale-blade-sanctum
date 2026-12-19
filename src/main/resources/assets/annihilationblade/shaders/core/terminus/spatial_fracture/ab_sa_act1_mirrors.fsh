#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_sa_common.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SA 导演过场 · Prologue 真 3D 碎屏破界转场 & Act I「万象碎界·镜面裂谷」
// 双输出 MRT（outColor + outEmit），100% 原画冷靛色板（0% 暖金）
//   - 当 BreakMeta.x > 0.001（Prologue 46~56t 碎屏破界转场）：
//       将真实 Minecraft 线性场景 Sampler0 物理炸裂为 28 块带厚晶侧边与 3D 透视翻转的碎镜片向外掀开，
//       镜片背后直接露出万象碎镜裂谷！
//   - Act I 主体（56~136t）：
//       6 层深度纵深旋转厚晶空间碎镜群悬于极夜星渊，每片碎镜正面实时采样 WorldCapture 360° 真实战场
//       （倒悬/倾斜/错位折射玩家的建筑与山川），冰青与克制裂界洋红的高速居合斩线在镜间弹射切碎空间！
// =================================================================================================

uniform sampler2D Sampler0; // 实景交叉帧（Prologue 碎屏源）
uniform sampler2D Sampler1; // 实景上游 Emit
uniform sampler2D Sampler2; // WorldCapture 3×2 立方图集
uniform sampler2D Sampler3; // 1024² 冷靛哈勃星云图集 (TERMINUS_CAUSALITY_NEBULA)
uniform sampler2D Sampler4; // 64×64 蓝噪声
uniform sampler3D Noise3D;  // 64³ 体积噪声（GL_TEXTURE12）

uniform vec2 OutSize;
uniform vec4 FrameMeta;  // x=frameIdx, y=timeSec, z=seed01, w=qualitySteps
uniform vec4 ActMeta;    // x=actProgress(0..1), y=opacity(0..1), z=worldCaptureFaceSize, w=worldCaptureReady(0/1)
uniform vec4 BreakMeta;  // x=碎屏转场进度(0=纯Act1, 0..1=真实世界炸裂掀开), y=hasPrevEmit(0/1), z=camRollRad, w=slashIntensity(0..1)

in vec2 texCoord;
out vec4 outColor;
out vec4 outEmit;

// 在三维旋转纵深层中评估一片或多片悬浮厚晶空间碎镜（含真实 WorldCapture 战场映射）
void evalMirrorCanyon(
    vec2 screenP, float t, float actP, float seed, float wcFace, float wcReady, float slashPower,
    out vec3 canyonCol, out vec3 canyonEmit
) {
    float aspect = OutSize.x / max(OutSize.y, 1.0);
    vec3 rayDir = normalize(vec3(screenP * 0.92, -1.0));

    // 1. 极夜冷靛星渊基底 + 1024² 预烘焙冷靛星云（深黑压底，强对比衬托亮锋碎镜）
    vec3 bg = abSaDeepStarfield(rayDir, t) * 0.82;
    vec2 nebUv = fract(vec2(atan(rayDir.x, -rayDir.z) / ST_TAU + 0.5 + actP * 0.06, rayDir.y * 0.5 + 0.5));
    vec3 neb = max(stSanitize(textureLod(Sampler3, nebUv, 0.0).rgb), vec3(0.0));
    float nebLuma = pow(clamp(stLuma(neb), 0.0, 1.0), 1.55);
    vec3 coldNeb = mix(AB_SA_ROYAL, AB_SA_INDIGO, 0.48) * (nebLuma * 0.26) + neb * vec3(0.18, 0.38, 0.82) * 0.14;
    bg += coldNeb * (0.35 + 0.35 * smoothstep(0.0, 0.85, 1.0 - abs(screenP.y)));

    // 镜面裂谷中央深渊引力隧道透视微芒
    float rC = length(screenP);
    float tunnelGlow = exp(-rC * rC * 4.5) * 0.16;
    bg += AB_SA_ROYAL * tunnelGlow;

    canyonCol = bg;
    canyonEmit = vec3(0.0);

    // 2. 5 层前后纵深旋转厚晶碎镜群（由远及近绘制，自然实现透视遮挡与视差翻飞！）
    for (int layer = 0; layer < 5; layer++) {
        float lf = float(layer);
        // 每层沿 -Z 朝镜头高速穿行，营造坠入无穷碎镜回廊的宏大纵深感
        float zSpeed = 0.72 + lf * 0.22;
        float zCycle = fract(lf * 0.21 + actP * zSpeed + seed * 0.37);
        float depth = mix(3.4, 0.52, zCycle);
        float layerFade = smoothstep(0.02, 0.16, zCycle) * (1.0 - smoothstep(0.84, 0.99, zCycle));
        if (layerFade <= 0.005) {
            continue;
        }

        // 围绕光轴缓慢倾转并让出屏幕中央狭长视觉走廊，避免挡死正中焦点
        float spinAng = (lf * 0.68 - 1.2) + actP * (0.42 + lf * 0.12) * ((layer & 1) == 0 ? 1.0 : -1.0);
        vec2 pRot = stRot2(spinAng) * screenP;
        vec2 pScaled = pRot * (depth * 2.15) + vec2(seed * 9.7 + lf * 3.1, -actP * 0.85 + lf * 2.3);

        vec4 vor = abSaVoronoiShards(pScaled, 0.90);
        float edgeD = vor.x;
        float shardId = vor.y;
        vec2 localP = vor.zw;

        // 稀疏化：只保留约 38% 的细胞为真实悬浮厚晶碎镜，其余留作极夜深渊呼吸负空间！
        float keepShard = step(0.60, shardId);
        // 中央走廊在远景适度镂空，近景零星掠过边缘形成强烈速度感
        float centerHole = smoothstep(0.16, 0.44, length(screenP) + (1.0 - zCycle) * 0.24);
        float mask = keepShard * centerHole * smoothstep(0.018, 0.036, edgeD) * layerFade;

        if (mask > 0.01) {
            // 碎镜自身 3D 翻滚倾斜法线
            vec2 rnd = abSaHash22(vec2(shardId * 53.1 + lf * 11.7, seed * 17.3));
            float flipPh = t * (0.85 + rnd.x * 1.15) + rnd.y * ST_TAU;
            vec3 shardN = normalize(vec3(cos(flipPh) * 0.65, sin(flipPh) * 0.55, 1.0));
            vec3 reflDir = reflect(rayDir, shardN);

            // 碎镜核心：实时把玩家刚才所在的真实 Minecraft 战场（WorldCapture）折射进碎镜并倒悬错位！
            vec3 mirrorInterior;
            if (wcReady > 0.5) {
                vec3 invertedRefl = normalize(vec3(reflDir.x, -reflDir.y * 0.85 + 0.15, reflDir.z));
                vec3 capCol = abSaSampleWorldCapture(Sampler2, invertedRefl, wcFace).rgb;
                float cl = stLuma(capCol);
                vec3 cooled = mix(vec3(cl) * AB_SA_ROYAL * 0.72, capCol * vec3(0.32, 0.55, 1.05), 0.48);
                mirrorInterior = mix(abSaDeepStarfield(reflDir, t) * 0.65, cooled * 0.68, 0.62);
            } else {
                vec3 n3 = textureLod(Noise3D, vec3(localP * 1.8, shardId + t * 0.08), 0.0).rgb;
                mirrorInterior = mix(AB_SA_ABYSS * 0.5, AB_SA_ROYAL * 0.42, n3.r) + AB_SA_CYAN * (n3.g * 0.10);
            }

            // 极锐 1.5~2px 单侧迎光厚晶倒角（一侧炽亮冰青/铂银，另一侧沉黑黑曜！）
            vec2 lightDir2 = normalize(vec2(0.65, 0.76));
            float litSide = smoothstep(0.10, 0.82, dot(normalize(localP + vec2(1.0e-4)), lightDir2));
            float bevel = (1.0 - smoothstep(0.018, 0.052, edgeD)) * (0.06 + 0.94 * litSide);
            float darkBack = (1.0 - smoothstep(0.018, 0.055, edgeD)) * (1.0 - litSide);
            float glint = pow(max(dot(shardN, normalize(vec3(0.4, 0.6, 0.7))), 0.0), 12.0) * 0.55;
            float depthDim = mix(0.35, 1.0, zCycle);

            vec3 shardBody = mirrorInterior * (0.72 * depthDim) * (1.0 - darkBack * 0.72)
                           + AB_SA_SILVER * (glint * depthDim)
                           + AB_SA_CYAN * (bevel * 0.55 * depthDim);
            canyonCol = mix(canyonCol, shardBody, mask * 0.94);

            // 仅迎光极锐倒角冲上 Bloom 阈值
            vec3 edgeCol = mix(AB_SA_CYAN, AB_SA_SILVER, rnd.x * 0.42);
            canyonEmit += edgeCol * (bevel * mask * (2.25 + 1.35 * depthDim));
        }
    }

    // 3. 镜间反复反射弹射的高速冰青 × 克制裂界洋红居合斩线（6 条错位折线，制造空间被层层切碎的动感）
    if (slashPower > 0.01) {
        for (int s = 0; s < 6; s++) {
            float sf = float(s);
            float cycle = fract(actP * 2.2 + sf * 0.173 + seed * 0.41);
            float sFade = smoothstep(0.0, 0.12, cycle) * (1.0 - smoothstep(0.35, 0.82, cycle));
            if (sFade <= 0.005) {
                continue;
            }
            float ang = sf * 1.09 + seed * 5.2 + floor(actP * 2.2 + sf * 0.173) * 0.73;
            vec2 nrm = vec2(cos(ang), sin(ang));
            vec2 dir = vec2(-nrm.y, nrm.x);
            float off = (fract(sf * 0.37 + seed) - 0.5) * 0.65;
            float along = dot(screenP, dir);
            float dLine = abs(dot(screenP, nrm) - off);
            // 沿线推进的刀锋斩头
            float headPos = mix(-aspect * 0.85, aspect * 0.85, clamp(cycle * 2.6, 0.0, 1.0));
            float tailPos = headPos - 0.95;
            float segMask = smoothstep(tailPos, tailPos + 0.35, along) * (1.0 - smoothstep(headPos - 0.06, headPos + 0.04, along));

            float darkCore = exp(-dLine * 165.0) * segMask * sFade;
            float razorGlow = exp(-dLine * 280.0) * segMask * sFade;
            float sheath = exp(-dLine * 52.0) * segMask * sFade;
            vec3 slashTint = (s == 2 || s == 5) ? mix(AB_SA_CYAN, AB_SA_MAGENTA, 0.62) : mix(AB_SA_CYAN, AB_SA_INDIGO, 0.25);

            canyonCol = mix(canyonCol, AB_SA_ABYSS * 0.3, darkCore * 0.75 * slashPower);
            canyonEmit += (slashTint * sheath * 1.55 + AB_SA_STAR_WHITE * razorGlow * 4.4) * slashPower;
        }
    }
}

void main() {
    vec2 uv = texCoord;
    float aspect = OutSize.x / max(OutSize.y, 1.0);
    vec2 screenP = (uv - 0.5) * vec2(aspect, 1.0);
    float roll = BreakMeta.z;
    if (abs(roll) > 1.0e-4) {
        screenP = stRot2(roll) * screenP;
    }

    float timeSec = FrameMeta.y;
    float seed = FrameMeta.z;
    float actP = clamp(ActMeta.x, 0.0, 1.0);
    float opacity = clamp(ActMeta.y, 0.0, 1.0);
    float wcFace = max(ActMeta.z, 32.0);
    float wcReady = ActMeta.w;
    float breakProg = clamp(BreakMeta.x, 0.0, 1.0);
    float slashPower = clamp(BreakMeta.w, 0.0, 1.0);

    vec3 canyonCol;
    vec3 canyonEmit;
    evalMirrorCanyon(screenP, timeSec, actP, seed, wcFace, wcReady, slashPower, canyonCol, canyonEmit);

    vec3 finalCol = canyonCol;
    vec3 finalEmit = canyonEmit;

    // ─── Prologue 46~56t 真 3D 碎屏破界转场：真实世界视口炸成 28 块带色散与 3D 倾角碎镜片向外掀开！ ───
    if (breakProg > 0.002 && breakProg < 0.998) {
        vec3 realWorld = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
        vec3 realEmit = (BreakMeta.y > 0.5) ? max(stSanitize(textureLod(Sampler1, uv, 0.0).rgb), vec3(0.0)) : vec3(0.0);

        // 非均匀中心辐射状玻璃炸裂拓扑（中心先裂开，四周碎块逐波向外掀翻飞散）
        vec2 shatterGrid = screenP * 4.2 + vec2(seed * 13.7, -seed * 8.9);
        vec4 vor = abSaVoronoiShards(shatterGrid, 0.92);
        float edgeD = vor.x;
        float shardId = vor.y;
        vec2 shardCenterP = screenP + vor.zw / 4.2;
        float distC = length(shardCenterP);

        // 从爆心向外波次起飞
        float waveStart = clamp(distC * 0.42 + shardId * 0.16, 0.0, 0.52);
        float localFly = clamp((breakProg - waveStart) / max(1.0 - waveStart, 0.25), 0.0, 1.0);
        float flyEase = localFly * localFly * (3.0 - 2.0 * localFly);

        // 碎镜片未飞走前显示错位旋转的真实世界画面；飞开间隙露出极黑冷靛异界深渊！
        float crackGap = mix(0.005, 0.30, flyEase);
        float shardPresent = smoothstep(crackGap, crackGap + 0.014, edgeD) * (1.0 - smoothstep(0.72, 0.98, localFly));

        vec2 flyDir = normalize(shardCenterP + vec2(1.0e-4, 1.0e-4));
        vec2 shardUvShift = -flyDir * (flyEase * 0.18) + (abSaHash22(vec2(shardId * 29.0, seed)) - 0.5) * (flyEase * 0.06);
        vec2 suvR = clamp(uv + shardUvShift + flyDir * (0.007 * flyEase), vec2(0.001), vec2(0.999));
        vec2 suvG = clamp(uv + shardUvShift, vec2(0.001), vec2(0.999));
        vec2 suvB = clamp(uv + shardUvShift - flyDir * (0.007 * flyEase), vec2(0.001), vec2(0.999));

        vec3 shardScene = vec3(
            max(stSanitize(textureLod(Sampler0, suvR, 0.0).rgb).r, 0.0),
            max(stSanitize(textureLod(Sampler0, suvG, 0.0).rgb).g, 0.0),
            max(stSanitize(textureLod(Sampler0, suvB, 0.0).rgb).b, 0.0)
        );
        // 掀开瞬间碎镜片受深渊冷压暗 + 1.5px 极锐厚晶冰青裂边高光
        float bevel = smoothstep(crackGap + 0.024, crackGap + 0.003, edgeD) * shardPresent;
        shardScene = mix(shardScene, shardScene * vec3(0.48, 0.70, 1.08), flyEase * 0.62) * (1.0 - flyEase * 0.22);

        finalCol = mix(canyonCol, shardScene, shardPresent);
        vec3 crackGlow = mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.55) * (bevel * (3.2 + 2.4 * (1.0 - flyEase)));
        finalEmit = mix(canyonEmit, realEmit * (1.0 - flyEase * 0.7), shardPresent) + crackGlow;
    } else if (opacity < 0.995) {
        vec3 realWorld = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
        vec3 realEmit = (BreakMeta.y > 0.5) ? max(stSanitize(textureLod(Sampler1, uv, 0.0).rgb), vec3(0.0)) : vec3(0.0);
        finalCol = mix(realWorld, canyonCol, opacity);
        finalEmit = mix(realEmit, canyonEmit, opacity);
    }

    outColor = vec4(max(stSanitize(finalCol), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(finalEmit), vec3(0.0)), vec3(9.5)), 0.0);
}
