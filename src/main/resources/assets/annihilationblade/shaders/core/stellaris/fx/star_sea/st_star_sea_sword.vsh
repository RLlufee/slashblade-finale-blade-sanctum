#version 150

// 3D 星渊蓝宝石棱晶幻影剑顶点着色器（Step 3.7 · NEW_ENTITY · 支持 D24 硬件深度自遮挡）
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 SwordParams; // x=passMode(0=body, 1=hdr), y=energyScale, z=depthBiasNdc, w=0

out vec4 vertexColor; // rgb=重心坐标(fwidth刀锋棱线), a=alpha
out vec2 texCoord0;
out vec3 vRelPos;
out vec3 vWorldNormal;
out vec3 vViewNormal;
out vec3 vMeta;       // x=seed(0..1), y=flightState(0待机/0.5飞行/1钉入共振), z=energy(0..1)
flat out int vPartType; // 0=蓝宝石星渊棱晶剑身, 1=天文星金护手与微环, 2=剑芯炽白星核

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vec4 clipPos = ProjMat * viewPos;
    clipPos.z -= SwordParams.z * clipPos.w;
    gl_Position = clipPos;

    vertexColor = Color;
    texCoord0 = UV0;
    vRelPos = Position;

    float nLen2 = dot(Normal, Normal);
    vec3 wn = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vWorldNormal = wn;

    vec3 vn = mat3(ModelViewMat) * wn;
    float vnLen2 = dot(vn, vn);
    vViewNormal = (vnLen2 > 1.0e-8) ? (vn * inversesqrt(vnLen2)) : vec3(0.0, 0.0, 1.0);

    vPartType = UV1.x & 15;
    vMeta = vec3(
        clamp(float(UV1.y) * (1.0 / 30000.0), 0.0, 1.0),
        clamp(float(UV2.x) * (1.0 / 30000.0), 0.0, 1.0),
        clamp(float(UV2.y) * (1.0 / 30000.0), 0.0, 1.0)
    );
}
