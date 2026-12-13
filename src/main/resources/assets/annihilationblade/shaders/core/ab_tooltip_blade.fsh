#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// 湮灭之刃掌中终焉终端 · T1.6-B 断空破界三维刀体片元着色器（预乘 Alpha 输出：ONE, ONE_MINUS_SRC_ALPHA）
//   1. “刀身沉入暗部，只留可辨的刃线”：
//      与 ab_tooltip_blackhole 断空错位视界同步，刀背与刀腹刺入纯黑事件视界后率先引力红移融入黑暗（绝不锯成生硬平头方棍），
//      而太刀下沿锋利的弧形刃线（Edge Razor）向奇点深处多刺入一段并渐隐收尖，保留黑心负空间与太刀修长剪影；
//   2. 视界外的修长刀身、立体圆环刀镡与紫晶缠柄呈现日蚀青紫双色温背光 + 银青菲涅尔轮廓边光；
//   3. 蓝图态下暗部退为冷墨黑并勾出瓷白结构棱线，在刃锋与刀镡环上保留克制的幽蓝冰青原色线索。
// =================================================================================================

uniform sampler2D Sampler0; // annihilation_blade.png

uniform vec2 OutSize;
uniform vec4 BhHorizonMeta;  // xy=黑洞中心物理像素(GL Y-up), z=fovScalePx, w=光子环内缘基准半径物理像素
uniform vec4 SlashSplitMeta; // xy=主斩线单位方向(GL Y-up), z=当前视界错位像素量(fovScalePx*0.082*splitEnv), w=冲击脉冲(0..1)
uniform vec4 BladeStyleMeta; // x=bpMix(0..1), y=guiScale, z=bodyAlpha(0..1), w=glowAlpha(0..1)
uniform vec4 BendMeta;       // x=裂界弯折切伦科夫脉冲(0..1), y=弯折旋向(+1/-1), z=0, w=0

in vec4 vColor;
in vec2 vUv;
in vec3 vNormal;
in float vPartKind;
in vec3 vLocalPos;

out vec4 fragColor;

void main() {
    bool isLum = (vPartKind > 1.5);
    bool isHandle = (vPartKind > 0.5 && vPartKind < 1.5);
    float partAlpha = isLum ? stSaturate(BladeStyleMeta.w) : stSaturate(BladeStyleMeta.z);
    vec4 tex = textureLod(Sampler0, vUv, 0.0);
    if (tex.a < 0.015 || partAlpha < 0.003) {
        discard;
    }

    vec2 pPx = gl_FragCoord.xy;
    float guiScale = max(BladeStyleMeta.y, 1.0);
    float bpMix = stSaturate(BladeStyleMeta.x);
    float beatPulse = stSaturate(SlashSplitMeta.w);

    // 1. 解析太刀局部几何中的弧形锋口刃线（OBJ 中 X ∈ [-294.5, 0] 为刀刃，下沿 Y_edge(X) 随反曲弯至 -22.1）
    float bladeAlong = stSaturate((-vLocalPos.x) / 294.5);
    // 太刀下沿锋口拟合曲线：X=0 处约 Y=-5.5，X=-175 处约 Y=-6.6，X=-292 刀尖处弯至 Y=-22.0
    float expectedEdgeY = -5.5 - 16.5 * pow(bladeAlong, 2.35);
    float distFromSharpEdge = abs(vLocalPos.y - expectedEdgeY);
    float isBladeZone = smoothstep(-8.0, -24.0, vLocalPos.x);
    float edgeRazorMask = exp(-distFromSharpEdge / 2.6) * isBladeZone;
    float tipTaper = 1.0 - smoothstep(0.90, 1.00, bladeAlong) * 0.35;

    // 2. 与 ab_tooltip_blackhole.fsh 完全同源的断空错位视界距离场
    vec2 slashDir = normalize(SlashSplitMeta.xy + vec2(1.0e-4, 0.0));
    vec2 slashN = vec2(-slashDir.y, slashDir.x);
    vec2 slashT = vec2(slashN.y, -slashN.x);
    float sd = dot(pPx - BhHorizonMeta.xy, slashN);
    vec2 workPx = pPx + slashT * (sign(sd) * SlashSplitMeta.z);

    float distToHorizonCenter = length(workPx - BhHorizonMeta.xy);
    // 纯黑事件视界黑心内核约为光子环临界半径的 0.78 倍：让刀身穿过光子环断点后才真正沉入纯黑核心，绝不提前在吸积盘外截平头
    float coreBlackR = max(BhHorizonMeta.w * 0.78, 8.0);
    float signedCore = distToHorizonCenter - coreBlackR;

    // 刀背/刀腹沉入暗部，而锋利的弧形刃线向黑心深处柔和收尖消隐（同时平滑淡出刀尖末端防孤立残片）
    float bodyVis = smoothstep(-coreBlackR * 0.14, 4.5 * guiScale, signedCore);
    float edgeDeepVis = smoothstep(-coreBlackR * 0.42, -coreBlackR * 0.02, signedCore) * edgeRazorMask * tipTaper * (1.0 - smoothstep(0.84, 0.99, bladeAlong));
    float horizonVis = max(bodyVis, edgeDeepVis * 0.88);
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
    if (isLum) {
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

    // 4. 沉入事件视界时的引力红移压暗与刃线孤光保留
    float crossRim = exp(-abs(signedCore - 1.0 * guiScale) / max(3.5 * guiScale, 2.8)) * (0.45 + 0.55 * edgeRazorMask);
    vec3 rimArcCol = mix(vec3(0.28, 0.93, 1.00), vec3(0.96, 0.99, 1.00), 0.55 + 0.35 * beatPulse);
    // 视界内刀背压入深渊暗蓝黑，唯独刃线保持清冽银青寒芒
    vec3 deepEdgeCol = mix(vec3(0.22, 0.86, 1.00), vec3(0.94, 0.99, 1.00), 0.48 + 0.30 * beatPulse);
    shaded = mix(deepEdgeCol * (0.55 + 0.45 * edgeRazorMask), shaded, bodyVis);
    shaded += rimArcCol * (crossRim * 0.68);
    // T1.6-D「裂界 → 断空」引力弯折瞬间：刀锋边缘叠加一丝切伦科夫品红×冰青干涉辉光
    float bendPulse = stSaturate(BendMeta.x);
    if (bendPulse > 0.005) {
        vec3 cherenkovCol = mix(vec3(0.94, 0.26, 0.84), vec3(0.24, 0.94, 1.00), 0.48 + 0.32 * edgeRazorMask);
        shaded += cherenkovCol * ((edgeRazorMask * 0.62 + fresnel * 0.46) * bendPulse);
    }

    // 5. 蓝图降维态：暗部退为冷墨黑并勾出瓷白轮廓线，刻意在刃锋与发光环上保留幽蓝冰青原色线索
    if (bpMix > 0.002) {
        float luma = dot(shaded, vec3(0.2126, 0.7152, 0.0722));
        vec3 relicTint = vec3(0.26, 0.76, 1.00);
        float colorKeep = isLum ? 0.55 : (isHandle ? 0.24 : (0.34 + 0.30 * edgeRazorMask));
        vec3 bpBody = mix(vec3(luma * 0.76), shaded * 0.66 + relicTint * (luma * 0.46), colorKeep);
        vec3 bpEdge = vec3(0.95, 0.99, 1.00) * (fresnel * 0.56 + edgeRazorMask * 0.42 + crossRim * 0.52);
        shaded = mix(shaded, bpBody + bpEdge, bpMix);
    }

    float outAlpha = stSaturate(tex.a * partAlpha * horizonVis);
    vec3 premulRgb = stSaturate3(shaded) * outAlpha;
    if (isLum) {
        premulRgb = min(shaded * outAlpha, vec3(1.0));
    }
    fragColor = vec4(stSanitize(premulRgb), outAlpha);
}
