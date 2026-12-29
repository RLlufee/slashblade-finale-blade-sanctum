#version 150

// 异步 R8 SDF 文本渲染顶点着色器（匹配 DefaultVertexFormat.POSITION_COLOR_TEX）
in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor;
out vec2 texCoord0;
out vec2 guiPos;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
    texCoord0 = UV0;
    guiPos = Position.xy;
}
