#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_sa_common.glsl>

// =================================================================================================
// 湮灭之刃 SA 过场 · Act V「四维超立方体双层拓扑与视角归体」
// 双输出 MRT（outColor + outEmit），使用冷靛色板（0% 暖金）：
//   1. 开场过渡（curtainSplit 0->1）：沿用 Act IV 第 4 拍多边形碎裂网格；
//   2. 画面主体为 3D 相机近平面裁剪透视的双层反向旋转 4D 超立方体（Dual-Manifold Hyper-Tesseract）：
//      - 外层 16 顶点 32 条深色立体主梁与内核反向四维旋转的嵌套超立方体结构；
//      - 恒定屏幕像素宽度（1.5px 青白/银白/靛紫双侧倒角亮边 + 深色梁腹遮挡背景辉光），
//        推进至 0.09m 距离仍保持暗色梁腹与窄边缘对比，避免整体提亮；
//   3. 归体动作时序：
//      - [370~414t] 双层 4D 超立方体在暗色碎裂背景中内外旋转折叠；
//      - [414~427t 蓄势（coilTension 0->1）] 超立方体后撤并加快旋转，中心孔洞显示高对比度蓝色调本体画面；
//      - [427~442.2t 前推（slamBallistic 0->1）] 保持低亮度背景并叠加径向白青速度线；
//        4D 超立方体按指数加速度向镜头推进，末段 2.5t 内中心本体画面扩张至全屏；
//      - [442.2~456t 撞击后段（impactAftermath 0->1）] 本体画面叠加径向棱镜折射波纹，
//        带折射边缘的多边形暗色残片（不使用胶囊形）向视野四角飞散衰减。
// =================================================================================================

uniform sampler2D Sampler0; // 玩家真实本体视角画面（420t 起实时绑定 st.currentSceneTex）
uniform sampler2D Sampler1; // 玩家真实本体视角 Emit
uniform sampler2D Sampler2; // 1024² 冷靛星云图集 (TERMINUS_NEBULA_DISK)
uniform sampler2D Sampler3; // 64×64 蓝噪声
uniform sampler3D Noise3D;  // 64³ 体积噪声（GL_TEXTURE12）

uniform vec2 OutSize;
uniform vec4 FrameMeta; // x=frameIdx, y=timeSec, z=seed01, w=0
uniform vec4 NovaMeta;  // x=actProgress(0..1), y=curtainSplit(0..1), z=reentryMix(0..1), w=hasWorldEmit(0/1)
uniform vec4 SlamMeta;  // x=coilTension(0..1), y=slamBallistic(0..1), z=impactAftermath(0..1), w=hasWorldScene(0/1)

in vec2 texCoord;
out vec4 outColor;
out vec4 outEmit;

// 不规则多边形碎块 SDF（用于撞击后飞散残片，避免圆头胶囊外形）
float sdSharpShatterShard(vec2 p, vec2 sz, float v) {
    vec2 q = p / max(sz, vec2(0.01));
    float d = dot(q, vec2(cos(0.28 + v * 0.4), sin(0.28 + v * 0.4))) - 0.78;
    d = max(d, dot(q, vec2(cos(1.75 - v * 0.3), sin(1.75 - v * 0.3))) - 0.85);
    d = max(d, dot(q, vec2(cos(3.05 + v * 0.35), sin(3.05 + v * 0.35))) - 0.74);
    d = max(d, dot(q, vec2(cos(-1.42 - v * 0.25), sin(-1.42 - v * 0.25))) - 0.82);
    return d * min(sz.x, sz.y);
}

// 3D 相机空间近裁剪面晶梁投影与屏幕距离记录
void accumStrut3D(
    vec2 screenP, vec3 pA, vec3 pB, float focal, float radius3D, float strutKind,
    inout float bestDepth, inout float bestDist2D, inout float bestHalfW, inout float bestKind,
    inout float glowAccum, inout float glowKindAccum
) {
    const float NEAR_Z = 0.085;
    float dA = -pA.z;
    float dB = -pB.z;
    if (dA < NEAR_Z && dB < NEAR_Z) {
        return;
    }

    vec3 cA = pA;
    vec3 cB = pB;
    if (dA < NEAR_Z) {
        float k = (NEAR_Z - dA) / max(dB - dA, 1.0e-4);
        cA = mix(pA, pB, k);
    } else if (dB < NEAR_Z) {
        float k = (NEAR_Z - dB) / max(dA - dB, 1.0e-4);
        cB = mix(pB, pA, k);
    }

    float zA = -cA.z;
    float zB = -cB.z;
    vec2 sA = cA.xy * (focal / zA);
    vec2 sB = cB.xy * (focal / zB);

    vec2 ba = sB - sA;
    float len2 = dot(ba, ba);
    float h = (len2 > 1.0e-7) ? clamp(dot(screenP - sA, ba) / len2, 0.0, 1.0) : 0.0;
    float dist2D = length((screenP - sA) - ba * h);

    float invDepth = mix(1.0 / zA, 1.0 / zB, h);
    float depth = 1.0 / max(invDepth, 1.0e-3);

    // 3D 晶梁屏幕透视半宽（远处较窄，推进至 0.09m 时显著加宽）
    float halfW = clamp(radius3D * focal / depth, 0.0018, 0.082);

    // 屏幕空间恒定宽度外晕（按像素尺度计算，避免近距离放大为大面积亮雾）
    float outDist = max(dist2D - halfW * 0.88, 0.0);
    float g = exp(-outDist * 235.0) * clamp(1.45 / (0.55 + depth * 0.35), 0.35, 1.35);
    glowAccum += g;
    glowKindAccum += g * strutKind;

    if (dist2D < halfW && depth < bestDepth) {
        bestDepth = depth;
        bestDist2D = dist2D;
        bestHalfW = halfW;
        bestKind = strutKind;
    }
}

void main() {
    vec2 uv = texCoord;
    float aspect = OutSize.x / max(OutSize.y, 1.0);
    vec2 screenP = (uv - 0.5) * vec2(aspect, 1.0);

    float t = FrameMeta.y;
    float seed = FrameMeta.z;
    float actP = clamp(NovaMeta.x, 0.0, 1.0);
    float split = clamp(NovaMeta.y, 0.0, 1.0);
    float hasWorldEmit = NovaMeta.w;

    float coil = clamp(SlamMeta.x, 0.0, 1.0);
    float slam = clamp(SlamMeta.y, 0.0, 1.0);
    float aftermath = clamp(SlamMeta.z, 0.0, 1.0);
    float hasWorldScene = SlamMeta.w;

    float r = length(screenP);
    float ang = stSafeAtan(screenP.y, screenP.x);
    vec2 dirU = vec2(cos(ang), sin(ang));
    float focal = 1.16;
    vec3 rayDir = normalize(vec3(screenP, -focal));

    // =============================================================================================
    // 阶段 B（442.2~456t / aftermath > 0）：本体画面径向波纹与多边形暗色残片飞散
    // =============================================================================================
    if (aftermath > 0.001) {
        float clearFade = 1.0 - smoothstep(0.74, 0.99, aftermath);
        float shockR = mix(0.04, 1.72, pow(aftermath, 0.56));
        float shockBand = exp(-pow((r - shockR) / 0.048, 2.0)) * clearFade;
        float razorWave = exp(-abs(r - shockR) * 280.0) * clearFade;

        // 撞击时刻的画面弹性缩放震荡
        float impactZoom = 1.0 - 0.068 * exp(-aftermath * 6.5) * cos(aftermath * 16.0);
        vec2 baseUv = (uv - 0.5) * impactZoom + 0.5;
        vec2 shockDisp = dirU * (shockBand * 0.026);

        vec3 worldCol;
        vec3 worldEmit = vec3(0.0);
        if (hasWorldScene > 0.5) {
            vec2 uvR = clamp(baseUv + shockDisp * 1.32, vec2(0.001), vec2(0.999));
            vec2 uvG = clamp(baseUv + shockDisp * 0.85, vec2(0.001), vec2(0.999));
            vec2 uvB = clamp(baseUv + shockDisp * 0.38, vec2(0.001), vec2(0.999));
            worldCol = vec3(
                max(stSanitize(textureLod(Sampler0, uvR, 0.0).rgb).r, 0.0),
                max(stSanitize(textureLod(Sampler0, uvG, 0.0).rgb).g, 0.0),
                max(stSanitize(textureLod(Sampler0, uvB, 0.0).rgb).b, 0.0)
            );
            if (hasWorldEmit > 0.5) {
                worldEmit = max(stSanitize(textureLod(Sampler1, uvG, 0.0).rgb), vec3(0.0));
            }
        } else {
            worldCol = abSaDeepStarfield(rayDir, t);
        }

        vec3 col = worldCol;
        vec3 emit = worldEmit;

        // 冲击波前沿 1.5px 青白色亮线
        col += mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.55) * (razorWave * 0.75);
        emit += mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.55) * (razorWave * 3.8 + shockBand * 1.05);

        // 14 块不规则多边形暗色残片（含棱镜折射与 1.2px 青白色窄亮边，避免胶囊形轮廓）
        if (clearFade > 0.005) {
            float blastT = pow(aftermath, 0.66);
            for (int s = 0; s < 14; s++) {
                float sf = float(s);
                vec3 sh = abSaHash33(vec3(sf * 13.7 + seed * 19.0, sf * 5.3, seed * 31.1));
                float sAng = sf * (ST_TAU / 14.0) + (sh.x - 0.5) * 0.34 + seed * ST_TAU;
                vec2 outDir = vec2(cos(sAng), sin(sAng));
                vec2 shardCenter = outDir * mix(0.22 + sh.y * 0.16, 1.45 + sh.z * 0.48, blastT);

                float rotA = sAng + 0.6 + aftermath * (3.8 + sh.y * 3.2) * ((s & 1) == 0 ? 1.0 : -1.0);
                vec2 lp = stRot2(-rotA) * (screenP - shardCenter);
                // 窄长楔形碎块尺度
                vec2 shardSz = vec2(mix(0.16, 0.065, aftermath) * (0.75 + 0.55 * sh.z),
                                    mix(0.052, 0.020, aftermath) * (0.65 + 0.60 * sh.x));
                float sd = sdSharpShatterShard(lp, shardSz, sh.y);

                if (sd < 0.015) {
                    float inShard = (1.0 - smoothstep(-0.002, 0.002, sd)) * clearFade;
                    float razorBevel = exp(-abs(sd) * 620.0) * clearFade;
                    float innerCrack = exp(-abs(lp.y + lp.x * 0.25) * 520.0) * inShard * 0.65;

                    // 半透明暗色碎片折射下方世界画面
                    vec2 refrUv = clamp(baseUv + outDir * 0.022, vec2(0.002), vec2(0.998));
                    vec3 refrWorld = (hasWorldScene > 0.5)
                        ? max(stSanitize(textureLod(Sampler0, refrUv, 0.0).rgb), vec3(0.0)) * vec3(0.22, 0.38, 0.68)
                        : AB_SA_ABYSS;
                    vec3 shardBody = mix(vec3(0.002, 0.005, 0.018), refrWorld, 0.36);

                    vec3 rimTint = ((s % 4) == 0) ? mix(AB_SA_CYAN, AB_SA_MAGENTA, 0.45) : mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.55);
                    col = mix(col, shardBody, inShard * 0.92);
                    col += rimTint * (razorBevel * 0.95 + innerCrack * 0.55);
                    emit += rimTint * (razorBevel * 4.4 + innerCrack * 1.8);
                }
            }

            // 视野边缘短时显示的 1.2px 裂纹网
            float rimMask = smoothstep(mix(0.22, 1.02, blastT), mix(0.42, 1.32, blastT), r);
            if (rimMask > 0.005) {
                vec4 vorRim = abSaVoronoiShards(screenP * 3.8 + vec2(seed * 9.1, -seed * 5.7), 0.90);
                float crackLine = (1.0 - smoothstep(0.0010, 0.0048, vorRim.x)) * rimMask * clearFade;
                col += AB_SA_CYAN * (crackLine * 0.52);
                emit += mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.45) * (crackLine * 2.5);
            }
        }

        outColor = vec4(max(stSanitize(col), vec3(0.0)), 1.0);
        outEmit = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(9.5)), 0.0);
        return;
    }

    // =============================================================================================
    // 阶段 A（370~442.2t）：暗色碎裂背景与双层反向旋转并向镜头推进的 4D 超立方体
    // =============================================================================================
    // 1. 低亮度冷靛背景（推进段压暗四周并叠加高对比度径向速度线，避免过早露出场景背景）
    vec3 col = abSaDeepStarfield(rayDir, t) * (0.68 - 0.22 * slam);
    vec3 emit = vec3(0.0);

    float flowPhase = actP * 3.8 - coil * 1.5 + slam * slam * 7.8;
    float azWave = stFbm2(vec2(dirU.x * 6.5 + dirU.y * 4.2, dirU.y * 6.5 - dirU.x * 4.2 + seed * 5.0));
    float fineRay = pow(0.5 + 0.5 * sin(ang * 32.0 + azWave * 5.2), 12.0)
                  * (0.50 + 0.50 * sin(log(max(r, 0.02)) * 5.8 - flowPhase * 3.0));
    float radialEnv = smoothstep(0.12, 0.36, r) * exp(-r * (1.20 - 0.52 * slam)) * (0.62 + 0.95 * max(coil, slam));

    col += mix(AB_SA_ROYAL, AB_SA_CYAN, 0.48) * (fineRay * radialEnv * 0.65)
         + AB_SA_ROYAL * (exp(-r * r * 2.6) * (0.16 + 0.20 * coil));
    emit += mix(AB_SA_ROYAL, AB_SA_CYAN, 0.72) * (fineRay * radialEnv * (1.20 + 1.75 * slam));

    // 推进段外围窄白青径向速度线
    if (slam > 0.08) {
        float warpLines = smoothstep(0.89, 0.992, stNoise2(vec2(ang * 48.0 + seed * 13.0, log(max(r, 0.05)) * 2.4 - slam * 9.5)))
                        * smoothstep(0.28, 0.76, r) * slam;
        col += AB_SA_STAR_WHITE * (warpLines * 0.65);
        emit += mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.55) * (warpLines * 2.6);
    }

    // 2. 外围大尺度 1.5px 碎裂边框
    vec2 domeP = screenP * mix(1.18, 0.74, slam);
    vec4 vorBig = abSaVoronoiShards(domeP * 3.5 + vec2(seed * 11.3, seed * 7.1), 0.88);
    float domeMask = smoothstep(0.34, 0.66, r) * (1.0 - slam * 0.42);
    float bigEdge = (1.0 - smoothstep(0.0014, 0.0065, vorBig.x)) * domeMask;
    float darkShard = step(0.76, vorBig.y) * smoothstep(0.44, 0.72, r) * smoothstep(0.012, 0.024, vorBig.x);
    col = mix(col, AB_SA_ABYSS * 0.28 + AB_SA_ROYAL * 0.10, darkShard * 0.75);
    col += mix(AB_SA_CYAN, AB_SA_SILVER, 0.35) * (bigEdge * 0.62);
    emit += mix(AB_SA_CYAN, AB_SA_SILVER, 0.30) * (bigEdge * 1.85);

    // 3. 计算双层 4D 超立方体在 3D 相机空间的位移轨迹（后撤 3.62->4.48m，随后推进穿过镜头 4.48 -> -0.36m）
    float approachZ = mix(4.85, 3.62, clamp(actP / 0.52, 0.0, 1.0));
    float coiledZ = mix(approachZ, 4.48, coil * (1.0 - smoothstep(0.0, 0.22, slam)));
    float slamCurve = slam * slam * (0.30 + 0.70 * slam);
    float tesseractZ = mix(coiledZ, -0.36, slamCurve);

    float tremorAmp = (coil * 0.010 + slam * (1.0 - slam) * 0.020);
    vec2 centerJitter = vec2(sin(t * 58.0 + seed * 11.0), cos(t * 64.0 + seed * 7.0)) * tremorAmp;
    vec3 cubeCenter3D = vec3(centerJitter, -tesseractZ);

    // 4. 超立方体中心场景窗口：
    //    推进至 slam < 0.85 前限定在中心小孔径（0.05 -> 0.26），以低亮度蓝色高对比度映射呈现场景画面；
    //    仅在末段 2.2t（slam 0.85 -> 1.00）快速扩展至全屏
    vec2 projCenter = centerJitter * (focal / max(abs(tesseractZ), 0.22));
    if ((coil > 0.08 || slam > 0.005) && hasWorldScene > 0.5) {
        float lateBurst = smoothstep(0.84, 1.00, slam);
        float innerApertureR = mix(0.048, 0.095, coil) + pow(slam, 2.0) * 0.22 + pow(lateBurst, 1.8) * 1.42;
        vec2 relP = stRot2(-(0.35 + actP * 0.8 + slam * 0.6)) * (screenP - projCenter);
        float diamondOct = max(max(abs(relP.x), abs(relP.y)) * 0.86, (abs(relP.x) + abs(relP.y)) * 0.68);
        float inChamber = 1.0 - smoothstep(innerApertureR - 0.006, innerApertureR + 0.006, diamondOct);

        if (inChamber > 0.004) {
            float zoomScale = mix(0.54, 0.96, slamCurve);
            vec2 prismShift = (screenP - projCenter) * (0.024 * (1.0 - lateBurst));
            vec2 wUvR = clamp((uv - 0.5) * zoomScale + 0.5 + prismShift, vec2(0.001), vec2(0.999));
            vec2 wUvG = clamp((uv - 0.5) * zoomScale + 0.5, vec2(0.001), vec2(0.999));
            vec2 wUvB = clamp((uv - 0.5) * zoomScale + 0.5 - prismShift, vec2(0.001), vec2(0.999));

            vec3 rawW = vec3(
                max(stSanitize(textureLod(Sampler0, wUvR, 0.0).rgb).r, 0.0),
                max(stSanitize(textureLod(Sampler0, wUvG, 0.0).rgb).g, 0.0),
                max(stSanitize(textureLod(Sampler0, wUvB, 0.0).rgb).b, 0.0)
            );
            // 撞击前将场景画面映射为高对比度深蓝色调并压暗高亮度区域，最后 2t 恢复原色
            float wLum = smoothstep(0.04, 0.68, stLuma(rawW));
            vec3 holoWorld = mix(vec3(0.004, 0.012, 0.045), mix(AB_SA_ROYAL * 1.25, mix(AB_SA_CYAN, AB_SA_SILVER, 0.45), wLum), wLum);
            vec3 chamberCol = mix(holoWorld, rawW, lateBurst);

            float chamberAlpha = inChamber * smoothstep(0.05, 0.70, coil + slam * 2.5);
            col = mix(col, chamberCol, chamberAlpha * mix(0.82, 0.99, lateBurst));
            if (hasWorldEmit > 0.5 && lateBurst > 0.05) {
                vec3 wEmit = max(stSanitize(textureLod(Sampler1, wUvG, 0.0).rgb), vec3(0.0));
                emit = mix(emit, wEmit, chamberAlpha * lateBurst);
            }
        }

        float apertureRim = exp(-abs(diamondOct - innerApertureR) * 380.0) * smoothstep(0.08, 0.45, coil + slam);
        col += AB_SA_STAR_WHITE * (apertureRim * 0.85);
        emit += mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.55) * (apertureRim * 3.8);
    } else {
        float coreAppR = 0.22 * focal / max(tesseractZ, 0.65);
        float dCore = (abs(screenP.x - projCenter.x) + abs(screenP.y - projCenter.y));
        float darkCore = 1.0 - smoothstep(coreAppR * 0.35, coreAppR, dCore);
        float coreEdge = exp(-abs(dCore - coreAppR) * 280.0);
        float crossPin = exp(-abs(screenP.y - projCenter.y) * 420.0 - abs(screenP.x) * 4.5) * 0.62;
        col = mix(col, vec3(0.002, 0.005, 0.018), darkCore * 0.88);
        col += AB_SA_STAR_WHITE * (coreEdge * 0.82 + crossPin);
        emit += mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.55) * (coreEdge * 3.2 + crossPin * 2.4);
    }

    // 5. 构建双层反向四维旋转超立方体（外层主结构 + 内层 0.46x 反向倍速内结构）
    float topoPhase = t * 1.22 + actP * 2.45 + coil * 1.55 + slam * slam * 3.40 + seed * ST_TAU;
    float rotY3 = 0.54 + actP * 0.88 + coil * 0.34 + slam * 0.72;
    float rotX3 = 0.38 - coil * 0.16 + slam * 0.26;
    float rotZ3 = -0.18 + slam * 0.46;
    float cy3 = cos(rotY3), sy3 = sin(rotY3);
    float cx3 = cos(rotX3), sx3 = sin(rotX3);
    float cz3 = cos(rotZ3), sz3 = sin(rotZ3);

    float bestDepth = 999.0;
    float bestDist2D = 9.0;
    float bestHalfW = 0.01;
    float bestKind = 0.0; // 0.0=外框主梁, 0.5=内层梁, 1.0=W维斜梁
    float glowAccum = 0.0;
    float glowKindAccum = 0.0;

    vec3 outerVerts[16];

    // 双层循环：layer=0 为外层超立方体（R=1.18），layer=1 为内层反向旋转超立方体（R=0.50）
    for (int layer = 0; layer < 2; layer++) {
        float dirSign = (layer == 0) ? 1.0 : -1.65;
        float ph = topoPhase * dirSign + float(layer) * 1.57;
        float cXW = cos(ph), sXW = sin(ph);
        float cZW = cos(ph * 0.74 + 0.65), sZW = sin(ph * 0.74 + 0.65);
        float cYW = cos(sin(ph * 0.52) * 0.88), sYW = sin(sin(ph * 0.52) * 0.88);
        float radScale = (layer == 0) ? 1.18 : 0.48;
        float barRadMain = (layer == 0) ? 0.025 : 0.011;
        float barRadW    = (layer == 0) ? 0.017 : 0.008;

        vec3 v3List[16];
        for (int i = 0; i < 16; i++) {
            vec4 v = vec4(
                ((i & 1) != 0) ? 1.0 : -1.0,
                ((i & 2) != 0) ? 1.0 : -1.0,
                ((i & 4) != 0) ? 1.0 : -1.0,
                ((i & 8) != 0) ? 1.0 : -1.0
            );
            vec2 xw = vec2(v.x * cXW - v.w * sXW, v.x * sXW + v.w * cXW); v.x = xw.x; v.w = xw.y;
            vec2 zw = vec2(v.z * cZW - v.w * sZW, v.z * sZW + v.w * cZW); v.z = zw.x; v.w = zw.y;
            vec2 yw = vec2(v.y * cYW - v.w * sYW, v.y * sYW + v.w * cYW); v.y = yw.x; v.w = yw.y;

            float wPersp = 1.46 / (2.30 - v.w * 0.82);
            vec3 p3 = v.xyz * (wPersp * radScale);
            if (layer == 1) {
                // 内层附加反向 3D 自旋，与外层产生交错旋转
                p3.xy = stRot2(-topoPhase * 0.45) * p3.xy;
            }
            p3.xz = vec2(p3.x * cy3 + p3.z * sy3, -p3.x * sy3 + p3.z * cy3);
            p3.yz = vec2(p3.y * cx3 - p3.z * sx3,  p3.y * sx3 + p3.z * cx3);
            p3.xy = vec2(p3.x * cz3 - p3.y * sz3,  p3.x * sz3 + p3.y * cz3);

            v3List[i] = p3 + cubeCenter3D;
            if (layer == 0) {
                outerVerts[i] = v3List[i];
            }
        }

        float baseKind = (layer == 0) ? 0.0 : 0.45;
        for (int i = 0; i < 16; i++) {
            if ((i & 1) == 0) accumStrut3D(screenP, v3List[i], v3List[i | 1], focal, barRadMain, baseKind, bestDepth, bestDist2D, bestHalfW, bestKind, glowAccum, glowKindAccum);
            if ((i & 2) == 0) accumStrut3D(screenP, v3List[i], v3List[i | 2], focal, barRadMain, baseKind, bestDepth, bestDist2D, bestHalfW, bestKind, glowAccum, glowKindAccum);
            if ((i & 4) == 0) accumStrut3D(screenP, v3List[i], v3List[i | 4], focal, barRadMain, baseKind, bestDepth, bestDist2D, bestHalfW, bestKind, glowAccum, glowKindAccum);
            if ((i & 8) == 0) accumStrut3D(screenP, v3List[i], v3List[i | 8], focal, barRadW, 1.0, bestDepth, bestDist2D, bestHalfW, bestKind, glowAccum, glowKindAccum);
        }
    }

    // 5a. 先叠加背景外晕，再绘制实体晶梁，使前景暗色梁腹遮挡背景辉光，避免近距离泛亮
    float clampedGlow = min(glowAccum, 2.8);
    float kindRatio = clamp(glowKindAccum / max(glowAccum, 1.0e-4), 0.0, 1.0);
    vec3 haloTint = mix(AB_SA_CYAN, mix(AB_SA_INDIGO * 1.45, AB_SA_MAGENTA, 0.40), kindRatio * (0.58 + 0.35 * coil));
    col += haloTint * (clampedGlow * 0.14);
    emit += haloTint * (clampedGlow * (0.68 + 0.42 * slam));

    // 5b. 绘制最前排 3D 暗色晶梁（恒定 1.5px 屏幕空间双侧青白亮边 + 约 90% 深色梁腹）
    if (bestDepth < 900.0) {
        float edgeDelta = bestHalfW - bestDist2D;
        float bodyMask = smoothstep(-0.0014, 0.0014, edgeDelta);

        // 恒定像素宽度（约 1.5px）双侧倒角亮边与中心 1px 窄亮线，不随近距放大变宽
        float bevelDist = abs(edgeDelta - min(0.0024, bestHalfW * 0.25));
        float razorBevel = exp(-bevelDist * 680.0);
        float tightBevelGlow = exp(-bevelDist * 195.0);
        float fineCenterSlot = exp(-bestDist2D * 760.0) * (0.42 + 0.58 * max(coil, slam));

        // 梁腹斜向各向异性金属高光
        float armorSpec = pow(clamp(1.0 - bestDist2D / max(bestHalfW, 1.0e-4), 0.0, 1.0), 2.5) * 0.06;
        float nearFactor = smoothstep(4.6, 0.45, bestDepth);

        vec3 obsidianBody = mix(vec3(0.004, 0.012, 0.042), vec3(0.0012, 0.0025, 0.009), 0.55 + 0.43 * nearFactor)
                          + AB_SA_ROYAL * armorSpec;
        vec3 edgeTint = mix(
            mix(AB_SA_CYAN, AB_SA_SILVER, 0.42),
            mix(AB_SA_CYAN, mix(AB_SA_INDIGO * 1.5, AB_SA_MAGENTA, 0.48), 0.65),
            bestKind
        );

        vec3 strutCol = obsidianBody
                      + edgeTint * (razorBevel * 0.96 + tightBevelGlow * 0.28 + fineCenterSlot * 0.58)
                      + AB_SA_STAR_WHITE * (razorBevel * 0.85);

        col = mix(col, strutCol, bodyMask * 0.98);
        // 梁腹压暗并遮挡后方 Emit，仅在 1.5px 双侧边缘与中心 1px 细线输出高对比度 HDR 亮光
        emit = mix(emit, vec3(0.0), bodyMask * 0.92)
             + mix(edgeTint, AB_SA_STAR_WHITE, 0.45) * ((razorBevel * (3.6 + 1.2 * nearFactor) + tightBevelGlow * 0.95 + fineCenterSlot * 1.85) * bodyMask);
    }

    // 5c. 外层 16 个顶点小尺寸十字亮光（屏幕空间恒定宽度，避免近距离放大过曝）
    for (int i = 0; i < 16; i++) {
        float vz = -outerVerts[i].z;
        if (vz > 0.10) {
            vec2 vp = outerVerts[i].xy * (focal / vz);
            vec2 dv = screenP - vp;
            float dNode = length(dv);
            if (dNode < 0.075) {
                float pin = exp(-dNode * dNode * 2400.0);
                float crossFlare = (exp(-abs(dv.x) * 680.0 - abs(dv.y) * 28.0)
                                  + exp(-abs(dv.y) * 680.0 - abs(dv.x) * 28.0)) * 0.65;
                float depthVis = clamp(2.0 / (0.65 + vz * 0.45), 0.35, 1.35);
                col += AB_SA_STAR_WHITE * ((pin + crossFlare) * 0.75 * depthVis);
                emit += mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.62) * ((pin * 3.8 + crossFlare * 2.4) * depthVis);
            }
        }
    }

    // 6. 撞击临界 1.5t 扩展亮环（441~442.2t）
    if (slam > 0.90) {
        float impactBurst = smoothstep(0.90, 1.0, slam);
        float ringFlash = exp(-abs(r - mix(0.42, 0.06, impactBurst)) * 28.0) * impactBurst;
        col += mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.65) * (ringFlash * 0.58);
        emit += mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.65) * (ringFlash * 3.6);
    }

    // 7. 开场 370~379t 多边形碎片展开过渡（复用 Act IV 第 4 拍多边形碎裂网格）
    if (split < 0.995) {
        vec2 shGrid = screenP * 3.15 + vec2(seed * 9.7, -seed * 6.3);
        vec4 vorS = abSaVoronoiShards(shGrid, 0.92);
        float edgeD = vorS.x;
        float shardId = vorS.y;
        vec2 cellCenter = screenP + vorS.zw / 3.15;
        float rCell = length(cellCenter);

        float contProg = mix(0.62, 1.38, pow(split, 0.85));
        float triggerT = clamp(rCell * 0.48 + shardId * 0.20, 0.0, 0.62);
        float localBreak = clamp((contProg - triggerT) / max(1.0 - triggerT, 0.28), 0.0, 1.0);
        float breakEase = localBreak * localBreak * (3.0 - 2.0 * localBreak);

        float polyGap = mix(0.002, 0.38, breakEase);
        float shardCover = smoothstep(polyGap - 0.002, polyGap + 0.002, edgeD) * (1.0 - smoothstep(0.76, 0.98, localBreak));
        float polyBevel = exp(-abs(edgeD - polyGap) * 420.0) * (1.0 - smoothstep(0.82, 1.0, localBreak));

        col = mix(col, AB_SA_BP_INK, shardCover);
        emit = mix(emit, vec3(0.0), shardCover) + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.60) * (polyBevel * 4.6);
    }

    outColor = vec4(max(stSanitize(col), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(9.5)), 0.0);
}
