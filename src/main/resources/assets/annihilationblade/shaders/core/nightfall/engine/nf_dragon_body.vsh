#version 150

// D1 活体龙躯、龙脊与 V4 静态雕塑龙首共用顶点着色器（匹配 DefaultVertexFormat.NEW_ENTITY）
//   Position : 相机相对 3D 坐标（或静态龙首局部坐标，由 LocalMat 变换至相机相对空间）
//   Color    : 动态龙躯为 (能量, 形态, 古金掩码, 透明度)；静态龙首 (vPartType=7) 为材质 sRGB 基础色
//   UV0      : 动态龙躯为 (沿脊进度, 环向角)；静态龙首为 (金属/尖端权, 粗糙度)
//   UV1.x    : 部件类型 (0=主躯, 1=背棘, 2=尾鳍, 3=龙角/尖刺, 4=龙瞳/龙息/龙须, 5=外廓暗焰, 6=程序头甲, 7=V4 雕塑龙首)
//   UV1.y    : 动态龙躯为实例种子[0..255]；静态龙首为材质语义类别 (0..7)
//   UV2.x    : 动态龙躯为脉冲强光[0..255]；静态龙首为自发光编码[0..255]
//   UV2.y    : 边缘提亮或角尖进度[0..255]
//   Normal   : 世界空间或局部空间外法线
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 LocalMat;

out vec4 vColor;
out vec2 vUv;
out vec3 vWorldRel;
out vec3 vWorldNorm;
out float vViewDist;
out vec3 vMeta; // x=seed01/matClassNorm, y=pulse01/emissive01, z=rimAccent01/tip01
flat out int vPartType;
flat out int vMatClass;

void main() {
    vec4 worldRel = LocalMat * vec4(Position, 1.0);
    vec4 viewPos = ModelViewMat * worldRel;
    gl_Position = ProjMat * viewPos;

    vColor = Color;
    vUv = UV0;
    vWorldRel = worldRel.xyz;
    vec3 wn = mat3(LocalMat) * Normal;
    float nLen2 = dot(wn, wn);
    vWorldNorm = (nLen2 > 1.0e-8) ? (wn * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vViewDist = max(-viewPos.z, 0.01);
    vPartType = UV1.x;
    vMatClass = UV1.y;
    vMeta = vec3(
        clamp(float(UV1.y) / 255.0, 0.0, 1.0),
        clamp(float(UV2.x) / 255.0, 0.0, 1.0),
        clamp(float(UV2.y) / 255.0, 0.0, 1.0)
    );
}
