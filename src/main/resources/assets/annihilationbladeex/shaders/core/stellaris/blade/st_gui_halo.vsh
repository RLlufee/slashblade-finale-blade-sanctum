#version 150

// 圣物级 GUI 星海光环 & 4/8 芒钻石星辉顶点着色器（匹配 DefaultVertexFormat.POSITION_TEX）
in vec3 Position;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 texCoord0;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    texCoord0 = UV0;
}
