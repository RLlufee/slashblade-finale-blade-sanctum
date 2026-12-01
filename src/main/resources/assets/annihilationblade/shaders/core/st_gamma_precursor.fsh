#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_hud.glsl>

// =================================================================================================
// SE 3「伽马霆爆」先导校准几何双通道着色器（Step 5.1 · 共享 D24 硬件深度）
//   vPartType:
//     0 = 天顶极细激光校准标线（暗核包边 + 发丝白芯 + 向下高速测距节点）
//     1 = 9~12t 白热先导能量弹与电离尾迹（梭形高能白热头 + 切伦科夫青激波弓 + 电紫尾迹）
//     2 = 阵列中心 8 芒解析衍射镜头星芒（stGlint + 变形水平主芒）
//     3 = 3 层圆锥凝结激波环（高压白热内锋 + 6 波长薄膜微虹彩音爆云带 + 湍流外羽）
//     4 = 天顶星海裂口垂落克制伴生细星丝（锁第 1~2 阶，作为节奏铺垫绝不抢主镜头）
// =================================================================================================
uniform sampler2D Sampler0; // R32F 共享不透明场景深度
uniform sampler2D Sampler1; // RGBA32F 3D 浮雕法阵 ReliefMeta

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams; // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 PrecParams;   // x=passMode(0=body, 1=hdr), y=energyScale, z=depthBiasNdc, w=0
uniform vec4 BladePhase;   // x=phase(0..1), y=relicPulse, z=0, w=0

in vec4 vertexColor; // r=progress(0..1), g=surge(0..1), b=seed01(0..1), a=alpha(0..1)
in vec2 texCoord0;
in vec3 vRelPos;
in vec3 vWorldNormal;
in vec2 vMeta;       // x=extraA(0..1), y=extraB(0..1)
flat in int vPartType;

out vec4 fragColor;

void main() {
    float alphaIn = stSaturate(vertexColor.a);
    if (alphaIn <= 0.002) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    float sceneDepth = texture(Sampler0, screenUv).r;
    float sceneT = stSceneDistance(sceneDepth, screenUv, InvProj);
    float fragDist = length(vRelPos);

    // 软场景深度裁切：标线与凝结环贴近地面/建筑时丝滑过渡，绝不生硬穿模
    float depthSoft = (vPartType == 3) ? 0.55 : 0.28;
    float depthVis = stSoftDepthFade(sceneT, fragDist, depthSoft);
    if (depthVis <= 0.002) {
        discard;
    }

    // 3D 物理圆管浮雕法阵真实前后穿孔遮挡
    float reliefVis = 1.0;
    if (ReliefParams.z > 0.5) {
        vec2 safeMax = clamp(ReliefParams.xy, vec2(0.05), vec2(1.0));
        vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), safeMax - vec2(0.0005));
        vec4 rMeta = texture(Sampler1, rUv);
        if (fragDist > rMeta.r + 0.08) {
            reliefVis = stSaturate(rMeta.g);
        }
    }
    float totalVis = depthVis * reliefVis * alphaIn;
    if (totalVis <= 0.002) {
        discard;
    }

    bool isBodyPass = (PrecParams.x < 0.5);
    float energyScale = max(PrecParams.y, 0.1);
    float phase = stSaturate(BladePhase.x);
    float prog = stSaturate(vertexColor.r);
    float surge = stSaturate(vertexColor.g);
    float seed = vertexColor.b;

    vec3 cAbyss  = stPhaseAbyss(phase);
    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);

    float dx = abs(texCoord0.x - 0.5) * 2.0; // 0=中心, 1=边缘
    float uy = texCoord0.y;

    if (vPartType == 0) {
        // ── Part 0: 天顶极细激光校准标线（自阵列中心笔直贯地） ──
        float endFade = smoothstep(0.0, 0.04, uy) * (1.0 - smoothstep(0.96, 1.0, uy));
        float darkSheath = exp(-dx * dx * 8.5) * endFade;
        float coreLine = exp(-dx * dx * 165.0) * endFade;
        float midHalo = exp(-dx * dx * 22.0) * endFade;

        // 沿标线向下高速奔涌的精密测距光节点
        float scanPos = fract(uy * 7.5 - StTime * (3.2 + 2.8 * surge) + seed);
        float pulseBead = exp(-pow((scanPos - 0.5) * 14.0, 2.0)) * exp(-dx * dx * 32.0) * endFade;
        float fineTick = stSafePow(0.5 + 0.5 * sin(uy * 96.0 - StTime * 10.0), 10.0) * exp(-dx * dx * 45.0) * endFade;

        if (isBodyPass) {
            float a = stSaturate(darkSheath * (0.48 + 0.24 * surge) * totalVis);
            if (a <= 0.002) {
                discard;
            }
            fragColor = vec4(cAbyss * a, a);
            return;
        }

        vec3 col = mix(cCyan, cViolet, 0.22 + 0.28 * surge) * (midHalo * (0.85 + 0.65 * surge))
            + mix(cGold, cWhite, 0.45 + 0.45 * surge) * (pulseBead * 2.1 + fineTick * 0.85)
            + cWhite * (coreLine * (2.6 + 3.4 * surge));
        fragColor = vec4(max(stSanitize(col * totalVis * energyScale), vec3(0.0)), 1.0);
        return;
    }

    if (vPartType == 1) {
        // ── Part 1: 9~12t 白热先导能量弹与电离尾迹 ──
        // uy=0 尾端 → uy=1 弹头前沿；弹头重心位于 uy=0.84
        float dyHead = (uy - 0.84) * 5.2;
        float headDist2 = dx * dx * 3.4 + dyHead * dyHead;
        float headCore = exp(-headDist2 * 7.5);
        float headHalo = exp(-headDist2 * 1.45);

        // 尖锐弹头弓形激波锋
        float bowCurve = abs((uy - 0.88) + dx * dx * 0.34);
        float bowShock = exp(-bowCurve * 34.0) * smoothstep(0.95, 0.15, dx) * smoothstep(0.45, 0.88, uy);

        // 后方收束电离尾迹 + 高频电流节结
        float tailMask = smoothstep(0.0, 0.78, uy) * (1.0 - smoothstep(0.84, 0.96, uy));
        float tailWidth = mix(0.24, 0.88, stSaturate(uy / 0.84));
        float tailProfile = exp(-pow(dx / max(tailWidth, 0.08), 2.0) * 5.2) * tailMask;
        float tailCore = exp(-pow(dx / max(tailWidth * 0.38, 0.05), 2.0) * 9.5) * tailMask;
        float tailNodes = 0.65 + 0.35 * sin(uy * 42.0 - StTime * 28.0 + seed * ST_TAU);

        if (isBodyPass) {
            float a = stSaturate((headHalo * 0.75 + tailProfile * 0.46) * totalVis);
            if (a <= 0.002) {
                discard;
            }
            fragColor = vec4(cAbyss * a, a);
            return;
        }

        vec3 col = mix(cViolet, cCyan, smoothstep(0.10, 0.82, uy)) * (tailProfile * tailNodes * 2.4 + headHalo * 3.2)
            + mix(cCyan, cWhite, 0.65) * (bowShock * 4.8 + tailCore * 3.8)
            + cWhite * (headCore * 10.5);
        fragColor = vec4(max(stSanitize(col * totalVis * energyScale), vec3(0.0)), 1.0);
        return;
    }

    if (vPartType == 2) {
        // ── Part 2: 阵列中心 8 芒解析衍射镜头星芒（stGlint + 变形主芒） ──
        vec2 p = texCoord0 * 2.0 - 1.0;
        float r = length(p);
        float edgeMask = 1.0 - smoothstep(0.75, 1.0, r);
        if (edgeMask <= 0.001) {
            discard;
        }
        float glint = stGlint(p, 0.38);
        // 水平变形镜头锋芒（致敬科幻大银幕轨道炮充能镜头）
        float anam = exp(-abs(p.y) * 34.0 - abs(p.x) * 1.9) * edgeMask;
        float core = exp(-r * r * 48.0);
        float ring = exp(-pow((r - mix(0.10, 0.56, prog)) / 0.045, 2.0)) * (1.0 - prog * 0.65);

        if (isBodyPass) {
            float a = stSaturate(exp(-r * r * 5.2) * 0.42 * totalVis);
            if (a <= 0.002) {
                discard;
            }
            fragColor = vec4(cAbyss * a, a);
            return;
        }

        vec3 col = mix(cCyan, cViolet, 0.25 + 0.25 * phase) * (glint * 2.1 * edgeMask + ring * 2.8)
            + mix(cGold, cWhite, 0.55) * (anam * 4.2)
            + cWhite * (core * 11.0 + glint * 0.85 * edgeMask);
        fragColor = vec4(max(stSanitize(col * totalVis * energyScale), vec3(0.0)), 1.0);
        return;
    }

    if (vPartType == 3) {
        // ── Part 3: 3 层圆锥凝结激波环（先导击穿瞬间撑开） ──
        float ang = texCoord0.x * ST_TAU + seed * ST_TAU;
        float radPos = uy; // 0=内环高压锋, 1=外环羽化
        float turb = stNoise2(vec2(cos(ang) * 3.4, sin(ang) * 3.4) + vec2(StTime * 1.4, radPos * 4.5 + seed * 7.0));
        float streaks = stNoise2(vec2(ang * 5.0 - StTime * 2.4, radPos * 8.0));

        float innerEdge = smoothstep(0.0, 0.14, radPos) * exp(-radPos * 5.5);
        float cloudBand = smoothstep(0.04, 0.26, radPos) * (1.0 - smoothstep(0.42, 1.0, radPos)) * (0.48 + 0.52 * turb);
        float sharpWave = exp(-pow((radPos - 0.16) / 0.075, 2.0)) * (0.72 + 0.28 * streaks);

        vec3 irid = stThinFilmIridescence6Band(stSaturate(1.0 - radPos * 0.85), 390.0 + turb * 110.0, 1.44);

        if (isBodyPass) {
            float a = stSaturate(cloudBand * 0.44 * totalVis);
            if (a <= 0.002) {
                discard;
            }
            vec3 bodyCol = mix(cAbyss, cCyan * 0.12, cloudBand * 0.45);
            fragColor = vec4(bodyCol * a, a);
            return;
        }

        vec3 col = mix(cCyan, irid, 0.45) * (cloudBand * 1.55 + sharpWave * 2.4)
            + mix(cGold, cWhite, 0.62) * (innerEdge * 3.8 + sharpWave * 1.4);
        fragColor = vec4(max(stSanitize(col * totalVis * energyScale), vec3(0.0)), 1.0);
        return;
    }

    // ── Part 4: 天顶星海裂口垂落克制伴生细星丝（严守第 1~2 阶，绝不抢主镜头） ──
    float endEnv = smoothstep(0.0, 0.12, uy) * (1.0 - smoothstep(0.86, 1.0, uy));
    float silkCore = exp(-dx * dx * 88.0) * endEnv;
    float silkSoft = exp(-dx * dx * 14.0) * endEnv;
    // 沿丝向下轻盈滑落的微光星粒
    float dropFlow = fract(uy * 2.8 - StTime * (0.85 + 0.45 * vMeta.x) + seed);
    float starBead = exp(-pow((dropFlow - 0.5) * 16.0, 2.0)) * exp(-dx * dx * 32.0) * endEnv;

    if (isBodyPass) {
        float a = stSaturate(silkSoft * 0.24 * totalVis);
        if (a <= 0.002) {
            discard;
        }
        fragColor = vec4(cAbyss * a, a);
        return;
    }

    vec3 tint = mix(cCyan, cViolet, vMeta.y);
    tint = mix(tint, cGold, smoothstep(0.68, 0.96, vMeta.y) * 0.52);
    // 严格锁在低饱和克制亮区（第 1~2 阶），与高空星海裂口自然融为一体
    vec3 silkCol = tint * (silkSoft * 0.26 + silkCore * 0.72) + mix(tint, cWhite, 0.55) * (starBead * 1.15);
    fragColor = vec4(max(stSanitize(silkCol * totalVis * energyScale), vec3(0.0)), 1.0);
}
