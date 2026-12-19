#version 150

// 湮灭之刃 3.0 SE 6「虚无权域」实体切片蒸发 & CAD 线框/角标/引线顶点着色器
//   UV1.x = partId (0=实体网格, 1=CAD折角引线/角标, 2=删除线, 3=暗墨体素) | (seedByte << 4)
//   UV1.y = eraseProgress [0..16383] -> [0..1]
//   UV2.x = scanSweepY [0..16383] -> [0..1]
//   UV2.y = edgeHideMask (bits 0..2: 隐藏对角线 (v1-v2),(v2-v0),(v0-v1)，保留纯净矩形方块棱！)
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 CamRight; // xyz = 相机右向单位轴

out vec4 vColor;
out vec2 vUv;
out vec3 vWorldRel;
out vec3 vWorldNorm;
out vec3 vBary;
flat out vec3 vEdgeHide;
out float vViewDist;
out float vSeed;
out float vErase;
out float vScanY;
flat out int vPartId;

void main() {
    int part = UV1.x & 15;
    float seed = float((UV1.x >> 4) & 255) / 255.0;
    float erase = clamp(float(UV1.y & 16383) / 16383.0, 0.0, 1.0);
    vec3 pos = Position;

    // 实体处决期极克制按水平层交错微滑（仅对高度细分面温和错位，配合片元 14 层精确硬切片）
    if (part == 0 && erase > 0.005) {
        float layer = floor(UV0.y * 14.0);
        float dir = (mod(layer, 2.0) < 0.5) ? 1.0 : -1.0;
        float delay = (layer / 14.0) * 0.35 + fract(sin(layer * 31.7 + seed * 91.3) * 43758.5) * 0.14;
        float localP = clamp((erase - delay) / 0.52, 0.0, 1.0);
        float ease = 1.0 - pow(1.0 - localP, 3.0);
        pos += CamRight.xyz * (dir * ease * 0.11);
    }

    vec4 viewPos = ModelViewMat * vec4(pos, 1.0);
    gl_Position = ProjMat * viewPos;

    int corner = gl_VertexID % 3;
    vBary = (corner == 0) ? vec3(1.0, 0.0, 0.0) : ((corner == 1) ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0));
    int mask = UV2.y & 7;
    vEdgeHide = vec3(((mask & 1) != 0) ? 1.0 : 0.0, ((mask & 2) != 0) ? 1.0 : 0.0, ((mask & 4) != 0) ? 1.0 : 0.0);

    vColor = Color;
    vUv = UV0;
    vWorldRel = pos;
    float nLen2 = dot(Normal, Normal);
    vWorldNorm = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vViewDist = max(length(viewPos.xyz), 0.01);
    vSeed = seed;
    vErase = erase;
    vScanY = clamp(float(UV2.x & 16383) / 16383.0, 0.0, 1.0);
    vPartId = part;
}
