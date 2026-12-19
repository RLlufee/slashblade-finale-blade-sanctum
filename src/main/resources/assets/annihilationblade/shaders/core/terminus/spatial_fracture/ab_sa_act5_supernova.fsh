#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_sa_common.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SA 导演过场 · Act V「碎星超新星·破镜回场」
// 双输出 MRT（outColor + outEmit），100% 原画冷靛宇宙色板（0% 暖金，绝不惨白洗屏）：
//   1. 开场前 0.35s：黑屏沿第 4 拍居合斩痕上下左右物理劈开掀飞，露出裂口后暴涨的冷靛碎星超新星；
//   2. 主体超新星：深渊暗尘丝状脉络压底 + 皇家深蓝/电光靛紫膨胀星云壳 + 空间冰青/铂银双重冲击环 + 极克制裂界洋红撕裂尖；
//   3. 尾段破镜回场（reentryProg 0..1）：碎镜星流高速旋转重组，将真实 Minecraft 战场（Sampler0）拉近拼合无缝回场！
// =================================================================================================

uniform sampler2D Sampler0; // 回场实景画面（crossfadeMode 时绑定实景）或上一幕源
uniform sampler2D Sampler1; // 回场实景 Emit
uniform sampler2D Sampler2; // 1024² 冷靛星云图集 (TERMINUS_NEBULA_DISK)
uniform sampler2D Sampler3; // 64×64 蓝噪声
uniform sampler3D Noise3D;  // 64³ 体积噪声（GL_TEXTURE12）

uniform vec2 OutSize;
uniform vec4 FrameMeta; // x=frameIdx, y=timeSec, z=seed01, w=0
uniform vec4 NovaMeta;  // x=actProgress(0..1), y=curtainSplit(0..1), z=reentryMix(0..1), w=hasPrevEmit(0/1)

in vec2 texCoord;
out vec4 outColor;
out vec4 outEmit;

void main() {
    vec2 uv = texCoord;
    float aspect = OutSize.x / max(OutSize.y, 1.0);
    vec2 screenP = (uv - 0.5) * vec2(aspect, 1.0);

    float t = FrameMeta.y;
    float seed = FrameMeta.z;
    float actP = clamp(NovaMeta.x, 0.0, 1.0);
    float split = clamp(NovaMeta.y, 0.0, 1.0);
    float reentry = clamp(NovaMeta.z, 0.0, 1.0);

    float r = length(screenP);
    float ang = atan(screenP.y, screenP.x);
    vec3 rayDir = normalize(vec3(screenP * 0.95, -1.0));

    // ─── 1. 极夜星渊底 + 爆发膨胀的多层冷靛碎星超新星（暗尘脉络守住立体层次，绝不洗白！） ───
    vec3 col = abSaDeepStarfield(rayDir, t);
    vec3 emit = vec3(0.0);

    float expand = smoothstep(0.0, 0.72, actP);
    float easeExp = 1.0 - pow(1.0 - expand, 2.6);
    float coolDown = 1.0 - smoothstep(0.68, 1.0, actP) * 0.45;

    // 对数径向流动纹理（采用无缝圆周方向 + 径向，0 极角接缝！）
    vec2 dirU = vec2(cos(ang), sin(ang));
    vec3 n3a = textureLod(Noise3D, vec3(dirU * (1.25 + r * 0.9), r * 1.4 - actP * 2.2 + seed), 0.0).rgb;
    vec3 n3b = textureLod(Noise3D, vec3(dirU * 2.8, r * 3.1 - actP * 3.6 + 0.37), 0.0).rgb;
    vec2 diskUv = fract(vec2(ang / ST_TAU + 0.5 + actP * 0.08, clamp(r * 0.55 - actP * 0.32 + 0.45, 0.02, 0.98)));
    vec3 diskTex = max(stSanitize(textureLod(Sampler2, diskUv, 0.0).rgb), vec3(0.0));
    float diskLuma = stLuma(diskTex);

    // 1a. 浓重暗尘吸收丝带（拉高黑白与宝石冷蓝反差，彻底消除雾蒙蒙质感！）
    float dustAbsorb = smoothstep(0.32, 0.72, n3a.r * 0.62 + n3b.g * 0.38) * smoothstep(0.08, 0.52, r);
    // 1b. 核心奇点冷星核（克制半径 + 中心漆黑视界眼，绝不洗白！）
    float coreRad = mix(0.05, 0.20, easeExp);
    float coreBody = exp(-pow(r / max(coreRad, 0.02), 2.1));
    float darkEye = exp(-pow(r / max(coreRad * 0.44, 0.01), 3.2)) * smoothstep(0.14, 0.50, actP);

    // 1c. 双重膨胀冷靛冲击波环（外环锐利冰青冲击波 + 内环平滑电光靛紫/极克制洋红电离刃）
    float shockR1 = mix(0.08, 1.24, easeExp);
    float shockR2 = mix(0.05, 0.82, pow(expand, 1.35));
    float ring1 = exp(-pow((r - shockR1) / 0.032, 2.0)) * (0.58 + 0.42 * n3a.g) * (1.0 - easeExp * 0.38);
    float ring2 = exp(-pow((r - shockR2) / 0.022, 2.0)) * (0.55 + 0.45 * smoothstep(0.30, 0.75, n3a.b));

    // 1d. 高反差径向爆发星流丝束 + 锋利韦布 8 芒星针
    float rayFilaments = pow(clamp(n3a.b * 0.45 + diskLuma * 0.72, 0.0, 1.0), 2.65) * exp(-r * 1.55);
    float spikeH = exp(-abs(screenP.y) * 145.0 - abs(screenP.x) * 1.9);
    float spikeV = exp(-abs(screenP.x) * 145.0 - abs(screenP.y) * 2.4) * 0.68;
    float spikeDiag = exp(-abs(screenP.x + screenP.y) * 120.0 - r * 2.5) * 0.42
                    + exp(-abs(screenP.x - screenP.y) * 120.0 - r * 2.5) * 0.42;
    float starBurst = (spikeH + spikeV + spikeDiag) * (1.0 - smoothstep(0.48, 0.95, actP) * 0.72);

    vec3 nebulaShell = mix(AB_SA_ROYAL, AB_SA_INDIGO, smoothstep(0.25, 0.78, n3a.g)) * (rayFilaments * 1.55 + diskLuma * exp(-r * 1.35) * 0.48);
    nebulaShell *= (1.0 - dustAbsorb * 0.78);

    vec3 shockCol1 = mix(AB_SA_CYAN, AB_SA_SILVER, 0.30) * ring1;
    vec3 shockCol2 = mix(AB_SA_INDIGO, AB_SA_MAGENTA, 0.58 * smoothstep(0.40, 0.80, n3a.g)) * ring2;

    col = col * 0.75
        + nebulaShell * coolDown
        + shockCol1 * 0.92
        + shockCol2 * 0.85
        + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.52) * (coreBody * 1.05 * coolDown);
    // 中心压出极深黑曜奇点眼，与星白锋芒形成爆裂对比
    col = mix(col, vec3(0.002, 0.005, 0.018), darkEye * 0.94);

    emit += shockCol1 * 3.4
          + shockCol2 * 2.6
          + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.60) * ((coreBody * (1.0 - darkEye * 0.92) * 3.2 + starBurst * 4.2) * coolDown);

    // ─── 2. 外围飞散的黑曜厚晶碎镜框景（仅在外环 r > 0.34 出现，绝不用灰白六边形遮糊超新星核心！） ───
    float edgeFrame = smoothstep(0.30, 0.62, r);
    if (edgeFrame > 0.01) {
        for (int m = 0; m < 2; m++) {
            float mf = float(m);
            float zT = fract(actP * (1.45 + mf * 0.55) + mf * 0.42);
            vec2 pSh = stRot2(mf * 0.9 + actP * 0.55) * screenP * mix(6.8, 1.85, zT);
            vec4 vor = abSaVoronoiShards(pSh + vec2(seed * 7.3 + mf * 4.1), 0.92);
            float keep = step(0.74, vor.y) * smoothstep(0.018, 0.036, vor.x) * edgeFrame;
            float fadeM = smoothstep(0.05, 0.22, zT) * (1.0 - smoothstep(0.78, 0.98, zT));
            float bevel = (1.0 - smoothstep(0.018, 0.052, vor.x)) * keep * fadeM;
            // 深黑曜镜面压底 + 1.5px 极锐冰青/铂银棱边（高级冷玻璃感）
            col = mix(col, AB_SA_ABYSS * 0.45 + AB_SA_ROYAL * 0.18, keep * fadeM * 0.72);
            emit += mix(AB_SA_CYAN, AB_SA_SILVER, vor.y) * (bevel * 3.4);
        }
    }

    // ─── 3. 开场劈开黑幕特效（split 0 -> 1：沿 -0.18 rad 居合主斩痕上下物理裂开掀走黑屏！） ───
    if (split < 0.995) {
        vec2 nrm = vec2(cos(-0.18), sin(-0.18));
        float sideD = abs(dot(screenP, nrm));
        float openHalf = pow(split, 1.65) * 1.15;
        float curtain = smoothstep(openHalf, openHalf + 0.022, sideD);
        float cutEdge = exp(-abs(sideD - openHalf) * 165.0) * (1.0 - split * 0.6);
        col = mix(col, AB_SA_BP_INK, curtain);
        emit = mix(emit, vec3(0.0), curtain) + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.65) * (cutEdge * 6.5);
    }

    // ─── 4. 尾段破镜回场交叉融合（reentry 0 -> 1：玻璃拼合重组回 Minecraft 真实战场） ───
    if (reentry > 0.004) {
        vec3 worldCol = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
        vec3 worldEmit = (NovaMeta.w > 0.5) ? max(stSanitize(textureLod(Sampler1, uv, 0.0).rgb), vec3(0.0)) : vec3(0.0);

        vec4 vorR = abSaVoronoiShards(screenP * 4.5 + vec2(seed * 11.7), 0.90);
        float cellDelay = vorR.y * 0.35 + (1.0 - clamp(r, 0.0, 1.0)) * 0.25;
        float cellBack = smoothstep(cellDelay, cellDelay + 0.38, reentry * 1.25);
        float stitchEdge = (1.0 - smoothstep(0.0, 0.04, vorR.x)) * sin(cellBack * ST_PI);

        col = mix(col, worldCol, cellBack);
        emit = mix(emit, worldEmit, cellBack) + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.5) * (stitchEdge * 3.6);
    }

    outColor = vec4(max(stSanitize(col), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(9.5)), 0.0);
}
