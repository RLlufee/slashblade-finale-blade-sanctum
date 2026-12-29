#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// 魔龙夜陨刀体 3.0 主体 PBR 片元着色器（passMode 0=常规实体与GUI / 2=光影包延迟线性预乘本体）
// 纹理映射：Sampler0=2048 RGBA Albedo, Sampler1=Overlay或R32F深度, Sampler3=1024 NHR, Sampler4=1024 EMK, Sampler5=512 图标封印魔龙首
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
uniform sampler2D Sampler4;
uniform sampler2D Sampler5;
uniform sampler3D Noise3D; // GL_TEXTURE12 64^3 体积噪声

uniform mat4 InvViewRot;
uniform vec4 ColorModulator;
uniform float StTime;
uniform vec4 BladeConfig; // x=mode(0刃身, 1逆鳞/锁链, 2刀鞘, 3物品图标), y=pomSteps, z=isGui(>0.5), w=passMode(0正常, 2延迟线性本体)
uniform vec4 BladeMeta;   // x=energyScale, y=swingMomentum(0..1), z=hasPbrMaps(>0.5), w=firstPerson(>0.5)
uniform vec4 BladePhase;  // x=formProgress(0一态, 0.5二态, 1三态), y=pulseEnergy(0..1), z=spineLiftNorm(0..1), w=hasNoise3D(>0.5)
uniform vec4 BladeLight;  // xy=延迟光照UV, z=启用自定义光照, w=图标封印龙首纹理就绪(>0.5)
uniform vec4 SpineLiftC;  // x=逆鳞8位移, y=chainBurst01, z=chainHeat01, w=gpuAnimEnable

in vec4 vPartInfo; // x=partCode(0主体/鞘, 1逆鳞, 2锁链), y=segIndex, z=单节逆鳞抬升比或锁链序号, w=chainAlpha
in vec2 texCoord0;
in vec3 vViewPos;
in vec3 vViewNormal;
in vec3 vLight;
in float vViewDist;

out vec4 fragColor;

float ggxD(float ndh, float a2) {
    float d = ndh * ndh * (a2 - 1.0) + 1.0;
    return a2 / max(3.14159265 * d * d, 1.0e-4);
}

float schlickG1(float ndx, float k) {
    return ndx / max(ndx * (1.0 - k) + k, 1.0e-4);
}

float nfBladeHash21(vec2 p) {
    p = mod(p, 4096.0);
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec2 nfBladeHash22(vec2 p) {
    return vec2(nfBladeHash21(p), nfBladeHash21(p + vec2(19.31, 43.17)));
}

float nfBladeVnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = nfBladeHash21(i);
    float b = nfBladeHash21(i + vec2(1.0, 0.0));
    float c = nfBladeHash21(i + vec2(0.0, 1.0));
    float d = nfBladeHash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float nfBladeFbm(vec2 p) {
    float v = 0.0;
    float amp = 0.5;
    for (int i = 0; i < 3; i++) {
        v += amp * nfBladeVnoise(p);
        p = p * 2.03 + vec2(7.13, 3.71);
        amp *= 0.5;
    }
    return v;
}

// 刀身内部 8 芒棱光十字星芒（含主十字针锋、45° 副芒与每格色相分离）
vec3 nfBladeStarburstLayer(vec2 p, float cellSize, float density, float t, float seed, vec3 colA, vec3 colB) {
    vec2 scaled = p / cellSize;
    vec2 baseCell = floor(scaled);
    vec3 acc = vec3(0.0);
    for (int yy = -1; yy <= 1; yy++) {
        for (int xx = -1; xx <= 1; xx++) {
            vec2 c = baseCell + vec2(float(xx), float(yy));
            float h = nfBladeHash21(c + vec2(seed * 13.7, 9.1));
            if (h > density) {
                continue;
            }
            vec2 rnd = nfBladeHash22(c + vec2(seed * 5.3, 21.7));
            vec2 dv = (scaled - (c + vec2(0.20) + vec2(0.60) * rnd)) * cellSize;
            float sz = cellSize * (0.34 + 0.34 * nfBladeHash21(c + vec2(4.1, 17.3)));
            float ang = t * (0.35 + 0.45 * h) * (h > density * 0.5 ? 1.0 : -1.0) + h * 6.28318;
            float ca = cos(ang);
            float sa = sin(ang);
            vec2 rp = vec2(ca * dv.x - sa * dv.y, sa * dv.x + ca * dv.y);

            float core = exp(-dot(dv, dv) / max(sz * sz * 0.038, 1.0e-5));
            float mainCross = exp(-abs(rp.x) / max(sz * 0.055, 1.0e-4)) * exp(-abs(rp.y) / max(sz * 0.72, 1.0e-4))
                            + exp(-abs(rp.y) / max(sz * 0.055, 1.0e-4)) * exp(-abs(rp.x) / max(sz * 0.72, 1.0e-4));
            vec2 dp = vec2(rp.x + rp.y, rp.x - rp.y) * 0.70710678;
            float diagCross = (exp(-abs(dp.x) / max(sz * 0.065, 1.0e-4)) * exp(-abs(dp.y) / max(sz * 0.46, 1.0e-4))
                            +  exp(-abs(dp.y) / max(sz * 0.065, 1.0e-4)) * exp(-abs(dp.x) / max(sz * 0.46, 1.0e-4))) * 0.55;
            float tw = stSafePow(0.5 + 0.5 * sin(t * (2.6 + 4.0 * h) + h * 53.0), 2.2);
            float hueSel = nfBladeHash21(c + vec2(37.1, seed * 7.9));
            vec3 starTint = mix(colA, colB, step(0.48, hueSel));
            vec3 hiCore = mix(starTint, vec3(1.65, 1.85, 2.20), 0.42);
            acc += (starTint * (mainCross * 0.92 + diagCross) + hiCore * (core * 1.15)) * tw;
        }
    }
    return acc;
}

// 物品图标中心磨砂玻璃放射状裂纹（7 条非等距锯齿放射裂纹 + 2 圈不规则应力环裂）
float nfIconGlassShatter(vec2 p, float fullBreak) {
    float r = length(p);
    float ang = stSafeAtan(p.y, p.x);
    float jag = (stNoise3(vec3(p * 14.0, 2.3)) - 0.5) * 0.14 + (stNoise3(vec3(p * 32.0, 5.1)) - 0.5) * 0.05;
    float rayMin = 10.0;
    float rayAngles[7] = float[7](-2.62, -1.78, -0.94, -0.18, 0.72, 1.54, 2.36);
    for (int i = 0; i < 7; i++) {
        float da = abs(atan(sin(ang - rayAngles[i] + jag), cos(ang - rayAngles[i] + jag)));
        float arcDist = da * max(r, 0.05);
        rayMin = min(rayMin, arcDist);
    }
    float radialCrack = (1.0 - smoothstep(0.003, 0.011, rayMin)) * smoothstep(0.04, 0.14, r);

    float polyWarp = (stNoise3(vec3(cos(ang) * 2.6, sin(ang) * 2.6, 4.1)) - 0.5) * 0.09;
    float ring1 = 1.0 - smoothstep(0.003, 0.010, abs(r + polyWarp - 0.24));
    float ring2 = 1.0 - smoothstep(0.003, 0.010, abs(r - polyWarp * 0.8 - 0.37));
    float rings = max(ring1 * 0.85, ring2 * 0.70) * smoothstep(0.15, 0.85, fullBreak);

    return stSaturate(max(radialCrack * (0.45 + 0.55 * fullBreak), rings));
}

// 物品图标玻璃表层重型锻铁扣环锁链（返回 vec4(mask, bevelLight, forgeHeat, glassShadow)）
vec4 nfIconSealChain(vec2 p, vec2 a, vec2 b, float sag, float linkPitch, float linkW, float snapGap, float heatBoost) {
    vec2 ab = b - a;
    float len = length(ab);
    vec2 dir = ab / max(len, 1.0e-4);
    vec2 nrm = vec2(-dir.y, dir.x);
    vec2 rel = p - a;
    float s = dot(rel, dir);
    float u = s / max(len, 1.0e-4);
    if (u < -0.02 || u > 1.02) {
        return vec4(0.0);
    }
    float curve = sag * 4.0 * u * (1.0 - u);
    float dCenter = abs(u - 0.5);
    float snapMask = smoothstep(snapGap * 0.5 - 0.022, snapGap * 0.5 + 0.022, dCenter);
    float snapHeat = exp(-pow((dCenter - snapGap * 0.5) / 0.09, 2.0)) * step(0.01, snapGap) * heatBoost;

    float t = dot(rel, nrm) - curve;
    float shadowT = t + 0.026;
    float shadow = exp(-pow(shadowT / (linkW * 1.45), 2.0)) * snapMask * 0.78;

    float phase = s / linkPitch;
    float cell = floor(phase);
    float localX = (fract(phase) - 0.5) * linkPitch;
    float isFlat = mod(cell, 2.0);

    float distLink;
    float bevelLight;
    if (isFlat < 0.5) {
        vec2 q = vec2(localX / (linkPitch * 0.64), t / linkW);
        float e = abs(length(q) - 0.70) * linkW;
        distLink = e - linkW * 0.34;
        float tubeProfile = stSaturate(1.0 - e / max(linkW * 0.38, 1.0e-4));
        bevelLight = stSafePow(tubeProfile, 1.35) * (0.55 + 0.45 * stSaturate(-t / max(linkW, 1.0e-4) * 0.6 + 0.5));
    } else {
        vec2 q = vec2(max(abs(localX) - linkPitch * 0.46, 0.0), t);
        distLink = length(q) - linkW * 0.38;
        float rodProfile = stSaturate(1.0 - abs(t) / max(linkW * 0.40, 1.0e-4));
        bevelLight = stSafePow(rodProfile, 1.25) * 1.15;
    }

    float aa = 0.0045;
    float mask = (1.0 - smoothstep(-aa, aa, distLink)) * snapMask;
    float darkOutline = (1.0 - smoothstep(0.0, 0.014, distLink)) * (1.0 - mask) * snapMask;
    return vec4(mask, bevelLight, snapHeat, max(shadow, darkOutline * 0.85));
}

vec3 fresnelSchlick(float vdh, vec3 f0) {
    float p = stSafePow(1.0 - stSaturate(vdh), 5.0);
    return f0 + (vec3(1.0) - f0) * p;
}

void main() {
    // 在动态分支前计算屏幕偏导与基础纹理采样，避免 OpenGL 3.2 Core 未定义行为并保留硬件 Mipmap/各向异性过滤
    vec2 uv = clamp(texCoord0, vec2(0.0005), vec2(0.9995));
    vec3 dPdx = dFdx(vViewPos);
    vec3 dPdy = dFdy(vViewPos);
    vec2 dUvDx = dFdx(uv);
    vec2 dUvDy = dFdy(uv);

    vec4 albedoSample = textureGrad(Sampler0, uv, dUvDx, dUvDy);
    vec4 nhrBase = (BladeMeta.z > 0.5) ? textureGrad(Sampler3, uv, dUvDx, dUvDy) : vec4(0.5, 0.5, 0.5, 0.46);
    vec4 emkBase = (BladeMeta.z > 0.5) ? textureGrad(Sampler4, uv, dUvDx, dUvDy) : vec4(0.0, 0.0, 0.0, 0.35);

    // 统一在 UV 空间采样体积噪声，保证 passMode=0(世界/视图空间顶点) 与 passMode=1/2(OBJ 静态 VBO) 频谱一致
    vec3 nSampleP = vec3(uv.x * 5.2 - StTime * 0.34, uv.y * 5.2 + StTime * 0.14, StTime * 0.18);
    vec4 volN = (BladePhase.w > 0.5)
        ? textureLod(Noise3D, nSampleP, 0.0)
        : vec4(stNoise3(nSampleP * 3.0), stNoise3(nSampleP * 5.2 + vec3(2.1)), 0.5, 0.5);

    float chainAlpha = stSaturate(vPartInfo.w);
    if (chainAlpha <= 0.015) {
        discard;
    }

    bool isGui = BladeConfig.z > 0.5;
    bool isDeferredBody = BladeConfig.w > 1.5;
    float form = stSaturate(BladePhase.x);
    float momentum = stSaturate(BladeMeta.y);
    float pulse = stSaturate(BladePhase.y);
    float partCode = vPartInfo.x;
    bool isSpine = (partCode > 0.5 && partCode < 1.5);
    bool isChain = (partCode > 1.5 && partCode < 2.5);

    if (isDeferredBody) {
        ivec2 depthDim = textureSize(Sampler1, 0);
        ivec2 px = clamp(ivec2(gl_FragCoord.xy), ivec2(0), depthDim - ivec2(1));
        float sceneDepth = texelFetch(Sampler1, px, 0).r;
        if (sceneDepth < 0.99995 && gl_FragCoord.z > sceneDepth + 0.000002) {
            discard;
        }
    }

    // 物品栏与掉落物 45° 内菱形手绘深渊星穹与暗刻古龙星仪底板（已合入 nightfall_dragon.png 左下象限 (0.25, 0.75) +/- 0.232）
    // 保留手绘星云笔触、四方位破碎晶体裂隙与古龙星仪细线，按三态独立调色并施加细微呼吸扫光，直抵拔刀剑原生青紫边框内沿
    bool isItemIcon = (BladeConfig.x > 2.5);
    if (isItemIcon && uv.x < 0.505 && uv.y > 0.50) {
        vec2 dUv = (uv - vec2(0.25, 0.75)) / 0.232;
        float diamondR = abs(dUv.x) + abs(dUv.y);
        // 仅在最外边缘柔和收暗以衔接地平青紫菱形框，不裁切四尖角手绘晶体裂隙
        float edgeRecess = mix(1.0, 0.48, smoothstep(0.88, 1.03, diamondR));

        // GUI 下轻度收紧偏导尺度保留 1024px 手绘星仪细线与微星尘清晰度
        vec4 bgTex = textureGrad(Sampler0, uv, dUvDx * (isGui ? 0.55 : 1.0), dUvDy * (isGui ? 0.55 : 1.0));
        vec3 iconLin = stSrgbToLinear(bgTex.rgb);
        float maxLinIcon = max(iconLin.r, max(iconLin.g, iconLin.b));
        float lumaIcon = dot(iconLin, vec3(0.2126, 0.7152, 0.0722));
        float satIcon = maxLinIcon - min(iconLin.r, min(iconLin.g, iconLin.b));

        // 依据手绘明度分层分离：深黑曜涡心 / 暗星云雾 / 细星仪圆弧与刻度 / 四角高光晶体裂隙核
        float mistMask = smoothstep(0.008, 0.095, maxLinIcon) * (1.0 - smoothstep(0.14, 0.36, maxLinIcon));
        float etchMask = smoothstep(0.050, 0.240, maxLinIcon);
        float riftCore = smoothstep(0.220, 0.680, maxLinIcon);
        float silverLine = etchMask * (1.0 - smoothstep(0.035, 0.14, satIcon));

        // 星仪高速扫光与四方位晶体脉动
        float ang = stSafeAtan(dUv.y, dUv.x);
        float riftPulse = 0.80 + 0.28 * sin(StTime * 3.8 - length(dUv) * 5.2 + cos(ang * 4.0) * 0.75);
        float arcSweep = stSafePow(0.5 + 0.5 * sin((dUv.x - dUv.y) * 3.4 - StTime * 3.4), 6.0) * etchMask;

        float t12 = smoothstep(0.14, 0.46, form);
        float t23 = smoothstep(0.54, 0.86, form);

        // 一态（封龙·沉渊）：保留手绘寒夜黑曜靛紫星穹与冷银星仪细线，强化四方位渊紫晶裂呼吸（不含暖金）
        vec3 f1Icon = iconLin * vec3(0.84, 0.82, 1.12) * 0.90
                    + vec3(0.28, 0.05, 1.02) * (riftCore * 0.44 * riftPulse)
                    + vec3(0.46, 0.56, 1.15) * (arcSweep * 0.24);

        // 二态（燃金·破封）：涡心保持冷炭黑曜，暗星云转暗绯炭烟，手绘星仪细线与四角破碎晶裂转为炽燃熔金
        vec3 f2Void = vec3(0.004, 0.003, 0.006);
        vec3 f2Smoke = vec3(0.16, 0.024, 0.012) * mistMask * (0.55 + 2.8 * lumaIcon);
        vec3 f2Etch = vec3(1.08, 0.36, 0.014) * (etchMask * (0.28 + 1.35 * maxLinIcon));
        vec3 f2Core = vec3(2.15, 0.84, 0.035) * (riftCore * 0.68 * riftPulse);
        vec3 f2Icon = f2Void + f2Smoke + f2Etch + f2Core + vec3(1.85, 0.72, 0.04) * (arcSweep * 0.26);

        // 三态（万界永夜·终焉）：深帝王紫星穹为主，细银星仪圆弧镀上古金细纹，四角裂隙维持深紫晶核配古金尖锋
        vec3 f3Base = iconLin * vec3(1.04, 0.62, 1.24) * 0.88;
        vec3 f3GoldArc = vec3(1.22, 0.56, 0.025) * (silverLine * (0.34 + 1.10 * maxLinIcon));
        vec3 f3Icon = mix(f3Base, f3GoldArc, silverLine * 0.72)
                    + vec3(0.46, 0.06, 1.28) * (riftCore * 0.52 * riftPulse)
                    + vec3(1.65, 0.86, 0.06) * (arcSweep * 0.28);

        vec3 finalIcon = mix(mix(f1Icon, f2Icon, t12), f3Icon, t23) * edgeRecess;

        // 中心暗腔三层封印叠加：底层漆黑深渊 -> 中层 13 点磨砂模糊正向魔龙首 -> 表层烟熏琉璃玻璃反光/放射碎裂与重型锻铁锁链
        float portalR = length(dUv);
        float glassRadius = 0.485;
        if (portalR < glassRadius + 0.025) {
            float inGlass = 1.0 - smoothstep(glassRadius - 0.035, glassRadius + 0.005, portalR);
            float frostNoiseA = stNoise3(vec3(dUv * 42.0, 1.7));
            float frostNoiseB = stNoise3(vec3(dUv * 92.0 + vec2(4.1, -2.3), 3.3));
            float frostGrain = frostNoiseA * 0.56 + frostNoiseB * 0.44;

            float f1Cracks = nfIconGlassShatter(dUv, 0.22) * smoothstep(0.20, 0.45, portalR);
            float f2Cracks = nfIconGlassShatter(dUv, 1.00) * (1.0 - smoothstep(0.42, 0.48, portalR));
            float f3HoleField = portalR + (frostNoiseA - 0.5) * 0.16;
            float f3GlassShard = smoothstep(0.23, 0.34, f3HoleField);
            float glassCoverage = mix(1.0, f3GlassShard, t23);
            float f3ShardEdge = smoothstep(0.014, 0.0, abs(f3HoleField - 0.28)) * t23;

            // SlashBlade 贴图 V 轴向下递增，与 PNG 像素行一致，dUv.y 直接正向映射保持魔龙首正立
            vec2 dragonUv = vec2(dUv.x, dUv.y - 0.015) / (2.0 * 0.535) + vec2(0.5);
            float baseBlur = mix(mix(0.021, 0.013, t12), 0.005, t23);
            float localBlur = mix(0.004, max(baseBlur, 0.016), glassCoverage);
            vec2 frostRefract = (vec2(frostNoiseA, frostNoiseB) - vec2(0.5)) * (localBlur * 0.65);

            vec4 dSum = vec4(0.0);
            float wSum = 0.0;
            vec2 taps[13] = vec2[13](
                vec2(0.0, 0.0),
                vec2( 0.48,  0.18), vec2(-0.48, -0.18), vec2(-0.18,  0.48), vec2( 0.18, -0.48),
                vec2( 0.92,  0.34), vec2(-0.92, -0.34), vec2(-0.34,  0.92), vec2( 0.34, -0.92),
                vec2( 0.68, -0.72), vec2(-0.68,  0.72), vec2( 0.72,  0.68), vec2(-0.72, -0.68)
            );
            float weights[13] = float[13](
                1.8, 1.1, 1.1, 1.1, 1.1, 0.60, 0.60, 0.60, 0.60, 0.60, 0.60, 0.60, 0.60
            );
            float hasSealTex = step(0.5, BladeLight.w);
            for (int ti = 0; ti < 13; ti++) {
                vec2 suv = dragonUv + frostRefract + taps[ti] * localBlur;
                float inBox = step(0.01, suv.x) * step(suv.x, 0.99) * step(0.01, suv.y) * step(suv.y, 0.99);
                vec4 ds = textureLod(Sampler5, clamp(suv, vec2(0.005), vec2(0.995)), 0.0) * (inBox * hasSealTex);
                dSum += ds * weights[ti];
                wSum += weights[ti];
            }
            vec4 dAvg = dSum / max(wSum, 1.0e-4);
            float dAlpha = dAvg.a * (1.0 - smoothstep(0.36, 0.475, portalR));
            vec3 dLin = stSrgbToLinear(dAvg.rgb);
            float dMaxC = max(dAvg.r, max(dAvg.g, dAvg.b));
            float dLuma = dot(dLin, vec3(0.2126, 0.7152, 0.0722));
            float dMaxLin = max(dLin.r, max(dLin.g, dLin.b));
            float dWarmGold = smoothstep(0.02, 0.14, dAvg.r - dAvg.b)
                            * smoothstep(0.01, 0.10, dAvg.g - dAvg.b * 0.78)
                            * smoothstep(0.06, 0.34, dMaxC);
            float dEyePurple = smoothstep(0.05, 0.16, dAvg.b - dAvg.g * 0.80)
                             * smoothstep(0.20, 0.72, dMaxC) * (1.0 - dWarmGold);

            vec3 dF1 = mix(dLin, vec3(0.55, 0.54, 0.86) * max(dLuma, dMaxLin * 0.48), dWarmGold * 0.96) * 0.62
                     + vec3(0.55, 0.08, 1.85) * (dEyePurple * 0.72);
            vec3 dF2Base = mix(dLin * vec3(0.70, 0.62, 0.74), vec3(1.25, 0.58, 0.03) * (0.30 + 0.76 * dMaxLin), stSaturate(dWarmGold + dEyePurple));
            vec3 dF2 = dF2Base * 0.60 + vec3(2.15, 0.84, 0.04) * (dEyePurple * 0.75);
            vec3 dF3 = dLin * mix(vec3(0.86, 0.80, 1.10), vec3(1.38, 0.88, 0.24), dWarmGold * 0.88) * 0.68
                     + vec3(0.68, 0.08, 1.95) * (dEyePurple * 0.78);
            vec3 dragonCol = mix(mix(dF1, dF2, t12), dF3, t23);

            finalIcon = mix(finalIcon, finalIcon * 0.22 + dragonCol, dAlpha * inGlass);

            // 烟熏磨砂琉璃表层：双道斜切玻璃反光 + 微磨砂晶粒 + 圆形玻璃细倒角框 + 三态放射碎裂纹
            float glassTintMask = inGlass * glassCoverage;
            float frostSparkle = stSafePow(frostGrain, 3.2) * glassTintMask;
            float sheenCoord = dUv.x * 0.72 + dUv.y * 0.69;
            float mainSheen = smoothstep(0.06, 0.095, sheenCoord) * (1.0 - smoothstep(0.16, 0.24, sheenCoord));
            float subSheen = smoothstep(-0.24, -0.215, sheenCoord) * (1.0 - smoothstep(-0.18, -0.14, sheenCoord)) * 0.65;
            float glassSheen = (mainSheen + subSheen) * (0.48 + 0.85 * frostGrain) * glassTintMask;
            vec3 glassSpecCol = mix(mix(vec3(0.42, 0.50, 0.88), vec3(0.75, 0.48, 0.20), t12), vec3(0.56, 0.36, 0.92), t23);
            finalIcon += glassSpecCol * (glassSheen * 0.16 + frostSparkle * 0.06);

            float subtleRim = exp(-pow((portalR - 0.468) / 0.006, 2.0)) * (0.28 + 0.72 * stSaturate((-dUv.x + dUv.y) * 1.4));
            finalIcon += glassSpecCol * (subtleRim * 0.26 * glassCoverage);

            vec3 f1CrackCol = vec3(0.46, 0.58, 1.05) * (f1Cracks * (1.0 - t12) * 0.32);
            vec3 f2CrackCol = vec3(2.35, 0.92, 0.04) * (f2Cracks * t12 * (1.0 - t23) * 0.78);
            vec3 f3ShardCol = vec3(0.95, 0.68, 1.55) * (f3ShardEdge * 0.65) + vec3(1.65, 0.84, 0.08) * (f2Cracks * glassCoverage * t23 * 0.36);
            finalIcon += (f1CrackCol + f2CrackCol + f3ShardCol) * inGlass;

            // 玻璃表层重型锻铁封龙锁链（一态紧锁 / 二态中段崩断发红 / 三态外缘断链残桩）
            float chainGap = mix(mix(0.0, 0.36, t12), 0.68, t23);
            float chainHeat = t12 * (1.0 - t23);
            vec4 ch1 = nfIconSealChain(dUv, vec2(-0.46,  0.23), vec2( 0.46,  0.23), -0.065, 0.132, 0.044, chainGap, chainHeat);
            vec4 ch2 = nfIconSealChain(dUv, vec2(-0.46, -0.23), vec2( 0.46, -0.23),  0.065, 0.132, 0.044, chainGap, chainHeat);
            vec4 ch3 = nfIconSealChain(dUv, vec2(-0.07,  0.46), vec2( 0.07, -0.46),  0.025, 0.132, 0.042, chainGap * 1.05, chainHeat);

            float chainShadow = stSaturate(max(ch1.w, max(ch2.w, ch3.w))) * inGlass;
            float chainMask = stSaturate(max(ch1.x, max(ch2.x, ch3.x))) * inGlass;
            float chainSpec = max(ch1.y * ch1.x, max(ch2.y * ch2.x, ch3.y * ch3.x));
            float chainHot  = max(ch1.z * ch1.x, max(ch2.z * ch2.x, ch3.z * ch3.x));

            finalIcon *= (1.0 - chainShadow * 0.72);
            vec3 ironBase = vec3(0.042, 0.046, 0.072) + vec3(0.46, 0.52, 0.72) * stSafePow(chainSpec, 1.3);
            ironBase += vec3(2.45, 0.68, 0.03) * (chainHot * 1.05);
            finalIcon = mix(finalIcon, ironBase, chainMask * 0.96);
        }

        if (isDeferredBody) {
            vec3 litIcon = finalIcon * max(vLight, vec3(0.24));
            fragColor = vec4(stSanitize(litIcon), 1.0);
        } else {
            vec3 outSrgb = stLinearToSrgb(stAgxToneMap(finalIcon * (isGui ? vec3(1.0) : max(vLight, vec3(0.26)))));
            fragColor = vec4(stSanitize(outSrgb), 1.0) * ColorModulator;
        }
        return;
    }

    if (albedoSample.a < 0.08) {
        discard;
    }

    // 构造视图空间 UV 对齐切线正交基（SlashBlade V 轴向下递增，故副切线 B 指向图像下方）
    float vnLen2 = dot(vViewNormal, vViewNormal);
    vec3 N = (vnLen2 > 1.0e-8) ? (vViewNormal * inversesqrt(vnLen2)) : vec3(0.0, 0.0, 1.0);
    float vpLen2 = dot(vViewPos, vViewPos);
    vec3 V = isGui ? vec3(0.0, 0.0, 1.0) : ((vpLen2 > 1.0e-8) ? (-vViewPos * inversesqrt(vpLen2)) : vec3(0.0, 0.0, 1.0));
    float detUv = dUvDx.x * dUvDy.y - dUvDx.y * dUvDy.x;
    vec3 T;
    vec3 B;
    if (abs(detUv) > 1.0e-8) {
        float invDet = 1.0 / detUv;
        vec3 rawT = (dPdx * dUvDy.y - dPdy * dUvDx.y) * invDet;
        vec3 rawB = (-dPdx * dUvDy.x + dPdy * dUvDx.x) * invDet;
        rawT = rawT - N * dot(rawT, N);
        float tLen2 = dot(rawT, rawT);
        T = (tLen2 > 1.0e-8) ? (rawT * inversesqrt(tLen2)) : normalize(cross(abs(N.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0), N));
        vec3 orthoB = cross(N, T);
        B = (dot(orthoB, rawB) < 0.0) ? -orthoB : orthoB;
    } else {
        vec3 upRef = (abs(N.y) < 0.9) ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
        T = normalize(cross(upRef, N));
        B = cross(N, T);
    }

    // 3 步轻量高度视差（POM），增强刀刃大马士革槽与刀鞘下陷符文槽纵深
    vec2 sampleUv = uv;
    if (!isGui && !isChain && BladeMeta.z > 0.5 && BladeConfig.y >= 2.0) {
        vec3 vTan = vec3(dot(V, T), dot(V, B), max(dot(V, N), 0.32));
        vec2 pStep = (vTan.xy / vTan.z) * 0.0020;
        float h0 = nhrBase.b;
        vec2 uv1 = clamp(uv - pStep * (1.0 - h0), vec2(0.0005), vec2(0.9995));
        float h1 = textureGrad(Sampler3, uv1, dUvDx, dUvDy).b;
        vec2 uv2 = clamp(uv - pStep * (1.0 - 0.5 * (h0 + h1)), vec2(0.0005), vec2(0.9995));
        sampleUv = mix(uv, uv2, 0.65);
    }

    // 识别 GUI 图标与 Tooltip 徽章中的 3D 刀鞘主体（排除外圈 3D 菱形斜面框 uv≈(0.422,0.220)），区分前景主刀与后景刀鞘
    bool isIconOuterFrame = isItemIcon && uv.x > 0.417 && uv.x < 0.427 && uv.y > 0.215 && uv.y < 0.226;
    bool isIconHeroSword = isGui && !isIconOuterFrame;
    bool isSheathMode = (BladeConfig.x > 1.5 && BladeConfig.x < 2.5);
    float iconFrontBlade = isItemIcon ? stSaturate(vPartInfo.z) : (isSheathMode ? 0.0 : 1.0);
    float gradScale = isIconHeroSword ? 0.48 : 1.0;

    vec4 albTex = textureGrad(Sampler0, sampleUv, dUvDx * gradScale, dUvDy * gradScale);
    vec4 nhr = (BladeMeta.z > 0.5) ? textureGrad(Sampler3, sampleUv, dUvDx * gradScale, dUvDy * gradScale) : nhrBase;
    vec4 emk = (BladeMeta.z > 0.5) ? textureGrad(Sampler4, sampleUv, dUvDx * gradScale, dUvDy * gradScale) : emkBase;

    // 解码 OpenGL +Y 切线空间法线；因 B 指向图像 +y_down，故取 -ny 对齐向上轴
    vec2 nXY = (nhr.rg * 2.0 - vec2(1.0)) * (isGui ? 0.65 : 1.08);
    float nZ = sqrt(max(1.0 - dot(nXY, nXY), 0.04));
    vec3 mappedN = normalize(T * nXY.x - B * nXY.y + N * nZ);

    // 分离材质掩码：8 切面紫晶核 vs 11% 冷月寒锋线 vs 燃脉/铭文槽 vs 黑曜锻钢基底
    float emitBase = emk.r;
    float veinMask = emk.g;
    float crystalMask = emk.b * smoothstep(0.15, 0.55, max(emitBase, veinMask));
    float bladeEdgeMask = emk.b * (1.0 - crystalMask);
    float veinNonCrystal = veinMask * (1.0 - crystalMask);
    float emitNonCrystal = emitBase * (1.0 - crystalMask);
    float metalness = clamp(emk.a * (isChain ? 1.15 : 0.98), 0.10, 0.98);
    float roughness = clamp(nhr.a * (isChain ? 0.68 : 0.90), 0.14, 0.86);
    roughness = mix(roughness, 0.15, bladeEdgeMask * 0.78);
    roughness = mix(roughness, 0.12, crystalMask * 0.84);

    // 用 2048px 线性峰值通道 maxLin 测量 8 切面紫晶明暗与 2K 铭文锐度，避免 Rec.709 亮度低估纯紫通道
    vec3 rawAlbedoLin = stSrgbToLinear(albTex.rgb);
    float maxLin = max(rawAlbedoLin.r, max(rawAlbedoLin.g, rawAlbedoLin.b));
    // GUI 小图标下 Mipmap 会摊低细符文峰值，放宽符文门控避免 36px/54px 快捷栏中符文熄灭或二态漏转金
    float runeSharpMacro = smoothstep(0.035, 0.24, maxLin);
    float runeSharp = isIconHeroSword ? mix(runeSharpMacro, 1.0, 0.85) : runeSharpMacro;
    float crystalFacet = mix(isIconHeroSword ? 0.22 : 0.06, 1.48, stSafePow(smoothstep(0.04, 0.72, maxLin), isIconHeroSword ? 1.05 : 1.32));

    // 三态过渡权重：一->二态使用噪声推进燃金火线，避免紫+金直接 RGB 线性混合出肉粉色中间帧
    float t12Raw = smoothstep(0.10, 0.48, form);
    float t23 = smoothstep(0.54, 0.88, form);
    float f12Wave = smoothstep(0.0, 1.0, t12Raw * 1.44 - (0.30 * volN.r + 0.14 * uv.y));
    float f12Front = f12Wave * (1.0 - f12Wave) * 4.0 * smoothstep(0.02, 0.16, t12Raw) * (1.0 - smoothstep(0.84, 0.98, t12Raw));
    float f2Weight = f12Wave * (1.0 - t23);
    float f3Weight = t23;

    // 逆鳞根部断缝仅按局部 UV 根带 (u in 0.515..0.556) 与单节实际抬升比驱动，9 节沿弧面一致且无刀尖截断
    float segLiftNorm = isSpine ? stSaturate(vPartInfo.z) : 0.0;
    float spineRoot = 0.0;
    if (isSpine && segLiftNorm > 0.02) {
        float rootBand = smoothstep(0.554, 0.516, uv.x);
        spineRoot = max(smoothstep(0.28, 0.86, veinMask) * 0.90, rootBand * 0.76) * segLiftNorm;
    }

    // 三态在已有 2K 铭文与燃脉槽内叠加窄幅古金电弧波峰，保持龙晶与铭文主体为深王室紫
    float f3Arc = stSafePow(1.0 - abs(volN.r * 2.0 - 1.0), 5.0) * f3Weight
                * stSaturate(veinNonCrystal + emitNonCrystal * 0.85) * runeSharp;
    float crystalCrown = smoothstep(0.44, 0.76, maxLin);
    // 二态所有龙晶、燃脉与古龙铭文均按 EMK 通道直接转熔金，不受 Mip 衰减后的 runeSharp 截断导致残留紫色
    float goldCoreF2 = stSaturate(crystalMask + smoothstep(0.04, 0.26, veinNonCrystal + emitNonCrystal) + spineRoot);
    float goldCoreF3 = stSaturate(crystalMask * crystalCrown + f3Arc * 1.25 + spineRoot * smoothstep(0.545, 0.517, uv.x));
    float goldMix = stSaturate(f2Weight * goldCoreF2 + f3Weight * goldCoreF3);

    // 材质反照率转色：保留 80%~85% 冷黑曜大马士革钢本色；金区先去紫转深琥珀焦金，三态紫晶深化为暗帝紫
    vec3 albedoLin = rawAlbedoLin;
    if (isChain) {
        albedoLin = mix(albedoLin, vec3(0.24, 0.26, 0.32), 0.46);
    } else {
        albedoLin *= mix(vec3(0.84, 0.82, 0.94), vec3(0.94, 0.92, 1.04), bladeEdgeMask);
        vec3 deepAmberBase = vec3(0.045, 0.010, 0.001) + vec3(0.92, 0.28, 0.010) * stSafePow(maxLin, 1.20);
        vec3 deepAmethystBase = vec3(0.022, 0.003, 0.075) + vec3(0.32, 0.030, 0.96) * stSafePow(maxLin, 1.28);
        albedoLin = mix(albedoLin, deepAmethystBase, crystalMask * f3Weight * (1.0 - goldMix) * 0.82);
        albedoLin = mix(albedoLin, deepAmberBase, goldMix * 0.94);
    }

    // Cook-Torrance GGX 物理金属光照 + 解析天空/地平线镜面 IBL（GUI 正交模式改用斜侧主光与深暗棚拍环境，避免 horizonBand=1 导致黑曜刀身发白）
    vec3 keyDir = isGui ? normalize(vec3(-0.58, 0.62, 0.52)) : normalize(vec3(0.45, 0.72, 0.52));
    vec3 rimDir = normalize(vec3(-0.68, -0.22, 0.69));
    vec3 H = normalize(keyDir + V);
    float ndl = stSaturate(dot(mappedN, keyDir));
    float ndv = max(dot(mappedN, V), 0.04);
    float ndh = stSaturate(dot(mappedN, H));
    float vdh = stSaturate(dot(V, H));

    float a = roughness * roughness;
    float a2 = max(a * a, 0.002);
    float k = (roughness + 1.0) * (roughness + 1.0) * 0.125;
    float D = ggxD(ndh, a2);
    float G = schlickG1(ndv, k) * schlickG1(ndl, k);

    // GUI 图标中黑曜钢基面保持低反射率深黑曜蓝紫（避免正交视角泛灰发白），仅 11% 刃口寒锋与龙晶保持高金属镜面反射
    vec3 f0SteelBase = isIconHeroSword ? vec3(0.18, 0.15, 0.30) : vec3(0.44, 0.42, 0.60);
    vec3 f0Metal = mix(albedoLin, f0SteelBase, isIconHeroSword ? 0.38 : 0.44);
    f0Metal = mix(f0Metal, vec3(0.88, 0.90, 1.00), bladeEdgeMask * 0.90);
    f0Metal = mix(f0Metal, vec3(0.92, 0.66, 0.16), goldMix * crystalMask * 0.70);
    vec3 f0 = mix(vec3(0.04), f0Metal, metalness);
    vec3 F = fresnelSchlick(vdh, f0);
    vec3 spec = (D * G * F) / max(4.0 * ndv * max(ndl, 0.05), 1.0e-3);
    vec3 kD = (vec3(1.0) - F) * (1.0 - metalness);

    vec3 lightTint = isGui ? vec3(1.0) : max(vLight, vec3(0.18));
    vec3 viewRefl = reflect(-V, mappedN);
    vec3 worldRefl = (InvViewRot * vec4(viewRefl, 0.0)).xyz;
    float rLen2 = dot(worldRefl, worldRefl);
    float reflUp = (rLen2 > 1.0e-8) ? (worldRefl.y * inversesqrt(rLen2)) : 0.0;
    float horizonBand = exp(-reflUp * reflUp * 9.0);
    vec3 skyEnv = mix(vec3(0.055, 0.048, 0.105), vec3(0.42, 0.48, 0.72), smoothstep(-0.18, 0.68, reflUp));
    skyEnv += vec3(0.30, 0.32, 0.50) * horizonBand * (1.0 - roughness * 0.75);
    if (isGui) {
        // 正交视角下平面法线恒朝 +Z，改用斜向冷暗金属柔光带，仅在斜面折棱与大马士革浮雕处闪出冷钢折光，平面维持深黑曜质感
        float studioBand = stSafePow(stSaturate(dot(viewRefl, normalize(vec3(-0.46, 0.68, 0.56)))), 6.0);
        skyEnv = vec3(0.024, 0.019, 0.056) + vec3(0.34, 0.36, 0.62) * studioBand * (1.0 - roughness * 0.68);
    }

    // GUI 图标保持深黑曜锻钢本色并微提前景主刀金属存在感，避免刀腹在暗涡心背景上隐没
    float iconLayerScale = isIconHeroSword ? mix(0.76, 1.14, iconFrontBlade) : 1.0;
    vec3 ambientCol = isGui
        ? vec3(0.068, 0.052, 0.145)
        : mix(vec3(0.050, 0.042, 0.095), vec3(0.20, 0.21, 0.32), smoothstep(-0.4, 0.7, reflUp));
    vec3 keyCol = vec3(1.26, 1.24, 1.40) * lightTint * (isIconHeroSword ? (1.24 * iconLayerScale) : (isIconOuterFrame ? 0.68 : 1.0));
    // 黑曜壳面与龙鳞外缘保持冷暗钢紫反光，不混入泥黄/黄绿掠射污斑
    vec3 rimCol = vec3(0.28, 0.20, 0.58);

    vec3 iconAlbedo = isIconHeroSword ? (albedoLin * mix(vec3(0.84, 0.80, 1.04), vec3(1.0), bladeEdgeMask)) : albedoLin;
    vec3 lit = (kD * iconAlbedo * (1.0 / 3.14159265) + spec * (isIconHeroSword ? 1.18 : 0.96)) * keyCol * (0.16 + 0.96 * ndl);
    lit += iconAlbedo * ambientCol * (isIconHeroSword ? vec3(0.78 * iconLayerScale) : (vec3(0.70) + 0.36 * lightTint));
    vec3 fView = fresnelSchlick(ndv, f0);
    lit += fView * skyEnv * (metalness * (1.0 - roughness * 0.74) * (0.46 + 0.54 * bladeEdgeMask) * (1.0 - crystalMask * 0.5)) * lightTint;

    float fresnelRim = stSafePow(1.0 - ndv, 3.2);
    // 11% 冷月寒锋线承接冷银钢刃高光；GUI 图标仅在窄刃口与掠射外棱点亮冷银折光，不泛白冲淡黑曜刀身
    if (isIconHeroSword) {
        vec3 fillDir = normalize(vec3(0.62, -0.54, 0.56));
        vec3 fillH = normalize(fillDir + V);
        float fillSpec = stSafePow(stSaturate(dot(mappedN, fillH)), mix(28.0, 64.0, 1.0 - roughness));
        vec3 steelFillTint = mix(vec3(0.36, 0.42, 0.82), vec3(0.66, 0.42, 0.16), f2Weight * 0.62);
        lit += steelFillTint * (fillSpec * (0.22 + 0.44 * metalness) * (1.0 - crystalMask * 0.7) * iconLayerScale);

        // 归一化 11% 刃口寒锋线并赋予冷银月华折光，在深黑曜钢身上形成鲜明刃线而不溢出至刀腹
        float edgeNorm = smoothstep(0.06, 0.36, bladeEdgeMask);
        vec3 edgeTint = mix(vec3(1.95, 2.20, 2.85), vec3(2.15, 1.72, 1.08), f2Weight * 0.42);
        edgeTint = mix(edgeTint, vec3(2.10, 1.98, 2.85), f3Weight * 0.35);
        lit += edgeTint * (edgeNorm * (0.88 + 0.52 * ndl + 0.36 * fresnelRim) * mix(0.45, 1.15, iconFrontBlade));

        // 紧收的外轮廓掠射边光（仅作用于斜边折棱，不泛白内部刀面）
        vec3 heroRimCol = mix(vec3(0.48, 0.58, 1.28), vec3(1.22, 0.68, 0.14), f2Weight * 0.82);
        heroRimCol = mix(heroRimCol, vec3(0.84, 0.42, 1.48), f3Weight * 0.72);
        float contourRim = stSafePow(1.0 - ndv, 3.6);
        lit += heroRimCol * (contourRim * (0.42 + 0.46 * metalness) * mix(0.55, 1.05, iconFrontBlade));
    } else {
        lit += vec3(0.84, 0.88, 1.08) * (bladeEdgeMask * (0.16 + 0.62 * ndl + 0.46 * fresnelRim) * lightTint);
        lit += rimCol * (fresnelRim * (0.16 + 0.22 * metalness) * (0.35 + 0.65 * stSaturate(dot(mappedN, rimDir) * 0.5 + 0.5)));
    }

    // 31° UV 空间物理门控金属掠光（仅作用于刀剑本体，不扫过图标静态外框）
    float sweepCycle = fract(StTime * 0.62);
    float sweepActive = smoothstep(0.0, 0.08, sweepCycle) * (1.0 - smoothstep(0.62, 0.74, sweepCycle));
    float diagUv = uv.x * 0.857 + uv.y * 0.515;
    float sweepPos = -0.25 + sweepCycle * 1.90;
    float sweepD = (diagUv - sweepPos) / 0.095;
    float sweepBand = exp(-sweepD * sweepD) * sweepActive * (isIconOuterFrame ? 0.0 : 1.0);
    vec3 sweepLightDir = normalize(vec3(0.74, 0.38, 0.55));
    vec3 sweepH = normalize(sweepLightDir + V);
    float sweepSpec = stSafePow(stSaturate(dot(mappedN, sweepH)), mix(24.0, 64.0, 1.0 - roughness));
    vec3 sweepTint = mix(vec3(0.70, 0.68, 1.12), vec3(1.28, 0.78, 0.16), f2Weight * 0.85);
    lit += sweepTint * (sweepBand * sweepSpec * (0.30 + 0.54 * metalness + 0.58 * bladeEdgeMask));

    // 三态能量发光：隔离龙晶暗面并按 2K 符文轮廓门控（一态深紫 / 二态熔岩锻金 / 三态深帝紫配古金棱锋）
    float flowWave = 0.66 + 0.36 * sin(StTime * (4.8 + momentum * 5.2) + (uv.x * 16.0 + uv.y * 22.0) + volN.r * 3.2);
    float veinCore = stSafePow(stSaturate(veinNonCrystal), 1.40) * runeSharp;
    float runeBody = stSaturate(veinCore * (0.64 + 0.46 * flowWave) + emitNonCrystal * runeSharp * 0.86);
    float crystalSpark = crystalMask * crystalFacet * (0.62 + 0.38 * stSafePow(volN.g, 1.6));

    // GUI 图标无 HandPostPass Bloom，将紫通道控制在 AgX 高饱和甜区（避免过推翻粉/发白），并使三态古金晶冠与深帝紫符文清晰分层
    vec3 colAbyssPurple = isIconHeroSword ? vec3(0.44, 0.030, 2.35) : vec3(0.36, 0.025, 1.66);
    vec3 colRoyalPurple = isIconHeroSword ? vec3(0.54, 0.032, 2.48) : vec3(0.46, 0.035, 1.72);
    vec3 colMoltenGold = isIconHeroSword ? vec3(2.45, 0.78, 0.020) : vec3(2.45, 0.74, 0.02);
    vec3 colAntiqueGold = isIconHeroSword ? vec3(2.55, 1.02, 0.030) : vec3(2.38, 0.88, 0.05);
    vec3 colEmberFront = vec3(2.30, 0.22, 0.02);

    // 三态 GUI 图标采用陡峭切分：晶冠与护手主晶切换为饱和古金，周围符文维持深帝王紫，避免紫金半混偏桃粉
    float f3GoldCrown = f3Weight * crystalMask * smoothstep(0.28, 0.44, maxLin);
    float iconGoldMix = isIconHeroSword
        ? stSaturate(f2Weight * goldCoreF2 + max(f3GoldCrown, f3Weight * f3Arc * 1.15))
        : goldMix;

    vec3 purpleTone = mix(colAbyssPurple, colRoyalPurple, f3Weight);
    vec3 goldTone = mix(colMoltenGold, colAntiqueGold, f3Weight);
    vec3 energyCol = mix(purpleTone, goldTone, iconGoldMix);
    energyCol = mix(energyCol, colEmberFront, f12Front * stSaturate(crystalMask + runeBody) * 0.88);

    float guiSwordBoost = isIconHeroSword ? mix(2.8, 3.9, iconFrontBlade) : 1.0;
    float energyGain = (0.34 + 0.14 * f2Weight + 0.12 * f3Weight + 0.20 * momentum + 0.26 * pulse) * max(BladeMeta.x, 0.2) * guiSwordBoost;
    float runeTerm = runeBody * (isIconHeroSword ? 0.64 : 0.38);
    float crysTerm = crystalSpark * (isIconHeroSword ? 0.72 : 0.44);
    lit += energyCol * ((runeTerm + crysTerm + spineRoot * 0.42 + f3Arc * 0.68) * energyGain);

    // 刀身内部深渊星海视差与 8 芒棱光星闪（作用于龙晶、符文血槽与刀锋折光带，不掩盖黑曜大马士革钢主体）
    if (!isIconOuterFrame && !isChain) {
        vec2 parShift = isGui
            ? vec2(StTime * 0.14, -StTime * 0.10)
            : (viewRefl.xy * 0.16 + vec2(StTime * 0.11, -StTime * 0.08));
        vec2 nebUv = sampleUv * 8.5 + parShift * 2.4;
        float nw = nfBladeFbm(nebUv * 0.75 + vec2(StTime * 0.36, -StTime * 0.28));
        float nebA = nfBladeFbm(nebUv + vec2(nw * 1.35, -nw * 0.95));
        float nebB = nfBladeFbm(nebUv * 1.85 - vec2(nw * 0.85, StTime * 0.48));
        float nebCloud = smoothstep(0.32, 0.82, nebA * 0.62 + nebB * 0.38);
        float nebRidge = stSafePow(1.0 - abs(nebB * 2.0 - 1.0), 3.6);

        vec3 nebF1A = vec3(0.24, 0.03, 1.48);
        vec3 nebF1B = vec3(0.18, 0.95, 1.95);
        vec3 nebF2A = vec3(1.15, 0.14, 0.01);
        vec3 nebF2B = vec3(2.35, 0.88, 0.03);
        vec3 nebF3A = vec3(0.36, 0.02, 1.65);
        vec3 nebF3B = vec3(1.95, 0.92, 0.05);
        vec3 nebColA = mix(mix(nebF1A, nebF2A, f2Weight), nebF3A, f3Weight);
        vec3 nebColB = mix(mix(nebF1B, nebF2B, f2Weight), nebF3B, f3Weight);

        vec3 starF1A = vec3(0.42, 1.55, 2.45);
        vec3 starF1B = vec3(1.18, 0.72, 2.55);
        vec3 starF2A = vec3(2.45, 1.08, 0.06);
        vec3 starF2B = vec3(2.65, 1.92, 0.45);
        vec3 starF3A = vec3(0.88, 0.24, 2.45);
        vec3 starF3B = vec3(2.55, 1.38, 0.08);
        vec3 sColA = mix(mix(starF1A, starF2A, f2Weight), starF3A, f3Weight);
        vec3 sColB = mix(mix(starF1B, starF2B, f2Weight), starF3B, f3Weight);

        vec2 starCoord = sampleUv + parShift * 0.28;
        vec3 bigStars = nfBladeStarburstLayer(starCoord, 0.072, 0.34, StTime * 2.4, 1.7, sColA, sColB);
        vec3 fineStars = nfBladeStarburstLayer(starCoord + vec2(0.031, -0.019), 0.036, 0.28, StTime * 2.9, 4.3, sColB, sColA) * 0.62;

        float cosmicChannel = stSaturate(
            crystalMask * 0.95
            + veinNonCrystal * 0.72
            + emitNonCrystal * 0.55
            + bladeEdgeMask * 0.48
            + (1.0 - roughness) * metalness * 0.22
        );
        float starWeight = stSaturate(cosmicChannel * 1.25 + (isIconHeroSword ? 0.38 : 0.24));
        float cosmicGain = (isIconHeroSword ? mix(0.42, 0.78, iconFrontBlade) : (0.48 + 0.26 * momentum + 0.28 * pulse)) * max(BladeMeta.x, 0.2);

        vec3 nebCol = mix(nebColA, nebColB, smoothstep(0.28, 0.78, nebB)) * (nebCloud * 0.34 + nebRidge * 0.46) * cosmicChannel;
        vec3 starCol = (bigStars * 0.68 + fineStars * 0.55) * starWeight;
        lit += (nebCol + starCol) * cosmicGain;
    }

    // 封龙锁链崩断锻铁热渐变：高热态边缘保留暗焦铁轮廓、内裂炽红橙金；冷却态迅速回落冷枪灰锻铁
    float chainHeat = isChain ? stSaturate(SpineLiftC.z) : 0.0;
    if (chainHeat > 0.02) {
        float ironCore = smoothstep(0.16, 0.86, ndv * 0.72 + volN.r * 0.50);
        float forgeCrack = stSafePow(volN.r, 1.65);
        float heatCurve = stSafePow(chainHeat, 1.45);
        vec3 charredIron = vec3(0.14, 0.022, 0.008);
        vec3 crimsonForge = vec3(1.82, 0.20, 0.012);
        vec3 brightForge = vec3(2.45, 0.78, 0.035);
        vec3 hotIron = mix(charredIron, mix(crimsonForge, brightForge, forgeCrack * chainHeat), ironCore);
        float blendHeat = heatCurve * (0.35 + 0.65 * smoothstep(0.28, 0.82, volN.r + chainHeat * 0.55));
        lit = mix(lit, hotIron, stSaturate(blendHeat * 0.92));
    }

    if (isDeferredBody) {
        float outA = chainAlpha * albTex.a;
        fragColor = vec4(stSanitize(lit) * outA, outA);
        return;
    }

    vec3 outSrgb = stLinearToSrgb(stAgxToneMap(lit));
    fragColor = vec4(stSanitize(outSrgb), chainAlpha * albTex.a) * ColorModulator;
}
