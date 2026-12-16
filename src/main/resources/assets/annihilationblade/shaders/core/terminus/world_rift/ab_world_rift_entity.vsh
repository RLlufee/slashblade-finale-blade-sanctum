#version 150

// 湮灭之刃 3.0 SE 2「裂界·因果伤痕（神威）」活体 3D 对数螺旋绞拧 & Voronoi 碎解实体共用顶点着色器
// 匹配 DefaultVertexFormat.NEW_ENTITY（Mode.TRIANGLES）：
//   利用 gl_VertexID % 3 输出 100% 精确硬件插值重心坐标 vBary，彻底根除大块面片 edgeProx=1.0 整片泛白问题！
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
out vec3 vMeta; // x=cellHash01, y=shatter01, z=implode01
out vec3 vBary; // 真三角形重心坐标（像素级锐利碎块发丝裂边）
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
    vViewDist = max(-viewPos.z, 0.01);
    vMode = UV1.x;
    vMeta = vec3(
        clamp(float(UV1.y) / 255.0, 0.0, 1.0),
        clamp(float(UV2.x) / 255.0, 0.0, 1.0),
        clamp(float(UV2.y) / 255.0, 0.0, 1.0)
    );
}
