#version 150

// 全分辨率立体星海光幕锐利骨架白丝 & 破空锥光顶点着色器（Step 3.7）
in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor; // r=lifeFade, g=style(<0.45星白骨架丝 / >=0.45破空锥光与剑尾针), b=energy, a=seed
out vec2 texCoord0;
out vec3 vRelPos;
out float vViewDist;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;
    vertexColor = Color;
    texCoord0 = UV0;
    vRelPos = Position;
    vViewDist = max(length(Position), 0.04);
}
