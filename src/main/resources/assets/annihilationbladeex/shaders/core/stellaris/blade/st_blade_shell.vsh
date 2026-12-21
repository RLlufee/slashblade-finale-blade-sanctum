#version 150

// 无尽星空平滑法线 3D 星辉刃壳 & 2D 像素贪心轮廓壳顶点着色器（DefaultVertexFormat.NEW_ENTITY）
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor;
out vec2 texCoord0;
out vec3 vObjPos;
out vec3 vViewPos;
out vec3 vViewNormal;
out float vViewDist;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;
    vertexColor = Color;
    texCoord0 = UV0;
    vObjPos = Position;
    vViewPos = viewPos.xyz;
    vViewDist = max(-viewPos.z, 0.01);

    vec3 vn = mat3(ModelViewMat) * Normal;
    float nLen2 = dot(vn, vn);
    vViewNormal = (nLen2 > 1.0e-8) ? (vn * inversesqrt(nLen2)) : vec3(0.0, 0.0, 1.0);
}
