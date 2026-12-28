#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// 魔龙夜陨刀体 3.0 主体 PBR 片元着色器（passMode 0=常规实体与GUI / 2=光影包延迟线性预乘本体）
// 纹理映射：Sampler0=2048 RGBA Albedo, Sampler1=Overlay或R32F深度, Sampler3=1024 NHR(RG法线XY/B高度/A粗糙), Sampler4=1024 EMK(R自发光/G燃脉/B龙晶寒锋/A金属)
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
uniform sampler2D Sampler4;
uniform sampler3D Noise3D; // GL_TEXTURE12 64^3 体积噪声

uniform mat4 InvViewRot;
uniform vec4 ColorModulator;
uniform float StTime;
uniform vec4 BladeConfig; // x=mode(0刃身, 1逆鳞/锁链, 2刀鞘, 3物品图标), y=pomSteps, z=isGui(>0.5), w=passMode(0正常, 2延迟线性本体)
uniform vec4 BladeMeta;   // x=energyScale, y=swingMomentum(0..1), z=hasPbrMaps(>0.5), w=firstPerson(>0.5)
uniform vec4 BladePhase;  // x=formProgress(0一态, 0.5二态, 1三态), y=pulseEnergy(0..1), z=spineLiftNorm(0..1), w=hasNoise3D(>0.5)
uniform vec4 BladeLight;  // xy=延迟光照UV, z=启用自定义光照, w=预留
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

    // 物品栏与掉落物左下 45° 菱形魔龙首底板（OBJ 已居中对齐 (0.25, 0.75) +/- 0.232）
    // 主次层级控制：压暗龙首为沉稳黑曜暗浮雕印章并在刀身对角线后留出暗色衬底，突出前方 3D 刀体为主角；保留四边对称细亮框与微芒双瞳
    bool isItemIcon = (BladeConfig.x > 2.5);
    if (isItemIcon && uv.x < 0.505 && uv.y > 0.50) {
        if (albedoSample.a < 0.48) {
            discard;
        }
        vec2 dUv = (uv - vec2(0.25, 0.75)) * 4.0;
        float diamondR = abs(dUv.x) + abs(dUv.y);
        float isBorder = smoothstep(0.835, 0.868, diamondR);

        vec3 iconLin = stSrgbToLinear(albedoSample.rgb);
        float maxC = max(albedoSample.r, max(albedoSample.g, albedoSample.b));
        float luma = dot(iconLin, vec3(0.2126, 0.7152, 0.0722));
        float maxLinIcon = max(iconLin.r, max(iconLin.g, iconLin.b));

        float warmGold = smoothstep(0.02, 0.14, albedoSample.r - albedoSample.b)
                       * smoothstep(0.01, 0.10, albedoSample.g - albedoSample.b * 0.78)
                       * smoothstep(0.06, 0.34, maxC) * (1.0 - isBorder);
        float purpleAny = smoothstep(0.04, 0.16, albedoSample.b - albedoSample.g * 0.82)
                        * smoothstep(0.12, 0.46, maxC) * (1.0 - warmGold) * (1.0 - isBorder);
        // 仅聚焦高亮度双瞳核心，避免整个紫脸喧宾夺主
        float eyeCore = purpleAny * smoothstep(0.56, 0.88, maxC);
        float borderGlow = isBorder * smoothstep(0.14, 0.48, maxC);

        // 沿 3D 交叉剑身主轴 (dUv.x + dUv.y ≈ 0) 施加柔和投射暗晕，托起前方刀剑主体层次
        float swordAxisDist = abs(dUv.x + dUv.y);
        float swordCushion = mix(0.52, 1.0, smoothstep(0.12, 0.68, swordAxisDist));
        float bgRecess = 0.36 * swordCushion;

        float t12 = smoothstep(0.14, 0.46, form);
        float t23 = smoothstep(0.54, 0.86, form);

        // 一态：暗黑曜冷紫龙首浮雕（去除暖金），深冷紫双瞳微光 + 四边对称细渊紫内框
        vec3 f1Relief = mix(iconLin, vec3(0.46, 0.44, 0.72) * max(luma, maxLinIcon * 0.42), warmGold * 0.96) * bgRecess;
        f1Relief += vec3(0.32, 0.05, 1.08) * eyeCore * 0.48;
        vec3 f1Icon = mix(f1Relief, vec3(0.26, 0.05, 0.94) * (0.45 + 0.72 * maxLinIcon), borderGlow * 0.86);

        // 二态：深暗黑曜焦金龙首浮雕（压低底图亮度与一/三态一致，避免金龙抢走前景剑身焦点），熔金微芒双瞳 + 四边对称细熔金内框
        vec3 f2Base = iconLin * mix(vec3(0.68, 0.62, 0.72), vec3(0.95, 0.64, 0.18), warmGold);
        f2Base = mix(f2Base, vec3(0.82, 0.32, 0.02) * (0.24 + 0.68 * maxLinIcon), purpleAny * 0.94);
        vec3 f2Relief = f2Base * (bgRecess * 0.72) + vec3(1.55, 0.64, 0.04) * eyeCore * 0.48;
        vec3 f2Icon = mix(f2Relief, vec3(1.18, 0.54, 0.04) * (0.44 + 0.76 * maxLinIcon), borderGlow * 0.88);

        // 三态：深帝紫暗浮雕配克制古金眉棱，帝紫电瞳微光 + 四边深帝紫主体内框配四个尖角古金点睛
        vec3 f3Base = iconLin * mix(vec3(0.88, 0.84, 1.02), vec3(1.28, 0.88, 0.34), warmGold * 0.92);
        vec3 f3Relief = f3Base * bgRecess + vec3(0.42, 0.05, 1.32) * eyeCore * 0.54;
        float cornerApex = smoothstep(0.68, 0.86, abs(abs(dUv.x) - abs(dUv.y)));
        vec3 f3BorderCol = mix(vec3(0.36, 0.04, 1.18), vec3(1.62, 0.78, 0.05), cornerApex);
        vec3 f3Icon = mix(f3Relief, f3BorderCol * (0.46 + 0.82 * maxLinIcon), borderGlow * 0.88);

        vec3 finalIcon = mix(mix(f1Icon, f2Icon, t12), f3Icon, t23);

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

    // 识别 GUI 图标中的 3D 前景剑身/刀鞘（排除外圈 3D 菱形斜面框 uv≈(0.422,0.220)），用于保留小图标清晰度与主次层次
    bool isIconOuterFrame = isItemIcon && uv.x > 0.417 && uv.x < 0.427 && uv.y > 0.215 && uv.y < 0.226;
    bool isIconHeroSword = isGui && isItemIcon && !isIconOuterFrame;
    float gradScale = isIconHeroSword ? 0.50 : 1.0;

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

    // Cook-Torrance GGX 物理金属光照 + 解析天空/地平线镜面 IBL（白昼下凸显冷黑曜锻钢切面与寒锋线）
    vec3 keyDir = isGui ? normalize(vec3(-0.36, 0.64, 0.68)) : normalize(vec3(0.45, 0.72, 0.52));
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

    vec3 f0Metal = mix(albedoLin, vec3(0.44, 0.42, 0.60), 0.44);
    f0Metal = mix(f0Metal, vec3(0.84, 0.84, 0.96), bladeEdgeMask * 0.88);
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

    vec3 ambientCol = mix(vec3(0.050, 0.042, 0.095), vec3(0.20, 0.21, 0.32), smoothstep(-0.4, 0.7, reflUp));
    vec3 keyCol = vec3(1.26, 1.24, 1.40) * lightTint * (isIconHeroSword ? 1.50 : (isIconOuterFrame ? 0.68 : 1.0));
    // 黑曜壳面与龙鳞外缘保持冷暗钢紫反光，不混入泥黄/黄绿掠射污斑
    vec3 rimCol = vec3(0.28, 0.20, 0.58);

    vec3 lit = (kD * albedoLin * (1.0 / 3.14159265) + spec * (isIconHeroSword ? 1.35 : 0.96)) * keyCol * (0.28 + 0.94 * ndl);
    lit += albedoLin * ambientCol * (isIconHeroSword ? vec3(0.88) : (vec3(0.70) + 0.36 * lightTint));
    vec3 fView = fresnelSchlick(ndv, f0);
    lit += fView * skyEnv * (metalness * (1.0 - roughness * 0.74) * (0.46 + 0.54 * bladeEdgeMask) * (1.0 - crystalMask * 0.5)) * lightTint;

    float fresnelRim = stSafePow(1.0 - ndv, 3.2);
    // 11% 冷月寒锋线承接冷银钢刃高光；GUI 图标前景剑身保持深黑曜基底并增强冷银锋线与窄轮廓边光
    lit += vec3(0.84, 0.88, 1.08) * (bladeEdgeMask * ((isIconHeroSword ? 1.15 : 0.16) + 0.62 * ndl + 0.46 * fresnelRim) * lightTint);
    if (isIconHeroSword) {
        vec3 heroRimCol = mix(vec3(0.82, 0.86, 1.22), vec3(1.28, 0.92, 0.36), f2Weight * 0.78);
        heroRimCol = mix(heroRimCol, vec3(0.94, 0.68, 1.28), f3Weight * 0.68);
        float contourRim = stSafePow(1.0 - ndv, 3.2);
        lit += heroRimCol * (contourRim * (0.62 + 0.48 * metalness));
    } else {
        lit += rimCol * (fresnelRim * (0.16 + 0.22 * metalness) * (0.35 + 0.65 * stSaturate(dot(mappedN, rimDir) * 0.5 + 0.5)));
    }

    // 31° UV 空间物理门控金属掠光（仅作用于刀剑本体，不扫过图标静态外框）
    float sweepCycle = fract(StTime * 0.37);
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
    float flowWave = 0.72 + 0.28 * sin(StTime * (2.6 + momentum * 3.6) + (uv.x * 16.0 + uv.y * 22.0) + volN.r * 3.2);
    float veinCore = stSafePow(stSaturate(veinNonCrystal), 1.40) * runeSharp;
    float runeBody = stSaturate(veinCore * (0.64 + 0.46 * flowWave) + emitNonCrystal * runeSharp * 0.86);
    float crystalSpark = crystalMask * crystalFacet * (0.62 + 0.38 * stSafePow(volN.g, 1.6));

    vec3 colAbyssPurple = vec3(0.36, 0.025, 1.66);
    vec3 colRoyalPurple = vec3(0.46, 0.035, 1.72);
    vec3 colMoltenGold = vec3(2.45, 0.74, 0.02);
    vec3 colAntiqueGold = vec3(2.38, 0.88, 0.05);
    vec3 colEmberFront = vec3(2.30, 0.22, 0.02);

    vec3 purpleTone = mix(colAbyssPurple, colRoyalPurple, f3Weight);
    vec3 goldTone = mix(colMoltenGold, colAntiqueGold, f3Weight);
    vec3 energyCol = mix(purpleTone, goldTone, goldMix);
    energyCol = mix(energyCol, colEmberFront, f12Front * stSaturate(crystalMask + runeBody) * 0.88);

    // GUI 图标无 HandPostPass Bloom，补偿前景剑身 8 切面龙晶、古龙铭文与燃脉自发光，确保缩至 36px 快捷栏仍一眼锁定刀剑主体
    float guiSwordBoost = isIconHeroSword ? 6.2 : 1.0;
    float energyGain = (0.34 + 0.14 * f2Weight + 0.12 * f3Weight + 0.20 * momentum + 0.26 * pulse) * max(BladeMeta.x, 0.2) * guiSwordBoost;
    float runeTerm = runeBody * (isIconHeroSword ? 0.56 : 0.38);
    float crysTerm = crystalSpark * (isIconHeroSword ? 0.66 : 0.44);
    lit += energyCol * ((runeTerm + crysTerm + spineRoot * 0.42 + f3Arc * 0.68) * energyGain);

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
