#version 150

// =================================================================================================
// SE 4「曲率撕裂」Stage 1b MODULATE 单 Pass 硬件明暗同混代理盒顶点着色器（Step 6.1）
// 复用静态 36 顶点 CCW 单位立方体 [-1, +1]³，开启 GL_FRONT + GL_DEPTH_CLAMP 支持玩家自由穿行零裁切
// =================================================================================================
in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 DomainBox; // xyz=领域中心相对相机坐标, w=领域水平半径 R(m)
uniform vec4 DomainExt; // x=向下覆盖深度(m), y=向上覆盖高度(m), z=展开半径比例(0..1), w=总不透明度(0..1)

void main() {
    float rBound = max(DomainBox.w, 2.0) * 1.12;
    float yLocal = (Position.y < 0.0) ? (-DomainExt.x) : DomainExt.y;
    vec3 worldRel = DomainBox.xyz + vec3(Position.x * rBound, yLocal, Position.z * rBound);
    gl_Position = ProjMat * ModelViewMat * vec4(worldRel, 1.0);
}
