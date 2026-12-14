#version 150

// SE 3「伽马霆爆」Bucket 0：切向热浪空间扭曲顶点着色器（Step 5.2 · Stage 2b WARP）
// 将连续单调柱轴参数 along 编码于 UV0.y，供片元直接通过 vec2(dFdx(along), dFdy(along))
// 零 CPU 投影推导屏幕空间切向与径向热浪折射基向量，彻底消除任何极角 UV 接缝跳变。
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor; // r=beamEnv(0..1), g=pinchFactor(0..1), b=seed01(0..1), a=alpha(0..1)
out float vAlong;     // 沿柱轴单调连续坐标（0=地表锚点, 1=高空炮口, <0=stepDown贴地延展段）
out vec3 vRelPos;
out vec3 vWorldNormal;
out float vEdgeFade;  // 末端羽化包络（0..1，防浮空悬崖末端硬切）

void main() {
    gl_Position = ProjMat * (ModelViewMat * vec4(Position, 1.0));
    vertexColor = Color;
    vAlong = UV0.y;
    vRelPos = Position;

    float nLen2 = dot(Normal, Normal);
    vWorldNormal = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(1.0, 0.0, 0.0);
    vEdgeFade = clamp(float(UV2.x), 0.0, 30000.0) * (1.0 / 30000.0);
}
