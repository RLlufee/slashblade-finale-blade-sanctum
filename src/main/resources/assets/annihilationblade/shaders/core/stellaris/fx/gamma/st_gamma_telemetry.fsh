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
#moj_import <annihilationblade:st_hud.glsl>

// =================================================================================================
// SE 3「伽马霆爆」3×3 轴吸附地表精密遥测 × 柱外白昼压暗 × 沿柱多点 stWorldRelight × 非 Voronoi 黑体熔裂纹（Step 5.1~5.4）
//   - 单次合批最多 2 座并发天基轨道炮，严格零纹理、零动态分支 fwidth UB；
//   - 3×3 最小深度梯度 + 体素主轴平滑吸附（snapAxis），在斜坡、台阶与侧面崖壁上严丝合缝零黑线；
//   - Step 5.1：蜂巢六边形靶心网、双反向收缩环/72刻度游标、四角括弧、雷达扇面、45° 连通电路、七段读数与预照亮；
//   - Step 5.2：贯地期柱外空间衰减白昼压暗（独霸光源且保全 Stage 2e SKY 星海裂口辉光）+ 沿柱 3 点重打光；
//   - Step 5.4：炮坑外围 12 主裂 + 单侧分叉 + 残缺冲击环 + 细密 craze 非 Voronoi 黑体冷却熔裂纹（经 Planck-CIE
//     BlackbodyLut 由炽白冰青→电紫→岩浆绯红冷却，带掠射坡面容差与焦黑熔渣描边）+ 冷却电路余晖！
// =================================================================================================
#define ST_MAX_GAMMA_TELE 2

uniform sampler2D Sampler0;      // 线性 HDR 当前场景
uniform sampler2D Sampler1;      // R32F 纯净不透明场景深度
uniform sampler2D Sampler2;      // 256×1 RGBA16F 普朗克×CIE 物理黑体 LUT
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 上一阶段自发光累积

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 TeleMeta; // x=strikeCount(0..2), y=bladePhase(0..1), z=0, w=0

// Java 端通过 GL20.glUniform4fv 批量上传（6×2 = 12 vec4 = 48 floats）
uniform vec4 StrikePosRad[ST_MAX_GAMMA_TELE];   // xyz=落点相对相机坐标, w=打击半径 R(m)
uniform vec4 StrikePhase[ST_MAX_GAMMA_TELE];    // x=warnProg(0..1), y=beamActive(0..1), z=aftermathFade(0..1), w=totalAlpha(0..1)
uniform vec4 StrikeReadout[ST_MAX_GAMMA_TELE];  // x=countdownSec(0..99.99), y=powerPct(0..99.99), z=prelightStrength(0..1+), w=seed01
uniform vec4 StrikeFacing[ST_MAX_GAMMA_TELE];   // xy=落点朝向玩家水平单位前向(xz), zw=临界闪烁因子(0..1) / 垂直高度上限
uniform vec4 StrikeBeam[ST_MAX_GAMMA_TELE];     // x=beamEnv(0..1), y=beamTopRelY(m), z=beamCoreRadius(m), w=exteriorDimStrength(0..1)
uniform vec4 StrikeCrater[ST_MAX_GAMMA_TELE];   // x=crackReveal(0..1), y=coolingProg(0..1), z=craterMouthNorm(0..1), w=crackAlpha(0..1)

in vec2 texCoord;

// 面向玩家正视方向的七段双行遥测标签（上行：倒计时秒数，下行：相对功率飙升；临界态白热×电紫闪耀）
float evalTelemetryReadout(vec2 p, vec2 fwdXZ, float radius, float countdownSec, float powerPct, float fp) {
    // 构造以玩家水平观察方向为正前方的局部阅读坐标系，无论从哪个方位观察数字永远正立可读
    vec2 fwd = (dot(fwdXZ, fwdXZ) > 1.0e-4) ? normalize(fwdXZ) : vec2(0.0, 1.0);
    vec2 right = vec2(fwd.y, -fwd.x);

    // 将双行读数锚定在落点面向玩家一侧的外环旁（r ≈ 0.88 * R）
    vec2 labelCenter = fwd * (radius * 0.88);
    vec2 d = p - labelCenter;
    vec2 local = vec2(dot(d, right), -dot(d, fwd));

    float scale = max(0.30, radius * 0.068);
    vec2 uvTop = (local - vec2(0.0,  scale * 0.86)) / scale;
    vec2 uvBot = (local - vec2(0.0, -scale * 0.86)) / (scale * 0.86);

    float fpTop = fp / scale;
    float fpBot = fp / (scale * 0.86);

    float mask = 0.0;
    if (abs(uvTop.x) < 2.65 && abs(uvTop.y) < 0.85) {
        mask = max(mask, stReadoutXX_XX_Fp(uvTop, countdownSec, fpTop));
    }
    if (abs(uvBot.x) < 2.65 && abs(uvBot.y) < 0.85) {
        mask = max(mask, stReadoutXX_XX_Fp(uvBot, powerPct, fpBot) * 0.82);
    }
    // 读数盒极细四角框衬托（保证草地/石头背景上数字一眼锁定）
    vec2 boxP = local / scale;
    if (abs(boxP.x) < 2.85 && abs(boxP.y) < 2.10) {
        float frame = stCornerBracketsFp(boxP, vec2(2.42, 1.68), 0.56, 0.045, fpTop) * 0.78;
        float midBar = stAaStrokeFp(stSegDist(boxP, vec2(-2.15, 0.0), vec2(2.15, 0.0)), 0.026, fpTop) * 0.42;
        mask = max(mask, max(frame, midBar));
    }
    return mask;
}

// Step 7.5 宇宙星渊纯冷电离冷却色带（炽星白 → 切伦科夫冰青 → 皇家蓝 → 极夜深靛，杜绝粉红漂染）
vec3 evalMoltenBlackbody(float heat, float phase, vec3 cCyan, vec3 cViolet, vec3 cWhite) {
    float h = stSaturate(heat);
    vec3 deepIndigo = vec3(0.06, 0.12, 0.34);
    vec3 royalBlue  = mix(vec3(0.10, 0.38, 0.98), cViolet, 0.35);
    vec3 plasma     = mix(cCyan, cWhite, smoothstep(0.72, 0.98, h));
    vec3 col = mix(deepIndigo, royalBlue, smoothstep(0.10, 0.48, h));
    col = mix(col, plasma, smoothstep(0.48, 0.86, h));
    float hotGold = smoothstep(0.86, 1.0, h) * 0.08 * (0.65 + 0.35 * phase);
    return mix(col, vec3(0.98, 0.82, 0.44), hotGold);
}

// Step 5.4：非 Voronoi 有机分叉熔融裂纹（12 主漫步裂 + 单侧支裂 + 3 道噪声残缺冲击环 + 玻璃细裂 craze，带掠射容差防闪烁）
void evalNonVoronoiMoltenCracks(
    vec2 pSurf,
    float hDist,
    float rad,
    float mouthNorm,
    float crackReveal,
    float seed,
    float fpCrack,
    out float outCharMask,
    out float outVeinCore,
    out float outVeinHalo,
    out float outHeatBias
) {
    outCharMask = 0.0;
    outVeinCore = 0.0;
    outVeinHalo = 0.0;
    outHeatBias = 0.0;

    float maxReach = rad * 2.15 * crackReveal;
    if (crackReveal <= 0.004 || hDist > maxReach + 0.45) {
        return;
    }

    float ang = stSafeAtan(pSurf.y, pSurf.x);
    vec2 dir2 = (hDist > 1.0e-4) ? (pSurf / hDist) : vec2(1.0, 0.0);
    float rNorm = hDist / max(rad, 1.0);
    // 坑口内部平滑淡出（由 st_crater_abyss 接管），裂纹自坑唇向外撕裂蔓延
    float mouthStart = smoothstep(max(0.05, mouthNorm * 0.72), max(0.18, mouthNorm * 0.98), rNorm);
    if (mouthStart <= 0.002) {
        return;
    }

    float bestDist = 1.0e5;
    float bestLum = 0.0;
    float bestIsPrimary = 0.0;

    // Step 9.3 扇区角窗口裁剪：主裂与支裂最大总偏角 <= ±49.8°，仅需检查相邻 5 个 30° 扇区（100% 数学等价，砍掉 58% 噪声求值）
    int kCenter = int(floor(mod(ang, ST_TAU) / ST_TAU * 12.0));
    int halfSpan = (hDist < 0.70) ? 6 : 2;
    for (int dk = -6; dk <= 5; dk++) {
        if (dk < -halfSpan || dk > halfSpan) {
            continue;
        }
        int k = (kCenter + dk + 12) % 12;
        float fk = float(k);
        float reachK = rad * (1.26 + 0.80 * stHash12(vec2(fk, seed * 29.1 + 2.7))) * crackReveal;
        float alive = (1.0 - smoothstep(reachK * 0.58, max(reachK, 0.08), hDist));
        if (alive <= 0.005) {
            continue;
        }
        float baseA = (fk + 0.44 * stHash12(vec2(fk, seed * 17.3 + 1.3))) / 12.0 * ST_TAU;
        // 双八度有机折曲漫步，彻底无多边形 Voronoi 细胞感
        float meander = 0.26 * (stNoise2(vec2(hDist * 0.34, fk * 7.1 + seed * 13.0)) - 0.5)
                      + 0.08 * (stNoise2(vec2(hDist * 1.38, fk * 3.3 + seed * 19.0)) - 0.5);
        float a = baseA + meander;
        float da = abs(mod(ang - a + ST_PI, ST_TAU) - ST_PI);
        float distM = da * max(hDist, 0.28);

        if (distM < bestDist) {
            bestDist = distM;
            bestLum = alive;
            bestIsPrimary = 1.0;
        }

        // 单侧分叉支裂：先判径向范围再采分叉噪声（跳过 ~75% 越界噪声调用）
        float fromR = rad * (0.52 + 0.50 * stHash12(vec2(fk, seed * 11.7 + 3.9)));
        float endB = fromR + reachK * (0.38 + 0.16 * stHash12(vec2(fk, seed * 5.9 + 6.1)));
        if (hDist > fromR - 0.05 && hDist < max(endB, fromR + 0.20)) {
            float onB = smoothstep(fromR - 0.05, fromR + 0.14, hDist)
                      * (1.0 - smoothstep(endB * 0.72, max(endB, fromR + 0.20), hDist)) * alive;
            if (onB > 0.01) {
                float side = (stHash12(vec2(fk, seed * 23.3 + 4.7)) > 0.5) ? 1.0 : -1.0;
                float branchGrow = stSaturate((hDist - fromR) / max(rad * 0.52, 0.45));
                float ab = a + side * (0.14 + 0.30 * branchGrow)
                         + 0.06 * (stNoise2(vec2(hDist * 1.18, fk * 5.2 + 2.0 + seed * 7.0)) - 0.5);
                float distB = abs(mod(ang - ab + ST_PI, ST_TAU) - ST_PI) * max(hDist, 0.28);
                if (distB < bestDist) {
                    bestDist = distB;
                    bestLum = onB * 0.82;
                    bestIsPrimary = 0.35;
                }
            }
        }
    }

    // 掠射坡面容差线宽：随距离与掠射角平滑展宽，杜绝远距楼梯/斜坡 Z-fighting 与闪烁
    float wCore = max(0.030 + 0.028 * (1.0 - stSaturate(rNorm * 0.48)) * (0.55 + 0.45 * bestIsPrimary), fpCrack * 1.25);
    float coreMain = bestLum * exp(-(bestDist * bestDist) / max(wCore * wCore * 1.25, 0.0008));
    float haloMain = bestLum * exp(-bestDist / max(wCore * 4.2, 0.15));
    float charMain = bestLum * exp(-bestDist / max(wCore * 3.6, 0.16));

    // 3 道噪声门控残缺同心冲击裂环（按径向包络门控，远离冲击环时跳过 6 次 stNoise2）
    float ringCore = 0.0;
    float ringChar = 0.0;
    float rw = max(0.026, fpCrack * 1.18);
    float ringBandPad = max(rw * 12.0, 0.95);
    for (int j = 0; j < 3; j++) {
        float fj = float(j);
        float ringBaseR = rad * (0.72 + fj * 0.40);
        if (abs(hDist - ringBaseR) > ringBaseR * 0.06 + ringBandPad) {
            continue;
        }
        float ringR = ringBaseR * (1.0 + 0.09 * (stNoise2(dir2 * 3.4 + fj * 5.1 + seed * 9.0) - 0.5));
        float present = smoothstep(0.45, 0.62, stNoise2(dir2 * (2.6 + fj * 1.1) + vec2(fj * 8.3 + seed * 13.0, 2.1)));
        float aliveR = (1.0 - smoothstep(maxReach * 0.72, max(maxReach, 0.1), ringR)) * smoothstep(0.15, 0.55, crackReveal);
        float dr = abs(hDist - ringR);
        ringCore += present * aliveR * exp(-(dr * dr) / max(rw * rw * 1.3, 0.0007)) * 0.78;
        ringChar += present * aliveR * exp(-dr / max(rw * 3.4, 0.14)) * 0.65;
    }

    // 主裂周遭细密琉璃 craze 碎裂纹（远离主裂时跳过 stNoise2）
    float crazeMask = 0.0;
    if (bestDist < 3.6 && bestLum > 0.01) {
        float crazeRaw = stSafePow(1.0 - abs(2.0 * stNoise2(pSurf * 1.48 + vec2(seed * 19.3, -seed * 11.7)) - 1.0), 12.0);
        crazeMask = crazeRaw * exp(-bestDist / 0.85) * bestLum * 0.62;
    }

    float flicker = 0.82 + 0.18 * stNoise2(vec2(hDist * 0.55 - StTime * 0.42, ang * 2.5 + seed * 11.0));
    outVeinCore = stSaturate(coreMain + ringCore + crazeMask) * mouthStart * flicker;
    outVeinHalo = stSaturate(haloMain * 0.72 + ringCore * 0.42) * mouthStart;
    outCharMask = stSaturate(max(charMain, ringChar) + crazeMask * 0.45) * mouthStart;
    // 热惯性偏置：近坑主裂芯部保热最久（+0.22），细支裂与远端最先退红熄灭（-0.26）
    outHeatBias = (1.0 - stSaturate(rNorm * 0.52)) * 0.24 + bestIsPrimary * 0.14 - (1.0 - coreMain) * 0.22;
}

void main() {
    vec2 uv = texCoord;
    vec3 origCol = max(stSanitize(texture(Sampler0, uv).rgb), vec3(0.0));
    vec3 prevEmit = max(stSanitize(texture(PrevSceneEmit, uv).rgb), vec3(0.0));

    int count = clamp(int(TeleMeta.x + 0.5), 0, ST_MAX_GAMMA_TELE);
    if (count <= 0) {
        outColor = vec4(origCol, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    // 先汇算贯地期柱外白昼压暗强度（已含相机空间距离衰减）
    float maxExtDim = 0.0;
    for (int i = 0; i < ST_MAX_GAMMA_TELE; i++) {
        if (i >= count) {
            break;
        }
        maxExtDim = max(maxExtDim, stSaturate(StrikeBeam[i].w) * stSaturate(StrikePhase[i].w));
    }

    float depth = texture(Sampler1, uv).r;
    if (depth >= 0.9999) {
        vec3 skyOut = origCol;
        if (maxExtDim > 0.002) {
            // 保护 Stage 2e SKY 立体体积星海裂口与亮星（prevEmit 高亮区不被压暗），仅压暗白昼晴空与地平云雾
            float riftProtect = smoothstep(0.05, 0.55, stLuma(prevEmit));
            float skyDim = maxExtDim * (1.0 - riftProtect * 0.92);
            skyOut = mix(origCol, origCol * vec3(0.36, 0.40, 0.50), skyDim);
        }
        outColor = vec4(max(stSanitize(skyOut), vec3(0.0)), 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    vec3 wp = stReconstructWorldRel(depth, uv, InvProj, InvView);
    float fragDist = length(wp);

    // 贯地期柱外白昼空间压暗（压低至 ~42% 并染极轻微冷靛天光影调，让实心白热主柱绝对独霸全场光源）
    vec3 worldBase = origCol;
    if (maxExtDim > 0.002) {
        float spatialDim = 0.0;
        for (int i = 0; i < ST_MAX_GAMMA_TELE; i++) {
            if (i >= count) {
                break;
            }
            float dStr = stSaturate(StrikeBeam[i].w) * stSaturate(StrikePhase[i].w);
            if (dStr <= 0.002) {
                continue;
            }
            float rad = max(StrikePosRad[i].w, 2.0);
            vec3 dPos = wp - StrikePosRad[i].xyz;
            float distHoriz = length(dPos.xz);
            // 柱周 14×R 内满压暗，外延至 24×R 柔和过渡回原版白昼，避免世界边界硬切
            float rangeMask = 1.0 - smoothstep(rad * 13.5, rad * 24.0, distHoriz);
            spatialDim = max(spatialDim, dStr * rangeMask);
        }
        worldBase = mix(origCol, origCol * vec3(0.38, 0.42, 0.51), spatialDim);
    }

    // 粗包围柱体快筛：不在任何活跃轨道炮投影圈（2.35R）或沿柱重打光圈（5.4R）内的像素跳过 3×3 法线重建
    bool anyNear = false;
    for (int i = 0; i < ST_MAX_GAMMA_TELE; i++) {
        if (i >= count) {
            break;
        }
        if (StrikePhase[i].w <= 0.002) {
            continue;
        }
        float rad = max(StrikePosRad[i].w, 2.0);
        vec3 delta = wp - StrikePosRad[i].xyz;
        float hMax = max(12.0, StrikeFacing[i].w);
        float beamEnvI = stSaturate(StrikeBeam[i].x);
        float beamTopI = max(hMax, StrikeBeam[i].y + 12.0);
        float queryRad = (beamEnvI > 0.002) ? (rad * 5.4) : (rad * 2.35);
        bool inY = (beamEnvI > 0.002) ? (delta.y >= -8.0 && delta.y <= beamTopI) : (abs(delta.y) <= hMax);
        if (dot(delta.xz, delta.xz) <= queryRad * queryRad && inY) {
            anyNear = true;
            break;
        }
    }
    if (!anyNear) {
        outColor = vec4(max(stSanitize(worldBase), vec3(0.0)), 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    vec3 rawN = stReconstructNormal3x3(Sampler1, uv, OutSize, InvProj, InvView);
    vec3 surfN = stSnapVoxelAxis(rawN);
    vec3 viewDir = normalize(-wp);
    float absNdotV = max(abs(dot(surfN, viewDir)), 0.18);
    // 掠射坡面保护：极端贴地平视时温和柔化避免纹理走样
    float slopeFade = smoothstep(0.05, 0.24, absNdotV);

    float phase = stSaturate(TeleMeta.y);
    vec3 cAbyss  = stPhaseAbyss(phase);
    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);

    vec3 worldOut = worldBase;
    vec3 emitAdd = vec3(0.0);

    for (int i = 0; i < ST_MAX_GAMMA_TELE; i++) {
        if (i >= count) {
            break;
        }
        float alpha = stSaturate(StrikePhase[i].w);
        if (alpha <= 0.002) {
            continue;
        }
        vec3 centerRel = StrikePosRad[i].xyz;
        float rad = max(StrikePosRad[i].w, 2.0);
        vec3 local3 = wp - centerRel;
        float hDist = length(local3.xz);
        float yAbs = abs(local3.y);
        float maxY = max(10.0, StrikeFacing[i].w);
        float beamEnv = stSaturate(StrikeBeam[i].x);
        float beamTopRelY = max(4.0, StrikeBeam[i].y);

        // ── Step 5.2：沿柱多点 stWorldRelight（解析柱轴最近点 + 接地焦散溅射 + 中高空炮口漫射，覆盖 5.4×R 崖壁与建筑） ──
        if (beamEnv > 0.002 && hDist <= rad * 5.4 && local3.y >= -8.0 && local3.y <= beamTopRelY + 14.0) {
            vec3 colTint = mix(cCyan, cWhite, 0.42);
            vec3 splashTint = mix(cCyan, mix(cViolet, cWhite, 0.35), 0.35);
            vec3 upperTint = mix(cViolet, cCyan, 0.55);

            // 光源 1：柱轴解析最近点（保证高耸崖壁、箭塔与森林树干从底至顶被均匀水平照亮）
            float segY = clamp(wp.y, centerRel.y + 1.0, centerRel.y + beamTopRelY);
            vec3 closestColPos = vec3(centerRel.x, segY, centerRel.z);
            vec3 relitCol = stWorldRelight(
                wp, surfN,
                closestColPos,
                colTint,
                rad * 3.1,
                beamEnv * 1.55 * alpha,
                0.45,
                StTime * 1.15
            );

            // 光源 2：柱底接地炽热溅射 + 强烈双频电离焦散波纹
            vec3 relitGround = stWorldRelight(
                wp, surfN,
                centerRel + vec3(0.0, 2.4, 0.0),
                splashTint,
                rad * 2.65,
                beamEnv * 2.10 * alpha,
                1.35,
                StTime * 1.35
            );

            // 光源 3：中高空炮口/柱腰漫射光（给建筑屋顶与周边山脊补出星穹电紫高光边）
            float midY = min(15.0, beamTopRelY * 0.55);
            vec3 relitUpper = stWorldRelight(
                wp, surfN,
                centerRel + vec3(0.0, midY, 0.0),
                upperTint,
                rad * 3.4,
                beamEnv * 0.92 * alpha,
                0.28,
                StTime * 0.90
            );

            vec3 beamLit = stSoftKneeClamp(relitCol + relitGround + relitUpper, 0.34);
            worldOut += worldOut * beamLit * 1.45 + beamLit * 0.22;
            emitAdd += beamLit * 0.26;
        }

        if (hDist > rad * 2.35 || yAbs > maxY) {
            continue;
        }

        float warnProg = stSaturate(StrikePhase[i].x);
        float beamActive = stSaturate(StrikePhase[i].y);
        float aftermathFade = stSaturate(StrikePhase[i].z);
        float countdownSec = max(0.0, StrikeReadout[i].x);
        float powerPct = max(0.0, StrikeReadout[i].y);
        float prelight = max(0.0, StrikeReadout[i].z);
        float seed = StrikeReadout[i].w;
        float critPulse = stSaturate(StrikeFacing[i].z);

        // 垂直衰减（支持斜坡/楼梯/小山丘顺滑攀爬，同时防止悬崖上下极远层误绘）
        float vertFade = 1.0 - smoothstep(rad * 0.85, maxY, yAbs);
        float localAlpha = alpha * vertFade * slopeFade;

        // 三平面主轴坐标选取：平地用 XZ，东西墙用 ZY，南北墙用 XY
        vec3 absN = abs(surfN);
        bool isTopFace = (absN.y >= absN.x && absN.y >= absN.z);
        vec2 pSurf = isTopFace
            ? local3.xz
            : ((absN.x >= absN.z) ? vec2(local3.z, local3.y) : vec2(local3.x, local3.y));

        // 统一零 UB 解析像素脚印（单位：世界米）
        float fpWorld = stAnalyticFootprint(fragDist, OutSize.y, 1.0, absNdotV);
        float rNorm = hDist / rad;

        // ── 1. 极夜暗底微压幕（让白昼草地上的青/金/白精密遥测瞬间立现黑曜石般反差） ──
        float revealWave = smoothstep(0.0, 0.28, warnProg);
        if (rNorm < 1.20) {
            float innerDisc = (1.0 - smoothstep(0.88, 1.18, rNorm)) * revealWave * (1.0 - aftermathFade * 0.55);
            float darkenAmt = innerDisc * (0.40 + 0.14 * critPulse + 0.18 * beamActive) * localAlpha;
            worldOut = mix(worldOut, max(worldOut * 0.34, cAbyss * 1.4), stSaturate(darkenAmt));
        }

        // Step 9.3 几何包围早退（所有 *Fp 函数严格无 dFdx/fwidth/texture，100% 像素级数学等价）
        float surfLen = length(pSurf);

        // ── 2. 蜂巢六边形靶心度规网（随锁定由外向内扫亮，严格 edge0 < edge1 零跨卡 UB） ──
        float hexMask = 0.0;
        if (rNorm < 1.10) {
            float hexScale = 1.35;
            vec4 hex = stHexGrid(pSurf * hexScale + vec2(seed * 9.7, -seed * 5.3));
            float hexStroke = stAaStrokeFp(hex.z, 0.026, fpWorld * hexScale);
            float hexReveal = 1.0 - smoothstep(0.82 - warnProg * 1.15, 1.12 - warnProg * 1.25, rNorm);
            float hexEnv = (1.0 - smoothstep(0.62, 1.08, rNorm)) * hexReveal * (1.0 - aftermathFade * 0.72);
            float hexCellBlink = 0.55 + 0.45 * sin(StTime * 4.8 + hex.w * ST_TAU);
            hexMask = hexStroke * hexEnv * hexCellBlink;
        }

        // ── 3. 双反向收缩虚线测距环 + 72 刻度天文游标环 + 中心十字准星 ──
        float shrinkEase = 1.0 - pow(1.0 - warnProg, 2.2);
        float outerRingR = mix(rad * 1.56, rad * 1.00, shrinkEase);
        float innerRingR = mix(rad * 0.92, rad * 0.58, shrinkEase);
        float outerDash = 0.0;
        float outerThin = 0.0;
        if (abs(surfLen - outerRingR) < rad * 0.14 + fpWorld * 4.0) {
            outerDash = stDashedRingFp(pSurf, outerRingR, max(0.042, rad * 0.0085), 32.0, StTime * 0.45 + seed * ST_TAU, fpWorld);
            outerThin = stAaStrokeFp(abs(surfLen - (outerRingR + rad * 0.055)), max(0.018, rad * 0.0038), fpWorld) * 0.72;
        }
        vec4 gauge = vec4(0.0);
        if (abs(surfLen - innerRingR) < rad * 0.24 + fpWorld * 4.0) {
            gauge = stEntropyArcGaugeFp(pSurf, innerRingR, max(0.085, rad * 0.020), max(warnProg, beamActive), -StTime * 0.72 + seed * 3.1, fpWorld);
        }

        // 靶心精密十字标尺与 45° 内瞄准菱形
        float centerDot = 0.0;
        float crosshair = 0.0;
        if (surfLen < rad * 0.45 + fpWorld * 4.0) {
            float crossH = stAaStrokeFp(stSegDist(pSurf, vec2(-rad * 0.36, 0.0), vec2(rad * 0.36, 0.0)), 0.022, fpWorld);
            float crossV = stAaStrokeFp(stSegDist(pSurf, vec2(0.0, -rad * 0.36), vec2(0.0, rad * 0.36)), 0.022, fpWorld);
            float centerHole = smoothstep(0.14, 0.28, surfLen);
            centerDot = exp(-dot(pSurf, pSurf) / max(rad * rad * 0.0032, 0.015));
            crosshair = max(crossH, crossV) * centerHole * (1.0 - aftermathFade * 0.75);
        }

        // ── 4. 四角斜切瞄准括弧（随警告进度向落点外框咔哒收紧） ──
        float brackets = 0.0;
        float brkHalf = mix(rad * 1.18, rad * 0.78, shrinkEase);
        if (surfLen < brkHalf * 1.52 + fpWorld * 4.0 && surfLen > brkHalf * 0.55 - fpWorld * 4.0) {
            vec2 rotBrkP = stRot2(0.78539816 * (1.0 - shrinkEase * 0.35) + seed * 1.57) * pSurf;
            brackets = stCornerBracketsFp(rotBrkP, vec2(brkHalf), rad * 0.26, max(0.045, rad * 0.0095), fpWorld)
                * (1.0 - aftermathFade * 0.65);
        }

        // ── 5. 360° 扫掠雷达扇面 + 3 道向心收缩脉冲环 ──
        float radarMask = 0.0;
        if (rNorm < 1.04 && aftermathFade < 0.99) {
            float ang = stSafeAtan(pSurf.y, pSurf.x);
            float radarHead = mod(StTime * (2.6 + 2.4 * warnProg) + seed * ST_TAU, ST_TAU) - ST_PI;
            float dAng = mod(radarHead - ang + ST_TAU, ST_TAU);
            float radarSweep = exp(-dAng * 3.8) * (1.0 - smoothstep(0.0, 0.06, dAng - 0.001));
            float radarLine = exp(-min(dAng, ST_TAU - dAng) * 42.0);
            radarMask = (radarSweep * 0.32 + radarLine * 0.95) * (1.0 - smoothstep(0.92, 1.02, rNorm)) * (1.0 - beamActive * 0.55) * (1.0 - aftermathFade);
        }

        float pulseWave = 0.0;
        if (rNorm < 1.48) {
            for (int k = 0; k < 3; k++) {
                float pPhase = fract(StTime * (1.15 + 0.65 * warnProg) + float(k) * 0.3333 + seed);
                float pR = mix(rad * 1.38, rad * 0.06, pPhase);
                float pw = stAaStrokeFp(abs(hDist - pR), max(0.032, rad * 0.007), fpWorld) * sin(pPhase * ST_PI);
                pulseWave = max(pulseWave, pw);
            }
            pulseWave *= (1.0 - aftermathFade * 0.85);
        }

        // ── 6. 外围 45° 倒角连通轨道电路迹线与过孔（余韵期转为断续衰减冷却电脉冲余晖） ──
        float circMask = 0.0;
        if (rNorm > 0.74 && rNorm < 2.18) {
            float circScale = 0.72;
            float circRaw = stCircuitTracesFp(pSurf * circScale + vec2(seed * 13.1, seed * 7.9), StTime, fpWorld * circScale);
            float circBand = smoothstep(0.76, 1.02, rNorm) * (1.0 - smoothstep(1.58, 2.15, rNorm));
            float coolFlicker = 0.55 + 0.45 * sin(StTime * 9.5 + rNorm * 6.0 + seed * ST_TAU);
            float circAfterEnv = mix(1.0, (1.0 - aftermathFade * 0.72) * (0.58 + 0.42 * coolFlicker), smoothstep(0.02, 0.22, aftermathFade));
            circMask = circRaw * circBand * smoothstep(0.08, 0.45, warnProg + beamActive * 0.5) * circAfterEnv;
        }

        // ── 7. 面向玩家的七段数码管双行读数（顶面清晰呈现，绝不倒立） ──
        float readoutMask = 0.0;
        if (isTopFace && rNorm > 0.35 && rNorm < 1.65) {
            readoutMask = evalTelemetryReadout(local3.xz, StrikeFacing[i].xy, rad, countdownSec, powerPct, fpWorld)
                * (1.0 - aftermathFade * 0.78);
        }

        // ── 8. 配色组合（极夜暗底 + 切伦科夫冰青主网 + 天文星金刻度/锁定框 + 临界跃迁 + 冷却电路余晖） ──
        vec3 critAccent = mix(cGold, mix(cViolet, cWhite, 0.58), critPulse);
        vec3 cyanLineCol = mix(cCyan, cWhite, critPulse * 0.36);
        vec3 circCoolCol = mix(cyanLineCol, mix(cViolet, cGold, 0.38), smoothstep(0.05, 0.85, aftermathFade));

        vec3 teleRgb = vec3(0.0);
        // 冰青基础结构：蜂巢网 + 外虚线环 + 雷达扫描 + 向心脉冲；外围轨道电路独立走冷却余晖色带
        teleRgb += cyanLineCol * (hexMask * 0.58 + outerDash * 1.15 + outerThin * 0.55 + radarMask * 0.78 + pulseWave * 0.88);
        teleRgb += circCoolCol * (circMask * (0.78 + 0.35 * smoothstep(0.05, 0.45, aftermathFade)));
        // 天文星金精密仪器：72 细刻度 + 12 宫主刻度 + 四角斜切瞄准括弧 + 十字标尺
        teleRgb += critAccent * (gauge.x * 0.72 + gauge.y * 1.48 + brackets * 1.42 + crosshair * 0.95);
        // 高能充能弧 + 读头尖峰 + 七段数码管 + 靶心奇点
        vec3 readoutTint = mix(mix(cCyan, cGold, 0.32), mix(cViolet, cWhite, 0.72), critPulse);
        teleRgb += mix(cCyan, cWhite, 0.45 + 0.40 * critPulse) * (gauge.z * 0.92 + gauge.w * 2.10 + centerDot * (1.35 + 1.80 * critPulse));
        teleRgb += readoutTint * (readoutMask * (1.55 + 1.15 * critPulse));

        // 临界最后 3t 极克制微脉冲呼吸（频率严格克制不闪烁刺眼）
        float critBoost = 1.0 + critPulse * (0.28 + 0.16 * sin(StTime * 18.0));
        vec3 teleFinal = teleRgb * (localAlpha * critBoost);

        // ── 8b. Step 5.4 非 Voronoi 分叉黑体冷却熔裂纹（带掠射坡面容差与焦黑熔渣压暗，白昼草地/沙地同样锋利） ──
        float crackReveal = stSaturate(StrikeCrater[i].x);
        float coolingProg = stSaturate(StrikeCrater[i].y);
        float mouthNorm   = stSaturate(StrikeCrater[i].z);
        float crackAlpha  = stSaturate(StrikeCrater[i].w);
        if (crackReveal > 0.004 && crackAlpha > 0.004) {
            // 洞穴天花板底面不生裂纹，斜坡/台阶/墙面自然攀爬
            float crackUpMask = smoothstep(-0.35, -0.05, surfN.y);
            float crackSlopeSoft = smoothstep(0.08, 0.28, absNdotV);
            float fpCrack = max(fpWorld, 0.016 / max(absNdotV, 0.22));
            float charMask;
            float veinCore;
            float veinHalo;
            float heatBias;
            evalNonVoronoiMoltenCracks(
                pSurf, hDist, rad, mouthNorm, crackReveal, seed, fpCrack,
                charMask, veinCore, veinHalo, heatBias
            );
            float effCrackAlpha = crackAlpha * vertFade * crackUpMask * crackSlopeSoft;
            if (effCrackAlpha > 0.003 && (charMask > 0.003 || veinCore > 0.003 || veinHalo > 0.003)) {
                // 裂纹两侧焦黑黑曜熔渣压暗（确保正午强光下熔裂纹拥有电影级高反差）
                float charDark = stSaturate(charMask * (0.68 - 0.34 * coolingProg) * effCrackAlpha);
                worldOut = mix(worldOut, max(worldOut * 0.24, vec3(0.005, 0.007, 0.014)), charDark);

                // 按热惯性走 Planck-CIE 黑体冷却：炽白冰青 → 电紫 → 岩浆绯红 → 暗烬熄灭
                float localHeat = stSaturate((1.0 - coolingProg * 0.90) + heatBias);
                vec3 moltenCol = evalMoltenBlackbody(localHeat, phase, cCyan, cViolet, cWhite);
                float heatEnergy = (4.6 - 3.6 * coolingProg) * smoothstep(0.04, 0.26, localHeat);
                vec3 crackEmit = moltenCol * ((veinCore * 1.45 + veinHalo * 0.32) * heatEnergy * effCrackAlpha);
                worldOut += stSoftKneeClamp(crackEmit, 0.62) * 0.55;
                emitAdd += stSoftKneeClamp(crackEmit, 0.14);
            }
        }

        // ── 9. 命中前 3 tick（9~12t）提前亮起的 stWorldRelight 地表焦散预照亮环（贯地后无缝交棒给上方沿柱 3 点重打光） ──
        float prelightOnly = prelight * (1.0 - beamEnv * 0.85);
        if (prelightOnly > 0.002) {
            vec3 lightPos = centerRel + vec3(0.0, 3.6, 0.0);
            vec3 lightCol = mix(cCyan, mix(cViolet, cWhite, 0.45), 0.35 + 0.35 * beamActive);
            vec3 relit = stWorldRelight(
                wp, surfN,
                lightPos,
                lightCol,
                rad * (1.45 + 0.35 * beamActive),
                prelightOnly * 1.25 * alpha,
                0.78,
                StTime
            );
            vec3 safeRelit = stSoftKneeClamp(relit, 0.42);
            worldOut += worldOut * safeRelit * 1.15 + safeRelit * 0.14;
            emitAdd += safeRelit * 0.24;
        }

        // 将遥测图形柔和叠加回地面，并把锐利发光线条送入 outEmit 驱动 6 级 Bloom
        worldOut += stSoftKneeClamp(teleFinal, 0.55) * 0.68;
        emitAdd += stSoftKneeClamp(teleFinal, 0.18);
    }

    outColor = vec4(max(stSanitize(worldOut), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(prevEmit + emitAdd), vec3(0.0)), 1.0);
}
