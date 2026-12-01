#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// SE 3「伽马霆爆」Bucket 1：不透光实心白热主柱双通道着色器（Step 5.2 · 共享 D24 硬件深度）
//   - Body（BeamParams.x < 0.5）：背面剔除写共享 D24 + alpha≈0.985 极夜暗核托底，白昼晴空零穿透；
//   - HDR（BeamParams.x >= 0.5）：读共享 D24，分层演播：
//       1. 轴心 10~18 HDR 绝对白热奇点脊（收尾抽成发丝时瞬时增亮）；
//       2. 双速滚涌等离子体鞘（高速下冲切伦科夫冰青流 × 螺旋湍流电紫脉络 × 黑体色温 LUT）；
//       3. stepDown 柱底像素级地形交界炽白熔融接地环（斜坡/楼梯/岩壁严丝合缝零悬空）；
//       4. 高空 3D 浮雕圆管 ReliefMeta 真实前后穿孔遮挡（前管遮光柱，光柱遮后管）！
// =================================================================================================
uniform sampler2D Sampler0; // R32F 纯净不透明场景深度
uniform sampler2D Sampler1; // RGBA32F 3D 浮雕法阵 ReliefMeta
uniform sampler2D Sampler2; // 256×1 RGBA16F 普朗克×CIE 黑体 LUT
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积噪声

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 CameraFrac;   // xyz = 相机世界坐标 mod 64
uniform vec4 ReliefParams; // xy = reliefUvMax, z = hasRelief(>0.5)
uniform vec4 BeamParams;   // x=passMode(0=body, 1=hdr), y=energyScale, z=depthBiasNdc, w=insideMode(>0.5)
uniform vec4 BladePhase;   // x=phase(0..1), y=relicPulse, z=0, w=0

in vec4 vertexColor; // r=beamEnv, g=pinchSpike, b=seed01, a=alpha
in vec2 texCoord0;   // x=azimuth, y=along
in vec3 vRelPos;
in vec3 vWorldNormal;
in vec2 vMeta;       // x=edgeFade, y=ignitionFlash

out vec4 fragColor;

void main() {
    float beamEnv = stSaturate(vertexColor.r);
    float pinchSpike = stSaturate(vertexColor.g);
    float seed = vertexColor.b;
    float alpha = stSaturate(vertexColor.a) * stSaturate(vMeta.x);
    if (beamEnv <= 0.002 || alpha <= 0.002) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    float sceneDepth = texture(Sampler0, screenUv).r;
    float sceneT = stSceneDistance(sceneDepth, screenUv, InvProj);
    float fragDist = max(length(vRelPos), 0.05);

    // stepDown 严格地形裁切：埋入地面以下部分彻底剔除，交界边缘仅留 0.10m 柔接杜绝悬空锯齿
    if (fragDist >= sceneT + 0.03) {
        discard;
    }
    float depthVis = stSoftDepthFade(sceneT + 0.03, fragDist, 0.11);
    if (depthVis <= 0.005) {
        discard;
    }

    // 高空 3D 物理圆管浮雕法阵真实前后穿孔遮挡（前管遮主柱，主柱穿管心）
    float reliefVis = 1.0;
    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
        vec4 rMeta = texture(Sampler1, rUv);
        if (rMeta.r < 5.0e5 && fragDist > rMeta.r + 0.08) {
            reliefVis = stSaturate(rMeta.g);
        }
    }

    bool isBodyPass = (BeamParams.x < 0.5);
    bool isInside = (BeamParams.w > 0.5);
    if (isBodyPass && reliefVis < 0.08) {
        // 被前方 3D 浮雕圆管实心遮挡处直接丢弃，严禁写入 D24 或 body 覆盖管壁
        discard;
    }
    float totalVis = depthVis * reliefVis * alpha;
    if (totalVis <= 0.004) {
        discard;
    }

    vec3 rayDir = vRelPos / fragDist;
    vec3 N = normalize(vWorldNormal);
    float ndv = abs(dot(N, -rayDir));
    float along = texCoord0.y;
    float phase = stSaturate(BladePhase.x);

    vec3 cAbyss  = stPhaseAbyss(phase);
    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);

    // 圆柱轮廓抗锯齿羽化（柱外保持 98.5% 绝对不透光实心内核，最外 14% 掠射边柔和抗锯齿防锯齿硬边）
    float solidProfile = isInside ? 1.0 : smoothstep(0.02, 0.24, ndv);
    float hardInterior = isInside ? 1.0 : smoothstep(0.10, 0.34, ndv);

    // ── Bucket 1a：body 通道（写共享 D24 + 不透光深空暗核托底，彻底隔绝白昼绿草与蓝天透底） ──
    if (isBodyPass) {
        float outA = stSaturate(solidProfile * (0.985 * mix(0.88, 1.0, hardInterior)) * totalVis);
        if (outA <= 0.025) {
            // 极薄掠射外缘不写 D24，防止透明边切出黑缝
            discard;
        }
        // 核心略带深靛星渊底色，柱缘压黑建立极高边缘反差
        vec3 darkCore = mix(cAbyss * 0.45, mix(cAbyss, cCyan * 0.08, 0.35), hardInterior);
        fragColor = vec4(darkCore * outA, outA);
        return;
    }

    // ── Bucket 1b：hdrGeo 通道（读共享 D24 · 轴心白热 + 双速滚涌等离子 + 接地熔融炽环） ──
    float energyScale = max(BeamParams.y, 0.1);
    float ignFlash = stSaturate(vMeta.y);
    vec3 wp = CameraFrac.xyz + vRelPos;

    // 1. 双速滚涌 64³ 3D 等离子体流场（高速下冲相对论洪流 × 中速螺旋反向湍流，无任何 UV 接缝）
    vec3 pFast = vec3(wp.x * 0.36, wp.y * 0.16 + StTime * 11.2, wp.z * 0.36) + vec3(seed * 5.1, 0.0, seed * 3.7);
    vec4 nFast = texture(Noise3D, pFast);

    // 沿柱面缓慢旋扭的第二层电离丝缕
    float twistAng = along * 5.5 - StTime * 4.2 + seed * ST_TAU;
    vec2 rotXZ = stRot2(twistAng) * wp.xz;
    vec3 pMid = vec3(rotXZ.x * 0.48, wp.y * 0.24 + StTime * 5.4, rotXZ.y * 0.48) + vec3(0.31, seed * 2.3, 0.67);
    vec4 nMid = texture(Noise3D, pMid);

    // 脊状电离丝带（锐利等离子纤维而非糊状雾斑）
    float ridgeFast = stSafePow(1.0 - abs(nFast.r * 2.0 - 1.0), 2.8);
    float ridgeMid  = stSafePow(1.0 - abs(nMid.a * 2.0 - 1.0), 2.4);
    float plasmaTurbulence = 0.55 + 0.45 * (nFast.g * 0.6 + nMid.r * 0.4);

    // 轴向超音速马赫激波节（高速向地表轰坠的密度波结）
    float machCell = 0.84 + 0.16 * sin(along * 42.0 + StTime * 36.0 + nFast.b * 4.5);

    // 2. 同轴径向能量剖面（严守不透光实心柱层次：内芯盲目炽白 → 中鞘高饱和冰青/电紫滚涌 → 外沿锐利电离锋）
    float axialCore = isInside ? 0.62 : stSafePow(ndv, 1.55);
    float midSheath = isInside ? 0.72 : (smoothstep(0.06, 0.42, ndv) * (1.0 - smoothstep(0.68, 0.96, ndv) * 0.45));
    float rimShear  = isInside ? 0.25 : (exp(-ndv * 5.8) * smoothstep(0.01, 0.16, ndv));

    // 黑体物理高温色温（14000K 电青 → 38000K 极炽星白），融合无尽星空相变色板
    float kelvin = mix(13500.0, 38500.0, stSaturate(axialCore * 0.85 + ridgeFast * 0.35 + pinchSpike * 0.45));
    vec3 bbHot = stSampleBlackbodyLut(Sampler2, kelvin);
    vec3 sheathTint = mix(cCyan, cViolet, stSaturate(0.28 + 0.46 * ridgeMid - 0.22 * ridgeFast + phase * 0.22));
    vec3 limbTint   = mix(cViolet, mix(cCyan, cGold, 0.28), 0.35 + 0.45 * ridgeFast);

    // 3. stepDown 像素级地形交界炽白接地等离子环（紧贴楼梯/斜坡/墙体轮廓发亮，零悬空缝隙）
    float contactGap = max(sceneT - fragDist, 0.0);
    float lowBand = 1.0 - smoothstep(-0.02, 0.24, along);
    float groundSeam = exp(-contactGap * 2.85) * lowBand;
    float groundSplash = exp(-contactGap * 0.95) * lowBand * (0.60 + 0.40 * ridgeFast);

    // 高空炮口出射段微增亮（连接 3D 浮雕聚焦阵）
    float muzzleGlow = smoothstep(0.76, 0.98, along) * (0.65 + 0.35 * ridgeFast);

    // 4. 组合线性 HDR 辐射度（中心 10~17 HDR 经 AgX 顺滑泄向绝对星白，柱侧保留高饱和青紫滚涌等离子细节）
    float coreGain = (10.5 + 4.8 * ignFlash + 7.2 * pinchSpike) * machCell;
    vec3 col = mix(bbHot, cWhite, 0.62) * (axialCore * coreGain)
        + sheathTint * (midSheath * (2.8 + 3.2 * ridgeFast + 1.8 * ridgeMid) * plasmaTurbulence)
        + limbTint * (rimShear * (2.6 + 2.2 * ridgeFast))
        + mix(cCyan, cWhite, 0.68) * (groundSeam * 9.5 + groundSplash * 3.4)
        + mix(cGold, cWhite, 0.65) * (muzzleGlow * 2.4);

    // 玩家主动步入主柱内部时柔化亮度防纯白死屏，营造身处电离风暴中心的沉浸压迫感
    if (isInside) {
        float insideBreath = 0.44 + 0.16 * ridgeFast;
        col *= insideBreath;
    }

    float finalVis = totalVis * (isInside ? 1.0 : smoothstep(0.01, 0.14, ndv));
    fragColor = vec4(max(stSanitize(col * finalVis * energyScale * beamEnv), vec3(0.0)), 1.0);
}
