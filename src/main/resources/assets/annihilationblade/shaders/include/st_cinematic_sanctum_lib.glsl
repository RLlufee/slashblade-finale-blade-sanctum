// =================================================================================================
// 星穹电影管线 Step 10.0：Act IV 行星级浑天星穹大圣殿 — 超高精 SDF Raymarching 巨构材质与几何库
//   - 对标 star_gun.fsh 电影级硬表面工程工艺：
//     1. 三层正交行星级巨构环：斜切倒角主轨 + 真实 3D 空间镂空斜撑桁架 + 12 组重型磁力卡钳 + 36 枚散热百叶 + 6 枚内倾聚焦电磁爪 + 百米级微光观测窗群（Scale Cue 巨物感核心！）；
//     2. 7 座实体 3D 八面体星穹蓝宝石棱镜塔（带暗钛金底座卡爪）；
//     3. 32 步软自阴影（银河核心主光）+ 20 步奇点中心点光阴影 + 5 步 SDF 环境光遮蔽 + 1-Bounce 金属自反射 + 实拍银河 IBL；
//     4. 24fps 阶梯高能电弧 + 深度遮挡准直激光 + 奇点坍缩前 0.28s 吸光内爆张力。
//   - 严禁嵌套 #moj_import；严禁在动态分支内使用 dFdx/texture()；禁用保留字 half/sample/fixed/filter。
// =================================================================================================

// 材质 ID 常量
const float MAT_TITANIUM   = 1.0; // 外环拉丝钛银重装甲
const float MAT_DARK_ARMOR = 2.0; // 深碳钢内桁架/卡钳壳
const float MAT_OBSIDIAN   = 3.0; // 中环黑曜离子加速壳体
const float MAT_COIL_EMIT  = 4.0; // 中环内凹切伦科夫等离子线圈槽
const float MAT_GOLD       = 5.0; // 内环锻造天文星金圣环
const float MAT_PRONG_EMIT = 6.0; // 内环 6 枚聚焦电磁爪发射尖端
const float MAT_CRYSTAL    = 7.0; // 7 座蓝宝石八面体星穹棱镜
const float MAT_WIN_WARM   = 8.0; // 巨构微光观测窗/航标指示灯（尺标感灵魂！）

// 每像素一次初始化的三层旋转基矩阵与动画全局变量（零循环内重复三角函数开销）
mat3 gRingMat0, gRingMat1, gRingMat2;
vec3 gSanU, gSanV, gSanN;
float gLockProg, gTearProg, gLockPulse, gLaserPower, gImplosion, gTimeSec, gAnchorSpin;
float gPrismAngles[7];
bool gLiteMode;

// ─────────────────────────── 1. 构造正交旋转基（与 Java 端同步） ───────────────────────────

mat3 stBuildArmillaryMat(vec3 bU, vec3 bV, vec3 bN, float tiltX, float tiltZ, float spin) {
    float cx = cos(tiltX);
    float sx = sin(tiltX);
    vec3 v1 = bV * cx + bN * sx;
    vec3 n1 = -bV * sx + bN * cx;
    vec3 u1 = bU;

    float cz = cos(tiltZ);
    float sz = sin(tiltZ);
    vec3 u2 = u1 * cz + n1 * sz;
    vec3 n2 = -u1 * sz + n1 * cz;
    vec3 v2 = v1;

    float cs = cos(spin);
    float ss = sin(spin);
    vec3 rU = normalize(u2 * cs + v2 * ss);
    vec3 rV = normalize(-u2 * ss + v2 * cs);
    vec3 rN = normalize(cross(rU, rV));
    // mat3 按列存储 (rU, rN, rV)，因此 transpose(M) * p 可将世界坐标映射到 (x=rU, y=rN法向高度, z=rV)
    return mat3(rU, rN, rV);
}

// ─────────────────────────── 2. 基础硬表面 SDF 图元 ───────────────────────────

float sdBox3(vec3 p, vec3 b) {
    vec3 q = abs(p) - b;
    return length(max(q, 0.0)) + min(max(q.x, max(q.y, q.z)), 0.0);
}

float sdRoundBox3(vec3 p, vec3 b, float r) {
    vec3 q = abs(p) - b;
    return length(max(q, 0.0)) + min(max(q.x, max(q.y, q.z)), 0.0) - r;
}

float sdCapsule3(vec3 p, vec3 a, vec3 b, float r) {
    vec3 pa = p - a;
    vec3 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-5), 0.0, 1.0);
    return length(pa - ba * h) - r;
}

float sdOctahedron3(vec3 p, float s) {
    vec3 ap = abs(p);
    return (ap.x + ap.y + ap.z - s) * 0.57735027;
}

// 周期极坐标对称折叠：将 (x, z) 折叠入 [-sector/2, +sector/2]（无接缝重复 3D 结构件）
vec2 stPolarFold(vec2 xz, float count, out float outSectorId) {
    float ang = stSafeAtan(xz.y, xz.x);
    float sector = ST_TAU / count;
    outSectorId = floor((ang + sector * 0.5) / sector);
    float aLocal = mod(ang + sector * 0.5, sector) - sector * 0.5;
    float r = length(xz);
    return vec2(cos(aLocal) * r, sin(aLocal) * r);
}

vec2 opMinMat(vec2 a, vec2 b) {
    return (a.x < b.x) ? a : b;
}

// ─────────────────────────── 3. 三层巨构浑天仪环 SDF 精细雕塑 ───────────────────────────

// 外环（R=4.55）：双倒角钛银主轨 + 真实镂空 48 组 3D 斜撑桁架 + 12 组重型磁力卡钳 + 微光观测窗
vec2 mapOuterRing(vec3 pWorld, float bestD) {
    vec3 p = transpose(gRingMat0) * pWorld; // x,z 在环面内，y 沿环法线
    float r = length(p.xz);
    float dShell = length(max(vec2(abs(r - 4.55) - 0.52, abs(p.y) - 0.34), 0.0));
    if (dShell > bestD + 0.12) return vec2(dShell + 0.04, MAT_TITANIUM);

    float rOff = r - 4.55;
    // 1. 外侧与内侧两条倒角重装甲主梁（中空开槽，供穿隙体积光直射！）
    float railOut = length(max(vec2(abs(rOff - 0.28) - 0.095, abs(p.y) - 0.165), 0.0)) - 0.022;
    float railIn  = length(max(vec2(abs(rOff + 0.27) - 0.078, abs(p.y) - 0.135), 0.0)) - 0.018;
    // 上下缘加强倒角护边（形成工字梁深度层次）
    float flange  = length(max(vec2(abs(rOff - 0.29) - 0.125, abs(abs(p.y) - 0.145) - 0.032), 0.0)) - 0.010;
    vec2 res = vec2(min(min(railOut, railIn), flange), MAT_TITANIUM);

    // 2. 12 组巨型磁力卡钳装甲仓（包裹主梁，提供宏大剪影节奏）
    float clampId;
    vec2 p12 = stPolarFold(p.xz, 12.0, clampId);
    vec3 q12 = vec3(p12.x - 4.55, p.y, p12.y);
    float clampMain = sdRoundBox3(q12 - vec3(0.04, 0.0, 0.0), vec3(0.39, 0.225, 0.28), 0.026);
    // 卡钳斜面削切凹槽
    float clampNotch = sdBox3(vec3(q12.x - 0.44, abs(q12.y) - 0.0, q12.z), vec3(0.08, 0.11, 0.16));
    clampMain = max(clampMain, -clampNotch);
    res = opMinMat(res, vec2(clampMain, MAT_DARK_ARMOR));

    if (!gLiteMode) {
        // 3. 真实 3D 镂空斜撑桁架（48 组 X 型交叉空间钢梁连接内外主轨）
        float trussId;
        vec2 p48 = stPolarFold(p.xz, 48.0, trussId);
        vec3 q48 = vec3(p48.x - 4.55, abs(p.y) - 0.085, p48.y);
        float strutA = sdCapsule3(q48, vec3(-0.22, 0.0, -0.24), vec3(0.22, 0.0, 0.24), 0.022);
        float strutB = sdCapsule3(q48, vec3(-0.22, 0.0,  0.24), vec3(0.22, 0.0, -0.24), 0.022);
        float crossBar = sdCapsule3(vec3(p48.x - 4.55, p.y, p48.y), vec3(-0.23, -0.10, 0.0), vec3(0.23, 0.10, 0.0), 0.018);
        res = opMinMat(res, vec2(min(min(strutA, strutB), crossBar), MAT_DARK_ARMOR));

        // 4. 卡钳外侧微光航标/观测窗嵌条（Scale Cue：立刻赋予整座环 50km 级的星舰巨构尺度感！）
        float winStrip = sdBox3(vec3(q12.x - 0.415, abs(q12.y) - 0.145, q12.z), vec3(0.016, 0.014, 0.19));
        res = opMinMat(res, vec2(winStrip, MAT_WIN_WARM));
    }

    return res;
}

// 中环（R=3.25）：黑曜碳钢离子加速主环 + 36 组放射状散热百叶 + 内凹切伦科夫等离子线圈槽
vec2 mapMidRing(vec3 pWorld, float bestD) {
    vec3 p = transpose(gRingMat1) * pWorld;
    float r = length(p.xz);
    float dShell = length(max(vec2(abs(r - 3.25) - 0.42, abs(p.y) - 0.26), 0.0));
    if (dShell > bestD + 0.10) return vec2(dShell + 0.03, MAT_OBSIDIAN);

    float rOff = r - 3.25;
    // 主装甲截面带内侧能量凹槽（形成深暗阴影边框包围发光等离子通道）
    float body = length(max(vec2(abs(rOff) - 0.23, abs(p.y) - 0.145), 0.0)) - 0.022;
    float innerGroove = length(max(vec2(abs(rOff + 0.22) - 0.095, abs(p.y) - 0.058), 0.0));
    body = max(body, -innerGroove);
    vec2 res = vec2(body, MAT_OBSIDIAN);

    // 深嵌在凹槽内的发光等离子线圈管道
    float coil = length(vec2(rOff + 0.165, p.y)) - 0.042;
    res = opMinMat(res, vec2(coil, MAT_COIL_EMIT));

    // 36 组高精密外突散热百叶 + 顶部双联加强筋
    if (!gLiteMode) {
        float finId;
        vec2 p36 = stPolarFold(p.xz, 36.0, finId);
        vec3 q36 = vec3(p36.x - 3.25, p.y, p36.y);
        float fin = sdRoundBox3(q36 - vec3(0.24, 0.0, 0.0), vec3(0.11, 0.115, 0.032), 0.008);
        // 环面上下对称锁环肋骨（跨越等离子凹槽，投射真实分段光栅！）
        float rib = sdRoundBox3(vec3(q36.x + 0.04, abs(q36.y) - 0.115, q36.z), vec3(0.22, 0.045, 0.042), 0.008);
        res = opMinMat(res, vec2(min(fin, rib), MAT_DARK_ARMOR));
    }
    return res;
}

// 内环（R=2.08）：锻造天文星金八角圣环 + 6 枚内倾巨型电磁聚焦爪（直指中央奇点！）
vec2 mapInnerRing(vec3 pWorld, float bestD) {
    vec3 p = transpose(gRingMat2) * pWorld;
    float r = length(p.xz);
    float dShell = length(max(vec2(abs(r - 1.72) - 0.68, abs(p.y) - 0.26), 0.0));
    if (dShell > bestD + 0.10) return vec2(dShell + 0.03, MAT_GOLD);

    float rOff = r - 2.08;
    // 八角削肩天文星金圣环（斜切面在银河核心主光下呈现刀锋级金辉反光！）
    float goldRing = length(max(vec2(abs(rOff) - 0.145, abs(p.y) - 0.112), 0.0)) - 0.024;
    float crownRim = length(max(vec2(abs(rOff - 0.12) - 0.045, abs(abs(p.y) - 0.095) - 0.025), 0.0)) - 0.008;
    vec2 res = vec2(min(goldRing, crownRim), MAT_GOLD);

    // 6 枚向心锥形聚焦电磁爪（从 r=2.05 探向 r=1.18，构成强力向心仪式焦点！）
    float prongId;
    vec2 p6 = stPolarFold(p.xz, 6.0, prongId);
    vec3 q6 = vec3(p6.x, p.y, p6.y);
    // 爪身（双臂夹持结构）
    float armA = sdCapsule3(q6, vec3(2.04,  0.075, 0.0), vec3(1.26,  0.032, 0.0), 0.044);
    float armB = sdCapsule3(q6, vec3(2.04, -0.075, 0.0), vec3(1.26, -0.032, 0.0), 0.044);
    float collar = sdRoundBox3(q6 - vec3(1.88, 0.0, 0.0), vec3(0.16, 0.145, 0.115), 0.018);
    res = opMinMat(res, vec2(min(min(armA, armB), collar), MAT_GOLD));

    // 电磁爪最前端的高能白炽聚焦发射极头
    float tip = sdCapsule3(q6, vec3(1.36, 0.0, 0.0), vec3(1.16, 0.0, 0.0), 0.028);
    res = opMinMat(res, vec2(tip, MAT_PRONG_EMIT));

    return res;
}

// 7 座实体 3D 星穹蓝宝石棱镜塔（沿 SevenStarPattern 角位悬浮于外环与中环之间）
vec2 mapSevenPrisms(vec3 pWorld, float bestD) {
    // 全局环形包围壳快速剔除
    vec3 lp = vec3(dot(pWorld, gSanU), dot(pWorld, gSanN), dot(pWorld, gSanV));
    float r = length(lp.xz);
    float dRingShell = length(max(vec2(abs(r - 3.88) - 0.45, abs(lp.y) - 0.62), 0.0));
    if (dRingShell > bestD + 0.12) return vec2(dRingShell + 0.04, MAT_CRYSTAL);

    vec2 res = vec2(1.0e5, MAT_CRYSTAL);
    for (int i = 0; i < 7; i++) {
        float fi = float(i);
        float ang = gPrismAngles[i] + gAnchorSpin;
        float yOff = 0.24 * sin(fi * 2.13 + gTimeSec * 0.72);
        vec3 cPos = vec3(cos(ang) * 3.88, yOff, sin(ang) * 3.88);
        vec3 d = lp - cPos;
        float dBound = length(d) - 0.36;
        if (dBound > min(res.x, bestD) + 0.08) continue;
        // 旋转八面体蓝宝石晶核
        vec2 rotXZ = stRot2(gTimeSec * 0.95 + fi * 1.1) * d.xz;
        vec3 cp = vec3(rotXZ.x, d.y * 0.68, rotXZ.y);
        float crystal = sdOctahedron3(cp, 0.165);
        res = opMinMat(res, vec2(crystal, MAT_CRYSTAL));

        if (!gLiteMode) {
            // 包围晶核的微型暗钛双爪悬浮基座
            float cageY = abs(d.y) - 0.20;
            float baseRing = length(vec2(length(d.xz) - 0.13, cageY)) - 0.018;
            res = opMinMat(res, vec2(baseRing, MAT_DARK_ARMOR));
        }
    }
    return res;
}

// 圣殿全局统一 SDF 场景场
vec2 mapSanctum(vec3 p) {
    vec2 res = vec2(1.0e5, 0.0);
    res = opMinMat(res, mapOuterRing(p, res.x));
    res = opMinMat(res, mapMidRing(p, res.x));
    res = opMinMat(res, mapInnerRing(p, res.x));
    res = opMinMat(res, mapSevenPrisms(p, res.x));
    return res;
}

// ─────────────────────────── 4. 过松弛球体追踪、法线、软自阴影、AO 与 1-Bounce 反射 ───────────────────────────

vec3 calcSanctumNormal(vec3 p, float tHit) {
    float eps = max(0.0007, tHit * 0.00042);
    vec2 e = vec2(1.0, -1.0) * (eps * 0.57735027);
    return normalize(
        e.xyy * mapSanctum(p + e.xyy).x +
        e.yyx * mapSanctum(p + e.yyx).x +
        e.yxy * mapSanctum(p + e.yxy).x +
        e.xxx * mapSanctum(p + e.xxx).x
    );
}

// 32 步改进型半影方向软自阴影（银河核心主光投射环间巨大锐利阴影！）
float traceSanctumShadowDir(vec3 ro, vec3 lightDir, float tMax) {
    gLiteMode = true;
    float sh = 1.0;
    float t = 0.035;
    float prevD = 1.0e5;
    for (int i = 0; i < 32; i++) {
        float h = mapSanctum(ro + lightDir * t).x;
        if (h < 0.0012) {
            gLiteMode = false;
            return 0.0;
        }
        float y = (h * h) / max(2.0 * prevD, 1.0e-4);
        float d = sqrt(max(h * h - y * y, 0.0));
        sh = min(sh, 10.5 * d / max(0.001, t - y));
        prevD = h;
        t += clamp(h, 0.025, 0.55);
        if (t > tMax || sh < 0.02) break;
    }
    gLiteMode = false;
    return stSaturate(sh);
}

// 20 步中心奇点点光阴影（让内环聚焦爪在中环/外环上投下震撼的放射状黑影！）
float traceSanctumShadowPoint(vec3 ro, vec3 lightPos) {
    vec3 toL = lightPos - ro;
    float maxDist = length(toL);
    if (maxDist < 0.15) return 1.0;
    vec3 lDir = toL / maxDist;
    gLiteMode = true;
    float sh = 1.0;
    float t = 0.04;
    float limit = max(maxDist - 0.35, 0.05);
    for (int i = 0; i < 20; i++) {
        float h = mapSanctum(ro + lDir * t).x;
        if (h < 0.0015) {
            gLiteMode = false;
            return 0.0;
        }
        sh = min(sh, 7.5 * h / max(t, 0.001));
        t += clamp(h, 0.03, 0.50);
        if (t >= limit || sh < 0.02) break;
    }
    gLiteMode = false;
    return stSaturate(sh);
}

// 5 步 SDF 环境光遮蔽（在桁架、百叶与倒角缝隙里压出厚重墨黑体积感）
float calcSanctumAo(vec3 p, vec3 n) {
    gLiteMode = true;
    float occ = 0.0;
    float w = 1.0;
    for (int i = 1; i <= 5; i++) {
        float dist = 0.032 + 0.058 * float(i);
        float d = mapSanctum(p + n * dist).x;
        occ += (dist - d) * w;
        w *= 0.68;
    }
    gLiteMode = false;
    return stSaturate(1.0 - 2.15 * occ);
}

// 轻量 1-Bounce 反射追踪（让抛光金环/钛环真实倒映兄弟环与发光等离子线圈！）
vec2 marchSanctumBounce(vec3 ro, vec3 rd) {
    gLiteMode = true;
    float t = 0.04;
    for (int i = 0; i < 36; i++) {
        vec2 h = mapSanctum(ro + rd * t);
        if (h.x < 0.004) {
            gLiteMode = false;
            return vec2(t, h.y);
        }
        t += max(h.x * 1.18, 0.02);
        if (t > 10.5) break;
    }
    gLiteMode = false;
    return vec2(-1.0, 0.0);
}

// ─────────────────────────── 5. 程序化面板接缝、拉丝微法线与硬表面物理 PBR 着色 ───────────────────────────

float evalPanelSeams(vec3 pLocal, float scaleFreq) {
    vec3 q = fract(pLocal * scaleFreq);
    vec3 edge = min(q, 1.0 - q);
    float seamX = 1.0 - smoothstep(0.0, 0.035, edge.x);
    float seamZ = 1.0 - smoothstep(0.0, 0.035, edge.z);
    return stSaturate(max(seamX, seamZ));
}

void evalMaterialProps(
    float matId,
    vec3 pWorld,
    int envVariant,
    out vec3 outAlbedo,
    out float outMetal,
    out float outRough,
    out vec3 outEmissive,
    out float outEmitMask
) {
    outAlbedo = vec3(0.45);
    outMetal = 0.80;
    outRough = 0.30;
    outEmissive = vec3(0.0);
    outEmitMask = 0.0;

    vec3 cyanCore = (envVariant == 3) ? vec3(0.32, 0.94, 1.00) : vec3(0.12, 0.90, 1.00);
    vec3 goldTint = (envVariant == 2) ? vec3(1.00, 0.56, 0.18) : vec3(1.00, 0.78, 0.36);

    // 3D 微划痕/装甲面板变化
    vec4 nMicro = textureLod(Noise3D, pWorld * 0.42 + vec3(0.17, 0.31, 0.53), 0.0);
    float panelVar = 0.82 + 0.34 * smoothstep(0.25, 0.78, nMicro.r);

    if (matId < 1.5) {
        // MAT_TITANIUM: 冷冽航天拉丝钛银（极低漫反射 + 高金属锐利镜面！）
        vec3 lp = transpose(gRingMat0) * pWorld;
        float seam = evalPanelSeams(lp, 3.2);
        outAlbedo = vec3(0.66, 0.74, 0.84) * panelVar * (1.0 - seam * 0.42);
        outMetal = 0.92;
        outRough = clamp(0.22 + 0.14 * nMicro.g + seam * 0.25, 0.14, 0.55);
    } else if (matId < 2.5) {
        // MAT_DARK_ARMOR: 重型碳钢桁架与卡钳（极深暗色调，拉高明暗剪影对比！）
        outAlbedo = vec3(0.11, 0.14, 0.19) * panelVar;
        outMetal = 0.78;
        outRough = clamp(0.34 + 0.16 * nMicro.g, 0.22, 0.62);
    } else if (matId < 3.5) {
        // MAT_OBSIDIAN: 中环黑曜碳钢加速壳体
        vec3 lp = transpose(gRingMat1) * pWorld;
        float seam = evalPanelSeams(lp, 4.0);
        outAlbedo = vec3(0.055, 0.075, 0.115) * panelVar * (1.0 - seam * 0.45);
        outMetal = 0.68;
        outRough = clamp(0.24 + 0.14 * nMicro.b + seam * 0.22, 0.16, 0.52);
    } else if (matId < 4.5) {
        // MAT_COIL_EMIT: 中环周向波浪逐段点亮的等离子加速线圈（对标 star_gun waveAt 充能！）
        vec3 lp = transpose(gRingMat1) * pWorld;
        float ang = fract(stSafeAtan(lp.z, lp.x) * (1.0 / ST_TAU) + 0.5);
        // 双对称波前随 lockProg 沿圆周高速扫掠合拢！
        float symAng = abs(ang * 2.0 - 1.0);
        float waveCharge = smoothstep(symAng - 0.12, symAng + 0.04, gLockProg * 1.18);
        float pulseArc = 0.68 + 0.32 * sin(ang * 48.0 - gTimeSec * 14.0);
        float power = (0.28 + 2.15 * waveCharge * pulseArc + 2.8 * gLockPulse + 1.8 * gLaserPower) * (1.0 + 1.4 * gImplosion);
        outAlbedo = vec3(0.06, 0.16, 0.24);
        outMetal = 0.20;
        outRough = 0.18;
        outEmissive = mix(cyanCore, vec3(0.98, 0.99, 1.00), stSaturate(0.28 + 0.45 * gLockPulse + 0.42 * gImplosion)) * power;
        outEmitMask = 1.0;
    } else if (matId < 5.5) {
        // MAT_GOLD: 锻造天文星金（高金属度真金反射，零黄色塑料感！）
        vec3 lp = transpose(gRingMat2) * pWorld;
        float seam = evalPanelSeams(lp, 5.2);
        outAlbedo = mix(vec3(0.95, 0.72, 0.28), vec3(1.00, 0.84, 0.48), nMicro.r * 0.5) * (1.0 - seam * 0.46);
        if (envVariant == 3) {
            outAlbedo = vec3(0.72, 0.86, 0.98) * (1.0 - seam * 0.46); // 末地变体：星陨秘银白金
        }
        outMetal = 0.96;
        outRough = clamp(0.18 + 0.12 * nMicro.g + seam * 0.24, 0.12, 0.45);
    } else if (matId < 6.5) {
        // MAT_PRONG_EMIT: 6 枚聚焦电磁爪尖端白炽发射极
        float power = 1.4 + 4.8 * gLaserPower + 5.5 * gImplosion + 4.0 * gLockPulse;
        outAlbedo = vec3(0.12, 0.25, 0.32);
        outMetal = 0.2;
        outRough = 0.15;
        outEmissive = mix(cyanCore, vec3(1.00, 0.99, 0.98), 0.58 + 0.35 * gImplosion) * power;
        outEmitMask = 1.0;
    } else if (matId < 7.5) {
        // MAT_CRYSTAL: 7 座实体 3D 蓝宝石八面体星穹棱镜（深邃蓝宝石内芯 + 晶棱高光，告别平白多边形！）
        vec3 lp = vec3(dot(pWorld, gSanU), dot(pWorld, gSanN), dot(pWorld, gSanV));
        float ang = stSafeAtan(lp.z, lp.x);
        float active = smoothstep(0.06, 0.82, gLockProg * 1.15);
        float shimmer = 0.80 + 0.20 * sin(ang * 7.0 - gTimeSec * 8.0);
        outAlbedo = vec3(0.05, 0.36, 0.88);
        outMetal = 0.25;
        outRough = 0.06;
        outEmissive = mix(vec3(0.06, 0.52, 0.98), cyanCore, 0.48 + 0.32 * gLaserPower)
                    * ((0.42 + 1.15 * active * shimmer + 1.25 * gLaserPower) * (1.0 - 0.35 * gImplosion));
        outEmitMask = 0.55;
    } else {
        // MAT_WIN_WARM: 外环观测窗/星舰微光航标灯带（间隔呼吸，赋予史诗巨物尺标！）
        vec3 lp = transpose(gRingMat0) * pWorld;
        float winCell = floor(stSafeAtan(lp.z, lp.x) * 180.0);
        float wRnd = stHash11(winCell * 7.31 + 3.1);
        float winOn = step(0.32, wRnd);
        vec3 wCol = mix(goldTint, vec3(0.55, 0.92, 1.00), step(0.76, wRnd));
        outAlbedo = vec3(0.05);
        outMetal = 0.1;
        outRough = 0.2;
        outEmissive = wCol * (winOn * (1.35 + 1.2 * gLockPulse) * (1.0 - 0.65 * gImplosion));
        outEmitMask = winOn * 0.6;
    }
}

// 完整 Cook-Torrance GGX PBR + 双源阴影 + AO + 1-Bounce 金属自反射 + 实拍银河 IBL
void shadeSanctumHit(
    vec3 hitP,
    vec3 n,
    vec3 rd,
    float matId,
    float tHit,
    int envVariant,
    sampler2D panoTex,
    out vec3 outCol,
    out vec3 outBrightEmit,
    out float outGodRayMask
) {
    vec3 albedo;
    float metal, rough;
    vec3 emissive;
    float emitMask;
    evalMaterialProps(matId, hitP, envVariant, albedo, metal, rough, emissive, emitMask);

    // 高频 3D 拉丝微法线扰动（温和幅值 + 严格限制偏移防掠射翻转黑斑！）
    vec3 microN = textureLod(Noise3D, hitP * 2.15 + vec3(0.37), 0.0).xyz * 2.0 - 1.0;
    float bumpAmp = (matId < 6.5) ? 0.026 : 0.004;
    vec3 nPert = normalize(n + microN * (bumpAmp * (1.0 - smoothstep(8.0, 18.0, tHit))));
    if (dot(nPert, -rd) > 0.04) {
        n = nPert;
    }

    vec3 v = -rd;
    float ndv = max(dot(n, v), 0.001);
    float ao = calcSanctumAo(hitP, n);

    // 蓝宝石晶体刻面菲涅耳边缘增辉 + 深邃内芯折射对比（令 8 个切面立现珠宝立体感！）
    if (matId >= 6.5 && matId < 7.5) {
        float crystalEdge = stSafePow(1.0 - ndv, 2.2);
        emissive = emissive * (0.28 + 1.65 * crystalEdge) + vec3(0.75, 0.96, 1.00) * (stSafePow(1.0 - ndv, 4.5) * 1.85);
    }

    // 内爆静默期压暗外光（0.28s 吸光张力，将全场焦聚死锁到中央奇点尖针！）
    float hushDim = 1.0 - 0.72 * gImplosion;

    // 1. 银河核心太阳系级暖白主光 + 32 步环间软自阴影（充足法线抬升 0.028 根除掠射黑斑！）
    vec3 lKey = normalize(vec3(0.62, 0.44, 0.65));
    float ndlKey = max(dot(n, lKey), 0.0);
    float shKey = (ndlKey > 0.004) ? traceSanctumShadowDir(hitP + n * 0.028, lKey, 11.5) : 0.0;
    vec3 keyRadiant = ((envVariant == 2) ? vec3(2.25, 1.42, 0.90) : vec3(2.05, 1.78, 1.44)) * (hushDim * shKey);

    // 2. 中央奇点高能点光源 + 20 步向心软自阴影（内环/中环内侧被冰青圣光烈烈映照！）
    vec3 toCore = -hitP;
    float coreDist = max(length(toCore), 0.35);
    vec3 lCore = toCore / coreDist;
    float ndlCore = max(dot(n, lCore), 0.0);
    float shCore = (ndlCore > 0.004) ? traceSanctumShadowPoint(hitP + n * 0.028, vec3(0.0)) : 0.0;
    float corePower = (1.6 + 6.8 * gLaserPower + 9.5 * gTearProg + 7.5 * gLockPulse + 8.0 * gImplosion) / (1.0 + coreDist * coreDist * 0.16);
    vec3 coreRadiant = mix(vec3(0.24, 0.86, 1.00), vec3(0.95, 0.99, 1.00), 0.35 + 0.40 * gImplosion) * (corePower * shCore);

    // 3. 暗背冷蓝轮缘补光（勾勒暗部金属倒角边缘，绝不洗白暗面）
    vec3 lRim = normalize(vec3(-0.72, -0.35, -0.58));
    vec3 rimRadiant = vec3(0.18, 0.42, 0.85) * (0.45 * hushDim);

    vec3 f0 = mix(vec3(0.04), albedo, metal);
    vec3 diffAlbedo = albedo * (1.0 - metal); // 铁律：纯金属零漫反射，彻底根除塑料质感！

    // Cook-Torrance GGX 计算辅助
    float a = max(rough * rough, 0.025);
    float a2 = a * a;
    float kG = ((rough + 1.0) * (rough + 1.0)) * 0.125;

    vec3 direct = vec3(0.0);

    // --- 主光 GGX ---
    if (ndlKey > 0.001 && shKey > 0.001) {
        vec3 hVec = normalize(lKey + v);
        float ndh = max(dot(n, hVec), 0.0);
        float vdh = max(dot(v, hVec), 0.0);
        float denomD = ndh * ndh * (a2 - 1.0) + 1.0;
        float D = a2 / max(ST_PI * denomD * denomD, 1.0e-5);
        float G = (ndv / (ndv * (1.0 - kG) + kG)) * (ndlKey / (ndlKey * (1.0 - kG) + kG));
        vec3 F = f0 + (1.0 - f0) * stSafePow(1.0 - vdh, 5.0);
        vec3 spec = (D * G * F) / max(4.0 * ndv * ndlKey, 1.0e-4);
        direct += ((diffAlbedo * (1.0 / ST_PI)) * (1.0 - F) + spec) * keyRadiant * ndlKey;
    }

    // --- 奇点点光 GGX ---
    if (ndlCore > 0.001 && shCore > 0.001) {
        vec3 hVec = normalize(lCore + v);
        float ndh = max(dot(n, hVec), 0.0);
        float vdh = max(dot(v, hVec), 0.0);
        float denomD = ndh * ndh * (a2 - 1.0) + 1.0;
        float D = a2 / max(ST_PI * denomD * denomD, 1.0e-5);
        float G = (ndv / (ndv * (1.0 - kG) + kG)) * (ndlCore / (ndlCore * (1.0 - kG) + kG));
        vec3 F = f0 + (1.0 - f0) * stSafePow(1.0 - vdh, 5.0);
        vec3 spec = (D * G * F) / max(4.0 * ndv * ndlCore, 1.0e-4);
        direct += ((diffAlbedo * (1.0 / ST_PI)) * (1.0 - F) + spec) * coreRadiant * ndlCore;
    }

    // --- 暗背轮缘高光 ---
    float ndlRim = max(dot(n, lRim), 0.0);
    if (ndlRim > 0.001) {
        vec3 hVec = normalize(lRim + v);
        float ndh = max(dot(n, hVec), 0.0);
        float denomD = ndh * ndh * (a2 - 1.0) + 1.0;
        float D = a2 / max(ST_PI * denomD * denomD, 1.0e-5);
        vec3 F = f0 + (1.0 - f0) * stSafePow(1.0 - ndv, 5.0);
        direct += (diffAlbedo * 0.16 + F * D * 0.25) * rimRadiant * ndlRim * ao;
    }

    // 4. 真实 1-Bounce 金属自反射 + 实拍 360° 银河全景物理 IBL（告别死灰单色反光！）
    vec3 reflDir = reflect(rd, n);
    vec3 Fenv = f0 + (max(vec3(1.0 - rough), f0) - f0) * stSafePow(1.0 - ndv, 5.0);
    vec3 envSpec = vec3(0.0);

    bool bouncedHit = false;
    if (metal > 0.42 && rough < 0.48) {
        vec2 bHit = marchSanctumBounce(hitP + n * 0.022, reflDir);
        if (bHit.x > 0.0) {
            bouncedHit = true;
            vec3 bp = hitP + n * 0.022 + reflDir * bHit.x;
            vec3 bAlb, bEm;
            float bMet, bRgh, bEmMask;
            evalMaterialProps(bHit.y, bp, envVariant, bAlb, bMet, bRgh, bEm, bEmMask);
            // 反射击中发光线圈或兄弟金属环
            vec3 bCoreDir = normalize(-bp);
            float bLit = 0.22 + 0.78 * max(dot(normalize(bp), lKey), 0.0);
            envSpec = (bAlb * (0.28 * bLit * hushDim) + bEm * 0.75) * (0.65 + 0.35 * ao);
        }
    }
    if (!bouncedHit) {
        // 未击中其他环：按粗糙度自适应 LOD 采样 3072×1536 实拍银河全景作物理环境反射！
        vec2 rUv = stEquirectUv(reflDir);
        float rLod = clamp(1.8 + rough * 4.2, 1.2, 5.8);
        vec3 panoEnv = stSrgbToLinear(stSaturate3(stSanitize(textureLod(panoTex, rUv, rLod).rgb)));
        envSpec = (panoEnv * 1.45 + vec3(0.014, 0.028, 0.062)) * hushDim * ao;
    }

    vec3 iblDiff = diffAlbedo * (vec3(0.015, 0.028, 0.058) * hushDim * ao);
    vec3 totalCol = direct + iblDiff + envSpec * Fenv * (0.45 + 0.55 * metal) + emissive;

    // 仅自发光部件与极锐金属强反光热点进入 BrightEmit（让金属倒角在 Bloom 与星芒下闪耀冷光！）
    float specPeak = stLuma(direct + envSpec * Fenv);
    vec3 specHot = (direct + envSpec * Fenv) * smoothstep(1.35, 3.60, specPeak) * 0.42;
    outCol = max(stSanitize(totalCol), vec3(0.0));
    outBrightEmit = max(stSanitize(emissive * 0.82 + specHot), vec3(0.0));
    // 金属实心部位严格遮蔽穿隙体积光（a=0），仅发光槽/棱镜透光（a=emitMask）！
    outGodRayMask = emitMask;
}

// ─────────────────────────── 6. 24fps 阶梯高能电弧 + 深度遮挡七星准直激光 ───────────────────────────

float distToSegment3(vec3 ro, vec3 rd, vec3 a, vec3 b, out float outRayT, out float outSegU) {
    vec3 ba = b - a;
    vec3 oa = ro - a;
    float baba = dot(ba, ba);
    float rdrd = 1.0;
    float bard = dot(ba, rd);
    float baoa = dot(ba, oa);
    float rdoa = dot(rd, oa);
    float denom = max(baba * rdrd - bard * bard, 1.0e-5);
    float u = clamp((baoa * rdrd - bard * rdoa) / denom, 0.0, 1.0);
    float t = max(0.0, (bard * u - rdoa));
    // 二次投影修正
    vec3 pRay = ro + rd * t;
    u = clamp(dot(pRay - a, ba) / max(baba, 1.0e-5), 0.0, 1.0);
    vec3 pSeg = a + ba * u;
    t = max(0.0, dot(pSeg - ro, rd));
    outRayT = t;
    outSegU = u;
    return length((ro + rd * t) - pSeg);
}

void evalSanctumBeamsAndArcs(
    vec3 ro,
    vec3 rd,
    float solidT,
    float coreShadowR,
    int envVariant,
    out vec3 outFxCol,
    out vec3 outFxEmit
) {
    outFxCol = vec3(0.0);
    outFxEmit = vec3(0.0);

    vec3 cyanCol = (envVariant == 3) ? vec3(0.32, 0.94, 1.00) : vec3(0.10, 0.88, 1.00);
    vec3 starW   = vec3(0.98, 0.99, 1.00);
    vec3 goldArc = (envVariant == 2) ? vec3(1.00, 0.54, 0.16) : vec3(1.00, 0.82, 0.42);

    // 24fps 日式作画级离散电弧节拍（闪电瞬间跳帧脆裂，告别慢悠悠的正弦扭动！）
    float t24 = floor(gTimeSec * 24.0) / 24.0;

    // 1. 7 道七星蓝宝石棱镜 → 中央奇点聚焦准直激光（严格深度遮挡于 solidT！）
    if (gLaserPower > 0.01) {
        for (int i = 0; i < 7; i++) {
            float fi = float(i);
            float siteAct = smoothstep(fi * 0.095, fi * 0.095 + 0.14, gLockProg * 1.15);
            if (siteAct <= 0.01) continue;
            float ang = gPrismAngles[i] + gAnchorSpin;
            float yOff = 0.24 * sin(fi * 2.13 + gTimeSec * 0.72);
            vec3 pStart = gSanU * (cos(ang) * 3.88) + gSanN * yOff + gSanV * (sin(ang) * 3.88);
            vec3 toCenter = normalize(-pStart);
            vec3 pEnd = -toCenter * max(coreShadowR * 1.02, 0.08);

            float rayT, segU;
            float dLine = distToSegment3(ro, rd, pStart, pEnd, rayT, segU);
            if (rayT <= 0.12 || rayT >= solidT || dLine > 0.28) continue;

            // 沿束高速脉冲能量节拍 + 细锐核心 + 柔和电离气套
            float flow = 0.72 + 0.28 * sin(segU * 26.0 - gTimeSec * 22.0 + fi * 1.7);
            float coreW = mix(0.010, 0.018, gLaserPower) * (1.0 - 0.35 * segU);
            float core = exp(-(dLine * dLine) / max(coreW * coreW, 1.0e-6));
            float sheath = exp(-dLine / (coreW * 4.8)) * 0.32;
            float endFade = smoothstep(0.0, 0.05, segU) * (1.0 - smoothstep(0.95, 1.0, segU));
            float pwr = siteAct * gLaserPower * flow * endFade * (1.0 + 0.85 * gLockPulse + 0.75 * gImplosion);

            vec3 beamCol = mix(cyanCol, starW, stSaturate(core * 0.82 + 0.15)) * ((core * 2.65 + sheath * 0.95) * pwr);
            outFxCol += beamCol;
            outFxEmit += beamCol * 0.92;
        }
    }

    // 2. 6 枚内环聚焦爪 → 中央奇点 24fps 跳跃高能电弧（高燃撕裂空间感！）
    float arcGate = smoothstep(0.18, 0.65, gLaserPower + gLockPulse * 0.8 + gImplosion);
    if (arcGate > 0.01) {
        for (int k = 0; k < 6; k++) {
            float fk = float(k);
            float a = fk * (ST_TAU / 6.0);
            vec3 tipLocal = vec3(cos(a) * 1.18, 0.0, sin(a) * 1.18);
            vec3 tipW = gRingMat2 * tipLocal;
            vec3 dirIn = normalize(-tipW);
            vec3 endW = -dirIn * max(coreShadowR * 1.04, 0.06);

            float rayT, segU;
            float dRaw = distToSegment3(ro, rd, tipW, endW, rayT, segU);
            if (rayT <= 0.12 || rayT >= solidT || dRaw > 0.36) continue;
            // 24fps 离散锯齿折线位移（模拟真实高压击穿电弧！）
            float segNoise = sin(segU * 22.0 + t24 * 61.0 + fk * 9.7) * 0.055
                           + sin(segU * 49.0 - t24 * 113.0 + fk * 4.3) * 0.028;
            float arcD = abs(dRaw - abs(segNoise) * sin(segU * ST_PI));
            float flicker = step(0.24, stHash11(floor(gTimeSec * 24.0) * 3.17 + fk * 11.3));
            float bolt = exp(-(arcD * arcD) / 0.00018) * (0.45 + 0.55 * flicker);
            float aura = exp(-arcD / 0.042) * 0.22;
            vec3 aCol = mix(mix(cyanCol, goldArc, 0.22), starW, 0.65) * ((bolt * 3.1 + aura) * arcGate * (1.0 + 1.2 * gImplosion));
            outFxCol += aCol;
            outFxEmit += aCol * 0.95;
        }
    }
}
