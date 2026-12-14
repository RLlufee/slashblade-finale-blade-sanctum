#version 150

// 湮灭之刃 3.0 极克制锐边刃壳顶点着色器（匹配 DefaultVertexFormat.NEW_ENTITY）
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

    mat3 normMat = mat3(ModelViewMat);
    vec3 vn = normMat * Normal;
    float nLen2 = dot(vn, vn);
    vViewNormal = (nLen2 > 1.0e-8) ? (vn * inversesqrt(nLen2)) : vec3(0.0, 0.0, 1.0);
}
