#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_optics_cosmic.glsl>
#moj_import <annihilationblade:st_avaritia_cosmic.glsl>
#moj_import <annihilationblade:st_string_cosmic.glsl>

// =================================================================================================
// SE 2「宇宙弦切 2.0」3D 立体次元星海裂幕 × 3D 闭合弦环 × Cusp 针芒 × 穿刺天文锚标（Step 9.5）
//   三通道零重传复用同一动态 VBO：
//     - passMode 0 (Body): 写共享 D24 硬件深度，#01030B 极夜黑曜深空裂腔彻底阻断白昼背景透底；
//     - passMode 1 (HDR) : 读共享 D24，裂腔内部呈双层高密钻石星海+旋涡星系+16层无尽星空，
//                          双侧切壁燃烧冰青×天文星金 Kaiser–Stebbins 锋线、炽白奇点芯与精密天文刻度；
//     - passMode 2 (Warp): 向 warpMask 写沿裂幕切向的屏幕空间剪切畸变（带真实距离防前景鬼影）。
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 纯净场景深度
uniform sampler2D Sampler1; // 3D 浮雕法阵 RGBA32F ReliefMeta
uniform sampler2D Sampler2; // 256×1 RGBA16F 黑体 LUT
uniform sampler2D Sampler3; // 64×64 蓝噪声
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积噪声

uniform mat4 ModelViewMat;
uniform mat4 InvProj;
uniform mat4 InvView;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams; // xy=reliefUvMax, z=hasRelief(>0.5)
uniform vec4 RiftParams;   // x=passMode(0=body, 1=hdr, 2=warp), y=energyScale, z=depthBiasNdc, w=bladePhase
uniform vec4 CameraFrac;   // xyz=相机 64m 周期小数坐标

in vec4 vAttr;
in vec2 vUv;
in vec3 vRelPos;
in vec3 vWorldDir;
in vec3 vMeta;
flat in int vKind;

out vec4 fragColor;

void main() {
    // ── 所有导数在任何 discard / 动态分支前求取（零 GLSL UB） ──
    float fragDist = max(length(vRelPos), 0.06);
    vec3 rayDir = vRelPos / fragDist;
    float angFoot = clamp(max(length(dFdx(rayDir)), length(dFdy(rayDir))), 0.0005, 0.045);

    float alpha = stSaturate(vAttr.a);
    if (alpha <= 0.004) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(screenUv * vec2(depthDim)), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    float sceneDist = stSceneDistance(sceneDepth, screenUv, InvProj);
    float depthVis = stSaturate((sceneDist - fragDist) / 0.14);

    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = textureLod(Sampler1, rUv, 0.0);
        if (rMeta.r < 5.0e5) {
            float behind = smoothstep(rMeta.r - 0.10, rMeta.r + 0.16, fragDist);
            depthVis *= mix(1.0, stSaturate(rMeta.g), behind);
        }
    }
    if (depthVis <= 0.004) {
        discard;
    }

    int passMode = int(RiftParams.x + 0.5);
    float energyScale = max(RiftParams.y, 0.25);
    float phase = stSaturate(RiftParams.w);
    float openW = stSaturate(vAttr.r);
    float boost = max(vAttr.g, 0.2);
    float sweepFront = vAttr.b;
    float seed = vMeta.x;
    float tension = vMeta.y;
    float flash = vMeta.z;

    float u = stSaturate(vUv.x);
    float vSigned = vUv.y * 2.0 - 1.0; // [-1, 1]
    float absV = abs(vSigned);
    float sideSign = (vSigned >= 0.0) ? 1.0 : -1.0;

    vec3 cWhite = stPhaseStarWhite(phase);
    vec3 cCyan  = mix(vec3(0.09, 0.94, 1.00), stPhaseNebulaCyan(phase), 0.45);
    vec3 cRoyal = mix(vec3(0.04, 0.24, 0.94), stPhaseNebulaViolet(phase), 0.28);
    vec3 cGold  = stPhaseAstroGold(phase);
    vec3 ksCol  = stStringKaiserEdgeColor(sideSign, phase);

    // ══════════ Kind 0: 3D 贯穿天地次元星海裂幕（刀削斧劈型真 3D 宇宙裂缝） ══════════
    if (vKind == 0) {
        // 沿长度两端优雅柳叶剑尖收笔（锯齿同步受剑尖包络约束，100% 彻底零平头硬切！）
        float sinBase = max(0.0, sin(u * ST_PI));
        float tipProfile = stSafePow(sinBase, 0.92);
        float tipClip = smoothstep(sweepFront + 0.045, sweepFront - 0.015, u);
        float tipSpark = exp(-pow((u - min(sweepFront, 0.98)) / 0.028, 2.0)) * (1.0 - smoothstep(0.95, 1.08, sweepFront));
        float alongMask = smoothstep(0.0, 0.06, tipProfile) * tipClip;
        if (alongMask <= 0.004) {
            discard;
        }

        // 有机微锯齿宇宙切口轮廓（随两端同步收敛归零）
        vec3 wp = CameraFrac.xyz + vRelPos;
        float nEdge = textureLod(Noise3D, wp * 0.42 + vec3(seed * 5.7, StTime * 0.06, -seed * 3.1), 0.0).r;
        float crackJag = (nEdge - 0.5) * 0.070 * tipProfile;

        float slitHalf = (mix(0.22, 0.78, openW) * tipProfile) + crackJag * (0.25 + 0.75 * openW);
        float outerMargin = mix(0.03, 0.14, tipProfile);
        float outerMask = 1.0 - smoothstep(slitHalf + outerMargin * 0.6, min(0.99, slitHalf + outerMargin * 1.4), absV);
        if (outerMask <= 0.004) {
            discard;
        }

        float insideAbyss = 1.0 - smoothstep(max(0.02, slitHalf - 0.045), slitHalf + 0.015, absV);
        float wallDist = abs(absV - slitHalf);

        // ── Pass 2: WARP 切向空间扭曲遮罩 ──
        if (passMode == 2) {
            float warpBand = exp(-pow(wallDist / 0.16, 2.0)) * (0.45 + 0.55 * openW) + tipSpark * 0.95;
            float w = stSaturate(warpBand * alongMask * alpha * depthVis * (0.55 + 0.45 * tension + 0.65 * flash));
            if (w <= 0.006) {
                discard;
            }
            vec2 viewTan = (ModelViewMat * vec4(vWorldDir, 0.0)).xy;
            float tLen2 = dot(viewTan, viewTan);
            vec2 sDir = (tLen2 > 1.0e-6) ? (viewTan * inversesqrt(tLen2)) : vec2(1.0, 0.0);
            float magPx = (10.0 + 18.0 * openW + 14.0 * flash) * w;
            float aspect = max(OutSize.x, 1.0) / max(OutSize.y, 1.0);
            vec2 refSize = vec2(1080.0 * aspect, 1080.0);
            vec2 uvDelta = clamp(sDir * (sideSign * magPx / refSize), vec2(-0.045), vec2(0.045));
            fragColor = vec4(uvDelta.x, uvDelta.y, clamp(fragDist, 0.08, 220.0) * w, w);
            return;
        }

        vec3 abyssBody, starHdr;
        if (insideAbyss > 0.008) {
            stEvalStringCosmicAbyss(rayDir, InvView, StTime, angFoot, phase, Noise3D, Sampler2, 0.85, abyssBody, starHdr);
        } else {
            abyssBody = vec3(0.001, 0.002, 0.009);
            starHdr = vec3(0.0);
        }

        // ── Pass 0: Body 极夜深空吸光裂腔 + 浓郁黑曜外切唇 ──
        if (passMode == 0) {
            float obsidianWall = exp(-pow((absV - (slitHalf + 0.045)) / 0.055, 2.0)) * 0.96;
            float bodyA = stSaturate(max(insideAbyss * 0.996, obsidianWall * 0.94) * alongMask * alpha * depthVis);
            if (bodyA <= 0.004) {
                discard;
            }
            vec3 bodyRgb = mix(vec3(0.0005, 0.0014, 0.0068), abyssBody, insideAbyss);
            fragColor = vec4(stSanitize(bodyRgb * bodyA), bodyA);
            return;
        }

        // ── Pass 1: HDR 漆黑星海裂腔 + 极锋利外侧 Kaiser–Stebbins 切锋（严禁向内渗白！） ──
        float flicker = 0.90 + 0.10 * sin(u * 48.0 - StTime * 26.0 + seed * ST_TAU);
        float outsideGuard = (slitHalf > 0.18)
            ? mix(0.04, 1.0, smoothstep(slitHalf * 0.78, slitHalf * 1.02, absV))
            : 1.0;
        float wallCore = exp(-pow(wallDist / 0.022, 2.0)) * flicker;
        float wallHalo = exp(-wallDist / 0.068) * outsideGuard;
        // 仅在极细蓄弦期保留中心针芯；一旦张开成裂谷立刻退隐露出深空星海！
        float centerNeedle = exp(-pow(absV / 0.032, 2.0)) * (1.0 - smoothstep(0.15, 0.45, openW)) * flicker;

        float tickWave = pow(0.5 + 0.5 * cos(u * 144.0 * ST_PI), 22.0);
        float tickBand = exp(-pow((absV - (slitHalf + 0.068)) / 0.020, 2.0)) * tickWave * smoothstep(0.35, 0.85, openW);

        float pierceGlow = (sceneDepth < 0.9999)
            ? exp(-pow((sceneDist - fragDist) / 0.20, 2.0)) * outsideGuard * (1.0 - smoothstep(0.0, slitHalf + 0.18, absV))
            : 0.0;

        vec3 wallEmit = cWhite * (wallCore * (1.55 + 1.10 * tension + 2.4 * flash) + centerNeedle * (2.2 + 1.4 * tension) + tipSpark * 5.2 + pierceGlow * 2.6)
                      + ksCol  * (wallHalo * (0.68 + 0.52 * tension + 0.95 * flash) + pierceGlow * 1.15)
                      + cGold  * (tickBand * 1.15);
        vec3 abyssStars = starHdr * (insideAbyss * 1.25);

        vec3 totalHdr = (abyssStars + wallEmit) * boost * energyScale * alongMask * alpha * depthVis;
        fragColor = vec4(stSanitize(totalHdr), 0.0);
        return;
    }

    // ══════════ Kind 1: 3D 拓扑重连闭合宇宙弦环（极夜黑曜奇点芯 × 双侧冰青/星金切锋） ══════════
    if (vKind == 1) {
        if (passMode == 2) {
            discard;
        }
        float cuspProx = exp(-abs(sin(u * ST_PI)) * 14.0);
        if (passMode == 0) {
            float darkBand = exp(-pow(absV / 0.44, 2.0)) * 0.96 * alpha * depthVis;
            if (darkBand <= 0.004) {
                discard;
            }
            fragColor = vec4(vec3(0.0006, 0.0018, 0.0085) * darkBand, darkBand);
            return;
        }
        // 环体采用黑曜深芯 + 两侧锋利冰青/星金双轨切锋 + Cusp 尖点炽白聚光（拒绝惨白粗灯管！）
        float dualRim = exp(-pow((absV - 0.34) / 0.095, 2.0));
        float fineCore = exp(-pow(absV / 0.075, 2.0)) * (0.45 + 1.35 * cuspProx);
        float halo = exp(-absV * 4.8) * smoothstep(0.18, 0.45, absV);
        vec3 col = cWhite * (fineCore * (1.8 + 2.8 * flash + cuspProx * 3.8))
                 + ksCol  * (dualRim * (1.45 + 1.35 * flash) + halo * 0.52);
        fragColor = vec4(stSanitize(col * boost * energyScale * alpha * depthVis), 0.0);
        return;
    }

    // ══════════ Kind 2: Cusp 双极准直相对论针芒光枪（极锐利星针） ══════════
    if (vKind == 2) {
        if (passMode != 1) {
            discard;
        }
        float alongFade = exp(-u * 3.0) * smoothstep(0.0, 0.03, u);
        float core = exp(-pow(absV / 0.085, 2.0));
        float sheath = exp(-absV * 6.8);
        vec3 col = cWhite * (core * (4.2 + 3.8 * flash)) + cCyan * (sheath * (1.45 + 1.25 * flash));
        fragColor = vec4(stSanitize(col * alongFade * boost * energyScale * alpha * depthVis), 0.0);
        return;
    }

    // ══════════ Kind 3: 目标穿刺 3D 天文坐标锚标（极细精密刻度环 + 十字微芒） ══════════
    if (passMode != 1) {
        discard;
    }
    vec2 p = vUv * 2.0 - 1.0;
    float r = length(p);
    if (r > 1.0) {
        discard;
    }
    float ang = stSafeAtan(p.y, p.x);
    float ring1 = exp(-pow((r - 0.78) / 0.032, 2.0));
    float ring2 = exp(-pow((r - 0.46) / 0.024, 2.0)) * (0.55 + 0.45 * cos(ang * 4.0 + StTime * 3.5));
    float ticks = exp(-pow((r - 0.87) / 0.045, 2.0)) * pow(0.5 + 0.5 * cos(ang * 24.0), 16.0);
    float crossHair = (exp(-abs(p.x) * 32.0 - abs(p.y) * 2.8) + exp(-abs(p.y) * 32.0 - abs(p.x) * 2.8)) * (1.0 - smoothstep(0.15, 0.92, r));
    float pin = exp(-r * r * 38.0);
    vec3 anchorCol = cWhite * (pin * (4.5 + 4.0 * flash) + crossHair * (2.4 + 2.0 * tension))
                   + cCyan  * (ring1 * 1.85 + ring2 * 1.45)
                   + cGold  * (ticks * 1.75);
    fragColor = vec4(stSanitize(anchorCol * boost * energyScale * alpha * depthVis), 0.0);
}
