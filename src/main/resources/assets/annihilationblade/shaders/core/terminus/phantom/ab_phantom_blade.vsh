#version 150

// 湮灭之刃 3.0 3D 黑曜紫晶反曲幻影刃顶点着色器（匹配 DefaultVertexFormat.NEW_ENTITY）
//   Position = 相机相对 3D 顶点
//   UV0      = (alongBlade u ∈ [0,1] 柄->尖, crossSection v ∈ [0,1])
//   Color    = (r=partKind: 0=暗靛晶芯, 0.35=冰青锋刃与切先, 0.75=菱形刀镡与柄; g=seed; b=speedGlow; a=alpha)
//   Normal   = 世界空间面法线
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 SwordParams; // x=hdrPass(>0.5), y=depthBiasNdc, z=energyScale, w=hasNoise3D

out vec4 vSwordMeta;
out vec2 vSwordUv;
out vec3 vWorldRelPos;
out vec3 vWorldNormal;
out float vViewDist;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vec4 clipPos = ProjMat * viewPos;
    if (SwordParams.x > 0.5 && SwordParams.y > 0.0) {
        clipPos.z -= SwordParams.y * clipPos.w;
    }
    gl_Position = clipPos;

    vSwordMeta = Color;
    vSwordUv = UV0;
    vWorldRelPos = Position;
    float nLen2 = dot(Normal, Normal);
    vWorldNormal = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vViewDist = max(-viewPos.z, 0.01);
}
