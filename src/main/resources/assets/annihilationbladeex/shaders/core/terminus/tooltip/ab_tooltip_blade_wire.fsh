#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_tooltip_lib.glsl>

// =================================================================================================
// 湮灭之刃交互式黑洞碎镜 Tooltip终端 · 3D OBJ 特征边 CAD 蓝图线稿片元着色器（预乘 Alpha）
//   - 扫描波经过之处逐步显出极锐瓷白建筑测绘线稿；
//   - 刀鞘（partKind==3）保持 100% 纯黑白瓷白/苍银，零彩色污染；
//   - 刀身、护手与发光刃纹（partKind 0/1/2）在瓷白工程骨架上保留克制的幽蓝冰青原色线索；
//   - 穿过事件视界纯黑中心时柔和收敛，严守黑心负空间高级留白。
// =================================================================================================

uniform vec2 OutSize;
uniform vec4 BhHorizonMeta;  // xy=黑洞中心物理像素(GL Y-up), z=fovScalePx, w=光子环内缘基准半径物理像素
uniform vec4 SlashSplitMeta; // xy=主斩线单位方向(GL Y-up), z=断空错位像素量, w=冲击脉冲(0..1)
uniform vec4 WireStyleMeta;  // x=bpMix(0..1), y=bpScanEdge(0..1), z=timeSec, w=guiScale
uniform vec4 WireAlphaMeta;  // x=bladeWireAlpha, y=sheathWireAlpha, z=focusGlow(0..1), w=blueprintShowcaseMode(0/1)
uniform vec4 VoidZonePx;     // xy=局部虚无权域球壳中心物理像素(GL Y-up), z=半径像素, w=zoneMix(0..1)

in vec4 vColor;
in vec3 vLocalPos;
in float vPartKind;
in float vEdgeMajor;
in float vAcross;
in float vHalfWidthPx;

out vec4 fragColor;

void main() {
    bool isSheath = (vPartKind > 2.5);
    bool isLum = (vPartKind > 1.5 && vPartKind < 2.5);
    bool isHandle = (vPartKind > 0.5 && vPartKind < 1.5);
    float partAlpha = isSheath ? stSaturate(WireAlphaMeta.y) : stSaturate(WireAlphaMeta.x);
    if (partAlpha <= 0.003) {
        discard;
    }

    vec2 safeSize = max(OutSize, vec2(2.0));
    vec2 pPx = gl_FragCoord.xy;
    vec2 screenUv = pPx / safeSize;
    float guiScale = max(WireStyleMeta.w, 1.0);
    float timeSec = WireStyleMeta.z;

    // 扫描波 + 局部虚无权域球壳 1:1 同步裁剪：未扫过且在球壳外区域零绘制
    vec2 bpWave = abEvalBlueprintWave(screenUv.x, WireStyleMeta.x, WireStyleMeta.y, timeSec, screenUv.y);
    vec2 vzMask = abEvalVoidZoneMask(pPx, VoidZonePx, guiScale, timeSec);
    float inBp = max(bpWave.x, vzMask.x);
    float scanLine = max(bpWave.y, vzMask.y * 0.55);
    if (inBp <= 0.003 && scanLine <= 0.008) {
        discard;
    }

    // 1. 解析太刀弧形刃锋权重（仅用于刀身原色线索与视界深处刃线留存）
    float bladeAlong = stSaturate((-vLocalPos.x) / 294.5);
    float expectedEdgeY = -5.5 - 16.5 * pow(bladeAlong, 2.35);
    float distFromSharpEdge = abs(vLocalPos.y - expectedEdgeY);
    float isBladeZone = smoothstep(-8.0, -24.0, vLocalPos.x) * (isSheath ? 0.0 : 1.0);
    float edgeRazorMask = exp(-distFromSharpEdge / 3.4) * isBladeZone;

    // 2. 与黑洞视界同源的黑心负空间守护
    vec2 slashDir = normalize(SlashSplitMeta.xy + vec2(1.0e-4, 0.0));
    vec2 slashN = vec2(-slashDir.y, slashDir.x);
    vec2 slashT = vec2(slashN.y, -slashN.x);
    float sd = dot(pPx - BhHorizonMeta.xy, slashN);
    vec2 workPx = pPx + slashT * (sign(sd) * SlashSplitMeta.z);
    float distToHorizon = length(workPx - BhHorizonMeta.xy);
    float coreBlackR = max(BhHorizonMeta.w * 0.78, 8.0);
    float signedCore = distToHorizon - coreBlackR;

    float horizonMul;
    if (WireAlphaMeta.w > 0.5) {
        // 蓝图工程分解常态：进入黑心极深处柔和收敛，保留清晰可辨的锋口线与完整轮廓
        float deepCalm = smoothstep(-coreBlackR * 0.30, coreBlackR * 0.14, signedCore);
        horizonMul = mix(isSheath ? 0.30 : (0.36 + 0.44 * edgeRazorMask), 1.0, deepCalm);
    } else {
        // 断空突刺态：严格同步刀身沉入暗部曲线，仅留刃线深入奇点收尖
        float bodyVis = smoothstep(-coreBlackR * 0.14, 4.5 * guiScale, signedCore);
        float edgeDeepVis = smoothstep(-coreBlackR * 0.42, -coreBlackR * 0.02, signedCore)
            * edgeRazorMask * (1.0 - smoothstep(0.84, 0.99, bladeAlong));
        horizonMul = max(bodyVis, edgeDeepVis * 0.88);
    }
    if (horizonMul <= 0.004) {
        discard;
    }

    // 3. 屏幕空间高斯解析抗锯齿工程细线（印刷级 0.9px 锐度，零锯齿、零粗白块）
    float distPx = abs(vAcross) * vHalfWidthPx;
    float coreSigma = max(0.40, (0.36 + 0.16 * vEdgeMajor) * guiScale);
    float lineCore = exp(-(distPx * distPx) / max(2.0 * coreSigma * coreSigma, 0.18));
    float lineHalo = exp(-distPx / max(1.25 * guiScale, 0.95)) * (0.16 + 0.12 * vEdgeMajor);
    float coverage = stSaturate(lineCore + lineHalo) * (1.0 - smoothstep(0.82, 1.0, abs(vAcross)));
    if (coverage <= 0.004) {
        discard;
    }

    vec3 cPorcelain = vec3(0.96, 0.99, 1.00);
    vec3 cSilver    = vec3(0.74, 0.82, 0.93);
    vec3 cRelicCyan = vec3(0.26, 0.86, 1.00);
    vec3 cRelicBlue = vec3(0.42, 0.62, 1.00);
    float focusGlow = stSaturate(WireAlphaMeta.z);
    float beatPulse = stSaturate(SlashSplitMeta.w);

    vec3 lineRgb;
    float baseGain;
    if (isSheath) {
        // 刀鞘严格 100% 纯黑白瓷白/苍银 CAD 工程线稿，轮廓加锐，绝不渗色
        lineRgb = mix(cSilver, cPorcelain, 0.52 + 0.48 * vEdgeMajor);
        baseGain = mix(0.76, 1.14, vEdgeMajor) * (0.90 + 0.22 * focusGlow);
    } else if (isLum) {
        // 星环刀镡与发光刃纹：滤除微碎短边后呈现通透精致的瓷白星环骨架 + 克制幽蓝冰青原色线索
        float shimmer = 0.5 + 0.5 * sin(vLocalPos.x * 0.08 - timeSec * 2.4);
        vec3 relicCol = mix(cRelicBlue, cRelicCyan, 0.58 + 0.24 * shimmer);
        lineRgb = mix(cPorcelain, relicCol, 0.52);
        baseGain = mix(0.48, 0.84, vEdgeMajor) * (0.86 + 0.22 * focusGlow + 0.26 * beatPulse);
    } else if (isHandle) {
        lineRgb = mix(cSilver, cPorcelain, 0.54 + 0.42 * vEdgeMajor);
        lineRgb = mix(lineRgb, cRelicBlue, 0.14);
        baseGain = mix(0.68, 1.00, vEdgeMajor) * (0.88 + 0.22 * focusGlow);
    } else {
        // 刀身主体：瓷白结构线，锋利下沿弧刃带出克制的冰青原色冷锋
        vec3 baseBladeLine = mix(cSilver, cPorcelain, 0.60 + 0.38 * vEdgeMajor);
        lineRgb = mix(baseBladeLine, mix(cRelicCyan, cPorcelain, 0.32), edgeRazorMask * 0.74);
        baseGain = mix(0.72, 1.08, max(vEdgeMajor, edgeRazorMask * 0.85)) * (0.90 + 0.24 * focusGlow + 0.25 * beatPulse);
    }

    vec3 finalRgb = lineRgb * baseGain + cPorcelain * (scanLine * 0.68);
    float outAlpha = stSaturate(coverage * partAlpha * horizonMul * max(inBp, scanLine * 0.85) * vColor.a);
    vec3 premult = stSanitize(min(finalRgb * outAlpha, vec3(1.15)));
    fragColor = vec4(premult, outAlpha);
}
