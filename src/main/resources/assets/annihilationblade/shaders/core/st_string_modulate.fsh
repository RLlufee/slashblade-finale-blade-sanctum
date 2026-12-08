#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// SE 2「宇宙弦切 2.0」Stage 1b MODULATE 硬件单 Pass 斩痕暗蚀与引力焦散着色器（Step 9.5）
//   - 硬件混合模式：GL_DST_COLOR, GL_SRC_ALPHA, GL_ZERO, GL_ONE
//     out.rgb = dst.rgb * (src.rgb + src.a)
//   - 严守红线 #2：绝不采样活动写入的 sceneA，仅读取纯净 R32F 场景深度与 64³ Noise3D！
// =================================================================================================
uniform sampler2D Sampler0; // R32F 纯净不透明场景深度
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积噪声

uniform mat4 InvProj;
uniform mat4 InvView;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 CameraFrac;
uniform vec4 ScarCenterLen; // xyz=斩痕中心相对相机, w=半长 halfLen(m)
uniform vec4 ScarAxisAlong; // xyz=长度单位轴, w=外扩焦散半宽(m)
uniform vec4 ScarAxisRight; // xyz=横向单位轴, w=上探高度(m)
uniform vec4 ScarAxisUp;    // xyz=法向单位轴, w=下探深度(m)
uniform vec4 ScarState;     // x=0, y=openScale(0..1), z=sutureProg(0..1), w=alpha(0..1)
uniform vec4 ScarStyle;     // x=scarHalfWidth(m), y=causticBoost, z=seed01, w=bladePhase

out vec4 fragColor;

void main() {
    float alpha = stSaturate(ScarState.w) * stSaturate(ScarState.y);
    if (alpha <= 0.004) {
        fragColor = vec4(1.0, 1.0, 1.0, 0.0);
        return;
    }
    vec2 uv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float depth = textureLod(Sampler0, uv, 0.0).r;
    if (depth >= 0.9999) {
        fragColor = vec4(1.0, 1.0, 1.0, 0.0);
        return;
    }

    vec3 wp = stReconstructWorldRel(depth, uv, InvProj, InvView);
    vec3 dRel = wp - ScarCenterLen.xyz;
    float along  = dot(dRel, normalize(ScarAxisAlong.xyz));
    float across = dot(dRel, normalize(ScarAxisRight.xyz));
    float vert   = dot(dRel, normalize(ScarAxisUp.xyz));

    float suture = stSaturate(ScarState.z);
    float activeHalfLen = max(0.5, ScarCenterLen.w * (1.0 - suture * 0.92));
    float outerW = max(ScarAxisAlong.w, 1.8);
    float topLift = max(ScarAxisRight.w, 1.5);
    float botDepth = max(ScarAxisUp.w, 2.0);
    if (abs(along) > activeHalfLen * 1.15 || abs(across) > outerW || vert > topLift || vert < -botDepth) {
        fragColor = vec4(1.0, 1.0, 1.0, 0.0);
        return;
    }

    float alongFade = 1.0 - smoothstep(activeHalfLen * 0.78, activeHalfLen * 1.12, abs(along));
    float vertFade  = smoothstep(topLift, topLift * 0.45, vert) * smoothstep(-botDepth, -botDepth * 0.50, vert);
    float absAcross = abs(across);
    float baseW = max(ScarStyle.x, 0.18) * stSaturate(ScarState.y);

    // 紧邻沟壁 0.6~1.8m 压暗焦黑曜石暗蚀带 + 外侧 1.0~3.2m 流动切伦科夫焦散亮纹
    float darkBand = exp(-pow(absAcross / max(baseW * 2.4, 0.48), 1.8)) * alongFade * vertFade * alpha;
    vec3 worldAbs = wp + CameraFrac.xyz;
    vec4 n3 = textureLod(Noise3D, worldAbs * 0.24 + vec3(StTime * 0.05, 0.0, ScarStyle.z * 5.1), 0.0);
    float causticRidge = stSafePow(1.0 - abs(n3.r * 2.0 - 1.0), 4.6);
    float causticBand = exp(-pow((absAcross - baseW * 2.6) / max(outerW * 0.42, 0.65), 2.0)) * causticRidge * alongFade * vertFade * alpha;

    // 单 Pass 明暗同混：暗蚀带压低至 0.45×（冷深靛色偏），焦散脊抬升至 +0.48× 折射亮光
    vec3 darkTint = mix(vec3(1.0), vec3(0.36, 0.44, 0.64), darkBand * 0.78);
    float brightAdd = causticBand * (0.42 * max(ScarStyle.y, 0.6));
    fragColor = vec4(stSanitize(darkTint), clamp(brightAdd, 0.0, 0.75));
}
