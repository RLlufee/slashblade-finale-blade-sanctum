#version 150

// =================================================================================================
// 星穹引擎 Step 9.6：Act V 卡冈图雅超级黑洞（5A 广角双拱凝视 × 5B 贴光子球掠飞 & 极轴双极喷流俯冲回场）
//   - 全屏大三角形零额外开销；
//   - 顶点期按近光子球抵近度与极轴俯冲进度自适应压控高光曝光，守住黑洞视界纯黑与吸积盘星金层次。
// =================================================================================================

in vec3 Position;

uniform vec4 BhDiveMeta; // x=bhAwaken(0..1), y=bhDive(0..1), z=ringUnlock(0..1), w=jetSurge(0..1)

out vec2 texCoord;
flat out float vExposure;

void main() {
    gl_Position = vec4(Position.xy, 0.0, 1.0);
    texCoord = Position.xy * 0.5 + 0.5;

    float dive = clamp(BhDiveMeta.y, 0.0, 1.0);
    float jet = clamp(BhDiveMeta.w, 0.0, 1.2);
    vExposure = clamp(mix(1.08, 0.90, dive * 0.68) - max(jet - 0.6, 0.0) * 0.05, 0.84, 1.12);
}
