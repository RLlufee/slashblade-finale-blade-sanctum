#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:st_optics.glsl>
#moj_import <annihilationbladeex:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 极克制冷锐刃壳片元着色器（绝不糊白，蓝图态自动切纯黑瓷白线框）
// ShellParams: x=energyScale, y=swingMomentum, z=shellMode(0=3D锐锋壳, 1=2D GUI协同描边, 2=光影包第一人称退让壳), w=hdrPass
// =================================================================================================
uniform sampler2D Sampler0;
uniform sampler2D Sampler1; // HDR Pass 时为 R32F 场景深度
uniform mat4 ProjMat;
uniform float StTime;
uniform vec4 ShellParams;
uniform vec4 BladePhase;     // x=liberationPhase(0..1), y=blueprintPhase(0..1)
uniform vec4 BladeSpin;      // x=刃壳流光连续积分相位

in vec4 vertexColor;
in vec2 texCoord0;
in vec3 vObjPos;
in vec3 vViewPos;
in vec3 vViewNormal;
in float vViewDist;

out vec4 fragColor;

void main() {
    float energy = max(ShellParams.x, 0.1);
    float momentum = stSaturate(ShellParams.y);
    int shellMode = int(ShellParams.z + 0.5);
    bool hdrPass = ShellParams.w > 0.5;
    float phase = stSaturate(BladePhase.x);
    float blueprint = stSaturate(BladePhase.y);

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
            if (vViewDist > sceneLinear + 0.045) {
                discard;
            }
        }
    }

    // 3D 刃壳严格限定在刃身本体（X < -42.5），在刀镡根部平滑归零，绝不包覆刀镡与刀柄制造闪壳
    float bladeRootMask = (shellMode == 1) ? 1.0 : smoothstep(-41.5, -52.0, vObjPos.x);
    if (bladeRootMask <= 0.004) {
        discard;
    }

    vec3 N = normalize(vViewNormal);
    vec3 V = (shellMode == 1) ? vec3(0.0, 0.0, 1.0) : normalize(-vViewPos);
    float ndv = abs(dot(N, V));

    // 平滑连贯的空间微辉（去除 6 次方 ~1Hz 脉冲爆闪，改由挥刀动量与解放相变自然提亮）
    float wave = 0.88 + 0.12 * sin(vObjPos.x * 0.032 + BladeSpin.x);
    float surge = momentum * (0.45 + 0.55 * (0.5 + 0.5 * sin(vObjPos.x * 0.028 - BladeSpin.x * 1.4)));

    vec3 cCyan = abPhaseCyan(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cMagenta = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);

    vec3 tint = mix(cCyan, cIndigo, 0.34);
    tint = mix(tint, cMagenta, stSaturate(phase * 0.62 + surge * 0.25));
    tint = mix(tint, cWhite, surge * 0.42);
    tint = mix(tint, vec3(0.965, 0.982, 1.0), blueprint);

    float rim;
    if (shellMode == 1) {
        float diag = stSafePow(0.5 + 0.5 * sin((texCoord0.x + texCoord0.y) * 10.0 - StTime * 2.4), 4.0);
        rim = 0.38 + 0.42 * diag;
    } else {
        rim = stSafePow(1.0 - ndv, 4.0);
    }

    float intensity = rim * (0.52 * wave + 0.38 * surge) * (1.0 + momentum * 0.72) * energy * bladeRootMask;

    if (shellMode == 2) {
        float outAlpha = stSaturate(rim * (0.26 + 0.24 * momentum) * vertexColor.a);
        if (outAlpha <= 0.004) {
            discard;
        }
        fragColor = vec4(stLinearToSrgb(stAgxToneMap(stSoftKneeClamp(tint * intensity, 0.34))), outAlpha);
        return;
    }

    if (hdrPass) {
        vec3 hdrOut = stSoftKneeClamp(tint * (intensity * 0.48 * vertexColor.a), 0.26);
        fragColor = vec4(stSanitize(hdrOut), 1.0);
        return;
    }

    float outAlpha = stSaturate(intensity * (shellMode == 1 ? 0.30 : 0.46) * vertexColor.a);
    if (outAlpha <= 0.004) {
        discard;
    }
    vec3 srgb = stLinearToSrgb(stAgxToneMap(stSoftKneeClamp(tint * (0.80 + intensity * 0.40), 0.34)));
    fragColor = vec4(stSanitize(srgb), outAlpha);
}
