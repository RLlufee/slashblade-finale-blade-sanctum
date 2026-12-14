#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// Step 6.3：SE 4 满层虫洞坍缩 · 零步进解析点质量引力透镜 + 倒像 + 三重深度防鬼影 + 通量守恒爱因斯坦环
// 支持多虫洞由远及近配合 Stage 4 scissorRect 局部回拷乒乓逐座渲染（近虫洞可二次弯曲远虫洞与其爱因斯坦环）

uniform sampler2D Sampler0;       // currentSceneTex (线性 HDR)
uniform sampler2D Sampler1;       // SceneDepth (R32F)
uniform sampler2D Sampler2;       // BlackbodyLut
uniform sampler2D Sampler3;       // BlueNoise
uniform sampler2D PrevSceneEmit;  // 已有场景自发光（支持远虫洞爱因斯坦环被近虫洞一并折射！）
uniform sampler2D ReliefMetaTex;
uniform sampler3D Noise3D;

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 BladePhase;          // x = phase [0..1]
uniform vec4 ReliefParams;        // xy = uvMax, z = hasRelief
uniform vec4 WormholeMeta;        // x = count (1..4), y = hasPrevEmit, z = detailTier, w = unused

// 同 Pass 最多 4 座互不重叠虫洞（重叠时由远及近逐座带 scissorRect 发射 count=1）
uniform vec4 WormholePosRad[4];   // xyz = 相对相机中心, w = 物理外半径 (m)
uniform vec4 WormholeScreen[4];   // xy = centerUv, z = einsteinR_uv, w = outerR_uv
uniform vec4 WormholeState[4];    // x = pinch01 (0..1), y = burstFade (0=捏缩, >0=崩断缝合残痕), z = alpha, w = seed01
uniform vec4 WormholeAxis[4];     // xyz = 向心拉拽/帧拖曳主轴, w = centerDist (m)

in vec2 texCoord;

out vec4 outColor;
out vec4 outEmit;

void main() {
    vec2 uv = texCoord;
    // 在一致控制流中预先计算像素级 UV 步长，供全着色器通量守恒抗闪烁使用
    float pxUv = max(max(length(vec2(dFdx(uv.x), dFdy(uv.x))), length(vec2(dFdx(uv.y), dFdy(uv.y)))), 1.0 / max(OutSize.y, 360.0));

    vec3 baseColor = stSanitize(texture(Sampler0, uv).rgb);
    vec3 baseEmit = (WormholeMeta.y > 0.5) ? stSanitize(texture(PrevSceneEmit, uv).rgb) : vec3(0.0);

    int count = int(clamp(WormholeMeta.x + 0.5, 0.0, 4.0));
    if (count <= 0) {
        outColor = vec4(baseColor, 1.0);
        outEmit = vec4(baseEmit, 1.0);
        return;
    }

    float rawDepth = texture(Sampler1, uv).r;
    float sceneDist = stSceneDistance(rawDepth, uv, InvProj);
    float aspect = OutSize.x / max(OutSize.y, 1.0);
    float phase = clamp(BladePhase.x, 0.0, 1.0);

    // 浮雕深度遮挡探针（避免虫洞覆盖于更近的 3D 浮雕法阵之上）
    float reliefDist = 60000.0;
    if (ReliefParams.z > 0.5) {
        vec4 rMeta = texture(ReliefMetaTex, uv * ReliefParams.xy);
        if (rMeta.a > 0.04) {
            reliefDist = rMeta.r;
        }
    }

    vec3 curColor = baseColor;
    vec3 curEmit = baseEmit;

    for (int i = 0; i < 4; i++) {
        if (i >= count) {
            break;
        }
        vec4 scr = WormholeScreen[i];
        vec4 st = WormholeState[i];
        vec4 pr = WormholePosRad[i];
        vec4 ax = WormholeAxis[i];

        float alpha = st.z;
        float outerR = scr.w;
        float einsteinR = scr.z;
        if (alpha <= 0.002 || outerR <= 1.0e-4) {
            continue;
        }

        // 以纵横比校正后的屏幕径向矢量为角距 θ
        vec2 delta = vec2((uv.x - scr.x) * aspect, uv.y - scr.y);
        float theta = length(delta);
        if (theta > outerR * 1.18) {
            continue;
        }

        float centerDist = max(0.35, ax.w);
        float frontDist = max(0.18, centerDist - pr.w * 0.62);

        // ── 防前景鬼影保护 1：前景方块/实体/玩家手部/近景浮雕直接遮挡虫洞 ──
        if (sceneDist < frontDist - 0.12 || reliefDist < frontDist - 0.12) {
            continue;
        }

        float pinch = clamp(st.x, 0.0, 1.0);
        float burstStage = clamp(st.y, 0.0, 1.0);
        float seed = st.w;
        vec2 radDir = (theta > 1.0e-5) ? (delta / theta) : vec2(1.0, 0.0);
        vec2 tanDir = vec2(-radDir.y, radDir.x);
        float angle = atan(radDir.y, radDir.x);

        // 外缘零畸变平滑包络（1.0 - smoothstep 严格单调）
        float outerFalloff = 1.0 - smoothstep(outerR * 0.42, outerR * 1.08, theta);
        float edgeMask = outerFalloff * outerFalloff * alpha;

        // ── 阶段分支：捏缩透镜期 (burstStage == 0) vs 崩断后针裂缝合残痕 (burstStage > 0) ──
        float lensStrength = (1.0 - smoothstep(0.0, 0.45, burstStage)) * alpha;

        if (lensStrength > 0.004 && einsteinR > 1.0e-4) {
            // 解析点质量引力透镜：θ_src = θ - θ_E² / θ；当 θ < θ_E 时 θ_src 变号自然呈现倒立二次虚像！
            float safeTheta = max(theta, einsteinR * 0.18);
            float thetaSrc = theta - (einsteinR * einsteinR) / safeTheta;
            // 随边缘包络平滑回到未畸变角距 θ，杜绝外缘跳变硬边
            float blendedTheta = mix(theta, thetaSrc, outerFalloff);
            // 叠加克制帧拖曳微旋，强化向心吸入旋转动势
            float dragSwirl = (0.14 + 0.28 * pinch) * exp(-theta / max(einsteinR * 1.15, 1.0e-4)) * outerFalloff;
            float cosS = cos(dragSwirl);
            float sinS = sin(dragSwirl);
            vec2 twistedDir = vec2(radDir.x * cosS - radDir.y * sinS, radDir.x * sinS + radDir.y * cosS);

            vec2 srcDelta = twistedDir * blendedTheta;
            vec2 baseRefUv = scr.xy + vec2(srcDelta.x / aspect, srcDelta.y);

            // 视口边界柔和保护，防止贴边拉伸黑条
            vec2 clampedUv = clamp(baseRefUv, vec2(0.004), vec2(0.996));
            float vpGuard = (1.0 - smoothstep(0.94, 1.04, max(abs(baseRefUv.x * 2.0 - 1.0), abs(baseRefUv.y * 2.0 - 1.0))));

            // RGB 棱镜色散（近爱因斯坦环处色散最晶莹）
            float ringProx = exp(-pow((theta - einsteinR) / max(einsteinR * 0.45, pxUv * 4.0), 2.0));
            vec2 chromaDir = vec2(radDir.x / aspect, radDir.y) * (einsteinR * (0.045 + 0.085 * ringProx) * outerFalloff);
            vec2 uvR = clamp(clampedUv - chromaDir * 0.85, vec2(0.004), vec2(0.996));
            vec2 uvG = clampedUv;
            vec2 uvB = clamp(clampedUv + chromaDir * 1.15, vec2(0.004), vec2(0.996));

            // ── 防前景鬼影保护 2：折射落点深度核查，禁止把前景柱子/玩家武器抽进远处虫洞！ ──
            float refDepth = texture(Sampler1, uvG).r;
            float refDist = stSceneDistance(refDepth, uvG, InvProj);
            float fgReject = smoothstep(centerDist - 0.45, centerDist - 0.06, refDist);
            // 兼顾 3D 浮雕前景守卫
            if (ReliefParams.z > 0.5) {
                vec4 rRef = texture(ReliefMetaTex, uvG * ReliefParams.xy);
                if (rRef.a > 0.08 && rRef.r < centerDist - 0.35) {
                    fgReject *= 0.15;
                }
            }
            float validRefract = fgReject * vpGuard * lensStrength;

            vec3 refCol = vec3(
                stSanitize(texture(Sampler0, uvR).rgb).r,
                stSanitize(texture(Sampler0, uvG).rgb).g,
                stSanitize(texture(Sampler0, uvB).rgb).b
            );
            vec3 refEmit = (WormholeMeta.y > 0.5) ? stSanitize(texture(PrevSceneEmit, uvG).rgb) : vec3(0.0);

            // 倒像微幅引力谱移染色（内像偏深空皇家蓝，高相变升压向切伦科夫冰青过渡，0% 粉紫）
            float insideEinstein = 1.0 - smoothstep(einsteinR * 0.82, einsteinR * 1.08, theta);
            vec3 innerTint = mix(vec3(0.74, 0.88, 1.24), vec3(0.84, 1.06, 1.22), phase);
            refCol *= mix(vec3(1.0), innerTint, insideEinstein * 0.48);

            curColor = mix(curColor, refCol, validRefract);
            curEmit = mix(curEmit, refEmit, validRefract * 0.85);

            // ── 深渊事件视界吞光黑核 + 64³ 螺旋吸入空间裂隙 ──
            float throatR = einsteinR * mix(0.46, 0.24, pinch * pinch);
            float coreMask = (1.0 - smoothstep(throatR * 0.55, throatR * 1.18, theta)) * lensStrength;
            vec3 noiseCoord = vec3(
                cos(angle * 2.0 + StTime * 3.8 + seed * 12.0) * 0.45 + 0.5,
                sin(angle * 2.0 + StTime * 3.8 + seed * 12.0) * 0.45 + 0.5,
                theta / max(einsteinR, 1.0e-4) * 1.8 - StTime * 1.35 + seed
            );
            float vortexN = texture(Noise3D, fract(noiseCoord)).r;
            float swirlStreak = smoothstep(0.46, 0.86, vortexN) * (1.0 - smoothstep(throatR * 0.12, throatR * 1.12, theta));
            vec3 abyssVoid = vec3(0.004, 0.008, 0.022);
            curColor = mix(curColor, abyssVoid, coreMask * 0.96);
            curEmit *= (1.0 - coreMask * 0.92);

            // ── 通量守恒三重爱因斯坦环（冷白主芯 + 切伦科夫冰青 + 皇家深蓝/星金外晕，写进 outEmit 触发 Bloom） ──
            float wCore0 = max(einsteinR * 0.036, pxUv * 0.75);
            float wCore = max(wCore0, 1.35 * pxUv);
            float fluxCore = wCore0 / max(wCore, 1.0e-5);
            float dRing = (theta - einsteinR) / max(wCore, 1.0e-5);
            float ringCore = exp(-dRing * dRing) * fluxCore;

            float wHalo = max(einsteinR * 0.14, 3.2 * pxUv);
            float dHalo = (theta - einsteinR * 1.03) / max(wHalo, 1.0e-5);
            float ringHalo = exp(-dHalo * dHalo);

            // 二阶内光子亚环（位于喉口边界，捏缩末期骤然白热化）
            float wSub = max(einsteinR * 0.032, 1.4 * pxUv);
            float dSub = (theta - throatR * 1.04) / max(wSub, 1.0e-5);
            float subRing = exp(-dSub * dSub) * (0.65 + 1.35 * pinch);

            // 沿环高速旋进的双峰引力星芒调制
            float azimPulse = 0.78 + 0.22 * cos(angle * 2.0 - StTime * (5.5 + 8.0 * pinch) + seed * 6.283);
            vec3 colCyan = mix(vec3(0.16, 0.92, 1.00), vec3(0.42, 0.96, 1.00), phase * 0.50);
            vec3 colDeepBlue = mix(vec3(0.14, 0.38, 0.98), vec3(0.22, 0.52, 1.00), phase * 0.55);
            vec3 colGold = vec3(0.98, 0.84, 0.48);
            vec3 ringTint = mix(colCyan, colGold, pinch * pinch * 0.72);

            vec3 ringLight = (
                vec3(0.95, 0.99, 1.0) * (ringCore * (2.6 + 4.2 * pinch))
                + ringTint * (ringHalo * (1.25 + 1.85 * pinch) + subRing * 1.95)
                + colDeepBlue * (swirlStreak * (1.1 + 1.4 * pinch))
            ) * azimPulse * lensStrength;

            // 捏缩最后 1.5 tick 奇点针尖白点爆闪（预告 t=6t 崩断！）
            float pinchClimax = smoothstep(0.76, 1.0, pinch);
            float needleSpot = exp(-pow(theta / max(einsteinR * 0.12, pxUv * 2.5), 2.0)) * pinchClimax * lensStrength;
            ringLight += mix(vec3(0.85, 0.98, 1.0), colGold, 0.35) * (needleSpot * 7.5);

            curColor += ringLight * 0.36;
            curEmit += ringLight;
        }

        // ── 崩断后残痕：高能十字星芒瞬间收束为细窄时空缝合裂纹，干净消散零残留 ──
        if (burstStage > 0.001) {
            float seamFade = (1.0 - smoothstep(0.0, 1.0, burstStage));
            seamFade *= seamFade * alpha;
            float seamTilt = seed * 3.1415926;
            float cs = cos(seamTilt);
            float sn = sin(seamTilt);
            vec2 localP = vec2(delta.x * cs - delta.y * sn, delta.x * sn + delta.y * cs);
            float halfLen = outerR * (0.42 * (1.0 - 0.72 * burstStage));
            float halfThick = max(pxUv * 1.5, outerR * 0.018 * (1.0 - 0.65 * burstStage));
            float along = clamp(abs(localP.x) / max(halfLen, 1.0e-4), 0.0, 1.0);
            float perp = abs(localP.y) / max(halfThick * (1.0 - along * 0.85), 1.0e-5);
            float seamLine = exp(-perp * perp) * (1.0 - smoothstep(0.78, 1.0, along));

            // 崩断首瞬极窄十字星芒
            float burstFlash = (1.0 - smoothstep(0.0, 0.28, burstStage));
            float crossX = exp(-abs(localP.y) / max(pxUv * 2.2, 1.0e-5)) * (1.0 - smoothstep(0.0, outerR * 0.95, abs(localP.x)));
            float crossY = exp(-abs(localP.x) / max(pxUv * 2.2, 1.0e-5)) * (1.0 - smoothstep(0.0, outerR * 0.55, abs(localP.y)));
            float crossStar = (crossX + crossY * 0.75) * burstFlash * burstFlash;

            vec3 seamCol = mix(vec3(0.42, 0.94, 1.0), vec3(1.0, 0.86, 0.52), 0.45);
            vec3 scarLight = (seamCol * seamLine * 3.2 + vec3(0.95, 0.98, 1.0) * crossStar * 5.2) * seamFade;
            curColor += scarLight * 0.30;
            curEmit += scarLight;
        }
    }

    outColor = vec4(max(stSanitize(curColor), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(curEmit), vec3(0.0)), 1.0);
}
