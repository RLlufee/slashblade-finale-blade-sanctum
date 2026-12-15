#version 150

// 湮灭之刃能力 B1 真 3D 立体厚晶空间断面门共用顶点着色器（OpenGL 3.2 Core）
// 匹配 DefaultVertexFormat.NEW_ENTITY：
//   Position = 相机相对 3D 坐标
//   Color    = (r=magentaPulse, g=pulseEnergy*0.4, b=blueprintMix, a=alpha)
//   UV0      = 门腔局部坐标（Part 0）或沿框轮廓参数 (arcT, bevelT)（Part 1/2）
//   UV1.x    = partId (0=深凹立体异界门腔, 1=立体厚晶锯齿门框与分叉, 2=穿门空间剪切能量环)
//   UV1.y    = seedByte [0..255]
//   UV2.x    = openFactor [0..255]
//   UV2.y    = rimWeight  [0..255]
//   Normal   = 世界外法线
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
out vec3 vWorldRel;
out vec3 vWorldNorm;
out vec3 vViewNorm;
out float vViewDist;
out vec3 vMeta; // x=seed01, y=open01, z=rimWeight01
flat out int vPartId;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;

    vColor = Color;
    vUv = UV0;
    vWorldRel = Position;
    float nLen2 = dot(Normal, Normal);
    vec3 wN = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 0.0, 1.0);
    vWorldNorm = wN;
    vec3 vN = mat3(ModelViewMat) * wN;
    float vnLen2 = dot(vN, vN);
    vViewNorm = (vnLen2 > 1.0e-8) ? (vN * inversesqrt(vnLen2)) : vec3(0.0, 0.0, 1.0);
    vViewDist = max(-viewPos.z, 0.01);
    vPartId = UV1.x;
    vMeta = vec3(
        clamp(float(UV1.y) / 255.0, 0.0, 1.0),
        clamp(float(UV2.x) / 255.0, 0.0, 1.0),
        clamp(float(UV2.y) / 255.0, 0.0, 1.0)
    );
}
