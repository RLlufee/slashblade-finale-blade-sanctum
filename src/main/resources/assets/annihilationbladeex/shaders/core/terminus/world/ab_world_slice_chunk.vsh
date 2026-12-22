#version 150

#moj_import <annihilationbladeex:ab_chunk_light_compat.glsl>
#moj_import <annihilationbladeex:ab_chunk_fog_compat.glsl>

// 非破坏真实世界 3D 区块空间切片顶点着色器（100% 同构 DefaultVertexFormat.BLOCK）
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

uniform sampler2D Sampler2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 ChunkOffset;
uniform int FogShape;

uniform vec4 SliceAnchorRad;   // xyz=相机相对切面锚点, w=影响半径
uniform vec4 SlicePlane0;      // xyz=主切面法线, w=截距
uniform vec4 SlicePlane1;      // xyz=副切面法线, w=截距
uniform vec4 SliceSectorDisp;  // xyz=本板块刚体滑移, w=绕锚点微倾角(rad)
uniform vec4 SliceSectorAxis;  // xyz=旋转单位轴, w=主切面半空间符号(+1/-1)
uniform vec4 SlicePassMeta;    // x=副切面符号(0表示单切面), y=alphaCutoff, z=edgeGlow, w=blueprintMix
uniform vec4 SliceTimeMeta;    // x=timeSec, y=sliceProgress, z=planeCount, w=reserved

out float vertexDistance;
out vec4 vertexColor;
out vec2 texCoord0;
out vec3 vNormal;
out vec3 vLocalToAnchor;
out float vSd0;
out float vSd1;
out float vEnvelope;

vec3 abRotateAroundAxis(vec3 v, vec3 axis, float angle) {
    float c = cos(angle);
    float s = sin(angle);
    return v * c + cross(axis, v) * s + axis * dot(axis, v) * (1.0 - c);
}

void main() {
    vec3 rawRel = Position + ChunkOffset;
    vec3 toAnchor = rawRel - SliceAnchorRad.xyz;

    // 原始未位移空间中的精确 3D 切面有向距离（供片元着色器手术刀级精确裁剪）
    float sd0 = dot(toAnchor, SlicePlane0.xyz) - SlicePlane0.w;
    float sd1 = dot(toAnchor, SlicePlane1.xyz) - SlicePlane1.w;

    // 核心战区 [0 .. 0.65R] 为 100% 纯刚体平板切割，外缘 [0.65R .. R] 平滑衔接远景防地平线硬裂
    float dist = length(toAnchor);
    float radius = max(SliceAnchorRad.w, 8.0);
    float env = 1.0 - smoothstep(radius * 0.65, radius, dist);

    vec3 displacedLocal = toAnchor;
    if (env > 1.0e-4) {
        float angle = SliceSectorDisp.w * env;
        if (abs(angle) > 1.0e-4) {
            displacedLocal = abRotateAroundAxis(displacedLocal, SliceSectorAxis.xyz, angle);
        }
        displacedLocal += SliceSectorDisp.xyz * env;
    }

    vec3 finalPos = SliceAnchorRad.xyz + displacedLocal;
    gl_Position = ProjMat * ModelViewMat * vec4(finalPos, 1.0);

    vertexDistance = fog_distance(finalPos, FogShape);
    vertexColor = Color * minecraft_sample_lightmap(Sampler2, UV2);
    texCoord0 = UV0;
    vNormal = Normal;
    vLocalToAnchor = toAnchor;
    vSd0 = sd0;
    vSd1 = sd1;
    vEnvelope = env;
}
