#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// 星穹引擎 Stage 2b 通用屏幕空间折射解析 Pass（Step 3.5 · 精确加权刀光深度防鬼影升级）
// 读取 RGBA16F WarpMask（RG=有符号精确屏幕 UV 位移, B=加权刀光表面距离 arcDist*weight, A=扭曲权重），
// 还原真实刀光距离 arcDist = B / A 并与背景深度取 min(arcDist, baseT) 执行三重防前景鬼影保护，
// 彻底解决贴墙折射黑洞与前景物体边缘误拉扯，叠加物理柯西 RGB 色散与激波焦散高光！
// =================================================================================================
uniform sampler2D Sampler0; // 线性 HDR 当前场景图（sceneA）
uniform sampler2D Sampler1; // R32F 纯净场景深度
uniform sampler2D Sampler2; // RGBA16F WarpMask (RG=uvDelta, B=arcDist*w, A=w)
uniform sampler2D Sampler3; // 3D 浮雕法阵 RGBA32F ReliefMeta

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform vec4 ReliefParams;  // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 WarpParams;    // x=globalStrength, y=chromaScale, z=0, w=0

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec4 w = stSanitize4(texture(Sampler2, texCoord));
    vec2 rawDelta = w.xy * WarpParams.x;
    float deltaLen = length(rawDelta);

    // 零扭曲像素 0 开销直通，100% 保持原世界像素级锐度
    if (deltaLen <= 1.0e-5 && w.a <= 0.001) {
        fragColor = vec4(max(stSanitize(texture(Sampler0, texCoord).rgb), vec3(0.0)), 1.0);
        return;
    }

    // 软饱和限幅（防止多道交叉刀光或重型扭曲叠加拉出屏幕边界）
    const float maxShift = 0.052;
    float clampedLen = maxShift * (deltaLen / (deltaLen + maxShift));
    vec2 delta = (deltaLen > 1.0e-6) ? (rawDelta * (clampedLen / deltaLen)) : vec2(0.0);

    float baseDepth = texture(Sampler1, texCoord).r;
    float baseT = stSceneDistance(baseDepth, texCoord, InvProj);
    bool hasRelief = ReliefParams.z > 0.5;

    // 从 B/A 精确还原当前像素刀光表面线性深度 arcDist（若权重极微则安全回退 baseT）
    float arcDist = (w.a > 1.0e-4) ? clamp(w.b / w.a, 0.05, 220.0) : baseT;
    // 防前景鬼影护卫深度：以真实刀光表面距离为界（只阻断比刀光更近的前景物体渗入，绝不误杀背后的墙壁与天空！）
    float effectT = min(arcDist + 0.12, baseT);

    // 柯西棱镜色散强度由真实扭曲幅值与权重联合驱动，激波锋面处呈极锐利冷青/品红微分离
    float chromaSpread = clamp((clampedLen * 11.5 + stSaturate(w.a) * 0.14) * WarpParams.y, 0.0, 0.44);
    vec2 uvG = stSafeRefractUvRelief(texCoord, delta, effectT, Sampler1, Sampler3, ReliefParams.xy, hasRelief, InvProj);
    vec2 uvR = stSafeRefractUvRelief(texCoord, delta * (1.0 + chromaSpread), effectT, Sampler1, Sampler3, ReliefParams.xy, hasRelief, InvProj);
    vec2 uvB = stSafeRefractUvRelief(texCoord, delta * (1.0 - chromaSpread), effectT, Sampler1, Sampler3, ReliefParams.xy, hasRelief, InvProj);

    vec3 col = vec3(
        max(stSanitize(texture(Sampler0, uvR).rgb).r, 0.0),
        max(stSanitize(texture(Sampler0, uvG).rgb).g, 0.0),
        max(stSanitize(texture(Sampler0, uvB).rgb).b, 0.0)
    );

    // 强弓形激波锋面叠加极细腻的切伦科夫棱镜焦散微提亮，提升空间撕裂立体感
    float caustic = stSaturate(clampedLen * 32.0) * stSaturate(w.a) * 0.18;
    col *= (1.0 + caustic * vec3(0.76, 1.04, 1.22));

    fragColor = vec4(stSanitize(col), 1.0);
}
