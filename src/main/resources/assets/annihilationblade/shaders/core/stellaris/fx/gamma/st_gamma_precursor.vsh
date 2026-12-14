#version 150

// SE 3「伽马霆爆」先导校准几何顶点着色器（Step 5.1 · 共享 D24 双通道 NEW_ENTITY）
//   vPartType:
//     0 = 天顶极细激光校准标线（自聚焦阵中心笔直贯地）
//     1 = 白热先导能量弹与电离尾迹（9~12t 高速坠落）
//     2 = 阵列中心 8 芒解析衍射星芒（stGlint 公告板）
//     3 = 3 层圆锥凝结激波环（先导击穿瞬间撑开）
//     4 = 天顶星海裂口垂落克制伴生细星丝
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 PrecParams; // x=passMode(0=body, 1=hdr), y=energyScale, z=depthBiasNdc, w=0

out vec4 vertexColor; // r=progress(0..1), g=surge(0..1), b=seed01(0..1), a=alpha(0..1)
out vec2 texCoord0;
out vec3 vRelPos;
out vec3 vWorldNormal;
out vec2 vMeta;       // x=extraA(0..1), y=extraB(0..1)
flat out int vPartType;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vec4 clipPos = ProjMat * viewPos;
    clipPos.z -= PrecParams.z * clipPos.w;
    gl_Position = clipPos;

    vertexColor = Color;
    texCoord0 = UV0;
    vRelPos = Position;

    float nLen2 = dot(Normal, Normal);
    vWorldNormal = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);

    vPartType = UV1.x & 15;
    float exA = clamp(float(UV2.x), 0.0, 30000.0) * (1.0 / 30000.0);
    float exB = clamp(float(UV2.y), 0.0, 30000.0) * (1.0 / 30000.0);
    vMeta = vec2(exA, exB);
}
