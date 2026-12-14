#version 150

// 背后双轨三轴浑天仪 × 立体多翎极星观测翼 × 双面蓝宝石棱镜星晶 顶点着色器（Step 3.5 · NEW_ENTITY）
// 支持 WingExtra.y 微小 NDC 深度负偏置，令 hdrGeo Pass 在共享 24-bit 硬件 Z-Buffer 下零 Z-Fighting 精确通过 GL_LEQUAL！
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 WingExtra; // x=subPassMode(0=通用, 1=星晶内壁背面TIR, 2=星晶外壁正面), y=depthBiasNdc, z=0, w=0

out vec4 vertexColor;
out vec2 texCoord0;
out vec3 vRelPos;
out vec3 vWorldNormal;
out vec3 vViewNormal;
out float vViewDist;
out vec4 vMeta;      // x=featherSeed(0..1), y=auxA(0..1), z=postureEnergy(0..1), w=0
flat out int vPartType; // 0=浑天仪主/中/内环, 1=主观测星窗, 2=双面凸包蓝宝石星晶, 3=立体金属翼骨/连桥/星枢/微环, 4=悬浮切面副星羽
flat out int vWingIdx;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vec4 clipPos = ProjMat * viewPos;
    // 在 hdrGeo 只读深度自遮挡 Pass 施加极微向相机侧偏置，彻底消灭与 body 金属骨架共面 Z-Fighting
    clipPos.z -= WingExtra.y * clipPos.w;
    gl_Position = clipPos;

    vertexColor = Color;
    texCoord0 = UV0;
    vRelPos = Position;
    vViewDist = max(-viewPos.z, 0.02);

    float nLen2 = dot(Normal, Normal);
    vec3 wn = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vWorldNormal = wn;

    vec3 vn = mat3(ModelViewMat) * wn;
    float vnLen2 = dot(vn, vn);
    vViewNormal = (vnLen2 > 1.0e-8) ? (vn * inversesqrt(vnLen2)) : vec3(0.0, 0.0, 1.0);

    vPartType = UV1.x & 15;
    vWingIdx = (UV1.x >> 4) & 15;
    vMeta = vec4(
        clamp(float(UV1.y) * (1.0 / 30000.0), 0.0, 1.0),
        clamp(float(UV2.x) * (1.0 / 30000.0), 0.0, 1.0),
        clamp(float(UV2.y) * (1.0 / 30000.0), 0.0, 1.0),
        0.0
    );
}
