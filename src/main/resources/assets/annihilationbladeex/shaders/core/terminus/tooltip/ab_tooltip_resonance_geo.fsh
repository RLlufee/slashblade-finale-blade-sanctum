#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_tooltip_lib.glsl>

// =================================================================================================
// 湮灭之刃交互式黑洞碎镜 Tooltip终端 · 2.5 电影级解析抗锯齿共振几何片元着色器（OpenGL 3.2 Core · 预乘 Alpha）
//   - Kind 0：东方拔刀剑·太刀（Katana）真实反曲弧度 Sori × 单刃切先 Kissaki × 寒钢刃纹 Hamon × 纤薄几何刀镡 Tsuba × 3D 自旋双折面；
//   - Kind 1：水墨丝绸空间裂痕剑气长拖尾；
//   - Kind 2：锻造黑曜鎏金 3D 立体交替金属锁链（强暗曜/锐高光金属对比）；
//   - Kind 3：双层逆旋六芒锚扣与克制逆流炽金星珠；
//   - Kind 4：极轻透全息琥珀双细线过去残影玻璃切片（零糊黄块）；
//   - Kind 5：弯曲过去→现在全息时序轨迹光丝。
//   - 全部几何在片元实时接受 Ø-01 局部球壳逐像素切割（半截纯黑瓷白 CAD / 半截全彩灵刃 + 2px 扫描切痕火花）！
// =================================================================================================

uniform sampler2D Sampler0; // screenCopy（供棱晶剑面与时序玻璃残影做真实背景微折射）
uniform sampler2D Sampler1; // 64x64 蓝噪声

uniform vec2 OutSize;
uniform vec4 ResGeoStyle;  // x=timeSec, y=bpMix(0..1), z=bpScanEdge(0..1), w=guiScale
uniform vec4 ResGeoGlobal; // x=masterAlpha, y=fieldVisAlpha, z=harmonicMix, w=isFrontLayer(0/1)
uniform vec4 VoidZonePx;   // xy=局部球壳中心(GL Y-up), z=半径像素, w=zoneMix(0..1)

in vec2 vScreenPx;
in vec4 vColor;
in vec2 vParam;
in vec4 vMeta;
in vec4 vDirPulse;

out vec4 fragColor;

// 锻造黑曜熔金金属着色（强暗曜基底 + 锐利鎏金镜面高光，彻底告别廉价糊黄）
vec3 evalForgedObsidianGold(float spec, float inBp) {
    vec3 darkObsidian = vec3(0.016, 0.011, 0.026);
    vec3 deepBronze   = vec3(0.56, 0.36, 0.08);
    vec3 pureGold     = vec3(1.00, 0.70, 0.18);
    vec3 specHi       = vec3(1.00, 0.92, 0.60);
    float s = stSaturate(spec);
    vec3 voidCol = mix(darkObsidian, deepBronze, smoothstep(0.18, 0.52, s));
    voidCol = mix(voidCol, pureGold, smoothstep(0.46, 0.78, s));
    voidCol = mix(voidCol, specHi, smoothstep(0.76, 0.98, s));
    vec3 bpCol = mix(vec3(0.006, 0.009, 0.014), vec3(0.96, 0.98, 1.00), smoothstep(0.25, 0.92, s));
    return mix(voidCol, bpCol, inBp);
}

void main() {
    float rawMaster = stSaturate(ResGeoGlobal.x) * stSaturate(ResGeoGlobal.y);
    float masterAlpha = rawMaster * smoothstep(0.002, 0.025, rawMaster);
    float baseAlpha = stSaturate(vColor.a) * masterAlpha;
    if (baseAlpha <= 0.002) {
        discard;
    }

    vec2 safeSize = max(OutSize, vec2(2.0));
    vec2 invOut = 1.0 / safeSize;
    vec2 screenUv = clamp(vScreenPx * invOut, vec2(0.002), vec2(0.998));
    float timeSec = ResGeoStyle.x;
    float guiScale = max(ResGeoStyle.w, 1.0);

    // 所有公共纹理采样与球壳掩码统一置于分支之外（严守 OpenGL 3.2 Core）
    float bn = textureLod(Sampler1, vScreenPx / 64.0, 0.0).r - 0.5;
    vec2 bpWave = abEvalBlueprintWave(screenUv.x, ResGeoStyle.y, ResGeoStyle.z, timeSec, screenUv.y);
    vec2 vzMask = abEvalVoidZoneMask(vScreenPx, VoidZonePx, guiScale, timeSec);
    float inBp = max(bpWave.x, vzMask.x);
    float crossSpark = max(bpWave.y * 0.85, vzMask.y * 1.15);

    int kind = clamp(int(vMeta.x + 0.5), 0, 5);
    float halfW = max(vMeta.w, 1.0);
    float aaPx = max(0.75, 0.65 * guiScale);
    vec3 cPorcelain = vec3(0.96, 0.98, 1.00);
    vec3 cIceWhite  = vec3(0.95, 0.99, 1.00);

    vec3 outPremult = vec3(0.0);
    float outAlpha = 0.0;

    if (kind == 0) {
        // ===================== Kind 0：东方拔刀剑·反曲太刀（Katana）解析 SDF =====================
        // vParam.x = u (-1.0 刀柄尾端 .. -0.38 纤薄刀镡 .. +1.0 锐利切先刀尖)
        // vParam.y = v (-1.0 刃侧包络 .. +1.0 脊侧包络)
        float u = vParam.x;
        float v = vParam.y;

        float tierVal = floor(vMeta.y / 8000.0);
        float rollRad = (mod(vMeta.y, 8000.0) / 8000.0) * ST_TAU;
        float depthZ = clamp((vMeta.z - 10000.0) / 10000.0, -1.0, 1.0);
        float pulse = stSaturate(vDirPulse.w);

        // 东方太刀优雅反曲弧度 Sori（刀身 u > -0.38 微微向刀背方向扬起）
        float bladeU = clamp((u + 0.38) / 1.38, 0.0, 1.0);
        float soriCurve = 0.22 * bladeU * bladeU * smoothstep(-0.42, -0.30, u);
        float vRel = v - soriCurve;

        // 1) 修长单刃太刀刀身（非对称切先 Kissaki：刀背平直冷冽，刀刃丰盈弧收至针尖！）
        float inBladeSpan = smoothstep(-0.40, -0.35, u) * (1.0 - smoothstep(0.99, 1.01, u));
        // 刀背上沿（yTop > 0）直挺至 u=0.88 后极锐收尖；刀刃下沿（yBot < 0）在 u=0.72 起弧拉出漂亮切先！
        float spineW = mix(0.24, 0.14, bladeU) * (1.0 - smoothstep(0.86, 1.00, bladeU));
        float edgeW  = mix(0.28, 0.18, bladeU) * pow(stSaturate(1.0 - pow(bladeU, 3.6)), 0.72);
        // 相对刀身边界的有符号距离（负=刀身内）
        float bladeMid = 0.5 * (spineW - edgeW);
        float bladeHalf = max(0.5 * (spineW + edgeW), 0.001) * inBladeSpan;
        float dBladePx = (abs(vRel - bladeMid) - bladeHalf) * halfW;
        // 刀尖截断防外溢
        float dBladeEndPx = max((-0.38 - u) * halfW * 3.2, (u - 1.0) * halfW * 3.2);
        float sdBlade = max(dBladePx, dBladeEndPx);

        // 2) 纤薄锐利几何菱形刀镡（Tsuba，u ≈ -0.38，干练锋利，绝不是圆钝肥翅膀！）
        float guardX = abs(u + 0.38) / 0.048;
        float guardMaxV = (tierVal < 0.5) ? 0.76 : ((tierVal < 1.5) ? 0.62 : 0.46);
        float guardMetric = guardX + abs(vRel) / guardMaxV;
        float sdGuard = (guardMetric - 1.0) * (guardMaxV * halfW * 0.48);

        // 3) 修长微锥缠柄（Tsuka，u ∈ [-0.96, -0.38]）
        float hiltU = clamp((-u - 0.38) / 0.58, 0.0, 1.0);
        float hiltHalf = mix(0.15, 0.11, hiltU) * smoothstep(-0.36, -0.40, u) * (1.0 - smoothstep(0.95, 1.0, hiltU));
        float sdHilt = max((abs(vRel) - hiltHalf) * halfW, max((u + 0.38) * halfW * 2.5, (-0.96 - u) * halfW * 2.5));

        float signedDistPx = min(sdBlade, min(sdGuard, sdHilt));
        float inside = 1.0 - smoothstep(-aaPx * 0.50, aaPx * 0.72, signedDistPx);
        float edgeRim = exp(-abs(signedDistPx) / max(0.68 * guiScale, 0.58)) * step(abs(u), 1.01);
        float outerHalo = exp(-max(signedDistPx, 0.0) / max(2.6 * guiScale, 1.8)) * smoothstep(1.02, 0.60, abs(u));

        // 3D 双折镐造刃面（Shinogi-zukuri）：刀背侧为暗曜寒钢、刀刃侧为炽白/青金刃纹（Hamon），随滚转翻光！
        float shinogiLine = exp(-abs(vRel - 0.03) * halfW / max(0.58 * guiScale, 0.50)) * inBladeSpan * (1.0 - smoothstep(0.86, 0.99, bladeU));
        // 刀刃锋线（最亮一缕冷刃光）
        float hamonLine = exp(-abs(vRel + edgeW * 0.85) * halfW / max(0.62 * guiScale, 0.52)) * inBladeSpan;
        float rollLight = sin(rollRad + u * 1.1);
        float isEdgeSide = 1.0 - smoothstep(-0.04, 0.06, vRel); // 1=刀刃迎光面, 0=刀背暗钢面
        float facetLit = stSaturate(mix(0.22, 0.92, isEdgeSide) + 0.24 * rollLight * (isEdgeSide * 2.0 - 1.0));
        // 柄部精细菱形缠带暗纹（Tsuka-ito）
        float hiltWrap = smoothstep(0.45, 0.85, abs(sin((u + 0.38) * 44.0))) * step(u, -0.40) * 0.35;
        float guardPin = exp(-length(vec2((u + 0.38) * 14.0, vRel * 4.5)) * 2.4) * (tierVal < 1.5 ? 0.85 : 0.40);
        float tipGlint = exp(-length(vec2((u - 0.97) * 12.0, vRel * 5.0)) * 2.6);

        // 克制背景微折射（赋予棱晶灵刃通透玻璃寒钢实体感）
        vec2 bladeDir = normalize(vDirPulse.xy + vec2(1.0e-4, 0.0));
        vec2 bladePerp = vec2(-bladeDir.y, bladeDir.x);
        vec2 refrOff = (bladePerp * ((isEdgeSide * 2.0 - 1.0) * 4.5 * guiScale) + bladeDir * (2.0 * guiScale)) * invOut;
        vec3 bgRefr = textureLod(Sampler0, clamp(screenUv + refrOff, vec2(0.002), vec2(0.998)), 0.0).rgb;

        float depthGain = mix(0.68, 1.04, smoothstep(-0.85, 0.85, depthZ));
        vec3 baseTint = vColor.rgb;
        vec3 coldSteelBack = vec3(0.014, 0.013, 0.036) + baseTint * 0.14;
        vec3 litEdgeCol = mix(baseTint * 0.88, cIceWhite, 0.32 + 0.28 * facetLit);
        vec3 bodyVoid = mix(coldSteelBack, litEdgeCol, facetLit * 0.82);
        // 刀柄压深黑曜 + 细缠纹微光
        bodyVoid = mix(bodyVoid, vec3(0.012, 0.010, 0.026) + baseTint * hiltWrap, step(u, -0.40));
        bodyVoid = mix(bodyVoid, bgRefr * (0.55 + 0.45 * baseTint), 0.20 * inBladeSpan);
        bodyVoid *= depthGain;

        vec3 glowVoid = baseTint * (edgeRim * (0.68 + pulse * 0.32) + outerHalo * (0.20 + pulse * 0.16) + hamonLine * 0.65)
                      + cIceWhite * (shinogiLine * (0.76 + 0.24 * abs(rollLight)) + hamonLine * 0.52 + edgeRim * 0.26 + guardPin * 0.72 + tipGlint * 0.62);
        glowVoid *= depthGain;

        // 蓝图态 / Ø-01 局部球壳内：100% 极锐纯黑工程三视图太刀线稿（清晰露出镐造刀脊、切先弧与刀镡基准线！）
        float cadSpine = shinogiLine * (0.65 + 0.35 * smoothstep(0.0, 0.3, sin(u * 32.0)));
        vec3 bodyBp = vec3(0.003, 0.005, 0.008);
        vec3 glowBp = cPorcelain * (edgeRim * 0.96 + cadSpine * 0.78 + guardPin * 0.62 + outerHalo * 0.08);

        vec3 bodyCol = mix(bodyVoid, bodyBp, inBp);
        vec3 glowCol = mix(glowVoid, glowBp, inBp);
        // 穿越 Ø-01 边界瞬间燃起 2px 瓷白激光测绘切痕
        glowCol += cPorcelain * (crossSpark * (inside * 1.15 + edgeRim * 0.90));

        float bodyA = stSaturate(inside * 0.94 * baseAlpha);
        vec3 tonedGlow = (glowCol / (vec3(1.0) + glowCol * 0.50)) * baseAlpha;
        outPremult = bodyCol * bodyA + tonedGlow;
        outAlpha = stSaturate(bodyA + max(edgeRim, outerHalo * 0.25) * baseAlpha * 0.30);

    } else if (kind == 1) {
        // ===================== Kind 1：水墨丝绸空间裂痕长剑气拖尾 =====================
        float u = stSaturate(vParam.x);
        float absV = abs(vParam.y);
        float widthEnv = mix(0.14, 0.95, pow(u, 0.78));
        float vNorm = absV / max(widthEnv, 0.05);
        float coreHair = exp(-vNorm * vNorm * 18.0) * pow(u, 1.15);
        float silkHalo = exp(-vNorm * vNorm * 3.8) * pow(u, 1.45);
        float fadeTail = smoothstep(0.0, 0.22, u) * (1.0 - smoothstep(0.92, 1.0, u) * 0.14);
        float ripple = 0.82 + 0.18 * sin(u * 24.0 - timeSec * 14.0 + vDirPulse.z * 17.0);

        vec3 voidRibbon = vColor.rgb * (silkHalo * 0.46 * ripple) + cIceWhite * (coreHair * 0.76);
        vec3 bpRibbon   = cPorcelain * (coreHair * 0.78 + silkHalo * 0.16);
        vec3 ribCol = mix(voidRibbon, bpRibbon, inBp) + cPorcelain * (crossSpark * (coreHair + silkHalo * 0.5) * 0.90);

        float a = stSaturate((silkHalo * 0.36 + coreHair * 0.78) * fadeTail * baseAlpha);
        outPremult = (ribCol / (vec3(1.0) + ribCol * 0.42)) * fadeTail * baseAlpha;
        outAlpha = a * 0.22;

    } else if (kind == 2) {
        // ===================== Kind 2：锻造黑曜鎏金 3D 金属浮雕交替因果锁链 =====================
        float u = vParam.x;
        float v = vParam.y;
        float absV = abs(v);
        float totalLinks = max(vMeta.z, 2.0);
        float fracAlong = clamp(u / totalLinks, 0.0, 1.0);
        float flowPhase = vMeta.y * 0.0001;

        float linkIdx = floor(u);
        float localU = (fract(u) - 0.5) * 2.0;
        float isFlatLink = mod(linkIdx, 2.0);

        // 中央暗曜金张力细索
        float cordPx = absV * halfW;
        float tensionCord = exp(-cordPx * cordPx / max(0.65 * guiScale * guiScale, 0.50)) * 0.48;

        // 精致棱角菱形锻造锁环 SDF
        float ringA = (isFlatLink < 0.5) ? 0.85 : 0.78;
        float ringB = (isFlatLink < 0.5) ? 0.50 : 0.20;
        vec2 q = vec2(abs(localU) / ringA, absV / ringB);
        float ringMetric = pow(pow(max(q.x, 1.0e-4), 2.5) + pow(max(q.y, 1.0e-4), 2.5), 1.0 / 2.5);
        float ringDistPx = (ringMetric - 1.0) * (ringB * halfW);
        float ringThicknessPx = (isFlatLink < 0.5) ? (1.18 * guiScale) : (0.96 * guiScale);
        float ringStroke = 1.0 - smoothstep(ringThicknessPx * 0.32, ringThicknessPx * 1.02, abs(ringDistPx));
        float ringInsideVoid = (1.0 - smoothstep(-aaPx, aaPx, ringDistPx)) * (1.0 - ringStroke);

        // 强暗曜/锐高光金属受光（顶部受冷金镜面反光、底部深黑曜锻铁阴影，立体雕塑感翻倍！）
        float topSpec = pow(stSaturate(0.55 - 0.55 * (v / max(ringB, 0.15))), 1.5);
        float metalLit = stSaturate(0.24 + 0.64 * topSpec + 0.22 * cos(localU * ST_PI));
        float flowDist = abs(fract(fracAlong + flowPhase * 1.4) - 0.5);
        float flowWave = exp(-flowDist * 16.0) * 0.78;
        float endFade = smoothstep(0.0, 0.04, fracAlong) * (1.0 - smoothstep(0.96, 1.0, fracAlong));

        vec3 ringMetal = evalForgedObsidianGold(metalLit * (0.82 + 0.36 * flowWave), inBp);
        vec3 cordCol   = evalForgedObsidianGold(0.58 + 0.32 * flowWave, inBp);
        vec3 haloCol   = mix(vec3(1.00, 0.66, 0.14), cPorcelain, inBp);
        float linkHalo = exp(-abs(ringDistPx) / max(2.4 * guiScale, 1.6)) * (0.14 + 0.32 * flowWave);

        vec3 finalRgb = ringMetal * ringStroke * 1.18
                      + cordCol * tensionCord * (1.0 - ringStroke * 0.65)
                      + haloCol * linkHalo
                      + cPorcelain * (crossSpark * (ringStroke + tensionCord) * 0.90);
        float darkCoreA = ringInsideVoid * 0.62 * endFade * baseAlpha;
        float metalA = stSaturate(max(ringStroke, tensionCord * 0.70) * endFade * baseAlpha);
        float totalA = stSaturate(max(metalA, darkCoreA));

        vec3 darkCore = vec3(0.008, 0.006, 0.016);
        outPremult = darkCore * darkCoreA * (1.0 - metalA) + (finalRgb / (vec3(1.0) + finalRgb * 0.44)) * endFade * baseAlpha;
        outAlpha = totalA;

    } else if (kind == 3) {
        // ===================== Kind 3：精雕双层六芒锚扣 / 逆流炽金星珠（收敛防爆白！） =====================
        vec2 p = vParam;
        float r = length(p);
        float mode = vMeta.y;
        if (mode < 0.5) {
            float rot = timeSec * 1.15 + vDirPulse.z;
            vec2 pr = abRot2(rot) * p;
            float d1 = abs(abs(pr.x) + abs(pr.y) - 0.76);
            vec2 pr2 = abRot2(-rot * 1.3 + 0.7854) * p;
            float d2 = abs(abs(pr2.x) + abs(pr2.y) - 0.54);
            float outerD = exp(-d1 * halfW / max(0.75 * guiScale, 0.62));
            float innerD = exp(-d2 * halfW / max(0.66 * guiScale, 0.55));
            float coreDot = exp(-r * r * 22.0);
            float ringSoft = exp(-abs(r - 0.84) * halfW / max(1.15 * guiScale, 0.85)) * 0.40;
            // 锚扣中心压暗黑曜底盘托起清晰双层六芒符文（绝不糊成一团白光！）
            float discDark = (1.0 - smoothstep(0.55, 0.82, r)) * 0.58;
            vec3 cVoid = vec3(1.00, 0.68, 0.16) * (outerD * 0.92 + ringSoft)
                       + vec3(1.00, 0.90, 0.56) * (innerD * 0.82 + coreDot * 0.85);
            vec3 cBp = cPorcelain * (outerD * 0.92 + innerD * 0.80 + coreDot * 0.85 + ringSoft * 0.50);
            vec3 col = mix(cVoid, cBp, inBp);
            vec3 baseDark = vec3(0.008, 0.006, 0.016) * (discDark * baseAlpha);
            outPremult = baseDark + (col / (vec3(1.0) + col * 0.48)) * baseAlpha;
            outAlpha = stSaturate(max(discDark, max(outerD, coreDot) * 0.65) * baseAlpha);
        } else {
            float core = exp(-r * r * 22.0);
            float starH = exp(-abs(p.y) * 16.0) * exp(-abs(p.x) * 3.4);
            float starV = exp(-abs(p.x) * 16.0) * exp(-abs(p.y) * 3.4);
            float halo = exp(-r * 4.2) * 0.36;
            vec3 cVoid = vec3(1.00, 0.92, 0.62) * (core * 1.05 + (starH + starV) * 0.68) + vec3(1.00, 0.66, 0.14) * halo;
            vec3 cBp = cPorcelain * (core * 1.00 + (starH + starV) * 0.64 + halo * 0.40);
            vec3 col = mix(cVoid, cBp, inBp);
            outPremult = (col / (vec3(1.0) + col * 0.42)) * baseAlpha;
            outAlpha = stSaturate(core * 0.42 * baseAlpha);
        }

    } else if (kind == 4) {
        // ===================== Kind 4：极轻透全息琥珀双细线过去残影玻璃切片（彻底告别糊黄块！） =====================
        float edgePx = max(vParam.x, 0.0);
        float radialFrac = stSaturate(vParam.y);
        float layerIdx = vMeta.y;
        float layerFade = (layerIdx < 0.5) ? 0.92 : ((layerIdx < 1.5) ? 0.44 : 0.22);

        float edgeAA = smoothstep(0.0, aaPx * 0.80, edgePx);
        float rimSharp = exp(-edgePx / max(0.72 * guiScale, 0.62));
        float innerRim = exp(-abs(edgePx - 2.4 * guiScale) / max(0.64 * guiScale, 0.54)) * (layerIdx < 0.5 ? 0.48 : 0.0);
        float scanWave = 0.5 + 0.5 * sin(vScreenPx.y * (1.35 / guiScale) - timeSec * 3.4 + layerIdx * 1.6);
        float scanLine = smoothstep(0.55, 0.96, scanWave) * (0.14 + 0.20 * radialFrac);

        vec3 cGoldPure = vec3(1.00, 0.68, 0.16);
        vec3 cGoldHi   = vec3(1.00, 0.90, 0.56);
        // 极轻透暗金轮廓窗，绝不糊成厚黄方块遮挡 Ψ-01！
        vec3 glassVoid = vec3(0.016, 0.012, 0.030) + cGoldPure * (scanLine * 0.24);
        vec3 rimVoid = mix(cGoldPure, cGoldHi, 0.38) * (rimSharp * 0.86 + innerRim * 0.52);

        vec3 glassBp = vec3(0.006, 0.009, 0.014) + cPorcelain * (scanLine * 0.12);
        vec3 rimBp   = cPorcelain * (rimSharp * 0.88 + innerRim * 0.48);

        vec3 bodyC = mix(glassVoid, glassBp, inBp);
        vec3 glowC = mix(rimVoid, rimBp, inBp) + cPorcelain * (crossSpark * rimSharp * 0.85);

        float bodyOpac = (0.07 + 0.07 * radialFrac + scanLine * 0.05) * layerFade * edgeAA * baseAlpha;
        outPremult = bodyC * bodyOpac + (glowC / (vec3(1.0) + glowC * 0.45)) * layerFade * edgeAA * baseAlpha;
        outAlpha = stSaturate(max(bodyOpac, rimSharp * 0.52 * layerFade * edgeAA * baseAlpha));

    } else {
        // ===================== Kind 5：过去→现在时序轨迹弧形光丝 =====================
        float u = stSaturate(vParam.x);
        float absV = abs(vParam.y);
        float core = exp(-absV * absV * 11.5);
        float pulseDot = 0.38 + 0.62 * stSafePow(0.5 + 0.5 * sin(u * 28.0 - timeSec * 5.2), 3.0);
        float endFade = smoothstep(0.0, 0.08, u) * (1.0 - smoothstep(0.92, 1.0, u));

        vec3 colVoid = mix(vec3(1.00, 0.68, 0.16), vec3(0.28, 0.90, 1.00), smoothstep(0.55, 1.0, u));
        vec3 col = mix(colVoid, cPorcelain, inBp) * (core * pulseDot * 0.82);
        outPremult = col * endFade * baseAlpha;
        outAlpha = stSaturate(core * 0.28 * endFade * baseAlpha);
    }

    outPremult += vec3(bn * (0.002 * baseAlpha * masterAlpha));
    fragColor = vec4(stSanitize(max(outPremult, vec3(0.0))), stSaturate(outAlpha));
}
