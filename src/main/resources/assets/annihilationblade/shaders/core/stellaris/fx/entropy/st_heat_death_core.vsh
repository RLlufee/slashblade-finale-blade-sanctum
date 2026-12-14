#version 150

// SE 1 满层「热寂归零」心脏衍射星芒与水平熵灭视界薄盘顶点着色器（Step 4.2 · NEW_ENTITY）
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 CoreParams; // x=passMode(0=body, 1=hdr), y=energyScale, z=depthBiasNdc, w=0

out vec4 vertexColor; // r=burstProgress(0..1), g=flashIntensity(0..1), b=seed01(0..1), a=alpha(0..1)
out vec2 texCoord0;
out vec3 vRelPos;
out vec3 vWorldNormal;
out vec2 vMeta;       // x=spinAngle(0..TAU), y=extraParam(0..1)
flat out int vPartType; // 0=水平熵灭视界薄盘, 1=面向相机心脏4/8芒解析衍射星芒, 2=纵轴极地冰针射线

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vec4 clipPos = ProjMat * viewPos;
    clipPos.z -= CoreParams.z * clipPos.w;
    gl_Position = clipPos;

    vertexColor = Color;
    texCoord0 = UV0;
    vRelPos = Position;

    float nLen2 = dot(Normal, Normal);
    vWorldNormal = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);

    vPartType = UV1.x & 15;
    float spinAng = (clamp(float(UV2.x), 0.0, 30000.0) * (1.0 / 30000.0)) * 6.2831853;
    float extra = clamp(float(UV2.y), 0.0, 30000.0) * (1.0 / 30000.0);
    vMeta = vec2(spinAng, extra);
}
