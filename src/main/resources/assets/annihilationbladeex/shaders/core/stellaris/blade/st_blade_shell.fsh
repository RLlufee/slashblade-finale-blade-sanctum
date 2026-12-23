#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:st_optics.glsl>

// =================================================================================================
// 无尽星空外轮廓锐利星辉刃壳片元着色器（四阶 HDR 克制化 + BladePhase 相变）
// ShellParams:
//   x = energyScale
//   y = swingMomentum (0..1)
//   z = shellMode:
//         0 = 3D 紧致锐利刃锋壳（高次菲涅尔发丝刃线，绝不制造大团白雾）
//         1 = 2D GUI 贪心轮廓星辉微描边（与 st_gui_halo 协同）
//         2 = 光影包/关闭手部真 Bloom 时的第一人称克制锐边退让壳（取代旧版 3.10F 模糊白雾壳）
//   w = hdrPass (>0.5 时对 R32F 场景深度执行像素级防透墙裁剪并直出克制线性 HDR)
// =================================================================================================
uniform sampler2D Sampler0;
uniform sampler2D Sampler1; // HDR Pass 时为 R32F 共享场景深度
uniform mat4 ProjMat;
uniform float StTime;
uniform vec4 ShellParams;
uniform vec4 BladePhase; // x=phase(0..1)
uniform vec4 BladeSpin;  // x=刃壳流光连续积分相位

in vec4 vertexColor;
in vec2 texCoord0;
in vec3 vObjPos;
in vec3 vViewPos;
in vec3 vViewNormal;
in float vViewDist;

out vec4 fragColor;

float voronoiSparkle(vec3 p) {
    vec3 cell = floor(p);
    vec3 f = fract(p);
    float dMin = 4.0;
    for (int ix = -1; ix <= 1; ix++) {
        for (int iy = -1; iy <= 1; iy++) {
            vec3 off = vec3(float(ix), float(iy), 0.0);
            vec3 rnd = stHash33(cell + off);
            vec3 diff = off + rnd * 0.78 - f;
            dMin = min(dMin, dot(diff, diff));
        }
    }
    return 1.0 - smoothstep(0.03, 0.34, sqrt(dMin));
}

void main() {
    float energy = max(ShellParams.x, 0.1);
    float momentum = stSaturate(ShellParams.y);
    int shellMode = int(ShellParams.z + 0.5);
    bool hdrPass = ShellParams.w > 0.5;
    float phase = stSaturate(BladePhase.x);

    if (hdrPass) {
        ivec2 dim = textureSize(Sampler1, 0);
        ivec2 px = clamp(ivec2(gl_FragCoord.xy), ivec2(0), dim - ivec2(1));
        float sceneDepth = texelFetch(Sampler1, px, 0).r;
        if (BladeSpin.y > 0.5) {
            if (gl_FragCoord.z > sceneDepth + 0.000002) {
                discard;
            }
        } else if (sceneDepth < 0.9999) {
            float ndc = sceneDepth * 2.0 - 1.0;
            float sceneLinear = ProjMat[3][2] / (ndc + ProjMat[2][2]);
            if (vViewDist > sceneLinear + 0.16) {
                discard;
            }
        }
    }

    vec3 N = normalize(vViewNormal);
    vec3 V = (shellMode == 1) ? vec3(0.0, 0.0, 1.0) : normalize(-vViewPos);
    float ndv = abs(dot(N, V));

    float wave = 0.58 + 0.42 * sin(vObjPos.x * 0.048 + BladeSpin.x);
    float sharpSurge = stSafePow(0.5 + 0.5 * sin(vObjPos.x * 0.032 + StTime * 6.8), 6.0);
    float vSpark = voronoiSparkle(vObjPos * 0.085 + vec3(StTime * 0.50, -StTime * 0.22, 0.0));
    vec3 irid = stThinFilmIridescence6Band(ndv * 0.72 + 0.16, 430.0 + 135.0 * vSpark, 1.44);
    vec3 cCyan = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cWhite = stPhaseStarWhite(phase);

    // 模式 2：光影包/关闭手部真 Bloom 时的克制锐边退让壳（低饱和极细冷锐轮廓，绝不糊白）
    if (shellMode == 2) {
        float bladeZone = smoothstep(0.32, 0.36, texCoord0.y) * (1.0 - smoothstep(0.495, 0.52, texCoord0.y));
        float crispRim = stSafePow(1.0 - ndv, 3.8);
        vec3 fallbackCol = mix(cCyan, cViolet, 0.38) * (0.45 + 0.35 * wave + 0.45 * sharpSurge) * (1.0 + momentum * 0.75) * energy;
        fallbackCol = mix(fallbackCol, irid, 0.24);
        float outAlpha = stSaturate(crispRim * (0.28 + 0.36 * bladeZone) * vertexColor.a);
        if (outAlpha <= 0.004) {
            discard;
        }
        fragColor = vec4(stLinearToSrgb(stAgxToneMap(stSoftKneeClamp(fallbackCol, 0.35))), outAlpha);
        return;
    }

    float rim;
    if (shellMode == 1) {
        float diagSweep = stSafePow(0.5 + 0.5 * sin((texCoord0.x + texCoord0.y) * 10.0 - StTime * 3.0), 3.0);
        rim = 0.42 + 0.38 * diagSweep;
    } else {
        // 收锐菲涅尔（2.55 → 3.80），仅勾勒刃口极细冷芒，绝不吞噬体积星云刀腔
        rim = stSafePow(1.0 - ndv, 3.80);
    }

    vec3 starTint = mix(mix(cCyan, cViolet, 0.26), cWhite, stSaturate(vSpark * 0.50 + sharpSurge * 0.45));
    vec3 colLin = mix(starTint, irid, 0.26 + 0.20 * vSpark);
    float intensity = rim * (0.46 + 0.34 * wave + 0.45 * vSpark + 0.40 * sharpSurge) * (1.0 + momentum * 0.90) * energy;

    if (hdrPass) {
        // 3D HDR 刃壳严格压回克制区段，仅作为高能微光边辅佐主星与刃脊
        vec3 hdrOut = stSoftKneeClamp(colLin * (intensity * 0.52 * vertexColor.a), 0.28);
        fragColor = vec4(stSanitize(hdrOut), 1.0);
        return;
    }

    float outAlpha = stSaturate(intensity * (shellMode == 1 ? 0.34 : 0.52) * vertexColor.a);
    if (outAlpha <= 0.004) {
        discard;
    }
    vec3 srgb = stLinearToSrgb(stAgxToneMap(stSoftKneeClamp(colLin * (0.82 + intensity * 0.45), 0.35)));
    fragColor = vec4(stSanitize(srgb), outAlpha);
}
