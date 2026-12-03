// Stellaris Engine 电影光学库（Step 1.6 升格版）：
//  1. Troy Sobotka AgX 电影级局部保真色调映射（守护冰青/电紫宝石色度 + 白昼强光穿透）；
//  2. dFdx/dFdy 斜坡自适应双边升采样（1:1 满分辨率自动 texelFetch 短路）；
//  3. 三重遮挡保护折射（SceneDepth + ReliefMeta）与球面双相压缩空气折射 + 世界锁定漫画刻面；
//  4. 实时世界动态法线重打光与双频电离焦散波纹。
// （使用前需先引入 st_common）

// 光谱泄白（Film Emission）：中高能段（1.5 ~ 6.0）保住物理黑体金红与切伦科夫冰青饱和度，极端奇点（12 ~ 25+）顺滑泄向星白
vec3 stFilmEmit(vec3 emission) {
    vec3 e = max(stSanitize(emission), vec3(0.0));
    float L = stLuma(e);
    if (L <= 1.0e-5) {
        return vec3(0.0);
    }
    const vec3 starWhite = vec3(0.96, 0.99, 1.00);
    float whiteLuma = stLuma(starWhite);
    float bleed = min(1.0 - exp(-0.16 * max(L - 0.85, 0.0)), 0.92);
    vec3 whiteTarget = starWhite * (L / whiteLuma);
    return mix(e, whiteTarget, bleed * bleed);
}

// AgX 6 阶多项式电影对比度 Sigmoid（返回近似 sRGB 域 [0, 1]）
vec3 stAgxContrastApprox(vec3 x) {
    vec3 x2 = x * x;
    vec3 x4 = x2 * x2;
    return stSaturate3(
        + 15.5    * x4 * x2
        - 40.14   * x4 * x
        + 31.96   * x4
        - 6.868   * x2 * x
        + 0.4298  * x2
        + 0.1191  * x
        - 0.00232
    );
}

// 完整 AgX 电影色调映射（输入线性 HDR，输出线性 [0, 1]）：
// 相比 Narkowicz ACES 彻底消除高饱和电紫偏洋红、深蓝发脏的色相扭曲，且在 6+ 档动态范围内高光顺滑滚落星白。
vec3 stAgxToneMap(vec3 hdrLinear) {
    vec3 val = max(stSanitize(hdrLinear), vec3(0.0));
    // Rec.709 Linear -> AgX Inset（列主序）
    const mat3 agxMat = mat3(
        0.842479062253094,  0.0423282422610123, 0.0423756549057051,
        0.0784335999999992, 0.878468636469772,  0.0784336,
        0.0792237451477643, 0.0791661274605434, 0.879142973793104
    );
    // AgX Outset -> Display（列主序）
    const mat3 agxMatInv = mat3(
         1.19687900512017,   -0.0528968517574562, -0.0529716355144438,
        -0.0980208811401368,  1.15190312990417,   -0.0980434501171241,
        -0.0990297440797205, -0.0989611768448433,  1.15107367264116
    );
    const float minEv = -12.47393;
    const float maxEv =   4.026069;

    val = agxMat * val;
    val = clamp(log2(max(val, vec3(1.0e-6))), vec3(minEv), vec3(maxEv));
    val = (val - minEv) / (maxEv - minEv);
    val = stAgxContrastApprox(val);
    val = agxMatInv * val;
    // 转回线性空间以与后续 IEC sRGB 收尾无缝对接
    return stSrgbToLinear(stSaturate3(val));
}

// 兼容保留 Narkowicz ACES 拟合
vec3 stAcesNarkowicz(vec3 x) {
    x = max(stSanitize(x), vec3(0.0));
    return stSaturate3((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14));
}

// 局部恒等保真 × AgX 电影能量合成（Step 1.6 核心画质升级）：
//  1. 零发光且世界处于 [0, 1] 时严格恒等于 worldLin * exposure（原版白昼/暗夜色彩 0.00% 偏移）；
//  2. 有柔和外晕时经单调保底曲线杜绝白昼晴空出现脏灰暗圈；
//  3. 中高能自发光顺滑切入 AgX 电影色调映射并赋予白昼强光穿透力（绝不被白天草地/晴空吃虚）；
//  4. 极高能奇点核心（>5.0）叠加锋利白热脊。
vec3 stCompositeHdrEnergy(vec3 worldLin, vec3 rawEmitLin, float exposure) {
    vec3 rawWorld = max(stSanitize(worldLin), vec3(0.0)) * exposure;
    vec3 base = stSaturate3(rawWorld);
    vec3 worldOverflow = max(rawWorld - vec3(1.0), vec3(0.0));
    vec3 emit = max(stSanitize(rawEmitLin), vec3(0.0)) * exposure + worldOverflow;
    float emitPeak = max(max(emit.r, emit.g), emit.b);
    if (emitPeak <= 1.0e-5) {
        return base;
    }

    vec3 shaped = stFilmEmit(emit);
    vec3 agxTotal = stAgxToneMap(rawWorld + shaped * 1.18);
    // 白昼强光单调保底：即使 base ≈ 0.85，高能光柱/星环依然单调增亮且穿透天空
    vec3 monotonicFloor = stSaturate3(base + (shaped / (shaped + vec3(1.55))) * (vec3(1.0) - base * 0.62));
    float hdrMix = stSaturate(1.0 - exp(-emitPeak * 1.35));
    vec3 composed = mix(base, max(agxTotal, monotonicFloor), hdrMix);
    // 奇点/光子环极高能白热冲顶脊
    composed += max(shaped - vec3(4.5), vec3(0.0)) * 0.013;
    return stSaturate3(composed);
}

// 采样 256x1 RGBA16F 精确普朗克×CIE 物理黑体 LUT（1000 K ~ 40000 K 对数映射）
vec3 stSampleBlackbodyLut(sampler2D blackbodyLut, float kelvin) {
    float k = clamp(kelvin, 1000.0, 40000.0);
    float u = log(k / 1000.0) / log(40.0);
    return stSanitize(texture(blackbodyLut, vec2(stSaturate(u), 0.5)).rgb);
}

// 无纹理备选黑体近似（线性空间）
vec3 stBlackbodyApprox(float kelvin) {
    float t = clamp(kelvin, 1000.0, 40000.0) / 100.0;
    vec3 rgb;
    if (t <= 66.0) {
        rgb.r = 1.0;
        rgb.g = (99.4708 * log(max(t, 1.0)) - 161.1196) / 255.0;
        rgb.b = (t <= 19.0) ? 0.0 : (138.5177 * log(max(t - 10.0, 1.0)) - 305.0448) / 255.0;
    } else {
        rgb.r = (329.6987 * stSafePow(t - 60.0, -0.1332)) / 255.0;
        rgb.g = (288.1222 * stSafePow(t - 60.0, -0.0755)) / 255.0;
        rgb.b = 1.0;
    }
    return stSrgbToLinear(stSaturate3(rgb));
}

// 物理薄膜虹彩干涉（光程差 φ = 4π·n·d·cosθ / λ，三原色波长 650/532/450 nm）
vec3 stThinFilmIridescence(float cosTheta, float thicknessNm) {
    float opd = 2.0 * 1.38 * thicknessNm * stSaturate(cosTheta);
    vec3 phase = (ST_TAU * opd) / vec3(650.0, 532.0, 450.0);
    vec3 interference = 0.5 + 0.5 * cos(phase);
    return mix(vec3(0.06, 0.90, 1.0), interference * vec3(1.05, 1.0, 1.12), 0.74);
}

float stSoftDepthFade(float sceneT, float fragT, float softness) {
    if (softness <= 1.0e-4) {
        return fragT < sceneT ? 1.0 : 0.0;
    }
    return stSaturate((sceneT - fragT) / softness);
}

// 基础深度遮挡保护折射 UV
vec2 stSafeRefractUv(vec2 baseUv, vec2 offset, float effectT, sampler2D depthTex, mat4 invProj) {
    if (dot(offset, offset) < 1.0e-8) {
        return baseUv;
    }
    vec2 target = clamp(baseUv + offset, vec2(0.001), vec2(0.999));
    float targetDepth = texture(depthTex, target).r;
    float targetT = stSceneDistance(targetDepth, target, invProj);
    if (targetT < effectT - 0.45) {
        return baseUv;
    }
    return target;
}

// 双重边界遮挡保护折射 UV（同时校验 SceneDepth 与 3D 浮雕法阵 ReliefMeta，彻底消除跨物体鬼影）
vec2 stSafeRefractUvRelief(
    vec2 baseUv,
    vec2 offset,
    float effectT,
    sampler2D depthTex,
    sampler2D reliefMetaTex,
    vec2 reliefUvMax,
    bool hasRelief,
    mat4 invProj
) {
    vec2 target = stSafeRefractUv(baseUv, offset, effectT, depthTex, invProj);
    if (!hasRelief || dot(target - baseUv, target - baseUv) < 1.0e-10) {
        return target;
    }
    vec2 safeMax = clamp(reliefUvMax, vec2(0.05), vec2(1.0));
    vec4 rSrc = texture(reliefMetaTex, clamp(baseUv * safeMax, vec2(0.0005), safeMax - vec2(0.0005)));
    vec4 rDst = texture(reliefMetaTex, clamp(target * safeMax, vec2(0.0005), safeMax - vec2(0.0005)));
    float srcVis = (effectT > rSrc.r + 0.05) ? rSrc.g : 1.0;
    if (rDst.r < effectT && abs(rDst.g - srcVis) > 0.16) {
        return baseUv;
    }
    return target;
}

// 实时世界表面动态彩色重打光 + 双频电离焦散波纹（让黑洞/光柱/星矢真正照亮周围山川、崖壁与建筑）
vec3 stWorldRelight(
    vec3 surfWorldRel,
    vec3 surfNormal,
    vec3 lightPosRel,
    vec3 lightColorLin,
    float lightRadius,
    float intensity,
    float causticAmount,
    float time
) {
    vec3 toLight = lightPosRel - surfWorldRel;
    float dist = length(toLight);
    if (dist > lightRadius * 2.2 || intensity <= 0.001) {
        return vec3(0.0);
    }
    vec3 lDir = toLight / max(dist, 1.0e-4);
    float ndl = stSaturate(dot(surfNormal, lDir));
    float wrapDiffuse = 0.24 + 0.76 * ndl;
    float atten = exp(-dist / max(lightRadius * 0.48, 0.5)) * (1.0 - smoothstep(lightRadius * 1.4, lightRadius * 2.2, dist));

    float caustic = 1.0;
    if (causticAmount > 0.001) {
        vec2 cp = surfWorldRel.xz - lightPosRel.xz;
        float ca = stNoise2(cp * 0.48 + vec2(time * 0.55, -time * 0.34));
        float cb = stNoise2(cp * 0.66 - vec2(time * 0.38,  time * 0.46) + 7.3);
        float web = stSafePow(1.0 - abs(ca - cb), 5.0);
        caustic = 1.0 + web * causticAmount * max(surfNormal.y, 0.2);
    }
    return lightColorLin * (atten * wrapDiffuse * caustic * intensity);
}

// 球面双相空气压缩波折射 + 世界锁定作画级漫画刻面（SA 相变泡 / 曲率坍缩 / 极点爆裂）
// 返回折射后 UV，并通过 outFacetInk 输出 vec2(纯白闪边, 墨黑阴影刻面)
vec2 stSphericalShockRefract(
    vec2 uv,
    vec3 rayDir,
    vec3 centerRel,
    float radius,
    float refractStrength,
    float inkStrength,
    float sceneT,
    mat4 viewProj,
    vec2 outSize,
    sampler2D depthTex,
    mat4 invProj,
    out vec2 outFacetInk
) {
    outFacetInk = vec2(0.0);
    if (radius <= 0.05 || (refractStrength <= 0.001 && inkStrength <= 0.001)) {
        return uv;
    }
    vec3 offset = -centerRel;
    float closest = -dot(offset, rayDir);
    float thickness = clamp(radius * 0.062, 1.8, 9.0);
    float perp = length(offset + rayDir * closest);
    float band = (radius - perp) / thickness;
    if (band < -0.6 || band > 3.0 || closest <= 0.0) {
        return uv;
    }
    float entry = closest - sqrt(max(0.0, radius * radius - perp * perp));
    if (entry < 0.05 || entry >= sceneT - 0.05) {
        return uv;
    }
    vec3 normal = normalize(offset + rayDir * entry);
    vec4 projTan = viewProj * vec4(normal, 0.0);
    vec2 dirPx = (projTan.xy - (uv * 2.0 - 1.0) * projTan.w) * outSize;
    dirPx /= max(length(dirPx), 1.0);

    // 物理双相压波：前沿压缩峰（crest）+ 后沿稀疏回弹谷（release）
    float crest = exp(-6.0 * (band - 1.65) * (band - 1.65));
    float release = exp(-6.0 * (band - 2.40) * (band - 2.40));
    float env = smoothstep(-0.6, -0.18, band) * (1.0 - smoothstep(2.0, 3.0, band));
    vec2 uvOffset = (dirPx / max(outSize, vec2(1.0))) * (outSize.y * 0.013 * (crest - 0.54 * release) * env * refractStrength);
    vec2 refracted = stSafeRefractUv(uv, uvOffset, entry, depthTex, invProj);

    // 世界空间锁定作画级刻面斩痕：转镜头纹丝不动，缝隙处仍透出真实空气扭曲
    if (inkStrength > 0.001) {
        vec3 radial = normalize(offset + rayDir * closest);
        float slashes = abs(fract(dot(radial, vec3(8.3, 5.1, -6.4))) * 2.0 - 1.0);
        float broad = abs(fract(dot(radial, vec3(-2.6, 3.8, 2.2))) * 2.0 - 1.0);
        float stroke = smoothstep(0.18, 0.68, broad + 0.34 * slashes);
        float phase = band + 0.36 * slashes + 0.22 * broad - 0.28;
        float whiteEdge = smoothstep(-0.52, -0.30, phase) * (1.0 - smoothstep(-0.08, 0.40, phase));
        float inkShadow = smoothstep(0.08, 0.42, phase) * (1.0 - smoothstep(1.18, 1.56, phase));
        outFacetInk = vec2(whiteEdge * stroke, inkShadow * (0.40 + 0.60 * stroke)) * inkStrength;
    }
    return refracted;
}

// 屏幕斜坡自适应 2x2 双边升采样（Step 1.6：带 dFdx/dFdy 连续斜坡容差 + 1:1 满分辨率短路）
vec4 stBilateralUpsampleSlope(
    sampler2D colorTex,
    sampler2D auxTex,
    vec2 uv,
    vec2 activeSize,
    vec2 outSize,
    vec2 uvMax,
    float fullSceneT,
    float depthSlope,
    out vec4 outAux
) {
    vec2 safeActive = max(activeSize, vec2(2.0));
    vec2 safeUvMax = clamp(uvMax, vec2(0.05), vec2(1.0));
    float pixelScale = max(outSize.x / safeActive.x, outSize.y / safeActive.y);
    float tolerance = max(0.25, max(fullSceneT * 0.005, min(depthSlope * pixelScale * 2.0, fullSceneT * 0.035)));

    // 1:1 满分辨率（ULTIMATE 1.0x）直接单点 texelFetch 短路，砍掉 75% 升采样带宽！
    if (abs(safeActive.x - outSize.x) < 1.5 && abs(safeActive.y - outSize.y) < 1.5) {
        ivec2 texDim = textureSize(colorTex, 0);
        ivec2 p = clamp(ivec2(stSaturate2(uv) * safeActive), ivec2(0), texDim - ivec2(1));
        vec4 a = stSanitize4(texelFetch(auxTex, p, 0));
        if (a.r < 5.0e5 && (a.r - fullSceneT) > tolerance * 2.0) {
            outAux = vec4(1.0e6, 1.0, 0.0, 0.0);
            return vec4(0.0);
        }
        outAux = a;
        return stSanitize4(texelFetch(colorTex, p, 0));
    }

    vec2 invTex = safeUvMax / safeActive;
    vec2 minUv = invTex * 0.5;
    vec2 maxUv = max(minUv, safeUvMax - invTex * 0.5);

    vec2 fCoord = stSaturate2(uv) * safeActive - 0.5;
    vec2 base = floor(fCoord);
    vec2 f = stSaturate2(fCoord - base);

    vec2 uv00 = clamp((base + vec2(0.5, 0.5)) * invTex, minUv, maxUv);
    vec2 uv10 = clamp((base + vec2(1.5, 0.5)) * invTex, minUv, maxUv);
    vec2 uv01 = clamp((base + vec2(0.5, 1.5)) * invTex, minUv, maxUv);
    vec2 uv11 = clamp((base + vec2(1.5, 1.5)) * invTex, minUv, maxUv);

    vec4 a00 = stSanitize4(texture(auxTex, uv00));
    vec4 a10 = stSanitize4(texture(auxTex, uv10));
    vec4 a01 = stSanitize4(texture(auxTex, uv01));
    vec4 a11 = stSanitize4(texture(auxTex, uv11));

    float d00 = a00.r - fullSceneT;
    float d10 = a10.r - fullSceneT;
    float d01 = a01.r - fullSceneT;
    float d11 = a11.r - fullSceneT;

    float v00 = (a00.r >= 5.0e5) ? 1.0 : ((d00 > tolerance * 2.0) ? 0.0 : exp(-max(d00, 0.0) / tolerance));
    float v10 = (a10.r >= 5.0e5) ? 1.0 : ((d10 > tolerance * 2.0) ? 0.0 : exp(-max(d10, 0.0) / tolerance));
    float v01 = (a01.r >= 5.0e5) ? 1.0 : ((d01 > tolerance * 2.0) ? 0.0 : exp(-max(d01, 0.0) / tolerance));
    float v11 = (a11.r >= 5.0e5) ? 1.0 : ((d11 > tolerance * 2.0) ? 0.0 : exp(-max(d11, 0.0) / tolerance));

    float w00 = (1.0 - f.x) * (1.0 - f.y) * v00;
    float w10 = f.x * (1.0 - f.y) * v10;
    float w01 = (1.0 - f.x) * f.y * v01;
    float w11 = f.x * f.y * v11;
    float wSum = w00 + w10 + w01 + w11;

    if (wSum < 1.0e-4) {
        outAux = vec4(1.0e6, 1.0, 0.0, 0.0);
        return vec4(0.0);
    }

    vec4 c00 = stSanitize4(texture(colorTex, uv00));
    vec4 c10 = stSanitize4(texture(colorTex, uv10));
    vec4 c01 = stSanitize4(texture(colorTex, uv01));
    vec4 c11 = stSanitize4(texture(colorTex, uv11));

    float invW = 1.0 / wSum;
    outAux = (a00 * w00 + a10 * w10 + a01 * w01 + a11 * w11) * invW;
    vec4 blended = (c00 * w00 + c10 * w10 + c01 * w01 + c11 * w11) * invW;
    float edgeSoft = smoothstep(0.02, 0.25, wSum);
    return blended * edgeSoft;
}

// ─────────────────────────── Step 3 电影级薄膜干涉 / 8-Tap 能量守恒星场 / 距离自适应线宽 AA ───────────────────────────

// 6 波长物理薄膜虹彩干涉（415 ~ 650 nm 精确斯涅尔光程差 Δ = 2·n·d·cosθ_t 积分至 Rec.709 线性色）
// 相比 3 波长近似可平滑还原冷青→冰蓝→电紫→珍珠银→微金的真实多层镀膜珠光，绝无廉价荧光断层
vec3 stThinFilmIridescence6Band(float cosTheta, float thicknessNm, float ior) {
    float c = stSaturate(cosTheta);
    float n = max(ior, 1.05);
    float sin2I = max(0.0, 1.0 - c * c);
    float cosT = sqrt(max(1.0 - sin2I / (n * n), 0.04));
    float opd = 2.0 * n * thicknessNm * cosT;

    // 6 个可见光代表波长（nm）：深红 650, 琥珀 590, 翠绿 540, 冰青 500, 钴蓝 460, 极紫 415
    const float lam[6] = float[6](650.0, 590.0, 540.0, 500.0, 460.0, 415.0);
    // 对应归一化 CIE 1931 -> 线性 Rec.709 响应权重（总和约等于白点 (1, 1, 1)）
    const vec3 wRgb[6] = vec3[6](
        vec3(0.62, 0.04, 0.00),
        vec3(0.46, 0.32, 0.00),
        vec3(0.05, 0.56, 0.06),
        vec3(0.00, 0.24, 0.34),
        vec3(0.02, 0.06, 0.54),
        vec3(0.14, 0.00, 0.34)
    );

    vec3 acc = vec3(0.0);
    for (int i = 0; i < 6; i++) {
        // 含半波损失 π 偏移（空气→高折射膜面）
        float phase = (ST_TAU * opd) / lam[i] + ST_PI;
        float refl = 0.5 + 0.5 * cos(phase);
        acc += wRgb[i] * refl;
    }
    return max(stSanitize(acc * 0.92), vec3(0.0));
}

// 2×2×2（8-tap）无网格裁切能量守恒 3D 球面星场：
// 利用调用方预求的像素角足迹 angFootprint 自动衰减亚像素频率并按 (r0 / rDraw)² 守恒总亮度，彻底零闪烁
vec3 stStarfield8TapConserved(vec3 dir, float scale, float time, float angFootprint) {
    vec3 d = normalize(dir);
    vec3 p = d * scale;
    vec3 base = floor(p - 0.5);
    vec3 frac = p - base;

    float foot = clamp(angFootprint * scale * 1.10, 0.012, 0.34);
    // 当像素角足迹覆盖大半个网格单元时平滑衰减，防止极端远距出现高频噪海
    float nyquistAtten = 1.0 - smoothstep(0.18, 0.34, foot);
    if (nyquistAtten <= 0.002) {
        return vec3(0.0);
    }

    vec3 total = vec3(0.0);
    for (int ix = 0; ix <= 1; ix++) {
        for (int iy = 0; iy <= 1; iy++) {
            for (int iz = 0; iz <= 1; iz++) {
                vec3 off = vec3(float(ix), float(iy), float(iz));
                vec3 cell = base + off;
                vec3 rnd = stHash33(cell);
                if (rnd.x > 0.30) {
                    continue;
                }
                vec3 starLocal = off + 0.16 + 0.68 * fract(rnd * 7.31 + vec3(0.13, 0.47, 0.81));
                vec3 delta = frac - starLocal;
                float dist2 = dot(delta, delta);
                float r0 = mix(0.022, 0.062, rnd.y * rnd.y);
                float rDraw = max(r0, foot);
                float areaConserve = (r0 * r0) / max(rDraw * rDraw, 1.0e-5);
                float core = exp(-dist2 / max(rDraw * rDraw * 0.24, 1.0e-5));
                if (core <= 0.001) {
                    continue;
                }
                float mag = stSafePow(rnd.z, 5.2) * 8.5 + 0.18;
                float twinkle = 0.84 + 0.16 * sin(time * (1.7 + rnd.y * 4.5) + rnd.x * ST_TAU);
                float kelvin = mix(4200.0, 30000.0, stSafePow(fract(rnd.y * 13.7 + rnd.z * 5.3), 0.68));
                vec3 col = stBlackbodyApprox(kelvin);
                total += col * (core * mag * twinkle * areaConserve);
            }
        }
    }
    return max(stSanitize(total * nyquistAtten), vec3(0.0));
}

// 距离自适应屏幕空间线宽 AA（总光通量守恒）：
// 金属环与浑天仪细刻度线在远距强制钳位最小屏幕半宽 wDraw = max(w0, dist * aaK)，亮度乘 w0 / wDraw 彻底告别虚线断裂与爆闪
float stDistanceAdaptiveLineAA(float signedDist, float halfWidthWorld, float camDist, float aaK, out float fluxScale) {
    float w0 = max(halfWidthWorld, 1.0e-5);
    float minPixelW = max(camDist * aaK, 1.0e-5);
    float wDraw = max(w0, minPixelW);
    fluxScale = clamp(w0 / wDraw, 0.04, 1.0);
    float aa = max(minPixelW * 0.85, 1.0e-5);
    return 1.0 - smoothstep(wDraw - aa, wDraw + aa, abs(signedDist));
}

// ─────────────────────────── Step 3.5 终极视觉光学库（无极点 3D 深空 / 星座星图 / 各向异性拉丝金属） ───────────────────────────

// 精确点到 2D 线段欧氏距离（零动态分支，用于星窗精密星座连线与天文刻度）
float stSegmentDist2D(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = stSaturate(dot(pa, ba) / max(dot(ba, ba), 1.0e-6));
    return length(pa - ba * h);
}

// 带 4 芒微型衍射十字星芒的 2×2×2（8-tap）无极点 3D 球面星场（支持外接物理黑体 LUT 与面积能量守恒）
vec3 stStarLayer3DConserved(
    vec3 dir,
    float scale,
    float time,
    float angFoot,
    float densityThreshold,
    float brightScale,
    bool withCrossSpark,
    sampler2D blackbodyLut,
    float useLut
) {
    vec3 d = normalize(dir);
    vec3 p = d * scale;
    vec3 base = floor(p - 0.5);
    vec3 frac = p - base;

    float foot = clamp(angFoot * scale * 1.12, 0.010, 0.34);
    float nyquist = 1.0 - smoothstep(0.18, 0.34, foot);
    if (nyquist <= 0.002) {
        return vec3(0.0);
    }

    // 构造稳定切向正交基，使 4 芒微型衍射星芒严格垂直于视线球面
    vec3 bT, bB;
    stSafeOrthoBasis(d, bT, bB);

    vec3 total = vec3(0.0);
    for (int ix = 0; ix <= 1; ix++) {
        for (int iy = 0; iy <= 1; iy++) {
            for (int iz = 0; iz <= 1; iz++) {
                vec3 off = vec3(float(ix), float(iy), float(iz));
                vec3 cell = base + off;
                vec3 rnd = stHash33(cell);
                if (rnd.x > densityThreshold) {
                    continue;
                }
                vec3 starLocal = off + 0.16 + 0.68 * fract(rnd * 7.31 + vec3(0.13, 0.47, 0.81));
                vec3 delta = frac - starLocal;
                float dist2 = dot(delta, delta);
                float r0 = mix(0.020, 0.056, rnd.y * rnd.y);
                float rDraw = max(r0, foot);
                float conserve = (r0 * r0) / max(rDraw * rDraw, 1.0e-5);
                float core = exp(-dist2 / max(rDraw * rDraw * 0.22, 1.0e-5));

                float spark = 0.0;
                if (withCrossSpark && rnd.z > 0.70 && dist2 < 0.18) {
                    vec2 proj = vec2(dot(delta, bT), dot(delta, bB));
                    float sx = exp(-abs(proj.y) * 44.0 - abs(proj.x) * 8.5);
                    float sy = exp(-abs(proj.x) * 44.0 - abs(proj.y) * 8.5);
                    spark = (sx + sy) * 0.62 * max(1.0 - sqrt(dist2) * 2.5, 0.0);
                }

                float signal = core + spark;
                if (signal <= 0.001) {
                    continue;
                }
                float mag = (stSafePow(rnd.z, 4.6) * 7.8 + 0.20) * brightScale;
                float twinkle = 0.82 + 0.18 * sin(time * (1.8 + rnd.y * 4.8) + rnd.x * ST_TAU);
                float kelvin = mix(4800.0, 34000.0, stSafePow(fract(rnd.y * 13.7 + rnd.z * 5.3), 0.62));
                vec3 col = (useLut > 0.5) ? stSampleBlackbodyLut(blackbodyLut, kelvin) : stBlackbodyApprox(kelvin);
                // 极亮主星微微偏向无尽星空切伦科夫冰青×恒星白母题
                col = mix(col, vec3(0.36, 0.94, 1.00), (rnd.z > 0.72) ? 0.24 : 0.10);
                total += col * (signal * mag * twinkle * conserve);
            }
        }
    }
    return max(stSanitize(total * nyquist), vec3(0.0));
}

// 完全无极点、无 ±π 接缝的 3D 球面极夜深空星渊（刀身内芯 / 刀光切片 / 观测翼星窗统一底层美学）
// 严格遵循设计总纲：深蓝黑极夜暗部 + 真实暗尘埃裂谷 + 切伦科夫冰青/伽马电紫旋度星云丝 + 3 深度层 3D 能量守恒星海
vec3 stCosmicAbyss3D(
    vec3 worldDir,
    vec3 parallaxShift3D,
    float time,
    float angFoot,
    sampler2D blackbodyLut,
    float useLut,
    float nebulaBoost
) {
    vec3 d = normalize(worldDir);
    // 缓慢宇宙天球进动（绝不引起晕眩，赋予星渊活体生命感）
    float rotA = time * 0.018;
    float ca = cos(rotA);
    float sa = sin(rotA);
    vec3 dRot = vec3(d.x * ca - d.z * sa, d.y, d.x * sa + d.z * ca);

    // 倾斜银道带与双尺度 3D 域扭曲星云（无极点奇异性）
    vec3 galAxis = normalize(vec3(0.34, 0.84, -0.42));
    float galLat = dot(dRot, galAxis);
    float galBand = exp(-galLat * galLat * 11.5);

    vec3 nebP = dRot * 2.65 + parallaxShift3D * 0.45 + vec3(time * 0.014, -time * 0.009, time * 0.011);
    float fA = stFbm3(nebP);
    float fB = stFbm3(nebP * 2.15 + vec3(fA * 1.45 - 0.35, -fA * 1.10, fA * 0.95));
    // 高阶锐利电离星际纤维丝缕
    float filament = stSafePow(1.0 - abs(fB * 2.0 - 1.0), 4.0);
    // 真实暗尘埃吸收裂谷（践行“一半画面是暗的”，造出深不见底的立体反差）
    float dustRift = smoothstep(0.42, 0.74, stFbm3(dRot * 4.2 - vec3(fA * 0.9, 0.25, -fB * 0.7))) * (0.45 + 0.55 * galBand);
    float dustTrans = 1.0 - dustRift * 0.76;

    vec3 deepVoid = vec3(0.0009, 0.0024, 0.0115);
    vec3 cyanNeb = vec3(0.022, 0.44, 0.78) * smoothstep(0.28, 0.82, fA) * (0.38 + 0.85 * galBand);
    vec3 violetNeb = vec3(0.20, 0.06, 0.62) * smoothstep(0.36, 0.86, fB) * (0.32 + 0.72 * galBand);
    vec3 hotFilament = vec3(0.18, 0.90, 1.00) * filament * (0.55 + 0.75 * galBand);

    vec3 bg = deepVoid + ((cyanNeb + violetNeb) * 0.44 + hotFilament * 0.52) * nebulaBoost * dustTrans;

    // 3 层深度递进 3D 球面能量守恒星场（各自施加递进视差偏移，转视角呈现真正立体视差纵深）
    vec3 dNear = normalize(dRot + parallaxShift3D * 0.22);
    vec3 dMid  = normalize(dRot + parallaxShift3D * 0.11);
    vec3 dFar  = normalize(dRot + parallaxShift3D * 0.04);

    vec3 starsNear = stStarLayer3DConserved(dNear, 13.5, time, angFoot, 0.24, 1.38, true,  blackbodyLut, useLut);
    vec3 starsMid  = stStarLayer3DConserved(dMid,  26.0, time, angFoot, 0.30, 0.76, false, blackbodyLut, useLut);
    vec3 starsFar  = stStarLayer3DConserved(dFar,  48.0, time, angFoot, 0.35, 0.42, false, blackbodyLut, useLut);

    // 暗尘埃只部分遮蔽中/深层星辰，前景亮导航星完整穿透，形成强烈的层次纵深
    vec3 accum = bg + starsNear + starsMid * (0.45 + 0.55 * dustTrans) + starsFar * dustTrans;
    return max(stSanitize(accum), vec3(0.0));
}

// 观测翼内嵌动态精密星座连线与天文极坐标星图（每片羽翼独立 seed，全部采用距离自适应线宽 AA 零闪烁）
vec3 stConstellationWindow(vec2 uv, float seed, float time, float camDist, float aaK) {
    // 1. 精密极坐标测绘弧网与辐射经线
    vec2 origin = vec2(0.06, 0.50);
    vec2 p = (uv - origin) * vec2(1.0, 0.56);
    float r = length(p);
    float a = stSafeAtan(p.y, p.x);

    float fluxR, fluxA;
    float arcRings = stDistanceAdaptiveLineAA(fract(r * 8.0) - 0.5, 0.016, camDist, aaK * 3.4, fluxR);
    float radSpokes = stDistanceAdaptiveLineAA(fract(a * (10.0 / ST_PI)) - 0.5, 0.015, camDist, aaK * 3.4, fluxA);
    // 沿外弧微游标刻度短线
    float subTick = stDistanceAdaptiveLineAA(fract(a * (40.0 / ST_PI)) - 0.5, 0.012, camDist, aaK * 3.8, fluxA)
        * smoothstep(0.06, 0.0, abs(fract(r * 8.0) - 0.5));

    // 2. 6 节点动态星座连线（随每片翼独立 seed 排布独一无二的星座图谱）
    vec2 nodes[6];
    for (int i = 0; i < 6; i++) {
        float fi = float(i);
        vec3 h = stHash33(vec3(fi * 3.17 + seed * 37.0, seed * 19.3 + 1.7, fi * 7.13));
        float nx = mix(0.14, 0.88, (fi + 0.22 + 0.56 * h.x) / 6.0);
        float ny = mix(0.20, 0.80, h.y);
        nodes[i] = vec2(nx, ny);
    }

    float lineMask = 0.0;
    float pulseMask = 0.0;
    float nodeGlow = 0.0;
    for (int i = 0; i < 6; i++) {
        vec2 dn = uv - nodes[i];
        float d2 = dot(dn * vec2(1.0, 0.42), dn * vec2(1.0, 0.42));
        float twinkle = 0.72 + 0.28 * sin(time * 3.1 + float(i) * 1.9 + seed * ST_TAU);
        // 导航节点自带精致 4 芒微型十字星标
        float core = exp(-d2 * 1800.0);
        float crossS = (exp(-abs(dn.y) * 95.0 - abs(dn.x) * 18.0) + exp(-abs(dn.x) * 65.0 - abs(dn.y) * 32.0)) * 0.45 * exp(-d2 * 90.0);
        nodeGlow += (core * 1.45 + crossS) * twinkle;

        if (i < 5) {
            float segD = stSegmentDist2D(uv, nodes[i], nodes[i + 1]);
            float fluxSeg;
            float segL = stDistanceAdaptiveLineAA(segD, 0.0032, camDist, aaK * 1.25, fluxSeg);
            lineMask = max(lineMask, segL * fluxSeg);

            // 沿星座连线流动的遥测光粒脉冲
            vec2 ab = nodes[i + 1] - nodes[i];
            float tSeg = stSaturate(dot(uv - nodes[i], ab) / max(dot(ab, ab), 1.0e-5));
            float pWave = exp(-pow((fract(tSeg - time * 0.42 + float(i) * 0.23 + seed) - 0.5) * 9.0, 2.0));
            pulseMask = max(pulseMask, segL * fluxSeg * pWave);
        }
    }

    vec3 gridCol = vec3(0.10, 0.76, 0.96) * ((arcRings * fluxR * 0.34 + radSpokes * fluxA * 0.26 + subTick * 0.28));
    vec3 constCol = vec3(0.26, 0.92, 1.00) * (lineMask * 0.78) + vec3(0.95, 0.99, 1.00) * (pulseMask * 1.35 + nodeGlow * 1.15);
    return max(stSanitize(gridCol + constCol), vec3(0.0));
}

// 各向异性拉丝航天金属着色（结合 6 波长氧化薄膜珠光，供浑天仪环、立体翼骨外框与刀身护手统一使用）
vec3 stAnisoBrushedMetal(
    vec3 N,
    vec3 V,
    vec3 T,
    vec3 L,
    vec3 baseAlbedo,
    vec3 irid,
    float roughT,
    float roughB,
    float filmWeight
) {
    vec3 B = normalize(cross(N, T));
    vec3 H = normalize(L + V);
    float ndl = stSaturate(dot(N, L));
    float ndv = max(abs(dot(N, V)), 0.02);
    float ndh = stSaturate(dot(N, H));
    float tdh = dot(T, H);
    float bdh = dot(B, H);

    // Ward 各向异性微面元分布近似（沿拉丝方向拖长冷银金属高光带）
    float aT = max(roughT, 0.06);
    float aB = max(roughB, 0.06);
    float expo = -((tdh * tdh) / (aT * aT) + (bdh * bdh) / (aB * aB)) / max(ndh * ndh + 0.08, 0.08);
    float specAniso = exp(clamp(expo, -20.0, 0.0)) * (0.28 / (aT * aB)) * (0.35 + 0.65 * ndl);
    float specBroad = stSafePow(ndh, 12.0) * 0.28;

    float fres = stSafePow(1.0 - ndv, 3.4);
    // 上下双半球环境天光反射（暗蓝深空顶光 + 冷灰地反，彻底消除金属塑料感）
    vec3 hemiEnv = mix(vec3(0.05, 0.09, 0.16), vec3(0.24, 0.42, 0.64), N.y * 0.5 + 0.5);
    vec3 specTint = mix(vec3(0.76, 0.90, 1.00), irid, filmWeight);

    vec3 diffuse = baseAlbedo * (hemiEnv * 0.65 + vec3(0.88, 0.95, 1.00) * (ndl * 0.82));
    vec3 specular = specTint * (specAniso * 0.52 + specBroad * 0.35 + fres * 0.68);
    return max(stSanitize(diffuse + specular), vec3(0.0));
}

// ─────────────────────────── Step 3.6 四阶线性 HDR 动态范围纪律 / 动态相变色域 / 武器与翼窗 4/8 芒呼吸主星 ───────────────────────────

// 保色相软膝盖能量上限（峰值趋近 1 / kneeK）：
// 防止浑天仪三环重叠、护手法阵环或多层刀光叠加进入 AgX 泄白区，同时 100% 守护冰青/星金/电紫宝石色相不发灰
vec3 stSoftKneeClamp(vec3 c, float kneeK) {
    vec3 safeC = max(stSanitize(c), vec3(0.0));
    float peak = max(safeC.r, max(safeC.g, safeC.b));
    if (peak <= 1.0e-5) {
        return vec3(0.0);
    }
    return safeC * (1.0 / (1.0 + peak * max(kneeK, 0.0)));
}

// Step 7.5 无尽星空全域统一深空星穹色板（纯正极夜蓝黑 / 切伦科夫冰青 / 炽星白 / 极光深靛 R<=0.34 / 克制星金，彻底消除粉紫绯红偏色）
vec3 stPhaseAbyss(float phase) {
    float p = stSaturate(phase);
    return mix(vec3(0.0012, 0.0030, 0.0115), vec3(0.0032, 0.0070, 0.0225), p);
}

vec3 stPhaseNebulaCyan(float phase) {
    float p = stSaturate(phase);
    return mix(vec3(0.035, 0.68, 0.99), vec3(0.16, 0.93, 1.00), p);
}

vec3 stPhaseNebulaViolet(float phase) {
    float p = stSaturate(phase);
    return mix(vec3(0.11, 0.24, 0.94), vec3(0.28, 0.34, 0.98), p);
}

vec3 stPhaseNebulaRose(float phase) {
    float p = stSaturate(phase);
    return mix(vec3(0.18, 0.56, 0.98), vec3(0.68, 0.89, 1.00), p);
}

vec3 stPhaseAstroGold(float phase) {
    float p = stSaturate(phase);
    return mix(vec3(0.96, 0.78, 0.40), vec3(1.00, 0.88, 0.58), p);
}

vec3 stPhaseStarWhite(float phase) {
    float p = stSaturate(phase);
    return mix(vec3(0.94, 0.985, 1.00), vec3(0.97, 0.995, 1.00), p);
}

// 武器刃面 / 观测星翼 / 圣物图标专用：高辨识度无极点 3D 4 芒 / 8 芒呼吸主星（原创 2×2×2 球面单元算法）
// 相比远景天穹星场放宽窄刃 Nyquist 下限并采用缓和面积补偿，确保窄刀身与翼窗中星辰颗颗璀璨，仅 <3% 针尖核入第 3 阶激发精准星芒
vec3 stWeaponHeroStars3D(
    vec3 worldDir,
    vec3 parallax3D,
    float time,
    float angFoot,
    float phase,
    sampler2D blackbodyLut,
    float useLut
) {
    vec3 total = vec3(0.0);
    vec3 cyanTint = stPhaseNebulaCyan(phase);
    vec3 violetTint = stPhaseNebulaViolet(phase);
    vec3 whiteTint = stPhaseStarWhite(phase);

    // 双尺度层：Layer 0 稀疏 8 芒宝石主星（scale=10.5），Layer 1 中密 4 芒闪烁碎钻星（scale=20.5）
    for (int layer = 0; layer < 2; layer++) {
        float scale = (layer == 0) ? 10.5 : 20.5;
        float density = (layer == 0) ? 0.22 : 0.28;
        float rotRate = (layer == 0) ? 0.022 : -0.015;
        float ca = cos(time * rotRate + float(layer) * 1.1);
        float sa = sin(time * rotRate + float(layer) * 1.1);
        vec3 baseDir = normalize(worldDir + parallax3D * ((layer == 0) ? 0.26 : 0.14));
        vec3 d = normalize(vec3(baseDir.x * ca - baseDir.z * sa, baseDir.y, baseDir.x * sa + baseDir.z * ca));

        vec3 p = d * scale;
        vec3 cellBase = floor(p - 0.5);
        vec3 cellFrac = p - cellBase;

        float foot = clamp(angFoot * scale * 0.95, 0.012, 0.30);
        // 放宽窄刃 Nyquist 下限至 0.34，杜绝细刀刃上星芒被过度衰减至不可见
        float nyquist = max(1.0 - smoothstep(0.22, 0.42, foot), 0.34);

        vec3 bT, bB;
        stSafeOrthoBasis(d, bT, bB);

        vec3 layerSum = vec3(0.0);
        for (int ix = 0; ix <= 1; ix++) {
            for (int iy = 0; iy <= 1; iy++) {
                for (int iz = 0; iz <= 1; iz++) {
                    vec3 off = vec3(float(ix), float(iy), float(iz));
                    vec3 cell = cellBase + off;
                    vec3 rnd = stHash33(cell + vec3(float(layer) * 17.3));
                    if (rnd.x > density) {
                        continue;
                    }
                    vec3 starLocal = off + 0.18 + 0.64 * fract(rnd * 8.13 + vec3(0.21, 0.53, 0.77));
                    vec3 delta = cellFrac - starLocal;
                    float dist2 = dot(delta, delta);
                    if (dist2 > 0.24) {
                        continue;
                    }

                    float r0 = (layer == 0) ? mix(0.026, 0.062, rnd.y * rnd.y) : mix(0.020, 0.044, rnd.y * rnd.y);
                    float rDraw = max(r0, foot * 0.72);
                    float softConserve = stSafePow((r0 * r0) / max(rDraw * rDraw, 1.0e-5), 0.42);
                    float core = exp(-dist2 / max(rDraw * rDraw * 0.20, 1.0e-5));

                    // 4 芒主十字衍射 + 顶档宝石主星（layer 0 且 rnd.z > 0.68）叠加 45° 8 芒星辉
                    float spike = 0.0;
                    if ((layer == 0 && rnd.z > 0.44) || (layer == 1 && rnd.z > 0.76)) {
                        vec2 proj = vec2(dot(delta, bT), dot(delta, bB));
                        float env = max(1.0 - sqrt(dist2) * 2.15, 0.0);
                        float sx = exp(-abs(proj.y) * 52.0 - abs(proj.x) * 8.5);
                        float sy = exp(-abs(proj.x) * 52.0 - abs(proj.y) * 8.5);
                        spike = (sx + sy) * 0.85 * env;
                        if (layer == 0 && rnd.z > 0.68) {
                            vec2 diag = vec2(proj.x + proj.y, proj.x - proj.y) * 0.70710678;
                            float dx = exp(-abs(diag.y) * 58.0 - abs(diag.x) * 12.5);
                            float dy = exp(-abs(diag.x) * 58.0 - abs(diag.y) * 12.5);
                            spike += (dx + dy) * 0.52 * env;
                        }
                    }

                    float sig = core + spike;
                    if (sig <= 0.001) {
                        continue;
                    }

                    // 平滑宝石呼吸脉动（零高频刺眼频闪）
                    float breathPhase = 0.5 + 0.5 * sin(time * (1.4 + rnd.y * 3.1) + rnd.x * ST_TAU);
                    float breath = 0.52 + 0.48 * breathPhase * breathPhase;
                    float mag = (layer == 0)
                        ? (stSafePow(rnd.z, 3.6) * 4.6 + 0.36)
                        : (stSafePow(rnd.z, 4.2) * 2.6 + 0.18);

                    float kelvin = mix(5400.0, 36000.0, stSafePow(fract(rnd.y * 11.9 + rnd.z * 7.1), 0.58));
                    vec3 bbCol = (useLut > 0.5) ? stSampleBlackbodyLut(blackbodyLut, kelvin) : stBlackbodyApprox(kelvin);
                    vec3 accent = mix(cyanTint, violetTint, smoothstep(0.35, 0.85, fract(rnd.x * 19.7)));
                    vec3 starCol = mix(bbCol, accent, 0.34);
                    // 仅针尖核心向恒星白热聚拢，星芒外沿保持高饱和蓝青/电紫/相变绯红
                    starCol = mix(starCol, whiteTint, stSaturate(core * 0.72));

                    layerSum += starCol * (sig * mag * breath * softConserve);
                }
            }
        }
        total += layerSum * nyquist;
    }
    return max(stSanitize(total), vec3(0.0));
}

// 四阶 HDR 能量校准版 3D 无极点极夜星渊（支持 BladePhase 动态双色域相变）
// 严格守住第 0 阶极夜底幕 + 第 1 阶（0.10~0.52）高饱和星云与暗尘埃裂谷，绝不洗白
vec3 stCosmicAbyss3DPhase(
    vec3 worldDir,
    vec3 parallaxShift3D,
    float time,
    float angFoot,
    float phase,
    sampler2D blackbodyLut,
    float useLut,
    float nebulaBoost
) {
    vec3 d = normalize(worldDir);
    float rotA = time * 0.018;
    float ca = cos(rotA);
    float sa = sin(rotA);
    vec3 dRot = vec3(d.x * ca - d.z * sa, d.y, d.x * sa + d.z * ca);

    vec3 galAxis = normalize(vec3(0.34, 0.84, -0.42));
    float galLat = dot(dRot, galAxis);
    float galBand = exp(-galLat * galLat * 10.5);

    vec3 nebP = dRot * 2.55 + parallaxShift3D * 0.42 + vec3(time * 0.014, -time * 0.009, time * 0.011);
    float fA = stFbm3(nebP);
    float fB = stFbm3(nebP * 2.10 + vec3(fA * 1.40 - 0.35, -fA * 1.05, fA * 0.90));
    float fC = stFbm3(nebP * 3.10 - vec3(fB * 0.95, fA * 0.85, -0.4));
    float filament = stSafePow(1.0 - abs(fB * 2.0 - 1.0), 4.2);

    // 真实深邃暗尘埃吸收裂谷（保证约一半底幕保持暗邃，白昼下对比度极强）
    float dustRift = smoothstep(0.38, 0.72, stFbm3(dRot * 4.0 - vec3(fA * 0.95, 0.25, -fB * 0.75))) * (0.50 + 0.50 * galBand);
    float dustTrans = 1.0 - dustRift * 0.82;

    vec3 deepVoid = stPhaseAbyss(phase);
    vec3 cCyan = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cRose = stPhaseNebulaRose(phase);

    // 严控星云主体位于 Linear 0.08~0.50（第 1 阶），饱含钴青/紫罗兰/樱紫层次而零泄白
    vec3 nebBody = cCyan * (smoothstep(0.32, 0.82, fA) * (0.20 + 0.42 * galBand))
        + cViolet * (smoothstep(0.34, 0.84, fB) * (0.24 + 0.46 * galBand))
        + cRose * (smoothstep(0.50, 0.90, fC) * (0.14 + 0.26 * galBand));
    vec3 hotFil = mix(cCyan, cRose, 0.30 + 0.25 * phase) * (filament * (0.22 + 0.32 * galBand));

    vec3 bg = deepVoid + (nebBody * 0.42 + hotFil * 0.45) * nebulaBoost * dustTrans;

    // 中远层微星海（压实宇宙纵深，不与表层 stWeaponHeroStars3D 抢戏）
    vec3 dMid = normalize(dRot + parallaxShift3D * 0.11);
    vec3 dFar = normalize(dRot + parallaxShift3D * 0.04);
    vec3 starsMid = stStarLayer3DConserved(dMid, 26.0, time, angFoot, 0.28, 0.54, false, blackbodyLut, useLut);
    vec3 starsFar = stStarLayer3DConserved(dFar, 48.0, time, angFoot, 0.34, 0.30, false, blackbodyLut, useLut);

    vec3 accum = bg + starsMid * (0.42 + 0.58 * dustTrans) + starsFar * dustTrans;
    return max(stSanitize(accum), vec3(0.0));
}

// 观测翼内嵌天文星金 × 切伦科夫冰青精密星座星图（Step 3.6：三色分频、克制线宽不抢体积星云主体）
vec3 stConstellationWindowGold(vec2 uv, float seed, float time, float camDist, float aaK, float phase) {
    vec2 origin = vec2(0.06, 0.50);
    vec2 p = (uv - origin) * vec2(1.0, 0.56);
    float r = length(p);
    float a = stSafeAtan(p.y, p.x);

    float fluxR, fluxA;
    float arcRings = stDistanceAdaptiveLineAA(fract(r * 8.0) - 0.5, 0.011, camDist, aaK * 3.2, fluxR);
    float radSpokes = stDistanceAdaptiveLineAA(fract(a * (10.0 / ST_PI)) - 0.5, 0.010, camDist, aaK * 3.2, fluxA);
    float subTick = stDistanceAdaptiveLineAA(fract(a * (40.0 / ST_PI)) - 0.5, 0.009, camDist, aaK * 3.6, fluxA)
        * smoothstep(0.05, 0.0, abs(fract(r * 8.0) - 0.5));

    vec2 nodes[6];
    for (int i = 0; i < 6; i++) {
        float fi = float(i);
        vec3 h = stHash33(vec3(fi * 3.17 + seed * 37.0, seed * 19.3 + 1.7, fi * 7.13));
        float nx = mix(0.14, 0.88, (fi + 0.22 + 0.56 * h.x) / 6.0);
        float ny = mix(0.20, 0.80, h.y);
        nodes[i] = vec2(nx, ny);
    }

    float lineMask = 0.0;
    float pulseMask = 0.0;
    float nodeCore = 0.0;
    float nodeSpark = 0.0;
    for (int i = 0; i < 6; i++) {
        vec2 dn = uv - nodes[i];
        float d2 = dot(dn * vec2(1.0, 0.42), dn * vec2(1.0, 0.42));
        float twinkle = 0.66 + 0.34 * sin(time * 2.8 + float(i) * 1.9 + seed * ST_TAU);
        float core = exp(-d2 * 2200.0);
        float crossS = (exp(-abs(dn.y) * 105.0 - abs(dn.x) * 20.0) + exp(-abs(dn.x) * 72.0 - abs(dn.y) * 36.0)) * 0.42 * exp(-d2 * 105.0);
        nodeCore += core * twinkle;
        nodeSpark += crossS * twinkle;

        if (i < 5) {
            float segD = stSegmentDist2D(uv, nodes[i], nodes[i + 1]);
            float fluxSeg;
            float segL = stDistanceAdaptiveLineAA(segD, 0.0024, camDist, aaK * 1.20, fluxSeg);
            lineMask = max(lineMask, segL * fluxSeg);

            vec2 ab = nodes[i + 1] - nodes[i];
            float tSeg = stSaturate(dot(uv - nodes[i], ab) / max(dot(ab, ab), 1.0e-5));
            float pWave = exp(-pow((fract(tSeg - time * 0.38 + float(i) * 0.23 + seed) - 0.5) * 10.0, 2.0));
            pulseMask = max(pulseMask, segL * fluxSeg * pWave);
        }
    }

    vec3 cyanLine = stPhaseNebulaCyan(phase);
    vec3 goldTint = stPhaseAstroGold(phase);
    vec3 whiteCore = stPhaseStarWhite(phase);

    vec3 gridCol = cyanLine * (arcRings * fluxR * 0.16 + radSpokes * fluxA * 0.12)
        + goldTint * (subTick * 0.22);
    vec3 constCol = mix(cyanLine, goldTint, 0.42) * (lineMask * 0.48)
        + goldTint * (pulseMask * 0.92 + nodeSpark * 0.85)
        + whiteCore * (nodeCore * 1.45);
    return max(stSanitize(gridCol + constCol), vec3(0.0));
}
