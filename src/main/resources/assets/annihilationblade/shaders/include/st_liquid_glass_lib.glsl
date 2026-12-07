// 物理液态玻璃超椭圆 smin 距离场、12 槽水波纹与熵增冰晶裂纹库（Step 9.2 自 st_liquid_glass.fsh 拆出，位于主着色器 uniform/in/out 声明之后原位引入）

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

