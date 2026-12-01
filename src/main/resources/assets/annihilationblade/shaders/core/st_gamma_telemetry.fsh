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
// SE 3「伽马霆爆」3×3 轴吸附地表精密遥测 × 柱外白昼压暗 × 沿柱多点 stWorldRelight（Step 5.1 + 5.2）
//   - 单次合批最多 2 座并发天基轨道炮，严格零纹理、零动态分支 fwidth UB；
//   - 3×3 最小深度梯度 + 体素主轴平滑吸附（snapAxis），在斜坡、台阶与侧面崖壁上严丝合缝零黑线；
//   - Step 5.1：蜂巢六边形靶心网、双反向收缩环/72刻度游标、四角括弧、雷达扇面、45° 连通电路、七段读数与预照亮；
//   - Step 5.2：贯地期柱外空间衰减白昼压暗（独霸光源且保全 Stage 2e SKY 星海裂口辉光）+ 沿柱 3 点
//     （解析柱轴最近点 + 接地焦散溅射 + 中高空炮口光）实时照亮地表、崖壁、树木与建筑！
// =================================================================================================
#define ST_MAX_GAMMA_TELE 2

uniform sampler2D Sampler0;      // 线性 HDR 当前场景
uniform sampler2D Sampler1;      // R32F 纯净不透明场景深度
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 上一阶段自发光累积

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 TeleMeta; // x=strikeCount(0..2), y=bladePhase(0..1), z=0, w=0

// Java 端通过 GL20.glUniform4fv 批量上传（5×2 = 10 vec4 = 40 floats）
uniform vec4 StrikePosRad[ST_MAX_GAMMA_TELE];   // xyz=落点相对相机坐标, w=打击半径 R(m)
uniform vec4 StrikePhase[ST_MAX_GAMMA_TELE];    // x=warnProg(0..1), y=beamActive(0..1), z=aftermathFade(0..1), w=totalAlpha(0..1)
uniform vec4 StrikeReadout[ST_MAX_GAMMA_TELE];  // x=countdownSec(0..99.99), y=powerPct(0..99.99), z=prelightStrength(0..1+), w=seed01
uniform vec4 StrikeFacing[ST_MAX_GAMMA_TELE];   // xy=落点朝向玩家水平单位前向(xz), zw=临界闪烁因子(0..1) / 垂直高度上限
uniform vec4 StrikeBeam[ST_MAX_GAMMA_TELE];     // x=beamEnv(0..1), y=beamTopRelY(m), z=beamCoreRadius(m), w=exteriorDimStrength(0..1)

in vec2 texCoord;

// Minecraft 体素主轴平滑吸附：保住斜坡/弧面同时彻底消除方块 90° 棱角法线黑缝
vec3 stSnapVoxelAxis(vec3 rawN) {
    vec3 a = abs(rawN);
    vec3 axis;
    if (a.y >= a.x && a.y >= a.z) {
        axis = vec3(0.0, rawN.y >= 0.0 ? 1.0 : -1.0, 0.0);
    } else if (a.x >= a.z) {
        axis = vec3(rawN.x >= 0.0 ? 1.0 : -1.0, 0.0, 0.0);
    } else {
        axis = vec3(0.0, 0.0, rawN.z >= 0.0 ? 1.0 : -1.0);
    }
    return normalize(mix(rawN, axis, 0.72));
}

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
        float innerDisc = (1.0 - smoothstep(0.88, 1.18, rNorm)) * revealWave * (1.0 - aftermathFade * 0.55);
        float darkenAmt = innerDisc * (0.40 + 0.14 * critPulse + 0.18 * beamActive) * localAlpha;
        worldOut = mix(worldOut, max(worldOut * 0.34, cAbyss * 1.4), stSaturate(darkenAmt));

        // ── 2. 蜂巢六边形靶心度规网（随锁定由外向内扫亮） ──
        float hexScale = 1.35;
        vec4 hex = stHexGrid(pSurf * hexScale + vec2(seed * 9.7, -seed * 5.3));
        float hexStroke = stAaStrokeFp(hex.z, 0.026, fpWorld * hexScale);
        float hexReveal = smoothstep(1.12 - warnProg * 1.25, 0.82 - warnProg * 1.15, rNorm);
        float hexEnv = (1.0 - smoothstep(0.62, 1.08, rNorm)) * hexReveal * (1.0 - aftermathFade * 0.72);
        float hexCellBlink = 0.55 + 0.45 * sin(StTime * 4.8 + hex.w * ST_TAU);
        float hexMask = hexStroke * hexEnv * hexCellBlink;

        // ── 3. 双反向收缩虚线测距环 + 72 刻度天文游标环 + 中心十字准星 ──
        float shrinkEase = 1.0 - pow(1.0 - warnProg, 2.2);
        float outerRingR = mix(rad * 1.56, rad * 1.00, shrinkEase);
        float innerRingR = mix(rad * 0.92, rad * 0.58, shrinkEase);
        float outerDash = stDashedRingFp(pSurf, outerRingR, max(0.042, rad * 0.0085), 32.0, StTime * 0.45 + seed * ST_TAU, fpWorld);
        float outerThin = stAaStrokeFp(abs(length(pSurf) - (outerRingR + rad * 0.055)), max(0.018, rad * 0.0038), fpWorld) * 0.72;
        vec4 gauge = stEntropyArcGaugeFp(pSurf, innerRingR, max(0.085, rad * 0.020), max(warnProg, beamActive), -StTime * 0.72 + seed * 3.1, fpWorld);

        // 靶心精密十字标尺与 45° 内瞄准菱形
        float crossH = stAaStrokeFp(stSegDist(pSurf, vec2(-rad * 0.36, 0.0), vec2(rad * 0.36, 0.0)), 0.022, fpWorld);
        float crossV = stAaStrokeFp(stSegDist(pSurf, vec2(0.0, -rad * 0.36), vec2(0.0, rad * 0.36)), 0.022, fpWorld);
        float centerHole = smoothstep(0.14, 0.28, length(pSurf));
        float centerDot = exp(-dot(pSurf, pSurf) / max(rad * rad * 0.0032, 0.015));
        float crosshair = max(crossH, crossV) * centerHole * (1.0 - aftermathFade * 0.75);

        // ── 4. 四角斜切瞄准括弧（随警告进度向落点外框咔哒收紧） ──
        float brkHalf = mix(rad * 1.18, rad * 0.78, shrinkEase);
        vec2 rotBrkP = stRot2(0.78539816 * (1.0 - shrinkEase * 0.35) + seed * 1.57) * pSurf;
        float brackets = stCornerBracketsFp(rotBrkP, vec2(brkHalf), rad * 0.26, max(0.045, rad * 0.0095), fpWorld)
            * (1.0 - aftermathFade * 0.65);

        // ── 5. 360° 扫掠雷达扇面 + 3 道向心收缩脉冲环 ──
        float ang = stSafeAtan(pSurf.y, pSurf.x);
        float radarHead = mod(StTime * (2.6 + 2.4 * warnProg) + seed * ST_TAU, ST_TAU) - ST_PI;
        float dAng = mod(radarHead - ang + ST_TAU, ST_TAU);
        float radarSweep = exp(-dAng * 3.8) * (1.0 - smoothstep(0.0, 0.06, dAng - 0.001));
        float radarLine = exp(-min(dAng, ST_TAU - dAng) * 42.0);
        float radarMask = (radarSweep * 0.32 + radarLine * 0.95) * (1.0 - smoothstep(0.92, 1.02, rNorm)) * (1.0 - beamActive * 0.55) * (1.0 - aftermathFade);

        float pulseWave = 0.0;
        for (int k = 0; k < 3; k++) {
            float pPhase = fract(StTime * (1.15 + 0.65 * warnProg) + float(k) * 0.3333 + seed);
            float pR = mix(rad * 1.38, rad * 0.06, pPhase);
            float pw = stAaStrokeFp(abs(hDist - pR), max(0.032, rad * 0.007), fpWorld) * sin(pPhase * ST_PI);
            pulseWave = max(pulseWave, pw);
        }
        pulseWave *= (1.0 - aftermathFade * 0.85);

        // ── 6. 外围 45° 倒角连通轨道电路迹线与过孔（沿地表/墙面自然攀爬蔓延） ──
        float circScale = 0.72;
        float circRaw = stCircuitTracesFp(pSurf * circScale + vec2(seed * 13.1, seed * 7.9), StTime, fpWorld * circScale);
        float circBand = smoothstep(0.76, 1.02, rNorm) * (1.0 - smoothstep(1.58, 2.15, rNorm));
        float circMask = circRaw * circBand * smoothstep(0.08, 0.45, warnProg + beamActive * 0.5) * (1.0 - aftermathFade * 0.35);

        // ── 7. 面向玩家的七段数码管双行读数（顶面清晰呈现，绝不倒立） ──
        float readoutMask = 0.0;
        if (isTopFace && rNorm > 0.35 && rNorm < 1.65) {
            readoutMask = evalTelemetryReadout(local3.xz, StrikeFacing[i].xy, rad, countdownSec, powerPct, fpWorld)
                * (1.0 - aftermathFade * 0.78);
        }

        // ── 8. 配色组合（极夜暗底 + 切伦科夫冰青主网 + 天文星金刻度/锁定框 + 临界最后 3t 白热×电紫跃迁） ──
        vec3 critAccent = mix(cGold, mix(cViolet, cWhite, 0.58), critPulse);
        vec3 cyanLineCol = mix(cCyan, cWhite, critPulse * 0.36);

        vec3 teleRgb = vec3(0.0);
        // 冰青基础结构：蜂巢网 + 外虚线环 + 雷达扫描 + 轨道电路
        teleRgb += cyanLineCol * (hexMask * 0.58 + outerDash * 1.15 + outerThin * 0.55 + radarMask * 0.78 + pulseWave * 0.88 + circMask * 0.74);
        // 天文星金精密仪器：72 细刻度 + 12 宫主刻度 + 四角斜切瞄准括弧 + 十字标尺
        teleRgb += critAccent * (gauge.x * 0.72 + gauge.y * 1.48 + brackets * 1.42 + crosshair * 0.95);
        // 高能充能弧 + 读头尖峰 + 七段数码管 + 靶心奇点
        vec3 readoutTint = mix(mix(cCyan, cGold, 0.32), mix(cViolet, cWhite, 0.72), critPulse);
        teleRgb += mix(cCyan, cWhite, 0.45 + 0.40 * critPulse) * (gauge.z * 0.92 + gauge.w * 2.10 + centerDot * (1.35 + 1.80 * critPulse));
        teleRgb += readoutTint * (readoutMask * (1.55 + 1.15 * critPulse));

        // 临界最后 3t 极克制微脉冲呼吸（频率严格克制不闪烁刺眼）
        float critBoost = 1.0 + critPulse * (0.28 + 0.16 * sin(StTime * 18.0));
        vec3 teleFinal = teleRgb * (localAlpha * critBoost);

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
