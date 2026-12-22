#version 150

// =================================================================================================
// 湮灭之刃交互式黑洞碎镜 Tooltip终端 · 3D OBJ 特征边 CAD 蓝图线稿顶点着色器（OpenGL 3.2 Core 合规）
//   - 摒弃 Core Profile 禁用的 glLineWidth，改为静态退化 Quad 在屏幕像素空间沿边法线精确扩宽；
//   - 配合实心刀身/刀鞘深度缓冲执行真实硬件隐藏线消隐（Hidden-Line Removal），剔除背面与共面对角脏线；
//   - 顶点契约（DefaultVertexFormat.NEW_ENTITY）：
//       Position = 特征边端点局部三维坐标
//       Color    = 特征边基色权重（r/g/b 区分刃锋/结构，a 为边重要度微调）
//       UV0      = vec2(lineWidthFactor, sideSign [-1/+1])
//       UV1      = ivec2(partKind [0=blade,1=handle,2=luminous,3=sheath], edgeMajor [0=次棱,1=主轮廓])
//       Normal   = 局部空间单位边切向量 T = normalize(P1 - P0)
// =================================================================================================

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec2 OutSize;
uniform vec4 WireStyleMeta; // x=bpMix, y=bpScanEdge, z=timeSec, w=guiScale

out vec4 vColor;
out vec3 vLocalPos;
out float vPartKind;
out float vEdgeMajor;
out float vAcross;
out float vHalfWidthPx;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vec3 viewTan = mat3(ModelViewMat) * Normal;
    float tLen2 = dot(viewTan, viewTan);
    viewTan = (tLen2 > 1.0e-8) ? (viewTan * inversesqrt(tLen2)) : vec3(1.0, 0.0, 0.0);

    vec4 clip0 = ProjMat * viewPos;
    vec4 clip1 = ProjMat * vec4(viewPos.xyz + viewTan * 1.0, 1.0);

    vec2 safeSize = max(OutSize, vec2(2.0));
    float w0 = max(abs(clip0.w), 1.0e-4);
    float w1 = max(abs(clip1.w), 1.0e-4);
    vec2 ndc0 = clip0.xy / w0;
    vec2 ndc1 = clip1.xy / w1;
    vec2 scrDir = (ndc1 - ndc0) * (safeSize * 0.5);
    float scrLen = length(scrDir);
    vec2 scrNorm = (scrLen > 1.0e-4) ? vec2(-scrDir.y / scrLen, scrDir.x / scrLen) : vec2(0.0, 1.0);

    float guiScale = max(WireStyleMeta.w, 1.0);
    float majorFlag = clamp(float(UV1.y), 0.0, 1.0);
    float widthMul = max(UV0.x, 0.45);
    float halfWidthPx = max(1.10, (0.56 * widthMul * mix(0.80, 1.12, majorFlag)) * guiScale + 0.85);

    vec2 offsetNdc = (scrNorm * (UV0.y * halfWidthPx)) / (safeSize * 0.5);
    clip0.xy += offsetNdc * clip0.w;
    // 施加极微小正交深度前移，彻底根除与实体消隐表面之间的 Z-fighting 且绝不穿透背面实体
    clip0.z -= 0.0009 * clip0.w;

    gl_Position = clip0;
    vColor = Color;
    vLocalPos = Position;
    vPartKind = float(UV1.x);
    vEdgeMajor = majorFlag;
    vAcross = UV0.y;
    vHalfWidthPx = halfWidthPx;
}
