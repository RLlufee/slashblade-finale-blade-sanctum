#version 150

// 湮灭之刃 3.0 背后常驻奇观「裂隙牵引的游动碎镜群 × 倾斜破缺断轨」顶点着色器（OpenGL 3.2 Core）
// 匹配 DefaultVertexFormat.NEW_ENTITY：
//   Position = 相机相对 3D 世界坐标
//   Color    = (r=seed, g=auxWeight, b=energyWeight, a=localAlpha)
//   UV0      = 部件局部坐标
//   UV1.x    = partType(低 4 位) | (itemIdx << 4)
//              0=裂口深黑凹腔, 1=裂口前后错位切面与分叉, 2=碎镜晶面, 3=碎镜薄切侧壁,
//              4=倾斜断轨与深景短弧, 5=拔刀涟漪环, 6=拔刀刀痕/纳刀合缝线
//   UV1.y / UV2.x / UV2.y = 0..30000 打包的高精度部件参数
//   Normal   = 世界空间外指法线
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 HaloParams; // x=hdrPass(>0.5), y=warpPass(>0.5), z=depthBiasNdc, w=globalAlpha

out vec4 vColor;
out vec2 vUv;
out vec3 vWorldRelPos;
out vec3 vWorldNormal;
out vec3 vViewPos;
out float vViewDist;
out vec3 vPack;
flat out int vPartType;
flat out int vItemIdx;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vec4 clipPos = ProjMat * viewPos;
    if (HaloParams.x > 0.5 && HaloParams.z > 0.0) {
        clipPos.z -= HaloParams.z * clipPos.w;
    }
    gl_Position = clipPos;

    vColor = Color;
    vUv = UV0;
    vWorldRelPos = Position;
    float nLen2 = dot(Normal, Normal);
    vWorldNormal = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vViewPos = viewPos.xyz;
    vViewDist = max(-viewPos.z, 0.01);

    vPartType = UV1.x & 15;
    vItemIdx = (UV1.x >> 4) & 15;
    vPack = vec3(
        clamp(float(UV1.y) * (1.0 / 30000.0), 0.0, 1.0),
        clamp(float(UV2.x) * (1.0 / 30000.0), 0.0, 1.0),
        clamp(float(UV2.y) * (1.0 / 30000.0), 0.0, 1.0)
    );
}
