#version 150

// 可复用无破坏延迟局部星渊炮坑代理盒顶点着色器（Step 5.4 · 供 SE 3 与 Step 7 SA A6 直接复用）
// 复用全局静态 36 顶点严格外法线 CCW 单位立方体 [-1, +1]³，正缩放保持 GL_FRONT 恒留 Far-Face，
// 配合 GL_DEPTH_CLAMP 使玩家直接立于炮坑正上方垂直俯视脚下深渊时 100% 连续无近平面裁切！
in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 CraterBox;  // xyz=炮坑落点相对相机坐标, w=水平外包络半径 outerR(m)
uniform vec4 CraterGeom; // x=坑口基半径 craterR(m), y=视觉深渊深 pitDepth(m), z=顶缘上探 topLift(m), w=底缘下探 botDepth(m)

void main() {
    float outerR   = max(CraterBox.w, 1.5);
    float topLift  = max(CraterGeom.z, 0.8);
    float botDepth = max(CraterGeom.w, 1.2);
    float midY     = 0.5 * (topLift - botDepth);
    float halfH    = 0.5 * (topLift + botDepth);

    vec3 relPos = CraterBox.xyz + vec3(
        Position.x * outerR,
        midY + Position.y * halfH,
        Position.z * outerR
    );
    gl_Position = ProjMat * (ModelViewMat * vec4(relPos, 1.0));
}
