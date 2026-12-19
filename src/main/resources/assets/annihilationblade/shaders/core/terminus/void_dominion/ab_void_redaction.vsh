#version 150

// 湮灭之刃 3.0 SE 6「虚无权域」[REDACTED] 封条、编目铭牌与 3D 环绕判决铭文顶点着色器
//   UV1.x = partId (0=[REDACTED]封条, 1=OBJ-XX编目铭牌, 2=中枢3D铭文弧) | (slotOrId << 4)
//   UV1.y = wipeReveal [0..16383] -> [0..1]
//   UV2.x = countdownSec100 [0..999]（0.00..9.99s，或铭文槽索引 0..3）
//   UV2.y = dissolve [0..16383] -> [0..1]
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vColor;
out vec2 vUv;
out float vViewDist;
out float vFacing;
out float vReveal;
out float vDissolve;
flat out int vPartId;
flat out int vCodeId;
flat out int vDataVal;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;
    vColor = Color;
    vUv = UV0;
    vViewDist = max(length(viewPos.xyz), 0.01);
    float nLen2 = dot(Normal, Normal);
    vec3 wNorm = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    // Position 为相机相对坐标，-Position 指向相机：vFacing > 0 表示朝向观测者正面（防 3D 弧带背面镜像穿帮）
    vFacing = dot(wNorm, normalize(-Position + vec3(0.0, 0.0, 1.0e-5)));
    vPartId = UV1.x & 15;
    vCodeId = (UV1.x >> 4) & 255;
    vReveal = clamp(float(UV1.y & 16383) / 16383.0, 0.0, 1.0);
    vDataVal = UV2.x & 16383;
    vDissolve = clamp(float(UV2.y & 16383) / 16383.0, 0.0, 1.0);
}
