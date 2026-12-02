// Stellaris Engine 世界空间零纹理遥测 SDF 图元库（Step 1.6 升格：彻底消除动态分支内 fwidth UB，改用解析像素脚印抗锯齿！）
// 全部图元支持传入由距离与掠射角解析推算的 pxFootprint（stAnalyticFootprint），在方块 90° 棱角、电路断头与远视距下 100% 零锯齿黑缝与驱动未定义行为。

// 六边形网格：返回 vec4(cellCenter.xy, 距边缘距离, 单元哈希)
vec4 stHexGrid(vec2 p) {
    const vec2 s = vec2(1.0, 1.7320508);
    vec4 hC = floor(vec4(p, p - vec2(0.5, 1.0)) / s.xyxy) + 0.5;
    vec4 h = vec4(p - hC.xy * s, p - (hC.zw + 0.5) * s);
    vec4 res = (dot(h.xy, h.xy) < dot(h.zw, h.zw)) ? vec4(h.xy, hC.xy) : vec4(h.zw, hC.zw + 0.5);
    vec2 a = abs(res.xy);
    float edgeDist = 0.5 - max(dot(a, s * 0.5), a.x);
    return vec4(res.zw, edgeDist, stHash12(res.zw));
}

// 解析线段距离场
float stSegDist(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-6), 0.0, 1.0);
    return length(pa - ba * h);
}

// 零 UB 解析像素脚印抗锯齿描边（推荐：由外部用 stAnalyticFootprint 算好传入，绝不触发动态分支导数异常）
float stAaStrokeFp(float dist, float halfWidth, float pxFootprint) {
    float aa = clamp(pxFootprint * 1.15, 0.002, max(halfWidth * 1.8, 0.025));
    return 1.0 - smoothstep(halfWidth - aa * 0.45, halfWidth + aa, dist);
}

// 兼容无参入口（仅允许在一致控制流中使用，内部仍给保守下限防异常）
float stAaStroke(float dist, float halfWidth) {
    return stAaStrokeFp(dist, halfWidth, max(halfWidth * 0.45, 0.006));
}

// 七段数码管单字 SDF（解析抗锯齿版）
float stSevenSegDigitFp(vec2 uv, int digit, float pxFootprint) {
    int mask = 0;
    if (digit == 0) mask = 63;
    else if (digit == 1) mask = 6;
    else if (digit == 2) mask = 91;
    else if (digit == 3) mask = 79;
    else if (digit == 4) mask = 102;
    else if (digit == 5) mask = 109;
    else if (digit == 6) mask = 125;
    else if (digit == 7) mask = 7;
    else if (digit == 8) mask = 127;
    else if (digit == 9) mask = 111;

    float d = 1.0e5;
    if ((mask & 1) != 0)  d = min(d, stSegDist(uv, vec2(-0.28,  0.56), vec2( 0.28,  0.56)));
    if ((mask & 2) != 0)  d = min(d, stSegDist(uv, vec2( 0.34,  0.50), vec2( 0.34,  0.06)));
    if ((mask & 4) != 0)  d = min(d, stSegDist(uv, vec2( 0.34, -0.06), vec2( 0.34, -0.50)));
    if ((mask & 8) != 0)  d = min(d, stSegDist(uv, vec2(-0.28, -0.56), vec2( 0.28, -0.56)));
    if ((mask & 16) != 0) d = min(d, stSegDist(uv, vec2(-0.34, -0.06), vec2(-0.34, -0.50)));
    if ((mask & 32) != 0) d = min(d, stSegDist(uv, vec2(-0.34,  0.50), vec2(-0.34,  0.06)));
    if ((mask & 64) != 0) d = min(d, stSegDist(uv, vec2(-0.26,  0.00), vec2( 0.26,  0.00)));
    return stAaStrokeFp(d, 0.058, pxFootprint);
}

float stSevenSegDigit(vec2 uv, int digit) {
    return stSevenSegDigitFp(uv, digit, 0.018);
}

// 单位字形：开尔文「K」（供 SE1 热寂温度读数 0.00 K 使用）
float stUnitKFp(vec2 uv, float pxFootprint) {
    float d = stSegDist(uv, vec2(-0.24, -0.54), vec2(-0.24, 0.54));
    d = min(d, stSegDist(uv, vec2(-0.22, 0.02), vec2(0.28, 0.54)));
    d = min(d, stSegDist(uv, vec2(-0.08, 0.14), vec2(0.30, -0.54)));
    return stAaStrokeFp(d, 0.054, pxFootprint);
}

float stUnitK(vec2 uv) {
    return stUnitKFp(uv, 0.018);
}

// 单位字形：光年「ly」（供 SA 七星锚点测距遥测使用）
float stUnitLyFp(vec2 uv, float pxFootprint) {
    float dl = stSegDist(uv - vec2(-0.32, 0.0), vec2(0.0, -0.52), vec2(0.0, 0.52));
    vec2 py = uv - vec2(0.24, 0.0);
    float dy = min(
        stSegDist(py, vec2(-0.22, 0.20), vec2(0.0, -0.18)),
        stSegDist(py, vec2(0.22, 0.20), vec2(-0.16, -0.56))
    );
    return stAaStrokeFp(min(dl, dy), 0.052, pxFootprint);
}

float stUnitLy(vec2 uv) {
    return stUnitLyFp(uv, 0.018);
}

// 4 位含两位小数数码管读数（例如 00.00 ~ 99.99，零 UB 解析抗锯齿）
float stReadoutXX_XX_Fp(vec2 p, float value, float pxFootprint) {
    float v = clamp(value, 0.0, 99.99);
    int scaled = int(floor(v * 100.0 + 0.5));
    int d0 = (scaled / 1000) % 10;
    int d1 = (scaled / 100) % 10;
    int d2 = (scaled / 10) % 10;
    int d3 = scaled % 10;

    float outVal = 0.0;
    outVal = max(outVal, stSevenSegDigitFp(p - vec2(-1.65, 0.0), d0, pxFootprint));
    outVal = max(outVal, stSevenSegDigitFp(p - vec2(-0.62, 0.0), d1, pxFootprint));
    outVal = max(outVal, stAaStrokeFp(length(p - vec2(0.0, -0.52)), 0.072, pxFootprint));
    outVal = max(outVal, stSevenSegDigitFp(p - vec2( 0.62, 0.0), d2, pxFootprint));
    outVal = max(outVal, stSevenSegDigitFp(p - vec2( 1.65, 0.0), d3, pxFootprint));
    return outVal;
}

float stReadoutXX_XX(vec2 p, float value) {
    return stReadoutXX_XX_Fp(p, value, 0.018);
}

// 带虚线与刻度的同心测距环（解析径向 + 角向抗锯齿，零 fwidth 分支 UB）
float stDashedRingFp(vec2 p, float radius, float halfWidth, float segCount, float rotAngle, float pxFootprint) {
    float r = length(p);
    float ring = stAaStrokeFp(abs(r - radius), halfWidth, pxFootprint);
    if (segCount <= 0.5 || ring <= 0.001) {
        return ring;
    }
    float ang = stSafeAtan(p.y, p.x) + rotAngle;
    float phase = fract(ang * segCount / ST_TAU);
    // 按周长精确推导角相位像素宽度：arcPerSeg = 2πr / segCount
    float arcPerSeg = max((ST_TAU * max(r, 0.2)) / segCount, 1.0e-3);
    float angAa = clamp(pxFootprint / arcPerSeg * 1.15, 0.015, 0.16);
    float dash = smoothstep(0.14 - angAa, 0.14 + angAa, phase)
               * (1.0 - smoothstep(0.86 - angAa, 0.86 + angAa, phase));
    return ring * dash;
}

float stDashedRing(vec2 p, float radius, float halfWidth, float segCount, float rotAngle) {
    return stDashedRingFp(p, radius, halfWidth, segCount, rotAngle, 0.02);
}

// 四角瞄准括弧 SDF
float stCornerBracketsFp(vec2 p, vec2 halfExt, float cornerLen, float thick, float pxFootprint) {
    vec2 q = abs(p);
    float dH = stSegDist(q, vec2(halfExt.x - cornerLen, halfExt.y), halfExt);
    float dV = stSegDist(q, vec2(halfExt.x, halfExt.y - cornerLen), halfExt);
    return stAaStrokeFp(min(dH, dV), thick, pxFootprint);
}

float stCornerBrackets(vec2 p, vec2 halfExt, float cornerLen, float thick) {
    return stCornerBracketsFp(p, halfExt, cornerLen, thick, 0.015);
}

// 跨格无缝连通的轨道科技电路迹线（解析像素脚印抗锯齿，彻底杜绝 deg==0 提前返回引发的 2x2 Quad 导数伪影）
float stCircuitTracesFp(vec2 p, float time, float pxFootprint) {
    vec2 cell = floor(p);
    vec2 f = fract(p) - 0.5;

    bool portL = stHash13(vec3(cell.x,       cell.y,       0.0)) > 0.44;
    bool portR = stHash13(vec3(cell.x + 1.0, cell.y,       0.0)) > 0.44;
    bool portB = stHash13(vec3(cell.x,       cell.y,       1.0)) > 0.44;
    bool portT = stHash13(vec3(cell.x,       cell.y + 1.0, 1.0)) > 0.44;

    int deg = (portL ? 1 : 0) + (portR ? 1 : 0) + (portB ? 1 : 0) + (portT ? 1 : 0);
    if (deg == 0) {
        return 0.0;
    }

    float trace = 1.0e5;
    if (deg == 2 && portL && portT) {
        trace = min(trace, stSegDist(f, vec2(-0.5, 0.0), vec2(-0.18, 0.0)));
        trace = min(trace, stSegDist(f, vec2(-0.18, 0.0), vec2(0.0, 0.18)));
        trace = min(trace, stSegDist(f, vec2(0.0, 0.18), vec2(0.0, 0.5)));
    } else if (deg == 2 && portT && portR) {
        trace = min(trace, stSegDist(f, vec2(0.0, 0.5), vec2(0.0, 0.18)));
        trace = min(trace, stSegDist(f, vec2(0.0, 0.18), vec2(0.18, 0.0)));
        trace = min(trace, stSegDist(f, vec2(0.18, 0.0), vec2(0.5, 0.0)));
    } else if (deg == 2 && portR && portB) {
        trace = min(trace, stSegDist(f, vec2(0.5, 0.0), vec2(0.18, 0.0)));
        trace = min(trace, stSegDist(f, vec2(0.18, 0.0), vec2(0.0, -0.18)));
        trace = min(trace, stSegDist(f, vec2(0.0, -0.18), vec2(0.0, -0.5)));
    } else if (deg == 2 && portB && portL) {
        trace = min(trace, stSegDist(f, vec2(0.0, -0.5), vec2(0.0, -0.18)));
        trace = min(trace, stSegDist(f, vec2(0.0, -0.18), vec2(-0.18, 0.0)));
        trace = min(trace, stSegDist(f, vec2(-0.18, 0.0), vec2(-0.5, 0.0)));
    } else {
        if (portL) trace = min(trace, stSegDist(f, vec2(-0.5, 0.0), vec2(0.0, 0.0)));
        if (portR) trace = min(trace, stSegDist(f, vec2( 0.5, 0.0), vec2(0.0, 0.0)));
        if (portB) trace = min(trace, stSegDist(f, vec2( 0.0,-0.5), vec2(0.0, 0.0)));
        if (portT) trace = min(trace, stSegDist(f, vec2( 0.0, 0.5), vec2(0.0, 0.0)));
    }

    float line = stAaStrokeFp(trace, 0.028, pxFootprint);
    float via = (deg == 1 || deg >= 3) ? stAaStrokeFp(abs(length(f) - 0.088), 0.024, pxFootprint) : 0.0;
    float h = stHash12(cell);
    float pulse = 0.44 + 0.56 * sin((cell.x * 1.1 + cell.y * 1.5) - time * 5.2 + h * ST_TAU);
    return max(line * pulse, via * 1.30);
}

float stCircuitTraces(vec2 p, float time) {
    return stCircuitTracesFp(p, time, 0.015);
}

// 韦伯/光学镜头星芒基元（核心 + 十字芒 + 45° 斜芒 + 柔晕）
float stGlint(vec2 d, float radius) {
    vec2 p = d / max(radius, 1.0e-4);
    float r = length(p);
    float core = exp(-r * r * 18.0);
    float halo = exp(-r * 3.2) * 0.45;
    float crossMain = exp(-abs(p.y) * 26.0 - abs(p.x) * 2.4) + exp(-abs(p.x) * 26.0 - abs(p.y) * 2.4);
    vec2 diag = stRot2(0.78539816) * p;
    float crossDiag = (exp(-abs(diag.y) * 32.0 - abs(diag.x) * 4.2) + exp(-abs(diag.x) * 32.0 - abs(diag.y) * 4.2)) * 0.48;
    return core * 1.4 + halo + crossMain * 0.85 + crossDiag;
}

// ─────────────────────────── Step 4.1：SE 1 科学计数法开尔文温度读数与精密六边形观测仪原语（全零 UB 解析脚印） ───────────────────────────

// 紧凑乘号「×」（用于科学计数法 X.XX×10^n K）
float stUnitMulSignFp(vec2 uv, float pxFootprint) {
    float d1 = stSegDist(uv, vec2(-0.22, -0.22), vec2(0.22, 0.22));
    float d2 = stSegDist(uv, vec2(-0.22,  0.22), vec2(0.22, -0.22));
    return stAaStrokeFp(min(d1, d2), 0.052, pxFootprint);
}

// 科学计数法与精密低温开尔文温度读数（全解析零 UB，支持 1.00×10^7 K → 10^3 K → 12.64 K → 0.00 K 平滑对数滚字）
// 输入坐标系 p：数字中心位于 (0, 0)，高度约 [-0.62, +0.62]，水平总跨度约 [-3.4, +3.4]
float stKelvinSciReadoutFp(vec2 p, float log10Kelvin, float isZeroLocked, float pxFootprint) {
    float outVal = 0.0;
    // 1. 临界热寂归零锁存：居中锐利绘制「0.00 K」
    if (isZeroLocked > 0.5 || log10Kelvin <= -2.0) {
        outVal = max(outVal, stSevenSegDigitFp(p - vec2(-1.82, 0.0), 0, pxFootprint));
        outVal = max(outVal, stAaStrokeFp(length(p - vec2(-1.18, -0.52)), 0.072, pxFootprint));
        outVal = max(outVal, stSevenSegDigitFp(p - vec2(-0.56, 0.0), 0, pxFootprint));
        outVal = max(outVal, stSevenSegDigitFp(p - vec2( 0.46, 0.0), 0, pxFootprint));
        outVal = max(outVal, stUnitKFp(p - vec2(1.56, 0.0), pxFootprint));
        return outVal;
    }

    // 2. 低温逼近段（< 100 K）：精密显示「XX.XX K」（如 27.42 K、03.85 K）
    if (log10Kelvin < 2.0) {
        float kelvin = clamp(pow(10.0, log10Kelvin), 0.01, 99.99);
        int scaled = int(floor(kelvin * 100.0 + 0.5));
        int d0 = (scaled / 1000) % 10;
        int d1 = (scaled / 100) % 10;
        int d2 = (scaled / 10) % 10;
        int d3 = scaled % 10;

        vec2 q = p + vec2(0.45, 0.0);
        if (d0 > 0) {
            outVal = max(outVal, stSevenSegDigitFp(q - vec2(-1.68, 0.0), d0, pxFootprint));
        }
        outVal = max(outVal, stSevenSegDigitFp(q - vec2(-0.68, 0.0), d1, pxFootprint));
        outVal = max(outVal, stAaStrokeFp(length(q - vec2(-0.08, -0.52)), 0.070, pxFootprint));
        outVal = max(outVal, stSevenSegDigitFp(q - vec2( 0.52, 0.0), d2, pxFootprint));
        outVal = max(outVal, stSevenSegDigitFp(q - vec2( 1.50, 0.0), d3, pxFootprint));
        outVal = max(outVal, stUnitKFp(q - vec2(2.58, 0.0), pxFootprint));
        return outVal;
    }

    // 3. 高温天体段（10^2 ~ 10^8 K）：标准科学计数法「X.XX×10^n K」
    float clampedLog = clamp(log10Kelvin, 2.0, 8.99);
    int expInt = int(floor(clampedLog));
    float mantissa = pow(10.0, clampedLog - float(expInt));
    int mScaled = int(floor(mantissa * 100.0 + 0.5));
    if (mScaled >= 1000) {
        mScaled = 100;
        expInt = min(9, expInt + 1);
    }
    int m0 = (mScaled / 100) % 10;
    int m1 = (mScaled / 10) % 10;
    int m2 = mScaled % 10;

    // 左侧尾数 X.XX
    outVal = max(outVal, stSevenSegDigitFp(p - vec2(-2.98, 0.0), m0, pxFootprint));
    outVal = max(outVal, stAaStrokeFp(length(p - vec2(-2.42, -0.52)), 0.068, pxFootprint));
    outVal = max(outVal, stSevenSegDigitFp(p - vec2(-1.86, 0.0), m1, pxFootprint));
    outVal = max(outVal, stSevenSegDigitFp(p - vec2(-0.92, 0.0), m2, pxFootprint));
    // 中间 ×10
    outVal = max(outVal, stUnitMulSignFp(p - vec2(-0.14, -0.04), pxFootprint));
    outVal = max(outVal, stSevenSegDigitFp((p - vec2(0.56, -0.02)) * 1.06, 1, pxFootprint * 1.06));
    outVal = max(outVal, stSevenSegDigitFp((p - vec2(1.34, -0.02)) * 1.06, 0, pxFootprint * 1.06));
    // 上标指数 n（0.58× 紧凑抬升）
    vec2 expUv = (p - vec2(2.04, 0.44)) / 0.56;
    outVal = max(outVal, stSevenSegDigitFp(expUv, expInt, pxFootprint / 0.56));
    // 右侧单位 K
    outVal = max(outVal, stUnitKFp(p - vec2(2.86, 0.0), pxFootprint));
    return outVal;
}

// 45° 斜切六边形全息瞄准括弧 + 外侧游标微触角（左右对称，用于 SE 1 观测仪外框）
float stHexBracketFp(vec2 p, vec2 halfExt, float chamfer, float thick, float pxFootprint) {
    vec2 q = abs(p);
    float c = min(chamfer, min(halfExt.x, halfExt.y) * 0.65);
    float d = 1.0e5;
    // 右/左立边 + 上下 45° 斜切角 + 顶底短回钩
    d = min(d, stSegDist(q, vec2(halfExt.x, 0.0), vec2(halfExt.x, halfExt.y - c)));
    d = min(d, stSegDist(q, vec2(halfExt.x, halfExt.y - c), vec2(halfExt.x - c, halfExt.y)));
    d = min(d, stSegDist(q, vec2(halfExt.x - c, halfExt.y), vec2(halfExt.x - c - halfExt.x * 0.24, halfExt.y)));
    // 外侧中线精密游标微翼
    d = min(d, stSegDist(q, vec2(halfExt.x + 0.02, 0.0), vec2(halfExt.x + 0.09, 0.0)));
    d = min(d, stSegDist(q, vec2(halfExt.x + 0.04, halfExt.y * 0.34), vec2(halfExt.x + 0.08, halfExt.y * 0.34)));
    return stAaStrokeFp(d, thick, pxFootprint);
}

// 斜切六边形面板有符号距离（内部 < 0，用于暗核背板精准裁剪）
float stChamferBoxSdf(vec2 p, vec2 halfExt, float chamfer) {
    vec2 q = abs(p) - halfExt;
    float boxD = max(q.x, q.y);
    float chamD = (abs(p.x) + abs(p.y)) - (halfExt.x + halfExt.y - chamfer);
    return max(boxD, chamD * 0.70710678);
}

// 72 细刻度 + 12 宫主刻度 + 连续熵值填充弧 + 扫掠读头天体游标环（返回 vec4: x=细刻度, y=主刻度, z=填充弧, w=读头尖峰）
vec4 stEntropyArcGaugeFp(vec2 p, float radius, float bandHalfW, float fillRatio, float spinAngle, float pxFootprint) {
    float r = length(p);
    float a = stSafeAtan(p.y, p.x);
    float aSpin = a + spinAngle;

    // 72 精密游标细刻度
    float seg72 = fract(aSpin * (72.0 / ST_TAU)) - 0.5;
    float arcPer72 = max((ST_TAU * max(r, 0.12)) / 72.0, 1.0e-3);
    float tick72Ang = 1.0 - smoothstep(0.08, 0.08 + clamp(pxFootprint / arcPer72 * 1.4, 0.02, 0.24), abs(seg72));
    float tick72Rad = stAaStrokeFp(abs(r - radius), bandHalfW * 0.55, pxFootprint);
    float microTicks = tick72Ang * tick72Rad;

    // 12 宫天文星金主刻度（略微加长向外凸出）
    float seg12 = fract(aSpin * (12.0 / ST_TAU)) - 0.5;
    float arcPer12 = max((ST_TAU * max(r, 0.12)) / 12.0, 1.0e-3);
    float tick12Ang = 1.0 - smoothstep(0.032, 0.032 + clamp(pxFootprint / arcPer12 * 1.4, 0.012, 0.14), abs(seg12));
    float tick12Rad = stAaStrokeFp(abs(r - (radius + bandHalfW * 0.22)), bandHalfW * 1.08, pxFootprint);
    float majorTicks = tick12Ang * tick12Rad;

    // 连续熵值进度弧（从正上方 12 点方向顺时针填满）
    float cwFrac = fract((ST_PI * 0.5 - aSpin) / ST_TAU);
    float fillMask = 1.0 - smoothstep(fillRatio - 0.012, fillRatio + 0.008, cwFrac);
    float arcRing = stAaStrokeFp(abs(r - (radius - bandHalfW * 0.62)), bandHalfW * 0.34, pxFootprint);
    float fillArc = arcRing * fillMask * step(0.005, fillRatio);

    // 扫掠读头针尖高光（停留在进度弧最前沿 + 对侧平衡点）
    float headDelta = abs(fract(cwFrac - fillRatio + 0.5) - 0.5);
    float headSpot = exp(-headDelta * headDelta * 1200.0) * stAaStrokeFp(abs(r - radius), bandHalfW * 1.45, pxFootprint);
    float oppDelta = abs(fract(cwFrac - fillRatio) - 0.5);
    float oppSpot = exp(-oppDelta * oppDelta * 1800.0) * stAaStrokeFp(abs(r - radius), bandHalfW * 0.95, pxFootprint) * 0.45;

    return vec4(microTicks, majorTicks, fillArc, headSpot + oppSpot);
}

// ─────────────────────────── Step 4.3：SE 2 宇宙弦切波节精密编号原语（零 UB 解析脚印） ───────────────────────────

// 星穹几何字母「S」（带微斜角，区别于七段数字 5，高度与 stSevenSegDigitFp 统一为 [-0.56, +0.56]）
float stUnitSFp(vec2 uv, float pxFootprint) {
    float d = 1.0e5;
    d = min(d, stSegDist(uv, vec2( 0.28,  0.48), vec2(-0.14,  0.56)));
    d = min(d, stSegDist(uv, vec2(-0.14,  0.56), vec2(-0.32,  0.34)));
    d = min(d, stSegDist(uv, vec2(-0.32,  0.34), vec2(-0.24,  0.10)));
    d = min(d, stSegDist(uv, vec2(-0.24,  0.10), vec2( 0.24, -0.10)));
    d = min(d, stSegDist(uv, vec2( 0.24, -0.10), vec2( 0.32, -0.34)));
    d = min(d, stSegDist(uv, vec2( 0.32, -0.34), vec2( 0.14, -0.56)));
    d = min(d, stSegDist(uv, vec2( 0.14, -0.56), vec2(-0.28, -0.48)));
    return stAaStrokeFp(d, 0.056, pxFootprint);
}

// 宇宙弦波节精密编号读数「S-01」~「S-32」与下方毫米级张力微条
// 返回 vec2(x = 编号字形遮罩, y = 张力进度条遮罩)；坐标系 p：水平约 [-2.15, +2.15]，字形位于 y ≈ +0.16，微条位于 y ≈ -0.78
vec2 stStringTagReadoutFp(vec2 p, int tagIndex, float tension01, float pxFootprint) {
    int clamped = clamp(tagIndex, 1, 32);
    int d0 = (clamped / 10) % 10;
    int d1 = clamped % 10;

    vec2 tp = p - vec2(0.0, 0.16);
    float glyph = 0.0;
    glyph = max(glyph, stUnitSFp(tp - vec2(-1.44, 0.0), pxFootprint));
    // 紧凑星穹连接横杠「-」
    glyph = max(glyph, stAaStrokeFp(stSegDist(tp, vec2(-0.88, 0.0), vec2(-0.42, 0.0)), 0.052, pxFootprint));
    glyph = max(glyph, stSevenSegDigitFp(tp - vec2( 0.22, 0.0), d0, pxFootprint));
    glyph = max(glyph, stSevenSegDigitFp(tp - vec2( 1.24, 0.0), d1, pxFootprint));

    // 下方精密张力进度微条（轨道底框 + 实时充能填充）
    float barLen = 3.24;
    float barX0 = -1.62;
    float barX1 = barX0 + barLen * clamp(tension01, 0.0, 1.0);
    float barFill = stAaStrokeFp(stSegDist(p, vec2(barX0, -0.76), vec2(max(barX0 + 0.02, barX1), -0.76)), 0.072, pxFootprint);
    float barTrack = stAaStrokeFp(stSegDist(p, vec2(barX0, -0.76), vec2(barX0 + barLen, -0.76)), 0.032, pxFootprint) * 0.28;
    return vec2(glyph, max(barFill, barTrack));
}

// ─────────────────────────── Step 6.1：零几何体屏幕空间近平面裁剪 12 棱解析框线（stBoxFrameGlow） ───────────────────────────

// 单条 3D 棱的齐次近平面精确裁剪 + 透视校正 1/w 深度软遮挡 + 三层指数光晕与沿棱巡航脉冲
// 返回 vec3(x = 锐利核心线, y = 中外柔光晕, z = 沿棱脉冲与角端 L 支架高亮)
vec3 stEvalClippedBoxEdge(
    vec3 pA,
    vec3 pB,
    vec4 cA,
    vec4 cB,
    vec2 fragPx,
    vec2 outSize,
    float sceneT,
    float time,
    float pxScale,
    float edgeSeed
) {
    const float nearW = 0.05;
    if (cA.w <= nearW && cB.w <= nearW) {
        return vec3(0.0);
    }
    float uStart = 0.0;
    float uEnd = 1.0;
    if (cA.w <= nearW) {
        float t = clamp((nearW - cA.w) / max(cB.w - cA.w, 1.0e-5), 0.0, 1.0);
        cA = mix(cA, cB, t);
        pA = mix(pA, pB, t);
        uStart = t;
    } else if (cB.w <= nearW) {
        float t = clamp((nearW - cB.w) / max(cA.w - cB.w, 1.0e-5), 0.0, 1.0);
        cB = mix(cB, cA, t);
        pB = mix(pB, pA, t);
        uEnd = 1.0 - t;
    }

    vec2 sA = (cA.xy / max(cA.w, nearW) * 0.5 + 0.5) * outSize;
    vec2 sB = (cB.xy / max(cB.w, nearW) * 0.5 + 0.5) * outSize;

    // 紧致屏幕像素包围盒快筛：95%+ 无关像素 0 耗时早退
    float margin = 16.0 * max(pxScale, 0.65);
    vec2 bMin = min(sA, sB) - vec2(margin);
    vec2 bMax = max(sA, sB) + vec2(margin);
    if (fragPx.x < bMin.x || fragPx.x > bMax.x || fragPx.y < bMin.y || fragPx.y > bMax.y) {
        return vec3(0.0);
    }

    vec2 ab = sB - sA;
    float abLenSq = dot(ab, ab);
    if (abLenSq < 1.0e-4) {
        return vec3(0.0);
    }
    float segU = clamp(dot(fragPx - sA, ab) / abLenSq, 0.0, 1.0);
    float dPx = length(fragPx - (sA + ab * segU)) / max(pxScale, 0.65);
    if (dPx > 16.0) {
        return vec3(0.0);
    }

    // 透视校正 1/w 深度插值：精确判定棱段位于真实地形前/后，被山体建筑遮挡时平滑退为 18% 透视虚影
    float invWa = 1.0 / max(cA.w, nearW);
    float invWb = 1.0 / max(cB.w, nearW);
    float edgeT = mix(length(pA) * invWa, length(pB) * invWb, segU) / max(mix(invWa, invWb, segU), 1.0e-5);
    float occ = (edgeT <= sceneT + 0.35)
        ? 1.0
        : mix(0.18, 1.0, exp(-(edgeT - sceneT - 0.35) * 0.58));

    // 真实 3D 棱长归一化坐标（即使被近平面截断依然严密锁定在原 3D 棱上不滑动）
    float edgeU = mix(uStart, uEnd, segU);
    float cornerEnd = 1.0 - smoothstep(0.05, 0.16, min(edgeU, 1.0 - edgeU));
    // 中段极克制虚实节奏 + 棱端 L 支架重点高亮，塑造精密天文测距笼体
    float midDash = 0.66 + 0.34 * smoothstep(-0.15, 0.25, sin(edgeU * 44.0 + edgeSeed * ST_TAU));
    float structW = mix(midDash, 1.38, cornerEnd);

    // 三层指数光晕剖面（针芯 + 切伦科夫中晕 + 电紫外辉）
    float core = exp(-(dPx * dPx) / 0.85) * structW;
    float glow = (exp(-dPx / 2.65) * 0.44 + exp(-dPx / 8.2) * 0.14) * (0.72 + 0.28 * cornerEnd);

    // 沿棱双向高速巡航的毫米级能量脉冲光点
    float pAFrac = abs(fract(edgeU - time * 0.24 + edgeSeed) - 0.5);
    float pBFrac = abs(fract(edgeU + time * 0.17 + edgeSeed * 1.73) - 0.5);
    float pulse = (exp(-pAFrac * pAFrac * 520.0) + exp(-pBFrac * pBFrac * 680.0) * 0.65) * exp(-dPx / 2.2);

    return vec3(core, glow, pulse + cornerEnd * core * 0.55) * occ;
}

// 零几何体屏幕空间近平面裁剪 12 棱解析领域框线（完整支持任意旋转 3D 盒子与 8 顶点精密十字角标）
// 返回 vec3(x = 锐利核心线, y = 柔光晕, z = 顶点十字角标 + 沿棱脉冲)
vec3 stBoxFrameGlow(
    vec3 centerRel,
    vec3 axisX,
    vec3 axisY,
    vec3 axisZ,
    vec3 halfExt,
    mat4 viewProj,
    vec2 uv,
    vec2 outSize,
    float sceneT,
    float time,
    float pxScale
) {
    vec2 fragPx = uv * outSize;
    vec3 vx = axisX * halfExt.x;
    vec3 vy = axisY * halfExt.y;
    vec3 vz = axisZ * halfExt.z;

    // 8 顶点相对相机坐标与裁剪空间齐次坐标
    vec3 p0 = centerRel - vx - vy - vz;
    vec3 p1 = centerRel + vx - vy - vz;
    vec3 p2 = centerRel + vx - vy + vz;
    vec3 p3 = centerRel - vx - vy + vz;
    vec3 p4 = centerRel - vx + vy - vz;
    vec3 p5 = centerRel + vx + vy - vz;
    vec3 p6 = centerRel + vx + vy + vz;
    vec3 p7 = centerRel - vx + vy + vz;

    vec4 c0 = viewProj * vec4(p0, 1.0);
    vec4 c1 = viewProj * vec4(p1, 1.0);
    vec4 c2 = viewProj * vec4(p2, 1.0);
    vec4 c3 = viewProj * vec4(p3, 1.0);
    vec4 c4 = viewProj * vec4(p4, 1.0);
    vec4 c5 = viewProj * vec4(p5, 1.0);
    vec4 c6 = viewProj * vec4(p6, 1.0);
    vec4 c7 = viewProj * vec4(p7, 1.0);

    vec3 acc = vec3(0.0);
    // 底面 4 棱
    acc += stEvalClippedBoxEdge(p0, p1, c0, c1, fragPx, outSize, sceneT, time, pxScale, 0.07);
    acc += stEvalClippedBoxEdge(p1, p2, c1, c2, fragPx, outSize, sceneT, time, pxScale, 0.19);
    acc += stEvalClippedBoxEdge(p2, p3, c2, c3, fragPx, outSize, sceneT, time, pxScale, 0.31);
    acc += stEvalClippedBoxEdge(p3, p0, c3, c0, fragPx, outSize, sceneT, time, pxScale, 0.43);
    // 顶面 4 棱
    acc += stEvalClippedBoxEdge(p4, p5, c4, c5, fragPx, outSize, sceneT, time, pxScale, 0.55);
    acc += stEvalClippedBoxEdge(p5, p6, c5, c6, fragPx, outSize, sceneT, time, pxScale, 0.67);
    acc += stEvalClippedBoxEdge(p6, p7, c6, c7, fragPx, outSize, sceneT, time, pxScale, 0.79);
    acc += stEvalClippedBoxEdge(p7, p4, c7, c4, fragPx, outSize, sceneT, time, pxScale, 0.91);
    // 竖直 4 棱
    acc += stEvalClippedBoxEdge(p0, p4, c0, c4, fragPx, outSize, sceneT, time, pxScale, 0.13);
    acc += stEvalClippedBoxEdge(p1, p5, c1, c5, fragPx, outSize, sceneT, time, pxScale, 0.37);
    acc += stEvalClippedBoxEdge(p2, p6, c2, c6, fragPx, outSize, sceneT, time, pxScale, 0.61);
    acc += stEvalClippedBoxEdge(p3, p7, c3, c7, fragPx, outSize, sceneT, time, pxScale, 0.85);

    // 8 角点 3D 精密十字星标（仅近平面前方顶点参与，自动深度软遮挡）
    vec3 cornerP[8];
    cornerP[0] = p0; cornerP[1] = p1; cornerP[2] = p2; cornerP[3] = p3;
    cornerP[4] = p4; cornerP[5] = p5; cornerP[6] = p6; cornerP[7] = p7;
    vec4 cornerC[8];
    cornerC[0] = c0; cornerC[1] = c1; cornerC[2] = c2; cornerC[3] = c3;
    cornerC[4] = c4; cornerC[5] = c5; cornerC[6] = c6; cornerC[7] = c7;

    float vStar = 0.0;
    for (int i = 0; i < 8; i++) {
        if (cornerC[i].w <= 0.12) {
            continue;
        }
        vec2 sc = (cornerC[i].xy / cornerC[i].w * 0.5 + 0.5) * outSize;
        vec2 dp = (fragPx - sc) / max(pxScale, 0.65);
        if (abs(dp.x) > 10.0 || abs(dp.y) > 10.0) {
            continue;
        }
        float vDist = length(cornerP[i]);
        float vOcc = (vDist <= sceneT + 0.45) ? 1.0 : 0.22;
        float crossH = exp(-abs(dp.y) * 1.45 - abs(dp.x) * 0.26);
        float crossV = exp(-abs(dp.x) * 1.45 - abs(dp.y) * 0.26);
        float dotCore = exp(-dot(dp, dp) * 0.32);
        vStar += (dotCore * 1.15 + (crossH + crossV) * 0.55) * vOcc;
    }

    acc.z += vStar;
    return acc;
}
