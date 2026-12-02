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

    // 64³ Curl 3D 噪声驱动薄膜物理厚度流动（340 ~ 760 nm 产生丝绸般 6 波长光谱干涉）
    vec4 n3 = texture(Noise3D, fract(n * 1.35 + vec3(StTime * 0.14, -prog * 0.95, seed)));
    vec4 n3Fine = texture(Noise3D, fract(n * 3.10 - vec3(StTime * 0.22, prog * 1.4, -seed)));
    float filmNm = 350.0 + 290.0 * n3.r + 120.0 * n3Fine.g + 160.0 * prog;
    vec3 irid6 = stThinFilmIridescence6Band(ndv, filmNm, 1.46);

    // 球壳表面精密量子测地纬线 + 高频波纹
    float latLine = pow(0.5 + 0.5 * cos(n.y * 28.0 - StTime * 3.8 + n3.a * 3.0), 8.0);
    float lonLine = pow(0.5 + 0.5 * cos(stSafeAtan(n.z, n.x) * 14.0 + StTime * 1.5 + n3.r * 2.2), 10.0);
    float quantumMesh = max(latLine, lonLine * 0.72) * (0.35 + 0.65 * fresnel);

    vec3 cCyan = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold = stPhaseAstroGold(phase);
    vec3 cWhite = stPhaseStarWhite(phase);

    if (BubbleStyle.x < 0.5) {
        // body 通道：深邃极夜紫靛薄暗膜，在正午白昼下立住巨型真空泡边缘轮廓
        float bodyA = clamp((fresnel * 0.34 * centerGuard + grazingRim * 0.28 + groundSeam * 0.38) * alpha, 0.0, 0.44);
        if (bodyA <= 0.003) {
            discard;
        }
        vec3 bodyCol = mix(vec3(0.012, 0.022, 0.075), vec3(0.055, 0.020, 0.115), n3.b);
        bodyCol = mix(bodyCol, vec3(0.025, 0.14, 0.26), groundSeam * 0.65);
        fragColor = vec4(bodyCol * bodyA, bodyA);
    } else {
        // hdr 通道：6 波长物理薄膜虹彩 + 掠射白热硬边 + 量子测地网格 + 3D 切地炽白切割锋线
        vec3 shellGlow = irid6 * (fresnel * (1.85 * centerGuard) + grazingRim * 3.4)
            + mix(cCyan, cViolet, n3.b) * (quantumMesh * (0.95 * centerGuard + 0.45 * fresnel))
            + mix(cWhite, cGold, 0.35) * (grazingRim * grazingRim * 3.8);

        // A2 成核期（12~16t）中心纯白奇点微芒过载
        vec3 nucGlow = mix(cWhite, cCyan, 0.28) * (nucCore * (1.8 + 4.2 * pow(ndv, 2.0)));

        // 切地/切山坡 3D 相变交线环（强高能进 Bloom 与变形星芒）
        vec3 seamGlow = mix(irid6, cWhite, 0.58) * (groundSeam * (4.6 + 2.2 * (1.0 - prog)));

        vec3 hdr = (shellGlow + nucGlow + seamGlow) * alpha;
        if (dot(hdr, vec3(1.0)) <= 0.002) {
            discard;
        }
        fragColor = vec4(max(stSanitize(hdr), vec3(0.0)), 1.0);
    }
}
