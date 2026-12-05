#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// 星穹引擎 Step 8.3 融合升级版：物理液态玻璃双体 smin 融合舱合成主着色器
//   1. 超椭圆 Squircle (L^4.2) + 三次多项式平滑并集 sminCubic 最多融合 16 块光学玻璃体；
//   2. 12 槽解析阻尼水波场 RippleWave[12]（指尖移动尾波 + 左键深水冲击波），同步驱动：
//      - 外轮廓与液颈表面张力微 Q 弹扰动；
//      - 玻璃 3D 法线扰动 → 背后背包/透明浑天仪折射、RGB 柯西色散、双光源高光与菲涅尔反射联动波动；
//      - 夹层旋转六芒星同步产生水底光学折射涟漪；
//   3. 夹胶光学蚀刻旋转六芒星夹层（Sampler5 = infinity_stellaris_star_map_fork.png，Mipmap 三线性过滤）：
//      - 显式 textureLod 零动态分支导数风险；径向软羽化消除 45° 旋转方形切角；
//      - 分离深空星云雾底与几何星阵亮线（护字压暗底雾 × 保留锐利冰青星阵 × 光标/水波共振高亮）；
//   4. 蓝宝石弧面观测舱双模平滑融合（Sampler3 实时 32 步 Binet 黑洞 ↔ Sampler6 手绘黑洞原画）+ 切换光学扫描环；
//   5. 观测舱表圈外缘（podR ≈ 0.978）策略游戏式顺时针蓄力光弧、针尖白热彗星头与满环锁止脉冲。
// =================================================================================================

uniform sampler2D Sampler0; // backdropSharp（清晰局部屏幕拷贝，含背层透明浑天仪）
uniform sampler2D Sampler1; // blurPong（1/2 分辨率两遍可分离高斯模糊）
uniform sampler2D Sampler2; // reflectQuarter（1/4 分辨率广域柔和反射图）
uniform sampler2D Sampler3; // blackHolePod（256²/320² 实时 32 步 Binet 微缩黑洞纹理）
uniform sampler2D Sampler4; // 64×64 Void-and-Cluster 蓝噪声
uniform sampler2D Sampler5; // starMapFork（907×907 带硬件 Mipmap 旋转六芒星夹层）
uniform sampler2D Sampler6; // blackHoleArt（1280×853 带硬件 Mipmap 手绘黑洞原画）

uniform vec2 OutSize;       // 当前局部视口尺寸（物理像素 capW, capH）
uniform vec4 LayoutMeta;    // x=shapeCount(1..16), y=guiScale, z=bevelPx, w=frost(0..1)
uniform vec4 PodViewport;   // xy=黑洞观测舱中心局部像素, z=观测舱内视窗有效半径像素, w=podEnabled(0..1)
uniform vec4 CursorMeta;    // xy=鼠标局部像素坐标, z=timeSec, w=bladePhase(0..1)
uniform vec4 OpticalStyle;  // x=refractPx, y=dispersion, z=smokeStrength, w=shadowStrength
uniform vec4 UvSharpLimit;  // xy=minUv, zw=maxUv
uniform vec4 UvBlurLimit;   // xy=minUv, zw=maxUv
uniform vec4 UvReflLimit;   // xy=minUv, zw=maxUv
uniform vec4 StarMapMeta;   // x=starRotRad, y=starMixAlpha(0..1), z=podZoomScale(0.85..1.65), w=artPodBlend(0=实时,1=原画)
uniform vec4 PinMeta;       // x=pinProgress(0..1), y=pinLocked(0..1), z=pinFlash(0..1), w=rippleCount(0..12)
uniform vec4 ArtStyle;      // x=blackHoleArtAspect, y=starLineBoost, z=wobbleGuiPx, w=starMapTexDim
uniform float MasterAlpha;  // 整体淡入淡出透明度 (0..1)
uniform vec4 LawMeta;       // Step 8.5: x=lawType(0..6), y=lawProgress(0..1), z=lawIntensity(0..1), w=lawSeed
uniform vec4 LawOrigin;     // Step 8.5: xy=法则原点局部像素, zw=GL Y-up 特征方向向量

// 由 Java 端 GL20.glUniform4fv 直接上传的多形状与液态水波数组
uniform vec4 ShapeRect[16];  // xy=centerLocalPx, zw=halfSizePx
uniform vec4 ShapeMeta[16];  // x=cornerRadiusPx, y=squircleN(2.0=圆/4.2=超椭圆), z=role(0=主面板,1=黑洞舱), w=sminSmoothPx
uniform vec4 RippleWave[12]; // xy=originLocalPx, z=ageSec(>=0), w=strength(<=0禁用, ~0.36尾波, ~0.95点击激波)

in vec2 texCoord;
out vec4 fragColor;

// 超椭圆（Squircle L^n）精确圆角矩形 SDF（C2 连续零曲率跳变，圆舱走解析圆）
float sdSquircleBox(vec2 p, vec2 center, vec2 halfExt, float cornerR, float expN) {
    vec2 d = abs(p - center);
    float minHalf = min(halfExt.x, halfExt.y);
    float r = clamp(cornerR, 1.0, minHalf);
    if (r >= minHalf * 0.985 && abs(halfExt.x - halfExt.y) < 1.0) {
        return length(p - center) - minHalf;
    }
    vec2 inner = max(halfExt - vec2(r), vec2(0.0));
    vec2 q = d - inner;
    vec2 qPos = max(q, vec2(0.0));
    float n = clamp(expN, 2.0, 6.0);
    float cornerDist;
    if (abs(n - 2.0) < 0.05) {
        cornerDist = length(qPos);
    } else {
        float m = max(qPos.x, qPos.y);
        if (m < 1.0e-4) {
            cornerDist = 0.0;
        } else {
            vec2 qn = qPos / m;
            cornerDist = m * pow(pow(qn.x, n) + pow(qn.y, n), 1.0 / n);
        }
    }
    return cornerDist + min(max(q.x, q.y), 0.0) - r;
}

// 三次多项式 C2 平滑并集：返回 vec2(fusedSdf, blendWeightOfB)
vec2 sminCubic(float a, float b, float k) {
    if (k <= 0.05) {
        return (a < b) ? vec2(a, 0.0) : vec2(b, 1.0);
    }
    float h = max(k - abs(a - b), 0.0) / k;
    float m = h * h * h * 0.5;
    float s = m * k * (1.0 / 3.0);
    return (a < b) ? vec2(a - s, m) : vec2(b - s, 1.0 - m);
}

// 评估完整多体液态玻璃 SDF 场：返回 vec3(fusedSdf, podBlendWeight, neckFactor)
vec3 evalLiquidField(vec2 p) {
    int count = clamp(int(LayoutMeta.x + 0.5), 1, 16);
    float dAcc = sdSquircleBox(p, ShapeRect[0].xy, ShapeRect[0].zw, ShapeMeta[0].x, ShapeMeta[0].y);
    float podW = (ShapeMeta[0].z > 0.5 && ShapeMeta[0].z < 1.5) ? 1.0 : 0.0;
    float neck = 0.0;

    for (int i = 1; i < 16; i++) {
        if (i >= count) {
            break;
        }
        float di = sdSquircleBox(p, ShapeRect[i].xy, ShapeRect[i].zw, ShapeMeta[i].x, ShapeMeta[i].y);
        float k = max(ShapeMeta[i].w, 0.0);
        vec2 res = sminCubic(dAcc, di, k);
        if (k > 0.5) {
            float bridge = max(0.0, min(dAcc, di) - res.x) / max(k * 0.16, 1.0);
            neck = max(neck, stSaturate(bridge));
        }
        dAcc = res.x;
        float isPod = (ShapeMeta[i].z > 0.5 && ShapeMeta[i].z < 1.5) ? 1.0 : 0.0;
        podW = mix(podW, isPod, res.y);
    }
    return vec3(dAcc, podW, neck);
}

// 评估 12 槽解析阻尼液态水波包：返回 vec3(waveGrad.x, waveGrad.y, waveHeight)
vec3 evalRippleField(vec2 pPx, float guiScale, int rCount) {
    if (rCount <= 0) {
        return vec3(0.0);
    }
    vec2 accGrad = vec2(0.0);
    float accH = 0.0;
    float invScale = 1.0 / max(guiScale, 1.0);

    for (int i = 0; i < 12; i++) {
        if (i >= rCount) {
            break;
        }
        vec4 rw = RippleWave[i];
        float amp = rw.w;
        float age = rw.z;
        if (amp <= 0.005 || age < 0.0 || age > 1.85) {
            continue;
        }
        vec2 diffGui = (pPx - rw.xy) * invScale;
        float dist = length(diffGui);
        float isClick = smoothstep(0.55, 0.85, amp);

        // 扩散速度与波包色散展宽（高粘度光学水晶手感：沉稳流畅、零廉价高频抖动）
        float speed = mix(128.0, 178.0, isClick);
        float frontR = age * speed;
        float sigma = mix(15.5, 25.5, isClick) + age * 14.5;
        float dr = dist - frontR;
        if (abs(dr) > sigma * 3.4) {
            continue;
        }

        float invTwoSig2 = 0.5 / max(sigma * sigma, 1.0);
        float env = exp(-(dr * dr) * invTwoSig2);
        float decayRate = mix(2.30, 1.42, isClick);
        float timeEnv = exp(-age * decayRate) * smoothstep(0.0, 0.042, age);
        float geoAtten = 1.0 / (1.0 + dist * 0.0072);
        float weight = amp * timeEnv * geoAtten;

        float k = mix(0.245, 0.175, isClick);
        float phase = k * dr;
        float c = cos(phase);
        float s = sin(phase);

        float hVal = weight * env * c;
        float dhDr = weight * env * (-(dr / max(sigma * sigma, 1.0)) * c - k * s);
        vec2 dir = (dist > 0.25) ? (diffGui / dist) : vec2(0.0);

        accH += hVal;
        // dhDr 单位为 1/guiPx，映射到优雅平滑的高粘度光学水晶法线斜率（绝不过度折碎几何六芒星！）
        accGrad += dir * (dhDr * 2.65);
    }

    float clampedH = clamp(accH, -1.05, 1.05);
    float gLen = length(accGrad);
    if (gLen > 0.44) {
        accGrad *= (0.44 / gLen);
    }
    return vec3(accGrad, clampedH);
}

// 指尖划过或点击液态玻璃时，在波纹扩散环内析出的极细微切伦科夫/星金玻璃荧光星屑（零新 uniform）
vec3 evalRippleStarDust(vec2 pPx, float guiScale, int rCount) {
    if (rCount <= 0) {
        return vec3(0.0);
    }
    vec3 dust = vec3(0.0);
    float invScale = 1.0 / max(guiScale, 1.0);
    for (int i = 0; i < 12; i++) {
        if (i >= rCount) {
            break;
        }
        vec4 rw = RippleWave[i];
        float amp = rw.w;
        float age = rw.z;
        if (amp <= 0.14 || age <= 0.015 || age >= 1.18) {
            continue;
        }
        vec2 diffGui = (pPx - rw.xy) * invScale;
        float isClick = smoothstep(0.55, 0.85, amp);
        float maxReach = (mix(56.0, 108.0, isClick)) * age + 24.0;
        if (abs(diffGui.x) > maxReach || abs(diffGui.y) > maxReach) {
            continue;
        }
        float lifeEnv = smoothstep(0.015, 0.10, age) * exp(-age * mix(2.7, 1.9, isClick));
        int pCount = (isClick > 0.5) ? 6 : 3;
        vec2 seedOrigin = floor(rw.xy * 0.25);
        for (int k = 0; k < 6; k++) {
            if (k >= pCount) {
                break;
            }
            vec3 rnd = stHash33(vec3(seedOrigin, float(i) * 7.3 + float(k) * 13.1));
            float baseAng = rnd.x * ST_TAU + age * (rnd.y - 0.5) * 1.45;
            float speed = mix(28.0, 74.0, rnd.y) * mix(0.72, 1.18, isClick);
            float rad = 6.0 + speed * age * (1.0 - 0.28 * age);
            vec2 sp = vec2(cos(baseAng), sin(baseAng)) * rad;
            vec2 delta = diffGui - sp;
            float d2 = dot(delta, delta);
            if (d2 < 32.0) {
                float core = exp(-d2 * 0.92);
                float halo = exp(-d2 * 0.24) * 0.36;
                float spark = (exp(-abs(delta.x) * 2.2 - abs(delta.y) * 0.48)
                             + exp(-abs(delta.y) * 2.2 - abs(delta.x) * 0.48)) * 0.58 * isClick;
                float tw = 0.58 + 0.42 * sin(age * 16.0 + rnd.z * ST_TAU);
                vec3 col = (rnd.z > 0.70) ? vec3(1.00, 0.84, 0.44)
                         : ((rnd.z > 0.34) ? vec3(0.22, 0.94, 1.00) : vec3(0.96, 0.99, 1.00));
                dust += col * ((core + halo + spark) * lifeEnv * amp * tw * 1.08);
            }
        }
    }
    return dust;
}

// Step 8.5 Round 2：有机域扭曲极细晶体冰裂脉纹（告别均宽乌龟壳蜂窝，呈现高级冰霜水晶裂隙质感！）
float evalOrganicFrostCracks(vec2 p) {
    // 非线性域扭曲使晶界自然弯曲分叉如真实蓝宝石表面冰花
    vec2 warp = vec2(
        sin(p.y * 1.85 + cos(p.x * 1.35)) * 0.28 + sin(p.x * 3.1 - p.y * 2.4) * 0.08,
        cos(p.x * 1.75 - sin(p.y * 1.45)) * 0.28 + cos(p.y * 2.9 + p.x * 2.2) * 0.08
    );
    vec2 cellPos = p + warp;
    vec2 n = floor(cellPos);
    vec2 f = fract(cellPos);
    float d1 = 8.0;
    float d2 = 8.0;
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec2 g = vec2(float(i), float(j));
            vec3 rnd = stHash33(vec3(n + g, 41.7));
            vec2 o = 0.08 + 0.84 * rnd.xy;
            vec2 r = g + o - f;
            float d = dot(r, r);
            if (d < d1) {
                d2 = d1;
                d1 = d;
            } else if (d < d2) {
                d2 = d;
            }
        }
    }
    return sqrt(d2) - sqrt(d1);
}

// Step 8.5 Round 2：熵增蚀解 0.55s 碎裂瞬间在玻璃内腔爆散的 18 枚璀璨切伦科夫四芒霜钻星屑
vec3 evalEntropyFrostSparks(vec2 relGui, float st, float seed) {
    if (st <= 0.0 || st >= 1.45) {
        return vec3(0.0);
    }
    float life = smoothstep(0.0, 0.04, st) * exp(-st * 1.85);
    vec3 sum = vec3(0.0);
    for (int k = 0; k < 18; k++) {
        vec3 rnd = stHash33(vec3(float(k) * 11.3, seed * 53.7, 29.1));
        float ang = float(k) * (ST_TAU / 18.0) + (rnd.x - 0.5) * 0.42;
        float spd = mix(62.0, 185.0, rnd.y);
        float rad = 10.0 + spd * st * (1.0 - 0.22 * st);
        vec2 dp = relGui - vec2(cos(ang), sin(ang)) * rad;
        float d2 = dot(dp, dp);
        if (d2 < 110.0) {
            float sz = mix(0.75, 1.35, rnd.z);
            float core = exp(-d2 / (1.35 * sz * sz));
            float halo = exp(-d2 / (9.5 * sz * sz)) * 0.34;
            float cross4 = (exp(-abs(dp.x) / (0.48 * sz) - abs(dp.y) / (3.8 * sz))
                          + exp(-abs(dp.y) / (0.48 * sz) - abs(dp.x) / (3.8 * sz))) * 1.05;
            float tw = 0.65 + 0.35 * sin(st * 24.0 + rnd.z * ST_TAU);
            vec3 col = mix(vec3(0.18, 0.94, 1.00), vec3(0.96, 0.99, 1.00), smoothstep(0.20, 0.82, rnd.z));
            sum += col * ((core * 1.25 + halo + cross4) * life * tw * 1.15);
        }
    }
    return sum;
}

void main() {
    float masterAlpha = stSaturate(MasterAlpha);
    if (masterAlpha <= 0.002) {
        fragColor = vec4(0.0);
        return;
    }

    vec2 pPx = texCoord * OutSize;
    float guiScale = max(LayoutMeta.y, 1.0);
    float bevelW = max(LayoutMeta.z, 6.0);
    float frost = stSaturate(LayoutMeta.w);
    float timeSec = CursorMeta.z;
    int rippleCount = clamp(int(PinMeta.w + 0.5), 0, 12);
    int lawType = clamp(int(LawMeta.x + 0.5), 0, 6);
    float lawProg = stSaturate(LawMeta.y);
    float lawInten = stSaturate(LawMeta.z);
    float lawSeed = LawMeta.w;

    vec3 field = evalLiquidField(pPx);
    float dRaw = field.x;
    float podBlend = field.y;
    float neckFactor = field.z;

    // 1. 仅在靠近玻璃或水波激活时评估解析水波，允许波峰极克制 Q 弹扰动液态玻璃边缘与液颈
    vec3 ripple = (dRaw < 24.0 * guiScale && rippleCount > 0)
        ? evalRippleField(pPx, guiScale, rippleCount)
        : vec3(0.0);
    vec2 waveGrad = ripple.xy;
    float waveH = ripple.z;

    float wobbleAmp = clamp(ArtStyle.z, 0.0, 2.4) * guiScale;
    float d = dRaw - waveH * wobbleAmp * (0.34 + 0.66 * neckFactor);

    // 2. 单 Pass 解析双层物理软投影 + 锁定态紧贴 smin 双体轮廓外逸切伦科夫辉光（零裁切盒、零暗缝）
    vec2 shadowOffset = vec2(0.0, 4.4 * guiScale);
    float dShadow = evalLiquidField(pPx + shadowOffset).x;
    float edgeDist = min(min(pPx.x, OutSize.x - pPx.x), min(pPx.y, OutSize.y - pPx.y));
    float viewportFade = smoothstep(0.0, 8.5 * guiScale, edgeDist);
    float radialCut = 1.0 - smoothstep(13.5 * guiScale, 26.5 * guiScale, dShadow);
    float contactShadow = exp(-max(dShadow, 0.0) / max(3.2 * guiScale, 2.0)) * 0.44;
    float ambientShadow = exp(-max(dShadow, 0.0) / max(10.5 * guiScale, 5.0)) * 0.36;
    float shadowAlpha = stSaturate((contactShadow + ambientShadow) * OpticalStyle.w)
        * smoothstep(-1.5, 2.5, d) * radialCut * viewportFade;

    float pinOuterGlow = stSaturate(PinMeta.y);
    vec3 extRgb = vec3(0.008, 0.014, 0.036);
    float extAlpha = shadowAlpha;
    if (pinOuterGlow > 0.005 && d > -1.5 && d < 28.0 * guiScale) {
        float dExt = max(d, 0.0);
        float coronaCut = (1.0 - smoothstep(11.0 * guiScale, 25.5 * guiScale, dExt)) * viewportFade;
        float coronaTight = exp(-dExt / max(3.2 * guiScale, 2.0));
        float coronaSoft  = exp(-dExt / max(11.0 * guiScale, 6.0));
        float extAng = stSafeAtan(pPx.y - ShapeRect[0].y, pPx.x - ShapeRect[0].x);
        float extWave = 0.82 + 0.18 * sin(extAng * 4.0 - timeSec * 1.10) + 0.10 * cos(extAng * 7.0 + timeSec * 0.80);
        float extGold = stSafePow(0.5 + 0.5 * cos(extAng * 2.0 + timeSec * 0.45), 6.0);
        vec3 extCoronaCol = mix(vec3(0.14, 0.80, 1.00), vec3(0.95, 0.99, 1.00), coronaTight * 0.52)
                          + vec3(1.00, 0.82, 0.40) * (extGold * coronaTight * 0.28);
        float extCoronaA = stSaturate((coronaTight * 0.42 + coronaSoft * 0.22) * extWave * coronaCut * pinOuterGlow * (1.0 + PinMeta.z * 0.45));
        float effShadowA = shadowAlpha * (1.0 - pinOuterGlow * 0.62);
        extAlpha = stSaturate(effShadowA + extCoronaA * (1.0 - effShadowA * 0.45));
        extRgb = (extAlpha > 1.0e-4)
            ? stSaturate3((vec3(0.008, 0.014, 0.036) * effShadowA + extCoronaCol * extCoronaA) / max(extAlpha, 0.04))
            : vec3(0.0);
    }

    if (d > 28.0 * guiScale && extAlpha < 0.002) {
        fragColor = vec4(0.0);
        return;
    }

    if (d > 1.5) {
        fragColor = vec4(extRgb, stSaturate(extAlpha * masterAlpha));
        return;
    }

    // 3. 融合场中心差分求精确 2D 法向梯度 + 四次方凸透镜斜面高度场 + 液态水波解析法线叠加
    float gradEps = max(0.85, 0.45 * guiScale);
    float gx = evalLiquidField(pPx + vec2(gradEps, 0.0)).x - evalLiquidField(pPx - vec2(gradEps, 0.0)).x;
    float gy = evalLiquidField(pPx + vec2(0.0, gradEps)).x - evalLiquidField(pPx - vec2(0.0, gradEps)).x;
    vec2 grad = vec2(gx, gy);
    float gLen = length(grad);
    grad = (gLen > 1.0e-4) ? (grad / gLen) : vec2(0.0, 1.0);

    float u = stSaturate(-d / bevelW);
    float om = 1.0 - u;
    float om3 = om * om * om;
    float baseH = max(1.0 - om3 * om, 0.0035);
    float slope = clamp(om3 / pow(baseH, 0.75), 0.0, 2.35);
    float neckBoost = 1.0 + neckFactor * 0.22;

    // Step 8.5：宇宙法则驱动的物理光学扰动（曲率波前法线 / 宇宙弦 Gott ±2.2px 双像剪切断层 / 真空 6 波长重绘波）
    vec2 lawSlope = vec2(0.0);
    vec2 stringShearPx = vec2(0.0);
    float lawDispBoost = 0.0;
    vec2 relLawPx = pPx - LawOrigin.xy;
    float distLawPx = length(relLawPx);

    if (lawType > 0 && lawInten > 0.004) {
        vec2 radDir = (distLawPx > 1.0) ? (relLawPx / distLawPx) : vec2(1.0, 0.0);
        if (lawType == 1) {
            // Ⅰ. 曲率撕裂：阿库别瑞双极度规波法线推涌 + 2.4× 柯西色散增幅
            float tCurv = lawProg * 1.85;
            float rFront = (10.0 + tCurv * 235.0) * guiScale;
            float sig = (20.0 + tCurv * 14.0) * guiScale;
            float dr = distLawPx - rFront;
            float metricEnv = exp(-(dr * dr) / max(2.0 * sig * sig, 1.0)) * lawInten;
            lawSlope += radDir * (sin(dr / max(sig * 0.45, 4.0)) * metricEnv * 0.42);
            lawDispBoost += metricEnv * 1.45;
        } else if (lawType == 2) {
            // Ⅱ. 宇宙弦切：0.04~0.44s 居合断层，光刃两侧背景折射与六芒星夹层产生 ±2.2px Gott 景深双像错位！
            float tStr = lawProg * 1.65;
            vec2 sDir = normalize(LawOrigin.zw + vec2(1.0e-5, 0.0));
            vec2 sPerp = vec2(-sDir.y, sDir.x);
            float across = dot(relLawPx, sPerp);
            float holdMask = smoothstep(0.02, 0.12, tStr) * (1.0 - smoothstep(0.38, 0.56, tStr));
            float snapRing = (tStr >= 0.375)
                ? (sin((tStr - 0.375) * 42.0) * exp(-(tStr - 0.375) * 7.5) * 0.42)
                : 0.0;
            float shearSign = smoothstep(-2.4 * guiScale, 2.4 * guiScale, across) * 2.0 - 1.0;
            float bandReach = exp(-abs(across) / max(95.0 * guiScale, 36.0));
            stringShearPx = sDir * (shearSign * (2.25 * guiScale) * (holdMask + snapRing) * bandReach);
            lawDispBoost += exp(-abs(across) / max(12.0 * guiScale, 5.0)) * holdMask * 1.15;
        } else if (lawType == 5) {
            // Ⅴ. 真空衰变·坍缩：0~0.58s 向黑洞舱微内吸；0.58s 6 波长重绘波前高能光学折射与强棱镜色散
            float tVac = lawProg * 2.60;
            if (tVac < 0.58) {
                float inEnv = smoothstep(0.0, 0.14, tVac) * (1.0 - smoothstep(0.44, 0.58, tVac));
                lawSlope -= radDir * (inEnv * 0.14 * exp(-distLawPx / max(240.0 * guiScale, 80.0)));
            } else {
                float st = tVac - 0.58;
                // 严格匹配 st_tooltip_theater 的 430*guiScale 波速，确保内外域重绘环 1:1 连续贯通！
                float rRedraw = st * 430.0 * guiScale;
                float sig = (22.0 + st * 15.0) * guiScale;
                float dr = distLawPx - rRedraw;
                float wEnv = exp(-(dr * dr) / max(2.0 * sig * sig, 1.0)) * exp(-st * 1.10);
                lawSlope += radDir * (sin(dr / max(sig * 0.38, 4.0)) * wEnv * 0.54);
                lawDispBoost += wEnv * 2.25;
            }
        }
    }

    vec2 totalSlope = grad * (slope * neckBoost) + waveGrad * 0.72 + lawSlope;
    vec3 N = normalize(vec3(totalSlope.x, totalSlope.y, 1.0));

    // 4. Snell 定律 + 三波长柯西色散（R=1.48, G=1.52, B=1.57）折射清晰/模糊背景（含背层透明浑天仪！）
    vec3 viewRay = vec3(0.0, 0.0, -1.0);
    vec2 rDirR = refract(viewRay, N, 1.0 / 1.48).xy;
    vec2 rDirG = refract(viewRay, N, 1.0 / 1.52).xy;
    vec2 rDirB = refract(viewRay, N, 1.0 / 1.57).xy;

    float waveMag = length(waveGrad);
    float refractAmp = OpticalStyle.x * mix(0.35, 1.0, masterAlpha);
    float dispScale = OpticalStyle.y * (1.0 - smoothstep(0.35, 0.95, u) * 0.68 + waveMag * 0.85 + lawDispBoost);
    vec2 shearUvOff = stringShearPx / max(OutSize, vec2(1.0));
    vec2 uvScaleSharp = UvSharpLimit.zw - UvSharpLimit.xy;
    vec2 uvBaseSharp = UvSharpLimit.xy + stSaturate2(texCoord + shearUvOff) * uvScaleSharp;
    vec2 uvScaleBlur = UvBlurLimit.zw - UvBlurLimit.xy;
    vec2 uvBaseBlur = UvBlurLimit.xy + stSaturate2(texCoord + shearUvOff) * uvScaleBlur;

    vec2 offG = rDirG * (refractAmp / max(OutSize, vec2(1.0)));
    vec2 offR = mix(offG, rDirR * (refractAmp / max(OutSize, vec2(1.0))), 1.0 + dispScale * 3.8);
    vec2 offB = mix(offG, rDirB * (refractAmp / max(OutSize, vec2(1.0))), 1.0 + dispScale * 3.8);

    // 倒角与强水波波峰区略微偏向清晰折射，令液态表面张力与浑天仪折射更通透锐利
    float bevelClarity = stSaturate((1.0 - smoothstep(0.10, 0.86, u) * frost) * (1.0 - podBlend * 0.20) + waveMag * 0.22);

    vec3 sharpRgb;
    sharpRgb.r = texture(Sampler0, clamp(uvBaseSharp + offR * uvScaleSharp, UvSharpLimit.xy, UvSharpLimit.zw)).r;
    sharpRgb.g = texture(Sampler0, clamp(uvBaseSharp + offG * uvScaleSharp, UvSharpLimit.xy, UvSharpLimit.zw)).g;
    sharpRgb.b = texture(Sampler0, clamp(uvBaseSharp + offB * uvScaleSharp, UvSharpLimit.xy, UvSharpLimit.zw)).b;

    vec3 blurRgb;
    blurRgb.r = texture(Sampler1, clamp(uvBaseBlur + offR * uvScaleBlur, UvBlurLimit.xy, UvBlurLimit.zw)).r;
    blurRgb.g = texture(Sampler1, clamp(uvBaseBlur + offG * uvScaleBlur, UvBlurLimit.xy, UvBlurLimit.zw)).g;
    blurRgb.b = texture(Sampler1, clamp(uvBaseBlur + offB * uvScaleBlur, UvBlurLimit.xy, UvBlurLimit.zw)).b;

    vec3 refractedBg = mix(max(stSanitize(blurRgb), vec3(0.0)), max(stSanitize(sharpRgb), vec3(0.0)), bevelClarity);

    // 5. Beer-Lambert 深空烟熏光学水晶吸收 × 视觉鲜活度
    float interiorMask = smoothstep(0.16, 0.88, u);
    float smoke = stSaturate(OpticalStyle.z);
    vec3 compressedBg = refractedBg / (vec3(1.0) + refractedBg * (0.42 + 1.48 * interiorMask * smoke));
    float bgLuma = stLuma(compressedBg);
    vec3 vibrantBg = max(mix(vec3(bgLuma), compressedBg, 1.32), vec3(0.0));

    vec3 deepIndigoCrystal = vec3(0.010, 0.024, 0.068);
    vec3 bevelCrystalTint  = vec3(0.76, 0.93, 1.05);
    vec3 chamberTint       = vec3(0.54, 0.78, 1.02);

    float neckDepth = neckFactor * 0.24;
    vec3 bevelGlass = mix(vibrantBg * bevelCrystalTint * 0.82 + vec3(0.014, 0.052, 0.118) * 0.36, deepIndigoCrystal * 1.6, neckDepth);
    vec3 chamberGlass = mix(vibrantBg * chamberTint * 0.62, deepIndigoCrystal, 0.36 + 0.22 * smoke);
    vec3 glassCol = mix(bevelGlass, chamberGlass, interiorMask);

    // 交互式鼠标邻近衰减因子（同时赋能星阵共振高亮与边缘焦散微光）
    float mDist = length(pPx - CursorMeta.xy) / max(96.0 * guiScale, 64.0);
    float mouseGlow = exp(-mDist * mDist * 2.4);

    // 6. 主面板内腔：夹胶蚀刻旋转六芒星夹层（Sampler5） + 精密微星尘底纹
    float mainChamberMask = smoothstep(0.06, 0.56, u) * (1.0 - podBlend * 0.94);
    if (mainChamberMask > 0.01) {
        float starAlpha = stSaturate(StarMapMeta.y);
        if (starAlpha > 0.005) {
            vec2 mainCenter = ShapeRect[0].xy;
            vec2 mainHalf = max(ShapeRect[0].zw, vec2(16.0));
            // 按面板短边适配六芒星圆盘直径，令几何星阵饱满居中且永不露方形硬边
            float fitDia = max(min(mainHalf.x, mainHalf.y) * 2.16, mainHalf.y * 2.12);

            // 鼠标 3D 厚度视差（星图沉于蓝宝石玻璃表面之下约 5mm 景深）+ 倒角与水波优雅光学折射偏移 + 宇宙弦 Gott 双像剪切断层
            vec2 normCursor = clamp((CursorMeta.xy - mainCenter) / mainHalf, vec2(-1.0), vec2(1.0));
            vec2 parallaxPx = -normCursor * (5.2 * guiScale);
            vec2 refractPx = N.xy * (8.5 * guiScale) + waveGrad * (7.2 * guiScale) + stringShearPx * 1.15;

            vec2 starLocal = (pPx - mainCenter + parallaxPx + refractPx) / max(fitDia, 1.0);
            float cs = cos(StarMapMeta.x);
            float sn = sin(StarMapMeta.x);
            vec2 rotStar = vec2(starLocal.x * cs - starLocal.y * sn, starLocal.x * sn + starLocal.y * cs);

            float rStar = length(rotStar);
            // 径向软羽化（r∈[0.35, 0.488]），彻底消灭 45° 旋转方形切角
            float radialSoft = 1.0 - smoothstep(0.35, 0.488, rStar);
            if (radialSoft > 0.002) {
                vec2 starUv = clamp(vec2(0.5) + rotStar, vec2(0.002), vec2(0.998));
                // 显式计算 Mipmap LOD 并使用 textureLod（100% 遵守 GLSL 150 零分支导数规范）
                float starLod = clamp(log2(max(ArtStyle.w, 256.0) / max(fitDia, 1.0)) - 0.30, 0.0, 4.5);
                vec3 rawStar = max(stSanitize(textureLod(Sampler5, starUv, starLod).rgb), vec3(0.0));

                // 软膝盖压制中心过曝星核，分离深空星云氛围雾底与锐利六芒星几何亮线（兼顾华丽度与护字对比度）
                vec3 calmStar = rawStar / (vec3(1.0) + rawStar * 0.92);
                float peak = max(calmStar.r, max(calmStar.g, calmStar.b));
                float lineMask = smoothstep(0.24, 0.62, peak);
                float coreSpotMask = smoothstep(0.68, 0.95, peak) * exp(-rStar * rStar * 36.0);

                // 雾底偏深皇家靛蓝（克制托底），星阵亮线走切伦科夫冰青×恒星白热
                vec3 nebulaFog = calmStar * vec3(0.36, 0.64, 1.06) * (0.48 - coreSpotMask * 0.20);
                vec3 lineCol = mix(vec3(0.12, 0.80, 1.00), vec3(0.90, 0.98, 1.00), smoothstep(0.46, 0.82, peak));
                float resonance = 0.56 + mouseGlow * 0.40 + abs(waveH) * 0.58 + PinMeta.y * 0.14;
                vec3 starLayer = (nebulaFog + lineCol * (lineMask * ArtStyle.y * resonance)) * radialSoft;

                // 叠合一层极细反向差速旋转的解析天文微刻度内环，令六芒星夹层的“运转感”一眼入魂
                float counterAng = stSafeAtan(starLocal.y, starLocal.x) + StarMapMeta.x * 0.72;
                float rIn = length(starLocal);
                float dSubRingA = abs(rIn - 0.335);
                float dSubRingB = abs(rIn - 0.395);
                float subW = max(0.0045, 1.15 * guiScale / max(fitDia, 1.0));
                float subDashA = 0.30 + 0.70 * smoothstep(-0.15, 0.45, sin(counterAng * 12.0));
                float subRingA = exp(-pow(dSubRingA / subW, 2.0)) * subDashA;
                float subTick72 = smoothstep(0.90, 0.994, cos(counterAng * 72.0)) * exp(-pow(dSubRingA / (subW * 3.2), 2.0));
                float subMaj12 = smoothstep(0.985, 0.9994, cos(counterAng * 12.0)) * exp(-pow(dSubRingA / (subW * 5.4), 2.0));
                float subRingB = exp(-pow(dSubRingB / (subW * 0.85), 2.0)) * (0.25 + 0.75 * smoothstep(0.05, 0.55, cos(counterAng * 6.0 - 0.6)));
                vec3 counterRingCol = vec3(0.14, 0.86, 1.00) * (subRingA * 0.24 + subTick72 * 0.18 + subRingB * 0.16)
                                    + vec3(1.00, 0.80, 0.38) * (subMaj12 * 0.38);

                // 顶部与外圈倒角边缘自然叠融
                float bevelFade = smoothstep(0.04, 0.44, u);
                glassCol += (starLayer + counterRingCol * radialSoft) * (starAlpha * mainChamberMask * bevelFade);
            }
        }

        // 极克制天文精密微网格与星尘微点（衔接旋转六芒星圆盘左右留白）
        vec2 gridCell = pPx / max(18.0 * guiScale, 12.0);
        vec2 gFrac = abs(fract(gridCell) - 0.5);
        float microCross = (exp(-gFrac.x * 58.0) * exp(-gFrac.y * 12.0) + exp(-gFrac.y * 58.0) * exp(-gFrac.x * 12.0));
        vec2 starCell = floor(pPx / max(24.0 * guiScale, 16.0));
        vec2 starLoc = fract(pPx / max(24.0 * guiScale, 16.0)) - 0.5;
        vec3 sRnd = stHash33(vec3(starCell, 13.7));
        float tinyStar = step(0.84, sRnd.x) * exp(-dot(starLoc - (sRnd.yz - 0.5) * 0.55, starLoc - (sRnd.yz - 0.5) * 0.55) * 420.0);
        float starTwinkle = 0.55 + 0.45 * sin(timeSec * (1.6 + sRnd.y * 2.4) + sRnd.z * ST_TAU);
        vec3 microCol = vec3(0.14, 0.74, 1.00) * (microCross * 0.020)
                      + mix(vec3(0.28, 0.88, 1.00), vec3(1.00, 0.88, 0.62), smoothstep(0.75, 0.98, sRnd.z)) * (tinyStar * starTwinkle * 0.13);
        float topU = (1.0 - texCoord.y) * 3.4;
        float topLift = exp(-(topU * topU)) * 0.038;
        // 横向椭圆深靛星海氛围晕，平衡主面板左右边缘留白（保持低亮度绝不抢字）
        vec2 mainNorm = (pPx - ShapeRect[0].xy) / max(ShapeRect[0].zw, vec2(16.0));
        float wideAura = exp(-dot(mainNorm * vec2(0.85, 1.15), mainNorm * vec2(0.85, 1.15)) * 1.45) * 0.042;
        glassCol += (microCol + vec3(0.08, 0.42, 0.86) * topLift + vec3(0.04, 0.24, 0.62) * wideAura) * interiorMask * (1.0 - podBlend * 0.95);
    }

    // 优雅通透的水波环双光源物理反光（左上切伦科夫银青迎光弧 × 右下克制星金背光弧 + 柔和焦散）
    if (rippleCount > 0) {
        float crest = smoothstep(0.12, 0.80, abs(waveH));
        vec2 keyDir2 = normalize(vec2(-0.66, 0.72));
        float litFront = stSaturate(dot(waveGrad, keyDir2) * 2.8);
        float litBack  = stSaturate(dot(waveGrad, -keyDir2) * 2.6);
        float waveSpec1 = stSafePow(litFront, 2.2);
        float waveSpec2 = stSafePow(litBack, 2.4);
        vec3 causticCol = mix(vec3(0.14, 0.84, 1.00), vec3(0.92, 0.99, 1.00), smoothstep(0.35, 0.85, abs(waveH)));
        glassCol += causticCol * (crest * 0.088 * (0.60 + 0.40 * (1.0 - interiorMask)))
                  + vec3(0.68, 0.96, 1.00) * (waveSpec1 * 0.165)
                  + vec3(1.00, 0.80, 0.38) * (waveSpec2 * 0.105)
                  + evalRippleStarDust(pPx, guiScale, rippleCount) * (0.25 + 0.75 * interiorMask);
    }

    // 7. 弧面蓝宝石观测舱：实时 32 步 Binet 黑洞（Sampler3） ↔ 手绘黑洞原画（Sampler6）+ 外环蓄力锁定光弧
    float podEnabled = stSaturate(PodViewport.w);
    float podDomeMask = 0.0;
    vec2 podDomeDelta = vec2(0.0);
    if (podEnabled > 0.01 && PodViewport.z > 4.0) {
        vec2 podDelta = (pPx - PodViewport.xy) / PodViewport.z;
        float podR = length(podDelta);
        if (podR < 1.24) {
            float r2 = podR * podR;
            vec2 lensUv = vec2(0.5) + podDelta * (0.48 + 0.032 * r2) + N.xy * (0.024 * (1.0 - interiorMask * 0.45)) + waveGrad * 0.022;
            float artBlend = stSaturate(StarMapMeta.w);

            vec3 bhLive = (artBlend < 0.995)
                ? max(stSanitize(textureLod(Sampler3, clamp(lensUv, vec2(0.002), vec2(0.998)), 0.0).rgb), vec3(0.0))
                : vec3(0.0);

            vec3 bhArt = vec3(0.0);
            if (artBlend > 0.005) {
                float artAspect = max(ArtStyle.x, 1.0);
                float artZoom = clamp(StarMapMeta.z, 0.75, 1.85);
                // 轻微呼吸缓动、光标视差与滚轮无级微距变焦，令手绘双星体与蓝色黑洞漩涡在蓝宝石舱内细节纤毫毕现
                vec2 cursorPodOff = clamp((CursorMeta.xy - PodViewport.xy) / max(PodViewport.z * 3.0, 32.0), vec2(-1.0), vec2(1.0));
                vec2 artDrift = vec2(sin(timeSec * 0.24) * 0.008, cos(timeSec * 0.20) * 0.008) - cursorPodOff * 0.035;
                vec2 artScaleDelta = (podDelta * (0.470 + 0.030 * r2)) / artZoom + N.xy * 0.018 + waveGrad * 0.016;
                vec2 artUv = vec2(0.515 + artScaleDelta.x / artAspect, 0.50 + artScaleDelta.y) + artDrift;
                float artLod = clamp(log2(853.0 / max(PodViewport.z * 2.1 * artZoom, 1.0)) - 0.25, 0.0, 4.0);
                vec3 sampledArt = max(stSanitize(textureLod(Sampler6, clamp(artUv, vec2(0.002), vec2(0.998)), artLod).rgb), vec3(0.0));
                // 蓝宝石内舱边缘暗角 + 极细 72 刻度天文表圈，令手绘原画与实时黑洞共享同款高级仪表盘语言
                float artVignette = 1.0 - smoothstep(0.76, 1.02, podR) * 0.42;
                float aAng = stSafeAtan(podDelta.y, podDelta.x);
                float tickArc = smoothstep(0.90, 0.992, cos((aAng + timeSec * 0.16) * 72.0)) * (1.0 - smoothstep(0.015, 0.042, abs(podR - 0.855)));
                float majArc = smoothstep(0.982, 0.999, cos((aAng + timeSec * 0.16) * 12.0)) * (1.0 - smoothstep(0.028, 0.064, abs(podR - 0.855)));
                float thinRing = exp(-pow((podR - 0.855) / 0.012, 2.0));
                vec3 artBezel = vec3(0.14, 0.88, 1.00) * (thinRing * 0.34 + tickArc * 0.30) + vec3(1.00, 0.80, 0.38) * (majArc * 0.82);
                bhArt = sampledArt * (artVignette * 1.06) + artBezel;
            }

            vec3 podCol = mix(bhLive, bhArt, artBlend);
            // 模式切换中段泛过一道蓝宝石环形光学扫描波（4 * t * (1 - t)）
            float transWave = 4.0 * artBlend * (1.0 - artBlend);
            if (transWave > 0.01) {
                float scanR = mix(0.08, 1.02, artBlend);
                float scanRing = exp(-pow((podR - scanR) / 0.065, 2.0)) * transWave;
                podCol += vec3(0.28, 0.92, 1.00) * (scanRing * 0.95);
            }

            float innerAperture = 1.0 - smoothstep(0.92, 1.01, podR);
            glassCol = mix(glassCol, podCol, innerAperture * podEnabled * 0.96);
            podDomeMask = innerAperture * podEnabled;
            podDomeDelta = podDelta;

            // 观测舱表圈精密金属光学镶边（蓄力期间主动退让亮度，令红圈进度弧反差极其明晰）
            float pinProg = stSaturate(PinMeta.x);
            float pinLocked = stSaturate(PinMeta.y);
            float pinFlash = stSaturate(PinMeta.z);
            float chargeSuppress = (pinLocked < 0.5) ? (1.0 - smoothstep(0.0, 0.06, pinProg) * 0.65) : 0.68;

            float flangeDist = abs(podR - 0.978);
            float flangeLine = exp(-flangeDist * flangeDist * 3400.0) * podEnabled;
            float flangeAng = stSafeAtan(podDelta.y, podDelta.x);
            float goldAccent = 0.25 + 0.75 * smoothstep(0.55, 0.98, cos(flangeAng * 2.0 - 0.85));
            vec3 flangeCol = mix(vec3(0.18, 0.88, 1.00), vec3(1.00, 0.80, 0.40), goldAccent * 0.46);
            glassCol += flangeCol * (flangeLine * 0.52 * chargeSuppress);

            // 策略游戏式「红圈轨道」环形蓄力进度条 + 满环锁止脉冲（严格贴合 podR = 0.978）
            if (pinProg > 0.004 || pinLocked > 0.01 || pinFlash > 0.01) {
                // 12 点钟方向（+PI/2）起点顺时针归一化角 [0, 1)
                float cwU = fract((1.57079633 - flangeAng) * (1.0 / ST_TAU));
                float trackW = clamp(2.55 * guiScale / max(PodViewport.z, 16.0), 0.028, 0.095);
                float trackGlow = exp(-pow(flangeDist / trackW, 2.0)) * podEnabled;
                float trackCore = exp(-pow(flangeDist / (trackW * 0.42), 2.0)) * podEnabled;

                if (pinLocked < 0.5 && pinProg > 0.004) {
                    // 蓄力中：深邃凹槽暗底轨 + 高对比冰青→星金顺时针充能光弧 + 前沿白热彗星星标
                    float arcMask = (1.0 - smoothstep(pinProg - 0.014, pinProg + 0.004, cwU)) * smoothstep(0.0, 0.010, pinProg);
                    float uAlong = stSaturate(cwU / max(pinProg, 0.04));
                    vec3 arcCol = mix(vec3(0.10, 0.92, 1.00), vec3(1.00, 0.82, 0.34), stSafePow(uAlong, 1.35));

                    // 前沿彗星头位置精确计算，绘制针尖白热光核与微柔光晕
                    float headAng = 1.57079633 - pinProg * ST_TAU;
                    vec2 headPos = vec2(cos(headAng), sin(headAng)) * 0.978;
                    float headDist = length(podDelta - headPos);
                    float headCore = exp(-headDist * headDist * 260.0) * podEnabled;
                    float headHalo = exp(-headDist * headDist * 48.0) * podEnabled;

                    // 轻微压暗未充能槽道，让进度条边界一眼可读
                    glassCol *= (1.0 - trackGlow * (1.0 - arcMask) * 0.35);
                    glassCol += vec3(0.06, 0.28, 0.52) * (trackGlow * 0.22 * (1.0 - arcMask))
                              + arcCol * ((trackGlow * 0.72 + trackCore * 1.25) * arcMask)
                              + vec3(1.00, 0.94, 0.78) * (headCore * 1.45)
                              + vec3(0.32, 0.94, 1.00) * (headHalo * 0.55);
                } else if (pinLocked >= 0.5) {
                    // 已锁定：高级双色流动锁环（冰青 × 天文星金流转闭环）
                    float orbitPhase = 0.5 + 0.5 * cos(flangeAng * 2.0 - timeSec * 1.45);
                    vec3 lockCol = mix(vec3(0.18, 0.92, 1.00), vec3(1.00, 0.82, 0.36), orbitPhase * 0.64);
                    glassCol += lockCol * (trackGlow * 0.52 + trackCore * 0.86);
                }

                if (pinFlash > 0.005) {
                    float ringR = 0.978 + (1.0 - pinFlash) * 0.24;
                    float shock = exp(-pow((podR - ringR) / max(trackW * 1.65, 0.052), 2.0)) * pinFlash * podEnabled;
                    glassCol += mix(vec3(0.24, 0.94, 1.00), vec3(1.00, 0.84, 0.44), 0.42) * (shock * 1.20 + trackCore * pinFlash * 1.05);
                }
            }
        }
    }

    // 液态弯液面液颈柔和切伦科夫焦散流光
    if (neckFactor > 0.01) {
        float pulse = 0.82 + 0.18 * sin(timeSec * 2.0 - pPx.x * 0.035);
        glassCol += vec3(0.10, 0.74, 1.00) * (neckFactor * (1.0 - interiorMask * 0.45) * (0.075 + abs(waveH) * 0.09) * pulse);
    }

    // 7.5 Step 8.5：5+1「宇宙法则」液态玻璃光学表面奇观（克制护字对比度 × 倒角与波前电影级焦散，0% 粉紫）
    if (lawType > 0 && lawInten > 0.004) {
        vec3 lawCyan  = vec3(0.12, 0.92, 1.00);
        vec3 lawRoyal = vec3(0.16, 0.46, 1.00);
        vec3 lawWhite = vec3(0.95, 0.99, 1.00);
        vec3 lawGold  = vec3(1.00, 0.80, 0.36);
        float textSafe = mix(1.0, 0.58, interiorMask * (1.0 - podBlend));
        float lawAng = stSafeAtan(relLawPx.y, relLawPx.x);

        if (lawType == 1) {
            // Ⅰ. 曲率撕裂：阿库别瑞双极色散推进波（蓝移前缘 / 星金后缘）+ 芯片 6 瓣旋转焦散重力井漏斗环
            float tCurv = lawProg * 1.85;
            float rFront = (10.0 + tCurv * 235.0) * guiScale;
            float dr = distLawPx - rFront;
            float blueLead = exp(-pow((dr - 5.5 * guiScale) / max(7.2 * guiScale, 3.8), 2.0));
            float goldTrail = exp(-pow((dr + 8.5 * guiScale) / max(12.0 * guiScale, 5.5), 2.0));
            float wellR = (16.0 + 38.0 * smoothstep(0.0, 0.46, lawProg)) * guiScale;
            float lobes6 = 0.45 + 0.55 * cos(6.0 * lawAng - tCurv * 4.4);
            float wellRing = exp(-pow((distLawPx - wellR) / max(3.0 * guiScale, 1.8), 2.0)) * (0.45 + 0.55 * lobes6);
            // 内部螺旋度规细环（点题 SE4 重力井漏斗）
            float innerR = wellR * 0.58;
            float spiral = 0.50 + 0.50 * cos(3.0 * lawAng + distLawPx * 0.08 / guiScale - tCurv * 6.5);
            float innerWell = exp(-pow((distLawPx - innerR) / max(2.2 * guiScale, 1.5), 2.0)) * spiral * 0.72;
            float wellFade = (1.0 - smoothstep(0.55, 0.98, lawProg)) * smoothstep(0.0, 0.08, lawProg);
            glassCol += (lawCyan * (blueLead * 0.56 + (wellRing + innerWell) * wellFade * 0.62)
                       + lawGold * (goldTrail * 0.36 + wellRing * wellFade * 0.24 * lobes6)
                       + lawWhite * ((wellRing + innerWell * 0.5) * wellFade * 0.22)) * (lawInten * textSafe);
        } else if (lawType == 2) {
            // Ⅱ. 宇宙弦切：Kaiser-Stebbins 冷暖双极断层锋线 + 0.38s 中心同步裂开 < O > 闭合拓扑弦环！
            float tStr = lawProg * 1.65;
            vec2 sDir = normalize(LawOrigin.zw + vec2(1.0e-5, 0.0));
            vec2 sPerp = vec2(-sDir.y, sDir.x);
            float along = dot(relLawPx, sDir);
            float across = dot(relLawPx, sPerp);
            float absA = abs(across);
            float snapped = smoothstep(0.375, 0.41, tStr);
            float recoilGap = max(0.0, tStr - 0.38) * 540.0 * guiScale;
            float splitMask = mix(1.0, smoothstep(recoilGap - 14.0 * guiScale, recoilGap + 8.0 * guiScale, abs(along)), snapped);
            float holdFade = smoothstep(0.0, 0.08, tStr) * (1.0 - smoothstep(0.38, 0.80, tStr)) * splitMask;
            float seamCore = exp(-pow(absA / max(1.35 * guiScale, 0.95), 2.0)) * holdFade;
            float seamSide = exp(-absA / max(9.0 * guiScale, 4.5)) * holdFade;
            vec3 ksHue = (across >= 0.0) ? lawCyan : lawGold;
            glassCol += (lawWhite * (seamCore * 0.78) + ksHue * (seamSide * 0.36)) * mix(1.0, 0.72, interiorMask);

            if (tStr >= 0.37) {
                float st = tStr - 0.375;
                float snapEnv = smoothstep(0.0, 0.03, st) * exp(-st * 2.65);
                float rLoop = (14.0 + st * 290.0) * guiScale;
                float ellAng = stSafeAtan(across, along);
                float loopMod = rLoop * (1.0 + 0.14 * cos(2.0 * ellAng));
                float dLoop = abs(distLawPx - loopMod);
                float loopRing = exp(-pow(dLoop / max(2.4 * guiScale, 1.6), 2.0));
                float loopGlow = exp(-dLoop / max(10.0 * guiScale, 5.0)) * 0.35;
                glassCol += (lawWhite * (loopRing * 0.72) + mix(lawCyan, lawGold, 0.5 + 0.5 * sin(2.0 * ellAng)) * loopGlow)
                          * (snapEnv * textSafe);
            }
        } else if (lawType == 3) {
            // Ⅲ. 熵增蚀解 Round 2：有机域扭曲极细水晶冰脉（紧贴厚倒角与霜锋绽放、中心护字通透、100% 避让黑洞蓝宝石表镜！）
            float tEnt = lawProg * 2.10;
            float rFrost = smoothstep(0.0, 0.55, tEnt) * 360.0 * guiScale;
            float behindFrost = 1.0 - smoothstep(rFrost - 26.0 * guiScale, rFrost + 6.0 * guiScale, distLawPx);
            // 0.55s 碎裂瞬间闪白后迅速 0.16s 内瓦解消退，把舞台彻底让给四芒霜钻飞溅！
            float frostEnv = smoothstep(0.0, 0.09, tEnt) * (1.0 - smoothstep(0.54, 0.72, tEnt));
            float shatterFlash = exp(-pow((tEnt - 0.55) / 0.055, 2.0));
            float podClearMask = 1.0 - podDomeMask * 0.90;

            if (behindFrost * (frostEnv + shatterFlash) * podClearMask > 0.005) {
                vec2 iceUv = (pPx - ShapeRect[0].xy) / max(42.0 * guiScale, 24.0);
                float edgeA = evalOrganicFrostCracks(iceUv);
                float edgeB = evalOrganicFrostCracks(iceUv * 2.15 + vec2(3.7, -2.1));
                // 针尖般纤细的高级冰裂主脉与次级霜枝（杜绝粗重蜂窝网）
                float veinPrimary = exp(-pow(edgeA / 0.026, 2.0));
                float veinMicro = exp(-pow(edgeB / 0.022, 2.0)) * 0.42 * (1.0 - smoothstep(0.0, 0.22, edgeA));
                // 倒角边缘冰花最丰沛，中心文字区仅留 16% 优雅微霜丝，同时波前前沿自带一层晶莹霜锋
                vec2 panelNorm = abs((pPx - ShapeRect[0].xy) / max(ShapeRect[0].zw, vec2(16.0)));
                float rimBias = smoothstep(0.42, 0.96, max(panelNorm.x, panelNorm.y));
                float frontLip = exp(-pow((distLawPx - rFrost) / max(9.0 * guiScale, 4.5), 2.0)) * (1.0 - smoothstep(0.50, 0.60, tEnt));
                float frameWeight = (0.16 + 0.84 * max(1.0 - interiorMask, rimBias * 0.82) + frontLip * 0.72) * podClearMask;

                vec3 frostTintCol = mix(vec3(0.06, 0.34, 0.62), vec3(0.68, 0.95, 1.00), veinPrimary);
                glassCol = mix(glassCol, glassCol * vec3(0.76, 0.96, 1.15) + frostTintCol * 0.12, behindFrost * frostEnv * frameWeight * 0.52);
                glassCol += (mix(lawCyan, lawWhite, 0.68) * ((veinPrimary * 0.78 + veinMicro * 0.48) * (frostEnv + shatterFlash * 0.95) + frontLip * 0.65 * frostEnv))
                          * (behindFrost * frameWeight);
            }
            if (tEnt >= 0.53) {
                float st = tEnt - 0.55;
                float ringS = exp(-pow((distLawPx - max(st, 0.0) * 320.0 * guiScale) / max(5.5 * guiScale, 3.0), 2.0))
                            * smoothstep(-0.02, 0.03, st) * exp(-max(st, 0.0) * 3.0);
                glassCol += mix(lawCyan, lawWhite, 0.62) * (ringS * 0.58 * textSafe * podClearMask)
                          + evalEntropyFrostSparks(relLawPx / max(guiScale, 1.0), max(st, 0.0), lawSeed) * (0.65 + 0.35 * (1.0 - interiorMask)) * podClearMask;
            }
        } else if (lawType == 4) {
            // Ⅳ. 伽马霆爆 Round 2：0~0.24s 轨道十字锁点 → 0.24s 锐利星金×冰青双丝焦散弧斜掠（零糊白液颈！）
            float tGam = lawProg * 1.95;
            float aimEnv = smoothstep(0.0, 0.06, tGam) * (1.0 - smoothstep(0.24, 0.34, tGam));
            if (aimEnv > 0.005) {
                float aimRing = exp(-pow((distLawPx - mix(32.0, 9.0, stSaturate(tGam / 0.24)) * guiScale) / max(1.6 * guiScale, 1.0), 2.0));
                float aimCross = (exp(-abs(relLawPx.x) / (1.0 * guiScale) - abs(relLawPx.y) / (18.0 * guiScale))
                                + exp(-abs(relLawPx.y) / (1.0 * guiScale) - abs(relLawPx.x) / (18.0 * guiScale)));
                glassCol += mix(lawGold, lawWhite, 0.45) * ((aimRing + aimCross * 0.55) * aimEnv * 0.68);
            }
            if (tGam >= 0.22) {
                float st = tGam - 0.24;
                float sweepEnv = smoothstep(-0.02, 0.04, st) * exp(-max(st, 0.0) * 2.25);
                vec2 sweepDir = normalize(vec2(-0.76, -0.65));
                vec2 trOrigin = ShapeRect[0].xy + ShapeRect[0].zw;
                float proj = dot(pPx - trOrigin, sweepDir);
                float front = max(st, 0.0) * 520.0 * guiScale;
                // 双丝锐利星金×冰青焦散弧（彻底替代宽糊灰白雾）
                float arcGold = exp(-pow((proj - front) / max(11.0 * guiScale, 6.0), 2.0));
                float arcCyan = exp(-pow((proj - (front - 18.0 * guiScale)) / max(9.0 * guiScale, 5.0), 2.0));
                float bevelBoost = (0.45 + 0.52 * (1.0 - interiorMask) + neckFactor * 0.24) * (1.0 - podDomeMask * 0.65);
                glassCol += (lawGold * (arcGold * 0.58) + lawWhite * (arcGold * arcGold * 0.22) + lawCyan * (arcCyan * 0.42))
                          * (sweepEnv * bevelBoost);
            }
        } else if (lawType == 5) {
            // Ⅴ. 真空衰变·坍缩 Round 2：0~0.58s 液颈聚能；0.58s 与外域 1:1 同速（430*guiScale）的 6 波长纯深空棱镜重绘波横扫主面板！
            float tVac = lawProg * 2.60;
            if (tVac < 0.60) {
                float inEnv = smoothstep(0.0, 0.16, tVac) * (1.0 - smoothstep(0.46, 0.60, tVac));
                glassCol *= (1.0 - inEnv * 0.14 * (1.0 - podBlend));
                glassCol += mix(lawRoyal, lawGold, smoothstep(0.18, 0.45, tVac) * 0.65)
                          * ((neckFactor * 0.52 + (1.0 - interiorMask) * 0.24) * inEnv);
            }
            if (tVac >= 0.56) {
                float st = tVac - 0.58;
                float waveEnv = smoothstep(-0.02, 0.04, st) * exp(-max(st, 0.0) * 1.10);
                float rBase = max(st, 0.0) * 430.0 * guiScale;
                vec3 prismSum = vec3(0.0);
                for (int b = 0; b < 6; b++) {
                    float bf = float(b) / 5.0;
                    float rb = rBase - (bf - 0.5) * (24.0 * guiScale);
                    float band = exp(-pow((distLawPx - rb) / max(5.2 * guiScale, 2.8), 2.0));
                    vec3 bCol = (bf < 0.35) ? mix(vec3(0.06, 0.24, 0.96), lawCyan, bf / 0.35)
                              : ((bf < 0.70) ? mix(lawCyan, lawWhite, (bf - 0.35) / 0.35)
                                             : mix(lawWhite, lawGold, (bf - 0.70) / 0.30));
                    prismSum += bCol * (band * 0.38);
                }
                // 随重绘波在玻璃内腔残留星金×冰青荧光细尘，并沿厚倒角增亮
                float behindWave = exp(-abs(distLawPx - rBase) / max(22.0 * guiScale, 11.0));
                float dustGate = 0.5 + 0.5 * sin(lawAng * 22.0 + distLawPx * 0.06 / guiScale - st * 10.0);
                float neckAmplify = (1.0 + neckFactor * 0.38) * (1.0 - podDomeMask * 0.55);
                glassCol += (prismSum + mix(lawCyan, lawGold, dustGate) * (behindWave * 0.16))
                          * (waveEnv * mix(1.0, 0.72, interiorMask * (1.0 - podBlend)) * neckAmplify);
            }
        } else if (lawType == 6) {
            // 外部 SE/SA 通用共鸣：双环切伦科夫冰青焦散涟漪
            float r1 = (8.0 + lawProg * 195.0) * guiScale;
            float r2 = (2.0 + lawProg * 140.0) * guiScale;
            float c1 = exp(-pow((distLawPx - r1) / max(4.5 * guiScale, 2.5), 2.0));
            float c2 = exp(-pow((distLawPx - r2) / max(6.0 * guiScale, 3.0), 2.0)) * 0.55;
            glassCol += mix(lawCyan, lawWhite, 0.35) * ((c1 + c2) * lawInten * 0.45 * textSafe);
        }
    }

    // 8. Schlick 菲涅尔环境反射（采样 1/4 柔和反射图，真实掠过主面板、六芒星与黑洞蓝宝石表镜）
    float ndv = stSaturate(N.z);
    float fresnel = 0.042 + 0.958 * pow(1.0 - ndv, 4.0);
    vec2 uvScaleRefl = UvReflLimit.zw - UvReflLimit.xy;
    vec2 uvRefl = clamp(UvReflLimit.xy + (stSaturate2(texCoord) + N.xy * 0.068) * uvScaleRefl, UvReflLimit.xy, UvReflLimit.zw);
    vec3 envRefl = max(stSanitize(texture(Sampler2, uvRefl).rgb), vec3(0.0));
    float reflDamp = 1.0 - neckFactor * 0.38;
    glassCol += envRefl * (fresnel * (0.24 + 0.44 * (1.0 - interiorMask) + waveMag * 0.24) * reflDamp);

    // 9. 双光源锐利边缘高光丝带 + 弧面蓝宝石表镜增透弧光 + 极细 smin 轮廓线
    vec3 L1 = normalize(vec3(-0.66, 0.72, 0.42));
    vec3 L2 = normalize(vec3( 0.68, -0.66, 0.44));
    vec3 H1 = normalize(L1 + vec3(0.0, 0.0, 1.0));
    vec3 H2 = normalize(L2 + vec3(0.0, 0.0, 1.0));

    float specMask = (1.0 - interiorMask * 0.88) + waveMag * 0.32;
    float spec1 = pow(max(dot(N, H1), 0.0), 46.0) * specMask * reflDamp;
    float spec2 = pow(max(dot(N, H2), 0.0), 36.0) * specMask * reflDamp;

    if (podDomeMask > 0.01) {
        vec3 domeN = normalize(vec3(podDomeDelta * 0.34 + waveGrad * 0.25, 1.0));
        float domeSpec = pow(max(dot(domeN, H1), 0.0), 22.0);
        float crescent = smoothstep(0.52, 0.92, length(podDomeDelta))
            * smoothstep(0.15, 0.85, dot(normalize(podDomeDelta + vec2(1.0e-4)), normalize(vec2(-0.66, 0.72))));
        glassCol += vec3(0.55, 0.92, 1.00) * ((domeSpec * 0.11 + crescent * 0.12) * podDomeMask);
    }

    float rimPx = max(1.30 * guiScale, 1.30);
    float dRim = (-d - rimPx * 0.55) / rimPx;
    float rimWire = exp(-(dRim * dRim));
    float dirKey = stSaturate(dot(grad, normalize(vec2(-0.66, 0.72))) * 0.55 + 0.45);
    float dirGold = stSaturate(dot(grad, normalize(vec2(0.68, -0.66))) * 0.65 + 0.35);

    vec3 cyanRim = mix(vec3(0.24, 0.88, 1.00), vec3(0.95, 0.99, 1.00), dirKey * 0.75);
    vec3 goldRim = vec3(1.00, 0.80, 0.40);
    glassCol += cyanRim * (rimWire * (0.30 + 0.50 * dirKey) + spec1 * 0.64);
    glassCol += goldRim * (rimWire * dirGold * dirGold * (0.42 + PinMeta.y * 0.18) + spec2 * 0.56);

    // 沿整条 smin 双体轮廓缓慢巡游的 2 道丝绸液态流光脉冲（穿过液颈流转于主面板与黑洞观测舱之间）
    vec2 flowOrigin = ShapeRect[0].xy + vec2(ShapeRect[0].z * 0.18 * podBlend, 0.0);
    float rimOrbitAng = stSafeAtan(pPx.y - flowOrigin.y, pPx.x - flowOrigin.x);
    float flowWaveA = stSafePow(0.5 + 0.5 * cos(rimOrbitAng - timeSec * 0.72), 14.0);
    float flowWaveB = stSafePow(0.5 + 0.5 * cos(rimOrbitAng + timeSec * 0.54 + 2.1), 16.0);
    float rimGlowBand = exp(-pow((-d - bevelW * 0.18) / max(3.6 * guiScale, 3.0), 2.0));
    glassCol += vec3(0.48, 0.96, 1.00) * (flowWaveA * (rimWire * 0.78 + rimGlowBand * 0.24))
              + vec3(1.00, 0.84, 0.44) * (flowWaveB * (rimWire * 0.62 + rimGlowBand * 0.18));

    float dGroove = (-d - bevelW * 0.84) / max(0.80 * guiScale, 0.85);
    float innerGroove = exp(-(dGroove * dGroove)) * (1.0 - neckFactor * 0.85);
    glassCol += vec3(0.18, 0.76, 1.00) * (innerGroove * 0.075);

    // 10. 交互式鼠标跟随焦散微光
    float mouseRim = mouseGlow * (rimWire * 0.68 + (1.0 - interiorMask) * 0.22 + innerGroove * 0.16);
    glassCol += vec3(0.62, 0.95, 1.00) * mouseRim;

    // 11. 柔和高光肩部压缩 + 1/255 蓝噪三角抖动 + 1px 亚像素 AA 混合外阴影
    vec3 softGlass = glassCol / (vec3(1.0) + max(glassCol - vec3(0.76), vec3(0.0)) * 0.78);
    vec3 ditheredGlass = stDither8Blue(stSaturate3(softGlass), Sampler4, gl_FragCoord.xy, 0.0);
    float glassAlpha = 1.0 - smoothstep(-0.75, 0.75, d);

    float outAlpha = glassAlpha + extAlpha * (1.0 - glassAlpha);
    vec3 outRgb = (outAlpha > 1.0e-4)
        ? (ditheredGlass * glassAlpha + extRgb * extAlpha * (1.0 - glassAlpha)) / outAlpha
        : vec3(0.0);

    fragColor = vec4(stSaturate3(outRgb), stSaturate(outAlpha * masterAlpha));
}
