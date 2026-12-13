#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_tooltip_lib.glsl>

// =================================================================================================
// 湮灭之刃掌中终焉终端 · T1.6-B/E 断空破界 & 蓝图解剖三维刀体片元着色器（预乘 Alpha）
//   1. 断空突刺态（blueprintShowcase == 0）：
//      与 ab_tooltip_blackhole 断空错位视界同步，刀背与刀腹刺入纯黑事件视界后率先融入黑暗，
//      弧形刃线（Edge Razor）向奇点深处多刺入一段并渐隐收尖；
//   2. 蓝图扫描波逐像素同步（abEvalBlueprintWave）：
//      扫描波扫过之处逐段剥离常规材质转为冷墨消隐壳 + 瓷白棱光，波前掠过处亮起反相扫描细锋；
//   3. 刀鞘与刀身双色域分治（partKind 3=sheath）：
//      刀鞘严格 100% 纯黑瓷白消隐底壳（配合 ab_tooltip_blade_wire 执行隐藏线消隐），零彩色污染；
//      刀身、护手与星环刀镡在蓝图下刻意保留克制的幽蓝冰青原色线索。
// =================================================================================================

uniform sampler2D Sampler0; // annihilation_blade.png

uniform vec2 OutSize;
uniform vec4 BhHorizonMeta;     // xy=黑洞中心物理像素(GL Y-up), z=fovScalePx, w=光子环内缘基准半径物理像素
uniform vec4 SlashSplitMeta;    // xy=主斩线单位方向(GL Y-up), z=当前视界错位像素量, w=冲击脉冲(0..1)
uniform vec4 BladeStyleMeta;    // x=bpMix(0..1), y=guiScale, z=bodyAlpha(0..1), w=glowAlpha(0..1)
uniform vec4 BendMeta;          // x=裂界弯折切伦科夫脉冲(0..1), y=弯折旋向(+1/-1), z=sheathAlpha(0..1), w=focusGlow(0..1)
uniform vec4 BlueprintWaveMeta; // x=bpScanEdge(0..1), y=timeSec, z=blueprintShowcaseMode(0/1), w=0
uniform vec4 VoidZonePx;        // xy=局部虚无权域球壳中心物理像素(GL Y-up), z=半径像素, w=zoneMix(0..1)

in vec4 vColor;
in vec2 vUv;
in vec3 vNormal;
in float vPartKind;
in vec3 vLocalPos;

out vec4 fragColor;

void main() {
    bool isSheath = (vPartKind > 2.5);
    bool isLum = (vPartKind > 1.5 && vPartKind < 2.5);
    bool isHandle = (vPartKind > 0.5 && vPartKind < 1.5);
    bool isBlueprintShowcase = (BlueprintWaveMeta.z > 0.5);

    float partAlpha = isSheath
        ? stSaturate(BendMeta.z)
        : (isLum ? stSaturate(BladeStyleMeta.w) : stSaturate(BladeStyleMeta.z));
    vec4 tex = textureLod(Sampler0, vUv, 0.0);
    if (tex.a < 0.015 || partAlpha < 0.003) {
        discard;
    }

    vec2 safeSize = max(OutSize, vec2(2.0));
    vec2 pPx = gl_FragCoord.xy;
    vec2 screenUv = pPx / safeSize;
    float guiScale = max(BladeStyleMeta.y, 1.0);
    float bpMix = stSaturate(BladeStyleMeta.x);
    float bpScanEdge = stSaturate(BlueprintWaveMeta.x);
    float timeSec = BlueprintWaveMeta.y;
    float beatPulse = stSaturate(SlashSplitMeta.w);
    float focusGlow = stSaturate(BendMeta.w);

    // 逐像素蓝图扫描波 + T1.6-F 局部虚无权域球壳（与黑洞、碎镜、因果场、线稿着色器 1:1 严格对齐！）
    vec2 bpWave = abEvalBlueprintWave(screenUv.x, bpMix, bpScanEdge, timeSec, screenUv.y);
    vec2 vzMask = abEvalVoidZoneMask(pPx, VoidZonePx, guiScale, timeSec);
    float inBp = max(bpWave.x, vzMask.x);
    float scanLine = max(bpWave.y, vzMask.y * 0.55);

    // 蓝图工程分解常态 / 刀鞘：扫描波尚未扫到的区域不提前现身
    if ((isBlueprintShowcase || isSheath) && inBp <= 0.003 && scanLine <= 0.008) {
        discard;
    }

    // 1. 解析太刀局部几何中的弧形锋口刃线（OBJ 中 X ∈ [-294.5, 0] 为刀刃，下沿 Y_edge(X) 随反曲弯至 -22.1）
    float bladeAlong = stSaturate((-vLocalPos.x) / 294.5);
    float expectedEdgeY = -5.5 - 16.5 * pow(bladeAlong, 2.35);
    float distFromSharpEdge = abs(vLocalPos.y - expectedEdgeY);
    float isBladeZone = smoothstep(-8.0, -24.0, vLocalPos.x) * (isSheath ? 0.0 : 1.0);
    float edgeRazorMask = exp(-distFromSharpEdge / 2.6) * isBladeZone;
    float tipTaper = 1.0 - smoothstep(0.90, 1.00, bladeAlong) * 0.35;

    // 2. 与 ab_tooltip_blackhole.fsh 完全同源的断空错位视界距离场
    vec2 slashDir = normalize(SlashSplitMeta.xy + vec2(1.0e-4, 0.0));
    vec2 slashN = vec2(-slashDir.y, slashDir.x);
    vec2 slashT = vec2(slashN.y, -slashN.x);
    float sd = dot(pPx - BhHorizonMeta.xy, slashN);
    vec2 workPx = pPx + slashT * (sign(sd) * SlashSplitMeta.z);

    float distToHorizonCenter = length(workPx - BhHorizonMeta.xy);
    float coreBlackR = max(BhHorizonMeta.w * 0.78, 8.0);
    float signedCore = distToHorizonCenter - coreBlackR;

    float bodyVis;
    float horizonVis;
    if (isBlueprintShowcase) {
        // 蓝图工程分解常态：黑心深处柔和半隐，保留冷墨剪影与锋口孤光，不割断完整工程制图读感
        bodyVis = smoothstep(-coreBlackR * 0.36, coreBlackR * 0.10, signedCore);
        horizonVis = mix(isSheath ? 0.32 : (0.42 + 0.42 * edgeRazorMask), 1.0, bodyVis);
    } else {
        bodyVis = smoothstep(-coreBlackR * 0.14, 4.5 * guiScale, signedCore);
        float edgeDeepVis = smoothstep(-coreBlackR * 0.42, -coreBlackR * 0.02, signedCore)
            * edgeRazorMask * tipTaper * (1.0 - smoothstep(0.84, 0.99, bladeAlong));
        horizonVis = max(bodyVis, edgeDeepVis * 0.88);
    }
    if (horizonVis <= 0.003) {
        discard;
    }

    // 3. 三维法线立体照明 + 银青菲涅尔轮廓剪影 + 弧形刃口寒芒
    vec3 n = normalize(vNormal);
    float ndotv = abs(n.z);
    float fresnel = pow(1.0 - stSaturate(ndotv), 1.85);

    vec2 relBh = (pPx - BhHorizonMeta.xy) / max(BhHorizonMeta.z, 32.0);
    float rightSide = smoothstep(-0.65, 0.65, relBh.x);
    vec3 envTint = mix(vec3(0.68, 0.42, 1.00), vec3(0.24, 0.92, 1.00), rightSide);

    vec3 lightDir = normalize(vec3(-slashDir.x * 0.42, 0.55, 0.72));
    float diff = 0.50 + 0.50 * stSaturate(dot(n, lightDir));
    float spec = pow(stSaturate(dot(reflect(-lightDir, n), vec3(0.0, 0.0, 1.0))), 16.0);

    vec3 baseCol = tex.rgb * vColor.rgb;
    vec3 shaded;
    if (isSheath) {
        // 刀鞘深渊冷墨消隐实体（写入深度缓冲遮挡背面杂线，表面仅留极细微金属灰度渐变与淡瓷白菲涅尔）
        float lumaS = dot(tex.rgb, vec3(0.2126, 0.7152, 0.0722));
        shaded = vec3(0.012, 0.015, 0.022) + vec3(0.08, 0.095, 0.12) * (lumaS * diff)
               + vec3(0.88, 0.94, 1.00) * (fresnel * (0.26 + 0.14 * focusGlow));
    } else if (isLum) {
        float lumLuma = max(max(tex.r, tex.g), tex.b);
        vec3 glowCore = mix(vec3(0.24, 0.78, 1.00), vec3(0.90, 0.98, 1.00), smoothstep(0.32, 0.90, lumLuma));
        shaded = mix(baseCol * 1.28, glowCore, 0.56) * (1.10 + 0.34 * beatPulse)
               + vec3(0.78, 0.97, 1.00) * (fresnel * 0.36);
    } else {
        float bodyGain = isHandle ? 1.18 : 1.30;
        shaded = baseCol * (diff * bodyGain)
               + envTint * (fresnel * (isHandle ? 0.42 : 0.60))
               + vec3(0.88, 0.97, 1.00) * (spec * (isHandle ? 0.26 : 0.50) + edgeRazorMask * 0.42);
    }

    // 4. 沉入事件视界时的引力红移压暗与刃线孤光保留（非蓝图分解常态）
    float crossRim = exp(-abs(signedCore - 1.0 * guiScale) / max(3.5 * guiScale, 2.8)) * (0.45 + 0.55 * edgeRazorMask);
    if (!isSheath && !isBlueprintShowcase) {
        vec3 rimArcCol = mix(vec3(0.28, 0.93, 1.00), vec3(0.96, 0.99, 1.00), 0.55 + 0.35 * beatPulse);
        vec3 deepEdgeCol = mix(vec3(0.22, 0.86, 1.00), vec3(0.94, 0.99, 1.00), 0.48 + 0.30 * beatPulse);
        shaded = mix(deepEdgeCol * (0.55 + 0.45 * edgeRazorMask), shaded, bodyVis);
        shaded += rimArcCol * (crossRim * 0.68);
        float bendPulse = stSaturate(BendMeta.x);
        if (bendPulse > 0.005) {
            vec3 cherenkovCol = mix(vec3(0.94, 0.26, 0.84), vec3(0.24, 0.94, 1.00), 0.48 + 0.32 * edgeRazorMask);
            shaded += cherenkovCol * ((edgeRazorMask * 0.62 + fresnel * 0.46) * bendPulse);
        }
    }

    // 5. 蓝图降维态（随扫描波 inBp 逐像素生效）：
    //    刀身/刀柄/发光环压入深渊墨底并叠加瓷白建筑棱光，刻意保留克制的幽蓝冰青原色线索；刀鞘 100% 纯黑白！
    if (inBp > 0.002 && !isSheath) {
        float luma = dot(shaded, vec3(0.2126, 0.7152, 0.0722));
        vec3 relicCyan = vec3(0.20, 0.78, 1.00);
        vec3 relicIndigo = vec3(0.30, 0.42, 0.94);
        float colorKeep = isLum
            ? (isBlueprintShowcase ? 0.52 : 0.62)
            : (isHandle ? 0.22 : (0.24 + 0.44 * edgeRazorMask));
        float darkScale = isBlueprintShowcase ? (isLum ? 0.16 : 0.24) : 0.62;
        vec3 bpInk = vec3(0.008, 0.012, 0.020) + vec3(luma * darkScale);
        vec3 bpRelic = mix(relicIndigo, relicCyan, 0.52 + 0.48 * edgeRazorMask) * (luma * (isLum ? 0.46 : 0.52))
                     + shaded * (isBlueprintShowcase ? (isLum ? 0.18 : 0.28) : 0.56);
        vec3 bpBody = mix(bpInk, bpRelic, colorKeep);
        vec3 bpEdge = vec3(0.95, 0.99, 1.00) * (fresnel * (0.28 + 0.14 * focusGlow) + edgeRazorMask * 0.42 + crossRim * (isBlueprintShowcase ? 0.16 : 0.46));
        shaded = mix(shaded, bpBody + bpEdge, inBp);
    }

    // 扫描波锋线掠过刀体表面时的极锐瓷白闪痕
    if (scanLine > 0.008) {
        shaded += vec3(0.96, 0.99, 1.00) * (scanLine * 0.72);
    }

    float waveMask = (isBlueprintShowcase || isSheath) ? max(inBp, scanLine * 0.82) : 1.0;
    float outAlpha = stSaturate(tex.a * partAlpha * horizonVis * waveMask);
    vec3 premulRgb = stSaturate3(shaded) * outAlpha;
    if (isLum) {
        premulRgb = min(shaded * outAlpha, vec3(1.0));
    }
    fragColor = vec4(stSanitize(premulRgb), outAlpha);
}
