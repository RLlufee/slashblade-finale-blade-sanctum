#version 150

// 湮灭之刃 3.0 SE 3「因果坍缩·时空裂痕」喉心真皮肤 3D 潮汐拉丝吞噬共用顶点着色器
// 匹配 DefaultVertexFormat.NEW_ENTITY（Mode.TRIANGLES，OpenGL 3.2 Core）：
//   利用 gl_VertexID % 3 输出硬件重心坐标 vBary，保障大面片抗锯齿发丝裂边、绝不整片泛白！
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vColor;
out vec2 vUv;
out vec3 vWorldRel;
out vec3 vWorldNorm;
out float vViewDist;
out vec3 vMeta; // x=cellHash01, y=shearFlash01, z=dissolve01
out vec3 vBary;
flat out int vMode;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;

    int corner = gl_VertexID % 3;
    vBary = (corner == 0) ? vec3(1.0, 0.0, 0.0) : ((corner == 1) ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0));

    vColor = Color;
    vUv = UV0;
    vWorldRel = Position;

    float nLen2 = dot(Normal, Normal);
    vWorldNorm = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    // 与 stSceneDistance 的视线射线欧氏距离统一，避免斜视角下吞噬网格深度判断漂移。
    vViewDist = max(length(viewPos.xyz), 0.01);
    vMode = UV1.x;
    vMeta = vec3(
        clamp(float(UV1.y) / 255.0, 0.0, 1.0),
        clamp(float(UV2.x) / 255.0, 0.0, 1.0),
        clamp(float(UV2.y) / 255.0, 0.0, 1.0)
    );
}
