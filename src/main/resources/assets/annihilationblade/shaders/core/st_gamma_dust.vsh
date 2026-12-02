#version 150

// 可复用 Far-Face-Only 翻卷电离尘浪代理盒顶点着色器（Step 5.3 · 供 SE 3 与 Step 7 SA A6 复用）
// 输入全局静态 36 顶点单位立方体 [-1, +1]³（严格外法线 CCW），正缩放变换确保 GL_FRONT 恒保留 Far-Face，
// 配合 GL_DEPTH_CLAMP 使玩家直接步入尘浪内部时 100% 连续无裁切！
in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 DustBoxCenter;  // xyz=落点相对相机坐标, w=代理盒水平外半径 outerR(m)
uniform vec4 DustBoxExtents; // x=内柱避让半径 innerR, y=环面涡流中心半径 torusR, z=顶高 maxH(相对落点), w=底深 botRelY(<=0, 贴地延展)

out vec3 vRelPos;

void main() {
    float outerR = max(DustBoxCenter.w, 1.5);
    float topY = max(DustBoxExtents.z, 1.2);
    float botY = min(DustBoxExtents.w, -0.2);
    float midY = 0.5 * (botY + topY);
    float halfH = 0.5 * max(topY - botY, 1.0);

    vec3 relPos = DustBoxCenter.xyz + vec3(
        Position.x * outerR,
        midY + Position.y * halfH,
        Position.z * outerR
    );

    vRelPos = relPos;
    gl_Position = ProjMat * (ModelViewMat * vec4(relPos, 1.0));
}
