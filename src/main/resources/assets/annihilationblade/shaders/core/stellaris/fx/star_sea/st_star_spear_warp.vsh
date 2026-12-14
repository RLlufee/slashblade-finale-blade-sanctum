#version 150

// Step 7.2：SA A4 七星星矢 Bucket 0 切向热浪空气畸变顶点着色器（Stage 2b WARP）
// 将沿任意 3D 倾斜矛轴单调递增坐标编码入 UV0.y，供片元零投影直接求取屏幕空间切向/法向空气折射。
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor; // r=spearEnv, g=energyComp, b=seed01, a=alpha
out float vAlong;
out vec3 vRelPos;
out vec3 vWorldNormal;
out float vEdgeFade;

void main() {
    gl_Position = ProjMat * (ModelViewMat * vec4(Position, 1.0));
    vertexColor = Color;
    vAlong = UV0.y;
    vRelPos = Position;

    float nLen2 = dot(Normal, Normal);
    vWorldNormal = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(1.0, 0.0, 0.0);
    vEdgeFade = clamp(float(UV2.x), 0.0, 30000.0) * (1.0 / 30000.0);
}
