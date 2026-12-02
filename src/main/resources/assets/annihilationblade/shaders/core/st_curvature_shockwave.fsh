#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// Step 6.3：SE 4 虫洞崩断真 3D 球形时空压波壳片元着色器
// 特性：Fresnel 锐利双极薄壳 + 6 谱薄膜干涉彩虹 + 64³ 时空涟漪纹 + 精确 3D 地形/墙体切面交线光环

uniform sampler2D Sampler0; // SceneDepth (R32F)
uniform sampler2D Sampler1; // ReliefMetaTex
uniform sampler3D Noise3D;

uniform mat4 InvProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ReliefParams;
uniform vec4 WaveOrigin; // xyz = centerRel, w = radius
uniform vec4 WaveStyle;  // x = passMode (0=body, 1=hdr), y = alpha, z = progress01, w = seed01
uniform vec4 BladePhase;

in vec3 vRelPos;
in vec3 vUnitNormal;
in vec2 vUv;
in float vFragDist;

out vec4 fragColor;

void main() {
    float alpha = WaveStyle.y;
    if (alpha <= 0.002) {
        discard;
    }

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = texture(Sampler0, screenUv).r;
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);

    // 被实心方块/实体严密遮挡则丢弃（保留 0.14m 软切面宽度用于绘制球壳切地/切墙发光交线环！）
    if (vFragDist > sceneDist + 0.16) {
        discard;
    }

    if (ReliefParams.z > 0.5) {
        vec4 rMeta = texture(Sampler1, screenUv * ReliefParams.xy);
        if (rMeta.a > 0.12 && vFragDist > rMeta.r + 0.08) {
            discard;
        }
    }

    vec3 viewDir = normalize(-vRelPos);
    vec3 n = normalize(vUnitNormal);
    float ndv = abs(dot(n, viewDir));
    float fresnel = pow(max(1.0 - ndv, 0.0), 2.85);
    float rimCore = pow(max(1.0 - ndv, 0.0), 6.2);

    float prog = clamp(WaveStyle.z, 0.0, 1.0);
    float seed = WaveStyle.w;
    float phase = clamp(BladePhase.x, 0.0, 1.0);

    // 精确 3D 地形/墙体切面交线光环（球壳扫过地面、山坡、墙体瞬间亮起锐利度规切割环！）
    float seamGap = abs(sceneDist - vFragDist);
    float groundSeam = exp(-seamGap * 5.2) * (1.0 - smoothstep(0.0, 1.0, prog * 0.92));

    // 64³ 3D 时空压波折皱纹理与高阶谐波纬线
    float rippleN = texture(Noise3D, fract(n * 1.45 + vec3(StTime * 0.25, -prog * 1.6, seed))).r;
    float latBands = pow(0.5 + 0.5 * cos(n.y * 22.0 - prog * 18.0 + rippleN * 3.5), 4.0);
    vec3 irid = stThinFilmIridescence6Band(ndv, 360.0 + 260.0 * rippleN + 180.0 * prog, 1.42);

    // 压波演化色阶：引爆初炽白星金 → 扩张期切伦科夫冰青×极光紫
    vec3 colCyan = mix(vec3(0.16, 0.92, 1.0), vec3(0.92, 0.52, 1.0), phase * 0.55);
    vec3 colGold = vec3(1.0, 0.85, 0.48);
    vec3 colViolet = mix(vec3(0.55, 0.34, 1.0), vec3(1.0, 0.28, 0.52), phase);
    float burstEarly = 1.0 - smoothstep(0.0, 0.35, prog);
    vec3 shellTint = mix(colCyan, colGold, burstEarly * 0.55) * 0.72 + irid * 0.42;

    if (WaveStyle.x < 0.5) {
        // body 通道：克制深靛半透底壳，确保正午白昼下球壳与切地环清晰立体且绝不糊屏
        float bodyA = clamp((fresnel * 0.24 + groundSeam * 0.32) * alpha, 0.0, 0.36);
        if (bodyA <= 0.003) {
            discard;
        }
        vec3 bodyCol = mix(vec3(0.015, 0.032, 0.085), vec3(0.04, 0.14, 0.24), groundSeam);
        fragColor = vec4(bodyCol * bodyA, bodyA);
    } else {
        // hdr 通道：薄壳 Fresnel 边缘 + 6 谱薄膜 + 切地/切墙炽亮切割环
        vec3 hdr = shellTint * (fresnel * (1.65 + 1.15 * latBands) + rimCore * 2.8)
                 + colViolet * (latBands * fresnel * 0.95)
                 + mix(colCyan, colGold, 0.42 + 0.45 * burstEarly) * (groundSeam * (4.2 + 2.4 * burstEarly));
        hdr *= alpha;
        if (dot(hdr, vec3(1.0)) <= 0.002) {
            discard;
        }
        fragColor = vec4(max(stSanitize(hdr), vec3(0.0)), 1.0);
    }
}
