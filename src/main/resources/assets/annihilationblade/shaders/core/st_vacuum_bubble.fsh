#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// Step 7.1：SA「真空衰变·坍缩」A2 6 波长物理薄膜虹彩真空泡片元着色器
//   - 真实物理 6 波长薄膜干涉（Δ = 2 n d cosθ）+ 64³ Curl 膜厚流动 + 掠射白热硬边；
//   - 内置 cameraInside 护眼守卫：相机处于泡内时中心面大幅降透，仅留边缘薄膜虹彩与 3D 切地交线；
//   - 精确比对 SceneDepth 与 ReliefMetaTex，在地面/山坡/树冠/建筑表面燃起锐利 3D 虹彩切割环！
// =================================================================================================
uniform sampler2D Sampler0; // R32F 纯净场景深度
uniform sampler2D Sampler1; // ReliefMetaTex
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积 Curl 噪声

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams;
uniform vec4 BubbleOrigin; // xyz = centerRel, w = radius
uniform vec4 BubbleStyle;  // x = passMode(0=body, 1=hdr), y = alpha, z = progress01, w = seed01
uniform vec4 BubbleExtra;  // x = nucleationCore(0..1)
uniform vec4 BladePhase;   // x = bladePhase(0..1)

in vec3 vRelPos;
in vec3 vUnitNormal;
in vec2 vUv;
in float vFragDist;

out vec4 fragColor;

void main() {
    float alpha = BubbleStyle.y;
    if (alpha <= 0.002) {
        discard;
    }

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = texture(Sampler0, screenUv).r;
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);

    // 被前景实心方块遮挡则丢弃（保留 0.24m 软相交带以勾勒 3D 地形/墙体切割环）
    if (vFragDist > sceneDist + 0.26) {
        discard;
    }
    if (ReliefParams.z > 0.5) {
        vec4 rMeta = texture(Sampler1, screenUv * ReliefParams.xy);
        if (rMeta.a > 0.14 && vFragDist > rMeta.r + 0.10) {
            discard;
        }
    }

    vec3 viewDir = normalize(-vRelPos);
    vec3 n = normalize(vUnitNormal);
    float ndv = abs(dot(n, viewDir));
    float fresnel = pow(max(1.0 - ndv, 0.0), 2.55);
    float grazingRim = pow(max(1.0 - ndv, 0.0), 6.5);

    float prog = stSaturate(BubbleStyle.z);
    float seed = BubbleStyle.w;
    float phase = stSaturate(BladePhase.x);
    float nucCore = stSaturate(BubbleExtra.x);

    // cameraInside 泡内通透护眼守卫：身处泡内时压低正面中心面透明，确保高动态战斗不糊眼
    float camDistCenter = length(BubbleOrigin.xyz);
    float insideRatio = 1.0 - smoothstep(BubbleOrigin.w * 0.85, BubbleOrigin.w * 1.06, camDistCenter);
    float centerGuard = mix(1.0, 0.24, insideRatio);

    // 3D 地形/墙体/山坡相变切割交线环
    float seamGap = abs(sceneDist - vFragDist);
    float groundSeam = (rawDepth < 0.9999) ? exp(-seamGap * 4.2) : 0.0;

    // 64³ Curl 3D 噪声驱动清透真空泡冷白冰青薄膜干涉（压低红粉分量，凸显透白冰晶皂膜质感）
    vec4 n3 = texture(Noise3D, fract(n * 1.35 + vec3(StTime * 0.14, -prog * 0.95, seed)));
    vec4 n3Fine = texture(Noise3D, fract(n * 3.10 - vec3(StTime * 0.22, prog * 1.4, -seed)));
    float filmNm = 390.0 + 220.0 * n3.r + 95.0 * n3Fine.g + 120.0 * prog;
    vec3 iridRaw = stThinFilmIridescence6Band(ndv, filmNm, 1.46);
    vec3 irid6 = mix(vec3(0.74, 0.95, 1.00), iridRaw * vec3(0.72, 1.04, 1.15), 0.38);

    // 球壳表面精密冷白经纬细线 + 流动涟漪
    float latLine = pow(0.5 + 0.5 * cos(n.y * 24.0 - StTime * 3.4 + n3.a * 2.6), 10.0);
    float lonLine = pow(0.5 + 0.5 * cos(stSafeAtan(n.z, n.x) * 12.0 + StTime * 1.3 + n3.r * 1.8), 12.0);
    float quantumMesh = max(latLine, lonLine * 0.65) * (0.28 + 0.72 * fresnel);

    vec3 cCyan = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold = stPhaseAstroGold(phase);
    vec3 cWhite = stPhaseStarWhite(phase);

    if (BubbleStyle.x < 0.5) {
        // body 通道：极克制深空冷蓝薄暗膜，在正午白昼下衬出半透白泡锐利边缘且绝不遮挡天穹
        float bodyA = clamp((fresnel * 0.24 * centerGuard + grazingRim * 0.22 + groundSeam * 0.32) * alpha, 0.0, 0.36);
        if (bodyA <= 0.003) {
            discard;
        }
        vec3 bodyCol = mix(vec3(0.010, 0.024, 0.068), vec3(0.018, 0.062, 0.145), n3.b);
        bodyCol = mix(bodyCol, vec3(0.025, 0.16, 0.28), groundSeam * 0.65);
        fragColor = vec4(bodyCol * bodyA, bodyA);
    } else {
        // hdr 通道：透白×切伦科夫冰青真空相变膜 + 掠射炽白硬边 + 3D 切地星白切割锋线
        vec3 shellGlow = mix(cWhite, irid6, 0.48) * (fresnel * (1.72 * centerGuard) + grazingRim * 3.2)
            + mix(cCyan, cWhite, 0.45) * (quantumMesh * (0.78 * centerGuard + 0.42 * fresnel))
            + mix(cWhite, cGold, 0.12) * (grazingRim * grazingRim * 3.4);

        // A2 成核期（12~16t）中心纯白奇点微芒过载
        vec3 nucGlow = mix(cWhite, cCyan, 0.24) * (nucCore * (1.8 + 4.0 * pow(ndv, 2.0)));

        // 切地/切山坡 3D 相变交线环（清透冰白高能进 Bloom）
        vec3 seamGlow = mix(cCyan, cWhite, 0.68) * (groundSeam * (4.4 + 2.0 * (1.0 - prog)));

        vec3 hdr = (shellGlow + nucGlow + seamGlow) * alpha;
        if (dot(hdr, vec3(1.0)) <= 0.002) {
            discard;
        }
        fragColor = vec4(max(stSanitize(hdr), vec3(0.0)), 1.0);
    }
}
