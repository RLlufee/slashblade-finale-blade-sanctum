#version 150

// SE 3「伽马霆爆」Bucket 2：外雾鞘 × 3 螺旋能量带 × 5 反旋条码扫描壳 × 空中毫米级蓝图 × 冲击激波环
// 全构件共享同一动态 VBO 并读取 Bucket 1 写入的共享 24-bit D24 硬件深度：
// 螺旋带与条码壳绕行至不透光实心柱背面时自动硬件遮挡，立体层次零穿帮！
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 FxParams; // x=passMode(0=body微暗底, 1=hdr发光), y=energyScale, z=depthBiasNdc, w=schematicHalfW(m)

out vec4 vertexColor; // r=beamProg/env(0..1), g=extraState(0..1), b=seed01(0..1), a=alpha(0..1)
out vec2 texCoord0;
out vec3 vRelPos;
out vec3 vWorldNormal;
out vec2 vMeta;       // x=subParamA(0..1), y=subParamB(0..1)
flat out int vPartType; // 0=外雾鞘+边缘光, 1=3条螺旋能量带, 2=5层反旋条码壳, 3=空中毫米级蓝图/光谱标尺, 4=贯地冲击激波环

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vec4 clipPos = ProjMat * viewPos;
    clipPos.z -= FxParams.z * clipPos.w;
    gl_Position = clipPos;

    vertexColor = Color;
    texCoord0 = UV0;
    vRelPos = Position;

    float nLen2 = dot(Normal, Normal);
    vWorldNormal = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);

    vPartType = UV1.x & 15;
    float exA = clamp(float(UV2.x), 0.0, 30000.0) * (1.0 / 30000.0);
    float exB = clamp(float(UV2.y), 0.0, 30000.0) * (1.0 / 30000.0);
    vMeta = vec2(exA, exB);
}
