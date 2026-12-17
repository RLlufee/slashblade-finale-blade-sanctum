#version 150

// 湮灭之刃 3.0 SE 3「因果坍缩·时空裂痕」真 3D 立体异界镜廊 × 厚晶断壁 × 碎镜折面 × 愈合残疤共用顶点着色器
// 匹配 DefaultVertexFormat.NEW_ENTITY（Mode.TRIANGLES，OpenGL 3.2 Core / GLSL 150）：
//   Position = 相机相对 3D 坐标
//   Color    = (r=devourOverload, g=openFlash, b=blueprintMix, a=alpha)
//   UV0      = Part 0: 各向同性镜廊平面坐标 (uIso, vIso)（均按 halfH 归一化，零拉伸畸变）
//              Part 1: 锯齿厚晶断壁 (arcT, bevelT)
//              Part 2: 暗曜碎镜切面局部 UV
//              Part 3: 闭合愈合残疤 / 封刃细线 (alongU, crossV)
//              Part 4: 吞噬脊线刃闪 / 激波棱环 (alongU, crossV)
//   UV1.x    = partId (bits 0..3) | (seedByte << 4) (bits 4..11)
//   UV1.y    = rollIndex [0..16383]，与 stSafeOrthoBasis(Normal) 精确还原无奇异 3D 正交基 (across, spine, faceNormal)
//   UV2.x    = openByte [0..255] -> crackOpen [0..1.275]
//   UV2.y    = rimWeightByte [0..255] -> [0..1]
//   Normal   = 世界空间法线（Part 0 为精确朝向相机的裂痕面法线 faceNormal；Part 1/2 为真实立体晶面外法线）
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
flat out float vRollRad;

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

    // 深度重建返回沿屏幕射线的欧氏距离，片元距离必须与其保持同一定义。
    vViewDist = max(length(viewPos.xyz), 0.01);
    vPartId = UV1.x & 15;
    float seedByte = float((UV1.x >> 4) & 255);
    vRollRad = (float(UV1.y & 16383) / 16384.0) * 6.28318530718;

    vMeta = vec3(
        seedByte / 255.0,
        clamp(float(UV2.x) / 200.0, 0.0, 1.35),
        clamp(float(UV2.y) / 255.0, 0.0, 1.0)
    );
}
