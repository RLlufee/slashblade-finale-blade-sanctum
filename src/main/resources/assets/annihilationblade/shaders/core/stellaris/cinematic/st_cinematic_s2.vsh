#version 150

// =================================================================================================
// 星穹引擎 Step 9.6：Act III 跨星系超光速相对论光行差跃迁 顶点着色器
//   - 全屏大三角形零额外开销；
//   - 按相对论速度 β 与尾段引力捕获收束自适应平稳曝光。
// =================================================================================================

in vec3 Position;

uniform vec4 WarpParams; // x=s2Weight(预留), y=beta(0..0.94), z=warpTravelPhase, w=capturePull(0..1)

out vec2 texCoord;
flat out float vExposure;

void main() {
    gl_Position = vec4(Position.xy, 0.0, 1.0);
    texCoord = Position.xy * 0.5 + 0.5;

    float beta = clamp(WarpParams.y, 0.0, 0.96);
    float pull = clamp(WarpParams.w, 0.0, 1.0);
    vExposure = clamp(mix(1.06, 0.90, beta * 0.76) - pull * 0.04, 0.84, 1.12);
}
