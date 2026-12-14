#version 150

// SE 1「熵增蚀解」叠层全息标尺顶点着色器（Step 4.1 · NEW_ENTITY · 单次合批三类观测仪部件）
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 HudParams; // x=passMode(0=body, 1=hdr), y=energyScale, z=depthBiasNdc, w=0

out vec4 vertexColor; // r=entropyRatio(0..1), g=hitPulse(0..1), b=isCritical(0..1), a=entryAlpha(0..1)
out vec2 texCoord0;   // [0, 1]^2 面板局部坐标
out vec3 vRelPos;
out vec3 vWorldNormal;
out vec3 vMeta;       // x=log10Kelvin(-2..8), y=spinAngle(0..TAU), z=seed01(0..1)
flat out int vPartType;    // 0=内倾3D陀螺环, 1=外倾3D陀螺环, 2=全息六边形括弧与科学计数开尔文面板, 3=脚底低温测距微环
flat out int vZeroLocked;  // 1=临界归零 0.00 K 锁存
flat out int vMarks;       // 当前熵层（Part 2 晶体格条用）
flat out int vMaxMarks;    // 满熵阈值（Part 2 晶体格条用）

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vec4 clipPos = ProjMat * viewPos;
    clipPos.z -= HudParams.z * clipPos.w;
    gl_Position = clipPos;

    vertexColor = Color;
    texCoord0 = UV0;
    vRelPos = Position;

    float nLen2 = dot(Normal, Normal);
    vWorldNormal = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);

    int partBits = UV1.x;
    vPartType = partBits & 15;
    vZeroLocked = (partBits >> 4) & 1;

    float log10K = (clamp(float(UV1.y), 0.0, 30000.0) * (1.0 / 30000.0)) * 10.0 - 2.0;
    float spinAng = (clamp(float(UV2.x), 0.0, 30000.0) * (1.0 / 30000.0)) * 6.2831853;

    if (vPartType == 2) {
        int packedMarks = max(UV2.y, 0);
        vMarks = packedMarks & 63;
        vMaxMarks = max(1, (packedMarks >> 6) & 63);
        vMeta = vec3(log10K, spinAng, float(vMarks) / float(vMaxMarks));
    } else {
        vMarks = 0;
        vMaxMarks = 1;
        float seed01 = clamp(float(UV2.y) * (1.0 / 30000.0), 0.0, 1.0);
        vMeta = vec3(log10K, spinAng, seed01);
    }
}
