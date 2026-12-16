#version 150

// 湮灭之刃 3.0 SE 2「裂界·因果伤痕（神威）」共享 D24 立体奇点雕塑共用顶点着色器（OpenGL 3.2 Core）
// 匹配 DefaultVertexFormat.NEW_ENTITY：
//   Position = 相机相对 3D 世界坐标
//   Color    = (r=energy01, g=magentaMix, b=blueprintMix, a=alpha)
//   UV0      = (u=沿弧/周向 0..1, v=横向/截面 0..1)
//   UV1.x    = 部件类型（0=事件视界球, 1=立体楔形旋臂, 2=厚壁剪切箍环, 3=激波锥/星芒, 4=单链折跃弧, 5=多奇点引力导轨）
//   UV1.y    = 局部种子 [0..255]
//   UV2.x    = 拧断/过载脉冲 [0..255]
//   UV2.y    = 坍缩进度 [0..255]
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
out float vViewDist;
out vec3 vParams; // x=seed01, y=pulse01, z=collapse01
flat out int vPartType;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;

    vColor = Color;
    vUv = UV0;
    vWorldRel = Position;
    float nLen2 = dot(Normal, Normal);
    vWorldNorm = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vViewDist = max(-viewPos.z, 0.01);
    vPartType = UV1.x;
    vParams = vec3(
        clamp(float(UV1.y) / 255.0, 0.0, 1.0),
        clamp(float(UV2.x) / 255.0, 0.0, 1.0),
        clamp(float(UV2.y) / 255.0, 0.0, 1.0)
    );
}
