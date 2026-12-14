#version 150

// 湮灭之刃 3.0 背后常驻奇观「破碎镜界光轮 × 逆向空间因果日晷 × 拔/纳刀空间震荡」顶点着色器
// 匹配 DefaultVertexFormat.NEW_ENTITY：
//   Position = 相机相对 3D 世界坐标
//   Color    = (partKind: 0=日晷环, 0.25=镜片折射面, 0.5=厚晶折边壁, 0.75=裂隙/拔刀波, 1.0=纳刀合缝线;
//               g=shardSeed; b=energyWeight; a=localAlpha)
//   UV0      = 局部几何坐标
//   Normal   = 世界空间法线
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 HaloParams; // x=hdrPass(>0.5), y=warpPass(>0.5), z=depthBiasNdc, w=globalAlpha

out vec4 vMeta;
out vec2 vUv;
out vec3 vWorldRelPos;
out vec3 vWorldNormal;
out vec3 vViewPos;
out float vViewDist;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vec4 clipPos = ProjMat * viewPos;
    if (HaloParams.x > 0.5 && HaloParams.z > 0.0) {
        clipPos.z -= HaloParams.z * clipPos.w;
    }
    gl_Position = clipPos;

    vMeta = Color;
    vUv = UV0;
    vWorldRelPos = Position;
    float nLen2 = dot(Normal, Normal);
    vWorldNormal = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vViewPos = viewPos.xyz;
    vViewDist = max(-viewPos.z, 0.01);
}
