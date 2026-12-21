#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_tooltip_lib.glsl>

// =================================================================================================
// 湮灭之刃掌中终端 Pass 5：顶层瞬态光学叠加（加法混合于文字与玻璃之上：水平星芒/合缝锋/CRT白核）
// =================================================================================================

uniform sampler2D Sampler0; // 64x64 蓝噪声

uniform vec2 OutSize;
uniform vec4 LawMeta;    // x=lawType(1..7), y=lawProg(0..1), z=lawInten(0..1), w=lawSeed
uniform vec4 LawOrigin;  // xy=原点像素, zw=方向
uniform vec4 ScreenMeta; // x=timeSec, y=guiScale, z=masterAlpha, w=flashPulse

in vec2 texCoord;
out vec4 fragColor;

void main() {
    int lawType = clamp(int(LawMeta.x + 0.5), 0, 7);
    float prog = stSaturate(LawMeta.y);
    float inten = stSaturate(LawMeta.z);
    float masterAlpha = stSaturate(ScreenMeta.z);
    if (lawType <= 0 || inten <= 0.002 || masterAlpha <= 0.002) {
        fragColor = vec4(0.0);
        return;
    }

    vec2 pPx = texCoord * OutSize;
    float guiScale = max(ScreenMeta.y, 1.0);
    vec2 rel = pPx - LawOrigin.xy;
    vec3 addCol = vec3(0.0);

    // 1. 变形水平星芒（统一锚定 annihilation_blade.png 冰青/电光蓝紫/极克制洋红色板）
    float flarePeak = 0.0;
    vec3 flareCol = vec3(0.18, 0.90, 1.00);
    if (lawType == 1) {
        flarePeak = exp(-abs(prog - 0.38) * 18.0);
        flareCol = mix(vec3(0.20, 0.90, 1.00), vec3(0.92, 0.22, 0.82), 0.36);
    } else if (lawType == 2) {
        flarePeak = exp(-abs(prog - 0.76) * 24.0);
        flareCol = vec3(0.28, 0.94, 1.00);
    } else if (lawType == 5) {
        flarePeak = exp(-abs(prog - 0.56) * 22.0);
        flareCol = mix(vec3(0.32, 0.24, 1.00), vec3(0.24, 0.92, 1.00), 0.55);
    } else if (lawType == 7) {
        // 虚无权域 CRT 归零瞬点（100% 纯白变形星芒，0% 杂色）
        flarePeak = exp(-abs(prog - 0.76) * 26.0) * 1.25;
        flareCol = vec3(0.98, 0.99, 1.00);
    }

    if (flarePeak > 0.005) {
        float hLine = exp(-abs(rel.y) / max(2.0 * guiScale, 1.2)) * exp(-abs(rel.x) / max(260.0 * guiScale, 140.0));
        float core = exp(-length(rel) / max(18.0 * guiScale, 10.0));
        addCol += flareCol * (hLine * 0.85 + core * 0.92) * flarePeak;
    }

    // 2. 扩张微光环（点击触发反馈）
    float ringR = prog * 180.0 * guiScale;
    float ring = exp(-abs(length(rel) - ringR) / max(3.2 * guiScale, 1.8)) * (1.0 - prog) * 0.42;
    addCol += flareCol * ring;

    addCol *= inten * masterAlpha;
    fragColor = vec4(stSanitize(addCol), 1.0);
}
