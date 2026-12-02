#version 150

// 可复用 3D 体积分形闪电 Far-Face-Only 代理盒顶点着色器（Step 5.3 · 供 SE 3 伽马霆爆与 Step 7 SA A4 直接复用）
// 输入全局静态 36 顶点单位立方体 [-1, +1]³（零每帧 VBO 重建），按起止世界锚点自动构造严格右手正交基
// (uAxis, axis, vAxis)（det = +1，确保 GL_FRONT 正面剔除恒保留 Far-Face、相机穿入内部零裁切）！
in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 BoltStart; // xyz=起点相对相机坐标 A, w=主干物理半径(m)
uniform vec4 BoltEnd;   // xyz=终点相对相机坐标 B, w=主干最大摆幅(m)
uniform vec4 BoltBox;   // x=横向半包络盒宽(m), y=两端延伸安全边距(m), z=invFocalPx, w=branchCount

out vec3 vRelPos;

void buildRightHandedBoltBasis(vec3 axis, out vec3 uAxis, out vec3 vAxis) {
    vec3 upRef = (abs(axis.y) < 0.92) ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
    uAxis = normalize(cross(upRef, axis));
    // 关键：cross(uAxis, axis) 保证 det(uAxis, axis, vAxis) = +1 严格右手系，绝不反转 GL_FRONT 剔除！
    vAxis = cross(uAxis, axis);
}

void main() {
    vec3 delta = BoltEnd.xyz - BoltStart.xyz;
    float len = max(length(delta), 0.15);
    vec3 axis = delta / len;

    vec3 uAxis;
    vec3 vAxis;
    buildRightHandedBoltBasis(axis, uAxis, vAxis);

    float halfW = max(BoltBox.x, 0.65);
    float endPad = max(BoltBox.y, 0.35);
    float halfLen = 0.5 * len + endPad;
    vec3 mid = 0.5 * (BoltStart.xyz + BoltEnd.xyz);

    vec3 relPos = mid
        + uAxis * (Position.x * halfW)
        + axis  * (Position.y * halfLen)
        + vAxis * (Position.z * halfW);

    vRelPos = relPos;
    gl_Position = ProjMat * (ModelViewMat * vec4(relPos, 1.0));
}
