#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// 第一人称独立真 HDR 手持刀光与 4 级局部 Bloom 映画回写合成器（Step 3.6）：
//  - Sampler0：线性 HDR 主画面手部背板拷贝（0 FBO 自采样）；
//  - Sampler1：第一人称 >0.65 高能星芒/窄刃脊/护手星金节点（HandEmit）；
//  - Sampler2：4 级局部手部 Bloom 升采样结果；
//  - Sampler3：1/4 分辨率高阈值微变形水平星芒；
//  - Sampler4：64x64 蓝噪声抖动纹理。
//  严格局部恒等保真：非发光区域 0.00% 色彩偏移，高能区经 AgX 顺滑保色相滚落并施加蓝噪声消色带。
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
uniform sampler2D Sampler4;

uniform vec4 HandParams; // x=coreGain, y=bloomGain, z=streakGain, w=frameIdx
uniform vec4 StreakTint; // rgb=相变微星芒线性色调, a=hasStreak(>0.5)

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec3 backdropLin = max(stSanitize(texture(Sampler0, texCoord).rgb), vec3(0.0));
    vec3 emitCore = max(stSanitize(texture(Sampler1, texCoord).rgb), vec3(0.0)) * max(HandParams.x, 0.0);
    vec3 bloomCol = max(stSanitize(texture(Sampler2, texCoord).rgb), vec3(0.0)) * max(HandParams.y, 0.0);
    vec3 streakCol = (StreakTint.a > 0.5)
        ? (max(stSanitize(texture(Sampler3, texCoord).rgb), vec3(0.0)) * StreakTint.rgb * max(HandParams.z, 0.0))
        : vec3(0.0);

    vec3 totalEmit = emitCore + bloomCol + streakCol;
    float emitPeak = max(totalEmit.r, max(totalEmit.g, totalEmit.b));
    if (emitPeak <= 1.0e-5) {
        vec3 exactSrgb = stLinearToSrgb(stSaturate3(backdropLin));
        fragColor = vec4(stSanitize(exactSrgb), 1.0);
        return;
    }

    vec3 composedLin = stCompositeHdrEnergy(backdropLin, totalEmit, 1.0);
    vec3 finalSrgb = stLinearToSrgb(composedLin) + stDither8Blue(Sampler4, gl_FragCoord.xy, HandParams.w);
    fragColor = vec4(stSanitize(stSaturate3(finalSrgb)), 1.0);
}
