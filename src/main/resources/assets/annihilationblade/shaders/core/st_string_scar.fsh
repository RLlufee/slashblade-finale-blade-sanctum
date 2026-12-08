#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_optics_cosmic.glsl>
#moj_import <annihilationblade:st_avaritia_cosmic.glsl>
#moj_import <annihilationblade:st_string_cosmic.glsl>

// =================================================================================================
// SE 2「宇宙弦切 2.0」无破坏延迟 3D 视差星海地裂斩痕片元着色器（Step 9.5）
//   - 消费 AFTER_BLOCK_ENTITIES 纯净不透明 R32F 深度，零方块破坏，兼容浅水、斜坡、台阶与光影；
//   - GL_FRONT + GL_DEPTH_CLAMP 穿行安全，站在裂痕正上方俯视依然 100% 连续无裁切；
//   - 狭长刀锋透镜轮廓：沿地表起伏撕开 10~24m 长的极夜星海深沟，内含 8 步真 3D 视差黑曜断壁 +
//     双层璀璨无尽星海喉底 + 冰青/天文星金冷却缝合唇缘，末期自两端向中央拉链式缝合闭合！
// =================================================================================================
uniform sampler2D Sampler0; // 全分辨率 R32F 纯净场景深度
uniform sampler2D Sampler1; // RGBA32F ReliefMeta
uniform sampler2D Sampler2; // 256×1 RGBA16F 黑体 LUT
uniform sampler2D Sampler3; // 64×64 蓝噪声
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积噪声

uniform mat4 InvProj;
uniform mat4 InvView;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams;
uniform vec4 CameraFrac;
uniform vec4 ScarCenterLen; // xyz=斩痕中心相对相机, w=半长 halfLen(m)
uniform vec4 ScarAxisAlong; // xyz=长度单位轴, w=外包络半宽 halfOuterW(m)
uniform vec4 ScarAxisRight; // xyz=横向单位轴, w=上探高度 topLift(m)
uniform vec4 ScarAxisUp;    // xyz=法向单位轴, w=下探深度 botDepth(m)
uniform vec4 ScarState;     // x=passMode(0=body, 1=hdr), y=openScale(0..1), z=sutureProg(0..1), w=alpha(0..1)
uniform vec4 ScarStyle;     // x=scarHalfWidth(m), y=pitDepth(m), z=seed01, w=bladePhase(0..1)

out vec4 fragColor;

void main() {
    // ── 一致控制流顶部计算射线与角足迹（零 GLSL UB） ──
    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    vec4 vc = InvProj * vec4(screenUv * 2.0 - 1.0, 1.0, 1.0);
    vec3 vRay = normalize(vc.xyz / (max(abs(vc.w), 1.0e-5) * (vc.w < 0.0 ? -1.0 : 1.0)));
    vec3 rd = normalize((InvView * vec4(vRay, 0.0)).xyz);
    float angFoot = clamp(max(length(dFdx(rd)), length(dFdy(rd))), 0.0004, 0.045);

    float alpha = stSaturate(ScarState.w);
    float openScale = stSaturate(ScarState.y);
    if (alpha <= 0.004 || openScale <= 0.004) {
        discard;
    }

    float rawDepth = textureLod(Sampler0, screenUv, 0.0).r;
    if (rawDepth >= 0.9999) {
        discard;
    }

    vec3 wp = stReconstructWorldRel(rawDepth, screenUv, InvProj, InvView);
    vec3 dRel = wp - ScarCenterLen.xyz;

    vec3 axAlong = normalize(ScarAxisAlong.xyz);
    vec3 axRight = normalize(ScarAxisRight.xyz);
    vec3 axUp    = normalize(ScarAxisUp.xyz);

    float along  = dot(dRel, axAlong);
    float across = dot(dRel, axRight);
    float vert   = dot(dRel, axUp);

    float halfLen = max(ScarCenterLen.w, 1.5);
    float topLift = max(ScarAxisRight.w, 1.5);
    float botDepth = max(ScarAxisUp.w, 2.0);
    if (abs(along) > halfLen * 1.08 || vert > topLift || vert < -botDepth) {
        discard;
    }

    float suture = stSaturate(ScarState.z);
    float seed = ScarStyle.z;
    float phase = stSaturate(ScarStyle.w);
    float baseHalfW = max(ScarStyle.x, 0.14) * openScale;
    float pitDepth = max(ScarStyle.y, 2.2);

    // 末端拉链式缝合收缩：suture 从 0->1 时，斩痕自两端向中心收缩合拢！
    float activeHalfLen = halfLen * max(0.06, 1.0 - suture * 0.94);
    float alongNorm = abs(along) / max(activeHalfLen, 0.25);
    if (alongNorm > 1.15) {
        discard;
    }

    // 刀锋透镜半宽：中央宽阔、两端尖锐收笔 + 细微晶体折角锯齿（贴合地形世界坐标零滑动）
    vec3 worldAbs = wp + CameraFrac.xyz;
    float jagN = textureLod(Noise3D, worldAbs * 0.55 + vec3(seed * 7.3, 0.0, -seed * 4.1), 0.0).r;
    float jag = (jagN - 0.5) * 0.28 * baseHalfW;
    float lensProfile = stSafePow(max(0.0, 1.0 - alongNorm * alongNorm), 0.65);
    float localHalfW = max(0.02, baseHalfW * lensProfile + jag * lensProfile);
    float outerMargin = baseHalfW * 1.95 + 0.36;

    float absAcross = abs(across);
    if (absAcross > outerMargin) {
        discard;
    }

    // 高度边界柔和消隐，杜绝悬崖/树冠顶部硬切方框
    float vertFade = smoothstep(topLift, topLift * 0.45, vert) * smoothstep(-botDepth, -botDepth * 0.55, vert);
    if (vertFade <= 0.004) {
        discard;
    }

    float reliefVis = 1.0;
    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = textureLod(Sampler1, rUv, 0.0);
        float sceneT = length(wp);
        if (rMeta.r < 5.0e5) {
            float behind = smoothstep(rMeta.r - 0.10, rMeta.r + 0.14, sceneT);
            reliefVis = mix(1.0, stSaturate(rMeta.g), behind);
        }
    }

    bool hdrPass = ScarState.x >= 0.5;
    float insideCrack = 1.0 - smoothstep(localHalfW * 0.72, localHalfW * 1.04, absAcross);
    float rimDist = abs(absAcross - localHalfW);
    float sideSign = (across >= 0.0) ? 1.0 : -1.0;

    // ── Pass 0: Body 极夜深空吸光沟底 + 焦黑曜石切壁唇缘 ──
    if (!hdrPass) {
        float scorchLip = exp(-pow(rimDist / max(localHalfW * 0.75, 0.12), 2.0)) * (1.0 - smoothstep(0.85, 1.08, alongNorm)) * 0.78;
        float bodyA = stSaturate(max(insideCrack * 0.99, scorchLip) * vertFade * alpha * reliefVis);
        if (bodyA <= 0.004) {
            discard;
        }
        vec3 bodyCol = mix(vec3(0.002, 0.005, 0.014), vec3(0.0008, 0.0018, 0.0075), insideCrack);
        fragColor = vec4(stSanitize(bodyCol * bodyA), bodyA);
        return;
    }

    // ── Pass 1: HDR 8 步真 3D 视差曜石断壁 + 沟底璀璨无尽星海 + 拉链缝合光丝 ──
    vec3 cWhite = stPhaseStarWhite(phase);
    vec3 cCyan  = stPhaseNebulaCyan(phase);
    vec3 cRoyal = mix(vec3(0.03, 0.24, 0.94), stPhaseNebulaViolet(phase), 0.25);
    vec3 cGold  = stPhaseAstroGold(phase);
    vec3 ksCol  = stStringKaiserEdgeColor(sideSign, phase);

    vec3 trenchHdr = vec3(0.0);
    if (insideCrack > 0.01) {
        // 沿视线向地裂内部执行 8 步 3D 视差步进，精确判定撞击黑曜阶梯岩壁还是直视沟底无尽星海！
        float rdUp = min(-0.18, dot(rd, axUp));
        float rdRight = dot(rd, axRight);
        float rdAlong = dot(rd, axAlong);
        float hitWall = 0.0;
        float hitDepthNorm = 1.0;
        float hitWallNoise = 0.0;

        float stepDt = (pitDepth / abs(rdUp)) * (1.0 / 8.0);
        float jitter = textureLod(Sampler3, screenUv * (OutSize / 64.0), 0.0).r;
        for (int s = 0; s < 8; s++) {
            float tStep = (float(s) + 0.35 + jitter * 0.45) * stepDt;
            float depthBelow = abs(rdUp) * tStep;
            float dNorm = stSaturate(depthBelow / pitDepth);
            float pAcross = across + rdRight * tStep;
            float pAlong  = along  + rdAlong * tStep;
            float wShrink = mix(1.0, 0.48, dNorm);
            vec3 sampleP = worldAbs + rd * tStep;
            float wallN = textureLod(Noise3D, sampleP * 0.48 + vec3(seed * 3.9, -dNorm * 0.7, 0.0), 0.0).g;
            float wallHalf = localHalfW * wShrink + (wallN - 0.5) * 0.08 * localHalfW;
            if (abs(pAcross) > wallHalf || abs(pAlong) > activeHalfLen * mix(1.0, 0.88, dNorm)) {
                hitWall = 1.0;
                hitDepthNorm = dNorm;
                hitWallNoise = wallN;
                break;
            }
        }

        if (hitWall > 0.5) {
            // 黑曜水晶断壁：深邃极暗黑曜岩层 + 克制皇家蓝/冰青层理微脉（衬托沟底无尽星海！）
            float strata = pow(0.5 + 0.5 * sin(hitDepthNorm * 20.0 + hitWallNoise * 5.0), 7.0);
            float heat = (1.0 - hitDepthNorm * 0.82) * (1.0 - suture * 0.35);
            vec3 wallCol = mix(cRoyal * 0.55, ksCol * 0.72, smoothstep(0.25, 0.88, heat));
            trenchHdr += wallCol * ((0.12 + 0.36 * strata) * (0.35 + 0.65 * heat))
                       + cWhite * (strata * heat * heat * 0.35);
        } else {
            // 直通裂沟最深处：展现完整漆黑邃密双层无尽星海与钻石繁星！
            vec3 abBody, abStars;
            stEvalStringCosmicAbyss(rd, InvView, StTime, angFoot, phase, Noise3D, Sampler2, 0.92, abBody, abStars);
            trenchHdr += abBody * 0.25 + abStars * 1.35;
        }
    }

    // 唇缘极锋利冰青×星金细刃（严禁向地沟内部渗白！）+ 拉链两端缝合焊点星辉
    float outsideGuard = mix(0.04, 1.0, smoothstep(localHalfW * 0.84, localHalfW * 1.04, absAcross));
    float lipCore = exp(-pow(rimDist / max(localHalfW * 0.085, 0.018), 2.0)) * (1.0 - smoothstep(0.92, 1.06, alongNorm));
    float lipHalo = exp(-rimDist / max(localHalfW * 0.38, 0.08)) * outsideGuard * (1.0 - smoothstep(0.90, 1.08, alongNorm));
    float zipTip = exp(-pow((alongNorm - 0.96) / 0.085, 2.0)) * exp(-absAcross / max(localHalfW * 0.65, 0.09)) * (0.25 + 1.25 * suture);

    float coolMul = mix(1.08, 0.68, suture);
    vec3 lipEmit = cWhite * ((lipCore * 1.35 + zipTip * 3.8) * coolMul)
                 + ksCol  * (lipHalo * 0.52 * coolMul + zipTip * 1.65)
                 + cGold  * (zipTip * 1.65 * suture);

    vec3 outHdr = (trenchHdr * insideCrack + lipEmit) * vertFade * alpha * reliefVis;
    fragColor = vec4(stSanitize(outHdr), 0.0);
}
