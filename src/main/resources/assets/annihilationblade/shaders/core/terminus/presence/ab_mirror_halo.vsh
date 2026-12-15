#version 150

// 湮灭之刃 3.0 背后常驻奇观「多层空间破裂」五层共用顶点着色器（OpenGL 3.2 Core）
// 匹配 DefaultVertexFormat.NEW_ENTITY：
//   Position = 相机相对 3D 世界坐标
//   Color    = (r=seed, g=auxRole, b=energy*0.25 [0..4.0], a=localAlpha)
//   UV0      = 部件局部坐标
//   UV1.x    = partType(低 4 位) | (itemIdx << 4)
//              0=裂口三维凹谷腔, 1=裂口翻卷折唇与3分叉, 2=厚晶主碎镜面, 3=厚晶斜倒角壁/双生裂内缝,
//              4=三层变宽断轨(宽主弧/偏心交叉弧/近深短弧), 5=16枚立体锐利小碎晶,
//              6=裂口后方透明折射薄片, 7=拔刀空间波纹环, 8=拔刀斜切痕/纳刀合缝封刃线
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
out vec3 vViewNormal;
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
    vec3 wN = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vWorldNormal = wN;
    vec3 viewN = mat3(ModelViewMat) * wN;
    float vnLen2 = dot(viewN, viewN);
    vViewNormal = (vnLen2 > 1.0e-8) ? (viewN * inversesqrt(vnLen2)) : vec3(0.0, 0.0, 1.0);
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
