#version 150

// =================================================================================================
// 星穹引擎 Step 9.6：Act IV 行星级深空浑天星穹大圣殿 顶点着色器
//   - 全屏大三角形零额外开销；
//   - 按七星激光汇聚与中央奇点撕裂进度动态平稳曝光，压住星白高光不洗屏，守住极夜银河黑位。
// =================================================================================================

in vec3 Position;

uniform vec4 SanctumMeta; // x=lockProg(0..1), y=tearProg(0..1), z=lockPulse(0..1), w=laserPower(0..1)

out vec2 texCoord;
flat out float vExposure;

void main() {
    gl_Position = vec4(Position.xy, 0.0, 1.0);
    texCoord = Position.xy * 0.5 + 0.5;

    float tear = clamp(SanctumMeta.y, 0.0, 1.0);
    float pulse = clamp(SanctumMeta.z, 0.0, 1.0);
    float laser = clamp(SanctumMeta.w, 0.0, 1.0);
    vExposure = clamp(1.08 - laser * 0.07 - tear * 0.08 - pulse * 0.06, 0.86, 1.12);
}
