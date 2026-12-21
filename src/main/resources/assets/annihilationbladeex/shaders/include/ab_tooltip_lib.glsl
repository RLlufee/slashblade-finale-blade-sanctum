// =================================================================================================
// 湮灭之刃交互式黑洞碎镜 Tooltip 档案终端公用数学与程序化图形库（OpenGL 3.2 Core / #version 150 · 零嵌套 import）
//   - 统一封装：超椭圆 Squircle SDF、八角破碎棱镜 SDF、三次多项式 smin、解析线段距离、
//     程序化双六芒星因果印与归墟日蚀刻度场、空间微裂痕游走场、12 槽液态水波场与蓝图降维扫描波。
// =================================================================================================

mat2 abRot2(float a) {
    float c = cos(a);
    float s = sin(a);
    return mat2(c, -s, s, c);
}

float abHash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float abHash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

float abSdSeg(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-5), 0.0, 1.0);
    return length(pa - ba * h);
}

// 超椭圆圆角矩形 SDF（C2 连续零曲率跳变）
float abSdSquircle(vec2 p, vec2 halfSz, float radius, float n) {
    float r = min(radius, min(halfSz.x, halfSz.y));
    vec2 inner = max(halfSz - vec2(r), vec2(0.0));
    vec2 q = abs(p) - inner;
    vec2 qp = max(q, vec2(0.0));
    float lp = stSafePow(stSafePow(qp.x, n) + stSafePow(qp.y, n), 1.0 / n);
    return lp + min(max(q.x, q.y), 0.0) - r;
}

// 柔角正八边形空间棱镜 SDF（兼具锐利几何晶面与玻璃液颈顺滑过渡）
float abSdOctPrism(vec2 p, float r, float roundPx) {
    const vec3 k = vec3(-0.9238795325, 0.3826834323, 0.4142135623);
    vec2 q = abs(p);
    q -= 2.0 * min(dot(vec2(k.x, k.y), q), 0.0) * vec2(k.x, k.y);
    q -= 2.0 * min(dot(vec2(-k.x, k.y), q), 0.0) * vec2(-k.x, k.y);
    q -= vec2(clamp(q.x, -k.z * r, k.z * r), r);
    return length(q) * sign(q.y) - roundPx;
}

// 三次多项式平滑并集，返回 vec2(平滑距离, 融合权重 h)
vec2 abSminCubic(float a, float b, float k) {
    if (k <= 1.0e-4) {
        return vec2(min(a, b), b < a ? 1.0 : 0.0);
    }
    float h = max(k - abs(a - b), 0.0) / k;
    float m = h * h * h * 0.5;
    float s = m * k * (1.0 / 3.0);
    return (a < b) ? vec2(a - s, m) : vec2(b - s, 1.0 - m);
}

// 等边三角形边界距离（用于构造双六芒星因果印）
float abSdEquiTriEdge(vec2 p, float r) {
    const float k = 1.7320508;
    vec2 q = p;
    q.x = abs(q.x) - r;
    q.y = q.y + r / k;
    if (q.x + k * q.y > 0.0) {
        q = vec2(q.x - k * q.y, -k * q.x - q.y) * 0.5;
    }
    q.x -= clamp(q.x, -2.0 * r, 0.0);
    float d = -length(q) * sign(q.y);
    return abs(d);
}

// 逆向双六芒星因果阵与归墟日蚀刻度场：返回 vec3(外圈/主星线, 内副星/刻度线, 柔光晕)
vec3 abEvalCausalSeal(vec2 p, float radius, float rotRad, float lineW) {
    float r = length(p);
    float ang = stSafeAtan(p.y, p.x);

    // 外主环与双细刻圈
    float ringOuter = exp(-abs(r - radius) / max(lineW * 0.72, 0.55));
    float ringMid   = exp(-abs(r - radius * 0.84) / max(lineW * 0.55, 0.45));
    float ringInner = exp(-abs(r - radius * 0.56) / max(lineW * 0.52, 0.45));

    // 72 精密刻度（仅落在 0.84..1.00 环带）
    float tickBand = smoothstep(radius * 0.82, radius * 0.86, r) * (1.0 - smoothstep(radius * 0.98, radius * 1.02, r));
    float aTick = ang - rotRad * 0.35;
    float tickFine = smoothstep(0.92, 0.995, cos(aTick * 72.0));
    float tickMajor = smoothstep(0.96, 0.998, cos(aTick * 12.0));
    float ticks = tickBand * (tickFine * 0.34 + tickMajor * 0.66);

    // 主六芒星（顺旋）
    vec2 pMain = abRot2(rotRad) * p;
    float triA = abSdEquiTriEdge(pMain, radius * 0.78);
    float triB = abSdEquiTriEdge(vec2(pMain.x, -pMain.y), radius * 0.78);
    float hexMain = exp(-min(triA, triB) / max(lineW * 0.78, 0.55));

    // 内逆向六芒星（反旋）
    vec2 pSub = abRot2(-rotRad * 1.38 + 0.5236) * p;
    float triC = abSdEquiTriEdge(pSub, radius * 0.50);
    float triD = abSdEquiTriEdge(vec2(pSub.x, -pSub.y), radius * 0.50);
    float hexSub = exp(-min(triC, triD) / max(lineW * 0.60, 0.45));

    // 归墟中心日蚀微环 + 十字测绘准线
    float coreRing = exp(-abs(r - radius * 0.19) / max(lineW * 0.65, 0.45));
    float axisLine = (exp(-abs(pMain.x) / max(lineW * 0.45, 0.4)) + exp(-abs(pMain.y) / max(lineW * 0.45, 0.4)))
        * smoothstep(radius * 0.24, radius * 0.34, r) * (1.0 - smoothstep(radius * 0.76, radius * 0.86, r)) * 0.28;

    float primary = stSaturate(ringOuter * 0.92 + hexMain * 0.96 + coreRing * 0.75);
    float secondary = stSaturate(ringMid * 0.62 + ringInner * 0.58 + hexSub * 0.78 + ticks * 0.72 + axisLine);
    float glow = exp(-abs(r - radius * 0.88) / max(radius * 0.16, 4.0)) * 0.24
               + exp(-r / max(radius * 0.32, 4.0)) * 0.18;
    return vec3(primary, secondary, glow);
}

// 程序化游走空间微裂痕（返回 vec2(极锐切锋, 周围空间微光)）
vec2 abEvalMicroCrack(vec2 uv, float timeSec, float seed) {
    vec2 p = uv * vec2(3.4, 2.4) + vec2(seed * 1.7, -seed * 1.1);
    float ridge = 1.0;
    vec2 q = p;
    for (int i = 0; i < 3; i++) {
        float ang = 0.72 + float(i) * 1.13 + seed * 0.4;
        q = abRot2(ang) * q;
        float w = abs(sin(q.x * 2.1 + sin(q.y * 1.65 + timeSec * 0.18 + float(i)) * 0.65));
        ridge = min(ridge, w);
        q *= 1.55;
    }
    float pulse = 0.45 + 0.55 * sin(uv.x * 4.5 - uv.y * 3.2 - timeSec * 1.15 + seed);
    float sharp = exp(-ridge * 38.0) * pulse;
    float halo  = exp(-ridge * 9.5) * pulse * 0.35;
    return vec2(sharp, halo);
}

// 蓝图降维扫描波过渡计算：返回 vec2(像素蓝图化权重 0..1, 锋利高清激光扫线 0..1)
vec2 abEvalBlueprintWave(float uAxis, float blueprintMix, float scanEdge, float timeSec, float vAxis) {
    float bm = stSaturate(blueprintMix);
    if (bm <= 0.001) {
        return vec2(0.0, 0.0);
    }
    if (bm >= 0.999 && scanEdge <= 0.001) {
        return vec2(1.0, 0.0);
    }
    // 微米级高频细腻光学微颤（彻底告别粗条形码块），波前收敛为手术刀级精密激光切面
    float jitter = (abHash11(floor(vAxis * 180.0) + floor(timeSec * 28.0) * 0.37) - 0.5) * 0.0022 * scanEdge;
    float front = bm * 1.16 - 0.08 + jitter;
    float mask = 1.0 - smoothstep(front - 0.009, front + 0.009, uAxis);
    float dFront = abs(uAxis - front);
    float razor = exp(-dFront / 0.0014);
    float tail = exp(-dFront / 0.0042) * 0.12;
    float band = (razor + tail) * scanEdge;
    return vec2(stSaturate(mask), stSaturate(band));
}

// 虚无权域局部球壳蓝图覆写判定（统一物理像素 GL Y-up）：返回 vec2(域内纯黑白蓝图权重 0..1, 球壳锋利测绘环 0..1)
vec2 abEvalVoidZoneMask(vec2 pPx, vec4 voidZonePx, float guiScale, float timeSec) {
    float zMix = stSaturate(voidZonePx.w);
    if (zMix <= 0.002 || voidZonePx.z <= 2.0) {
        return vec2(0.0, 0.0);
    }
    vec2 rel = pPx - voidZonePx.xy;
    float d = length(rel);
    float ang = stSafeAtan(rel.y, rel.x);
    float microRipple = sin(ang * 24.0 - timeSec * 2.2) * (0.42 * guiScale);
    float zRad = voidZonePx.z + microRipple;
    float edgePx = max(1.20 * guiScale, 0.95);
    float inside = (1.0 - smoothstep(zRad - edgePx, zRad + edgePx, d)) * zMix;
    float rim = exp(-abs(d - zRad) / max(1.00 * guiScale, 0.80)) * zMix;
    return vec2(stSaturate(inside), stSaturate(rim));
}
