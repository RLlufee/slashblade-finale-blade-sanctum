#version 150

// SE 2「宇宙弦切 2.0」无破坏 3D 视差星海地裂斩痕 / Stage 1b 焦散 代理有向包围盒顶点着色器（Step 9.5）
in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 ScarCenterLen; // xyz=斩痕中心相对相机坐标, w=斩痕半长 halfLen(m)
uniform vec4 ScarAxisAlong; // xyz=斩痕长度方向单位轴, w=斩痕外扩半宽 halfOuterW(m)
uniform vec4 ScarAxisRight; // xyz=斩痕横向单位轴, w=斩痕上探高度 topLift(m)
uniform vec4 ScarAxisUp;    // xyz=斩痕法向/竖直单位轴, w=斩痕下探深度 botDepth(m)

void main() {
    // 输入 Position 为全局共享 36 顶点单位立方体 [-0.5, 0.5]³
    float halfLen = max(ScarCenterLen.w + 1.4, 2.0);
    float halfW   = max(ScarAxisAlong.w + 1.2, 1.5);
    float topH    = max(ScarAxisRight.w, 1.8);
    float botD    = max(ScarAxisUp.w, 2.5);
    float midY    = (topH - botD) * 0.5;
    float halfH   = (topH + botD) * 0.5;

    vec3 local = ScarAxisAlong.xyz * (Position.x * 2.0 * halfLen)
               + ScarAxisRight.xyz * (Position.z * 2.0 * halfW)
               + ScarAxisUp.xyz    * (midY + Position.y * 2.0 * halfH);
    vec3 relPos = ScarCenterLen.xyz + local;
    gl_Position = ProjMat * (ModelViewMat * vec4(relPos, 1.0));
}
