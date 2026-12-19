#version 150

// 湮灭之刃 3.0 SE 6「虚无权域」中枢 ∅ 真 3D 巨构顶点着色器（含物理 CRT 纵向/横向真实压扁）
// 匹配 DefaultVertexFormat.NEW_ENTITY（Mode.TRIANGLES）：
//   Position = 相机相对 3D 坐标
//   Color    = (r=localShade, g=glowBoost, b=accent, a=alpha)
//   UV0      = 局部平面/弧面/折面坐标 (u, v)
//   UV1.x    = partId (0..15) | (seedByte << 4)
//   UV1.y    = extraPhase [0..16383] -> [0..1]（例如环体角位置或断口权重）
//   UV2.x    = auxA [0..16383] -> [0..1]（单侧受光棱脊 / 刃口锐锋权重）
//   UV2.y    = auxB [0..16383] -> [0..1]（辅助刻槽 / 游标相位）
//   Normal   = 世界空间法线
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 CrtOrigin; // xyz = 巨构中心（相机相对）, w = crtActive (0/1)
uniform vec4 CrtRight;  // xyz = 相机右向单位轴, w = scaleX (1 -> 0.002)
uniform vec4 CrtUp;     // xyz = 相机上向单位轴, w = scaleY (1 -> 0.004)
uniform vec4 CrtFwd;    // xyz = 相机前向单位轴, w = scaleZ (1 -> 0.12)

out vec4 vColor;
out vec2 vUv;
out vec3 vWorldRel;
out vec3 vWorldNorm;
out float vViewDist;
out float vSeed;
out float vExtra;
out float vAuxA;
out float vAuxB;
out float vCrtFlat;
flat out int vPartId;

void main() {
    vec3 pos = Position;
    float flatAmt = 0.0;
    if (CrtOrigin.w > 0.001) {
        vec3 d = pos - CrtOrigin.xyz;
        float rx = dot(d, CrtRight.xyz) * CrtRight.w;
        float ry = dot(d, CrtUp.xyz) * CrtUp.w;
        float rz = dot(d, CrtFwd.xyz) * CrtFwd.w;
        pos = CrtOrigin.xyz + CrtRight.xyz * rx + CrtUp.xyz * ry + CrtFwd.xyz * rz;
        flatAmt = clamp(1.0 - CrtUp.w, 0.0, 1.0);
    }

    vec4 viewPos = ModelViewMat * vec4(pos, 1.0);
    gl_Position = ProjMat * viewPos;

    vColor = Color;
    vUv = UV0;
    vWorldRel = pos;

    float nLen2 = dot(Normal, Normal);
    vWorldNorm = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vViewDist = max(length(viewPos.xyz), 0.01);
    vPartId = UV1.x & 15;
    vSeed = float((UV1.x >> 4) & 255) / 255.0;
    vExtra = clamp(float(UV1.y & 16383) / 16383.0, 0.0, 1.0);
    vAuxA = clamp(float(UV2.x & 16383) / 16383.0, 0.0, 1.0);
    vAuxB = clamp(float(UV2.y & 16383) / 16383.0, 0.0, 1.0);
    vCrtFlat = flatAmt;
}
