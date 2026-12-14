#version 150

// 湮灭之刃 3.0 圣物级 45° 菱形破碎星核 GUI 光环顶点着色器（匹配 DefaultVertexFormat.POSITION_TEX）
in vec3 Position;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 vUv;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vUv = UV0;
}
