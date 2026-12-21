#version 150

// =================================================================================================
// 湮灭之刃交互式黑洞碎镜 Tooltip终端 · Tooltip 真 3D 厚切水晶碎镜顶点着色器（匹配 DefaultVertexFormat.NEW_ENTITY）
//   - Position.xy = 物理像素坐标 (GL Y-up)
//   - Position.z  = 顶面: 0.0=CORE, 0.5=LORE, 1.0=MICRO；3D 厚度侧壁: -1.0=CORE, -1.5=LORE, -2.0=MICRO
//   - Color       = vec4(kaleidoSeed, highlightEnergy, tintCode, shardAlpha)
//   - UV0         = 顶面: vec2(edgeDistPx, radialFrac)；侧壁: vec2(edgeU 0底..1顶, sideFacing 0..1)
//   - UV1         = ivec2(shardCenterX_px, shardCenterY_px)
//   - UV2         = ivec2(angleEncoded 0..30000, focusEncoded 0..30000)
//   - Normal      = 顶面 3D 实体压按法线 / 侧壁独立 3D 外法线
// =================================================================================================

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform vec2 OutSize;

out vec2 vScreenPx;
out vec2 vCenterPx;
out vec2 vEdgeMeta;   // 顶面: x=edgeDistPx, y=radialFrac；侧壁: x=edgeU(0底..1顶), y=sideFacing
out vec4 vShardColor; // r=kaleidoSeed, g=highlightEnergy, b=tintCode, a=shardAlpha
out vec3 vNormal3;
out vec4 vExtraMeta;  // x=shardKind(0/0.5/1), y=shardRotRad, z=focusWeight, w=isSideWall(0/1)

void main() {
    vec2 safeSize = max(OutSize, vec2(2.0));
    vec2 ndc = (Position.xy / safeSize) * 2.0 - 1.0;
    gl_Position = vec4(ndc, 0.0, 1.0);

    vScreenPx = Position.xy;
    vCenterPx = vec2(float(UV1.x), float(UV1.y));
    vEdgeMeta = UV0;
    vShardColor = Color;

    float nLen2 = dot(Normal, Normal);
    vNormal3 = (nLen2 > 1.0e-6) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 0.0, 1.0);

    float isSide = step(Position.z, -0.25);
    float cleanKind = (isSide > 0.5) ? max(0.0, -Position.z - 1.0) : max(0.0, Position.z);
    float rotRad = (float(UV2.x) * (1.0 / 30000.0)) * 6.28318530718;
    float focusW = clamp(float(UV2.y) * (1.0 / 30000.0), 0.0, 1.0);
    vExtraMeta = vec4(cleanKind, rotRad, focusW, isSide);
}
